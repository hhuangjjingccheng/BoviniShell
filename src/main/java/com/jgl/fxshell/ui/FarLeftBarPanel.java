package com.jgl.fxshell.ui;

import com.jgl.fxshell.core.EventBusManager;
import com.jgl.fxshell.core.event.ToggleToolWindowEvent;

import javax.swing.*;
import java.awt.*;
import java.awt.event.MouseAdapter;
import java.awt.event.MouseEvent;

public class FarLeftBarPanel extends JPanel {
    private static final Color BORDER_CLR = new Color(0x39, 0x3b, 0x40);

    public FarLeftBarPanel(MainWindow mainWindow) {
        setLayout(new BorderLayout());
        setOpaque(true);
        setPreferredSize(new Dimension(36, 0));
        setMinimumSize(new Dimension(36, 0));
        setMaximumSize(new Dimension(36, Integer.MAX_VALUE));
        setBorder(BorderFactory.createMatteBorder(0, 0, 0, 1, BORDER_CLR));

        JPanel topGroup = new JPanel();
        topGroup.setLayout(new BoxLayout(topGroup, BoxLayout.Y_AXIS));
        topGroup.setOpaque(false);

        JLabel explorerIcon = createIconLabel("\uD83D\uDCC1", "Explorer");
        explorerIcon.addMouseListener(new MouseAdapter() {
            @Override
            public void mouseClicked(MouseEvent e) {
                EventBusManager.post(new ToggleToolWindowEvent("Explorer"));
            }
        });
        
        JLabel cmdIcon = createIconLabel("\u26A1", "Command Editor");
        cmdIcon.addMouseListener(new MouseAdapter() {
            @Override
            public void mouseClicked(MouseEvent e) {
                EventBusManager.post(new ToggleToolWindowEvent("CommandEditor"));
            }
        });

        topGroup.add(Box.createVerticalStrut(10));
        topGroup.add(explorerIcon);
        topGroup.add(Box.createVerticalStrut(16));
        topGroup.add(cmdIcon);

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
