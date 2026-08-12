package com.jgl.bovinishell.ui.theme;

import org.pf4j.ExtensionPoint;
import java.net.URL;

/**
 * 通过插件提供 UI 主题的扩展点。
 */
public interface ThemeExtensionPoint extends ExtensionPoint {
    /**
     * 主题的唯一标识符（例如“dark”、“dracula”、“github-light”）。
     * 选择后，这将存储在 AppConfig 中。
     *
     * @return 主题唯一标识符
     */
    String getThemeId();

    /**
     * 主题的显示名称（例如“深色主题”）。
     * 这将显示在 UI 设置下拉列表中。
     *
     * @return 主题显示名称
     */
    String getThemeName();

    /**
     * 该主题的 JavaFX CSS 样式表的 URL。
     * 可以使用 getClass().getResource("/your-theme.css") 加载。
     *
     * @return 样式表 URL 对象
     */
    URL getStylesheetUrl();
}
