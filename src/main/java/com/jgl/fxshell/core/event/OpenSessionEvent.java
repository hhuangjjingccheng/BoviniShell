package com.jgl.fxshell.core.event;

import com.jgl.fxshell.config.SessionConfig;

public class OpenSessionEvent {
    private final SessionConfig sessionConfig;

    public OpenSessionEvent(SessionConfig sessionConfig) {
        this.sessionConfig = sessionConfig;
    }

    public SessionConfig getSessionConfig() {
        return sessionConfig;
    }
}
