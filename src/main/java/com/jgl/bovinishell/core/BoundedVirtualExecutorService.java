package com.jgl.bovinishell.core;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.util.Collections;
import java.util.List;
import java.util.Set;
import java.util.concurrent.AbstractExecutorService;
import java.util.concurrent.Callable;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.FutureTask;
import java.util.concurrent.RejectedExecutionException;
import java.util.concurrent.RunnableFuture;
import java.util.concurrent.Semaphore;
import java.util.concurrent.ThreadFactory;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicLong;

/**
 * 基于 Java 21 虚拟线程与信号量舱壁控制的有界并发执行器。
 * <p>
 * 每一个提交的任务均运行于独立的轻量级虚拟线程（Virtual Thread）之上，
 * 同时通过公平/非公平 {@link Semaphore} 严格限制同一时刻进入临界网络/远端主机的最大并发度，
 * 既彻底消除传统平台线程池阻塞上下文切换开销，又防止瞬时万级任务压垮远端 SSH {@code MaxSessions}。
 */
public class BoundedVirtualExecutorService extends AbstractExecutorService {
    private static final Logger log = LoggerFactory.getLogger(BoundedVirtualExecutorService.class);

    private final String namePrefix;
    private final int maxConcurrency;
    private final Semaphore permits;
    private final ExecutorService delegateVirtualExecutor;
    private final AtomicBoolean shutdownFlag = new AtomicBoolean(false);
    private final AtomicInteger activeCount = new AtomicInteger(0);
    private final AtomicLong completedCount = new AtomicLong(0L);
    private final Set<Thread> runningThreads = ConcurrentHashMap.newKeySet();

    /**
     * 构造有界虚拟线程执行器。
     *
     * @param namePrefix     虚拟线程名称前缀
     * @param maxConcurrency 最大允许同时执行的任务并发度（最小为 1）
     */
    public BoundedVirtualExecutorService(String namePrefix, int maxConcurrency) {
        this.namePrefix = (namePrefix != null && !namePrefix.isBlank()) ? namePrefix.trim() : "bovini-vt-bounded";
        this.maxConcurrency = Math.max(1, maxConcurrency);
        this.permits = new Semaphore(this.maxConcurrency);
        ThreadFactory factory = Thread.ofVirtual()
                .name(this.namePrefix + "-", 0)
                .uncaughtExceptionHandler((t, ex) ->
                        log.error("有界虚拟线程执行器 [{}] 捕获未处理异常", t.getName(), ex))
                .factory();
        this.delegateVirtualExecutor = Executors.newThreadPerTaskExecutor(factory);
    }

    /**
     * 获取配置的最大并发许可数。
     *
     * @return 最大并发度
     */
    public int getMaxConcurrency() {
        return maxConcurrency;
    }

    /**
     * 获取当前正在持有许可执行中的活跃虚拟线程数。
     *
     * @return 当前活跃任务数
     */
    public int getActiveCount() {
        return activeCount.get();
    }

    /**
     * 获取已完成执行的累计任务总数。
     *
     * @return 累计完成任务数
     */
    public long getCompletedCount() {
        return completedCount.get();
    }

    /**
     * 已内置信号量与指标统计包装的 FutureTask 标记子类，确保在 {@code FutureTask.set(...)} 唤醒
     * {@code Future.get()} 之前完成 {@code activeCount}/{@code completedCount} 更新与许可释放，
     * 建立严格的 Java 内存模型 happens-before 顺序。
     */
    private static final class ManagedFutureTask<V> extends FutureTask<V> {
        ManagedFutureTask(Callable<V> callable) {
            super(callable);
        }
    }

    private <V> Callable<V> wrapCallable(Callable<V> task) {
        if (task == null) {
            throw new NullPointerException("待执行任务不能为空");
        }
        return () -> {
            Thread current = Thread.currentThread();
            runningThreads.add(current);
            boolean acquired = false;
            try {
                permits.acquire();
                acquired = true;
                activeCount.incrementAndGet();
                return task.call();
            } finally {
                if (acquired) {
                    activeCount.decrementAndGet();
                    completedCount.incrementAndGet();
                    permits.release();
                }
                runningThreads.remove(current);
            }
        };
    }

    @Override
    protected <T> RunnableFuture<T> newTaskFor(Runnable runnable, T value) {
        if (runnable == null) {
            throw new NullPointerException("待执行任务不能为空");
        }
        return new ManagedFutureTask<>(wrapCallable(Executors.callable(runnable, value)));
    }

    @Override
    protected <T> RunnableFuture<T> newTaskFor(Callable<T> callable) {
        return new ManagedFutureTask<>(wrapCallable(callable));
    }

    @Override
    public void execute(Runnable command) {
        if (command == null) {
            throw new NullPointerException("待执行任务不能为空");
        }
        if (shutdownFlag.get()) {
            throw new RejectedExecutionException("有界虚拟线程执行器 [" + namePrefix + "] 已关闭");
        }
        if (command instanceof ManagedFutureTask<?>) {
            delegateVirtualExecutor.execute(command);
            return;
        }
        delegateVirtualExecutor.execute(() -> {
            Thread current = Thread.currentThread();
            runningThreads.add(current);
            boolean acquired = false;
            try {
                permits.acquire();
                acquired = true;
                activeCount.incrementAndGet();
                command.run();
            } catch (InterruptedException e) {
                current.interrupt();
                log.debug("虚拟线程任务等待并发许可时被中断: {}", current.getName());
            } finally {
                if (acquired) {
                    activeCount.decrementAndGet();
                    completedCount.incrementAndGet();
                    permits.release();
                }
                runningThreads.remove(current);
            }
        });
    }

    @Override
    public void shutdown() {
        if (shutdownFlag.compareAndSet(false, true)) {
            delegateVirtualExecutor.shutdown();
        }
    }

    @Override
    public List<Runnable> shutdownNow() {
        shutdownFlag.set(true);
        for (Thread t : runningThreads) {
            t.interrupt();
        }
        return delegateVirtualExecutor != null ? delegateVirtualExecutor.shutdownNow() : Collections.emptyList();
    }

    @Override
    public boolean isShutdown() {
        return shutdownFlag.get() || delegateVirtualExecutor.isShutdown();
    }

    @Override
    public boolean isTerminated() {
        return delegateVirtualExecutor.isTerminated();
    }

    @Override
    public boolean awaitTermination(long timeout, TimeUnit unit) throws InterruptedException {
        return delegateVirtualExecutor.awaitTermination(timeout, unit);
    }
}
