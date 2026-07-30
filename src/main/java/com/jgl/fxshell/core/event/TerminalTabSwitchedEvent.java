package com.jgl.fxshell.core.event;

public class TerminalTabSwitchedEvent {
    private final String tabId;

    public TerminalTabSwitchedEvent(String tabId) {
        this.tabId = tabId;
    }

    public String getTabId() {
        return tabId;
    }
}
