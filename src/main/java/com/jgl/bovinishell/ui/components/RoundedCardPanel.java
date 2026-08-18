package com.jgl.bovinishell.ui.components;

import com.jgl.bovinishell.utils.ThemeUtils;

import javax.swing.*;
import java.awt.*;

/**
 * 通用圆角卡片面板，对标 IntelliJ IDEA New UI 的悬浮卡片设计。
 * <p>
 * 默认使用全局标准卡片圆角弧度，通过复用 ThemeUtils 的集中化绘制算法呈现自然的悬浮层次感。
 */
public class RoundedCardPanel extends JPanel {
    private int arc = ThemeUtils.getCardArc(); // 默认主区域标准圆角弧度 (12px)

    public RoundedCardPanel(LayoutManager layout) {
        super(layout);
        setOpaque(false);
        setBorder(BorderFactory.createEmptyBorder(0, 0, 0, 0));
    }

    public RoundedCardPanel() {
        this(new BorderLayout());
    }

    public int getArc() {
        return arc;
    }

    public void setArc(int arc) {
        this.arc = arc;
        repaint();
    }

    @Override
    protected void paintComponent(Graphics g) {
        Graphics2D g2 = (Graphics2D) g.create();
        try {
            ThemeUtils.paintFloatingCard(g2, getWidth(), getHeight(), arc, ThemeUtils.isDark());
        } finally {
            g2.dispose();
        }
    }

    @Override
    protected void paintChildren(Graphics g) {
        Graphics2D g2 = (Graphics2D) g.create();
        try {
            int w = getWidth();
            int h = getHeight();
            if (w > 0 && h > 0) {
                // 对子组件进行严格圆角裁剪，确保子视图内容（终端、滚动条、树）不溢出圆角
                g2.clip(ThemeUtils.createCardClip(w, h, arc));
            }
            super.paintChildren(g2);
        } finally {
            g2.dispose();
        }
    }
}
