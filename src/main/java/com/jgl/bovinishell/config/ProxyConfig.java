package com.jgl.bovinishell.config;

/**
 * AI 网络代理配置
 */
public class ProxyConfig {
    private boolean enabled = false;
    private String host = "127.0.0.1";
    private int port = 7890;

    public ProxyConfig() {
    }

    public boolean isEnabled() {
        return enabled;
    }

    public void setEnabled(boolean enabled) {
        this.enabled = enabled;
    }

    public String getHost() {
        return host;
    }

    public void setHost(String host) {
        this.host = host;
    }

    public int getPort() {
        return port;
    }

    public void setPort(int port) {
        this.port = port;
    }
}
