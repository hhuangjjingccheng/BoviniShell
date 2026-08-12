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
import javafx.beans.property.BooleanProperty;
import javafx.beans.property.SimpleBooleanProperty;

/**
 * 主题设置页面的控制器。
 * 负责管理主题切换以及是否跟随操作系统的外观。
 */
public class SettingsThemesController implements ISettingsPage {


    @FXML
    private ListView<String> themeListView;

    @FXML
    private CheckBox syncOsThemeCheckBox;

    private String pendingThemeId;
    private Boolean pendingSyncOsTheme;

    /**
     * 初始化主题设置页面。
     */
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

    /**
     * 更新配置脏状态，如果与当前保存的配置不同，则标记为已修改。
     */
    private void updateDirtyState() {
        AppConfig savedConfig = AppConfigManager.loadConfig();
        String currentTheme = pendingThemeId != null ? pendingThemeId : savedConfig.getTheme();
        boolean currentSync = pendingSyncOsTheme != null ? pendingSyncOsTheme : savedConfig.isSyncOsTheme();
        
        boolean isDirty = !currentTheme.equals(savedConfig.getTheme()) || 
                          currentSync != savedConfig.isSyncOsTheme();
        dirty.set(isDirty);
    }

    /**
     * 应用更改。将选中的主题和同步设置保存到配置中。
     */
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

    /**
     * 取消更改。重置未保存的修改。
     */
    @Override
    public void cancelChanges() {
        // SettingsDialogController 负责处理主题的回退
        dirty.set(false);
    }
    
    private final BooleanProperty dirty = new SimpleBooleanProperty(false);
    
    /**
     * 获取脏状态属性，用于判断设置是否被修改。
     * @return 脏状态属性
     */
    @Override
    public BooleanProperty dirtyProperty() {
        return dirty;
    }
}
