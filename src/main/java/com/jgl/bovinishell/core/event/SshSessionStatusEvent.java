package com.jgl.bovinishell.core.event;

import com.jgl.bovinishell.config.SessionConfig;
import com.jgl.bovinishell.ssh.SshService;

public class SshSessionStatusEvent {
    public enum Status {
        CONNECTED, DISCONNECTED
    }

    private final SessionConfig config;
    private final Status status;
    private final SshService sshService;

    public SshSessionStatusEvent(SessionConfig config, Status status, SshService sshService) {
        this.config = config;
        this.status = status;
        this.sshService = sshService;
    }

    public SessionConfig getConfig() {
        return config;
    }

    public Status getStatus() {
        return status;
    }

    public SshService getSshService() {
        return sshService;
    }
}
