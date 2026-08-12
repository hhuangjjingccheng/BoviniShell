package com.jgl.bovinishell.action;

import javafx.event.ActionEvent;

/**
 * 应用程序中所有 Action 的基础接口。
 */
public interface AnAction {
    /**
     * 执行该 Action。
     *
     * @param event 触发的动作事件
     */
    void actionPerformed(ActionEvent event);

    /**
     * 返回该 Action 的名称/标签。
     *
     * @return Action 的名称或标签字符串
     */
    String getName();

    /**
     * 判断该 Action 当前是否处于启用状态。
     *
     * @return 如果启用则返回 true，否则返回 false
     */
    default boolean isEnabled() {
        return true;
    }
}
