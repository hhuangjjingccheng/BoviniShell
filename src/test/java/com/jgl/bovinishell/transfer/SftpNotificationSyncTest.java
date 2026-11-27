package com.jgl.bovinishell.transfer;

import com.google.inject.AbstractModule;
import com.google.inject.Guice;
import com.google.inject.Injector;
import com.google.inject.name.Names;
import com.jgl.bovinishell.core.AppContext;
import com.jgl.bovinishell.core.EventBusManager;
import com.jgl.bovinishell.core.event.NewNotificationEvent;
import com.jgl.bovinishell.core.transfer.TransferManager;
import com.jgl.bovinishell.core.transfer.TransferTask;
import com.jgl.bovinishell.infrastructure.storage.DataStorageService;
import com.jgl.bovinishell.infrastructure.storage.JsonFileDataStorageService;
import com.jgl.bovinishell.model.NotificationItem;
import com.jgl.bovinishell.repository.ConfigRepository;
import com.jgl.bovinishell.repository.NotificationRepository;
import com.jgl.bovinishell.repository.impl.JsonConfigRepository;
import com.jgl.bovinishell.repository.impl.JsonNotificationRepository;
import com.jgl.bovinishell.ssh.SftpNotificationUtils;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.util.List;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;

import static org.junit.jupiter.api.Assertions.*;

public class SftpNotificationSyncTest {

    @TempDir
    static Path tempDir;

    private EventBusManager.Subscription subscription;
    private JsonNotificationRepository notificationRepository;
    private final List<NotificationItem> receivedNotifications = new CopyOnWriteArrayList<>();

    @BeforeEach
    void setUp() {
        String testDataDir = tempDir.toAbsolutePath().toString();
        Injector testInjector = Guice.createInjector(new AbstractModule() {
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
        NotificationRepository repo = testInjector.getInstance(NotificationRepository.class);
        notificationRepository = (repo instanceof JsonNotificationRepository jsonRepo) ? jsonRepo : null;
        receivedNotifications.clear();
        subscription = EventBusManager.subscribe(
                NewNotificationEvent.class,
                event -> receivedNotifications.add(event.getItem()),
                EventBusManager.ThreadMode.BACKGROUND
        );
    }

    @AfterEach
    void tearDown() {
        if (subscription != null) {
            subscription.unsubscribe();
            subscription = null;
        }
        if (notificationRepository != null) {
            notificationRepository.shutdown(5, TimeUnit.SECONDS);
            notificationRepository = null;
        }
        receivedNotifications.clear();
        AppContext.shutdown();
    }

    @Test
    @DisplayName("测试上传完成与失败通知正确同步到事件总线")
    void testUploadNotificationSync() {
        TransferTask successTask = new TransferTask(
                "app.tar.gz",
                TransferTask.Type.UPLOAD,
                "/Users/local/app.tar.gz",
                "/remote/app.tar.gz",
                2048,
                false
        );
        SftpNotificationUtils.notifyUploadSuccess(successTask);

        TransferTask failedFolderTask = new TransferTask(
                "my_project",
                TransferTask.Type.UPLOAD,
                "/Users/local/my_project",
                "/remote/my_project",
                0,
                true
        );
        failedFolderTask.fail("Permission denied");
        SftpNotificationUtils.notifyUploadFailed(failedFolderTask);

        assertEquals(2, receivedNotifications.size());

        NotificationItem item1 = receivedNotifications.get(0);
        assertEquals("SFTP 文件上传完成", item1.getTitle());
        assertTrue(item1.getSubtitle().contains("app.tar.gz"));
        assertTrue(item1.getSubtitle().contains("/remote/app.tar.gz"));
        assertEquals(NotificationItem.NotificationType.INFO, item1.getType());
        assertNotNull(item1.getTime());

        NotificationItem item2 = receivedNotifications.get(1);
        assertEquals("SFTP 文件夹上传失败", item2.getTitle());
        assertTrue(item2.getSubtitle().contains("my_project"));
        assertTrue(item2.getSubtitle().contains("Permission denied"));
        assertEquals(NotificationItem.NotificationType.ERROR, item2.getType());
    }

    @Test
    @DisplayName("测试下载完成与失败通知正确同步到事件总线")
    void testDownloadNotificationSync() {
        TransferTask successTask = new TransferTask(
                "backup.sql",
                TransferTask.Type.DOWNLOAD,
                "/Users/local/backup.sql",
                "/remote/backup.sql",
                4096,
                false
        );
        SftpNotificationUtils.notifyDownloadSuccess(successTask);

        TransferTask failedTask = new TransferTask(
                "data_dir",
                TransferTask.Type.DOWNLOAD,
                "/Users/local/data_dir",
                "/remote/data_dir",
                0,
                true
        );
        failedTask.fail("Connection reset");
        SftpNotificationUtils.notifyDownloadFailed(failedTask);

        assertEquals(2, receivedNotifications.size());

        NotificationItem item1 = receivedNotifications.get(0);
        assertEquals("SFTP 文件下载完成", item1.getTitle());
        assertTrue(item1.getSubtitle().contains("backup.sql"));
        assertEquals(NotificationItem.NotificationType.INFO, item1.getType());

        NotificationItem item2 = receivedNotifications.get(1);
        assertEquals("SFTP 文件夹下载失败", item2.getTitle());
        assertTrue(item2.getSubtitle().contains("Connection reset"));
        assertEquals(NotificationItem.NotificationType.ERROR, item2.getType());
    }

    @Test
    @DisplayName("测试重命名操作成功与失败通知分发")
    void testRenameNotificationSync() {
        SftpNotificationUtils.notifyRenameSuccess("old_name.txt", "new_name.txt");
        SftpNotificationUtils.notifyRenameFailed("foo.txt", "bar.txt", "File already exists");

        assertEquals(2, receivedNotifications.size());

        NotificationItem successItem = receivedNotifications.get(0);
        assertEquals("SFTP 重命名成功", successItem.getTitle());
        assertTrue(successItem.getSubtitle().contains("old_name.txt"));
        assertTrue(successItem.getSubtitle().contains("new_name.txt"));
        assertEquals(NotificationItem.NotificationType.INFO, successItem.getType());

        NotificationItem failedItem = receivedNotifications.get(1);
        assertEquals("SFTP 重命名失败", failedItem.getTitle());
        assertTrue(failedItem.getSubtitle().contains("File already exists"));
        assertEquals(NotificationItem.NotificationType.ERROR, failedItem.getType());
    }

    @Test
    @DisplayName("测试移动操作成功与失败通知分发")
    void testMoveNotificationSync() {
        SftpNotificationUtils.notifyMoveSuccess("config.yaml", "/etc/nginx");
        SftpNotificationUtils.notifyMoveFailed("config.yaml", "Disk quota exceeded");

        assertEquals(2, receivedNotifications.size());

        NotificationItem successItem = receivedNotifications.get(0);
        assertEquals("SFTP 移动成功", successItem.getTitle());
        assertTrue(successItem.getSubtitle().contains("config.yaml"));
        assertTrue(successItem.getSubtitle().contains("/etc/nginx"));
        assertEquals(NotificationItem.NotificationType.INFO, successItem.getType());

        NotificationItem failedItem = receivedNotifications.get(1);
        assertEquals("SFTP 移动失败", failedItem.getTitle());
        assertTrue(failedItem.getSubtitle().contains("Disk quota exceeded"));
        assertEquals(NotificationItem.NotificationType.ERROR, failedItem.getType());
    }

    @Test
    @DisplayName("测试删除操作成功与失败通知分发（单项与多项）")
    void testDeleteNotificationSync() {
        // 单个删除成功
        SftpNotificationUtils.notifyDeleteSuccess(List.of("temp.log"));
        // 批量删除成功
        SftpNotificationUtils.notifyDeleteSuccess(List.of("a.txt", "b.txt", "c.txt"));
        // 删除失败
        SftpNotificationUtils.notifyDeleteFailed(List.of("readonly.txt"), "Access denied");

        assertEquals(3, receivedNotifications.size());

        NotificationItem singleDel = receivedNotifications.get(0);
        assertEquals("SFTP 删除成功", singleDel.getTitle());
        assertTrue(singleDel.getSubtitle().contains("temp.log"));
        assertEquals(NotificationItem.NotificationType.INFO, singleDel.getType());

        NotificationItem multiDel = receivedNotifications.get(1);
        assertEquals("SFTP 删除成功", multiDel.getTitle());
        assertTrue(multiDel.getSubtitle().contains("3 个项目"));
        assertTrue(multiDel.getSubtitle().contains("a.txt, b.txt, c.txt"));
        assertEquals(NotificationItem.NotificationType.INFO, multiDel.getType());

        NotificationItem failedDel = receivedNotifications.get(2);
        assertEquals("SFTP 删除失败", failedDel.getTitle());
        assertTrue(failedDel.getSubtitle().contains("Access denied"));
        assertEquals(NotificationItem.NotificationType.ERROR, failedDel.getType());
    }

    @Test
    @DisplayName("测试新建文件夹与新建文件通知分发")
    void testCreateFileAndFolderNotificationSync() {
        SftpNotificationUtils.notifyCreateFolderSuccess("new_folder", "/home/user");
        SftpNotificationUtils.notifyCreateFolderFailed("bad/folder", "Invalid name");

        SftpNotificationUtils.notifyCreateFileSuccess("readme.md", "/home/user");
        SftpNotificationUtils.notifyCreateFileFailed("locked.txt", "Read-only filesystem");

        assertEquals(4, receivedNotifications.size());

        assertEquals("SFTP 新建文件夹成功", receivedNotifications.get(0).getTitle());
        assertTrue(receivedNotifications.get(0).getSubtitle().contains("/home/user"));
        assertTrue(receivedNotifications.get(0).getSubtitle().contains("new_folder"));
        assertEquals(NotificationItem.NotificationType.INFO, receivedNotifications.get(0).getType());

        assertEquals("SFTP 新建文件夹失败", receivedNotifications.get(1).getTitle());
        assertTrue(receivedNotifications.get(1).getSubtitle().contains("Invalid name"));
        assertEquals(NotificationItem.NotificationType.ERROR, receivedNotifications.get(1).getType());

        assertEquals("SFTP 新建文件成功", receivedNotifications.get(2).getTitle());
        assertTrue(receivedNotifications.get(2).getSubtitle().contains("readme.md"));
        assertEquals(NotificationItem.NotificationType.INFO, receivedNotifications.get(2).getType());

        assertEquals("SFTP 新建文件失败", receivedNotifications.get(3).getTitle());
        assertTrue(receivedNotifications.get(3).getSubtitle().contains("Read-only filesystem"));
        assertEquals(NotificationItem.NotificationType.ERROR, receivedNotifications.get(3).getType());
    }

    @Test
    @DisplayName("测试修改权限操作通知分发")
    void testChmodNotificationSync() {
        SftpNotificationUtils.notifyChmodSuccess("run.sh", "rwxr-xr-x (0755)");
        SftpNotificationUtils.notifyChmodFailed("run.sh", "Operation not permitted");

        assertEquals(2, receivedNotifications.size());

        NotificationItem successItem = receivedNotifications.get(0);
        assertEquals("SFTP 权限修改成功", successItem.getTitle());
        assertTrue(successItem.getSubtitle().contains("run.sh"));
        assertTrue(successItem.getSubtitle().contains("0755"));
        assertEquals(NotificationItem.NotificationType.INFO, successItem.getType());

        NotificationItem failedItem = receivedNotifications.get(1);
        assertEquals("SFTP 权限修改失败", failedItem.getTitle());
        assertTrue(failedItem.getSubtitle().contains("Operation not permitted"));
        assertEquals(NotificationItem.NotificationType.ERROR, failedItem.getType());
    }

    @Test
    @DisplayName("测试 TransferManager 执行底层传输任务时全自动触发通知")
    void testTransferManagerAutoNotification() throws Exception {
        TransferManager manager = TransferManager.getInstance();
        manager.clearCompleted();

        CountDownLatch latch = new CountDownLatch(2);

        TransferTask uploadTask = new TransferTask("test_auto_up.txt", TransferTask.Type.UPLOAD, "/loc/up", "/rem/up", 512, false);
        TransferTask downloadTask = new TransferTask("test_auto_down.txt", TransferTask.Type.DOWNLOAD, "/loc/down", "/rem/down", 512, false);

        manager.submitTask(uploadTask, t -> {
            t.complete();
            latch.countDown();
        });

        manager.submitTask(downloadTask, t -> {
            t.fail("Simulated IO Error");
            latch.countDown();
        });

        boolean finished = latch.await(5, TimeUnit.SECONDS);
        assertTrue(finished);
        long deadline = System.currentTimeMillis() + 5000;
        while (System.currentTimeMillis() < deadline && receivedNotifications.size() < 2) {
            Thread.sleep(20);
        }

        assertTrue(receivedNotifications.stream().anyMatch(n ->
                "SFTP 文件上传完成".equals(n.getTitle()) && n.getSubtitle().contains("test_auto_up.txt")));
        assertTrue(receivedNotifications.stream().anyMatch(n ->
                "SFTP 文件下载失败".equals(n.getTitle()) && n.getSubtitle().contains("test_auto_down.txt")));
    }
}
