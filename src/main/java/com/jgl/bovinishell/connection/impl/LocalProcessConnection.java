package com.jgl.bovinishell.connection.impl;

import com.jediterm.terminal.TtyConnector;
import com.pty4j.PtyProcess;
import com.jgl.bovinishell.config.SessionConfig;
import com.jgl.bovinishell.connection.ConnectionStateListener;
import com.jgl.bovinishell.connection.ConnectionStatus;
import com.jgl.bovinishell.connection.TerminalConnection;
import com.jgl.bovinishell.connection.TerminalStateMachine;

import java.util.UUID;

/**
 * 基于 JetBrains Pty4J 原生 PTY 伪终端的本地终端连接实现。
 */
public class LocalProcessConnection implements TerminalConnection {
    private final String id;
    private final SessionConfig config;
    private final PtyProcess ptyProcess;
    private final PtyProcessTtyConnector ttyConnector;
    private final TerminalStateMachine stateMachine;

    public LocalProcessConnection(SessionConfig config, PtyProcess ptyProcess) {
        this.id = UUID.randomUUID().toString();
        if (config != null) {
            this.config = config;
        } else {
            SessionConfig defaultConfig = new SessionConfig();
            defaultConfig.setName("Local Terminal");
            defaultConfig.setProtocol(LocalConnectionProvider.PROTOCOL_LOCAL);
            this.config = defaultConfig;
        }
        this.ptyProcess = ptyProcess;
        this.ttyConnector = new PtyProcessTtyConnector(this.config.getName(), ptyProcess);
        this.stateMachine = new TerminalStateMachine(this.id, this.config);
        this.stateMachine.transitionTo(ConnectionStatus.CONNECTING, "Starting local PTY shell process");
        this.stateMachine.transitionTo(ConnectionStatus.CONNECTED, "Local PTY shell process started successfully");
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
        return stateMachine.getStatus();
    }

    @Override
    public TtyConnector getTtyConnector() {
        return ttyConnector;
    }

    @Override
    public boolean isConnected() {
        return ptyProcess != null && ptyProcess.isAlive() && stateMachine.isConnected();
    }

    @Override
    public void disconnect() {
        stateMachine.transitionTo(ConnectionStatus.DISCONNECTED, "Local shell terminated");
        if (ttyConnector != null) {
            ttyConnector.close();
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
        return ptyProcess;
    }

    public PtyProcess getPtyProcess() {
        return ptyProcess;
    }

    public Process getProcess() {
        return ptyProcess;
    }

    public TerminalStateMachine getStateMachine() {
        return stateMachine;
    }
}
