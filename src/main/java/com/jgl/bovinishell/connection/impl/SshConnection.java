package com.jgl.bovinishell.connection.impl;

import com.jediterm.terminal.TtyConnector;
import com.jgl.bovinishell.config.SessionConfig;
import com.jgl.bovinishell.connection.ConnectionStateListener;
import com.jgl.bovinishell.connection.ConnectionStatus;
import com.jgl.bovinishell.connection.TerminalConnection;
import com.jgl.bovinishell.connection.TerminalStateMachine;
import com.jgl.bovinishell.ssh.SshService;
import com.jgl.bovinishell.ssh.SshTtyConnector;

import java.util.UUID;

/**
 * 基于 Apache MINA SSHD 的 SSH 终端连接实现。
 */
public class SshConnection implements TerminalConnection {
    private final String id;
    private final SessionConfig config;
    private final SshService sshService;
    private final SshTtyConnector ttyConnector;
    private final TerminalStateMachine stateMachine;

    public SshConnection(SessionConfig config, SshService sshService, SshTtyConnector ttyConnector) {
        this.id = UUID.randomUUID().toString();
        this.config = config;
        this.sshService = sshService;
        this.ttyConnector = ttyConnector;
        this.stateMachine = new TerminalStateMachine(this.id, config);
        // 连接创建时即为 CONNECTED 状态
        this.stateMachine.transitionTo(ConnectionStatus.CONNECTED, "SSH connection authenticated and established");
    }

    @Override
    public String getId() {
        return id;
    }

    @Override
    public SessionConfig getConfig() {
        return config;
    }

    @Override
    public ConnectionStatus getStatus() {
        reconcileRemoteState();
        return stateMachine.getStatus();
    }

    @Override
    public TtyConnector getTtyConnector() {
        return ttyConnector;
    }

    @Override
    public boolean isConnected() {
        return reconcileRemoteState() && stateMachine.isConnected();
    }

    @Override
    public void disconnect() {
        stateMachine.transitionTo(ConnectionStatus.DISCONNECTED, "Manual disconnect requested");
        if (sshService != null) {
            sshService.disconnect();
        }
    }

    @Override
    public void addStateListener(ConnectionStateListener listener) {
        stateMachine.addListener(listener);
    }

    @Override
    public void removeStateListener(ConnectionStateListener listener) {
        stateMachine.removeListener(listener);
    }

    @Override
    public Object getNativeHandle() {
        return sshService;
    }

    public SshService getSshService() {
        return sshService;
    }

    public TerminalStateMachine getStateMachine() {
        return stateMachine;
    }

    public boolean probe() {
        boolean alive = sshService != null && sshService.probeConnection();
        if (!alive && stateMachine.isConnected()) {
            stateMachine.transitionTo(ConnectionStatus.DISCONNECTED, "SSH liveness probe failed");
            if (sshService != null) {
                sshService.markUnreachable();
            }
        }
        return alive;
    }

    private boolean reconcileRemoteState() {
        boolean remoteConnected = sshService != null && sshService.isConnected();
        if (!remoteConnected && stateMachine.isConnected()) {
            stateMachine.transitionTo(ConnectionStatus.DISCONNECTED, "Remote SSH session closed");
        }
        return remoteConnected;
    }
}
