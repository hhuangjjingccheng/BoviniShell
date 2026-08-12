package com.jgl.bovinishell.core.event;

import com.jgl.bovinishell.config.SessionConfig;

/**
 * 编辑会话事件。
 * 当用户在资源管理器中点击“编辑”按钮时发出。
 */
public class EditSessionEvent {
    private final SessionConfig sessionConfig;

    /**
     * 构造编辑会话事件。
     *
     * @param sessionConfig 要编辑的会话配置
     */
    public EditSessionEvent(SessionConfig sessionConfig) {
        this.sessionConfig = sessionConfig;
    }

    /**
     * 获取要编辑的会话配置。
     *
     * @return 会话配置实例
     */
    public SessionConfig getSessionConfig() {
        return sessionConfig;
    }
}
