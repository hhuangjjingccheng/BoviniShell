package com.jgl.bovinishell.ui;

import javax.swing.Icon;
import java.awt.*;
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
        g2.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
        g2.setRenderingHint(RenderingHints.KEY_TEXT_ANTIALIASING, RenderingHints.VALUE_TEXT_ANTIALIAS_ON);

        // Draw background
        g2.setColor(bgColor);
        g2.fill(new RoundRectangle2D.Float(x, y, width, height, 6, 6));

        // Draw text
        g2.setColor(Color.WHITE);
        g2.setFont(c.getFont().deriveFont(Font.BOLD, 9f));
        java.awt.font.GlyphVector gv = g2.getFont().createGlyphVector(g2.getFontRenderContext(), text);
        java.awt.geom.Rectangle2D bounds = gv.getVisualBounds();
        
        int textX = (int) (x + (width - bounds.getWidth()) / 2 - bounds.getX());
        int textY = (int) (y + (height - bounds.getHeight()) / 2 - bounds.getY());
        
        g2.drawString(text, textX, textY);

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
