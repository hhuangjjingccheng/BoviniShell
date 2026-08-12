package com.jgl.bovinishell.controller;

import com.jgl.bovinishell.config.AppConfig;
import com.jgl.bovinishell.config.AppConfigManager;
import com.jgl.bovinishell.config.AppConstants;
import javafx.fxml.FXML;
import javafx.scene.control.Alert;
import javafx.scene.control.ComboBox;
import com.jgl.bovinishell.config.I18nKeys;
import com.jgl.bovinishell.utils.I18nUtils;
import com.jgl.bovinishell.utils.ThemeUtils;
import javafx.scene.control.ButtonType;
import javafx.scene.control.ButtonBar;
import com.jgl.bovinishell.utils.AppUtils;
import javafx.beans.property.BooleanProperty;
import javafx.beans.property.SimpleBooleanProperty;

/**
 * 通用设置页面的 Controller 控制器。
 * 负责管理语言设置及其他通用配置项。
 */
public class SettingsGeneralController implements ISettingsPage {

    private String pendingLangCode;
    private String originalLangCode;

    @FXML
    private ComboBox<String> langComboBox;


    /**
     * 初始化通用设置页面。
     * 加载语言选项下拉框和当前配置。
     */
    public void init() {
        String zhLang = I18nUtils.getString(I18nKeys.INDEX_SETTINGS_LANG_ZH);
        String enLang = I18nUtils.getString(I18nKeys.INDEX_SETTINGS_LANG_EN);

        langComboBox.getItems().addAll(zhLang, enLang);
        ThemeUtils.setupComboBoxCorners(langComboBox);
        
        AppConfig config = AppConfigManager.loadConfig();
        originalLangCode = config.getLanguage();
        if (AppConstants.LANG_EN_US.equals(originalLangCode) || "en".equals(originalLangCode)) {
            langComboBox.getSelectionModel().select(enLang);
        } else {
            langComboBox.getSelectionModel().select(zhLang);
        }

        langComboBox.getSelectionModel().selectedItemProperty().addListener((obs, oldVal, newVal) -> {
            if (newVal != null && !newVal.equals(oldVal)) {
                pendingLangCode = newVal.contains("English") || newVal.equals(enLang) ? AppConstants.LANG_EN_US : AppConstants.LANG_ZH_CN;
                dirty.set(!pendingLangCode.equals(originalLangCode));
            }
        });
    }

    /**
     * 应用通用设置更改。
     * 保存配置并在语言变更时提示用户重启应用。
     */
    @Override
    public void applyChanges() {
        if (pendingLangCode != null && !pendingLangCode.equals(originalLangCode)) {
            AppConfig config = AppConfigManager.loadConfig();
            config.setLanguage(pendingLangCode);
            AppConfigManager.saveConfig(config);
            
            originalLangCode = pendingLangCode;
            pendingLangCode = null;
            
            Alert alert = new Alert(Alert.AlertType.CONFIRMATION);
            ThemeUtils.applyCurrentTheme(alert);
            alert.setTitle(I18nUtils.getString(I18nKeys.INDEX_SETTINGS_TITLE));
            alert.setHeaderText(null);
            alert.setContentText(I18nUtils.getString(I18nKeys.INDEX_SETTINGS_MSG_RESTART));
            
            ButtonType exitBtn = new ButtonType(I18nUtils.getString(I18nKeys.INDEX_SETTINGS_BTN_RESTART_NOW), ButtonBar.ButtonData.OK_DONE);
            ButtonType laterBtn = new ButtonType("稍后", ButtonBar.ButtonData.CANCEL_CLOSE);
            alert.getButtonTypes().setAll(exitBtn, laterBtn);
            
            alert.showAndWait().ifPresent(type -> {
                if (type == exitBtn) {
                    AppUtils.restartApplication();
                }
            });
            
            dirty.set(false);
        }
    }

    /**
     * 取消通用设置更改。
     * 恢复原始配置并重置页面状态。
     */
    @Override
    public void cancelChanges() {
        pendingLangCode = null;
        String zhLang = I18nUtils.getString(I18nKeys.INDEX_SETTINGS_LANG_ZH);
        String enLang = I18nUtils.getString(I18nKeys.INDEX_SETTINGS_LANG_EN);
        
        if (AppConstants.LANG_EN_US.equals(originalLangCode) || "en".equals(originalLangCode)) {
            langComboBox.getSelectionModel().select(enLang);
        } else {
            langComboBox.getSelectionModel().select(zhLang);
        }
        dirty.set(false);
    }
    
    private final BooleanProperty dirty = new SimpleBooleanProperty(false);
    
    /**
     * 获取表示页面是否有未保存更改的属性。
     * @return 脏状态属性
     */
    @Override
    public BooleanProperty dirtyProperty() {
        return dirty;
    }
}
