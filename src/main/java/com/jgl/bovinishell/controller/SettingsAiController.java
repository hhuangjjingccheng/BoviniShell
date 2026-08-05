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
        providerComboBox.setItems(FXCollections.observableArrayList("OpenAI Compatible", "Ollama (Local)", "Gemini", "Custom Endpoint"));
        
        AppConfig config = AppConfigManager.loadConfig();
        
        originalProvider = config.getAiProvider();
        originalBaseUrl = config.getApiBaseUrl();
        originalApiKey = config.getApiKey();
        originalModelName = config.getModelName();
        
        providerComboBox.setValue(originalProvider != null ? originalProvider : "Gemini");
        baseUrlField.setText(originalBaseUrl != null ? originalBaseUrl : "https://generativelanguage.googleapis.com/v1beta/models");
        apiKeyField.setText(originalApiKey != null ? originalApiKey : "AQ.Ab8RN6JcLjigTbopi-xZ-4fP1v3UIJEV7e2FRIV3x-LX3mFwag");
        modelNameField.setText(originalModelName != null ? originalModelName : "gemini-flash-latest");
        
        providerComboBox.valueProperty().addListener((obs, oldVal, newVal) -> {
            if ("Gemini".equals(newVal)) {
                if (baseUrlField.getText().contains("api.openai.com") || baseUrlField.getText().contains("localhost:11434") || baseUrlField.getText().isEmpty()) {
                    baseUrlField.setText("https://generativelanguage.googleapis.com/v1beta/models");
                }
                if (modelNameField.getText().equals("gpt-4o-mini") || modelNameField.getText().equals("llama3") || modelNameField.getText().isEmpty()) {
                    modelNameField.setText("gemini-flash-latest");
                }
            } else if ("Ollama (Local)".equals(newVal)) {
                 if (baseUrlField.getText().contains("api.openai.com") || baseUrlField.getText().contains("googleapis.com") || baseUrlField.getText().isEmpty()) {
                    baseUrlField.setText("http://localhost:11434/v1");
                }
                if (modelNameField.getText().equals("gpt-4o-mini") || modelNameField.getText().startsWith("gemini") || modelNameField.getText().isEmpty()) {
                    modelNameField.setText("llama3");
                }
            } else if ("Custom Endpoint".equals(newVal)) {
                // 不自动覆盖用户自定义填写的内容，除非完全为空
            } else {
                 if (baseUrlField.getText().contains("googleapis.com") || baseUrlField.getText().contains("localhost:11434") || baseUrlField.getText().isEmpty()) {
                    baseUrlField.setText("https://api.openai.com/v1");
                }
                if (modelNameField.getText().equals("llama3") || modelNameField.getText().startsWith("gemini") || modelNameField.getText().isEmpty()) {
                    modelNameField.setText("gpt-4o-mini");
                }
            }
            checkDirty();
        });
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
