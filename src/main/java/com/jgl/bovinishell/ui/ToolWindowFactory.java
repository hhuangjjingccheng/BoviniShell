package com.jgl.bovinishell.ui;

/**
 * 用于创建工具窗口的工厂。可以通过插件来实现。
 */
public interface ToolWindowFactory {
    /**
     * 创建工具窗口实例。
     *
     * @return 工具窗口实例
     */
    ToolWindow createToolWindow();

    /**
     * 获取工具窗口的唯一标识符。
     *
     * @return 工具窗口的 ID 字符串
     */
    String getId();

    /**
     * 确定该工具窗口应停靠到哪个锚点（例如左侧、右侧、底部）。
     *
     * @return 对应的工具窗口锚点枚举
     */
    ToolWindowAnchor getAnchor();
}
