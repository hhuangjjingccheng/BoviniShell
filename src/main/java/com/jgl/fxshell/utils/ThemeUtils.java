package com.jgl.fxshell.utils;

import com.jgl.fxshell.config.AppConfig;
import com.jgl.fxshell.config.AppConfigManager;
import com.jgl.fxshell.core.AppContext;
import com.jgl.fxshell.ui.theme.ThemeExtensionPoint;
import javafx.scene.Scene;
import javafx.scene.control.DialogPane;

import java.net.URL;
import java.util.List;

/**
 * 主题工具类，用于统一向 Scene 或 DialogPane 注入基础样式和当前选中的主题样式。
 */
public class ThemeUtils {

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
                if (themeUrl != null && !stylesheets.contains(themeUrl.toExternalForm())) {
                    stylesheets.add(themeUrl.toExternalForm());
                }
                break;
            }
        }
    }
}
