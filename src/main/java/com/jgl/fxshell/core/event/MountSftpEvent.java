package com.jgl.fxshell.core.event;

import com.jgl.fxshell.ssh.SftpBrowserWidget;

public class MountSftpEvent {
    private final SftpBrowserWidget sftpBrowserWidget;

    public MountSftpEvent(SftpBrowserWidget sftpBrowserWidget) {
        this.sftpBrowserWidget = sftpBrowserWidget;
    }

    public SftpBrowserWidget getSftpBrowserWidget() {
        return sftpBrowserWidget;
    }
}
