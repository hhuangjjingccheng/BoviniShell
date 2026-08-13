package com.jgl.bovinishell.ui;

import javax.swing.*;

/**
 * 工具窗口接口，定义工具窗口的基本行为。
 */
public interface ToolWindow {
    /**
     * 获取工具窗口的 UI 组件。
     */
    JComponent getComponent();

    /**
     * 获取工具窗口的标题。
     */
    String getTitle();

    /**
     * 获取工具窗口的图标（可选）。
     */
    Icon getIcon();

    /**
     * 工具窗口是否可见。
     */
    boolean isVisible();

    /**
     * 设置工具窗口的可见性。
     */
    void setVisible(boolean visible);

    /**
     * 工具窗口初始化时调用。
     */
    void init();

    /**
     * 工具窗口关闭/销毁时调用。
     */
    void dispose();
}