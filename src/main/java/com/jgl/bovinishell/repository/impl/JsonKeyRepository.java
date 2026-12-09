package com.jgl.bovinishell.repository.impl;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import com.google.gson.reflect.TypeToken;
import com.google.inject.Inject;
import com.google.inject.Singleton;
import com.google.inject.name.Named;
import com.jgl.bovinishell.config.AppConstants;
import com.jgl.bovinishell.config.KeyConfig;
import com.jgl.bovinishell.core.AppExecutors;
import com.jgl.bovinishell.infrastructure.storage.DataStorageService;
import com.jgl.bovinishell.infrastructure.storage.JsonFileDataStorageService;
import com.jgl.bovinishell.repository.KeyRepository;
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
import java.nio.file.StandardCopyOption;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Objects;
import java.util.Optional;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicLong;
import java.util.concurrent.locks.ReentrantLock;

/**
 * 基于本地 JSON 文件的 SSH 密钥仓储实现。
 * <p>
 * 特性：
 * 1. 自动从 Classpath 释放默认 key_management.json 模板 (/json/key_management.json)；
 * 2. 运行时持久化到系统用户数据目录 (AppConstants.APP_DATA_DIR / key_management.json)；
 * 3. 开发态智能双向同步：处于工程源码开发环境时，自动将最新密钥变更同步回写至 src/main/resources/json/key_management.json；
 * 4. 单调版本控制（AtomicLong version）与线程安全缓存，杜绝并发落盘竞态冲突；
 * 5. 测试环境沙箱隔离与测试路径替换。
 */
@Singleton
public class JsonKeyRepository implements KeyRepository {
    private static final Logger log = LoggerFactory.getLogger(JsonKeyRepository.class);
    private static final String KEYS_FILE = "key_management.json";
    private static final String KEYS_TEMPLATE = "/json/key_management.json";

    private final DataStorageService storageService;
    private final String baseDir;
    private final Gson gson;
    private final List<KeyConfig> cache = new CopyOnWriteArrayList<>();
    private final ReentrantLock ioLock = new ReentrantLock();
    private final ReentrantLock persistChainLock = new ReentrantLock();
    private CompletableFuture<Void> pendingPersist = CompletableFuture.completedFuture(null);
    private final AtomicLong version = new AtomicLong(0);
    private long lastPersistedVersion = 0;
    private volatile boolean loaded = false;
    private volatile File devFileOverride = null;

    @Inject
    public JsonKeyRepository(DataStorageService storageService,
                             @Named("app.data.dir") String baseDir) {
        this.storageService = storageService;
        this.baseDir = baseDir != null && !baseDir.isEmpty() ? baseDir : AppConstants.APP_DATA_DIR;
        this.gson = new GsonBuilder()
                .setPrettyPrinting()
                .disableHtmlEscaping()
                .excludeFieldsWithModifiers(Modifier.TRANSIENT, Modifier.STATIC)
                .create();
    }

    public JsonKeyRepository(DataStorageService storageService) {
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
        ioLock.lock();
        try {
            if (loaded) {
                return;
            }
            List<KeyConfig> list = null;
            File devFile = getDevWorkspaceFile();
            if (devFile != null && devFile.exists() && (devFileOverride != null || (AppConstants.APP_DATA_DIR.equals(baseDir) && !AppConstants.isUnitTestEnvironment()))) {
                try (InputStreamReader isr = new InputStreamReader(new FileInputStream(devFile), StandardCharsets.UTF_8)) {
                    list = gson.fromJson(isr, new TypeToken<List<KeyConfig>>() {}.getType());
                } catch (Exception e) {
                    log.debug("从开发目录解析 key_management.json 异常: {}", e.getMessage());
                }
            }
            if (list == null) {
                list = storageService.loadData(
                        KEYS_FILE,
                        KEYS_TEMPLATE,
                        new TypeToken<List<KeyConfig>>() {},
                        ArrayList::new
                );
            }
            cache.clear();
            boolean needsUpgrade = false;
            if (list != null) {
                for (KeyConfig key : list) {
                    if (key != null && key.getName() != null && !key.getName().trim().isEmpty()) {
                        if (PasswordCrypto.isLegacyCipherText(key.getEncryptedPrivateKey())) {
                            key.setEncryptedPrivateKey(PasswordCrypto.encrypt(key.getEncryptedPrivateKey()));
                            needsUpgrade = true;
                        }
                        if (PasswordCrypto.isLegacyCipherText(key.getEncryptedPassphrase())) {
                            key.setEncryptedPassphrase(PasswordCrypto.encrypt(key.getEncryptedPassphrase()));
                            needsUpgrade = true;
                        }
                        cache.add(key);
                    }
                }
            }
            loaded = true;
            log.info("Loaded {} keys from {}", cache.size(), KEYS_FILE);
            if (needsUpgrade && (!AppConstants.isUnitTestEnvironment() || devFileOverride != null || !AppConstants.APP_DATA_DIR.equals(baseDir))) {
                persistSync(new ArrayList<>(cache), version.incrementAndGet());
            }
        } catch (Exception e) {
            log.warn("Failed to load keys from {}", KEYS_FILE, e);
            loaded = true;
        } finally {
            ioLock.unlock();
        }
    }

    @Override
    public List<KeyConfig> findAll() {
        ensureLoaded();
        List<KeyConfig> copy = new ArrayList<>();
        for (KeyConfig k : cache) {
            copy.add(k.copy());
        }
        return Collections.unmodifiableList(copy);
    }

    @Override
    public Optional<KeyConfig> findByName(String name) {
        if (name == null || name.trim().isEmpty()) {
            return Optional.empty();
        }
        ensureLoaded();
        return cache.stream()
                .filter(k -> name.trim().equals(k.getName()))
                .findFirst()
                .map(KeyConfig::copy);
    }

    @Override
    public void saveAll(List<KeyConfig> keys) {
        ensureLoaded();
        List<KeyConfig> newCache = new ArrayList<>();
        if (keys != null) {
            for (KeyConfig k : keys) {
                if (k != null && k.getName() != null && !k.getName().trim().isEmpty()) {
                    newCache.add(k.copy());
                }
            }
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
    public void addKey(KeyConfig key) {
        if (key == null || key.getName() == null || key.getName().trim().isEmpty()) {
            return;
        }
        ensureLoaded();
        KeyConfig copy = key.copy();
        List<KeyConfig> snapshot;
        long v;
        ioLock.lock();
        try {
            cache.removeIf(k -> Objects.equals(copy.getName(), k.getName())
                    || (copy.getPath() != null && Objects.equals(copy.getPath(), k.getPath())));
            cache.add(copy);
            snapshot = new ArrayList<>(cache);
            v = version.incrementAndGet();
        } finally {
            ioLock.unlock();
        }
        persistAsync(snapshot, v);
    }

    @Override
    public void removeKey(KeyConfig key) {
        if (key == null) {
            return;
        }
        removeKeyByNameOrPath(key.getName() != null ? key.getName() : key.getPath());
    }

    @Override
    public void removeKeyByNameOrPath(String nameOrPath) {
        if (nameOrPath == null || nameOrPath.trim().isEmpty()) {
            return;
        }
        ensureLoaded();
        String target = nameOrPath.trim();
        List<KeyConfig> snapshot = null;
        long v = 0;
        ioLock.lock();
        try {
            boolean removed = cache.removeIf(k -> target.equals(k.getName()) || target.equals(k.getPath()));
            if (removed) {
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
    public void clearAll() {
        ensureLoaded();
        List<KeyConfig> emptySnapshot;
        long v;
        ioLock.lock();
        try {
            cache.clear();
            emptySnapshot = new ArrayList<>();
            v = version.incrementAndGet();
        } finally {
            ioLock.unlock();
        }
        persistSync(emptySnapshot, v);
    }

    private void persistAsync(List<KeyConfig> list, long v) {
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
            log.debug("等待密钥列表异步落盘完成时发生中断或超时: {}", e.getMessage());
        }
    }

    private void persistSync(List<KeyConfig> list, long v) {
        ioLock.lock();
        try {
            if (v < lastPersistedVersion) {
                log.debug("Skipping stale persist task (version {} < {})", v, lastPersistedVersion);
                return;
            }
            lastPersistedVersion = v;
            try {
                // 1. 标准持久化到运行时数据目录
                storageService.saveData(KEYS_FILE, list);

                // 2. 开发态智能同步到工程源码中的 src/main/resources/json/key_management.json
                syncToDevWorkspace(list);
            } catch (Exception e) {
                log.error("Failed to persist keys: {}", e.getMessage(), e);
            }
        } finally {
            ioLock.unlock();
        }
    }

    private void syncToDevWorkspace(List<KeyConfig> list) {
        if (devFileOverride == null && (!AppConstants.APP_DATA_DIR.equals(baseDir) || AppConstants.isUnitTestEnvironment())) {
            return;
        }
        try {
            File devFile = getDevWorkspaceFile();
            if (devFile != null) {
                writeJsonToFile(devFile, list);
                log.info("Successfully synced {} keys to dev workspace: {}", list.size(), devFile.getAbsolutePath());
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
            log.warn("Failed to sync keys to dev workspace json: {}", e.getMessage());
        }
    }

    private void writeJsonToFile(File file, List<KeyConfig> list) throws Exception {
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
        File direct = new File("src/main/resources/json/key_management.json");
        if (direct.exists() && direct.isFile()) {
            return direct;
        }
        try {
            URL url = getClass().getResource(KEYS_TEMPLATE);
            if (url != null && "file".equalsIgnoreCase(url.getProtocol())) {
                File classFile = new File(url.toURI());
                File dir = classFile.getParentFile(); // json
                if (dir != null) dir = dir.getParentFile(); // classes
                if (dir != null) dir = dir.getParentFile(); // target
                if (dir != null) dir = dir.getParentFile(); // project root
                if (dir != null) {
                    File candidate = new File(dir, "src/main/resources/json/key_management.json");
                    if (candidate.exists()) {
                        return candidate;
                    }
                }
            }
        } catch (Exception e) {
            log.trace("定位开发环境 key_management.json 路径异常: {}", e.getMessage());
        }
        return null;
    }

    private File findTargetClassJsonFile() {
        try {
            URL url = getClass().getResource(KEYS_TEMPLATE);
            if (url != null && "file".equalsIgnoreCase(url.getProtocol())) {
                return new File(url.toURI());
            }
        } catch (Exception e) {
            log.trace("定位 target classes key_management.json 路径异常: {}", e.getMessage());
        }
        File targetFile = new File("target/classes/json/key_management.json");
        return targetFile.exists() ? targetFile : null;
    }
}
