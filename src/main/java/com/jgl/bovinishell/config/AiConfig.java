package com.jgl.bovinishell.config;

/**
 * 封装单个 AI 服务商的配置。
 */
public class AiConfig {
    private String name;
    private String apiBaseUrl;
    private String apiKey;
    private String modelName;

    public AiConfig() {
    }

    public AiConfig(String name, String apiBaseUrl, String apiKey, String modelName) {
        this.name = name;
        this.apiBaseUrl = apiBaseUrl;
        this.apiKey = apiKey;
        this.modelName = modelName;
    }

    public String getName() {
        return name;
    }

    public void setName(String name) {
        this.name = name;
    }

    public String getApiBaseUrl() {
        return apiBaseUrl;
    }

    public void setApiBaseUrl(String apiBaseUrl) {
        this.apiBaseUrl = apiBaseUrl;
    }

    public String getApiKey() {
        return apiKey;
    }

    public void setApiKey(String apiKey) {
        this.apiKey = apiKey;
    }

    public String getModelName() {
        return modelName;
    }

    public void setModelName(String modelName) {
        this.modelName = modelName;
    }
}
