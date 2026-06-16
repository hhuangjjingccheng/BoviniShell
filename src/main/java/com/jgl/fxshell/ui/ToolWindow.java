package com.jgl.fxshell.ui;

import javafx.scene.Node;

/**
 * Represents a tool window (e.g. Explorer, System Info, Notifications).
 */
public interface ToolWindow {
    /**
     * Gets the visual component of the tool window.
     */
    Node getComponent();
    
    /**
     * Called when the tool window is being shown.
     */
    default void onShow() {}
    
    /**
     * Called when the tool window is being hidden.
     */
    default void onHide() {}
}
