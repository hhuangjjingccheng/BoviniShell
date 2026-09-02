package com.jgl.bovinishell.model;
import com.jgl.bovinishell.config.I18nKeys;
import com.jgl.bovinishell.utils.I18nUtils;

import com.jgl.bovinishell.config.AppIcons;
import com.jgl.bovinishell.config.SessionConfig;
import com.jgl.bovinishell.ui.SwingTerminalPanel;
import com.jgl.bovinishell.ui.TerminalSessionManager;
import com.jgl.bovinishell.utils.ThemeUtils;

import javax.swing.*;
import javax.swing.border.EmptyBorder;
import java.awt.*;
import java.awt.event.MouseAdapter;
import java.awt.event.MouseEvent;
import java.util.UUID;

/**
 * 终端标签页模型与 UI 呈现组件
 * <p>
 * 深度参考 IntelliJ IDEA New UI 标签页标准设计，支持微圆角胶囊背景、聚焦高亮、悬浮动画、右键菜单与中键快速关闭。
 */
public class TerminalTab {
    private final String id = UUID.randomUUID().toString();
    private String title;
    private final SessionConfig config;
    private SwingTerminalPanel terminalPanel;
    private final TabComponentPanel tabComponent;
    private JTabbedPane parentTabbedPane;
    private TerminalSessionManager sessionManager;
    private boolean dirty = false;
    private boolean connected = false;
    private Runnable onClose;

    public TerminalTab(String title, SessionConfig config, SwingTerminalPanel terminalPanel) {
        this.title = title;
        this.config = config;
        this.terminalPanel = terminalPanel;
        this.tabComponent = new TabComponentPanel();
    }

    public void setParentContext(JTabbedPane parentTabbedPane, TerminalSessionManager sessionManager) {
        this.parentTabbedPane = parentTabbedPane;
        this.sessionManager = sessionManager;
    }

    public void setOnClose(Runnable onClose) {
        this.onClose = onClose;
    }

    public String getId() {
        return id;
    }

    public String getTitle() {
        return title;
    }

    public void setTitle(String title) {
        this.title = title;
        if (tabComponent != null) {
            tabComponent.updateTitle(title);
        }
    }

    public SessionConfig getConfig() {
        return config;
    }

    public SwingTerminalPanel getTerminalPanel() {
        return terminalPanel;
    }

    public void setTerminalPanel(SwingTerminalPanel terminalPanel) {
        this.terminalPanel = terminalPanel;
    }

    public JComponent getTabComponent() {
        return tabComponent;
    }

    public boolean isDirty() {
        return dirty;
    }

    public void setDirty(boolean dirty) {
        this.dirty = dirty;
    }

    public boolean isConnected() {
        return connected;
    }

    public void setConnected(boolean connected) {
        this.connected = connected;
    }

    /**
     * 对标 IntelliJ IDEA New UI 的标签页渲染面板
     */
    private class TabComponentPanel extends JPanel {
        private boolean isHovered = false;
        private boolean isCloseHovered = false;
        private final JLabel iconLabel;
        private final JLabel textLabel;
        private final JLabel closeLabel;

        public TabComponentPanel() {
            super(new BorderLayout(6, 0));
            setOpaque(false);
            setBorder(new EmptyBorder(3, 8, 3, 6));

            // 1. 左侧终端类型图标
            iconLabel = new JLabel(AppIcons.TERMINAL.get(AppIcons.SIZE_TAB));

            // 2. 中间会话标题
            textLabel = new JLabel(title);
            textLabel.setFont(textLabel.getFont().deriveFont(Font.PLAIN, 12f));

            // 3. 右侧关闭按钮（选中时直接显示 X，未选中时悬停标签显示；仅在鼠标放在 X 上时才呈现深色圆角阴影）
            closeLabel = new JLabel(AppIcons.CLOSE_ROUNDED.get(AppIcons.SIZE_BADGE)) {
                @Override
                protected void paintComponent(Graphics g) {
                    boolean isSel = isTabSelected();
                    if (!isSel && !isHovered && !isCloseHovered) {
                        return; // 非选中且鼠标未悬停在标签上时不显示 X
                    }
                    if (isCloseHovered) {
                        Graphics2D g2 = (Graphics2D) g.create();
                        g2.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
                        Color hoverBg = ThemeUtils.isDark()
                                ? (isSel ? new Color(0x4E, 0x68, 0x9B, 200) : new Color(255, 255, 255, 36))
                                : (isSel ? new Color(0xB5, 0xCB, 0xF5) : new Color(0, 0, 0, 24));
                        g2.setColor(hoverBg);
                        int size = Math.min(getWidth(), getHeight());
                        int x = (getWidth() - size) / 2;
                        int y = (getHeight() - size) / 2;
                        g2.fillRoundRect(x, y, size, size, 4, 4);
                        g2.dispose();
                    }
                    super.paintComponent(g);
                }
            };
            closeLabel.setOpaque(false);
            closeLabel.setPreferredSize(new Dimension(16, 16));
            closeLabel.setCursor(Cursor.getPredefinedCursor(Cursor.HAND_CURSOR));

            closeLabel.addMouseListener(new MouseAdapter() {
                @Override
                public void mouseEntered(MouseEvent e) {
                    isCloseHovered = true;
                    isHovered = true;
                    repaint();
                }

                @Override
                public void mouseExited(MouseEvent e) {
                    isCloseHovered = false;
                    Point p = SwingUtilities.convertPoint(closeLabel, e.getPoint(), TabComponentPanel.this);
                    isHovered = contains(p);
                    repaint();
                }

                @Override
                public void mouseClicked(MouseEvent e) {
                    if (SwingUtilities.isLeftMouseButton(e)) {
                        closeThisTab();
                    }
                }
            });

            add(iconLabel, BorderLayout.WEST);
            add(textLabel, BorderLayout.CENTER);
            add(closeLabel, BorderLayout.EAST);

            // 4. 标签页整体交互（点击选中、中键关闭、右键菜单、悬停高亮）
            MouseAdapter tabMouseAdapter = new MouseAdapter() {
                @Override
                public void mouseEntered(MouseEvent e) {
                    isHovered = true;
                    repaint();
                }

                @Override
                public void mouseExited(MouseEvent e) {
                    Point p = e.getPoint();
                    Component src = (Component) e.getSource();
                    if (src != TabComponentPanel.this) {
                        p = SwingUtilities.convertPoint(src, p, TabComponentPanel.this);
                    }
                    if (!contains(p)) {
                        isHovered = false;
                    }
                    repaint();
                }

                @Override
                public void mousePressed(MouseEvent e) {
                    if (SwingUtilities.isLeftMouseButton(e)) {
                        selectThisTab();
                    } else if (SwingUtilities.isMiddleMouseButton(e)) {
                        closeThisTab();
                    } else if (SwingUtilities.isRightMouseButton(e)) {
                        selectThisTab();
                        showTabContextMenu(e.getX(), e.getY());
                    }
                }
            };

            addMouseListener(tabMouseAdapter);
            textLabel.addMouseListener(tabMouseAdapter);
            iconLabel.addMouseListener(tabMouseAdapter);
        }

        public void updateTitle(String newTitle) {
            textLabel.setText(newTitle);
            revalidate();
            repaint();
        }

        private boolean isTabSelected() {
            if (parentTabbedPane == null) return false;
            int idx = parentTabbedPane.indexOfTabComponent(this);
            return idx >= 0 && idx == parentTabbedPane.getSelectedIndex();
        }

        private void selectThisTab() {
            if (parentTabbedPane != null) {
                int idx = parentTabbedPane.indexOfTabComponent(this);
                if (idx >= 0) {
                    parentTabbedPane.setSelectedIndex(idx);
                }
            }
        }

        private void closeThisTab() {
            if (onClose != null) {
                onClose.run();
            } else if (sessionManager != null) {
                sessionManager.closeTab(TerminalTab.this);
            } else if (terminalPanel != null) {
                terminalPanel.close();
            }
        }

        private void showTabContextMenu(int x, int y) {
            if (sessionManager == null) return;
            JPopupMenu menu = new JPopupMenu();

            JMenuItem dupItem = new JMenuItem(com.jgl.bovinishell.utils.I18nUtils.getString(com.jgl.bovinishell.config.I18nKeys.INDEX_TAB_MENU_DUPLICATE), AppIcons.TERMINAL.get(AppIcons.SIZE_TAB));
            dupItem.addActionListener(e -> sessionManager.duplicateTab(TerminalTab.this));
            menu.add(dupItem);

            menu.addSeparator();

            JMenuItem closeItem = new JMenuItem(com.jgl.bovinishell.utils.I18nUtils.getString(com.jgl.bovinishell.config.I18nKeys.INDEX_TAB_MENU_CLOSE), AppIcons.CLOSE_ROUNDED.get(AppIcons.SIZE_SMALL));
            closeItem.addActionListener(e -> sessionManager.closeTab(TerminalTab.this));
            menu.add(closeItem);

            JMenuItem closeOthersItem = new JMenuItem(com.jgl.bovinishell.utils.I18nUtils.getString(com.jgl.bovinishell.config.I18nKeys.INDEX_TAB_MENU_CLOSE_OTHER), AppIcons.TAG_MINUS.get(AppIcons.SIZE_SMALL));
            closeOthersItem.addActionListener(e -> sessionManager.closeOtherTabs(TerminalTab.this));
            menu.add(closeOthersItem);

            JMenuItem closeRightItem = new JMenuItem(com.jgl.bovinishell.utils.I18nUtils.getString(com.jgl.bovinishell.config.I18nKeys.INDEX_TAB_MENU_CLOSE_RIGHT));
            closeRightItem.addActionListener(e -> sessionManager.closeRightTabs(TerminalTab.this));
            menu.add(closeRightItem);

            JMenuItem closeAllItem = new JMenuItem(com.jgl.bovinishell.utils.I18nUtils.getString(com.jgl.bovinishell.config.I18nKeys.INDEX_TAB_MENU_CLOSE_ALL));
            closeAllItem.addActionListener(e -> sessionManager.closeAllTabsInCurrentFolder());
            menu.add(closeAllItem);

            menu.show(this, x, y);
        }

        @Override
        protected void paintComponent(Graphics g) {
            boolean isSel = isTabSelected();
            Graphics2D g2 = (Graphics2D) g.create();
            try {
                ThemeUtils.paintFloatingTab(g2, getWidth(), getHeight(), ThemeUtils.getSmallArc(), ThemeUtils.isDark(), isSel, isHovered);
            } finally {
                g2.dispose();
            }

            if (isSel) {
                textLabel.setForeground(ThemeUtils.isDark() ? Color.WHITE : new Color(0x1E, 0x1F, 0x22));
                textLabel.setFont(textLabel.getFont().deriveFont(Font.BOLD, 12f));
            } else {
                Color muted = ThemeUtils.isDark() ? new Color(0x9D, 0xA0, 0xA8) : new Color(0x6C, 0x70, 0x7E);
                textLabel.setForeground(muted);
                textLabel.setFont(textLabel.getFont().deriveFont(Font.PLAIN, 12f));
            }

            super.paintComponent(g);
        }
    }
}
