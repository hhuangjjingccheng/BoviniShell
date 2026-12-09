package com.jgl.bovinishell.core;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.util.Collection;
import java.util.List;
import java.util.Set;
import java.util.concurrent.Callable;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.LinkedBlockingQueue;
import java.util.concurrent.RejectedExecutionException;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.ScheduledThreadPoolExecutor;
import java.util.concurrent.SynchronousQueue;
import java.util.concurrent.ThreadFactory;
import java.util.concurrent.ThreadPoolExecutor;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicLong;
import java.util.concurrent.ScheduledFuture;

/**
 * 全局统一并发与虚拟线程调度中心 (AppExecutors)。
 * <p>
 * 深度融合 Java 21 Project Loom 虚拟线程与平台线程舱壁隔离架构：
 * <ul>
 *   <li><b>虚拟线程全链路渗透</b>：针对网络传输、SSH 通道异步恢复、MCP 协议流、云同步与多主机并发编排，全面采用轻量级虚拟线程；</li>
 *   <li><b>原生调用防固定隔离</b>：针对 Pty4J / JNA 等可能触发载体线程固定（Pinning）的底层本地调用，保留 0 常驻按需伸缩的平台连接池；</li>
 *   <li><b>实时运行指标观测</b>：原子化追踪在途虚拟线程任务与累计吞吐量，支撑架构级可观测性。</li>
 * </ul>
 */
public final class AppExecutors {
    private static final Logger log = LoggerFactory.getLogger(AppExecutors.class);

    /**
     * 执行器运行态实时指标快照。
     *
     * @param activeVirtualTasks    当前正在执行中的全局虚拟线程任务数
     * @param completedVirtualTasks 启动以来已完成的全局虚拟线程任务总数
     * @param ioPlatformPoolSize    IO 平台线程池当前存活线程数
     * @param ioPlatformActive      IO 平台线程池当前活跃线程数
     * @param connPlatformPoolSize  连接舱壁平台池当前存活线程数
     * @param scheduledQueueSize    定时调度器待执行队列长度
     */
    public record ExecutorMetricsSnapshot(
            int activeVirtualTasks,
            long completedVirtualTasks,
            int ioPlatformPoolSize,
            int ioPlatformActive,
            int connPlatformPoolSize,
            int scheduledQueueSize
    ) {
    }

    private static final AtomicInteger ACTIVE_VIRTUAL_TASKS = new AtomicInteger(0);
    private static final AtomicLong COMPLETED_VIRTUAL_TASKS = new AtomicLong(0L);
    private static final Set<CompletableFuture<?>> IN_FLIGHT_PERSIST_TASKS = ConcurrentHashMap.newKeySet();

    /**
     * 后台 IO 专用弹性平台线程池（兼顾本地文件锁与同步块密集型落盘任务）
     */
    private static final ThreadPoolExecutor IO_EXECUTOR;

    /**
     * 终端会话连接建立专用舱壁隔离平台线程池（本地 PTY 启动、JNA 原生调用防载体固定专用）
     */
    private static final ThreadPoolExecutor CONNECTION_EXECUTOR;

    /**
     * JDK 21 通用虚拟线程执行器（SFTP 并发传输、HTTP 请求与异步任务编排专用）
     */
    private static final ExecutorService VIRTUAL_EXECUTOR = createMonitoredVirtualExecutor("bovini-vt-transfer");

    /**
     * JDK 21 轻量级虚拟线程 IO 调度器（云同步、日志归档、AI 诊断等高并发非阻塞 IO 专用）
     */
    private static final ExecutorService VIRTUAL_IO_EXECUTOR = createMonitoredVirtualExecutor("bovini-vt-io");

    /**
     * Apache MINA SSHD 传输链路专用虚拟线程调度器（通道读写恢复、端口转发事件与非阻塞会话关闭专用）
     */
    private static final ExecutorService SSH_VIRTUAL_EXECUTOR = createMonitoredVirtualExecutor("bovini-vt-sshd");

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
                        throw new RejectedExecutionException("AppExecutors CONNECTION_EXECUTOR 已关闭");
                    }
                    // 极端高并发批量恢复超过 16 路同时握手时，启动虚拟线程兜底，杜绝阻塞调用方或丢失连接任务
                    SSH_VIRTUAL_EXECUTOR.execute(r);
                }
        );
    }

    /**
     * 定时轮询与心跳调度专用线程池（Apache MINA SSHD 核心心跳、超时判定专用）
     */
    private static final ScheduledThreadPoolExecutor SCHEDULER;

    /**
     * 系统性能监控探测与后台指标采集专用解耦调度器
     */
    private static final ScheduledThreadPoolExecutor MONITOR_SCHEDULER;

    static {
        int schedulerPoolSize = Math.clamp(Runtime.getRuntime().availableProcessors(), 4, 8);
        SCHEDULER = new ScheduledThreadPoolExecutor(
                schedulerPoolSize,
                new NamedThreadFactory("bovini-scheduler")
        );
        SCHEDULER.setRemoveOnCancelPolicy(true);

        MONITOR_SCHEDULER = new ScheduledThreadPoolExecutor(
                2,
                new NamedThreadFactory("bovini-monitor-scheduler")
        );
        MONITOR_SCHEDULER.setRemoveOnCancelPolicy(true);
    }

    /**
     * 标记全局线程池是否已进入停机阶段
     */
    private static final AtomicBoolean SHUTTING_DOWN = new AtomicBoolean(false);

    private AppExecutors() {
    }

    /**
     * 判断全局执行器是否已进入停机销毁状态。
     *
     * @return 若正在停机或已停机返回 true
     */
    public static boolean isShuttingDown() {
        return SHUTTING_DOWN.get()
                || IO_EXECUTOR.isShutdown()
                || SCHEDULER.isShutdown()
                || MONITOR_SCHEDULER.isShutdown()
                || CONNECTION_EXECUTOR.isShutdown();
    }

    /**
     * 获取异步 IO 调度器。
     *
     * @return IO 执行器实例
     */
    public static ExecutorService io() {
        return IO_EXECUTOR;
    }

    /**
     * 获取终端连接建立专用舱壁隔离调度器。
     *
     * @return 连接专用执行器实例
     */
    public static ExecutorService connection() {
        return CONNECTION_EXECUTOR;
    }

    /**
     * 获取定时任务调度器。
     *
     * @return 定时执行器实例
     */
    public static ScheduledExecutorService scheduler() {
        return SCHEDULER;
    }

    /**
     * 获取系统性能监控与指标采样专用解耦调度器（与 SSH 核心心跳彻底物理隔离）。
     *
     * @return 监控专用定时调度器实例
     */
    public static ScheduledExecutorService monitorScheduler() {
        return MONITOR_SCHEDULER;
    }

    /**
     * 在系统性能监控专用调度器上按固定延迟周期性调度采集任务。
     *
     * @param command      周期执行的任务
     * @param initialDelay 首次延迟
     * @param delay        每次执行完成后的间隔延迟
     * @param unit         时间单位
     * @return 可取消的定时任务句柄
     */
    public static ScheduledFuture<?> scheduleMonitorWithFixedDelay(
            Runnable command, long initialDelay, long delay, TimeUnit unit) {
        return MONITOR_SCHEDULER.scheduleWithFixedDelay(command, initialDelay, delay, unit);
    }

    /**
     * 获取 JDK 21 通用虚拟线程调度器。
     *
     * @return 虚拟线程执行器实例
     */
    public static ExecutorService virtualExecutor() {
        return VIRTUAL_EXECUTOR;
    }

    /**
     * 在全局通用虚拟线程调度器中异步调度执行任务。
     *
     * @param command 待执行的异步任务
     */
    public static void executeVirtual(Runnable command) {
        VIRTUAL_EXECUTOR.execute(command);
    }

    /**
     * 获取高吞吐虚拟线程 IO 调度器。
     *
     * @return 虚拟线程 IO 执行器实例
     */
    public static ExecutorService virtualIo() {
        return VIRTUAL_IO_EXECUTOR;
    }

    /**
     * 获取专供 Apache MINA SSHD 传输与通道事件调度的虚拟线程执行器。
     *
     * @return SSH 专用虚拟线程执行器实例
     */
    public static ExecutorService sshVirtualExecutor() {
        return SSH_VIRTUAL_EXECUTOR;
    }

    /**
     * 创建带并发度信号量限流护栏的有界虚拟线程执行器（适用于运维剧本多主机并发广播、批量探测等场景）。
     *
     * @param namePrefix     虚拟线程名称前缀
     * @param maxConcurrency 最大并发任务上限
     * @return 有界虚拟线程执行器实例
     */
    public static BoundedVirtualExecutorService newBoundedVirtualExecutor(String namePrefix, int maxConcurrency) {
        return new BoundedVirtualExecutorService(namePrefix, maxConcurrency);
    }

    /**
     * 采集当前全局平台线程池与虚拟线程调度器的运行指标快照。
     *
     * @return 实时指标快照对象
     */
    public static ExecutorMetricsSnapshot captureMetrics() {
        return new ExecutorMetricsSnapshot(
                ACTIVE_VIRTUAL_TASKS.get(),
                COMPLETED_VIRTUAL_TASKS.get(),
                IO_EXECUTOR.getPoolSize(),
                IO_EXECUTOR.getActiveCount(),
                CONNECTION_EXECUTOR.getPoolSize(),
                SCHEDULER.getQueue().size()
        );
    }

    /**
     * 登记在途异步文件持久化/后台目录 IO 任务，任务完成后自动注销（无内存泄漏）。
     * 用于优雅停机与跨平台测试沙箱清理前统一排空文件句柄。
     *
     * @param future 在途异步任务句柄
     * @param <T>    返回值类型
     * @return 原 future 以便链式调用
     */
    public static <T> CompletableFuture<T> trackAsyncIoWrite(CompletableFuture<T> future) {
        if (future == null || future.isDone()) {
            return future;
        }
        IN_FLIGHT_PERSIST_TASKS.add(future);
        future.whenComplete((res, ex) -> IN_FLIGHT_PERSIST_TASKS.remove(future));
        return future;
    }

    /**
     * 等待所有已登记的在途异步落盘与后台目录 IO 任务完成（支持多轮级联任务收敛）。
     *
     * @param timeout 最大等待时间
     * @param unit    时间单位
     */
    public static void awaitPendingIoWrites(long timeout, TimeUnit unit) {
        long deadlineNanos = System.nanoTime() + unit.toNanos(Math.max(1L, timeout));
        while (true) {
            CompletableFuture<?>[] snapshot = IN_FLIGHT_PERSIST_TASKS.toArray(new CompletableFuture<?>[0]);
            if (snapshot.length == 0) {
                return;
            }
            long remainingNanos = deadlineNanos - System.nanoTime();
            if (remainingNanos <= 0L) {
                log.debug("等待在途异步落盘任务超时，剩余未完成数: {}", snapshot.length);
                return;
            }
            try {
                CompletableFuture.allOf(snapshot).get(remainingNanos, TimeUnit.NANOSECONDS);
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
                return;
            } catch (Exception e) {
                log.debug("等待在途异步落盘任务结束时捕获异常: {}", e.getMessage());
                return;
            }
        }
    }

    /**
     * 应用退出时的优雅停机。
     */
    public static void shutdown() {
        if (!SHUTTING_DOWN.compareAndSet(false, true)) {
            return;
        }
        log.info("正在关闭全局并发与虚拟线程调度器 AppExecutors...");
        try {
            SCHEDULER.shutdownNow();
            MONITOR_SCHEDULER.shutdownNow();
            CONNECTION_EXECUTOR.shutdownNow();
            SSH_VIRTUAL_EXECUTOR.shutdownNow();
            VIRTUAL_IO_EXECUTOR.shutdownNow();
            VIRTUAL_EXECUTOR.shutdownNow();
            IO_EXECUTOR.shutdown();
            if (!IO_EXECUTOR.awaitTermination(500, TimeUnit.MILLISECONDS)) {
                IO_EXECUTOR.shutdownNow();
            }
        } catch (InterruptedException e) {
            CONNECTION_EXECUTOR.shutdownNow();
            IO_EXECUTOR.shutdownNow();
            SCHEDULER.shutdownNow();
            SSH_VIRTUAL_EXECUTOR.shutdownNow();
            VIRTUAL_IO_EXECUTOR.shutdownNow();
            VIRTUAL_EXECUTOR.shutdownNow();
            Thread.currentThread().interrupt();
        }
    }

    /**
     * 创建内置异常捕获与活跃指标统计的受控虚拟线程执行器。
     */
    private static ExecutorService createMonitoredVirtualExecutor(String prefix) {
        ThreadFactory factory = Thread.ofVirtual()
                .name(prefix + "-", 0)
                .uncaughtExceptionHandler((thread, throwable) ->
                        log.error("虚拟线程 [{}] 捕获未处理异常", thread.getName(), throwable))
                .factory();
        ExecutorService raw = Executors.newThreadPerTaskExecutor(factory);
        return new MonitoredExecutorService(raw);
    }

    /**
     * 包装底层虚拟线程执行器，无锁统计在途与已完成虚拟任务数。
     */
    private static final class MonitoredExecutorService implements ExecutorService {
        private final ExecutorService delegate;

        MonitoredExecutorService(ExecutorService delegate) {
            this.delegate = delegate;
        }

        private Runnable wrap(Runnable task) {
            if (task == null) {
                throw new NullPointerException("待执行任务不能为空");
            }
            return () -> {
                ACTIVE_VIRTUAL_TASKS.incrementAndGet();
                try {
                    task.run();
                } finally {
                    ACTIVE_VIRTUAL_TASKS.decrementAndGet();
                    COMPLETED_VIRTUAL_TASKS.incrementAndGet();
                }
            };
        }

        private <T> Callable<T> wrap(Callable<T> task) {
            if (task == null) {
                throw new NullPointerException("待执行任务不能为空");
            }
            return () -> {
                ACTIVE_VIRTUAL_TASKS.incrementAndGet();
                try {
                    return task.call();
                } finally {
                    ACTIVE_VIRTUAL_TASKS.decrementAndGet();
                    COMPLETED_VIRTUAL_TASKS.incrementAndGet();
                }
            };
        }

        @Override
        public void execute(Runnable command) {
            delegate.execute(wrap(command));
        }

        @Override
        public void shutdown() {
            delegate.shutdown();
        }

        @Override
        public List<Runnable> shutdownNow() {
            return delegate.shutdownNow();
        }

        @Override
        public boolean isShutdown() {
            return delegate.isShutdown();
        }

        @Override
        public boolean isTerminated() {
            return delegate.isTerminated();
        }

        @Override
        public boolean awaitTermination(long timeout, TimeUnit unit) throws InterruptedException {
            return delegate.awaitTermination(timeout, unit);
        }

        @Override
        public <T> Future<T> submit(Callable<T> task) {
            return delegate.submit(wrap(task));
        }

        @Override
        public <T> Future<T> submit(Runnable task, T result) {
            return delegate.submit(wrap(task), result);
        }

        @Override
        public Future<?> submit(Runnable task) {
            return delegate.submit(wrap(task));
        }

        @Override
        public <T> List<Future<T>> invokeAll(Collection<? extends Callable<T>> tasks) throws InterruptedException {
            return delegate.invokeAll(tasks.stream().map(this::wrap).toList());
        }

        @Override
        public <T> List<Future<T>> invokeAll(Collection<? extends Callable<T>> tasks, long timeout, TimeUnit unit)
                throws InterruptedException {
            return delegate.invokeAll(tasks.stream().map(this::wrap).toList(), timeout, unit);
        }

        @Override
        public <T> T invokeAny(Collection<? extends Callable<T>> tasks)
                throws InterruptedException, ExecutionException {
            return delegate.invokeAny(tasks.stream().map(this::wrap).toList());
        }

        @Override
        public <T> T invokeAny(Collection<? extends Callable<T>> tasks, long timeout, TimeUnit unit)
                throws InterruptedException, ExecutionException, TimeoutException {
            return delegate.invokeAny(tasks.stream().map(this::wrap).toList(), timeout, unit);
        }
    }

    /**
     * 精准在途计数的弹性扩容线程池（Apache Tomcat ThreadPoolExecutor + TaskQueue 标准架构模型）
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
                    throw new RejectedExecutionException("AppExecutors IO_EXECUTOR 已关闭");
                }
                if (!workQueue.forceOffer(r)) {
                    submittedCount.decrementAndGet();
                    VIRTUAL_IO_EXECUTOR.execute(r);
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
     * 线程优先弹性扩容队列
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
     * 自定义命名的守护平台线程工厂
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
                    log.error("后台守护线程 [{}] 捕获未处理异常", thread.getName(), throwable));
            return t;
        }
    }
}
