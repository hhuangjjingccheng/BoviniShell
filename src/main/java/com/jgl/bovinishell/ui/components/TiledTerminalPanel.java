package com.jgl.bovinishell.ui.components;

import com.jgl.bovinishell.config.AppIcons;
import com.jgl.bovinishell.model.TerminalTab;
import com.jgl.bovinishell.ui.SwingTerminalPanel;
import com.jgl.bovinishell.utils.FontUtils;
import com.jgl.bovinishell.utils.ThemeUtils;

import javax.swing.*;
import java.awt.*;
import java.awt.event.MouseEvent;
import java.util.ArrayList;
import java.util.List;
import java.util.Objects;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.function.Consumer;

/**
 * 多终端平铺网格容器 (TiledTerminalPanel)。
 * <p>
 * 采用与主窗口 JSplitPane 规范完全一致的极简纯色分割条 (dividerSize=4, style=plain, gripDotCount=0)，
 * 底色自然透出主窗口全局背景，形成整齐规整的独立悬浮卡片间隙：
 * <ul>
 *   <li>2 个标签：左右水平分屏 (1x2)，各占 50% 宽度</li>
 *   <li>3 个标签：顶部水平分屏 (50%/50%) + 底部水平分屏 (左侧卡片 50%，右侧透底空白格)，上下垂直分屏 (50%/50%)</li>
 *   <li>4 个标签：2 行 2 列 (2x2) 网格全对称分屏</li>
 *   <li>5~6 个标签：2 行 3 列 (2x3) 网格分屏</li>
 *   <li>7 个及以上：自适应行列数递归分屏</li>
 * </ul>
 */
public class TiledTerminalPanel extends JPanel {
    private static final int DRAG_THRESHOLD_PX = 4;
    private static final Color DRAG_ACCENT_COLOR = Color.decode("#3574F0");

    private final List<TerminalTileCard> tileCards = new CopyOnWriteArrayList<>();
    private final List<Component> gridCells = new ArrayList<>();
    private final List<SplitNode> splitNodes = new ArrayList<>();
    private Component rootSplitComponent = null;

    private Consumer<TerminalTab> tabSelectCallback;
    private Consumer<TerminalTab> tabCloseCallback;
    private Consumer<TerminalTab> tabReconnectCallback;
    private Consumer<List<TerminalTab>> tabOrderChangeCallback;
    private TerminalTab activeTab = null;

    private boolean userAdjustedDividers = false;
    private boolean updatingDividersProgrammatically = false;
    private int focusSyncSuppressDepth = 0;

    // 顶栏拖拽移动状态
    private TerminalTileCard dragCandidateCard = null;
    private Point dragStartPoint = null;
    private TerminalTileCard draggingCard = null;
    private int draggingSlotIndex = -1;
    private int hoverSlotIndex = -1;
    private Point dragCurrentPoint = null;

    private final TerminalTileCard.HeaderDragListener cardHeaderDragListener = new TerminalTileCard.HeaderDragListener() {
        @Override
        public void onDragStart(TerminalTileCard card, MouseEvent e) {
            resetDragState();
            if (gridCells.size() < 2 || card == null || e == null) {
                return;
            }
            dragCandidateCard = card;
            dragStartPoint = SwingUtilities.convertPoint(e.getComponent(), e.getPoint(), TiledTerminalPanel.this);
        }

        @Override
        public void onDragMove(TerminalTileCard card, MouseEvent e) {
            if (dragCandidateCard != card || dragStartPoint == null || gridCells.size() < 2 || e == null) {
                return;
            }
            Point pt = SwingUtilities.convertPoint(e.getComponent(), e.getPoint(), TiledTerminalPanel.this);
            if (draggingCard == null) {
                if (pt.distance(dragStartPoint) < DRAG_THRESHOLD_PX) {
                    return;
                }
                int slotIdx = gridCells.indexOf(card);
                if (slotIdx < 0) {
                    return;
                }
                draggingCard = card;
                draggingSlotIndex = slotIdx;
                if (card.getHeaderPanel() != null) {
                    card.getHeaderPanel().setCursor(Cursor.getPredefinedCursor(Cursor.MOVE_CURSOR));
                }
            }
            dragCurrentPoint = pt;
            hoverSlotIndex = findSlotIndexAt(pt);
            repaint();
        }

        @Override
        public void onDragEnd(TerminalTileCard card, MouseEvent e) {
            if (card != null && card.getHeaderPanel() != null) {
                card.getHeaderPanel().setCursor(Cursor.getPredefinedCursor(Cursor.HAND_CURSOR));
            }
            if (draggingCard == card && draggingSlotIndex >= 0 && e != null) {
                Point pt = SwingUtilities.convertPoint(e.getComponent(), e.getPoint(), TiledTerminalPanel.this);
                int targetSlot = findSlotIndexAt(pt);
                if (targetSlot < 0) {
                    targetSlot = hoverSlotIndex;
                }
                int fromSlot = draggingSlotIndex;
                resetDragState();
                if (targetSlot >= 0 && targetSlot != fromSlot) {
                    swapGridSlots(fromSlot, targetSlot);
                }
                repaint();
            } else {
                resetDragState();
            }
        }
    };

    private static class SplitNode {
        final JSplitPane splitPane;
        final double weight;

        SplitNode(JSplitPane splitPane, double weight) {
            this.splitPane = splitPane;
            this.weight = weight;
        }
    }

    public TiledTerminalPanel() {
        setLayout(new BorderLayout());
        setOpaque(false);
        setBorder(BorderFactory.createEmptyBorder(0, 0, 0, 0));
        setMinimumSize(new Dimension(0, 0));
    }

    public void setCallbacks(Consumer<TerminalTab> onSelect, Consumer<TerminalTab> onClose) {
        setCallbacks(onSelect, onClose, null);
    }

    public void setCallbacks(Consumer<TerminalTab> onSelect, Consumer<TerminalTab> onClose, Consumer<TerminalTab> onReconnect) {
        this.tabSelectCallback = onSelect;
        this.tabCloseCallback = onClose;
        this.tabReconnectCallback = onReconnect;
    }

    public void setTabOrderChangeCallback(Consumer<List<TerminalTab>> onOrderChanged) {
        this.tabOrderChangeCallback = onOrderChanged;
    }

    private void resetDragState() {
        dragCandidateCard = null;
        dragStartPoint = null;
        draggingCard = null;
        draggingSlotIndex = -1;
        hoverSlotIndex = -1;
        dragCurrentPoint = null;
    }

    /**
     * 判断当前是否处于容器重排、组件交换或拖拽移动保护窗口期（此期间屏蔽底层 AWT 组件层级变动触发的瞬态焦点转移）
     */
    public boolean isSuppressFocusSync() {
        return focusSyncSuppressDepth > 0 || draggingCard != null;
    }

    private void beginSuppressFocusSync() {
        focusSyncSuppressDepth++;
    }

    private void endSuppressFocusSyncAsync() {
        SwingUtilities.invokeLater(() -> {
            if (focusSyncSuppressDepth > 0) {
                focusSyncSuppressDepth--;
            }
        });
    }

    /**
     * 彻底清理并释放所有子卡片资源及分屏组件
     */
    public void clearCards() {
        beginSuppressFocusSync();
        try {
            resetDragState();
            List<TerminalTileCard> cardsToDispose = new ArrayList<>(tileCards);
            tileCards.clear();
            gridCells.clear();
            for (TerminalTileCard card : cardsToDispose) {
                if (card != null) {
                    card.dispose();
                }
            }
            splitNodes.clear();
            rootSplitComponent = null;
            removeAll();
            activeTab = null;
            userAdjustedDividers = false;
        } finally {
            endSuppressFocusSyncAsync();
        }
    }

    /**
     * 创建遵循主窗口 SplitPane 视觉规范的 JSplitPane 实例：
     * 纯色分割条 (dividerSize=4, style=plain, gripDotCount=0, opaque=false)，
     * 底色自然透出全局主背景。
     */
    private JSplitPane createSplitPane(int orientation, Component left, Component right, double weight) {
        JSplitPane split = new JSplitPane(orientation, left, right);
        split.setOpaque(false);
        split.setBorder(null);
        split.setDividerSize(4);
        split.setContinuousLayout(true);
        split.setResizeWeight(weight);
        // 内部网格分屏面板显式声明弹性最小尺寸，防止各层级尺寸向上累加锁死外层窗口分割条
        split.setMinimumSize(new Dimension(0, 0));
        split.putClientProperty("JSplitPane.style", "plain");
        split.putClientProperty("JSplitPane.gripDotCount", 0);
        split.putClientProperty("SplitPane.style", "plain");

        split.addPropertyChangeListener(JSplitPane.DIVIDER_LOCATION_PROPERTY, evt -> {
            if (!updatingDividersProgrammatically) {
                userAdjustedDividers = true;
            }
        });

        splitNodes.add(new SplitNode(split, weight));
        return split;
    }

    /**
     * 递归构建均匀等比的分屏结构
     */
    private Component buildLinearSplit(List<Component> items, int start, int end, int orientation) {
        if (start == end) {
            return items.get(start);
        }
        if (start + 1 == end) {
            return createSplitPane(orientation, items.get(start), items.get(end), 0.5);
        }
        int total = end - start + 1;
        double weight = 1.0 / total;
        Component right = buildLinearSplit(items, start + 1, end, orientation);
        return createSplitPane(orientation, items.get(start), right, weight);
    }

    /**
     * 重新装配并排版指定的所有活动标签页
     *
     * @param tabs               当前活动标签页集合
     * @param preferredActiveTab 优先激活的标签页（若为 null 则默认激活第一个）
     */
    public void arrangeTabs(List<TerminalTab> tabs, TerminalTab preferredActiveTab) {
        beginSuppressFocusSync();
        try {
            clearCards();

            if (tabs == null || tabs.isEmpty()) {
                revalidate();
                repaint();
                return;
            }

            List<TerminalTab> validTabs = tabs.stream().filter(Objects::nonNull).toList();
            if (validTabs.isEmpty()) {
                revalidate();
                repaint();
                return;
            }

            TerminalTab targetActive = (preferredActiveTab != null && validTabs.contains(preferredActiveTab))
                    ? preferredActiveTab
                    : validTabs.get(0);

            for (TerminalTab tab : validTabs) {
                TerminalTileCard card = new TerminalTileCard(
                        tab,
                        this::handleCardSelected,
                        () -> {
                            if (tabCloseCallback != null) {
                                tabCloseCallback.accept(tab);
                            }
                        },
                        () -> {
                            if (tabReconnectCallback != null) {
                                tabReconnectCallback.accept(tab);
                            }
                        }
                );
                card.setHeaderDragListener(cardHeaderDragListener);
                tileCards.add(card);
                if (tab == targetActive) {
                    card.setActive(true, false);
                    activeTab = tab;
                } else {
                    card.setActive(false, false);
                }
            }

            int n = validTabs.size();
            if (n == 1) {
                rootSplitComponent = tileCards.get(0);
                gridCells.add(rootSplitComponent);
                add(rootSplitComponent, BorderLayout.CENTER);
            } else {
                int rows;
                int cols;
                if (n == 2) {
                    rows = 1;
                    cols = 2;
                } else if (n == 3 || n == 4) {
                    rows = 2;
                    cols = 2;
                } else if (n <= 6) {
                    rows = 2;
                    cols = 3;
                } else {
                    cols = (int) Math.ceil(Math.sqrt(n));
                    rows = (int) Math.ceil((double) n / cols);
                }

                int totalCells = rows * cols;
                List<Component> allCells = new ArrayList<>(tileCards);
                for (int i = n; i < totalCells; i++) {
                    JPanel emptyCell = new JPanel();
                    emptyCell.setOpaque(false);
                    allCells.add(emptyCell);
                }
                gridCells.addAll(allCells);

                List<Component> rowComponents = new ArrayList<>();
                for (int r = 0; r < rows; r++) {
                    int start = r * cols;
                    int end = start + cols - 1;
                    Component rowComp = buildLinearSplit(allCells, start, end, JSplitPane.HORIZONTAL_SPLIT);
                    rowComponents.add(rowComp);
                }

                rootSplitComponent = buildLinearSplit(rowComponents, 0, rows - 1, JSplitPane.VERTICAL_SPLIT);
                add(rootSplitComponent, BorderLayout.CENTER);
            }

            revalidate();
            repaint();

            if (activeTab != null && activeTab.getTerminalPanel() != null) {
                activeTab.getTerminalPanel().requestFocusInTerminal();
            }
        } finally {
            endSuppressFocusSyncAsync();
        }
    }

    @Override
    public void doLayout() {
        super.doLayout();
        if (!userAdjustedDividers && getWidth() > 0 && getHeight() > 0 && rootSplitComponent != null) {
            try {
                updatingDividersProgrammatically = true;
                applyProportions(rootSplitComponent);
            } finally {
                updatingDividersProgrammatically = false;
            }
        }
    }

    private void applyProportions(Component comp) {
        if (comp instanceof JSplitPane) {
            JSplitPane sp = (JSplitPane) comp;
            for (SplitNode node : splitNodes) {
                if (node.splitPane == sp) {
                    sp.setDividerLocation(node.weight);
                    break;
                }
            }
            sp.doLayout();
            applyProportions(sp.getLeftComponent());
            applyProportions(sp.getRightComponent());
        }
    }

    private void handleCardSelected(TerminalTab tab) {
        if (tab == null) {
            return;
        }
        this.activeTab = tab;
        for (TerminalTileCard card : tileCards) {
            if (card != null) {
                card.setActive(card.getTab() == tab, false);
            }
        }
        if (tabSelectCallback != null) {
            tabSelectCallback.accept(tab);
        }
    }

    public void selectTab(TerminalTab tab) {
        if (tab == null) return;
        this.activeTab = tab;
        for (TerminalTileCard card : tileCards) {
            if (card != null) {
                card.setActive(card.getTab() == tab, false);
            }
        }
    }

    public TerminalTab getActiveTab() {
        return activeTab;
    }

    public SwingTerminalPanel getActiveTerminalPanel() {
        if (activeTab != null) {
            return activeTab.getTerminalPanel();
        }
        for (TerminalTileCard card : tileCards) {
            if (card != null && card.getTerminalPanel() != null) {
                return card.getTerminalPanel();
            }
        }
        return null;
    }

    public TerminalTileCard getActiveCard() {
        for (TerminalTileCard card : tileCards) {
            if (card != null && card.getTab() == activeTab) {
                return card;
            }
        }
        for (TerminalTileCard card : tileCards) {
            if (card != null) {
                return card;
            }
        }
        return null;
    }

    public List<TerminalTileCard> getTileCards() {
        return tileCards;
    }

    public List<Component> getGridCells() {
        return gridCells;
    }

    private Rectangle getSlotBoundsInPanel(Component cell) {
        if (cell == null || cell.getParent() == null || cell.getWidth() <= 0 || cell.getHeight() <= 0) {
            return null;
        }
        Point topLeft = SwingUtilities.convertPoint(cell, 0, 0, this);
        return new Rectangle(topLeft.x, topLeft.y, cell.getWidth(), cell.getHeight());
    }

    private int findSlotIndexAt(Point ptInPanel) {
        if (ptInPanel == null) {
            return -1;
        }
        for (int i = 0; i < gridCells.size(); i++) {
            Rectangle bounds = getSlotBoundsInPanel(gridCells.get(i));
            if (bounds != null && bounds.contains(ptInPanel)) {
                return i;
            }
        }
        return -1;
    }

    /**
     * 原地交换平铺网格中两个槽位 (slotA 与 slotB) 的卡片组件，
     * 完整保留 JSplitPane 分割比例与底层终端实例，避免销毁重建引发闪烁。
     */
    public boolean swapGridSlots(int slotA, int slotB) {
        if (slotA < 0 || slotA >= gridCells.size()
                || slotB < 0 || slotB >= gridCells.size()
                || slotA == slotB) {
            return false;
        }
        Component compA = gridCells.get(slotA);
        Component compB = gridCells.get(slotB);
        if (compA == null || compB == null || compA == compB) {
            return false;
        }
        Container parentA = compA.getParent();
        Container parentB = compB.getParent();
        if (!(parentA instanceof JSplitPane splitA) || !(parentB instanceof JSplitPane splitB)) {
            return false;
        }

        int[] savedLocations = new int[splitNodes.size()];
        for (int i = 0; i < splitNodes.size(); i++) {
            savedLocations[i] = splitNodes.get(i).splitPane.getDividerLocation();
        }

        boolean aIsLeft = (splitA.getLeftComponent() == compA);
        boolean bIsLeft = (splitB.getLeftComponent() == compB);

        beginSuppressFocusSync();
        try {
            try {
                updatingDividersProgrammatically = true;
                JPanel tempA = new JPanel();
                JPanel tempB = new JPanel();
                if (aIsLeft) {
                    splitA.setLeftComponent(tempA);
                } else {
                    splitA.setRightComponent(tempA);
                }
                if (bIsLeft) {
                    splitB.setLeftComponent(tempB);
                } else {
                    splitB.setRightComponent(tempB);
                }

                if (aIsLeft) {
                    splitA.setLeftComponent(compB);
                } else {
                    splitA.setRightComponent(compB);
                }
                if (bIsLeft) {
                    splitB.setLeftComponent(compA);
                } else {
                    splitB.setRightComponent(compA);
                }

                for (int i = 0; i < splitNodes.size(); i++) {
                    if (savedLocations[i] > 0) {
                        splitNodes.get(i).splitPane.setDividerLocation(savedLocations[i]);
                    }
                }
            } finally {
                updatingDividersProgrammatically = false;
            }

            gridCells.set(slotA, compB);
            gridCells.set(slotB, compA);

            tileCards.clear();
            for (Component cell : gridCells) {
                if (cell instanceof TerminalTileCard card) {
                    tileCards.add(card);
                }
            }

            if (tabOrderChangeCallback != null) {
                List<TerminalTab> newOrder = new ArrayList<>(tileCards.size());
                for (TerminalTileCard card : tileCards) {
                    if (card.getTab() != null) {
                        newOrder.add(card.getTab());
                    }
                }
                tabOrderChangeCallback.accept(newOrder);
            }

            if (compA instanceof TerminalTileCard movedCard && movedCard.getTab() != null) {
                handleCardSelected(movedCard.getTab());
                if (movedCard.getTerminalPanel() != null) {
                    movedCard.getTerminalPanel().requestFocusInTerminal();
                }
            }

            revalidate();
            doLayout();
            repaint();
            return true;
        } finally {
            endSuppressFocusSyncAsync();
        }
    }

    /**
     * 交换指定的两张终端平铺卡片位置
     */
    public boolean swapCards(TerminalTileCard cardA, TerminalTileCard cardB) {
        if (cardA == null || cardB == null || cardA == cardB) {
            return false;
        }
        int slotA = gridCells.indexOf(cardA);
        int slotB = gridCells.indexOf(cardB);
        return swapGridSlots(slotA, slotB);
    }

    @Override
    public void paint(Graphics g) {
        super.paint(g);
        if (draggingCard != null && dragCurrentPoint != null) {
            Graphics2D g2 = (Graphics2D) g.create();
            try {
                g2.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
                g2.setRenderingHint(RenderingHints.KEY_TEXT_ANTIALIASING, RenderingHints.VALUE_TEXT_ANTIALIAS_ON);

                // 1. 绘制源槽位半透虚化边框提示
                if (draggingSlotIndex >= 0 && draggingSlotIndex < gridCells.size()) {
                    Rectangle srcBounds = getSlotBoundsInPanel(gridCells.get(draggingSlotIndex));
                    if (srcBounds != null) {
                        g2.setColor(new Color(0x35, 0x74, 0xF0, 90));
                        Stroke oldStroke = g2.getStroke();
                        g2.setStroke(new BasicStroke(1.5f, BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND, 0, new float[]{5f, 4f}, 0));
                        g2.drawRoundRect(srcBounds.x + 1, srcBounds.y + 1, srcBounds.width - 3, srcBounds.height - 3, 10, 10);
                        g2.setStroke(oldStroke);
                    }
                }

                // 2. 绘制目标落点槽位高亮投影与蓝色光晕边框
                if (hoverSlotIndex >= 0 && hoverSlotIndex != draggingSlotIndex && hoverSlotIndex < gridCells.size()) {
                    Rectangle targetBounds = getSlotBoundsInPanel(gridCells.get(hoverSlotIndex));
                    if (targetBounds != null) {
                        g2.setColor(new Color(0x35, 0x74, 0xF0, 38));
                        g2.fillRoundRect(targetBounds.x, targetBounds.y, targetBounds.width, targetBounds.height, 10, 10);
                        g2.setColor(new Color(0x35, 0x74, 0xF0, 230));
                        Stroke oldStroke = g2.getStroke();
                        g2.setStroke(new BasicStroke(2.0f));
                        g2.drawRoundRect(targetBounds.x + 1, targetBounds.y + 1, targetBounds.width - 3, targetBounds.height - 3, 10, 10);
                        g2.setStroke(oldStroke);
                    }
                }

                // 3. 绘制跟随鼠标指针的悬浮 SSH 顶栏预览条 (Drag Ghost)
                int ghostW = Math.clamp(draggingCard.getWidth() > 0 ? draggingCard.getWidth() - 20 : 260, 180, 340);
                int ghostH = 26;
                int gx = Math.clamp(dragCurrentPoint.x - ghostW / 2, 4, Math.max(4, getWidth() - ghostW - 4));
                int gy = Math.clamp(dragCurrentPoint.y - ghostH / 2, 4, Math.max(4, getHeight() - ghostH - 4));

                boolean isDark = ThemeUtils.isDark();
                Color ghostBg = isDark ? new Color(0x1E, 0x22, 0x2B, 232) : new Color(0xFF, 0xFF, 0xFF, 238);
                g2.setColor(ghostBg);
                g2.fillRoundRect(gx, gy, ghostW, ghostH, 8, 8);

                g2.setColor(DRAG_ACCENT_COLOR);
                Stroke oldStroke = g2.getStroke();
                g2.setStroke(new BasicStroke(1.5f));
                g2.drawRoundRect(gx, gy, ghostW - 1, ghostH - 1, 8, 8);
                g2.setStroke(oldStroke);

                int textX = gx + 10;
                TerminalTab tab = draggingCard.getTab();
                int sessionIdx = tab != null ? tab.getSessionIndex() : 0;
                g2.setFont(FontUtils.getUIFont(Font.BOLD, 12f));
                FontMetrics fm = g2.getFontMetrics();
                int baselineY = gy + (ghostH - fm.getHeight()) / 2 + fm.getAscent();

                if (sessionIdx > 0) {
                    String idxStr = String.valueOf(sessionIdx);
                    g2.setColor(isDark ? Color.WHITE : new Color(0x1E, 0x1F, 0x22));
                    g2.drawString(idxStr, textX, baselineY);
                    textX += fm.stringWidth(idxStr) + 6;
                }

                Icon ubuntuIcon = AppIcons.UBUNTU.get(AppIcons.SIZE_TAB, DRAG_ACCENT_COLOR);
                if (ubuntuIcon != null) {
                    ubuntuIcon.paintIcon(this, g2, textX, gy + (ghostH - ubuntuIcon.getIconHeight()) / 2);
                    textX += ubuntuIcon.getIconWidth() + 6;
                }

                String title = tab != null && tab.getTitle() != null ? tab.getTitle() : "Terminal";
                g2.setColor(isDark ? Color.WHITE : new Color(0x1E, 0x1F, 0x22));
                g2.drawString(title, textX, baselineY);

                Icon closeIcon = AppIcons.CLOSE_ROUNDED.get(AppIcons.SIZE_BADGE);
                if (closeIcon != null) {
                    closeIcon.paintIcon(this, g2, gx + ghostW - closeIcon.getIconWidth() - 8, gy + (ghostH - closeIcon.getIconHeight()) / 2);
                }
            } finally {
                g2.dispose();
            }
        }
    }

    public List<JSplitPane> getSplitPanes() {
        List<JSplitPane> list = new ArrayList<>();
        for (SplitNode node : splitNodes) {
            list.add(node.splitPane);
        }
        return list;
    }

    public Component getRootSplitComponent() {
        return rootSplitComponent;
    }

    /**
     * 遍历广播更新所有终端卡片的连接状态指示灯
     */
    public void updateConnectionStatus() {
        for (TerminalTileCard card : tileCards) {
            if (card != null) {
                card.updateConnectionStatus();
            }
        }
    }
}
