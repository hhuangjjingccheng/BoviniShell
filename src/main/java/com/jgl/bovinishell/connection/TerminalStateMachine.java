package com.jgl.bovinishell.connection;

import com.jgl.bovinishell.config.SessionConfig;
import com.jgl.bovinishell.core.EventBusManager;
import com.jgl.bovinishell.core.event.ConnectionStateChangedEvent;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.util.List;
import java.util.Objects;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.locks.ReentrantLock;

/**
 * 终端连接生命周期状态机 (Terminal State Machine)。
 * <p>
 * 严密管控连接五态流转，保障线程安全，并在状态跃迁时向本地监听器及全局 EventBus 广播状态变更。
 */
public class TerminalStateMachine {
    private static final Logger log = LoggerFactory.getLogger(TerminalStateMachine.class);

    private final String connectionId;
    private final SessionConfig config;
    private final List<ConnectionStateListener> listeners = new CopyOnWriteArrayList<>();
    private final ReentrantLock stateLock = new ReentrantLock();

    private volatile ConnectionStatus currentStatus = ConnectionStatus.DISCONNECTED;

    public TerminalStateMachine(String connectionId, SessionConfig config) {
        this.connectionId = connectionId;
        this.config = config;
    }

    public ConnectionStatus getStatus() {
        return currentStatus;
    }

    public boolean isConnected() {
        return currentStatus == ConnectionStatus.CONNECTED;
    }

    /**
     * 执行受控的状态机跃迁。
     *
     * @param targetStatus 目标状态
     * @param message      状态变更备注信息
     * @return 如果状态发生实质性变化则返回 true，若目标状态与当前一致则返回 false
     */
    public boolean transitionTo(ConnectionStatus targetStatus, String message) {
        Objects.requireNonNull(targetStatus, "targetStatus cannot be null");
        ConnectionStatus oldStatus;

        stateLock.lock();
        try {
            if (this.currentStatus == targetStatus) {
                return false;
            }
            // 校验状态跃迁合法性
            if (!isValidTransition(this.currentStatus, targetStatus)) {
                log.warn("[{}] Illegal connection state transition attempted: {} -> {}",
                        connectionId, this.currentStatus, targetStatus);
            }
            oldStatus = this.currentStatus;
            this.currentStatus = targetStatus;
        } finally {
            stateLock.unlock();
        }

        log.debug("[{}] State transitioned: {} -> {} ({})", connectionId, oldStatus, targetStatus, message);

        // 1. 触发专有本地监听器回调
        for (ConnectionStateListener listener : listeners) {
            try {
                listener.onStateChanged(oldStatus, targetStatus, message);
            } catch (Exception e) {
                log.warn("[{}] Error in ConnectionStateListener callback", connectionId, e);
            }
        }

        // 2. 向全局事件总线派发领域事件
        EventBusManager.post(new ConnectionStateChangedEvent(connectionId, config, oldStatus, targetStatus, message));
        return true;
    }

    public void addListener(ConnectionStateListener listener) {
        if (listener != null) {
            listeners.add(listener);
        }
    }

    public void removeListener(ConnectionStateListener listener) {
        if (listener != null) {
            listeners.remove(listener);
        }
    }

    /**
     * 校验从当前状态跃迁到目标状态是否符合生命周期规范
     */
    private boolean isValidTransition(ConnectionStatus from, ConnectionStatus to) {
        return switch (from) {
            case DISCONNECTED -> to == ConnectionStatus.CONNECTING || to == ConnectionStatus.CONNECTED;
            case CONNECTING -> to == ConnectionStatus.CONNECTED || to == ConnectionStatus.FAILED || to == ConnectionStatus.DISCONNECTED;
            case CONNECTED -> to == ConnectionStatus.RECONNECTING || to == ConnectionStatus.DISCONNECTED || to == ConnectionStatus.FAILED;
            case RECONNECTING -> to == ConnectionStatus.CONNECTED || to == ConnectionStatus.FAILED || to == ConnectionStatus.DISCONNECTED;
            case FAILED -> to == ConnectionStatus.CONNECTING || to == ConnectionStatus.DISCONNECTED;
        };
    }
}
