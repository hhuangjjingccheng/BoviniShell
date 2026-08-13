package com.jgl.bovinishell.core.event;

import com.jgl.bovinishell.ssh.SshService;

public class SessionSwitchedEvent {
    private final SshService sshService;
    private final String ip;

    private static SessionSwitchedEvent lastEvent;

    public SessionSwitchedEvent(SshService sshService, String ip) {
        this.sshService = sshService;
        this.ip = ip;
        lastEvent = this;
    }

    public static SessionSwitchedEvent getLastEvent() {
        return lastEvent;
    }

    public SshService getSshService() {
        return sshService;
    }

    public String getIp() {
        return ip;
    }
}
