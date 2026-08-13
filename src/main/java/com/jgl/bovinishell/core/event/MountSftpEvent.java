package com.jgl.bovinishell.core.event;

import com.jgl.bovinishell.ssh.SshService;

/**
 * 挂载 SFTP 资源事件。
 */
public class MountSftpEvent {
    private final SshService sshService;

    public MountSftpEvent(SshService sshService) {
        this.sshService = sshService;
    }

    public SshService getSshService() {
        return sshService;
    }
}