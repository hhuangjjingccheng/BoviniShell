package com.jgl.bovinishell.ui.components;

import com.jgl.bovinishell.model.TerminalTab;
import com.jgl.bovinishell.ui.SwingTerminalPanel;

import javax.swing.*;
import java.awt.*;
import java.util.ArrayList;
import java.util.List;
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
    private final List<TerminalTileCard> tileCards = new ArrayList<>();
    private final List<SplitNode> splitNodes = new ArrayList<>();
    private Component rootSplitComponent = null;

    private Consumer<TerminalTab> tabSelectCallback;
    private Consumer<TerminalTab> tabCloseCallback;
    private Consumer<TerminalTab> tabReconnectCallback;
    private TerminalTab activeTab = null;

    private boolean userAdjustedDividers = false;
    private boolean updatingDividersProgrammatically = false;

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

    /**
     * 彻底清理并释放所有子卡片资源及分屏组件
     */
    public void clearCards() {
        List<TerminalTileCard> cardsToDispose = new ArrayList<>(tileCards);
        tileCards.clear();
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
        clearCards();

        if (tabs == null || tabs.isEmpty()) {
            revalidate();
            repaint();
            return;
        }

        TerminalTab targetActive = (preferredActiveTab != null && tabs.contains(preferredActiveTab))
                ? preferredActiveTab
                : tabs.get(0);

        for (TerminalTab tab : tabs) {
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
            tileCards.add(card);
            if (tab == targetActive) {
                card.setActive(true);
                activeTab = tab;
            } else {
                card.setActive(false);
            }
        }

        int n = tabs.size();
        if (n == 1) {
            rootSplitComponent = tileCards.get(0);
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
        this.activeTab = tab;
        for (TerminalTileCard card : tileCards) {
            card.setActive(card.getTab() == tab);
        }
        if (tabSelectCallback != null) {
            tabSelectCallback.accept(tab);
        }
    }

    public void selectTab(TerminalTab tab) {
        if (tab == null) return;
        this.activeTab = tab;
        for (TerminalTileCard card : tileCards) {
            card.setActive(card.getTab() == tab);
        }
    }

    public TerminalTab getActiveTab() {
        return activeTab;
    }

    public SwingTerminalPanel getActiveTerminalPanel() {
        if (activeTab != null) {
            return activeTab.getTerminalPanel();
        }
        if (!tileCards.isEmpty()) {
            return tileCards.get(0).getTerminalPanel();
        }
        return null;
    }

    public TerminalTileCard getActiveCard() {
        for (TerminalTileCard card : tileCards) {
            if (card.getTab() == activeTab) {
                return card;
            }
        }
        return !tileCards.isEmpty() ? tileCards.get(0) : null;
    }

    public List<TerminalTileCard> getTileCards() {
        return tileCards;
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
            card.updateConnectionStatus();
        }
    }
}
