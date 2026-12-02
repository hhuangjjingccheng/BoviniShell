package com.jgl.bovinishell.utils;

import com.formdev.flatlaf.extras.FlatSVGIcon;
import com.jgl.bovinishell.config.AppConfig;
import com.jgl.bovinishell.config.AppIcons;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import javax.swing.*;
import java.awt.*;
import java.awt.event.ActionListener;
import java.util.Collections;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.Map;

/**
 * 全局统一 SVG 矢量图标加载与缓存管理工具 (IconUtils)。
 * <p>
 * 基于 {@link AppIcons} 强类型枚举，提供线程安全的并发缓存、自动缺失兜底，
 * 以及动态响应式着色管道（优先级：单图标自定义色 > 全局自定义色 > 当前主题默认色）。
 */
public final class IconUtils {
    private static final Logger log = LoggerFactory.getLogger(IconUtils.class);
    private static final int MAX_ICON_CACHE_SIZE = 512;
    private static final Map<String, Icon> ICON_CACHE = Collections.synchronizedMap(
            new LinkedHashMap<>(128, 0.75f, true) {
                @Override
                protected boolean removeEldestEntry(Map.Entry<String, Icon> eldest) {
                    return size() > MAX_ICON_CACHE_SIZE;
                }
            }
    );

    private static volatile Color globalCustomIconColor = null;
    private static volatile Map<String, Color> perIconCustomColors = Collections.emptyMap();

    static {
        installGlobalColorFilter();
    }

    private IconUtils() {
    }

    /**
     * 安装全局动态 FlatSVGIcon 颜色过滤器（兜底所有直接构造且未设独立滤镜的 FlatSVGIcon）。
     */
    public static void installGlobalColorFilter() {
        FlatSVGIcon.ColorFilter.getInstance().setMapper(color -> mapDynamicIconColor(null, color));
    }

    /**
     * 从 {@link AppConfig} 加载并立即生效全局与单图标自定义 SVG 颜色配置。
     */
    public static void applyIconColorConfig(AppConfig config) {
        if (config == null) {
            resetCustomIconColors();
            return;
        }
        Color parsedGlobal = ThemeUtils.parseHexColor(config.getIconColor(), null);
        Map<String, Color> parsedMap = new HashMap<>();
        Map<String, String> rawMap = config.getCustomIconColors();
        if (rawMap != null) {
            for (Map.Entry<String, String> entry : rawMap.entrySet()) {
                String key = AppIcons.normalizeColorKey(entry.getKey());
                Color c = ThemeUtils.parseHexColor(entry.getValue(), null);
                if (!key.isEmpty() && c != null) {
                    parsedMap.put(key, c);
                }
            }
        }
        setCustomIconColors(parsedGlobal, parsedMap);
    }

    /**
     * 直接设置运行时全局及单图标自定义颜色（支持所见即所得实时预览与单元测试）。
     */
    public static void setCustomIconColors(Color globalColor, Map<String, Color> perIconColors) {
        globalCustomIconColor = globalColor;
        if (perIconColors == null || perIconColors.isEmpty()) {
            perIconCustomColors = Collections.emptyMap();
        } else {
            Map<String, Color> normalized = new HashMap<>();
            for (Map.Entry<String, Color> entry : perIconColors.entrySet()) {
                if (entry.getKey() != null && entry.getValue() != null) {
                    String key = AppIcons.normalizeColorKey(entry.getKey());
                    if (!key.isEmpty()) {
                        normalized.put(key, entry.getValue());
                    }
                }
            }
            perIconCustomColors = Collections.unmodifiableMap(normalized);
        }
        installGlobalColorFilter();
    }

    /**
     * 重置所有运行时自定义图标颜色，恢复为跟随当前深浅主题默认色。
     */
    public static void resetCustomIconColors() {
        globalCustomIconColor = null;
        perIconCustomColors = Collections.emptyMap();
        installGlobalColorFilter();
    }

    /**
     * 获取当前全局自定义图标颜色（未自定义时返回 null）。
     */
    public static Color getGlobalCustomIconColor() {
        return globalCustomIconColor;
    }

    /**
     * 获取指定图标的用户自定义颜色（单图标自定义优先，其次全局自定义；均未自定义时返回 null）。
     */
    public static Color getCustomIconColor(AppIcons icon) {
        if (icon != null) {
            Color perIcon = perIconCustomColors.get(icon.getColorKey());
            if (perIcon != null) {
                return perIcon;
            }
        }
        return globalCustomIconColor;
    }

    /**
     * 解析指定图标在当前时刻的最终生效颜色（单图标自定义 > 全局自定义 > 当前主题默认色）。
     */
    public static Color resolveEffectiveIconColor(AppIcons icon) {
        Color custom = getCustomIconColor(icon);
        if (custom != null) {
            return custom;
        }
        return ThemeUtils.getDefaultIconColor();
    }

    /**
     * 动态映射 SVG 源码颜色至目标生效颜色，保留原始 Alpha 透明通道以保证矢量边缘抗锯齿平滑。
     */
    public static Color mapDynamicIconColor(AppIcons icon, Color sourceColor) {
        Color target = resolveEffectiveIconColor(icon);
        if (sourceColor == null) {
            return target;
        }
        int alpha = sourceColor.getAlpha();
        return alpha == 0 ? sourceColor : new Color(target.getRed(), target.getGreen(), target.getBlue(), alpha);
    }

    /**
     * 获取指定枚举的默认尺寸图标（16x16）
     *
     * @param icon 图标枚举
     * @return Icon 实例
     */
    public static Icon getIcon(AppIcons icon) {
        return getIcon(icon, AppIcons.SIZE_MEDIUM, AppIcons.SIZE_MEDIUM);
    }

    /**
     * 获取指定枚举的正方形尺寸图标
     *
     * @param icon 图标枚举
     * @param size 宽高尺寸
     * @return Icon 实例
     */
    public static Icon getIcon(AppIcons icon, int size) {
        return getIcon(icon, size, size);
    }

    /**
     * 获取指定枚举指定宽高的纯白矢量图标
     *
     * @param icon   图标枚举
     * @param width  宽度
     * @param height 高度
     * @return Icon 实例
     */
    public static Icon getIcon(AppIcons icon, int width, int height) {
        if (icon == null) {
            icon = AppIcons.JAR;
        }
        return getIconByPath(icon, width, height);
    }

    /**
     * 通过资源文件名或路径获取图标，默认 16x16
     *
     * @param name 文件名（如 "folder" 或 "folder.svg"）
     * @return Icon 实例
     */
    public static Icon getIcon(String name) {
        return getIcon(name, AppIcons.SIZE_MEDIUM, AppIcons.SIZE_MEDIUM);
    }

    /**
     * 通过资源文件名或路径获取图标
     *
     * @param name   文件名或路径
     * @param width  宽度
     * @param height 高度
     * @return Icon 实例
     */
    public static Icon getIcon(String name, int width, int height) {
        AppIcons icon = AppIcons.fromFileName(name);
        return getIcon(icon, width, height);
    }

    /**
     * 获取指定枚举并按指定角度旋转后的图标
     *
     * @param icon         图标枚举
     * @param angleDegrees 顺时针旋转角度（例如 90 度）
     * @param size         正方形尺寸
     * @return 旋转后的 Icon 实例
     */
    public static Icon getRotatedIcon(AppIcons icon, double angleDegrees, int size) {
        return getRotatedIcon(icon, angleDegrees, size, size, null);
    }

    /**
     * 获取指定枚举、指定尺寸和指定颜色并按角度顺时针旋转后的图标
     */
    public static Icon getRotatedIcon(AppIcons icon, double angleDegrees, int size, Color color) {
        return getRotatedIcon(icon, angleDegrees, size, size, color);
    }

    /**
     * 获取指定枚举并按指定角度旋转后的图标
     *
     * @param icon         图标枚举
     * @param angleDegrees 顺时针旋转角度
     * @param width        宽度
     * @param height       高度
     * @return 旋转后的 Icon 实例
     */
    public static Icon getRotatedIcon(AppIcons icon, double angleDegrees, int width, int height) {
        return getRotatedIcon(icon, angleDegrees, width, height, null);
    }

    public static Icon getRotatedIcon(AppIcons icon, double angleDegrees, int width, int height, Color color) {
        int srcWidth = width;
        int srcHeight = height;
        if (icon == AppIcons.ARROW) {
            // arrow.svg 原始 viewBox 比例为 12:24 (1:2)
            // 无论是旋转 90/270 度（上下）还是 0/180 度（左右），均严格保持 1:2 源比例加载，确保 90 度尖角开合角度与笔触绝不失真拉伸
            if (width == height || width > height) {
                if (Math.abs(angleDegrees % 180) == 90) {
                    srcHeight = width;
                    srcWidth = Math.max(1, width / 2);
                } else {
                    srcHeight = height;
                    srcWidth = Math.max(1, height / 2);
                }
            }
        }
        int fixedSize = (width == height) ? width : 0;
        String colorSuffix = color != null ? "_c" + Integer.toHexString(color.getRGB()) : "";
        String cacheKey = (icon != null ? icon.getResourcePath() : "null") + "_" + width + "x" + height + "_rot" + (int) angleDegrees + colorSuffix;
        Icon existing = ICON_CACHE.get(cacheKey);
        if (existing != null) {
            return existing;
        }
        Icon baseIcon = color != null ? getColoredIcon(icon, srcWidth, srcHeight, color) : getIcon(icon, srcWidth, srcHeight);
        return ICON_CACHE.computeIfAbsent(cacheKey, k -> new RotatedIcon(baseIcon, angleDegrees, fixedSize));
    }

    /**
     * 获取指定枚举、指定尺寸和指定颜色的矢量图标
     *
     * @param icon   图标枚举
     * @param width  宽度
     * @param height 高度
     * @param color  目标渲染颜色
     * @return Icon 实例
     */
    public static Icon getColoredIcon(AppIcons icon, int width, int height, Color color) {
        final AppIcons finalIcon = (icon != null) ? icon : AppIcons.JAR;
        if (color == null) {
            return getIcon(finalIcon, width, height);
        }
        final Color finalColor = color;
        String cacheKey = finalIcon.getResourcePath() + "_" + width + "x" + height + "_c" + Integer.toHexString(finalColor.getRGB());
        Icon cached = ICON_CACHE.get(cacheKey);
        if (cached != null) {
            return cached;
        }
        Icon created;
        try {
            FlatSVGIcon svgIcon = new FlatSVGIcon(finalIcon.getResourcePath(), width, height);
            svgIcon.setColorFilter(new FlatSVGIcon.ColorFilter(c -> {
                if (c == null) return finalColor;
                int alpha = c.getAlpha();
                return alpha == 0 ? c : new Color(finalColor.getRed(), finalColor.getGreen(), finalColor.getBlue(), alpha);
            }));
            created = svgIcon;
        } catch (Exception e) {
            log.warn("无法加载彩色 SVG 图标: {}", finalIcon.getResourcePath(), e);
            return getIcon(finalIcon, width, height);
        }
        ICON_CACHE.put(cacheKey, created);
        return created;
    }

    /**
     * 获取指定枚举正方形尺寸和指定颜色的矢量图标
     *
     * @param icon  图标枚举
     * @param size  宽高尺寸
     * @param color 目标渲染颜色
     * @return Icon 实例
     */
    public static Icon getColoredIcon(AppIcons icon, int size, Color color) {
        return getColoredIcon(icon, size, size, color);
    }

    /**
     * 保持向下兼容的纯白图标获取方法
     */
    public static Icon getWhiteAdaptiveIcon(String name, int width, int height) {
        return getIcon(name, width, height);
    }

    /**
     * 内部通用图标缓存加载实现（自动绑定单图标/全局/主题三层动态响应式颜色过滤器）
     *
     * @param icon   图标枚举
     * @param width  宽度
     * @param height 高度
     * @return Icon 实例
     */
    private static Icon getIconByPath(AppIcons icon, int width, int height) {
        final AppIcons finalIcon = icon != null ? icon : AppIcons.JAR;
        String resourcePath = finalIcon.getResourcePath();
        String cacheKey = resourcePath + "_" + width + "x" + height;
        Icon cached = ICON_CACHE.get(cacheKey);
        if (cached != null) {
            return cached;
        }
        FlatSVGIcon created;
        try {
            created = new FlatSVGIcon(resourcePath, width, height);
        } catch (Exception e) {
            log.warn("无法加载 SVG 图标: {}, 降级使用 jar.svg", resourcePath, e);
            created = new FlatSVGIcon(AppIcons.JAR.getResourcePath(), width, height);
        }
        created.setColorFilter(new FlatSVGIcon.ColorFilter(c -> mapDynamicIconColor(finalIcon, c)));
        ICON_CACHE.put(cacheKey, created);
        return created;
    }

    /**
     * 预热指定枚举与尺寸的 SVG 图标：强制在后台线程完成 SVG XML 解析与指令树构建，
     * 避免 FlatSVGIcon 因懒加载机制而在 EDT 首次 paintIcon 时同步解析 SVG DOM。
     */
    public static void warmupIcon(AppIcons icon, int size) {
        Icon loaded = getIcon(icon, size, size);
        if (loaded instanceof FlatSVGIcon svgIcon) {
            svgIcon.hasFound();
        }
    }

    /**
     * 快捷创建标准工具栏图标按钮
     *
     * @param icon     图标枚举
     * @param size     图标尺寸
     * @param tooltip  悬停提示文本
     * @param listener 点击事件监听器
     * @return 配置完毕的 JButton
     */
    public static JButton createIconButton(AppIcons icon, int size, String tooltip, ActionListener listener) {
        JButton btn = new JButton(icon.get(size));
        btn.putClientProperty("JButton.buttonType", "toolBarButton");
        btn.setFocusable(false);
        btn.setCursor(Cursor.getPredefinedCursor(Cursor.HAND_CURSOR));
        if (tooltip != null && !tooltip.isEmpty()) {
            btn.setToolTipText(tooltip);
        }
        if (listener != null) {
            btn.addActionListener(listener);
        }
        return btn;
    }
}
