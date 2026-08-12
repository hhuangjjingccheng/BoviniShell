package com.jgl.bovinishell.utils;

import com.jgl.bovinishell.config.AppConstants;
import java.util.MissingResourceException;
import java.util.ResourceBundle;

/**
 * 国际化工具类。
 * 用于获取和格式化多语言资源。
 */
public class I18nUtils {

    private static ResourceBundle mergedBundle;

    /**
     * 获取全局合并后的资源包（包含所有插件包的降级合并）
     *
     * @return 合并后的资源包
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
     *
     * @param key 资源键名
     * @return 对应的国际化字符串
     */
    public static String getString(String key) {
        try {
            return getBundle().getString(key);
        } catch (MissingResourceException e) {
            // 当缺失国际化键值时，返回带有特殊标记的 key 作为后备方案，以便于发现
            return "!" + key + "!";
        }
    }

    /**
     * 格式化多语言字符串，支持带参数。
     *
     * @param key 资源键名
     * @param args 格式化参数
     * @return 格式化后的国际化字符串
     */
    public static String getString(String key, Object... args) {
        String format = getString(key);
        return String.format(format, args);
    }
}
