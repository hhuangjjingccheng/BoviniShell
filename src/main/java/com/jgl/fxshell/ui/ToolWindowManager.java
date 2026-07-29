package com.jgl.fxshell.ui;

import com.jgl.fxshell.core.EventBusManager;
import com.jgl.fxshell.core.event.ToggleToolWindowEvent;

import javax.swing.*;
import java.awt.*;
import java.util.HashMap;
import java.util.Map;

/**
 * 工具窗口管理器 (ToolWindowManager)
 */
public class ToolWindowManager {
    private final MainWindow mainWindow;
    private final JSplitPane leftSplit;
    private final JSplitPane rightSplit;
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
                             JSplitPane leftSplit, JSplitPane rightSplit, JSplitPane verticalSplit,
                             JPanel leftAnchor, JPanel rightAnchor, JPanel bottomAnchor) {
        this.mainWindow = mainWindow;
        this.leftSplit = leftSplit;
        this.rightSplit = rightSplit;
        this.verticalSplit = verticalSplit;
        this.leftAnchor = leftAnchor;
        this.rightAnchor = rightAnchor;
        this.bottomAnchor = bottomAnchor;

        EventBusManager.subscribe(ToggleToolWindowEvent.class, event -> {
            SwingUtilities.invokeLater(() -> toggleToolWindow(event.getToolWindowId()));
        });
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
        leftSplit.setDividerLocation(240);
        leftSplit.revalidate();
        leftSplit.repaint();
    }

    public void hideLeft() {
        leftAnchor.setVisible(false);
        activeLeftWindow = null;
        leftSplit.setDividerLocation(0);
        leftSplit.revalidate();
        leftSplit.repaint();
    }

    public void showRight(String id) {
        JComponent comp = registeredWindows.get(id);
        if (comp == null) return;
        rightAnchor.removeAll();
        rightAnchor.add(comp, BorderLayout.CENTER);
        rightAnchor.setVisible(true);
        activeRightWindow = id;
        
        int totalWidth = rightSplit.getWidth();
        if (totalWidth > 0) {
            rightSplit.setDividerLocation(totalWidth - 280);
        } else {
            rightSplit.setDividerLocation(0.75); // fallback
        }
        rightSplit.revalidate();
        rightSplit.repaint();
    }

    public void hideRight() {
        rightAnchor.setVisible(false);
        activeRightWindow = null;
        int totalWidth = rightSplit.getWidth();
        rightSplit.setDividerLocation(totalWidth);
        rightSplit.revalidate();
        rightSplit.repaint();
    }

    public void showBottom(String id) {
        JComponent comp = registeredWindows.get(id);
        if (comp == null) return;
        bottomAnchor.removeAll();
        bottomAnchor.add(comp, BorderLayout.CENTER);
        bottomAnchor.setVisible(true);
        activeBottomWindow = id;
        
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
        int totalHeight = verticalSplit.getHeight();
        verticalSplit.setDividerLocation(totalHeight);
        verticalSplit.revalidate();
        verticalSplit.repaint();
    }
}
