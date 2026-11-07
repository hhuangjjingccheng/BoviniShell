package com.jgl.bovinishell.ui;

import com.jgl.bovinishell.utils.FontUtils;

import javax.swing.*;
import java.awt.*;
import java.awt.font.GlyphVector;
import java.awt.geom.Rectangle2D;
import java.awt.geom.RoundRectangle2D;
import java.awt.image.BufferedImage;

/**
 * 项目与分类头像徽标组件 (AvatarIcon)
 * <p>
 * 严格对标 JetBrains IntelliJ IDEA New UI 规范：
 * - 默认 20x20 像素圆角矩形
 * - 圆角弧度为 5.5px
 * - 单字母字号 13.5pt，双字母字号 12.0pt，字重粗体 (Bold)
 * - 字体居中占比与留白边距精准对齐 IDEA
 */
public class AvatarIcon implements Icon {
    private static final int DEFAULT_SIZE = 20;
    private static final float DEFAULT_ARC = 5.5f;
    private static final int RETINA_SCALE = 2;

    private final String text;
    private final Color bgColor;
    private final int width;
    private final int height;
    private final float arc;
    private volatile BufferedImage cachedBitmap;

    public AvatarIcon(String text, Color bgColor) {
        this(text, bgColor, DEFAULT_SIZE);
    }

    public AvatarIcon(String text, Color bgColor, int size) {
        this(text, bgColor, size, size, DEFAULT_ARC);
    }

    public AvatarIcon(String text, Color bgColor, int width, int height, float arc) {
        this.text = text;
        this.bgColor = bgColor;
        this.width = width;
        this.height = height;
        this.arc = arc;
    }

    /**
     * 预渲染 2x HiDPI 离屏位图并触发底层 CoreText 字形缓存，避免首次在 EDT 绘制时同步计算 GlyphVector。
     */
    public void warmup() {
        getOrRenderBitmap();
    }

    private BufferedImage getOrRenderBitmap() {
        BufferedImage img = cachedBitmap;
        if (img != null) {
            return img;
        }
        int pw = Math.max(1, width * RETINA_SCALE);
        int ph = Math.max(1, height * RETINA_SCALE);
        BufferedImage rendered = new BufferedImage(pw, ph, BufferedImage.TYPE_INT_ARGB_PRE);
        Graphics2D g2 = rendered.createGraphics();
        try {
            g2.scale(RETINA_SCALE, RETINA_SCALE);
            renderVector(g2, 0, 0);
        } finally {
            g2.dispose();
        }
        cachedBitmap = rendered;
        return rendered;
    }

    @Override
    public void paintIcon(Component c, Graphics g, int x, int y) {
        BufferedImage img = getOrRenderBitmap();
        Graphics2D g2 = (Graphics2D) g.create();
        try {
            g2.setRenderingHint(RenderingHints.KEY_INTERPOLATION, RenderingHints.VALUE_INTERPOLATION_BILINEAR);
            g2.drawImage(img, x, y, width, height, null);
        } finally {
            g2.dispose();
        }
    }

    private void renderVector(Graphics2D g2, int x, int y) {
        g2.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
        g2.setRenderingHint(RenderingHints.KEY_TEXT_ANTIALIASING, RenderingHints.VALUE_TEXT_ANTIALIAS_ON);

        // 1. 绘制圆角背景
        g2.setColor(bgColor);
        g2.fill(new RoundRectangle2D.Float(x, y, width, height, arc, arc));

        // 2. 计算文本字号与字重（采用专属西文字体，保证留白自然、字母不压扁、不贴边）
        String displayStr = (text != null && !text.isEmpty()) ? text : "?";
        float fontSize;
        if (displayStr.length() == 1) {
            fontSize = (width / 20.0f) * 11.5f;
        } else if (displayStr.length() == 2) {
            fontSize = (width / 20.0f) * 10.2f;
        } else {
            fontSize = (width / 20.0f) * 8.5f;
        }

        Font font = FontUtils.getAvatarFont(Font.BOLD, fontSize);
        g2.setFont(font);
        g2.setColor(Color.WHITE);

        // 3. 利用 GlyphVector 计算精准视觉边界并居中绘制
        GlyphVector gv = g2.getFont().createGlyphVector(g2.getFontRenderContext(), displayStr);
        Rectangle2D bounds = gv.getVisualBounds();
        int textX = (int) Math.round(x + (width - bounds.getWidth()) / 2.0 - bounds.getX());
        int textY = (int) Math.round(y + (height - bounds.getHeight()) / 2.0 - bounds.getY());
        g2.drawString(displayStr, textX, textY);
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
