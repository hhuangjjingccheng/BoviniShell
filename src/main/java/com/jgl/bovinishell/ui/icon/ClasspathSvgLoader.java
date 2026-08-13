package com.jgl.bovinishell.ui.icon;

import java.io.InputStream;

/**
 * 策略实现：从 Classpath (默认系统) 加载 SVG 资源
 */
public class ClasspathSvgLoader implements SvgResourceLoader {
    @Override
    public InputStream load(String resourcePath) {
        return getClass().getResourceAsStream(resourcePath);
    }
}
