package com.jgl.bovinishell.ui;

import javafx.scene.Node;

/**
 * 代表一个工具窗口（例如资源管理器、系统信息、通知）。
 */
public interface ToolWindow {
    /**
     * 获取工具窗口的可视组件。
     */
    Node getComponent();
    
    /**
     * 显示工具窗口时调用。
     */
    default void onShow() {}
    
    /**
     * 当工具窗口隐藏时调用。
     */
    default void onHide() {}
}
