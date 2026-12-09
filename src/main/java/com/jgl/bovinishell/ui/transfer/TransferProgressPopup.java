package com.jgl.bovinishell.ui.transfer;

import com.formdev.flatlaf.FlatClientProperties;
import com.jgl.bovinishell.config.AppIcons;
import com.jgl.bovinishell.config.I18nKeys;
import com.jgl.bovinishell.core.transfer.TransferManager;
import com.jgl.bovinishell.core.transfer.TransferTask;
import com.jgl.bovinishell.model.AreaType;
import com.jgl.bovinishell.ui.AreaWallpaperRenderer;
import com.jgl.bovinishell.ui.dialog.DialogWallpaperSupport;
import com.jgl.bovinishell.utils.FontUtils;
import com.jgl.bovinishell.utils.I18nUtils;
import com.jgl.bovinishell.utils.ScrollBarUtils;
import com.jgl.bovinishell.utils.ThemeUtils;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import javax.swing.*;
import javax.swing.border.EmptyBorder;
import java.awt.*;
import java.awt.event.*;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.awt.geom.RoundRectangle2D;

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
    private static final Logger log = LoggerFactory.getLogger(TransferProgressPopup.class);
    public enum Mode {
        UPLOAD,
        DOWNLOAD
    }

    private static final int POPUP_WIDTH = 380;
    private static final int HEADER_HEIGHT = 38;
    private static final int VISIBLE_ROW_THRESHOLD = 8;

    private final JComponent invoker;
    private Mode mode = Mode.UPLOAD;
    private JPanel contentCard;
    private JPanel headerPanel;
    private JLabel titleLabel;
    private JLabel countBadgeLabel;
    private JButton clearCompletedBtn;
    private TabCloseButton closeBtn;
    private JPanel listContainer;
    private JScrollPane scrollPane;
    private JPanel emptyStatePanel;
    private JLabel emptyLabel;

    private final Map<String, TransferTaskRowPanel> rowPanelMap = new HashMap<>();
    private AWTEventListener globalClickListener;
    private ComponentListener ownerComponentListener;
    private TransferManager.TransferListener transferListener;
    private final Runnable wallpaperChangeListener = this::repaint;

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
        AreaWallpaperRenderer.forArea(AreaType.FLOATING_POPOVER)
                .addChangeListener(wallpaperChangeListener);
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

                    // 绘制统一弹框卡片底色、弹框背景壁纸 (AreaType.DIALOG) 与精细圆角边框
                    DialogWallpaperSupport.paintPopupCardBackground(g2, w, h, arc, isDark);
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
        contentCard.setBorder(BorderFactory.createEmptyBorder(0, 0, 0, 0));

        // 1. 顶部 Header 标题与操作栏（全宽铺满，分割线紧贴卡片左右边缘）
        headerPanel = new JPanel(null) {
            @Override
            public void doLayout() {
                int w = getWidth();
                int h = getHeight();
                int contentH = h - 1; // 扣除底部 1px 分割线高度

                // 1. 右侧操作按钮区域：从右往左排布，并在 contentH 高度内严格垂直居中
                int rightX = w - 10;
                if (closeBtn != null && closeBtn.isVisible()) {
                    Dimension d = closeBtn.getPreferredSize();
                    int y = (contentH - d.height) / 2;
                    closeBtn.setBounds(rightX - d.width, y, d.width, d.height);
                    rightX -= d.width + 6;
                }
                if (clearCompletedBtn != null && clearCompletedBtn.isVisible()) {
                    Dimension d = clearCompletedBtn.getPreferredSize();
                    int y = (contentH - d.height) / 2;
                    clearCompletedBtn.setBounds(rightX - d.width, y, d.width, d.height);
                    rightX -= d.width + 6;
                }

                // 2. 左侧标题区域：从左往右排布，并在 contentH 高度内严格垂直居中
                int leftX = 14;
                if (titleLabel != null && titleLabel.isVisible()) {
                    Dimension d = titleLabel.getPreferredSize();
                    int maxW = Math.max(0, rightX - leftX);
                    int tw = Math.min(d.width, maxW);
                    int y = (contentH - d.height) / 2;
                    titleLabel.setBounds(leftX, y, tw, d.height);
                    leftX += tw + 6;
                }
                if (countBadgeLabel != null && countBadgeLabel.isVisible() && !countBadgeLabel.getText().isEmpty()) {
                    Dimension d = countBadgeLabel.getPreferredSize();
                    int maxW = Math.max(0, rightX - leftX);
                    int bw = Math.min(d.width, maxW);
                    int y = (contentH - d.height) / 2;
                    countBadgeLabel.setBounds(leftX, y, bw, d.height);
                }
            }

            @Override
            protected void paintComponent(Graphics g) {
                super.paintComponent(g);
                Graphics2D g2 = (Graphics2D) g.create();
                try {
                    // 灰色的分割线和左右紧贴：从 x = 0 到 x = getWidth() 完整贯穿无留白
                    g2.setColor(ThemeUtils.getHeaderSeparatorColor());
                    g2.fillRect(0, getHeight() - 1, getWidth(), 1);
                } finally {
                    g2.dispose();
                }
            }
        };
        headerPanel.setOpaque(false);
        headerPanel.setPreferredSize(new Dimension(POPUP_WIDTH, HEADER_HEIGHT));

        titleLabel = new JLabel(I18nUtils.getString(I18nKeys.SFTP_TRANSFER_UPLOAD_TITLE));
        titleLabel.setIcon(AppIcons.TRANSMISSION_UPLOAD.get(AppIcons.SIZE_MEDIUM, ThemeUtils.getInfoColor()));
        titleLabel.setFont(FontUtils.getUIFont(Font.BOLD, 12.5f));
        titleLabel.setForeground(UIManager.getColor("Label.foreground"));
        titleLabel.setVerticalAlignment(SwingConstants.CENTER);
        titleLabel.setVerticalTextPosition(SwingConstants.CENTER);
        titleLabel.setIconTextGap(6);
        headerPanel.add(titleLabel);

        countBadgeLabel = new JLabel();
        countBadgeLabel.setFont(FontUtils.getUIFont(Font.PLAIN, 11f));
        countBadgeLabel.setForeground(UIManager.getColor("Label.disabledForeground"));
        countBadgeLabel.setVerticalAlignment(SwingConstants.CENTER);
        headerPanel.add(countBadgeLabel);

        clearCompletedBtn = new JButton(I18nUtils.getString(I18nKeys.SFTP_TRANSFER_CLEAR_COMPLETED));
        clearCompletedBtn.putClientProperty("JButton.buttonType", "toolBarButton");
        clearCompletedBtn.putClientProperty(FlatClientProperties.STYLE, "arc: 4; margin: 1,4,1,4;");
        clearCompletedBtn.setFocusable(false);
        clearCompletedBtn.setFont(FontUtils.getUIFont(Font.PLAIN, 11.5f));
        clearCompletedBtn.setForeground(ThemeUtils.getInfoColor());
        clearCompletedBtn.setCursor(Cursor.getPredefinedCursor(Cursor.HAND_CURSOR));
        clearCompletedBtn.addActionListener(e -> {
            TransferTask.Type targetType = (mode == Mode.UPLOAD) ? TransferTask.Type.UPLOAD : TransferTask.Type.DOWNLOAD;
            TransferManager.getInstance().clearCompleted(targetType);
        });
        headerPanel.add(clearCompletedBtn);

        // 参考 SSH 终端标签关闭 UI 规范的圆角悬停关闭按钮
        closeBtn = new TabCloseButton(this::hidePopup);
        headerPanel.add(closeBtn);

        contentCard.add(headerPanel, BorderLayout.NORTH);

        // 2. 列表内容容器
        listContainer = new JPanel();
        listContainer.setLayout(new BoxLayout(listContainer, BoxLayout.Y_AXIS));
        listContainer.setOpaque(false);
        listContainer.setBorder(new EmptyBorder(4, 0, 4, 0));

        scrollPane = new JScrollPane(listContainer);
        scrollPane.setBorder(BorderFactory.createEmptyBorder(4, 6, 6, 6));
        scrollPane.setOpaque(false);
        scrollPane.getViewport().setOpaque(false);
        scrollPane.setHorizontalScrollBarPolicy(JScrollPane.HORIZONTAL_SCROLLBAR_NEVER);
        scrollPane.setVerticalScrollBarPolicy(JScrollPane.VERTICAL_SCROLLBAR_AS_NEEDED);
        ScrollBarUtils.applyIdeaScrollBar(scrollPane);

        contentCard.add(scrollPane, BorderLayout.CENTER);

        // 3. 空状态占位视图
        emptyStatePanel = new JPanel(new GridBagLayout());
        emptyStatePanel.setOpaque(false);
        emptyStatePanel.setPreferredSize(new Dimension(POPUP_WIDTH - 12, 80));
        emptyLabel = new JLabel(I18nUtils.getString(I18nKeys.SFTP_TRANSFER_UPLOAD_EMPTY));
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
        updateHeaderMode();
        rebuildTaskList();
        updatePosition();
        setVisible(true);
        Toolkit.getDefaultToolkit().addAWTEventListener(globalClickListener, AWTEvent.MOUSE_EVENT_MASK);
    }

    public void hidePopup() {
        setVisible(false);
        try {
            Toolkit.getDefaultToolkit().removeAWTEventListener(globalClickListener);
        } catch (Exception e) {
            log.trace("移除全局点击监听器异常: {}", e.getMessage());
        }
    }

    public void togglePopup() {
        if (isVisible()) {
            hidePopup();
        } else {
            showPopup();
        }
    }

    public Mode getMode() {
        return mode;
    }

    public void setMode(Mode mode) {
        this.mode = mode;
        updateHeaderMode();
        rebuildTaskList();
    }

    public void toggleMode(Mode targetMode) {
        if (isVisible()) {
            if (this.mode == targetMode) {
                hidePopup();
            } else {
                setMode(targetMode);
            }
        } else {
            this.mode = targetMode;
            showPopup();
        }
    }

    public void updateHeaderMode() {
        if (titleLabel != null) {
            if (mode == Mode.UPLOAD) {
                titleLabel.setText(I18nUtils.getString(I18nKeys.SFTP_TRANSFER_UPLOAD_TITLE));
                titleLabel.setIcon(AppIcons.TRANSMISSION_UPLOAD.get(AppIcons.SIZE_MEDIUM, ThemeUtils.getInfoColor()));
            } else {
                titleLabel.setText(I18nUtils.getString(I18nKeys.SFTP_TRANSFER_DOWNLOAD_TITLE));
                titleLabel.setIcon(AppIcons.TRANSMISSION.get(AppIcons.SIZE_MEDIUM, ThemeUtils.getInfoColor()));
            }
        }
        if (emptyLabel != null) {
            if (mode == Mode.UPLOAD) {
                emptyLabel.setText(I18nUtils.getString(I18nKeys.SFTP_TRANSFER_UPLOAD_EMPTY));
            } else {
                emptyLabel.setText(I18nUtils.getString(I18nKeys.SFTP_TRANSFER_DOWNLOAD_EMPTY));
            }
        }
        if (headerPanel != null) {
            headerPanel.revalidate();
            headerPanel.repaint();
        }
    }

    /**
     * 重建任务卡片列表并自适应高度（按当前模式分别展示“上传记录”或“下载记录”）
     */
    public void rebuildTaskList() {
        listContainer.removeAll();
        rowPanelMap.clear();

        List<TransferTask> allTasks = TransferManager.getInstance().getTasks();
        TransferTask.Type targetType = (mode == Mode.UPLOAD) ? TransferTask.Type.UPLOAD : TransferTask.Type.DOWNLOAD;
        List<TransferTask> tasks = new ArrayList<>();
        for (TransferTask t : allTasks) {
            if (t.getType() == targetType) {
                tasks.add(t);
            }
        }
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
        TransferTask.Type targetType = (mode == Mode.UPLOAD) ? TransferTask.Type.UPLOAD : TransferTask.Type.DOWNLOAD;
        List<TransferTask> tasks = TransferManager.getInstance().getTasks();
        int runningCount = 0;
        int totalCount = 0;
        for (TransferTask t : tasks) {
            if (t.getType() == targetType) {
                totalCount++;
                if (t.getStatus() == TransferTask.Status.RUNNING) {
                    runningCount++;
                }
            }
        }

        if (runningCount > 0) {
            countBadgeLabel.setText(I18nUtils.getString(I18nKeys.TRANSFER_UI_BADGE_RUNNING, runningCount, totalCount));
        } else if (totalCount > 0) {
            countBadgeLabel.setText(I18nUtils.getString(I18nKeys.TRANSFER_UI_BADGE_READY, totalCount));
        } else {
            countBadgeLabel.setText("");
        }
        if (headerPanel != null) {
            headerPanel.revalidate();
            headerPanel.repaint();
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

        scrollPane.setPreferredSize(new Dimension(POPUP_WIDTH, listHeight + 10));
        int totalHeight = HEADER_HEIGHT + listHeight + 10;

        setSize(POPUP_WIDTH, totalHeight);
        try {
            if (!GraphicsEnvironment.isHeadless()) {
                setShape(new RoundRectangle2D.Float(0, 0, getWidth(), getHeight(), ThemeUtils.getCardArc(), ThemeUtils.getCardArc()));
            }
        } catch (Exception e) {
            log.trace("设置浮窗圆角形状异常: {}", e.getMessage());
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
        // 由于 invoker (transferStatusBarWidget) 最右侧下载图标的正方形悬停阴影已严格对齐上方卡片右边界，
        // 弹窗卡片的最右侧同样以右边界贴合
        int x = loc.x + invoker.getWidth() - getWidth();
        int y = loc.y - getHeight() - 4;

        // 边界安全校验：防止超出屏幕左边界或顶边界
        Dimension screen = Toolkit.getDefaultToolkit().getScreenSize();
        x = Math.clamp(x, 10, Math.max(10, screen.width - getWidth() - 10));
        y = Math.max(25, y);

        setLocation(x, y);
    }

    public JPanel getHeaderPanel() {
        return headerPanel;
    }

    public JLabel getTitleLabel() {
        return titleLabel;
    }

    public TabCloseButton getCloseBtn() {
        return closeBtn;
    }

    /**
     * 优雅的卡片/标签关闭按钮 (参考 SSH 终端标签关闭 UI 规范)
     */
    public static class TabCloseButton extends JLabel {
        private boolean hovered = false;

        public TabCloseButton(Runnable onClick) {
            super(AppIcons.CLOSE_ROUNDED.get(AppIcons.SIZE_BADGE, UIManager.getColor("Label.disabledForeground")));
            setHorizontalAlignment(SwingConstants.CENTER);
            setVerticalAlignment(SwingConstants.CENTER);
            setPreferredSize(new Dimension(16, 16));
            setMinimumSize(new Dimension(16, 16));
            setMaximumSize(new Dimension(16, 16));
            setOpaque(false);
            setCursor(Cursor.getPredefinedCursor(Cursor.HAND_CURSOR));
            setToolTipText(I18nUtils.getString(I18nKeys.COMMON_CLOSE));

            addMouseListener(new MouseAdapter() {
                @Override
                public void mouseEntered(MouseEvent e) {
                    hovered = true;
                    setIcon(AppIcons.CLOSE_ROUNDED.get(AppIcons.SIZE_BADGE, UIManager.getColor("Label.foreground")));
                    repaint();
                }

                @Override
                public void mouseExited(MouseEvent e) {
                    hovered = false;
                    setIcon(AppIcons.CLOSE_ROUNDED.get(AppIcons.SIZE_BADGE, UIManager.getColor("Label.disabledForeground")));
                    repaint();
                }

                @Override
                public void mouseClicked(MouseEvent e) {
                    if (SwingUtilities.isLeftMouseButton(e) && onClick != null) {
                        onClick.run();
                    }
                }
            });
        }

        public boolean isHovered() {
            return hovered;
        }

        @Override
        protected void paintComponent(Graphics g) {
            if (hovered) {
                Graphics2D g2 = (Graphics2D) g.create();
                try {
                    g2.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
                    Color hoverBg = ThemeUtils.isDark()
                            ? new Color(255, 255, 255, 36)
                            : new Color(0, 0, 0, 24);
                    g2.setColor(hoverBg);
                    int size = Math.min(getWidth(), getHeight());
                    int x = (getWidth() - size) / 2;
                    int y = (getHeight() - size) / 2;
                    g2.fillRoundRect(x, y, size, size, 4, 4);
                } finally {
                    g2.dispose();
                }
            }
            super.paintComponent(g);
        }
    }

    @Override
    public void dispose() {
        AreaWallpaperRenderer.forArea(AreaType.FLOATING_POPOVER)
                .removeChangeListener(wallpaperChangeListener);
        AreaWallpaperRenderer.forArea(AreaType.DIALOG)
                .removeChangeListener(wallpaperChangeListener);
        if (transferListener != null) {
            TransferManager.getInstance().removeListener(transferListener);
        }
        if (ownerComponentListener != null && getOwner() != null) {
            getOwner().removeComponentListener(ownerComponentListener);
        }
        try {
            Toolkit.getDefaultToolkit().removeAWTEventListener(globalClickListener);
        } catch (Exception e) {
            log.trace("销毁浮窗移除全局点击监听器异常: {}", e.getMessage());
        }
        super.dispose();
    }
}
