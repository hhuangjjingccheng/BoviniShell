package com.jgl.bovinishell.repository.impl;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import com.google.gson.reflect.TypeToken;
import com.google.inject.Inject;
import com.google.inject.Singleton;
import com.google.inject.name.Named;
import com.jgl.bovinishell.config.AppConstants;
import com.jgl.bovinishell.core.AppExecutors;
import com.jgl.bovinishell.core.EventBusManager;
import com.jgl.bovinishell.core.event.NewNotificationEvent;
import com.jgl.bovinishell.infrastructure.storage.DataStorageService;
import com.jgl.bovinishell.infrastructure.storage.JsonFileDataStorageService;
import com.jgl.bovinishell.model.NotificationItem;
import com.jgl.bovinishell.repository.NotificationRepository;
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
import java.util.Collections;
import java.util.List;
import java.util.Objects;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.locks.ReentrantLock;

/**
 * 基于本地 JSON 文件的系统通知仓储实现。
 * <p>
 * 特性：
 * 1. 自动从 Classpath 释放默认 notifications.json 模板；
 * 2. 运行时持久化到系统用户数据目录 (AppConstants.APP_DATA_DIR / notifications.json)；
 * 3. 开发态智能双向同步：处于工程源码开发环境时，自动将最新通知（及清空状态）同步回写至 src/main/resources/json/notifications.json；
 * 4. 监听 NewNotificationEvent 事件总线，实现全局自动捕获与落盘；
 * 5. 单元测试沙箱隔离与 devFileOverride 支持，彻底避免测试环境污染源码工程。
 */
@Singleton
public class JsonNotificationRepository implements NotificationRepository {
    private static final Logger log = LoggerFactory.getLogger(JsonNotificationRepository.class);
    private static final String NOTIFICATIONS_FILE = "notifications.json";
    private static final String NOTIFICATIONS_TEMPLATE = "/json/notifications.json";
    private static final int MAX_NOTIFICATIONS = 200;

    private final DataStorageService storageService;
    private final String baseDir;
    private final Gson gson;
    private final List<NotificationItem> cache = new CopyOnWriteArrayList<>();
    private final ReentrantLock ioLock = new ReentrantLock();
    private final ReentrantLock persistChainLock = new ReentrantLock();
    private CompletableFuture<Void> pendingPersist = CompletableFuture.completedFuture(null);
    private volatile EventBusManager.Subscription notificationSubscription;
    private volatile boolean loaded = false;
    private volatile boolean wasExplicitlyCleared = false;
    private volatile File devFileOverride = null;

    @Inject
    public JsonNotificationRepository(DataStorageService storageService,
                                      EventBusManager eventBusManager,
                                      @Named("app.data.dir") String baseDir) {
        this.storageService = storageService;
        this.baseDir = baseDir != null && !baseDir.isEmpty() ? baseDir : AppConstants.APP_DATA_DIR;
        this.gson = new GsonBuilder()
                .setPrettyPrinting()
                .excludeFieldsWithModifiers(Modifier.TRANSIENT, Modifier.STATIC)
                .create();

        // 订阅全局通知事件总线，实现全系统通知的统一自动化持久化
        if (eventBusManager != null) {
            try {
                this.notificationSubscription = eventBusManager.doSubscribe(NewNotificationEvent.class, event -> {
                    if (event != null && event.getItem() != null) {
                        add(event.getItem());
                    }
                }, EventBusManager.ThreadMode.BACKGROUND);
            } catch (Throwable t) {
                log.warn("Failed to subscribe to NewNotificationEvent in JsonNotificationRepository: {}", t.getMessage());
            }
        }
    }

    public JsonNotificationRepository(DataStorageService storageService, EventBusManager eventBusManager) {
        this(storageService, eventBusManager,
                (storageService instanceof JsonFileDataStorageService s) ? s.getBaseDir() : AppConstants.APP_DATA_DIR);
    }

    public JsonNotificationRepository(DataStorageService storageService) {
        this(storageService, null);
    }

    /**
     * 设置自定义开发环境同步文件（主要供单元测试精确验证同步与沙箱隔离）。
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
            List<NotificationItem> list = null;
            File devFile = findDevWorkspaceJsonFile();
            if (devFile != null && devFile.exists() && (devFileOverride != null || (AppConstants.APP_DATA_DIR.equals(baseDir) && !AppConstants.isUnitTestEnvironment()))) {
                try (InputStreamReader isr = new InputStreamReader(new FileInputStream(devFile), StandardCharsets.UTF_8)) {
                    list = gson.fromJson(isr, new TypeToken<List<NotificationItem>>() {}.getType());
                } catch (Exception e) {
                    log.debug("从开发目录解析 notifications.json 异常: {}", e.getMessage());
                }
            }
            if (list == null) {
                list = storageService.loadData(
                        NOTIFICATIONS_FILE,
                        NOTIFICATIONS_TEMPLATE,
                        new TypeToken<List<NotificationItem>>() {},
                        ArrayList::new
                );
            }
            cache.clear();
            if (list != null) {
                cache.addAll(list);
            }
            loaded = true;
            log.info("Loaded {} notifications from storage", cache.size());
        } catch (Exception e) {
            log.error("Failed to load notifications from {}", NOTIFICATIONS_FILE, e);
            loaded = true;
        } finally {
            ioLock.unlock();
        }
    }

    @Override
    public List<NotificationItem> findAll() {
        ensureLoaded();
        ioLock.lock();
        try {
            return new ArrayList<>(cache);
        } finally {
            ioLock.unlock();
        }
    }

    @Override
    public void saveAll(List<NotificationItem> items) {
        ensureLoaded();
        List<NotificationItem> snapshot;
        ioLock.lock();
        try {
            cache.clear();
            if (items != null) {
                cache.addAll(items);
            }
            wasExplicitlyCleared = cache.isEmpty();
            snapshot = new ArrayList<>(cache);
        } finally {
            ioLock.unlock();
        }
        persistAsync(snapshot);
    }

    @Override
    public void add(NotificationItem item) {
        if (item == null) {
            return;
        }
        ensureLoaded();

        List<NotificationItem> snapshot;
        ioLock.lock();
        try {
            // 幂等去重：避免同一毫秒内从不同入口重复写入完全相同的通知
            if (!cache.isEmpty() && isSameNotification(cache.get(0), item)) {
                return;
            }

            cache.add(0, item);
            wasExplicitlyCleared = false;

            // 淘汰超额条目，防止无限制累积膨胀
            while (cache.size() > MAX_NOTIFICATIONS) {
                try {
                    cache.remove(cache.size() - 1);
                } catch (IndexOutOfBoundsException e) {
                    log.trace("移除超额通知项索引越界: {}", e.getMessage());
                    break;
                }
            }
            snapshot = new ArrayList<>(cache);
        } finally {
            ioLock.unlock();
        }

        persistAsync(snapshot);
    }

    @Override
    public void clearAll() {
        ensureLoaded();
        ioLock.lock();
        try {
            cache.clear();
            wasExplicitlyCleared = true;
        } finally {
            ioLock.unlock();
        }
        // 同步落盘清空，确保退出或查询时数据立即生效
        persistSync(Collections.emptyList());
    }

    /**
     * 判断仓储是否已被用户明确清空（防止再次重载时恢复硬编码演示数据）。
     */
    public boolean wasExplicitlyCleared() {
        return wasExplicitlyCleared;
    }

    private boolean isSameNotification(NotificationItem a, NotificationItem b) {
        if (a == b) return true;
        if (a == null || b == null) return false;
        return Objects.equals(a.getTitle(), b.getTitle())
                && Objects.equals(a.getSubtitle(), b.getSubtitle())
                && Objects.equals(a.getTime(), b.getTime())
                && a.getType() == b.getType();
    }

    private void persistAsync(List<NotificationItem> list) {
        persistChainLock.lock();
        try {
            pendingPersist = AppExecutors.trackAsyncIoWrite(
                    pendingPersist.thenRunAsync(() -> persistSync(list), AppExecutors.io()));
        } catch (Throwable t) {
            // 线程池停机或测试环境兜底直接同步写入
            persistSync(list);
        } finally {
            persistChainLock.unlock();
        }
    }

    /**
     * 等待当前所有已入队的异步落盘任务完成，防止后台线程持有文件句柄（如 Windows 临时目录清理）。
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
            log.debug("等待通知异步落盘完成时发生中断或超时: {}", e.getMessage());
        }
    }

    /**
     * 取消事件总线订阅并等待所有在途异步落盘任务结束。
     */
    public void shutdown(long timeout, TimeUnit unit) {
        EventBusManager.Subscription sub = this.notificationSubscription;
        if (sub != null) {
            this.notificationSubscription = null;
            sub.unsubscribe();
        }
        awaitPendingWrites(timeout, unit);
    }

    private void persistSync(List<NotificationItem> list) {
        ioLock.lock();
        try {
            // 1. 标准生产持久化：保存至应用数据目录 (AppConstants.APP_DATA_DIR / notifications.json)
            storageService.saveData(NOTIFICATIONS_FILE, list);

            // 2. 开发态智能同步：若处于源码开发工程，同步写入 src/main/resources/json/notifications.json
            syncToDevWorkspace(list);
        } catch (Exception e) {
            log.error("Failed to persist notifications: {}", e.getMessage(), e);
        } finally {
            ioLock.unlock();
        }
    }

    /**
     * 将通知集合格式化同步写入开发工作空间中的 JSON 文件（若处于开发态或测试指定文件且可写）。
     */
    private void syncToDevWorkspace(List<NotificationItem> list) {
        if (devFileOverride == null && (!AppConstants.APP_DATA_DIR.equals(baseDir) || AppConstants.isUnitTestEnvironment())) {
            return;
        }
        try {
            File devFile = findDevWorkspaceJsonFile();
            if (devFile != null) {
                writeJsonToFile(devFile, list);
                log.debug("Successfully synced {} notifications to dev workspace file: {}", list.size(), devFile.getAbsolutePath());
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
            log.warn("Failed to sync notifications to dev workspace json: {}", e.getMessage());
        }
    }

    private void writeJsonToFile(File file, List<NotificationItem> list) throws Exception {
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

    private File findDevWorkspaceJsonFile() {
        if (devFileOverride != null) {
            return devFileOverride;
        }
        if (!Boolean.getBoolean("bovinishell.dev.sync")) {
            return null;
        }
        // 1. 基于当前工作目录 (CWD) 探测相对路径
        File direct = new File("src/main/resources/json/notifications.json");
        if (direct.exists() && direct.isFile()) {
            return direct;
        }

        // 2. 基于 Classpath URL 回溯工程根目录
        try {
            URL url = getClass().getResource(NOTIFICATIONS_TEMPLATE);
            if (url != null && "file".equalsIgnoreCase(url.getProtocol())) {
                File classFile = new File(url.toURI());
                File dir = classFile.getParentFile(); // json
                if (dir != null) dir = dir.getParentFile(); // classes
                if (dir != null) dir = dir.getParentFile(); // target
                if (dir != null) dir = dir.getParentFile(); // project root
                if (dir != null) {
                    File candidate = new File(dir, "src/main/resources/json/notifications.json");
                    if (candidate.exists()) {
                        return candidate;
                    }
                }
            }
        } catch (Exception e) {
            log.trace("定位开发环境 notifications.json 路径异常: {}", e.getMessage());
        }
        return null;
    }

    private File findTargetClassJsonFile() {
        try {
            URL url = getClass().getResource(NOTIFICATIONS_TEMPLATE);
            if (url != null && "file".equalsIgnoreCase(url.getProtocol())) {
                return new File(url.toURI());
            }
        } catch (Exception e) {
            log.trace("定位 target classes notifications.json 路径异常: {}", e.getMessage());
        }
        File targetFile = new File("target/classes/json/notifications.json");
        return targetFile.exists() ? targetFile : null;
    }
}
