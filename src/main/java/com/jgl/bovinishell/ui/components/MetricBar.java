package com.jgl.bovinishell.ui.components;

import com.jgl.bovinishell.config.AppConstants;
import com.jgl.bovinishell.utils.FontUtils;
import com.jgl.bovinishell.utils.ThemeUtils;

import javax.swing.*;
import java.awt.*;

/**
 * 现代风格的指标进度胶囊条组件。
 * <p>
 * 左侧内置百分比数值，右侧展示详细容量（如 1 GB / 1.6 GB），
 * 并根据使用率（<60% 正常绿/蓝，60%-80% 警戒橙，>80% 危险红）自适应着色。
 */
public class MetricBar extends JComponent {
    private int value;
    private String percentText;
    private String detailText;

    public MetricBar() {
        this(0, "0%", "");
    }

    public MetricBar(int value, String percentText, String detailText) {
        this.value = Math.min(100, Math.max(0, value));
        this.percentText = percentText != null ? percentText : "0%";
        this.detailText = detailText != null ? detailText : "";
        setOpaque(false);
        setPreferredSize(new Dimension(100, 18));
        setMinimumSize(new Dimension(60, 18));
        setMaximumSize(new Dimension(Integer.MAX_VALUE, 18));
    }

    public void updateMetrics(int value, String percentText, String detailText) {
        this.value = Math.min(100, Math.max(0, value));
        this.percentText = percentText != null ? percentText : "0%";
        this.detailText = detailText != null ? detailText : "";
        repaint();
    }

    @Override
    protected void paintComponent(Graphics g) {
        super.paintComponent(g);
        int w = getWidth();
        int h = getHeight();
        if (w <= 0 || h <= 0) return;

        Graphics2D g2 = (Graphics2D) g.create();
        try {
            g2.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
            g2.setRenderingHint(RenderingHints.KEY_TEXT_ANTIALIASING, RenderingHints.VALUE_TEXT_ANTIALIAS_ON);

            int arc = Math.min(h, AppConstants.DEFAULT_SMALL_ARC);
            boolean isDark = ThemeUtils.isDark();

            // 1. 绘制底层轨道背景
            Color trackColor = isDark ? new Color(255, 255, 255, 20) : new Color(0, 0, 0, 16);
            g2.setColor(trackColor);
            g2.fillRoundRect(0, 0, w, h, arc, arc);

            // 2. 绘制进度填充
            if (value > 0) {
                int fillWidth = Math.max(arc, (int) Math.round(w * (value / 100.0)));
                fillWidth = Math.min(w, fillWidth);

                Color fillColor;
                if (value >= 80) {
                    fillColor = ThemeUtils.getDangerColor(); // 红色
                } else if (value >= 60) {
                    fillColor = ThemeUtils.getWarningColor(); // 橙黄色
                } else {
                    fillColor = ThemeUtils.getSuccessColor(); // 绿色
                }

                g2.setColor(fillColor);
                g2.fillRoundRect(0, 0, fillWidth, h, arc, arc);
            }

            // 3. 绘制左侧百分比文本
            Font font = FontUtils.getTerminalFont(Font.BOLD, 10.5f);
            g2.setFont(font);
            FontMetrics fm = g2.getFontMetrics(font);

            int textY = (h - fm.getHeight()) / 2 + fm.getAscent();

            g2.setColor(Color.WHITE);
            g2.drawString(percentText, 6, textY);

            // 4. 绘制右侧详细容量文本
            if (detailText != null && !detailText.trim().isEmpty()) {
                Font detailFont = FontUtils.getTerminalFont(Font.PLAIN, 10.5f);
                g2.setFont(detailFont);
                FontMetrics dfm = g2.getFontMetrics(detailFont);
                int detailWidth = dfm.stringWidth(detailText);
                int detailX = w - detailWidth - 6;

                if (detailX > fm.stringWidth(percentText) + 12) {
                    Color detailColor = isDark ? new Color(0xDF, 0xE1, 0xE5) : new Color(0x2B, 0x2D, 0x30);
                    g2.setColor(detailColor);
                    g2.drawString(detailText, detailX, textY);
                }
            }
        } finally {
            g2.dispose();
        }
    }
}
