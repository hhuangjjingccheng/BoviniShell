package com.jgl.bovinishell.ui;

import com.formdev.flatlaf.themes.FlatMacDarkLaf;
import com.jgl.bovinishell.config.AppConfig;
import com.jgl.bovinishell.core.AppContext;
import com.jgl.bovinishell.repository.ConfigRepository;
import com.jgl.bovinishell.config.AppConstants;
import com.jgl.bovinishell.config.CloudSyncConfig;
import com.jgl.bovinishell.sync.model.SyncPlainSnapshot;
import com.jgl.bovinishell.ui.dialog.GitCommitDialog;
import com.jgl.bovinishell.ui.dialog.SettingsDialog;
import com.jgl.bovinishell.utils.MacWindowUtils;
import com.jgl.bovinishell.utils.ThemeUtils;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import javax.swing.*;
import java.awt.*;
import java.awt.image.BufferedImage;

import static org.junit.jupiter.api.Assertions.*;

/**
 * 窗口 60% 透明度与卡片不透明性架构保障测试类。
 */
public class WindowTranslucencyTest {

    @BeforeAll
    static void setUp() {
        try {
            FlatMacDarkLaf.setup();
            ThemeUtils.initLookAndFeel();
        } catch (Exception ignored) {
        }
    }

    @Test
    @DisplayName("验证色彩 Token: 主体背景保持 100% 原始不透明度 (alpha=255) 杜绝混色污染，调和色包含方案 A 纯净透通 (alpha=0)，卡片背景保持 100% 不透明 (alpha=255)")
    void testBackgroundAlphaTokens() {
        ConfigRepository configRepo = AppContext.getService(ConfigRepository.class);
        AppConfig config = configRepo.loadConfig();
        int origTrans = config.getFrameBackgroundTransparency();
        try {
            Color mainBg = ThemeUtils.getMainBackgroundColor();
            Color opaqueMainBg = ThemeUtils.getOpaqueMainBackgroundColor();
            Color cardBg = ThemeUtils.getCardBackgroundColor();

            assertEquals(255, mainBg.getAlpha(), "主体背景 Alpha 应严格为 255 (保持原始不透明度以维护卡片对比度)");
            assertEquals(255, opaqueMainBg.getAlpha(), "不透明版本主体背景 Alpha 应为 255");
            assertEquals(255, cardBg.getAlpha(), "卡片背景 Alpha 应严格为 255 (完全不透明)");

            // 默认 frameBackgroundTransparency = 0 时为不透明 (alpha = 255)
            config.setFrameBackgroundTransparency(0);
            configRepo.saveConfig(config);
            assertEquals(255, ThemeUtils.getTranslucentMainBackgroundColor().getAlpha(),
                    "默认透明度 0 时调和背景 Alpha 应为 255");

            // 启用 100% 纯净透通毛玻璃时，调和背景 Alpha 应为 0 且与 AppConstants 常量一致
            config.setFrameBackgroundTransparency(100);
            configRepo.saveConfig(config);
            Color translucentMainBg = ThemeUtils.getTranslucentMainBackgroundColor();
            assertEquals(0, translucentMainBg.getAlpha(), "100% 透通模式下调和背景 Alpha 应为 0 (方案 A 微信同款 100% 纯净透通)");
            assertEquals(opaqueMainBg.getRed(), translucentMainBg.getRed(), "透明前后 RGB 通道 R 应一致");
            assertEquals(opaqueMainBg.getGreen(), translucentMainBg.getGreen(), "透明前后 RGB 通道 G 应一致");
            assertEquals(opaqueMainBg.getBlue(), translucentMainBg.getBlue(), "透明前后 RGB 通道 B 应一致");
            assertEquals(AppConstants.DEFAULT_MAIN_BG_ALPHA, translucentMainBg.getAlpha(), "Alpha 应与 AppConstants 常量一致");
        } finally {
            config.setFrameBackgroundTransparency(origTrans);
            configRepo.saveConfig(config);
        }
    }

    @Test
    @DisplayName("验证 MacWindowUtils.enableWindowTranslucency 具备空指针防护与容错能力")
    void testMacWindowTranslucencyFaultTolerance() {
        assertDoesNotThrow(() -> MacWindowUtils.enableWindowTranslucency((com.sun.jna.Pointer) null),
                "传入 null 指针不应抛出异常");
        assertDoesNotThrow(() -> MacWindowUtils.enableWindowTranslucency((Window) null),
                "传入 null Window 不应抛出异常");
    }

    @Test
    @DisplayName("验证 MainWindow contentPane 经多次脏矩形重绘后 Alpha 通道恒定为 0 (纯净透通防变黑)")
    void testAlphaBuildupResistance() throws Exception {
        if (GraphicsEnvironment.isHeadless()) {
            return;
        }

        ConfigRepository configRepo = AppContext.getService(ConfigRepository.class);
        AppConfig config = configRepo.loadConfig();
        int origTrans = config.getFrameBackgroundTransparency();
        config.setFrameBackgroundTransparency(100);
        configRepo.saveConfig(config);

        MainWindow window = new MainWindow();
        try {
            Container contentPane = window.getContentPane();
            assertNotNull(contentPane);
            assertFalse(contentPane.isOpaque(), "contentPane 应标记为非不透明");

            contentPane.setSize(200, 200);

            BufferedImage img = new BufferedImage(200, 200, BufferedImage.TYPE_INT_ARGB);
            Graphics2D g2 = img.createGraphics();

            // 模拟 20 次连续重绘
            for (int i = 0; i < 20; i++) {
                contentPane.paint(g2);
            }
            g2.dispose();

            int pixel = img.getRGB(100, 100);
            int alpha = (pixel >> 24) & 0xff;
            assertEquals(0, alpha, "经 20 次重绘后，通过 AlphaComposite.Clear 渲染的像素 Alpha 必须恒定为 0");
        } finally {
            window.dispose();
            config.setFrameBackgroundTransparency(origTrans);
            configRepo.saveConfig(config);
        }
    }

    @Test
    @DisplayName("验证主窗口顶栏、左右侧栏、状态栏均继承统一 60% 透明底色且处于非不透明穿透模式")
    void testChromePanelsNonOpaqueForUnifiedTransparency() throws Exception {
        if (GraphicsEnvironment.isHeadless()) {
            return;
        }

        MainWindow window = new MainWindow();
        try {
            Color expectedBg = ThemeUtils.getMainBackgroundColor();

            assertEquals(expectedBg, window.getContentPane().getBackground());
            assertFalse(window.getContentPane().isOpaque());

            FarLeftBarPanel farLeft = new FarLeftBarPanel(window);
            assertEquals(expectedBg, farLeft.getBackground());
            assertFalse(farLeft.isOpaque(), "左侧工具栏必须为非不透明，确保单层渲染无色差");

            FarRightBarPanel farRight = new FarRightBarPanel(window);
            assertEquals(expectedBg, farRight.getBackground());
            assertFalse(farRight.isOpaque(), "右侧工具栏必须为非不透明，确保单层渲染无色差");

            StatusBarPanel statusBar = new StatusBarPanel(window);
            assertEquals(expectedBg, statusBar.getBackground());
            assertFalse(statusBar.isOpaque(), "底部状态栏必须为非不透明，确保单层渲染无色差");
        } finally {
            window.dispose();
        }
    }

    @Test
    @DisplayName("验证 macOS 底层毛玻璃参数常量定义规范且具备容错能力")
    void testMacVisualEffectSettings() {
        assertEquals(0.65, AppConstants.DEFAULT_MAC_EFFECT_VIEW_ALPHA, 0.001, "底层毛玻璃 Alpha 默认应为 0.65 强化透光感");
        assertEquals(7L, AppConstants.DEFAULT_MAC_EFFECT_VIEW_MATERIAL, "底层毛玻璃材质默认应为 Sidebar (7)");

        assertDoesNotThrow(() -> MacWindowUtils.setVisualEffectAlpha(0.65), "动态设置 Alpha 不应抛出异常");
        assertDoesNotThrow(() -> MacWindowUtils.setVisualEffectAlpha(-1.0), "越界负数 Alpha 不应抛出异常");
        assertDoesNotThrow(() -> MacWindowUtils.setVisualEffectAlpha(2.0), "越界正数 Alpha 不应抛出异常");
        assertDoesNotThrow(() -> MacWindowUtils.setVisualEffectMaterial(7L), "动态设置 Material 不应抛出异常");
    }

    @Test
    @DisplayName("验证 macOS 熄屏/休眠唤醒表面恢复方法具备空指针防护与 RepaintManager 双缓冲重置能力")
    void testMacWakeSurfaceRecovery() throws Exception {
        assertDoesNotThrow(() -> MacWindowUtils.recoverWindowSurface(null), "空窗口恢复调用不应抛出异常");

        if (GraphicsEnvironment.isHeadless()) {
            return;
        }
        SwingUtilities.invokeAndWait(() -> {
            JFrame frame = new JFrame("WakeRecoveryTest");
            try {
                frame.setSize(400, 300);
                frame.addNotify();
                RepaintManager rm = RepaintManager.currentManager(frame.getRootPane());
                Dimension origMaxSize = rm.getDoubleBufferMaximumSize();
                boolean origDoubleBuffered = rm.isDoubleBufferingEnabled();
                assertDoesNotThrow(() -> MacWindowUtils.recoverWindowSurface(frame),
                        "唤醒表面恢复应安全清空失效 Metal 双缓冲并完成重绘");
                assertEquals(origDoubleBuffered, rm.isDoubleBufferingEnabled(),
                        "重置后 RepaintManager 双缓冲开关应保持原状态不泄漏");
                assertEquals(origMaxSize, rm.getDoubleBufferMaximumSize(),
                        "重置后 RepaintManager 双缓冲最大尺寸应完整还原");
            } finally {
                frame.dispose();
            }
        });
    }

    @Test
    @DisplayName("验证四边自定义 RGB 颜色与透明度配置以及 GitCommitDialog 提交信息区微透水晶玻璃化")
    void testCustomFrameRgbAndTransparencyAndGitCommitGlassStyle() {
        ConfigRepository configRepo = AppContext.getService(ConfigRepository.class);
        AppConfig config = configRepo.loadConfig();
        String origHex = config.getFrameBackgroundColor();
        int origTrans = config.getFrameBackgroundTransparency();
        try {
            config.setFrameBackgroundColor("#1E3C5A");
            config.setFrameBackgroundTransparency(60);
            configRepo.saveConfig(config);

            Color opaque = ThemeUtils.getOpaqueMainBackgroundColor();
            assertEquals(0x1E, opaque.getRed());
            assertEquals(0x3C, opaque.getGreen());
            assertEquals(0x5A, opaque.getBlue());
            assertEquals(255, opaque.getAlpha());

            Color translucent = ThemeUtils.getTranslucentMainBackgroundColor();
            assertEquals(0x1E, translucent.getRed());
            assertEquals(0x3C, translucent.getGreen());
            assertEquals(0x5A, translucent.getBlue());
            assertEquals(Math.round(255 * 0.40f), translucent.getAlpha());

            if (!GraphicsEnvironment.isHeadless()) {
                SettingsDialog settingsDialog = new SettingsDialog(null);
                try {
                    assertNotNull(settingsDialog.getFrameTransparencySlider());
                    assertEquals(60, settingsDialog.getFrameTransparencySlider().getValue());
                    assertNotNull(settingsDialog.getFrameRedSpinner());
                    assertEquals(0x1E, ((Number) settingsDialog.getFrameRedSpinner().getValue()).intValue());
                    assertEquals(0x3C, ((Number) settingsDialog.getFrameGreenSpinner().getValue()).intValue());
                    assertEquals(0x5A, ((Number) settingsDialog.getFrameBlueSpinner().getValue()).intValue());
                } finally {
                    settingsDialog.dispose();
                }

                GitCommitDialog commitDialog = new GitCommitDialog(null, new CloudSyncConfig(), new SyncPlainSnapshot(), 3L, true);
                try {
                    assertNotNull(commitDialog.getMessageTextArea());
                    assertFalse(commitDialog.getMessageTextArea().isOpaque(),
                            "提交信息多行输入框必须为非不透明 (opaque=false)，以呈现方案 A 微透水晶玻璃卡片效果并消除黑色区域");
                } finally {
                    commitDialog.dispose();
                }
            }
        } finally {
            config.setFrameBackgroundColor(origHex);
            config.setFrameBackgroundTransparency(origTrans);
            configRepo.saveConfig(config);
        }
    }
}
