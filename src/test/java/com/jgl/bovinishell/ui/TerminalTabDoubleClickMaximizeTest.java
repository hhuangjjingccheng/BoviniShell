package com.jgl.bovinishell.ui;

import com.formdev.flatlaf.themes.FlatMacDarkLaf;
import com.jgl.bovinishell.config.SessionConfig;
import com.jgl.bovinishell.core.EventBusManager;
import com.jgl.bovinishell.core.event.ToggleTerminalMaximizeEvent;
import com.jgl.bovinishell.model.TerminalTab;
import com.jgl.bovinishell.ui.components.TerminalTileCard;
import com.jgl.bovinishell.utils.ThemeUtils;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import javax.swing.*;
import java.awt.*;
import java.awt.event.MouseEvent;
import java.awt.event.MouseListener;
import java.lang.reflect.Field;
import java.util.concurrent.atomic.AtomicInteger;

import static org.junit.jupiter.api.Assertions.*;

@DisplayName("双击 SSH 标签及标签栏区域切换终端区最大化与工具窗口恢复测试")
class TerminalTabDoubleClickMaximizeTest {

    @BeforeAll
    static void initLaf() {
        System.setProperty("java.awt.headless", "true");
        try {
            FlatMacDarkLaf.setup();
        } catch (Throwable ignored) {
        }
    }

    @Test
    @DisplayName("验证 ToolWindowManager 隐藏全部左/右/下工具窗口并记忆恢复，且兼容手动重开后再隐藏")
    void testToolWindowManagerToggleMaximizeAndRestore() {
        JPanel leftAnchor = new JPanel(new BorderLayout());
        JPanel rightAnchor = new JPanel(new BorderLayout());
        JPanel bottomAnchor = new JPanel(new BorderLayout());
        JPanel centerPanel = new JPanel(new BorderLayout());

        JSplitPane mainSplit = new JSplitPane(JSplitPane.HORIZONTAL_SPLIT, leftAnchor, centerPanel);
        JSplitPane horizSplit = new JSplitPane(JSplitPane.HORIZONTAL_SPLIT, mainSplit, rightAnchor);
        JSplitPane verticalSplit = new JSplitPane(JSplitPane.VERTICAL_SPLIT, horizSplit, bottomAnchor);
        verticalSplit.setSize(1280, 800);
        horizSplit.setSize(1280, 560);
        mainSplit.setSize(1020, 560);

        ToolWindowManager twm = new ToolWindowManager(mainSplit, horizSplit, verticalSplit,
                leftAnchor, rightAnchor, bottomAnchor);
        twm.registerToolWindow("Explorer", "left", new JPanel());
        twm.registerToolWindow("KeyManager", "right", new JPanel());
        twm.registerToolWindow("Sftp", "bottom", new JPanel());

        // 1. 模拟图一：左、右、下三个工具窗口均处于打开状态
        twm.showLeft("Explorer");
        twm.showRight("KeyManager");
        twm.showBottom("Sftp");
        assertEquals("Explorer", twm.getActiveLeftWindow());
        assertEquals("KeyManager", twm.getActiveRightWindow());
        assertEquals("Sftp", twm.getActiveBottomWindow());
        assertTrue(twm.hasAnyVisibleToolWindow());

        // 2. 第一次双击 -> 进入图二沉浸最大化态，所有外围工具窗口全部收起
        assertTrue(twm.toggleMaximizeTerminalArea(), "存在已展开窗口时应进入最大化态");
        assertNull(twm.getActiveLeftWindow(), "左侧工具窗口应已隐藏");
        assertNull(twm.getActiveRightWindow(), "右侧工具窗口应已隐藏");
        assertNull(twm.getActiveBottomWindow(), "底部工具窗口应已隐藏");
        assertFalse(leftAnchor.isVisible());
        assertFalse(rightAnchor.isVisible());
        assertFalse(bottomAnchor.isVisible());
        assertFalse(twm.hasAnyVisibleToolWindow());

        // 3. 第二次双击 -> 按原快照完整恢复左、右、下三个工具窗口
        assertFalse(twm.toggleMaximizeTerminalArea(), "全部收起态下再次切换应恢复工具窗口");
        assertEquals("Explorer", twm.getActiveLeftWindow(), "左侧 Explorer 应恢复");
        assertEquals("KeyManager", twm.getActiveRightWindow(), "右侧 KeyManager 应恢复");
        assertEquals("Sftp", twm.getActiveBottomWindow(), "底部 Sftp 应恢复");
        assertTrue(leftAnchor.isVisible());
        assertTrue(rightAnchor.isVisible());
        assertTrue(bottomAnchor.isVisible());

        // 4. 最大化后若用户手动打开右侧面板，再次双击应先收起（更新快照为仅右侧），再双击只恢复右侧
        assertTrue(twm.toggleMaximizeTerminalArea());
        twm.showRight("KeyManager");
        assertTrue(twm.toggleMaximizeTerminalArea(), "手动打开右侧面板后双击应再次全部收起");
        assertNull(twm.getActiveRightWindow());

        assertFalse(twm.toggleMaximizeTerminalArea());
        assertNull(twm.getActiveLeftWindow());
        assertEquals("KeyManager", twm.getActiveRightWindow(), "应恢复最新一次收起前的右侧窗口快照");
        assertNull(twm.getActiveBottomWindow());
    }

    @Test
    @DisplayName("验证双击任意 SSH 标签触发 ToggleTerminalMaximizeEvent，双击关闭按钮不误触")
    void testDoubleClickOnTerminalTabTriggersMaximizeAndCloseLabelDoesNot() throws Exception {
        AtomicInteger eventCount = new AtomicInteger(0);
        Object owner = new Object();
        EventBusManager.subscribeWeak(owner, ToggleTerminalMaximizeEvent.class,
                e -> eventCount.incrementAndGet(), EventBusManager.ThreadMode.BACKGROUND);

        SessionConfig cfg = new SessionConfig();
        cfg.setName("47.116.42.175");
        TerminalTab tab = new TerminalTab(1, "47.116.42.175", cfg, null);
        JComponent tabComp = tab.getTabComponent();
        tabComp.setSize(160, 26);
        tabComp.doLayout();

        // 1. 双击标签组件本身
        MouseEvent doubleClickOnTab = new MouseEvent(tabComp, MouseEvent.MOUSE_PRESSED,
                System.currentTimeMillis(), MouseEvent.BUTTON1_DOWN_MASK, 40, 12, 2, false, MouseEvent.BUTTON1);
        dispatchMousePressed(tabComp, doubleClickOnTab);
        assertEquals(1, eventCount.get(), "双击 SSH 标签应发布 ToggleTerminalMaximizeEvent");

        // 2. 单击标签不应触发最大化
        MouseEvent singleClickOnTab = new MouseEvent(tabComp, MouseEvent.MOUSE_PRESSED,
                System.currentTimeMillis(), MouseEvent.BUTTON1_DOWN_MASK, 40, 12, 1, false, MouseEvent.BUTTON1);
        dispatchMousePressed(tabComp, singleClickOnTab);
        assertEquals(1, eventCount.get(), "单击 SSH 标签不应触发最大化");

        // 3. 双击标签上的关闭按钮 X 不应误触最大化
        Field closeField = tabComp.getClass().getDeclaredField("closeLabel");
        closeField.setAccessible(true);
        JComponent closeLabel = (JComponent) closeField.get(tabComp);
        MouseEvent doubleClickOnClose = new MouseEvent(closeLabel, MouseEvent.MOUSE_PRESSED,
                System.currentTimeMillis(), MouseEvent.BUTTON1_DOWN_MASK, 4, 4, 2, false, MouseEvent.BUTTON1);
        dispatchMousePressed(closeLabel, doubleClickOnClose);
        assertEquals(1, eventCount.get(), "双击关闭按钮不应触发最大化");

        assertNotNull(owner);
    }

    @Test
    @DisplayName("验证双击标签栏空白区域触发最大化，双击终端正文区不触发")
    void testDoubleClickOnTabStripEmptyArea() {
        AtomicInteger eventCount = new AtomicInteger(0);
        Object owner = new Object();
        EventBusManager.subscribeWeak(owner, ToggleTerminalMaximizeEvent.class,
                e -> eventCount.incrementAndGet(), EventBusManager.ThreadMode.BACKGROUND);

        TerminalAreaController controller = new TerminalAreaController(null);
        JTabbedPane tabbedPane = controller.getTerminalTabbedPane();
        tabbedPane.addTab("47.116.42.175", new JPanel());
        tabbedPane.setSize(800, 500);
        tabbedPane.doLayout();

        int headerH = ThemeUtils.getHeaderHeight();

        // 1. 双击标签栏空白区域（y 在顶栏高度以内）应触发最大化
        MouseEvent doubleClickStrip = new MouseEvent(tabbedPane, MouseEvent.MOUSE_PRESSED,
                System.currentTimeMillis(), MouseEvent.BUTTON1_DOWN_MASK, 500, Math.max(4, headerH / 2), 2, false, MouseEvent.BUTTON1);
        dispatchMousePressed(tabbedPane, doubleClickStrip);
        assertEquals(1, eventCount.get(), "双击 SSH 标签所在的顶栏空白区域应触发 ToggleTerminalMaximizeEvent");

        // 2. 双击终端正文区域（y > headerH）不得误触最大化
        MouseEvent doubleClickBody = new MouseEvent(tabbedPane, MouseEvent.MOUSE_PRESSED,
                System.currentTimeMillis(), MouseEvent.BUTTON1_DOWN_MASK, 500, headerH + 80, 2, false, MouseEvent.BUTTON1);
        dispatchMousePressed(tabbedPane, doubleClickBody);
        assertEquals(1, eventCount.get(), "双击终端正文区域不应触发标签栏最大化");

        assertNotNull(owner);
    }

    @Test
    @DisplayName("验证平铺模式下双击卡片顶栏标签区域同样触发最大化")
    void testDoubleClickOnTiledCardHeader() throws Exception {
        AtomicInteger eventCount = new AtomicInteger(0);
        Object owner = new Object();
        EventBusManager.subscribeWeak(owner, ToggleTerminalMaximizeEvent.class,
                e -> eventCount.incrementAndGet(), EventBusManager.ThreadMode.BACKGROUND);

        SessionConfig cfg = new SessionConfig();
        cfg.setName("47.116.42.175");
        TerminalTab tab = new TerminalTab(1, "47.116.42.175", cfg, null);
        TerminalTileCard card = new TerminalTileCard(tab, null, null, null);

        Field headerField = TerminalTileCard.class.getDeclaredField("headerPanel");
        headerField.setAccessible(true);
        JPanel headerPanel = (JPanel) headerField.get(card);

        MouseEvent doubleClickHeader = new MouseEvent(headerPanel, MouseEvent.MOUSE_PRESSED,
                System.currentTimeMillis(), MouseEvent.BUTTON1_DOWN_MASK, 80, 12, 2, false, MouseEvent.BUTTON1);
        dispatchMousePressed(headerPanel, doubleClickHeader);
        assertEquals(1, eventCount.get(), "平铺模式下双击卡片顶栏应触发 ToggleTerminalMaximizeEvent");

        assertNotNull(owner);
    }

    private static void dispatchMousePressed(Component target, MouseEvent event) {
        for (MouseListener l : target.getMouseListeners()) {
            l.mousePressed(event);
        }
    }
}
