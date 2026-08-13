package com.jgl.bovinishell.ui.icon;

import com.jgl.bovinishell.core.AppContext;
import org.pf4j.PluginManager;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.io.InputStream;
import java.util.List;

/**
 * 策略实现：从插件系统中加载 SVG 资源
 */
public class PluginSvgLoader implements SvgResourceLoader {
    private static final Logger log = LoggerFactory.getLogger(PluginSvgLoader.class);

    @Override
    public InputStream load(String resourcePath) {
        try {
            PluginManager pm = AppContext.getPluginManager();
            if (pm != null) {
                List<IconExtensionPoint> iconExtensions = pm.getExtensions(IconExtensionPoint.class);
                for (IconExtensionPoint extension : iconExtensions) {
                    InputStream is = extension.getIconStream(resourcePath);
                    if (is != null) {
                        return is;
                    }
                }
            }
        } catch (Exception e) {
            log.warn("Failed to load SVG from plugins: {}", e.getMessage());
        }
        return null;
    }
}
