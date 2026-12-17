package com.jgl.bovinishell.mcp.core;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.util.List;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicReference;

/**
 * MCP 单次工具调用的协作式取消令牌 ({@code McpCancellationToken})。
 * <p>
 * 串联 {@code notifications/cancelled}、客户端断开、策略降级强杀与服务端优雅停机信号，
 * 用于即时中断远端 SSH {@code ChannelExec}、关闭等待中的审批弹窗并终止在途工具执行。
 */
public class McpCancellationToken {
    private static final Logger log = LoggerFactory.getLogger(McpCancellationToken.class);

    private final AtomicBoolean cancelled = new AtomicBoolean(false);
    private final AtomicReference<String> cancelReason = new AtomicReference<>();
    private final List<Runnable> listeners = new CopyOnWriteArrayList<>();

    /**
     * 创建一个默认未取消的独立取消令牌。
     */
    public McpCancellationToken() {
    }

    /**
     * 触发取消并通知所有已注册的清理钩子（幂等，仅首次触发执行回调）。
     *
     * @param reason 取消原因说明
     * @return 若由本次调用首次触发取消返回 true
     */
    public boolean cancel(String reason) {
        String safeReason = (reason != null && !reason.isBlank()) ? reason.trim() : "Cancelled";
        cancelReason.compareAndSet(null, safeReason);
        if (cancelled.compareAndSet(false, true)) {
            for (Runnable listener : listeners) {
                invokeListenerSafely(listener);
            }
            listeners.clear();
            return true;
        }
        return false;
    }

    /**
     * 判断当前调用是否已被取消。
     */
    public boolean isCancelled() {
        return cancelled.get();
    }

    /**
     * 获取触发取消的原因说明（未取消时返回 null）。
     */
    public String getCancelReason() {
        return cancelReason.get();
    }

    /**
     * 注册取消监听器；若令牌在注册时已处于取消态，则立即同步执行该回调。
     *
     * @param listener 取消清理回调
     */
    public void onCancel(Runnable listener) {
        if (listener == null) {
            return;
        }
        if (cancelled.get()) {
            invokeListenerSafely(listener);
            return;
        }
        listeners.add(listener);
        if (cancelled.get() && listeners.remove(listener)) {
            invokeListenerSafely(listener);
        }
    }

    private static void invokeListenerSafely(Runnable listener) {
        try {
            listener.run();
        } catch (Throwable t) {
            log.debug("执行 MCP 取消清理回调异常: {}", t.getMessage());
        }
    }
}
