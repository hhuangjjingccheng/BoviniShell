package com.jgl.bovinishell.core.event;

import com.jgl.bovinishell.config.SessionConfig;

/**
 * 打开会话事件。
 * 当用户在资源管理器中双击某个会话以建立连接时发布。
 */
public class OpenSessionEvent {
    private final SessionConfig sessionConfig;

    /**
     * 构造打开会话事件。
     *
     * @param sessionConfig 要打开的会话配置
     */
    public OpenSessionEvent(SessionConfig sessionConfig) {
        this.sessionConfig = sessionConfig;
    }

    /**
     * 获取要打开的会话配置。
     *
     * @return 会话配置实例
     */
    public SessionConfig getSessionConfig() {
        return sessionConfig;
    }
}
