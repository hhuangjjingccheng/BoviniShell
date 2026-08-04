package com.jgl.bovinishell.core.event;

import com.jgl.bovinishell.ssh.SftpBrowserWidget;

public class MountSftpEvent {
    private static volatile SftpBrowserWidget latestWidget;
    private final SftpBrowserWidget sftpBrowserWidget;

    public MountSftpEvent(SftpBrowserWidget sftpBrowserWidget) {
        this.sftpBrowserWidget = sftpBrowserWidget;
        latestWidget = sftpBrowserWidget;
    }

    public SftpBrowserWidget getSftpBrowserWidget() {
        return sftpBrowserWidget;
    }

    public static SftpBrowserWidget getLatestWidget() {
        return latestWidget;
    }
}
