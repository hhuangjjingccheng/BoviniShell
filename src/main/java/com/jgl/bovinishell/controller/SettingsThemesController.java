package com.jgl.bovinishell.controller;

import com.jgl.bovinishell.config.AppConfig;
import com.jgl.bovinishell.config.AppConfigManager;
import com.jgl.bovinishell.config.AppConstants;
import com.jgl.bovinishell.core.AppContext;
import com.jgl.bovinishell.ui.MacThemeHelper;
import com.jgl.bovinishell.ui.theme.ThemeExtensionPoint;
import javafx.fxml.FXML;
import javafx.scene.Scene;
import javafx.scene.control.CheckBox;
import javafx.scene.control.ListView;
import java.net.URL;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import com.jgl.bovinishell.config.I18nKeys;
import com.jgl.bovinishell.utils.I18nUtils;
import com.jgl.bovinishell.utils.ThemeUtils;

public class SettingsThemesController implements ISettingsPage {


    @FXML
    private ListView<String> themeListView;

    @FXML
    private CheckBox syncOsThemeCheckBox;

    private String pendingThemeId;
    private Boolean pendingSyncOsTheme;

    public void init() {
        AppConfig config = AppConfigManager.loadConfig();
        
        Map<String, String> themeNameMap = new HashMap<>();
        themeNameMap.put(I18nUtils.getString(I18nKeys.SETTINGS_THEMES_LIGHT), AppConstants.THEME_LIGHT);
        themeNameMap.put(I18nUtils.getString(I18nKeys.SETTINGS_THEMES_DARK), AppConstants.THEME_DARK);
        
        List<ThemeExtensionPoint> themePlugins = 
            AppContext.getPluginManager().getExtensions(ThemeExtensionPoint.class);
        
        for (ThemeExtensionPoint tp : themePlugins) {
            themeNameMap.put(tp.getThemeName(), tp.getThemeId());
        }

        themeListView.getItems().addAll(themeNameMap.keySet());
        
        String currentThemeName = I18nUtils.getString(I18nKeys.SETTINGS_THEMES_LIGHT);
        for (Map.Entry<String, String> entry : themeNameMap.entrySet()) {
            if (entry.getValue().equalsIgnoreCase(config.getTheme())) {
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
                
                pendingThemeId = newThemeId;
                updateDirtyState();
            }
        });

        syncOsThemeCheckBox.setSelected(config.isSyncOsTheme());
        syncOsThemeCheckBox.selectedProperty().addListener((obs, oldVal, newVal) -> {
            pendingSyncOsTheme = newVal;
            updateDirtyState();
        });
    }

    private void updateDirtyState() {
        AppConfig savedConfig = AppConfigManager.loadConfig();
        String currentTheme = pendingThemeId != null ? pendingThemeId : savedConfig.getTheme();
        boolean currentSync = pendingSyncOsTheme != null ? pendingSyncOsTheme : savedConfig.isSyncOsTheme();
        
        boolean isDirty = !currentTheme.equals(savedConfig.getTheme()) || 
                          currentSync != savedConfig.isSyncOsTheme();
        dirty.set(isDirty);
    }

    @Override
    public void applyChanges() {
        if (dirty.get()) {
            AppConfig config = AppConfigManager.loadConfig();
            if (pendingThemeId != null) {
                config.setTheme(pendingThemeId);
            }
            if (pendingSyncOsTheme != null) {
                config.setSyncOsTheme(pendingSyncOsTheme);
            }
            AppConfigManager.saveConfig(config);
            
            pendingThemeId = null;
            pendingSyncOsTheme = null;
            dirty.set(false);
        }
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
