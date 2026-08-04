package com.jgl.bovinishell.core.event;

/**
 * 事件：请求 AI 解释指定文本（通常来自终端的选中内容或右键菜单触发）。
 */
public class AiExplainEvent {
    private final String text;

    public AiExplainEvent(String text) {
        this.text = text;
    }

    public String getText() {
        return text;
    }
}
