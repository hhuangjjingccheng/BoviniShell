package com.jgl.bovinishell.utils;

import javax.swing.*;
import java.awt.*;

/**
 * 包装已有 Icon 并支持任意角度旋转的自定义 Icon 渲染组件。
 */
public class RotatedIcon implements Icon {
    private final Icon icon;
    private final double angleDegrees;
    private final int fixedSize;

    public RotatedIcon(Icon icon, double angleDegrees) {
        this(icon, angleDegrees, 0);
    }

    public RotatedIcon(Icon icon, double angleDegrees, int fixedSize) {
        this.icon = icon;
        this.angleDegrees = angleDegrees;
        this.fixedSize = fixedSize;
    }

    @Override
    public void paintIcon(Component c, Graphics g, int x, int y) {
        if (icon == null) return;
        Graphics2D g2 = (Graphics2D) g.create();
        try {
            g2.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
            g2.setRenderingHint(RenderingHints.KEY_RENDERING, RenderingHints.VALUE_RENDER_QUALITY);
            int w = getIconWidth();
            int h = getIconHeight();
            double rad = Math.toRadians(angleDegrees);
            g2.rotate(rad, x + w / 2.0, y + h / 2.0);
            int origW = icon.getIconWidth();
            int origH = icon.getIconHeight();
            int origX = x + (w - origW) / 2;
            int origY = y + (h - origH) / 2;
            icon.paintIcon(c, g2, origX, origY);
        } finally {
            g2.dispose();
        }
    }

    @Override
    public int getIconWidth() {
        if (fixedSize > 0) return fixedSize;
        if (icon == null) return 0;
        if (Math.abs(angleDegrees % 180) == 90) {
            return icon.getIconHeight();
        }
        return icon.getIconWidth();
    }

    @Override
    public int getIconHeight() {
        if (fixedSize > 0) return fixedSize;
        if (icon == null) return 0;
        if (Math.abs(angleDegrees % 180) == 90) {
            return icon.getIconWidth();
        }
        return icon.getIconHeight();
    }
}
