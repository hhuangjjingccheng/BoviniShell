package com.jgl.bovinishell.model;

import com.formdev.flatlaf.extras.FlatSVGIcon;
import com.jgl.bovinishell.config.SessionConfig;
import com.jgl.bovinishell.ui.SwingTerminalPanel;

import javax.swing.*;
import java.awt.*;
import java.awt.event.MouseAdapter;
import java.awt.event.MouseEvent;
import java.util.UUID;

/**
 * Swing 版本的终端标签页模型。
 */
public class TerminalTab {
    private final String id = UUID.randomUUID().toString();
    private final String title;
    private final SessionConfig config;
    private final SwingTerminalPanel terminalPanel;
    private final JComponent tabComponent; // 自定义标签组件（包含关闭按钮等）
    private boolean dirty = false; // 是否有未保存的更改
    private boolean connected = false;
    private Runnable onClose;

    public TerminalTab(String title, SessionConfig config, SwingTerminalPanel terminalPanel) {
        this.title = title;
        this.config = config;
        this.terminalPanel = terminalPanel;
        this.tabComponent = createTabComponent();
    }

    public void setOnClose(Runnable onClose) {
        this.onClose = onClose;
    }

    private JComponent createTabComponent() {
        JPanel panel = new JPanel(new BorderLayout(5, 0));
        panel.setOpaque(false);
        panel.setBorder(BorderFactory.createEmptyBorder(2, 4, 2, 8));
        JLabel label = new JLabel(title);
        label.setFont(label.getFont().deriveFont(Font.PLAIN, 12f));
        panel.add(label, BorderLayout.CENTER);
        Icon emptyIcon = new Icon() {
            public int getIconWidth() {
                return 14;
            }

            public int getIconHeight() {
                return 14;
            }

            public void paintIcon(Component c, Graphics g, int x, int y) {
            }
        };
        Icon closeIcon = new FlatSVGIcon("icon/close-rounded.svg", 14, 14);
        JLabel closeBtn = new JLabel(emptyIcon) {
            @Override
            protected void paintComponent(Graphics g) {
                if (getIcon() == closeIcon) {
                    Graphics2D g2 = (Graphics2D) g.create();
                    g2.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
                    g2.setColor(new Color(0xFF, 0x5F, 0x56));
                    int size = Math.min(getWidth(), getHeight());
                    int x = (getWidth() - size) / 2;
                    int y = (getHeight() - size) / 2;
                    g2.fillOval(x, y, size, size);
                    g2.dispose();
                }
                super.paintComponent(g);
            }
        };
        closeBtn.setCursor(Cursor.getPredefinedCursor(Cursor.HAND_CURSOR));
        // 强制 SVG 前景为暗红/黑色，以便在红色圆形悬浮背景上清晰可见
        closeBtn.setForeground(new Color(0x4D, 0x00, 0x00));
        closeBtn.addMouseListener(new MouseAdapter() {
            @Override
            public void mouseClicked(MouseEvent e) {
                if (onClose != null) {
                    onClose.run();
                } else if (terminalPanel != null) {
                    terminalPanel.close();
                }
            }

            @Override
            public void mouseEntered(MouseEvent e) {
                closeBtn.setIcon(closeIcon);
            }

            @Override
            public void mouseExited(MouseEvent e) {
                closeBtn.setIcon(emptyIcon);
            }
        });
        panel.addMouseListener(new MouseAdapter() {
            @Override
            public void mouseEntered(MouseEvent e) {
                closeBtn.setIcon(closeIcon);
            }

            @Override
            public void mouseExited(MouseEvent e) {
                // 如果鼠标仍处于面板区域内，则不隐藏关闭图标
                Point p = e.getPoint();
                if (p.x < 0 || p.x >= panel.getWidth() || p.y < 0 || p.y >= panel.getHeight()) {
                    closeBtn.setIcon(emptyIcon);
                }
            }
        });
        panel.add(closeBtn, BorderLayout.WEST);
        return panel;
    }

    public String getId() {
        return id;
    }

    public String getTitle() {
        return title;
    }

    public void setTitle(String title) {
        // 标题变更时更新标签组件
        if (tabComponent instanceof JPanel) {
            JPanel panel = (JPanel) tabComponent;
            for (Component comp : panel.getComponents()) {
                if (comp instanceof JLabel) {
                    ((JLabel) comp).setText(title);
                    break;
                }
            }
        }
    }

    public SessionConfig getConfig() {
        return config;
    }

    public SwingTerminalPanel getTerminalPanel() {
        return terminalPanel;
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
}
