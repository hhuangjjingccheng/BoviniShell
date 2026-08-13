package com.jgl.bovinishell.ui.icon;

import java.io.InputStream;
import java.util.Arrays;
import java.util.List;

/**
 * 组合策略：按顺序尝试多个 SvgResourceLoader
 */
public class CompositeSvgLoader implements SvgResourceLoader {
    private final List<SvgResourceLoader> loaders;

    public CompositeSvgLoader(SvgResourceLoader... loaders) {
        this.loaders = Arrays.asList(loaders);
    }

    @Override
    public InputStream load(String resourcePath) {
        for (SvgResourceLoader loader : loaders) {
            InputStream is = loader.load(resourcePath);
            if (is != null) {
                return is;
            }
        }
        return null;
    }
}
