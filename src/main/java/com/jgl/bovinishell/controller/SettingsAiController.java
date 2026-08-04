package com.jgl.bovinishell.controller;

import com.jgl.bovinishell.config.AppConfig;
import com.jgl.bovinishell.config.AppConfigManager;
import javafx.beans.property.BooleanProperty;
import javafx.beans.property.SimpleBooleanProperty;
import javafx.collections.FXCollections;
import javafx.fxml.FXML;
import javafx.scene.control.ComboBox;
import javafx.scene.control.PasswordField;
import javafx.scene.control.TextField;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

public class SettingsAiController implements ISettingsPage {
    private static final Logger log = LoggerFactory.getLogger(SettingsAiController.class);

    @FXML
    private ComboBox<String> providerComboBox;

    @FXML
    private TextField baseUrlField;

    @FXML
    private PasswordField apiKeyField;

    @FXML
    private TextField modelNameField;

    private final BooleanProperty dirty = new SimpleBooleanProperty(false);
    
    private String originalProvider;
    private String originalBaseUrl;
    private String originalApiKey;
    private String originalModelName;

    public void init() {
        providerComboBox.setItems(FXCollections.observableArrayList("OpenAI Compatible", "Ollama (Local)"));
        
        AppConfig config = AppConfigManager.loadConfig();
        
        originalProvider = config.getAiProvider();
        originalBaseUrl = config.getApiBaseUrl();
        originalApiKey = config.getApiKey();
        originalModelName = config.getModelName();
        
        providerComboBox.setValue(originalProvider != null ? originalProvider : "OpenAI Compatible");
        baseUrlField.setText(originalBaseUrl != null ? originalBaseUrl : "https://api.openai.com/v1");
        apiKeyField.setText(originalApiKey != null ? originalApiKey : "");
        modelNameField.setText(originalModelName != null ? originalModelName : "gpt-4o-mini");
        
        providerComboBox.valueProperty().addListener((obs, oldVal, newVal) -> checkDirty());
        baseUrlField.textProperty().addListener((obs, oldVal, newVal) -> checkDirty());
        apiKeyField.textProperty().addListener((obs, oldVal, newVal) -> checkDirty());
        modelNameField.textProperty().addListener((obs, oldVal, newVal) -> checkDirty());
    }

    private void checkDirty() {
        boolean isDirty = !providerComboBox.getValue().equals(originalProvider) ||
                !baseUrlField.getText().equals(originalBaseUrl) ||
                !apiKeyField.getText().equals(originalApiKey) ||
                !modelNameField.getText().equals(originalModelName);
        dirty.set(isDirty);
    }

    @Override
    public BooleanProperty dirtyProperty() {
        return dirty;
    }

    @Override
    public void applyChanges() {
        AppConfig config = AppConfigManager.loadConfig();
        config.setAiProvider(providerComboBox.getValue());
        config.setApiBaseUrl(baseUrlField.getText());
        config.setApiKey(apiKeyField.getText());
        config.setModelName(modelNameField.getText());
        
        AppConfigManager.saveConfig(config);
        
        originalProvider = config.getAiProvider();
        originalBaseUrl = config.getApiBaseUrl();
        originalApiKey = config.getApiKey();
        originalModelName = config.getModelName();
        
        dirty.set(false);
        log.info("AI settings applied and saved.");
    }

    @Override
    public void cancelChanges() {
        providerComboBox.setValue(originalProvider);
        baseUrlField.setText(originalBaseUrl);
        apiKeyField.setText(originalApiKey);
        modelNameField.setText(originalModelName);
        dirty.set(false);
    }
}
