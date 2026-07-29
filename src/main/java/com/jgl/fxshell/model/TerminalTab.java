package com.jgl.fxshell.model;

import com.jgl.fxshell.ui.SwingTerminalPanel;
import com.jgl.fxshell.config.SessionConfig;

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
        JPanel panel = new JPanel(new java.awt.BorderLayout());
        panel.setOpaque(false);
        panel.setBorder(javax.swing.BorderFactory.createEmptyBorder(2, 8, 2, 8));
        
        JLabel label = new JLabel(title);
        label.setFont(label.getFont().deriveFont(java.awt.Font.PLAIN, 12f));
        panel.add(label, java.awt.BorderLayout.CENTER);
        
        JButton closeBtn = new JButton("×");
        closeBtn.setFont(closeBtn.getFont().deriveFont(java.awt.Font.BOLD, 10f));
        closeBtn.setMargin(new java.awt.Insets(0, 0, 0, 0));
        closeBtn.setPreferredSize(new java.awt.Dimension(16, 16));
        closeBtn.setFocusable(false);
        closeBtn.setBorderPainted(false);
        closeBtn.setContentAreaFilled(false);
        closeBtn.addActionListener(e -> {
            if (onClose != null) {
                onClose.run();
            } else if (terminalPanel != null) {
                terminalPanel.close();
            }
        });
        panel.add(closeBtn, java.awt.BorderLayout.EAST);
        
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