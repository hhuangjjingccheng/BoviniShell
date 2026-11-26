package com.jgl.bovinishell.ui;

import com.formdev.flatlaf.FlatDarkLaf;
import com.jgl.bovinishell.config.AppIcons;
import com.jgl.bovinishell.core.EventBusManager;
import com.jgl.bovinishell.core.event.OpenSessionEvent;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import javax.swing.*;
import java.awt.*;
import java.lang.reflect.Field;
import java.util.concurrent.atomic.AtomicReference;

import static org.junit.jupiter.api.Assertions.*;

class TopBarAndNavigationIconsTest {

    @BeforeAll
    static void setUpAll() {
        System.setProperty("java.awt.headless", "true");
        try {
            FlatDarkLaf.setup();
        } catch (Throwable ignored) {
        }
    }

    @Test
    @DisplayName("验证 AppIcons.SHELL_SOLID 资源定义及 SVG 图标正常加载")
    void testShellSolidIconAvailability() {
        assertEquals("shell-solid.svg", AppIcons.SHELL_SOLID.getFileName());
        Icon icon = AppIcons.SHELL_SOLID.get(AppIcons.SIZE_LARGE);
        assertNotNull(icon, "SHELL_SOLID 大图标应正常创建");
        assertEquals(AppIcons.SIZE_LARGE, icon.getIconWidth());
        assertEquals(AppIcons.SIZE_LARGE, icon.getIconHeight());
    }

    @Test
    @DisplayName("验证 FarLeftBarPanel 命令编辑器按钮已使用 AppIcons.SHELL_SOLID")
    void testCommandEditorUsesShellSolidIcon() throws Exception {
        FarLeftBarPanel farLeftBar = new FarLeftBarPanel();
        Field cmdIconField = FarLeftBarPanel.class.getDeclaredField("cmdIcon");
        cmdIconField.setAccessible(true);
        JButton cmdIcon = (JButton) cmdIconField.get(farLeftBar);

        assertNotNull(cmdIcon, "命令编辑器导航按钮不应为空");
        assertNotNull(cmdIcon.getIcon(), "命令编辑器图标应已被设置");
        assertEquals(20, cmdIcon.getIcon().getIconWidth(), "应采用 SIZE_LARGE (20px) 尺寸");
    }

    @Test
    @DisplayName("验证 FarLeftBarPanel 左下角图标排列顺序为：SFTP文件传输、命令编辑器、Git")
    void testFarLeftBottomIconsOrder() {
        FarLeftBarPanel farLeftBar = new FarLeftBarPanel();
        JButton sftpIcon = farLeftBar.getSftpIcon();
        JButton cmdIcon = farLeftBar.getCmdIcon();
        JButton gitLogIcon = farLeftBar.getGitLogIcon();

        Container bottomGroup = sftpIcon.getParent();
        assertNotNull(bottomGroup);
        assertSame(bottomGroup, cmdIcon.getParent());
        assertSame(bottomGroup, gitLogIcon.getParent());

        GridBagLayout layout = (GridBagLayout) bottomGroup.getLayout();
        GridBagConstraints sftpGbc = layout.getConstraints(sftpIcon);
        GridBagConstraints cmdGbc = layout.getConstraints(cmdIcon);
        GridBagConstraints gitGbc = layout.getConstraints(gitLogIcon);

        assertEquals(0, sftpGbc.gridy, "SFTP文件传输应排在第 1 位 (gridy=0)");
        assertEquals(1, cmdGbc.gridy, "命令编辑器应排在第 2 位 (gridy=1)");
        assertEquals(2, gitGbc.gridy, "Git 应排在第 3 位 (gridy=2)");
    }

    @Test
    @DisplayName("验证 TopBarPanel 本地终端按钮创建、尺寸与更多设置图标中心水平线对齐及点击事件")
    void testTopBarLocalTerminalButtonLayoutAndAction() throws Exception {
        TopBarPanel topBar = new TopBarPanel();
        JButton localTerminalBtn = topBar.getLocalTerminalBtn();
        assertNotNull(localTerminalBtn, "TopBarPanel 应包含打开本地终端按钮");

        Field moreBtnField = TopBarPanel.class.getDeclaredField("moreBtn");
        moreBtnField.setAccessible(true);
        JButton moreBtn = (JButton) moreBtnField.get(topBar);
        assertNotNull(moreBtn, "更多/设置按钮不应为空");

        // 验证两者尺寸规范完全一致 (均为 32x32 工具栏按钮)
        assertEquals(moreBtn.getPreferredSize().width, localTerminalBtn.getPreferredSize().width);
        assertEquals(moreBtn.getPreferredSize().height, localTerminalBtn.getPreferredSize().height);

        // 验证两者垂直对齐模式 (Component.CENTER_ALIGNMENT = 0.5f)
        assertEquals(Component.CENTER_ALIGNMENT, localTerminalBtn.getAlignmentY(), 0.001f);
        assertEquals(Component.CENTER_ALIGNMENT, moreBtn.getAlignmentY(), 0.001f);

        // 布局模拟并验证垂直中心线完全一致
        topBar.setSize(800, 42);
        topBar.doLayout();
        for (Component c : topBar.getComponents()) {
            if (c instanceof Container container) {
                container.doLayout();
            }
        }

        // 计算 localTerminalBtn 与 moreBtn 在 TopBarPanel 中的全局垂直中心 Y 坐标
        Point pLocal = SwingUtilities.convertPoint(localTerminalBtn, localTerminalBtn.getWidth() / 2, localTerminalBtn.getHeight() / 2, topBar);
        Point pMore = SwingUtilities.convertPoint(moreBtn, moreBtn.getWidth() / 2, moreBtn.getHeight() / 2, topBar);
        assertEquals(pMore.y, pLocal.y, "本地终端按钮中心与更多设置按钮中心在同一水平线上 (Y=" + pMore.y + ")");

        // 验证点击 localTerminalBtn 会发布 OpenSessionEvent 且该会话为 LOCAL 协议
        AtomicReference<OpenSessionEvent> capturedEvent = new AtomicReference<>();
        EventBusManager.subscribe(OpenSessionEvent.class, capturedEvent::set, EventBusManager.ThreadMode.BACKGROUND);

        localTerminalBtn.doClick();
        assertNotNull(capturedEvent.get(), "点击本地终端按钮应触发 OpenSessionEvent");
        assertTrue(capturedEvent.get().getSessionConfig().isLocal(), "所触发的会话配置协议应为 LOCAL");
    }
}
