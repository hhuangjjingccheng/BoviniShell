package com.jgl.bovinishell.utils;

import com.jgl.bovinishell.config.AppConstants;

import java.util.Locale;
import java.util.MissingResourceException;
import java.util.ResourceBundle;
import java.util.concurrent.locks.ReentrantLock;
import java.text.MessageFormat;

public class I18nUtils {
    private static volatile ResourceBundle mergedBundle;
    private static volatile Locale currentLocale;
    private static final ReentrantLock I18N_LOCK = new ReentrantLock();
    /**
     * 禁用 JVM 默认 Locale 回退，避免在中文系统环境下请求英文（en / en_US / en_GB）时
     * 被 messages_zh_CN.properties 劫持，确保直接回退至根资源包 messages.properties（英文基准）。
     */
    private static final ResourceBundle.Control NO_FALLBACK_CONTROL =
            ResourceBundle.Control.getNoFallbackControl(ResourceBundle.Control.FORMAT_PROPERTIES);

    private static ResourceBundle loadBaseBundle(Locale locale) {
        return ResourceBundle.getBundle(AppConstants.RESOURCE_BUNDLE_NAME, locale, NO_FALLBACK_CONTROL);
    }

    /**
     * 获取全局合并后的资源包（包含所有插件包的降级合并）
     */
    public static ResourceBundle getBundle() {
        if (mergedBundle == null) {
            I18N_LOCK.lock();
            try {
                if (mergedBundle == null) {
                    Locale targetLocale = currentLocale != null ? currentLocale : Locale.getDefault();
                    ResourceBundle defaultBundle = loadBaseBundle(targetLocale);
                    mergedBundle = new MergedResourceBundle(defaultBundle);
                }
            } finally {
                I18N_LOCK.unlock();
            }
        }
        return mergedBundle;
    }

    /**
     * 动态设置并切换当前语言环境，立即清空缓存并重新加载资源包
     *
     * @param locale 目标语言环境（如 Locale.of("en", "US") 或 Locale.of("zh", "CN")）
     */
    public static void setLocale(Locale locale) {
        I18N_LOCK.lock();
        try {
            if (locale == null) {
                locale = Locale.getDefault();
            }
            currentLocale = locale;
            Locale.setDefault(locale);
            ResourceBundle.clearCache();
            ResourceBundle defaultBundle = loadBaseBundle(locale);
            mergedBundle = new MergedResourceBundle(defaultBundle);
        } finally {
            I18N_LOCK.unlock();
        }
    }

    /**
     * 获取当前活动语言环境
     */
    public static Locale getCurrentLocale() {
        return currentLocale != null ? currentLocale : Locale.getDefault();
    }

    /**
     * 判断当前是否为英文语言环境
     */
    public static boolean isEnglish() {
        return getCurrentLocale().getLanguage().startsWith("en");
    }

    /**
     * 重新加载当前语言环境下的资源包
     */
    public static void reload() {
        I18N_LOCK.lock();
        try {
            ResourceBundle.clearCache();
            Locale targetLocale = currentLocale != null ? currentLocale : Locale.getDefault();
            ResourceBundle defaultBundle = loadBaseBundle(targetLocale);
            mergedBundle = new MergedResourceBundle(defaultBundle);
        } finally {
            I18N_LOCK.unlock();
        }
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
                return MessageFormat.format(format, args);
            }
            return String.format(format, args);
        } catch (Exception e) {
            try {
                return MessageFormat.format(format, args);
            } catch (Exception ex) {
                return format;
            }
        }
    }

    /**
     * 别名方法，等价于 {@link #getString(String, Object...)}
     */
    public static String getMessage(String key, Object... args) {
        return getString(key, args);
    }
}
