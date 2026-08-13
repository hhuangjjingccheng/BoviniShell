package com.jgl.bovinishell.core.event;

public class SftpViewEvent {
    private final boolean show;

    public SftpViewEvent(boolean show) {
        this.show = show;
    }

    public boolean isShow() {
        return show;
    }
}
