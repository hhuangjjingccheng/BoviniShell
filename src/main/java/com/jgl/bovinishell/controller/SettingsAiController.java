package com.jgl.bovinishell.controller;

import com.jgl.bovinishell.config.ActiveAiConfig;
import com.jgl.bovinishell.config.AiConfig;
import com.jgl.bovinishell.config.AiConfigManager;
import com.jgl.bovinishell.config.AppConfig;
import com.jgl.bovinishell.config.AppConfigManager;
import javafx.application.Platform;
import javafx.beans.property.BooleanProperty;
import javafx.beans.property.SimpleBooleanProperty;
import javafx.collections.FXCollections;
import javafx.event.ActionEvent;
import javafx.fxml.FXML;
import javafx.scene.control.Button;
import javafx.scene.control.ComboBox;
import javafx.scene.control.Label;
import javafx.scene.control.PasswordField;
import javafx.scene.control.TextField;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;

import com.jgl.bovinishell.config.ProxyConfig;
import com.jgl.bovinishell.utils.AiProxyUtils;
import com.jgl.bovinishell.utils.ThemeUtils;
import javafx.scene.control.Alert;
import javafx.scene.control.CheckBox;
import java.net.http.HttpTimeoutException;
import java.util.concurrent.TimeoutException;
import java.net.ConnectException;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;

/**
 * AI 设置页面控制器。
 * 负责管理 AI 服务提供商、别名、接口地址及密钥等配置。
 */
public class SettingsAiController implements ISettingsPage {
    private static final Logger log = LoggerFactory.getLogger(SettingsAiController.class);

    @FXML private ComboBox<String> providerComboBox;
    @FXML private Button addProviderBtn;
    @FXML private ComboBox<String> aliasComboBox;
    @FXML private Button generateAliasBtn;
    @FXML private TextField baseUrlField;
    @FXML private PasswordField apiKeyField;
    @FXML
    private TextField modelNameField;
    @FXML
    private Button testConnBtn;
    @FXML
    private Label testResultLabel;

    private final BooleanProperty dirty = new SimpleBooleanProperty(false);
    
    private ActiveAiConfig originalAiConfig;
    private Map<String, List<AiConfig>> allAiConfigs;
    
    private boolean isUpdatingUi = false;

    /**
     * 初始化 AI 设置页面。
     * 加载现有的 AI 配置并设置 UI 组件的监听器。
     */
    public void init() {
        providerComboBox.setItems(FXCollections.observableArrayList("OpenAI", "Ollama", "Gemini", "CustomEndpoint"));
        
        AppConfig config = AppConfigManager.loadConfig();
        originalAiConfig = config.getAi_config();
        
        allAiConfigs = AiConfigManager.loadConfigs();
        
        String provider = (originalAiConfig != null && originalAiConfig.getProviderName() != null) ? originalAiConfig.getProviderName() : "Gemini";
        String alias = (originalAiConfig != null && originalAiConfig.getName() != null) ? originalAiConfig.getName() : null;
        if (alias == null || alias.isEmpty()) alias = generateUniqueAlias(provider);
        
        providerComboBox.setValue(provider);
        loadProviderAliases(provider);
        aliasComboBox.setValue(alias);
        
        loadAiConfig(provider, alias);
        
        providerComboBox.valueProperty().addListener((obs, oldVal, newVal) -> {
            if (isUpdatingUi) return;
            loadProviderAliases(newVal);
            String firstAlias = aliasComboBox.getItems().isEmpty() ? generateUniqueAlias(newVal) : aliasComboBox.getItems().get(0);
            aliasComboBox.setValue(firstAlias);
            loadAiConfig(newVal, firstAlias);
            checkDirty();
        });
        
        aliasComboBox.valueProperty().addListener((obs, oldVal, newVal) -> {
            if (isUpdatingUi) return;
            loadAiConfig(providerComboBox.getValue(), newVal);
            checkDirty();
        });
        
        aliasComboBox.getEditor().textProperty().addListener((obs, oldVal, newVal) -> {
            if (isUpdatingUi) return;
            checkDirty();
        });

        providerComboBox.getEditor().textProperty().addListener((obs, oldVal, newVal) -> {
            if (isUpdatingUi) return;
            checkDirty();
        });

        baseUrlField.textProperty().addListener((obs, oldVal, newVal) -> checkDirty());
        apiKeyField.textProperty().addListener((obs, oldVal, newVal) -> checkDirty());
        modelNameField.textProperty().addListener((obs, oldVal, newVal) -> checkDirty());
    }

    private void loadProviderAliases(String provider) {
        isUpdatingUi = true;
        List<AiConfig> configs = allAiConfigs.get(provider);
        if (configs != null && !configs.isEmpty()) {
            aliasComboBox.setItems(FXCollections.observableArrayList(
                    configs.stream().map(AiConfig::getName).collect(Collectors.toList())
            ));
        } else {
            aliasComboBox.setItems(FXCollections.observableArrayList());
        }
        isUpdatingUi = false;
    }

    private void loadAiConfig(String provider, String alias) {
        if (provider == null || alias == null) return;
        List<AiConfig> configs = allAiConfigs.get(provider);
        AiConfig targetConfig = null;
        if (configs != null) {
            targetConfig = configs.stream().filter(c -> alias.equals(c.getName())).findFirst().orElse(null);
        }
        
        isUpdatingUi = true;
        if (targetConfig != null) {
            baseUrlField.setText(targetConfig.getApiBaseUrl());
            apiKeyField.setText(targetConfig.getApiKey());
            modelNameField.setText(targetConfig.getModelName());
        } else {
            // 为新的别名设置默认的备用配置
            if ("Gemini".equals(provider)) {
                baseUrlField.setText("https://generativelanguage.googleapis.com/v1beta/models");
                modelNameField.setText("gemini-flash-latest");
            } else if ("Ollama (Local)".equals(provider)) {
                baseUrlField.setText("http://localhost:11434/v1/chat/completions");
                modelNameField.setText("llama3");
            } else if ("Custom Endpoint".equals(provider)) {
                baseUrlField.setText("");
                modelNameField.setText("");
            } else {
                baseUrlField.setText("https://api.openai.com/v1/chat/completions");
                modelNameField.setText("gpt-4o-mini");
            }
            apiKeyField.setText("");
        }
        isUpdatingUi = false;
    }
    
    private void saveCurrentConfigToMemory() {
        String provider = providerComboBox.getValue();
        if (provider == null || provider.isEmpty()) provider = providerComboBox.getEditor().getText();
        String alias = aliasComboBox.getValue();
        if (alias == null || alias.isEmpty()) alias = aliasComboBox.getEditor().getText();
        if (alias == null || alias.trim().isEmpty()) alias = generateUniqueAlias(provider);
        
        List<AiConfig> configs = allAiConfigs.computeIfAbsent(provider, k -> new ArrayList<>());
        String finalAlias = alias;
        AiConfig targetConfig = configs.stream().filter(c -> finalAlias.equals(c.getName())).findFirst().orElse(null);
        if (targetConfig == null) {
            targetConfig = new AiConfig(alias, baseUrlField.getText(), apiKeyField.getText(), modelNameField.getText());
            configs.add(targetConfig);
        } else {
            targetConfig.setApiBaseUrl(baseUrlField.getText());
            targetConfig.setApiKey(apiKeyField.getText());
            targetConfig.setModelName(modelNameField.getText());
        }
    }

    @FXML
    private void handleTestConnection(ActionEvent event) {
        testConnBtn.setDisable(true);
        testResultLabel.setText("测试中...");
        testResultLabel.setStyle("-fx-text-fill: #3574f0;");
        
        String provider = providerComboBox.getValue();
        if (provider == null || provider.isEmpty()) provider = providerComboBox.getEditor().getText();
        String baseUrl = baseUrlField.getText();
        String apiKey = apiKeyField.getText();
        String modelName = modelNameField.getText();
        
        boolean isGemini = "Gemini".equalsIgnoreCase(provider);
        
        String url;
        HttpRequest.Builder requestBuilder = HttpRequest.newBuilder().timeout(Duration.ofSeconds(15));
        
        if (isGemini) {
             String defaultUrl = "https://generativelanguage.googleapis.com/v1beta/models";
             String base = (baseUrl != null && !baseUrl.isEmpty()) ? baseUrl : defaultUrl;
             if (base.contains(":generateContent")) {
                 url = base;
             } else {
                 url = base + "/" + (modelName != null && !modelName.isEmpty() ? modelName : "gemini-flash-latest") + ":generateContent";
             }
             requestBuilder.uri(URI.create(url))
                     .header("Content-Type", "application/json")
                     .header("x-goog-api-key", (apiKey != null ? apiKey : ""));
        } else {
            if (baseUrl != null && !baseUrl.isEmpty()) {
                url = baseUrl;
            } else {
                url = "https://api.openai.com/v1/chat/completions";
            }
            requestBuilder.uri(URI.create(url))
                    .header("Content-Type", "application/json")
                    .header("Authorization", "Bearer " + (apiKey != null ? apiKey : ""));
        }
        
        // 简单的测试请求体
        String jsonPayload = "{\"model\": \"" + (modelName != null && !modelName.isEmpty() ? modelName : "gpt-4o-mini") + "\", \"messages\": [{\"role\": \"user\", \"content\": \"hello\"}]}";
        if (isGemini) {
            jsonPayload = "{\"contents\": [{\"parts\": [{\"text\": \"hello\"}]}]}";
        }
        
        HttpRequest request = requestBuilder
                .timeout(Duration.ofSeconds(30))
                .POST(HttpRequest.BodyPublishers.ofString(jsonPayload))
                .build();
        
        HttpClient.Builder clientBuilder = HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(10));
        AppConfig config = AppConfigManager.loadConfig();
        ProxyConfig proxy = config.getAi_config().getProxy();
        
        // 尝试从对话框头部读取实时的代理设置（如果可用）
        CheckBox headerToggle = null;
        TextField headerInput = null;
        if (testConnBtn.getScene() != null) {
            headerToggle = (CheckBox) testConnBtn.getScene().lookup("#headerProxyToggle");
            headerInput = (TextField) testConnBtn.getScene().lookup("#headerProxyInput");
        }
        
        if (headerToggle != null && headerInput != null) {
            boolean enabled = headerToggle.isSelected();
            String[] parts = headerInput.getText().split(":");
            String host = parts.length > 0 ? parts[0].trim() : proxy.getHost();
            int port = proxy.getPort();
            if (parts.length == 2) {
                try { port = Integer.parseInt(parts[1].trim()); } catch (Exception ignored){}
            }
            proxy = new ProxyConfig();
            proxy.setEnabled(enabled);
            proxy.setHost(host);
            proxy.setPort(port);
        }
        
        AiProxyUtils.applyProxy(clientBuilder, proxy);
        
        final ProxyConfig finalProxy = proxy;
        
        clientBuilder.build().sendAsync(request, HttpResponse.BodyHandlers.ofString())
                .thenAccept(response -> {
                    Platform.runLater(() -> {
                        testConnBtn.setDisable(false);
                        if (response.statusCode() == 200) {
                            testResultLabel.setText("成功 ( " + response.statusCode() + " )");
                            testResultLabel.setStyle("-fx-text-fill: #00FF00;");
                            
                            saveCurrentConfigToMemory();
                            AiConfigManager.saveConfigs(allAiConfigs);
                            
                            // 如果是新的别名，则在 UI 中重新加载别名列表
                            String currentAlias = aliasComboBox.getValue() != null ? aliasComboBox.getValue() : aliasComboBox.getEditor().getText();
                            String p = providerComboBox.getValue();
                            if (p == null || p.isEmpty()) p = providerComboBox.getEditor().getText();
                            loadProviderAliases(p);
                            aliasComboBox.setValue(currentAlias);
                            
                        } else {
                            testResultLabel.setText("失败: " + response.statusCode());
                            testResultLabel.setStyle("-fx-text-fill: #FF0000;");
                        }
                    });
                })
                .exceptionally(ex -> {
                    Platform.runLater(() -> {
                        testConnBtn.setDisable(false);
                        testResultLabel.setText("失败: " + ex.getMessage());
                        testResultLabel.setStyle("-fx-text-fill: #FF0000;");
                        Throwable cause = ex.getCause() != null ? ex.getCause() : ex;
                        if (cause instanceof HttpTimeoutException || cause instanceof TimeoutException) {
                            Alert alert = new Alert(Alert.AlertType.ERROR);
                            ThemeUtils.applyCurrentTheme(alert);
                            alert.setTitle("请求超时");
                            alert.setHeaderText(null);
                            alert.setContentText("接口请求超时（超过30秒），请检查网络连接或模型响应是否过慢！");
                            alert.showAndWait();
                        } else if (cause instanceof ConnectException) {
                            Alert alert = new Alert(Alert.AlertType.ERROR);
                            ThemeUtils.applyCurrentTheme(alert);
                            alert.setTitle("连接失败");
                            alert.setHeaderText(null);
                            alert.setContentText("无法连接到服务器或代理。请检查您的网络以及代理地址（" + finalProxy.getHost() + ":" + finalProxy.getPort() + "）是否正确！");
                            alert.showAndWait();
                        }
                    });
                    return null;
                });
    }

    @FXML
    private void onGenerateAlias(ActionEvent event) {
        String provider = providerComboBox.getValue();
        if (provider == null || provider.isEmpty()) {
            provider = providerComboBox.getEditor().getText();
        }
        if (provider != null && !provider.isEmpty()) {
            String newAlias = generateUniqueAlias(provider);
            aliasComboBox.setValue(newAlias);
            aliasComboBox.getEditor().setText(newAlias);
        }
    }

    @FXML
    private void onAddProvider(ActionEvent event) {
        providerComboBox.setValue(null);
        providerComboBox.getEditor().clear();
        providerComboBox.requestFocus();
    }

    private void checkDirty() {
        if (isUpdatingUi) return;
        
        String currentProvider = providerComboBox.getValue();
        if (currentProvider == null || currentProvider.isEmpty()) currentProvider = providerComboBox.getEditor().getText();
        String currentAlias = aliasComboBox.getValue();
        if (currentAlias == null || currentAlias.isEmpty()) currentAlias = aliasComboBox.getEditor().getText();
        
        boolean isDirty = true;
        if (originalAiConfig != null) {
            if (currentProvider.equals(originalAiConfig.getProviderName()) && 
                currentAlias != null && currentAlias.equals(originalAiConfig.getName())) {
                
                List<AiConfig> configs = allAiConfigs.get(currentProvider);
                if (configs != null) {
                    String finalAlias = currentAlias;
                    AiConfig config = configs.stream().filter(c -> finalAlias.equals(c.getName())).findFirst().orElse(null);
                    if (config != null) {
                        if (baseUrlField.getText().equals(config.getApiBaseUrl()) &&
                            apiKeyField.getText().equals(config.getApiKey()) &&
                            modelNameField.getText().equals(config.getModelName())) {
                            isDirty = false;
                        }
                    }
                }
            }
        }
        dirty.set(isDirty);
    }

    /**
     * 获取配置是否发生修改的属性。
     *
     * @return 脏状态布尔属性
     */
    @Override
    public BooleanProperty dirtyProperty() {
        return dirty;
    }

    /**
     * 应用并保存当前的修改。
     */
    @Override
    public void applyChanges() {
        saveCurrentConfigToMemory();
        AiConfigManager.saveConfigs(allAiConfigs);
        
        String provider = providerComboBox.getValue();
        if (provider == null || provider.isEmpty()) provider = providerComboBox.getEditor().getText();
        String alias = aliasComboBox.getValue();
        if (alias == null || alias.isEmpty()) alias = aliasComboBox.getEditor().getText();
        if (alias == null || alias.trim().isEmpty()) alias = generateUniqueAlias(provider);
        
        AppConfig config = AppConfigManager.loadConfig();
        ProxyConfig existingProxy = null;
        if (config.getAi_config() != null && config.getAi_config().getProxy() != null) {
            existingProxy = config.getAi_config().getProxy();
        }
        
        originalAiConfig = new ActiveAiConfig(provider, alias);
        if (existingProxy != null) {
            originalAiConfig.setProxy(existingProxy);
        }
        config.setAi_config(originalAiConfig);
        AppConfigManager.saveConfig(config);
        
        loadProviderAliases(provider);
        aliasComboBox.setValue(alias);
        
        dirty.set(false);
        log.info("AI settings applied and saved.");
    }

    /**
     * 取消当前的修改并恢复至原始配置。
     */
    @Override
    public void cancelChanges() {
        if (originalAiConfig != null) {
            providerComboBox.setValue(originalAiConfig.getProviderName());
            loadProviderAliases(originalAiConfig.getProviderName());
            aliasComboBox.setValue(originalAiConfig.getName());
            loadAiConfig(originalAiConfig.getProviderName(), originalAiConfig.getName());
        }
        dirty.set(false);
    }

    private String generateUniqueAlias(String provider) {
        String timestamp = LocalDateTime.now().format(DateTimeFormatter.ofPattern("yyyyMMddHHmmss"));
        List<AiConfig> configs = allAiConfigs.get(provider);
        if (configs == null || configs.isEmpty()) return timestamp;
        
        String alias = timestamp;
        int counter = 1;
        while (true) {
            String finalAlias = alias;
            boolean exists = configs.stream().anyMatch(c -> finalAlias.equals(c.getName()));
            if (!exists) break;
            alias = timestamp + "_" + counter;
            counter++;
        }
        return alias;
    }
}
