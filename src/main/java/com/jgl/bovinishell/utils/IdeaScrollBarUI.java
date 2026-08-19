package com.jgl.bovinishell.utils;

import com.jgl.bovinishell.config.AppConstants;

import javax.swing.*;
import javax.swing.plaf.basic.BasicScrollBarUI;
import java.awt.*;

/**
 * 参考 IntelliJ IDEA New UI 标准打造的高性能、现代悬浮极简滚动条 UI 委托实现。
 * <p>
 * 特性：
 * 1. 轨道 100% 透明无多余背景色差；
 * 2. 滑块采用精致微圆角胶囊设计（自适应暗色/浅色模式与悬停/拖拽动效）；
 * 3. 彻底移除上下/左右箭头按钮；
 * 4. 采用 8px 纤细宽度与 2px 悬浮内边距，呈现极佳的呼吸感。
 */
public class IdeaScrollBarUI extends BasicScrollBarUI {
    private static final int THUMB_INSET = 2;

    @Override
    protected JButton createDecreaseButton(int orientation) {
        return createZeroButton();
    }

    @Override
    protected JButton createIncreaseButton(int orientation) {
        return createZeroButton();
    }

    private JButton createZeroButton() {
        JButton button = new JButton();
        button.setPreferredSize(new Dimension(0, 0));
        button.setMinimumSize(new Dimension(0, 0));
        button.setMaximumSize(new Dimension(0, 0));
        button.setFocusable(false);
        button.setOpaque(false);
        button.setContentAreaFilled(false);
        button.setBorderPainted(false);
        return button;
    }

    @Override
    protected void paintTrack(Graphics g, JComponent c, Rectangle trackBounds) {
        // 轨道完全透明，直接融入卡片背景
    }

    @Override
    protected void paintThumb(Graphics g, JComponent c, Rectangle thumbBounds) {
        if (thumbBounds.isEmpty() || !scrollbar.isEnabled()) {
            return;
        }

        Graphics2D g2 = (Graphics2D) g.create();
        try {
            g2.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);

            boolean isDark = ThemeUtils.isDark();
            Color thumbColor;

            if (isDragging) {
                // 拖拽激活态
                thumbColor = isDark ? new Color(255, 255, 255, 115) : new Color(0, 0, 0, 115);
            } else if (isThumbRollover()) {
                // 鼠标悬停高亮态
                thumbColor = isDark ? new Color(255, 255, 255, 75) : new Color(0, 0, 0, 75);
            } else {
                // 默认常态 (静止时半透明灰度胶囊)
                thumbColor = isDark ? new Color(255, 255, 255, 38) : new Color(0, 0, 0, 38);
            }

            g2.setColor(thumbColor);

            int x = thumbBounds.x + THUMB_INSET;
            int y = thumbBounds.y + THUMB_INSET;
            int w = Math.max(2, thumbBounds.width - THUMB_INSET * 2);
            int h = Math.max(2, thumbBounds.height - THUMB_INSET * 2);
            int arc = Math.min(Math.min(w, h), ThemeUtils.getSmallArc());

            g2.fillRoundRect(x, y, w, h, arc, arc);
        } finally {
            g2.dispose();
        }
    }

    @Override
    protected Dimension getMinimumThumbSize() {
        if (scrollbar != null && scrollbar.getOrientation() == JScrollBar.HORIZONTAL) {
            return new Dimension(AppConstants.DEFAULT_SCROLLBAR_MIN_THUMB_SIZE, AppConstants.DEFAULT_SCROLLBAR_WIDTH);
        }
        return new Dimension(AppConstants.DEFAULT_SCROLLBAR_WIDTH, AppConstants.DEFAULT_SCROLLBAR_MIN_THUMB_SIZE);
    }

    @Override
    protected Dimension getMaximumThumbSize() {
        if (scrollbar != null && scrollbar.getOrientation() == JScrollBar.HORIZONTAL) {
            return new Dimension(Integer.MAX_VALUE, AppConstants.DEFAULT_SCROLLBAR_WIDTH);
        }
        return new Dimension(AppConstants.DEFAULT_SCROLLBAR_WIDTH, Integer.MAX_VALUE);
    }
}
