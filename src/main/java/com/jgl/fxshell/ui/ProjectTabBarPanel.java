package com.jgl.fxshell.ui;

import com.jgl.fxshell.config.AppConstants;
import com.jgl.fxshell.core.EventBusManager;
import com.jgl.fxshell.core.event.FolderSwitchedEvent;
import com.jgl.fxshell.core.event.OpenSessionEvent;
import com.jgl.fxshell.model.TerminalModel;
import com.jgl.fxshell.model.TerminalTab;
import com.jgl.fxshell.utils.I18nUtils;
import com.jgl.fxshell.utils.ThemeUtils;

import javax.swing.*;
import java.awt.*;
import java.util.ArrayList;
import java.util.List;

public class ProjectTabBarPanel extends JPanel {
    private final MainWindow mainWindow;
    private final TerminalModel model;
    private final JTabbedPane terminalTabbedPane;
    private final ButtonGroup projectTabGroup;

    public ProjectTabBarPanel(MainWindow mainWindow, TerminalModel model, JTabbedPane terminalTabbedPane) {
        this.mainWindow = mainWindow;
        this.model = model;
        this.terminalTabbedPane = terminalTabbedPane;
        this.projectTabGroup = new ButtonGroup();

        setLayout(new GridLayout(1, 0, 4, 0));
        setOpaque(false);
        setBorder(BorderFactory.createEmptyBorder(0, 0, 4, 0));

        EventBusManager.subscribe(FolderSwitchedEvent.class, e -> SwingUtilities.invokeLater(this::refreshProjectTabs));
        EventBusManager.subscribe(OpenSessionEvent.class, e -> SwingUtilities.invokeLater(this::refreshProjectTabs));
        // Also refresh when tab changes (to update Session Name in the title)
        terminalTabbedPane.addChangeListener(e -> SwingUtilities.invokeLater(this::refreshProjectTabs));

        refreshProjectTabs();
    }

    public void refreshProjectTabs() {
        removeAll();
        projectTabGroup.clearSelection();

        String currentFolder = model.getCurrentFolder();
        
        List<String> openedFolders = new ArrayList<>(model.getOpenedFolders());

        for (String folder : openedFolders) {
            String title = folder;
            if (folder.equals(AppConstants.DEFAULT_FOLDER)) {
                title = I18nUtils.getString("index.folder.default");
            }
            
            if (folder.equals(currentFolder)) {
                int selectedIndex = terminalTabbedPane.getSelectedIndex();
                if (selectedIndex >= 0 && selectedIndex < terminalTabbedPane.getTabCount()) {
                    title = title + " - " + terminalTabbedPane.getTitleAt(selectedIndex);
                }
            }

            boolean isSel = folder.equals(currentFolder);
            JLabel btn = new JLabel(title, SwingConstants.CENTER) {
                @Override
                protected void paintComponent(Graphics g) {
                    Graphics2D g2 = (Graphics2D) g.create();
                    g2.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
                    
                    // 无论是否选中，都绘制与下方主卡片完全一致的背景色
                    Color bgColor = UIManager.getColor("Panel.background");
                    if (bgColor == null) {
                        boolean isDark = ThemeUtils.getEffectiveTheme() != null && ThemeUtils.getEffectiveTheme().toLowerCase().contains("dark");
                        bgColor = isDark ? new Color(0x1E, 0x1F, 0x22) : new Color(0xFF, 0xFF, 0xFF);
                    }
                    g2.setColor(bgColor);
                    g2.fillRoundRect(0, 0, getWidth(), getHeight(), 8, 8);

                    // 如果被选中，额外绘制一圈边框
                    if (isSel) {
                        Color borderColor = UIManager.getColor("Component.borderColor");
                        if (borderColor == null) borderColor = new Color(0x39, 0x3b, 0x40);
                        g2.setColor(borderColor);
                        g2.drawRoundRect(0, 0, getWidth() - 1, getHeight() - 1, 8, 8);
                    }
                    g2.dispose();
                    super.paintComponent(g);
                }
            };
            btn.setOpaque(false);
            btn.setBorder(BorderFactory.createEmptyBorder(4, 12, 4, 12));
            btn.setFocusable(false);
            if (isSel) {
                btn.setFont(btn.getFont().deriveFont(Font.BOLD));
                btn.setForeground(UIManager.getColor("Label.foreground")); // 选中时保持高亮亮色
            } else {
                Color disabledColor = UIManager.getColor("Label.disabledForeground");
                if (disabledColor == null) disabledColor = Color.GRAY;
                btn.setForeground(disabledColor); // 未选中时文字变暗，完美融入背景
            }
            
            btn.addMouseListener(new java.awt.event.MouseAdapter() {
                @Override
                public void mouseClicked(java.awt.event.MouseEvent e) {
                    if (!isSel) {
                        EventBusManager.post(new FolderSwitchedEvent(folder));
                    }
                }
                @Override
                public void mouseEntered(java.awt.event.MouseEvent e) {
                    btn.setCursor(Cursor.getPredefinedCursor(Cursor.HAND_CURSOR));
                }
            });
            
            add(btn);
        }
        
        revalidate();
        repaint();
    }
}
