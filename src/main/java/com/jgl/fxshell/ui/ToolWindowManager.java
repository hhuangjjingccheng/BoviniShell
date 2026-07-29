package com.jgl.fxshell.ui;

import com.jgl.fxshell.core.EventBusManager;
import com.jgl.fxshell.core.event.ToggleToolWindowEvent;

import javax.swing.*;
import java.awt.*;
import java.util.HashMap;
import java.util.Map;

/**
 * 工具窗口管理器 (ToolWindowManager)
 * 负责管理左侧锚点 (ExplorerPanel)、右侧锚点 (Notification/SystemInfo) 与底部锚点 (CommandEditorPanel) 的展开、收起与动态切换
 */
public class ToolWindowManager {
    private final MainWindow mainWindow;
    private final JSplitPane mainHorizontalSplit; // 左右分割：[LeftAnchor | TerminalArea]
    private final JSplitPane verticalSplit;       // 上下分割：[UpperArea | BottomAnchor]

    private final JPanel leftAnchor;
    private final JPanel rightAnchor;
    private final JPanel bottomAnchor;

    private final Map<String, JComponent> registeredWindows = new HashMap<>();
    private final Map<String, String> windowPositions = new HashMap<>(); // "Explorer" -> "left", "CommandEditor" -> "bottom"

    private String activeLeftWindow = null;
    private String activeBottomWindow = null;

    public ToolWindowManager(MainWindow mainWindow, JSplitPane mainHorizontalSplit, JSplitPane verticalSplit,
                             JPanel leftAnchor, JPanel rightAnchor, JPanel bottomAnchor) {
        this.mainWindow = mainWindow;
        this.mainHorizontalSplit = mainHorizontalSplit;
        this.verticalSplit = verticalSplit;
        this.leftAnchor = leftAnchor;
        this.rightAnchor = rightAnchor;
        this.bottomAnchor = bottomAnchor;

        // 订阅工具窗口显隐切换事件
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

        mainHorizontalSplit.setDividerLocation(220);
        mainHorizontalSplit.revalidate();
        mainHorizontalSplit.repaint();
    }

    public void hideLeft() {
        leftAnchor.setVisible(false);
        activeLeftWindow = null;
        mainHorizontalSplit.setDividerLocation(0);
        mainHorizontalSplit.revalidate();
        mainHorizontalSplit.repaint();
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
            verticalSplit.setDividerLocation(totalHeight - 180);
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
