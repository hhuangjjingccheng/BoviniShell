package com.jgl.mobaxtermfx.utils;

import javafx.scene.Group;
import javafx.scene.Node;
import javafx.scene.paint.Color;
import javafx.scene.shape.SVGPath;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import java.util.Scanner;

public class SvgUtils {

    public static class SvgIconData {
        public final List<SvgPathData> paths = new ArrayList<>();
        public double originalWidth = 24.0;
        public double originalHeight = 24.0;
    }

    public static class SvgPathData {
        public String d;
        public String fill;
        public String stroke;
        public String strokeWidth;
        public SvgPathData(String d, String fill, String stroke, String strokeWidth) {
            this.d = d;
            this.fill = fill;
            this.stroke = stroke;
            this.strokeWidth = strokeWidth;
        }
    }

    public static SvgIconData parseSvg(String resourcePath) {
        SvgIconData data = new SvgIconData();
        try (InputStream is = SvgUtils.class.getResourceAsStream(resourcePath)) {
            if (is == null) {
                System.err.println("Cannot find SVG resource: " + resourcePath);
                return data;
            }
            Scanner scanner = new Scanner(is, StandardCharsets.UTF_8.name()).useDelimiter("\\A");
            String content = scanner.hasNext() ? scanner.next() : "";
            
            String viewBox = extractAttribute(content, "viewBox=\"");
            if (viewBox != null) {
                String[] parts = viewBox.trim().split("\\s+(?=[0-9])|(?<=[0-9])\\s+");
                if (parts.length >= 4) {
                    try {
                        data.originalWidth = Double.parseDouble(parts[2]);
                        data.originalHeight = Double.parseDouble(parts[3]);
                    } catch (Exception ignored) {}
                } else {
                    String[] commaParts = viewBox.trim().split(" ");
                    if (commaParts.length >= 4) {
                        try {
                            data.originalWidth = Double.parseDouble(commaParts[2]);
                            data.originalHeight = Double.parseDouble(commaParts[3]);
                        } catch (Exception ignored) {}
                    }
                }
            }
            
            int idx = 0;
            while (true) {
                idx = content.indexOf("<path", idx);
                if (idx == -1) break;
                int endIdx = content.indexOf("/>", idx);
                if (endIdx == -1) endIdx = content.indexOf(">", idx);
                if (endIdx == -1) break;
                String pathStr = content.substring(idx, endIdx);
                
                String d = extractAttribute(pathStr, "d=\"");
                String fill = extractAttribute(pathStr, "fill=\"");
                String stroke = extractAttribute(pathStr, "stroke=\"");
                String strokeWidth = extractAttribute(pathStr, "stroke-width=\"");
                if (d != null) {
                    data.paths.add(new SvgPathData(d, fill, stroke, strokeWidth));
                }
                idx = endIdx;
            }
        } catch (Exception e) {
            e.printStackTrace();
        }
        return data;
    }

    private static String extractAttribute(String tag, String attrPrefix) {
        int start = tag.indexOf(attrPrefix);
        if (start == -1) return null;
        start += attrPrefix.length();
        int end = tag.indexOf("\"", start);
        if (end == -1) return null;
        return tag.substring(start, end);
    }

    public static Node createSvgIconNode(SvgIconData data, String defaultColor) {
        return createSvgIconNode(data, defaultColor, 16.0);
    }

    public static Node createSvgIconNode(SvgIconData data, String defaultColor, double targetSize) {
        Group group = new Group();
        for (SvgPathData pathData : data.paths) {
            SVGPath p = new SVGPath();
            p.setContent(pathData.d);
            
            if ("none".equals(pathData.fill)) {
                p.setFill(null);
            } else if (pathData.fill != null && !pathData.fill.isEmpty() && !pathData.fill.equals("currentColor")) {
                try {
                    p.setFill(Color.web(pathData.fill));
                } catch (Exception ignored) {
                    p.setFill(Color.web(defaultColor));
                }
            } else {
                p.setFill(Color.web(defaultColor));
            }
            
            if (pathData.stroke != null && !pathData.stroke.isEmpty()) {
                if ("currentColor".equals(pathData.stroke)) {
                    p.setStroke(Color.web(defaultColor));
                } else if (!"none".equals(pathData.stroke)) {
                    try {
                        p.setStroke(Color.web(pathData.stroke));
                    } catch (Exception ignored) {}
                }
                if (pathData.strokeWidth != null) {
                    try {
                        p.setStrokeWidth(Double.parseDouble(pathData.strokeWidth));
                    } catch (Exception ignored) {}
                }
            }

            group.getChildren().add(p);
        }
        
        double originalWidth = data.originalWidth;
        double originalHeight = data.originalHeight;
        double scale = targetSize / originalWidth;
        group.setScaleX(scale);
        group.setScaleY(scale);
        
        javafx.scene.layout.Pane wrapper = new javafx.scene.layout.Pane(group);
        wrapper.setPrefSize(targetSize, targetSize);
        wrapper.setMinSize(targetSize, targetSize);
        wrapper.setMaxSize(targetSize, targetSize);
        
        group.layoutXProperty().bind(wrapper.widthProperty().subtract(originalWidth).divide(2));
        group.layoutYProperty().bind(wrapper.heightProperty().subtract(originalHeight).divide(2));
        
        return wrapper;
    }
}
