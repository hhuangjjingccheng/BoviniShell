package com.jgl.bovinishell.ui;

import com.jgl.bovinishell.core.EventBusManager;
import com.jgl.bovinishell.core.event.ToggleToolWindowEvent;

import com.jgl.bovinishell.utils.IconUtils;

import javax.swing.*;
import java.awt.*;
import java.awt.event.ActionListener;
import java.awt.event.MouseEvent;

public class FarRightBarPanel extends JPanel {
    private static final Color BORDER_CLR = new Color(0x39, 0x3b, 0x40);

    public FarRightBarPanel(MainWindow mainWindow) {
        setLayout(new BorderLayout());
        setOpaque(true);
        setPreferredSize(new Dimension(36, 0));
        setMinimumSize(new Dimension(36, 0));
        setMaximumSize(new Dimension(36, Integer.MAX_VALUE));
        setBorder(BorderFactory.createEmptyBorder(0, 0, 0, 4)); // 偏移 4px，抵消左侧相邻组件的透明外边距，实现视觉完美居中
        // removed setBorder

        JPanel topGroup = new JPanel(new GridBagLayout());
        topGroup.setOpaque(false);

        GridBagConstraints gbc = new GridBagConstraints();
        gbc.gridx = 0;
        gbc.gridy = GridBagConstraints.RELATIVE;
        gbc.anchor = GridBagConstraints.CENTER;
        gbc.insets = new Insets(0, 0, 8, 0);

        JButton sysInfoIcon = createIconButton("computer", "系统信息");
        sysInfoIcon.addActionListener(e -> EventBusManager.post(new ToggleToolWindowEvent("SystemInfo")));
        
        JButton notificationIcon = createIconButton("notice-active", "通知");
        notificationIcon.addActionListener(e -> EventBusManager.post(new ToggleToolWindowEvent("Notification")));

        // Align with main card (ProjectTabBar height = ~32)
        gbc.insets = new Insets(32, 0, 8, 0);
        topGroup.add(sysInfoIcon, gbc);
        gbc.insets = new Insets(0, 0, 8, 0);
        topGroup.add(notificationIcon, gbc);

        add(topGroup, BorderLayout.NORTH);
    }

    private JButton createIconButton(String iconName, String tooltip) {
        JButton btn = new JButton() {
            @Override
            public Point getToolTipLocation(MouseEvent e) {
                JToolTip tip = createToolTip();
                tip.setTipText(getToolTipText());
                Dimension d = tip.getPreferredSize();
                // 固定显示在图标左侧的偏上区域 (上边缘对齐)
                return new Point(-d.width - 4, 0);
            }
        };
        btn.setIcon(IconUtils.getWhiteAdaptiveIcon(iconName, 20, 20));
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
