package com.jgl.fxshell.controller;

import com.jgl.fxshell.config.AppConfig;
import com.jgl.fxshell.config.AppConfigManager;
import com.jgl.fxshell.config.AppConstants;
import com.jgl.fxshell.core.AppContext;
import com.jgl.fxshell.ui.theme.ThemeExtensionPoint;
import javafx.fxml.FXML;
import javafx.scene.Scene;
import javafx.scene.control.ListView;
import java.net.URL;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import com.jgl.fxshell.config.I18nKeys;
import com.jgl.fxshell.utils.I18nUtils;

public class SettingsThemesController {


    @FXML
    private ListView<String> themeListView;

    public void init() {
        AppConfig config = AppConfigManager.loadConfig();
        
        Map<String, String> themeNameMap = new HashMap<>();
        themeNameMap.put(I18nUtils.getString(I18nKeys.SETTINGS_THEMES_LIGHT), AppConstants.THEME_LIGHT);
        
        List<ThemeExtensionPoint> themePlugins = 
            AppContext.getPluginManager().getExtensions(ThemeExtensionPoint.class);
        
        for (ThemeExtensionPoint tp : themePlugins) {
            themeNameMap.put(tp.getThemeName(), tp.getThemeId());
        }

        themeListView.getItems().addAll(themeNameMap.keySet());
        
        String currentThemeName = I18nUtils.getString(I18nKeys.SETTINGS_THEMES_LIGHT);
        for (Map.Entry<String, String> entry : themeNameMap.entrySet()) {
            if (entry.getValue().equals(config.getTheme())) {
                currentThemeName = entry.getKey();
                break;
            }
        }
        themeListView.getSelectionModel().select(currentThemeName);

        themeListView.getSelectionModel().selectedItemProperty().addListener((obs, oldVal, newVal) -> {
            if (newVal != null && !newVal.equals(oldVal)) {
                String newThemeId = themeNameMap.get(newVal);
                if (newThemeId == null) {
                    newThemeId = AppConstants.THEME_LIGHT;
                }
                
                if (!newThemeId.equals(config.getTheme())) {
                    config.setTheme(newThemeId);
                    AppConfigManager.saveConfig(config);
                    
                    // 实时无缝切换主题，应用到所有打开的窗口
                    for (javafx.stage.Window window : javafx.stage.Window.getWindows()) {
                        Scene scene = window.getScene();
                        if (scene != null) {
                            // 先移除所有已知的插件主题 CSS
                            for (ThemeExtensionPoint tp : themePlugins) {
                                URL url = tp.getStylesheetUrl();
                                if (url != null) {
                                    scene.getStylesheets().remove(url.toExternalForm());
                                }
                            }
                            
                            // 添加新选中的主题 CSS
                            for (ThemeExtensionPoint tp : themePlugins) {
                                if (tp.getThemeId().equals(newThemeId)) {
                                    URL url = tp.getStylesheetUrl();
                                    if (url != null) {
                                        if (!scene.getStylesheets().contains(url.toExternalForm())) {
                                            scene.getStylesheets().add(url.toExternalForm());
                                        }
                                    }
                                    break;
                                }
                            }
                        }
                    }
                }
            }
        });
    }
}
