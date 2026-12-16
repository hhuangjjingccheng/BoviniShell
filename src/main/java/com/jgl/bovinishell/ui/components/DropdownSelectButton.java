package com.jgl.bovinishell.ui.components;

import com.formdev.flatlaf.FlatClientProperties;
import com.jgl.bovinishell.config.AppIcons;
import com.jgl.bovinishell.utils.FontUtils;
import com.jgl.bovinishell.utils.PopupMenuUtils;
import com.jgl.bovinishell.utils.ThemeUtils;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import javax.swing.*;
import java.awt.*;
import java.awt.event.ActionEvent;
import java.awt.event.ActionListener;
import java.util.ArrayList;
import java.util.List;
import java.util.Objects;
import java.util.function.Consumer;
import java.util.function.Function;

/**
 * 通用下拉选择按钮组件 (DropdownSelectButton)
 * <p>
 * 基于原生 JPopupMenu 与 JCheckBoxMenuItem 实现，具有与系统选项菜单完全一致的暗色卡片背景、
 * 纤细矢量对勾、微圆角悬停高亮与像素级对称留白，彻底解决传统 JComboBox 弹窗底色割裂问题。
 *
 * @param <T> 数据条目类型
 */
public class DropdownSelectButton<T> extends JButton {
    private static final Logger log = LoggerFactory.getLogger(DropdownSelectButton.class);

    private static final int ARROW_SIZE = 11;
    private static final int ICON_TEXT_GAP = 6;
    private static final int POPUP_OFFSET_Y = 2;
    private static final float BUTTON_FONT_SIZE = 12f;
    private static final float MENU_FONT_SIZE = 12.5f;

    /**
     * 弹窗展开方向
     */
    public enum PopupDirection {
        /**
         * 向上展开（适合底栏）
         */
        UP,
        /**
         * 向下展开（适合表单与顶栏）
         */
        DOWN,
        /**
         * 根据屏幕剩余空间自动判断
         */
        AUTO
    }

    private final List<T> items = new ArrayList<>();
    private final Function<T, String> textExtractor;
    private Function<T, String> trailingUnitExtractor;
    private final List<Consumer<T>> selectionListeners = new ArrayList<>();
    private final List<ActionListener> selectionActionListeners = new ArrayList<>();
    private T selectedItem;
    private PopupDirection popupDirection = PopupDirection.AUTO;
    private int customPopupWidth = -1;
    private int customArc = -1;

    public DropdownSelectButton(Function<T, String> textExtractor) {
        this.textExtractor = textExtractor != null ? textExtractor : (item -> item != null ? item.toString() : "");
        setHorizontalTextPosition(SwingConstants.LEFT);
        setIconTextGap(ICON_TEXT_GAP);
        refreshThemeIcon();
        setFont(FontUtils.getUIFont(Font.PLAIN, BUTTON_FONT_SIZE));
        setFocusable(false);
        setCursor(Cursor.getPredefinedCursor(Cursor.HAND_CURSOR));
        setOpaque(false);
        applyInputFieldStyle();

        super.addActionListener(e -> showDropdownMenu());
    }

    @Override
    public void updateUI() {
        super.updateUI();
        refreshThemeIcon();
    }

    private void refreshThemeIcon() {
        setIcon(AppIcons.ARROW.getRotated(90, ARROW_SIZE));
    }

    /**
     * 应用与标准文本输入框 (JTextField) 完全一致的底色、边框与圆角质感，消除生硬实心灰底。
     */
    public void applyInputFieldStyle() {
        applyGlassStyle(false);
    }

    /**
     * 动态切换「方案 A：微透水晶玻璃风」或标准实心输入框质感。
     *
     * @param glass true 时启用微透水晶玻璃底色与冰晶微亮描边（用于壁纸开启场景），false 时恢复默认实心底色
     */
    public void applyGlassStyle(boolean glass) {
        setOpaque(false);
        int effectiveArc = customArc >= 0 ? customArc : 6;
        if (glass) {
            String glassStyle = ThemeUtils.getGlassDropdownStyle();
            if (customArc >= 0) {
                glassStyle = glassStyle.replaceAll("arc:\\s*\\d+;", "arc: " + effectiveArc + ";");
            }
            putClientProperty(FlatClientProperties.STYLE, glassStyle);
        } else {
            putClientProperty(FlatClientProperties.STYLE,
                    "background: $TextField.background;" +
                    "borderColor: $Component.borderColor;" +
                    "hoverBackground: $TextField.background;" +
                    "hoverBorderColor: $Component.focusedBorderColor;" +
                    "borderWidth: 1;" +
                    "focusWidth: 0; innerFocusWidth: 0;" +
                    "arc: " + effectiveArc + "; margin: 2,8,2,8;");
        }
    }

    /**
     * 设置自定义圆角弧度（传负值恢复默认 6px），并在壁纸微透水晶玻璃切换时自动保持一致。
     */
    public void setCornerArc(int arc) {
        this.customArc = arc;
        applyGlassStyle(false);
    }

    public int getCornerArc() {
        return customArc >= 0 ? customArc : 6;
    }

    public DropdownSelectButton() {
        this((Function<T, String>) null);
    }

    public DropdownSelectButton(T[] initialItems) {
        this((Function<T, String>) null);
        if (initialItems != null) {
            for (T item : initialItems) {
                addItem(item);
            }
        }
    }

    public void setPopupDirection(PopupDirection popupDirection) {
        this.popupDirection = popupDirection != null ? popupDirection : PopupDirection.AUTO;
    }

    public PopupDirection getPopupDirection() {
        return popupDirection;
    }

    public void setPopupWidth(int popupWidth) {
        this.customPopupWidth = popupWidth;
    }

    public int getPopupWidth() {
        return customPopupWidth;
    }

    /**
     * 设置固定展示在按钮右侧尾部的单位文案（如 "秒"、"分钟"、"ms"）。
     */
    public void setTrailingUnit(String unitText) {
        if (unitText == null || unitText.isBlank()) {
            this.trailingUnitExtractor = null;
        } else {
            this.trailingUnitExtractor = item -> unitText;
        }
        repaint();
    }

    /**
     * 设置按当前选中值动态计算右侧尾部单位文案的提取器。
     */
    public void setTrailingUnitExtractor(Function<T, String> trailingUnitExtractor) {
        this.trailingUnitExtractor = trailingUnitExtractor;
        repaint();
    }

    /**
     * 获取当前选中项对应的右侧尾部单位文案；未配置时返回空字符串。
     */
    public String getTrailingUnitText() {
        if (trailingUnitExtractor == null) {
            return "";
        }
        String unit = trailingUnitExtractor.apply(selectedItem);
        return unit != null ? unit.trim() : "";
    }

    @Override
    protected void paintComponent(Graphics g) {
        super.paintComponent(g);
        String unit = getTrailingUnitText();
        if (unit.isEmpty()) {
            return;
        }
        Graphics2D g2 = (Graphics2D) g.create();
        try {
            g2.setRenderingHint(RenderingHints.KEY_TEXT_ANTIALIASING, RenderingHints.VALUE_TEXT_ANTIALIAS_ON);
            Font unitFont = FontUtils.getUIFont(Font.PLAIN, 11.5f);
            g2.setFont(unitFont);
            Color muted = UIManager.getColor("Label.disabledForeground");
            if (muted == null) {
                Color fg = getForeground();
                muted = fg != null ? new Color(fg.getRed(), fg.getGreen(), fg.getBlue(), 150) : Color.GRAY;
            }
            g2.setColor(muted);
            FontMetrics fm = g2.getFontMetrics();
            int rightPadding = 12;
            int x = getWidth() - rightPadding - fm.stringWidth(unit);
            int y = (getHeight() - fm.getHeight()) / 2 + fm.getAscent();
            if (x > 8) {
                g2.drawString(unit, x, y);
            }
        } finally {
            g2.dispose();
        }
    }

    public void addItem(T item) {
        items.add(item);
        if (selectedItem == null) {
            setSelectedItem(item);
        }
    }

    public void removeItem(T item) {
        items.remove(item);
        if (selectedItem != null && selectedItem.equals(item)) {
            setSelectedItem(items.isEmpty() ? null : items.get(0));
        }
    }

    public void removeAllItems() {
        items.clear();
        setSelectedItem(null);
    }

    public int getItemCount() {
        return items.size();
    }

    public T getItemAt(int index) {
        if (index >= 0 && index < items.size()) {
            return items.get(index);
        }
        return null;
    }

    public void setSelectedIndex(int index) {
        if (index >= 0 && index < items.size()) {
            setSelectedItem(items.get(index));
        } else {
            setSelectedItem(null);
        }
    }

    public int getSelectedIndex() {
        if (selectedItem == null) {
            return -1;
        }
        return items.indexOf(selectedItem);
    }

    public void setSelectedItem(T item) {
        boolean changed = !Objects.equals(this.selectedItem, item);
        this.selectedItem = item;
        setText(item != null ? textExtractor.apply(item) : "");
        if (!changed) {
            return;
        }
        for (Consumer<T> listener : new ArrayList<>(selectionListeners)) {
            listener.accept(item);
        }
        if (!selectionActionListeners.isEmpty()) {
            ActionEvent event = new ActionEvent(this, ActionEvent.ACTION_PERFORMED, "comboBoxChanged");
            for (ActionListener listener : new ArrayList<>(selectionActionListeners)) {
                listener.actionPerformed(event);
            }
        }
    }

    public T getSelectedItem() {
        return selectedItem;
    }

    public void addSelectionListener(Consumer<T> listener) {
        if (listener != null) {
            selectionListeners.add(listener);
        }
    }

    @Override
    public void addActionListener(ActionListener l) {
        if (l != null) {
            selectionActionListeners.add(l);
        }
    }

    @Override
    public void removeActionListener(ActionListener l) {
        if (l != null) {
            selectionActionListeners.remove(l);
        }
    }

    protected void showDropdownMenu() {
        if (PopupMenuUtils.shouldBlockPopupReopen(this)) {
            return;
        }
        JPopupMenu menu = new JPopupMenu();
        for (T item : items) {
            boolean isSelected = item != null && item.equals(selectedItem);
            String label = textExtractor.apply(item);
            if (trailingUnitExtractor != null) {
                String unit = trailingUnitExtractor.apply(item);
                if (unit != null && !unit.isBlank() && label != null && !label.endsWith(unit.trim())) {
                    label = label + " " + unit.trim();
                }
            }
            JCheckBoxMenuItem menuItem = new JCheckBoxMenuItem(label, isSelected);
            menuItem.setFont(FontUtils.getUIFont(Font.PLAIN, MENU_FONT_SIZE));
            menuItem.addActionListener(e -> setSelectedItem(item));
            menu.add(menuItem);
        }

        PopupMenuUtils.installToggleListener(menu, this);
        int btnWidth = getWidth();
        if (btnWidth <= 0 && getPreferredSize() != null) {
            btnWidth = getPreferredSize().width;
        }
        Dimension menuPref = menu.getPreferredSize();
        int targetWidth = customPopupWidth > 0 ? customPopupWidth : btnWidth;
        int popupWidth = Math.max(targetWidth, menuPref.width);
        int menuHeight = menuPref.height;
        if (popupWidth > 0 && menuHeight > 0) {
            menu.setPreferredSize(new Dimension(popupWidth, menuHeight));
        }

        int y;
        if (popupDirection == PopupDirection.UP) {
            y = -menuHeight - POPUP_OFFSET_Y;
        } else if (popupDirection == PopupDirection.DOWN) {
            y = getHeight() + POPUP_OFFSET_Y;
        } else {
            Point screenLoc = getLocationOnScreenSafe();
            Dimension screenSize = Toolkit.getDefaultToolkit().getScreenSize();
            if (screenLoc.y + getHeight() + menuHeight > screenSize.height - 40) {
                y = -menuHeight - POPUP_OFFSET_Y;
            } else {
                y = getHeight() + POPUP_OFFSET_Y;
            }
        }
        menu.show(this, 0, y);
    }

    protected Point getLocationOnScreenSafe() {
        try {
            if (isShowing()) {
                return getLocationOnScreen();
            }
        } catch (Exception e) {
            log.trace("获取屏幕坐标异常: {}", e.getMessage());
        }
        return new Point(0, 0);
    }
}
