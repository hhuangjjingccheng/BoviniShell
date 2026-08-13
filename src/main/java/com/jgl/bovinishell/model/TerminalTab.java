package com.jgl.bovinishell.model;

import com.jgl.bovinishell.ui.SwingTerminalPanel;
import com.jgl.bovinishell.config.SessionConfig;

import javax.swing.*;
import java.util.UUID;

/**
 * Swing版本的终端标签页模型，替代JavaFX的Tab。
 */
public class TerminalTab {
    private final String id = UUID.randomUUID().toString();
    private final String title;
    private final SessionConfig config;
    private final SwingTerminalPanel terminalPanel;
    private final JComponent tabComponent; // 自定义标签组件（包含关闭按钮等）
    private boolean dirty = false; // 是否有未保存的更改
    private boolean connected = false;

    public TerminalTab(String title, SessionConfig config, SwingTerminalPanel terminalPanel) {
        this.title = title;
        this.config = config;
        this.terminalPanel = terminalPanel;
        this.tabComponent = createTabComponent();
    }

    private Runnable onClose;

    public void setOnClose(Runnable onClose) {
        this.onClose = onClose;
    }

    private JComponent createTabComponent() {
        JPanel panel = new JPanel(new java.awt.BorderLayout(5, 0));
        panel.setOpaque(false);
        panel.setBorder(javax.swing.BorderFactory.createEmptyBorder(2, 4, 2, 8));
        
        JLabel label = new JLabel(title);
        label.setFont(label.getFont().deriveFont(java.awt.Font.PLAIN, 12f));
        panel.add(label, java.awt.BorderLayout.CENTER);
        
        Icon emptyIcon = new javax.swing.Icon() {
            public int getIconWidth() { return 14; }
            public int getIconHeight() { return 14; }
            public void paintIcon(java.awt.Component c, java.awt.Graphics g, int x, int y) {}
        };
        Icon closeIcon = new com.formdev.flatlaf.extras.FlatSVGIcon("icon/close-rounded.svg", 14, 14);
        
        JLabel closeBtn = new JLabel(emptyIcon) {
            @Override
            protected void paintComponent(java.awt.Graphics g) {
                if (getIcon() == closeIcon) {
                    java.awt.Graphics2D g2 = (java.awt.Graphics2D) g.create();
                    g2.setRenderingHint(java.awt.RenderingHints.KEY_ANTIALIASING, java.awt.RenderingHints.VALUE_ANTIALIAS_ON);
                    g2.setColor(new java.awt.Color(0xFF, 0x5F, 0x56));
                    int size = Math.min(getWidth(), getHeight());
                    int x = (getWidth() - size) / 2;
                    int y = (getHeight() - size) / 2;
                    g2.fillOval(x, y, size, size);
                    g2.dispose();
                }
                super.paintComponent(g);
            }
        };
        closeBtn.setCursor(java.awt.Cursor.getPredefinedCursor(java.awt.Cursor.HAND_CURSOR));
        // Force the foreground color of the SVG to be very dark red/black so it stands out against the red background
        closeBtn.setForeground(new java.awt.Color(0x4D, 0x00, 0x00));
        
        closeBtn.addMouseListener(new java.awt.event.MouseAdapter() {
            @Override
            public void mouseClicked(java.awt.event.MouseEvent e) {
                if (onClose != null) {
                    onClose.run();
                } else if (terminalPanel != null) {
                    terminalPanel.close();
                }
            }
            @Override
            public void mouseEntered(java.awt.event.MouseEvent e) {
                closeBtn.setIcon(closeIcon);
            }
            @Override
            public void mouseExited(java.awt.event.MouseEvent e) {
                closeBtn.setIcon(emptyIcon);
            }
        });
        
        panel.addMouseListener(new java.awt.event.MouseAdapter() {
            @Override
            public void mouseEntered(java.awt.event.MouseEvent e) {
                closeBtn.setIcon(closeIcon);
            }
            @Override
            public void mouseExited(java.awt.event.MouseEvent e) {
                // If the mouse is still within the panel bounds, don't hide
                java.awt.Point p = e.getPoint();
                if (p.x < 0 || p.x >= panel.getWidth() || p.y < 0 || p.y >= panel.getHeight()) {
                    closeBtn.setIcon(emptyIcon);
                }
            }
        });
        
        panel.add(closeBtn, java.awt.BorderLayout.WEST);
        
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
            for (java.awt.Component comp : panel.getComponents()) {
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