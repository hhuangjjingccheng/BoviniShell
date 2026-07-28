package com.jgl.bovinishell.action;

import com.google.inject.Singleton;
import java.util.HashMap;
import java.util.Map;

/**
 * ActionManager 负责管理 Action 的注册和检索。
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
