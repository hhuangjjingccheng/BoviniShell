package com.jgl.fxshell.controller;

import com.jgl.fxshell.config.AppConfig;
import com.jgl.fxshell.config.AppConfigManager;
import com.jgl.fxshell.config.AppConstants;
import javafx.fxml.FXML;
import javafx.scene.control.Alert;
import javafx.scene.control.ComboBox;
import java.util.ResourceBundle;

public class SettingsGeneralController {

    @FXML
    private ComboBox<String> langComboBox;

    private static final ResourceBundle BUNDLE = ResourceBundle.getBundle(AppConstants.RESOURCE_BUNDLE_NAME);

    public void init() {
        String zhLang = BUNDLE.getString("index.settings.lang.zh");
        String enLang = BUNDLE.getString("index.settings.lang.en");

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
                    alert.setTitle(BUNDLE.getString("index.settings.title"));
                    alert.setHeaderText(null);
                    alert.setContentText(BUNDLE.getString("index.settings.restart.msg"));
                    alert.showAndWait();
                }
            }
        });
    }
}
