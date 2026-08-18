package com.jgl.bovinishell.ui;

import com.jgl.bovinishell.utils.ThemeUtils;

import javax.swing.*;
import java.awt.*;
import java.awt.font.GlyphVector;
import java.awt.geom.Rectangle2D;
import java.awt.geom.RoundRectangle2D;

public class AvatarIcon implements Icon {
    private final String text;
    private final Color bgColor;
    private final int width = 18;
    private final int height = 18;

    public AvatarIcon(String text, Color bgColor) {
        this.text = text;
        this.bgColor = bgColor;
    }

    @Override
    public void paintIcon(Component c, Graphics g, int x, int y) {
        Graphics2D g2 = (Graphics2D) g.create();
        try {
            g2.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
            g2.setRenderingHint(RenderingHints.KEY_TEXT_ANTIALIASING, RenderingHints.VALUE_TEXT_ANTIALIAS_ON);
            // 绘制圆角背景
            g2.setColor(bgColor);
            int arc = ThemeUtils.getSmallArc();
            g2.fill(new RoundRectangle2D.Float(x, y, width, height, arc, arc));
            // 绘制文本
            g2.setColor(Color.WHITE);
            g2.setFont(c.getFont().deriveFont(Font.BOLD, 9f));
            GlyphVector gv = g2.getFont().createGlyphVector(g2.getFontRenderContext(), text);
            Rectangle2D bounds = gv.getVisualBounds();
            int textX = (int) (x + (width - bounds.getWidth()) / 2 - bounds.getX());
            int textY = (int) (y + (height - bounds.getHeight()) / 2 - bounds.getY());
            g2.drawString(text, textX, textY);
        } finally {
            g2.dispose();
        }
    }

    @Override
    public int getIconWidth() {
        return width;
    }

    @Override
    public int getIconHeight() {
        return height;
    }
}
