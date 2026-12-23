package com.jgl.bovinishell.repository.impl;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import com.google.gson.reflect.TypeToken;
import com.google.inject.Inject;
import com.google.inject.Singleton;
import com.google.inject.name.Named;
import com.jgl.bovinishell.config.AppConstants;
import com.jgl.bovinishell.config.SessionConfig;
import com.jgl.bovinishell.infrastructure.storage.DataStorageService;
import com.jgl.bovinishell.infrastructure.storage.JsonFileDataStorageService;
import com.jgl.bovinishell.repository.SessionRepository;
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
import java.nio.file.StandardCopyOption;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.locks.ReentrantLock;
import java.util.Optional;

import com.jgl.bovinishell.utils.PasswordCrypto;

/**
 * 基于 JSON 文件的终端会话仓储实现。
 * <p>
 * 特性：
 * 1. 自动从 Classpath 释放默认 sessions.json 模板 (/json/sessions.json)；
 * 2. 运行时持久化到系统用户数据目录 (AppConstants.APP_DATA_DIR / sessions.json)；
 * 3. 开发态智能双向同步：处于工程源码开发环境时，自动将最新会话同步回写至 src/main/resources/json/sessions.json 与编译目录；
 * 4. 单元测试沙箱隔离与 devFileOverride 支持；
 * 5. 密码凭据透明加解密：读取时自动还原明文，写入/同步时使用 AES-GCM 加密存储，保证凭据安全性。
 */
@Singleton
public class JsonSessionRepository implements SessionRepository {
    private static final Logger log = LoggerFactory.getLogger(JsonSessionRepository.class);
    private static final String SESSIONS_FILE = "sessions.json";
    private static final String SESSIONS_TEMPLATE = "/json/sessions.json";

    private final DataStorageService storageService;
    private final String baseDir;
    private final Gson gson;
    private final ReentrantLock ioLock = new ReentrantLock();
    private volatile File devFileOverride = null;

    @Inject
    public JsonSessionRepository(DataStorageService storageService,
                                 @Named("app.data.dir") String baseDir) {
        this.storageService = storageService;
        this.baseDir = baseDir != null && !baseDir.isEmpty() ? baseDir : AppConstants.APP_DATA_DIR;
        this.gson = new GsonBuilder()
                .setPrettyPrinting()
                .disableHtmlEscaping()
                .excludeFieldsWithModifiers(Modifier.TRANSIENT, Modifier.STATIC)
                .create();
    }

    public JsonSessionRepository(DataStorageService storageService) {
        this(storageService, (storageService instanceof JsonFileDataStorageService s) ? s.getBaseDir() : AppConstants.APP_DATA_DIR);
    }

    /**
     * 设置自定义开发环境同步文件（主要供单元测试精确验证同步与沙箱行为）。
     */
    public void setDevFileForTesting(File devFile) {
        this.devFileOverride = devFile;
    }

    @Override
    public List<SessionConfig> findAll() {
        ioLock.lock();
        try {
            List<SessionConfig> list = null;
            File devFile = getDevWorkspaceFile();
            if (devFile != null && devFile.exists() && (devFileOverride != null || (AppConstants.APP_DATA_DIR.equals(baseDir) && !AppConstants.isUnitTestEnvironment()))) {
                try (InputStreamReader isr = new InputStreamReader(new FileInputStream(devFile), StandardCharsets.UTF_8)) {
                    list = gson.fromJson(isr, new TypeToken<List<SessionConfig>>() {}.getType());
                } catch (Exception e) {
                    log.debug("从开发目录解析 sessions.json 异常: {}", e.getMessage());
                }
            }
            if (list == null) {
                list = storageService.loadData(
                        SESSIONS_FILE,
                        SESSIONS_TEMPLATE,
                        new TypeToken<List<SessionConfig>>() {},
                        ArrayList::new
                );
            }
            if (list == null) {
                return new ArrayList<>();
            }
            // 遍历解密密码与主机敏感字段，确保在业务内存中始终为真实明文；若检测到旧版静态种子密文则自动平滑升级
            boolean needsKeyUpgrade = false;
            for (SessionConfig s : list) {
                if (s != null) {
                    if (s.getPassword() != null && !s.getPassword().isEmpty()) {
                        if (!PasswordCrypto.isEncrypted(s.getPassword())) {
                            throw new IllegalArgumentException("Unencrypted session password detected for: " + s.getName());
                        }
                        if (PasswordCrypto.isLegacyCipherText(s.getPassword())) {
                            needsKeyUpgrade = true;
                        }
                        try {
                            s.setPassword(PasswordCrypto.decrypt(s.getPassword()));
                        } catch (Exception e) {
                            log.warn("解密会话 [{}] 密码异常，置为空以保证数据完整加载: {}", s.getName(), e.getMessage());
                            s.setPassword("");
                            needsKeyUpgrade = true;
                        }
                    }
                    if (s.getRawPrivateKeyPassphrase() != null && !s.getRawPrivateKeyPassphrase().isEmpty()) {
                        String rawPassphrase = s.getRawPrivateKeyPassphrase();
                        if (PasswordCrypto.isEncrypted(rawPassphrase)) {
                            if (PasswordCrypto.isLegacyCipherText(rawPassphrase)) {
                                needsKeyUpgrade = true;
                            }
                            try {
                                s.setPrivateKeyPassphrase(PasswordCrypto.decrypt(rawPassphrase));
                            } catch (Exception e) {
                                log.warn("解密会话 [{}] 私钥口令异常，置为空以保证数据完整加载: {}", s.getName(), e.getMessage());
                                s.setPrivateKeyPassphrase("");
                                needsKeyUpgrade = true;
                            }
                        } else {
                            // 兼容手工编辑的明文私钥口令，下次自动加密升级落盘
                            needsKeyUpgrade = true;
                        }
                    }
                    if (s.getRawHost() != null && PasswordCrypto.isEncrypted(s.getRawHost())) {
                        if (PasswordCrypto.isLegacyCipherText(s.getRawHost())) {
                            needsKeyUpgrade = true;
                        }
                        try {
                            s.setHost(PasswordCrypto.decrypt(s.getRawHost()));
                        } catch (Exception e) {
                            String fallback = (s.getName() != null && !s.getName().isBlank()) ? s.getName().trim() : "";
                            log.warn("解密会话 [{}] 主机地址异常，回退使用会话名称: {}", s.getName(), fallback);
                            s.setHost(fallback);
                            needsKeyUpgrade = true;
                        }
                    }
                    if (s.getRawUsername() != null && PasswordCrypto.isEncrypted(s.getRawUsername())) {
                        if (PasswordCrypto.isLegacyCipherText(s.getRawUsername())) {
                            needsKeyUpgrade = true;
                        }
                        try {
                            s.setUsername(PasswordCrypto.decrypt(s.getRawUsername()));
                        } catch (Exception e) {
                            log.warn("解密会话 [{}] 用户名异常，使用默认 root: {}", s.getName(), e.getMessage());
                            s.setUsername("root");
                            needsKeyUpgrade = true;
                        }
                    }
                    if (s.getRawPort() != null && PasswordCrypto.isEncrypted(s.getRawPort())) {
                        if (PasswordCrypto.isLegacyCipherText(s.getRawPort())) {
                            needsKeyUpgrade = true;
                        }
                        try {
                            s.setPort(Integer.parseInt(PasswordCrypto.decrypt(s.getRawPort())));
                        } catch (Exception e) {
                            log.debug("解密会话端口异常 [{}]: {}, 使用默认 22", s.getId(), e.getMessage());
                            s.setPort(22);
                            needsKeyUpgrade = true;
                        }
                    }
                }
            }
            if (needsKeyUpgrade) {
                try {
                    saveAll(list);
                } catch (Exception e) {
                    log.warn("保存密钥升级后的会话配置异常: {}", e.getMessage());
                }
            }
            return list;
        } finally {
            ioLock.unlock();
        }
    }

    @Override
    public void saveAll(List<SessionConfig> sessions) {
        ioLock.lock();
        try {
            List<SessionConfig> listToSave = sessions != null ? sessions : new ArrayList<>();
            // 深拷贝列表并加密密码，确保落盘与开发态同步均为密文，同时绝不修改调用方内存中的对象
            List<SessionConfig> encryptedList = new ArrayList<>(listToSave.size());
            for (SessionConfig s : listToSave) {
                if (s == null) continue;
                SessionConfig copy = s.copy();
                copy.setPassword(PasswordCrypto.encrypt(copy.getPassword()));
                copy.setRawPrivateKeyPassphrase(PasswordCrypto.encrypt(copy.getPrivateKeyPassphrase()));
                encryptedList.add(copy);
            }
            storageService.saveData(SESSIONS_FILE, encryptedList);
            syncToDevWorkspace(encryptedList);
        } finally {
            ioLock.unlock();
        }
    }

    @Override
    public Optional<SessionConfig> findById(String id) {
        if (id == null || id.isEmpty()) {
            return Optional.empty();
        }
        return findAll().stream()
                .filter(s -> id.equals(s.getId()))
                .findFirst();
    }

    @Override
    public Optional<SessionConfig> findByName(String name) {
        if (name == null || name.isEmpty()) {
            return Optional.empty();
        }
        return findAll().stream()
                .filter(s -> name.equals(s.getName()))
                .findFirst();
    }

    @Override
    public void save(SessionConfig session) {
        if (session == null) {
            return;
        }
        ioLock.lock();
        try {
            List<SessionConfig> current = new ArrayList<>(findAll());
            boolean replaced = false;
            for (int i = 0; i < current.size(); i++) {
                SessionConfig s = current.get(i);
                if ((session.getId() != null && session.getId().equals(s.getId()))
                        || (session.getName() != null && session.getName().equals(s.getName()))) {
                    current.set(i, session);
                    replaced = true;
                    break;
                }
            }
            if (!replaced) {
                current.add(session);
            }
            saveAll(current);
        } finally {
            ioLock.unlock();
        }
    }

    @Override
    public void deleteById(String id) {
        if (id == null || id.isEmpty()) {
            return;
        }
        ioLock.lock();
        try {
            List<SessionConfig> current = new ArrayList<>(findAll());
            boolean removed = current.removeIf(s -> id.equals(s.getId()));
            if (removed) {
                saveAll(current);
            }
        } finally {
            ioLock.unlock();
        }
    }

    private void syncToDevWorkspace(List<SessionConfig> list) {
        if (devFileOverride == null && (!AppConstants.APP_DATA_DIR.equals(baseDir) || AppConstants.isUnitTestEnvironment())) {
            return;
        }
        try {
            File devFile = getDevWorkspaceFile();
            if (devFile != null) {
                writeJsonToFile(devFile, list);
                log.info("Successfully synced {} sessions to dev workspace: {}", list.size(), devFile.getAbsolutePath());
            }

            if (Boolean.getBoolean("bovinishell.dev.sync")
                    && AppConstants.APP_DATA_DIR.equals(baseDir)
                    && devFileOverride == null
                    && !AppConstants.isUnitTestEnvironment()) {
                File targetClassFile = findTargetClassJsonFile();
                if (targetClassFile != null && targetClassFile.exists() && targetClassFile.canWrite()) {
                    writeJsonToFile(targetClassFile, list);
                }
            }
        } catch (Exception e) {
            log.warn("Failed to sync sessions to dev workspace json: {}", e.getMessage());
        }
    }

    private void writeJsonToFile(File file, List<SessionConfig> list) throws Exception {
        if (file.getParentFile() != null && !file.getParentFile().exists()) {
            file.getParentFile().mkdirs();
        }
        File tmpFile = new File(file.getParentFile(), file.getName() + ".tmp");
        try (OutputStreamWriter writer = new OutputStreamWriter(new FileOutputStream(tmpFile), StandardCharsets.UTF_8)) {
            if (list == null || list.isEmpty()) {
                writer.write("[]\n");
            } else {
                gson.toJson(list, writer);
                writer.write("\n");
            }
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
        File direct = new File("src/main/resources/json/sessions.json");
        if (direct.exists() && direct.isFile()) {
            return direct;
        }
        try {
            URL url = getClass().getResource(SESSIONS_TEMPLATE);
            if (url != null && "file".equalsIgnoreCase(url.getProtocol())) {
                File classFile = new File(url.toURI());
                File dir = classFile.getParentFile(); // json
                if (dir != null) dir = dir.getParentFile(); // classes
                if (dir != null) dir = dir.getParentFile(); // target
                if (dir != null) dir = dir.getParentFile(); // project root
                if (dir != null) {
                    File candidate = new File(dir, "src/main/resources/json/sessions.json");
                    if (candidate.exists()) {
                        return candidate;
                    }
                }
            }
        } catch (Exception e) {
            log.trace("定位开发环境 sessions.json 路径异常: {}", e.getMessage());
        }
        return null;
    }

    private File findTargetClassJsonFile() {
        try {
            URL url = getClass().getResource(SESSIONS_TEMPLATE);
            if (url != null && "file".equalsIgnoreCase(url.getProtocol())) {
                return new File(url.toURI());
            }
        } catch (Exception e) {
            log.trace("定位 target classes sessions.json 路径异常: {}", e.getMessage());
        }
        File targetFile = new File("target/classes/json/sessions.json");
        return targetFile.exists() ? targetFile : null;
    }

}
