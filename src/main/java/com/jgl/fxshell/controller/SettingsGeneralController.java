package com.jgl.fxshell.controller;

import com.jgl.fxshell.config.AppConfig;
import com.jgl.fxshell.config.AppConfigManager;
import com.jgl.fxshell.config.AppConstants;
import javafx.fxml.FXML;
import javafx.scene.control.Alert;
import javafx.scene.control.ComboBox;
import com.jgl.fxshell.config.I18nKeys;
import com.jgl.fxshell.utils.I18nUtils;

public class SettingsGeneralController {

    @FXML
    private ComboBox<String> langComboBox;


    public void init() {
        String zhLang = I18nUtils.getString(I18nKeys.INDEX_SETTINGS_LANG_ZH);
        String enLang = I18nUtils.getString(I18nKeys.INDEX_SETTINGS_LANG_EN);

        langComboBox.getItems().addAll(zhLang, enLang);
        
        AppConfig config = AppConfigManager.loadConfig();
        if (AppConstants.LANG_EN_US.equals(config.getLanguage()) || "en".equals(config.getLanguage())) {
            langComboBox.getSelectionModel().select(enLang);
        } else {
            langComboBox.getSelectionModel().select(zhLang);
        }

        langComboBox.getSelectionModel().selectedItemProperty().addListener((obs, oldVal, newVal) -> {
            if (newVal != null && !newVal.equals(oldVal)) {
                String newLang = newVal.contains("English") || newVal.equals(enLang) ? AppConstants.LANG_EN_US : AppConstants.LANG_ZH_CN;
                if (!newLang.equals(config.getLanguage())) {
                    config.setLanguage(newLang);
                    AppConfigManager.saveConfig(config);
                    
                    Alert alert = new Alert(Alert.AlertType.INFORMATION);
                    alert.setTitle(I18nUtils.getString(I18nKeys.INDEX_SETTINGS_TITLE));
                    alert.setHeaderText(null);
                    alert.setContentText(I18nUtils.getString(I18nKeys.INDEX_SETTINGS_MSG_RESTART));
                    alert.showAndWait();
                }
            }
        });
    }
}
