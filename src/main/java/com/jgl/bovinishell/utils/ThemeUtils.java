package com.jgl.bovinishell.utils;

import com.formdev.flatlaf.FlatDarkLaf;
import com.formdev.flatlaf.FlatLightLaf;
import com.formdev.flatlaf.FlatLaf;
import com.jgl.bovinishell.config.AppConfig;
import com.jgl.bovinishell.config.AppConfigManager;
import com.jgl.bovinishell.config.AppConstants;
import com.jgl.bovinishell.core.AppContext;
import com.jgl.bovinishell.ui.MacThemeHelper;
import com.jgl.bovinishell.ui.SwingTerminalPanel;
import com.jgl.bovinishell.ui.theme.ThemeExtensionPoint;

import javax.swing.*;
import java.awt.*;
import java.util.List;
import java.util.Set;
import java.util.HashSet;

/**
 * 主题工具类，用于统一应用 FlatLaf 主题。
 */
public class ThemeUtils {

    private static String currentThemeOverride = null;

    /**
     * 计算当前生效的主题 ID (考虑跟随电脑系统的主题设置)。
     */
    public static String getEffectiveTheme() {
        if (currentThemeOverride != null) {
            return currentThemeOverride;
        }
        AppConfig config = AppConfigManager.loadConfig();
        if (config.isSyncOsTheme()) {
            return MacThemeHelper.isSystemDarkMode() ? AppConstants.THEME_DARK : AppConstants.THEME_LIGHT;
        }
        return config.getTheme() != null ? config.getTheme() : AppConstants.THEME_LIGHT;
    }

    /**
     * 初始化 FlatLaf Look and Feel。
     */
    public static void initLookAndFeel() {
        System.setProperty("apple.awt.application.name", "BoviniShell");
        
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
        // 启用 FlatLaf 的 UI 缩放支持
        FlatLaf.setUseNativeWindowDecorations(true);

        if (System.getProperty("os.name", "").toLowerCase().contains("mac")) {
            AppConfig currentConfig = AppConfigManager.loadConfig();
            if (currentConfig.isSyncOsTheme()) {
                System.setProperty("apple.awt.application.appearance", "system");
                MacThemeHelper.setAppearance(MacThemeHelper.isSystemDarkMode());
            } else {
                MacThemeHelper.setAppearance(isDark);
            }
        }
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

        // 更新所有打开的窗口
        for (Window window : Window.getWindows()) {
            SwingUtilities.updateComponentTreeUI(window);
        }

        // 动态无缝切换 macOS 原生标题栏外观
        if (System.getProperty("os.name", "").toLowerCase().contains("mac")) {
            AppConfig currentConfig = AppConfigManager.loadConfig();
            if (currentConfig.isSyncOsTheme()) {
                MacThemeHelper.setAppearance(MacThemeHelper.isSystemDarkMode());
            } else {
                MacThemeHelper.setAppearance(isDark);
            }
        }

        // 通知所有终端组件更新主题
        SwingTerminalPanel.updateAllThemes();

        // 通知插件主题扩展
        if (AppContext.getPluginManager() != null) {
            List<ThemeExtensionPoint> themePlugins = AppContext.getPluginManager().getExtensions(ThemeExtensionPoint.class);
            for (ThemeExtensionPoint tp : themePlugins) {
                // 插件主题扩展可以在这里处理
            }
        }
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
        SwingUtilities.updateComponentTreeUI(dialog);
    }
}
