package com.jgl.bovinishell.ui.components;

import com.formdev.flatlaf.ui.FlatSliderUI;
import com.formdev.flatlaf.util.UIScale;
import com.jgl.bovinishell.utils.FontUtils;
import com.jgl.bovinishell.utils.ThemeUtils;

import javax.swing.JSlider;
import javax.swing.SwingUtilities;
import java.awt.Color;
import java.awt.Font;
import java.awt.FontMetrics;
import java.awt.Graphics;
import java.awt.Graphics2D;
import java.awt.RenderingHints;
import java.awt.geom.RoundRectangle2D;
import java.awt.event.MouseEvent;

/**
 * 严格对齐滑块 UI (AlignedSliderUI)。
 * <p>
 * 1. 解决标准 FlatSliderUI 默认在轨道两侧留出 thumbWidth / 2 (约 9~10px) 空隙的问题，
 *    使滑块轨道在视觉上与表单输入框、下拉框实现 0px 像素级严格左对齐与右对齐。
 * 2. 支持在进度条正中间居中绘制实时百分比数字 (paintValueText)，
 *    无需额外附加尾部数字 JLabel，使滑块完整撑满标准表单宽度 (320px) 并实现完美右对齐。
 */
public class AlignedSliderUI extends FlatSliderUI {

    private boolean paintValueText = false;

    public AlignedSliderUI() {
        this(false);
    }

    public AlignedSliderUI(boolean paintValueText) {
        this.paintValueText = paintValueText;
    }

    public boolean isPaintValueText() {
        return paintValueText;
    }

    public void setPaintValueText(boolean paintValueText) {
        this.paintValueText = paintValueText;
        if (slider != null) {
            slider.repaint();
        }
    }

    @Override
    protected TrackListener createTrackListener(JSlider slider) {
        return new TrackListener() {
            @Override
            public void mousePressed(MouseEvent e) {
                if (!slider.isEnabled()) {
                    return;
                }
                if (SwingUtilities.isLeftMouseButton(e)) {
                    if (thumbRect == null || !thumbRect.contains(e.getPoint())) {
                        int pos = e.getX();
                        int totalW = slider.getWidth();
                        if (totalW > 0) {
                            int min = slider.getMinimum();
                            int max = slider.getMaximum();
                            boolean ltr = slider.getComponentOrientation().isLeftToRight();
                            boolean inverted = slider.getInverted();
                            boolean fromLeft = (ltr && !inverted) || (!ltr && inverted);
                            float ratio = Math.clamp((float) pos / totalW, 0f, 1f);
                            if (!fromLeft) {
                                ratio = 1f - ratio;
                            }
                            int val = Math.round(min + ratio * (max - min));
                            slider.setValue(val);
                            calculateThumbLocation();
                        }
                    }
                }
                super.mousePressed(e);
            }
        };
    }

    @Override
    public void paintTrack(Graphics g) {
        if (slider.getOrientation() != JSlider.HORIZONTAL) {
            super.paintTrack(g);
            return;
        }

        boolean enabled = slider.isEnabled();
        float tw = UIScale.scale((float) trackWidth);

        float y = trackRect.y + (trackRect.height - tw) / 2f;
        float startX = 0f;
        float totalW = slider.getWidth();

        Graphics2D g2 = (Graphics2D) g.create();
        try {
            g2.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
            g2.setRenderingHint(RenderingHints.KEY_TEXT_ANTIALIASING, RenderingHints.VALUE_TEXT_ANTIALIAS_ON);

            // 1. 绘制底层完整底轨 (从 x = 0 到 width，两端标准精致圆角)
            g2.setColor(enabled ? getTrackColor() : disabledTrackColor);
            g2.fill(new RoundRectangle2D.Float(startX, y, totalW, tw, tw, tw));

            // 2. 绘制着色激活进度条 (高亮蓝色，从最左边缘 0px 起始延伸至滑块拇指中心，实现严格表单左对齐)
            if (enabled && isRoundThumb()) {
                boolean ltr = slider.getComponentOrientation().isLeftToRight();
                boolean inverted = slider.getInverted();
                boolean fromLeft = (ltr && !inverted) || (!ltr && inverted);

                int min = slider.getMinimum();
                int max = slider.getMaximum();
                int val = slider.getValue();

                float cw;
                float cx;

                if (val <= min) {
                    cw = 0f;
                    cx = fromLeft ? startX : startX + totalW;
                } else if (val >= max) {
                    cw = totalW;
                    cx = startX;
                } else {
                    int thumbCenter = thumbRect.x + (thumbRect.width / 2);
                    if (fromLeft) {
                        cx = startX;
                        cw = Math.clamp((float) thumbCenter - startX, 0f, totalW);
                    } else {
                        cw = Math.clamp((startX + totalW) - (float) thumbCenter, 0f, totalW);
                        cx = startX + totalW - cw;
                    }
                }

                if (cw > 0f) {
                    g2.setColor(getTrackValueColor());
                    g2.fill(new RoundRectangle2D.Float(cx, y, cw, tw, tw, tw));
                }
            }

            // 3. 居中绘制进度条百分比标签 (置于进度条正中央，带微圆角胶囊底色避免轨道线切割文字)
            if (paintValueText) {
                String text = slider.getValue() + "%";
                Font font = FontUtils.getUIFont(Font.BOLD, 11.5f);
                g2.setFont(font);
                FontMetrics fm = g2.getFontMetrics(font);
                int textW = fm.stringWidth(text);
                int textH = fm.getAscent();

                float midX = totalW / 2f;
                float midY = slider.getHeight() / 2f;

                float padH = UIScale.scale(8f);
                float padV = UIScale.scale(3f);
                float pillW = textW + padH * 2;
                float pillH = textH + padV * 2;
                float pillX = midX - pillW / 2f;
                float pillY = midY - pillH / 2f;
                float arc = UIScale.scale(6f);

                boolean isDark = ThemeUtils.isDark();
                Color pillBg = isDark ? new Color(0x18, 0x1A, 0x20, 220) : new Color(0xF0, 0xF2, 0xF5, 230);
                Color pillBorder = isDark ? new Color(255, 255, 255, 30) : new Color(0, 0, 0, 25);

                g2.setColor(pillBg);
                g2.fill(new RoundRectangle2D.Float(pillX, pillY, pillW, pillH, arc, arc));
                g2.setColor(pillBorder);
                g2.draw(new RoundRectangle2D.Float(pillX, pillY, pillW, pillH, arc, arc));

                Color textColor = enabled ? (isDark ? new Color(0xEB, 0xEC, 0xF0) : new Color(0x20, 0x22, 0x25)) : disabledTrackColor;
                g2.setColor(textColor);
                float textX = midX - textW / 2f;
                float textY = midY + textH / 2f - UIScale.scale(1.5f);
                g2.drawString(text, textX, textY);
            }
        } finally {
            g2.dispose();
        }
    }
}
