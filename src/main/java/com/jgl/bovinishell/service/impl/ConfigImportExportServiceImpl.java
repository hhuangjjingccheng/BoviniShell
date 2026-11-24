package com.jgl.bovinishell.service.impl;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.google.gson.reflect.TypeToken;
import com.google.inject.Inject;
import com.google.inject.Singleton;
import com.google.inject.name.Named;
import com.jgl.bovinishell.config.AppConstants;
import com.jgl.bovinishell.config.KeyConfig;
import com.jgl.bovinishell.config.SessionConfig;
import com.jgl.bovinishell.core.EventBusManager;
import com.jgl.bovinishell.core.event.FolderSwitchedEvent;
import com.jgl.bovinishell.core.event.LocalDataSavedEvent;
import com.jgl.bovinishell.infrastructure.storage.DataStorageService;
import com.jgl.bovinishell.infrastructure.storage.JsonFileDataStorageService;
import com.jgl.bovinishell.model.CommandCategory;
import com.jgl.bovinishell.model.CommandItem;
import com.jgl.bovinishell.repository.CommandRepository;
import com.jgl.bovinishell.repository.HistoryRepository;
import com.jgl.bovinishell.repository.KeyRepository;
import com.jgl.bovinishell.repository.ProjectRepository;
import com.jgl.bovinishell.repository.SessionRepository;
import com.jgl.bovinishell.service.ConfigImportExportService;
import com.jgl.bovinishell.utils.PasswordCrypto;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.io.OutputStreamWriter;
import java.lang.reflect.Modifier;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.Collections;
import java.util.EnumMap;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.zip.ZipEntry;
import java.util.zip.ZipInputStream;
import java.util.zip.ZipOutputStream;

/**
 * 核心配置导入与导出服务实现。
 */
@Singleton
public class ConfigImportExportServiceImpl implements ConfigImportExportService {
    private static final Logger log = LoggerFactory.getLogger(ConfigImportExportServiceImpl.class);
    private static final String MANIFEST_FILE = "manifest.json";

    private final CommandRepository commandRepository;
    private final HistoryRepository historyRepository;
    private final KeyRepository keyRepository;
    private final ProjectRepository projectRepository;
    private final SessionRepository sessionRepository;
    private final DataStorageService storageService;
    private final String baseDir;
    private final Gson gson;

    @Inject
    public ConfigImportExportServiceImpl(CommandRepository commandRepository,
                                         HistoryRepository historyRepository,
                                         KeyRepository keyRepository,
                                         ProjectRepository projectRepository,
                                         SessionRepository sessionRepository,
                                         DataStorageService storageService,
                                         @Named("app.data.dir") String baseDir) {
        this.commandRepository = commandRepository;
        this.historyRepository = historyRepository;
        this.keyRepository = keyRepository;
        this.projectRepository = projectRepository;
        this.sessionRepository = sessionRepository;
        this.storageService = storageService;
        this.baseDir = baseDir != null && !baseDir.isEmpty() ? baseDir : AppConstants.APP_DATA_DIR;
        this.gson = new GsonBuilder()
                .setPrettyPrinting()
                .disableHtmlEscaping()
                .excludeFieldsWithModifiers(Modifier.TRANSIENT, Modifier.STATIC)
                .create();
    }

    public ConfigImportExportServiceImpl(CommandRepository commandRepository,
                                         HistoryRepository historyRepository,
                                         KeyRepository keyRepository,
                                         ProjectRepository projectRepository,
                                         SessionRepository sessionRepository,
                                         DataStorageService storageService) {
        this(commandRepository, historyRepository, keyRepository, projectRepository, sessionRepository,
                storageService, (storageService instanceof JsonFileDataStorageService s) ? s.getBaseDir() : AppConstants.APP_DATA_DIR);
    }

    @Override
    public ExportResult exportToZip(File targetZipFile, Set<ConfigFileType> types) {
        if (targetZipFile == null) {
            return ExportResult.fail("Target zip file cannot be null");
        }
        if (types == null || types.isEmpty()) {
            return ExportResult.fail("No configuration types selected for export");
        }

        try {
            File parent = targetZipFile.getParentFile();
            if (parent != null && !parent.exists()) {
                parent.mkdirs();
            }

            Map<ConfigFileType, Integer> recordCounts = new EnumMap<>(ConfigFileType.class);
            Map<String, String> jsonContents = new LinkedHashMap<>();

            for (ConfigFileType type : types) {
                String json = serializeConfigData(type);
                jsonContents.put(type.getFileName(), json);
                recordCounts.put(type, countRecords(type, json));
            }

            // 构造 manifest.json 元数据
            JsonObject manifest = new JsonObject();
            manifest.addProperty("appName", "BoviniShell");
            manifest.addProperty("appVersion", "1.0.0");
            manifest.addProperty("exportedAt", LocalDateTime.now().format(DateTimeFormatter.ISO_LOCAL_DATE_TIME));
            JsonArray filesArr = new JsonArray();
            for (ConfigFileType t : types) {
                filesArr.add(t.getFileName());
            }
            manifest.add("exportedFiles", filesArr);
            String manifestJson = gson.toJson(manifest);

            try (ZipOutputStream zos = new ZipOutputStream(new FileOutputStream(targetZipFile), StandardCharsets.UTF_8)) {
                // 写入 manifest.json
                ZipEntry manifestEntry = new ZipEntry(MANIFEST_FILE);
                zos.putNextEntry(manifestEntry);
                zos.write(manifestJson.getBytes(StandardCharsets.UTF_8));
                zos.closeEntry();

                // 写入各配置文件
                for (Map.Entry<String, String> entry : jsonContents.entrySet()) {
                    ZipEntry zipEntry = new ZipEntry(entry.getKey());
                    zos.putNextEntry(zipEntry);
                    zos.write(entry.getValue().getBytes(StandardCharsets.UTF_8));
                    zos.closeEntry();
                }
                zos.finish();
            }

            log.info("Successfully exported {} config files to ZIP: {}", types.size(), targetZipFile.getAbsolutePath());
            return ExportResult.ok(targetZipFile.getAbsolutePath(), types.size(), recordCounts);
        } catch (Exception e) {
            log.error("Failed to export configurations to ZIP: {}", e.getMessage(), e);
            return ExportResult.fail(e.getMessage());
        }
    }

    @Override
    public ExportResult exportSingle(ConfigFileType type, File targetFile) {
        if (type == null) {
            return ExportResult.fail("Configuration type cannot be null");
        }
        if (targetFile == null) {
            return ExportResult.fail("Target file cannot be null");
        }

        try {
            File parent = targetFile.getParentFile();
            if (parent != null && !parent.exists()) {
                parent.mkdirs();
            }
            String json = serializeConfigData(type);
            int count = countRecords(type, json);

            try (OutputStreamWriter writer = new OutputStreamWriter(new FileOutputStream(targetFile), StandardCharsets.UTF_8)) {
                writer.write(json);
                writer.write("\n");
                writer.flush();
            }

            Map<ConfigFileType, Integer> counts = Collections.singletonMap(type, count);
            log.info("Successfully exported {} to single file: {}", type, targetFile.getAbsolutePath());
            return ExportResult.ok(targetFile.getAbsolutePath(), 1, counts);
        } catch (Exception e) {
            log.error("Failed to export single configuration {}: {}", type, e.getMessage(), e);
            return ExportResult.fail(e.getMessage());
        }
    }

    @Override
    public ImportResult importFromZip(File zipFile, ImportStrategy strategy) {
        if (zipFile == null || !zipFile.exists()) {
            return ImportResult.fail("ZIP file does not exist: " + (zipFile != null ? zipFile.getAbsolutePath() : "null"));
        }

        ImportStrategy effStrategy = strategy != null ? strategy : ImportStrategy.OVERWRITE;
        try {
            Map<ConfigFileType, String> extracted = new EnumMap<>(ConfigFileType.class);
            long totalExtractedBytes = 0L;
            try (ZipInputStream zis = new ZipInputStream(new FileInputStream(zipFile), StandardCharsets.UTF_8)) {
                ZipEntry entry;
                while ((entry = zis.getNextEntry()) != null) {
                    if (entry.isDirectory()) {
                        continue;
                    }
                    String entryName = extractSafeEntryName(entry);
                    if (entryName == null) {
                        continue;
                    }
                    ConfigFileType type = ConfigFileType.fromFileName(entryName);
                    if (type != null) {
                        byte[] bytes = readBoundedZipEntry(zis, MAX_IMPORT_ENTRY_BYTES, MAX_IMPORT_TOTAL_BYTES - totalExtractedBytes);
                        totalExtractedBytes += bytes.length;
                        String json = new String(bytes, StandardCharsets.UTF_8);
                        extracted.put(type, json);
                    }
                }
            }

            if (extracted.isEmpty()) {
                return ImportResult.fail("No recognizable BoviniShell configuration files found in ZIP");
            }

            // 预校验所有提取的 JSON
            for (Map.Entry<ConfigFileType, String> entry : extracted.entrySet()) {
                validateJsonSchema(entry.getKey(), entry.getValue());
            }

            // 执行原子写盘与更新
            Map<ConfigFileType, Integer> recordCounts = new EnumMap<>(ConfigFileType.class);
            for (Map.Entry<ConfigFileType, String> entry : extracted.entrySet()) {
                ConfigFileType type = entry.getKey();
                String rawJson = entry.getValue();
                int count = applyImportData(type, rawJson, effStrategy);
                recordCounts.put(type, count);
            }

            // 触发 UI 全局热刷新
            triggerPostImportEvents();

            String summary = String.format("Imported %d configuration files (%s mode)", extracted.size(), effStrategy);
            log.info("Successfully completed ZIP import from {}: {}", zipFile.getAbsolutePath(), recordCounts);
            return ImportResult.ok(extracted.size(), recordCounts, summary);
        } catch (Exception e) {
            if (e instanceof IllegalArgumentException) {
                log.warn("Failed to import configurations from ZIP {}: {}", zipFile.getAbsolutePath(), e.getMessage());
            } else {
                log.error("Failed to import configurations from ZIP {}: {}", zipFile.getAbsolutePath(), e.getMessage(), e);
            }
            return ImportResult.fail(e.getMessage());
        }
    }

    @Override
    public ImportResult importSingle(ConfigFileType type, File jsonFile, ImportStrategy strategy) {
        if (jsonFile == null || !jsonFile.exists()) {
            return ImportResult.fail("JSON file does not exist: " + (jsonFile != null ? jsonFile.getAbsolutePath() : "null"));
        }

        try {
            String rawJson = readBoundedJsonFile(jsonFile);
            ConfigFileType targetType = type != null ? type : detectConfigFileType(jsonFile);
            if (targetType == null) {
                return ImportResult.fail("Unable to automatically determine configuration type for: " + jsonFile.getName());
            }

            // 校验
            validateJsonSchema(targetType, rawJson);

            ImportStrategy effStrategy = strategy != null ? strategy : ImportStrategy.OVERWRITE;
            int count = applyImportData(targetType, rawJson, effStrategy);

            triggerPostImportEvents();

            Map<ConfigFileType, Integer> counts = Collections.singletonMap(targetType, count);
            String summary = String.format("Imported %s with %d records (%s mode)", targetType.getFileName(), count, effStrategy);
            log.info("Successfully completed single file import: {}", summary);
            return ImportResult.ok(1, counts, summary);
        } catch (Exception e) {
            if (e instanceof IllegalArgumentException) {
                log.warn("Failed to import single configuration from {}: {}", jsonFile.getAbsolutePath(), e.getMessage());
            } else {
                log.error("Failed to import single configuration from {}: {}", jsonFile.getAbsolutePath(), e.getMessage(), e);
            }
            return ImportResult.fail(e.getMessage());
        }
    }

    @Override
    public ConfigFileType detectConfigFileType(File jsonFile) {
        if (jsonFile == null || !jsonFile.exists()) return null;
        ConfigFileType byName = ConfigFileType.fromFileName(jsonFile.getName());
        if (byName != null) {
            return byName;
        }

        try {
            String content = readBoundedJsonFile(jsonFile).trim();
            if (content.isEmpty()) return null;

            JsonElement root = JsonParser.parseString(content);
            if (!root.isJsonArray()) {
                return null;
            }
            JsonArray arr = root.getAsJsonArray();
            if (arr.isEmpty()) {
                return null;
            }
            JsonElement first = arr.get(0);
            if (first.isJsonPrimitive()) {
                // 字符串数组：history.json 或 project_management.json
                // 如果包含路径分隔符、命令符号、空格等，通常是 history；如果长度短、无空格或仅单个单词，检查是否包含 "default"
                boolean hasSpaceOrCommandChar = false;
                boolean hasDefaultProject = false;
                for (JsonElement el : arr) {
                    if (el.isJsonPrimitive()) {
                        String s = el.getAsString();
                        if ("default".equalsIgnoreCase(s)) {
                            hasDefaultProject = true;
                        }
                        if (s.contains(" ") || s.contains("-") || s.contains("|") || s.contains(";")) {
                            hasSpaceOrCommandChar = true;
                        }
                    }
                }
                if (hasDefaultProject && !hasSpaceOrCommandChar) {
                    return ConfigFileType.PROJECTS;
                }
                return ConfigFileType.HISTORY;
            }

            if (first.isJsonObject()) {
                JsonObject obj = first.getAsJsonObject();
                if (obj.has("host") || obj.has("port") || obj.has("username")) {
                    return ConfigFileType.SESSIONS;
                }
                if (obj.has("path") && obj.has("name") && !obj.has("commands")) {
                    return ConfigFileType.KEYS;
                }
                if (obj.has("commands") || (obj.has("name") && obj.has("commandText"))) {
                    return ConfigFileType.COMMANDS;
                }
            }
        } catch (Exception e) {
            log.debug("根据内容探测 JSON 类型失败: {}", e.getMessage());
        }
        return null;
    }

    @Override
    public Map<ConfigFileType, Integer> inspectZip(File zipFile) {
        Map<ConfigFileType, Integer> counts = new EnumMap<>(ConfigFileType.class);
        if (zipFile == null || !zipFile.exists()) return counts;

        long totalInspectedBytes = 0L;
        try (ZipInputStream zis = new ZipInputStream(new FileInputStream(zipFile), StandardCharsets.UTF_8)) {
            ZipEntry entry;
            while ((entry = zis.getNextEntry()) != null) {
                if (entry.isDirectory()) continue;
                String name = extractSafeEntryName(entry);
                if (name == null) continue;
                ConfigFileType type = ConfigFileType.fromFileName(name);
                if (type != null) {
                    byte[] bytes = readBoundedZipEntry(zis, MAX_IMPORT_ENTRY_BYTES, MAX_IMPORT_TOTAL_BYTES - totalInspectedBytes);
                    totalInspectedBytes += bytes.length;
                    String json = new String(bytes, StandardCharsets.UTF_8);
                    counts.put(type, countRecords(type, json));
                }
            }
        } catch (Exception e) {
            log.warn("Failed to inspect ZIP {}: {}", zipFile.getAbsolutePath(), e.getMessage());
        }
        return counts;
    }

    @Override
    public int inspectSingleJson(ConfigFileType type, File jsonFile) {
        if (jsonFile == null || !jsonFile.exists()) return 0;
        try {
            String json = readBoundedJsonFile(jsonFile);
            ConfigFileType t = type != null ? type : detectConfigFileType(jsonFile);
            return t != null ? countRecords(t, json) : 0;
        } catch (Exception e) {
            return 0;
        }
    }

    private static final long MAX_IMPORT_ENTRY_BYTES = 32L * 1024 * 1024;
    private static final long MAX_IMPORT_TOTAL_BYTES = 64L * 1024 * 1024;

    private static String readBoundedJsonFile(File jsonFile) throws IOException {
        if (jsonFile.length() > MAX_IMPORT_ENTRY_BYTES) {
            throw new IllegalArgumentException("配置文件体积超过安全上限 (32 MB): " + jsonFile.getName());
        }
        return Files.readString(jsonFile.toPath(), StandardCharsets.UTF_8);
    }

    private static byte[] readBoundedZipEntry(ZipInputStream zis, long maxEntryBytes, long maxRemainingTotalBytes) throws IOException {
        long limit = Math.min(maxEntryBytes, Math.max(0L, maxRemainingTotalBytes));
        ByteArrayOutputStream baos = new ByteArrayOutputStream(4096);
        byte[] buf = new byte[8192];
        long read = 0L;
        int n;
        while ((n = zis.read(buf)) != -1) {
            read += n;
            if (read > limit) {
                throw new IllegalArgumentException("ZIP 导入包解压体积超过安全上限，已拦截潜在的 Zip Bomb 风险");
            }
            baos.write(buf, 0, n);
        }
        return baos.toByteArray();
    }

    /**
     * 安全提取 ZIP 条目的纯文件名，防范 Zip Slip 路径穿越 (Path Traversal) 漏洞。
     * 若条目路径包含路径穿越特征（如 ".." 或空字节），则返回 null 进行防御性拦截并记录告警。
     * 采用纯字符串操作剥离目录层级，杜绝将未受信路径直接传入 {@link File} 构造器触发安全扫描汇聚点。
     */
    private static String extractSafeEntryName(ZipEntry entry) {
        if (entry == null) {
            return null;
        }
        String entryName = entry.getName();
        if (entryName == null || entryName.isBlank()) {
            return null;
        }
        // 防御 Zip Slip 路径穿越与空字节截断攻击
        if (entryName.contains("..") || entryName.contains("\0")) {
            log.warn("Detected potential Zip Slip path traversal in zip entry, skipping: {}", entryName);
            return null;
        }
        int lastSlash = Math.max(entryName.lastIndexOf('/'), entryName.lastIndexOf('\\'));
        String simpleName = (lastSlash >= 0) ? entryName.substring(lastSlash + 1) : entryName;
        return simpleName.isBlank() ? null : simpleName;
    }

    // ================== 核心持久化与序列化 ==================

    private String serializeConfigData(ConfigFileType type) {
        return switch (type) {
            case COMMANDS -> gson.toJson(commandRepository.findAll());
            case HISTORY -> gson.toJson(historyRepository.loadHistory());
            case KEYS -> gson.toJson(keyRepository.findAll());
            case PROJECTS -> gson.toJson(projectRepository.findAll());
            case SESSIONS -> {
                List<SessionConfig> sessions = sessionRepository.findAll();
                List<SessionConfig> encrypted = new ArrayList<>(sessions.size());
                for (SessionConfig s : sessions) {
                    if (s == null) continue;
                    SessionConfig copy = s.copy();
                    copy.setPassword(PasswordCrypto.encrypt(copy.getPassword()));
                    encrypted.add(copy);
                }
                yield gson.toJson(encrypted);
            }
        };
    }

    private int countRecords(ConfigFileType type, String json) {
        if (json == null || json.isBlank()) return 0;
        try {
            JsonElement el = JsonParser.parseString(json);
            if (!el.isJsonArray()) return 0;
            JsonArray arr = el.getAsJsonArray();
            if (type == ConfigFileType.COMMANDS) {
                // 统计所有分类下的命令总数
                int totalCmds = 0;
                for (JsonElement item : arr) {
                    if (item.isJsonObject()) {
                        JsonObject obj = item.getAsJsonObject();
                        if (obj.has("commands") && obj.get("commands").isJsonArray()) {
                            totalCmds += obj.getAsJsonArray("commands").size();
                        }
                    }
                }
                return Math.max(totalCmds, arr.size());
            }
            return arr.size();
        } catch (Exception e) {
            return 0;
        }
    }

    private void validateJsonSchema(ConfigFileType type, String json) {
        if (json == null || json.isBlank()) {
            throw new IllegalArgumentException("JSON content is empty for " + type.getFileName());
        }
        JsonElement root;
        try {
            root = JsonParser.parseString(json);
        } catch (Exception e) {
            throw new IllegalArgumentException("Invalid JSON syntax in " + type.getFileName() + ": " + e.getMessage(), e);
        }
        if (!root.isJsonArray()) {
            throw new IllegalArgumentException("Root element must be a JSON array in " + type.getFileName());
        }

        JsonArray arr = root.getAsJsonArray();
        for (JsonElement el : arr) {
            switch (type) {
                case COMMANDS -> {
                    if (!el.isJsonObject()) {
                        throw new IllegalArgumentException("Command category must be an object in " + type.getFileName());
                    }
                    JsonObject obj = el.getAsJsonObject();
                    if (!obj.has("name") || obj.get("name").getAsString().isBlank()) {
                        throw new IllegalArgumentException("Command category must have a non-empty name");
                    }
                }
                case HISTORY -> {
                    if (!el.isJsonPrimitive()) {
                        throw new IllegalArgumentException("History entry must be a string");
                    }
                }
                case KEYS -> {
                    if (!el.isJsonObject()) {
                        throw new IllegalArgumentException("Key entry must be an object");
                    }
                    JsonObject obj = el.getAsJsonObject();
                    if (!obj.has("name") || !obj.has("path")) {
                        throw new IllegalArgumentException("Key entry must contain 'name' and 'path'");
                    }
                }
                case PROJECTS -> {
                    if (!el.isJsonPrimitive() && !el.isJsonObject()) {
                        throw new IllegalArgumentException("Project entry must be a valid name");
                    }
                }
                case SESSIONS -> {
                    if (!el.isJsonObject()) {
                        throw new IllegalArgumentException("Session entry must be an object");
                    }
                    JsonObject obj = el.getAsJsonObject();
                    if (!obj.has("name") && !obj.has("host")) {
                        throw new IllegalArgumentException("Session entry must contain 'name' or 'host'");
                    }
                    if (obj.has("password") && !obj.get("password").isJsonNull()) {
                        String pwd = obj.get("password").getAsString();
                        if (!pwd.isEmpty() && !PasswordCrypto.isEncrypted(pwd)) {
                            throw new IllegalArgumentException("Session password must be encrypted with ENC(...) format");
                        }
                    }
                }
            }
        }
    }

    private int applyImportData(ConfigFileType type, String json, ImportStrategy strategy) {
        int count = 0;
        switch (type) {
            case COMMANDS -> {
                List<CommandCategory> imported = gson.fromJson(json, new TypeToken<List<CommandCategory>>() {}.getType());
                if (imported == null) imported = new ArrayList<>();
                if (strategy == ImportStrategy.OVERWRITE) {
                    commandRepository.saveAll(imported);
                    count = imported.size();
                } else {
                    List<CommandCategory> current = commandRepository.findAll();
                    Map<String, CommandCategory> map = new LinkedHashMap<>();
                    for (CommandCategory c : current) {
                        map.put(c.getName(), c);
                    }
                    for (CommandCategory imp : imported) {
                        if (map.containsKey(imp.getName())) {
                            CommandCategory existing = map.get(imp.getName());
                            List<CommandItem> items = new ArrayList<>(existing.getCommands() != null ? existing.getCommands() : Collections.emptyList());
                            if (imp.getCommands() != null) {
                                for (CommandItem cmd : imp.getCommands()) {
                                    boolean exists = items.stream().anyMatch(i -> Objects.equals(i.getName(), cmd.getName()));
                                    if (!exists) items.add(cmd);
                                }
                            }
                            existing.setCommands(items);
                        } else {
                            map.put(imp.getName(), imp);
                        }
                    }
                    List<CommandCategory> merged = new ArrayList<>(map.values());
                    commandRepository.saveAll(merged);
                    count = merged.size();
                }
                syncToDevWorkspaceJson(type.getFileName(), commandRepository.findAll());
            }
            case HISTORY -> {
                List<String> imported = gson.fromJson(json, new TypeToken<List<String>>() {}.getType());
                if (imported == null) imported = new ArrayList<>();
                if (strategy == ImportStrategy.OVERWRITE) {
                    historyRepository.saveAll(imported);
                    count = imported.size();
                } else {
                    List<String> current = new ArrayList<>(historyRepository.loadHistory());
                    for (String h : imported) {
                        if (h != null && !h.isBlank() && !current.contains(h.trim())) {
                            current.add(h.trim());
                        }
                    }
                    historyRepository.saveAll(current);
                    count = current.size();
                }
                syncToDevWorkspaceJson(type.getFileName(), historyRepository.loadHistory());
            }
            case KEYS -> {
                List<KeyConfig> imported = gson.fromJson(json, new TypeToken<List<KeyConfig>>() {}.getType());
                if (imported == null) imported = new ArrayList<>();
                File syncedKeysDir = new File(baseDir, "synced-keys");
                if (!syncedKeysDir.exists()) syncedKeysDir.mkdirs();
                for (KeyConfig k : imported) {
                    if (k != null && k.getEncryptedPrivateKey() != null && PasswordCrypto.isEncrypted(k.getEncryptedPrivateKey())) {
                        try {
                            String rawPem = PasswordCrypto.decrypt(k.getEncryptedPrivateKey());
                            File localFile = (k.getPath() != null && !k.getPath().isBlank())
                                    ? new File(k.getPath().startsWith("~/") || k.getPath().startsWith("~\\")
                                            ? System.getProperty("user.home", "") + File.separator + k.getPath().substring(2)
                                            : k.getPath())
                                    : null;
                            if (localFile == null || !localFile.isFile()) {
                                String safeName = k.getName() != null ? k.getName().trim().replaceAll("[^a-zA-Z0-9._-]", "_") : "key";
                                if (safeName.isBlank()) safeName = "id_synced_key";
                                String shortHash = Integer.toHexString(rawPem.hashCode());
                                File targetKey = new File(syncedKeysDir, safeName + "-" + shortHash + ".pem");
                                Files.writeString(targetKey.toPath(), rawPem, StandardCharsets.UTF_8);
                                k.setPath(targetKey.getAbsolutePath());
                            }
                        } catch (Exception e) {
                            log.debug("落地已解密私钥文件失败 [{}]: {}", k.getName(), e.getMessage());
                        }
                    }
                }
                if (strategy == ImportStrategy.OVERWRITE) {
                    keyRepository.saveAll(imported);
                    count = imported.size();
                } else {
                    List<KeyConfig> current = new ArrayList<>(keyRepository.findAll());
                    for (KeyConfig k : imported) {
                        if (k != null && k.getName() != null) {
                            current.removeIf(existing -> Objects.equals(existing.getName(), k.getName()));
                            current.add(k);
                        }
                    }
                    keyRepository.saveAll(current);
                    count = current.size();
                }
                syncToDevWorkspaceJson(type.getFileName(), keyRepository.findAll());
            }
            case PROJECTS -> {
                JsonArray arr = JsonParser.parseString(json).getAsJsonArray();
                List<String> imported = new ArrayList<>();
                for (JsonElement el : arr) {
                    if (el.isJsonPrimitive()) {
                        imported.add(el.getAsString().trim());
                    } else if (el.isJsonObject() && el.getAsJsonObject().has("name")) {
                        imported.add(el.getAsJsonObject().get("name").getAsString().trim());
                    }
                }
                if (strategy == ImportStrategy.OVERWRITE) {
                    projectRepository.saveAll(imported);
                    count = imported.size();
                } else {
                    Set<String> set = new LinkedHashSet<>(projectRepository.findAll());
                    set.addAll(imported);
                    List<String> merged = new ArrayList<>(set);
                    projectRepository.saveAll(merged);
                    count = merged.size();
                }
                syncToDevWorkspaceJson(type.getFileName(), projectRepository.findAll());
            }
            case SESSIONS -> {
                List<SessionConfig> imported = gson.fromJson(json, new TypeToken<List<SessionConfig>>() {}.getType());
                if (imported == null) imported = new ArrayList<>();
                // 解密还原内存明文凭据（密码、主机 IP、端口、用户名），对异常密文或跨机未匹配密文进行弹性容错
                for (SessionConfig imp : imported) {
                    if (imp != null) {
                        if (imp.getPassword() != null && !imp.getPassword().isEmpty()) {
                            if (!PasswordCrypto.isEncrypted(imp.getPassword())) {
                                throw new IllegalArgumentException("Session password must be encrypted: " + imp.getName());
                            }
                            try {
                                imp.setPassword(PasswordCrypto.decrypt(imp.getPassword()));
                            } catch (Exception e) {
                                log.warn("无法解密会话 [{}] 的密码凭据，置为空以保障配置顺利加载: {}", imp.getName(), e.getMessage());
                                imp.setPassword("");
                            }
                        }
                        if (imp.getRawHost() != null && PasswordCrypto.isEncrypted(imp.getRawHost())) {
                            try {
                                imp.setHost(PasswordCrypto.decrypt(imp.getRawHost()));
                            } catch (Exception e) {
                                String fallbackHost = (imp.getName() != null && !imp.getName().isBlank()) ? imp.getName().trim() : "";
                                log.warn("无法解密会话 [{}] 的主机地址，回退使用名称 [{}]", imp.getName(), fallbackHost);
                                imp.setHost(fallbackHost);
                            }
                        }
                        if (imp.getRawUsername() != null && PasswordCrypto.isEncrypted(imp.getRawUsername())) {
                            try {
                                imp.setUsername(PasswordCrypto.decrypt(imp.getRawUsername()));
                            } catch (Exception e) {
                                log.warn("无法解密会话 [{}] 的用户名，使用默认 root", imp.getName());
                                imp.setUsername("root");
                            }
                        }
                        if (imp.getRawPort() != null && PasswordCrypto.isEncrypted(imp.getRawPort())) {
                            try {
                                imp.setPort(Integer.parseInt(PasswordCrypto.decrypt(imp.getRawPort())));
                            } catch (Exception e) {
                                log.warn("无法解密会话 [{}] 的端口，使用默认 22", imp.getName());
                                imp.setPort(22);
                            }
                        }
                    }
                }
                if (strategy == ImportStrategy.OVERWRITE) {
                    sessionRepository.saveAll(imported);
                    count = imported.size();
                } else {
                    List<SessionConfig> current = new ArrayList<>(sessionRepository.findAll());
                    for (SessionConfig imp : imported) {
                        if (imp == null) continue;
                        current.removeIf(s -> (imp.getId() != null && imp.getId().equals(s.getId()))
                                || (imp.getName() != null && imp.getName().equals(s.getName())));
                        current.add(imp);
                    }
                    sessionRepository.saveAll(current);
                    count = current.size();
                }
                // 注：sessionRepository.saveAll 已自动完成加密落盘和开发态同步，无需且不可再使用明文调用 syncToDevWorkspaceJson
            }
        }
        return count;
    }

    private void syncToDevWorkspaceJson(String fileName, Object data) {
        if (!Boolean.getBoolean("bovinishell.dev.sync") || !AppConstants.APP_DATA_DIR.equals(baseDir)) {
            return; // 单元测试或常规运行杜绝污染源码模版，仅在显式启用 -Dbovinishell.dev.sync=true 时生效
        }
        try {
            File devFile = new File("src/main/resources/json/" + fileName);
            if (devFile.exists() && devFile.isFile()) {
                try (OutputStreamWriter writer = new OutputStreamWriter(new FileOutputStream(devFile), StandardCharsets.UTF_8)) {
                    gson.toJson(data, writer);
                    writer.write("\n");
                    writer.flush();
                }
                log.info("Synced imported data to dev workspace template: {}", devFile.getAbsolutePath());
            }
        } catch (Exception e) {
            log.warn("Failed to sync dev workspace template {}: {}", fileName, e.getMessage());
        }
    }

    private void triggerPostImportEvents() {
        try {
            EventBusManager.post(new LocalDataSavedEvent("ConfigImport"));
        } catch (Exception e) {
            log.debug("广播导入后事件失败: {}", e.getMessage());
        }
    }
}
