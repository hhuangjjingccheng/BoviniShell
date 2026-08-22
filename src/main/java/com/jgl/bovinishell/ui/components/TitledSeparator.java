package com.jgl.bovinishell.ui.components;

import com.jgl.bovinishell.utils.FontUtils;
import com.jgl.bovinishell.utils.ThemeUtils;

import javax.swing.*;
import javax.swing.border.EmptyBorder;
import java.awt.*;

/**
 * IDEA 风格的分组标题分隔线组件 (TitledSeparator)
 * <p>
 * 左侧展示加粗的分组标题文本，右侧自动延展一条柔和的细水平线，提供精致、现代的视觉层次划分。
 */
public class TitledSeparator extends JPanel {

    private static final int TITLE_GAP = 10;
    private static final int LINE_HEIGHT = 1;
    private static final int TOP_PADDING = 12;
    private static final int BOTTOM_PADDING = 8;
    private static final float TITLE_FONT_SIZE = 12.5f;

    private final JLabel titleLabel;

    public TitledSeparator(String title) {
        setLayout(new BoxLayout(this, BoxLayout.X_AXIS));
        setOpaque(false);
        setBorder(new EmptyBorder(TOP_PADDING, 0, BOTTOM_PADDING, 0));

        titleLabel = new JLabel(title);
        titleLabel.setFont(FontUtils.getUIFont(Font.BOLD, TITLE_FONT_SIZE));
        titleLabel.setForeground(UIManager.getColor("Label.foreground"));
        add(titleLabel);
        add(Box.createHorizontalStrut(TITLE_GAP));
    }

    public void setTitle(String title) {
        titleLabel.setText(title);
    }

    public String getTitle() {
        return titleLabel.getText();
    }

    @Override
    protected void paintComponent(Graphics g) {
        super.paintComponent(g);
        Graphics2D g2 = (Graphics2D) g.create();
        try {
            g2.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
            int textWidth = titleLabel.getPreferredSize().width;
            int startX = textWidth + TITLE_GAP;
            int endX = getWidth() - 4;
            int y = getHeight() / 2;

            if (endX > startX) {
                g2.setColor(ThemeUtils.getHeaderSeparatorColor());
                g2.fillRect(startX, y, endX - startX, LINE_HEIGHT);
            }
        } finally {
            g2.dispose();
        }
    }
}
