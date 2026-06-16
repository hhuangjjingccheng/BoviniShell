package com.jgl.fxshell.ui;

import com.google.inject.Singleton;
import javafx.scene.Node;
import javafx.scene.layout.Pane;

import java.util.HashMap;
import java.util.Map;

/**
 * Manages tool windows and docks them to appropriate anchor panes.
 */
@Singleton
public class ToolWindowManager {
    private final Map<String, ToolWindowFactory> factories = new HashMap<>();
    private final Map<String, ToolWindow> windows = new HashMap<>();
    
    private Pane leftAnchor;
    private Pane rightAnchor;
    private Pane bottomAnchor;
    
    private javafx.scene.control.SplitPane leftAnchorParent;
    private javafx.scene.control.SplitPane rightAnchorParent;
    private javafx.scene.control.SplitPane bottomAnchorParent;

    public void setAnchors(Pane left, javafx.scene.control.SplitPane leftParent, 
                           Pane right, javafx.scene.control.SplitPane rightParent, 
                           Pane bottom, javafx.scene.control.SplitPane bottomParent) {
        this.leftAnchor = left;
        this.rightAnchor = right;
        this.bottomAnchor = bottom;
        
        this.leftAnchorParent = leftParent;
        this.rightAnchorParent = rightParent;
        this.bottomAnchorParent = bottomParent;
        
        com.jgl.fxshell.core.EventBusManager.register(this);
    }

    @com.google.common.eventbus.Subscribe
    public void onToggleToolWindow(com.jgl.fxshell.core.event.ToggleToolWindowEvent event) {
        toggleToolWindow(event.getToolWindowId());
    }

    public void registerToolWindow(ToolWindowFactory factory) {
        factories.put(factory.getId(), factory);
    }

    public ToolWindow getToolWindow(String id) {
        if (!windows.containsKey(id)) {
            ToolWindowFactory factory = factories.get(id);
            if (factory != null) {
                windows.put(id, factory.createToolWindow());
            }
        }
        return windows.get(id);
    }

    public void showToolWindow(String id) {
        ToolWindow window = getToolWindow(id);
        if (window == null) return;
        
        ToolWindowFactory factory = factories.get(id);
        Pane targetAnchor = getAnchorPane(factory.getAnchor());
        
        // Hide other windows on the same anchor
        for (String otherId : new java.util.ArrayList<>(factories.keySet())) {
            if (!otherId.equals(id)) {
                ToolWindowFactory otherFactory = factories.get(otherId);
                if (otherFactory.getAnchor() == factory.getAnchor() && isVisible(otherId)) {
                    hideToolWindow(otherId);
                }
            }
        }
        
            if (targetAnchor != null) {
                targetAnchor.getChildren().clear();
                Node component = window.getComponent();
                targetAnchor.getChildren().add(component);
                window.onShow();
                
                javafx.scene.control.SplitPane parent = getAnchorParent(factory.getAnchor());
                if (parent != null) {
                    if (!parent.getItems().contains(targetAnchor)) {
                        if (factory.getAnchor() == ToolWindowAnchor.LEFT) {
                            parent.getItems().add(0, targetAnchor);
                            parent.setDividerPositions(0.2);
                        } else {
                            parent.getItems().add(targetAnchor);
                            if (factory.getAnchor() == ToolWindowAnchor.RIGHT) {
                                parent.setDividerPositions(0.75);
                            } else if (factory.getAnchor() == ToolWindowAnchor.BOTTOM) {
                                parent.setDividerPositions(0.75);
                            }
                        }
                    }
                }
                targetAnchor.setVisible(true);
                targetAnchor.setManaged(true);
            }
    }

    public void hideToolWindow(String id) {
        ToolWindow window = getToolWindow(id);
        if (window == null) return;
        
        ToolWindowFactory factory = factories.get(id);
        Pane targetAnchor = getAnchorPane(factory.getAnchor());
        
        if (targetAnchor != null && targetAnchor.getChildren().contains(window.getComponent())) {
            targetAnchor.getChildren().remove(window.getComponent());
            window.onHide();
            if (targetAnchor.getChildren().isEmpty()) {
                javafx.scene.control.SplitPane parent = getAnchorParent(factory.getAnchor());
                if (parent != null) {
                    parent.getItems().remove(targetAnchor);
                }
                targetAnchor.setVisible(false);
                targetAnchor.setManaged(false);
            }
        }
    }
    
    public boolean isVisible(String id) {
        ToolWindow window = windows.get(id);
        if (window == null) return false;
        ToolWindowFactory factory = factories.get(id);
        Pane targetAnchor = getAnchorPane(factory.getAnchor());
        return targetAnchor != null && targetAnchor.getChildren().contains(window.getComponent());
    }
    
    public void toggleToolWindow(String id) {
        if (isVisible(id)) {
            hideToolWindow(id);
        } else {
            showToolWindow(id);
        }
    }

    private Pane getAnchorPane(ToolWindowAnchor anchor) {
        switch (anchor) {
            case LEFT: return leftAnchor;
            case RIGHT: return rightAnchor;
            case BOTTOM: return bottomAnchor;
            default: return null;
        }
    }

    private javafx.scene.control.SplitPane getAnchorParent(ToolWindowAnchor anchor) {
        switch (anchor) {
            case LEFT: return leftAnchorParent;
            case RIGHT: return rightAnchorParent;
            case BOTTOM: return bottomAnchorParent;
            default: return null;
        }
    }
}
