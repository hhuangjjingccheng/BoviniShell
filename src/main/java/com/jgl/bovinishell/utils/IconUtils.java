package com.jgl.bovinishell.utils;

import com.formdev.flatlaf.extras.FlatSVGIcon;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import javax.swing.Icon;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

public class IconUtils {
    private static final Logger log = LoggerFactory.getLogger(IconUtils.class);
    private static final Map<String, Icon> ICON_CACHE = new ConcurrentHashMap<>();

    /**
     * 获取指定名称的 SVG 图标，默认大小 16x16
     * @param name src/main/resources/icon 目录下的 svg 文件名（不含扩展名）
     */
    public static Icon getIcon(String name) {
        return getIcon(name, 16, 16);
    }

    /**
     * 获取指定名称和大小的 SVG 图标
     */
    public static Icon getIcon(String name, int width, int height) {
        String key = name + "_" + width + "x" + height;
        return ICON_CACHE.computeIfAbsent(key, k -> {
            try {
                // FlatSVGIcon 从 classpath 根目录加载
                FlatSVGIcon svgIcon = new FlatSVGIcon("icon/" + name + ".svg", width, height);
                return svgIcon;
            } catch (Exception e) {
                log.warn("Could not load SVG icon: {}", name, e);
                return null;
            }
        });
    }

    /**
     * 获取指定名称和大小的 SVG 图标，并在深色主题下强制将颜色转换为纯白
     */
    public static Icon getWhiteAdaptiveIcon(String name, int width, int height) {
        String key = name + "_white_" + width + "x" + height;
        return ICON_CACHE.computeIfAbsent(key, k -> {
            try {
                FlatSVGIcon svgIcon = new FlatSVGIcon("icon/" + name + ".svg", width, height);
                svgIcon.setColorFilter(new FlatSVGIcon.ColorFilter(color -> {
                    boolean isDark = ThemeUtils.getEffectiveTheme() != null && ThemeUtils.getEffectiveTheme().toLowerCase().contains("dark");
                    return isDark ? java.awt.Color.WHITE : color;
                }));
                return svgIcon;
            } catch (Exception e) {
                log.warn("Could not load SVG icon: {}", name, e);
                return null;
            }
        });
    }
}
