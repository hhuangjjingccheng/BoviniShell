package com.jgl.fxshell.ui;

import com.jgl.fxshell.core.EventBusManager;
import com.jgl.fxshell.core.event.ToggleToolWindowEvent;
import com.jgl.fxshell.ui.dialog.KeyManagerDialog;

import javax.swing.*;
import java.awt.*;

/**
 * 最右侧图标边栏 (FarRightBarPanel)
 * 36px 宽度，提供“通知”、“密钥管理”、“系统信息监控”等展开与切换
 */
public class FarRightBarPanel extends JPanel {
    private final MainWindow mainWindow;

    public FarRightBarPanel(MainWindow mainWindow) {
        this.mainWindow = mainWindow;
        setPreferredSize(new Dimension(36, 0));
        setMinimumSize(new Dimension(36, 0));
        setMaximumSize(new Dimension(36, Integer.MAX_VALUE));
        setLayout(new BoxLayout(this, BoxLayout.Y_AXIS));
        setBorder(BorderFactory.createMatteBorder(0, 1, 0, 0, UIManager.getColor("Separator.foreground")));

        JToggleButton notifyBtn = createToolButton("🔔", "通知中心", e -> {
            EventBusManager.post(new ToggleToolWindowEvent("Notification"));
        });

        JButton keyManagerBtn = createStandardButton("🔑", "密钥管理", e -> {
            KeyManagerDialog.showDialog(mainWindow);
        });

        JToggleButton sysInfoBtn = createToolButton("🖥", "系统信息监控", e -> {
            EventBusManager.post(new ToggleToolWindowEvent("SystemInfo"));
        });

        add(Box.createVerticalStrut(8));
        add(notifyBtn);
        add(Box.createVerticalStrut(4));
        add(keyManagerBtn);
        add(Box.createVerticalStrut(4));
        add(sysInfoBtn);
        add(Box.createGlue());
    }

    private JToggleButton createToolButton(String iconText, String tooltip, java.awt.event.ActionListener listener) {
        JToggleButton btn = new JToggleButton(iconText);
        btn.setToolTipText(tooltip);
        btn.setFocusable(false);
        btn.setPreferredSize(new Dimension(28, 28));
        btn.setMaximumSize(new Dimension(28, 28));
        btn.setAlignmentX(Component.CENTER_ALIGNMENT);
        btn.addActionListener(listener);
        return btn;
    }

    private JButton createStandardButton(String iconText, String tooltip, java.awt.event.ActionListener listener) {
        JButton btn = new JButton(iconText);
        btn.setToolTipText(tooltip);
        btn.setFocusable(false);
        btn.setPreferredSize(new Dimension(28, 28));
        btn.setMaximumSize(new Dimension(28, 28));
        btn.setAlignmentX(Component.CENTER_ALIGNMENT);
        btn.addActionListener(listener);
        return btn;
    }
}
