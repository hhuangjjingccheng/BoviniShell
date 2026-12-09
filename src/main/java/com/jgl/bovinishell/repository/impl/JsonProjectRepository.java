package com.jgl.bovinishell.repository.impl;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import com.google.gson.JsonElement;
import com.google.gson.JsonParser;
import com.google.inject.Inject;
import com.google.inject.Singleton;
import com.google.inject.name.Named;
import com.jgl.bovinishell.config.AppConstants;
import com.jgl.bovinishell.core.AppExecutors;
import com.jgl.bovinishell.infrastructure.storage.DataStorageService;
import com.jgl.bovinishell.infrastructure.storage.JsonFileDataStorageService;
import com.jgl.bovinishell.repository.ProjectRepository;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.io.File;
import java.io.FileOutputStream;
import java.io.InputStream;
import java.io.OutputStreamWriter;
import java.net.URL;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.StandardCopyOption;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicLong;
import java.util.concurrent.locks.ReentrantLock;

/**
 * 基于 JSON 文件的项目管理仓储实现。
 * <p>
 * 绑定 project_management.json，管理工程项目与终端会话分类。
 * 具备线程安全内存缓存、单调递增版本号竞态控制、开发态双轨同步以及单元测试沙箱隔离能力。
 */
@Singleton
public class JsonProjectRepository implements ProjectRepository {
    private static final Logger log = LoggerFactory.getLogger(JsonProjectRepository.class);
    private static final String PROJECTS_FILE = "project_management.json";
    private static final String PROJECTS_TEMPLATE = "/json/project_management.json";

    private final DataStorageService storageService;
    private final String baseDir;
    private final Gson gson;
    private final List<String> cache = new CopyOnWriteArrayList<>();
    private final ReentrantLock ioLock = new ReentrantLock();
    private final ReentrantLock persistChainLock = new ReentrantLock();
    private CompletableFuture<Void> pendingPersist = CompletableFuture.completedFuture(null);
    private final AtomicLong version = new AtomicLong(0);
    private long lastPersistedVersion = 0;
    private volatile boolean loaded = false;
    private volatile File devFileOverride = null;

    @Inject
    public JsonProjectRepository(DataStorageService storageService,
                                 @Named("app.data.dir") String baseDir) {
        this.storageService = storageService;
        this.baseDir = baseDir != null && !baseDir.isEmpty() ? baseDir : AppConstants.APP_DATA_DIR;
        this.gson = new GsonBuilder()
                .setPrettyPrinting()
                .disableHtmlEscaping()
                .create();
    }

    public JsonProjectRepository(DataStorageService storageService) {
        this(storageService, (storageService instanceof JsonFileDataStorageService s) ? s.getBaseDir() : AppConstants.APP_DATA_DIR);
    }

    /**
     * 设置自定义开发环境同步文件（供单元测试精确验证同步与清空行为）。
     */
    public void setDevFileForTesting(File devFile) {
        this.devFileOverride = devFile;
    }

    private void ensureLoaded() {
        if (loaded) {
            return;
        }
        ioLock.lock();
        try {
            if (loaded) {
                return;
            }
            List<String> list = null;
            File devFile = getDevWorkspaceFile();
            if (devFile != null && devFile.exists() && (devFileOverride != null || (AppConstants.APP_DATA_DIR.equals(baseDir) && !AppConstants.isUnitTestEnvironment()))) {
                try {
                    String raw = Files.readString(devFile.toPath(), StandardCharsets.UTF_8);
                    list = parseJsonContent(raw);
                } catch (Exception e) {
                    log.debug("读取开发环境 project_management.json 异常: {}", e.getMessage());
                }
            }

            if (list == null) {
                File runtimeFile = new File(baseDir, PROJECTS_FILE);
                if (runtimeFile.exists()) {
                    try {
                        String raw = Files.readString(runtimeFile.toPath(), StandardCharsets.UTF_8);
                        list = parseJsonContent(raw);
                    } catch (Exception e) {
                        log.debug("读取运行时 project_management.json 异常: {}", e.getMessage());
                    }
                }
            }

            if (list == null) {
                try (InputStream in = getClass().getResourceAsStream(PROJECTS_TEMPLATE)) {
                    if (in != null) {
                        String raw = new String(in.readAllBytes(), StandardCharsets.UTF_8);
                        list = parseJsonContent(raw);
                    }
                } catch (Exception e) {
                    log.debug("读取模板 project_management.json 异常: {}", e.getMessage());
                }
            }

            cache.clear();
            if (list != null) {
                for (String p : list) {
                    if (p != null && !p.trim().isEmpty() && !cache.contains(p.trim())) {
                        cache.add(p.trim());
                    }
                }
            }

            // 兜底保障至少存在默认分类
            if (!cache.contains(AppConstants.DEFAULT_FOLDER)) {
                cache.add(0, AppConstants.DEFAULT_FOLDER);
            }

            loaded = true;
            log.info("Loaded {} projects from {}", cache.size(), PROJECTS_FILE);
        } catch (Exception e) {
            log.warn("Failed to load projects from {}", PROJECTS_FILE, e);
            if (!cache.contains(AppConstants.DEFAULT_FOLDER)) {
                cache.add(AppConstants.DEFAULT_FOLDER);
            }
            loaded = true;
        } finally {
            ioLock.unlock();
        }
    }

    private List<String> parseJsonContent(String raw) {
        if (raw == null || raw.trim().isEmpty()) {
            return null;
        }
        try {
            JsonElement root = JsonParser.parseString(raw.trim());
            if (root.isJsonArray()) {
                List<String> result = new ArrayList<>();
                for (JsonElement el : root.getAsJsonArray()) {
                    if (el.isJsonPrimitive()) {
                        String s = el.getAsString().trim();
                        if (!s.isEmpty() && !result.contains(s)) {
                            result.add(s);
                        }
                    } else if (el.isJsonObject()) {
                        var obj = el.getAsJsonObject();
                        if (obj.has("name")) {
                            String s = obj.get("name").getAsString().trim();
                            if (!s.isEmpty() && !result.contains(s)) {
                                result.add(s);
                            }
                        }
                    }
                }
                return result;
            }
        } catch (Exception e) {
            log.warn("Failed to parse project json content: {}", e.getMessage());
        }
        return null;
    }

    @Override
    public List<String> findAll() {
        ensureLoaded();
        return Collections.unmodifiableList(new ArrayList<>(cache));
    }

    @Override
    public void saveAll(List<String> projects) {
        ensureLoaded();
        List<String> newCache = new ArrayList<>();
        if (projects != null) {
            for (String p : projects) {
                if (p != null && !p.trim().isEmpty() && !newCache.contains(p.trim())) {
                    newCache.add(p.trim());
                }
            }
        }
        if (!newCache.contains(AppConstants.DEFAULT_FOLDER)) {
            newCache.add(0, AppConstants.DEFAULT_FOLDER);
        }

        long v;
        ioLock.lock();
        try {
            cache.clear();
            cache.addAll(newCache);
            v = version.incrementAndGet();
        } finally {
            ioLock.unlock();
        }
        persistSync(newCache, v);
    }

    @Override
    public void addProject(String projectName) {
        if (projectName == null || projectName.trim().isEmpty()) {
            return;
        }
        ensureLoaded();
        String clean = projectName.trim();
        List<String> snapshot;
        long v;
        ioLock.lock();
        try {
            if (cache.contains(clean)) {
                return;
            }
            cache.add(clean);
            snapshot = new ArrayList<>(cache);
            v = version.incrementAndGet();
        } finally {
            ioLock.unlock();
        }
        persistAsync(snapshot, v);
    }

    @Override
    public void renameProject(String oldName, String newName) {
        if (oldName == null || newName == null || oldName.trim().isEmpty() || newName.trim().isEmpty()) {
            return;
        }
        ensureLoaded();
        String cleanOld = oldName.trim();
        String cleanNew = newName.trim();
        List<String> snapshot = null;
        long v = 0;
        ioLock.lock();
        try {
            int idx = cache.indexOf(cleanOld);
            if (idx >= 0) {
                cache.set(idx, cleanNew);
                snapshot = new ArrayList<>(cache);
                v = version.incrementAndGet();
            }
        } finally {
            ioLock.unlock();
        }
        if (snapshot != null) {
            persistAsync(snapshot, v);
        }
    }

    @Override
    public void deleteProject(String projectName, String fallbackProject) {
        if (projectName == null || projectName.trim().isEmpty()) {
            return;
        }
        ensureLoaded();
        String cleanName = projectName.trim();
        String fallback = (fallbackProject != null && !fallbackProject.isBlank())
                ? fallbackProject.trim()
                : AppConstants.DEFAULT_FOLDER;

        List<String> snapshot = null;
        long v = 0;
        ioLock.lock();
        try {
            if (!AppConstants.DEFAULT_FOLDER.equals(cleanName)) {
                cache.remove(cleanName);
            }
            if (!cache.contains(fallback)) {
                cache.add(fallback);
            }
            snapshot = new ArrayList<>(cache);
            v = version.incrementAndGet();
        } finally {
            ioLock.unlock();
        }
        persistAsync(snapshot, v);
    }

    @Override
    public boolean exists(String projectName) {
        if (projectName == null || projectName.trim().isEmpty()) {
            return false;
        }
        ensureLoaded();
        return cache.contains(projectName.trim());
    }

    @Override
    public void resetToDefault() {
        ensureLoaded();
        List<String> defaults = new ArrayList<>();
        defaults.add(AppConstants.DEFAULT_FOLDER);
        long v;
        ioLock.lock();
        try {
            cache.clear();
            cache.addAll(defaults);
            v = version.incrementAndGet();
        } finally {
            ioLock.unlock();
        }
        persistSync(defaults, v);
    }

    private void persistAsync(List<String> list, long v) {
        persistChainLock.lock();
        try {
            pendingPersist = AppExecutors.trackAsyncIoWrite(
                    pendingPersist.thenRunAsync(() -> persistSync(list, v), AppExecutors.io()));
        } catch (Throwable t) {
            persistSync(list, v);
        } finally {
            persistChainLock.unlock();
        }
    }

    /**
     * 等待当前所有已入队的异步落盘任务完成，防止后台 IO 线程在目录清理期间并发写入临时文件。
     */
    public void awaitPendingWrites(long timeout, TimeUnit unit) {
        CompletableFuture<Void> tail;
        persistChainLock.lock();
        try {
            tail = pendingPersist;
        } finally {
            persistChainLock.unlock();
        }
        try {
            tail.get(timeout, unit);
        } catch (Exception e) {
            log.debug("等待项目列表异步落盘完成时发生中断或超时: {}", e.getMessage());
        }
    }

    private void persistSync(List<String> list, long v) {
        ioLock.lock();
        try {
            if (v < lastPersistedVersion) {
                log.debug("Skipping stale persist task (version {} < {})", v, lastPersistedVersion);
                return;
            }
            lastPersistedVersion = v;
            try {
                // 1. 标准运行时持久化
                storageService.saveData(PROJECTS_FILE, list);

                // 2. 开发态双轨同步
                syncToDevWorkspace(list);
            } catch (Exception e) {
                log.error("Failed to persist projects: {}", e.getMessage(), e);
            }
        } finally {
            ioLock.unlock();
        }
    }

    private void syncToDevWorkspace(List<String> list) {
        if (devFileOverride == null && (!AppConstants.APP_DATA_DIR.equals(baseDir) || AppConstants.isUnitTestEnvironment())) {
            return;
        }
        try {
            File devFile = getDevWorkspaceFile();
            if (devFile != null) {
                writeJsonToFile(devFile, list);
                log.info("Successfully synced {} projects to dev workspace: {}", list.size(), devFile.getAbsolutePath());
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
            log.warn("Failed to sync projects to dev workspace json: {}", e.getMessage());
        }
    }

    private void writeJsonToFile(File file, List<String> list) throws Exception {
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
        File direct = new File("src/main/resources/json/project_management.json");
        if (direct.exists() && direct.isFile()) {
            return direct;
        }
        try {
            URL url = getClass().getResource(PROJECTS_TEMPLATE);
            if (url != null && "file".equalsIgnoreCase(url.getProtocol())) {
                File classFile = new File(url.toURI());
                File dir = classFile.getParentFile(); // json
                if (dir != null) dir = dir.getParentFile(); // classes
                if (dir != null) dir = dir.getParentFile(); // target
                if (dir != null) dir = dir.getParentFile(); // project root
                if (dir != null) {
                    File candidate = new File(dir, "src/main/resources/json/project_management.json");
                    if (candidate.exists()) {
                        return candidate;
                    }
                }
            }
        } catch (Exception e) {
            log.trace("定位开发环境 project_management.json 路径异常: {}", e.getMessage());
        }
        return null;
    }

    private File findTargetClassJsonFile() {
        try {
            URL url = getClass().getResource(PROJECTS_TEMPLATE);
            if (url != null && "file".equalsIgnoreCase(url.getProtocol())) {
                return new File(url.toURI());
            }
        } catch (Exception e) {
            log.trace("定位 target classes project_management.json 路径异常: {}", e.getMessage());
        }
        File targetFile = new File("target/classes/json/project_management.json");
        return targetFile.exists() ? targetFile : null;
    }
}
