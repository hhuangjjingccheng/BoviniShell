package com.jgl.fxshell.action;

import com.google.inject.Singleton;
import java.util.HashMap;
import java.util.Map;

/**
 * ActionManager manages the registration and retrieval of actions.
 */
@Singleton
public class ActionManager {
    private final Map<String, AnAction> actionMap = new HashMap<>();

    public void registerAction(String actionId, AnAction action) {
        actionMap.put(actionId, action);
    }

    public AnAction getAction(String actionId) {
        return actionMap.get(actionId);
    }

    public void unregisterAction(String actionId) {
        actionMap.remove(actionId);
    }
}
