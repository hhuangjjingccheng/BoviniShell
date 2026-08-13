package com.jgl.bovinishell.ssh;

import javax.swing.*;
import javax.swing.plaf.basic.BasicScrollBarUI;
import java.awt.*;

/**
 * 自定义的 Swing 滚动条 UI 实现，旨在模仿真 JavaFX Modena 主题的滚动条视觉风格。
 */
public class ModenaScrollBarUI extends BasicScrollBarUI {
    /**
     * 表示 CUSTOM_THUMB_COLOR 的字段。
     */
    private final Color CUSTOM_THUMB_COLOR = new Color(160, 160, 160, 180); // 半透明灰色
    /**
     * 表示 CUSTOM_TRACK_COLOR 的字段。
     */
    private final Color CUSTOM_TRACK_COLOR = new Color(0, 0, 0, 0); // 透明滑道

    @Override
    protected void configureScrollBarColors() {
        super.configureScrollBarColors();
        this.thumbHighlightColor = CUSTOM_THUMB_COLOR;
        this.thumbDarkShadowColor = CUSTOM_THUMB_COLOR;
        this.thumbLightShadowColor = CUSTOM_THUMB_COLOR;
        this.thumbColor = CUSTOM_THUMB_COLOR;
        this.trackColor = CUSTOM_TRACK_COLOR;
        this.trackHighlightColor = CUSTOM_TRACK_COLOR;
    }

    @Override
    protected JButton createDecreaseButton(int orientation) {
        return createEmptyButton();
    }

    @Override
    protected JButton createIncreaseButton(int orientation) {
        return createEmptyButton();
    }

    /**
     * 执行 createEmptyButton 相关的操作逻辑。*/
    private JButton createEmptyButton() {
        JButton button = new JButton();
        button.setPreferredSize(new Dimension(0, 0));
        button.setMinimumSize(new Dimension(0, 0));
        button.setMaximumSize(new Dimension(0, 0));
        button.setBorder(BorderFactory.createEmptyBorder());
        button.setVisible(false);
        return button;
    }

    @Override
    protected void paintTrack(Graphics g, JComponent c, Rectangle trackBounds) {
        // 透明滑道，什么也不做
    }

    @Override
    protected void paintThumb(Graphics g, JComponent c, Rectangle thumbBounds) {
        if (thumbBounds.isEmpty() || !scrollbar.isEnabled()) {
            return;
        }

        Graphics2D g2 = (Graphics2D) g.create();
        g2.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
        g2.translate(thumbBounds.x, thumbBounds.y);

        int margin = 1;
        int width = thumbBounds.width - margin * 2;
        int height = thumbBounds.height - margin * 2;
        int arc = 4;

        if (scrollbar.getOrientation() == JScrollBar.VERTICAL) {
            width = Math.max(width, 2);
            height = Math.max(height, 10); // 最小滑块高度
        } else {
            height = Math.max(height, 2);
            width = Math.max(width, 10); // 最小滑块宽度
        }

        // 使滑块居中
        int x = (thumbBounds.width - width) / 2;
        int y = (thumbBounds.height - height) / 2;

        g2.setColor(CUSTOM_THUMB_COLOR);
        g2.fillRoundRect(x, y, width, height, arc, arc);

        g2.translate(-thumbBounds.x, -thumbBounds.y);
        g2.dispose();
    }
}
