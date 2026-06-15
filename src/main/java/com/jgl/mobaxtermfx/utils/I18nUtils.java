package com.jgl.mobaxtermfx.utils;

import com.jgl.mobaxtermfx.config.AppConstants;
import java.util.MissingResourceException;
import java.util.ResourceBundle;

public class I18nUtils {

    /**
     * 根据全局设置的 Locale 获取资源。
     * 由于 Locale 在应用启动时已经被 MobaxtermFXApplication.initializeConfigAndLocale() 设置过了，
     * 所以这里直接调用 ResourceBundle.getBundle 即可获取对应语言包。
     */
    public static String getString(String key) {
        try {
            ResourceBundle bundle = ResourceBundle.getBundle(AppConstants.RESOURCE_BUNDLE_NAME);
            return bundle.getString(key);
        } catch (MissingResourceException e) {
            // 当缺失国际化键值时，返回带有特殊标记的 key 作为 fallback，以便于发现
            return "!" + key + "!";
        }
    }

    /**
     * 格式化多语言字符串，支持带参数。
     */
    public static String getString(String key, Object... args) {
        String format = getString(key);
        return String.format(format, args);
    }
}
