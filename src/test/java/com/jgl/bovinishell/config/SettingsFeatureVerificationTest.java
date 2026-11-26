package com.jgl.bovinishell.config;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import com.jgl.bovinishell.core.AppContext;
import com.jgl.bovinishell.core.EventBusManager;
import com.jgl.bovinishell.core.event.AppConfigChangedEvent;
import com.jgl.bovinishell.model.ActiveSessionInfo;
import com.jgl.bovinishell.model.TerminalModel;
import com.jgl.bovinishell.model.TerminalTab;
import com.jgl.bovinishell.repository.ConfigRepository;
import com.jgl.bovinishell.ui.CommandEditorPanel;
import com.jgl.bovinishell.ui.TerminalSessionManager;
import com.jgl.bovinishell.utils.FontUtils;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import javax.swing.JButton;
import javax.swing.JTabbedPane;
import javax.swing.SwingUtilities;
import java.awt.Component;
import java.awt.Point;
import java.io.File;
import java.lang.reflect.Field;
import java.util.List;
import com.jgl.bovinishell.repository.ProjectRepository;
import com.jgl.bovinishell.ui.*;

import static org.junit.jupiter.api.Assertions.*;

public class SettingsFeatureVerificationTest {

    private final Gson gson = new GsonBuilder().setPrettyPrinting().create();

    @Test
    @DisplayName("验证 AppConfig compactMode 字段默认值、赋值与 JSON 序列化")
    void testCompactModeConfigAndJsonSerialization() {
        AppConfig config = new AppConfig();
        assertFalse(config.isCompactMode(), "默认紧凑模式应为 false");

        config.setCompactMode(true);
        assertTrue(config.isCompactMode(), "设置紧凑模式后应为 true");

        String json = gson.toJson(config);
        assertTrue(json.contains("\"compactMode\": true"), "JSON 序列化中应包含 compactMode 字段");

        AppConfig deserialized = gson.fromJson(json, AppConfig.class);
        assertNotNull(deserialized);
        assertTrue(deserialized.isCompactMode(), "JSON 反序列化后 compactMode 应为 true");
    }

    @Test
    @DisplayName("验证 SSH 超时与保活周期配置读取与边界兜底")
    void testSshTimeoutAndKeepAliveConfig() {
        AppConfig config = new AppConfig();
        assertEquals(15, config.getSshTimeoutSeconds(), "默认超时时间应为 15 秒");
        assertEquals(30, config.getSshKeepAliveInterval(), "默认心跳周期应为 30 秒");

        config.setSshTimeoutSeconds(60);
        assertEquals(60, config.getSshTimeoutSeconds(), "自定义超时时间应生效");

        config.setSshKeepAliveInterval(120);
        assertEquals(120, config.getSshKeepAliveInterval(), "自定义心跳保活应生效");

        // 边界保护：小于等于 0 时自动兜底为默认值
        config.setSshTimeoutSeconds(0);
        assertEquals(15, config.getSshTimeoutSeconds(), "非法超时值应兜底");

        config.setSshKeepAliveInterval(-5);
        assertEquals(30, config.getSshKeepAliveInterval(), "非法心跳值应兜底");
    }

    @Test
    @DisplayName("验证 FontUtils.reloadFonts 能安全重置并重新初始化全局字体")
    void testFontUtilsReloadFonts() {
        assertDoesNotThrow(FontUtils::reloadFonts, "reloadFonts 执行不应抛出异常");
        assertNotNull(FontUtils.getUIFont(java.awt.Font.PLAIN, 13f), "重载后应能获取 UI 字体");
        assertNotNull(FontUtils.getTerminalFont(java.awt.Font.PLAIN, 13f), "重载后应能获取终端字体");
    }

    @Test
    @DisplayName("验证 TerminalSessionManager 活跃会话快照持久化、读取与清理机制")
    void testActiveSessionSnapshotPersistence() {
        TerminalModel model = new TerminalModel();
        JTabbedPane tabbedPane = new JTabbedPane();
        TerminalSessionManager manager = new TerminalSessionManager(model, tabbedPane, null);

        SessionConfig session1 = new SessionConfig();
        session1.setName("Prod-Gateway");
        session1.setHost("192.168.1.100");
        session1.setFolderName("default");

        TerminalTab tab1 = new TerminalTab(1, "Prod-Gateway", session1, null);
        tab1.setConnected(true);
        model.addTabToFolder("default", tab1);

        List<ActiveSessionInfo> snapshots = manager.getActiveSessionSnapshots();
        assertEquals(1, snapshots.size(), "应捕获 1 个活跃会话快照");
        assertEquals(session1.getId(), snapshots.get(0).getSessionId());
        assertEquals("default", snapshots.get(0).getFolderName());
        assertEquals("Prod-Gateway", snapshots.get(0).getSessionName());

        // 保存快照
        manager.saveActiveSessionsSnapshot();
        File snapshotFile = new File(TerminalSessionManager.ACTIVE_SESSIONS_FILE);
        assertTrue(snapshotFile.exists(), "active_sessions.json 文件应存在");
        assertTrue(snapshotFile.length() > 0, "active_sessions.json 文件不应为空");

        // 清除快照
        manager.clearActiveSessionsSnapshot();
        assertFalse(snapshotFile.exists(), "clear 后快照文件应被安全移除");
    }

    @Test
    @DisplayName("验证 CommandEditorPanel 读取初始配置并通过 AppConfigChangedEvent 实时同步")
    void testCommandEditorPanelConfigSync() throws Exception {
        AppConfig config = AppContext.getService(ConfigRepository.class).loadConfig();
        boolean origClear = config.isClearAfterSend();
        boolean origCr = config.isAppendCR();

        CommandEditorPanel panel = new CommandEditorPanel(null);

        Field clearField = CommandEditorPanel.class.getDeclaredField("clearAfterSend");
        clearField.setAccessible(true);
        Field crField = CommandEditorPanel.class.getDeclaredField("appendCR");
        crField.setAccessible(true);

        assertEquals(origClear, clearField.get(panel), "初始 clearAfterSend 应与 AppConfig 一致");
        assertEquals(origCr, crField.get(panel), "初始 appendCR 应与 AppConfig 一致");

        // 模拟设置保存并派发配置变更事件
        AppConfig newConfig = new AppConfig();
        newConfig.setClearAfterSend(!origClear);
        newConfig.setAppendCR(!origCr);

        EventBusManager.post(new AppConfigChangedEvent(newConfig));

        // 等待 EDT 处理完成
        SwingUtilities.invokeAndWait(() -> {});
        Thread.sleep(150);

        assertEquals(!origClear, clearField.get(panel), "事件派发后 clearAfterSend 应实时同步");
        assertEquals(!origCr, crField.get(panel), "事件派发后 appendCR 应实时同步");
    }

    @Test
    @DisplayName("检查 MainWindow 左右侧边栏与主工作区的绝对坐标与垂直对齐")
    void testSidebarCoordinates() throws Exception {
        if (java.awt.GraphicsEnvironment.isHeadless()) return;
        ConfigRepository configRepo = AppContext.getService(ConfigRepository.class);
        AppConfig origConfig = configRepo.loadConfig();
        boolean origRestore = origConfig != null && origConfig.isRestoreActiveSessions();
        try {
            File snapshotFile = new File(TerminalSessionManager.ACTIVE_SESSIONS_FILE);
            if (snapshotFile.exists()) {
                snapshotFile.delete();
            }
            if (origConfig != null) {
                origConfig.setRestoreActiveSessions(false);
                configRepo.saveConfig(origConfig);
            }
            final Throwable[] error = new Throwable[1];
            SwingUtilities.invokeAndWait(() -> {
                try {
                    com.jgl.bovinishell.core.AppContext.init();
                    com.jgl.bovinishell.ui.MainWindow mw = new com.jgl.bovinishell.ui.MainWindow();
                    mw.setSize(1200, 800);
                    mw.addNotify();
                    mw.getContentPane().setSize(1200, 800);
                    mw.getContentPane().doLayout();
                    for (java.awt.Component c : mw.getContentPane().getComponents()) {
                        c.doLayout();
                        if (c instanceof java.awt.Container) {
                            ((java.awt.Container) c).doLayout();
                        }
                    }

                    Field farLeftField = com.jgl.bovinishell.ui.MainWindow.class.getDeclaredField("farLeftBarPanel");
                    farLeftField.setAccessible(true);
                    com.jgl.bovinishell.ui.FarLeftBarPanel farLeft = (com.jgl.bovinishell.ui.FarLeftBarPanel) farLeftField.get(mw);

                    Field farRightField = com.jgl.bovinishell.ui.MainWindow.class.getDeclaredField("farRightBarPanel");
                    farRightField.setAccessible(true);
                    com.jgl.bovinishell.ui.FarRightBarPanel farRight = (com.jgl.bovinishell.ui.FarRightBarPanel) farRightField.get(mw);

                    Field explorerField = com.jgl.bovinishell.ui.MainWindow.class.getDeclaredField("explorerPanel");
                    explorerField.setAccessible(true);
                    com.jgl.bovinishell.ui.ExplorerPanel explorer = (com.jgl.bovinishell.ui.ExplorerPanel) explorerField.get(mw);

                    Point expLoc1 = SwingUtilities.convertPoint(explorer.getParent(), explorer.getLocation(), mw);
                    Field explorerIconField = FarLeftBarPanel.class.getDeclaredField("explorerIcon");
                    explorerIconField.setAccessible(true);
                    Component explorerIcon = (Component) explorerIconField.get(farLeft);
                    Point iconLoc1 = SwingUtilities.convertPoint(explorerIcon.getParent(), explorerIcon.getLocation(), mw);

                    Field sysInfoIconField = FarRightBarPanel.class.getDeclaredField("sysInfoIcon");
                    sysInfoIconField.setAccessible(true);
                    Component sysInfoIcon = (Component) sysInfoIconField.get(farRight);
                    Point sysInfoLoc1 = SwingUtilities.convertPoint(sysInfoIcon.getParent(), sysInfoIcon.getLocation(), mw);

                    System.out.println("=== Single folder: ExplorerPanel onWindow: " + expLoc1 + ", ExplorerIcon: " + iconLoc1 + ", SysInfoIcon: " + sysInfoLoc1);
                    assertEquals(expLoc1.y, iconLoc1.y, "单项目收起标签栏模式下，左侧图标顶部阴影应与主工作区卡片在同一水平线上");
                    assertEquals(expLoc1.y, sysInfoLoc1.y, "单项目收起标签栏模式下，右侧图标顶部阴影应与主工作区卡片在同一水平线上");

                    Field tacField = MainWindow.class.getDeclaredField("terminalAreaController");
                    tacField.setAccessible(true);
                    TerminalAreaController tac = (TerminalAreaController) tacField.get(mw);
                    tac.getModel().getOpenedFolders().clear();
                    tac.getModel().getOpenedFolders().add("Folder1");
                    tac.getModel().getOpenedFolders().add("Folder2");

                    Field projBarField = MainWindow.class.getDeclaredField("projectTabBarPanel");
                    projBarField.setAccessible(true);
                    ProjectTabBarPanel ptb = (ProjectTabBarPanel) projBarField.get(mw);
                    ptb.refreshProjectTabs();
                    mw.validate();

                    Point expLoc2 = SwingUtilities.convertPoint(explorer.getParent(), explorer.getLocation(), mw);
                    Point iconLoc2 = SwingUtilities.convertPoint(explorerIcon.getParent(), explorerIcon.getLocation(), mw);
                    Point sysInfoLoc2 = SwingUtilities.convertPoint(sysInfoIcon.getParent(), sysInfoIcon.getLocation(), mw);

                    System.out.println("=== Multiple folders: ExplorerPanel onWindow: " + expLoc2 + ", ExplorerIcon: " + iconLoc2 + ", SysInfoIcon: " + sysInfoLoc2);
                    assertEquals(expLoc2.y, iconLoc2.y, "多项目标签栏模式下，左侧图标顶部阴影应与主工作区卡片在同一水平线上");
                    assertEquals(expLoc2.y, sysInfoLoc2.y, "多项目标签栏模式下，右侧图标顶部阴影应与主工作区卡片在同一水平线上");

                    mw.dispose();
                } catch (Throwable t) {
                    error[0] = t;
                }
            });
            if (error[0] != null) {
                if (error[0] instanceof Exception e) throw e;
                if (error[0] instanceof Error e) throw e;
                throw new RuntimeException(error[0]);
            }
        } finally {
            if (origConfig != null) {
                origConfig.setRestoreActiveSessions(origRestore);
                configRepo.saveConfig(origConfig);
            }
            com.jgl.bovinishell.core.AppContext.shutdown();
        }
    }
}
