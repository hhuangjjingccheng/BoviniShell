package com.jgl.fxshell.ui;

import com.jgl.fxshell.core.EventBusManager;
import com.jgl.fxshell.core.event.ToggleToolWindowEvent;

import javax.swing.*;
import java.awt.*;

/**
 * 最左侧图标边栏 (FarLeftBarPanel)
 * 36px 宽度，提供工具窗口（资源管理器、SFTP 等）的切换按钮
 */
public class FarLeftBarPanel extends JPanel {
    private final MainWindow mainWindow;
    private final JToggleButton explorerBtn;

    public FarLeftBarPanel(MainWindow mainWindow) {
        this.mainWindow = mainWindow;
        setPreferredSize(new Dimension(36, 0));
        setMinimumSize(new Dimension(36, 0));
        setMaximumSize(new Dimension(36, Integer.MAX_VALUE));
        setLayout(new BoxLayout(this, BoxLayout.Y_AXIS));
        setBorder(BorderFactory.createMatteBorder(0, 0, 0, 1, UIManager.getColor("Separator.foreground")));

        explorerBtn = createToolButton("📁", "会话资源管理器", e -> {
            EventBusManager.post(new ToggleToolWindowEvent("Explorer"));
        });
        explorerBtn.setSelected(true); // 默认选中展开

        JToggleButton sftpBtn = createToolButton("📄", "SFTP 资源管理器", e -> {
            EventBusManager.post(new ToggleToolWindowEvent("Explorer"));
        });

        add(Box.createVerticalStrut(8));
        add(explorerBtn);
        add(Box.createVerticalStrut(4));
        add(sftpBtn);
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
}
