package com.jgl.bovinishell.ui.icon;

import java.io.InputStream;

/**
 * 策略接口：用于加载 SVG 资源流。
 */
public interface SvgResourceLoader {
    /**
     * 加载指定路径的 SVG 资源流。
     *
     * @param resourcePath 资源路径
     * @return 对应的 InputStream，如果未能加载则返回 null
     */
    InputStream load(String resourcePath);
}
