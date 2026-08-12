package com.jgl.bovinishell.core.event;

import com.jgl.bovinishell.ssh.JediTerminalWidget;

/**
 * 活跃会话变更事件。
 * 当用户切换到不同的终端会话标签页时发布此事件。
 */
public class ActiveSessionChangedEvent {
    /**
     * 当前活跃会话的IP地址
     */
    private final String ip;
    
    /**
     * 当前活跃会话对应的终端控件
     */
    private final JediTerminalWidget terminalWidget;

    /**
     * 构造一个新的活跃会话变更事件。
     *
     * @param ip             当前活跃主机的IP地址
     * @param terminalWidget 关联的终端控件实例
     */
    public ActiveSessionChangedEvent(String ip, JediTerminalWidget terminalWidget) {
        this.ip = ip;
        this.terminalWidget = terminalWidget;
    }

    /**
     * 获取当前活跃会话的IP地址。
     *
     * @return 活跃主机的IP地址
     */
    public String getIp() {
        return ip;
    }

    /**
     * 获取当前活跃会话的终端控件。
     *
     * @return 终端控件实例
     */
    public JediTerminalWidget getTerminalWidget() {
        return terminalWidget;
    }
}
