package com.jgl.bovinishell.ui;

import com.jgl.bovinishell.config.AppConstants;
import com.jgl.bovinishell.core.EventBusManager;
import com.jgl.bovinishell.core.event.FolderSwitchedEvent;
import com.jgl.bovinishell.core.event.OpenSessionEvent;
import com.jgl.bovinishell.model.TerminalModel;
import com.jgl.bovinishell.model.TerminalTab;
import com.jgl.bovinishell.utils.I18nUtils;
import com.jgl.bovinishell.utils.ThemeUtils;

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
            
            JPanel btn = new JPanel(new BorderLayout(5, 0)) {
                @Override
                protected void paintComponent(Graphics g) {
                    Graphics2D g2 = (Graphics2D) g.create();
                    g2.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
                    
                    Color bgColor = UIManager.getColor("Panel.background");
                    if (bgColor == null) {
                        boolean isDark = ThemeUtils.getEffectiveTheme() != null && ThemeUtils.getEffectiveTheme().toLowerCase().contains("dark");
                        bgColor = isDark ? new Color(0x1E, 0x1F, 0x22) : new Color(0xFF, 0xFF, 0xFF);
                    }
                    g2.setColor(bgColor);
                    g2.fillRoundRect(0, 0, getWidth(), getHeight(), 8, 8);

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
            btn.setBorder(BorderFactory.createEmptyBorder(4, 8, 4, 12));
            btn.setCursor(Cursor.getPredefinedCursor(Cursor.HAND_CURSOR));
            
            JLabel textLabel = new JLabel(title, SwingConstants.CENTER);
            if (isSel) {
                textLabel.setFont(textLabel.getFont().deriveFont(Font.BOLD));
                textLabel.setForeground(UIManager.getColor("Label.foreground"));
            } else {
                Color disabledColor = UIManager.getColor("Label.disabledForeground");
                if (disabledColor == null) disabledColor = Color.GRAY;
                textLabel.setForeground(disabledColor);
            }
            btn.add(textLabel, BorderLayout.CENTER);
            
            Icon emptyIcon = new javax.swing.Icon() {
                public int getIconWidth() { return 14; }
                public int getIconHeight() { return 14; }
                public void paintIcon(Component c, Graphics g, int x, int y) {}
            };
            Icon closeIcon = new com.formdev.flatlaf.extras.FlatSVGIcon("icon/close-rounded.svg", 14, 14);
            
            JLabel closeBtn = new JLabel(emptyIcon) {
                @Override
                protected void paintComponent(Graphics g) {
                    if (getIcon() == closeIcon) {
                        Graphics2D g2 = (Graphics2D) g.create();
                        g2.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
                        g2.setColor(new Color(0xFF, 0x5F, 0x56));
                        int size = Math.min(getWidth(), getHeight());
                        int x = (getWidth() - size) / 2;
                        int y = (getHeight() - size) / 2;
                        g2.fillOval(x, y, size, size);
                        g2.dispose();
                    }
                    super.paintComponent(g);
                }
            };
            closeBtn.setCursor(Cursor.getPredefinedCursor(Cursor.HAND_CURSOR));
            // Force the foreground color of the SVG to be very dark red/black so it stands out against the red background
            closeBtn.setForeground(new Color(0x4D, 0x00, 0x00));
            
            // 只有当不是默认文件夹时，才允许关闭（可选保护）
            // 根据需求，用户希望所有标签都能关闭，因此不限制
            closeBtn.addMouseListener(new java.awt.event.MouseAdapter() {
                @Override
                public void mouseClicked(java.awt.event.MouseEvent e) {
                    model.closeFolder(folder);
                    mainWindow.getTerminalAreaController().getSessionManager().closeFolderTerminals(folder);
                    
                    if (folder.equals(currentFolder)) {
                        String nextFolder = AppConstants.DEFAULT_FOLDER;
                        if (!model.getOpenedFolders().isEmpty()) {
                            nextFolder = model.getOpenedFolders().get(model.getOpenedFolders().size() - 1);
                        }
                        if (!model.getOpenedFolders().contains(nextFolder)) {
                            model.openFolder(nextFolder);
                        }
                        EventBusManager.post(new FolderSwitchedEvent(nextFolder));
                    } else {
                        refreshProjectTabs();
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
            btn.add(closeBtn, BorderLayout.WEST);
            
            btn.addMouseListener(new java.awt.event.MouseAdapter() {
                @Override
                public void mouseClicked(java.awt.event.MouseEvent e) {
                    if (!isSel) {
                        EventBusManager.post(new FolderSwitchedEvent(folder));
                    }
                }
                @Override
                public void mouseEntered(java.awt.event.MouseEvent e) {
                    closeBtn.setIcon(closeIcon);
                }
                @Override
                public void mouseExited(java.awt.event.MouseEvent e) {
                    java.awt.Point p = e.getPoint();
                    if (p.x < 0 || p.x >= btn.getWidth() || p.y < 0 || p.y >= btn.getHeight()) {
                        closeBtn.setIcon(emptyIcon);
                    }
                }
            });
            
            add(btn);
        }
        
        revalidate();
        repaint();
    }
}
