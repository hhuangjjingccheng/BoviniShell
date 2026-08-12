package com.jgl.bovinishell.config;

/**
 * 表示当前激活的 AI 配置类。
 * 负责存储当前所选的 AI 服务提供商及其具体的模型或配置名称。
 */
public class ActiveAiConfig {
    
    /**
     * AI 服务提供商的名称
     */
    private String providerName;
    
    /**
     * AI 模型或配置的具体名称
     */
    private String name;
    
    /**
     * 代理配置信息
     */
    private ProxyConfig proxy = new ProxyConfig();

    /**
     * 默认构造函数
     */
    public ActiveAiConfig() {
    }

    /**
     * 有参构造函数。
     *
     * @param providerName AI 服务提供商的名称
     * @param name         AI 模型或配置的具体名称
     */
    public ActiveAiConfig(String providerName, String name) {
        this.providerName = providerName;
        this.name = name;
    }

    /**
     * 获取 AI 服务提供商的名称。
     *
     * @return AI 服务提供商的名称
     */
    public String getProviderName() {
        return providerName;
    }

    /**
     * 设置 AI 服务提供商的名称。
     *
     * @param providerName AI 服务提供商的名称
     */
    public void setProviderName(String providerName) {
        this.providerName = providerName;
    }

    /**
     * 获取 AI 模型或配置的具体名称。
     *
     * @return AI 模型或配置的具体名称
     */
    public String getName() {
        return name;
    }

    /**
     * 设置 AI 模型或配置的具体名称。
     *
     * @param name AI 模型或配置的具体名称
     */
    public void setName(String name) {
        this.name = name;
    }

    /**
     * 获取代理配置。
     *
     * @return 代理配置对象
     */
    public ProxyConfig getProxy() {
        return proxy;
    }

    /**
     * 设置代理配置。
     *
     * @param proxy 代理配置对象
     */
    public void setProxy(ProxyConfig proxy) {
        this.proxy = proxy;
    }
}
