package com.jgl.fxshell.core.event;

import com.jgl.fxshell.config.SessionConfig;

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