package com.jgl.bovinishell.connection;

/**
 * 连接状态变更监听器接口。
 */
@FunctionalInterface
public interface ConnectionStateListener {

    /**
     * 当连接生命周期状态发生变化时被触发。
     *
     * @param oldStatus 变更前状态
     * @param newStatus 变更后状态
     * @param message   附加说明信息（可为 null）
     */
    void onStateChanged(ConnectionStatus oldStatus, ConnectionStatus newStatus, String message);
}
