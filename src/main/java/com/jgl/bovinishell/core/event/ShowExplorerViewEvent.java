package com.jgl.bovinishell.core.event;

public class ShowExplorerViewEvent {
    public enum ViewType {
        SESSIONS,
        SFTP
    }

    private final ViewType viewType;

    public ShowExplorerViewEvent(ViewType viewType) {
        this.viewType = viewType;
    }

    public ViewType getViewType() {
        return viewType;
    }
}
