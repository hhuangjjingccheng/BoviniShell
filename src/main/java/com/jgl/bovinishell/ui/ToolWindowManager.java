package com.jgl.bovinishell.ui;

import com.jgl.bovinishell.config.AppConstants;
import com.jgl.bovinishell.core.EventBusManager;
import com.jgl.bovinishell.core.event.ToggleToolWindowEvent;

import javax.swing.*;
import java.awt.*;
import java.util.HashMap;
import java.util.Map;

public class ToolWindowManager {
    private final JSplitPane mainSplit;
    private final JSplitPane horizSplit;
    private final JSplitPane verticalSplit;
    private final JPanel leftAnchor;
    private final JPanel rightAnchor;
    private final JPanel bottomAnchor;
    private MainWindow mainWindow;
    private final Map<String, JComponent> registeredWindows = new HashMap<>();
    private final Map<String, String> windowPositions = new HashMap<>();
    private final Map<String, Integer> lastLeftPanelWidths = new HashMap<>();
    private String activeLeftWindow = null;
    private String activeRightWindow = null;
    private String activeBottomWindow = null;

    public ToolWindowManager(JSplitPane mainSplit, JSplitPane horizSplit, JSplitPane verticalSplit,
                             JPanel leftAnchor, JPanel rightAnchor, JPanel bottomAnchor) {
        this(mainSplit, horizSplit, verticalSplit, leftAnchor, rightAnchor, bottomAnchor, null);
    }

    public ToolWindowManager(JSplitPane mainSplit, JSplitPane horizSplit, JSplitPane verticalSplit,
                             JPanel leftAnchor, JPanel rightAnchor, JPanel bottomAnchor, MainWindow mainWindow) {
        this.mainSplit = mainSplit;
        this.horizSplit = horizSplit;
        this.verticalSplit = verticalSplit;
        this.leftAnchor = leftAnchor;
        this.rightAnchor = rightAnchor;
        this.bottomAnchor = bottomAnchor;
        this.mainWindow = mainWindow;
        EventBusManager.subscribeWeak(this, ToggleToolWindowEvent.class, event -> {
            SwingUtilities.invokeLater(() -> toggleToolWindow(event.getToolWindowId()));
        });
        // Initially hide right and bottom to remove empty space and dividers
        hideRight();
        hideBottom();
    }

    public void setMainWindow(MainWindow mainWindow) {
        this.mainWindow = mainWindow;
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
        if (activeLeftWindow != null && !activeLeftWindow.equals(id) && mainSplit.getDividerLocation() > 0) {
            lastLeftPanelWidths.put(activeLeftWindow, mainSplit.getDividerLocation());
        }
        leftAnchor.removeAll();
        leftAnchor.add(comp, BorderLayout.CENTER);
        leftAnchor.setVisible(true);
        activeLeftWindow = id;
        mainSplit.setDividerSize(4);
        int defaultWidth = "CloudSync".equalsIgnoreCase(id)
                ? AppConstants.DEFAULT_CLOUD_SYNC_PANEL_WIDTH
                : AppConstants.DEFAULT_LEFT_PANEL_WIDTH;
        int targetWidth = lastLeftPanelWidths.getOrDefault(id, defaultWidth);
        mainSplit.setDividerLocation(targetWidth);
        if (mainWindow != null) {
            mainWindow.updateLeftAnchorGap(true);
        }
        mainSplit.revalidate();
        mainSplit.repaint();
    }

    public void hideLeft() {
        if (activeLeftWindow != null && mainSplit.getDividerLocation() > 0) {
            lastLeftPanelWidths.put(activeLeftWindow, mainSplit.getDividerLocation());
        }
        leftAnchor.setVisible(false);
        activeLeftWindow = null;
        mainSplit.setDividerSize(0);
        mainSplit.setDividerLocation(0);
        if (mainWindow != null) {
            mainWindow.updateLeftAnchorGap(false);
        }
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
            horizSplit.setDividerLocation(totalWidth - AppConstants.DEFAULT_RIGHT_PANEL_WIDTH);
        } else {
            horizSplit.setDividerLocation(0.80);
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
            int targetLoc = totalHeight - AppConstants.DEFAULT_BOTTOM_PANEL_HEIGHT;
            int minLoc = verticalSplit.getMinimumDividerLocation();
            int maxLoc = verticalSplit.getMaximumDividerLocation();
            if (maxLoc >= minLoc) {
                targetLoc = Math.clamp(targetLoc, minLoc, maxLoc);
            }
            verticalSplit.setDividerLocation(targetLoc);
        } else {
            verticalSplit.setDividerLocation(0.70);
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

    public String getActiveLeftWindow() {
        return leftAnchor.isVisible() ? activeLeftWindow : null;
    }

    public String getActiveRightWindow() {
        return rightAnchor.isVisible() ? activeRightWindow : null;
    }

    public String getActiveBottomWindow() {
        return bottomAnchor.isVisible() ? activeBottomWindow : null;
    }
}
