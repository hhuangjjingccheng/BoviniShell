package com.jgl.fxshell.ui;

import com.jgl.fxshell.core.EventBusManager;
import com.jgl.fxshell.core.event.ToggleToolWindowEvent;

import com.jgl.fxshell.utils.IconUtils;

import javax.swing.*;
import java.awt.*;
import java.awt.event.ActionListener;
import java.awt.event.MouseEvent;

public class FarLeftBarPanel extends JPanel {
    private static final Color BORDER_CLR = new Color(0x39, 0x3b, 0x40);

    public FarLeftBarPanel(MainWindow mainWindow) {
        setLayout(new BorderLayout());
        setOpaque(true);
        setPreferredSize(new Dimension(36, 0));
        setMinimumSize(new Dimension(36, 0));
        setMaximumSize(new Dimension(36, Integer.MAX_VALUE));
        // removed setBorder

        JPanel topGroup = new JPanel();
        topGroup.setLayout(new BoxLayout(topGroup, BoxLayout.Y_AXIS));
        topGroup.setOpaque(false);

        JButton explorerIcon = createIconButton("folder", "资源管理器");
        explorerIcon.addActionListener(e -> EventBusManager.post(new ToggleToolWindowEvent("Explorer")));
        
        JButton cmdIcon = createIconButton("terminal", "命令编辑器");
        cmdIcon.addActionListener(e -> EventBusManager.post(new ToggleToolWindowEvent("CommandEditor")));

        topGroup.add(Box.createVerticalStrut(32)); // Align with main card (ProjectTabBar height = ~32)
        topGroup.add(explorerIcon);
        topGroup.add(Box.createVerticalStrut(8));
        topGroup.add(cmdIcon);

        add(topGroup, BorderLayout.NORTH);
    }

    private JButton createIconButton(String iconName, String tooltip) {
        JButton btn = new JButton() {
            @Override
            public Point getToolTipLocation(MouseEvent e) {
                // 固定显示在图标右侧的偏上区域 (上边缘对齐)
                return new Point(getWidth() + 4, 0);
            }
        };
        btn.setIcon(IconUtils.getIcon(iconName, 20, 20));
        btn.setToolTipText(tooltip);
        btn.putClientProperty("JButton.buttonType", "toolBarButton");
        btn.setFocusable(false);
        btn.setAlignmentX(Component.CENTER_ALIGNMENT);
        btn.setCursor(Cursor.getPredefinedCursor(Cursor.HAND_CURSOR));
        btn.setMargin(new Insets(4, 4, 4, 4));
        btn.setMaximumSize(new Dimension(32, 32));
        btn.setPreferredSize(new Dimension(32, 32));
        return btn;
    }
}
