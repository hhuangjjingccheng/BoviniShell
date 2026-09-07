package com.jgl.bovinishell.utils;

import com.jgl.bovinishell.config.AppConstants;

import java.util.MissingResourceException;
import java.util.ResourceBundle;

public class I18nUtils {
    private static ResourceBundle mergedBundle;

    /**
     * 获取全局合并后的资源包（包含所有插件包的降级合并）
     */
    public static ResourceBundle getBundle() {
        if (mergedBundle == null) {
            ResourceBundle defaultBundle = ResourceBundle.getBundle(AppConstants.RESOURCE_BUNDLE_NAME);
            mergedBundle = new MergedResourceBundle(defaultBundle);
        }
        return mergedBundle;
    }

    /**
     * 获取国际化资源。优先从插件中加载，降级至原生 messages.properties。
     */
    public static String getString(String key) {
        try {
            return getBundle().getString(key);
        } catch (MissingResourceException e) {
            // 当缺失国际化键值时，返回带有特殊标记的 key 作为 fallback，以便于发现
            return "!" + key + "!";
        }
    }

    /**
     * 格式化多语言字符串，支持带参数。
     * 优先使用标准 MessageFormat 处理 '{0}' 占位符，兼顾 String.format。
     */
    public static String getString(String key, Object... args) {
        String format = getString(key);
        if (args == null || args.length == 0) {
            return format;
        }
        try {
            if (format.contains("{0}") || format.contains("{1}") || format.contains("{2}")) {
                return java.text.MessageFormat.format(format, args);
            }
            return String.format(format, args);
        } catch (Exception e) {
            try {
                return java.text.MessageFormat.format(format, args);
            } catch (Exception ex) {
                return format;
            }
        }
    }
}
