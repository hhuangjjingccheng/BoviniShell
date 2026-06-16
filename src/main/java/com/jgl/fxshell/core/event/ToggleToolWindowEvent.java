package com.jgl.fxshell.core.event;

public class ToggleToolWindowEvent {
    private final String toolWindowId;

    public ToggleToolWindowEvent(String toolWindowId) {
        this.toolWindowId = toolWindowId;
    }

    public String getToolWindowId() {
        return toolWindowId;
    }
}
