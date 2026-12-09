package com.jgl.bovinishell.sync.git;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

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
    private static final Logger log = LoggerFactory.getLogger(GitTaskContext.class);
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
            } catch (Exception e) {
                log.trace("取消态强制销毁已注册 Git 进程异常: {}", e.getMessage());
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
                } catch (Exception e) {
                    log.trace("取消 Git 任务终止底层进程异常: {}", e.getMessage());
                }
            }
            for (Runnable listener : cancelListeners) {
                try {
                    listener.run();
                } catch (Exception e) {
                    log.debug("执行 Git 取消回调监听器异常: {}", e.getMessage());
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
                } catch (Exception e) {
                    log.debug("补触发已取消 Git 任务监听器异常: {}", e.getMessage());
                }
            }
        }
    }
}
