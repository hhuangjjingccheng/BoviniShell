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

public class AiProxyUtils {

    /**
     * Builds a ProxySelector capable of returning an HTTP or SOCKS proxy 
     * based on the provided host prefix.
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
            type = Proxy.Type.HTTP; // Default to HTTP proxy
            actualHost = host.trim();
        }

        return new ProxySelector() {
            @Override
            public List<Proxy> select(URI uri) {
                return List.of(new Proxy(type, new InetSocketAddress(actualHost, port)));
            }

            @Override
            public void connectFailed(URI uri, SocketAddress sa, IOException ioe) {
                // Log or handle proxy failure if necessary
                System.err.println("Proxy connection failed to " + sa + " for URI: " + uri);
            }
        };
    }

    /**
     * Applies the proxy settings from ProxyConfig to the HttpClient.Builder.
     */
    public static void applyProxy(HttpClient.Builder builder, ProxyConfig proxyConfig) {
        if (proxyConfig != null && proxyConfig.isEnabled()) {
            builder.proxy(buildProxySelector(proxyConfig.getHost(), proxyConfig.getPort()));
        } else {
            builder.proxy(HttpClient.Builder.NO_PROXY);
        }
    }
}
