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
 * 负责解析 XML 格式的 SVG 文件并转换为 SvgIconData 实体
 */
public class SvgParser {
    private static final Logger log = LoggerFactory.getLogger(SvgParser.class);
    private final SvgResourceLoader loader;

    public SvgParser(SvgResourceLoader loader) {
        this.loader = loader;
    }

    public SvgIconData parse(String resourcePath) {
        SvgIconData data = new SvgIconData();
        try (InputStream is = loader.load(resourcePath)) {
            if (is == null) {
                log.error("Cannot find SVG resource: {}", resourcePath);
                return data;
            }
            
            DocumentBuilderFactory factory = DocumentBuilderFactory.newInstance();
            factory.setValidating(false);
            factory.setFeature("http://apache.org/xml/features/nonvalidating/load-external-dtd", false);
            DocumentBuilder builder = factory.newDocumentBuilder();
            Document document = builder.parse(is);
            
            Element svgElement = document.getDocumentElement();
            parseViewBox(svgElement, data);
            
            parseNode(svgElement, data, null, null, null);
            
        } catch (Exception e) {
            log.error("Exception occurred while parsing SVG: {}", resourcePath, e);
        }
        return data;
    }

    private void parseViewBox(Element svgElement, SvgIconData data) {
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
    }

    private void parseNode(Node node, SvgIconData data, String parentFill, String parentStroke, String parentStrokeWidth) {
        if (node.getNodeType() == Node.ELEMENT_NODE) {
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
}
