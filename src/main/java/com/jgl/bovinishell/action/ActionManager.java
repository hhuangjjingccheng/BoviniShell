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

    /**
     * 注册一个新的 Action。
     *
     * @param actionId Action 的唯一标识符
     * @param action 要注册的 Action 实例
     */
    public void registerAction(String actionId, AnAction action) {
        actionMap.put(actionId, action);
    }

    /**
     * 获取指定 ID 的 Action。
     *
     * @param actionId Action 的唯一标识符
     * @return 对应的 Action 实例，若未找到则返回 null
     */
    public AnAction getAction(String actionId) {
        return actionMap.get(actionId);
    }

    /**
     * 注销指定 ID 的 Action。
     *
     * @param actionId Action 的唯一标识符
     */
    public void unregisterAction(String actionId) {
        actionMap.remove(actionId);
    }
}
