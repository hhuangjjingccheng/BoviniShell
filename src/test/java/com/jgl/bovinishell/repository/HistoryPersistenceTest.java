package com.jgl.bovinishell.repository;

import com.google.inject.AbstractModule;
import com.google.inject.Guice;
import com.google.inject.Injector;
import com.google.inject.name.Names;
import com.jgl.bovinishell.config.AppConstants;
import com.jgl.bovinishell.core.AppContext;
import com.jgl.bovinishell.infrastructure.storage.DataStorageService;
import com.jgl.bovinishell.infrastructure.storage.JsonFileDataStorageService;
import com.jgl.bovinishell.repository.impl.JsonHistoryRepository;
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

import static org.junit.jupiter.api.Assertions.*;

public class HistoryPersistenceTest {

    @TempDir
    Path tempDir;

    private Injector testInjector;
    private JsonHistoryRepository repository;
    private File mockDevJsonFile;

    @BeforeEach
    void setUp() throws Exception {
        String testDataDir = tempDir.toAbsolutePath().toString();
        testInjector = Guice.createInjector(new AbstractModule() {
            @Override
            protected void configure() {
                bindConstant().annotatedWith(Names.named("app.data.dir")).to(testDataDir);
                bind(DataStorageService.class).to(JsonFileDataStorageService.class).asEagerSingleton();
                bind(HistoryRepository.class).to(JsonHistoryRepository.class).asEagerSingleton();
            }
        });
        AppContext.setInjectorForTesting(testInjector);
        repository = (JsonHistoryRepository) testInjector.getInstance(HistoryRepository.class);

        // 创建专供测试验证的 mockDevJsonFile，避免污染真实的工程源码
        mockDevJsonFile = tempDir.resolve("mock_dev_history.json").toFile();
        repository.setDevFileForTesting(mockDevJsonFile);
    }

    @AfterEach
    void tearDown() {
        if (repository != null) {
            repository.setDevFileForTesting(null);
        }
        AppContext.shutdown();
    }

    @Test
    @DisplayName("验证从 Classpath /json/history.json 模板正确释放与加载预设命令历史")
    void testLoadHistoryFromTemplate() {
        List<String> list = repository.loadHistory();
        assertNotNull(list);
        assertFalse(list.isEmpty(), "应从模板或文件成功加载预置命令历史");
        assertTrue(list.contains("docker ps"), "应包含预置的 docker ps 命令");
        assertTrue(list.contains("clear"), "应包含预置的 clear 命令");
        assertTrue(list.contains("top"), "应包含预置的 top 命令");
    }

    @Test
    @DisplayName("验证追加命令到历史记录时自动去重并提升至首位，且同步落盘")
    void testAddHistoryAndDeduplication() throws Exception {
        repository.addHistory("new_cmd_1");
        repository.addHistory("new_cmd_2");
        repository.addHistory("new_cmd_1"); // 重复命令提升至首位

        List<String> history = repository.loadHistory();
        assertEquals("new_cmd_1", history.get(0), "最近执行的命令应处于首位");
        assertEquals("new_cmd_2", history.get(1));

        // 自旋等待异步刷盘完成（最多等待 2500ms，消除单次硬编码 sleep 100ms 的偶发竞态）
        String content = awaitFileCondition(mockDevJsonFile, s -> s.contains("new_cmd_1") && s.contains("new_cmd_2"), 2500L);
        assertTrue(mockDevJsonFile.exists());
        assertTrue(content.contains("new_cmd_1"));
        assertTrue(content.contains("new_cmd_2"));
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
    @DisplayName("验证清空历史列表操作能够立即强一致性将 JSON 文件内容清空为 []")
    void testClearHistoryWipesJsonFile() throws Exception {
        repository.addHistory("ls -la");
        repository.addHistory("cat file.txt");
        assertFalse(repository.loadHistory().isEmpty());

        // 执行清空
        repository.clearHistory();

        // 验证内存列表已清空
        assertTrue(repository.loadHistory().isEmpty(), "内存命令历史应为空");

        // 验证 mock 开发工作区文件立即同步清空为 []
        assertTrue(mockDevJsonFile.exists(), "开发同步文件应存在");
        String content = Files.readString(mockDevJsonFile.toPath(), StandardCharsets.UTF_8).trim();
        assertEquals("[]", content, "清空操作应使 JSON 文件内容严格为 []");

        // 验证运行时持久化目录的 history.json 同样为 []
        File runtimeFile = new File(tempDir.toFile(), "history.json");
        assertTrue(runtimeFile.exists(), "运行时存储目录应存在 history.json");
        String runtimeContent = Files.readString(runtimeFile.toPath(), StandardCharsets.UTF_8).trim();
        assertEquals("[]", runtimeContent, "运行时存储文件内容应同步被清空为 []");
    }

    @Test
    @DisplayName("验证移除指定历史命令并同步持久化")
    void testRemoveHistory() throws Exception {
        repository.addHistory("cmd_to_keep");
        repository.addHistory("cmd_to_remove");

        repository.removeHistory("cmd_to_remove");
        List<String> history = repository.loadHistory();
        assertFalse(history.contains("cmd_to_remove"));
        assertTrue(history.contains("cmd_to_keep"));

        String content = awaitFileCondition(mockDevJsonFile, s -> s.contains("cmd_to_keep") && !s.contains("cmd_to_remove"), 2500L);
        assertFalse(content.contains("cmd_to_remove"));
        assertTrue(content.contains("cmd_to_keep"));
    }

    @Test
    @DisplayName("验证通过 HistoryManager 门面触发清空历史操作与 JSON 文件清空")
    void testClearHistoryViaHistoryManager() throws Exception {
        com.jgl.bovinishell.config.HistoryManager.addCommand("test_facade_cmd");
        assertFalse(com.jgl.bovinishell.config.HistoryManager.getHistory().isEmpty());

        com.jgl.bovinishell.config.HistoryManager.clearHistory();
        assertTrue(com.jgl.bovinishell.config.HistoryManager.getHistory().isEmpty());

        assertTrue(mockDevJsonFile.exists());
        String content = Files.readString(mockDevJsonFile.toPath(), StandardCharsets.UTF_8).trim();
        assertEquals("[]", content);
    }
}
