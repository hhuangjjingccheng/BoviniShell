package com.jgl.bovinishell.ui;

import com.jgl.bovinishell.core.EventBusManager;
import com.jgl.bovinishell.core.event.ToggleToolWindowEvent;

import com.jgl.bovinishell.utils.IconUtils;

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
        setBorder(BorderFactory.createEmptyBorder(0, 4, 0, 0)); // 偏移 4px，抵消右侧卡片的透明外边距，实现视觉完美居中

        JPanel topGroup = new JPanel(new GridBagLayout());
        topGroup.setOpaque(false);

        GridBagConstraints gbc = new GridBagConstraints();
        gbc.gridx = 0;
        gbc.gridy = GridBagConstraints.RELATIVE;
        gbc.anchor = GridBagConstraints.CENTER;
        gbc.insets = new Insets(0, 0, 8, 0);

        JButton explorerIcon = createIconButton("folder", "资源管理器");
        explorerIcon.addActionListener(e -> EventBusManager.post(new ToggleToolWindowEvent("Explorer")));
        
        JButton sftpIcon = createIconButton("sftp", "SFTP管理器");
        sftpIcon.addActionListener(e -> EventBusManager.post(new ToggleToolWindowEvent("Sftp")));
        
        JButton cmdIcon = createIconButton("terminal", "命令编辑器");
        cmdIcon.addActionListener(e -> EventBusManager.post(new ToggleToolWindowEvent("CommandEditor")));

        // Align with main card (ProjectTabBar height = ~32)
        gbc.insets = new Insets(32, 0, 0, 0);
        topGroup.add(explorerIcon, gbc);
        
        gbc.insets = new Insets(10, 0, 0, 0);
        topGroup.add(sftpIcon, gbc);

        add(topGroup, BorderLayout.NORTH);

        JPanel bottomGroup = new JPanel(new GridBagLayout());
        bottomGroup.setOpaque(false);
        GridBagConstraints bottomGbc = new GridBagConstraints();
        bottomGbc.gridx = 0;
        bottomGbc.gridy = 0;
        bottomGbc.anchor = GridBagConstraints.CENTER;
        // 底部留空 4px，与 centerWrapper 保持完全一致的底边缘
        bottomGbc.insets = new Insets(0, 0, 4, 0);
        bottomGroup.add(cmdIcon, bottomGbc);

        add(bottomGroup, BorderLayout.SOUTH);
    }

    private JButton createIconButton(String iconName, String tooltip) {
        JButton btn = new JButton() {
            @Override
            public Point getToolTipLocation(MouseEvent e) {
                // 固定显示在图标右侧的偏上区域 (上边缘对齐)
                return new Point(getWidth() + 4, 0);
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
