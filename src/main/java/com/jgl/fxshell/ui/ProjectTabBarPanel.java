package com.jgl.fxshell.ui;

import com.jgl.fxshell.config.AppConstants;
import com.jgl.fxshell.core.EventBusManager;
import com.jgl.fxshell.core.event.FolderSwitchedEvent;
import com.jgl.fxshell.core.event.OpenSessionEvent;
import com.jgl.fxshell.model.TerminalModel;
import com.jgl.fxshell.model.TerminalTab;
import com.jgl.fxshell.utils.I18nUtils;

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

            JToggleButton btn = new JToggleButton(title) {
                @Override
                protected void paintComponent(Graphics g) {
                    if (isSelected()) {
                        Graphics2D g2 = (Graphics2D) g.create();
                        g2.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
                        Color borderColor = UIManager.getColor("Component.borderColor");
                        if (borderColor == null) borderColor = new Color(0x39, 0x3b, 0x40);
                        g2.setColor(borderColor);
                        g2.drawRoundRect(0, 0, getWidth() - 1, getHeight() - 1, 8, 8);
                        g2.dispose();
                    }
                    super.paintComponent(g);
                }
            };
            btn.setContentAreaFilled(false);
            btn.setBorderPainted(false);
            btn.setOpaque(false);
            btn.setBorder(BorderFactory.createEmptyBorder(4, 12, 4, 12));
            btn.setFocusable(false);
            btn.setHorizontalAlignment(SwingConstants.CENTER);
            btn.setSelected(folder.equals(currentFolder));
            if (folder.equals(currentFolder)) btn.setFont(btn.getFont().deriveFont(Font.BOLD));
            
            projectTabGroup.add(btn);
            add(btn);
            
            btn.addActionListener(e -> {
                if (!folder.equals(currentFolder)) {
                    EventBusManager.post(new FolderSwitchedEvent(folder));
                } else {
                    btn.setSelected(true);
                }
            });
        }
        
        revalidate();
        repaint();
    }
}
