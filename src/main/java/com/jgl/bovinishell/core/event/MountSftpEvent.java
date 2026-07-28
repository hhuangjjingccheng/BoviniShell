package com.jgl.bovinishell.core.event;

import com.jgl.bovinishell.ssh.SftpBrowserWidget;

public class MountSftpEvent {
    private final SftpBrowserWidget sftpBrowserWidget;

    public MountSftpEvent(SftpBrowserWidget sftpBrowserWidget) {
        this.sftpBrowserWidget = sftpBrowserWidget;
    }

    public SftpBrowserWidget getSftpBrowserWidget() {
        return sftpBrowserWidget;
    }
}
