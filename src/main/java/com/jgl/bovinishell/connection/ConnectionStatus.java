package com.jgl.bovinishell.connection;

/**
 * 终端连接生命周期状态枚举。
 */
public enum ConnectionStatus {
    /**
     * 未连接或已正常关闭断开
     */
    DISCONNECTED,

    /**
     * 正在建立网络连接与身份认证鉴权
     */
    CONNECTING,

    /**
     * 连接已建立，PTY 通道正常工作中
     */
    CONNECTED,

    /**
     * 网络闪断或心跳丢失，正在尝试自动重连
     */
    RECONNECTING,

    /**
     * 连接失败（如密码错误、超时、网络不可达）
     */
    FAILED
}
