package com.jgl.bovinishell.ui;

import com.jediterm.terminal.TtyConnector;
import com.jediterm.terminal.ui.JediTermSearchComponent;
import com.jediterm.terminal.ui.JediTermWidget;
import com.jediterm.terminal.ui.TerminalAction;
import com.jgl.bovinishell.config.SessionConfig;
import com.jgl.bovinishell.model.TerminalTab;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import javax.swing.SwingUtilities;
import java.awt.Component;
import java.awt.Container;
import java.awt.GraphicsEnvironment;
import java.io.IOException;
import java.util.List;
import java.util.concurrent.atomic.AtomicInteger;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * 验证终端右键菜单的 Find 动作不再弹出 JediTerm 原生内置搜索条，
 * 而是统一路由至 BoviniShell 顶部悬浮搜索栏 (searchOverlay)。
 */
public class TerminalFindActionRoutingTest {

    @Test
    @DisplayName("验证 JediTermWidget 的右键 Find 动作触发外部回调且绝不创建原生搜索组件")
    void testContextMenuFindDelegatesToCallbackWithoutNativeSearchBar() throws Exception {
        SwingTerminalPanel termPanel = new SwingTerminalPanel(createSession("10.0.0.1"), null, new DummyTtyConnector());
        JediTermWidget widget = termPanel.getTerminalWidget();
        assertNotNull(widget);

        AtomicInteger findInvocations = new AtomicInteger(0);
        termPanel.setOnFindRequested(findInvocations::incrementAndGet);

        List<TerminalAction> actions = widget.getActions();
        TerminalAction findAction = actions.stream()
                .filter(a -> "Find".equals(a.getName()))
                .findFirst()
                .orElse(null);
        assertNotNull(findAction, "终端右键菜单应保留 Find 入口");

        Runnable invokeAction = () -> assertTrue(findAction.actionPerformed(null));
        if (SwingUtilities.isEventDispatchThread()) {
            invokeAction.run();
        } else {
            SwingUtilities.invokeAndWait(invokeAction);
        }

        assertEquals(1, findInvocations.get(), "点击右键 Find 应回调自定义悬浮搜索入口");
        assertFalse(containsNativeSearchComponent(widget),
                "绝不应在 JediTermWidget 内创建原生 JediTermSearchComponent 搜索条");
    }

    @Test
    @DisplayName("验证在 MainWindow 中点击终端右键 Find 会直接唤起顶部悬浮搜索栏且不会叠加原生搜索条")
    void testContextMenuFindOpensFloatingSearchOverlayInMainWindow() throws Exception {
        if (GraphicsEnvironment.isHeadless()) {
            return;
        }

        MainWindow window = new MainWindow();
        try {
            TerminalAreaController tac = window.getTerminalAreaController();
            SwingTerminalPanel termPanel = new SwingTerminalPanel(createSession("10.0.0.2"), null, new DummyTtyConnector());

            String activeFolder = tac.getModel().getCurrentFolder();
            TerminalTab tab = new TerminalTab(1, "demo-srv", createSession("10.0.0.2"), termPanel);
            tac.getSessionManager().insertTabToUI(activeFolder, tab, 0);
            tac.getTerminalTabbedPane().setSelectedIndex(0);

            assertFalse(tac.isSearchOverlayVisible(), "初始状态下悬浮搜索栏应处于隐藏状态");

            JediTermWidget widget = termPanel.getTerminalWidget();
            TerminalAction findAction = widget.getActions().stream()
                    .filter(a -> "Find".equals(a.getName()))
                    .findFirst()
                    .orElseThrow();

            // 第一次触发右键 Find：打开悬浮搜索栏
            SwingUtilities.invokeAndWait(() -> assertTrue(findAction.actionPerformed(null)));
            assertTrue(tac.isSearchOverlayVisible(), "触发右键 Find 后应打开悬浮搜索栏");
            assertFalse(containsNativeSearchComponent(widget), "不得同时出现 JediTerm 原生搜索条");

            // 再次触发右键 Find：保持悬浮搜索栏打开而不是误关闭
            SwingUtilities.invokeAndWait(() -> assertTrue(findAction.actionPerformed(null)));
            assertTrue(tac.isSearchOverlayVisible(), "悬浮搜索栏已打开时再次点击右键 Find 应保持打开并聚焦");
        } finally {
            window.dispose();
        }
    }

    private static boolean containsNativeSearchComponent(Container root) {
        if (root == null) {
            return false;
        }
        for (Component c : root.getComponents()) {
            if (c instanceof JediTermSearchComponent
                    || c.getClass().getName().contains("SearchComponent")) {
                return true;
            }
            if (c instanceof Container child && containsNativeSearchComponent(child)) {
                return true;
            }
        }
        return false;
    }

    private static SessionConfig createSession(String host) {
        SessionConfig cfg = new SessionConfig();
        cfg.setName("Demo-" + host);
        cfg.setHost(host);
        cfg.setPort(22);
        cfg.setUsername("root");
        return cfg;
    }

    private static final class DummyTtyConnector implements TtyConnector {
        private volatile boolean connected = true;

        @Override
        public int read(char[] buf, int offset, int length) throws IOException {
            try {
                Thread.sleep(50);
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
            }
            return 0;
        }

        @Override
        public void write(byte[] bytes) {
        }

        @Override
        public void write(String string) {
        }

        @Override
        public boolean isConnected() {
            return connected;
        }

        @Override
        public int waitFor() {
            return 0;
        }

        @Override
        public boolean ready() {
            return false;
        }

        @Override
        public String getName() {
            return "dummy";
        }

        @Override
        public void close() {
            connected = false;
        }
    }
}
