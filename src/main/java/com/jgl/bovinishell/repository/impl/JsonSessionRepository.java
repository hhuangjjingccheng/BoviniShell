package com.jgl.bovinishell.repository.impl;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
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
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;

/**
 * 基于 JSON 文件的终端会话仓储实现。
 * <p>
 * 特性：
 * 1. 自动从 Classpath 释放默认 sessions.json 模板 (/json/sessions.json)；
 * 2. 运行时持久化到系统用户数据目录 (AppConstants.APP_DATA_DIR / sessions.json)；
 * 3. 开发态智能双向同步：处于工程源码开发环境时，自动将最新会话同步回写至 src/main/resources/json/sessions.json 与编译目录；
 * 4. 自动兼容旧版嵌套结构迁移 (folders -> sessions)，平铺平滑升级；
 * 5. 单元测试沙箱隔离与 devFileOverride 支持。
 */
@Singleton
public class JsonSessionRepository implements SessionRepository {
    private static final Logger log = LoggerFactory.getLogger(JsonSessionRepository.class);
    private static final String SESSIONS_FILE = "sessions.json";
    private static final String SESSIONS_TEMPLATE = "/json/sessions.json";

    private final DataStorageService storageService;
    private final String baseDir;
    private final Gson gson;
    private final Object ioLock = new Object();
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
        synchronized (ioLock) {
            migrateLegacySessionsFileIfNeeded();
            List<SessionConfig> list = null;
            File devFile = getDevWorkspaceFile();
            if (devFile != null && devFile.exists() && (devFileOverride != null || (AppConstants.APP_DATA_DIR.equals(baseDir) && !AppConstants.isUnitTestEnvironment()))) {
                try (InputStreamReader isr = new InputStreamReader(new FileInputStream(devFile), StandardCharsets.UTF_8)) {
                    list = gson.fromJson(isr, new TypeToken<List<SessionConfig>>() {}.getType());
                } catch (Exception ignored) {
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
            return list != null ? list : new ArrayList<>();
        }
    }

    @Override
    public void saveAll(List<SessionConfig> sessions) {
        synchronized (ioLock) {
            List<SessionConfig> listToSave = sessions != null ? sessions : new ArrayList<>();
            storageService.saveData(SESSIONS_FILE, listToSave);
            syncToDevWorkspace(listToSave);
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
        synchronized (ioLock) {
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
        }
    }

    @Override
    public void deleteById(String id) {
        if (id == null || id.isEmpty()) {
            return;
        }
        synchronized (ioLock) {
            List<SessionConfig> current = new ArrayList<>(findAll());
            boolean removed = current.removeIf(s -> id.equals(s.getId()));
            if (removed) {
                saveAll(current);
            }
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

            if (AppConstants.APP_DATA_DIR.equals(baseDir) && devFileOverride == null && !AppConstants.isUnitTestEnvironment()) {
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
        try (OutputStreamWriter writer = new OutputStreamWriter(new FileOutputStream(file), StandardCharsets.UTF_8)) {
            if (list == null || list.isEmpty()) {
                writer.write("[]\n");
            } else {
                gson.toJson(list, writer);
                writer.write("\n");
            }
            writer.flush();
        }
    }

    private File getDevWorkspaceFile() {
        if (devFileOverride != null) {
            return devFileOverride;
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
        } catch (Exception ignored) {
        }
        return null;
    }

    private File findTargetClassJsonFile() {
        try {
            URL url = getClass().getResource(SESSIONS_TEMPLATE);
            if (url != null && "file".equalsIgnoreCase(url.getProtocol())) {
                return new File(url.toURI());
            }
        } catch (Exception ignored) {
        }
        File targetFile = new File("target/classes/json/sessions.json");
        return targetFile.exists() ? targetFile : null;
    }

    /**
     * 兼容旧版本（嵌套 folders -> sessions 结构）的 sessions.json 幂等迁移。
     */
    private void migrateLegacySessionsFileIfNeeded() {
        File file = new File(baseDir, SESSIONS_FILE);
        if (!file.exists()) {
            return;
        }
        try {
            String raw = Files.readString(file.toPath(), StandardCharsets.UTF_8).trim();
            if (raw.isEmpty()) {
                return;
            }
            JsonElement root = JsonParser.parseString(raw);
            if (!root.isJsonObject()) {
                return; // 当前格式为 JSON 数组，无需迁移
            }
            JsonObject obj = root.getAsJsonObject();
            if (!obj.has("folders")) {
                return; // 不是旧版嵌套结构
            }
            LegacySessionsFile legacy = gson.fromJson(root, LegacySessionsFile.class);
            List<SessionConfig> flat = new ArrayList<>();
            if (legacy.folders != null) {
                for (LegacyFolder folder : legacy.folders) {
                    if (folder == null || folder.sessions == null) {
                        continue;
                    }
                    for (SessionConfig s : folder.sessions) {
                        if (s.getFolderName() == null || s.getFolderName().isEmpty()) {
                            s.setFolderName(folder.name);
                        }
                        flat.add(s);
                    }
                }
            }
            if (!flat.isEmpty()) {
                storageService.saveData(SESSIONS_FILE, flat);
                syncToDevWorkspace(flat);
                log.info("已将旧版嵌套 sessions.json（{} 个会话）自动平铺迁移为标准格式", flat.size());
            }
        } catch (Exception e) {
            log.warn("旧版 sessions.json 迁移检测失败，将回退到默认机制", e);
        }
    }

    private static class LegacySessionsFile {
        List<LegacyFolder> folders;
    }

    private static class LegacyFolder {
        String name;
        List<SessionConfig> sessions;
    }
}
