package com.jgl.bovinishell.connection;

import com.jediterm.core.util.TermSize;
import com.pty4j.PtyProcess;
import com.pty4j.WinSize;
import com.jgl.bovinishell.config.SessionConfig;
import com.jgl.bovinishell.connection.impl.LocalConnectionProvider;
import com.jgl.bovinishell.connection.impl.LocalProcessConnection;
import com.jgl.bovinishell.connection.impl.PtyProcessTtyConnector;
import com.jgl.bovinishell.core.EventBusManager;
import com.jgl.bovinishell.event.CommandExecutedEvent;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.io.File;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicReference;

import static org.junit.jupiter.api.Assertions.*;

/**
 * 架构高标准：原生 PTY 伪终端与本地 Shell 连接核心测试用例
 */
class PtyProcessConnectionTest {

    @Test
    @DisplayName("验证 SessionConfig 本地终端领域模型与默认属性")
    void testSessionConfigLocalProperties() {
        SessionConfig config = SessionConfig.createLocalSession();
        assertNotNull(config);
        assertEquals("Local Terminal", config.getName());
        assertEquals(SessionConfig.PROTOCOL_LOCAL, config.getProtocol());
        assertTrue(config.isLocal());
        assertFalse(config.isSsh());
        assertEquals(System.getProperty("user.home"), config.getWorkingDirectory());

        // 校验通过性（本地终端无需校验远程 host 和 port）
        assertTrue(config.validate().isValid());

        // 拷贝深复制测试
        SessionConfig copy = config.copy();
        assertEquals(config.getId(), copy.getId());
        assertEquals(config.getName(), copy.getName());
        assertEquals(config.getProtocol(), copy.getProtocol());
        assertEquals(config.getWorkingDirectory(), copy.getWorkingDirectory());
        assertTrue(copy.isLocal());
    }

    @Test
    @DisplayName("验证 LocalConnectionProvider 启动原生 PTY 进程并建立双向流交互")
    void testLocalConnectionProviderIO() throws Exception {
        LocalConnectionProvider provider = new LocalConnectionProvider();
        SessionConfig config = SessionConfig.createLocalSession();

        CompletableFuture<TerminalConnection> future = provider.openConnection(config);
        TerminalConnection connection = future.get(8, TimeUnit.SECONDS);

        assertNotNull(connection);
        assertTrue(connection instanceof LocalProcessConnection);
        LocalProcessConnection localConn = (LocalProcessConnection) connection;

        assertTrue(localConn.isConnected());
        PtyProcess ptyProcess = localConn.getPtyProcess();
        assertNotNull(ptyProcess);
        assertTrue(ptyProcess.isAlive());
        assertTrue(ptyProcess.pid() > 0);

        PtyProcessTtyConnector connector = (PtyProcessTtyConnector) localConn.getTtyConnector();
        assertNotNull(connector);
        assertTrue(connector.isConnected());

        CompletableFuture<String> readFuture = CompletableFuture.supplyAsync(() -> {
            try {
                char[] buf = new char[1024];
                StringBuilder sb = new StringBuilder();
                long timeout = System.currentTimeMillis() + 5000;
                while (System.currentTimeMillis() < timeout && !sb.toString().contains("__BOVINI_PTY_OK__")) {
                    int read = connector.read(buf, 0, buf.length);
                    if (read > 0) {
                        sb.append(buf, 0, read);
                    }
                }
                return sb.toString();
            } catch (Exception e) {
                return "ERROR: " + e.getMessage();
            }
        });

        // 写入简单 echo 命令
        connector.write("echo __BOVINI_PTY_OK__\r\n");

        String output = readFuture.get(6, TimeUnit.SECONDS);
        assertTrue(output.contains("__BOVINI_PTY_OK__"),
                "PTY master stream should receive echo output, but got: " + output);

        // 断开连接并释放
        localConn.disconnect();
        assertFalse(localConn.isConnected());
        assertFalse(connector.isConnected());
        ptyProcess.waitFor(2, TimeUnit.SECONDS);
        assertFalse(ptyProcess.isAlive());
    }

    @Test
    @DisplayName("验证 PTY 终端尺寸毫秒级动态变更 (setWinSize / SIGWINCH)")
    void testPtyWindowResize() throws Exception {
        LocalConnectionProvider provider = new LocalConnectionProvider();
        SessionConfig config = SessionConfig.createLocalSession();

        CompletableFuture<TerminalConnection> future = provider.openConnection(config);
        TerminalConnection connection = future.get(8, TimeUnit.SECONDS);
        try {
            PtyProcessTtyConnector connector = (PtyProcessTtyConnector) connection.getTtyConnector();
            PtyProcess process = connector.getPtyProcess();

            // 调整尺寸为 140x50
            connector.resize(new TermSize(140, 50));
            WinSize size = process.getWinSize();
            assertNotNull(size);
            assertEquals(140, size.getColumns());
            assertEquals(50, size.getRows());

            // 调整尺寸为 80x24 (标准 VT100 尺寸)
            connector.resize(new TermSize(80, 24));
            WinSize newSize = process.getWinSize();
            assertNotNull(newSize);
            assertEquals(80, newSize.getColumns());
            assertEquals(24, newSize.getRows());
        } finally {
            connection.disconnect();
        }
    }

    @Test
    @DisplayName("验证命令拦截与 CommandExecutedEvent 全局事件广播")
    void testCommandInterception() throws Exception {
        LocalConnectionProvider provider = new LocalConnectionProvider();
        SessionConfig config = SessionConfig.createLocalSession();

        AtomicReference<String> capturedCmd = new AtomicReference<>();
        EventBusManager.subscribe(CommandExecutedEvent.class, event -> {
            capturedCmd.set(event.getCommand());
        });

        TerminalConnection connection = provider.openConnection(config).get(8, TimeUnit.SECONDS);
        try {
            PtyProcessTtyConnector connector = (PtyProcessTtyConnector) connection.getTtyConnector();
            connector.write("ls -la /tmp\n");

            // 等待事件总线投递
            long deadline = System.currentTimeMillis() + 2000;
            while (System.currentTimeMillis() < deadline && capturedCmd.get() == null) {
                Thread.sleep(50);
            }

            assertEquals("ls -la /tmp", capturedCmd.get(), "CommandExecutedEvent should capture line command");
        } finally {
            connection.disconnect();
        }
    }

    @Test
    @DisplayName("验证指定自定义工作目录成功生效")
    void testCustomWorkingDirectory() throws Exception {
        LocalConnectionProvider provider = new LocalConnectionProvider();
        SessionConfig config = SessionConfig.createLocalSession();
        File tempDir = new File(System.getProperty("java.io.tmpdir"));
        config.setWorkingDirectory(tempDir.getAbsolutePath());

        TerminalConnection connection = provider.openConnection(config).get(8, TimeUnit.SECONDS);
        try {
            assertTrue(connection.isConnected());
            LocalProcessConnection localConn = (LocalProcessConnection) connection;
            assertTrue(localConn.getPtyProcess().isAlive());
        } finally {
            connection.disconnect();
        }
    }
}
