package com.jgl.bovinishell.core.event;

import com.jgl.bovinishell.config.SessionConfig;
import com.jgl.bovinishell.connection.ConnectionStatus;

/**
 * 终端连接生命周期状态变更领域事件。
 */
public class ConnectionStateChangedEvent {
    private final String connectionId;
    private final SessionConfig config;
    private final ConnectionStatus oldStatus;
    private final ConnectionStatus newStatus;
    private final String message;

    public ConnectionStateChangedEvent(String connectionId, SessionConfig config,
                                      ConnectionStatus oldStatus, ConnectionStatus newStatus,
                                      String message) {
        this.connectionId = connectionId;
        this.config = config;
        this.oldStatus = oldStatus;
        this.newStatus = newStatus;
        this.message = message;
    }

    public String getConnectionId() {
        return connectionId;
    }

    public SessionConfig getConfig() {
        return config;
    }

    public ConnectionStatus getOldStatus() {
        return oldStatus;
    }

    public ConnectionStatus getNewStatus() {
        return newStatus;
    }

    public String getMessage() {
        return message;
    }

    @Override
    public String toString() {
        return "ConnectionStateChangedEvent{" +
                "id='" + connectionId + '\'' +
                ", " + oldStatus + " -> " + newStatus +
                ", msg='" + message + '\'' +
                '}';
    }
}
