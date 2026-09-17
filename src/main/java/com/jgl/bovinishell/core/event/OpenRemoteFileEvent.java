package com.jgl.bovinishell.core.event;

import com.jgl.bovinishell.config.SessionConfig;
import com.jgl.bovinishell.ssh.SshService;

/**
 * SFTP 打开远程文件事件。
 * <p>
 * 当用户在 SFTP 资源管理器中双击配置文件或选择编辑文件时触发，
 * 由 TerminalSessionManager 监听并在当前 SSH 终端右侧创建同级文件编辑标签页。
 */
public class OpenRemoteFileEvent {
    private final SshService sshService;
    private final SessionConfig sessionConfig;
    private final String remotePath;
    private final String fileName;
    private final long fileSize;

    public OpenRemoteFileEvent(SshService sshService, SessionConfig sessionConfig, String remotePath, String fileName, long fileSize) {
        this.sshService = sshService;
        this.sessionConfig = sessionConfig;
        this.remotePath = remotePath;
        this.fileName = fileName;
        this.fileSize = fileSize;
    }

    public SshService getSshService() {
        return sshService;
    }

    public SessionConfig getSessionConfig() {
        return sessionConfig;
    }

    public String getRemotePath() {
        return remotePath;
    }

    public String getFileName() {
        return fileName;
    }

    public long getFileSize() {
        return fileSize;
    }
}
