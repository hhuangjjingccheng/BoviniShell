package com.jgl.fxshell.controller;

import com.jgl.fxshell.config.AppConfig;
import com.jgl.fxshell.config.AppConfigManager;
import com.jgl.fxshell.config.AppConstants;
import com.jgl.fxshell.core.AppContext;
import com.jgl.fxshell.ui.MacThemeHelper;
import com.jgl.fxshell.ui.theme.ThemeExtensionPoint;
import javafx.fxml.FXML;
import javafx.scene.Scene;
import javafx.scene.control.CheckBox;
import javafx.scene.control.ListView;
import java.net.URL;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import com.jgl.fxshell.config.I18nKeys;
import com.jgl.fxshell.utils.I18nUtils;
import com.jgl.fxshell.utils.ThemeUtils;

public class SettingsThemesController implements ISettingsPage {


    @FXML
    private ListView<String> themeListView;

    @FXML
    private CheckBox syncOsThemeCheckBox;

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
                    // 实时无缝切换主题预览，应用到所有打开的窗口
                    ThemeUtils.switchThemeGlobal(newThemeId);
                    updateDirtyState(config);
                }
            }
        });

        syncOsThemeCheckBox.setSelected(config.isSyncOsTheme());
        syncOsThemeCheckBox.selectedProperty().addListener((obs, oldVal, newVal) -> {
            if (newVal != config.isSyncOsTheme()) {
                config.setSyncOsTheme(newVal);
                
                // 实时无缝切换标题栏主题
                if (System.getProperty("os.name", "").toLowerCase().contains("mac")) {
                    if (newVal) {
                        MacThemeHelper.setAppearance(null);
                    } else {
                        String themeName = config.getTheme();
                        MacThemeHelper.setAppearance(themeName != null && themeName.toLowerCase().contains("dark"));
                    }
                }
                
                updateDirtyState(config);
            }
        });
    }

    private void updateDirtyState(AppConfig currentConfig) {
        AppConfig savedConfig = AppConfigManager.loadConfig();
        boolean isDirty = !currentConfig.getTheme().equals(savedConfig.getTheme()) || 
                          currentConfig.isSyncOsTheme() != savedConfig.isSyncOsTheme();
        dirty.set(isDirty);
    }

    @Override
    public void applyChanges() {
        // Theme previews are already applied visually, config is saved by SettingsDialogController
        dirty.set(false);
    }

    @Override
    public void cancelChanges() {
        // SettingsDialogController handles reverting the theme
        dirty.set(false);
    }
    
    private final javafx.beans.property.BooleanProperty dirty = new javafx.beans.property.SimpleBooleanProperty(false);
    
    @Override
    public javafx.beans.property.BooleanProperty dirtyProperty() {
        return dirty;
    }
}
