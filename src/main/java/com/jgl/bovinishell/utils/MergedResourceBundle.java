package com.jgl.bovinishell.utils;

import java.util.Enumeration;
import java.util.MissingResourceException;
import java.util.ResourceBundle;

/**
 * 代理并合并默认 ResourceBundle 的加载器。
 * <p>
 * 优先从默认资源包中加载词条；缺失时返回 null，由父类统一抛出 MissingResourceException。
 */

public class MergedResourceBundle extends ResourceBundle {
    private final ResourceBundle defaultBundle;

    public MergedResourceBundle(ResourceBundle defaultBundle) {
        this.defaultBundle = defaultBundle;
    }

    @Override
    protected Object handleGetObject(String key) {
        try {
            return defaultBundle.getObject(key);
        } catch (MissingResourceException ignored) {
            // 返回 null 是 ResourceBundle.handleGetObject 的标准契约，由父类统一抛出 MissingResourceException
            return null;
        }
    }

    @Override
    public Enumeration<String> getKeys() {
        // 为了简便，目前只返回默认系统包的 key 列表
        return defaultBundle.getKeys();
    }
}
