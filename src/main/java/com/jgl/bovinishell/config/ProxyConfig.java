package com.jgl.bovinishell.config;

/**
 * AI 网络代理配置类。
 * 负责管理和存储代理服务的启用状态、主机地址和端口信息。
 */
public class ProxyConfig {
    private boolean enabled = false;
    private String host = "127.0.0.1";
    private int port = 7890;

    /**
     * 构造一个新的 ProxyConfig。
     */
    public ProxyConfig() {
    }

    /**
     * 判断代理是否启用。
     *
     * @return 如果启用返回 true，否则返回 false
     */
    public boolean isEnabled() {
        return enabled;
    }

    /**
     * 设置代理是否启用。
     *
     * @param enabled 是否启用
     */
    public void setEnabled(boolean enabled) {
        this.enabled = enabled;
    }

    /**
     * 获取代理主机地址。
     *
     * @return 主机地址
     */
    public String getHost() {
        return host;
    }

    /**
     * 设置代理主机地址。
     *
     * @param host 主机地址
     */
    public void setHost(String host) {
        this.host = host;
    }

    /**
     * 获取代理端口号。
     *
     * @return 端口号
     */
    public int getPort() {
        return port;
    }

    /**
     * 设置代理端口号。
     *
     * @param port 端口号
     */
    public void setPort(int port) {
        this.port = port;
    }
}
