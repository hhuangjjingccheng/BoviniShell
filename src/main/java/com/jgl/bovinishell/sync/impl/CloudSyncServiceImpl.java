package com.jgl.bovinishell.sync.impl;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import com.google.inject.Inject;
import com.google.inject.Singleton;
import com.jgl.bovinishell.config.AppConfig;
import com.jgl.bovinishell.config.AppConstants;
import com.jgl.bovinishell.config.CloudSyncConfig;
import com.jgl.bovinishell.config.I18nKeys;
import com.jgl.bovinishell.core.AppContext;
import com.jgl.bovinishell.core.AppExecutors;
import com.jgl.bovinishell.core.EventBusManager;
import com.jgl.bovinishell.core.EventBusManager.ThreadMode;
import com.jgl.bovinishell.core.event.AppConfigChangedEvent;
import com.jgl.bovinishell.core.event.CloudSyncStateEvent;
import com.jgl.bovinishell.core.event.GitTaskProgressEvent;
import com.jgl.bovinishell.core.event.LocalDataSavedEvent;
import com.jgl.bovinishell.exception.ErrorCode;
import com.jgl.bovinishell.exception.ServerException;
import com.jgl.bovinishell.playbook.PlaybookRepository;
import com.jgl.bovinishell.repository.ConfigRepository;
import com.jgl.bovinishell.service.ConfigImportExportService.ConfigFileType;
import com.jgl.bovinishell.service.ConfigImportExportService.ImportResult;
import com.jgl.bovinishell.service.ConfigImportExportService.ImportStrategy;
import com.jgl.bovinishell.sync.CloudSyncService;
import com.jgl.bovinishell.sync.crypto.SyncVaultCrypto;
import com.jgl.bovinishell.sync.git.GitEnvironmentService;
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
import java.util.Arrays;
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
import java.util.Locale;
import java.util.concurrent.atomic.AtomicReference;
import java.util.function.Supplier;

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
    private static final String DEFAULT_GIT_REPO_VAULT_SECRET = "BoviniShell:GitRepositoryBuiltInVaultKey:2026";
    private static final List<String> MODULAR_GIT_SYNC_FILES = List.of(
            "sessions.json",
            "command_management.json",
            "key_management.json",
            "project_management.json",
            "history.json",
            AppConstants.PLAYBOOKS_FILENAME
    );

    private record ModularGitPullResult(boolean pulledFromRemote, int appliedFilesCount) {
        static final ModularGitPullResult NONE = new ModularGitPullResult(false, 0);
    }

    private final ConfigRepository configRepository;
    private final SyncSnapshotAssembler snapshotAssembler;
    private final EventBusManager eventBusManager;
    private final GitEnvironmentService gitEnvironmentService;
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
                                EventBusManager eventBusManager,
                                GitEnvironmentService gitEnvironmentService) {
        this.configRepository = configRepository;
        this.snapshotAssembler = snapshotAssembler;
        this.eventBusManager = eventBusManager != null ? eventBusManager : new EventBusManager();
        this.gitEnvironmentService = gitEnvironmentService != null ? gitEnvironmentService : new GitEnvironmentService();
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
     * 兼容 4 参数注入或构建的构造器。
     */
    public CloudSyncServiceImpl(ConfigRepository configRepository,
                                SyncSnapshotAssembler snapshotAssembler,
                                Set<CloudSyncProvider> providers,
                                EventBusManager eventBusManager) {
        this(configRepository, snapshotAssembler, providers, eventBusManager, new GitEnvironmentService());
    }

    /**
     * 供独立单元测试直接构建服务实例的便捷构造器。
     */
    public CloudSyncServiceImpl(ConfigRepository configRepository,
                                SyncSnapshotAssembler snapshotAssembler,
                                Set<CloudSyncProvider> providers) {
        this(configRepository, snapshotAssembler, providers, new EventBusManager(), new GitEnvironmentService());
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
        if (provider instanceof GitNativeSyncProvider nativeGitProvider) {
            return nativeGitProvider.fetchRepoMetadata(draftConfig);
        }
        throw new ServerException(ErrorCode.SERVER_CLOUD_SYNC_ERROR,
                "当前存储后端类型 (" + (type != null ? type.getDisplayName() : "null") + ") 不支持拉取仓库元信息");
    }

    @Override
    public CompletableFuture<RepoMetadata> fetchRepoMetadataAsync(CloudSyncConfig draftConfig) {
        CloudSyncConfig snapshotCopy = draftConfig != null ? draftConfig.copy() : loadCloudSyncConfig().copy();
        return runWithBottomProgressBar(() -> fetchRepoMetadata(snapshotCopy));
    }

    @Override
    public SyncResult syncSmart(Function<SyncConflictInfo, ConflictResolution> conflictResolver) {
        return syncSmart(conflictResolver, true);
    }

    @Override
    public SyncResult syncSmart(Function<SyncConflictInfo, ConflictResolution> conflictResolver, boolean allowSilentUpload) {
        syncLock.lock();
        try {
            AppConfig appConfig = configRepository.loadConfig();
            CloudSyncConfig cfg = appConfig.getCloudSync();
            char[] masterPassword = requireMasterPassword(cfg);
            CloudSyncProvider provider = resolveProvider(cfg);

            updateStatus(SyncStatus.SYNCING, cfg.getLastSyncedRevision(),
                    I18nUtils.getString(I18nKeys.CLOUD_SYNC_STATUS_SYNCING));

            ModularGitPullResult gitPull = syncModularGitRepositoryFromRemoteIfPossible(cfg, false);
            SyncPlainSnapshot localSnapshot = snapshotAssembler.buildLocalSnapshot(cfg);
            String localSha = localSnapshot.getCanonicalSha256();
            Map<ConfigFileType, Integer> localCounts = snapshotAssembler.inspectRecordCounts(localSnapshot);

            Optional<RemoteVaultRecord> remoteOpt = provider.fetchRemoteVault(cfg);
            if (remoteOpt.isEmpty()) {
                if (!gitPull.pulledFromRemote()
                        && cfg.getProviderTypeEnum().isGitRepositoryMode()
                        && snapshotAssembler.isEffectivelyEmptySnapshot(localSnapshot)) {
                    gitPull = syncModularGitRepositoryFromRemoteIfPossible(cfg, true);
                    if (gitPull.pulledFromRemote()) {
                        localSnapshot = snapshotAssembler.buildLocalSnapshot(cfg);
                        localSha = localSnapshot.getCanonicalSha256();
                        localCounts = snapshotAssembler.inspectRecordCounts(localSnapshot);
                    }
                }
                if (gitPull.pulledFromRemote()) {
                    return finishModularGitPull(appConfig, cfg, localSha, localCounts, gitPull.appliedFilesCount());
                }
                if (!allowSilentUpload) {
                    syncLocalGitWorkspaceBaselineIfPossible(cfg, 0L, "");
                    String idleMsg = "远端仓库尚无同步记录，请在 Commit 面板手动提交并推送";
                    updateStatus(SyncStatus.IDLE, 0L, idleMsg);
                    return SyncResult.ok(ActionType.UP_TO_DATE, 0L, 0, localCounts, idleMsg);
                }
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
                syncLocalGitWorkspaceBaselineIfPossible(cfg, remoteRev, cfg.resolveCommitMessage(remoteRev));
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
                SyncPlainSnapshot remoteSnapshot = decryptAndParseRemote(remoteEnv, masterPassword, cfg);
                return applySnapshotAndPersistCursor(appConfig, cfg, remoteSnapshot, remoteRev,
                        ImportStrategy.OVERWRITE, ActionType.PULLED);
            }

            // 3. 本地已修改、远端未变 -> 允许静默上传时递增版本号加密推送，否则留给用户在 Commit 面板手动提交
            if (!localUnchanged && remoteUnchanged) {
                if (!allowSilentUpload) {
                    syncLocalGitWorkspaceBaselineIfPossible(cfg, remoteRev, "");
                    String pendingMsg = "本地存在未提交变更，请在 Commit 面板手动提交并推送";
                    updateStatus(SyncStatus.IDLE, remoteRev, pendingMsg);
                    return SyncResult.ok(ActionType.UP_TO_DATE, remoteRev, 0, localCounts, pendingMsg);
                }
                long nextRev = remoteRev + 1L;
                return performUploadAndPersist(appConfig, cfg, provider, localSnapshot, masterPassword,
                        nextRev, remoteRec.versionToken());
            }

            // 4. 双端均发生修改（或新设备本地已有存量数据首次接入已有云端库）-> 触发冲突消解
            SyncPlainSnapshot remoteSnapshot = decryptAndParseRemote(remoteEnv, masterPassword, cfg);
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
            ConflictResolution rawDecision = conflictResolver.apply(conflictInfo);
            ConflictResolution decision = rawDecision != null ? rawDecision : ConflictResolution.CANCEL;

            return switch (decision) {
                case USE_REMOTE -> applySnapshotAndPersistCursor(appConfig, cfg, remoteSnapshot, remoteRev,
                        ImportStrategy.OVERWRITE, ActionType.PULLED);
                case FORCE_LOCAL -> performUploadAndPersist(appConfig, cfg, provider, localSnapshot, masterPassword,
                        remoteRev + 1L, remoteRec.versionToken());
                case SMART_MERGE -> executeSmartMergeAndPush(appConfig, cfg, provider, remoteSnapshot, masterPassword,
                        remoteRev, remoteSha, remoteRec.versionToken());
                case CANCEL -> {
                    String conflictMsg = I18nUtils.getMessage(I18nKeys.CLOUD_SYNC_STATUS_CONFLICT, remoteRev);
                    updateStatus(SyncStatus.CONFLICT, remoteRev, conflictMsg);
                    yield SyncResult.cancelled(remoteRev);
                }
            };
        } catch (Exception e) {
            return handleSyncException(e);
        } finally {
            syncLock.unlock();
        }
    }

    @Override
    public CompletableFuture<SyncResult> syncSmartAsync(Function<SyncConflictInfo, ConflictResolution> conflictResolver) {
        return syncSmartAsync(conflictResolver, true);
    }

    @Override
    public CompletableFuture<SyncResult> syncSmartAsync(
            Function<SyncConflictInfo, ConflictResolution> conflictResolver, boolean allowSilentUpload) {
        return runWithBottomProgressBar(() -> syncSmart(conflictResolver, allowSilentUpload));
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

            healLocalRepositoriesFromGitVaultIfPossible(cfg);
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
                if (cfg.getProviderTypeEnum().isGitRepositoryMode()) {
                    ModularGitPullResult gitPull = syncModularGitRepositoryFromRemoteIfPossible(cfg, true);
                    if (gitPull.pulledFromRemote()) {
                        SyncPlainSnapshot pulledSnapshot = snapshotAssembler.buildLocalSnapshot(cfg);
                        Map<ConfigFileType, Integer> pulledCounts = snapshotAssembler.inspectRecordCounts(pulledSnapshot);
                        return finishModularGitPull(appConfig, cfg, pulledSnapshot.getCanonicalSha256(),
                                pulledCounts, gitPull.appliedFilesCount());
                    }
                }
                String emptyMsg = I18nUtils.getString(I18nKeys.CLOUD_SYNC_ERR_REMOTE_EMPTY);
                updateStatus(SyncStatus.IDLE, 0L, emptyMsg);
                return SyncResult.fail(emptyMsg);
            }

            RemoteVaultRecord rec = remoteOpt.get();
            persistResolvedLocationIfNeeded(appConfig, cfg, rec.resolvedLocationId());

            SyncVaultEnvelope remoteEnv = rec.envelope();
            long remoteRev = Math.max(1L, remoteEnv.getRevision());
            SyncPlainSnapshot remoteSnapshot = decryptAndParseRemote(remoteEnv, masterPassword, cfg);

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
        return runWithBottomProgressBar(() -> pullNow(strategy));
    }

    /**
     * 在虚拟线程中执行拉取/同步任务，并统一广播底部状态栏 {@link GitTaskProgressEvent}（与 Git Update 效果一致），
     * 保证无论成功、异常还是用户点击取消按钮均严格成对结束进度胶囊。
     */
    private <T> CompletableFuture<T> runWithBottomProgressBar(Supplier<T> task) {
        AtomicBoolean finished = new AtomicBoolean(false);
        AtomicReference<CompletableFuture<T>> futureRef =
                new AtomicReference<>();
        Runnable finishOnce = () -> {
            if (finished.compareAndSet(false, true)) {
                eventBusManager.doPost(GitTaskProgressEvent.finish());
            }
        };
        eventBusManager.doPost(GitTaskProgressEvent.start("Updating branches...", () -> {
            CompletableFuture<T> f = futureRef.get();
            if (f != null) {
                f.cancel(true);
            }
            finishOnce.run();
        }));
        CompletableFuture<T> future = CompletableFuture.supplyAsync(() -> {
            try {
                return task.get();
            } finally {
                finishOnce.run();
            }
        }, AppExecutors.virtualExecutor());
        futureRef.set(future);
        future.whenComplete((res, ex) -> finishOnce.run());
        return future;
    }

    @Override
    public SyncResult checkOrPullOnStartup() {
        AppConfig appConfig = configRepository.loadConfig();
        CloudSyncConfig cfg = appConfig.getCloudSync();
        if (!cfg.isEnabled() || !cfg.isSyncOnStartup() || !hasEffectiveMasterPassword(cfg)) {
            return SyncResult.ok(ActionType.UP_TO_DATE, cfg.getLastSyncedRevision(), 0, Map.of(), "");
        }
        syncLock.lock();
        try {
            CloudSyncProvider provider = resolveProvider(cfg);
            Optional<RemoteVaultRecord> remoteOpt = provider.fetchRemoteVault(cfg);
            if (remoteOpt.isEmpty()) {
                if (cfg.getProviderTypeEnum().isGitRepositoryMode()) {
                    ModularGitPullResult gitPull = syncModularGitRepositoryFromRemoteIfPossible(cfg, false);
                    if (gitPull.pulledFromRemote()) {
                        SyncPlainSnapshot pulledSnapshot = snapshotAssembler.buildLocalSnapshot(cfg);
                        Map<ConfigFileType, Integer> pulledCounts = snapshotAssembler.inspectRecordCounts(pulledSnapshot);
                        return finishModularGitPull(appConfig, cfg, pulledSnapshot.getCanonicalSha256(),
                                pulledCounts, gitPull.appliedFilesCount());
                    }
                }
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
                syncLocalGitWorkspaceBaselineIfPossible(cfg, remoteRev, cfg.resolveCommitMessage(remoteRev));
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
                SyncPlainSnapshot remoteSnapshot = decryptAndParseRemote(env, masterPwd, cfg);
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
        syncLocalGitWorkspaceBaselineIfPossible(cfg, targetRevision, cfg.resolveCommitMessage(targetRevision));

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

        // 若拉取的保险箱因跨机重装 .master.key 重置导致部分密码为空，或保险箱为空而 Git 历史中含有完整会话，自动自愈补齐
        healLocalRepositoriesFromGitVaultIfPossible(cfg);

        // 应用完成后重新计算本机规范化摘要，作为下次三路对比的基准
        String syncedLocalSha = snapshotAssembler.buildLocalSnapshot(cfg).getCanonicalSha256();
        String nowStr = LocalDateTime.now().format(DISPLAY_TIME_FMT);
        persistSyncCursor(appConfig, cfg, remoteRevision, syncedLocalSha, nowStr);
        syncLocalGitWorkspaceBaselineIfPossible(cfg, remoteRevision, cfg.resolveCommitMessage(remoteRevision));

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
        syncLocalGitWorkspaceBaselineIfPossible(cfg, finalRev, cfg.resolveCommitMessage(finalRev));

        Map<ConfigFileType, Integer> counts = snapshotAssembler.inspectRecordCounts(mergedSnapshot);
        String msg = I18nUtils.getMessage(I18nKeys.CLOUD_SYNC_TOAST_MERGED, finalRev);
        updateStatus(SyncStatus.UP_TO_DATE, finalRev,
                I18nUtils.getMessage(I18nKeys.CLOUD_SYNC_STATUS_UP_TO_DATE, finalRev, nowStr));
        return SyncResult.ok(ActionType.MERGED, finalRev, counts.size(), counts, msg);
    }

    /**
     * 当无服务器云同步（包括 GitHub/Gitee 私有仓库 REST API、Gist、WebDAV、本地云盘或原生 Git）完成同步后，
     * 自动将最新配置落盘至本地 Git 工作区目录（直接对齐应用数据根目录 {@code APP_DATA_DIR}）并在配置的目标分支（如 {@code main}）上生成基线提交。
     * <p>
     * 这样在用户从设置页「智能同步」回到主窗口「Git Log &amp; Commit」视图时：
     * <ul>
     *   <li>本地分支 {@code refs/heads/main} 已真实存在，彻底杜绝空仓库 {@code error: pathspec 'main' did not match any file(s) known to git} 报错；</li>
     *   <li>左侧 {@code Commit} 面板的未提交变更列表自动收敛为干净状态（0 files）；</li>
     *   <li>底部 {@code Git Log} 面板可立即展示对应的版本提交历史。</li>
     * </ul>
     */
    private void healLocalRepositoriesFromGitVaultIfPossible(CloudSyncConfig cfg) {
        syncModularGitRepositoryFromRemoteIfPossible(cfg, false);
    }

    /**
     * 现代模块化 Git 仓库同步引擎：
     * 针对已废弃单体 {@code bovinishell-vault.json}、改为按模块存储独立 JSON 文件（sessions / projects / commands / keys / playbooks）的远程仓库，
     * 自动执行 {@code ensureRepository -> fetch -> align/pull -> applyWorkingTreeFilesToRepositories}，
     * 并在应用完仓储后广播 {@link LocalDataSavedEvent} 与刷新 {@link PlaybookRepository} 缓存，
     * 确保首次在 Windows/新设备配置 Git 同步后所有面板立即展示拉取到的最新数据。
     */
    private ModularGitPullResult syncModularGitRepositoryFromRemoteIfPossible(
            CloudSyncConfig cfg, boolean forcePullWhenHasCommits) {
        if (cfg == null) {
            return ModularGitPullResult.NONE;
        }
        String rawLocalDir = cfg.getGitLocalRepoDir();
        if (AppConstants.isUnitTestEnvironment()
                && (rawLocalDir.isBlank() || AppConstants.DEFAULT_GIT_LOCAL_REPO_DIR.equals(rawLocalDir))) {
            return ModularGitPullResult.NONE;
        }
        boolean pulledFromRemote = false;
        int appliedFilesCount = 0;
        try {
            File repoDir = new File(rawLocalDir);
            String gitPath = gitEnvironmentService.detectGitExecutable(cfg.getGitExecutablePath());
            String remoteUrl = cfg.getEffectiveGitRemoteUrl();
            String branch = cfg.getRepoBranch().isBlank() ? AppConstants.DEFAULT_CLOUD_SYNC_BRANCH : cfg.getRepoBranch();
            // 若显式配置了本地回环 customApiBaseUrl（如离线/Mock REST 网关）且未配置真实 gitRemoteUrl，
            // 则跳过对公网默认域名的 git fetch，避免触发外网探测与凭据管理器阻塞
            boolean isLoopbackCustomApiWithoutExplicitGitRemote = cfg.getRawGitRemoteUrl().isBlank()
                    && isLoopbackUrl(cfg.getCustomApiBaseUrl());
            if (!gitPath.isBlank() && !remoteUrl.isBlank() && !isLoopbackCustomApiWithoutExplicitGitRemote) {
                gitEnvironmentService.ensureRepository(gitPath, repoDir, remoteUrl, branch);
                String remoteRef = "origin/" + branch;
                if (!gitEnvironmentService.hasAnyCommits(gitPath, repoDir)) {
                    GitEnvironmentService.GitExecResult fetchRes = gitEnvironmentService.fetch(gitPath, repoDir);
                    if (fetchRes.isSuccess() && gitEnvironmentService.hasRemoteBranchRef(gitPath, repoDir, remoteRef)) {
                        boolean localEmpty = snapshotAssembler.isEffectivelyEmptySnapshot(snapshotAssembler.buildLocalSnapshot(cfg));
                        if (localEmpty || forcePullWhenHasCommits) {
                            GitEnvironmentService.GitExecResult alignRes =
                                    gitEnvironmentService.alignUnbornBranchToRemote(gitPath, repoDir, branch, remoteRef);
                            if (alignRes.isSuccess()) {
                                appliedFilesCount = applyPulledModularFilesAndNotify(repoDir);
                                pulledFromRemote = true;
                            }
                        } else {
                            gitEnvironmentService.attachUnbornBranchToRemotePreservingWorkingTree(
                                    gitPath, repoDir, branch, remoteRef);
                        }
                    }
                } else if (forcePullWhenHasCommits) {
                    if (gitEnvironmentService.isRebaseInProgress(repoDir)) {
                        gitEnvironmentService.abortRebase(gitPath, repoDir);
                    }
                    GitEnvironmentService.GitExecResult fetchRes = gitEnvironmentService.fetch(gitPath, repoDir);
                    if (fetchRes.isSuccess() && gitEnvironmentService.hasRemoteBranchRef(gitPath, repoDir, remoteRef)) {
                        GitEnvironmentService.GitExecResult pullRes =
                                gitEnvironmentService.pullRebase(gitPath, repoDir, branch);
                        if (pullRes.isSuccess()) {
                            appliedFilesCount = applyPulledModularFilesAndNotify(repoDir);
                            pulledFromRemote = true;
                        }
                    }
                }
            }
            if (repoDir.isDirectory()) {
                snapshotAssembler.healRepositoriesFromGitVaultIfNeeded(repoDir);
            }
        } catch (Exception e) {
            log.debug("从本地 Git 仓库历史自愈凭据或拉取模块化配置异常: {}", e.getMessage());
        }
        return new ModularGitPullResult(pulledFromRemote, appliedFilesCount);
    }

    private int applyPulledModularFilesAndNotify(File repoDir) {
        int existingCount = 0;
        for (String relPath : MODULAR_GIT_SYNC_FILES) {
            if (new File(repoDir, relPath).isFile()) {
                existingCount++;
            }
        }
        applyingRemoteSnapshot.set(true);
        try {
            snapshotAssembler.applyWorkingTreeFilesToRepositories(repoDir, MODULAR_GIT_SYNC_FILES);
            reloadPlaybookRepositorySafely();
        } finally {
            applyingRemoteSnapshot.set(false);
        }
        eventBusManager.doPost(new LocalDataSavedEvent("GitSync"));
        return Math.max(1, existingCount);
    }

    private static void reloadPlaybookRepositorySafely() {
        try {
            PlaybookRepository playbookRepo = AppContext.getService(PlaybookRepository.class);
            if (playbookRepo != null) {
                playbookRepo.reload();
            }
        } catch (Throwable t) {
            log.trace("刷新 PlaybookRepository 缓存跳过: {}", t.getMessage());
        }
    }

    private SyncResult finishModularGitPull(AppConfig appConfig,
                                            CloudSyncConfig cfg,
                                            String localSha,
                                            Map<ConfigFileType, Integer> localCounts,
                                            int appliedFilesCount) {
        long targetRev = Math.max(1L, cfg.getLastSyncedRevision() + 1L);
        String nowStr = LocalDateTime.now().format(DISPLAY_TIME_FMT);
        persistSyncCursor(appConfig, cfg, targetRev, localSha, nowStr);
        syncLocalGitWorkspaceBaselineIfPossible(cfg, targetRev, "");

        String toastMsg = I18nUtils.getMessage(I18nKeys.CLOUD_SYNC_TOAST_PULLED, appliedFilesCount, targetRev);
        updateStatus(SyncStatus.UP_TO_DATE, targetRev,
                I18nUtils.getMessage(I18nKeys.CLOUD_SYNC_STATUS_UP_TO_DATE, targetRev, nowStr));
        return SyncResult.ok(ActionType.PULLED, targetRev, appliedFilesCount, localCounts, toastMsg);
    }

    private static boolean isLoopbackUrl(String url) {
        if (url == null || url.isBlank()) {
            return false;
        }
        String lower = url.trim().toLowerCase(Locale.ROOT);
        return lower.startsWith("http://127.0.0.1")
                || lower.startsWith("https://127.0.0.1")
                || lower.startsWith("http://localhost")
                || lower.startsWith("https://localhost")
                || lower.startsWith("http://[::1]")
                || lower.startsWith("https://[::1]");
    }

    private void syncLocalGitWorkspaceBaselineIfPossible(CloudSyncConfig cfg, long revision, String commitMessage) {
        if (cfg == null) {
            return;
        }
        String rawLocalDir = cfg.getGitLocalRepoDir();
        if (AppConstants.isUnitTestEnvironment()
                && (rawLocalDir.isBlank() || AppConstants.DEFAULT_GIT_LOCAL_REPO_DIR.equals(rawLocalDir))) {
            // 单元测试沙箱隔离：若测试未显式指定临时 Git 工作区目录，不触碰宿主机的 APP_DATA_DIR 真实目录
            return;
        }
        try {
            String gitPath = gitEnvironmentService.detectGitExecutable(cfg.getGitExecutablePath());
            if (gitPath.isBlank()) {
                return;
            }
            File repoDir = new File(cfg.getGitLocalRepoDir());
            String branch = cfg.getRepoBranch().isBlank() ? AppConstants.DEFAULT_CLOUD_SYNC_BRANCH : cfg.getRepoBranch();
            String remoteUrl = cfg.getEffectiveGitRemoteUrl();

            gitEnvironmentService.ensureRepository(gitPath, repoDir, remoteUrl, branch);
            GitEnvironmentService.GitExecResult curBranchRes =
                    gitEnvironmentService.execGit(gitPath, repoDir, List.of("branch", "--show-current"), 3);
            String currentBranch = curBranchRes.isSuccess() ? curBranchRes.stdout().trim() : "";
            if (!branch.equals(currentBranch) || !gitEnvironmentService.hasLocalBranchRef(gitPath, repoDir, branch)) {
                gitEnvironmentService.checkoutBranch(gitPath, repoDir, branch, false);
            }
            snapshotAssembler.healRepositoriesFromGitVaultIfNeeded(repoDir);
            snapshotAssembler.syncWorkingTreeFromRepositories(repoDir, cfg);
            // 不再静默自动执行 git commit：所有提交与推送操作均统一交由用户在左侧 Commit / 底部 Git Log 面板中显式触发，
            // 避免在拉取或 UP_TO_DATE 检查时于本地分支上多出重复的 chore(sync) 提交。
        } catch (Exception e) {
            log.debug("同步本地 Git 工作区文件异常: {}", e.getMessage());
        }
    }

    private SyncPlainSnapshot decryptAndParseRemote(SyncVaultEnvelope envelope,
                                                    char[] masterPassword,
                                                    CloudSyncConfig cfg) {
        try {
            String plainJson = SyncVaultCrypto.open(envelope, masterPassword);
            return snapshotAssembler.fromJsonAndVerify(plainJson, envelope.getPlainSha256());
        } catch (ServerException e) {
            if (cfg != null && cfg.getProviderTypeEnum().isGitRepositoryMode()) {
                char[] defaultKey = DEFAULT_GIT_REPO_VAULT_SECRET.toCharArray();
                if (!Arrays.equals(masterPassword, defaultKey)) {
                    try {
                        String plainJson = SyncVaultCrypto.open(envelope, defaultKey);
                        return snapshotAssembler.fromJsonAndVerify(plainJson, envelope.getPlainSha256());
                    } catch (Exception ignored) {
                        // 回退至 Git 仓库模块化配置文件恢复快照
                    }
                }
                log.info("Git 仓库模式下远端旧版加密信封主密码不匹配，自动从 Git 仓库模块化配置文件恢复快照");
                healLocalRepositoriesFromGitVaultIfPossible(cfg);
                return snapshotAssembler.buildLocalSnapshot(cfg);
            }
            throw e;
        }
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
        cfg.setEnabled(true);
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

    private static boolean hasEffectiveMasterPassword(CloudSyncConfig cfg) {
        if (cfg == null) {
            return false;
        }
        return cfg.getProviderTypeEnum().isGitRepositoryMode() || !cfg.getMasterPasswordPlain().isBlank();
    }

    private static char[] requireMasterPassword(CloudSyncConfig cfg) {
        String pwd = cfg != null ? cfg.getMasterPasswordPlain() : "";
        if (!pwd.isBlank()) {
            return pwd.toCharArray();
        }
        if (cfg != null && cfg.getProviderTypeEnum().isGitRepositoryMode()) {
            return DEFAULT_GIT_REPO_VAULT_SECRET.toCharArray();
        }
        throw new ServerException(ErrorCode.SERVER_CLOUD_SYNC_ERROR,
                I18nUtils.getString(I18nKeys.CLOUD_SYNC_ERR_MASTER_PASSWORD_EMPTY));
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
            AppConfig appConfig = configRepository.loadConfig();
            CloudSyncConfig cfg = appConfig.getCloudSync();
            if (!cfg.isEnabled() && cfg.isConfigured() && cfg.getLastSyncedRevision() > 0) {
                cfg.setEnabled(true);
                configRepository.saveConfig(appConfig);
            }
            if (!cfg.isEnabled() && !cfg.isConfigured()) {
                currentStatus = SyncStatus.DISABLED;
                lastStatusMessage = I18nUtils.getString(I18nKeys.CLOUD_SYNC_STATUS_DISABLED);
            } else if (cfg.getLastSyncedRevision() > 0) {
                currentStatus = SyncStatus.UP_TO_DATE;
                lastStatusMessage = I18nUtils.getMessage(I18nKeys.CLOUD_SYNC_STATUS_UP_TO_DATE,
                        cfg.getLastSyncedRevision(), cfg.getLastSyncedAt());
            } else if (cfg.isEnabled() || cfg.isConfigured()) {
                currentStatus = SyncStatus.IDLE;
                lastStatusMessage = I18nUtils.getString(I18nKeys.CLOUD_SYNC_STATUS_IDLE);
            } else {
                currentStatus = SyncStatus.DISABLED;
                lastStatusMessage = I18nUtils.getString(I18nKeys.CLOUD_SYNC_STATUS_DISABLED);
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
                    if (!cfg.isConfigured()) {
                        updateStatus(SyncStatus.DISABLED, cfg.getLastSyncedRevision(),
                                I18nUtils.getString(I18nKeys.CLOUD_SYNC_STATUS_DISABLED));
                    } else if (cfg.getLastSyncedRevision() > 0) {
                        updateStatus(SyncStatus.UP_TO_DATE, cfg.getLastSyncedRevision(),
                                I18nUtils.getMessage(I18nKeys.CLOUD_SYNC_STATUS_UP_TO_DATE,
                                        cfg.getLastSyncedRevision(), cfg.getLastSyncedAt()));
                    } else {
                        updateStatus(SyncStatus.IDLE, 0L, I18nUtils.getString(I18nKeys.CLOUD_SYNC_STATUS_IDLE));
                    }
                } else if (currentStatus == SyncStatus.DISABLED || currentStatus == SyncStatus.IDLE) {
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
            // 所有 Git 仓库模式（通用 Git + GitHub / Gitee / GitLab 私有仓库）的提交与推送
            // 统一由用户在 Commit / Git Log 面板手动控制，不在本地保存事件中静默自动推送生成 chore(sync) 提交
            if (!cfg.isEnabled() || !cfg.isAutoPushOnChange()
                    || cfg.getProviderTypeEnum().isGitRepositoryMode()
                    || !hasEffectiveMasterPassword(cfg)) {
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
