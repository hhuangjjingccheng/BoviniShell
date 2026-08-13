package com.jgl.bovinishell.core.event;

public class ToolWindowStateChangedEvent {
    private final String toolWindowId;
    private final boolean visible;

    public ToolWindowStateChangedEvent(String toolWindowId, boolean visible) {
        this.toolWindowId = toolWindowId;
        this.visible = visible;
    }

    public String getToolWindowId() {
        return toolWindowId;
    }

    public boolean isVisible() {
        return visible;
    }
}
