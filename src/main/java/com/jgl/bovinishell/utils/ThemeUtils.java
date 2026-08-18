package com.jgl.bovinishell.utils;

import com.formdev.flatlaf.FlatLaf;
import com.jgl.bovinishell.config.AppConfig;
import com.jgl.bovinishell.config.AppConfigManager;
import com.jgl.bovinishell.config.AppConstants;
import com.jgl.bovinishell.ui.SwingTerminalPanel;

import javax.swing.*;
import java.awt.*;

/**
 * 主题工具类，用于统一应用 FlatLaf 主题及管理全应用语义化色彩 Token 字典。
 */
public class ThemeUtils {
    private static String currentThemeOverride = null;

    /**
     * 计算当前生效的主题 ID。
     */
    public static String getEffectiveTheme() {
        if (currentThemeOverride != null) {
            return currentThemeOverride;
        }
        AppConfig config = AppConfigManager.loadConfig();
        return config.getTheme() != null ? config.getTheme() : AppConstants.THEME_LIGHT;
    }

    public static boolean isDark() {
        String effectiveTheme = getEffectiveTheme();
        return effectiveTheme != null && effectiveTheme.toLowerCase().contains("dark");
    }

    /**
     * 初始化 FlatLaf Look and Feel 及语义化设计令牌与全局字体。
     */
    public static void initLookAndFeel() {
        // 初始化并注册中英文思源黑体与 JetBrains Mono 等宽字体
        FontUtils.initGlobalFonts();

        String theme = getEffectiveTheme();
        boolean isDark = AppConstants.THEME_DARK.equalsIgnoreCase(theme);
        if (isDark) {
            com.formdev.flatlaf.themes.FlatMacDarkLaf.setup();
            UIManager.put("Tree.selectionBackground", Color.decode("#2f65ca"));
            UIManager.put("Tree.selectionInactiveBackground", Color.decode("#2f65ca"));
            UIManager.put("Tree.selectionForeground", Color.WHITE);
            UIManager.put("Tree.selectionInactiveForeground", Color.WHITE);
        } else {
            com.formdev.flatlaf.themes.FlatMacLightLaf.setup();
        }

        // 注册 Bovini 语义色彩字典
        registerSemanticTokens(isDark);

        // 启用 FlatLaf 的 UI 缩放支持
        FlatLaf.setUseNativeWindowDecorations(true);
    }

    private static void registerSemanticTokens(boolean isDark) {
        if (isDark) {
            UIManager.put("Bovini.success", new Color(0x30, 0xD1, 0x58));
            UIManager.put("Bovini.danger", new Color(0xFF, 0x45, 0x3A));
            UIManager.put("Bovini.warning", new Color(0xFF, 0x9F, 0x0A));
            UIManager.put("Bovini.info", new Color(0x0A, 0x84, 0xFF));
            UIManager.put("Bovini.ping", new Color(0x64, 0xD2, 0xFF));
        } else {
            UIManager.put("Bovini.success", new Color(0x28, 0xC8, 0x40));
            UIManager.put("Bovini.danger", new Color(0xFF, 0x5F, 0x56));
            UIManager.put("Bovini.warning", new Color(0xF4, 0xBB, 0x45));
            UIManager.put("Bovini.info", new Color(0x35, 0x74, 0xF0));
            UIManager.put("Bovini.ping", new Color(0x00, 0xBE, 0xBE));
        }
    }

    public static Color getSuccessColor() {
        Color c = UIManager.getColor("Bovini.success");
        return c != null ? c : (isDark() ? new Color(0x30, 0xD1, 0x58) : new Color(0x28, 0xC8, 0x40));
    }

    public static Color getDangerColor() {
        Color c = UIManager.getColor("Bovini.danger");
        return c != null ? c : (isDark() ? new Color(0xFF, 0x45, 0x3A) : new Color(0xFF, 0x5F, 0x56));
    }

    public static Color getWarningColor() {
        Color c = UIManager.getColor("Bovini.warning");
        return c != null ? c : (isDark() ? new Color(0xFF, 0x9F, 0x0A) : new Color(0xF4, 0xBB, 0x45));
    }

    public static Color getInfoColor() {
        Color c = UIManager.getColor("Bovini.info");
        return c != null ? c : (isDark() ? new Color(0x0A, 0x84, 0xFF) : new Color(0x35, 0x74, 0xF0));
    }

    public static Color getPingColor() {
        Color c = UIManager.getColor("Bovini.ping");
        return c != null ? c : (isDark() ? new Color(0x64, 0xD2, 0xFF) : new Color(0x00, 0xBE, 0xBE));
    }

    /**
     * 全局动态切换主题，实时应用到当前所有打开的窗口。
     */
    public static void switchThemeGlobal(String targetThemeId) {
        currentThemeOverride = targetThemeId;
        String effectiveTheme = getEffectiveTheme();
        boolean isDark = AppConstants.THEME_DARK.equalsIgnoreCase(effectiveTheme);
        if (isDark) {
            com.formdev.flatlaf.themes.FlatMacDarkLaf.setup();
        } else {
            com.formdev.flatlaf.themes.FlatMacLightLaf.setup();
        }

        registerSemanticTokens(isDark);

        // 更新所有打开的窗口
        for (Window window : Window.getWindows()) {
            SwingUtilities.updateComponentTreeUI(window);
        }

        // 通知所有终端组件更新主题
        SwingTerminalPanel.updateAllThemes();
    }

    /**
     * 为指定的 Dialog 应用当前主题。
     */
    public static void applyCurrentTheme(JDialog dialog) {
        if (dialog == null) return;
        SwingUtilities.updateComponentTreeUI(dialog);
    }

    /**
     * 为指定的 Dialog 应用指定的主题。
     */
    public static void applySpecificTheme(JDialog dialog, String themeId) {
        if (dialog == null) return;
        boolean isDark = AppConstants.THEME_DARK.equalsIgnoreCase(themeId);
        if (isDark) {
            com.formdev.flatlaf.themes.FlatMacDarkLaf.setup();
        } else {
            com.formdev.flatlaf.themes.FlatMacLightLaf.setup();
        }
        registerSemanticTokens(isDark);
        SwingUtilities.updateComponentTreeUI(dialog);
    }
}
