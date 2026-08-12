package com.jgl.bovinishell.ui.icon;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.w3c.dom.Document;
import org.w3c.dom.Element;
import org.w3c.dom.Node;
import org.w3c.dom.NodeList;

import javax.xml.parsers.DocumentBuilder;
import javax.xml.parsers.DocumentBuilderFactory;
import java.io.InputStream;

/**
 * 负责解析 XML 格式的 SVG 文件并转换为 SvgIconData 实体的解析器。
 */
public class SvgParser {
    private static final Logger log = LoggerFactory.getLogger(SvgParser.class);
    private final SvgResourceLoader loader;

    /**
     * 构造一个新的 SVG 解析器。
     *
     * @param loader 用于加载 SVG 资源流的加载器
     */
    public SvgParser(SvgResourceLoader loader) {
        this.loader = loader;
    }

    /**
     * 解析指定路径的 SVG 资源。
     *
     * @param resourcePath SVG 资源的路径
     * @return 解析后的 SvgIconData 数据，如果解析失败则返回空的数据对象
     */
    public SvgIconData parse(String resourcePath) {
        SvgIconData data = new SvgIconData();
        try (InputStream is = loader.load(resourcePath)) {
            if (is == null) {
                log.error("无法找到 SVG 资源: {}", resourcePath);
                return data;
            }
            
            // 配置 DocumentBuilderFactory 以禁用外部 DTD 加载，防止 XXE 攻击并加快解析速度
            DocumentBuilderFactory factory = DocumentBuilderFactory.newInstance();
            factory.setValidating(false);
            factory.setFeature("http://apache.org/xml/features/nonvalidating/load-external-dtd", false);
            DocumentBuilder builder = factory.newDocumentBuilder();
            Document document = builder.parse(is);
            
            // 获取 SVG 的根节点并解析 viewBox 属性
            Element svgElement = document.getDocumentElement();
            parseViewBox(svgElement, data);
            
            // 递归解析所有子节点，提取路径、圆形、矩形等图形数据
            parseNode(svgElement, data, null, null, null);
            
        } catch (Exception e) {
            log.error("解析 SVG 发生异常: {}", resourcePath, e);
        }
        return data;
    }

    /**
     * 解析 SVG 的 viewBox 属性并提取原始的宽度和高度。
     *
     * @param svgElement SVG 根节点元素
     * @param data       用于存储解析结果的图标数据对象
     */
    private void parseViewBox(Element svgElement, SvgIconData data) {
        String viewBox = svgElement.getAttribute("viewBox");
        if (viewBox != null && !viewBox.isEmpty()) {
            // 尝试以空格分隔解析 viewBox 属性
            String[] parts = viewBox.trim().split("\\s+");
            if (parts.length >= 4) {
                try {
                    data.originalWidth = Double.parseDouble(parts[2]);
                    data.originalHeight = Double.parseDouble(parts[3]);
                } catch (Exception ignored) {}
            } else {
                // 如果空格分隔失败，则尝试以逗号分隔解析
                String[] commaParts = viewBox.trim().split(",");
                if (commaParts.length >= 4) {
                    try {
                        data.originalWidth = Double.parseDouble(commaParts[2]);
                        data.originalHeight = Double.parseDouble(commaParts[3]);
                    } catch (Exception ignored) {}
                }
            }
        }
    }

    /**
     * 递归解析 XML 节点，将其转换为 SVG 路径并保存到数据对象中。
     *
     * @param node             当前正在解析的节点
     * @param data             用于存储解析结果的图标数据对象
     * @param parentFill       父节点的填充颜色，用于属性继承
     * @param parentStroke     父节点的描边颜色，用于属性继承
     * @param parentStrokeWidth 父节点的描边宽度，用于属性继承
     */
    private void parseNode(Node node, SvgIconData data, String parentFill, String parentStroke, String parentStrokeWidth) {
        if (node.getNodeType() == Node.ELEMENT_NODE) {
            Element el = (Element) node;
            
            // 继承父节点的样式属性，如果当前节点存在则覆盖
            String fill = el.hasAttribute("fill") ? el.getAttribute("fill") : parentFill;
            String stroke = el.hasAttribute("stroke") ? el.getAttribute("stroke") : parentStroke;
            String strokeWidth = el.hasAttribute("stroke-width") ? el.getAttribute("stroke-width") : parentStrokeWidth;
            
            String nodeName = el.getNodeName().toLowerCase();
            if ("path".equals(nodeName)) {
                // 解析 path 节点
                String d = el.getAttribute("d");
                if (!d.isEmpty()) {
                    data.paths.add(new SvgPathData(d, fill, stroke, strokeWidth));
                }
            } else if ("circle".equals(nodeName)) {
                // 将 circle 节点转换为 path 的 d 属性数据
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
                // 将 rect 节点转换为 path 的 d 属性数据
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
            
            // 递归处理所有的子节点
            NodeList children = el.getChildNodes();
            for (int i = 0; i < children.getLength(); i++) {
                parseNode(children.item(i), data, fill, stroke, strokeWidth);
            }
        }
    }
}
