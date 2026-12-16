package com.jgl.bovinishell.ui;

import com.formdev.flatlaf.FlatClientProperties;
import com.jediterm.core.util.TermSize;
import com.jediterm.terminal.TextStyle;
import com.jediterm.terminal.TtyConnector;
import com.jediterm.terminal.model.TerminalTextBuffer;
import com.jgl.bovinishell.config.AppConfig;
import com.jgl.bovinishell.config.AppConstants;
import com.jgl.bovinishell.config.AppIcons;
import com.jgl.bovinishell.config.SessionConfig;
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
import java.io.IOException;
import java.lang.reflect.Method;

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
        Border roundedInputBorder = ThemeUtils.createDynamicRoundedBorder(1, ThemeUtils.getCardArc(), ThemeUtils::getInputBorderColor);
        Icon folderIcon = AppIcons.FOLDER.get(AppIcons.SIZE_MEDIUM);

        // 1. 切换至深色主题
        cfg.setTheme(AppConstants.THEME_DARK);
        ThemeUtils.switchThemeLive(AppConstants.THEME_DARK, cfg);
        assertTrue(ThemeUtils.isDark());
        assertEquals(new Color(0x1E, 0x1E, 0x1E), UIManager.getColor("Panel.background"));
        assertEquals(Color.WHITE, ThemeUtils.getDefaultIconColor());
        Color darkSepPixel = paintBottomEdgePixel(headerBorder);
        Color darkLinePixel = paintTopEdgePixel(lineBorder);
        Color darkRoundedPixel = paintTopEdgePixel(roundedInputBorder);
        Color darkTableSepColor = ThemeUtils.getTableHeaderSeparatorColor();
        assertEquals(new Color(0x35, 0x37, 0x3C), darkSepPixel, "深色主题动态顶栏底部分割线应为 #35373C");
        assertEquals(new Color(0x35, 0x37, 0x3C), darkLinePixel, "深色主题动态边框应为 #35373C");
        assertEquals(ThemeUtils.getInputBorderColor(), darkRoundedPixel, "深色主题动态圆角输入框边框应同步为 Component.borderColor");
        assertNotNull(darkTableSepColor, "深色主题表格标题栏分割线颜色不应为空");
        assertIconColorMatches(folderIcon, Color.WHITE, "深色主题下默认 SVG 图标应为纯白");

        // 2. 无重启热切换至浅色主题（复用同一个 Border 与 Icon 引用）
        cfg.setTheme(AppConstants.THEME_LIGHT);
        ThemeUtils.switchThemeLive(AppConstants.THEME_LIGHT, cfg);
        assertFalse(ThemeUtils.isDark());
        assertEquals(Color.WHITE, UIManager.getColor("Panel.background"));
        assertEquals(Color.BLACK, ThemeUtils.getDefaultIconColor());
        Color lightSepPixel = paintBottomEdgePixel(headerBorder);
        Color lightLinePixel = paintTopEdgePixel(lineBorder);
        Color lightRoundedPixel = paintTopEdgePixel(roundedInputBorder);
        Color lightTableSepColor = ThemeUtils.getTableHeaderSeparatorColor();
        assertEquals(new Color(0xEB, 0xEC, 0xF0), lightSepPixel, "浅色主题动态顶栏底部分割线应实时变为 #EBECF0");
        assertEquals(new Color(0xEB, 0xEC, 0xF0), lightLinePixel, "浅色主题动态边框应实时变为 #EBECF0");
        assertEquals(ThemeUtils.getInputBorderColor(), lightRoundedPixel, "浅色主题动态圆角输入框边框应实时变为浅色 Component.borderColor");
        assertNotEquals(darkRoundedPixel, lightRoundedPixel, "深浅主题下的动态圆角输入框边框颜色应随主题实时切换");
        assertNotEquals(darkTableSepColor, lightTableSepColor, "深浅主题下的表格表头与数据行分割线颜色应随主题实时切换");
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

    @Test
    @DisplayName("回归验证：深色切浅色后 TopBarPanel 缓存的项目/资源管理器下拉菜单及菜单项必须同步切为浅色主题")
    void testDarkToLightSyncsCachedProjectDropdownPopupMenu() throws Exception {
        if (GraphicsEnvironment.isHeadless()) {
            return;
        }
        SwingUtilities.invokeAndWait(() -> {
            AppConfig cfg = new AppConfig();
            cfg.setTheme(AppConstants.THEME_DARK);
            ThemeUtils.switchThemeLive(AppConstants.THEME_DARK, cfg);

            JFrame hostFrame = new JFrame();
            TopBarPanel topBar = new TopBarPanel();
            hostFrame.getContentPane().add(topBar);
            hostFrame.pack();
            try {
                JButton projectDropdownBtn = (JButton) getPrivateField(topBar, "projectDropdownBtn");
                Method prepareMethod = TopBarPanel.class.getDeclaredMethod("prepareProjectPopupMenu", JComponent.class);
                prepareMethod.setAccessible(true);

                // 在深色主题下预构建/缓存项目下拉菜单（模拟冷启动预热或深色下已展开过）
                JPopupMenu popup = (JPopupMenu) prepareMethod.invoke(topBar, projectDropdownBtn);
                JMenuItem newSessionItem = (JMenuItem) getPrivateField(topBar, "cachedNewSessionItem");
                JLabel openedHeader = (JLabel) getPrivateField(topBar, "cachedOpenedHeader");

                assertDarkBackground(popup.getBackground(), "深色主题下项目下拉菜单应为暗色背景");
                assertLightForeground(newSessionItem.getForeground(), "深色主题下项目下拉菜单项文字应为浅色");

                // 实时热切换至浅色主题（下拉菜单此时处于关闭/离屏状态）
                cfg.setTheme(AppConstants.THEME_LIGHT);
                ThemeUtils.switchThemeLive(AppConstants.THEME_LIGHT, cfg);

                assertLightBackground(popup.getBackground(), "切至浅色主题后项目下拉菜单底色应实时同步为浅色");
                assertDarkForeground(newSessionItem.getForeground(), "切至浅色主题后项目下拉菜单项文字应实时同步为深色");
                assertEquals(UIManager.getColor("Label.disabledForeground"), openedHeader.getForeground(),
                        "切至浅色主题后项目分组标题应使用浅色 disabledForeground");
                assertIconColorMatches(newSessionItem.getIcon(), Color.BLACK, "浅色主题下菜单图标应为深色");

                // 切回深色主题后再次验证同步恢复
                cfg.setTheme(AppConstants.THEME_DARK);
                ThemeUtils.switchThemeLive(AppConstants.THEME_DARK, cfg);

                assertDarkBackground(popup.getBackground(), "切回深色主题后项目下拉菜单底色应恢复暗色");
                assertLightForeground(newSessionItem.getForeground(), "切回深色主题后项目下拉菜单项文字应恢复浅色");
                assertIconColorMatches(newSessionItem.getIcon(), Color.WHITE, "切回深色主题后菜单图标应恢复白色");
            } catch (Exception e) {
                throw new RuntimeException(e);
            } finally {
                hostFrame.dispose();
            }
        });
    }

    @Test
    @DisplayName("回归验证：深色切浅色后 SwingTerminalPanel 既有缓冲区默认文本必须实时变为深色字符而非残留浅灰")
    void testDarkToLightLiveSwitchUpdatesExistingTerminalCharactersToDark() throws Exception {
        if (GraphicsEnvironment.isHeadless()) {
            return;
        }
        SwingUtilities.invokeAndWait(() -> {
            AppConfig cfg = new AppConfig();
            cfg.setTheme(AppConstants.THEME_DARK);
            ThemeUtils.switchThemeLive(AppConstants.THEME_DARK, cfg);

            SessionConfig sessionCfg = new SessionConfig();
            sessionCfg.setName("ThemeSwitchTerminal");
            sessionCfg.setHost("127.0.0.1");

            IdleTtyConnector connector = new IdleTtyConnector();
            JFrame hostFrame = new JFrame();
            SwingTerminalPanel terminalPanel = null;
            try {
                terminalPanel = new SwingTerminalPanel(sessionCfg, null, connector);
                hostFrame.getContentPane().add(terminalPanel);
                hostFrame.pack();
                hostFrame.setSize(640, 320);
                hostFrame.validate();
                terminalPanel.setSize(640, 320);
                if (terminalPanel.getTerminalPanel() != null) {
                    terminalPanel.getTerminalPanel().setSize(640, 320);
                }

                // 在深色主题下通过 JediTerminal 重置并写入默认样式文本（模拟 SSH 登录后打印的 MOTD）
                TerminalTextBuffer buffer = terminalPanel.getTerminalWidget().getTerminalTextBuffer();
                terminalPanel.getTerminalWidget().getTerminal().reset(true);
                terminalPanel.getTerminalWidget().getTerminal().writeCharacters("Welcome to Ubuntu 22.04.5 LTS");
                TextStyle storedStyle = buffer.getStyledCharAt(0, 0).getSecond();
                assertNotNull(storedStyle, "写入终端首行的字符应携带默认 TextStyle");
                assertNotNull(storedStyle.getForeground(), "默认 TextStyle 应携带动态前景色");

                // 切换前验证默认样式前景色为暗色主题浅灰 (223, 225, 229)
                com.jediterm.core.Color fgBefore = storedStyle.getForeground().toColor();
                assertEquals(223, fgBefore.getRed());
                assertEquals(225, fgBefore.getGreen());
                assertEquals(229, fgBefore.getBlue());

                // 实时热切换至浅色主题
                cfg.setTheme(AppConstants.THEME_LIGHT);
                ThemeUtils.switchThemeLive(AppConstants.THEME_LIGHT, cfg);

                // 同一份已写入缓冲区的 TextStyle 引用在浅色模式下必须动态解析为深色字符 (30, 30, 30)
                com.jediterm.core.Color fgAfterLight = storedStyle.getForeground().toColor();
                assertEquals(30, fgAfterLight.getRed(), "深色切浅色后既有终端默认字符 R 通道应变为 30");
                assertEquals(30, fgAfterLight.getGreen(), "深色切浅色后既有终端默认字符 G 通道应变为 30");
                assertEquals(30, fgAfterLight.getBlue(), "深色切浅色后既有终端默认字符 B 通道应变为 30");
                assertEquals(new Color(30, 30, 30), terminalPanel.getTerminalPanel().getForeground());

                // 离屏绘制终端首行，验证白底上确实渲染出了深色字符像素（而非接近纯白的浅灰）
                BufferedImage img = new BufferedImage(640, 120, BufferedImage.TYPE_INT_ARGB);
                Graphics2D g2 = img.createGraphics();
                try {
                    g2.setColor(Color.WHITE);
                    g2.fillRect(0, 0, 640, 120);
                    terminalPanel.getTerminalPanel().paint(g2);
                } finally {
                    g2.dispose();
                }
                int darkestLuminance = 255;
                for (int y = 0; y < 40; y++) {
                    for (int x = 0; x < 300; x++) {
                        int rgb = img.getRGB(x, y);
                        int r = (rgb >>> 16) & 0xFF;
                        int g = (rgb >>> 8) & 0xFF;
                        int b = rgb & 0xFF;
                        int lum = (r * 299 + g * 587 + b * 114) / 1000;
                        if (lum < darkestLuminance) {
                            darkestLuminance = lum;
                        }
                    }
                }
                assertTrue(darkestLuminance < 80,
                        "浅色主题下终端首行应渲染深色字符像素，不应残留浅灰 (darkestLuminance=" + darkestLuminance + ")");

                // 切回深色主题后，同一份既有文本应自动恢复亮色 (223, 225, 229)
                cfg.setTheme(AppConstants.THEME_DARK);
                ThemeUtils.switchThemeLive(AppConstants.THEME_DARK, cfg);
                com.jediterm.core.Color fgBackDark = storedStyle.getForeground().toColor();
                assertEquals(223, fgBackDark.getRed());
                assertEquals(225, fgBackDark.getGreen());
                assertEquals(229, fgBackDark.getBlue());
            } catch (Exception e) {
                throw new RuntimeException(e);
            } finally {
                if (terminalPanel != null) {
                    terminalPanel.close();
                }
                hostFrame.dispose();
            }
        });
    }

    private static final class IdleTtyConnector implements TtyConnector {
        private volatile boolean connected = true;

        @Override
        public void close() {
            connected = false;
        }

        @Override
        public String getName() {
            return "IdleThemeTestTty";
        }

        @Override
        public int read(char[] buf, int offset, int length) throws IOException {
            try {
                Thread.sleep(200);
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
            }
            return connected ? 0 : -1;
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

    private static void assertLightBackground(Color bg, String message) {
        assertNotNull(bg, message + " (bg 为空)");
        int luminance = (bg.getRed() * 299 + bg.getGreen() * 587 + bg.getBlue() * 114) / 1000;
        assertTrue(luminance > 200, message + " (actual=" + bg + ", luminance=" + luminance + ")");
    }

    private static void assertDarkForeground(Color fg, String message) {
        assertNotNull(fg, message + " (fg 为空)");
        int luminance = (fg.getRed() * 299 + fg.getGreen() * 587 + fg.getBlue() * 114) / 1000;
        assertTrue(luminance < 120, message + " (actual=" + fg + ", luminance=" + luminance + ")");
    }

    private static void assertLightForeground(Color fg, String message) {
        assertNotNull(fg, message + " (fg 为空)");
        int luminance = (fg.getRed() * 299 + fg.getGreen() * 587 + fg.getBlue() * 114) / 1000;
        assertTrue(luminance > 150, message + " (actual=" + fg + ", luminance=" + luminance + ")");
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
