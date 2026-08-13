package com.jgl.bovinishell.ui;

/**
 * 用于创建工具窗口的工厂。可以通过插件来实现。
 */
public interface ToolWindowFactory {
    /**
     * 创建工具窗口实例。
     */
    ToolWindow createToolWindow();

    /**
     * 工具窗口的 ID。
     */
    String getId();

    /**
     * 确定该工具窗口应停靠到哪个锚点（例如左、右、底部）。
     */
    ToolWindowAnchor getAnchor();
}
