package com.jgl.bovinishell.sync.git;

import java.util.List;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.atomic.AtomicBoolean;

/**
 * Git 异步任务生命周期与取消控制上下文 (GitTaskContext)。
 * <p>
 * 用于关联底层执行中的 Git Process，在用户点击状态栏取消按钮 (⏹) 时强行终止进程，
 * 并触发已注册的取消监听器（如回滚变基状态、刷新视图等）。
 */
public class GitTaskContext {
    private volatile Process currentProcess;
    private final AtomicBoolean cancelled = new AtomicBoolean(false);
    private final List<Runnable> cancelListeners = new CopyOnWriteArrayList<>();

    /**
     * 注册当前关联执行中的底层 Git Process。
     * 若在注册前用户已触发了取消操作，则立即强制终止该进程。
     *
     * @param process 底层 Git Process 实例
     */
    public void registerProcess(Process process) {
        this.currentProcess = process;
        if (cancelled.get() && process != null) {
            try {
                process.destroyForcibly();
            } catch (Exception ignored) {
            }
        }
    }

    /**
     * 触发任务取消，立即强制终止底层进程并通知所有取消监听器。
     */
    public void cancel() {
        if (cancelled.compareAndSet(false, true)) {
            Process p = this.currentProcess;
            if (p != null) {
                try {
                    p.destroyForcibly();
                } catch (Exception ignored) {
                }
            }
            for (Runnable listener : cancelListeners) {
                try {
                    listener.run();
                } catch (Exception ignored) {
                }
            }
        }
    }

    /**
     * 获取当前任务是否已被用户取消。
     *
     * @return true 若已取消
     */
    public boolean isCancelled() {
        return cancelled.get();
    }

    /**
     * 添加取消回调监听器。
     *
     * @param listener 取消时执行的回调
     */
    public void addCancelListener(Runnable listener) {
        if (listener != null) {
            cancelListeners.add(listener);
            if (cancelled.get()) {
                try {
                    listener.run();
                } catch (Exception ignored) {
                }
            }
        }
    }
}
