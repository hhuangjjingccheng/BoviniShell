package com.jgl.bovinishell.controller;

import com.jgl.bovinishell.config.AppConfig;
import com.jgl.bovinishell.config.AppConfigManager;
import com.jgl.bovinishell.config.AppConstants;
import javafx.fxml.FXML;
import javafx.scene.control.Alert;
import javafx.scene.control.ComboBox;
import com.jgl.bovinishell.config.I18nKeys;
import com.jgl.bovinishell.utils.I18nUtils;

public class SettingsGeneralController implements ISettingsPage {

    private String pendingLangCode;
    private String originalLangCode;

    @FXML
    private ComboBox<String> langComboBox;


    public void init() {
        String zhLang = I18nUtils.getString(I18nKeys.INDEX_SETTINGS_LANG_ZH);
        String enLang = I18nUtils.getString(I18nKeys.INDEX_SETTINGS_LANG_EN);

        langComboBox.getItems().addAll(zhLang, enLang);
        com.jgl.bovinishell.utils.ThemeUtils.setupComboBoxCorners(langComboBox);
        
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

    @Override
    public void applyChanges() {
        if (pendingLangCode != null && !pendingLangCode.equals(originalLangCode)) {
            AppConfig config = AppConfigManager.loadConfig();
            config.setLanguage(pendingLangCode);
            AppConfigManager.saveConfig(config);
            
            originalLangCode = pendingLangCode;
            pendingLangCode = null;
            
            Alert alert = new Alert(Alert.AlertType.CONFIRMATION);
            com.jgl.bovinishell.utils.ThemeUtils.applyCurrentTheme(alert);
            alert.setTitle(I18nUtils.getString(I18nKeys.INDEX_SETTINGS_TITLE));
            alert.setHeaderText(null);
            alert.setContentText(I18nUtils.getString(I18nKeys.INDEX_SETTINGS_MSG_RESTART));
            
            javafx.scene.control.ButtonType exitBtn = new javafx.scene.control.ButtonType(I18nUtils.getString(I18nKeys.INDEX_SETTINGS_BTN_RESTART_NOW), javafx.scene.control.ButtonBar.ButtonData.OK_DONE);
            javafx.scene.control.ButtonType laterBtn = new javafx.scene.control.ButtonType("稍后", javafx.scene.control.ButtonBar.ButtonData.CANCEL_CLOSE);
            alert.getButtonTypes().setAll(exitBtn, laterBtn);
            
            alert.showAndWait().ifPresent(type -> {
                if (type == exitBtn) {
                    com.jgl.bovinishell.utils.AppUtils.restartApplication();
                }
            });
            
            dirty.set(false);
        }
    }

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
    
    private final javafx.beans.property.BooleanProperty dirty = new javafx.beans.property.SimpleBooleanProperty(false);
    
    @Override
    public javafx.beans.property.BooleanProperty dirtyProperty() {
        return dirty;
    }
}
