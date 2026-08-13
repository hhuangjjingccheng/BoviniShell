package com.jgl.bovinishell.ui.icon;

import java.io.InputStream;

/**
 * 策略接口：用于加载 SVG 资源流
 */
public interface SvgResourceLoader {
    InputStream load(String resourcePath);
}
