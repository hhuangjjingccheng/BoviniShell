package com.jgl.fxshell.ui.components;

import com.jgl.fxshell.utils.ThemeUtils;

import javax.swing.*;
import java.awt.*;
import java.awt.geom.RoundRectangle2D;

/**
 * 通用圆角卡片面板，完全对标 IDEA New UI 的圆润卡片设计。
 * 支持内边距、自动圆角裁剪(Clip)以及边框渲染。
 */
public class RoundedCardPanel extends JPanel {
    private int arc = 16; // 圆角弧度
    private Insets cardMargin = new Insets(4, 4, 4, 4); // 卡片外边距 (为了露出底层深色背景)

    public RoundedCardPanel(LayoutManager layout) {
        super(layout);
        setOpaque(false);
        // 设置内边距，确保子组件不会贴死在卡片边缘（加上外边距 4px 和内部保护边距 1px，共 5px）
        // 这样子组件在局部重绘（如终端文字刷新）时，就不会覆盖掉父组件在最外层绘制的 1px 边框
        setBorder(BorderFactory.createEmptyBorder(
            cardMargin.top + 1, 
            cardMargin.left + 1, 
            cardMargin.bottom + 1, 
            cardMargin.right + 1
        ));
    }

    public RoundedCardPanel() {
        this(new BorderLayout());
    }

    @Override
    protected void paintComponent(Graphics g) {
        Graphics2D g2 = (Graphics2D) g.create();
        g2.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);

        // 获取背景色，使用深黑底色与间隙一致
        Color bgColor = UIManager.getColor("Panel.background");
        if (bgColor == null) {
            boolean isDark = ThemeUtils.getEffectiveTheme() != null && ThemeUtils.getEffectiveTheme().toLowerCase().contains("dark");
            bgColor = isDark ? new Color(0x1E, 0x1F, 0x22) : new Color(0xFF, 0xFF, 0xFF);
        }
        g2.setColor(bgColor);

        int x = cardMargin.left;
        int y = cardMargin.top;
        int w = getWidth() - cardMargin.left - cardMargin.right;
        int h = getHeight() - cardMargin.top - cardMargin.bottom;

        // 绘制圆角背景
        g2.fillRoundRect(x, y, w, h, arc, arc);

        g2.dispose();
    }

    @Override
    protected void paintChildren(Graphics g) {
        Graphics2D g2 = (Graphics2D) g.create();
        g2.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
        
        int x = cardMargin.left;
        int y = cardMargin.top;
        int w = getWidth() - cardMargin.left - cardMargin.right;
        int h = getHeight() - cardMargin.top - cardMargin.bottom;

        // 核心：对子组件的渲染进行圆角裁剪，防止方形子组件超出圆角
        Shape clip = new RoundRectangle2D.Float(x, y, w, h, arc, arc);
        g2.clip(clip);
        
        super.paintChildren(g2);
        
        // 最后绘制边框，覆盖在子组件之上，确保边框清晰
        boolean isDark = ThemeUtils.getEffectiveTheme() != null && ThemeUtils.getEffectiveTheme().toLowerCase().contains("dark");
        Color borderColor = isDark ? new Color(0x39, 0x3B, 0x40) : new Color(0xEB, 0xEC, 0xF0);
        g2.setColor(borderColor);
        g2.drawRoundRect(x, y, w - 1, h - 1, arc, arc);
        
        g2.dispose();
    }
}
