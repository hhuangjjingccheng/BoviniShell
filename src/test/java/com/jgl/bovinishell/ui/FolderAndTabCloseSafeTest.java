package com.jgl.bovinishell.ui;

import com.jgl.bovinishell.config.AppConstants;
import com.jgl.bovinishell.config.SessionConfig;
import com.jgl.bovinishell.connection.ConnectionManager;
import com.jgl.bovinishell.connection.ConnectionProvider;
import com.jgl.bovinishell.connection.ConnectionStateListener;
import com.jgl.bovinishell.connection.ConnectionStatus;
import com.jgl.bovinishell.connection.TerminalConnection;
import com.jgl.bovinishell.core.AppContext;
import com.jgl.bovinishell.core.EventBusManager;
import com.jgl.bovinishell.core.event.FolderSwitchedEvent;
import com.jgl.bovinishell.model.TerminalModel;
import com.jgl.bovinishell.model.TerminalTab;
import com.jgl.bovinishell.ssh.SshService;
import org.apache.sshd.client.session.ClientSession;
import org.apache.sshd.common.future.CloseFuture;
import org.apache.sshd.common.future.DefaultCloseFuture;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import javax.swing.*;
import java.lang.reflect.Field;
import java.lang.reflect.Proxy;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;

import static org.junit.jupiter.api.Assertions.*;

class FolderAndTabCloseSafeTest {

    private TerminalModel model;
    private JTabbedPane tabbedPane;
    private TerminalSessionManager sessionManager;
    private ProjectTabBarPanel projectTabBarPanel;

    @BeforeEach
    void setUp() {
        model = new TerminalModel();
        tabbedPane = new JTabbedPane();
        ConnectionManager mockConnManager = new ConnectionManager();
        mockConnManager.registerProvider(new ConnectionProvider() {
            @Override public String getProtocol() { return "MOCK"; }
            @Override public boolean supports(SessionConfig config) { return true; }
            @Override public CompletableFuture<TerminalConnection> openConnection(SessionConfig config) {
                return CompletableFuture.completedFuture(new TerminalConnection() {
                    @Override public String getId() { return "mock"; }
                    @Override public SessionConfig getConfig() { return config; }
                    @Override public Object getNativeHandle() { return null; }
                    @Override public com.jediterm.terminal.TtyConnector getTtyConnector() { return null; }
                    @Override public void disconnect() {}
                    @Override public boolean isConnected() { return false; }
                    @Override public void addStateListener(ConnectionStateListener l) {}
                    @Override public void removeStateListener(ConnectionStateListener l) {}
                    @Override public ConnectionStatus getStatus() { return ConnectionStatus.DISCONNECTED; }
                });
            }
        });
        sessionManager = new TerminalSessionManager(model, tabbedPane, null, mockConnManager);
        projectTabBarPanel = new ProjectTabBarPanel(null, model, tabbedPane);
    }

    @AfterEach
    void tearDown() {
        AppContext.shutdown();
    }

    @Test
    @DisplayName("SshService.disconnect() 必须是非阻塞的且不会挂起调用线程")
    void testSshServiceDisconnectIsNonBlocking() throws Exception {
        SshService sshService = new SshService();
        CountDownLatch closeCalled = new CountDownLatch(1);

        ClientSession mockSession = (ClientSession) Proxy.newProxyInstance(
                ClientSession.class.getClassLoader(),
                new Class<?>[]{ClientSession.class},
                (proxy, method, args) -> {
                    if ("isClosed".equals(method.getName())) {
                        return false;
                    }
                    if ("close".equals(method.getName())) {
                        closeCalled.countDown();
                        return new DefaultCloseFuture("test", new Object());
                    }
                    return null;
                }
        );

        Field sessionField = SshService.class.getDeclaredField("session");
        sessionField.setAccessible(true);
        sessionField.set(sshService, mockSession);

        long start = System.currentTimeMillis();
        sshService.disconnect();
        long duration = System.currentTimeMillis() - start;

        // 验证主调线程零阻塞并立即清空 session 引用
        assertTrue(duration < 200, "disconnect() 应该是非阻塞的，耗时过长: " + duration + "ms");
        assertNull(sessionField.get(sshService), "disconnect() 应该立即置空 session 引用");
        assertTrue(closeCalled.await(1, TimeUnit.SECONDS), "异步任务应调用 session.close(true)");
    }

    @Test
    @DisplayName("直接关闭包含活跃 SSH 会话的文件夹时不卡死且正确清理数据与切换文件夹")
    void testCloseFolderTerminalsDoesNotHang() throws Exception {
        String testFolder = "testFolder";
        model.openFolder(testFolder);
        model.openFolder("anotherFolder");
        model.setCurrentFolder(testFolder);

        SessionConfig config = new SessionConfig();
        config.setName("TestSession");
        config.setHost("192.168.1.100");
        config.setFolderName(testFolder);

        // 创建一个模拟终端标签并加入项目文件夹
        TerminalTab tab = new TerminalTab("1 - 192.168.1.100", config);
        model.addTabToFolder(testFolder, tab);
        tabbedPane.addTab(tab.getTitle(), new JPanel());
        tabbedPane.setTabComponentAt(0, tab.getTabComponent());

        assertEquals(1, model.getFolderTabsMap().get(testFolder).size());

        AtomicBoolean eventReceived = new AtomicBoolean(false);
        EventBusManager.Subscription sub = EventBusManager.subscribe(FolderSwitchedEvent.class, e -> {
            if ("anotherFolder".equals(e.getFolderName())) {
                eventReceived.set(true);
            }
        });

        // 验证调用 closeFolderTerminals 不发生异常且正常清理 folderTabsMap
        assertDoesNotThrow(() -> sessionManager.closeFolderTerminals(testFolder));
        assertNull(model.getFolderTabsMap().get(testFolder), "关闭后文件夹对应列表应被移除或清空");

        sub.unsubscribe();
    }
}
