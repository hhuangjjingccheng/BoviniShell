package com.jgl.bovinishell.utils;

import com.formdev.flatlaf.FlatClientProperties;

import javax.swing.*;
import javax.swing.border.EmptyBorder;
import javax.swing.event.PopupMenuEvent;
import javax.swing.event.PopupMenuListener;
import javax.swing.plaf.basic.BasicComboPopup;
import java.awt.*;
import java.util.function.Function;

/**
 * 全局统一 ComboBox（选择框）样式与渲染器工具类。
 * <p>
 * 统一所有下拉选择框为暗色卡片菜单质感，消除系统默认的蓝色高亮，提供带对勾与圆角悬停的精致视觉体验。
 */
public final class ComboBoxUtils {

    private static final int COMBO_ARC = 6;
    private static final int POPUP_ARC = 8;
    private static final int ROW_ARC = 6;
    private static final int CHECK_OFFSET_X = 7;
    private static final float CHECK_STROKE_WIDTH = 1.6f;
    private static final int POPUP_TOP_INSET = 3;
    private static final int POPUP_LEFT_INSET = 22;
    private static final int POPUP_BOTTOM_INSET = 3;
    private static final int POPUP_RIGHT_INSET = 22;
    private static final int FIELD_LEFT_INSET = 4;
    private static final int FIELD_RIGHT_INSET = 4;

    private ComboBoxUtils() {
    }

    /**
     * 为指定的 JComboBox 应用标准化样式与深色菜单对勾渲染器。
     *
     * @param comboBox 目标选择框
     * @param <T>      数据模型类型
     */
    public static <T> void styleComboBox(JComboBox<T> comboBox) {
        styleComboBox(comboBox, null);
    }

    /**
     * 为指定的 JComboBox 应用标准化样式与自定义文本提取器的深色菜单对勾渲染器。
     *
     * @param comboBox      目标选择框
     * @param textExtractor 自定义文本提取函数
     * @param <T>           数据模型类型
     */
    public static <T> void styleComboBox(JComboBox<T> comboBox, Function<T, String> textExtractor) {
        if (comboBox == null) {
            return;
        }
        comboBox.setFocusable(false);
        comboBox.setFont(FontUtils.getUIFont(Font.PLAIN, 12.5f));
        comboBox.putClientProperty(FlatClientProperties.STYLE, "arc: 6; buttonStyle: none; padding: 2,6,2,6;");
        comboBox.setRenderer(new StandardComboBoxRenderer<>(comboBox, textExtractor));

        // 监听下拉弹窗展开事件，使弹窗内部容器完全透明，呈现与 JPopupMenu 一致的卡片圆角质感
        comboBox.addPopupMenuListener(new PopupMenuListener() {
            @Override
            public void popupMenuWillBecomeVisible(PopupMenuEvent e) {
                Object popupObj = comboBox.getUI().getAccessibleChild(comboBox, 0);
                if (popupObj instanceof BasicComboPopup popup) {
                    Color bg = ThemeUtils.getCardBackgroundColor();
                    popup.setOpaque(true);
                    popup.setBackground(bg);
                    popup.setBorder(BorderFactory.createCompoundBorder(
                            BorderFactory.createLineBorder(ThemeUtils.getHeaderSeparatorColor(), 1, true),
                            BorderFactory.createEmptyBorder(4, 4, 4, 4)
                    ));

                    JList<?> list = popup.getList();
                    if (list != null) {
                        list.setOpaque(false);
                        list.setBackground(bg);
                        list.setSelectionBackground(new Color(0, 0, 0, 0));
                    }

                    if (popup.getComponentCount() > 0 && popup.getComponent(0) instanceof JScrollPane scroll) {
                        scroll.setOpaque(false);
                        scroll.setBorder(null);
                        scroll.setBackground(bg);
                        if (scroll.getViewport() != null) {
                            scroll.getViewport().setOpaque(false);
                            scroll.getViewport().setBackground(bg);
                        }
                    }
                }
            }

            @Override
            public void popupMenuWillBecomeInvisible(PopupMenuEvent e) {
            }

            @Override
            public void popupMenuCanceled(PopupMenuEvent e) {
            }
        });
    }

    /**
     * 标准下拉列表单元格渲染器，支持矢量对勾与微圆角悬停反馈。
     */
    public static class StandardComboBoxRenderer<T> extends JPanel implements ListCellRenderer<T> {
        private final JComboBox<T> comboBox;
        private final Function<T, String> textExtractor;
        private final JLabel textLabel = new JLabel();
        private boolean isCurrentSelected = false;
        private boolean isHovered = false;
        private boolean inPopup = false;

        public StandardComboBoxRenderer(JComboBox<T> comboBox, Function<T, String> textExtractor) {
            this.comboBox = comboBox;
            this.textExtractor = textExtractor != null ? textExtractor : (item -> item != null ? item.toString() : "");
            setLayout(new BorderLayout());
            setOpaque(false);

            textLabel.setFont(FontUtils.getUIFont(Font.PLAIN, 12.5f));
            textLabel.setForeground(UIManager.getColor("Label.foreground"));
            add(textLabel, BorderLayout.CENTER);
        }

        public StandardComboBoxRenderer(JComboBox<T> comboBox) {
            this(comboBox, null);
        }

        @Override
        public Component getListCellRendererComponent(JList<? extends T> list, T value, int index,
                                                      boolean isSelected, boolean cellHasFocus) {
            this.inPopup = index >= 0;
            this.isHovered = isSelected;
            Object current = comboBox != null ? comboBox.getSelectedItem() : null;
            this.isCurrentSelected = value != null && value.equals(current);

            String text = textExtractor.apply(value);
            textLabel.setText(text);

            if (inPopup) {
                // 下拉弹窗列表项：左侧预留边距绘制对勾，右侧预留边距
                setBorder(new EmptyBorder(POPUP_TOP_INSET, POPUP_LEFT_INSET, POPUP_BOTTOM_INSET, POPUP_RIGHT_INSET));
            } else {
                // ComboBox 主框体内展示：不展示对勾，紧凑边距
                setBorder(new EmptyBorder(0, FIELD_LEFT_INSET, 0, FIELD_RIGHT_INSET));
            }

            if (isSelected) {
                textLabel.setForeground(Color.WHITE);
            } else {
                Color fg = UIManager.getColor("Label.foreground");
                textLabel.setForeground(fg != null ? fg : Color.WHITE);
            }

            return this;
        }

        @Override
        protected void paintComponent(Graphics g) {
            Graphics2D g2 = (Graphics2D) g.create();
            try {
                g2.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
                g2.setRenderingHint(RenderingHints.KEY_STROKE_CONTROL, RenderingHints.VALUE_STROKE_PURE);

                if (inPopup) {
                    // 1. 强制统一底色：以主卡片底色铺满每个列表项，彻底抹平 JList 底层色差
                    g2.setColor(ThemeUtils.getCardBackgroundColor());
                    g2.fillRect(0, 0, getWidth(), getHeight());

                    // 2. 悬停状态绘制圆角高亮背景
                    if (isHovered) {
                        g2.setColor(ThemeUtils.getToolButtonHoverBackground());
                        g2.fillRoundRect(2, 1, getWidth() - 4, getHeight() - 2, ROW_ARC, ROW_ARC);
                    }

                    // 3. 绘制纤细精致的矢量对勾图标，与菜单样式保持像素级一致
                    if (isCurrentSelected) {
                        g2.setColor(isHovered ? Color.WHITE : new Color(0xDD, 0xDD, 0xDD));
                        g2.setStroke(new BasicStroke(CHECK_STROKE_WIDTH, BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND));
                        int cy = getHeight() / 2;
                        int cx = CHECK_OFFSET_X;
                        g2.drawLine(cx, cy, cx + 3, cy + 3);
                        g2.drawLine(cx + 3, cy + 3, cx + 8, cy - 4);
                    }
                }
            } finally {
                g2.dispose();
            }
            super.paintComponent(g);
        }
    }
}
