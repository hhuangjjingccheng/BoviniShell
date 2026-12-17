package com.jgl.bovinishell.ui;

import com.formdev.flatlaf.themes.FlatMacDarkLaf;
import com.jgl.bovinishell.config.AppConfig;
import com.jgl.bovinishell.core.AppContext;
import com.jgl.bovinishell.repository.ConfigRepository;
import com.jgl.bovinishell.utils.ThemeUtils;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.awt.*;
import javax.swing.UIManager;

import static org.junit.jupiter.api.Assertions.*;

public class ThemeColorSwapTest {

    @BeforeAll
    static void setUp() {
        try {
            FlatMacDarkLaf.setup();
            ThemeUtils.initLookAndFeel();
        } catch (Exception ignored) {
        }
    }

    @Test
    @DisplayName("验证深色模式下卡片背景已更新为深黑 #1E1E1E，主体背景已更新为纯正质感灰 #2B2D30 杜绝混色污染")
    void testThemeColorSwapTokens() {
        Color cardBg = ThemeUtils.getCardBackgroundColor();
        Color mainBg = ThemeUtils.getMainBackgroundColor();

        assertNotNull(cardBg, "卡片背景色不能为空");
        assertNotNull(mainBg, "主体背景色不能为空");

        assertEquals(new Color(0x1E, 0x1E, 0x1E), cardBg, "深色模式下所有卡片背景色应为深黑 #1E1E1E");
        assertEquals(new Color(0x2B, 0x2D, 0x30), mainBg,
                "深色模式下主工作台主体背景色应为纯正质感灰 #2B2D30 (alpha = 255)");
        assertEquals(255, mainBg.getAlpha(), "主体背景色 Alpha 通道应严格为 255 (保持原始不透明度以维护卡片对比度)");
        assertEquals(255, cardBg.getAlpha(), "卡片背景色 Alpha 通道应严格为 255 (完全不透明)");

        ConfigRepository configRepo = AppContext.getService(ConfigRepository.class);
        AppConfig config = configRepo.loadConfig();
        int origTrans = config.getFrameBackgroundTransparency();
        try {
            // 默认 frameBackgroundTransparency = 0 时为不透明基色 (alpha = 255)
            config.setFrameBackgroundTransparency(0);
            configRepo.saveConfig(config);
            assertEquals(255, ThemeUtils.getTranslucentMainBackgroundColor().getAlpha(),
                    "默认透明度为 0 时调和底色 Alpha 通道应为 255");

            // 开启 100% 纯净毛玻璃透通时，调和底色 Alpha 通道应为 0
            config.setFrameBackgroundTransparency(100);
            configRepo.saveConfig(config);
            assertEquals(0, ThemeUtils.getTranslucentMainBackgroundColor().getAlpha(),
                    "100% 透通模式下调和底色 Alpha 通道应为 0 (方案 A 微信同款 100% 纯净透通)");
        } finally {
            config.setFrameBackgroundTransparency(origTrans);
            configRepo.saveConfig(config);
        }
    }

    @Test
    @DisplayName("验证主窗口及其外层侧边栏组件底色与主体背景色一致且启用透通模式杜绝色差")
    void testMainWindowAndChromeColors() throws Exception {
        if (GraphicsEnvironment.isHeadless()) {
            return;
        }

        MainWindow window = new MainWindow();
        try {
            assertEquals(ThemeUtils.getMainBackgroundColor(), window.getContentPane().getBackground(),
                    "MainWindow contentPane 底色应与主体背景色 #2B2D30 一致");
            assertFalse(window.getContentPane().isOpaque(), "MainWindow contentPane 应标记为非不透明以配合透明渲染");

            FarLeftBarPanel farLeft = new FarLeftBarPanel(window);
            assertEquals(ThemeUtils.getMainBackgroundColor(), farLeft.getBackground(),
                    "最左侧导航栏背景色应与主体背景色 #2B2D30 一致");
            assertFalse(farLeft.isOpaque(), "最左侧导航栏应标记为非不透明以穿透底色避免二次叠加变暗");

            FarRightBarPanel farRight = new FarRightBarPanel(window);
            assertEquals(ThemeUtils.getMainBackgroundColor(), farRight.getBackground(),
                    "最右侧工具栏背景色应与主体背景色 #2B2D30 一致");
            assertFalse(farRight.isOpaque(), "最右侧工具栏应标记为非不透明以穿透底色避免二次叠加变暗");

            StatusBarPanel statusBar = new StatusBarPanel(window);
            assertEquals(ThemeUtils.getMainBackgroundColor(), statusBar.getBackground(),
                    "底部状态栏背景色应与主体背景色 #2B2D30 一致");
            assertFalse(statusBar.isOpaque(), "底部状态栏应标记为非不透明以穿透底色避免二次叠加变暗");
        } finally {
            window.dispose();
        }
    }

    @Test
    @DisplayName("验证所有对话框（设置、密钥管理、新建会话、关于、文件权限、异常）及全局弹框配置底色统一为深黑 #1E1E1E")
    void testDialogDarkColors() {
        Color cardBg = ThemeUtils.getCardBackgroundColor();
        assertEquals(cardBg, UIManager.getColor("Panel.background"), "Panel.background 应为深黑 #1E1E1E");
        assertEquals(cardBg, UIManager.getColor("Dialog.background"), "Dialog.background 应为深黑 #1E1E1E");
        assertEquals(cardBg, UIManager.getColor("OptionPane.background"), "OptionPane.background 应为深黑 #1E1E1E");
        assertEquals(cardBg, UIManager.getColor("OptionPane.messageArea.background"), "OptionPane.messageArea.background 应为深黑 #1E1E1E");
        assertEquals(cardBg, UIManager.getColor("OptionPane.buttonArea.background"), "OptionPane.buttonArea.background 应为深黑 #1E1E1E");

        if (GraphicsEnvironment.isHeadless()) {
            return;
        }

        // 1. SettingsDialog
        com.jgl.bovinishell.ui.dialog.SettingsDialog settings = new com.jgl.bovinishell.ui.dialog.SettingsDialog(null);
        try {
            assertEquals(cardBg, settings.getContentPane().getBackground(), "SettingsDialog contentPane 应为深黑 #1E1E1E");
            assertEquals(cardBg, settings.getRootPane().getClientProperty(com.formdev.flatlaf.FlatClientProperties.TITLE_BAR_BACKGROUND), "SettingsDialog 标题栏底色应为深黑 #1E1E1E");
        } finally {
            settings.dispose();
        }

        // 2. ServerDetailDialog
        com.jgl.bovinishell.ui.dialog.ServerDetailDialog serverDiag =
                new com.jgl.bovinishell.ui.dialog.ServerDetailDialog(null, "127.0.0.1", null, null);
        try {
            assertEquals(cardBg, serverDiag.getContentPane().getBackground(), "ServerDetailDialog contentPane 应为深黑 #1E1E1E");
            assertEquals(cardBg, serverDiag.getRootPane().getClientProperty(com.formdev.flatlaf.FlatClientProperties.TITLE_BAR_BACKGROUND), "ServerDetailDialog 标题栏底色应为深黑 #1E1E1E");
        } finally {
            serverDiag.dispose();
        }

        // 3. NewSessionDialog
        com.jgl.bovinishell.ui.dialog.NewSessionDialog newSession = new com.jgl.bovinishell.ui.dialog.NewSessionDialog(null, null, null);
        try {
            assertEquals(cardBg, newSession.getContentPane().getBackground(), "NewSessionDialog contentPane 应为深黑 #1E1E1E");
            assertEquals(cardBg, newSession.getRootPane().getClientProperty(com.formdev.flatlaf.FlatClientProperties.TITLE_BAR_BACKGROUND), "NewSessionDialog 标题栏底色应为深黑 #1E1E1E");
        } finally {
            newSession.dispose();
        }

        // 4. AboutDialog
        com.jgl.bovinishell.ui.dialog.AboutDialog about = new com.jgl.bovinishell.ui.dialog.AboutDialog(null);
        try {
            assertEquals(cardBg, about.getContentPane().getBackground(), "AboutDialog contentPane 应为深黑 #1E1E1E");
            assertEquals(cardBg, about.getRootPane().getClientProperty(com.formdev.flatlaf.FlatClientProperties.TITLE_BAR_BACKGROUND), "AboutDialog 标题栏底色应为深黑 #1E1E1E");
        } finally {
            about.dispose();
        }

        // 5. FilePermissionDialog
        com.jgl.bovinishell.ui.dialog.FilePermissionDialog filePerm = new com.jgl.bovinishell.ui.dialog.FilePermissionDialog(null, "test.txt", 0755, false);
        try {
            assertEquals(cardBg, filePerm.getContentPane().getBackground(), "FilePermissionDialog contentPane 应为深黑 #1E1E1E");
            assertEquals(cardBg, filePerm.getRootPane().getClientProperty(com.formdev.flatlaf.FlatClientProperties.TITLE_BAR_BACKGROUND), "FilePermissionDialog 标题栏底色应为深黑 #1E1E1E");
        } finally {
            filePerm.dispose();
        }

        // 6. ExceptionDialog
        com.jgl.bovinishell.ui.dialog.ExceptionDialog exDialog = new com.jgl.bovinishell.ui.dialog.ExceptionDialog(null, new com.jgl.bovinishell.exception.ProgramException(com.jgl.bovinishell.exception.ErrorCode.OTHER_UNCAUGHT_RUNTIME_ERROR, "test"));
        try {
            assertEquals(cardBg, exDialog.getContentPane().getBackground(), "ExceptionDialog contentPane 应为深黑 #1E1E1E");
            assertEquals(cardBg, exDialog.getRootPane().getClientProperty(com.formdev.flatlaf.FlatClientProperties.TITLE_BAR_BACKGROUND), "ExceptionDialog 标题栏底色应为深黑 #1E1E1E");
        } finally {
            exDialog.dispose();
        }
    }
}
