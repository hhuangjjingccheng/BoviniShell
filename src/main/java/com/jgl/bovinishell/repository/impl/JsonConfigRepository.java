package com.jgl.bovinishell.repository.impl;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.google.inject.Inject;
import com.google.inject.Singleton;
import com.google.inject.name.Named;
import com.jgl.bovinishell.config.AppConfig;
import com.jgl.bovinishell.config.AppConstants;
import com.jgl.bovinishell.config.CloudSyncConfig;
import com.jgl.bovinishell.config.McpConfig;
import com.jgl.bovinishell.config.TerminalConfig;
import com.jgl.bovinishell.infrastructure.storage.DataStorageService;
import com.jgl.bovinishell.infrastructure.storage.JsonFileDataStorageService;
import com.jgl.bovinishell.repository.ConfigRepository;
import com.jgl.bovinishell.utils.PasswordCrypto;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.InputStreamReader;
import java.io.OutputStreamWriter;
import java.lang.reflect.Modifier;
import java.net.URL;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.concurrent.locks.ReentrantLock;
import java.nio.file.StandardCopyOption;

/**
 * 基于 JSON 文件的全局配置仓储实现。
 * <p>
 * 特性与架构优化：
 * 1. **高性能内存缓存**：采用 volatile 引用与互斥锁，避免重复的磁盘 I/O 和 JSON 反序列化开销；
 * 2. **开发态智能双向同步 (Dev Workspace Dual-Sync)**：在 IDE/源码开发环境运行时，保存配置除写入操作系统运行时目录外，
 *    自动回写工程源码 {@code src/main/resources/json/app_config.json} 与 {@code target/classes}，提供极致的所见即所得开发体验；
 * 3. **沙箱隔离与测试保障**：支持 {@link #setDevFileForTesting(File)}，确保单元测试沙箱环境下精准测试且不污染工程真实源码；
 * 4. **领域纯净解耦**：仅负责全局应用基础偏好（主题、语言、Java路径、界面字体字号等），不混入已拆分的会话、项目、密钥领域数据。
 */
@Singleton
public class JsonConfigRepository implements ConfigRepository {
    private static final Logger log = LoggerFactory.getLogger(JsonConfigRepository.class);
    private static final String CONFIG_FILE_NAME = "app_config.json";
    private static final String CONFIG_TEMPLATE_PATH = "/json/app_config.json";

    private final DataStorageService storageService;
    private final String baseDir;
    private final Gson gson;
    private final ReentrantLock ioLock = new ReentrantLock();

    private volatile AppConfig cachedConfig = null;
    private volatile File devFileOverride = null;

    @Inject
    public JsonConfigRepository(DataStorageService storageService,
                                @Named("app.data.dir") String baseDir) {
        this.storageService = storageService;
        this.baseDir = baseDir != null && !baseDir.isEmpty() ? baseDir : AppConstants.APP_DATA_DIR;
        this.gson = new GsonBuilder()
                .setPrettyPrinting()
                .disableHtmlEscaping()
                .excludeFieldsWithModifiers(Modifier.TRANSIENT, Modifier.STATIC)
                .create();
    }

    public JsonConfigRepository(DataStorageService storageService) {
        this(storageService, (storageService instanceof JsonFileDataStorageService s) ? s.getBaseDir() : AppConstants.APP_DATA_DIR);
    }

    /**
     * 设置自定义开发环境同步文件（主要供单元测试精确验证同步与沙箱隔离）。
     */
    public void setDevFileForTesting(File devFile) {
        this.devFileOverride = devFile;
    }

    @Override
    public AppConfig loadConfig() {
        if (cachedConfig != null) {
            return cachedConfig;
        }
        ioLock.lock();
        try {
            if (cachedConfig != null) {
                return cachedConfig;
            }
            AppConfig config = null;
            File devFile = getDevWorkspaceFile();
            if (devFile != null && devFile.exists() && (devFileOverride != null || (AppConstants.APP_DATA_DIR.equals(baseDir) && !AppConstants.isUnitTestEnvironment()))) {
                try (InputStreamReader isr = new InputStreamReader(new FileInputStream(devFile), StandardCharsets.UTF_8)) {
                    config = gson.fromJson(isr, AppConfig.class);
                } catch (Exception e) {
                    log.debug("从开发目录解析 app_config.json 异常: {}", e.getMessage());
                }
            }
            if (config == null) {
                config = storageService.loadData(
                        CONFIG_FILE_NAME,
                        CONFIG_TEMPLATE_PATH,
                        AppConfig.class,
                        AppConfig::new
                );
            }
            if (config == null) {
                config = new AppConfig();
            }
            migrateLegacyTerminalConfigIfNeeded(config);
            syncSharedPassphraseIfConfigured(config);
            cachedConfig = config;
            return cachedConfig;
        } finally {
            ioLock.unlock();
        }
    }

    private void migrateLegacyTerminalConfigIfNeeded(AppConfig config) {
        if (config == null) {
            return;
        }
        if (config.getTerminal() == null) {
            config.setTerminal(new TerminalConfig());
        }
        try {
            File runtimeFile = new File(baseDir, CONFIG_FILE_NAME);
            if (runtimeFile.exists()) {
                String raw = Files.readString(runtimeFile.toPath(), StandardCharsets.UTF_8);
                if (raw.contains("\"terminalFontFamily\"") && !raw.contains("\"terminal\"")) {
                    JsonObject obj = JsonParser.parseString(raw).getAsJsonObject();
                    TerminalConfig tc = config.getTerminal();
                    if (obj.has("terminalFontFamily")) tc.setFontFamily(obj.get("terminalFontFamily").getAsString());
                    if (obj.has("terminalFontSize")) tc.setFontSize(obj.get("terminalFontSize").getAsInt());
                    if (obj.has("terminalCursorShape")) tc.setCursorShape(obj.get("terminalCursorShape").getAsString());
                    if (obj.has("terminalCursorBlink")) tc.setCursorBlink(obj.get("terminalCursorBlink").getAsBoolean());
                    if (obj.has("defaultPort")) tc.setDefaultPort(obj.get("defaultPort").getAsInt());
                    if (!AppConstants.isUnitTestEnvironment() || devFileOverride != null || !AppConstants.APP_DATA_DIR.equals(baseDir)) {
                        storageService.saveData(CONFIG_FILE_NAME, config);
                        log.info("Successfully migrated legacy flat terminal config to nested terminal object");
                    }
                }
            }
            upgradeSensitiveConfigFieldsIfNeeded(config);
        } catch (Exception e) {
            log.debug("No legacy terminal migration needed or failed: {}", e.getMessage());
        }
    }

    private void upgradeSensitiveConfigFieldsIfNeeded(AppConfig config) {
        boolean upgraded = false;
        CloudSyncConfig cs = config.getCloudSync();
        if (cs != null) {
            if (!cs.isEnabled() && (cs.getLastSyncedRevision() > 0 || cs.hasValidBackendCredentials())) {
                cs.setEnabled(true);
                upgraded = true;
            }
            if (PasswordCrypto.isLegacyCipherText(cs.getEncryptedMasterPassword())) {
                cs.setEncryptedMasterPassword(PasswordCrypto.encrypt(cs.getEncryptedMasterPassword()));
                upgraded = true;
            }
            if (PasswordCrypto.isLegacyCipherText(cs.getEncryptedAccessToken())) {
                cs.setEncryptedAccessToken(PasswordCrypto.encrypt(cs.getEncryptedAccessToken()));
                upgraded = true;
            }
            if (PasswordCrypto.isLegacyCipherText(cs.getEncryptedWebDavPassword())) {
                cs.setEncryptedWebDavPassword(PasswordCrypto.encrypt(cs.getEncryptedWebDavPassword()));
                upgraded = true;
            }
        }
        McpConfig mcp = config.getMcp();
        if (mcp != null && "bs_mcp_default_token_auto_replaced".equals(mcp.getRawAuthToken())) {
            mcp.setAuthToken(McpConfig.generateRandomToken());
            upgraded = true;
        }
        if (upgraded && (!AppConstants.isUnitTestEnvironment() || devFileOverride != null || !AppConstants.APP_DATA_DIR.equals(baseDir))) {
            storageService.saveData(CONFIG_FILE_NAME, config);
        }
    }

    private void syncSharedPassphraseIfConfigured(AppConfig config) {
        if (config == null || AppConstants.isUnitTestEnvironment()) {
            return;
        }
        CloudSyncConfig cs = config.getCloudSync();
        if (cs != null && cs.getProviderTypeEnum().isGitRepositoryMode()) {
            String masterPlain = cs.getMasterPasswordPlain();
            if (!masterPlain.isBlank()) {
                PasswordCrypto.configureSharedPassphrase(masterPlain);
            }
        }
    }

    @Override
    public void saveConfig(AppConfig config) {
        AppConfig toSave = config != null ? config : new AppConfig();
        ioLock.lock();
        try {
            cachedConfig = toSave;
            syncSharedPassphraseIfConfigured(toSave);
            try {
                // 1. 标准运行时持久化到系统用户数据目录 (APP_DATA_DIR)
                // 单元测试沙箱隔离保障：在单测环境且未指定显式覆盖时，严禁污染系统用户真实目录 (APP_DATA_DIR)，防止覆盖真实壁纸配置
                if (!AppConstants.isUnitTestEnvironment() || devFileOverride != null || !AppConstants.APP_DATA_DIR.equals(baseDir)) {
                    storageService.saveData(CONFIG_FILE_NAME, toSave);
                }

                // 2. 开发态智能双轨同步到工程源码 src/main/resources/json/app_config.json
                syncToDevWorkspace(toSave);
            } catch (Exception e) {
                log.error("Failed to save config: {}", e.getMessage(), e);
            }
        } finally {
            ioLock.unlock();
        }
    }

    @Override
    public AppConfig reloadConfig() {
        ioLock.lock();
        try {
            cachedConfig = null;
            return loadConfig();
        } finally {
            ioLock.unlock();
        }
    }

    private void syncToDevWorkspace(AppConfig config) {
        if (devFileOverride == null && (!AppConstants.APP_DATA_DIR.equals(baseDir) || AppConstants.isUnitTestEnvironment())) {
            return;
        }
        try {
            File devFile = getDevWorkspaceFile();
            if (devFile != null) {
                writeJsonToFile(devFile, config);
                log.info("Successfully synced app_config to dev workspace: {}", devFile.getAbsolutePath());
            }

            if (Boolean.getBoolean("bovinishell.dev.sync")
                    && AppConstants.APP_DATA_DIR.equals(baseDir)
                    && devFileOverride == null
                    && !AppConstants.isUnitTestEnvironment()) {
                File targetClassFile = findTargetClassJsonFile();
                if (targetClassFile != null && targetClassFile.exists() && targetClassFile.canWrite()) {
                    writeJsonToFile(targetClassFile, config);
                }
            }
        } catch (Exception e) {
            log.warn("Failed to sync app_config to dev workspace json: {}", e.getMessage());
        }
    }

    private void writeJsonToFile(File file, AppConfig config) throws Exception {
        if (file.getParentFile() != null && !file.getParentFile().exists()) {
            file.getParentFile().mkdirs();
        }
        File tmpFile = new File(file.getParentFile(), file.getName() + ".tmp");
        try (OutputStreamWriter writer = new OutputStreamWriter(new FileOutputStream(tmpFile), StandardCharsets.UTF_8)) {
            gson.toJson(config != null ? config : new AppConfig(), writer);
            writer.write("\n");
            writer.flush();
        }
        try {
            Files.move(tmpFile.toPath(), file.toPath(),
                    StandardCopyOption.REPLACE_EXISTING,
                    StandardCopyOption.ATOMIC_MOVE);
        } catch (Exception moveEx) {
            Files.move(tmpFile.toPath(), file.toPath(), StandardCopyOption.REPLACE_EXISTING);
        }
    }

    private File getDevWorkspaceFile() {
        if (devFileOverride != null) {
            return devFileOverride;
        }
        if (!Boolean.getBoolean("bovinishell.dev.sync")) {
            return null;
        }
        File direct = new File("src/main/resources/json/app_config.json");
        if (direct.exists() && direct.isFile()) {
            return direct;
        }
        try {
            URL url = getClass().getResource(CONFIG_TEMPLATE_PATH);
            if (url != null && "file".equalsIgnoreCase(url.getProtocol())) {
                File classFile = new File(url.toURI());
                File dir = classFile.getParentFile(); // json
                if (dir != null) dir = dir.getParentFile(); // classes
                if (dir != null) dir = dir.getParentFile(); // target
                if (dir != null) dir = dir.getParentFile(); // project root
                if (dir != null) {
                    File candidate = new File(dir, "src/main/resources/json/app_config.json");
                    if (candidate.exists()) {
                        return candidate;
                    }
                }
            }
        } catch (Exception e) {
            log.trace("定位开发环境 app_config.json 路径异常: {}", e.getMessage());
        }
        return null;
    }

    private File findTargetClassJsonFile() {
        try {
            URL url = getClass().getResource(CONFIG_TEMPLATE_PATH);
            if (url != null && "file".equalsIgnoreCase(url.getProtocol())) {
                return new File(url.toURI());
            }
        } catch (Exception e) {
            log.trace("定位 target classes app_config.json 路径异常: {}", e.getMessage());
        }
        File targetFile = new File("target/classes/json/app_config.json");
        return targetFile.exists() ? targetFile : null;
    }
}
