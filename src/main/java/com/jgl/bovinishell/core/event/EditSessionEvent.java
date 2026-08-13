package com.jgl.bovinishell.core.event;

import com.jgl.bovinishell.config.SessionConfig;

/**
 * 编辑会话事件。
 * 当用户在资源管理器中点击“编辑”按钮时发出。
 */
public class EditSessionEvent {
    private final SessionConfig sessionConfig;

    public EditSessionEvent(SessionConfig sessionConfig) {
        this.sessionConfig = sessionConfig;
    }

    public SessionConfig getSessionConfig() {
        return sessionConfig;
    }
}
