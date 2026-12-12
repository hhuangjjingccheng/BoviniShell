package com.jgl.bovinishell.ui;

import com.formdev.flatlaf.themes.FlatMacDarkLaf;
import com.jediterm.core.util.TermSize;
import com.jediterm.terminal.TtyConnector;
import com.jgl.bovinishell.config.AppConstants;
import com.jgl.bovinishell.config.I18nKeys;
import com.jgl.bovinishell.config.SessionConfig;
import com.jgl.bovinishell.connection.ConnectionManager;
import com.jgl.bovinishell.core.event.SendCommandEvent;
import com.jgl.bovinishell.model.TerminalModel;
import com.jgl.bovinishell.model.TerminalTab;
import com.jgl.bovinishell.utils.I18nUtils;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import javax.swing.JCheckBox;
import javax.swing.JMenuItem;
import javax.swing.JPopupMenu;
import javax.swing.JTabbedPane;
import javax.swing.SwingUtilities;
import java.awt.Component;
import java.awt.Container;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.concurrent.atomic.AtomicInteger;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * 平铺多终端实时键盘广播与断线一键原地重连单元测试。
 *
 * @author BoviniShell
 */
class LiveBroadcastAndReconnectTest {

    @BeforeAll
    static void setUpLaf() {
        try {
            FlatMacDarkLaf.setup();
        } catch (Throwable ignored) {
        }
    }

    @Test
    @DisplayName("验证多终端实时键盘广播：开启后在 EDT 输入的字节流同步分发至同文件夹其余活动终端且不触发递归")
    void testLiveKeyboardBroadcastAcrossMultipleTerminals() throws Exception {
        TerminalModel model = new TerminalModel();
        model.setCurrentFolder(AppConstants.DEFAULT_FOLDER);
        JTabbedPane tabbedPane = new JTabbedPane();
        ConnectionManager connectionManager = new ConnectionManager(Collections.emptySet());
        TerminalSessionManager sessionManager = new TerminalSessionManager(model, tabbedPane, null, connectionManager);

        SessionConfig cfg1 = new SessionConfig();
        cfg1.setName("Node-01");
        cfg1.setHost("10.0.0.1");
        SessionConfig cfg2 = new SessionConfig();
        cfg2.setName("Node-02");
        cfg2.setHost("10.0.0.2");

        RecordingTtyConnector conn1 = new RecordingTtyConnector(true);
        RecordingTtyConnector conn2 = new RecordingTtyConnector(true);

        SwingTerminalPanel panel1 = new SwingTerminalPanel(cfg1, null, conn1);
        SwingTerminalPanel panel2 = new SwingTerminalPanel(cfg2, null, conn2);

        TerminalTab tab1 = new TerminalTab(1, "Node-01", cfg1, panel1);
        TerminalTab tab2 = new TerminalTab(2, "Node-02", cfg2, panel2);

        panel1.setRawInputBroadcastListener(bytes -> sessionManager.broadcastRawInputFrom(tab1, bytes));
        panel2.setRawInputBroadcastListener(bytes -> sessionManager.broadcastRawInputFrom(tab2, bytes));

        List<TerminalTab> folderTabs = new ArrayList<>();
        folderTabs.add(tab1);
        folderTabs.add(tab2);
        model.getFolderTabsMap().put(AppConstants.DEFAULT_FOLDER, folderTabs);

        try {
            // 1. 默认未开启广播时，EDT 键入仅写入当前终端
            assertFalse(sessionManager.isKeyboardBroadcastEnabled(), "默认键盘广播应处于关闭状态");
            SwingUtilities.invokeAndWait(() -> {
                try {
                    panel1.getTerminalWidget().getTtyConnector().write("ls -la\r");
                } catch (IOException e) {
                    throw new RuntimeException(e);
                }
            });
            assertEquals("ls -la\r", conn1.getRecordedText());
            assertEquals("", conn2.getRecordedText(), "广播关闭时兄弟终端不应收到输入");

            conn1.reset();
            conn2.reset();

            // 2. 开启实时键盘广播后，在 panel1 (EDT) 输入的内容应同步广播至 panel2，且不产生无限递归
            sessionManager.setKeyboardBroadcastEnabled(true);
            assertTrue(sessionManager.isKeyboardBroadcastEnabled());

            SwingUtilities.invokeAndWait(() -> {
                try {
                    panel1.getTerminalWidget().getTtyConnector().write("uptime\r");
                } catch (IOException e) {
                    throw new RuntimeException(e);
                }
            });

            assertEquals("uptime\r", conn1.getRecordedText(), "源终端应仅写入一次");
            assertEquals("uptime\r", conn2.getRecordedText(), "兄弟终端应实时同步收到完全一致的字节流");
        } finally {
            panel1.close();
            panel2.close();
        }
    }

    @Test
    @DisplayName("验证断线后原地一键重连状态与防抖机制")
    void testInPlaceReconnectOnDisconnectedTerminal() throws Exception {
        SessionConfig cfg = new SessionConfig();
        cfg.setName("Prod-DB");
        cfg.setHost("10.0.0.99");

        RecordingTtyConnector disconnectedConnector = new RecordingTtyConnector(false);
        SwingTerminalPanel panel = new SwingTerminalPanel(cfg, null, disconnectedConnector);

        AtomicInteger reconnectCallCount = new AtomicInteger(0);
        panel.setOnReconnectRequested(reconnectCallCount::incrementAndGet);

        try {
            assertFalse(panel.isConnected(), "底层 TtyConnector 断开时 isConnected() 应为 false");
            assertFalse(panel.isReconnecting(), "初始不应处于重连中状态");

            // 触发原地重连
            panel.requestInPlaceReconnect();
            assertTrue(panel.isReconnecting(), "触发原地重连后应标记为 reconnecting");
            assertEquals(1, reconnectCallCount.get(), "重连回调应被精确调用 1 次");

            // 重连进行中再次点击或按键应防抖忽略
            panel.requestInPlaceReconnect();
            assertEquals(1, reconnectCallCount.get(), "重连进行中重复触发应被防抖拦截");

            // 重置重连状态后允许再次触发
            panel.setReconnecting(false);
            assertFalse(panel.isReconnecting());
            panel.requestInPlaceReconnect();
            assertEquals(2, reconnectCallCount.get(), "重置状态后应允许再次触发重连");
        } finally {
            panel.close();
        }
    }

    @Test
    @DisplayName("验证 SwingTerminalPanel 全景录像：启动录制即捕获屏幕快照，输入指令自动记入事件帧")
    void testTerminalPanelStartRecordingCapturesScreenAndInput() throws Exception {
        SessionConfig cfg = new SessionConfig();
        cfg.setName("47.99.33.228");
        cfg.setHost("47.99.33.228");
        RecordingTtyConnector conn = new RecordingTtyConnector(true);

        SwingTerminalPanel panel = new SwingTerminalPanel(cfg, null, conn);
        try {
            assertFalse(panel.isRecording());
            java.nio.file.Path recPath = panel.startRecording();
            assertNotNull(recPath);
            assertTrue(panel.isRecording());

            // 模拟用户在终端输入命令
            panel.getTerminalWidget().getTtyConnector().write("whoami\r");

            // 停止录像
            java.nio.file.Path saved = panel.stopRecording();
            assertNotNull(saved);
            assertFalse(panel.isRecording());

            // 验证生成的 .cast 文件
            assertTrue(java.nio.file.Files.exists(saved));
            try (com.jgl.bovinishell.recording.SessionCastPlayer player = new com.jgl.bovinishell.recording.SessionCastPlayer(saved)) {
                // 至少录入 1 帧输入事件
                assertFalse(player.getEvents().isEmpty(), "录像文件不应为 0 帧");
                boolean hasInputEvent = player.getEvents().stream()
                        .anyMatch(e -> com.jgl.bovinishell.recording.SessionCastEvent.TYPE_INPUT.equals(e.type()));
                assertTrue(hasInputEvent, "应包含用户键盘输入事件帧");
            }
        } finally {
            panel.close();
        }
    }

    @Test
    @DisplayName("验证终端底栏广播按钮支持三级模式与多选已打开项目（实时键盘输入与底栏命令同步生效）")
    void testTerminalBroadcastButtonMultiProjectSelectionAndRouting() throws Exception {
        TerminalAreaController controller = new TerminalAreaController(null);
        TerminalModel model = controller.getModel();
        TerminalSessionManager sessionManager = controller.getSessionManager();

        model.openFolder("和亿");
        model.openFolder("大放厥词成");

        SessionConfig cfgDefault = new SessionConfig();
        cfgDefault.setName("Default-01");
        cfgDefault.setHost("192.0.2.11");
        cfgDefault.setFolderName(AppConstants.DEFAULT_FOLDER);

        SessionConfig cfgHeYi = new SessionConfig();
        cfgHeYi.setName("HeYi-01");
        cfgHeYi.setHost("192.0.2.12");
        cfgHeYi.setFolderName("和亿");

        SessionConfig cfgOther = new SessionConfig();
        cfgOther.setName("Other-01");
        cfgOther.setHost("192.0.2.13");
        cfgOther.setFolderName("大放厥词成");

        RecordingTtyConnector connDefault = new RecordingTtyConnector(true);
        RecordingTtyConnector connHeYi = new RecordingTtyConnector(true);
        RecordingTtyConnector connOther = new RecordingTtyConnector(true);

        SwingTerminalPanel panelDefault = new SwingTerminalPanel(cfgDefault, null, connDefault);
        SwingTerminalPanel panelHeYi = new SwingTerminalPanel(cfgHeYi, null, connHeYi);
        SwingTerminalPanel panelOther = new SwingTerminalPanel(cfgOther, null, connOther);

        TerminalTab tabDefault = new TerminalTab(1, "Default-01", cfgDefault, panelDefault);
        TerminalTab tabHeYi = new TerminalTab(1, "HeYi-01", cfgHeYi, panelHeYi);
        TerminalTab tabOther = new TerminalTab(1, "Other-01", cfgOther, panelOther);

        panelDefault.setRawInputBroadcastListener(bytes -> sessionManager.broadcastRawInputFrom(tabDefault, bytes));
        panelHeYi.setRawInputBroadcastListener(bytes -> sessionManager.broadcastRawInputFrom(tabHeYi, bytes));
        panelOther.setRawInputBroadcastListener(bytes -> sessionManager.broadcastRawInputFrom(tabOther, bytes));

        model.addTabToFolder(AppConstants.DEFAULT_FOLDER, tabDefault);
        model.addTabToFolder("和亿", tabHeYi);
        model.addTabToFolder("大放厥词成", tabOther);

        try {
            // 1. 构建终端底栏广播菜单并验证 3 个已打开项目复选框
            JPopupMenu popup = controller.buildBroadcastTargetPopupMenu();
            List<JCheckBox> checkBoxes = collectFolderCheckBoxes(popup);
            assertEquals(3, checkBoxes.size(), "终端广播菜单应列出全部 3 个已打开项目");

            // 2. 勾选「default」与「和亿」，不勾选「大放厥词成」
            for (JCheckBox cb : checkBoxes) {
                String folder = (String) cb.getClientProperty("folderName");
                if (AppConstants.DEFAULT_FOLDER.equals(folder) || "和亿".equals(folder)) {
                    cb.doClick();
                }
            }
            assertEquals(SendCommandEvent.Target.FOLDER_SESSIONS, sessionManager.getBroadcastTarget());
            assertEquals(List.of(AppConstants.DEFAULT_FOLDER, "和亿"),
                    sessionManager.getSelectedOpenedBroadcastFolders());
            assertTrue(sessionManager.isKeyboardBroadcastEnabled());
            assertEquals(I18nUtils.getString(I18nKeys.TERMINAL_BROADCAST_BTN_PROJECTS_COUNT, 2),
                    controller.getBroadcastBtn().getText());

            // 3. 在 default 终端实时键入应同步广播至「和亿」，而不影响未勾选的「大放厥词成」
            SwingUtilities.invokeAndWait(() -> {
                try {
                    panelDefault.getTerminalWidget().getTtyConnector().write("whoami\r");
                } catch (IOException e) {
                    throw new RuntimeException(e);
                }
            });
            assertEquals("whoami\r", connDefault.getRecordedText(), "源终端应写入一次");
            assertEquals("whoami\r", connHeYi.getRecordedText(), "已勾选项目「和亿」应收到实时广播");
            assertEquals("", connOther.getRecordedText(), "未勾选项目「大放厥词成」不应收到实时广播");

            connDefault.reset();
            connHeYi.reset();
            connOther.reset();

            // 4. 底部命令栏回车发送应仅路由到已勾选的「default」与「和亿」
            controller.getCommandInputField().setText("hostname");
            controller.sendCurrentCommand();
            assertTrue(connDefault.getRecordedText().contains("hostname"), "已勾选项目 default 应收到命令栏命令");
            assertTrue(connHeYi.getRecordedText().contains("hostname"), "已勾选项目 和亿 应收到命令栏命令");
            assertEquals("", connOther.getRecordedText(), "未勾选项目 大放厥词成 不应收到命令栏命令");

            // 5. 关闭已选项目「和亿」后自动裁剪选中集并更新按钮计数
            model.closeFolder("和亿");
            controller.syncBroadcastTargetState();
            assertEquals(List.of(AppConstants.DEFAULT_FOLDER), sessionManager.getSelectedOpenedBroadcastFolders());
            assertEquals(I18nUtils.getString(I18nKeys.TERMINAL_BROADCAST_BTN_PROJECTS_COUNT, 1),
                    controller.getBroadcastBtn().getText());
        } finally {
            panelDefault.close();
            panelHeYi.close();
            panelOther.close();
        }
    }

    @Test
    @DisplayName("验证终端底栏「选项」菜单已移除冗余的「多终端实时键盘广播」条目")
    void testTerminalOptionsMenuRemovesLegacyKeyboardBroadcastItem() {
        TerminalAreaController controller = new TerminalAreaController(null);
        JPopupMenu optionsMenu = controller.buildTerminalOptionsPopupMenu();
        for (Component comp : optionsMenu.getComponents()) {
            if (comp instanceof JMenuItem item) {
                String text = item.getText() != null ? item.getText() : "";
                assertFalse(text.contains("多终端实时键盘广播") || text.contains("Live Multi-Terminal Keyboard Broadcast"),
                        "选项菜单中不应再保留多终端实时键盘广播条目，实际出现: " + text);
            }
        }
    }

    private static List<JCheckBox> collectFolderCheckBoxes(Container root) {
        List<JCheckBox> result = new ArrayList<>();
        for (Component comp : root.getComponents()) {
            if (comp instanceof JCheckBox cb && cb.getClientProperty("folderName") != null) {
                result.add(cb);
            } else if (comp instanceof Container child) {
                result.addAll(collectFolderCheckBoxes(child));
            }
        }
        return result;
    }

    /**
     * 用于测试字节流写入与连接状态的内存型 TtyConnector。
     */
    private static class RecordingTtyConnector implements TtyConnector {
        private final ByteArrayOutputStream buffer = new ByteArrayOutputStream();
        private volatile boolean connected;

        RecordingTtyConnector(boolean connected) {
            this.connected = connected;
        }

        @Override
        public void close() {
            this.connected = false;
        }

        @Override
        public String getName() {
            return "RecordingTty";
        }

        @Override
        public int read(char[] buf, int offset, int length) throws IOException {
            try {
                Thread.sleep(200);
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
                return -1;
            }
            return 0;
        }

        @Override
        public synchronized void write(byte[] bytes) throws IOException {
            buffer.write(bytes);
        }

        @Override
        public synchronized void write(String string) throws IOException {
            buffer.write(string.getBytes(StandardCharsets.UTF_8));
        }

        @Override
        public boolean isConnected() {
            return connected;
        }

        @Override
        public void resize(TermSize termSize) {
        }

        @Override
        public int waitFor() {
            return 0;
        }

        @Override
        public boolean ready() {
            return false;
        }

        synchronized String getRecordedText() {
            return buffer.toString(StandardCharsets.UTF_8);
        }

        synchronized void reset() {
            buffer.reset();
        }
    }
}
