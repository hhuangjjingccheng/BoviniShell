package com.jgl.fxshell.utils;

import com.jgl.fxshell.config.AppConstants;
import com.jgl.fxshell.core.AppContext;
import com.jgl.fxshell.ui.icon.IconExtensionPoint;
import javafx.scene.Group;
import javafx.scene.Node;
import javafx.scene.layout.Pane;
import javafx.scene.paint.Color;
import javafx.scene.shape.Rectangle;
import javafx.scene.shape.SVGPath;
import org.pf4j.PluginManager;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.w3c.dom.Document;
import org.w3c.dom.Element;
import org.w3c.dom.NodeList;

import javax.xml.parsers.DocumentBuilder;
import javax.xml.parsers.DocumentBuilderFactory;
import java.io.InputStream;
import java.util.ArrayList;
import java.util.List;

/**
 * SVG 工具类，用于解析本地 SVG 资源并生成 JavaFX 可渲染的矢量图标节点。
 */
public class SvgUtils {
    private static final Logger log = LoggerFactory.getLogger(SvgUtils.class);

    /**
     * 解析指定资源路径下的 SVG 文件流，支持通过插件扩展。
     */
    private static InputStream getSvgStream(String resourcePath) {
        // 尝试从插件管理器加载（由于静态工具类可能在极早期被调用，安全判断）
        try {
            PluginManager pm = AppContext.getPluginManager();
            if (pm != null) {
                List<IconExtensionPoint> iconExtensions = pm.getExtensions(IconExtensionPoint.class);
                for (IconExtensionPoint extension : iconExtensions) {
                    InputStream is = extension.getIconStream(resourcePath);
                    if (is != null) {
                        return is;
                    }
                }
            }
        } catch (Exception e) {
            log.warn("Failed to load SVG from plugins: {}", e.getMessage());
        }
        
        // 插件不存在覆盖或未启动时，回退到默认机制
        return SvgUtils.class.getResourceAsStream(resourcePath);
    }


    /**
     * SvgIconData 类
     */
    public static class SvgIconData {
        /**
         * 表示 paths 的字段。
         */
        public final List<SvgPathData> paths = new ArrayList<>();
        /**
         * 表示 originalWidth 的字段。
         */
        public double originalWidth = 24.0;
        /**
         * 表示 originalHeight 的字段。
         */
        public double originalHeight = 24.0;
    }

    /**
     * SvgPathData 类
     */
    public static class SvgPathData {
        /**
         * 表示 d 的字段。
         */
        public String d;
        /**
         * 表示 fill 的字段。
         */
        public String fill;
        /**
         * 表示 stroke 的字段。
         */
        public String stroke;
        /**
         * 表示 strokeWidth 的字段。
         */
        public String strokeWidth;
        /**
         * 构造一个新的 SvgPathData 实例。*/
        public SvgPathData(String d, String fill, String stroke, String strokeWidth) {
            this.d = d;
            this.fill = fill;
            this.stroke = stroke;
            this.strokeWidth = strokeWidth;
        }
    }

    /**
     * 解析指定资源路径下的 SVG 文件，并提取其中的矢量路径及样式信息。
     * @param resourcePath SVG 文件在 resources 目录下的绝对路径
     * @return 包含 SVG 原始宽高和路径数据的对象
     */
    public static SvgIconData parseSvg(String resourcePath) {
        SvgIconData data = new SvgIconData();
        try (InputStream is = getSvgStream(resourcePath)) {
            if (is == null) {
                log.error("Cannot find SVG resource: " + resourcePath);
                return data;
            }
            
            DocumentBuilderFactory factory = DocumentBuilderFactory.newInstance();
            factory.setValidating(false);
            factory.setFeature("http://apache.org/xml/features/nonvalidating/load-external-dtd", false);
            DocumentBuilder builder = factory.newDocumentBuilder();
            Document document = builder.parse(is);
            
            Element svgElement = document.getDocumentElement();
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
            log.error("Exception occurred: ", e);
        }
        return data;
    }

    /**
     * 执行 parseNode 相关的操作逻辑。*/
    private static void parseNode(org.w3c.dom.Node node, SvgIconData data, String parentFill, String parentStroke, String parentStrokeWidth) {
        if (node.getNodeType() == org.w3c.dom.Node.ELEMENT_NODE) {
            Element el = (Element) node;
            
            String fill = el.hasAttribute("fill") ? el.getAttribute("fill") : parentFill;
            String stroke = el.hasAttribute("stroke") ? el.getAttribute("stroke") : parentStroke;
            String strokeWidth = el.hasAttribute("stroke-width") ? el.getAttribute("stroke-width") : parentStrokeWidth;
            
            String nodeName = el.getNodeName().toLowerCase();
            if ("path".equals(nodeName)) {
                String d = el.getAttribute("d");
                if (!d.isEmpty()) {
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
            
            NodeList children = el.getChildNodes();
            for (int i = 0; i < children.getLength(); i++) {
                parseNode(children.item(i), data, fill, stroke, strokeWidth);
            }
        }
    }



    /**
     * 根据解析出的 SVG 数据，生成一个 JavaFX 节点用于在 UI 中展示该图标。
     * 支持自适应缩放并可动态设置图标的默认颜色。
     * @return 包含矢量图形的 Node 节点
     */
    private static String getSvgCssClass(String color) {
        if (AppConstants.COLOR_ICON_NORMAL.equalsIgnoreCase(color)) return "svg-icon-normal";
        if ("#4b89c9".equalsIgnoreCase(color)) return "svg-icon-active";
        if ("#555555".equalsIgnoreCase(color)) return "svg-icon-dark";
        if ("#333333".equalsIgnoreCase(color)) return "svg-icon-darker";
        if ("#999999".equalsIgnoreCase(color) || "#666666".equalsIgnoreCase(color)) return "svg-icon-light";
        if (color != null && color.startsWith("-fx-color-")) {
            return color.substring(4); // 例如: "-fx-color-svg-icon-active" -> "color-svg-icon-active"
        }
        return null;
    }

    public static Node createSvgIconNode(SvgIconData data, String defaultColor, double targetSize) {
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
                        // 对于描边颜色（stroke），如果需要的话，我们假设类名映射逻辑应该是相似的，
                        // 但由于我们在 base.css 中定义的类主要是针对 -fx-fill，因此我们需要映射特定于描边的类
                        // 实际上我们已经在 base.css 中添加了 svg-icon-stroke-*！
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

        // 添加一个不可见的矩形以强制对齐 viewBox 的尺寸
        // 解析并生成任何 SVG 的时候，都会在底下额外画一个与 viewBox 尺寸完全一致的完全透明的长方形。
        // 这样一来，无论里面的图标偏向哪边、占多大，JavaFX 缩放时都能够强制以原始画布（比如 256x256）的长宽边界作为基础来进行等比缩放和绝对居中。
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

    public static Node createSvgIconNode(SvgIconData data) {
        return createSvgIconNode(data, AppConstants.COLOR_ICON_NORMAL, AppConstants.SIZE_ICON_DEFAULT);
    }

    /**
     * 执行 createSvgIconNode 相关的操作逻辑。*/
    public static Node createSvgIconNode(SvgIconData data, String defaultColor) {
        return createSvgIconNode(data, defaultColor, 16.0);
    }


    public static Node createSvgIconNode(SvgIconData data, double targetSize) {
        return createSvgIconNode(data, AppConstants.COLOR_ICON_NORMAL, targetSize);
    }
}
