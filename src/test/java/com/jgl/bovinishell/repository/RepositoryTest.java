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
        config.setTerminalFontFamily("Menlo");
        config.setTerminalFontSize(14);
        config.setTerminalCursorShape("BLOCK");
        config.setTerminalCursorBlink(true);
        config.setDefaultPort(2222);
        config.setSshTimeoutSeconds(20);
        config.setSshKeepAliveInterval(45);
        repo.saveConfig(config);

        AppConfig reloaded = repo.loadConfig();
        assertSame(config, reloaded, "连续 loadConfig 应直接命中内存缓存");
        assertEquals("Light", reloaded.getTheme());
        assertEquals(15, reloaded.getUiFontSize());
        assertEquals("/test/path/java21", reloaded.getJavaHome());
        assertEquals("Menlo", reloaded.getTerminalFontFamily());
        assertEquals(14, reloaded.getTerminalFontSize());
        assertEquals("BLOCK", reloaded.getTerminalCursorShape());
        assertTrue(reloaded.isTerminalCursorBlink());
        assertEquals(2222, reloaded.getDefaultPort());
        assertEquals(20, reloaded.getSshTimeoutSeconds());
        assertEquals(45, reloaded.getSshKeepAliveInterval());

        // 验证强制 reloadConfig 从持久化磁盘重新载入
        AppConfig reloadedFromDisk = repo.reloadConfig();
        assertNotNull(reloadedFromDisk);
        assertEquals("Light", reloadedFromDisk.getTheme());
        assertEquals(15, reloadedFromDisk.getUiFontSize());
        assertEquals("/test/path/java21", reloadedFromDisk.getJavaHome());
        assertEquals("Menlo", reloadedFromDisk.getTerminalFontFamily());
        assertEquals(14, reloadedFromDisk.getTerminalFontSize());
        assertEquals("BLOCK", reloadedFromDisk.getTerminalCursorShape());
        assertTrue(reloadedFromDisk.isTerminalCursorBlink());
        assertEquals(2222, reloadedFromDisk.getDefaultPort());
        assertEquals(20, reloadedFromDisk.getSshTimeoutSeconds());
        assertEquals(45, reloadedFromDisk.getSshKeepAliveInterval());

        // 验证持久化 JSON 文件精炼纯净，使用 javaHome 且包含结构化 terminal，不包含冗余/旧版字段
        File configFile = new File(tempDir.toFile(), "app_config.json");
        assertTrue(configFile.exists());
        String content = java.nio.file.Files.readString(configFile.toPath(), java.nio.charset.StandardCharsets.UTF_8);
        assertTrue(content.contains("\"javaHome\""), "持久化 JSON 应包含 javaHome 字段");
        assertTrue(content.contains("\"terminal\""), "持久化 JSON 应包含结构化 terminal 对象");
        assertTrue(content.contains("\"fontFamily\": \"Menlo\""), "terminal 应包含 fontFamily");
        assertTrue(content.contains("\"defaultPort\": 2222"), "terminal 应包含 defaultPort");
        assertTrue(content.contains("\"sshTimeoutSeconds\": 20"), "持久化 JSON 应包含 sshTimeoutSeconds");
        assertFalse(content.contains("\"terminalFontFamily\""), "持久化 JSON 不应包含旧版扁平 terminalFontFamily 字段");
        assertFalse(content.contains("\"terminalFontSize\""), "持久化 JSON 不应包含旧版扁平 terminalFontSize 字段");
        assertFalse(content.contains("\"terminalCursorShape\""), "持久化 JSON 不应包含旧版扁平 terminalCursorShape 字段");
        assertFalse(content.contains("\"terminalCursorBlink\""), "持久化 JSON 不应包含旧版扁平 terminalCursorBlink 字段");
        assertFalse(content.contains("\"customJavaHome\""), "持久化 JSON 不应包含旧版 customJavaHome 字段");
        assertFalse(content.contains("activeSessions"), "不应包含冗余的 activeSessions 字段");
        assertFalse(content.contains("importedKeys"), "不应包含冗余的 importedKeys 字段");
        assertFalse(content.contains("commandCategories"), "不应包含冗余的 commandCategories 字段");
        assertFalse(content.contains("\"folders\""), "不应包含已提取至独立 project_management.json 的 folders 字段");

        // 验证开发态双向同步与沙箱隔离能力 (Dev Workspace Dual-Sync)
        if (repo instanceof JsonConfigRepository jsonRepo) {
            File mockDevFile = new File(tempDir.toFile(), "mock_dev_app_config.json");
            jsonRepo.setDevFileForTesting(mockDevFile);

            reloadedFromDisk.setTheme("Dark");
            reloadedFromDisk.setUiFontSize(16);
            reloadedFromDisk.setDefaultPort(22);
            jsonRepo.saveConfig(reloadedFromDisk);

            assertTrue(mockDevFile.exists(), "开发态双向同步文件必须生成");
            String devContent = java.nio.file.Files.readString(mockDevFile.toPath(), java.nio.charset.StandardCharsets.UTF_8);
            assertTrue(devContent.contains("\"theme\": \"Dark\""));
            assertTrue(devContent.contains("\"uiFontSize\": 16"));
            assertTrue(devContent.contains("\"javaHome\": \"/test/path/java21\""));
            assertTrue(devContent.contains("\"terminal\""));
            assertTrue(devContent.contains("\"defaultPort\": 22"));
            assertFalse(devContent.contains("\"terminalFontFamily\""));
        }
    }

    @Test
    void testLegacyTerminalConfigMigration() throws Exception {
        // 创建一个模拟的旧版扁平 terminal 配置 JSON
        File legacyFile = new File(tempDir.toFile(), "app_config.json");
        String legacyJson = "{\n" +
                "  \"language\": \"zh_CN\",\n" +
                "  \"theme\": \"dark\",\n" +
                "  \"javaHome\": \"/legacy/java\",\n" +
                "  \"terminalFontFamily\": \"JetBrains Mono\",\n" +
                "  \"terminalFontSize\": 16,\n" +
                "  \"terminalCursorShape\": \"UNDERLINE\",\n" +
                "  \"terminalCursorBlink\": false,\n" +
                "  \"defaultPort\": 22022\n" +
                "}\n";
        java.nio.file.Files.writeString(legacyFile.toPath(), legacyJson, java.nio.charset.StandardCharsets.UTF_8);

        ConfigRepository repo = testInjector.getInstance(ConfigRepository.class);
        repo.reloadConfig();
        AppConfig migrated = repo.loadConfig();

        assertNotNull(migrated.getTerminal());
        assertEquals("JetBrains Mono", migrated.getTerminal().getFontFamily());
        assertEquals(16, migrated.getTerminal().getFontSize());
        assertEquals("UNDERLINE", migrated.getTerminal().getCursorShape());
        assertFalse(migrated.getTerminal().isCursorBlink());
        assertEquals(22022, migrated.getTerminal().getDefaultPort());

        // 验证物理文件已被自动升级重构为包含 terminal 嵌套对象且不含扁平字段
        String updatedContent = java.nio.file.Files.readString(legacyFile.toPath(), java.nio.charset.StandardCharsets.UTF_8);
        assertTrue(updatedContent.contains("\"terminal\""));
        assertTrue(updatedContent.contains("\"fontFamily\": \"JetBrains Mono\""));
        assertTrue(updatedContent.contains("\"fontSize\": 16"));
        assertTrue(updatedContent.contains("\"cursorShape\": \"UNDERLINE\""));
        assertFalse(updatedContent.contains("\"terminalFontFamily\""));
        assertFalse(updatedContent.contains("\"terminalFontSize\""));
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
    void testSessionRepository() throws Exception {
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

        // 验证开发态双向同步与沙箱隔离机制 (Dev Workspace Dual-Sync)
        if (repo instanceof JsonSessionRepository jsonRepo) {
            File mockDevFile = new File(tempDir.toFile(), "mock_dev_sessions.json");
            jsonRepo.setDevFileForTesting(mockDevFile);

            SessionConfig devSession = new SessionConfig();
            devSession.setName("192.168.20.230");
            devSession.setHost("192.168.20.230");
            devSession.setPort(22);
            devSession.setUsername("root");
            devSession.setFolderName("测试");
            jsonRepo.save(devSession);

            assertTrue(mockDevFile.exists(), "开发态双向同步文件必须生成");
            String devContent = java.nio.file.Files.readString(mockDevFile.toPath(), java.nio.charset.StandardCharsets.UTF_8);
            assertTrue(devContent.contains("192.168.20.230"), "开发态双向同步必须包含新会话");
            assertTrue(devContent.contains("测试"), "开发态双向同步必须包含对应文件夹分类");

            // 验证重载与查询优先命中
            List<SessionConfig> devLoaded = jsonRepo.findAll();
            assertTrue(devLoaded.stream().anyMatch(s -> "192.168.20.230".equals(s.getName())));

            // 重置 devFileOverride，防止影响其他断言
            jsonRepo.setDevFileForTesting(null);
        }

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
    void testStandardRepositoriesAvailableInContext() {
        assertNotNull(com.jgl.bovinishell.core.AppContext.getService(ConfigRepository.class).loadConfig());
        assertNotNull(com.jgl.bovinishell.core.AppContext.getService(SessionRepository.class).findAll());
        assertNotNull(com.jgl.bovinishell.core.AppContext.getService(ScriptRepository.class).findAll());
        assertNotNull(com.jgl.bovinishell.core.AppContext.getService(HistoryRepository.class).loadHistory());
        assertNotNull(com.jgl.bovinishell.core.AppContext.getService(ProjectRepository.class).findAll());
    }
}
