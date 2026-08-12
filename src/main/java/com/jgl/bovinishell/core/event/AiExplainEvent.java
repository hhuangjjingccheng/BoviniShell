package com.jgl.bovinishell.core.event;

/**
 * 事件：请求 AI 解释指定文本（通常来自终端的选中内容或右键菜单触发）。
 */
public class AiExplainEvent {
    private final String text;

    /**
     * 构造一个新的 AiExplainEvent。
     *
     * @param text 需要解释的文本
     */
    public AiExplainEvent(String text) {
        this.text = text;
    }

    /**
     * 获取需要解释的文本。
     *
     * @return 文本内容
     */
    public String getText() {
        return text;
    }
}
