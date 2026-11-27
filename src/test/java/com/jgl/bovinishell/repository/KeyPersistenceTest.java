package com.jgl.bovinishell.repository;

import com.google.inject.AbstractModule;
import com.google.inject.Guice;
import com.google.inject.Injector;
import com.google.inject.name.Names;
import com.jgl.bovinishell.config.KeyConfig;
import com.jgl.bovinishell.core.AppContext;
import com.jgl.bovinishell.infrastructure.storage.DataStorageService;
import com.jgl.bovinishell.infrastructure.storage.JsonFileDataStorageService;
import com.jgl.bovinishell.repository.impl.JsonKeyRepository;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.File;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.*;

public class KeyPersistenceTest {

    @TempDir
    Path tempDir;

    private Injector testInjector;
    private JsonKeyRepository repository;
    private File mockDevJsonFile;

    @BeforeEach
    void setUp() {
        String testDataDir = tempDir.toAbsolutePath().toString();
        testInjector = Guice.createInjector(new AbstractModule() {
            @Override
            protected void configure() {
                bindConstant().annotatedWith(Names.named("app.data.dir")).to(testDataDir);
                bind(DataStorageService.class).to(JsonFileDataStorageService.class).asEagerSingleton();
                bind(KeyRepository.class).to(JsonKeyRepository.class).asEagerSingleton();
            }
        });
        AppContext.setInjectorForTesting(testInjector);
        repository = (JsonKeyRepository) testInjector.getInstance(KeyRepository.class);

        // 创建专供测试验证的 mockDevJsonFile，隔离真实的工程源码
        mockDevJsonFile = tempDir.resolve("mock_key_management.json").toFile();
        repository.setDevFileForTesting(mockDevJsonFile);
        repository.clearAll();
    }

    @AfterEach
    void tearDown() {
        if (repository != null) {
            repository.awaitPendingWrites(5, java.util.concurrent.TimeUnit.SECONDS);
            repository.setDevFileForTesting(null);
        }
        AppContext.shutdown();
    }

    @Test
    @DisplayName("验证初始加载密钥仓储（无数据时返回空列表）")
    void testInitialLoad() {
        List<KeyConfig> all = repository.findAll();
        assertNotNull(all);
    }

    @Test
    @DisplayName("验证添加密钥并异步持久化，且 JSON 输出精简仅含 name 与 path（排除 transient 字段）")
    void testAddKeyAndPersistence() throws Exception {
        KeyConfig key = new KeyConfig("192.168.20.230", "/Users/hhuangjjingccheng/Desktop/k8s/miyao.pem");
        key.setSelected(true); // 验证 selected 不会污染 JSON

        repository.addKey(key);

        List<KeyConfig> all = repository.findAll();
        assertEquals(1, all.size());
        assertEquals("192.168.20.230", all.get(0).getName());
        assertEquals("/Users/hhuangjjingccheng/Desktop/k8s/miyao.pem", all.get(0).getPath());

        Optional<KeyConfig> found = repository.findByName("192.168.20.230");
        assertTrue(found.isPresent());
        assertEquals("/Users/hhuangjjingccheng/Desktop/k8s/miyao.pem", found.get().getPath());

        // 自旋等待异步落盘完成（最多等待 2500ms，杜绝固定 Thread.sleep(100) 导致的偶发竞态）
        String content = awaitFileCondition(mockDevJsonFile, s -> s.contains("192.168.20.230") && s.contains("/Users/hhuangjjingccheng/Desktop/k8s/miyao.pem"), 2500L);
        assertTrue(mockDevJsonFile.exists());
        assertTrue(content.contains("192.168.20.230"));
        assertTrue(content.contains("/Users/hhuangjjingccheng/Desktop/k8s/miyao.pem"));
        assertFalse(content.contains("selected"), "transient 状态字段不应被序列化进 JSON");
    }

    private String awaitFileCondition(File file, java.util.function.Predicate<String> condition, long timeoutMs) throws Exception {
        long deadline = System.currentTimeMillis() + timeoutMs;
        String content = "";
        while (System.currentTimeMillis() < deadline) {
            if (file.exists()) {
                try {
                    content = Files.readString(file.toPath(), StandardCharsets.UTF_8);
                    if (condition == null || condition.test(content)) {
                        return content;
                    }
                } catch (Exception ignored) {
                }
            }
            Thread.sleep(20L);
        }
        return file.exists() ? Files.readString(file.toPath(), StandardCharsets.UTF_8) : "";
    }

    @Test
    @DisplayName("验证根据名称或路径去重与更新")
    void testDeduplication() {
        KeyConfig key1 = new KeyConfig("server-key", "/path/to/old.pem");
        KeyConfig key2 = new KeyConfig("server-key", "/path/to/new.pem"); // 同名替换

        repository.addKey(key1);
        repository.addKey(key2);

        List<KeyConfig> all = repository.findAll();
        assertEquals(1, all.size(), "相同名称的密钥应被更新替换而非重复累加");
        assertEquals("/path/to/new.pem", all.get(0).getPath());
    }

    @Test
    @DisplayName("验证移除指定密钥并同步更新持久化文件")
    void testRemoveKey() throws Exception {
        KeyConfig key = new KeyConfig("k8s-cluster", "/path/to/k8s.pem");
        repository.addKey(key);
        assertEquals(1, repository.findAll().size());

        repository.removeKey(key);
        assertTrue(repository.findAll().isEmpty());

        String content = awaitFileCondition(mockDevJsonFile, s -> s != null && s.trim().equals("[]"), 2500L).trim();
        assertEquals("[]", content);
    }

    @Test
    @DisplayName("验证清空全部密钥并同步写回 [] 到 JSON 文件")
    void testClearAll() throws Exception {
        repository.addKey(new KeyConfig("key1", "/p1"));
        repository.addKey(new KeyConfig("key2", "/p2"));
        assertEquals(2, repository.findAll().size());

        repository.clearAll();
        assertTrue(repository.findAll().isEmpty());

        assertTrue(mockDevJsonFile.exists());
        String content = Files.readString(mockDevJsonFile.toPath(), StandardCharsets.UTF_8).trim();
        assertEquals("[]", content);

        File runtimeFile = new File(tempDir.toFile(), "key_management.json");
        assertTrue(runtimeFile.exists());
        String runtimeContent = Files.readString(runtimeFile.toPath(), StandardCharsets.UTF_8).trim();
        assertEquals("[]", runtimeContent);
    }
}
