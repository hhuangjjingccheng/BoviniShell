package com.jgl.bovinishell.ui.components;

import com.jgl.bovinishell.config.AppIcons;
import com.jgl.bovinishell.config.I18nKeys;
import com.jgl.bovinishell.core.EventBusManager;
import com.jgl.bovinishell.core.event.ToggleTerminalMaximizeEvent;
import com.jgl.bovinishell.model.AreaType;
import com.jgl.bovinishell.model.TerminalTab;
import com.jgl.bovinishell.ui.AreaWallpaperRenderer;
import com.jgl.bovinishell.ui.SwingTerminalPanel;
import com.jgl.bovinishell.ui.ThemeRefreshable;
import com.jgl.bovinishell.utils.FontUtils;
import com.jgl.bovinishell.utils.I18nUtils;
import com.jgl.bovinishell.utils.ThemeUtils;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import javax.swing.*;
import javax.swing.border.EmptyBorder;
import java.awt.*;
import java.awt.event.AWTEventListener;
import java.awt.event.ContainerAdapter;
import java.awt.event.ContainerEvent;
import java.awt.event.FocusAdapter;
import java.awt.event.FocusEvent;
import java.awt.event.MouseAdapter;
import java.awt.event.MouseEvent;
import java.util.function.Consumer;

/**
 * 平铺排版模式下的独立终端卡片组件 (TerminalTileCard)。
 * <p>
 * 每个卡片均为独立的悬浮圆角卡片容器 (RoundedCardPanel)：
 * 1. 拥有标准的卡片圆角 (10px)、立体微投影与环境高光；
 * 2. 顶栏 (Header)：会话序号、系统图标、会话标题、独立关闭按钮；
 * 3. 中心 (Center)：独立的 JediTerm 终端控制台，子组件由卡片容器严格进行圆角裁剪。
 */
public class TerminalTileCard extends RoundedCardPanel implements ThemeRefreshable {
    private static final Logger log = LoggerFactory.getLogger(TerminalTileCard.class);
    private static final Color ACTIVE_ICON_COLOR = Color.decode("#3574F0");
    private static final Color INACTIVE_ICON_DARK = new Color(0x7A, 0x7E, 0x85);
    private static final Color INACTIVE_ICON_LIGHT = new Color(0x8A, 0x8D, 0x94);

    private final TerminalTab tab;
    private final SwingTerminalPanel terminalPanel;
    private Consumer<TerminalTab> onSelectListener;
    private Runnable onCloseListener;
    private Runnable onReconnectListener;
    private HeaderDragListener headerDragListener;
    private MouseAdapter cardFocusAdapter;
    private MouseAdapter headerInteractionAdapter;
    private FocusAdapter terminalFocusListener;
    private AWTEventListener awtEventListener;

    /**
     * 顶栏 SSH 标签区域的拖拽移动监听契约（供 TiledTerminalPanel 接管平铺卡片位置交换与重排）
     */
    public interface HeaderDragListener {
        void onDragStart(TerminalTileCard card, MouseEvent e);

        void onDragMove(TerminalTileCard card, MouseEvent e);

        void onDragEnd(TerminalTileCard card, MouseEvent e);
    }

    private boolean active = false;

    // 顶栏组件
    private final JPanel headerPanel;
    private final JLabel indexLabel;
    private final JLabel iconLabel;
    private final JLabel titleLabel;
    private final JLabel closeBtn;

    public TerminalTileCard(TerminalTab tab, Consumer<TerminalTab> onSelectListener, Runnable onCloseListener) {
        this(tab, onSelectListener, onCloseListener, null);
    }

    public TerminalTileCard(TerminalTab tab, Consumer<TerminalTab> onSelectListener, Runnable onCloseListener, Runnable onReconnectListener) {
        super(new BorderLayout());
        setArc(10);
        this.tab = tab;
        this.terminalPanel = tab != null ? tab.getTerminalPanel() : null;
        this.onSelectListener = onSelectListener;
        this.onCloseListener = onCloseListener;
        this.onReconnectListener = onReconnectListener;

        setOpaque(false);
        // 显式允许卡片在多平铺分屏中弹性压缩，避免嵌套累加阻碍父级分屏拖拽
        setMinimumSize(new Dimension(0, 0));
        // 底部预留 5px 内边距，使中心终端组件不遮挡卡片底部的 10px 圆角弧线与微高光，彻底实现左下角与右下角圆润
        setBorder(BorderFactory.createEmptyBorder(0, 0, 5, 0));

        // --- 1. 顶栏标题条 (高度 26px) ---
        headerPanel = new JPanel(new BorderLayout(6, 0)) {
            @Override
            protected void paintComponent(Graphics g) {
                Graphics2D g2 = (Graphics2D) g.create();
                try {
                    g2.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
                    Color bg = ThemeUtils.getCardBackgroundColor();
                    if (!AreaWallpaperRenderer.forArea(AreaType.TERMINAL).hasWallpaper()) {
                        // 与平铺前的 SSH 标签栏及下方主区域严格保持一致的底色，消除任何色差
                        g2.setColor(bg);
                        g2.fillRect(0, 0, getWidth(), getHeight());
                        g2.setColor(ThemeUtils.getHeaderSeparatorColor());
                        g2.drawLine(0, getHeight() - 1, getWidth(), getHeight() - 1);
                    } else {
                        // 壁纸模式下透出背景大壁纸，叠加轻微磨砂保证文字清晰
                        g2.setColor(new Color(bg.getRed(), bg.getGreen(), bg.getBlue(), 35));
                        g2.fillRect(0, 0, getWidth(), getHeight());
                        Color sep = ThemeUtils.getHeaderSeparatorColor();
                        g2.setColor(new Color(sep.getRed(), sep.getGreen(), sep.getBlue(), 120));
                        g2.drawLine(0, getHeight() - 1, getWidth(), getHeight() - 1);
                    }
                } finally {
                    g2.dispose();
                }
                super.paintComponent(g);
            }
        };
        headerPanel.setOpaque(false);
        headerPanel.setBorder(new EmptyBorder(3, 8, 3, 6));
        headerPanel.setPreferredSize(new Dimension(100, 26));

        // 左侧：序号 + 系统图标
        JPanel leftBox = new JPanel();
        leftBox.setLayout(new BoxLayout(leftBox, BoxLayout.X_AXIS));
        leftBox.setOpaque(false);

        int idx = tab != null ? tab.getSessionIndex() : 0;
        indexLabel = new JLabel(idx > 0 ? String.valueOf(idx) : "");
        indexLabel.setFont(FontUtils.getUIFont(Font.PLAIN, 11.5f));
        indexLabel.setForeground(ThemeUtils.isDark() ? new Color(0xAF, 0xB1, 0xB3) : new Color(0x60, 0x63, 0x66));

        Color initialIconColor = active
                ? ACTIVE_ICON_COLOR
                : (ThemeUtils.isDark() ? INACTIVE_ICON_DARK : INACTIVE_ICON_LIGHT);
        iconLabel = new JLabel(AppIcons.UBUNTU.get(AppIcons.SIZE_TAB, initialIconColor));

        leftBox.add(indexLabel);
        leftBox.add(Box.createHorizontalStrut(5));
        leftBox.add(iconLabel);

        // 中间：标题
        String title = tab != null ? tab.getTitle() : "Terminal";
        titleLabel = new JLabel(title);
        titleLabel.setFont(FontUtils.getUIFont(Font.PLAIN, 12f));
        titleLabel.setForeground(ThemeUtils.isDark() ? new Color(0x9D, 0xA0, 0xA8) : new Color(0x6C, 0x70, 0x7E));

        // 右侧：独立关闭按钮
        closeBtn = new JLabel(AppIcons.CLOSE_ROUNDED.get(AppIcons.SIZE_BADGE)) {
            private boolean hovered = false;

            {
                addMouseListener(new MouseAdapter() {
                    @Override
                    public void mouseEntered(MouseEvent e) {
                        hovered = true;
                        repaint();
                    }

                    @Override
                    public void mouseExited(MouseEvent e) {
                        hovered = false;
                        repaint();
                    }

                    @Override
                    public void mouseClicked(MouseEvent e) {
                        if (SwingUtilities.isLeftMouseButton(e) && onCloseListener != null) {
                            onCloseListener.run();
                        }
                    }
                });
            }

            @Override
            protected void paintComponent(Graphics g) {
                if (hovered) {
                    Graphics2D g2 = (Graphics2D) g.create();
                    try {
                        g2.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
                        Color hoverBg = ThemeUtils.isDark() ? new Color(255, 255, 255, 36) : new Color(0, 0, 0, 24);
                        g2.setColor(hoverBg);
                        int s = Math.min(getWidth(), getHeight());
                        g2.fillRoundRect((getWidth() - s) / 2, (getHeight() - s) / 2, s, s, 4, 4);
                    } finally {
                        g2.dispose();
                    }
                }
                super.paintComponent(g);
            }
        };
        closeBtn.setOpaque(false);
        closeBtn.setPreferredSize(new Dimension(16, 16));
        closeBtn.setCursor(Cursor.getPredefinedCursor(Cursor.HAND_CURSOR));
        closeBtn.setToolTipText(I18nUtils.getString(I18nKeys.TILE_CARD_UI_CLOSE_TERMINAL));

        headerPanel.add(leftBox, BorderLayout.WEST);
        headerPanel.add(titleLabel, BorderLayout.CENTER);
        headerPanel.add(closeBtn, BorderLayout.EAST);
        headerPanel.setCursor(Cursor.getPredefinedCursor(Cursor.HAND_CURSOR));

        // 顶栏 SSH 标签区域交互：支持左键按住拖拽移动平铺位置、右键弹出与单标签模式一致的标签页菜单、中键快速关闭
        headerInteractionAdapter = new MouseAdapter() {
            private boolean rightMenuTriggeredOnPress = false;

            @Override
            public void mousePressed(MouseEvent e) {
                rightMenuTriggeredOnPress = false;
                requestCardFocus();
                if (SwingUtilities.isRightMouseButton(e) || e.isPopupTrigger()) {
                    rightMenuTriggeredOnPress = true;
                    Point pt = SwingUtilities.convertPoint(e.getComponent(), e.getPoint(), headerPanel);
                    showHeaderContextMenu(pt.x, pt.y);
                } else if (SwingUtilities.isMiddleMouseButton(e)) {
                    closeCard();
                } else if (SwingUtilities.isLeftMouseButton(e) && e.getClickCount() == 2) {
                    e.consume();
                    EventBusManager.post(new ToggleTerminalMaximizeEvent());
                } else if (SwingUtilities.isLeftMouseButton(e) && headerDragListener != null) {
                    headerDragListener.onDragStart(TerminalTileCard.this, e);
                }
            }

            @Override
            public void mouseDragged(MouseEvent e) {
                if (SwingUtilities.isLeftMouseButton(e) && headerDragListener != null) {
                    headerDragListener.onDragMove(TerminalTileCard.this, e);
                }
            }

            @Override
            public void mouseReleased(MouseEvent e) {
                if (!rightMenuTriggeredOnPress && e.isPopupTrigger()) {
                    Point pt = SwingUtilities.convertPoint(e.getComponent(), e.getPoint(), headerPanel);
                    showHeaderContextMenu(pt.x, pt.y);
                }
                rightMenuTriggeredOnPress = false;
                if (SwingUtilities.isLeftMouseButton(e) && headerDragListener != null) {
                    headerDragListener.onDragEnd(TerminalTileCard.this, e);
                }
            }
        };

        for (Component headerChild : new Component[]{headerPanel, leftBox, indexLabel, iconLabel, titleLabel}) {
            headerChild.addMouseListener(headerInteractionAdapter);
            headerChild.addMouseMotionListener(headerInteractionAdapter);
        }

        add(headerPanel, BorderLayout.NORTH);

        // --- 2. 中心终端控制台 ---
        if (terminalPanel != null) {
            boolean hasWp = AreaWallpaperRenderer.forArea(AreaType.TERMINAL).hasWallpaper();
            terminalPanel.setOpaque(!hasWp);
            terminalPanel.setBackground(hasWp ? new Color(0, 0, 0, 0) : ThemeUtils.getCardBackgroundColor());
            terminalPanel.setVisible(true);
            add(terminalPanel, BorderLayout.CENTER);
            terminalPanel.revalidate();
            terminalPanel.repaint();
        } else {
            // 测试环境或尚未绑定真实终端时，以与真实终端完全相同的底色占位填充
            JPanel placeholderTerminal = new JPanel();
            placeholderTerminal.setBackground(ThemeUtils.getCardBackgroundColor());
            add(placeholderTerminal, BorderLayout.CENTER);
        }

        // --- 3. 聚焦点击适配 ---
        cardFocusAdapter = new MouseAdapter() {
            @Override
            public void mousePressed(MouseEvent e) {
                Component comp = e.getComponent();
                if (comp != closeBtn && (comp == null || !SwingUtilities.isDescendingFrom(comp, closeBtn))) {
                    requestCardFocus();
                }
            }
        };
        terminalFocusListener = new FocusAdapter() {
            @Override
            public void focusGained(FocusEvent e) {
                if (e != null && e.isTemporary()) {
                    return;
                }
                TiledTerminalPanel parentTiled = (TiledTerminalPanel) SwingUtilities.getAncestorOfClass(
                        TiledTerminalPanel.class, TerminalTileCard.this);
                if (parentTiled != null && parentTiled.isSuppressFocusSync()) {
                    return;
                }
                requestCardFocus(false);
            }
        };

        // 递归为卡片及所有子组件（顶栏、标题、图标、控制台、滚动条等）绑定点击与聚焦监听
        bindFocusListenersRecursively(this);

        // AWT 全局事件监听作为多层保障，彻底防止 JediTerm 内部子组件（TerminalPanel / ScrollBar）吞噬 mousePressed 事件
        try {
            awtEventListener = event -> {
                if (event instanceof MouseEvent me && me.getID() == MouseEvent.MOUSE_PRESSED) {
                    Component comp = me.getComponent();
                    if (comp != null && comp != closeBtn && !SwingUtilities.isDescendingFrom(comp, closeBtn)
                            && (comp == this || SwingUtilities.isDescendingFrom(comp, this))) {
                        requestCardFocus();
                    }
                }
            };
            Toolkit.getDefaultToolkit().addAWTEventListener(
                    awtEventListener,
                    AWTEvent.MOUSE_EVENT_MASK
            );
        } catch (Throwable t) {
            log.trace("添加全局 AWT 鼠标事件监听器异常: {}", t.getMessage());
        }
    }

    private void bindFocusListenersRecursively(Component comp) {
        if (comp == null || comp == closeBtn || SwingUtilities.isDescendingFrom(comp, closeBtn)) return;
        comp.addMouseListener(cardFocusAdapter);
        comp.addFocusListener(terminalFocusListener);
        if (comp instanceof Container container) {
            container.addContainerListener(new ContainerAdapter() {
                @Override
                public void componentAdded(ContainerEvent e) {
                    bindFocusListenersRecursively(e.getChild());
                }
            });
            for (Component child : container.getComponents()) {
                bindFocusListenersRecursively(child);
            }
        }
    }

    private void unbindFocusListenersRecursively(Component comp) {
        if (comp == null) return;
        comp.removeMouseListener(cardFocusAdapter);
        comp.removeFocusListener(terminalFocusListener);
        if (comp instanceof Container container) {
            for (Component child : container.getComponents()) {
                unbindFocusListenersRecursively(child);
            }
        }
    }

    /**
     * 更新当前卡片的连接状态指示（保留空实现以兼容上层批量通知）
     */
    public void updateConnectionStatus() {
        // 命令与连接状态现已统一收敛至底部全局底栏展示
    }

    public TerminalTab getTab() {
        return tab;
    }

    public SwingTerminalPanel getTerminalPanel() {
        return terminalPanel;
    }

    public JLabel getIconLabel() {
        return iconLabel;
    }

    public JLabel getIndexLabel() {
        return indexLabel;
    }

    public JLabel getTitleLabel() {
        return titleLabel;
    }

    public JLabel getCloseBtn() {
        return closeBtn;
    }

    public void setHeaderDragListener(HeaderDragListener headerDragListener) {
        this.headerDragListener = headerDragListener;
    }

    /**
     * 构建平铺卡片顶栏 SSH 标签区域的右键上下文菜单（与单会话顶部标签栏功能完全一致：复制会话、关闭标签页、关闭其他标签页、关闭右侧标签页、关闭全部标签页）
     */
    public JPopupMenu createHeaderContextMenu() {
        if (tab != null) {
            return tab.createTabContextMenu(this::closeCard);
        }
        JPopupMenu fallback = new JPopupMenu();
        JMenuItem closeItem = new JMenuItem(I18nUtils.getString(I18nKeys.TILE_CARD_UI_CLOSE_TAB), AppIcons.CLOSE_ROUNDED.get(AppIcons.SIZE_SMALL));
        closeItem.addActionListener(e -> closeCard());
        fallback.add(closeItem);
        return fallback;
    }

    /**
     * 在卡片顶栏指定坐标处弹出标签页右键菜单
     */
    public void showHeaderContextMenu(int x, int y) {
        if (tab != null) {
            tab.showTabContextMenu(headerPanel, x, y, this::closeCard);
        } else {
            createHeaderContextMenu().show(headerPanel, x, y);
        }
    }

    public void closeCard() {
        if (onCloseListener != null) {
            onCloseListener.run();
        }
    }

    /**
     * 释放卡片组件资源：解除全局 AWT 监听器与子组件监听器，将终端面板从卡片容器脱离
     */
    public void dispose() {
        if (awtEventListener != null) {
            try {
                Toolkit.getDefaultToolkit().removeAWTEventListener(awtEventListener);
            } catch (Throwable t) {
                log.trace("移除全局 AWT 鼠标事件监听器异常: {}", t.getMessage());
            }
            awtEventListener = null;
        }
        if (headerInteractionAdapter != null) {
            for (Component headerChild : new Component[]{headerPanel, indexLabel, iconLabel, titleLabel}) {
                if (headerChild != null) {
                    headerChild.removeMouseListener(headerInteractionAdapter);
                    headerChild.removeMouseMotionListener(headerInteractionAdapter);
                }
            }
            headerInteractionAdapter = null;
        }
        unbindFocusListenersRecursively(this);
        if (terminalPanel != null) {
            unbindFocusListenersRecursively(terminalPanel);
            remove(terminalPanel);
            terminalPanel.setVisible(true);
            boolean hasWp = AreaWallpaperRenderer.forArea(AreaType.TERMINAL).hasWallpaper();
            terminalPanel.setOpaque(!hasWp);
            terminalPanel.setBackground(hasWp ? new Color(0, 0, 0, 0) : ThemeUtils.getCardBackgroundColor());
        }
        onSelectListener = null;
        onCloseListener = null;
        onReconnectListener = null;
        headerDragListener = null;
    }

    public JPanel getHeaderPanel() {
        return headerPanel;
    }

    public void updateIndex(int newIndex) {
        if (indexLabel != null) {
            indexLabel.setText(newIndex > 0 ? String.valueOf(newIndex) : "");
            indexLabel.setVisible(newIndex > 0);
            indexLabel.repaint();
        }
    }

    @Override
    public void refreshTheme() {
        boolean isDark = ThemeUtils.isDark();
        boolean hasWp = AreaWallpaperRenderer.forArea(AreaType.TERMINAL).hasWallpaper();
        if (terminalPanel != null) {
            terminalPanel.setBackground(hasWp ? new Color(0, 0, 0, 0) : ThemeUtils.getCardBackgroundColor());
            terminalPanel.applyTheme();
        }
        if (titleLabel != null) {
            titleLabel.setForeground(active
                    ? (isDark ? Color.WHITE : new Color(0x1E, 0x1F, 0x22))
                    : (isDark ? new Color(0x9D, 0xA0, 0xA8) : new Color(0x6C, 0x70, 0x7E)));
        }
        if (indexLabel != null) {
            indexLabel.setForeground(active
                    ? (isDark ? Color.WHITE : new Color(0x1E, 0x1F, 0x22))
                    : (isDark ? new Color(0x9D, 0xA0, 0xA8) : new Color(0x6C, 0x70, 0x7E)));
        }
        if (iconLabel != null) {
            Color iconColor = active
                    ? ACTIVE_ICON_COLOR
                    : (isDark ? INACTIVE_ICON_DARK : INACTIVE_ICON_LIGHT);
            iconLabel.setIcon(AppIcons.UBUNTU.get(AppIcons.SIZE_TAB, iconColor));
        }
        if (headerPanel != null) {
            headerPanel.repaint();
        }
        repaint();
    }

    public boolean isActive() {
        return active;
    }

    public void setActive(boolean active) {
        setActive(active, true);
    }

    public void setActive(boolean active, boolean requestTerminalFocus) {
        if (this.active != active) {
            this.active = active;
            if (titleLabel != null) {
                if (active) {
                    titleLabel.setForeground(ThemeUtils.isDark() ? Color.WHITE : new Color(0x1E, 0x1F, 0x22));
                    titleLabel.setFont(FontUtils.getUIFont(Font.BOLD, 12f));
                } else {
                    titleLabel.setForeground(ThemeUtils.isDark() ? new Color(0x9D, 0xA0, 0xA8) : new Color(0x6C, 0x70, 0x7E));
                    titleLabel.setFont(FontUtils.getUIFont(Font.PLAIN, 12f));
                }
            }
            if (indexLabel != null) {
                if (active) {
                    indexLabel.setForeground(ThemeUtils.isDark() ? Color.WHITE : new Color(0x1E, 0x1F, 0x22));
                    indexLabel.setFont(FontUtils.getUIFont(Font.BOLD, 11.5f));
                } else {
                    indexLabel.setForeground(ThemeUtils.isDark() ? new Color(0x9D, 0xA0, 0xA8) : new Color(0x6C, 0x70, 0x7E));
                    indexLabel.setFont(FontUtils.getUIFont(Font.PLAIN, 11.5f));
                }
            }
            if (iconLabel != null) {
                Color iconColor = active
                        ? ACTIVE_ICON_COLOR
                        : (ThemeUtils.isDark() ? INACTIVE_ICON_DARK : INACTIVE_ICON_LIGHT);
                iconLabel.setIcon(AppIcons.UBUNTU.get(AppIcons.SIZE_TAB, iconColor));
            }
            headerPanel.repaint();
            repaint();
            if (active && requestTerminalFocus && terminalPanel != null) {
                terminalPanel.setVisible(true);
                terminalPanel.requestFocusInTerminal();
            }
        }
    }

    @Override
    protected void paintComponent(Graphics g) {
        Graphics2D g2 = (Graphics2D) g.create();
        try {
            int w = getWidth();
            int h = getHeight();
            int arc = getArc();
            boolean isDark = ThemeUtils.isDark();
            if (!AreaWallpaperRenderer.forArea(AreaType.TERMINAL).hasWallpaper()) {
                ThemeUtils.paintFloatingCard(g2, w, h, arc, isDark);
            } else {
                // 壁纸模式下透出平铺大壁纸，叠加轻微半透明磨砂与高质感圆角边框
                g2.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
                Color cardBg = ThemeUtils.getCardBackgroundColor();
                g2.setColor(new Color(cardBg.getRed(), cardBg.getGreen(), cardBg.getBlue(), 35));
                g2.fillRoundRect(0, 0, w, h, arc, arc);
                if (isDark) {
                    g2.setColor(active ? Color.decode("#3574F0") : new Color(255, 255, 255, 25));
                } else {
                    g2.setColor(active ? Color.decode("#3574F0") : new Color(0, 0, 0, 30));
                }
                g2.drawRoundRect(0, 0, w - 1, h - 1, arc, arc);
            }
        } finally {
            g2.dispose();
        }
    }

    public void requestCardFocus() {
        requestCardFocus(true);
    }

    public void requestCardFocus(boolean requestTerminalFocus) {
        if (active) {
            return;
        }
        setActive(true, requestTerminalFocus);
        if (onSelectListener != null) {
            onSelectListener.accept(tab);
        }
    }
}
