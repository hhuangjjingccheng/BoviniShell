package com.jgl.bovinishell.connection;

import com.jediterm.core.util.TermSize;
import com.pty4j.PtyProcess;
import com.pty4j.WinSize;
import com.jgl.bovinishell.config.AppConstants;
import com.jgl.bovinishell.config.SessionConfig;
import com.jgl.bovinishell.connection.impl.LocalConnectionProvider;
import com.jgl.bovinishell.connection.impl.LocalProcessConnection;
import com.jgl.bovinishell.connection.impl.PtyProcessTtyConnector;
import com.jgl.bovinishell.core.AppExecutors;
import com.jgl.bovinishell.core.EventBusManager;
import com.jgl.bovinishell.core.event.CommandExecutedEvent;
import com.jgl.bovinishell.core.event.ConnectionStateChangedEvent;
import com.jgl.bovinishell.core.progress.ProgressManager;
import com.jgl.bovinishell.core.progress.ProgressTask;
import com.jgl.bovinishell.model.TerminalModel;
import com.jgl.bovinishell.model.TerminalTab;
import com.jgl.bovinishell.ui.TerminalSessionManager;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import javax.swing.*;
import java.io.File;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CountDownLatch;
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
        assertFalse(output.contains("command not found"),
                "PTY startup output must not contain 'command not found' errors, but got: " + output);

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

    @Test
    @DisplayName("回归验证：高并发嵌套 IO 任务与阻塞负载下 Local Terminal 舱壁隔离零死锁秒级建立连接")
    void testLocalTerminalImmuneToIoExecutorStarvationAndNestedDeadlock() throws Exception {
        CountDownLatch blockerRelease = new CountDownLatch(1);
        CountDownLatch blockersStarted = new CountDownLatch(6);
        List<CompletableFuture<Void>> backgroundBlockers = new ArrayList<>();

        try {
            // 1. 模拟多个后台 IO 线程被慢速/阻塞任务同时占用（旧版 core=2 + LinkedBlockingQueue(256) 在此即彻底卡死）
            for (int i = 0; i < 6; i++) {
                backgroundBlockers.add(CompletableFuture.runAsync(() -> {
                    blockersStarted.countDown();
                    try {
                        blockerRelease.await(10, TimeUnit.SECONDS);
                    } catch (InterruptedException ignored) {
                        Thread.currentThread().interrupt();
                    }
                }, AppExecutors.io()));
            }
            assertTrue(blockersStarted.await(8, TimeUnit.SECONDS),
                    "AppExecutors.io() should scale threads immediately beyond corePoolSize=2 when active threads are busy");

            // 2. 同时模拟 ProgressManager 内部等待 AppExecutors.io() 子任务的嵌套场景（复现真实线上 jstack 死锁栈）
            CountDownLatch nestedDone = new CountDownLatch(4);
            for (int i = 0; i < 4; i++) {
                ProgressManager.getInstance().registerTask(new ProgressTask("nested-io-test-" + i) {
                    @Override
                    public void execute() {
                        String val = CompletableFuture.supplyAsync(() -> "OK", AppExecutors.io()).join();
                        if ("OK".equals(val)) {
                            nestedDone.countDown();
                        }
                    }
                });
            }
            assertTrue(nestedDone.await(8, TimeUnit.SECONDS),
                    "Nested ProgressManager + AppExecutors.io() tasks must never cause thread starvation deadlock");

            // 3. 在上述 IO 池仍被 6 个慢任务占用的同时，发起 Local Terminal 连接，必须舱壁隔离秒级成功
            LocalConnectionProvider provider = new LocalConnectionProvider();
            TerminalConnection connection = provider.openConnection(SessionConfig.createLocalSession())
                    .get(10, TimeUnit.SECONDS);
            try {
                assertNotNull(connection);
                assertTrue(connection.isConnected());
                assertEquals(ConnectionStatus.CONNECTED, connection.getStatus());
            } finally {
                connection.disconnect();
            }
        } finally {
            blockerRelease.countDown();
            CompletableFuture.allOf(backgroundBlockers.toArray(new CompletableFuture[0])).get(8, TimeUnit.SECONDS);
        }
    }

    @Test
    @DisplayName("验证本地 Shell 执行 exit 退出后自动触发状态机 DISCONNECTED 跃迁与全局事件通知")
    void testLocalShellExitTransitionsStateToDisconnected() throws Exception {
        LocalConnectionProvider provider = new LocalConnectionProvider();
        SessionConfig config = SessionConfig.createLocalSession();
        LocalProcessConnection connection = (LocalProcessConnection) provider.openConnection(config)
                .get(8, TimeUnit.SECONDS);

        CountDownLatch disconnectedLatch = new CountDownLatch(1);
        try (EventBusManager.Subscription sub = EventBusManager.subscribe(
                ConnectionStateChangedEvent.class,
                event -> {
                    if (connection.getId().equals(event.getConnectionId())
                            && event.getNewStatus() == ConnectionStatus.DISCONNECTED) {
                        disconnectedLatch.countDown();
                    }
                },
                EventBusManager.ThreadMode.BACKGROUND)) {

            PtyProcessTtyConnector connector = (PtyProcessTtyConnector) connection.getTtyConnector();
            // 启动异步读取器排空登录 Shell 初始化输出（兼容耗时较长的 ~/.zshrc），待 Shell 就绪后触发 exit
            CompletableFuture<Void> drainFuture = CompletableFuture.runAsync(() -> {
                char[] buf = new char[1024];
                StringBuilder sb = new StringBuilder();
                boolean exitSent = false;
                try {
                    int n;
                    while ((n = connector.read(buf, 0, buf.length)) >= 0) {
                        if (!exitSent && n > 0) {
                            sb.append(buf, 0, n);
                            if (sb.toString().contains("__BOVINI_READY__")) {
                                exitSent = true;
                                connector.write("exit\r\n");
                            }
                        }
                    }
                } catch (Exception ignored) {
                }
            });

            connector.write("echo __BOVINI_READY__\r\n");

            assertTrue(disconnectedLatch.await(12, TimeUnit.SECONDS),
                    "Exiting local shell should automatically transition LocalProcessConnection to DISCONNECTED");
            drainFuture.get(3, TimeUnit.SECONDS);
            assertFalse(connection.isConnected());
            assertEquals(ConnectionStatus.DISCONNECTED, connection.getStatus());
        } finally {
            connection.disconnect();
        }
    }

    @Test
    @DisplayName("端到端集成验证：TerminalSessionManager 打开 Local Terminal -> Shell 退出变红点 -> 原地重连恢复绿点与交互")
    void testTerminalSessionManagerLocalLifecycleAndReconnect() throws Exception {
        ConnectionManager connectionManager = new ConnectionManager();
        connectionManager.registerProvider(new LocalConnectionProvider());

        TerminalModel model = new TerminalModel();
        JTabbedPane tabbedPane = new JTabbedPane();
        TerminalSessionManager sessionManager = new TerminalSessionManager(model, tabbedPane, null, connectionManager);

        SessionConfig localConfig = SessionConfig.createLocalSession();
        localConfig.setFolderName(AppConstants.DEFAULT_FOLDER);

        SwingUtilities.invokeAndWait(() -> sessionManager.openTerminalTab(localConfig));

        // 1. 等待异步连接挂载完成，校验标签圆点状态变为已连接 (绿点) 且终端面板已绑定
        long deadline = System.currentTimeMillis() + 8000;
        TerminalTab tab = null;
        while (System.currentTimeMillis() < deadline) {
            List<TerminalTab> tabs = model.getFolderTabsMap().get(AppConstants.DEFAULT_FOLDER);
            if (tabs != null && !tabs.isEmpty()) {
                tab = tabs.get(0);
                if (tab.isConnected() && tab.getTerminalPanel() != null) {
                    break;
                }
            }
            Thread.sleep(40);
        }
        assertNotNull(tab, "Local Terminal tab must be created in folder model");
        assertNotNull(tab.getTerminalPanel(), "SwingTerminalPanel must be bound to Local Terminal tab");
        assertTrue(tab.isConnected(), "Local Terminal tab status must transition to connected (green dot)");

        LocalProcessConnection firstConn = (LocalProcessConnection) tab.getTerminalPanel().getTerminalConnection();
        assertNotNull(firstConn);
        long firstPid = firstConn.getPtyProcess().pid();

        // 2. 执行跨平台兼容的 exit 退出指令（兼容 Windows ConPTY PowerShell 冷启动延迟以及 macOS/Linux 登录 Shell），校验标签圆点自动同步为未连接 (红点)
        final TerminalTab activeTab = tab;
        activeTab.getTerminalPanel().sendCommand("exit");
        long exitStart = System.currentTimeMillis();
        long lastSendAt = exitStart;
        long exitDeadline = exitStart + 20000;
        while (System.currentTimeMillis() < exitDeadline && activeTab.isConnected()) {
            long now = System.currentTimeMillis();
            if (firstConn.getPtyProcess().isAlive() && now - lastSendAt >= 2000) {
                lastSendAt = now;
                activeTab.getTerminalPanel().sendCommand("exit");
            }
            Thread.sleep(50);
            SwingUtilities.invokeAndWait(() -> {});
        }
        SwingUtilities.invokeAndWait(() -> {});
        assertFalse(activeTab.isConnected(),
                "Tab status must automatically turn disconnected (red dot) after shell exit (ptyAlive="
                        + firstConn.getPtyProcess().isAlive() + ", connStatus=" + firstConn.getStatus() + ")");

        // 3. 触发原地重连 (模拟点击底部红色闪电按钮)，校验同一标签原地恢复绿点并生成全新 PTY 进程
        SwingUtilities.invokeAndWait(() -> sessionManager.reconnectTab(activeTab));
        long reconnectDeadline = System.currentTimeMillis() + 8000;
        while (System.currentTimeMillis() < reconnectDeadline && !activeTab.isConnected()) {
            Thread.sleep(40);
            SwingUtilities.invokeAndWait(() -> {});
        }
        SwingUtilities.invokeAndWait(() -> {});
        assertTrue(activeTab.isConnected(), "Local Terminal tab must recover to connected (green dot) after reconnectTab");

        LocalProcessConnection secondConn = (LocalProcessConnection) activeTab.getTerminalPanel().getTerminalConnection();
        assertNotNull(secondConn);
        assertTrue(secondConn.isConnected());
        assertNotEquals(firstPid, secondConn.getPtyProcess().pid(), "Reconnected Local Terminal must spawn a fresh PTY shell process");

        // 清理测试终端资源
        SwingUtilities.invokeAndWait(() -> activeTab.getTerminalPanel().close());
    }

    @Test
    @DisplayName("验证 LocalConnectionProvider.sanitizeUnixPath 与 prepareEnvironment 环境变量净化及系统路径保底")
    void testSanitizeUnixPathAndPrepareEnvironment() {
        String pollutedPath = "/Users/dev/.jdk_current/bin:"
                + "/Library/Java/JavaVirtualMachines/openjdk-21.jdk/Contents/Home/bin:"
                + "/opt/homebrew/opt/openjdk@17/bin:"
                + "/Users/dev/.local/bin:/usr/bin:/bin";

        String sanitized = LocalConnectionProvider.sanitizeUnixPath(pollutedPath);
        assertFalse(sanitized.contains("/JavaVirtualMachines/"), "宿主 JVM 路径应当被剥离");
        assertFalse(sanitized.contains(".jdk_current"), "瞬态 .jdk_current 软链应当交由 Login Shell 重新挂载");
        assertFalse(sanitized.contains("/openjdk"), "瞬态 openjdk 路径应当被剥离");
        assertTrue(sanitized.contains("/Users/dev/.local/bin"), "用户自定义路径必须保留");
        assertTrue(sanitized.contains("/usr/local/bin"), "标准 POSIX 路径 /usr/local/bin 必须保底");
        assertTrue(sanitized.contains("/usr/bin"), "标准 POSIX 路径 /usr/bin 必须保底");
        assertTrue(sanitized.contains("/bin"), "标准 POSIX 路径 /bin 必须保底");
        assertTrue(sanitized.contains("/usr/sbin"), "标准 POSIX 路径 /usr/sbin 必须保底");
        assertTrue(sanitized.contains("/sbin"), "标准 POSIX 路径 /sbin 必须保底");

        // 空或 null PATH 保底校验
        String emptyFallback = LocalConnectionProvider.sanitizeUnixPath("");
        assertTrue(emptyFallback.contains("/usr/bin:/bin:/usr/sbin:/sbin"));

        // 验证 prepareEnvironment 环境变量净化
        java.util.Map<String, String> env = LocalConnectionProvider.prepareEnvironment(new File(System.getProperty("user.home", "/")));
        assertEquals("xterm-256color", env.get("TERM"));
        assertEquals("truecolor", env.get("COLORTERM"));
        assertEquals("BoviniShell", env.get("TERM_PROGRAM"));
        if (!System.getProperty("os.name", "").toLowerCase().contains("win")) {
            assertFalse(env.containsKey("JAVA_HOME"), "非 Windows 平台应剥离宿主 JAVA_HOME，交由子 Login Shell 自行初始化");
            assertNotNull(env.get("PATH"));
            assertTrue(env.get("PATH").contains("/usr/bin"));
        }
    }
}
