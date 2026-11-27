package com.jgl.bovinishell.repository;

import com.google.inject.AbstractModule;
import com.google.inject.Guice;
import com.google.inject.Injector;
import com.google.inject.name.Names;
import com.jgl.bovinishell.core.AppContext;
import com.jgl.bovinishell.core.EventBusManager;
import com.jgl.bovinishell.core.event.NewNotificationEvent;
import com.jgl.bovinishell.infrastructure.storage.DataStorageService;
import com.jgl.bovinishell.infrastructure.storage.JsonFileDataStorageService;
import com.jgl.bovinishell.model.NotificationItem;
import com.jgl.bovinishell.repository.impl.JsonNotificationRepository;
import com.jgl.bovinishell.ui.NotificationPanel;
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

import com.jgl.bovinishell.repository.ConfigRepository;
import com.jgl.bovinishell.repository.impl.JsonConfigRepository;

public class NotificationPersistenceTest {

    @TempDir
    Path tempDir;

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
                bind(EventBusManager.class).asEagerSingleton();
                bind(NotificationRepository.class).to(JsonNotificationRepository.class).asEagerSingleton();
            }
        });
        AppContext.setInjectorForTesting(testInjector);
    }

    @AfterEach
    void tearDown() {
        AppContext.shutdown();
    }

    private void flushNotifications(NotificationRepository repo) {
        if (repo instanceof JsonNotificationRepository jsonRepo) {
            jsonRepo.awaitPendingWrites(5, java.util.concurrent.TimeUnit.SECONDS);
        }
    }

    @Test
    @DisplayName("验证通知自动同步写入 JSON 文件，且清除所有时删除 JSON 中存放的全部通知")
    void testNotificationSyncAndClearAll() throws Exception {
        NotificationRepository repo = testInjector.getInstance(NotificationRepository.class);
        assertNotNull(repo);

        // 1. 初始状态清空验证
        repo.clearAll();
        File jsonFile = new File(tempDir.toFile(), "notifications.json");
        assertTrue(jsonFile.exists(), "notifications.json 必须存在");
        String initialContent = Files.readString(jsonFile.toPath(), StandardCharsets.UTF_8).trim();
        assertEquals("[]", initialContent, "清空后 JSON 文件内容必须为 []");

        // 2. 通过 EventBus 发布新通知，验证自动持久化到 JSON
        NotificationItem item1 = new NotificationItem(
                "SFTP 文件上传完成",
                "成功上传 test.txt (1.2 KB) 到远程目录 /home/user",
                "15:30",
                null, null,
                NotificationItem.NotificationType.INFO
        );
        EventBusManager.post(new NewNotificationEvent(item1));

        // 确定性等待异步落盘完成
        flushNotifications(repo);

        List<NotificationItem> list1 = repo.findAll();
        assertEquals(1, list1.size(), "仓储中应有 1 条通知");
        assertEquals("SFTP 文件上传完成", list1.get(0).getTitle());

        String contentAfterAdd1 = Files.readString(jsonFile.toPath(), StandardCharsets.UTF_8);
        assertTrue(contentAfterAdd1.contains("SFTP 文件上传完成"), "JSON 文件中必须同步包含上传完成标题");
        assertTrue(contentAfterAdd1.contains("test.txt"), "JSON 文件中必须同步包含文件名");

        // 3. 再发布一条错误通知
        NotificationItem item2 = new NotificationItem(
                "SSH 连接失败",
                "Connection timed out",
                "15:31",
                null, null,
                NotificationItem.NotificationType.ERROR
        );
        EventBusManager.post(new NewNotificationEvent(item2));
        flushNotifications(repo);

        List<NotificationItem> list2 = repo.findAll();
        assertEquals(2, list2.size(), "仓储中应有 2 条通知");
        assertEquals("SSH 连接失败", list2.get(0).getTitle(), "最新通知必须在首位");

        String contentAfterAdd2 = Files.readString(jsonFile.toPath(), StandardCharsets.UTF_8);
        assertTrue(contentAfterAdd2.contains("SSH 连接失败"));
        assertTrue(contentAfterAdd2.contains("SFTP 文件上传完成"));

        // 4. 执行 clearAll 清除所有，验证删除 JSON 存放的数据
        repo.clearAll();
        assertEquals(0, repo.findAll().size(), "清除后仓储应为空");

        String contentAfterClear = Files.readString(jsonFile.toPath(), StandardCharsets.UTF_8).trim();
        assertEquals("[]", contentAfterClear, "清除所有后 JSON 存放的所有通知数据必须已被删除，仅保留 []");
    }

    @Test
    @DisplayName("验证 NotificationPanel 点击清除所有时联动删除 JSON 存放的数据")
    void testNotificationPanelClearAllSync() throws Exception {
        NotificationRepository repo = testInjector.getInstance(NotificationRepository.class);
        repo.clearAll();

        NotificationPanel panel = new NotificationPanel();
        NotificationItem item = new NotificationItem(
                "测试标题", "测试内容", "10:00", null, null, NotificationItem.NotificationType.INFO
        );
        panel.addNotification(item);
        flushNotifications(repo);

        File jsonFile = new File(tempDir.toFile(), "notifications.json");
        String content = Files.readString(jsonFile.toPath(), StandardCharsets.UTF_8);
        assertTrue(content.contains("测试标题"), "添加后 JSON 文件必须包含测试标题");

        // 点击清空
        panel.clearAll();
        flushNotifications(repo);

        assertEquals(0, panel.getItems().size(), "面板内存中通知数应为 0");
        String clearedContent = Files.readString(jsonFile.toPath(), StandardCharsets.UTF_8).trim();
        assertEquals("[]", clearedContent, "Panel 点击清除所有后，JSON 存放的数据必须被彻底清空删除");
    }

    @Test
    @DisplayName("验证 SSH 连接成功通知能够自动写入 notifications.json")
    void testSshConnectionNotificationWrittenToJson() throws Exception {
        NotificationRepository repo = testInjector.getInstance(NotificationRepository.class);
        repo.clearAll();

        String host = "192.168.20.230";
        String user = "root@";
        String target = user + host;
        NotificationItem item = new NotificationItem(
                com.jgl.bovinishell.utils.I18nUtils.getString(com.jgl.bovinishell.config.I18nKeys.NOTIFICATION_SSH_CONNECT_SUCCESS),
                com.jgl.bovinishell.utils.I18nUtils.getString(com.jgl.bovinishell.config.I18nKeys.NOTIFICATION_SSH_CONNECT_SUCCESS_SUBTITLE, target),
                "15:42",
                null, null,
                NotificationItem.NotificationType.SUCCESS
        );
        EventBusManager.post(new NewNotificationEvent(item));
        flushNotifications(repo);

        List<NotificationItem> list = repo.findAll();
        assertEquals(1, list.size(), "应该成功捕获一条 SSH 连接通知");
        assertEquals(com.jgl.bovinishell.utils.I18nUtils.getString(com.jgl.bovinishell.config.I18nKeys.NOTIFICATION_SSH_CONNECT_SUCCESS), list.get(0).getTitle());
        assertTrue(list.get(0).getSubtitle().contains("192.168.20.230"));
        assertEquals(NotificationItem.NotificationType.SUCCESS, list.get(0).getType());

        File jsonFile = new File(tempDir.toFile(), "notifications.json");
        String content = Files.readString(jsonFile.toPath(), StandardCharsets.UTF_8);
        assertTrue(content.contains("SSH"), "JSON 必须包含 SSH 连接信息");
        assertTrue(content.contains("192.168.20.230"), "JSON 必须包含服务器 IP");

        // 清空
        repo.clearAll();
        String clearedContent = Files.readString(jsonFile.toPath(), StandardCharsets.UTF_8).trim();
        assertEquals("[]", clearedContent);
    }

    @Test
    @DisplayName("验证通知开发态双轨同步与沙箱隔离机制")
    void testDevWorkspaceDualSyncAndSandboxing() throws Exception {
        NotificationRepository repo = testInjector.getInstance(NotificationRepository.class);
        if (repo instanceof JsonNotificationRepository jsonRepo) {
            File mockDevFile = new File(tempDir.toFile(), "mock_dev_notifications.json");
            jsonRepo.setDevFileForTesting(mockDevFile);

            NotificationItem item = new NotificationItem(
                    "开发态双向同步测试", "用于测试沙箱隔离与双向回写", "14:30", null, null, NotificationItem.NotificationType.INFO
            );
            jsonRepo.add(item);
            jsonRepo.awaitPendingWrites(5, java.util.concurrent.TimeUnit.SECONDS);

            assertTrue(mockDevFile.exists(), "开发态双向同步文件必须生成");
            String devContent = Files.readString(mockDevFile.toPath(), StandardCharsets.UTF_8);
            assertTrue(devContent.contains("开发态双向同步测试"), "开发态同步文件必须包含测试标题");

            // 重置
            jsonRepo.setDevFileForTesting(null);
        }
    }
}
