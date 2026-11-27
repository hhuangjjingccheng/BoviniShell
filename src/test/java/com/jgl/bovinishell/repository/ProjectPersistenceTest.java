package com.jgl.bovinishell.repository;

import com.google.inject.AbstractModule;
import com.google.inject.Guice;
import com.google.inject.Injector;
import com.google.inject.name.Names;
import com.jgl.bovinishell.config.AppConstants;
import com.jgl.bovinishell.core.AppContext;
import com.jgl.bovinishell.infrastructure.storage.DataStorageService;
import com.jgl.bovinishell.infrastructure.storage.JsonFileDataStorageService;
import com.jgl.bovinishell.repository.impl.JsonProjectRepository;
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

public class ProjectPersistenceTest {

    @TempDir
    Path tempDir;

    private Injector testInjector;
    private JsonProjectRepository repository;
    private File mockDevJsonFile;

    @BeforeEach
    void setUp() {
        String testDataDir = tempDir.toAbsolutePath().toString();
        testInjector = Guice.createInjector(new AbstractModule() {
            @Override
            protected void configure() {
                bindConstant().annotatedWith(Names.named("app.data.dir")).to(testDataDir);
                bind(DataStorageService.class).to(JsonFileDataStorageService.class).asEagerSingleton();
                bind(ProjectRepository.class).to(JsonProjectRepository.class).asEagerSingleton();
            }
        });
        AppContext.setInjectorForTesting(testInjector);
        repository = (JsonProjectRepository) testInjector.getInstance(ProjectRepository.class);

        // 创建专供测试验证的 mockDevJsonFile，隔离真实的工程源码
        mockDevJsonFile = tempDir.resolve("mock_project_management.json").toFile();
        repository.setDevFileForTesting(mockDevJsonFile);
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
    @DisplayName("验证初始加载项目管理仓储（包含默认分类）")
    void testInitialLoad() {
        List<String> all = repository.findAll();
        assertNotNull(all);
        assertFalse(all.isEmpty());
        assertTrue(all.contains(AppConstants.DEFAULT_FOLDER));
    }

    @Test
    @DisplayName("验证添加项目并异步持久化，且 JSON 输出格式为规范字符串数组")
    void testAddProjectAndPersistence() throws Exception {
        repository.addProject("Production-Cluster");

        List<String> all = repository.findAll();
        assertTrue(all.contains("Production-Cluster"));
        assertTrue(repository.exists("Production-Cluster"));

        // 自旋等待异步持久化完成（最多等待 2500ms，消除硬编码 sleep 100ms 导致的偶发竞态）
        String content = awaitFileCondition(mockDevJsonFile, s -> s.contains("Production-Cluster"), 2500L);
        assertTrue(mockDevJsonFile.exists());
        assertTrue(content.contains("Production-Cluster"));
        assertTrue(content.contains(AppConstants.DEFAULT_FOLDER));
    }

    private String awaitFileCondition(File file, java.util.function.Predicate<String> condition, long timeoutMs) throws Exception {
        long deadline = System.currentTimeMillis() + timeoutMs;
        String content = "";
        while (System.currentTimeMillis() < deadline) {
            if (file.exists()) {
                try {
                    content = Files.readString(file.toPath(), StandardCharsets.UTF_8);
                    if (!content.isBlank() && (condition == null || condition.test(content))) {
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
    @DisplayName("验证重命名项目并同步更新持久化文件")
    void testRenameProject() throws Exception {
        repository.addProject("Old-Group");
        assertTrue(repository.exists("Old-Group"));

        repository.renameProject("Old-Group", "New-Group");
        assertFalse(repository.exists("Old-Group"));
        assertTrue(repository.exists("New-Group"));

        String content = awaitFileCondition(mockDevJsonFile, s -> s.contains("New-Group") && !s.contains("Old-Group"), 2500L);
        assertFalse(content.contains("Old-Group"));
        assertTrue(content.contains("New-Group"));
    }

    @Test
    @DisplayName("验证删除项目并确保默认分类兜底")
    void testDeleteProjectWithFallback() throws Exception {
        repository.addProject("Temp-Group");
        assertTrue(repository.exists("Temp-Group"));
        awaitFileCondition(mockDevJsonFile, s -> s.contains("Temp-Group"), 2500L);

        repository.deleteProject("Temp-Group", AppConstants.DEFAULT_FOLDER);
        assertFalse(repository.exists("Temp-Group"));
        assertTrue(repository.exists(AppConstants.DEFAULT_FOLDER));

        // 默认分类受保护不可删除
        repository.deleteProject(AppConstants.DEFAULT_FOLDER, AppConstants.DEFAULT_FOLDER);
        assertTrue(repository.exists(AppConstants.DEFAULT_FOLDER));

        String content = awaitFileCondition(mockDevJsonFile, s -> s.contains(AppConstants.DEFAULT_FOLDER) && !s.contains("Temp-Group"), 2500L);
        assertFalse(content.contains("Temp-Group"));
        assertTrue(content.contains(AppConstants.DEFAULT_FOLDER));
    }

    @Test
    @DisplayName("验证项目名称去重与空格修剪")
    void testDeduplicationAndTrim() {
        repository.addProject("  Dev-Group  ");
        int sizeBefore = repository.findAll().size();

        repository.addProject("Dev-Group");
        int sizeAfter = repository.findAll().size();

        assertEquals(sizeBefore, sizeAfter, "同名项目不应重复添加");
        assertTrue(repository.exists("Dev-Group"));
    }

    @Test
    @DisplayName("验证重置为仅含默认分类")
    void testResetToDefault() throws Exception {
        repository.addProject("P1");
        repository.addProject("P2");
        assertTrue(repository.findAll().size() >= 3);

        repository.resetToDefault();
        List<String> list = repository.findAll();
        assertEquals(1, list.size());
        assertEquals(AppConstants.DEFAULT_FOLDER, list.get(0));

        repository.awaitPendingWrites(5, java.util.concurrent.TimeUnit.SECONDS);
        String content = Files.readString(mockDevJsonFile.toPath(), StandardCharsets.UTF_8).trim();
        assertTrue(content.contains(AppConstants.DEFAULT_FOLDER));
        assertFalse(content.contains("P1"));
    }
}
