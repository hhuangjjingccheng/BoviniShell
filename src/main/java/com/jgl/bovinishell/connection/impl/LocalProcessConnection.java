package com.jgl.bovinishell.connection.impl;

import com.jediterm.terminal.ProcessTtyConnector;
import com.jediterm.terminal.TtyConnector;
import com.jgl.bovinishell.config.SessionConfig;
import com.jgl.bovinishell.connection.ConnectionStateListener;
import com.jgl.bovinishell.connection.ConnectionStatus;
import com.jgl.bovinishell.connection.TerminalConnection;
import com.jgl.bovinishell.connection.TerminalStateMachine;

import java.nio.charset.StandardCharsets;
import java.util.UUID;

/**
 * 基于本地子进程 (ProcessBuilder) 的终端连接实现。
 */
public class LocalProcessConnection implements TerminalConnection {
    private final String id;
    private final SessionConfig config;
    private final Process process;
    private final ProcessTtyConnector ttyConnector;
    private final TerminalStateMachine stateMachine;

    public LocalProcessConnection(SessionConfig config, Process process) {
        this.id = UUID.randomUUID().toString();
        if (config != null) {
            this.config = config;
        } else {
            SessionConfig defaultConfig = new SessionConfig();
            defaultConfig.setName("Local Terminal");
            this.config = defaultConfig;
        }
        this.process = process;
        this.ttyConnector = new ProcessTtyConnector(process, StandardCharsets.UTF_8) {
            @Override
            public String getName() {
                return "Local Shell";
            }
        };
        this.stateMachine = new TerminalStateMachine(this.id, this.config);
        this.stateMachine.transitionTo(ConnectionStatus.CONNECTING, "Starting local process shell");
        this.stateMachine.transitionTo(ConnectionStatus.CONNECTED, "Local process shell started successfully");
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
        return process != null && process.isAlive() && stateMachine.isConnected();
    }

    @Override
    public void disconnect() {
        stateMachine.transitionTo(ConnectionStatus.DISCONNECTED, "Local shell terminated");
        if (process != null && process.isAlive()) {
            process.destroy();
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
        return process;
    }

    public Process getProcess() {
        return process;
    }

    public TerminalStateMachine getStateMachine() {
        return stateMachine;
    }
}
