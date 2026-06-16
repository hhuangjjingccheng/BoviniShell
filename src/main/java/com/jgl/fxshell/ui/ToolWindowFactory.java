package com.jgl.fxshell.ui;

/**
 * Factory for creating tool windows. Can be implemented by plugins.
 */
public interface ToolWindowFactory {
    /**
     * Creates the tool window instance.
     */
    ToolWindow createToolWindow();

    /**
     * The ID of the tool window.
     */
    String getId();

    /**
     * Determines which anchor point this tool window should dock to (e.g. LEFT, RIGHT, BOTTOM).
     */
    ToolWindowAnchor getAnchor();
}
