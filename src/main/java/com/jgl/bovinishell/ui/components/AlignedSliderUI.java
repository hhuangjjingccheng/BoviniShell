package com.jgl.bovinishell.ui.components;

import com.formdev.flatlaf.ui.FlatSliderUI;
import com.formdev.flatlaf.util.UIScale;

import javax.swing.JSlider;
import java.awt.Graphics;
import java.awt.Graphics2D;
import java.awt.RenderingHints;
import java.awt.geom.RoundRectangle2D;

/**
 * 严格左对齐滑块 UI (AlignedSliderUI)。
 * <p>
 * 解决标准 FlatSliderUI 默认在轨道两侧留出 thumbWidth / 2 (约 9~10px) 空隙，
 * 导致滑块着色进度条无法与表单输入框、下拉框绝对左对齐的问题。
 * 本 UI 将滑块轨道从组件最左边缘 (x = 0) 开始绘制并延伸至最右边缘，
 * 使得蓝色进度条在视觉上与上方输入框、下拉框实现 0px 像素级严格左对齐。
 */
public class AlignedSliderUI extends FlatSliderUI {

    public static AlignedSliderUI createUI(JSlider b) {
        return new AlignedSliderUI();
    }

    @Override
    public void paintTrack(Graphics g) {
        if (slider.getOrientation() != JSlider.HORIZONTAL) {
            super.paintTrack(g);
            return;
        }

        boolean enabled = slider.isEnabled();
        float tw = UIScale.scale((float) trackWidth);
        float arc = tw;

        float y = trackRect.y + (trackRect.height - tw) / 2f;
        float startX = 0f;
        float totalW = slider.getWidth();

        Graphics2D g2 = (Graphics2D) g.create();
        try {
            g2.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);

            // 1. 绘制底层完整底轨 (从 x = 0 到 width，两端标准精致圆角)
            g2.setColor(enabled ? getTrackColor() : disabledTrackColor);
            g2.fill(new RoundRectangle2D.Float(startX, y, totalW, tw, arc, arc));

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
                        cw = Math.max(0f, Math.min(totalW, (float) thumbCenter - startX));
                    } else {
                        cw = Math.max(0f, Math.min(totalW, (startX + totalW) - (float) thumbCenter));
                        cx = startX + totalW - cw;
                    }
                }

                if (cw > 0f) {
                    g2.setColor(getTrackValueColor());
                    g2.fill(new RoundRectangle2D.Float(cx, y, cw, tw, arc, arc));
                }
            }
        } finally {
            g2.dispose();
        }
    }
}
