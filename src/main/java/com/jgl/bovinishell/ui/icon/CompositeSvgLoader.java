package com.jgl.bovinishell.ui.icon;

import java.io.InputStream;
import java.util.Arrays;
import java.util.List;

/**
 * SVG 资源加载器的组合策略实现类。
 * 按顺序尝试使用多个 SvgResourceLoader 来加载资源，直到成功加载为止。
 */
public class CompositeSvgLoader implements SvgResourceLoader {
    // 存储所有可用的 SVG 资源加载器列表
    private final List<SvgResourceLoader> loaders;

    /**
     * 构造组合资源加载器。
     *
     * @param loaders 要组合的多个 SVG 资源加载器
     */
    public CompositeSvgLoader(SvgResourceLoader... loaders) {
        this.loaders = Arrays.asList(loaders);
    }

    /**
     * 尝试按顺序加载指定的 SVG 资源。
     *
     * @param resourcePath 要加载的资源路径
     * @return 成功加载时返回资源的输入流，如果所有加载器都失败则返回 null
     */
    @Override
    public InputStream load(String resourcePath) {
        // 遍历所有加载器并尝试加载资源
        for (SvgResourceLoader loader : loaders) {
            InputStream is = loader.load(resourcePath);
            if (is != null) {
                // 如果当前加载器成功加载资源，则直接返回输入流
                return is;
            }
        }
        // 如果所有加载器均无法加载，则返回空
        return null;
    }
}
