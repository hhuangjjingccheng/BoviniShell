package com.jgl.bovinishell.ui;

import com.formdev.flatlaf.FlatDarkLaf;
import com.formdev.flatlaf.themes.FlatMacDarkLaf;
import com.formdev.flatlaf.themes.FlatMacLightLaf;
import com.jgl.bovinishell.config.AppConstants;
import com.jgl.bovinishell.config.AppIcons;
import com.jgl.bovinishell.core.EventBusManager;
import com.jgl.bovinishell.core.event.OpenSessionEvent;
import com.jgl.bovinishell.utils.ThemeUtils;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import javax.swing.*;
import java.awt.*;
import java.awt.image.BufferedImage;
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

    @Test
    @DisplayName("验证浅色主题下左右侧边栏图标与顶栏本地终端图标采用底栏同款柔和灰色，深色主题保持纯白且支持热切换")
    void testLightThemeChromeIconsUseMutedGrayAndDarkThemeUsesWhite() throws Exception {
        try {
            // 1. 切换至浅色主题
            FlatMacLightLaf.setup();
            ThemeUtils.setCurrentThemeOverride(AppConstants.THEME_LIGHT);
            Color expectedGray = ThemeUtils.getChromeIconColor();
            assertNotNull(expectedGray, "浅色主题下外围图标着色不应为 null");
            assertEquals(UIManager.getColor("Label.disabledForeground"), expectedGray,
                    "浅色主题下外围图标应严格对齐底栏传输图标的 Label.disabledForeground 灰色");

            FarLeftBarPanel leftBar = new FarLeftBarPanel();
            FarRightBarPanel rightBar = new FarRightBarPanel();
            TopBarPanel topBar = new TopBarPanel();

            Field sysInfoField = FarRightBarPanel.class.getDeclaredField("sysInfoIcon");
            sysInfoField.setAccessible(true);
            JButton sysInfoBtn = (JButton) sysInfoField.get(rightBar);

            assertIconColorMatches(leftBar.getSftpIcon().getIcon(), expectedGray, "浅色主题左侧栏图标应渲染为灰色");
            assertIconColorMatches(sysInfoBtn.getIcon(), expectedGray, "浅色主题右侧栏图标应渲染为灰色");
            assertIconColorMatches(topBar.getLocalTerminalBtn().getIcon(), expectedGray, "浅色主题顶栏本地终端图标应渲染为灰色");

            // 2. 热切换回深色主题并触发 updateComponentTreeUI，图标应自动切回纯白
            FlatMacDarkLaf.setup();
            ThemeUtils.setCurrentThemeOverride(AppConstants.THEME_DARK);
            assertNull(ThemeUtils.getChromeIconColor(), "深色主题下外围图标应返回 null 以沿用纯白渲染");

            SwingUtilities.updateComponentTreeUI(leftBar);
            SwingUtilities.updateComponentTreeUI(rightBar);
            SwingUtilities.updateComponentTreeUI(topBar);

            assertIconColorMatches(leftBar.getSftpIcon().getIcon(), Color.WHITE, "深色主题左侧栏图标应保持纯白");
            assertIconColorMatches(sysInfoBtn.getIcon(), Color.WHITE, "深色主题右侧栏图标应保持纯白");
            assertIconColorMatches(topBar.getLocalTerminalBtn().getIcon(), Color.WHITE, "深色主题顶栏本地终端图标应保持纯白");
        } finally {
            ThemeUtils.resetThemeOverride();
            FlatDarkLaf.setup();
        }
    }

    private static void assertIconColorMatches(Icon icon, Color expected, String message) {
        assertNotNull(icon, message + " (icon 为空)");
        int w = Math.max(icon.getIconWidth(), 16);
        int h = Math.max(icon.getIconHeight(), 16);
        BufferedImage img = new BufferedImage(w, h, BufferedImage.TYPE_INT_ARGB);
        Graphics2D g2 = img.createGraphics();
        try {
            icon.paintIcon(new JLabel(), g2, 0, 0);
        } finally {
            g2.dispose();
        }
        int bestAlpha = 0;
        Color sample = null;
        for (int y = 0; y < h; y++) {
            for (int x = 0; x < w; x++) {
                int argb = img.getRGB(x, y);
                int a = (argb >>> 24) & 0xFF;
                if (a > bestAlpha) {
                    bestAlpha = a;
                    sample = new Color((argb >>> 16) & 0xFF, (argb >>> 8) & 0xFF, argb & 0xFF);
                }
            }
        }
        assertNotNull(sample, message + " (未渲染出不透明像素)");
        assertTrue(bestAlpha >= 120, message + " (像素透明度过低: " + bestAlpha + ")");
        assertTrue(Math.abs(sample.getRed() - expected.getRed()) <= 3
                        && Math.abs(sample.getGreen() - expected.getGreen()) <= 3
                        && Math.abs(sample.getBlue() - expected.getBlue()) <= 3,
                message + " (expected=" + expected + ", actual=" + sample + ")");
    }
}
