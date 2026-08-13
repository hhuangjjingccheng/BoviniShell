package com.jgl.bovinishell.ui;

import com.jgl.bovinishell.core.EventBusManager;
import com.jgl.bovinishell.core.event.ToggleToolWindowEvent;

import javax.swing.*;
import java.awt.*;
import java.util.HashMap;
import java.util.Map;

public class ToolWindowManager {
    private final MainWindow mainWindow;
    private final JSplitPane mainSplit;
    private final JSplitPane horizSplit;
    private final JSplitPane verticalSplit;

    private final JPanel leftAnchor;
    private final JPanel rightAnchor;
    private final JPanel bottomAnchor;

    private final Map<String, JComponent> registeredWindows = new HashMap<>();
    private final Map<String, String> windowPositions = new HashMap<>();

    private String activeLeftWindow = null;
    private String activeRightWindow = null;
    private String activeBottomWindow = null;

    public ToolWindowManager(MainWindow mainWindow, 
                             JSplitPane mainSplit, JSplitPane horizSplit, JSplitPane verticalSplit,
                             JPanel leftAnchor, JPanel rightAnchor, JPanel bottomAnchor) {
        this.mainWindow = mainWindow;
        this.mainSplit = mainSplit;
        this.horizSplit = horizSplit;
        this.verticalSplit = verticalSplit;
        this.leftAnchor = leftAnchor;
        this.rightAnchor = rightAnchor;
        this.bottomAnchor = bottomAnchor;

        EventBusManager.subscribe(ToggleToolWindowEvent.class, event -> {
            SwingUtilities.invokeLater(() -> toggleToolWindow(event.getToolWindowId()));
        });
        
        // Initially hide right and bottom to remove empty space and dividers
        hideRight();
        hideBottom();
    }

    public void registerToolWindow(String id, String position, JComponent component) {
        registeredWindows.put(id, component);
        windowPositions.put(id, position);
    }

    public void toggleToolWindow(String id) {
        String pos = windowPositions.get(id);
        if (pos == null) return;

        if ("left".equalsIgnoreCase(pos)) {
            if (id.equals(activeLeftWindow) && leftAnchor.isVisible()) {
                hideLeft();
            } else {
                showLeft(id);
            }
        } else if ("right".equalsIgnoreCase(pos)) {
            if (id.equals(activeRightWindow) && rightAnchor.isVisible()) {
                hideRight();
            } else {
                showRight(id);
            }
        } else if ("bottom".equalsIgnoreCase(pos)) {
            if (id.equals(activeBottomWindow) && bottomAnchor.isVisible()) {
                hideBottom();
            } else {
                showBottom(id);
            }
        }
    }

    public void showLeft(String id) {
        JComponent comp = registeredWindows.get(id);
        if (comp == null) return;
        leftAnchor.removeAll();
        leftAnchor.add(comp, BorderLayout.CENTER);
        leftAnchor.setVisible(true);
        activeLeftWindow = id;
        mainSplit.setDividerSize(4);
        mainSplit.setDividerLocation(240);
        mainSplit.revalidate();
        mainSplit.repaint();
    }

    public void hideLeft() {
        leftAnchor.setVisible(false);
        activeLeftWindow = null;
        mainSplit.setDividerSize(0);
        mainSplit.setDividerLocation(0);
        mainSplit.revalidate();
        mainSplit.repaint();
    }

    public void showRight(String id) {
        JComponent comp = registeredWindows.get(id);
        if (comp == null) return;
        rightAnchor.removeAll();
        rightAnchor.add(comp, BorderLayout.CENTER);
        rightAnchor.setVisible(true);
        activeRightWindow = id;
        horizSplit.setDividerSize(4);
        
        int totalWidth = horizSplit.getWidth();
        if (totalWidth > 0) {
            horizSplit.setDividerLocation(totalWidth - 280);
        } else {
            horizSplit.setDividerLocation(0.75);
        }
        horizSplit.revalidate();
        horizSplit.repaint();
    }

    public void hideRight() {
        rightAnchor.setVisible(false);
        activeRightWindow = null;
        horizSplit.setDividerSize(0);
        int totalWidth = horizSplit.getWidth();
        horizSplit.setDividerLocation(totalWidth);
        horizSplit.revalidate();
        horizSplit.repaint();
    }

    public void showBottom(String id) {
        JComponent comp = registeredWindows.get(id);
        if (comp == null) return;
        bottomAnchor.removeAll();
        bottomAnchor.add(comp, BorderLayout.CENTER);
        bottomAnchor.setVisible(true);
        activeBottomWindow = id;
        verticalSplit.setDividerSize(4);
        
        int totalHeight = verticalSplit.getHeight();
        if (totalHeight > 0) {
            verticalSplit.setDividerLocation(totalHeight - 200);
        } else {
            verticalSplit.setDividerLocation(0.75);
        }
        verticalSplit.revalidate();
        verticalSplit.repaint();
    }

    public void hideBottom() {
        bottomAnchor.setVisible(false);
        activeBottomWindow = null;
        verticalSplit.setDividerSize(0);
        int totalHeight = verticalSplit.getHeight();
        verticalSplit.setDividerLocation(totalHeight);
        verticalSplit.revalidate();
        verticalSplit.repaint();
    }
}
