package com.jgl.bovinishell.utils;

import com.formdev.flatlaf.FlatLaf;
import com.jgl.bovinishell.config.AppConfig;
import com.jgl.bovinishell.config.AppConfigManager;
import com.jgl.bovinishell.config.AppConstants;
import com.jgl.bovinishell.ui.SwingTerminalPanel;

import javax.swing.*;
import java.awt.*;
import java.io.BufferedReader;
import java.io.InputStreamReader;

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
            return isSystemDarkMode() ? AppConstants.THEME_DARK : AppConstants.THEME_LIGHT;
        }
        return config.getTheme() != null ? config.getTheme() : AppConstants.THEME_LIGHT;
    }

    /**
     * 检测 macOS 系统当前是否处于深色 (Dark) 模式。
     * <p>
     * 不依赖 JNA：优先使用 JDK 原生桌面属性 {@code macosx.appearance}（真实 GUI 会话中返回
     * {@code NSAppearanceNameAqua} / {@code NSAppearanceNameDarkAqua}）；若不可用则回退到
     * {@code defaults read -g AppleInterfaceStyle} 命令。非 Mac 平台恒返回 false。
     *
     * @return true 表示系统处于深色模式
     */
    private static boolean isSystemDarkMode() {
        if (!System.getProperty("os.name", "").toLowerCase().contains("mac")) {
            return false;
        }
        // 优先：JDK 原生桌面属性
        try {
            Object appearance = Toolkit.getDefaultToolkit().getDesktopProperty("macosx.appearance");
            if (appearance instanceof String) {
                return "NSAppearanceNameDarkAqua".equals(appearance);
            }
        } catch (Throwable ignored) {
        }
        // 回退：读取系统全局外观设置
        try {
            Process process = new ProcessBuilder("defaults", "read", "-g", "AppleInterfaceStyle").start();
            try (BufferedReader reader = new BufferedReader(
                    new InputStreamReader(process.getInputStream()))) {
                String line = reader.readLine();
                return line != null && line.trim().equalsIgnoreCase("Dark");
            }
        } catch (Exception ignored) {
        }
        return false;
    }

    /**
     * 初始化 FlatLaf Look and Feel。
     */
    public static void initLookAndFeel() {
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
        // 注：macOS 窗口标题栏外观统一在 BoviniShellLauncher.main() 中、AWT/Swing 初始化之前，
        // 通过 System.setProperty("apple.awt.application.appearance", ...) 设置（详见 FlatLaf macOS 文档），
        // 由 macOS 原生处理，无需 JNA / BouncyCastle 等额外依赖，也不再需要运行时强制 setAppearance。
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
        // 注：macOS 标题栏外观在启动时就绪（apple.awt.application.appearance），由系统驱动；
        // 此处仅切换 FlatLaf 自身主题与内容，无需（也无法）在运行时强制原生标题栏外观。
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
        SwingUtilities.updateComponentTreeUI(dialog);
    }
}
