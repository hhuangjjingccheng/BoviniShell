package com.jgl.bovinishell.core.event;

public class TerminalTabSwitchedEvent {
    private final String tabId;

    public TerminalTabSwitchedEvent(String tabId) {
        this.tabId = tabId;
    }

    public String getTabId() {
        return tabId;
    }
}
