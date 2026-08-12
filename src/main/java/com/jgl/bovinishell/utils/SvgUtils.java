package com.jgl.bovinishell.utils;

import com.jgl.bovinishell.ui.icon.*;
import javafx.scene.Node;

/**
 * SVG 工具类，现已重构为门面(Facade)模式。
 * 内部实现被深度解耦为 SvgResourceLoader, SvgParser 和 SvgIconBuilder。
 * 保持原有静态 API 风格，确保外部数百处现有调用完全不受影响。
 */
public class SvgUtils {
    
    private static final SvgParser parser;

    static {
        // 使用组合策略模式初始化 SVG 加载器：先尝试 UrlLoader，再尝试 PluginLoader，最后尝试 ClasspathLoader
        SvgResourceLoader loader = new CompositeSvgLoader(
            new UrlSvgLoader(),
            new PluginSvgLoader(),
            new ClasspathSvgLoader()
        );
        parser = new SvgParser(loader);
    }

    /**
     * 解析指定资源路径下的 SVG 文件，并提取其中的矢量路径及样式信息。
     * 门面模式：代理给底层的 SvgParser
     * 
     * @param resourcePath SVG 文件的资源路径
     * @return 解析后的 SVG 图标数据
     */
    public static SvgIconData parseSvg(String resourcePath) {
        return parser.parse(resourcePath);
    }

    /**
     * 门面模式：代理给 SvgIconBuilder，使用全局默认尺寸和颜色
     * 
     * @param data 解析后的 SVG 图标数据
     * @return 构建好的 JavaFX 节点
     */
    public static Node createSvgIconNode(SvgIconData data) {
        return SvgIconBuilder.from(data).build();
    }

    /**
     * 门面模式：代理给 SvgIconBuilder，使用默认 16px 尺寸
     * 
     * @param data 解析后的 SVG 图标数据
     * @param defaultColor 默认填充颜色
     * @return 构建好的 JavaFX 节点
     */
    public static Node createSvgIconNode(SvgIconData data, String defaultColor) {
        return SvgIconBuilder.from(data).color(defaultColor).size(16.0).build();
    }

    /**
     * 门面模式：代理给 SvgIconBuilder，使用自定义尺寸
     * 
     * @param data 解析后的 SVG 图标数据
     * @param targetSize 目标尺寸大小
     * @return 构建好的 JavaFX 节点
     */
    public static Node createSvgIconNode(SvgIconData data, double targetSize) {
        return SvgIconBuilder.from(data).size(targetSize).build();
    }

    /**
     * 门面模式：代理给 SvgIconBuilder，全量自定义参数
     * 
     * @param data 解析后的 SVG 图标数据
     * @param defaultColor 默认填充颜色
     * @param targetSize 目标尺寸大小
     * @return 构建好的 JavaFX 节点
     */
    public static Node createSvgIconNode(SvgIconData data, String defaultColor, double targetSize) {
        return SvgIconBuilder.from(data).color(defaultColor).size(targetSize).build();
    }
}
