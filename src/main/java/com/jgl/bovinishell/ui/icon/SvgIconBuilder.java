package com.jgl.bovinishell.ui.icon;

import com.jgl.bovinishell.config.AppConfigManager;
import com.jgl.bovinishell.config.AppConstants;
import javafx.scene.Group;
import javafx.scene.Node;
import javafx.scene.layout.Pane;
import javafx.scene.paint.Color;
import javafx.scene.shape.Rectangle;
import javafx.scene.shape.SVGPath;

/**
 * SVG 图标构建器。
 * 采用构建者模式，基于 SvgIconData 流式构建 JavaFX 渲染节点。
 */
public class SvgIconBuilder {
    // 内部持有的 SVG 图标数据
    private final SvgIconData data;
    // 图标的默认颜色
    private String defaultColor = AppConstants.COLOR_ICON_NORMAL;
    // 图标的目标尺寸
    private double targetSize = AppConfigManager.loadConfig().getSvgSize();

    /**
     * 私有构造方法，初始化图标数据。
     *
     * @param data SVG 图标数据
     */
    private SvgIconBuilder(SvgIconData data) {
        this.data = data;
    }

    /**
     * 根据 SVG 图标数据创建一个构建器实例。
     *
     * @param data SVG 图标数据
     * @return SvgIconBuilder 实例
     */
    public static SvgIconBuilder from(SvgIconData data) {
        return new SvgIconBuilder(data);
    }

    /**
     * 设置图标的默认颜色。
     *
     * @param color 十六进制颜色字符串或颜色标识
     * @return 当前 SvgIconBuilder 实例，用于流式调用
     */
    public SvgIconBuilder color(String color) {
        if (color != null) {
            this.defaultColor = color;
        }
        return this;
    }

    /**
     * 设置图标的目标尺寸。
     *
     * @param size 图标的尺寸大小
     * @return 当前 SvgIconBuilder 实例，用于流式调用
     */
    public SvgIconBuilder size(double size) {
        this.targetSize = size;
        return this;
    }

    /**
     * 根据配置的参数构建最终的 JavaFX 节点。
     *
     * @return 构建完成的 JavaFX 节点组件
     */
    public Node build() {
        // 创建一个分组用于容纳所有 SVG 路径
        Group group = new Group();
        // 遍历所有 SVG 路径数据并进行转换
        for (SvgPathData pathData : data.paths) {
            SVGPath p = new SVGPath();
            p.setContent(pathData.d);
            
            StringBuilder styleBuilder = new StringBuilder();

            // 处理路径的填充颜色
            if ("none".equals(pathData.fill)) {
                p.setFill(null);
            } else {
                String fillColor = defaultColor;
                // 如果路径自带非空的填充色，且不为 currentColor，则使用自带颜色
                if (pathData.fill != null && !pathData.fill.isEmpty() && !pathData.fill.equals("currentColor")) {
                    fillColor = pathData.fill;
                }
                // 尝试映射为 CSS 样式类
                String mappedFillClass = getSvgCssClass(fillColor);
                if (mappedFillClass != null) {
                    p.getStyleClass().add(mappedFillClass);
                } else {
                    try {
                        // 使用指定的颜色进行填充
                        p.setFill(Color.web(fillColor));
                    } catch (Exception ignored) {
                        try {
                            // 解析失败时回退到默认颜色
                            p.setFill(Color.web(defaultColor));
                        } catch (Exception ignored2) {}
                    }
                }
            }
            
            // 处理路径的描边属性
            if (pathData.stroke != null && !pathData.stroke.isEmpty()) {
                String strokeColor = pathData.stroke;
                if ("currentColor".equals(pathData.stroke)) {
                    strokeColor = defaultColor;
                }
                if (!"none".equals(strokeColor)) {
                    String mappedStrokeClass = getSvgCssClass(strokeColor);
                    if (mappedStrokeClass != null) {
                        // 替换为描边专属的 CSS 类名
                        p.getStyleClass().add(mappedStrokeClass.replace("svg-icon-", "svg-icon-stroke-"));
                    } else {
                        try {
                            // 设置描边颜色
                            p.setStroke(Color.web(strokeColor));
                        } catch (Exception ignored) {}
                    }
                }
                if (pathData.strokeWidth != null) {
                    try {
                        // 设置描边宽度
                        p.setStrokeWidth(Double.parseDouble(pathData.strokeWidth));
                    } catch (Exception ignored) {}
                }
            }

            if (styleBuilder.length() > 0) {
                p.setStyle(styleBuilder.toString());
            }

            // 将路径加入分组
            group.getChildren().add(p);
        }
        
        // 创建一个透明的矩形用于定义视图边界，确保图标居中
        Rectangle viewBoxRect = new Rectangle(0, 0, data.originalWidth, data.originalHeight);
        viewBoxRect.setFill(Color.TRANSPARENT);
        viewBoxRect.setStroke(null);
        group.getChildren().add(viewBoxRect);

        // 计算缩放比例并应用
        double originalWidth = data.originalWidth;
        double originalHeight = data.originalHeight;
        double scale = targetSize / originalWidth;
        group.setScaleX(scale);
        group.setScaleY(scale);
        
        // 创建外层包裹面板并设置固定尺寸
        Pane wrapper = new Pane(group);
        wrapper.setPrefSize(targetSize, targetSize);
        wrapper.setMinSize(targetSize, targetSize);
        wrapper.setMaxSize(targetSize, targetSize);
        
        // 绑定布局属性以确保图标在容器内居中显示
        group.layoutXProperty().bind(wrapper.widthProperty().subtract(originalWidth).divide(2));
        group.layoutYProperty().bind(wrapper.heightProperty().subtract(originalHeight).divide(2));
        
        return wrapper;
    }

    /**
     * 将颜色字符串映射为对应的预定义 CSS 样式类。
     *
     * @param color 颜色字符串
     * @return 映射的 CSS 类名，如果没有匹配项则返回 null
     */
    private String getSvgCssClass(String color) {
        if (AppConstants.COLOR_ICON_NORMAL.equalsIgnoreCase(color)) return "svg-icon-normal";
        if (AppConstants.COLOR_ACTIVE.equalsIgnoreCase(color)) return "svg-icon-active";
        if (AppConstants.COLOR_ICON_DARK.equalsIgnoreCase(color)) return "svg-icon-dark";
        if (AppConstants.COLOR_ICON_DARKER.equalsIgnoreCase(color)) return "svg-icon-darker";
        if (AppConstants.COLOR_MUTED.equalsIgnoreCase(color) || "#666666".equalsIgnoreCase(color)) return "svg-icon-light";
        if (color != null && color.startsWith("-fx-color-")) {
            return color.substring(4);
        }
        return null;
    }
}
