package com.jgl.bovinishell.core.event;

import com.jgl.bovinishell.config.SessionConfig;

public class OpenSessionEvent {
    private final SessionConfig sessionConfig;

    public OpenSessionEvent(SessionConfig sessionConfig) {
        this.sessionConfig = sessionConfig;
    }

    public SessionConfig getSessionConfig() {
        return sessionConfig;
    }
}
