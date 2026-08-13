package com.jgl.bovinishell.ui.icon;

import com.jgl.bovinishell.config.AppConstants;

import javax.swing.*;
import java.awt.*;
import java.awt.geom.AffineTransform;
import java.awt.geom.Path2D;
import java.awt.image.BufferedImage;
import java.util.ArrayList;
import java.util.List;

/**
 * Swing 版本的 SVG 图标构建器。
 * 将 SvgIconData 转换为 Swing 兼容的 Icon 或 Image。
 */
public class SwingSvgIconBuilder {
    private final SvgIconData data;
    private String defaultColor = AppConstants.COLOR_ICON_NORMAL;
    private double targetSize = AppConstants.SIZE_ICON_DEFAULT;

    private SwingSvgIconBuilder(SvgIconData data) {
        this.data = data;
    }

    public static SwingSvgIconBuilder from(SvgIconData data) {
        return new SwingSvgIconBuilder(data);
    }

    public SwingSvgIconBuilder color(String color) {
        if (color != null) {
            this.defaultColor = color;
        }
        return this;
    }

    public SwingSvgIconBuilder size(double size) {
        this.targetSize = size;
        return this;
    }

    /**
     * 构建为 Swing Icon
     */
    public Icon buildIcon() {
        return new SvgIcon(data, defaultColor, targetSize);
    }

    /**
     * 构建为 BufferedImage
     */
    public BufferedImage buildImage() {
        int size = (int) Math.round(targetSize);
        BufferedImage image = new BufferedImage(size, size, BufferedImage.TYPE_INT_ARGB);
        Graphics2D g2d = image.createGraphics();
        g2d.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
        g2d.setRenderingHint(RenderingHints.KEY_TEXT_ANTIALIASING, RenderingHints.VALUE_TEXT_ANTIALIAS_ON);
        
        drawSvg(g2d, size, size);
        g2d.dispose();
        return image;
    }

    /**
     * 绘制 SVG 到 Graphics2D
     */
    public void drawSvg(Graphics2D g2d, double width, double height) {
        double originalWidth = data.originalWidth;
        double originalHeight = data.originalHeight;
        double scale = targetSize / originalWidth;
        
        // 保存原始变换
        AffineTransform oldTransform = g2d.getTransform();
        
        // 计算居中偏移
        double scaledWidth = originalWidth * scale;
        double scaledHeight = originalHeight * scale;
        double offsetX = (width - scaledWidth) / 2;
        double offsetY = (height - scaledHeight) / 2;
        
        g2d.translate(offsetX, offsetY);
        g2d.scale(scale, scale);
        
        // 绘制每个路径
        for (SvgPathData pathData : data.paths) {
            Path2D path = parsePath(pathData.d);
            if (path == null) continue;
            
            // 设置填充
            if (!"none".equals(pathData.fill)) {
                Color fillColor = parseColor(pathData.fill);
                if (fillColor != null) {
                    g2d.setColor(fillColor);
                    g2d.fill(path);
                }
            }
            
            // 设置描边
            if (pathData.stroke != null && !pathData.stroke.isEmpty() && !"none".equals(pathData.stroke)) {
                Color strokeColor = parseColor(pathData.stroke);
                if (strokeColor != null) {
                    g2d.setColor(strokeColor);
                    float strokeWidth = 1.0f;
                    if (pathData.strokeWidth != null) {
                        try {
                            strokeWidth = Float.parseFloat(pathData.strokeWidth);
                        } catch (NumberFormatException ignored) {}
                    }
                    g2d.setStroke(new BasicStroke(strokeWidth));
                    g2d.draw(path);
                }
            }
        }
        
        // 恢复变换
        g2d.setTransform(oldTransform);
    }

    private Path2D parsePath(String pathData) {
        if (pathData == null || pathData.isEmpty()) return null;
        
        Path2D path = new Path2D.Double();
        String[] tokens = pathData.split("(?=[MmLlHhVvCcSsQqTtAaZz])|(?<=[MmLlHhVvCcSsQqTtAaZz])");
        
        double currentX = 0, currentY = 0;
        double startX = 0, startY = 0;
        char lastCommand = ' ';
        
        for (String token : tokens) {
            if (token.isEmpty()) continue;
            
            char command = token.charAt(0);
            String argsStr = token.substring(1).trim();
            String[] args = argsStr.isEmpty() ? new String[0] : argsStr.split("[,\\s]+");
            
            boolean relative = Character.isLowerCase(command);
            command = Character.toUpperCase(command);
            
            try {
                switch (command) {
                    case 'M': // Move to
                        if (args.length >= 2) {
                            double x = Double.parseDouble(args[0]);
                            double y = Double.parseDouble(args[1]);
                            if (relative) {
                                x += currentX;
                                y += currentY;
                            }
                            path.moveTo(x, y);
                            currentX = x;
                            currentY = y;
                            startX = x;
                            startY = y;
                            
                            // 处理额外的坐标对（隐式 L 命令）
                            for (int i = 2; i + 1 < args.length; i += 2) {
                                x = Double.parseDouble(args[i]);
                                y = Double.parseDouble(args[i + 1]);
                                if (relative) {
                                    x += currentX;
                                    y += currentY;
                                }
                                path.lineTo(x, y);
                                currentX = x;
                                currentY = y;
                            }
                        }
                        break;
                        
                    case 'L': // Line to
                        for (int i = 0; i + 1 < args.length; i += 2) {
                            double x = Double.parseDouble(args[i]);
                            double y = Double.parseDouble(args[i + 1]);
                            if (relative) {
                                x += currentX;
                                y += currentY;
                            }
                            path.lineTo(x, y);
                            currentX = x;
                            currentY = y;
                        }
                        break;
                        
                    case 'H': // Horizontal line to
                        for (String arg : args) {
                            double x = Double.parseDouble(arg);
                            if (relative) x += currentX;
                            path.lineTo(x, currentY);
                            currentX = x;
                        }
                        break;
                        
                    case 'V': // Vertical line to
                        for (String arg : args) {
                            double y = Double.parseDouble(arg);
                            if (relative) y += currentY;
                            path.lineTo(currentX, y);
                            currentY = y;
                        }
                        break;
                        
                    case 'C': // Cubic Bezier
                        for (int i = 0; i + 5 < args.length; i += 6) {
                            double x1 = Double.parseDouble(args[i]);
                            double y1 = Double.parseDouble(args[i + 1]);
                            double x2 = Double.parseDouble(args[i + 2]);
                            double y2 = Double.parseDouble(args[i + 3]);
                            double x = Double.parseDouble(args[i + 4]);
                            double y = Double.parseDouble(args[i + 5]);
                            if (relative) {
                                x1 += currentX; y1 += currentY;
                                x2 += currentX; y2 += currentY;
                                x += currentX; y += currentY;
                            }
                            path.curveTo(x1, y1, x2, y2, x, y);
                            currentX = x;
                            currentY = y;
                        }
                        break;
                        
                    case 'S': // Smooth cubic Bezier
                        for (int i = 0; i + 3 < args.length; i += 4) {
                            double x2 = Double.parseDouble(args[i]);
                            double y2 = Double.parseDouble(args[i + 1]);
                            double x = Double.parseDouble(args[i + 2]);
                            double y = Double.parseDouble(args[i + 3]);
                            if (relative) {
                                x2 += currentX; y2 += currentY;
                                x += currentX; y += currentY;
                            }
                            // 简化处理：使用当前点作为第一个控制点
                            path.curveTo(currentX, currentY, x2, y2, x, y);
                            currentX = x;
                            currentY = y;
                        }
                        break;
                        
                    case 'Q': // Quadratic Bezier
                        for (int i = 0; i + 3 < args.length; i += 4) {
                            double x1 = Double.parseDouble(args[i]);
                            double y1 = Double.parseDouble(args[i + 1]);
                            double x = Double.parseDouble(args[i + 2]);
                            double y = Double.parseDouble(args[i + 3]);
                            if (relative) {
                                x1 += currentX; y1 += currentY;
                                x += currentX; y += currentY;
                            }
                            path.quadTo(x1, y1, x, y);
                            currentX = x;
                            currentY = y;
                        }
                        break;
                        
                    case 'T': // Smooth quadratic Bezier
                        for (int i = 0; i + 1 < args.length; i += 2) {
                            double x = Double.parseDouble(args[i]);
                            double y = Double.parseDouble(args[i + 1]);
                            if (relative) {
                                x += currentX; y += currentY;
                            }
                            path.quadTo(currentX, currentY, x, y);
                            currentX = x;
                            currentY = y;
                        }
                        break;
                        
                    case 'A': // Arc
                        // 简化处理：忽略弧线，使用直线连接
                        for (int i = 0; i + 6 < args.length; i += 7) {
                            double x = Double.parseDouble(args[i + 5]);
                            double y = Double.parseDouble(args[i + 6]);
                            if (relative) {
                                x += currentX; y += currentY;
                            }
                            path.lineTo(x, y);
                            currentX = x;
                            currentY = y;
                        }
                        break;
                        
                    case 'Z': // Close path
                        path.closePath();
                        currentX = startX;
                        currentY = startY;
                        break;
                }
            } catch (NumberFormatException e) {
                // 忽略解析错误
            }
            
            lastCommand = command;
        }
        
        return path;
    }

    private Color parseColor(String colorStr) {
        if (colorStr == null || colorStr.isEmpty()) return null;
        
        // 处理 currentColor
        if ("currentColor".equalsIgnoreCase(colorStr)) {
            colorStr = defaultColor;
        }
        
        try {
            // 处理十六进制颜色
            if (colorStr.startsWith("#")) {
                return Color.decode(colorStr);
            }
            
            // 处理 rgb/rgba
            if (colorStr.startsWith("rgb")) {
                String[] parts = colorStr.replaceAll("[rgba()]", "").split(",");
                int r = Integer.parseInt(parts[0].trim());
                int g = Integer.parseInt(parts[1].trim());
                int b = Integer.parseInt(parts[2].trim());
                int a = parts.length > 3 ? (int)(Double.parseDouble(parts[3].trim()) * 255) : 255;
                return new Color(r, g, b, a);
            }
            
            // 处理命名颜色
            return Color.decode(colorStr);
        } catch (Exception e) {
            // 尝试通过反射获取 Color 常量
            try {
                java.lang.reflect.Field field = Color.class.getField(colorStr.toUpperCase());
                return (Color) field.get(null);
            } catch (Exception ignored) {}
            
            // 默认颜色
            try {
                return Color.decode(defaultColor);
            } catch (Exception ignored) {
                return Color.BLACK;
            }
        }
    }

    /**
     * Swing 兼容的 SVG Icon 实现
     */
    private static class SvgIcon implements Icon {
        private final SvgIconData data;
        private final String defaultColor;
        private final double targetSize;
        private final int iconSize;

        public SvgIcon(SvgIconData data, String defaultColor, double targetSize) {
            this.data = data;
            this.defaultColor = defaultColor;
            this.targetSize = targetSize;
            this.iconSize = (int) Math.round(targetSize);
        }

        @Override
        public void paintIcon(Component c, Graphics g, int x, int y) {
            Graphics2D g2d = (Graphics2D) g.create();
            g2d.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
            g2d.translate(x, y);
            
            SwingSvgIconBuilder builder = new SwingSvgIconBuilder(data);
            builder.defaultColor = defaultColor;
            builder.targetSize = targetSize;
            builder.drawSvg(g2d, iconSize, iconSize);
            
            g2d.dispose();
        }

        @Override
        public int getIconWidth() {
            return iconSize;
        }

        @Override
        public int getIconHeight() {
            return iconSize;
        }
    }
}