package com.jgl.bovinishell.connection;

import com.jgl.bovinishell.config.SessionConfig;
import com.jgl.bovinishell.connection.impl.LocalConnectionProvider;
import com.jgl.bovinishell.connection.impl.SshConnectionProvider;
import com.jgl.bovinishell.core.EventBusManager;
import com.jgl.bovinishell.core.event.ConnectionStateChangedEvent;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicReference;

import static org.junit.jupiter.api.Assertions.*;

/**
 * 阶段二架构演进单元测试：
 * 验证连接引擎策略模式 (Strategy Pattern)、状态机 (FSM) 及统一连接生命周期。
 */
class ConnectionStrategyTest {

    private ConnectionManager connectionManager;
    private SshConnectionProvider sshProvider;
    private LocalConnectionProvider localProvider;

    @BeforeEach
    void setUp() {
        sshProvider = new SshConnectionProvider();
        localProvider = new LocalConnectionProvider();
        connectionManager = new ConnectionManager(Set.of(sshProvider, localProvider));
    }

    @AfterEach
    void tearDown() {
    }

    @Test
    void testStrategyRouting() {
        // 1. 测试远程 SSH 配置路由
        SessionConfig sshConfig = new SessionConfig();
        sshConfig.setName("Test SSH Server");
        sshConfig.setHost("192.168.1.100");
        sshConfig.setPort(22);
        sshConfig.setUsername("root");

        ConnectionProvider matchedSshProvider = connectionManager.getProvider(sshConfig);
        assertNotNull(matchedSshProvider, "Should find matching provider for SSH config");
        assertEquals(SshConnectionProvider.PROTOCOL_SSH, matchedSshProvider.getProtocol());
        assertTrue(matchedSshProvider.supports(sshConfig));

        // 2. 测试本地 Shell 配置路由（host 为空或 null）
        SessionConfig localConfig = new SessionConfig();
        localConfig.setName("Local Shell");
        localConfig.setHost("");

        ConnectionProvider matchedLocalProvider = connectionManager.getProvider(localConfig);
        assertNotNull(matchedLocalProvider, "Should find matching provider for local config");
        assertEquals(LocalConnectionProvider.PROTOCOL_LOCAL, matchedLocalProvider.getProtocol());
        assertTrue(matchedLocalProvider.supports(localConfig));

        // null host 也应路由至本地 Provider
        SessionConfig nullHostConfig = new SessionConfig();
        nullHostConfig.setName("Null Host Shell");
        nullHostConfig.setHost(null);
        assertEquals(LocalConnectionProvider.PROTOCOL_LOCAL, connectionManager.getProvider(nullHostConfig).getProtocol());
    }

    @Test
    void testOpenClosedPrincipleProviderRegistration() {
        // 验证开闭原则 (OCP)：支持在运行时无侵入注册新的协议提供者（例如 Serial / Telnet / K8s Exec 等）
        ConnectionProvider mockSerialProvider = new ConnectionProvider() {
            @Override
            public String getProtocol() {
                return "SERIAL";
            }

            @Override
            public boolean supports(SessionConfig config) {
                return config != null && "SERIAL".equalsIgnoreCase(config.getFolderName());
            }

            @Override
            public CompletableFuture<TerminalConnection> openConnection(SessionConfig config) {
                return CompletableFuture.failedFuture(new UnsupportedOperationException("Serial not implemented in mock"));
            }
        };

        connectionManager.registerProvider(mockSerialProvider);
        assertTrue(connectionManager.getProviders().contains(mockSerialProvider));

        SessionConfig serialConfig = new SessionConfig();
        serialConfig.setName("COM3");
        serialConfig.setFolderName("SERIAL");

        ConnectionProvider found = connectionManager.getProvider(serialConfig);
        assertEquals("SERIAL", found.getProtocol());
    }

    @Test
    void testTerminalStateMachineTransitions() {
        SessionConfig config = new SessionConfig();
        config.setName("FSM Test");
        TerminalStateMachine fsm = new TerminalStateMachine("conn-001", config);

        // 初始状态应为 DISCONNECTED
        assertEquals(ConnectionStatus.DISCONNECTED, fsm.getStatus());
        assertFalse(fsm.isConnected());

        List<String> transitionHistory = new ArrayList<>();
        ConnectionStateListener listener = (from, to, reason) -> {
            transitionHistory.add(from + "->" + to + " (" + reason + ")");
        };
        fsm.addListener(listener);

        // 正常状态流转：DISCONNECTED -> CONNECTING -> CONNECTED
        boolean t1 = fsm.transitionTo(ConnectionStatus.CONNECTING, "Starting connection");
        assertTrue(t1);
        assertEquals(ConnectionStatus.CONNECTING, fsm.getStatus());
        assertFalse(fsm.isConnected());

        // 跃迁到相同状态应返回 false 且不重复触发
        boolean tSame = fsm.transitionTo(ConnectionStatus.CONNECTING, "Repeated connecting");
        assertFalse(tSame);

        boolean t2 = fsm.transitionTo(ConnectionStatus.CONNECTED, "Connection established");
        assertTrue(t2);
        assertEquals(ConnectionStatus.CONNECTED, fsm.getStatus());
        assertTrue(fsm.isConnected());

        // 重连状态流转：CONNECTED -> RECONNECTING -> CONNECTED
        boolean t3 = fsm.transitionTo(ConnectionStatus.RECONNECTING, "Network blip");
        assertTrue(t3);
        assertEquals(ConnectionStatus.RECONNECTING, fsm.getStatus());

        boolean t4 = fsm.transitionTo(ConnectionStatus.CONNECTED, "Reconnected");
        assertTrue(t4);
        assertEquals(ConnectionStatus.CONNECTED, fsm.getStatus());

        // 断开连接流转：CONNECTED -> DISCONNECTED
        boolean t5 = fsm.transitionTo(ConnectionStatus.DISCONNECTED, "User logout");
        assertTrue(t5);
        assertEquals(ConnectionStatus.DISCONNECTED, fsm.getStatus());
        assertFalse(fsm.isConnected());

        // 验证监听器记录的所有合法跃迁
        assertEquals(5, transitionHistory.size());
        assertEquals("DISCONNECTED->CONNECTING (Starting connection)", transitionHistory.get(0));
        assertEquals("CONNECTING->CONNECTED (Connection established)", transitionHistory.get(1));
        assertEquals("CONNECTED->RECONNECTING (Network blip)", transitionHistory.get(2));
        assertEquals("RECONNECTING->CONNECTED (Reconnected)", transitionHistory.get(3));
        assertEquals("CONNECTED->DISCONNECTED (User logout)", transitionHistory.get(4));

        // 移除监听器测试
        fsm.removeListener(listener);
        fsm.transitionTo(ConnectionStatus.CONNECTING, "Another connect");
        assertEquals(5, transitionHistory.size(), "Listener should not receive events after removal");
    }

    @Test
    void testEventBusPropagationOnStateChange() throws Exception {
        SessionConfig config = new SessionConfig();
        config.setName("EventBus Test");
        TerminalStateMachine fsm = new TerminalStateMachine("conn-event-01", config);

        AtomicReference<ConnectionStateChangedEvent> receivedEvent = new AtomicReference<>();
        EventBusManager.subscribe(ConnectionStateChangedEvent.class, receivedEvent::set);

        fsm.transitionTo(ConnectionStatus.CONNECTING, "Testing EventBus");

        // 等待事件总线投递
        Thread.sleep(100);

        ConnectionStateChangedEvent event = receivedEvent.get();
        assertNotNull(event, "EventBus should receive ConnectionStateChangedEvent");
        assertEquals("conn-event-01", event.getConnectionId());
        assertEquals(ConnectionStatus.DISCONNECTED, event.getOldStatus());
        assertEquals(ConnectionStatus.CONNECTING, event.getNewStatus());
        assertEquals("Testing EventBus", event.getMessage());
    }

    @Test
    void testLocalProcessConnectionLifecycle() throws Exception {
        SessionConfig localConfig = new SessionConfig();
        localConfig.setName("Local Lifecycle Test");

        CompletableFuture<TerminalConnection> future = connectionManager.connect(localConfig);
        TerminalConnection connection = future.get(5, TimeUnit.SECONDS);

        assertNotNull(connection, "TerminalConnection should not be null");
        assertNotNull(connection.getId(), "Connection should have unique ID");
        assertEquals(ConnectionStatus.CONNECTED, connection.getStatus());
        assertTrue(connection.isConnected(), "Local connection should be active and connected");
        assertNotNull(connection.getTtyConnector(), "TtyConnector should be initialized");

        // 验证监听状态机断开回调
        AtomicBoolean disconnectedObserved = new AtomicBoolean(false);
        connection.addStateListener((from, to, reason) -> {
            if (to == ConnectionStatus.DISCONNECTED) {
                disconnectedObserved.set(true);
            }
        });

        // 释放连接
        connection.disconnect();
        assertEquals(ConnectionStatus.DISCONNECTED, connection.getStatus());
        assertFalse(connection.isConnected());
        assertTrue(disconnectedObserved.get(), "State listener should have observed disconnection");
    }
}
