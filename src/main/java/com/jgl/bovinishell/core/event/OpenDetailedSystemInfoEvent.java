package com.jgl.bovinishell.core.event;

import com.jgl.bovinishell.ssh.SshService;

public class OpenDetailedSystemInfoEvent {
    private final String ip;
    private final SshService sshService;

    public OpenDetailedSystemInfoEvent(String ip, SshService sshService) {
        this.ip = ip;
        this.sshService = sshService;
    }

    public String getIp() {
        return ip;
    }

    public SshService getSshService() {
        return sshService;
    }
}
