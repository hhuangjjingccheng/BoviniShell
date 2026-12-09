package com.jgl.bovinishell.model;

import com.jgl.bovinishell.config.AppIcons;
import com.jgl.bovinishell.config.I18nKeys;
import com.jgl.bovinishell.config.SessionConfig;
import com.jgl.bovinishell.core.EventBusManager;
import com.jgl.bovinishell.core.event.ToggleTerminalMaximizeEvent;
import com.jgl.bovinishell.ssh.SshService;
import com.jgl.bovinishell.ui.SwingTerminalPanel;
import com.jgl.bovinishell.ui.TerminalSessionManager;
import com.jgl.bovinishell.ui.editor.SftpFileEditorPanel;
import com.jgl.bovinishell.utils.FontUtils;
import com.jgl.bovinishell.utils.I18nUtils;
import com.jgl.bovinishell.utils.ThemeUtils;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import javax.swing.*;
import javax.swing.border.EmptyBorder;
import java.awt.*;
import java.awt.event.MouseAdapter;
import java.awt.event.MouseEvent;
import java.util.UUID;
import java.awt.geom.Ellipse2D;

/**
 * 终端标签页模型与 UI 呈现组件
 * <p>
 * 深度参考 IntelliJ IDEA New UI 标签页标准设计，支持序号置于图标前方、微圆角胶囊背景、聚焦高亮、悬浮动画、右键菜单与中键快速关闭。
 */
public class TerminalTab implements AutoCloseable {
    private static final Logger log = LoggerFactory.getLogger(TerminalTab.class);
    public static final Color STATUS_CONNECTED_GREEN = new Color(0x10, 0xB9, 0x81);
    public static final Color STATUS_DISCONNECTED_RED = new Color(0xFF, 0x00, 0x00);

    private final String id = UUID.randomUUID().toString();
    private int sessionIndex;
    private String title;
    private final SessionConfig config;
    private SwingTerminalPanel terminalPanel;
    private Component customContent;
    private boolean fileTab = false;
    private String remoteFilePath;
    private SshService sshService;
    private final TabComponentPanel tabComponent;
    private JTabbedPane parentTabbedPane;
    private TerminalSessionManager sessionManager;
    private boolean dirty = false;
    private boolean connected = false;
    private Runnable onClose;

    public TerminalTab(int sessionIndex, String title, SessionConfig config, SwingTerminalPanel terminalPanel) {
        this.sessionIndex = sessionIndex;
        this.title = title;
        this.config = config;
        this.terminalPanel = terminalPanel;
        this.tabComponent = new TabComponentPanel();
    }

    public TerminalTab(String title, SessionConfig config, Component customContent, boolean fileTab) {
        this.sessionIndex = 0;
        this.title = title;
        this.config = config;
        this.customContent = customContent;
        this.fileTab = fileTab;
        this.tabComponent = new TabComponentPanel();
    }

    public TerminalTab(String title, SessionConfig config, SwingTerminalPanel terminalPanel) {
        this(1, title, config, terminalPanel);
    }

    public TerminalTab(String title, SessionConfig config) {
        this(1, title, config, (SwingTerminalPanel) null);
    }

    public void setParentContext(JTabbedPane parentTabbedPane, TerminalSessionManager sessionManager) {
        this.parentTabbedPane = parentTabbedPane;
        this.sessionManager = sessionManager;
    }

    public TerminalSessionManager getSessionManager() {
        return sessionManager;
    }

    public void setOnClose(Runnable onClose) {
        this.onClose = onClose;
    }

    /**
     * 构建标准会话标签页右键上下文菜单（供顶部标签页与平铺模式卡片顶栏统一复用）：
     * 1. 复制会话
     * 2. ---
     * 3. 关闭标签页
     * 4. 关闭其他标签页
     * 5. 关闭右侧标签页
     * 6. 关闭全部标签页
     */
    public JPopupMenu createTabContextMenu(Runnable fallbackCloseAction) {
        JPopupMenu menu = new JPopupMenu();

        JMenuItem dupItem = new JMenuItem(I18nUtils.getString(I18nKeys.INDEX_TAB_MENU_DUPLICATE), AppIcons.UBUNTU.get(AppIcons.SIZE_TAB));
        dupItem.addActionListener(e -> {
            if (sessionManager != null) {
                sessionManager.duplicateTab(TerminalTab.this);
            }
        });
        menu.add(dupItem);

        if (!fileTab) {
            JMenuItem reconnectItem = new JMenuItem(I18nUtils.getString(I18nKeys.INDEX_BOTTOMBAR_RECONNECT), AppIcons.REFRESH.get(AppIcons.SIZE_SMALL));
            reconnectItem.addActionListener(e -> {
                if (sessionManager != null) {
                    sessionManager.reconnectTab(TerminalTab.this);
                } else if (terminalPanel != null) {
                    terminalPanel.requestInPlaceReconnect();
                }
            });
            menu.add(reconnectItem);

            if (config != null && config.isSsh()) {
                JMenuItem tunnelItem = new JMenuItem(I18nUtils.getString(I18nKeys.PORT_FORWARD_MENU_TITLE), AppIcons.FLASH.get(AppIcons.SIZE_SMALL));
                tunnelItem.addActionListener(e -> {
                    if (sessionManager != null) {
                        sessionManager.openPortForwardDialog(TerminalTab.this);
                    }
                });
                menu.add(tunnelItem);
            }
        }

        menu.addSeparator();

        JMenuItem closeItem = new JMenuItem(I18nUtils.getString(I18nKeys.INDEX_TAB_MENU_CLOSE), AppIcons.CLOSE_ROUNDED.get(AppIcons.SIZE_SMALL));
        closeItem.addActionListener(e -> {
            if (sessionManager != null) {
                sessionManager.closeTab(TerminalTab.this);
            } else if (fallbackCloseAction != null) {
                fallbackCloseAction.run();
            } else if (onClose != null) {
                onClose.run();
            } else {
                TerminalTab.this.close();
            }
        });
        menu.add(closeItem);

        JMenuItem closeOthersItem = new JMenuItem(I18nUtils.getString(I18nKeys.INDEX_TAB_MENU_CLOSE_OTHER), AppIcons.TAG_MINUS.get(AppIcons.SIZE_SMALL));
        closeOthersItem.addActionListener(e -> {
            if (sessionManager != null) {
                sessionManager.closeOtherTabs(TerminalTab.this);
            }
        });
        menu.add(closeOthersItem);

        JMenuItem closeRightItem = new JMenuItem(I18nUtils.getString(I18nKeys.INDEX_TAB_MENU_CLOSE_RIGHT));
        closeRightItem.addActionListener(e -> {
            if (sessionManager != null) {
                sessionManager.closeRightTabs(TerminalTab.this);
            }
        });
        menu.add(closeRightItem);

        JMenuItem closeAllItem = new JMenuItem(I18nUtils.getString(I18nKeys.INDEX_TAB_MENU_CLOSE_ALL));
        closeAllItem.addActionListener(e -> {
            if (sessionManager != null) {
                sessionManager.closeAllTabsInCurrentFolder();
            }
        });
        menu.add(closeAllItem);

        return menu;
    }

    public JPopupMenu createTabContextMenu() {
        return createTabContextMenu(null);
    }

    public void showTabContextMenu(Component invoker, int x, int y, Runnable fallbackCloseAction) {
        if (invoker == null) return;
        JPopupMenu menu = createTabContextMenu(fallbackCloseAction);
        menu.show(invoker, x, y);
    }

    public String getId() {
        return id;
    }

    public int getSessionIndex() {
        return sessionIndex;
    }

    public void setSessionIndex(int sessionIndex) {
        this.sessionIndex = sessionIndex;
        if (tabComponent != null) {
            tabComponent.updateIndex(sessionIndex);
        }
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

    public Component getCustomContent() {
        return customContent;
    }

    public void setCustomContent(Component customContent) {
        this.customContent = customContent;
    }

    public Component getContentComponent() {
        if (customContent != null) {
            return customContent;
        }
        return terminalPanel;
    }

    /**
     * 彻底关闭标签页并释放关联的所有底层资源（终端面板、SSH服务、堆外 MMAP 回滚缓存、编辑器）。
     */
    @Override
    public void close() {
        if (customContent instanceof SftpFileEditorPanel editorPanel) {
            try {
                editorPanel.dispose();
            } catch (Exception e) {
                log.debug("关闭 SFTP 编辑面板异常: {}", e.getMessage());
            }
        } else if (customContent instanceof AutoCloseable closeableContent) {
            try {
                closeableContent.close();
            } catch (Exception e) {
                log.debug("关闭远程桌面或自定义内容面板异常: {}", e.getMessage());
            }
        }
        if (terminalPanel != null) {
            try {
                terminalPanel.close();
            } catch (Exception e) {
                log.debug("关闭终端面板异常: {}", e.getMessage());
            }
        }
        if (sshService != null) {
            if (fileTab) {
                // 远程文件编辑标签仅借用所属终端会话的 SshService，关闭编辑页时只解除引用，绝不断开共享 SSH 连接
                sshService = null;
            } else {
                try {
                    sshService.disconnect();
                } catch (Exception e) {
                    log.debug("断开 SSH 服务异常: {}", e.getMessage());
                }
            }
        }
    }

    public boolean isFileTab() {
        return fileTab;
    }

    public void setFileTab(boolean fileTab) {
        this.fileTab = fileTab;
    }

    public String getRemoteFilePath() {
        return remoteFilePath;
    }

    public void setRemoteFilePath(String remoteFilePath) {
        this.remoteFilePath = remoteFilePath;
    }

    public SshService getSshService() {
        if (sshService != null) {
            return sshService;
        }
        if (terminalPanel != null) {
            return terminalPanel.getSshService();
        }
        return null;
    }

    public void setSshService(SshService sshService) {
        this.sshService = sshService;
    }

    public JComponent getTabComponent() {
        return tabComponent;
    }

    public boolean isDirty() {
        if (customContent instanceof SftpFileEditorPanel editorPanel) {
            return editorPanel.isDirty();
        }
        return dirty;
    }

    public void setDirty(boolean dirty) {
        this.dirty = dirty;
        if (tabComponent != null) {
            tabComponent.updateStatus();
        }
    }

    public boolean isConnected() {
        if (!connected) {
            return false;
        }
        if (terminalPanel != null) {
            return terminalPanel.isConnected();
        }
        return connected;
    }

    public void setConnected(boolean connected) {
        this.connected = connected;
        if (tabComponent != null) {
            tabComponent.updateStatus();
        }
        if (terminalPanel != null) {
            terminalPanel.repaint();
        }
    }

    public Color getStatusDotColor() {
        return isConnected() ? STATUS_CONNECTED_GREEN : STATUS_DISCONNECTED_RED;
    }

    public JComponent getStatusDot() {
        return tabComponent != null ? tabComponent.getStatusDot() : null;
    }

    /**
     * 对标 IntelliJ IDEA New UI 的标签页渲染面板
     */
    private class TabComponentPanel extends JPanel {
        private boolean isHovered = false;
        private boolean isCloseHovered = false;
        private final JLabel indexLabel;
        private final Component indexStrut;
        private final JLabel fileIconLabel;
        private final JComponent statusDot;
        private final JLabel textLabel;
        private final JLabel closeLabel;
        private final JPanel leftBox;

        public TabComponentPanel() {
            super(new BorderLayout(3, 0));
            setOpaque(false);
            setBorder(new EmptyBorder(3, 8, 3, 6));

            // 1. 左侧区域：会话序号 + 状态指示圆点（序号在圆点前面；正常连接为闪电同款绿，未连接为纯红）
            leftBox = new JPanel();
            leftBox.setLayout(new BoxLayout(leftBox, BoxLayout.X_AXIS));
            leftBox.setOpaque(false);

            indexLabel = new JLabel(sessionIndex > 0 ? String.valueOf(sessionIndex) : "");
            indexLabel.setFont(FontUtils.getUIFont(Font.PLAIN, 12f));
            indexLabel.setVisible(sessionIndex > 0 && !fileTab);
            indexLabel.setAlignmentY(Component.CENTER_ALIGNMENT);

            indexStrut = Box.createHorizontalStrut(3);
            indexStrut.setVisible(sessionIndex > 0 && !fileTab);

            fileIconLabel = new JLabel(AppIcons.FILE.get(AppIcons.SIZE_TINY));
            fileIconLabel.setVisible(fileTab);
            fileIconLabel.setAlignmentY(Component.CENTER_ALIGNMENT);

            statusDot = new JComponent() {
                @Override
                protected void paintComponent(Graphics g) {
                    super.paintComponent(g);
                    Graphics2D g2 = (Graphics2D) g.create();
                    try {
                        g2.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
                        if (fileTab) {
                            if (isDirty()) {
                                g2.setColor(ThemeUtils.getDangerColor());
                                float dotSize = 5.0f;
                                float x = (getWidth() - dotSize) / 2f;
                                float y = (getHeight() - dotSize) / 2f;
                                g2.fill(new Ellipse2D.Float(x, y, dotSize, dotSize));
                            }
                            return;
                        }
                        g2.setColor(getStatusDotColor());
                        float dotSize = 4.0f;
                        float x = (getWidth() - dotSize) / 2f;
                        float y = (getHeight() - dotSize) / 2f;
                        g2.fill(new Ellipse2D.Float(x, y, dotSize, dotSize));
                    } finally {
                        g2.dispose();
                    }
                }

                @Override
                public Dimension getPreferredSize() {
                    return new Dimension(fileTab && !isDirty() ? 0 : 4, 8);
                }

                @Override
                public Dimension getMinimumSize() {
                    return getPreferredSize();
                }

                @Override
                public Dimension getMaximumSize() {
                    return getPreferredSize();
                }
            };
            statusDot.setOpaque(false);
            statusDot.setAlignmentY(Component.CENTER_ALIGNMENT);

            leftBox.add(indexLabel);
            leftBox.add(indexStrut);
            leftBox.add(fileIconLabel);
            if (fileTab) {
                leftBox.add(Box.createHorizontalStrut(3));
            }
            leftBox.add(statusDot);

            // 2. 中间会话标题
            textLabel = new JLabel(title);
            textLabel.setFont(FontUtils.getUIFont(Font.PLAIN, 12f));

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
                public void mousePressed(MouseEvent e) {
                    if (SwingUtilities.isLeftMouseButton(e)) {
                        e.consume();
                    }
                }

                @Override
                public void mouseReleased(MouseEvent e) {
                    if (SwingUtilities.isLeftMouseButton(e)) {
                        Point p = e.getPoint();
                        if (p.x >= 0 && p.x < closeLabel.getWidth() && p.y >= 0 && p.y < closeLabel.getHeight()) {
                            e.consume();
                            closeThisTab();
                        }
                    }
                }
            });

            add(leftBox, BorderLayout.WEST);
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
                        if (e.getClickCount() == 2) {
                            e.consume();
                            EventBusManager.post(new ToggleTerminalMaximizeEvent());
                        }
                    } else if (SwingUtilities.isMiddleMouseButton(e)) {
                        closeThisTab();
                    } else if (SwingUtilities.isRightMouseButton(e)) {
                        selectThisTab();
                        showTabContextMenu(e.getX(), e.getY());
                    }
                }
            };

            addMouseListener(tabMouseAdapter);
            leftBox.addMouseListener(tabMouseAdapter);
            indexLabel.addMouseListener(tabMouseAdapter);
            fileIconLabel.addMouseListener(tabMouseAdapter);
            statusDot.addMouseListener(tabMouseAdapter);
            textLabel.addMouseListener(tabMouseAdapter);
        }

        public void updateIndex(int newIndex) {
            if (indexLabel != null) {
                indexLabel.setText(newIndex > 0 ? String.valueOf(newIndex) : "");
                indexLabel.setVisible(newIndex > 0 && !fileTab);
                if (indexStrut != null) {
                    indexStrut.setVisible(newIndex > 0 && !fileTab);
                }
                if (fileIconLabel != null) {
                    fileIconLabel.setVisible(fileTab);
                }
                revalidate();
                repaint();
            }
        }

        public void updateStatus() {
            if (statusDot != null) {
                statusDot.repaint();
            }
            repaint();
        }

        public JComponent getStatusDot() {
            return statusDot;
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
            } else {
                if (customContent instanceof SftpFileEditorPanel editorPanel) {
                    if (!editorPanel.confirmClose()) {
                        return;
                    }
                }
                TerminalTab.this.close();
            }
        }

        private void showTabContextMenu(int x, int y) {
            if (sessionManager == null && onClose == null) return;
            TerminalTab.this.showTabContextMenu(this, x, y, this::closeThisTab);
        }

        @Override
        protected void paintComponent(Graphics g) {
            boolean isSel = isTabSelected();
            Graphics2D g2 = (Graphics2D) g.create();
            try {
                ThemeUtils.paintFloatingTab(g2, getWidth(), getHeight(), ThemeUtils.getCardArc(), ThemeUtils.isDark(), isSel, isHovered);
            } finally {
                g2.dispose();
            }

            if (isSel) {
                Color textColor = ThemeUtils.isDark() ? Color.WHITE : new Color(0x1E, 0x1F, 0x22);
                textLabel.setForeground(textColor);
                textLabel.setFont(FontUtils.getUIFont(Font.BOLD, 12f));
                if (indexLabel != null) {
                    indexLabel.setForeground(textColor);
                    indexLabel.setFont(FontUtils.getUIFont(Font.BOLD, 12f));
                }
            } else {
                Color muted = ThemeUtils.isDark() ? new Color(0x9D, 0xA0, 0xA8) : new Color(0x6C, 0x70, 0x7E);
                textLabel.setForeground(muted);
                textLabel.setFont(FontUtils.getUIFont(Font.PLAIN, 12f));
                if (indexLabel != null) {
                    indexLabel.setForeground(muted);
                    indexLabel.setFont(FontUtils.getUIFont(Font.PLAIN, 12f));
                }
            }

            super.paintComponent(g);
        }
    }
}
