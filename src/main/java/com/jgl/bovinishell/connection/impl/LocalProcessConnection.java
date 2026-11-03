package com.jgl.bovinishell.connection.impl;

import com.jediterm.terminal.TtyConnector;
import com.pty4j.PtyProcess;
import com.jgl.bovinishell.config.SessionConfig;
import com.jgl.bovinishell.connection.ConnectionStateListener;
import com.jgl.bovinishell.connection.ConnectionStatus;
import com.jgl.bovinishell.connection.TerminalConnection;
import com.jgl.bovinishell.connection.TerminalStateMachine;
import com.jgl.bovinishell.core.AppExecutors;

import java.util.UUID;
import java.util.concurrent.ScheduledFuture;
import java.util.concurrent.TimeUnit;

/**
 * 基于 JetBrains Pty4J 原生 PTY 伪终端的本地终端连接实现。
 */
public class LocalProcessConnection implements TerminalConnection {
    private final String id;
    private final SessionConfig config;
    private final PtyProcess ptyProcess;
    private final PtyProcessTtyConnector ttyConnector;
    private final TerminalStateMachine stateMachine;
    private volatile ScheduledFuture<?> livenessWatchTask;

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

        // 1. 绑定 PTY 流 EOF/关闭回调（UnixPtyProcess$Reaper 收割子进程后调用 myPty.breakRead()，触发毫秒级状态同步）
        this.ttyConnector.setOnDisconnectCallback(() -> {
            cancelLivenessWatch();
            this.stateMachine.transitionTo(ConnectionStatus.DISCONNECTED, "Local PTY stream closed");
        });

        // 2. 使用共享单线程定时调度器进行无侵入存活巡检（严禁对 PtyProcess 调用 ProcessHandle.onExit()，避免与 UnixPtyProcess$Reaper 争抢 waitpid）
        if (this.ptyProcess == null || !this.ptyProcess.isAlive()) {
            this.stateMachine.transitionTo(ConnectionStatus.DISCONNECTED, "Local PTY shell exited immediately");
        } else {
            this.livenessWatchTask = AppExecutors.scheduler().scheduleWithFixedDelay(() -> {
                if (!this.ptyProcess.isAlive() || !this.stateMachine.isConnected()) {
                    cancelLivenessWatch();
                    this.stateMachine.transitionTo(ConnectionStatus.DISCONNECTED, "Local PTY shell process exited");
                }
            }, 250, 250, TimeUnit.MILLISECONDS);
        }
    }

    private void cancelLivenessWatch() {
        ScheduledFuture<?> task = this.livenessWatchTask;
        if (task != null) {
            this.livenessWatchTask = null;
            task.cancel(false);
        }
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
        reconcileProcessState();
        return stateMachine.getStatus();
    }

    @Override
    public TtyConnector getTtyConnector() {
        return ttyConnector;
    }

    @Override
    public boolean isConnected() {
        return reconcileProcessState() && stateMachine.isConnected();
    }

    private boolean reconcileProcessState() {
        boolean alive = ptyProcess != null && ptyProcess.isAlive() && (ttyConnector == null || ttyConnector.isConnected());
        if (!alive && stateMachine.isConnected()) {
            if (ttyConnector != null) {
                ttyConnector.markDisconnected();
            }
            stateMachine.transitionTo(ConnectionStatus.DISCONNECTED, "Local PTY shell process terminated");
        }
        return alive;
    }

    @Override
    public void disconnect() {
        cancelLivenessWatch();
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
