package com.jgl.bovinishell.repository;

import com.google.inject.AbstractModule;
import com.google.inject.Guice;
import com.google.inject.Injector;
import com.google.inject.name.Names;
import com.jgl.bovinishell.config.AppConfig;
import com.jgl.bovinishell.config.KeyConfig;
import com.jgl.bovinishell.config.SessionConfig;
import com.jgl.bovinishell.core.AppContext;
import com.jgl.bovinishell.infrastructure.storage.DataStorageService;
import com.jgl.bovinishell.infrastructure.storage.JsonFileDataStorageService;
import com.jgl.bovinishell.model.ScriptItem;
import com.jgl.bovinishell.repository.impl.*;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.File;
import java.nio.file.Path;
import java.util.List;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.*;

class RepositoryTest {

    @TempDir
    static Path tempDir;

    private Injector testInjector;

    @BeforeEach
    void setUp() {
        String testDataDir = tempDir.toAbsolutePath().toString();
        testInjector = Guice.createInjector(new AbstractModule() {
            @Override
            protected void configure() {
                bindConstant().annotatedWith(Names.named("app.data.dir")).to(testDataDir);
                bind(DataStorageService.class).to(JsonFileDataStorageService.class).asEagerSingleton();
                bind(ConfigRepository.class).to(JsonConfigRepository.class).asEagerSingleton();
                bind(SessionRepository.class).to(JsonSessionRepository.class).asEagerSingleton();
                bind(CommandRepository.class).to(JsonCommandRepository.class).asEagerSingleton();
                bind(ScriptRepository.class).to(JsonScriptRepository.class).asEagerSingleton();
                bind(HistoryRepository.class).to(JsonHistoryRepository.class).asEagerSingleton();
                bind(KeyRepository.class).to(JsonKeyRepository.class).asEagerSingleton();
                bind(NotificationRepository.class).to(JsonNotificationRepository.class).asEagerSingleton();
                bind(ProjectRepository.class).to(JsonProjectRepository.class).asEagerSingleton();
            }
        });
        AppContext.setInjectorForTesting(testInjector);
    }

    @AfterEach
    void tearDown() throws Exception {
        AppContext.shutdown();
        Thread.sleep(100);
    }

    @Test
    void testConfigRepository() throws Exception {
        ConfigRepository repo = testInjector.getInstance(ConfigRepository.class);
        assertNotNull(repo);

        AppConfig config = repo.loadConfig();
        assertNotNull(config);

        config.setTheme("Light");
        config.setUiFontSize(15);
        config.setJavaHome("/test/path/java21");
        repo.saveConfig(config);

        AppConfig reloaded = repo.loadConfig();
        assertEquals("Light", reloaded.getTheme());
        assertEquals(15, reloaded.getUiFontSize());
        assertEquals("/test/path/java21", reloaded.getJavaHome());

        // 验证持久化 JSON 文件精炼纯净，使用 javaHome 且不包含冗余领域字段
        File configFile = new File(tempDir.toFile(), "app_config.json");
        assertTrue(configFile.exists());
        String content = java.nio.file.Files.readString(configFile.toPath(), java.nio.charset.StandardCharsets.UTF_8);
        assertTrue(content.contains("\"javaHome\""), "持久化 JSON 应包含 javaHome 字段");
        assertFalse(content.contains("\"customJavaHome\""), "持久化 JSON 不应包含旧版 customJavaHome 字段");
        assertFalse(content.contains("activeSessions"), "不应包含冗余的 activeSessions 字段");
        assertFalse(content.contains("importedKeys"), "不应包含冗余的 importedKeys 字段");
        assertFalse(content.contains("commandCategories"), "不应包含冗余的 commandCategories 字段");
        assertFalse(content.contains("\"folders\""), "不应包含已提取至独立 project_management.json 的 folders 字段");
    }

    @Test
    void testProjectRepository() {
        ProjectRepository repo = testInjector.getInstance(ProjectRepository.class);
        assertNotNull(repo);

        List<String> list = repo.findAll();
        assertNotNull(list);
        assertTrue(list.contains("default"));

        repo.addProject("Test-Project");
        assertTrue(repo.exists("Test-Project"));

        repo.renameProject("Test-Project", "Renamed-Project");
        assertFalse(repo.exists("Test-Project"));
        assertTrue(repo.exists("Renamed-Project"));

        repo.deleteProject("Renamed-Project", "default");
        assertFalse(repo.exists("Renamed-Project"));
    }

    @Test
    void testSessionRepository() {
        SessionRepository repo = testInjector.getInstance(SessionRepository.class);
        assertNotNull(repo);

        SessionConfig session = new SessionConfig();
        session.setName("Test-Ubuntu-Server");
        session.setHost("192.168.1.100");
        session.setPort(22);
        session.setUsername("root");

        repo.save(session);

        List<SessionConfig> all = repo.findAll();
        assertFalse(all.isEmpty());

        Optional<SessionConfig> byName = repo.findByName("Test-Ubuntu-Server");
        assertTrue(byName.isPresent());
        assertEquals("192.168.1.100", byName.get().getHost());

        repo.deleteById(session.getId());
        Optional<SessionConfig> deleted = repo.findById(session.getId());
        assertFalse(deleted.isPresent());
    }

    @Test
    void testScriptRepository() {
        ScriptRepository repo = testInjector.getInstance(ScriptRepository.class);
        assertNotNull(repo);

        List<ScriptItem> scripts = repo.findAll();
        assertNotNull(scripts);
        assertFalse(scripts.isEmpty(), "Default scripts should be initialized on empty directory");

        List<String> categories = repo.getCategories();
        assertTrue(categories.contains("默认分类"));

        ScriptItem custom = new ScriptItem("Custom Deploy", "CI/CD", "docker-compose up -d\n");
        scripts.add(custom);
        repo.saveAll(scripts);

        List<ScriptItem> reloaded = repo.findAll();
        assertTrue(reloaded.stream().anyMatch(s -> "Custom Deploy".equals(s.getName())));
    }

    @Test
    void testHistoryRepository() {
        HistoryRepository repo = testInjector.getInstance(HistoryRepository.class);
        assertNotNull(repo);

        repo.clearHistory();
        repo.addHistory("ls -la");
        repo.addHistory("pwd");
        repo.addHistory("ls -la"); // 重复项，应该被提升到最顶端并去重

        List<String> history = repo.loadHistory();
        assertEquals(2, history.size());
        assertEquals("ls -la", history.get(0));
        assertEquals("pwd", history.get(1));

        repo.removeHistory("pwd");
        assertEquals(1, repo.loadHistory().size());

        repo.clearHistory();
        assertTrue(repo.loadHistory().isEmpty());
    }

    @Test
    void testKeyRepository() {
        KeyRepository repo = testInjector.getInstance(KeyRepository.class);
        assertNotNull(repo);

        KeyConfig key = new KeyConfig("my-prod-key", "/home/user/.ssh/id_ed25519");
        repo.addKey(key);

        List<KeyConfig> keys = repo.findAll();
        assertTrue(keys.stream().anyMatch(k -> "my-prod-key".equals(k.getName())));

        repo.removeKey(key);
        assertFalse(repo.findAll().stream().anyMatch(k -> "my-prod-key".equals(k.getName())));
    }

    @Test
    void testNotificationRepository() {
        NotificationRepository repo = testInjector.getInstance(NotificationRepository.class);
        assertNotNull(repo);

        // 1. 验证初始或重置状态
        repo.clearAll();
        assertEquals(0, repo.findAll().size(), "清空后通知数应为 0");

        // 2. 添加通知并持久化
        com.jgl.bovinishell.model.NotificationItem item1 = new com.jgl.bovinishell.model.NotificationItem(
                "测试通知1", "内容1", "12:00", null, null, com.jgl.bovinishell.model.NotificationItem.NotificationType.INFO
        );
        repo.add(item1);

        com.jgl.bovinishell.model.NotificationItem item2 = new com.jgl.bovinishell.model.NotificationItem(
                "测试通知2", "内容2", "12:01", null, null, com.jgl.bovinishell.model.NotificationItem.NotificationType.ERROR
        );
        repo.add(item2);

        List<com.jgl.bovinishell.model.NotificationItem> list = repo.findAll();
        assertEquals(2, list.size(), "应包含2条通知");
        assertEquals("测试通知2", list.get(0).getTitle(), "最新通知应在最前");

        // 3. 验证清除所有并删除 JSON 存放的数据
        repo.clearAll();
        assertTrue(repo.findAll().isEmpty(), "清除所有后列表必须为空");

        // 验证物理持久化文件存在且数据已清空
        File file = new File(tempDir.toFile(), "notifications.json");
        assertTrue(file.exists(), "notifications.json 文件必须存在");
    }

    @Test
    @SuppressWarnings("deprecation")
    void testLegacyFacades() {
        // 验证既有静态 Manager 门面完全桥接到 Guice 仓储，保证平滑兼容
        assertNotNull(com.jgl.bovinishell.config.AppConfigManager.loadConfig());
        assertNotNull(com.jgl.bovinishell.config.SessionManager.loadSessions());
        assertNotNull(com.jgl.bovinishell.config.ScriptManager.loadScripts());
        assertNotNull(com.jgl.bovinishell.config.HistoryManager.getHistory());
        assertNotNull(com.jgl.bovinishell.config.ProjectManager.getProjects());
    }
}
