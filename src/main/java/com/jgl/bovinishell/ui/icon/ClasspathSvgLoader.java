package com.jgl.bovinishell.ui.icon;

import java.io.InputStream;

/**
 * 类路径 SVG 资源加载器策略实现。
 * 负责从当前应用的类路径 (Classpath) 中加载 SVG 资源。
 */
public class ClasspathSvgLoader implements SvgResourceLoader {
    /**
     * 从类路径中加载指定的 SVG 资源。
     *
     * @param resourcePath 在类路径中的资源路径
     * @return 成功加载时返回资源的输入流，如果找不到则返回 null
     */
    @Override
    public InputStream load(String resourcePath) {
        // 使用当前类的类加载器获取资源的输入流
        return getClass().getResourceAsStream(resourcePath);
    }
}
