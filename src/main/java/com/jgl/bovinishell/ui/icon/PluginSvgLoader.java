package com.jgl.bovinishell.ui.icon;

import com.jgl.bovinishell.core.AppContext;
import org.pf4j.PluginManager;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.io.InputStream;
import java.util.List;

/**
 * 策略实现：从插件系统中加载 SVG 资源。
 */
public class PluginSvgLoader implements SvgResourceLoader {
    private static final Logger log = LoggerFactory.getLogger(PluginSvgLoader.class);

    /**
     * 根据指定的资源路径，从各插件提供的扩展中加载对应的 SVG 输入流。
     *
     * @param resourcePath 资源路径
     * @return 如果插件覆盖了该图标，返回对应的 InputStream；如果未覆盖或发生异常，则返回 null
     */
    @Override
    public InputStream load(String resourcePath) {
        try {
            // 获取应用程序全局的插件管理器
            PluginManager pm = AppContext.getPluginManager();
            if (pm != null) {
                // 获取所有注册了图标扩展点（IconExtensionPoint）的插件扩展实例
                List<IconExtensionPoint> iconExtensions = pm.getExtensions(IconExtensionPoint.class);
                for (IconExtensionPoint extension : iconExtensions) {
                    // 尝试通过插件扩展加载指定路径的图标流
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
