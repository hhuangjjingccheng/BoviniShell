package com.jgl.bovinishell.i18n;

import org.pf4j.ExtensionPoint;
import java.util.ResourceBundle;

/**
 * 语言包扩展点，允许插件提供额外的多语言资源文件（如德语、法语等）
 */
public interface LanguageExtensionPoint extends ExtensionPoint {
    /**
     * @return 语言的内部编码 (e.g. "de", "fr", "zh_TW")
     */
    String getLanguageCode();

    /**
     * @return 语言的展示名称 (e.g. "Deutsch", "Français", "繁體中文")
     */
    String getLanguageName();

    /**
     * @return 该语言包对应的资源包对象
     */
    ResourceBundle getResourceBundle();
}
