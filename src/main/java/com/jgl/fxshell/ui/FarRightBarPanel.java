package com.jgl.fxshell.ui;

import com.jgl.fxshell.core.EventBusManager;
import com.jgl.fxshell.core.event.ToggleToolWindowEvent;

import javax.swing.*;
import java.awt.*;
import java.awt.event.MouseAdapter;
import java.awt.event.MouseEvent;

public class FarRightBarPanel extends JPanel {
    private static final Color BORDER_CLR = new Color(0x39, 0x3b, 0x40);

    public FarRightBarPanel(MainWindow mainWindow) {
        setLayout(new BorderLayout());
        setOpaque(true);
        setPreferredSize(new Dimension(28, 0));
        setMinimumSize(new Dimension(28, 0));
        setMaximumSize(new Dimension(28, Integer.MAX_VALUE));
        setBorder(BorderFactory.createMatteBorder(0, 1, 0, 0, BORDER_CLR));

        JPanel topGroup = new JPanel();
        topGroup.setLayout(new BoxLayout(topGroup, BoxLayout.Y_AXIS));
        topGroup.setOpaque(false);

        JLabel sysInfoIcon = createIconLabel("\u231A", "系统监控 (System Info)");
        sysInfoIcon.addMouseListener(new MouseAdapter() {
            @Override
            public void mouseClicked(MouseEvent e) {
                EventBusManager.post(new ToggleToolWindowEvent("SystemInfo"));
            }
        });
        
        JLabel notificationIcon = createIconLabel("\uD83D\uDD14", "通知 (Notifications)");
        notificationIcon.addMouseListener(new MouseAdapter() {
            @Override
            public void mouseClicked(MouseEvent e) {
                EventBusManager.post(new ToggleToolWindowEvent("Notification"));
            }
        });

        topGroup.add(Box.createVerticalStrut(10));
        topGroup.add(sysInfoIcon);
        topGroup.add(Box.createVerticalStrut(20));
        topGroup.add(notificationIcon);

        add(topGroup, BorderLayout.NORTH);
    }

    private JLabel createIconLabel(String icon, String tooltip) {
        JLabel label = new JLabel(icon, SwingConstants.CENTER);
        label.setToolTipText(tooltip);
        label.setFont(label.getFont().deriveFont(16f));
        label.setAlignmentX(Component.CENTER_ALIGNMENT);
        label.setCursor(Cursor.getPredefinedCursor(Cursor.HAND_CURSOR));
        return label;
    }
}
