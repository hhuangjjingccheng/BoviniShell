package com.jgl.fxshell.ui;

import javax.swing.Icon;
import java.awt.*;
import java.awt.geom.RoundRectangle2D;

public class AvatarIcon implements Icon {
    private final String text;
    private final Color bgColor;
    private final int width = 24;
    private final int height = 24;

    public AvatarIcon(String text, Color bgColor) {
        this.text = text;
        this.bgColor = bgColor;
    }

    @Override
    public void paintIcon(Component c, Graphics g, int x, int y) {
        Graphics2D g2 = (Graphics2D) g.create();
        g2.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
        g2.setRenderingHint(RenderingHints.KEY_TEXT_ANTIALIASING, RenderingHints.VALUE_TEXT_ANTIALIAS_ON);

        // Draw background
        g2.setColor(bgColor);
        g2.fill(new RoundRectangle2D.Float(x, y, width, height, 8, 8));

        // Draw text
        g2.setColor(Color.WHITE);
        g2.setFont(c.getFont().deriveFont(Font.BOLD, 11f));
        FontMetrics fm = g2.getFontMetrics();
        int textWidth = fm.stringWidth(text);
        int textHeight = fm.getAscent();
        g2.drawString(text, x + (width - textWidth) / 2, y + (height + textHeight) / 2 - 2);

        g2.dispose();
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
