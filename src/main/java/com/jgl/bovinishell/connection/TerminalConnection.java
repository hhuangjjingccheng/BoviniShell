package com.jgl.bovinishell.connection;

import com.jediterm.terminal.TtyConnector;
import com.jgl.bovinishell.config.SessionConfig;

/**
 * 统一的终端活跃连接抽象接口。
 * <p>
 * 无论是 SSH 远程连接还是本地 Shell 进程，均提供标准的生命周期控制与 TtyConnector 桥接。
 */
public interface TerminalConnection extends AutoCloseable {

    /**
     * 连接实例唯一标识
     */
    String getId();

    /**
     * 会话配置
     */
    SessionConfig getConfig();

    /**
     * 当前生命周期状态
     */
    ConnectionStatus getStatus();

    /**
     * 获取 JediTerm 底层 Tty 连接器
     */
    TtyConnector getTtyConnector();

    /**
     * 判断当前是否处于已连接工作状态
     */
    boolean isConnected();

    /**
     * 主动关闭断开连接并释放资源
     */
    void disconnect();

    /**
     * 注册状态监听器
     */
    void addStateListener(ConnectionStateListener listener);

    /**
     * 注销状态监听器
     */
    void removeStateListener(ConnectionStateListener listener);

    /**
     * 获取底层的底层句柄对象（如 SshService、Process 等），供高级特性向下转型使用
     */
    Object getNativeHandle();

    @Override
    default void close() {
        disconnect();
    }
}
