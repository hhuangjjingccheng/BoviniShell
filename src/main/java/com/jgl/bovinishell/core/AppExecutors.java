package com.jgl.bovinishell.core;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.util.concurrent.*;
import java.util.concurrent.atomic.AtomicBoolean;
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
     * 后台 IO 专用线程池（SFTP 传输、文件读写、远程指令采集等）
     * 优化策略：采用“线程优先弹性扩容队列 (ScalingTaskQueue)”，核心线程 2，最大 16，
     * 存在空闲线程时优先复用，当活跃线程满载时立即按需扩容至 16（彻底消除传统有界队列在核心线程阻塞时的饥饿死锁），
     * 并启用 allowCoreThreadTimeOut(true)，在空闲期将所有非活跃线程自动回收销毁。
     */
    private static final ThreadPoolExecutor IO_EXECUTOR;

    /**
     * 终端会话连接建立专用舱壁隔离线程池（本地 PTY 启动、SSH 握手认证专用）
     * 优化策略：0 常驻核心线程（空闲期零资源占用），按需即时分配独立平台线程（避免 JNA/Pty4J 原生调用固定虚拟线程载体），
     * 与大批量 SFTP/监控 IO 物理舱壁隔离，保障任何负载下新建本地终端与 SSH 会话零排队响应。
     */
    private static final ThreadPoolExecutor CONNECTION_EXECUTOR;

    /**
     * JDK 21 虚拟线程执行器（SFTP 文件并发上传/下载网络 IO 及异步任务编排专用）
     */
    private static final ExecutorService VIRTUAL_EXECUTOR = Executors.newThreadPerTaskExecutor(
            Thread.ofVirtual().name("bovini-vt-transfer-", 0).factory()
    );

    static {
        ScalingTaskQueue ioQueue = new ScalingTaskQueue(256);
        IO_EXECUTOR = new ScalingThreadPoolExecutor(
                2,
                16,
                30L, TimeUnit.SECONDS,
                ioQueue,
                new NamedThreadFactory("bovini-io")
        );
        IO_EXECUTOR.allowCoreThreadTimeOut(true);

        NamedThreadFactory connThreadFactory = new NamedThreadFactory("bovini-conn");
        CONNECTION_EXECUTOR = new ThreadPoolExecutor(
                0,
                16,
                30L, TimeUnit.SECONDS,
                new SynchronousQueue<>(),
                connThreadFactory,
                (r, exec) -> {
                    if (exec.isShutdown()) {
                        throw new RejectedExecutionException("AppExecutors CONNECTION_EXECUTOR has been shut down");
                    }
                    // 极端高并发批量恢复超过 16 路同时握手时，启动临时守护平台线程兜底，杜绝阻塞调用方或丢失连接任务
                    connThreadFactory.newThread(r).start();
                }
        );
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
     * 标记全局线程池是否已进入停机阶段
     */
    private static final AtomicBoolean SHUTTING_DOWN = new AtomicBoolean(false);

    private AppExecutors() {
    }

    /**
     * 判断全局执行器是否已进入停机销毁状态
     */
    public static boolean isShuttingDown() {
        return SHUTTING_DOWN.get()
                || IO_EXECUTOR.isShutdown()
                || SCHEDULER.isShutdown()
                || CONNECTION_EXECUTOR.isShutdown();
    }

    /**
     * 获取异步 IO 调度器
     */
    public static ExecutorService io() {
        return IO_EXECUTOR;
    }

    /**
     * 获取终端连接建立专用舱壁隔离调度器
     */
    public static ExecutorService connection() {
        return CONNECTION_EXECUTOR;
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
        if (!SHUTTING_DOWN.compareAndSet(false, true)) {
            return;
        }
        log.info("Shutting down AppExecutors...");
        try {
            SCHEDULER.shutdownNow();
            CONNECTION_EXECUTOR.shutdownNow();
            VIRTUAL_EXECUTOR.shutdownNow();
            IO_EXECUTOR.shutdown();
            if (!IO_EXECUTOR.awaitTermination(500, TimeUnit.MILLISECONDS)) {
                IO_EXECUTOR.shutdownNow();
            }
        } catch (InterruptedException e) {
            CONNECTION_EXECUTOR.shutdownNow();
            IO_EXECUTOR.shutdownNow();
            SCHEDULER.shutdownNow();
            VIRTUAL_EXECUTOR.shutdownNow();
            Thread.currentThread().interrupt();
        }
    }

    /**
     * 精准在途计数的弹性扩容线程池（Apache Tomcat ThreadPoolExecutor + TaskQueue 标准架构模型）：
     * 通过原子维护 submittedCount（执行中 + 队列待执行任务总数），消除内核线程唤醒延迟导致的 getActiveCount() 滞后竞态。
     */
    private static final class ScalingThreadPoolExecutor extends ThreadPoolExecutor {
        private final AtomicInteger submittedCount = new AtomicInteger(0);

        ScalingThreadPoolExecutor(int corePoolSize,
                                  int maximumPoolSize,
                                  long keepAliveTime,
                                  TimeUnit unit,
                                  ScalingTaskQueue workQueue,
                                  ThreadFactory threadFactory) {
            super(corePoolSize, maximumPoolSize, keepAliveTime, unit, workQueue, threadFactory);
            workQueue.setExecutor(this);
            setRejectedExecutionHandler((r, exec) -> {
                if (exec.isShutdown()) {
                    throw new RejectedExecutionException("AppExecutors IO_EXECUTOR has been shut down");
                }
                // 并发扩容至 maximumPoolSize 边界竞态下优先强制入队缓冲；队列亦满时降级至虚拟线程执行，严禁阻塞 Swing EDT
                if (!workQueue.forceOffer(r)) {
                    submittedCount.decrementAndGet();
                    VIRTUAL_EXECUTOR.execute(r);
                }
            });
        }

        int getSubmittedCount() {
            return submittedCount.get();
        }

        @Override
        public void execute(Runnable command) {
            if (command == null) {
                throw new NullPointerException();
            }
            submittedCount.incrementAndGet();
            try {
                super.execute(command);
            } catch (Throwable t) {
                submittedCount.decrementAndGet();
                throw t;
            }
        }

        @Override
        protected void afterExecute(Runnable r, Throwable t) {
            submittedCount.decrementAndGet();
            super.afterExecute(r, t);
        }
    }

    /**
     * 线程优先弹性扩容队列：
     * 1. 若在途任务总数 (submittedCount) <= 当前存活线程数 (poolSize)，说明必有空闲线程可复用，直接入队；
     * 2. 若在途任务数已超过存活线程数且尚未达到 maximumPoolSize，返回 false 驱动即时创建新线程；
     * 3. 达到 maximumPoolSize 上限后，再进入有界队列排队缓冲。
     */
    private static final class ScalingTaskQueue extends LinkedBlockingQueue<Runnable> {
        private volatile ScalingThreadPoolExecutor executor;

        ScalingTaskQueue(int capacity) {
            super(capacity);
        }

        void setExecutor(ScalingThreadPoolExecutor executor) {
            this.executor = executor;
        }

        @Override
        public boolean offer(Runnable runnable) {
            ScalingThreadPoolExecutor exec = this.executor;
            if (exec == null) {
                return super.offer(runnable);
            }
            int currentPoolSize = exec.getPoolSize();
            if (exec.getSubmittedCount() <= currentPoolSize) {
                return super.offer(runnable);
            }
            if (currentPoolSize < exec.getMaximumPoolSize()) {
                return false;
            }
            return super.offer(runnable);
        }

        boolean forceOffer(Runnable runnable) {
            return super.offer(runnable);
        }
    }

    /**
     * 自定义命名的 Daemon 线程工厂（内置未捕获异常与 Error 兜底日志）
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
            t.setUncaughtExceptionHandler((thread, throwable) ->
                    log.error("Uncaught throwable in background thread [{}]", thread.getName(), throwable));
            return t;
        }
    }
}
