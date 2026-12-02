package com.jgl.bovinishell.ui;

import com.formdev.flatlaf.FlatClientProperties;
import com.jgl.bovinishell.config.AppConfig;
import com.jgl.bovinishell.config.AppConstants;
import com.jgl.bovinishell.config.AppIcons;
import com.jgl.bovinishell.ui.dialog.SettingsDialog;
import com.jgl.bovinishell.utils.IconUtils;
import com.jgl.bovinishell.utils.ThemeUtils;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import javax.swing.*;
import javax.swing.border.Border;
import java.awt.*;
import java.awt.image.BufferedImage;

import static org.junit.jupiter.api.Assertions.*;

/**
 * 类似 IntelliJ IDEA 的深浅主题实时无重启热切换回归测试。
 */
class LiveThemeSwitchTest {

    @AfterEach
    void restoreDarkDefault() {
        IconUtils.resetCustomIconColors();
        ThemeUtils.switchThemeLive(AppConstants.THEME_DARK, new AppConfig());
        ThemeUtils.resetThemeOverride();
    }

    @Test
    @DisplayName("验证 Dark -> Light -> Dark 连续热切换时 UIManager 令牌、动态边框与默认 SVG 图标即时同步")
    void testLiveThemeSwitchTokensAndDynamicBorders() {
        AppConfig cfg = new AppConfig();
        Border headerBorder = ThemeUtils.createHeaderBorder();
        Border lineBorder = ThemeUtils.createDynamicLineBorder(1, false, ThemeUtils::getHeaderSeparatorColor);
        Icon folderIcon = AppIcons.FOLDER.get(AppIcons.SIZE_MEDIUM);

        // 1. 切换至深色主题
        cfg.setTheme(AppConstants.THEME_DARK);
        ThemeUtils.switchThemeLive(AppConstants.THEME_DARK, cfg);
        assertTrue(ThemeUtils.isDark());
        assertEquals(new Color(0x1E, 0x1E, 0x1E), UIManager.getColor("Panel.background"));
        assertEquals(Color.WHITE, ThemeUtils.getDefaultIconColor());
        Color darkSepPixel = paintBottomEdgePixel(headerBorder);
        Color darkLinePixel = paintTopEdgePixel(lineBorder);
        assertEquals(new Color(0x35, 0x37, 0x3C), darkSepPixel, "深色主题动态顶栏底部分割线应为 #35373C");
        assertEquals(new Color(0x35, 0x37, 0x3C), darkLinePixel, "深色主题动态边框应为 #35373C");
        assertIconColorMatches(folderIcon, Color.WHITE, "深色主题下默认 SVG 图标应为纯白");

        // 2. 无重启热切换至浅色主题（复用同一个 Border 与 Icon 引用）
        cfg.setTheme(AppConstants.THEME_LIGHT);
        ThemeUtils.switchThemeLive(AppConstants.THEME_LIGHT, cfg);
        assertFalse(ThemeUtils.isDark());
        assertEquals(Color.WHITE, UIManager.getColor("Panel.background"));
        assertEquals(Color.BLACK, ThemeUtils.getDefaultIconColor());
        Color lightSepPixel = paintBottomEdgePixel(headerBorder);
        Color lightLinePixel = paintTopEdgePixel(lineBorder);
        assertEquals(new Color(0xEB, 0xEC, 0xF0), lightSepPixel, "浅色主题动态顶栏底部分割线应实时变为 #EBECF0");
        assertEquals(new Color(0xEB, 0xEC, 0xF0), lightLinePixel, "浅色主题动态边框应实时变为 #EBECF0");
        assertIconColorMatches(folderIcon, Color.BLACK, "浅色主题下默认 SVG 图标应实时变为纯黑");

        // 3. 再次热切换回深色主题
        cfg.setTheme(AppConstants.THEME_DARK);
        ThemeUtils.switchThemeLive(AppConstants.THEME_DARK, cfg);
        assertTrue(ThemeUtils.isDark());
        assertEquals(new Color(0x1E, 0x1E, 0x1E), UIManager.getColor("Panel.background"));
        assertEquals(new Color(0x35, 0x37, 0x3C), paintBottomEdgePixel(headerBorder));
        assertIconColorMatches(folderIcon, Color.WHITE, "切回深色主题后默认 SVG 图标应实时恢复纯白");
    }

    @Test
    @DisplayName("验证 SettingsSaveResult 解耦重启判定：仅语言变更需重启，主题变更实时生效无需重启")
    void testSettingsSaveResultDecouplesThemeFromRestart() {
        assertFalse(new SettingsDialog.SettingsSaveResult(true, false).restartNeeded(),
                "仅切换主题不应触发重启应用弹窗");
        assertTrue(new SettingsDialog.SettingsSaveResult(false, true).restartNeeded(),
                "切换界面语言仍需触发重启应用弹窗");
        assertTrue(new SettingsDialog.SettingsSaveResult(true, true).restartNeeded(),
                "同时切换主题与语言时应因语言变更触发重启弹窗");
        assertFalse(new SettingsDialog.SettingsSaveResult(false, false).restartNeeded());
    }

    @Test
    @DisplayName("验证存活的 MainWindow 与 SettingsDialog 在 Dark -> Light -> Dark 热切换后无旧主题底色残留")
    void testLiveThemeSwitchAcrossMainWindowAndSettingsDialog() throws Exception {
        if (GraphicsEnvironment.isHeadless()) {
            return;
        }
        SwingUtilities.invokeAndWait(() -> {
            AppConfig cfg = new AppConfig();
            cfg.setTheme(AppConstants.THEME_DARK);
            ThemeUtils.switchThemeLive(AppConstants.THEME_DARK, cfg);

            MainWindow mainWindow;
            try {
                mainWindow = new MainWindow();
            } catch (Exception e) {
                throw new RuntimeException(e);
            }
            SettingsDialog settingsDialog = new SettingsDialog(mainWindow);
            try {
                mainWindow.pack();
                settingsDialog.pack();

                assertEquals(new Color(0x1E, 0x1E, 0x1E), settingsDialog.getContentPane().getBackground());
                assertEquals(new Color(0x2B, 0x2D, 0x30), mainWindow.getContentPane().getBackground());

                // 实时热切换至浅色主题
                cfg.setTheme(AppConstants.THEME_LIGHT);
                ThemeUtils.switchThemeLive(AppConstants.THEME_LIGHT, cfg);

                assertEquals(Color.WHITE, settingsDialog.getContentPane().getBackground(),
                        "SettingsDialog 底色应实时切换为纯白");
                assertEquals(Color.WHITE,
                        settingsDialog.getRootPane().getClientProperty(FlatClientProperties.TITLE_BAR_BACKGROUND),
                        "SettingsDialog 标题栏底色应实时切换为纯白");
                assertEquals(new Color(0xEB, 0xEC, 0xF0), mainWindow.getContentPane().getBackground(),
                        "MainWindow 主体底色应实时切换为浅色 #EBECF0");

                // 再次实时热切换回深色主题
                cfg.setTheme(AppConstants.THEME_DARK);
                ThemeUtils.switchThemeLive(AppConstants.THEME_DARK, cfg);

                assertEquals(new Color(0x1E, 0x1E, 0x1E), settingsDialog.getContentPane().getBackground(),
                        "SettingsDialog 底色应实时恢复深黑 #1E1E1E");
                assertEquals(new Color(0x2B, 0x2D, 0x30), mainWindow.getContentPane().getBackground(),
                        "MainWindow 主体底色应实时恢复深灰 #2B2D30");
            } finally {
                settingsDialog.dispose();
                mainWindow.dispose();
            }
        });
    }

    @Test
    @DisplayName("回归验证：从浅色主题打开设置与会话列表后热切换至深色主题，搜索框、底部按钮与会话+按钮不得残留白色底色")
    void testLightToDarkLiveSwitchLeavesNoWhiteButtonsOrSearchField() throws Exception {
        if (GraphicsEnvironment.isHeadless()) {
            return;
        }
        SwingUtilities.invokeAndWait(() -> {
            AppConfig cfg = new AppConfig();
            cfg.setTheme(AppConstants.THEME_LIGHT);
            ThemeUtils.switchThemeLive(AppConstants.THEME_LIGHT, cfg);

            JFrame hostFrame = new JFrame();
            ExplorerPanel explorerPanel = new ExplorerPanel();
            hostFrame.getContentPane().add(explorerPanel);
            hostFrame.pack();
            SettingsDialog settingsDialog = new SettingsDialog(hostFrame);
            try {
                com.jgl.bovinishell.ui.dialog.DialogWallpaperSupport.install(settingsDialog);
                settingsDialog.pack();

                // 模拟在浅色主题下启动并打开设置弹窗后，实时热切换至深色主题
                cfg.setTheme(AppConstants.THEME_DARK);
                ThemeUtils.switchThemeLive(AppConstants.THEME_DARK, cfg);
                com.jgl.bovinishell.ui.dialog.DialogWallpaperSupport.syncContainerOpacityForWallpaper(settingsDialog.getContentPane());

                JTextField searchField = (JTextField) getPrivateField(settingsDialog, "searchField");
                JButton restoreBtn = (JButton) getPrivateField(settingsDialog, "restoreDefaultsBtn");
                JButton cancelBtn = (JButton) getPrivateField(settingsDialog, "cancelBtn");
                JButton applyBtn = (JButton) getPrivateField(settingsDialog, "applyBtn");
                JButton okBtn = (JButton) getPrivateField(settingsDialog, "okBtn");
                JButton explorerAddBtn = (JButton) getPrivateField(explorerPanel, "addBtn");

                assertDarkBackground(searchField.getBackground(), "SettingsDialog 搜索框切至深色后不得残留白底");
                assertDarkBackground(cancelBtn.getBackground(), "SettingsDialog 取消按钮切至深色后不得残留白底");
                assertDarkBackground(applyBtn.getBackground(), "SettingsDialog 应用按钮切至深色后不得残留白底");
                assertDarkBackground(okBtn.getBackground(), "SettingsDialog 确定按钮切至深色后不得残留白底");
                assertEquals("toolBarButton", restoreBtn.getClientProperty("JButton.buttonType"));
                assertEquals("toolBarButton", explorerAddBtn.getClientProperty("JButton.buttonType"));
                assertDarkBackground(restoreBtn.getBackground(), "恢复默认设置按钮切至深色后不得残留白底");
                assertDarkBackground(explorerAddBtn.getBackground(), "Explorer + 按钮切至深色后不得残留浅色底");
            } catch (Exception e) {
                throw new RuntimeException(e);
            } finally {
                settingsDialog.dispose();
                hostFrame.dispose();
            }
        });
    }

    private static Object getPrivateField(Object target, String fieldName) throws Exception {
        java.lang.reflect.Field f = target.getClass().getDeclaredField(fieldName);
        f.setAccessible(true);
        return f.get(target);
    }

    private static void assertDarkBackground(Color bg, String message) {
        assertNotNull(bg, message + " (bg 为空)");
        int luminance = (bg.getRed() * 299 + bg.getGreen() * 587 + bg.getBlue() * 114) / 1000;
        assertTrue(luminance < 120, message + " (actual=" + bg + ", luminance=" + luminance + ")");
    }

    private static Color paintBottomEdgePixel(Border border) {
        BufferedImage img = new BufferedImage(40, 20, BufferedImage.TYPE_INT_ARGB);
        Graphics2D g2 = img.createGraphics();
        try {
            border.paintBorder(new JPanel(), g2, 0, 0, 40, 20);
        } finally {
            g2.dispose();
        }
        return new Color(img.getRGB(20, 19), true);
    }

    private static Color paintTopEdgePixel(Border border) {
        BufferedImage img = new BufferedImage(40, 20, BufferedImage.TYPE_INT_ARGB);
        Graphics2D g2 = img.createGraphics();
        try {
            border.paintBorder(new JPanel(), g2, 0, 0, 40, 20);
        } finally {
            g2.dispose();
        }
        return new Color(img.getRGB(20, 0), true);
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
