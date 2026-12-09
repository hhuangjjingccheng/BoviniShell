package com.jgl.bovinishell.ui;

import com.google.inject.AbstractModule;
import com.google.inject.Guice;
import com.google.inject.Injector;
import com.jgl.bovinishell.config.AppConfig;
import com.jgl.bovinishell.config.AppConstants;
import com.jgl.bovinishell.config.SessionConfig;
import com.jgl.bovinishell.connection.ConnectionManager;
import com.jgl.bovinishell.connection.ConnectionProvider;
import com.jgl.bovinishell.connection.ConnectionStateListener;
import com.jgl.bovinishell.connection.ConnectionStatus;
import com.jgl.bovinishell.connection.TerminalConnection;
import com.jgl.bovinishell.core.AppContext;
import com.jgl.bovinishell.model.ActiveSessionInfo;
import com.jgl.bovinishell.model.TerminalModel;
import com.jgl.bovinishell.model.TerminalTab;
import com.jgl.bovinishell.repository.ConfigRepository;
import com.jgl.bovinishell.repository.SessionRepository;
import com.jediterm.terminal.TtyConnector;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import javax.swing.*;
import java.io.File;
import java.io.FileOutputStream;
import java.io.OutputStreamWriter;
import java.nio.charset.StandardCharsets;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.concurrent.CompletableFuture;

import static org.junit.jupiter.api.Assertions.*;

class ActiveSessionRestorationTest {

    @TempDir
    Path tempDir;

    private TerminalModel model;
    private JTabbedPane tabbedPane;
    private TerminalSessionManager manager;
    private File snapshotFile;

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
                    @Override public TtyConnector getTtyConnector() { return null; }
                    @Override public void disconnect() {}
                    @Override public boolean isConnected() { return false; }
                    @Override public void addStateListener(ConnectionStateListener l) {}
                    @Override public void removeStateListener(ConnectionStateListener l) {}
                    @Override public ConnectionStatus getStatus() { return ConnectionStatus.DISCONNECTED; }
                });
            }
        });
        manager = new TerminalSessionManager(model, tabbedPane, null, mockConnManager);
        snapshotFile = tempDir.resolve("active_sessions.json").toFile();
        manager.setActiveSessionsFileForTesting(snapshotFile);
    }

    @AfterEach
    void tearDown() {
        AppContext.shutdown();
        if (snapshotFile != null && snapshotFile.exists()) {
            snapshotFile.delete();
        }
    }

    @Test
    @DisplayName("验证仅快照真实处于已连接状态（connected）的会话，过滤断开或未连接的占位标签")
    void testOnlyConnectedSessionsCapturedInSnapshot() {
        SessionConfig cfg1 = new SessionConfig();
        cfg1.setName("Connected-Tab");
        cfg1.setHost("192.168.1.10");
        cfg1.setFolderName("default");

        SessionConfig cfg2 = new SessionConfig();
        cfg2.setName("Disconnected-Tab");
        cfg2.setHost("192.168.1.20");
        cfg2.setFolderName("default");

        SessionConfig cfg3 = new SessionConfig();
        cfg3.setName("Project-Tab");
        cfg3.setHost("192.168.1.30");
        cfg3.setFolderName("测试");

        TerminalTab tab1 = new TerminalTab(1, "Connected-Tab", cfg1, null);
        tab1.setConnected(true);

        TerminalTab tab2 = new TerminalTab(2, "Disconnected-Tab", cfg2, null);
        tab2.setConnected(false); // 未连接

        TerminalTab tab3 = new TerminalTab(1, "Project-Tab", cfg3, null);
        tab3.setConnected(true);

        model.addTabToFolder("default", tab1);
        model.addTabToFolder("default", tab2);
        model.addTabToFolder("测试", tab3);

        List<ActiveSessionInfo> snapshots = manager.getActiveSessionSnapshots();
        assertEquals(2, snapshots.size(), "应仅捕获处于已连接状态的 2 个会话");

        boolean hasTab1 = snapshots.stream().anyMatch(s -> "Connected-Tab".equals(s.getSessionName()) && "default".equals(s.getFolderName()));
        boolean hasTab2 = snapshots.stream().anyMatch(s -> "Disconnected-Tab".equals(s.getSessionName()));
        boolean hasTab3 = snapshots.stream().anyMatch(s -> "Project-Tab".equals(s.getSessionName()) && "测试".equals(s.getFolderName()));

        assertTrue(hasTab1, "应包含 default 下已连接的会话");
        assertFalse(hasTab2, "不应包含未连接的会话");
        assertTrue(hasTab3, "应包含 测试 目录下已连接的会话");
    }

    @Test
    @DisplayName("验证跨项目打开会话时异步连接完成原地替换，杜绝幽灵标签（Ghost Tabs）裂变")
    void testBackgroundFolderOpenTabNoGhostDuplicate() throws Exception {
        // 模拟当前项目为 default
        model.setCurrentFolder(AppConstants.DEFAULT_FOLDER);

        SessionConfig targetCfg = new SessionConfig();
        targetCfg.setName("192.168.20.230");
        targetCfg.setHost("192.168.20.230");
        targetCfg.setFolderName("测试");

        TerminalConnection mockConn = new TerminalConnection() {
            @Override public String getId() { return "mock-id"; }
            @Override public SessionConfig getConfig() { return targetCfg; }
            @Override public ConnectionStatus getStatus() { return ConnectionStatus.CONNECTED; }
            @Override public com.jediterm.terminal.TtyConnector getTtyConnector() { return null; }
            @Override public boolean isConnected() { return true; }
            @Override public void disconnect() {}
            @Override public void addStateListener(ConnectionStateListener listener) {}
            @Override public void removeStateListener(ConnectionStateListener listener) {}
            @Override public Object getNativeHandle() { return null; }
        };

        ConnectionManager connMgr = new ConnectionManager();
        connMgr.registerProvider(new ConnectionProvider() {
            @Override public String getProtocol() { return "SSH"; }
            @Override public boolean supports(SessionConfig config) { return true; }
            @Override public CompletableFuture<TerminalConnection> openConnection(SessionConfig config) {
                return CompletableFuture.completedFuture(mockConn);
            }
        });

        TerminalSessionManager sessionMgr = new TerminalSessionManager(model, tabbedPane, null, connMgr);

        // 在非当前文件夹（测试）下打开终端
        sessionMgr.openTerminalTab(targetCfg);

        // 等待异步连接及 EDT 派发完成
        for (int i = 0; i < 50; i++) {
            List<TerminalTab> checkTabs = model.getFolderTabsMap().get("测试");
            if (checkTabs != null && !checkTabs.isEmpty() && checkTabs.get(0).isConnected()) {
                break;
            }
            Thread.sleep(20);
            SwingUtilities.invokeAndWait(() -> {});
        }

        List<TerminalTab> tabs = model.getFolderTabsMap().get("测试");
        assertNotNull(tabs, "测试 项目下的标签列表不应为空");
        assertEquals(1, tabs.size(), "测试 项目下应只有 1 个标签，绝无幽灵重复裂变！");

        TerminalTab tab = tabs.get(0);
        assertTrue(tab.isConnected(), "标签状态应已被就地更新为 connected");
        assertNotNull(tab.getTerminalPanel(), "标签的 terminalPanel 应已就地绑定");
        assertEquals("192.168.20.230", tab.getTitle());

        // tabbedPane 当前为 default，其 tabCount 应为 0
        assertEquals(0, tabbedPane.getTabCount(), "当前处于 default 文件夹，tabbedPane 不应显示后台文件夹的标签");

        // 切换到测试项目
        sessionMgr.switchFolder("测试");
        assertEquals(1, tabbedPane.getTabCount(), "切换到 测试 项目后 tabbedPane 应呈现该标签");
        assertEquals("192.168.20.230", tabbedPane.getTitleAt(0));
    }

    @Test
    @DisplayName("验证 closeTab 跨项目安全定位与移除，避免误按当前文件夹导致无法关闭")
    void testCloseTabLocatesCorrectFolder() {
        model.setCurrentFolder("default");

        SessionConfig cfg = new SessionConfig();
        cfg.setName("RemoteServer");
        cfg.setFolderName("运维集群");

        TerminalTab tab = new TerminalTab(1, "RemoteServer", cfg, null);
        model.addTabToFolder("运维集群", tab);

        assertEquals("运维集群", manager.getFolderForTab(tab));

        manager.closeTab(tab);

        List<TerminalTab> remaining = model.getFolderTabsMap().get("运维集群");
        assertTrue(remaining == null || remaining.isEmpty(), "运维集群下的标签应被成功关闭移除");
    }

    @Test
    @DisplayName("验证恢复快照时自动清洗历史重复条目并联动打开对应项目")
    void testRestoreCleansDuplicatesAndOpensFolders() throws Exception {
        // 模拟 SessionRepository
        SessionConfig mockSession = new SessionConfig();
        mockSession.setName("Cluster-Node");
        mockSession.setHost("10.0.0.1");
        mockSession.setFolderName("集群A");

        SessionRepository mockRepo = new SessionRepository() {
            @Override public Optional<SessionConfig> findById(String id) { return Optional.of(mockSession); }
            @Override public Optional<SessionConfig> findByName(String name) { return Optional.of(mockSession); }
            @Override public List<SessionConfig> findAll() { return List.of(mockSession); }
            @Override public void saveAll(List<SessionConfig> sessions) {}
            @Override public void save(SessionConfig session) {}
            @Override public void deleteById(String id) {}
        };

        ConfigRepository mockConfigRepo = new ConfigRepository() {
            private AppConfig cfg = new AppConfig();
            @Override public AppConfig loadConfig() { return cfg; }
            @Override public void saveConfig(AppConfig config) { this.cfg = config; }
            @Override public AppConfig reloadConfig() { return cfg; }
        };

        Injector testInjector = Guice.createInjector(new AbstractModule() {
            @Override
            protected void configure() {
                bind(SessionRepository.class).toInstance(mockRepo);
                bind(ConfigRepository.class).toInstance(mockConfigRepo);
            }
        });
        AppContext.setInjectorForTesting(testInjector);

        // 构造包含历史重复脏数据的快照 JSON
        List<ActiveSessionInfo> dirtySnapshots = new ArrayList<>();
        dirtySnapshots.add(new ActiveSessionInfo(mockSession.getId(), "集群A", "Cluster-Node", false, true, 1));
        // 重复条目（模拟历史 bug 产生的结果）
        dirtySnapshots.add(new ActiveSessionInfo(mockSession.getId(), "集群A", "Cluster-Node", false, true, 1));

        if (snapshotFile.getParentFile() != null && !snapshotFile.getParentFile().exists()) {
            snapshotFile.getParentFile().mkdirs();
        }
        com.google.gson.Gson gson = new com.google.gson.Gson();
        try (var writer = new OutputStreamWriter(new FileOutputStream(snapshotFile), StandardCharsets.UTF_8)) {
            gson.toJson(dirtySnapshots, writer);
        }

        manager.restoreActiveSessions();

        SwingUtilities.invokeAndWait(() -> {});

        // 验证 集群A 是否已加入 openedFolders
        assertTrue(model.getOpenedFolders().contains("集群A"), "恢复后项目 集群A 必须被自动加入 openedFolders");

        // 验证是否已成功去重，只发起了一次恢复
        List<TerminalTab> tabs = model.getFolderTabsMap().get("集群A");
        assertNotNull(tabs, "集群A 下的会话标签列表不应为空");
        assertEquals(1, tabs.size(), "去重清洗机制应将相同的重复历史记录过滤，仅恢复 1 个标签");
    }

    @Test
    @DisplayName("验证 SessionConfig 未设置名称或名称为 null 时 openTerminalTab 和 reindexTabs 的空指针防御")
    void testOpenTerminalTabWithNullSessionNameSafety() {
        // 预置包含 name 为 null 的 SessionConfig 标签页
        SessionConfig existingConfigWithoutName = new SessionConfig();
        existingConfigWithoutName.setHost("192.168.1.100");
        TerminalTab existingTab = new TerminalTab(1, "192.168.1.100", existingConfigWithoutName, null);
        model.addTabToFolder("default", existingTab);

        // 打开另一个 name 为 null 的会话，验证 getNextSessionIndex 不再抛出 NullPointerException
        SessionConfig newConfigWithoutName = new SessionConfig();
        newConfigWithoutName.setHost("192.168.1.100");
        assertDoesNotThrow(() -> manager.openTerminalTab(newConfigWithoutName));

        // 验证序号正确递增且标签正常加入
        List<TerminalTab> tabs = model.getFolderTabsMap().get("default");
        assertEquals(2, tabs.size());
        assertEquals(2, tabs.get(1).getSessionIndex());
        assertEquals("192.168.1.100", tabs.get(1).getTitle());

        // 验证 reindexTabs 也能平稳执行
        assertDoesNotThrow(() -> manager.reindexTabs("default"));
        assertEquals(1, tabs.get(0).getSessionIndex());
        assertEquals(2, tabs.get(1).getSessionIndex());
    }
}
