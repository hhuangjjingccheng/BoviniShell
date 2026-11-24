package com.jgl.bovinishell.utils;

import com.formdev.flatlaf.extras.FlatSVGIcon;
import com.jgl.bovinishell.config.AppIcons;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import javax.swing.*;
import java.awt.*;
import java.awt.event.ActionListener;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.Map;

/**
 * 全局统一 SVG 矢量图标加载与缓存管理工具 (IconUtils)。
 * <p>
 * 基于 {@link AppIcons} 强类型枚举，提供线程安全的并发缓存、自动缺失兜底以及全局纯白渲染。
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

    static {
        // 全局配置 FlatSVGIcon 管道过滤器：所有 SVG 矢量图标均统一转为纯白色 (#FFFFFF)
        FlatSVGIcon.ColorFilter.getInstance().setMapper(color -> {
            if (color == null) {
                return Color.WHITE;
            }
            int alpha = color.getAlpha();
            return alpha == 0 ? color : new Color(255, 255, 255, alpha);
        });
    }

    private IconUtils() {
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
        return getIconByPath(icon.getResourcePath(), width, height);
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
        return getRotatedIcon(icon, angleDegrees, size, size);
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
        String cacheKey = (icon != null ? icon.getResourcePath() : "null") + "_" + width + "x" + height + "_rot" + (int) angleDegrees;
        Icon existing = ICON_CACHE.get(cacheKey);
        if (existing != null) {
            return existing;
        }
        Icon baseIcon = getIcon(icon, srcWidth, srcHeight);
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
     * 内部通用图标缓存加载实现
     *
     * @param resourcePath classpath 路径（如 "icon/terminal.svg"）
     * @param width        宽度
     * @param height       高度
     * @return Icon 实例
     */
    private static Icon getIconByPath(String resourcePath, int width, int height) {
        String cacheKey = resourcePath + "_" + width + "x" + height;
        Icon cached = ICON_CACHE.get(cacheKey);
        if (cached != null) {
            return cached;
        }
        Icon created;
        try {
            created = new FlatSVGIcon(resourcePath, width, height);
        } catch (Exception e) {
            log.warn("无法加载 SVG 图标: {}, 降级使用 jar.svg", resourcePath, e);
            created = new FlatSVGIcon(AppIcons.JAR.getResourcePath(), width, height);
        }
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
