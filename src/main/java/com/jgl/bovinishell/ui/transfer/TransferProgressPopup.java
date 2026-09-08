package com.jgl.bovinishell.ui.transfer;

import com.formdev.flatlaf.FlatClientProperties;
import com.jgl.bovinishell.config.AppIcons;
import com.jgl.bovinishell.config.I18nKeys;
import com.jgl.bovinishell.core.transfer.TransferManager;
import com.jgl.bovinishell.core.transfer.TransferTask;
import com.jgl.bovinishell.utils.FontUtils;
import com.jgl.bovinishell.utils.I18nUtils;
import com.jgl.bovinishell.utils.ScrollBarUtils;
import com.jgl.bovinishell.utils.ThemeUtils;

import javax.swing.*;
import javax.swing.border.EmptyBorder;
import java.awt.*;
import java.awt.event.*;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * 传输任务展开浮窗组件 (TransferProgressPopup)
 * <p>
 * 核心指标要求：
 * 1. 最多保留并显示 10 个任务；
 * 2. 任务数 <= 8 时视口自适应，不展示滚动条；
 * 3. 任务数 > 8 时（9~10个），视口固定 8 个条目高度并展示 IDEA 极简滚动条；
 * 4. 浮动圆角卡片质感，自动检测窗口外点击与 ESC 键关闭。
 */
public class TransferProgressPopup extends JWindow {
    private static final int POPUP_WIDTH = 380;
    private static final int HEADER_HEIGHT = 38;
    private static final int VISIBLE_ROW_THRESHOLD = 8;

    private final JComponent invoker;
    private JPanel contentCard;
    private JLabel titleLabel;
    private JLabel countBadgeLabel;
    private JButton clearCompletedBtn;
    private JButton closeBtn;
    private JPanel listContainer;
    private JScrollPane scrollPane;
    private JPanel emptyStatePanel;

    private final Map<String, TransferTaskRowPanel> rowPanelMap = new HashMap<>();
    private AWTEventListener globalClickListener;
    private ComponentListener ownerComponentListener;
    private TransferManager.TransferListener transferListener;

    public TransferProgressPopup(Window owner, JComponent invoker) {
        super(owner);
        this.invoker = invoker;
        setBackground(new Color(0, 0, 0, 0));
        setType(Type.POPUP);
        getRootPane().setOpaque(false);
        getRootPane().setBorder(null);
        if (getLayeredPane() != null) {
            getLayeredPane().setOpaque(false);
        }
        initComponents();
        initListeners();
    }

    private void initComponents() {
        contentCard = new JPanel(new BorderLayout()) {
            @Override
            protected void paintComponent(Graphics g) {
                Graphics2D g2 = (Graphics2D) g.create();
                try {
                    g2.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
                    int arc = ThemeUtils.getCardArc();
                    boolean isDark = ThemeUtils.isDark();
                    int w = getWidth();
                    int h = getHeight();

                    // 1. 绘制与主卡片完全一致的标准圆角表面
                    Color cardBg = ThemeUtils.getCardBackgroundColor();
                    g2.setColor(cardBg);
                    g2.fillRoundRect(0, 0, w, h, arc, arc);

                    // 2. 绘制与主卡片完全一致的精细边框
                    Color borderClr = isDark ? new Color(0x3C, 0x3F, 0x41) : new Color(0xD0, 0xD2, 0xD5);
                    g2.setColor(borderClr);
                    g2.drawRoundRect(0, 0, w - 1, h - 1, arc, arc);
                } finally {
                    g2.dispose();
                }
                super.paintComponent(g);
            }

            @Override
            protected void paintChildren(Graphics g) {
                Graphics2D g2 = (Graphics2D) g.create();
                try {
                    int w = getWidth();
                    int h = getHeight();
                    if (w > 0 && h > 0) {
                        g2.clip(ThemeUtils.createCardClip(w, h, ThemeUtils.getCardArc()));
                    }
                    super.paintChildren(g2);
                } finally {
                    g2.dispose();
                }
            }
        };
        contentCard.setOpaque(false);
        contentCard.setBorder(new EmptyBorder(4, 6, 6, 6));

        // 1. 顶部 Header 标题与操作栏
        JPanel headerPanel = new JPanel(new BorderLayout(6, 0));
        headerPanel.setOpaque(false);
        headerPanel.setPreferredSize(new Dimension(-1, HEADER_HEIGHT));
        headerPanel.setBorder(BorderFactory.createCompoundBorder(
                BorderFactory.createMatteBorder(0, 0, 1, 0, ThemeUtils.getHeaderSeparatorColor()),
                new EmptyBorder(0, 4, 4, 4)
        ));

        JPanel titleBox = new JPanel(new FlowLayout(FlowLayout.LEFT, 6, 4));
        titleBox.setOpaque(false);

        titleLabel = new JLabel(I18nUtils.getString(I18nKeys.SFTP_TRANSFER_TITLE));
        titleLabel.setIcon(AppIcons.TRANSMISSION.get(AppIcons.SIZE_SMALL, ThemeUtils.getInfoColor()));
        titleLabel.setFont(FontUtils.getUIFont(Font.BOLD, 12.5f));
        titleLabel.setForeground(UIManager.getColor("Label.foreground"));
        titleBox.add(titleLabel);

        countBadgeLabel = new JLabel();
        countBadgeLabel.setFont(FontUtils.getUIFont(Font.PLAIN, 11f));
        countBadgeLabel.setForeground(UIManager.getColor("Label.disabledForeground"));
        titleBox.add(countBadgeLabel);

        headerPanel.add(titleBox, BorderLayout.WEST);

        JPanel actionsBox = new JPanel(new FlowLayout(FlowLayout.RIGHT, 4, 4));
        actionsBox.setOpaque(false);

        clearCompletedBtn = new JButton(I18nUtils.getString(I18nKeys.SFTP_TRANSFER_CLEAR_COMPLETED));
        clearCompletedBtn.putClientProperty("JButton.buttonType", "toolBarButton");
        clearCompletedBtn.putClientProperty(FlatClientProperties.STYLE, "arc: 4; margin: 1,4,1,4;");
        clearCompletedBtn.setFocusable(false);
        clearCompletedBtn.setFont(FontUtils.getUIFont(Font.PLAIN, 11.5f));
        clearCompletedBtn.setForeground(ThemeUtils.getInfoColor());
        clearCompletedBtn.setCursor(Cursor.getPredefinedCursor(Cursor.HAND_CURSOR));
        clearCompletedBtn.addActionListener(e -> TransferManager.getInstance().clearCompleted());
        actionsBox.add(clearCompletedBtn);

        closeBtn = new JButton();
        closeBtn.setIcon(AppIcons.CLOSE_SMALL.get(AppIcons.SIZE_TINY, UIManager.getColor("Label.disabledForeground")));
        closeBtn.putClientProperty("JButton.buttonType", "toolBarButton");
        closeBtn.setFocusable(false);
        closeBtn.setPreferredSize(new Dimension(20, 20));
        closeBtn.setCursor(Cursor.getPredefinedCursor(Cursor.HAND_CURSOR));
        closeBtn.addActionListener(e -> hidePopup());
        actionsBox.add(closeBtn);

        headerPanel.add(actionsBox, BorderLayout.EAST);
        contentCard.add(headerPanel, BorderLayout.NORTH);

        // 2. 列表内容容器
        listContainer = new JPanel();
        listContainer.setLayout(new BoxLayout(listContainer, BoxLayout.Y_AXIS));
        listContainer.setOpaque(false);
        listContainer.setBorder(new EmptyBorder(4, 0, 4, 0));

        scrollPane = new JScrollPane(listContainer);
        scrollPane.setBorder(BorderFactory.createEmptyBorder());
        scrollPane.setOpaque(false);
        scrollPane.getViewport().setOpaque(false);
        scrollPane.setHorizontalScrollBarPolicy(JScrollPane.HORIZONTAL_SCROLLBAR_NEVER);
        scrollPane.setVerticalScrollBarPolicy(JScrollPane.VERTICAL_SCROLLBAR_AS_NEEDED);
        ScrollBarUtils.applyIdeaScrollBar(scrollPane);

        contentCard.add(scrollPane, BorderLayout.CENTER);

        // 3. 空状态占位视图
        emptyStatePanel = new JPanel(new GridBagLayout());
        emptyStatePanel.setOpaque(false);
        emptyStatePanel.setPreferredSize(new Dimension(POPUP_WIDTH, 80));
        JLabel emptyLabel = new JLabel(I18nUtils.getString(I18nKeys.SFTP_TRANSFER_EMPTY));
        emptyLabel.setFont(FontUtils.getUIFont(Font.PLAIN, 12f));
        emptyLabel.setForeground(UIManager.getColor("Label.disabledForeground"));
        emptyStatePanel.add(emptyLabel);

        setContentPane(contentCard);

        // 注册 ESC 键快捷关闭
        getRootPane().registerKeyboardAction(
                e -> hidePopup(),
                KeyStroke.getKeyStroke(KeyEvent.VK_ESCAPE, 0),
                JComponent.WHEN_IN_FOCUSED_WINDOW
        );
    }

    private void initListeners() {
        transferListener = new TransferManager.TransferListener() {
            @Override
            public void onTaskAdded(TransferTask task) {
                if (isVisible()) {
                    rebuildTaskList();
                }
            }

            @Override
            public void onTaskUpdated(TransferTask task) {
                if (isVisible()) {
                    TransferTaskRowPanel row = rowPanelMap.get(task.getId());
                    if (row != null) {
                        row.updateView();
                    } else {
                        rebuildTaskList();
                    }
                    updateHeaderStats();
                }
            }

            @Override
            public void onTaskRemoved(TransferTask task) {
                if (isVisible()) {
                    rebuildTaskList();
                }
            }

            @Override
            public void onOverallProgressChanged(TransferManager.OverallProgress progress) {
                if (isVisible()) {
                    updateHeaderStats();
                }
            }
        };
        TransferManager.getInstance().addListener(transferListener);

        // 点击浮窗与触发按钮之外的区域自动收起浮窗
        globalClickListener = event -> {
            if (event instanceof MouseEvent) {
                MouseEvent me = (MouseEvent) event;
                if (me.getID() == MouseEvent.MOUSE_PRESSED && isVisible()) {
                    Point p = me.getLocationOnScreen();
                    Component comp = me.getComponent();
                    if (comp != null && SwingUtilities.getWindowAncestor(comp) instanceof FolderTransferDetailDialog) {
                        return;
                    }
                    if (!getBounds().contains(p) && !isPointInInvoker(p)) {
                        hidePopup();
                    }
                }
            }
        };

        ownerComponentListener = new ComponentAdapter() {
            @Override
            public void componentMoved(ComponentEvent e) {
                if (isVisible()) {
                    updatePosition();
                }
            }

            @Override
            public void componentResized(ComponentEvent e) {
                if (isVisible()) {
                    updatePosition();
                }
            }
        };

        Window owner = getOwner();
        if (owner != null) {
            owner.addComponentListener(ownerComponentListener);
        }
    }

    private boolean isPointInInvoker(Point screenPoint) {
        if (invoker == null || !invoker.isShowing()) return false;
        Point invokerLoc = invoker.getLocationOnScreen();
        Rectangle invokerBounds = new Rectangle(invokerLoc.x, invokerLoc.y, invoker.getWidth(), invoker.getHeight());
        return invokerBounds.contains(screenPoint);
    }

    public void showPopup() {
        rebuildTaskList();
        updatePosition();
        setVisible(true);
        Toolkit.getDefaultToolkit().addAWTEventListener(globalClickListener, AWTEvent.MOUSE_EVENT_MASK);
    }

    public void hidePopup() {
        setVisible(false);
        try {
            Toolkit.getDefaultToolkit().removeAWTEventListener(globalClickListener);
        } catch (Exception ignored) {
        }
    }

    public void togglePopup() {
        if (isVisible()) {
            hidePopup();
        } else {
            showPopup();
        }
    }

    /**
     * 重建任务卡片列表并自适应高度
     */
    public void rebuildTaskList() {
        listContainer.removeAll();
        rowPanelMap.clear();

        List<TransferTask> tasks = TransferManager.getInstance().getTasks();
        int taskCount = tasks.size();

        if (taskCount == 0) {
            listContainer.add(emptyStatePanel);
            scrollPane.setVerticalScrollBarPolicy(JScrollPane.VERTICAL_SCROLLBAR_NEVER);
        } else {
            for (int i = 0; i < taskCount; i++) {
                TransferTask task = tasks.get(i);
                TransferTaskRowPanel row = new TransferTaskRowPanel(task, this);
                rowPanelMap.put(task.getId(), row);
                listContainer.add(row);
                if (i < taskCount - 1) {
                    listContainer.add(Box.createVerticalStrut(2));
                }
            }

            // 核心规范：<= 8 个条目时不出现滚动条；> 8 个条目展示滚动条
            if (taskCount > VISIBLE_ROW_THRESHOLD) {
                scrollPane.setVerticalScrollBarPolicy(JScrollPane.VERTICAL_SCROLLBAR_AS_NEEDED);
            } else {
                scrollPane.setVerticalScrollBarPolicy(JScrollPane.VERTICAL_SCROLLBAR_NEVER);
            }
        }

        updateHeaderStats();
        updatePopupSizeAndLayout();
    }

    private void updateHeaderStats() {
        TransferManager.OverallProgress overall = TransferManager.getInstance().calculateOverallProgress();
        if (overall.getRunningCount() > 0) {
            countBadgeLabel.setText("(" + overall.getRunningCount() + " 进行中 / 共 " + overall.getTotalCount() + " 项)");
        } else if (overall.getTotalCount() > 0) {
            countBadgeLabel.setText("(共 " + overall.getTotalCount() + " 项已就绪)");
        } else {
            countBadgeLabel.setText("");
        }
    }

    /**
     * 精准计算卡片高度（动态响应折叠与展开高度变化，上限锁定在 8 个标准条目视口高度）
     */
    public void updatePopupSizeAndLayout() {
        int count = rowPanelMap.size();
        int totalRowHeight = 0;
        for (TransferTaskRowPanel row : rowPanelMap.values()) {
            totalRowHeight += row.getPreferredSize().height + 2;
        }

        int listHeight;
        if (count == 0) {
            listHeight = 80;
            scrollPane.setVerticalScrollBarPolicy(JScrollPane.VERTICAL_SCROLLBAR_NEVER);
        } else {
            int maxHeight = (VISIBLE_ROW_THRESHOLD * TransferTaskRowPanel.ROW_HEIGHT) + ((VISIBLE_ROW_THRESHOLD - 1) * 2) + 8;
            listHeight = Math.min(totalRowHeight + 8, maxHeight);
            if (totalRowHeight + 8 > maxHeight) {
                scrollPane.setVerticalScrollBarPolicy(JScrollPane.VERTICAL_SCROLLBAR_AS_NEEDED);
            } else {
                scrollPane.setVerticalScrollBarPolicy(JScrollPane.VERTICAL_SCROLLBAR_NEVER);
            }
        }

        scrollPane.setPreferredSize(new Dimension(POPUP_WIDTH - 12, listHeight));
        int totalHeight = HEADER_HEIGHT + listHeight + 14;

        setSize(POPUP_WIDTH, totalHeight);
        try {
            if (!GraphicsEnvironment.isHeadless()) {
                setShape(new java.awt.geom.RoundRectangle2D.Float(0, 0, getWidth(), getHeight(), ThemeUtils.getCardArc(), ThemeUtils.getCardArc()));
            }
        } catch (Exception ignored) {
        }
        updatePosition();
        contentCard.revalidate();
        contentCard.repaint();
    }

    /**
     * 计算并对齐底栏红框按钮右侧上方弹出位置
     */
    private void updatePosition() {
        if (invoker == null || !invoker.isShowing()) return;
        Point loc = invoker.getLocationOnScreen();
        // invoker 的右边界在屏幕上的位置是 loc.x + invoker.getWidth()。
        // 由于 invoker (transferStatusBarWidget) 的右边缘设置在 cardRightX + 3 (使得内部 14px 图标右对齐至 cardRightX)，
        // 弹窗卡片的最右侧应与 SFTP / 工作区卡片严格对齐，因此减去 3px 偏移
        int x = loc.x + invoker.getWidth() - getWidth() - 3;
        int y = loc.y - getHeight() - 4;

        // 边界安全校验：防止超出屏幕左边界或顶边界
        Dimension screen = Toolkit.getDefaultToolkit().getScreenSize();
        x = Math.max(10, Math.min(x, screen.width - getWidth() - 10));
        y = Math.max(25, y);

        setLocation(x, y);
    }

    @Override
    public void dispose() {
        if (transferListener != null) {
            TransferManager.getInstance().removeListener(transferListener);
        }
        if (ownerComponentListener != null && getOwner() != null) {
            getOwner().removeComponentListener(ownerComponentListener);
        }
        try {
            Toolkit.getDefaultToolkit().removeAWTEventListener(globalClickListener);
        } catch (Exception ignored) {
        }
        super.dispose();
    }
}
