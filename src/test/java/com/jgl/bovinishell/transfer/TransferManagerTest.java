package com.jgl.bovinishell.transfer;

import com.jgl.bovinishell.core.transfer.TransferManager;
import com.jgl.bovinishell.core.transfer.TransferTask;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;

import static org.junit.jupiter.api.Assertions.*;

public class TransferManagerTest {

    private TransferManager transferManager;

    @BeforeEach
    void setUp() {
        transferManager = TransferManager.getInstance();
        transferManager.clearCompleted();
        transferManager.cancelAll();
        transferManager.clearCompleted();
    }

    @Test
    @DisplayName("验证文件传输使用 JDK 21 虚拟线程 (Virtual Thread) 执行")
    void testVirtualThreadExecution() throws Exception {
        CountDownLatch latch = new CountDownLatch(1);
        AtomicBoolean isVirtual = new AtomicBoolean(false);

        TransferTask task = new TransferTask(
                "test-virtual-thread.txt",
                TransferTask.Type.UPLOAD,
                "/local/test.txt",
                "/remote/test.txt",
                1024,
                false
        );

        transferManager.submitTask(task, t -> {
            isVirtual.set(Thread.currentThread().isVirtual());
            latch.countDown();
        });

        boolean finished = latch.await(3, TimeUnit.SECONDS);
        assertTrue(finished, "任务应在指定时间内被虚拟线程调度执行");
        assertTrue(isVirtual.get(), "传输任务必须在 JDK 21 虚拟线程上执行");
    }

    @Test
    @DisplayName("验证任务列表严格限制最多展示 10 个任务，超出自动淘汰最早的已完成任务")
    void testMaxTaskCapacity() throws Exception {
        CountDownLatch latch = new CountDownLatch(15);

        for (int i = 1; i <= 15; i++) {
            TransferTask task = new TransferTask(
                    "file-" + i + ".bin",
                    TransferTask.Type.DOWNLOAD,
                    "/local/" + i,
                    "/remote/" + i,
                    100,
                    false
            );
            transferManager.submitTask(task, t -> {
                t.complete();
                latch.countDown();
            });
        }

        assertTrue(latch.await(5, TimeUnit.SECONDS), "所有批量传输任务应在超时前完成");
        awaitCondition(() -> transferManager.getTasks().size() == TransferManager.MAX_TASKS, 5000);

        assertTrue(transferManager.getTasks().size() <= TransferManager.MAX_TASKS,
                "任务列表中保留的任务数量不能超过 " + TransferManager.MAX_TASKS + " 个");
        assertEquals(TransferManager.MAX_TASKS, transferManager.getTasks().size(),
                "满额时任务总数应严格等于 " + TransferManager.MAX_TASKS);
    }

    @Test
    @DisplayName("验证全局总进行指标 (OverallProgress) 计算与实时更新")
    void testOverallProgressCalculation() throws Exception {
        CountDownLatch startLatch = new CountDownLatch(1);
        CountDownLatch finishLatch = new CountDownLatch(2);

        TransferTask task1 = new TransferTask("task1.zip", TransferTask.Type.UPLOAD, "/l1", "/r1", 1000, false);
        TransferTask task2 = new TransferTask("task2.zip", TransferTask.Type.DOWNLOAD, "/l2", "/r2", 1000, false);

        transferManager.submitTask(task1, t -> {
            startLatch.await();
            t.addTransferredBytes(500); // 50%
            finishLatch.countDown();
        });

        transferManager.submitTask(task2, t -> {
            startLatch.await();
            t.addTransferredBytes(500); // 50%
            finishLatch.countDown();
        });

        // 释放开始
        startLatch.countDown();
        finishLatch.await(3, TimeUnit.SECONDS);

        TransferManager.OverallProgress overall = transferManager.calculateOverallProgress();
        assertNotNull(overall);
        assertTrue(overall.getTotalCount() >= 2);
    }

    @Test
    @DisplayName("验证任务即时取消功能")
    void testTaskCancellation() throws Exception {
        CountDownLatch latch = new CountDownLatch(1);
        TransferTask task = new TransferTask("cancel-me.iso", TransferTask.Type.DOWNLOAD, "/l", "/r", 5000, false);

        transferManager.submitTask(task, t -> {
            latch.countDown();
            while (!t.isCancelRequested()) {
                Thread.sleep(50);
            }
        });

        assertTrue(latch.await(5, TimeUnit.SECONDS), "任务应及时启动");
        transferManager.cancelTask(task);

        awaitCondition(() -> task.getStatus() == TransferTask.Status.CANCELLED, 5000);
        assertEquals(TransferTask.Status.CANCELLED, task.getStatus(), "被取消的任务状态应为 CANCELLED");
    }

    @Test
    @DisplayName("验证一键清空已完成与已取消任务")
    void testClearCompleted() throws Exception {
        CountDownLatch latch = new CountDownLatch(2);

        TransferTask task1 = new TransferTask("done1.txt", TransferTask.Type.UPLOAD, "/l1", "/r1", 10, false);
        TransferTask task2 = new TransferTask("done2.txt", TransferTask.Type.DOWNLOAD, "/l2", "/r2", 10, false);

        transferManager.submitTask(task1, t -> {
            t.complete();
            latch.countDown();
        });
        transferManager.submitTask(task2, t -> {
            t.cancel();
            latch.countDown();
        });

        assertTrue(latch.await(5, TimeUnit.SECONDS), "两个任务均应完成");
        awaitCondition(() -> task1.getStatus() == TransferTask.Status.COMPLETED
                && task2.getStatus() == TransferTask.Status.CANCELLED, 5000);

        transferManager.clearCompleted();
        assertEquals(0, transferManager.getTasks().size(), "清空后任务列表应为空");
    }

    private static void awaitCondition(java.util.function.BooleanSupplier condition, long timeoutMs) throws InterruptedException {
        long deadline = System.currentTimeMillis() + timeoutMs;
        while (System.currentTimeMillis() < deadline && !condition.getAsBoolean()) {
            Thread.sleep(20);
        }
    }

    @Test
    @DisplayName("验证多语言占位符与百分号格式化不会引发 UnknownFormatConversionException")
    void testI18nFormat() {
        String formatted = com.jgl.bovinishell.utils.I18nUtils.getString(
                com.jgl.bovinishell.config.I18nKeys.SFTP_TRANSFER_ACTIVE_HINT,
                2, 5, 45
        );
        assertNotNull(formatted);
        assertTrue(formatted.contains("2") && formatted.contains("5") && formatted.contains("45%"),
                "应正确格式化占位符并保留百分号: " + formatted);
    }
}
