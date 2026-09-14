package com.jgl.bovinishell.core;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.util.concurrent.*;
import java.util.concurrent.atomic.AtomicInteger;

/**
 * 全局统一线程池管理器 (AppExecutors)
 * <p>
 * 为 SSH 连接、SFTP 文件传输、系统监控等后台异步任务提供隔离的线程池，
 * 避免占用公共 ForkJoinPool 或频繁随意创建非受控线程。
 */
public final class AppExecutors {
    private static final Logger log = LoggerFactory.getLogger(AppExecutors.class);

    /**
     * 后台 IO 专用线程池（SSH 握手、SFTP 传输、文件读写等）
     * 优化策略：核心线程数收敛至 2，最大 16，并启用 allowCoreThreadTimeOut(true)，
     * 在空闲期将所有非活跃线程自动回收销毁，避免空闲期无故常驻 8~16 个线程。
     */
    private static final ThreadPoolExecutor IO_EXECUTOR;
    static {
        IO_EXECUTOR = new ThreadPoolExecutor(
                2,
                16,
                30L, TimeUnit.SECONDS,
                new LinkedBlockingQueue<>(256),
                new NamedThreadFactory("bovini-io"),
                new ThreadPoolExecutor.CallerRunsPolicy()
        );
        IO_EXECUTOR.allowCoreThreadTimeOut(true);
    }

    /**
     * 定时轮询与调度专用线程池（系统指标监控、会话心跳等）
     * 优化策略：收敛至 1 个核心调度线程（定时任务仅负责微秒级心跳与指标探活，单线程足矣），
     * 并启用 setRemoveOnCancelPolicy(true) 避免取消的任务在队列中持有滞留引用。
     */
    private static final ScheduledThreadPoolExecutor SCHEDULER;
    static {
        SCHEDULER = new ScheduledThreadPoolExecutor(
                1,
                new NamedThreadFactory("bovini-scheduler")
        );
        SCHEDULER.setRemoveOnCancelPolicy(true);
    }

    /**
     * JDK 21 虚拟线程执行器（SFTP 文件并发上传/下载网络 IO 专用）
     */
    private static final ExecutorService VIRTUAL_EXECUTOR = Executors.newThreadPerTaskExecutor(
            Thread.ofVirtual().name("bovini-vt-transfer-", 0).factory()
    );

    private AppExecutors() {
    }

    /**
     * 获取异步 IO 调度器
     */
    public static ExecutorService io() {
        return IO_EXECUTOR;
    }

    /**
     * 获取定时调度器
     */
    public static ScheduledExecutorService scheduler() {
        return SCHEDULER;
    }

    /**
     * 获取 JDK 21 虚拟线程调度器
     */
    public static ExecutorService virtualExecutor() {
        return VIRTUAL_EXECUTOR;
    }

    /**
     * 应用退出时的优雅停机
     */
    public static void shutdown() {
        log.info("Shutting down AppExecutors...");
        try {
            SCHEDULER.shutdown();
            IO_EXECUTOR.shutdown();
            VIRTUAL_EXECUTOR.shutdown();
            if (!IO_EXECUTOR.awaitTermination(2, TimeUnit.SECONDS)) {
                IO_EXECUTOR.shutdownNow();
            }
            if (!SCHEDULER.awaitTermination(2, TimeUnit.SECONDS)) {
                SCHEDULER.shutdownNow();
            }
            if (!VIRTUAL_EXECUTOR.awaitTermination(2, TimeUnit.SECONDS)) {
                VIRTUAL_EXECUTOR.shutdownNow();
            }
        } catch (InterruptedException e) {
            IO_EXECUTOR.shutdownNow();
            SCHEDULER.shutdownNow();
            VIRTUAL_EXECUTOR.shutdownNow();
            Thread.currentThread().interrupt();
        }
    }

    /**
     * 自定义命名的 Daemon 线程工厂
     */
    private static class NamedThreadFactory implements ThreadFactory {
        private final String prefix;
        private final AtomicInteger threadNumber = new AtomicInteger(1);

        NamedThreadFactory(String prefix) {
            this.prefix = prefix;
        }

        @Override
        public Thread newThread(Runnable r) {
            Thread t = new Thread(r, prefix + "-" + threadNumber.getAndIncrement());
            t.setDaemon(true);
            return t;
        }
    }
}
