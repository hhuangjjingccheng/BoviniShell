package com.jgl.bovinishell.repository.impl;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import com.google.gson.reflect.TypeToken;
import com.google.inject.Inject;
import com.google.inject.Singleton;
import com.google.inject.name.Named;
import com.jgl.bovinishell.config.AppConstants;
import com.jgl.bovinishell.core.AppExecutors;
import com.jgl.bovinishell.infrastructure.storage.DataStorageService;
import com.jgl.bovinishell.infrastructure.storage.JsonFileDataStorageService;
import com.jgl.bovinishell.repository.HistoryRepository;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.InputStreamReader;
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
 * 基于 JSON 文件与内存缓存的命令历史仓储实现。
 * <p>
 * 特性：
 * 1. 自动从 Classpath 释放默认 history.json 模板 (/json/history.json)；
 * 2. 运行时持久化到系统用户数据目录 (AppConstants.APP_DATA_DIR / history.json)；
 * 3. 开发态智能双向同步：处于工程源码开发环境时，自动将最新命令历史（及清空状态）同步回写至 src/main/resources/json/history.json；
 * 4. 清空操作强一致性保证：点击清空列表后，立即同步刷盘清空文件，写回 "[]\n"；
 * 5. 线程安全的读写锁与高并发访问支持。
 */
@Singleton
public class JsonHistoryRepository implements HistoryRepository {
    private static final Logger log = LoggerFactory.getLogger(JsonHistoryRepository.class);
    private static final String HISTORY_FILE = "history.json";
    private static final String HISTORY_TEMPLATE = "/json/history.json";
    private static final int MAX_HISTORY_SIZE = 500;

    private final DataStorageService storageService;
    private final String baseDir;
    private final Gson gson;
    private final List<String> historyList = new CopyOnWriteArrayList<>();
    private final ReentrantLock saveLock = new ReentrantLock();
    private final ReentrantLock persistChainLock = new ReentrantLock();
    private CompletableFuture<Void> pendingPersist = CompletableFuture.completedFuture(null);
    private final AtomicLong version = new AtomicLong(0);
    private long lastPersistedVersion = 0;
    private volatile boolean loaded = false;
    private volatile File devFileOverride = null;

    @Inject
    public JsonHistoryRepository(DataStorageService storageService,
                                 @Named("app.data.dir") String baseDir) {
        this.storageService = storageService;
        this.baseDir = baseDir != null && !baseDir.isEmpty() ? baseDir : AppConstants.APP_DATA_DIR;
        this.gson = new GsonBuilder()
                .setPrettyPrinting()
                .disableHtmlEscaping()
                .create();
    }

    public JsonHistoryRepository(DataStorageService storageService) {
        this(storageService, (storageService instanceof JsonFileDataStorageService s) ? s.getBaseDir() : AppConstants.APP_DATA_DIR);
    }

    /**
     * 设置自定义开发环境同步文件（主要供单元测试精确验证同步与清空行为）。
     */
    public void setDevFileForTesting(File devFile) {
        this.devFileOverride = devFile;
    }

    private void ensureLoaded() {
        if (loaded) {
            return;
        }
        saveLock.lock();
        try {
            if (loaded) {
                return;
            }
            List<String> list = null;
            File devFile = getDevWorkspaceFile();
            if (devFile != null && devFile.exists() && (devFileOverride != null || (AppConstants.APP_DATA_DIR.equals(baseDir) && !AppConstants.isUnitTestEnvironment()))) {
                try (InputStreamReader isr = new InputStreamReader(new FileInputStream(devFile), StandardCharsets.UTF_8)) {
                    list = gson.fromJson(isr, new TypeToken<List<String>>() {}.getType());
                } catch (Exception e) {
                    log.debug("从开发目录解析 history.json 异常: {}", e.getMessage());
                }
            }
            if (list == null) {
                list = storageService.loadData(
                        HISTORY_FILE,
                        HISTORY_TEMPLATE,
                        new TypeToken<List<String>>() {},
                        ArrayList::new
                );
            }
            if ((list == null || list.isEmpty()) && AppConstants.APP_DATA_DIR.equals(baseDir)) {
                File legacyFile = new File(baseDir, "command_history.json");
                File standardFile = new File(baseDir, HISTORY_FILE);
                if (!standardFile.exists() && legacyFile.exists()) {
                    try {
                        String raw = Files.readString(legacyFile.toPath(), StandardCharsets.UTF_8);
                        List<String> legacyList = gson.fromJson(raw, new TypeToken<List<String>>() {}.getType());
                        if (legacyList != null && !legacyList.isEmpty()) {
                            list = legacyList;
                            log.info("Migrated {} history records from legacy command_history.json", legacyList.size());
                        }
                    } catch (Exception e) {
                        log.debug("从旧版 command_history.json 迁移异常: {}", e.getMessage());
                    }
                }
            }
            historyList.clear();
            if (list != null) {
                for (String cmd : list) {
                    if (cmd != null && !cmd.trim().isEmpty() && !historyList.contains(cmd.trim())) {
                        historyList.add(cmd.trim());
                    }
                }
            }
            loaded = true;
            log.info("Loaded {} command history records from {}", historyList.size(), HISTORY_FILE);
        } catch (Exception e) {
            log.warn("Failed to load command history from {}", HISTORY_FILE, e);
            loaded = true;
        } finally {
            saveLock.unlock();
        }
    }

    @Override
    public List<String> loadHistory() {
        ensureLoaded();
        return Collections.unmodifiableList(new ArrayList<>(historyList));
    }

    @Override
    public void addHistory(String command) {
        if (command == null) {
            return;
        }
        String trimmed = command.trim();
        if (trimmed.isEmpty()) {
            return;
        }

        ensureLoaded();
        List<String> snapshot;
        long v;
        saveLock.lock();
        try {
            historyList.remove(trimmed);
            historyList.add(0, trimmed);
            while (historyList.size() > MAX_HISTORY_SIZE) {
                historyList.remove(historyList.size() - 1);
            }
            snapshot = new ArrayList<>(historyList);
            v = version.incrementAndGet();
        } finally {
            saveLock.unlock();
        }
        persistAsync(snapshot, v);
    }

    @Override
    public void removeHistory(String command) {
        if (command == null || command.trim().isEmpty()) {
            return;
        }
        String trimmed = command.trim();
        ensureLoaded();
        List<String> snapshot = null;
        long v = 0;
        saveLock.lock();
        try {
            boolean removed = historyList.remove(trimmed);
            if (removed) {
                snapshot = new ArrayList<>(historyList);
                v = version.incrementAndGet();
            }
        } finally {
            saveLock.unlock();
        }
        if (snapshot != null) {
            persistAsync(snapshot, v);
        }
    }

    @Override
    public void clearHistory() {
        ensureLoaded();
        List<String> emptySnapshot;
        long v;
        saveLock.lock();
        try {
            historyList.clear();
            emptySnapshot = new ArrayList<>();
            v = version.incrementAndGet();
        } finally {
            saveLock.unlock();
        }
        // 清空列表时执行同步强一致性持久化，确保文件立即变为空数组 []
        persistSync(emptySnapshot, v);
    }

    @Override
    public void saveHistory() {
        ensureLoaded();
        List<String> snapshot;
        long v;
        saveLock.lock();
        try {
            snapshot = new ArrayList<>(historyList);
            v = version.incrementAndGet();
        } finally {
            saveLock.unlock();
        }
        persistSync(snapshot, v);
    }

    @Override
    public void saveAll(List<String> history) {
        ensureLoaded();
        List<String> snapshot;
        long v;
        saveLock.lock();
        try {
            historyList.clear();
            if (history != null) {
                for (String cmd : history) {
                    if (cmd != null && !cmd.trim().isEmpty() && !historyList.contains(cmd.trim())) {
                        historyList.add(cmd.trim());
                    }
                }
            }
            snapshot = new ArrayList<>(historyList);
            v = version.incrementAndGet();
        } finally {
            saveLock.unlock();
        }
        persistSync(snapshot, v);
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
     * 等待当前所有已入队的异步落盘任务完成，防止后台 IO 线程在目录清理（如测试 @TempDir）期间并发写入临时文件。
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
            log.debug("等待命令历史异步落盘完成时发生中断或超时: {}", e.getMessage());
        }
    }

    private void persistSync(List<String> list, long v) {
        saveLock.lock();
        try {
            if (v < lastPersistedVersion) {
                log.debug("Skipping stale persist task (version {} < {})", v, lastPersistedVersion);
                return;
            }
            lastPersistedVersion = v;
            try {
                // 1. 标准持久化到运行时数据目录
                storageService.saveData(HISTORY_FILE, list);

                // 2. 开发态智能同步到工程源码中的 src/main/resources/json/history.json
                syncToDevWorkspace(list);
            } catch (Exception e) {
                log.error("Failed to persist command history: {}", e.getMessage(), e);
            }
        } finally {
            saveLock.unlock();
        }
    }

    private void syncToDevWorkspace(List<String> list) {
        // 如果未处于标准运行时目录且未显式指定测试覆盖文件，或处于单元测试环境，则避免污染源码
        if (devFileOverride == null && (!AppConstants.APP_DATA_DIR.equals(baseDir) || AppConstants.isUnitTestEnvironment())) {
            return;
        }
        try {
            File devFile = getDevWorkspaceFile();
            if (devFile != null) {
                writeJsonToFile(devFile, list);
                log.info("Successfully synced {} history commands to dev workspace: {}", list.size(), devFile.getAbsolutePath());
            }

            // 仅在显式开启开发态双向同步时同步 targetClassFile，杜绝污染 classpath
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
            log.warn("Failed to sync history to dev workspace json: {}", e.getMessage());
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
        File direct = new File("src/main/resources/json/history.json");
        if (direct.exists() && direct.isFile()) {
            return direct;
        }
        try {
            URL url = getClass().getResource(HISTORY_TEMPLATE);
            if (url != null && "file".equalsIgnoreCase(url.getProtocol())) {
                File classFile = new File(url.toURI());
                File dir = classFile.getParentFile(); // json
                if (dir != null) dir = dir.getParentFile(); // classes
                if (dir != null) dir = dir.getParentFile(); // target
                if (dir != null) dir = dir.getParentFile(); // project root
                if (dir != null) {
                    File candidate = new File(dir, "src/main/resources/json/history.json");
                    if (candidate.exists()) {
                        return candidate;
                    }
                }
            }
        } catch (Exception e) {
            log.trace("定位开发环境 history.json 路径异常: {}", e.getMessage());
        }
        return null;
    }

    private File findTargetClassJsonFile() {
        try {
            URL url = getClass().getResource(HISTORY_TEMPLATE);
            if (url != null && "file".equalsIgnoreCase(url.getProtocol())) {
                return new File(url.toURI());
            }
        } catch (Exception e) {
            log.trace("定位 target classes history.json 路径异常: {}", e.getMessage());
        }
        File targetFile = new File("target/classes/json/history.json");
        return targetFile.exists() ? targetFile : null;
    }
}
