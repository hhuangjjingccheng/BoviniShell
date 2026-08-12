package com.jgl.bovinishell.core.event;

/**
 * 关闭会话终端事件。
 * 发布此事件可触发指定会话相关的终端关闭操作。
 */
public class CloseSessionTerminalsEvent {
    private final String sessionName;

    /**
     * 构造函数，初始化关闭会话终端事件。
     *
     * @param sessionName 需要关闭终端的会话名称
     */
    public CloseSessionTerminalsEvent(String sessionName) {
        this.sessionName = sessionName;
    }

    /**
     * 获取会话名称。
     *
     * @return 会话名称
     */
    public String getSessionName() {
        return sessionName;
    }
}
