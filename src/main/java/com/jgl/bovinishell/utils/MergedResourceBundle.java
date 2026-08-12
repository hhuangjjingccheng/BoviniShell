package com.jgl.bovinishell.utils;

import com.jgl.bovinishell.core.AppContext;
import com.jgl.bovinishell.i18n.LanguageExtensionPoint;

import java.util.Enumeration;
import java.util.List;
import java.util.MissingResourceException;
import java.util.ResourceBundle;

/**
 * 代理并合并多个 ResourceBundle 的加载器。
 * 它会优先从插件中加载对应的语言词条，如果插件未提供该词条，则降级 (Fallback) 到系统的默认 ResourceBundle 中。
 */
public class MergedResourceBundle extends ResourceBundle {

    private final ResourceBundle defaultBundle;

    /**
     * 构造函数，初始化默认的 ResourceBundle。
     *
     * @param defaultBundle 系统默认的 ResourceBundle
     */
    public MergedResourceBundle(ResourceBundle defaultBundle) {
        this.defaultBundle = defaultBundle;
    }

    @Override
    protected Object handleGetObject(String key) {
        // 优先尝试从所有语言插件中加载词条
        if (AppContext.getPluginManager() != null) {
            try {
                List<LanguageExtensionPoint> plugins = AppContext.getPluginManager().getExtensions(LanguageExtensionPoint.class);
                for (LanguageExtensionPoint plugin : plugins) {
                    try {
                        Object val = plugin.getResourceBundle().getObject(key);
                        if (val != null) {
                            return val;
                        }
                    } catch (MissingResourceException ignored) {
                        // 该插件不包含此词条，继续尝试下一个插件或系统默认词条
                    }
                }
            } catch (Exception e) {
                // 如果在系统完全启动前调用 getPluginManager 可能会引发异常，静默忽略即可
            }
        }
        
        // 如果插件中没有找到，降级到默认资源包中查找
        try {
            return defaultBundle.getObject(key);
        } catch (MissingResourceException ignored) {
            // 返回 null 是 ResourceBundle.handleGetObject 的标准契约，由父类统一抛出 MissingResourceException
            return null;
        }
    }

    /**
     * 获取资源包中的所有键。
     *
     * @return 包含所有键的枚举
     */
    @Override
    public Enumeration<String> getKeys() {
        // 为了简便，目前只返回默认系统包的 key 列表
        return defaultBundle.getKeys();
    }
}
