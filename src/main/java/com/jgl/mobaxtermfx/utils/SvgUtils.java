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
            
            javax.xml.parsers.DocumentBuilderFactory factory = javax.xml.parsers.DocumentBuilderFactory.newInstance();
            factory.setValidating(false);
            factory.setFeature("http://apache.org/xml/features/nonvalidating/load-external-dtd", false);
            javax.xml.parsers.DocumentBuilder builder = factory.newDocumentBuilder();
            org.w3c.dom.Document document = builder.parse(is);
            
            org.w3c.dom.Element svgElement = document.getDocumentElement();
            String viewBox = svgElement.getAttribute("viewBox");
            if (viewBox != null && !viewBox.isEmpty()) {
                String[] parts = viewBox.trim().split("\\s+");
                if (parts.length >= 4) {
                    try {
                        data.originalWidth = Double.parseDouble(parts[2]);
                        data.originalHeight = Double.parseDouble(parts[3]);
                    } catch (Exception ignored) {}
                } else {
                    String[] commaParts = viewBox.trim().split(",");
                    if (commaParts.length >= 4) {
                        try {
                            data.originalWidth = Double.parseDouble(commaParts[2]);
                            data.originalHeight = Double.parseDouble(commaParts[3]);
                        } catch (Exception ignored) {}
                    }
                }
            }
            
            parseNode(svgElement, data, null, null, null);
            
        } catch (Exception e) {
            e.printStackTrace();
        }
        return data;
    }

    private static void parseNode(org.w3c.dom.Node node, SvgIconData data, String parentFill, String parentStroke, String parentStrokeWidth) {
        if (node.getNodeType() == org.w3c.dom.Node.ELEMENT_NODE) {
            org.w3c.dom.Element el = (org.w3c.dom.Element) node;
            
            String fill = el.hasAttribute("fill") ? el.getAttribute("fill") : parentFill;
            String stroke = el.hasAttribute("stroke") ? el.getAttribute("stroke") : parentStroke;
            String strokeWidth = el.hasAttribute("stroke-width") ? el.getAttribute("stroke-width") : parentStrokeWidth;
            
            String nodeName = el.getNodeName().toLowerCase();
            if ("path".equals(nodeName)) {
                String d = el.getAttribute("d");
                if (d != null && !d.isEmpty()) {
                    data.paths.add(new SvgPathData(d, fill, stroke, strokeWidth));
                }
            } else if ("circle".equals(nodeName)) {
                String cxStr = el.getAttribute("cx");
                String cyStr = el.getAttribute("cy");
                String rStr = el.getAttribute("r");
                if (!cxStr.isEmpty() && !cyStr.isEmpty() && !rStr.isEmpty()) {
                    try {
                        double cx = Double.parseDouble(cxStr);
                        double cy = Double.parseDouble(cyStr);
                        double r = Double.parseDouble(rStr);
                        String d = "M " + (cx - r) + "," + cy + " a " + r + "," + r + " 0 1,0 " + (r * 2) + ",0 a " + r + "," + r + " 0 1,0 " + (-r * 2) + ",0";
                        data.paths.add(new SvgPathData(d, fill, stroke, strokeWidth));
                    } catch (Exception ignored) {}
                }
            } else if ("rect".equals(nodeName)) {
                String xStr = el.getAttribute("x");
                String yStr = el.getAttribute("y");
                String wStr = el.getAttribute("width");
                String hStr = el.getAttribute("height");
                double x = xStr.isEmpty() ? 0 : Double.parseDouble(xStr);
                double y = yStr.isEmpty() ? 0 : Double.parseDouble(yStr);
                if (!wStr.isEmpty() && !hStr.isEmpty()) {
                    try {
                        double w = Double.parseDouble(wStr);
                        double h = Double.parseDouble(hStr);
                        String d = "M " + x + "," + y + " h " + w + " v " + h + " h " + (-w) + " Z";
                        data.paths.add(new SvgPathData(d, fill, stroke, strokeWidth));
                    } catch (Exception ignored) {}
                }
            }
            
            org.w3c.dom.NodeList children = el.getChildNodes();
            for (int i = 0; i < children.getLength(); i++) {
                parseNode(children.item(i), data, fill, stroke, strokeWidth);
            }
        }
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
        
        // 添加一个不可见的矩形以强制对齐 viewBox 的尺寸
        // 解析并生成任何 SVG 的时候，都会在底下额外画一个与 viewBox 尺寸完全一致的完全透明的长方形。
        // 这样一来，无论里面的图标偏向哪边、占多大，JavaFX 缩放时都能够强制以原始画布（比如 256x256）的长宽边界作为基础来进行等比缩放和绝对居中。
        javafx.scene.shape.Rectangle viewBoxRect = new javafx.scene.shape.Rectangle(0, 0, data.originalWidth, data.originalHeight);
        viewBoxRect.setFill(Color.TRANSPARENT);
        viewBoxRect.setStroke(null);
        group.getChildren().add(viewBoxRect);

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
