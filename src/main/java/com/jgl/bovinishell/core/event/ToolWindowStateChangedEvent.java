package com.jgl.bovinishell.core.event;

/**
 * 工具窗口状态改变事件，用于在工具窗口显示或隐藏时进行通知
 */
public class ToolWindowStateChangedEvent {
    private final String toolWindowId;
    private final boolean visible;

    /**
     * 构造工具窗口状态改变事件
     *
     * @param toolWindowId 工具窗口的唯一标识符
     * @param visible      工具窗口的可见状态，true 表示可见，false 表示隐藏
     */
    public ToolWindowStateChangedEvent(String toolWindowId, boolean visible) {
        this.toolWindowId = toolWindowId;
        this.visible = visible;
    }

    /**
     * 获取工具窗口标识符
     *
     * @return 工具窗口的唯一标识符
     */
    public String getToolWindowId() {
        return toolWindowId;
    }

    /**
     * 获取工具窗口是否可见
     *
     * @return 可见状态，true 表示可见，false 表示隐藏
     */
    public boolean isVisible() {
        return visible;
    }
}
