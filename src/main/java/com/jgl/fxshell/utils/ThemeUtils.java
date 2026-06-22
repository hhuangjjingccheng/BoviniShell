package com.jgl.fxshell.utils;

import com.jgl.fxshell.config.AppConfig;
import com.jgl.fxshell.config.AppConfigManager;
import com.jgl.fxshell.core.AppContext;
import com.jgl.fxshell.ui.MacThemeHelper;
import com.jgl.fxshell.ui.theme.ThemeExtensionPoint;
import javafx.scene.Scene;
import javafx.scene.control.DialogPane;

import java.net.URL;
import java.util.List;
import java.util.Set;
import java.util.HashSet;

/**
 * 主题工具类，用于统一向 Scene 或 DialogPane 注入基础样式和当前选中的主题样式。
 */
public class ThemeUtils {

    private static final Set<String> appliedThemeStylesheets = new HashSet<>();

    private static final String[] BASE_CSS_FILES = {
        "base.css", "layout.css", "tabs.css", "sidebar.css", 
        "components.css", "sftp.css", "notifications.css", "system-info.css"
    };

    /**
     * 为指定的 Scene 应用全局基础 CSS 以及当前选中的主题 CSS。
     */
    public static void applyCurrentTheme(Scene scene) {
        if (scene == null) return;
        
        for (String file : BASE_CSS_FILES) {
            URL cssUrl = ThemeUtils.class.getResource("/css/" + file);
            if (cssUrl != null && !scene.getStylesheets().contains(cssUrl.toExternalForm())) {
                scene.getStylesheets().add(cssUrl.toExternalForm());
            }
        }
        
        applyThemeExtension(scene.getStylesheets());
    }

    /**
     * 为指定的 DialogPane 应用全局基础 CSS 以及当前选中的主题 CSS。
     */
    public static void applyCurrentTheme(DialogPane dialogPane) {
        if (dialogPane == null) return;
        
        for (String file : BASE_CSS_FILES) {
            URL cssUrl = ThemeUtils.class.getResource("/css/" + file);
            if (cssUrl != null && !dialogPane.getStylesheets().contains(cssUrl.toExternalForm())) {
                dialogPane.getStylesheets().add(cssUrl.toExternalForm());
            }
        }
        
        applyThemeExtension(dialogPane.getStylesheets());
    }

    private static void applyThemeExtension(javafx.collections.ObservableList<String> stylesheets) {
        AppConfig config = AppConfigManager.loadConfig();
        if (AppContext.getPluginManager() == null) return; // 防止过早调用
        
        List<ThemeExtensionPoint> themes = AppContext.getPluginManager().getExtensions(ThemeExtensionPoint.class);
        for (ThemeExtensionPoint theme : themes) {
            if (theme.getThemeId().equals(config.getTheme())) {
                URL themeUrl = theme.getStylesheetUrl();
                if (themeUrl != null) {
                    String urlStr = themeUrl.toExternalForm();
                    if (!stylesheets.contains(urlStr)) {
                        stylesheets.add(urlStr);
                    }
                    appliedThemeStylesheets.add(urlStr);
                }
                break;
            }
        }
    }

    /**
     * 全局动态切换主题，应用到当前所有打开的窗口。
     * 移除所有已知的主题 CSS，并应用指定的新主题。
     */
    public static void switchThemeGlobal(String newThemeId) {
        if (AppContext.getPluginManager() == null) return;
        List<ThemeExtensionPoint> themePlugins = AppContext.getPluginManager().getExtensions(ThemeExtensionPoint.class);
        
        for (javafx.stage.Window window : javafx.stage.Window.getWindows()) {
            Scene scene = window.getScene();
            if (scene != null) {
                // 移除之前应用过的所有主题
                scene.getStylesheets().removeAll(appliedThemeStylesheets);
                
                // 同时也尝试移除当前可用插件提供的主题（防御性移除）
                for (ThemeExtensionPoint tp : themePlugins) {
                    URL url = tp.getStylesheetUrl();
                    if (url != null) {
                        scene.getStylesheets().remove(url.toExternalForm());
                    }
                }
                
                // 添加新主题
                for (ThemeExtensionPoint tp : themePlugins) {
                    if (tp.getThemeId().equals(newThemeId)) {
                        URL url = tp.getStylesheetUrl();
                        if (url != null) {
                            String urlStr = url.toExternalForm();
                            if (!scene.getStylesheets().contains(urlStr)) {
                                scene.getStylesheets().add(urlStr);
                            }
                            appliedThemeStylesheets.add(urlStr);
                        }
                        break;
                    }
                }
            }
        }
        
        // 动态切换 macOS 原生标题栏颜色
        if (System.getProperty("os.name", "").toLowerCase().contains("mac")) {
            AppConfig currentConfig = AppConfigManager.loadConfig();
            if (currentConfig.isSyncOsTheme()) {
                MacThemeHelper.setAppearance(null);
            } else {
                MacThemeHelper.setAppearance(newThemeId != null && newThemeId.toLowerCase().contains("dark"));
            }
        }
    }
}
