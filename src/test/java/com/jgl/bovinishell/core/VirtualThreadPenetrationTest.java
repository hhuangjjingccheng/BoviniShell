package com.jgl.bovinishell.core;

import com.jgl.bovinishell.ssh.SshClientManager;
import org.apache.sshd.client.SshClient;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicInteger;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Java 21 虚拟线程全链路渗透与有界并发信号量舱壁执行器单元测试。
 */
class VirtualThreadPenetrationTest {

    @Test
    void testGlobalVirtualExecutorsRunOnVirtualThreadsAndTrackMetrics() throws Exception {
        AppExecutors.ExecutorMetricsSnapshot before = AppExecutors.captureMetrics();
        assertNotNull(before);

        AtomicBoolean ioIsVirtual = new AtomicBoolean(false);
        AtomicBoolean sshIsVirtual = new AtomicBoolean(false);
        AtomicBoolean transferIsVirtual = new AtomicBoolean(false);

        Future<?> f1 = AppExecutors.virtualIo().submit(() -> ioIsVirtual.set(Thread.currentThread().isVirtual()));
        Future<?> f2 = AppExecutors.sshVirtualExecutor().submit(() -> sshIsVirtual.set(Thread.currentThread().isVirtual()));
        Future<?> f3 = AppExecutors.virtualExecutor().submit(() -> transferIsVirtual.set(Thread.currentThread().isVirtual()));

        f1.get(5, TimeUnit.SECONDS);
        f2.get(5, TimeUnit.SECONDS);
        f3.get(5, TimeUnit.SECONDS);

        assertTrue(ioIsVirtual.get(), "virtualIo 调度器必须运行在 Java 21 虚拟线程上");
        assertTrue(sshIsVirtual.get(), "sshVirtualExecutor 调度器必须运行在 Java 21 虚拟线程上");
        assertTrue(transferIsVirtual.get(), "virtualExecutor 调度器必须运行在 Java 21 虚拟线程上");

        AppExecutors.ExecutorMetricsSnapshot after = AppExecutors.captureMetrics();
        assertTrue(after.completedVirtualTasks() >= before.completedVirtualTasks() + 3,
                "已完成虚拟线程任务计数应当准确累加");
    }

    @Test
    void testBoundedVirtualExecutorEnforcesMaxConcurrencyAndVirtualThreads() throws Exception {
        int maxConcurrency = 3;
        int totalTasks = 18;
        BoundedVirtualExecutorService bounded = AppExecutors.newBoundedVirtualExecutor("test-vt-bounded", maxConcurrency);
        assertEquals(maxConcurrency, bounded.getMaxConcurrency());

        AtomicInteger currentConcurrent = new AtomicInteger(0);
        AtomicInteger peakConcurrent = new AtomicInteger(0);
        AtomicBoolean allVirtual = new AtomicBoolean(true);
        List<Future<?>> futures = new ArrayList<>();

        try {
            for (int i = 0; i < totalTasks; i++) {
                futures.add(bounded.submit(() -> {
                    if (!Thread.currentThread().isVirtual()) {
                        allVirtual.set(false);
                    }
                    int active = currentConcurrent.incrementAndGet();
                    peakConcurrent.accumulateAndGet(active, Math::max);
                    try {
                        Thread.sleep(25);
                    } catch (InterruptedException e) {
                        Thread.currentThread().interrupt();
                    } finally {
                        currentConcurrent.decrementAndGet();
                    }
                }));
            }

            for (Future<?> f : futures) {
                f.get(10, TimeUnit.SECONDS);
            }

            assertTrue(allVirtual.get(), "有界执行器内部所有工作任务均须运行在虚拟线程之上");
            assertTrue(peakConcurrent.get() <= maxConcurrency,
                    "峰值并发数不得突破信号量上限: peak=" + peakConcurrent.get());
            assertTrue(peakConcurrent.get() >= 2, "并发压测期间应当达到多路并行");
            assertEquals(totalTasks, bounded.getCompletedCount(), "累计完成任务数必须等于提交总数");
            assertEquals(0, bounded.getActiveCount(), "全部任务结束后活跃数应归零");
        } finally {
            bounded.shutdown();
            assertTrue(bounded.awaitTermination(5, TimeUnit.SECONDS));
            assertTrue(bounded.isShutdown());
        }
    }

    @Test
    void testBoundedVirtualExecutorShutdownNowInterruptsBlockedTasks() throws Exception {
        BoundedVirtualExecutorService bounded = AppExecutors.newBoundedVirtualExecutor("test-vt-interrupt", 2);
        CountDownLatch startedLatch = new CountDownLatch(1);
        CountDownLatch interruptedLatch = new CountDownLatch(1);

        bounded.execute(() -> {
            startedLatch.countDown();
            try {
                Thread.sleep(10_000);
            } catch (InterruptedException e) {
                interruptedLatch.countDown();
                Thread.currentThread().interrupt();
            }
        });

        assertTrue(startedLatch.await(3, TimeUnit.SECONDS));
        bounded.shutdownNow();
        assertTrue(interruptedLatch.await(3, TimeUnit.SECONDS), "shutdownNow 必须能够立即中断阻塞中的虚拟线程任务");
    }

    @Test
    void testSshClientManagerInjectsVirtualThreadResumeFactory() {
        SshClient client = SshClientManager.getClient();
        assertNotNull(client);
        assertFalse(client.isClosed());
        assertTrue(SshClientManager.isVirtualThreadResumeEnabled(),
                "全局 SshClient 应当成功注入基于 Java 21 虚拟线程的 NIO2 通道恢复工厂");
    }
}
