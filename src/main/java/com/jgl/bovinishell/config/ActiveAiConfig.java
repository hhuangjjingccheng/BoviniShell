package com.jgl.bovinishell.config;

/**
 * 表示当前激活的 AI 配置
 */
public class ActiveAiConfig {
    private String providerName;
    private String name;

    public ActiveAiConfig() {
    }

    public ActiveAiConfig(String providerName, String name) {
        this.providerName = providerName;
        this.name = name;
    }

    public String getProviderName() {
        return providerName;
    }

    public void setProviderName(String providerName) {
        this.providerName = providerName;
    }

    public String getName() {
        return name;
    }

    public void setName(String name) {
        this.name = name;
    }

    private ProxyConfig proxy = new ProxyConfig();

    public ProxyConfig getProxy() {
        return proxy;
    }

    public void setProxy(ProxyConfig proxy) {
        this.proxy = proxy;
    }
}
