package com.jgl.bovinishell.config;

/**
 * 封装单个 AI 服务商的配置。
 */
public class AiConfig {
    private String name;
    private String apiBaseUrl;
    private String apiKey;
    private String modelName;

    /**
     * 默认构造函数。
     */
    public AiConfig() {
    }

    /**
     * 带有所有参数的构造函数。
     *
     * @param name AI 服务商名称
     * @param apiBaseUrl API 基础路径
     * @param apiKey API 密钥
     * @param modelName 模型名称
     */
    public AiConfig(String name, String apiBaseUrl, String apiKey, String modelName) {
        this.name = name;
        this.apiBaseUrl = apiBaseUrl;
        this.apiKey = apiKey;
        this.modelName = modelName;
    }

    /**
     * 获取 AI 服务商名称。
     *
     * @return AI 服务商名称
     */
    public String getName() {
        return name;
    }

    /**
     * 设置 AI 服务商名称。
     *
     * @param name AI 服务商名称
     */
    public void setName(String name) {
        this.name = name;
    }

    /**
     * 获取 API 基础路径。
     *
     * @return API 基础路径
     */
    public String getApiBaseUrl() {
        return apiBaseUrl;
    }

    /**
     * 设置 API 基础路径。
     *
     * @param apiBaseUrl API 基础路径
     */
    public void setApiBaseUrl(String apiBaseUrl) {
        this.apiBaseUrl = apiBaseUrl;
    }

    /**
     * 获取 API 密钥。
     *
     * @return API 密钥
     */
    public String getApiKey() {
        return apiKey;
    }

    /**
     * 设置 API 密钥。
     *
     * @param apiKey API 密钥
     */
    public void setApiKey(String apiKey) {
        this.apiKey = apiKey;
    }

    /**
     * 获取模型名称。
     *
     * @return 模型名称
     */
    public String getModelName() {
        return modelName;
    }

    /**
     * 设置模型名称。
     *
     * @param modelName 模型名称
     */
    public void setModelName(String modelName) {
        this.modelName = modelName;
    }
}
