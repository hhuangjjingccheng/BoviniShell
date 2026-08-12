package com.jgl.bovinishell.i18n;

import org.pf4j.ExtensionPoint;
import java.util.ResourceBundle;

/**
 * 语言包扩展点，允许插件提供额外的多语言资源文件（如德语、法语等）。
 */
public interface LanguageExtensionPoint extends ExtensionPoint {
    /**
     * 获取语言的内部编码。
     *
     * @return 语言的内部编码（例如 "de", "fr", "zh_TW"）
     */
    String getLanguageCode();

    /**
     * 获取语言的展示名称。
     *
     * @return 语言的展示名称（例如 "Deutsch", "Français", "繁體中文"）
     */
    String getLanguageName();

    /**
     * 获取该语言包对应的资源包对象。
     *
     * @return 该语言包对应的资源包对象
     */
    ResourceBundle getResourceBundle();
}
