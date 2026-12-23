package com.jgl.bovinishell.sync.snapshot;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import com.google.gson.reflect.TypeToken;
import com.google.inject.Inject;
import com.google.inject.Singleton;
import com.google.inject.name.Named;
import com.jgl.bovinishell.config.AppConstants;
import com.jgl.bovinishell.config.CloudSyncConfig;
import com.jgl.bovinishell.config.KeyConfig;
import com.jgl.bovinishell.config.SessionConfig;
import com.jgl.bovinishell.core.AppContext;
import com.jgl.bovinishell.exception.ErrorCode;
import com.jgl.bovinishell.exception.ServerException;
import com.jgl.bovinishell.mcp.security.McpSecretRedactor;
import com.jgl.bovinishell.model.CommandCategory;
import com.jgl.bovinishell.rag.index.HybridRagQueryEngine;
import com.jgl.bovinishell.repository.CommandRepository;
import com.jgl.bovinishell.repository.HistoryRepository;
import com.jgl.bovinishell.repository.KeyRepository;
import com.jgl.bovinishell.repository.ProjectRepository;
import com.jgl.bovinishell.repository.SessionRepository;
import com.jgl.bovinishell.service.ConfigImportExportService;
import com.jgl.bovinishell.service.ConfigImportExportService.ConfigFileType;
import com.jgl.bovinishell.service.ConfigImportExportService.ImportResult;
import com.jgl.bovinishell.service.ConfigImportExportService.ImportStrategy;
import com.jgl.bovinishell.sync.crypto.SyncVaultCrypto;
import com.jgl.bovinishell.sync.git.GitEnvironmentService;
import com.jgl.bovinishell.sync.model.SyncPlainSnapshot;
import com.jgl.bovinishell.sync.model.SyncPlainSnapshot.SyncedKeyBlob;
import com.jgl.bovinishell.utils.PasswordCrypto;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.io.File;
import java.io.FileOutputStream;
import java.lang.reflect.Modifier;
import java.nio.charset.StandardCharsets;
import java.nio.file.FileSystems;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.nio.file.attribute.PosixFilePermission;
import java.nio.file.attribute.PosixFilePermissions;
import java.time.Instant;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Base64;
import java.util.Comparator;
import java.util.EnumMap;
import java.util.EnumSet;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.TreeMap;
import java.util.UUID;
import java.util.concurrent.locks.ReentrantLock;
import java.util.stream.Stream;
import java.util.zip.ZipEntry;
import java.util.zip.ZipOutputStream;

/**
 * 云同步快照组装、跨平台密钥落盘重映射与本地安全还原点管理组件。
 * <p>
 * 核心职责：
 * <ol>
 *   <li>收集选中的核心仓储配置，按需将 SSH 私钥文件及公钥伴生文件打包进加密快照；</li>
 *   <li>计算跨操作系统路径无关的确定性 {@code canonicalSha256} 指纹，避免 Mac 与 Windows 路径差异引发伪冲突；</li>
 *   <li>在应用远端快照前自动生成本地安全还原点 ZIP（保留最近 N 份）；</li>
 *   <li>在异机恢复时自动将缺失的私钥落地至受管目录 {@code synced-keys}（设置 0600 严格权限），并自动重映射会话与密钥路径。</li>
 * </ol>
 */
@Singleton
public class SyncSnapshotAssembler {
    private static final Logger log = LoggerFactory.getLogger(SyncSnapshotAssembler.class);

    private static final String SYNCED_KEYS_DIR_NAME = "synced-keys";
    private static final String SYNC_BACKUPS_DIR_NAME = "sync-backups";
    private static final String VAULT_KEY_URI_PREFIX = "vault-key://";
    private static final int MAX_PUBLIC_KEY_BYTES = 32_768;
    private static final DateTimeFormatter BACKUP_TS_FMT = DateTimeFormatter.ofPattern("yyyyMMdd-HHmmss-SSS");

    private final CommandRepository commandRepository;
    private final HistoryRepository historyRepository;
    private final KeyRepository keyRepository;
    private final ProjectRepository projectRepository;
    private final SessionRepository sessionRepository;
    private final ConfigImportExportService importExportService;
    private final String baseDir;
    private final Gson gson;
    private final Gson canonicalGson;
    private final ReentrantLock workingTreeLock = new ReentrantLock();

    @Inject
    public SyncSnapshotAssembler(CommandRepository commandRepository,
                                 HistoryRepository historyRepository,
                                 KeyRepository keyRepository,
                                 ProjectRepository projectRepository,
                                 SessionRepository sessionRepository,
                                 ConfigImportExportService importExportService,
                                 @Named("app.data.dir") String baseDir) {
        this.commandRepository = commandRepository;
        this.historyRepository = historyRepository;
        this.keyRepository = keyRepository;
        this.projectRepository = projectRepository;
        this.sessionRepository = sessionRepository;
        this.importExportService = importExportService;
        this.baseDir = (baseDir != null && !baseDir.isBlank()) ? baseDir : AppConstants.APP_DATA_DIR;
        this.gson = new GsonBuilder()
                .disableHtmlEscaping()
                .excludeFieldsWithModifiers(Modifier.TRANSIENT, Modifier.STATIC)
                .create();
        this.canonicalGson = new GsonBuilder()
                .disableHtmlEscaping()
                .excludeFieldsWithModifiers(Modifier.TRANSIENT, Modifier.STATIC)
                .create();
    }

    /**
     * 根据当前云同步配置组装本机明文业务快照（含跨平台规范化摘要计算）。
     *
     * @param syncConfig 云同步配置
     * @return 组装完成的 SyncPlainSnapshot 实例
     */
    public SyncPlainSnapshot buildLocalSnapshot(CloudSyncConfig syncConfig) {
        CloudSyncConfig cfg = syncConfig != null ? syncConfig : new CloudSyncConfig();
        Set<ConfigFileType> selectedTypes = cfg.getSelectedConfigTypes();

        SyncPlainSnapshot snapshot = new SyncPlainSnapshot();
        snapshot.setExportedAt(Instant.now().toString());
        snapshot.setDeviceName(cfg.getDeviceName());

        List<KeyConfig> allKeys = selectedTypes.contains(ConfigFileType.KEYS)
                ? keyRepository.findAll() : List.of();
        List<SessionConfig> allSessions = selectedTypes.contains(ConfigFileType.SESSIONS)
                ? sessionRepository.findAll() : List.of();

        // 1. 若启用私钥文件打包，收集所有引用的本地私钥与伴生公钥
        Map<String, SyncedKeyBlob> blobById = new LinkedHashMap<>();
        Map<String, String> pathToKeyId = new LinkedHashMap<>();
        if (cfg.isSyncKeys() && cfg.isIncludePrivateKeyFiles()) {
            for (KeyConfig key : allKeys) {
                if (key != null && key.getPath() != null && !key.getPath().isBlank()) {
                    collectKeyBlobIfReadable(key.getPath(), key.getName(), blobById, pathToKeyId);
                }
            }
            for (SessionConfig session : allSessions) {
                if (session != null && session.getPrivateKeyPath() != null && !session.getPrivateKeyPath().isBlank()) {
                    collectKeyBlobIfReadable(session.getPrivateKeyPath(), session.getName(), blobById, pathToKeyId);
                }
            }
        }
        snapshot.setKeyBlobs(new ArrayList<>(blobById.values()));
        snapshot.setPathToKeyIdMap(pathToKeyId);

        // 2. 序列化选中的各仓储配置 JSON
        Map<String, String> files = new LinkedHashMap<>();
        for (ConfigFileType type : selectedTypes) {
            String json = switch (type) {
                case COMMANDS -> gson.toJson(commandRepository.findAll());
                case HISTORY -> gson.toJson(historyRepository.loadHistory());
                case KEYS -> gson.toJson(allKeys);
                case PROJECTS -> gson.toJson(projectRepository.findAll());
                case SESSIONS -> {
                    List<SessionConfig> encryptedSessions = new ArrayList<>(allSessions.size());
                    for (SessionConfig s : allSessions) {
                        if (s == null) {
                            continue;
                        }
                        SessionConfig copy = s.copy();
                        copy.setRawPassword(PasswordCrypto.encryptWithLegacyKey(copy.getPassword()));
                        copy.setRawPrivateKeyPassphrase(PasswordCrypto.encryptWithLegacyKey(copy.getPrivateKeyPassphrase()));
                        copy.setRawHost(PasswordCrypto.encryptWithLegacyKey(copy.getHost()));
                        copy.setRawUsername(PasswordCrypto.encryptWithLegacyKey(copy.getUsername()));
                        copy.setRawPort(PasswordCrypto.encryptWithLegacyKey(String.valueOf(copy.getPort())));
                        encryptedSessions.add(copy);
                    }
                    yield gson.toJson(encryptedSessions);
                }
            };
            files.put(type.getFileName(), json);
        }
        snapshot.setConfigFiles(files);
        snapshot.setRunbookFiles(collectLocalRunbooks());

        // 3. 计算跨平台路径无关的确定性内容指纹
        snapshot.setCanonicalSha256(computeCanonicalSha256(snapshot));
        return snapshot;
    }

    private Map<String, String> collectLocalRunbooks() {
        Map<String, String> runbooks = new LinkedHashMap<>();
        Path runbooksRoot = Path.of(baseDir, "runbooks").toAbsolutePath().normalize();
        if (!Files.isDirectory(runbooksRoot)) {
            return runbooks;
        }
        try (Stream<Path> walk = Files.walk(runbooksRoot, 3)) {
            List<Path> mdFiles = walk.filter(Files::isRegularFile)
                    .filter(p -> {
                        String fn = p.getFileName().toString().toLowerCase();
                        return !fn.startsWith(".") && (fn.endsWith(".md") || fn.endsWith(".txt"));
                    })
                    .sorted()
                    .toList();
            int count = 0;
            for (Path file : mdFiles) {
                if (count >= 100) {
                    break;
                }
                long len = Files.size(file);
                if (len <= 0 || len > 256 * 1024L) {
                    continue;
                }
                String relPath = runbooksRoot.relativize(file).toString().replace('\\', '/');
                String redacted = McpSecretRedactor.redact(Files.readString(file, StandardCharsets.UTF_8));
                runbooks.put(relPath, redacted);
                count++;
            }
        } catch (Exception e) {
            log.debug("Collecting runbooks for Cloud Sync skipped: {}", e.getMessage());
        }
        return runbooks;
    }

    private void materializeRunbooksFromSnapshot(Map<String, String> runbookFiles) {
        if (runbookFiles == null || runbookFiles.isEmpty()) {
            return;
        }
        Path runbooksRoot = Path.of(baseDir, "runbooks").toAbsolutePath().normalize();
        try {
            Files.createDirectories(runbooksRoot);
            for (Map.Entry<String, String> entry : runbookFiles.entrySet()) {
                String rawRel = entry.getKey();
                String content = entry.getValue();
                if (rawRel == null || rawRel.isBlank() || content == null || rawRel.contains("\0")) {
                    continue;
                }
                String cleanRel = rawRel.replace('\\', '/').replaceAll("^/+", "");
                if (cleanRel.contains("..") || (!cleanRel.endsWith(".md") && !cleanRel.endsWith(".txt"))) {
                    log.warn("Rejected unsafe runbook sync entry path: {}", rawRel);
                    continue;
                }
                Path target = runbooksRoot.resolve(cleanRel).normalize();
                if (!target.startsWith(runbooksRoot)) {
                    log.warn("Rejected path-traversal runbook sync entry: {}", rawRel);
                    continue;
                }
                Path parent = target.getParent();
                if (parent != null) {
                    Files.createDirectories(parent);
                }
                Path tmp = target.resolveSibling("." + target.getFileName() + ".sync.tmp");
                Files.writeString(tmp, McpSecretRedactor.redact(content), StandardCharsets.UTF_8);
                try {
                    Files.move(tmp, target, StandardCopyOption.ATOMIC_MOVE, StandardCopyOption.REPLACE_EXISTING);
                } catch (Exception ex) {
                    Files.move(tmp, target, StandardCopyOption.REPLACE_EXISTING);
                }
            }
            if (!AppConstants.isUnitTestEnvironment()) {
                HybridRagQueryEngine engine = AppContext.getService(HybridRagQueryEngine.class);
                if (engine != null) {
                    engine.rebuildIndexAsync();
                }
            }
        } catch (Exception e) {
            log.warn("Materializing synced runbooks failed: {}", e.getMessage());
        }
    }

    /**
     * 将明文快照实体序列化为紧凑 JSON 字符串。
     *
     * @param snapshot 明文快照对象
     * @return JSON 字符串
     */
    public String toJson(SyncPlainSnapshot snapshot) {
        return gson.toJson(snapshot);
    }

    /**
     * 反序列化明文快照 JSON 并校验其规范化内容摘要是否与加密信封一致。
     *
     * @param plainJson               解密后的明文 JSON
     * @param expectedCanonicalSha256 信封头部声明的期望 SHA-256（为空时不强制比对）
     * @return 校验通过的 SyncPlainSnapshot 对象
     */
    public SyncPlainSnapshot fromJsonAndVerify(String plainJson, String expectedCanonicalSha256) {
        try {
            SyncPlainSnapshot snapshot = gson.fromJson(plainJson, SyncPlainSnapshot.class);
            if (snapshot == null) {
                throw new ServerException(ErrorCode.SERVER_CLOUD_SYNC_ERROR, "云端同步快照反序列化结果为空");
            }
            String computed = computeCanonicalSha256(snapshot);
            if (expectedCanonicalSha256 != null && !expectedCanonicalSha256.isBlank()
                    && !expectedCanonicalSha256.trim().equalsIgnoreCase(computed)) {
                throw new ServerException(ErrorCode.SERVER_CLOUD_SYNC_ERROR, "云端快照内容完整性校验失败（摘要不匹配）");
            }
            snapshot.setCanonicalSha256(computed);
            return snapshot;
        } catch (ServerException e) {
            throw e;
        } catch (Exception e) {
            throw new ServerException(ErrorCode.SERVER_CLOUD_SYNC_ERROR, "解析云端同步快照失败: " + e.getMessage(), e);
        }
    }

    /**
     * 统计快照内各配置模块的记录条数。
     *
     * @param snapshot 明文快照
     * @return 各模块记录条数映射
     */
    public Map<ConfigFileType, Integer> inspectRecordCounts(SyncPlainSnapshot snapshot) {
        Map<ConfigFileType, Integer> counts = new EnumMap<>(ConfigFileType.class);
        if (snapshot == null || snapshot.getConfigFiles() == null) {
            return counts;
        }
        for (Map.Entry<String, String> entry : snapshot.getConfigFiles().entrySet()) {
            ConfigFileType type = ConfigFileType.fromFileName(entry.getKey());
            if (type == null || entry.getValue() == null) {
                continue;
            }
            counts.put(type, countRecordsInJson(type, entry.getValue()));
        }
        return counts;
    }

    /**
     * 判断给定快照是否等效为空白初始工作区（即所有业务条目为空，且项目分组仅含兜底默认分类或为空）。
     *
     * @param snapshot 待检查的明文快照
     * @return 若不含任何用户有效数据则返回 true
     */
    public boolean isEffectivelyEmptySnapshot(SyncPlainSnapshot snapshot) {
        Map<ConfigFileType, Integer> counts = inspectRecordCounts(snapshot);
        for (Map.Entry<ConfigFileType, Integer> entry : counts.entrySet()) {
            ConfigFileType type = entry.getKey();
            int count = entry.getValue() != null ? entry.getValue() : 0;
            if (count == 0) {
                continue;
            }
            if (type == ConfigFileType.COMMANDS) {
                String rawCommands = snapshot.getConfigFiles().get(ConfigFileType.COMMANDS.getFileName());
                if (isDefaultTemplateCommands(rawCommands)) {
                    continue;
                }
                List<CommandCategory> cats = gson.fromJson(rawCommands, new TypeToken<List<CommandCategory>>() {
                }.getType());
                boolean hasUserCmdOrCat = false;
                if (cats != null) {
                    for (CommandCategory cat : cats) {
                        if (cat == null) {
                            continue;
                        }
                        if (cat.getCommands() != null && !cat.getCommands().isEmpty()) {
                            hasUserCmdOrCat = true;
                            break;
                        }
                        if (cat.getName() != null && !AppConstants.DEFAULT_FOLDER.equalsIgnoreCase(cat.getName().trim())) {
                            hasUserCmdOrCat = true;
                            break;
                        }
                    }
                }
                if (!hasUserCmdOrCat) {
                    continue;
                }
            }
            if (type == ConfigFileType.PROJECTS && count == 1) {
                String rawProjects = snapshot.getConfigFiles().get(ConfigFileType.PROJECTS.getFileName());
                List<String> parsed = gson.fromJson(rawProjects, new TypeToken<List<String>>() {
                }.getType());
                if (parsed != null && parsed.size() == 1
                        && AppConstants.DEFAULT_FOLDER.equalsIgnoreCase(parsed.get(0).trim())) {
                    continue;
                }
            }
            return false;
        }
        return true;
    }

    private static volatile String cachedNormalizedDefaultCommandsJson;

    /**
     * 判断当前命令列表 JSON 是否与安装包内置初始模板 ({@code /json/command_management.json}) 完全一致。
     * <p>
     * 全新安装设备上 {@code JsonFileDataStorageService} 会自动释放内置示例命令，
     * 若未做模板识别，首次配置 Git 拉取时会误判本机已有用户数据而拒绝自动检出远端配置。
     */
    private boolean isDefaultTemplateCommands(String rawCommands) {
        if (rawCommands == null || rawCommands.isBlank()) {
            return true;
        }
        try {
            String templateNorm = getNormalizedDefaultCommandsJson();
            if (templateNorm == null || templateNorm.isBlank()) {
                return false;
            }
            List<CommandCategory> current = gson.fromJson(rawCommands, new TypeToken<List<CommandCategory>>() {
            }.getType());
            return templateNorm.equals(gson.toJson(current));
        } catch (Exception e) {
            return false;
        }
    }

    private String getNormalizedDefaultCommandsJson() {
        String cached = cachedNormalizedDefaultCommandsJson;
        if (cached != null) {
            return cached;
        }
        try (var in = SyncSnapshotAssembler.class.getResourceAsStream("/json/command_management.json")) {
            if (in == null) {
                cachedNormalizedDefaultCommandsJson = "";
                return "";
            }
            String templateRaw = new String(in.readAllBytes(), StandardCharsets.UTF_8);
            List<CommandCategory> parsed = gson.fromJson(templateRaw, new TypeToken<List<CommandCategory>>() {
            }.getType());
            String normalized = gson.toJson(parsed);
            cachedNormalizedDefaultCommandsJson = normalized != null ? normalized : "";
            return cachedNormalizedDefaultCommandsJson;
        } catch (Exception e) {
            return "";
        }
    }

    /**
     * 将远端解密后的快照安全应用至本机仓储（包含本地自动备份、跨平台私钥落盘与路径重映射）。
     *
     * @param snapshot     远端明文快照
     * @param strategy     导入合并策略（OVERWRITE 或 MERGE）
     * @param createBackup 是否在覆盖前自动生成本地安全还原点 ZIP
     * @return 导入执行结果
     */
    public ImportResult applyRemoteSnapshot(SyncPlainSnapshot snapshot, ImportStrategy strategy, boolean createBackup) {
        if (snapshot == null || snapshot.getConfigFiles().isEmpty()) {
            return ImportResult.fail("云端快照中不包含可恢复的配置项");
        }
        if (createBackup) {
            createPreSyncBackup();
        }

        // 1. 落盘受管私钥并构建 keyId -> 本机有效路径 映射表
        Map<String, String> keyIdToLocalPath = materializeKeyBlobs(snapshot.getKeyBlobs());
        Map<String, String> originalPathRemap = new LinkedHashMap<>();
        for (Map.Entry<String, String> entry : snapshot.getPathToKeyIdMap().entrySet()) {
            String localPath = keyIdToLocalPath.get(entry.getValue());
            if (localPath != null && !localPath.isBlank()) {
                originalPathRemap.put(entry.getKey(), localPath);
            }
        }

        // 2. 对 KEYS 与 SESSIONS 中的跨平台失效路径进行智能重映射
        Map<String, String> preparedFiles = new LinkedHashMap<>(snapshot.getConfigFiles());
        if (preparedFiles.containsKey(ConfigFileType.KEYS.getFileName()) && !originalPathRemap.isEmpty()) {
            preparedFiles.put(
                    ConfigFileType.KEYS.getFileName(),
                    remapKeysJson(preparedFiles.get(ConfigFileType.KEYS.getFileName()), originalPathRemap)
            );
        }
        if (preparedFiles.containsKey(ConfigFileType.SESSIONS.getFileName()) && !originalPathRemap.isEmpty()) {
            preparedFiles.put(
                    ConfigFileType.SESSIONS.getFileName(),
                    remapSessionsJson(preparedFiles.get(ConfigFileType.SESSIONS.getFileName()), originalPathRemap)
            );
        }

        // 3. 写入临时归档并复用 ConfigImportExportService 完成校验、合并落盘与事件广播
        Path tempZip = null;
        try {
            Path tempDir = Path.of(baseDir, SYNC_BACKUPS_DIR_NAME);
            Files.createDirectories(tempDir);
            tempZip = Files.createTempFile(tempDir, ".cloud-sync-apply-", ".zip");
            try (ZipOutputStream zos = new ZipOutputStream(new FileOutputStream(tempZip.toFile()), StandardCharsets.UTF_8)) {
                for (Map.Entry<String, String> entry : preparedFiles.entrySet()) {
                    ZipEntry zipEntry = new ZipEntry(entry.getKey());
                    zos.putNextEntry(zipEntry);
                    zos.write(entry.getValue().getBytes(StandardCharsets.UTF_8));
                    zos.closeEntry();
                }
                zos.finish();
            }
            ImportResult importResult = importExportService.importFromZip(tempZip.toFile(), strategy);
            materializeRunbooksFromSnapshot(snapshot.getRunbookFiles());
            return importResult;
        } catch (Exception e) {
            log.error("应用云端同步快照失败: {}", e.getMessage(), e);
            return ImportResult.fail(e.getMessage());
        } finally {
            if (tempZip != null) {
                try {
                    Files.deleteIfExists(tempZip);
                } catch (Exception e) {
                    log.debug("清理云同步临时归档失败: {}", e.getMessage());
                }
            }
        }
    }

    /**
     * 在本机 sync-backups 目录下生成一份当前全量配置的 ZIP 还原点，并自动清理超出保留上限的历史备份。
     *
     * @return 生成的备份文件（若当前仓储为空或备份失败可能返回 null）
     */
    public File createPreSyncBackup() {
        try {
            File backupDir = new File(baseDir, SYNC_BACKUPS_DIR_NAME);
            if (!backupDir.exists() && !backupDir.mkdirs()) {
                log.warn("无法创建云同步本地备份目录: {}", backupDir.getAbsolutePath());
                return null;
            }
            String fileName = "pre-sync-" + LocalDateTime.now().format(BACKUP_TS_FMT) + ".zip";
            File targetZip = new File(backupDir, fileName);
            ConfigImportExportService.ExportResult res =
                    importExportService.exportToZip(targetZip, EnumSet.allOf(ConfigFileType.class));
            if (res.isSuccess()) {
                pruneOldBackups(backupDir);
                return targetZip;
            }
        } catch (Exception e) {
            log.warn("生成云同步前本地备份快照异常: {}", e.getMessage());
        }
        return null;
    }

    /**
     * 按时间倒序列出本机所有可用的同步前安全还原点 ZIP 文件。
     *
     * @return 本地备份文件列表
     */
    public List<File> listLocalBackups() {
        File backupDir = new File(baseDir, SYNC_BACKUPS_DIR_NAME);
        if (!backupDir.isDirectory()) {
            return List.of();
        }
        File[] files = backupDir.listFiles((dir, name) -> name.startsWith("pre-sync-") && name.endsWith(".zip"));
        if (files == null || files.length == 0) {
            return List.of();
        }
        Arrays.sort(files, Comparator.comparingLong(File::lastModified).reversed());
        return List.of(files);
    }

    /**
     * 从指定的本地还原点 ZIP 恢复全量配置。
     *
     * @param backupZip 本地备份 ZIP 文件
     * @return 导入恢复结果
     */
    public ImportResult restoreFromLocalBackup(File backupZip) {
        return importExportService.importFromZip(backupZip, ImportStrategy.OVERWRITE);
    }

    /**
     * 计算与本地绝对路径和导出时间戳无关的规范化内容 SHA-256 指纹。
     * <p>
     * 注意：会话密码每次加密的随机 IV 不同，因此在计算规范化指纹时将密码还原为确定性明文摘要参与计算，
     * 同时将已打包私钥的本机路径归一化为 {@code vault-key://<sha256>}，确保跨 Mac/PC 同步后摘要严格一致。
     *
     * @param snapshot 明文快照对象
     * @return 64 位小写十六进制 SHA-256 字符串
     */
    public String computeCanonicalSha256(SyncPlainSnapshot snapshot) {
        if (snapshot == null) {
            return SyncVaultCrypto.sha256Hex(new byte[0]);
        }
        Map<String, String> pathMap = snapshot.getPathToKeyIdMap();
        TreeMap<String, String> sortedNormalizedFiles = new TreeMap<>();

        for (Map.Entry<String, String> entry : snapshot.getConfigFiles().entrySet()) {
            String fileName = entry.getKey();
            String rawJson = entry.getValue() != null ? entry.getValue() : "[]";
            ConfigFileType type = ConfigFileType.fromFileName(fileName);
            if (type == ConfigFileType.KEYS) {
                sortedNormalizedFiles.put(fileName, normalizeKeysForHash(rawJson, pathMap));
            } else if (type == ConfigFileType.SESSIONS) {
                sortedNormalizedFiles.put(fileName, normalizeSessionsForHash(rawJson, pathMap));
            } else {
                sortedNormalizedFiles.put(fileName, rawJson.trim());
            }
        }

        List<String> sortedKeyIds = new ArrayList<>();
        for (SyncedKeyBlob blob : snapshot.getKeyBlobs()) {
            if (blob != null && blob.getKeyId() != null) {
                sortedKeyIds.add(blob.getKeyId());
            }
        }
        sortedKeyIds.sort(Comparator.naturalOrder());

        StringBuilder canonicalBuilder = new StringBuilder(1024);
        for (Map.Entry<String, String> entry : sortedNormalizedFiles.entrySet()) {
            canonicalBuilder.append("FILE:").append(entry.getKey()).append('=').append(entry.getValue()).append('\n');
        }
        for (String keyId : sortedKeyIds) {
            canonicalBuilder.append("KEYBLOB:").append(keyId).append('\n');
        }
        if (!snapshot.getRunbookFiles().isEmpty()) {
            TreeMap<String, String> sortedRunbooks = new TreeMap<>(snapshot.getRunbookFiles());
            for (Map.Entry<String, String> rb : sortedRunbooks.entrySet()) {
                String normalizedBody = rb.getValue() != null ? rb.getValue().replace("\r\n", "\n").strip() : "";
                String rbSha = SyncVaultCrypto.sha256Hex(normalizedBody.getBytes(StandardCharsets.UTF_8));
                canonicalBuilder.append("RUNBOOK:").append(rb.getKey()).append('=').append(rbSha).append('\n');
            }
        }
        return SyncVaultCrypto.sha256Hex(canonicalBuilder.toString().getBytes(StandardCharsets.UTF_8));
    }

    private String normalizeKeysForHash(String keysJson, Map<String, String> pathToKeyId) {
        try {
            List<KeyConfig> keys = gson.fromJson(keysJson, new TypeToken<List<KeyConfig>>() {}.getType());
            if (keys == null) {
                return "[]";
            }
            for (KeyConfig k : keys) {
                if (k != null && k.getPath() != null) {
                    String keyId = resolveKeyIdForPath(k.getPath(), pathToKeyId);
                    if (keyId != null) {
                        k.setPath(VAULT_KEY_URI_PREFIX + keyId);
                    }
                }
            }
            keys.sort(Comparator.comparing(k -> k != null && k.getName() != null ? k.getName() : ""));
            return canonicalGson.toJson(keys);
        } catch (Exception e) {
            return keysJson.trim();
        }
    }

    private String normalizeSessionsForHash(String sessionsJson, Map<String, String> pathToKeyId) {
        try {
            List<SessionConfig> sessions = gson.fromJson(sessionsJson, new TypeToken<List<SessionConfig>>() {}.getType());
            if (sessions == null) {
                return "[]";
            }
            for (SessionConfig s : sessions) {
                if (s == null) {
                    continue;
                }
                // 还原可能加密的 host, username, port 到明文参与指纹计算
                s.setHost(s.getHost());
                s.setUsername(s.getUsername());
                s.setPort(s.getPort());
                if (s.getPassword() != null && PasswordCrypto.isEncrypted(s.getPassword())) {
                    PasswordCrypto.tryDecrypt(s.getPassword()).ifPresent(plainPwd ->
                            s.setPassword("PWD_SHA256:" + SyncVaultCrypto.sha256Hex(plainPwd.getBytes(StandardCharsets.UTF_8))));
                } else if (s.getPassword() != null && !s.getPassword().isEmpty()) {
                    s.setPassword("PWD_SHA256:" + SyncVaultCrypto.sha256Hex(s.getPassword().getBytes(StandardCharsets.UTF_8)));
                }
                String rawKeyPass = s.getRawPrivateKeyPassphrase();
                if (rawKeyPass != null && PasswordCrypto.isEncrypted(rawKeyPass)) {
                    PasswordCrypto.tryDecrypt(rawKeyPass).ifPresent(plainPass ->
                            s.setRawPrivateKeyPassphrase("PWD_SHA256:" + SyncVaultCrypto.sha256Hex(plainPass.getBytes(StandardCharsets.UTF_8))));
                } else if (rawKeyPass != null && !rawKeyPass.isEmpty()) {
                    s.setRawPrivateKeyPassphrase("PWD_SHA256:" + SyncVaultCrypto.sha256Hex(rawKeyPass.getBytes(StandardCharsets.UTF_8)));
                }
                if (s.getPrivateKeyPath() != null && !s.getPrivateKeyPath().isBlank()) {
                    String keyId = resolveKeyIdForPath(s.getPrivateKeyPath(), pathToKeyId);
                    if (keyId != null) {
                        s.setPrivateKeyPath(VAULT_KEY_URI_PREFIX + keyId);
                    }
                }
            }
            sessions.sort(Comparator.comparing(s -> s != null && s.getId() != null ? s.getId() : ""));
            return canonicalGson.toJson(sessions);
        } catch (Exception e) {
            return sessionsJson.trim();
        }
    }

    private String resolveKeyIdForPath(String rawPath, Map<String, String> pathToKeyId) {
        if (rawPath == null || rawPath.isBlank()) {
            return null;
        }
        if (pathToKeyId != null && pathToKeyId.containsKey(rawPath)) {
            return pathToKeyId.get(rawPath);
        }
        File localFile = resolveTildeFile(rawPath);
        if (localFile.isFile() && localFile.length() > 0 && localFile.length() <= AppConstants.CLOUD_SYNC_MAX_KEY_FILE_BYTES) {
            try {
                return SyncVaultCrypto.sha256Hex(Files.readAllBytes(localFile.toPath()));
            } catch (Exception e) {
                log.debug("读取私钥哈希失败 [{}]: {}", localFile.getPath(), e.getMessage());
                return null;
            }
        }
        return null;
    }

    private void collectKeyBlobIfReadable(String rawPath, String aliasHint,
                                          Map<String, SyncedKeyBlob> blobById,
                                          Map<String, String> pathToKeyId) {
        try {
            File keyFile = resolveTildeFile(rawPath);
            if (!keyFile.isFile() || !keyFile.canRead()) {
                return;
            }
            long len = keyFile.length();
            if (len <= 0 || len > AppConstants.CLOUD_SYNC_MAX_KEY_FILE_BYTES) {
                log.warn("跳过体积异常的私钥文件同步打包: {} ({} bytes)", rawPath, len);
                return;
            }
            byte[] privateBytes = Files.readAllBytes(keyFile.toPath());
            String keyId = SyncVaultCrypto.sha256Hex(privateBytes);
            pathToKeyId.put(rawPath, keyId);

            if (!blobById.containsKey(keyId)) {
                String pubBase64 = null;
                File pubFile = new File(keyFile.getAbsolutePath() + ".pub");
                if (pubFile.isFile() && pubFile.canRead() && pubFile.length() > 0 && pubFile.length() <= MAX_PUBLIC_KEY_BYTES) {
                    pubBase64 = Base64.getEncoder().encodeToString(Files.readAllBytes(pubFile.toPath()));
                }
                SyncedKeyBlob blob = new SyncedKeyBlob(
                        keyId,
                        aliasHint != null ? aliasHint : keyFile.getName(),
                        keyFile.getName(),
                        rawPath,
                        Base64.getEncoder().encodeToString(privateBytes),
                        pubBase64
                );
                blobById.put(keyId, blob);
            }
        } catch (Exception e) {
            log.warn("读取待同步私钥文件异常 [{}]: {}", rawPath, e.getMessage());
        }
    }

    private Map<String, String> materializeKeyBlobs(List<SyncedKeyBlob> blobs) {
        Map<String, String> keyIdToLocalPath = new LinkedHashMap<>();
        if (blobs == null || blobs.isEmpty()) {
            return keyIdToLocalPath;
        }
        File syncedKeysDir = new File(baseDir, SYNCED_KEYS_DIR_NAME);
        if (!syncedKeysDir.exists() && !syncedKeysDir.mkdirs()) {
            log.warn("无法创建受管同步密钥目录: {}", syncedKeysDir.getAbsolutePath());
            return keyIdToLocalPath;
        }

        for (SyncedKeyBlob blob : blobs) {
            if (blob == null || blob.getKeyId() == null || blob.getPrivateKeyBase64() == null) {
                continue;
            }
            try {
                byte[] privateBytes = Base64.getDecoder().decode(blob.getPrivateKeyBase64());
                String actualKeyId = SyncVaultCrypto.sha256Hex(privateBytes);
                if (!actualKeyId.equalsIgnoreCase(blob.getKeyId())) {
                    log.warn("跳过指纹不匹配的同步密钥载荷: {}", blob.getAliasName());
                    continue;
                }

                // 若来源原始路径在本机已存在且字节内容完全一致，直接沿用原路径，避免无谓重映射
                if (blob.getOriginalPath() != null && !blob.getOriginalPath().isBlank()) {
                    File origFile = resolveTildeFile(blob.getOriginalPath());
                    if (origFile.isFile() && origFile.canRead() && origFile.length() == privateBytes.length) {
                        String localSha = SyncVaultCrypto.sha256Hex(Files.readAllBytes(origFile.toPath()));
                        if (actualKeyId.equalsIgnoreCase(localSha)) {
                            keyIdToLocalPath.put(blob.getKeyId(), blob.getOriginalPath());
                            continue;
                        }
                    }
                }

                // 异机恢复：落盘到本机受管目录 synced-keys 并强制设置 0600 严格权限
                String baseName = sanitizeFileName(blob.getOriginalFileName() != null && !blob.getOriginalFileName().isBlank()
                        ? blob.getOriginalFileName() : blob.getAliasName());
                String shortHash = actualKeyId.substring(0, Math.min(8, actualKeyId.length()));
                File targetKeyFile = new File(syncedKeysDir, baseName + "-" + shortHash);
                Files.write(targetKeyFile.toPath(), privateBytes);
                applyStrictKeyFilePermissions(targetKeyFile.toPath());

                if (blob.getPublicKeyBase64() != null && !blob.getPublicKeyBase64().isBlank()) {
                    byte[] pubBytes = Base64.getDecoder().decode(blob.getPublicKeyBase64());
                    File targetPubFile = new File(targetKeyFile.getAbsolutePath() + ".pub");
                    Files.write(targetPubFile.toPath(), pubBytes);
                }

                keyIdToLocalPath.put(blob.getKeyId(), targetKeyFile.getAbsolutePath());
            } catch (Exception e) {
                log.warn("落盘同步私钥文件异常 [{}]: {}", blob.getAliasName(), e.getMessage());
            }
        }
        return keyIdToLocalPath;
    }

    private String remapKeysJson(String rawJson, Map<String, String> originalPathRemap) {
        try {
            List<KeyConfig> keys = gson.fromJson(rawJson, new TypeToken<List<KeyConfig>>() {}.getType());
            if (keys == null) {
                return rawJson;
            }
            for (KeyConfig key : keys) {
                if (key != null && key.getPath() != null && originalPathRemap.containsKey(key.getPath())) {
                    key.setPath(originalPathRemap.get(key.getPath()));
                }
            }
            return gson.toJson(keys);
        } catch (Exception e) {
            log.warn("重映射同步密钥路径失败: {}", e.getMessage());
            return rawJson;
        }
    }

    private String remapSessionsJson(String rawJson, Map<String, String> originalPathRemap) {
        try {
            List<SessionConfig> sessions = gson.fromJson(rawJson, new TypeToken<List<SessionConfig>>() {}.getType());
            if (sessions == null) {
                return rawJson;
            }
            for (SessionConfig session : sessions) {
                if (session != null && session.getPrivateKeyPath() != null
                        && originalPathRemap.containsKey(session.getPrivateKeyPath())) {
                    session.setPrivateKeyPath(originalPathRemap.get(session.getPrivateKeyPath()));
                }
            }
            return gson.toJson(sessions);
        } catch (Exception e) {
            log.warn("重映射同步会话私钥路径失败: {}", e.getMessage());
            return rawJson;
        }
    }

    private int countRecordsInJson(ConfigFileType type, String json) {
        try {
            return switch (type) {
                case COMMANDS -> {
                    List<CommandCategory> cats = gson.fromJson(json, new TypeToken<List<CommandCategory>>() {}.getType());
                    if (cats == null) {
                        yield 0;
                    }
                    int cmds = 0;
                    for (CommandCategory c : cats) {
                        if (c != null && c.getCommands() != null) {
                            cmds += c.getCommands().size();
                        }
                    }
                    yield cmds;
                }
                case HISTORY, PROJECTS -> {
                    List<Object> list = gson.fromJson(json, new TypeToken<List<Object>>() {}.getType());
                    yield list != null ? list.size() : 0;
                }
                case KEYS -> {
                    List<KeyConfig> list = gson.fromJson(json, new TypeToken<List<KeyConfig>>() {}.getType());
                    yield list != null ? list.size() : 0;
                }
                case SESSIONS -> {
                    List<SessionConfig> list = gson.fromJson(json, new TypeToken<List<SessionConfig>>() {}.getType());
                    yield list != null ? list.size() : 0;
                }
            };
        } catch (Exception e) {
            return 0;
        }
    }

    private void pruneOldBackups(File backupDir) {
        File[] files = backupDir.listFiles((dir, name) -> name.startsWith("pre-sync-") && name.endsWith(".zip"));
        if (files == null || files.length <= AppConstants.CLOUD_SYNC_MAX_LOCAL_BACKUPS) {
            return;
        }
        Arrays.sort(files, Comparator.comparingLong(File::lastModified).reversed());
        for (int i = AppConstants.CLOUD_SYNC_MAX_LOCAL_BACKUPS; i < files.length; i++) {
            if (!files[i].delete()) {
                log.debug("未能清理过期本地同步备份: {}", files[i].getAbsolutePath());
            }
        }
    }

    private static void applyStrictKeyFilePermissions(Path keyPath) {
        try {
            if (FileSystems.getDefault().supportedFileAttributeViews().contains("posix")) {
                Set<PosixFilePermission> perms = PosixFilePermissions.fromString("rw-------");
                Files.setPosixFilePermissions(keyPath, perms);
                return;
            }
        } catch (Exception e) {
            log.debug("设置 POSIX 0600 密钥权限降级: {}", e.getMessage());
        }
        File file = keyPath.toFile();
        file.setReadable(false, false);
        file.setReadable(true, true);
        file.setWritable(false, false);
        file.setWritable(true, true);
    }

    private static File resolveTildeFile(String rawPath) {
        String trimmed = rawPath.trim();
        if (trimmed.startsWith("~/") || trimmed.startsWith("~\\")) {
            return new File(System.getProperty("user.home", ""), trimmed.substring(2));
        }
        return new File(trimmed);
    }

    private static String sanitizeFileName(String raw) {
        if (raw == null || raw.isBlank()) {
            return "id_synced_key";
        }
        String sanitized = raw.trim().replaceAll("[^a-zA-Z0-9._-]", "_");
        return sanitized.isBlank() ? "id_synced_key" : sanitized;
    }

    /**
     * 将本机当前各配置仓储导出为格式化（Pretty-Printed）的独立 JSON 文件并同步写入 Git 工作区目录，
     * 从而支持 IDEA 风格的细粒度行级 Git Diff 与单文件勾选提交（敏感密码字段保持 AES-GCM 密文存储）。
     *
     * @param repoDir    本地 Git 仓库工作区目录
     * @param syncConfig 云同步配置
     */
    public void syncWorkingTreeFromRepositories(File repoDir, CloudSyncConfig syncConfig) {
        if (repoDir == null) {
            return;
        }
        if (!repoDir.exists() && !repoDir.mkdirs()) {
            return;
        }
        workingTreeLock.lock();
        try {
            doSyncWorkingTreeFromRepositories(repoDir, syncConfig);
        } finally {
            workingTreeLock.unlock();
        }
    }

    private void doSyncWorkingTreeFromRepositories(File repoDir, CloudSyncConfig syncConfig) {
        healRepositoriesFromGitVaultIfNeeded(repoDir);
        CloudSyncConfig cfg = syncConfig != null ? syncConfig : new CloudSyncConfig();
        Set<ConfigFileType> selectedTypes = cfg.getSelectedConfigTypes();
        Gson prettyGson = new GsonBuilder()
                .setPrettyPrinting()
                .disableHtmlEscaping()
                .excludeFieldsWithModifiers(Modifier.TRANSIENT, Modifier.STATIC)
                .create();

        for (ConfigFileType type : selectedTypes) {
            try {
                String json = switch (type) {
                    case COMMANDS -> {
                        List<CommandCategory> allCommands = commandRepository.findAll();
                        File targetCommandsFile = new File(repoDir, type.getFileName());
                        if ((allCommands.isEmpty() || allCommands.stream().allMatch(c -> c.getCommands() == null || c.getCommands().isEmpty()))
                                && targetCommandsFile.isFile() && targetCommandsFile.length() > 5) {
                            try {
                                importExportService.importSingle(ConfigFileType.COMMANDS, targetCommandsFile, ImportStrategy.OVERWRITE);
                                allCommands = commandRepository.findAll();
                            } catch (Exception e) {
                                log.warn("从 Git 工作区自动补充加载已有快捷指令失败: {}", e.getMessage());
                            }
                        }
                        yield prettyGson.toJson(allCommands);
                    }
                    case HISTORY -> prettyGson.toJson(historyRepository.loadHistory());
                    case KEYS -> {
                        List<KeyConfig> allKeys = keyRepository.findAll();
                        File targetKeysFile = new File(repoDir, type.getFileName());
                        if (allKeys.isEmpty() && targetKeysFile.isFile() && targetKeysFile.length() > 5) {
                            try {
                                applyWorkingTreeFilesToRepositories(repoDir, List.of(type.getFileName()));
                                allKeys = keyRepository.findAll();
                            } catch (Exception e) {
                                log.warn("从 Git 工作区自动补充加载已有密钥失败: {}", e.getMessage());
                            }
                        }
                        Map<String, String> existingEncryptedKeyMap = new LinkedHashMap<>();
                        if (targetKeysFile.isFile()) {
                            try {
                                String existingJson = Files.readString(targetKeysFile.toPath(), StandardCharsets.UTF_8);
                                List<KeyConfig> existingList = gson.fromJson(existingJson, new TypeToken<List<KeyConfig>>() {}.getType());
                                if (existingList != null) {
                                    for (KeyConfig ek : existingList) {
                                        if (ek != null && ek.getName() != null && ek.getEncryptedPrivateKey() != null && PasswordCrypto.isEncrypted(ek.getEncryptedPrivateKey())) {
                                            existingEncryptedKeyMap.put(ek.getName(), ek.getEncryptedPrivateKey());
                                        }
                                    }
                                }
                            } catch (Exception e) {
                                log.trace("读取已有密钥密文缓存异常: {}", e.getMessage());
                            }
                        }
                        List<KeyConfig> encryptedKeys = new ArrayList<>(allKeys.size());
                        for (KeyConfig k : allKeys) {
                            if (k == null) continue;
                            KeyConfig copy = k.copy();
                            if (cfg.isIncludePrivateKeyFiles() && copy.getPath() != null && !copy.getPath().isBlank()) {
                                try {
                                    File keyFile = resolveTildeFile(copy.getPath());
                                    if (keyFile.isFile() && keyFile.canRead() && keyFile.length() <= AppConstants.CLOUD_SYNC_MAX_KEY_FILE_BYTES) {
                                        String rawPem = Files.readString(keyFile.toPath(), StandardCharsets.UTF_8);
                                        String existingEnc = existingEncryptedKeyMap.get(copy.getName());
                                        copy.setEncryptedPrivateKey(resolveStableCiphertext(rawPem, existingEnc));
                                    }
                                } catch (Exception e) {
                                    log.debug("读取私钥文件并加密打包失败 [{}]: {}", copy.getPath(), e.getMessage());
                                }
                            }
                            encryptedKeys.add(copy);
                        }
                        yield prettyGson.toJson(encryptedKeys);
                    }
                    case PROJECTS -> {
                        List<String> allProjects = projectRepository.findAll();
                        File targetProjectsFile = new File(repoDir, type.getFileName());
                        if ((allProjects.isEmpty() || (allProjects.size() == 1 && AppConstants.DEFAULT_FOLDER.equalsIgnoreCase(allProjects.get(0))))
                                && targetProjectsFile.isFile() && targetProjectsFile.length() > 5
                                && projectFileContainsNonDefaultProjects(targetProjectsFile)) {
                            try {
                                importExportService.importSingle(ConfigFileType.PROJECTS, targetProjectsFile, ImportStrategy.OVERWRITE);
                                allProjects = projectRepository.findAll();
                            } catch (Exception e) {
                                log.warn("从 Git 工作区自动补充加载已有工程失败: {}", e.getMessage());
                            }
                        }
                        yield prettyGson.toJson(allProjects);
                    }
                    case SESSIONS -> {
                        List<SessionConfig> allSessions = sessionRepository.findAll();
                        File targetSessionsFile = new File(repoDir, type.getFileName());
                        if (allSessions.isEmpty() && targetSessionsFile.isFile() && targetSessionsFile.length() > 5) {
                            try {
                                importExportService.importSingle(ConfigFileType.SESSIONS, targetSessionsFile, ImportStrategy.OVERWRITE);
                                allSessions = sessionRepository.findAll();
                            } catch (Exception e) {
                                log.warn("从 Git 工作区自动补充加载已有会话失败: {}", e.getMessage());
                            }
                        }
                        Map<String, SessionConfig> existingSessionMap = new LinkedHashMap<>();
                        if (targetSessionsFile.isFile()) {
                            try {
                                String existingJson = Files.readString(targetSessionsFile.toPath(), StandardCharsets.UTF_8);
                                List<SessionConfig> existingList = gson.fromJson(existingJson, new TypeToken<List<SessionConfig>>() {}.getType());
                                if (existingList != null) {
                                    for (SessionConfig es : existingList) {
                                        if (es != null && es.getId() != null) {
                                            existingSessionMap.put(es.getId(), es);
                                        }
                                    }
                                }
                            } catch (Exception e) {
                                log.trace("读取已有会话密文缓存异常: {}", e.getMessage());
                            }
                        }
                        List<SessionConfig> encryptedSessions = new ArrayList<>(allSessions.size());
                        for (SessionConfig s : allSessions) {
                            if (s == null) continue;
                            SessionConfig copy = s.copy();
                            SessionConfig existing = existingSessionMap.get(copy.getId());

                            // 1. Password
                            String rawPwd = s.getPassword();
                            if (rawPwd != null && !rawPwd.isEmpty()) {
                                String existingEnc = (existing != null) ? existing.getRawPassword() : null;
                                copy.setRawPassword(resolveStableCiphertext(rawPwd, existingEnc));
                            }

                            // 1.5 Private Key Passphrase
                            String rawKeyPass = s.getPrivateKeyPassphrase();
                            if (rawKeyPass != null && !rawKeyPass.isEmpty()) {
                                String existingEnc = (existing != null) ? existing.getRawPrivateKeyPassphrase() : null;
                                copy.setRawPrivateKeyPassphrase(resolveStableCiphertext(rawKeyPass, existingEnc));
                            }

                            // 2. Host (IP 或域名)
                            String rawHost = s.getHost();
                            if (rawHost != null && !rawHost.isEmpty()) {
                                String existingEnc = (existing != null) ? existing.getRawHost() : null;
                                copy.setRawHost(resolveStableCiphertext(rawHost, existingEnc));
                            }

                            // 3. Username
                            String rawUser = s.getUsername();
                            if (rawUser != null && !rawUser.isEmpty()) {
                                String existingEnc = (existing != null) ? existing.getRawUsername() : null;
                                copy.setRawUsername(resolveStableCiphertext(rawUser, existingEnc));
                            }

                            // 4. Port
                            int rawPort = s.getPort();
                            String portStr = String.valueOf(rawPort);
                            String existingEnc = (existing != null) ? existing.getRawPort() : null;
                            copy.setRawPort(resolveStableCiphertext(portStr, existingEnc));

                            encryptedSessions.add(copy);
                        }
                        yield prettyGson.toJson(encryptedSessions);
                    }
                };
                writeIfChanged(new File(repoDir, type.getFileName()), json + "\n");
            } catch (Exception e) {
                log.debug("同步配置模块 {} 至 Git 工作区失败: {}", type, e.getMessage());
            }
        }

        // 同步 playbooks.json 与 app_config.json（若存在于数据目录）
        for (String extraFile : List.of(AppConstants.PLAYBOOKS_FILENAME, "app_config.json")) {
            File src = new File(baseDir, extraFile);
            File dst = new File(repoDir, extraFile);
            if (src.isFile() && !src.equals(dst)) {
                try {
                    String content = Files.readString(src.toPath(), StandardCharsets.UTF_8);
                    writeIfChanged(dst, content);
                } catch (Exception e) {
                    log.debug("同步附加配置文件 [{}] 失败: {}", extraFile, e.getMessage());
                }
            }
        }

        // 清理已废弃的单体加密包 bovinishell-vault.json，确保原生 Git 仓库仅追踪各模块清晰的独立 JSON 文件
        File obsoleteVault = new File(repoDir, AppConstants.CLOUD_SYNC_VAULT_FILENAME);
        if (obsoleteVault.exists()) {
            try {
                Files.deleteIfExists(obsoleteVault.toPath());
            } catch (Exception e) {
                log.trace("清理废弃单体 vault 文件异常: {}", e.getMessage());
            }
        }

        // 清理旧版本可能残留的 git-vault 冗余子目录
        File obsoleteVaultDir = new File(repoDir, "git-vault");
        if (obsoleteVaultDir.isDirectory()) {
            deleteRecursivelySilently(obsoleteVaultDir);
        }
    }

    /**
     * 判断工作区中的工程列表文件是否包含默认文件夹以外的真实工程。
     * <p>
     * 当内存与文件中都只有 {@code default} 时，自动导入不会带来任何新数据，反而会广播
     * {@code LocalDataSavedEvent} 并再次触发工作区同步，形成「导入 -> 事件 -> 再导入」的死循环。
     */
    private boolean projectFileContainsNonDefaultProjects(File targetProjectsFile) {
        try {
            String json = Files.readString(targetProjectsFile.toPath(), StandardCharsets.UTF_8);
            List<String> projects = gson.fromJson(json, new TypeToken<List<String>>() {}.getType());
            if (projects == null) {
                return false;
            }
            for (String project : projects) {
                if (project != null && !project.isBlank()
                        && !AppConstants.DEFAULT_FOLDER.equalsIgnoreCase(project.trim())) {
                    return true;
                }
            }
        } catch (Exception e) {
            log.trace("读取工作区工程列表失败: {}", e.getMessage());
        }
        return false;
    }

    /**
     * 将 Git 工作区中回滚或检出的 JSON 配置文件重新应用回本机内存与磁盘仓储。
     *
     * @param repoDir       本地 Git 仓库工作区目录
     * @param relativePaths 待应用的文件相对路径列表
     */
    public void applyWorkingTreeFilesToRepositories(File repoDir, List<String> relativePaths) {
        if (repoDir == null || relativePaths == null || relativePaths.isEmpty()) {
            return;
        }
        workingTreeLock.lock();
        try {
            doApplyWorkingTreeFilesToRepositories(repoDir, relativePaths);
        } finally {
            workingTreeLock.unlock();
        }
    }

    private void doApplyWorkingTreeFilesToRepositories(File repoDir, List<String> relativePaths) {
        for (String relPath : relativePaths) {
            if (relPath == null || relPath.isBlank()) continue;
            File file = new File(repoDir, relPath);
            if (!file.isFile()) continue;
            ConfigFileType type = ConfigFileType.fromFileName(file.getName());
            if (type != null) {
                if (type == ConfigFileType.KEYS) {
                    try {
                        String keysJson = Files.readString(file.toPath(), StandardCharsets.UTF_8);
                        List<KeyConfig> importedKeys = gson.fromJson(keysJson, new TypeToken<List<KeyConfig>>() {}.getType());
                        if (importedKeys != null) {
                            File syncedKeysDir = new File(baseDir, SYNCED_KEYS_DIR_NAME);
                            if (!syncedKeysDir.exists()) syncedKeysDir.mkdirs();
                            for (KeyConfig k : importedKeys) {
                                if (k == null) continue;
                                if (k.getEncryptedPrivateKey() != null && PasswordCrypto.isEncrypted(k.getEncryptedPrivateKey())) {
                                    try {
                                        String rawPem = PasswordCrypto.decrypt(k.getEncryptedPrivateKey());
                                        File localFile = k.getPath() != null ? resolveTildeFile(k.getPath()) : null;
                                        if (localFile == null || !localFile.isFile()) {
                                            String safeName = sanitizeFileName(k.getName());
                                            String shortHash = SyncVaultCrypto.sha256Hex(rawPem.getBytes(StandardCharsets.UTF_8)).substring(0, 8);
                                            File targetKey = new File(syncedKeysDir, safeName + "-" + shortHash + ".pem");
                                            Files.writeString(targetKey.toPath(), rawPem, StandardCharsets.UTF_8);
                                            applyStrictKeyFilePermissions(targetKey.toPath());
                                            k.setPath(targetKey.getAbsolutePath());
                                        }
                                    } catch (Exception e) {
                                        log.warn("解密并落地恢复私钥条目 [{}] 失败: {}", k.getName(), e.getMessage());
                                    }
                                }
                            }
                            keyRepository.saveAll(importedKeys);
                        }
                    } catch (Exception e) {
                        log.warn("从 Git 工作区恢复密钥配置 {} 失败: {}", relPath, e.getMessage());
                    }
                } else {
                    try {
                        importExportService.importSingle(type, file, ImportStrategy.OVERWRITE);
                    } catch (Exception e) {
                        log.warn("从 Git 工作区恢复配置 {} 失败: {}", relPath, e.getMessage());
                    }
                }
            } else if (AppConstants.PLAYBOOKS_FILENAME.equals(file.getName()) || "app_config.json".equals(file.getName())) {
                File targetDest = new File(baseDir, file.getName());
                if (!file.equals(targetDest)) {
                    try {
                        Files.copy(file.toPath(), targetDest.toPath(), StandardCopyOption.REPLACE_EXISTING);
                    } catch (Exception e) {
                        log.debug("从 Git 工作区复制附加文件 {} 失败: {}", file.getName(), e.getMessage());
                    }
                }
            }
        }
        healRepositoriesFromGitVaultIfNeeded(repoDir);
    }

    /**
     * 从本地 Git 仓库（工作区与历史提交链）自愈恢复因跨机重装或动态 {@code .master.key} 变更而失联的会话密码、主机凭据及 SSH 私钥。
     * <p>
     * 典型场景：用户清理或重装了本机 {@code Application Support/BoviniShell} 目录（导致随机生成的 {@code .master.key} 重置），
     * 若远端最近一次提交的 {@code sessions.json} / {@code key_management.json} 使用了旧的本机密钥加密，直接导入会触发 GCM Tag mismatch 并将密码置空。
     * 本方法自动扫描工作区与 Git 历史提交链，找回可正常解密的历史凭据载荷并重映射落盘至本地仓储。
     *
     * @param repoDir 本地 Git 仓库目录
     */
    public void healRepositoriesFromGitVaultIfNeeded(File repoDir) {
        if (repoDir == null || !repoDir.isDirectory()) {
            return;
        }
        workingTreeLock.lock();
        try {
            healSessionsFromGitHistoryIfNeeded(repoDir);
            healKeysFromGitHistoryIfNeeded(repoDir);
            File repoPlaybooks = new File(repoDir, AppConstants.PLAYBOOKS_FILENAME);
            File localPlaybooks = new File(baseDir, AppConstants.PLAYBOOKS_FILENAME);
            if (repoPlaybooks.isFile() && repoPlaybooks.length() > 5
                    && (!localPlaybooks.isFile() || localPlaybooks.length() <= 5)
                    && !repoPlaybooks.equals(localPlaybooks)) {
                Files.copy(repoPlaybooks.toPath(), localPlaybooks.toPath(), StandardCopyOption.REPLACE_EXISTING);
            }
        } catch (Exception e) {
            log.debug("从 Git 历史自愈恢复本地仓储凭据异常: {}", e.getMessage());
        } finally {
            workingTreeLock.unlock();
        }
    }

    private static void deleteRecursivelySilently(File file) {
        if (file == null || !file.exists()) return;
        try {
            if (file.isDirectory()) {
                File[] children = file.listFiles();
                if (children != null) {
                    for (File c : children) {
                        deleteRecursivelySilently(c);
                    }
                }
            }
            file.delete();
        } catch (Exception ignored) {
        }
    }

    private void healSessionsFromGitHistoryIfNeeded(File repoDir) {
        List<SessionConfig> currentSessions = sessionRepository.findAll();
        File targetSessionsFile = new File(repoDir, ConfigFileType.SESSIONS.getFileName());
        if (currentSessions.isEmpty() && targetSessionsFile.isFile() && targetSessionsFile.length() > 5) {
            try {
                importExportService.importSingle(ConfigFileType.SESSIONS, targetSessionsFile, ImportStrategy.OVERWRITE);
                currentSessions = sessionRepository.findAll();
            } catch (Exception e) {
                log.debug("加载 Git 工作区 sessions.json 异常: {}", e.getMessage());
            }
        }

        Set<String> missingPasswordIds = new LinkedHashSet<>();
        for (SessionConfig s : currentSessions) {
            if (s == null || s.isLocal()) {
                continue;
            }
            boolean hasPrivateKey = s.getPrivateKeyPath() != null && !s.getPrivateKeyPath().isBlank();
            boolean hasPassword = s.getPassword() != null && !s.getPassword().isEmpty();
            if (!hasPrivateKey && !hasPassword && s.getId() != null) {
                missingPasswordIds.add(s.getId());
            }
        }
        boolean needsPasswordHeal = currentSessions.isEmpty() || !missingPasswordIds.isEmpty();
        if (!needsPasswordHeal || !new File(repoDir, ".git").exists()) {
            return;
        }

        GitEnvironmentService gitService = new GitEnvironmentService();
        String gitPath = gitService.detectGitExecutable("");
        if (gitPath.isBlank()) {
            return;
        }

        GitEnvironmentService.GitExecResult logRes = gitService.execGit(
                gitPath, repoDir, List.of("log", "--all", "-n", "50", "--format=%H", "--", ConfigFileType.SESSIONS.getFileName()), 5);
        if (!logRes.isSuccess() || logRes.stdout().isBlank()) {
            return;
        }

        Map<String, SessionConfig> recoveredById = new LinkedHashMap<>();
        List<SessionConfig> latestStructuralList = new ArrayList<>();

        for (String shaLine : logRes.stdout().split("\r?\n")) {
            if (!missingPasswordIds.isEmpty() && recoveredById.keySet().containsAll(missingPasswordIds)) {
                break;
            }
            String sha = shaLine.trim();
            if (sha.isEmpty()) continue;
            String rawJson = gitService.getFileContentAtRevision(gitPath, repoDir, sha, ConfigFileType.SESSIONS.getFileName());
            if (rawJson == null || rawJson.isBlank()) continue;
            try {
                List<SessionConfig> histList = gson.fromJson(rawJson, new TypeToken<List<SessionConfig>>() {}.getType());
                if (histList == null || histList.isEmpty()) continue;
                if (latestStructuralList.isEmpty()) {
                    latestStructuralList.addAll(histList);
                }
                for (SessionConfig hs : histList) {
                    if (hs == null || hs.getId() == null || recoveredById.containsKey(hs.getId())) {
                        continue;
                    }
                    if (!missingPasswordIds.isEmpty() && !missingPasswordIds.contains(hs.getId())) {
                        continue;
                    }
                    String encPwd = hs.getRawPassword();
                    if (encPwd != null && PasswordCrypto.isEncrypted(encPwd)) {
                        Optional<String> plainPwdOpt = PasswordCrypto.tryDecrypt(encPwd);
                        if (plainPwdOpt.isPresent() && !plainPwdOpt.get().isEmpty()) {
                            SessionConfig recovered = hs.copy();
                            recovered.setPassword(plainPwdOpt.get());
                            if (hs.getRawHost() != null && PasswordCrypto.isEncrypted(hs.getRawHost())) {
                                recovered.setHost(PasswordCrypto.tryDecrypt(hs.getRawHost()).orElse(hs.getName()));
                            }
                            if (hs.getRawUsername() != null && PasswordCrypto.isEncrypted(hs.getRawUsername())) {
                                recovered.setUsername(PasswordCrypto.tryDecrypt(hs.getRawUsername()).orElse("root"));
                            }
                            if (hs.getRawPort() != null && PasswordCrypto.isEncrypted(hs.getRawPort())) {
                                int parsedPort = PasswordCrypto.tryDecrypt(hs.getRawPort())
                                        .map(v -> {
                                            try {
                                                return Integer.parseInt(v.trim());
                                            } catch (NumberFormatException ignored) {
                                                return 22;
                                            }
                                        })
                                        .orElse(22);
                                recovered.setPort(parsedPort);
                            }
                            recoveredById.put(hs.getId(), recovered);
                        }
                    }
                }
            } catch (Exception ignored) {
            }
        }

        if (recoveredById.isEmpty() && latestStructuralList.isEmpty()) {
            return;
        }

        boolean modified = false;
        if (currentSessions.isEmpty() && !latestStructuralList.isEmpty()) {
            List<SessionConfig> rebuilt = new ArrayList<>();
            for (SessionConfig base : latestStructuralList) {
                if (base == null) continue;
                SessionConfig rec = base.getId() != null ? recoveredById.get(base.getId()) : null;
                SessionConfig item = base.copy();
                if (rec != null) {
                    item.setPassword(rec.getPassword());
                    item.setPrivateKeyPassphrase(rec.getPrivateKeyPassphrase());
                    item.setHost(rec.getHost());
                    item.setUsername(rec.getUsername());
                    item.setPort(rec.getPort());
                } else {
                    item.setPassword("");
                    item.setHost(base.getName() != null ? base.getName() : "");
                    item.setUsername("root");
                    item.setPort(22);
                }
                rebuilt.add(item);
            }
            currentSessions = rebuilt;
            modified = true;
        } else {
            for (SessionConfig s : currentSessions) {
                if (s == null || s.getId() == null) continue;
                if (s.getPassword() == null || s.getPassword().isEmpty()) {
                    SessionConfig rec = recoveredById.get(s.getId());
                    if (rec != null && rec.getPassword() != null && !rec.getPassword().isEmpty()) {
                        s.setPassword(rec.getPassword());
                        if (rec.getHost() != null && !rec.getHost().isBlank()) {
                            s.setHost(rec.getHost());
                        }
                        if (rec.getUsername() != null && !rec.getUsername().isBlank()) {
                            s.setUsername(rec.getUsername());
                        }
                        if (rec.getPort() > 0) {
                            s.setPort(rec.getPort());
                        }
                        modified = true;
                    }
                }
            }
        }

        if (modified) {
            sessionRepository.saveAll(currentSessions);
            log.info("已从 Git 历史提交链自愈恢复 {} 个会话的加密凭据", recoveredById.size());
        }
    }

    private void healKeysFromGitHistoryIfNeeded(File repoDir) {
        if (!new File(repoDir, ".git").exists()) {
            return;
        }
        List<KeyConfig> currentKeys = keyRepository.findAll();
        boolean anyMissingKeyFile = currentKeys.isEmpty()
                || currentKeys.stream().anyMatch(k -> k != null && (k.getPath() == null || k.getPath().isBlank() || !resolveTildeFile(k.getPath()).isFile()));
        if (!anyMissingKeyFile) {
            return;
        }

        GitEnvironmentService gitService = new GitEnvironmentService();
        String gitPath = gitService.detectGitExecutable("");
        if (gitPath.isBlank()) {
            return;
        }

        GitEnvironmentService.GitExecResult logRes = gitService.execGit(
                gitPath, repoDir, List.of("log", "--all", "-n", "50", "--format=%H", "--", ConfigFileType.KEYS.getFileName()), 5);
        if (!logRes.isSuccess() || logRes.stdout().isBlank()) {
            return;
        }

        Map<String, String> recoveredPemByName = new LinkedHashMap<>();
        List<KeyConfig> latestKeyStructure = new ArrayList<>();

        for (String shaLine : logRes.stdout().split("\r?\n")) {
            String sha = shaLine.trim();
            if (sha.isEmpty()) continue;
            String rawJson = gitService.getFileContentAtRevision(gitPath, repoDir, sha, ConfigFileType.KEYS.getFileName());
            if (rawJson == null || rawJson.isBlank()) continue;
            try {
                List<KeyConfig> histKeys = gson.fromJson(rawJson, new TypeToken<List<KeyConfig>>() {}.getType());
                if (histKeys == null || histKeys.isEmpty()) continue;
                if (latestKeyStructure.isEmpty()) {
                    latestKeyStructure.addAll(histKeys);
                }
                for (KeyConfig hk : histKeys) {
                    if (hk == null || hk.getName() == null || recoveredPemByName.containsKey(hk.getName())) {
                        continue;
                    }
                    if (hk.getEncryptedPrivateKey() != null && PasswordCrypto.isEncrypted(hk.getEncryptedPrivateKey())) {
                        PasswordCrypto.tryDecrypt(hk.getEncryptedPrivateKey())
                                .filter(pem -> !pem.isBlank())
                                .ifPresent(pem -> recoveredPemByName.put(hk.getName(), pem));
                    }
                }
            } catch (Exception ignored) {
            }
        }

        if (recoveredPemByName.isEmpty()) {
            return;
        }

        if (currentKeys.isEmpty() && !latestKeyStructure.isEmpty()) {
            currentKeys = new ArrayList<>(latestKeyStructure);
        }

        File syncedKeysDir = new File(baseDir, SYNCED_KEYS_DIR_NAME);
        if (!syncedKeysDir.exists()) {
            syncedKeysDir.mkdirs();
        }

        boolean modified = false;
        for (KeyConfig k : currentKeys) {
            if (k == null || k.getName() == null) continue;
            File localFile = (k.getPath() != null && !k.getPath().isBlank()) ? resolveTildeFile(k.getPath()) : null;
            if (localFile == null || !localFile.isFile()) {
                String rawPem = recoveredPemByName.get(k.getName());
                if (rawPem != null && !rawPem.isBlank()) {
                    try {
                        String safeName = sanitizeFileName(k.getName());
                        String shortHash = SyncVaultCrypto.sha256Hex(rawPem.getBytes(StandardCharsets.UTF_8)).substring(0, 8);
                        File targetKey = new File(syncedKeysDir, safeName + "-" + shortHash + ".pem");
                        Files.writeString(targetKey.toPath(), rawPem, StandardCharsets.UTF_8);
                        applyStrictKeyFilePermissions(targetKey.toPath());
                        k.setPath(targetKey.getAbsolutePath());
                        k.setEncryptedPrivateKey(PasswordCrypto.encryptWithLegacyKey(rawPem));
                        modified = true;
                    } catch (Exception e) {
                        log.debug("恢复并落盘历史 SSH 私钥 [{}] 异常: {}", k.getName(), e.getMessage());
                    }
                }
            }
        }

        if (modified) {
            keyRepository.saveAll(currentKeys);
            log.info("已从 Git 历史提交链自愈恢复并落盘 {} 个 SSH 私钥", recoveredPemByName.size());
        }
    }

    private static void writeIfChanged(File target, String newContent) throws Exception {
        if (target.isFile()) {
            String existing = Files.readString(target.toPath(), StandardCharsets.UTF_8);
            if (existing.equals(newContent)) {
                return;
            }
        }
        File parentDir = target.getParentFile();
        if (parentDir != null && !parentDir.exists()) {
            parentDir.mkdirs();
        }
        File tmpFile = new File(parentDir, "." + target.getName() + "." + UUID.randomUUID() + ".tmp");
        try {
            Files.writeString(tmpFile.toPath(), newContent, StandardCharsets.UTF_8);
            try {
                Files.move(tmpFile.toPath(), target.toPath(),
                        StandardCopyOption.REPLACE_EXISTING, StandardCopyOption.ATOMIC_MOVE);
            } catch (Exception moveEx) {
                Files.move(tmpFile.toPath(), target.toPath(), StandardCopyOption.REPLACE_EXISTING);
            }
        } finally {
            if (tmpFile.exists()) {
                tmpFile.delete();
            }
        }
    }

    private static String resolveStableCiphertext(String rawPlain, String existingEnc) {
        if (rawPlain == null) {
            return null;
        }
        if (existingEnc != null && PasswordCrypto.isEncrypted(existingEnc)) {
            Optional<String> decrypted = PasswordCrypto.tryDecrypt(existingEnc);
            if (decrypted.isPresent() && rawPlain.equals(decrypted.get())) {
                return existingEnc; // 复用稳定密文，既保障 100% 可解密，又避免随机 IV 导致 Git 伪变更
            }
        }
        return PasswordCrypto.encrypt(rawPlain);
    }
}
