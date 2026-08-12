package com.jgl.bovinishell.ui.icon;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.io.InputStream;
import java.net.URL;
import java.net.URLConnection;

/**
 * 基于网络 URL 的 SVG 资源加载器实现。
 * 负责从 HTTP 或 HTTPS 地址下载 SVG 资源文件。
 */
public class UrlSvgLoader implements SvgResourceLoader {
    // 日志记录器
    private static final Logger log = LoggerFactory.getLogger(UrlSvgLoader.class);

    /**
     * 从给定的网络 URL 路径加载 SVG 资源。
     *
     * @param resourcePath 网络 URL 地址
     * @return 成功时返回网络连接的输入流，如果路径无效或加载失败则返回 null
     */
    @Override
    public InputStream load(String resourcePath) {
        // 如果资源路径为空，直接返回 null
        if (resourcePath == null) return null;
        
        // 判断资源路径是否为有效的 HTTP 或 HTTPS 链接
        if (resourcePath.startsWith("http://") || resourcePath.startsWith("https://")) {
            try {
                // 创建 URL 对象并建立连接
                URL url = new URL(resourcePath);
                URLConnection connection = url.openConnection();
                // 设置连接超时时间为 5000 毫秒
                connection.setConnectTimeout(5000);
                // 设置读取超时时间为 5000 毫秒
                connection.setReadTimeout(5000);
                // 返回网络连接的输入流
                return connection.getInputStream();
            } catch (Exception e) {
                // 捕获异常并记录警告日志
                log.warn("从 URL 加载 SVG 失败: {}", resourcePath, e);
                return null;
            }
        }
        // 如果不是支持的网络协议，则返回空
        return null;
    }
}
