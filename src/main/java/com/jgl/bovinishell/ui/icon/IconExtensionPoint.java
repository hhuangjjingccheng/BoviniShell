package com.jgl.bovinishell.ui.icon;

import org.pf4j.ExtensionPoint;

import java.io.InputStream;

/**
 * 允许插件拦截、替换或新增 SVG 图标的扩展点。
 */
public interface IconExtensionPoint extends ExtensionPoint {
    /**
     * 根据图标路径获取该插件提供的图标流。
     * @param iconPath 原始图标路径，例如 "/icon/app.svg"
     * @return 如果插件覆盖了该图标，返回该图标的 InputStream；如果未覆盖，则返回 null。
     */
    InputStream getIconStream(String iconPath);
}
