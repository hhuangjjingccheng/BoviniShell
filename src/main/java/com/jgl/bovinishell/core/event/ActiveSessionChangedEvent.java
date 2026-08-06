package com.jgl.bovinishell.core.event;

import com.jgl.bovinishell.ssh.JediTerminalWidget;

public class ActiveSessionChangedEvent {
    private final String ip;
    private final JediTerminalWidget terminalWidget;

    public ActiveSessionChangedEvent(String ip, JediTerminalWidget terminalWidget) {
        this.ip = ip;
        this.terminalWidget = terminalWidget;
    }

    public String getIp() {
        return ip;
    }

    public JediTerminalWidget getTerminalWidget() {
        return terminalWidget;
    }
}
