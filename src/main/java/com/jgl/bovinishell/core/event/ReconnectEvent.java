package com.jgl.bovinishell.core.event;

import com.jgl.bovinishell.config.SessionConfig;

/**
 * 重连事件。
 */
public class ReconnectEvent {
    private final SessionConfig config;

    public ReconnectEvent(SessionConfig config) {
        this.config = config;
    }

    public SessionConfig getConfig() {
        return config;
    }
}