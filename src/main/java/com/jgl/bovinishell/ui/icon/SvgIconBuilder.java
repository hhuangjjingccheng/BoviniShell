package com.jgl.bovinishell.ui.icon;

import com.jgl.bovinishell.config.AppConstants;
import javafx.scene.Group;
import javafx.scene.Node;
import javafx.scene.layout.Pane;
import javafx.scene.paint.Color;
import javafx.scene.shape.Rectangle;
import javafx.scene.shape.SVGPath;

/**
 * 构建者模式：基于 SvgIconData 流式构建 JavaFX 渲染节点
 */
public class SvgIconBuilder {
    private final SvgIconData data;
    private String defaultColor = AppConstants.COLOR_ICON_NORMAL;
    private double targetSize = com.jgl.bovinishell.config.AppConfigManager.loadConfig().getSvgSize();

    private SvgIconBuilder(SvgIconData data) {
        this.data = data;
    }

    public static SvgIconBuilder from(SvgIconData data) {
        return new SvgIconBuilder(data);
    }

    public SvgIconBuilder color(String color) {
        if (color != null) {
            this.defaultColor = color;
        }
        return this;
    }

    public SvgIconBuilder size(double size) {
        this.targetSize = size;
        return this;
    }

    public Node build() {
        Group group = new Group();
        for (SvgPathData pathData : data.paths) {
            SVGPath p = new SVGPath();
            p.setContent(pathData.d);
            
            StringBuilder styleBuilder = new StringBuilder();

            if ("none".equals(pathData.fill)) {
                p.setFill(null);
            } else {
                String fillColor = defaultColor;
                if (pathData.fill != null && !pathData.fill.isEmpty() && !pathData.fill.equals("currentColor")) {
                    fillColor = pathData.fill;
                }
                String mappedFillClass = getSvgCssClass(fillColor);
                if (mappedFillClass != null) {
                    p.getStyleClass().add(mappedFillClass);
                } else {
                    try {
                        p.setFill(Color.web(fillColor));
                    } catch (Exception ignored) {
                        try {
                            p.setFill(Color.web(defaultColor));
                        } catch (Exception ignored2) {}
                    }
                }
            }
            
            if (pathData.stroke != null && !pathData.stroke.isEmpty()) {
                String strokeColor = pathData.stroke;
                if ("currentColor".equals(pathData.stroke)) {
                    strokeColor = defaultColor;
                }
                if (!"none".equals(strokeColor)) {
                    String mappedStrokeClass = getSvgCssClass(strokeColor);
                    if (mappedStrokeClass != null) {
                        p.getStyleClass().add(mappedStrokeClass.replace("svg-icon-", "svg-icon-stroke-"));
                    } else {
                        try {
                            p.setStroke(Color.web(strokeColor));
                        } catch (Exception ignored) {}
                    }
                }
                if (pathData.strokeWidth != null) {
                    try {
                        p.setStrokeWidth(Double.parseDouble(pathData.strokeWidth));
                    } catch (Exception ignored) {}
                }
            }

            if (styleBuilder.length() > 0) {
                p.setStyle(styleBuilder.toString());
            }

            group.getChildren().add(p);
        }
        
        Rectangle viewBoxRect = new Rectangle(0, 0, data.originalWidth, data.originalHeight);
        viewBoxRect.setFill(Color.TRANSPARENT);
        viewBoxRect.setStroke(null);
        group.getChildren().add(viewBoxRect);

        double originalWidth = data.originalWidth;
        double originalHeight = data.originalHeight;
        double scale = targetSize / originalWidth;
        group.setScaleX(scale);
        group.setScaleY(scale);
        
        Pane wrapper = new Pane(group);
        wrapper.setPrefSize(targetSize, targetSize);
        wrapper.setMinSize(targetSize, targetSize);
        wrapper.setMaxSize(targetSize, targetSize);
        
        group.layoutXProperty().bind(wrapper.widthProperty().subtract(originalWidth).divide(2));
        group.layoutYProperty().bind(wrapper.heightProperty().subtract(originalHeight).divide(2));
        
        return wrapper;
    }

    private String getSvgCssClass(String color) {
        if (AppConstants.COLOR_ICON_NORMAL.equalsIgnoreCase(color)) return "svg-icon-normal";
        if (com.jgl.bovinishell.config.AppConstants.COLOR_ACTIVE.equalsIgnoreCase(color)) return "svg-icon-active";
        if (com.jgl.bovinishell.config.AppConstants.COLOR_ICON_DARK.equalsIgnoreCase(color)) return "svg-icon-dark";
        if (com.jgl.bovinishell.config.AppConstants.COLOR_ICON_DARKER.equalsIgnoreCase(color)) return "svg-icon-darker";
        if (com.jgl.bovinishell.config.AppConstants.COLOR_MUTED.equalsIgnoreCase(color) || "#666666".equalsIgnoreCase(color)) return "svg-icon-light";
        if (color != null && color.startsWith("-fx-color-")) {
            return color.substring(4);
        }
        return null;
    }
}
