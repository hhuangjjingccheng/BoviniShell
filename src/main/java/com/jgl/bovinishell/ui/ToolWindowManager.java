package com.jgl.bovinishell.ui;

import com.jgl.bovinishell.config.AppConstants;
import com.jgl.bovinishell.core.EventBusManager;
import com.jgl.bovinishell.core.event.ToggleTerminalMaximizeEvent;
import com.jgl.bovinishell.core.event.ToggleToolWindowEvent;

import javax.swing.*;
import java.awt.*;
import java.util.HashMap;
import java.util.Map;
import java.util.function.BooleanSupplier;
import java.util.function.Supplier;

public class ToolWindowManager {
    private final JSplitPane mainSplit;
    private final JSplitPane horizSplit;
    private final JSplitPane verticalSplit;
    private final JPanel leftAnchor;
    private final JPanel rightAnchor;
    private final JPanel bottomAnchor;
    private MainWindow mainWindow;
    private final Map<String, JComponent> registeredWindows = new HashMap<>();
    private final Map<String, Supplier<JComponent>> lazyWindowSuppliers = new HashMap<>();
    private final Map<String, String> windowPositions = new HashMap<>();
    private final Map<String, ToolWindowAlias> windowAliases = new HashMap<>();
    private final Map<String, Integer> lastLeftPanelWidths = new HashMap<>();

    private record ToolWindowAlias(String targetId, Runnable onSelect, BooleanSupplier isSelected) {
    }
    private final Map<String, Integer> lastRightPanelWidths = new HashMap<>();
    private final Map<String, Integer> lastBottomPanelHeights = new HashMap<>();
    private String activeLeftWindow = null;
    private String activeRightWindow = null;
    private String activeBottomWindow = null;
    private String savedLeftWindow = null;
    private String savedRightWindow = null;
    private String savedBottomWindow = null;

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
        EventBusManager.subscribeWeak(this, ToggleToolWindowEvent.class, (self, event) -> {
            SwingUtilities.invokeLater(() -> self.toggleToolWindow(event.getToolWindowId()));
        });
        EventBusManager.subscribeWeak(this, ToggleTerminalMaximizeEvent.class, (self, event) -> {
            SwingUtilities.invokeLater(self::toggleMaximizeTerminalArea);
        });
        // Initially hide right and bottom to remove empty space and dividers
        hideRight();
        hideBottom();
    }

    public void setMainWindow(MainWindow mainWindow) {
        this.mainWindow = mainWindow;
    }

    public void registerToolWindow(String id, String position, JComponent component) {
        lazyWindowSuppliers.remove(id);
        registeredWindows.put(id, component);
        windowPositions.put(id, position);
    }

    /**
     * 按需懒加载注册工具窗口，首次展开时才在 EDT 构造重量级侧边面板，显著压缩首屏冷启动耗时。
     */
    public void registerLazyToolWindow(String id, String position, Supplier<JComponent> factory) {
        if (id == null || position == null || factory == null) {
            return;
        }
        registeredWindows.remove(id);
        lazyWindowSuppliers.put(id, factory);
        windowPositions.put(id, position);
    }

    private JComponent resolveToolWindow(String id) {
        JComponent comp = registeredWindows.get(id);
        if (comp != null) {
            return comp;
        }
        Supplier<JComponent> factory = lazyWindowSuppliers.remove(id);
        if (factory != null) {
            comp = factory.get();
            if (comp != null) {
                registeredWindows.put(id, comp);
            }
        }
        return comp;
    }

    /**
     * 为融合型多标签工具窗口注册向后兼容的旧 ID 别名路由（如 {@code Playbook} / {@code KnowledgeBase} -> {@code OpsHub}）。
     */
    public void registerToolWindowAlias(String aliasId, String targetId, Runnable onSelect, BooleanSupplier isSelected) {
        if (aliasId != null && targetId != null) {
            windowAliases.put(aliasId, new ToolWindowAlias(targetId, onSelect, isSelected));
        }
    }

    public void toggleToolWindow(String id) {
        ToolWindowAlias alias = windowAliases.get(id);
        if (alias != null) {
            String targetId = alias.targetId();
            String pos = windowPositions.get(targetId);
            boolean alreadyOpenOnSameTab = isToolWindowVisible(targetId, pos)
                    && (alias.isSelected() == null || alias.isSelected().getAsBoolean());
            if (alreadyOpenOnSameTab) {
                toggleToolWindow(targetId);
            } else {
                if (alias.onSelect() != null) {
                    alias.onSelect().run();
                }
                showByPosition(targetId, pos);
            }
            return;
        }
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

    private boolean isToolWindowVisible(String targetId, String pos) {
        if ("left".equalsIgnoreCase(pos)) {
            return targetId.equals(activeLeftWindow) && leftAnchor.isVisible();
        }
        if ("right".equalsIgnoreCase(pos)) {
            return targetId.equals(activeRightWindow) && rightAnchor.isVisible();
        }
        if ("bottom".equalsIgnoreCase(pos)) {
            return targetId.equals(activeBottomWindow) && bottomAnchor.isVisible();
        }
        return false;
    }

    private void showByPosition(String targetId, String pos) {
        if ("left".equalsIgnoreCase(pos)) {
            showLeft(targetId);
        } else if ("right".equalsIgnoreCase(pos)) {
            showRight(targetId);
        } else if ("bottom".equalsIgnoreCase(pos)) {
            showBottom(targetId);
        }
    }

    public void showLeft(String id) {
        JComponent comp = resolveToolWindow(id);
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
        ToolWindowAlias alias = windowAliases.get(id);
        if (alias != null) {
            if (alias.onSelect() != null) {
                alias.onSelect().run();
            }
            id = alias.targetId();
        }
        JComponent comp = resolveToolWindow(id);
        if (comp == null) return;
        if (activeRightWindow != null && !activeRightWindow.equals(id)) {
            rememberRightPanelWidth(activeRightWindow);
        }
        rightAnchor.removeAll();
        rightAnchor.add(comp, BorderLayout.CENTER);
        rightAnchor.setVisible(true);
        activeRightWindow = id;
        horizSplit.setDividerSize(4);
        int targetWidth = lastRightPanelWidths.getOrDefault(id, AppConstants.DEFAULT_RIGHT_PANEL_WIDTH);
        int totalWidth = horizSplit.getWidth();
        if (totalWidth > 0) {
            horizSplit.setDividerLocation(Math.max(0, totalWidth - targetWidth));
        } else {
            horizSplit.setDividerLocation(0.80);
        }
        horizSplit.revalidate();
        horizSplit.repaint();
    }

    public void hideRight() {
        if (activeRightWindow != null) {
            rememberRightPanelWidth(activeRightWindow);
        }
        rightAnchor.setVisible(false);
        activeRightWindow = null;
        horizSplit.setDividerSize(0);
        int totalWidth = horizSplit.getWidth();
        horizSplit.setDividerLocation(totalWidth);
        horizSplit.revalidate();
        horizSplit.repaint();
    }

    private void rememberRightPanelWidth(String windowId) {
        int totalWidth = horizSplit.getWidth();
        int dividerLoc = horizSplit.getDividerLocation();
        if (totalWidth > 0 && dividerLoc > 0 && dividerLoc < totalWidth) {
            int width = totalWidth - dividerLoc;
            if (width >= 160 && width <= totalWidth - 160) {
                lastRightPanelWidths.put(windowId, width);
            }
        }
    }

    public void showBottom(String id) {
        JComponent comp = resolveToolWindow(id);
        if (comp == null) return;
        if (activeBottomWindow != null && !activeBottomWindow.equals(id)) {
            rememberBottomPanelHeight(activeBottomWindow);
        }
        bottomAnchor.removeAll();
        bottomAnchor.add(comp, BorderLayout.CENTER);
        bottomAnchor.setVisible(true);
        activeBottomWindow = id;
        verticalSplit.setDividerSize(4);
        int targetHeight = lastBottomPanelHeights.getOrDefault(id, AppConstants.DEFAULT_BOTTOM_PANEL_HEIGHT);
        int totalHeight = verticalSplit.getHeight();
        if (totalHeight > 0) {
            int targetLoc = totalHeight - targetHeight;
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
        if (activeBottomWindow != null) {
            rememberBottomPanelHeight(activeBottomWindow);
        }
        bottomAnchor.setVisible(false);
        activeBottomWindow = null;
        verticalSplit.setDividerSize(0);
        int totalHeight = verticalSplit.getHeight();
        verticalSplit.setDividerLocation(totalHeight);
        verticalSplit.revalidate();
        verticalSplit.repaint();
    }

    private void rememberBottomPanelHeight(String windowId) {
        int totalHeight = verticalSplit.getHeight();
        int dividerLoc = verticalSplit.getDividerLocation();
        if (totalHeight > 0 && dividerLoc > 0 && dividerLoc < totalHeight) {
            int height = totalHeight - dividerLoc;
            if (height >= 100 && height <= totalHeight - 100) {
                lastBottomPanelHeights.put(windowId, height);
            }
        }
    }

    /**
     * 判断当前是否存在任意已展开的工具窗口（左侧、右侧或底部）。
     */
    public boolean hasAnyVisibleToolWindow() {
        return getActiveLeftWindow() != null
                || getActiveRightWindow() != null
                || getActiveBottomWindow() != null;
    }

    /**
     * 切换终端主工作区沉浸最大化模式（对标 IntelliJ IDEA 双击标签隐藏/恢复全部工具窗口）：
     * <ul>
     *   <li>若当前存在任意已展开的左/右/下工具窗口：记录快照并全部收起，使中间终端区最大化铺满工作区；</li>
     *   <li>若当前所有工具窗口均已收起：按上次快照恢复原展开的工具窗口与分栏尺寸。</li>
     * </ul>
     *
     * @return true 表示已进入沉浸最大化态（全部收起）；false 表示已恢复或保持收起态
     */
    public boolean toggleMaximizeTerminalArea() {
        if (hasAnyVisibleToolWindow()) {
            savedLeftWindow = getActiveLeftWindow();
            savedRightWindow = getActiveRightWindow();
            savedBottomWindow = getActiveBottomWindow();
            if (savedLeftWindow != null) {
                hideLeft();
            }
            if (savedRightWindow != null) {
                hideRight();
            }
            if (savedBottomWindow != null) {
                hideBottom();
            }
            return true;
        }
        if (savedLeftWindow != null || savedRightWindow != null || savedBottomWindow != null) {
            String leftToRestore = savedLeftWindow;
            String rightToRestore = savedRightWindow;
            String bottomToRestore = savedBottomWindow;
            if (bottomToRestore != null) {
                showBottom(bottomToRestore);
            }
            if (rightToRestore != null) {
                showRight(rightToRestore);
            }
            if (leftToRestore != null) {
                showLeft(leftToRestore);
            }
        }
        return false;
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
