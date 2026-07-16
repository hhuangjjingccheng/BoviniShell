package com.jgl.fxshell.core.event;

import com.jgl.fxshell.ssh.SftpBrowserWidget;

public class SftpPathChangeEvent {
    private final String path;
    private final SftpBrowserWidget widget;

    public SftpPathChangeEvent(String path, SftpBrowserWidget widget) {
        this.path = path;
        this.widget = widget;
    }

    public String getPath() {
        return path;
    }

    public SftpBrowserWidget getWidget() {
        return widget;
    }
}
