package com.jgl.bovinishell.core.event;

public class ToggleToolWindowEvent {
    /**
     * 要切换的工具窗口ID
     */
    private final String toolWindowId;

    /**
     * 构造一个新的切换工具窗口事件。
     *
     * @param toolWindowId 工具窗口的唯一标识符
     */
    public ToggleToolWindowEvent(String toolWindowId) {
        this.toolWindowId = toolWindowId;
    }

    /**
     * 获取工具窗口的标识符。
     *
     * @return 工具窗口ID
     */
    public String getToolWindowId() {
        return toolWindowId;
    }
}
