package com.jgl.bovinishell.utils;

import com.jgl.bovinishell.config.ProxyConfig;

import java.io.IOException;
import java.net.InetSocketAddress;
import java.net.Proxy;
import java.net.ProxySelector;
import java.net.SocketAddress;
import java.net.URI;
import java.net.http.HttpClient;
import java.util.List;

/**
 * AI 代理工具类。
 * 负责构建和应用网络代理配置。
 */
public class AiProxyUtils {

    /**
     * 根据提供的主机前缀构建一个能够返回 HTTP 或 SOCKS 代理的 ProxySelector。
     *
     * @param host 代理主机地址，可能包含协议前缀（如 socks:// 或 http://）
     * @param port 代理端口
     * @return 构建好的 ProxySelector 实例
     */
    public static ProxySelector buildProxySelector(String host, int port) {
        if (host == null || host.trim().isEmpty()) {
            return HttpClient.Builder.NO_PROXY;
        }
        
        final String lowerHost = host.trim().toLowerCase();
        final Proxy.Type type;
        final String actualHost;
        
        if (lowerHost.startsWith("socks://")) {
            type = Proxy.Type.SOCKS;
            actualHost = host.substring("socks://".length());
        } else if (lowerHost.startsWith("socks5://")) {
            type = Proxy.Type.SOCKS;
            actualHost = host.substring("socks5://".length());
        } else if (lowerHost.startsWith("http://")) {
            type = Proxy.Type.HTTP;
            actualHost = host.substring("http://".length());
        } else if (lowerHost.startsWith("https://")) {
            type = Proxy.Type.HTTP;
            actualHost = host.substring("https://".length());
        } else {
            type = Proxy.Type.HTTP; // 默认为 HTTP 代理
            actualHost = host.trim();
        }

        return new ProxySelector() {
            @Override
            public List<Proxy> select(URI uri) {
                return List.of(new Proxy(type, new InetSocketAddress(actualHost, port)));
            }

            @Override
            public void connectFailed(URI uri, SocketAddress sa, IOException ioe) {
                // 如果需要，记录或处理代理连接失败
                System.err.println("Proxy connection failed to " + sa + " for URI: " + uri);
            }
        };
    }

    /**
     * 将 ProxyConfig 中的代理设置应用到 HttpClient.Builder。
     *
     * @param builder HttpClient 构建器
     * @param proxyConfig 代理配置
     */
    public static void applyProxy(HttpClient.Builder builder, ProxyConfig proxyConfig) {
        if (proxyConfig != null && proxyConfig.isEnabled()) {
            builder.proxy(buildProxySelector(proxyConfig.getHost(), proxyConfig.getPort()));
        } else {
            builder.proxy(HttpClient.Builder.NO_PROXY);
        }
    }
}
