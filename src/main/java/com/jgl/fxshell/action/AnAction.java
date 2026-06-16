package com.jgl.fxshell.action;

import javafx.event.ActionEvent;

/**
 * Base interface for all actions in the application.
 */
public interface AnAction {
    /**
     * Executes the action.
     */
    void actionPerformed(ActionEvent event);

    /**
     * Returns the name/label of the action.
     */
    String getName();

    /**
     * Determines if the action is currently enabled.
     */
    default boolean isEnabled() {
        return true;
    }
}
