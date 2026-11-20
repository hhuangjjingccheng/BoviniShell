package com.jgl.bovinishell.sync.impl;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import com.google.inject.Inject;
import com.google.inject.Singleton;
import com.jgl.bovinishell.config.AppConfig;
import com.jgl.bovinishell.config.AppConstants;
import com.jgl.bovinishell.config.CloudSyncConfig;
import com.jgl.bovinishell.config.I18nKeys;
import com.jgl.bovinishell.core.AppExecutors;
import com.jgl.bovinishell.core.EventBusManager;
import com.jgl.bovinishell.core.EventBusManager.ThreadMode;
import com.jgl.bovinishell.core.event.AppConfigChangedEvent;
import com.jgl.bovinishell.core.event.CloudSyncStateEvent;
import com.jgl.bovinishell.core.event.GitTaskProgressEvent;
import com.jgl.bovinishell.core.event.LocalDataSavedEvent;
import com.jgl.bovinishell.exception.ErrorCode;
import com.jgl.bovinishell.exception.ServerException;
import com.jgl.bovinishell.repository.ConfigRepository;
import com.jgl.bovinishell.service.ConfigImportExportService.ConfigFileType;
import com.jgl.bovinishell.service.ConfigImportExportService.ImportResult;
import com.jgl.bovinishell.service.ConfigImportExportService.ImportStrategy;
import com.jgl.bovinishell.sync.CloudSyncService;
import com.jgl.bovinishell.sync.crypto.SyncVaultCrypto;
import com.jgl.bovinishell.sync.model.CloudSyncProviderType;
import com.jgl.bovinishell.sync.model.ConflictResolution;
import com.jgl.bovinishell.sync.model.RepoMetadata;
import com.jgl.bovinishell.sync.model.SyncConflictInfo;
import com.jgl.bovinishell.sync.model.SyncPlainSnapshot;
import com.jgl.bovinishell.sync.model.SyncResult;
import com.jgl.bovinishell.sync.model.SyncResult.ActionType;
import com.jgl.bovinishell.sync.model.SyncStatus;
import com.jgl.bovinishell.sync.model.SyncVaultEnvelope;
import com.jgl.bovinishell.sync.provider.CloudSyncProvider;
import com.jgl.bovinishell.sync.provider.impl.GitNativeSyncProvider;
import com.jgl.bovinishell.sync.provider.impl.GitRepoContentsSyncProvider;
import com.jgl.bovinishell.sync.provider.CloudSyncProvider.RemoteUploadResult;
import com.jgl.bovinishell.sync.provider.CloudSyncProvider.RemoteVaultRecord;
import com.jgl.bovinishell.sync.snapshot.SyncSnapshotAssembler;
import com.jgl.bovinishell.utils.I18nUtils;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.io.File;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.EnumMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ScheduledFuture;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.locks.ReentrantLock;
import java.util.function.Function;

/**
 * 无服务器端到端加密云同步编排服务核心实现。
 * <p>
 * 串联快照组装器 ({@link SyncSnapshotAssembler})、零知识加解密引擎 ({@link SyncVaultCrypto})
 * 与多后端传输提供者 ({@link CloudSyncProvider})，提供三路冲突检测、智能合并、启动检查与防抖自动推送能力。
 */
@Singleton
public class CloudSyncServiceImpl implements CloudSyncService {
    private static final Logger log = LoggerFactory.getLogger(CloudSyncServiceImpl.class);
    private static final DateTimeFormatter DISPLAY_TIME_FMT = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss");

    private final ConfigRepository configRepository;
    private final SyncSnapshotAssembler snapshotAssembler;
    private final EventBusManager eventBusManager;
    private final Map<CloudSyncProviderType, CloudSyncProvider> providerMap = new EnumMap<>(CloudSyncProviderType.class);
    private final Gson envelopeGson;

    private final ReentrantLock syncLock = new ReentrantLock();
    private final AtomicBoolean applyingRemoteSnapshot = new AtomicBoolean(false);
    private final ReentrantLock debounceLock = new ReentrantLock();
    private ScheduledFuture<?> pendingDebounceTask;

    private volatile SyncStatus currentStatus = SyncStatus.DISABLED;
    private volatile String lastStatusMessage = "";
    private volatile int kdfIterations = AppConstants.CLOUD_SYNC_KDF_ITERATIONS;

    @Inject
    public CloudSyncServiceImpl(ConfigRepository configRepository,
                                SyncSnapshotAssembler snapshotAssembler,
                                Set<CloudSyncProvider> providers,
                                EventBusManager eventBusManager) {
        this.configRepository = configRepository;
        this.snapshotAssembler = snapshotAssembler;
        this.eventBusManager = eventBusManager != null ? eventBusManager : new EventBusManager();
        this.envelopeGson = new GsonBuilder().setPrettyPrinting().disableHtmlEscaping().create();

        if (providers != null) {
            for (CloudSyncProvider provider : providers) {
                for (CloudSyncProviderType type : provider.getSupportedTypes()) {
                    providerMap.put(type, provider);
                }
            }
        }

        refreshInitialStatusFromConfig();
        registerEventSubscriptions();
    }

    /**
     * 供独立单元测试直接构建服务实例的便捷构造器。
     */
    public CloudSyncServiceImpl(ConfigRepository configRepository,
                                SyncSnapshotAssembler snapshotAssembler,
                                Set<CloudSyncProvider> providers) {
        this(configRepository, snapshotAssembler, providers, new EventBusManager());
    }

    /**
     * 调整 PBKDF2 迭代次数（仅供自动化单元测试加速密钥派生验证使用）。
     *
     * @param iterations 迭代次数
     */
    public void setKdfIterationsForTesting(int iterations) {
        this.kdfIterations = Math.max(10_000, iterations);
    }

    @Override
    public SyncStatus getCurrentStatus() {
        return currentStatus;
    }

    @Override
    public String getLastStatusMessage() {
        return lastStatusMessage;
    }

    @Override
    public void testConnection(CloudSyncConfig draftConfig) {
        CloudSyncConfig cfg = draftConfig != null ? draftConfig : loadCloudSyncConfig();
        CloudSyncProvider provider = resolveProvider(cfg);
        provider.testConnection(cfg);
    }

    @Override
    public CompletableFuture<Void> testConnectionAsync(CloudSyncConfig draftConfig) {
        CloudSyncConfig snapshotCopy = draftConfig != null ? draftConfig.copy() : loadCloudSyncConfig().copy();
        return CompletableFuture.runAsync(() -> testConnection(snapshotCopy), AppExecutors.virtualExecutor());
    }

    @Override
    public RepoMetadata fetchRepoMetadata(CloudSyncConfig draftConfig) {
        if (draftConfig == null) {
            throw new IllegalArgumentException("draftConfig 不能为 null");
        }
        CloudSyncProviderType type = draftConfig.getProviderTypeEnum();
        CloudSyncProvider provider = providerMap.get(type);
        if (provider instanceof GitRepoContentsSyncProvider gitProvider) {
            return gitProvider.fetchRepoMetadata(draftConfig);
        }
        throw new ServerException(ErrorCode.SERVER_CLOUD_SYNC_ERROR,
                "当前存储后端类型 (" + (type != null ? type.getDisplayName() : "null") + ") 不支持拉取仓库元信息");
    }

    @Override
    public CompletableFuture<RepoMetadata> fetchRepoMetadataAsync(CloudSyncConfig draftConfig) {
        CloudSyncConfig snapshotCopy = draftConfig != null ? draftConfig.copy() : loadCloudSyncConfig().copy();
        return CompletableFuture.supplyAsync(() -> fetchRepoMetadata(snapshotCopy), AppExecutors.virtualExecutor());
    }

    @Override
    public SyncResult syncSmart(Function<SyncConflictInfo, ConflictResolution> conflictResolver) {
        syncLock.lock();
        try {
            AppConfig appConfig = configRepository.loadConfig();
            CloudSyncConfig cfg = appConfig.getCloudSync();
            char[] masterPassword = requireMasterPassword(cfg);
            CloudSyncProvider provider = resolveProvider(cfg);

            updateStatus(SyncStatus.SYNCING, cfg.getLastSyncedRevision(),
                    I18nUtils.getString(I18nKeys.CLOUD_SYNC_STATUS_SYNCING));

            SyncPlainSnapshot localSnapshot = snapshotAssembler.buildLocalSnapshot(cfg);
            String localSha = localSnapshot.getCanonicalSha256();
            Map<ConfigFileType, Integer> localCounts = snapshotAssembler.inspectRecordCounts(localSnapshot);

            Optional<RemoteVaultRecord> remoteOpt = provider.fetchRemoteVault(cfg);
            if (remoteOpt.isEmpty()) {
                // 远端尚未初始化保险箱，直接加密推送第 1 版
                return performUploadAndPersist(appConfig, cfg, provider, localSnapshot, masterPassword, 1L, "");
            }

            RemoteVaultRecord remoteRec = remoteOpt.get();
            persistResolvedLocationIfNeeded(appConfig, cfg, remoteRec.resolvedLocationId());

            SyncVaultEnvelope remoteEnv = remoteRec.envelope();
            String remoteSha = remoteEnv.getPlainSha256() != null ? remoteEnv.getPlainSha256().trim() : "";
            long remoteRev = Math.max(1L, remoteEnv.getRevision());

            // 1. 本地与远端规范化摘要完全一致 -> 已是最新
            if (localSha.equalsIgnoreCase(remoteSha)) {
                String nowStr = LocalDateTime.now().format(DISPLAY_TIME_FMT);
                persistSyncCursor(appConfig, cfg, remoteRev, remoteSha, nowStr);
                String msg = I18nUtils.getMessage(I18nKeys.CLOUD_SYNC_TOAST_UP_TO_DATE, remoteRev);
                updateStatus(SyncStatus.UP_TO_DATE, remoteRev,
                        I18nUtils.getMessage(I18nKeys.CLOUD_SYNC_STATUS_UP_TO_DATE, remoteRev, nowStr));
                return SyncResult.ok(ActionType.UP_TO_DATE, remoteRev, 0, localCounts, msg);
            }

            String baseSha = cfg.getLastSyncedSha256();
            boolean hasBase = !baseSha.isBlank();
            boolean localEmpty = snapshotAssembler.isEffectivelyEmptySnapshot(localSnapshot);

            boolean localUnchanged = (hasBase && localSha.equalsIgnoreCase(baseSha)) || (!hasBase && localEmpty);
            boolean remoteUnchanged = hasBase && remoteSha.equalsIgnoreCase(baseSha);

            // 2. 本地未改动、远端有更新 -> 安全解密并覆盖拉取
            if (localUnchanged && !remoteUnchanged) {
                SyncPlainSnapshot remoteSnapshot = decryptAndParseRemote(remoteEnv, masterPassword);
                return applySnapshotAndPersistCursor(appConfig, cfg, remoteSnapshot, remoteRev,
                        ImportStrategy.OVERWRITE, ActionType.PULLED);
            }

            // 3. 本地已修改、远端未变 -> 递增版本号加密推送
            if (!localUnchanged && remoteUnchanged) {
                long nextRev = remoteRev + 1L;
                return performUploadAndPersist(appConfig, cfg, provider, localSnapshot, masterPassword,
                        nextRev, remoteRec.versionToken());
            }

            // 4. 双端均发生修改（或新设备本地已有存量数据首次接入已有云端库）-> 触发冲突消解
            SyncPlainSnapshot remoteSnapshot = decryptAndParseRemote(remoteEnv, masterPassword);
            Map<ConfigFileType, Integer> remoteCounts = snapshotAssembler.inspectRecordCounts(remoteSnapshot);

            if (conflictResolver == null) {
                String conflictMsg = I18nUtils.getMessage(I18nKeys.CLOUD_SYNC_STATUS_CONFLICT, remoteRev);
                updateStatus(SyncStatus.CONFLICT, remoteRev, conflictMsg);
                return SyncResult.fail(conflictMsg);
            }

            SyncConflictInfo conflictInfo = new SyncConflictInfo(
                    cfg.getDeviceName(),
                    remoteEnv.getDeviceName() != null ? remoteEnv.getDeviceName() : "Cloud",
                    remoteRev,
                    remoteEnv.getUpdatedAt() != null ? remoteEnv.getUpdatedAt() : "",
                    localCounts,
                    remoteCounts
            );
            ConflictResolution decision = conflictResolver.apply(conflictInfo);
            if (decision == null || decision == ConflictResolution.CANCEL) {
                String conflictMsg = I18nUtils.getMessage(I18nKeys.CLOUD_SYNC_STATUS_CONFLICT, remoteRev);
                updateStatus(SyncStatus.CONFLICT, remoteRev, conflictMsg);
                return SyncResult.cancelled(remoteRev);
            }

            return switch (decision) {
                case USE_REMOTE -> applySnapshotAndPersistCursor(appConfig, cfg, remoteSnapshot, remoteRev,
                        ImportStrategy.OVERWRITE, ActionType.PULLED);
                case FORCE_LOCAL -> performUploadAndPersist(appConfig, cfg, provider, localSnapshot, masterPassword,
                        remoteRev + 1L, remoteRec.versionToken());
                case SMART_MERGE -> executeSmartMergeAndPush(appConfig, cfg, provider, remoteSnapshot, masterPassword,
                        remoteRev, remoteSha, remoteRec.versionToken());
                case CANCEL -> SyncResult.cancelled(remoteRev);
            };
        } catch (Exception e) {
            return handleSyncException(e);
        } finally {
            syncLock.unlock();
        }
    }

    @Override
    public CompletableFuture<SyncResult> syncSmartAsync(Function<SyncConflictInfo, ConflictResolution> conflictResolver) {
        return CompletableFuture.supplyAsync(() -> syncSmart(conflictResolver), AppExecutors.virtualExecutor());
    }

    @Override
    public SyncResult pushNow(boolean forceOverwriteRemote) {
        return pushNow(forceOverwriteRemote, null);
    }

    @Override
    public SyncResult pushNow(boolean forceOverwriteRemote, String customCommitMessage) {
        syncLock.lock();
        try {
            AppConfig appConfig = configRepository.loadConfig();
            CloudSyncConfig cfg = appConfig.getCloudSync();
            if (customCommitMessage != null && !customCommitMessage.isBlank()) {
                cfg.setPendingCommitMessage(customCommitMessage);
            }
            char[] masterPassword = requireMasterPassword(cfg);
            CloudSyncProvider provider = resolveProvider(cfg);

            updateStatus(SyncStatus.SYNCING, cfg.getLastSyncedRevision(),
                    I18nUtils.getString(I18nKeys.CLOUD_SYNC_STATUS_SYNCING));

            SyncPlainSnapshot localSnapshot = snapshotAssembler.buildLocalSnapshot(cfg);
            Optional<RemoteVaultRecord> remoteOpt = provider.fetchRemoteVault(cfg);

            long nextRev = 1L;
            String versionToken = "";
            if (remoteOpt.isPresent()) {
                RemoteVaultRecord rec = remoteOpt.get();
                persistResolvedLocationIfNeeded(appConfig, cfg, rec.resolvedLocationId());
                versionToken = rec.versionToken();
                long remoteRev = Math.max(1L, rec.envelope().getRevision());
                String remoteSha = rec.envelope().getPlainSha256() != null ? rec.envelope().getPlainSha256().trim() : "";

                if (!forceOverwriteRemote && !cfg.getLastSyncedSha256().isBlank()
                        && !remoteSha.equalsIgnoreCase(cfg.getLastSyncedSha256())
                        && !remoteSha.equalsIgnoreCase(localSnapshot.getCanonicalSha256())) {
                    String conflictMsg = I18nUtils.getMessage(I18nKeys.CLOUD_SYNC_STATUS_CONFLICT, remoteRev);
                    updateStatus(SyncStatus.CONFLICT, remoteRev, conflictMsg);
                    return SyncResult.fail(conflictMsg);
                }
                nextRev = remoteRev + 1L;
            }
            return performUploadAndPersist(appConfig, cfg, provider, localSnapshot, masterPassword, nextRev, versionToken);
        } catch (Exception e) {
            return handleSyncException(e);
        } finally {
            syncLock.unlock();
        }
    }

    @Override
    public CompletableFuture<SyncResult> pushNowAsync(boolean forceOverwriteRemote) {
        return pushNowAsync(forceOverwriteRemote, null);
    }

    @Override
    public CompletableFuture<SyncResult> pushNowAsync(boolean forceOverwriteRemote, String customCommitMessage) {
        return CompletableFuture.supplyAsync(() -> pushNow(forceOverwriteRemote, customCommitMessage), AppExecutors.virtualExecutor());
    }

    @Override
    public SyncResult commitLocally(String customCommitMessage) {
        syncLock.lock();
        try {
            AppConfig appConfig = configRepository.loadConfig();
            CloudSyncConfig cfg = appConfig.getCloudSync();
            if (customCommitMessage != null && !customCommitMessage.isBlank()) {
                cfg.setPendingCommitMessage(customCommitMessage);
            }
            char[] masterPassword = requireMasterPassword(cfg);
            CloudSyncProvider provider = resolveProvider(cfg);
            if (!(provider instanceof GitNativeSyncProvider nativeGitProvider)) {
                return pushNow(true, customCommitMessage);
            }

            SyncPlainSnapshot localSnapshot = snapshotAssembler.buildLocalSnapshot(cfg);
            long targetRev = cfg.getLastSyncedRevision() + 1L;
            String plainJson = snapshotAssembler.toJson(localSnapshot);
            SyncVaultEnvelope envelope = SyncVaultCrypto.seal(
                    plainJson,
                    localSnapshot.getCanonicalSha256(),
                    masterPassword,
                    targetRev,
                    cfg.getDeviceName(),
                    kdfIterations,
                    cfg.getCipherSuite()
            );
            String envelopeJson = envelopeGson.toJson(envelope);
            RemoteUploadResult uploadResult = nativeGitProvider.commitLocally(cfg, envelopeJson);

            String nowStr = LocalDateTime.now().format(DISPLAY_TIME_FMT);
            persistSyncCursor(appConfig, cfg, targetRev, localSnapshot.getCanonicalSha256(), nowStr);
            String toastMsg = I18nUtils.getMessage(I18nKeys.CLOUD_SYNC_TOAST_COMMITTED_LOCALLY,
                    uploadResult.versionToken().length() > 8 ? uploadResult.versionToken().substring(0, 8) : uploadResult.versionToken());
            updateStatus(SyncStatus.UP_TO_DATE, targetRev, toastMsg);
            Map<ConfigFileType, Integer> counts = snapshotAssembler.inspectRecordCounts(localSnapshot);
            return SyncResult.ok(ActionType.PUSHED, targetRev, counts.size(), counts, toastMsg);
        } catch (Exception e) {
            return handleSyncException(e);
        } finally {
            syncLock.unlock();
        }
    }

    @Override
    public CompletableFuture<SyncResult> commitLocallyAsync(String customCommitMessage) {
        return CompletableFuture.supplyAsync(() -> commitLocally(customCommitMessage), AppExecutors.virtualExecutor());
    }

    @Override
    public SyncResult pullNow(ImportStrategy strategy) {
        syncLock.lock();
        try {
            AppConfig appConfig = configRepository.loadConfig();
            CloudSyncConfig cfg = appConfig.getCloudSync();
            char[] masterPassword = requireMasterPassword(cfg);
            CloudSyncProvider provider = resolveProvider(cfg);

            updateStatus(SyncStatus.SYNCING, cfg.getLastSyncedRevision(),
                    I18nUtils.getString(I18nKeys.CLOUD_SYNC_STATUS_SYNCING));

            Optional<RemoteVaultRecord> remoteOpt = provider.fetchRemoteVault(cfg);
            if (remoteOpt.isEmpty()) {
                String emptyMsg = I18nUtils.getString(I18nKeys.CLOUD_SYNC_ERR_REMOTE_EMPTY);
                updateStatus(SyncStatus.IDLE, 0L, emptyMsg);
                return SyncResult.fail(emptyMsg);
            }

            RemoteVaultRecord rec = remoteOpt.get();
            persistResolvedLocationIfNeeded(appConfig, cfg, rec.resolvedLocationId());

            SyncVaultEnvelope remoteEnv = rec.envelope();
            long remoteRev = Math.max(1L, remoteEnv.getRevision());
            SyncPlainSnapshot remoteSnapshot = decryptAndParseRemote(remoteEnv, masterPassword);

            ImportStrategy effStrategy = strategy != null ? strategy : ImportStrategy.OVERWRITE;
            return applySnapshotAndPersistCursor(appConfig, cfg, remoteSnapshot, remoteRev, effStrategy, ActionType.PULLED);
        } catch (Exception e) {
            return handleSyncException(e);
        } finally {
            syncLock.unlock();
        }
    }

    @Override
    public CompletableFuture<SyncResult> pullNowAsync(ImportStrategy strategy) {
        eventBusManager.doPost(GitTaskProgressEvent.start("Updating branches...", null));
        return CompletableFuture.supplyAsync(() -> {
            try {
                return pullNow(strategy);
            } finally {
                eventBusManager.doPost(GitTaskProgressEvent.finish());
            }
        }, AppExecutors.virtualExecutor());
    }

    @Override
    public SyncResult checkOrPullOnStartup() {
        AppConfig appConfig = configRepository.loadConfig();
        CloudSyncConfig cfg = appConfig.getCloudSync();
        if (!cfg.isEnabled() || !cfg.isSyncOnStartup() || cfg.getMasterPasswordPlain().isBlank()) {
            return SyncResult.ok(ActionType.UP_TO_DATE, cfg.getLastSyncedRevision(), 0, Map.of(), "");
        }
        syncLock.lock();
        try {
            CloudSyncProvider provider = resolveProvider(cfg);
            Optional<RemoteVaultRecord> remoteOpt = provider.fetchRemoteVault(cfg);
            if (remoteOpt.isEmpty()) {
                return SyncResult.ok(ActionType.UP_TO_DATE, 0L, 0, Map.of(), "");
            }

            RemoteVaultRecord rec = remoteOpt.get();
            persistResolvedLocationIfNeeded(appConfig, cfg, rec.resolvedLocationId());
            SyncVaultEnvelope env = rec.envelope();
            long remoteRev = Math.max(1L, env.getRevision());
            String remoteSha = env.getPlainSha256() != null ? env.getPlainSha256().trim() : "";

            SyncPlainSnapshot localSnapshot = snapshotAssembler.buildLocalSnapshot(cfg);
            String localSha = localSnapshot.getCanonicalSha256();
            if (localSha.equalsIgnoreCase(remoteSha)) {
                String nowStr = LocalDateTime.now().format(DISPLAY_TIME_FMT);
                persistSyncCursor(appConfig, cfg, remoteRev, remoteSha, nowStr);
                updateStatus(SyncStatus.UP_TO_DATE, remoteRev,
                        I18nUtils.getMessage(I18nKeys.CLOUD_SYNC_STATUS_UP_TO_DATE, remoteRev, nowStr));
                return SyncResult.ok(ActionType.UP_TO_DATE, remoteRev, 0, Map.of(), "");
            }

            String baseSha = cfg.getLastSyncedSha256();
            boolean localEmpty = snapshotAssembler.isEffectivelyEmptySnapshot(localSnapshot);
            boolean localUnchanged = (!baseSha.isBlank() && localSha.equalsIgnoreCase(baseSha))
                    || (baseSha.isBlank() && localEmpty);

            if (localUnchanged) {
                // 本机未发生修改，启动阶段直接安全拉取最新云端配置
                char[] masterPwd = requireMasterPassword(cfg);
                SyncPlainSnapshot remoteSnapshot = decryptAndParseRemote(env, masterPwd);
                return applySnapshotAndPersistCursor(appConfig, cfg, remoteSnapshot, remoteRev,
                        ImportStrategy.OVERWRITE, ActionType.PULLED);
            }

            // 本机与远端均有变动，标记为待用户决策的远端更新/冲突状态
            String aheadMsg = I18nUtils.getMessage(I18nKeys.CLOUD_SYNC_STATUS_REMOTE_AHEAD,
                    remoteRev, env.getDeviceName() != null ? env.getDeviceName() : "Cloud");
            updateStatus(SyncStatus.REMOTE_AHEAD, remoteRev, aheadMsg);
            return SyncResult.ok(ActionType.REMOTE_AHEAD, remoteRev, 0, Map.of(), aheadMsg);
        } catch (Exception e) {
            log.warn("启动阶段云同步检查异常: {}", e.getMessage());
            return handleSyncException(e);
        } finally {
            syncLock.unlock();
        }
    }

    @Override
    public List<File> listLocalBackups() {
        return snapshotAssembler.listLocalBackups();
    }

    @Override
    public ImportResult restoreFromLocalBackup(File backupZip) {
        applyingRemoteSnapshot.set(true);
        try {
            return snapshotAssembler.restoreFromLocalBackup(backupZip);
        } finally {
            applyingRemoteSnapshot.set(false);
        }
    }

    private SyncResult performUploadAndPersist(AppConfig appConfig, CloudSyncConfig cfg,
                                               CloudSyncProvider provider,
                                               SyncPlainSnapshot localSnapshot,
                                               char[] masterPassword,
                                               long targetRevision,
                                               String expectedVersionToken) {
        String plainJson = snapshotAssembler.toJson(localSnapshot);
        SyncVaultEnvelope envelope = SyncVaultCrypto.seal(
                plainJson,
                localSnapshot.getCanonicalSha256(),
                masterPassword,
                targetRevision,
                cfg.getDeviceName(),
                kdfIterations
        );
        String envelopeJson = envelopeGson.toJson(envelope);

        RemoteUploadResult uploadRes = provider.uploadRemoteVault(cfg, envelopeJson, expectedVersionToken);
        persistResolvedLocationIfNeeded(appConfig, cfg, uploadRes.resolvedLocationId());

        String nowStr = LocalDateTime.now().format(DISPLAY_TIME_FMT);
        persistSyncCursor(appConfig, cfg, targetRevision, localSnapshot.getCanonicalSha256(), nowStr);

        Map<ConfigFileType, Integer> counts = snapshotAssembler.inspectRecordCounts(localSnapshot);
        String toastMsg = I18nUtils.getMessage(I18nKeys.CLOUD_SYNC_TOAST_PUSHED, targetRevision);
        updateStatus(SyncStatus.UP_TO_DATE, targetRevision,
                I18nUtils.getMessage(I18nKeys.CLOUD_SYNC_STATUS_UP_TO_DATE, targetRevision, nowStr));
        return SyncResult.ok(ActionType.PUSHED, targetRevision, counts.size(), counts, toastMsg);
    }

    private SyncResult applySnapshotAndPersistCursor(AppConfig appConfig, CloudSyncConfig cfg,
                                                     SyncPlainSnapshot remoteSnapshot,
                                                     long remoteRevision,
                                                     ImportStrategy strategy,
                                                     ActionType resultType) {
        ImportResult importRes;
        applyingRemoteSnapshot.set(true);
        try {
            importRes = snapshotAssembler.applyRemoteSnapshot(remoteSnapshot, strategy, true);
        } finally {
            applyingRemoteSnapshot.set(false);
        }

        if (!importRes.isSuccess()) {
            throw new ServerException(ErrorCode.SERVER_CLOUD_SYNC_ERROR,
                    "应用云端数据失败: " + importRes.getErrorMessage());
        }

        // 应用完成后重新计算本机规范化摘要，作为下次三路对比的基准
        String syncedLocalSha = snapshotAssembler.buildLocalSnapshot(cfg).getCanonicalSha256();
        String nowStr = LocalDateTime.now().format(DISPLAY_TIME_FMT);
        persistSyncCursor(appConfig, cfg, remoteRevision, syncedLocalSha, nowStr);

        String toastMsg = I18nUtils.getMessage(I18nKeys.CLOUD_SYNC_TOAST_PULLED,
                importRes.getImportedFilesCount(), remoteRevision);
        updateStatus(SyncStatus.UP_TO_DATE, remoteRevision,
                I18nUtils.getMessage(I18nKeys.CLOUD_SYNC_STATUS_UP_TO_DATE, remoteRevision, nowStr));
        return SyncResult.ok(resultType, remoteRevision, importRes.getImportedFilesCount(),
                importRes.getRecordCounts(), toastMsg);
    }

    private SyncResult executeSmartMergeAndPush(AppConfig appConfig, CloudSyncConfig cfg,
                                                CloudSyncProvider provider,
                                                SyncPlainSnapshot remoteSnapshot,
                                                char[] masterPassword,
                                                long remoteRevision,
                                                String remoteSha,
                                                String remoteVersionToken) {
        ImportResult mergeRes;
        applyingRemoteSnapshot.set(true);
        try {
            mergeRes = snapshotAssembler.applyRemoteSnapshot(remoteSnapshot, ImportStrategy.MERGE, true);
        } finally {
            applyingRemoteSnapshot.set(false);
        }
        if (!mergeRes.isSuccess()) {
            throw new ServerException(ErrorCode.SERVER_CLOUD_SYNC_ERROR,
                    "智能合并云端数据失败: " + mergeRes.getErrorMessage());
        }

        SyncPlainSnapshot mergedSnapshot = snapshotAssembler.buildLocalSnapshot(cfg);
        String mergedSha = mergedSnapshot.getCanonicalSha256();
        long finalRev = remoteRevision;

        if (!mergedSha.equalsIgnoreCase(remoteSha)) {
            finalRev = remoteRevision + 1L;
            String plainJson = snapshotAssembler.toJson(mergedSnapshot);
            SyncVaultEnvelope envelope = SyncVaultCrypto.seal(
                    plainJson, mergedSha, masterPassword, finalRev, cfg.getDeviceName(), kdfIterations);
            RemoteUploadResult uploadRes = provider.uploadRemoteVault(
                    cfg, envelopeGson.toJson(envelope), remoteVersionToken);
            persistResolvedLocationIfNeeded(appConfig, cfg, uploadRes.resolvedLocationId());
        }

        String nowStr = LocalDateTime.now().format(DISPLAY_TIME_FMT);
        persistSyncCursor(appConfig, cfg, finalRev, mergedSha, nowStr);

        Map<ConfigFileType, Integer> counts = snapshotAssembler.inspectRecordCounts(mergedSnapshot);
        String msg = I18nUtils.getMessage(I18nKeys.CLOUD_SYNC_TOAST_MERGED, finalRev);
        updateStatus(SyncStatus.UP_TO_DATE, finalRev,
                I18nUtils.getMessage(I18nKeys.CLOUD_SYNC_STATUS_UP_TO_DATE, finalRev, nowStr));
        return SyncResult.ok(ActionType.MERGED, finalRev, counts.size(), counts, msg);
    }

    private SyncPlainSnapshot decryptAndParseRemote(SyncVaultEnvelope envelope, char[] masterPassword) {
        String plainJson = SyncVaultCrypto.open(envelope, masterPassword);
        return snapshotAssembler.fromJsonAndVerify(plainJson, envelope.getPlainSha256());
    }

    private void persistResolvedLocationIfNeeded(AppConfig appConfig, CloudSyncConfig cfg, String resolvedLocationId) {
        if (resolvedLocationId == null || resolvedLocationId.isBlank()) {
            return;
        }
        CloudSyncProviderType type = cfg.getProviderTypeEnum();
        if ((type == CloudSyncProviderType.GITHUB_GIST || type == CloudSyncProviderType.GITEE_GIST)
                && !resolvedLocationId.equals(cfg.getGistId())) {
            cfg.setGistId(resolvedLocationId);
            configRepository.saveConfig(appConfig);
        }
    }

    private void persistSyncCursor(AppConfig appConfig, CloudSyncConfig cfg,
                                   long revision, String sha256, String syncedAt) {
        cfg.setLastSyncedRevision(revision);
        cfg.setLastSyncedSha256(sha256);
        cfg.setLastSyncedAt(syncedAt);
        configRepository.saveConfig(appConfig);
    }

    private CloudSyncProvider resolveProvider(CloudSyncConfig cfg) {
        CloudSyncProviderType type = cfg != null ? cfg.getProviderTypeEnum() : CloudSyncProviderType.GITHUB_GIST;
        CloudSyncProvider provider = providerMap.get(type);
        if (provider == null) {
            throw new ServerException(ErrorCode.SERVER_CLOUD_SYNC_ERROR, "未找到对应的云同步存储驱动: " + type);
        }
        return provider;
    }

    private static char[] requireMasterPassword(CloudSyncConfig cfg) {
        String pwd = cfg != null ? cfg.getMasterPasswordPlain() : "";
        if (pwd.isBlank()) {
            throw new ServerException(ErrorCode.SERVER_CLOUD_SYNC_ERROR,
                    I18nUtils.getString(I18nKeys.CLOUD_SYNC_ERR_MASTER_PASSWORD_EMPTY));
        }
        return pwd.toCharArray();
    }

    private CloudSyncConfig loadCloudSyncConfig() {
        return configRepository.loadConfig().getCloudSync();
    }

    private SyncResult handleSyncException(Exception e) {
        String errMsg = e.getMessage() != null ? e.getMessage() : e.getClass().getSimpleName();
        log.warn("无服务器云同步操作失败: {}", errMsg);
        updateStatus(SyncStatus.ERROR, loadCloudSyncConfig().getLastSyncedRevision(),
                I18nUtils.getMessage(I18nKeys.CLOUD_SYNC_STATUS_ERROR, errMsg));
        return SyncResult.fail(errMsg);
    }

    private void refreshInitialStatusFromConfig() {
        try {
            CloudSyncConfig cfg = loadCloudSyncConfig();
            if (!cfg.isEnabled()) {
                currentStatus = SyncStatus.DISABLED;
                lastStatusMessage = I18nUtils.getString(I18nKeys.CLOUD_SYNC_STATUS_DISABLED);
            } else if (cfg.getLastSyncedRevision() > 0) {
                currentStatus = SyncStatus.UP_TO_DATE;
                lastStatusMessage = I18nUtils.getMessage(I18nKeys.CLOUD_SYNC_STATUS_UP_TO_DATE,
                        cfg.getLastSyncedRevision(), cfg.getLastSyncedAt());
            } else {
                currentStatus = SyncStatus.IDLE;
                lastStatusMessage = I18nUtils.getString(I18nKeys.CLOUD_SYNC_STATUS_IDLE);
            }
        } catch (Exception e) {
            log.debug("初始化云同步状态提示异常: {}", e.getMessage());
        }
    }

    private void registerEventSubscriptions() {
        eventBusManager.doSubscribe(AppConfigChangedEvent.class, event -> {
            if (event != null && event.getConfig() != null) {
                CloudSyncConfig cfg = event.getConfig().getCloudSync();
                if (!cfg.isEnabled()) {
                    cancelPendingDebounce();
                    updateStatus(SyncStatus.DISABLED, cfg.getLastSyncedRevision(),
                            I18nUtils.getString(I18nKeys.CLOUD_SYNC_STATUS_DISABLED));
                } else if (currentStatus == SyncStatus.DISABLED) {
                    if (cfg.getLastSyncedRevision() > 0) {
                        updateStatus(SyncStatus.UP_TO_DATE, cfg.getLastSyncedRevision(),
                                I18nUtils.getMessage(I18nKeys.CLOUD_SYNC_STATUS_UP_TO_DATE,
                                        cfg.getLastSyncedRevision(), cfg.getLastSyncedAt()));
                    } else {
                        updateStatus(SyncStatus.IDLE, 0L, I18nUtils.getString(I18nKeys.CLOUD_SYNC_STATUS_IDLE));
                    }
                }
            }
        }, ThreadMode.MAIN);

        eventBusManager.doSubscribe(LocalDataSavedEvent.class, event -> {
            if (applyingRemoteSnapshot.get() || AppConstants.isUnitTestEnvironment()) {
                return;
            }
            CloudSyncConfig cfg = loadCloudSyncConfig();
            if (!cfg.isEnabled() || !cfg.isAutoPushOnChange() || cfg.getMasterPasswordPlain().isBlank()) {
                return;
            }
            ConfigFileType savedType = event != null ? ConfigFileType.fromFileName(event.getFileName()) : null;
            if (savedType == null || !cfg.getSelectedConfigTypes().contains(savedType)) {
                return;
            }
            scheduleDebouncedBackgroundSync();
        }, ThreadMode.MAIN);
    }

    private void scheduleDebouncedBackgroundSync() {
        debounceLock.lock();
        try {
            if (pendingDebounceTask != null && !pendingDebounceTask.isDone()) {
                pendingDebounceTask.cancel(false);
            }
            pendingDebounceTask = AppExecutors.scheduler().schedule(() -> {
                try {
                    syncSmart(null);
                } catch (Exception e) {
                    log.debug("后台防抖云同步异常: {}", e.getMessage());
                }
            }, AppConstants.CLOUD_SYNC_DEBOUNCE_SECONDS, TimeUnit.SECONDS);
        } finally {
            debounceLock.unlock();
        }
    }

    private void cancelPendingDebounce() {
        debounceLock.lock();
        try {
            if (pendingDebounceTask != null && !pendingDebounceTask.isDone()) {
                pendingDebounceTask.cancel(false);
                pendingDebounceTask = null;
            }
        } finally {
            debounceLock.unlock();
        }
    }

    private void updateStatus(SyncStatus status, long revision, String message) {
        this.currentStatus = status;
        this.lastStatusMessage = message != null ? message : "";
        try {
            eventBusManager.doPost(new CloudSyncStateEvent(status, revision, this.lastStatusMessage));
        } catch (Exception e) {
            log.debug("广播云同步状态变更事件异常: {}", e.getMessage());
        }
    }
}
