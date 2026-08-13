package com.jgl.bovinishell.core.event;

public class CloseSessionTerminalsEvent {
    private final String sessionName;

    public CloseSessionTerminalsEvent(String sessionName) {
        this.sessionName = sessionName;
    }

    public String getSessionName() {
        return sessionName;
    }
}
