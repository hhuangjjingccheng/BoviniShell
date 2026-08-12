package com.jgl.bovinishell.ui;

import com.jgl.bovinishell.core.event.ToggleToolWindowEvent;
import com.jgl.bovinishell.core.event.ToolWindowStateChangedEvent;
import com.jgl.bovinishell.core.EventBusManager;
import javafx.application.Platform;
import javafx.scene.control.SplitPane;
import java.util.ArrayList;


import com.google.inject.Singleton;
import javafx.scene.Node;
import javafx.scene.layout.Pane;

import java.util.HashMap;
import java.util.Map;

/**
 * 管理工具窗口并将其停靠到适当的锚定窗格。
 */
@Singleton
public class ToolWindowManager {
    private final Map<String, ToolWindowFactory> factories = new HashMap<>();
    private final Map<String, ToolWindow> windows = new HashMap<>();
    
    private Pane leftAnchor;
    private Pane rightAnchor;
    private Pane bottomAnchor;
    
    private SplitPane leftAnchorParent;
    private SplitPane rightAnchorParent;
    private SplitPane bottomAnchorParent;

    /**
     * 设置工具窗口的锚点窗格及对应的父级分割窗格。
     *
     * @param left         左侧停靠的窗格
     * @param leftParent   左侧停靠窗格的父级 SplitPane
     * @param right        右侧停靠的窗格
     * @param rightParent  右侧停靠窗格的父级 SplitPane
     * @param bottom       底部停靠的窗格
     * @param bottomParent 底部停靠窗格的父级 SplitPane
     */
    public void setAnchors(Pane left, SplitPane leftParent, 
                           Pane right, SplitPane rightParent, 
                           Pane bottom, SplitPane bottomParent) {
        this.leftAnchor = left;
        this.rightAnchor = right;
        this.bottomAnchor = bottom;
        
        this.leftAnchorParent = leftParent;
        this.rightAnchorParent = rightParent;
        this.bottomAnchorParent = bottomParent;
        
        // 订阅工具窗口切换事件，接收到事件后进行对应窗口状态的切换
        EventBusManager.subscribe(ToggleToolWindowEvent.class, this::onToggleToolWindow);
    }

    /**
     * 处理切换工具窗口事件。
     *
     * @param event 触发切换操作的事件对象
     */
    public void onToggleToolWindow(ToggleToolWindowEvent event) {
        toggleToolWindow(event.getToolWindowId());
    }

    /**
     * 注册新的工具窗口工厂。
     *
     * @param factory 用于创建具体工具窗口的工厂对象
     */
    public void registerToolWindow(ToolWindowFactory factory) {
        factories.put(factory.getId(), factory);
    }

    /**
     * 根据工具窗口 ID 获取对应的工具窗口实例。
     * 如果窗口还未被实例化，则调用其对应的工厂创建新实例。
     *
     * @param id 工具窗口的唯一标识符
     * @return 获取或创建后的 ToolWindow 实例
     */
    public ToolWindow getToolWindow(String id) {
        if (!windows.containsKey(id)) {
            ToolWindowFactory factory = factories.get(id);
            if (factory != null) {
                windows.put(id, factory.createToolWindow());
            }
        }
        return windows.get(id);
    }

    /**
     * 显示指定的工具窗口。
     * 如果同一锚点上有其它工具窗口显示，会将其隐藏。并调整所在的 SplitPane 比例。
     *
     * @param id 需要显示的工具窗口 ID
     */
    public void showToolWindow(String id) {
        ToolWindow window = getToolWindow(id);
        if (window == null) return;
        
        ToolWindowFactory factory = factories.get(id);
        Pane targetAnchor = getAnchorPane(factory.getAnchor());
        
        // 隐藏同一锚点上的其他窗口
        for (String otherId : new ArrayList<>(factories.keySet())) {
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
                
                SplitPane parent = getAnchorParent(factory.getAnchor());
                if (parent != null) {
                    if (!parent.getItems().contains(targetAnchor)) {
                        if (factory.getAnchor() == ToolWindowAnchor.LEFT) {
                            parent.getItems().add(0, targetAnchor);
                            parent.setDividerPositions(0.135);
                        } else {
                            parent.getItems().add(targetAnchor);
                            if (factory.getAnchor() == ToolWindowAnchor.RIGHT) {
                                parent.setDividerPositions(1.0);
                            } else if (factory.getAnchor() == ToolWindowAnchor.BOTTOM) {
                                parent.setDividerPositions(0.625);
                                Platform.runLater(() -> parent.setDividerPositions(0.625));
                            }
                        }
                    }
                }
                targetAnchor.setVisible(true);
                targetAnchor.setManaged(true);
                // 发布工具窗口状态改变的事件，通知其他组件窗口已打开
                EventBusManager.post(new ToolWindowStateChangedEvent(id, true));
            }
    }

    /**
     * 隐藏指定的工具窗口。
     * 将其组件从对应锚点中移除，并在锚点为空时隐藏锚点面板。
     *
     * @param id 需要隐藏的工具窗口 ID
     */
    public void hideToolWindow(String id) {
        ToolWindow window = getToolWindow(id);
        if (window == null) return;
        
        ToolWindowFactory factory = factories.get(id);
        Pane targetAnchor = getAnchorPane(factory.getAnchor());
        
        if (targetAnchor != null && targetAnchor.getChildren().contains(window.getComponent())) {
            targetAnchor.getChildren().remove(window.getComponent());
            window.onHide();
            if (targetAnchor.getChildren().isEmpty()) {
                SplitPane parent = getAnchorParent(factory.getAnchor());
                if (parent != null) {
                    parent.getItems().remove(targetAnchor);
                }
                targetAnchor.setVisible(false);
                targetAnchor.setManaged(false);
            }
            // 发布工具窗口状态改变的事件，通知其他组件窗口已关闭
            EventBusManager.post(new ToolWindowStateChangedEvent(id, false));
        }
    }
    
    /**
     * 检查给定的工具窗口是否正在显示。
     *
     * @param id 工具窗口的 ID
     * @return 如果窗口可见，则返回 true；否则返回 false
     */
    public boolean isVisible(String id) {
        ToolWindow window = windows.get(id);
        if (window == null) return false;
        ToolWindowFactory factory = factories.get(id);
        Pane targetAnchor = getAnchorPane(factory.getAnchor());
        return targetAnchor != null && targetAnchor.getChildren().contains(window.getComponent());
    }
    
    /**
     * 切换指定工具窗口的显示状态。
     * 隐藏当前可见的窗口，或显示当前隐藏的窗口。
     *
     * @param id 需要切换状态的工具窗口 ID
     */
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

    private SplitPane getAnchorParent(ToolWindowAnchor anchor) {
        switch (anchor) {
            case LEFT: return leftAnchorParent;
            case RIGHT: return rightAnchorParent;
            case BOTTOM: return bottomAnchorParent;
            default: return null;
        }
    }
}
