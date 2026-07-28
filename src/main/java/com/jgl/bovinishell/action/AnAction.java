package com.jgl.bovinishell.action;

import javafx.event.ActionEvent;

/**
 * 应用程序中所有 Action 的基础接口。
 */
public interface AnAction {
    /**
     * 执行该 Action。
     */
    void actionPerformed(ActionEvent event);

    /**
     * 返回该 Action 的名称/标签。
     */
    String getName();

    /**
     * 判断该 Action 当前是否处于启用状态。
     */
    default boolean isEnabled() {
        return true;
    }
}
