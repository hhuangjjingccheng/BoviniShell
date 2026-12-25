package com.jgl.bovinishell.ui;
import com.jgl.bovinishell.config.I18nKeys;
import com.jgl.bovinishell.utils.I18nUtils;

import com.formdev.flatlaf.FlatClientProperties;
import com.jgl.bovinishell.config.AppIcons;
import com.jgl.bovinishell.core.AppContext;
import com.jgl.bovinishell.core.EventBusManager;
import com.jgl.bovinishell.core.event.NewNotificationEvent;
import com.jgl.bovinishell.model.AreaType;
import com.jgl.bovinishell.model.NotificationItem;
import com.jgl.bovinishell.repository.NotificationRepository;
import com.jgl.bovinishell.ui.components.RoundedCardPanel;
import com.jgl.bovinishell.utils.FontUtils;
import com.jgl.bovinishell.utils.ScrollBarUtils;
import com.jgl.bovinishell.utils.ThemeUtils;
import com.jgl.bovinishell.utils.ToastUtils;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import javax.swing.BorderFactory;
import javax.swing.Box;
import javax.swing.BoxLayout;
import javax.swing.Icon;
import javax.swing.JButton;
import javax.swing.JLabel;
import javax.swing.JMenuItem;
import javax.swing.JPanel;
import javax.swing.JPopupMenu;
import javax.swing.JScrollPane;
import javax.swing.JTextArea;
import javax.swing.ScrollPaneLayout;
import javax.swing.Scrollable;
import javax.swing.SwingConstants;
import javax.swing.SwingUtilities;
import javax.swing.UIManager;
import javax.swing.border.EmptyBorder;
import javax.swing.text.DefaultCaret;
import java.awt.BasicStroke;
import java.awt.BorderLayout;
import java.awt.Color;
import java.awt.Component;
import java.awt.Container;
import java.awt.Cursor;
import java.awt.Dimension;
import java.awt.Font;
import java.awt.Graphics;
import java.awt.Graphics2D;
import java.awt.Insets;
import java.awt.LayoutManager;
import java.awt.Rectangle;
import java.awt.RenderingHints;
import java.awt.Toolkit;
import java.awt.datatransfer.StringSelection;
import java.awt.event.ComponentAdapter;
import java.awt.event.ComponentEvent;
import java.awt.event.FocusAdapter;
import java.awt.event.FocusEvent;
import java.awt.event.MouseAdapter;
import java.awt.event.MouseEvent;
import java.awt.geom.RoundRectangle2D;
import java.beans.Beans;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

/**
 * 左侧通知面板 (NotificationPanel) - 采用纯正 IntelliJ IDEA 卡片流设计规范。
 * <p>
 * 完全适配 Eclipse WindowBuilder 可视化设计器。
 */
public class NotificationPanel extends RoundedCardPanel implements ThemeRefreshable {
    private static final Logger log = LoggerFactory.getLogger(NotificationPanel.class);
    private static final DateTimeFormatter TIME_FMT = DateTimeFormatter.ofPattern("yyyy/M/d HH:mm");

    private JLabel titleLabel;
    private JLabel timelineLabel;
    private JButton clearBtn;
    private JPanel listPanel;
    private JScrollPane scroll;
    private JPanel emptyPanel;
    private final List<NotificationItem> items = new ArrayList<>();
    private NotificationRepository repository;

    /**
     * @wbp.parser.constructor
     * 设计时无参构造函数（专供 Eclipse WindowBuilder 可视化设计器使用）
     */
    public NotificationPanel() {
        initComponents();
        initData();
        if (!Beans.isDesignTime()) {
            initEvents();
            AreaWallpaperRenderer.forArea(AreaType.SYSTEM_INFO).addChangeListener(this::repaint);
        }
    }

    @Override
    public void refreshTheme() {
        if (titleLabel != null) {
            titleLabel.setForeground(UIManager.getColor("Label.foreground"));
        }
        if (timelineLabel != null) {
            timelineLabel.setForeground(UIManager.getColor("Label.disabledForeground"));
        }
        if (clearBtn != null) {
            clearBtn.setForeground(ThemeUtils.getInfoColor());
        }
        repaint();
    }

    /**
     * 纯 UI 组件初始化（可由 Eclipse WindowBuilder 直接可视化拖拽维护）
     */
    private void initComponents() {
        setLayout(new BorderLayout());

        // 1. 顶部主标题条 ("通知")
        JPanel topHeader = new JPanel(new BorderLayout());
        topHeader.setOpaque(false);
        topHeader.setPreferredSize(new Dimension(-1, ThemeUtils.getHeaderHeight()));
        topHeader.setBorder(ThemeUtils.createHeaderBorder());

        titleLabel = new JLabel(I18nUtils.getString(I18nKeys.NOTIFICATION_TITLE));
        titleLabel.setForeground(UIManager.getColor("Label.foreground"));
        titleLabel.setFont(FontUtils.getUIFont(Font.BOLD, 12.5f));
        topHeader.add(titleLabel, BorderLayout.WEST);

        // 2. 下方副操作工具栏 (左侧: "时间轴", 右侧: "清除所有")
        JPanel subHeader = new JPanel(new BorderLayout());
        subHeader.setOpaque(false);
        subHeader.setPreferredSize(new Dimension(-1, 30));
        subHeader.setBorder(new EmptyBorder(6, 12, 6, 12));

        timelineLabel = new JLabel(I18nUtils.getString(I18nKeys.NOTIFICATION_TIMELINE));
        timelineLabel.setForeground(UIManager.getColor("Label.disabledForeground"));
        timelineLabel.setFont(FontUtils.getUIFont(Font.PLAIN, 12f));
        subHeader.add(timelineLabel, BorderLayout.WEST);

        clearBtn = new JButton(I18nUtils.getString(I18nKeys.NOTIFICATION_CLEAR_ALL));
        clearBtn.putClientProperty("JButton.buttonType", "toolBarButton");
        clearBtn.putClientProperty(FlatClientProperties.STYLE, "arc: 4; margin: 1,4,1,4;");
        clearBtn.setFocusable(false);
        clearBtn.setFont(FontUtils.getUIFont(Font.PLAIN, 12f));
        clearBtn.setForeground(ThemeUtils.getInfoColor());
        clearBtn.setCursor(Cursor.getPredefinedCursor(Cursor.HAND_CURSOR));
        subHeader.add(clearBtn, BorderLayout.EAST);

        // 组合顶部区域
        JPanel headerContainer = new JPanel();
        headerContainer.setLayout(new BoxLayout(headerContainer, BoxLayout.Y_AXIS));
        headerContainer.setOpaque(false);
        headerContainer.add(topHeader);
        headerContainer.add(subHeader);
        add(headerContainer, BorderLayout.NORTH);

        // 3. 通知卡片列表滚动容器
        listPanel = new ScrollableListPanel();
        listPanel.setLayout(new BoxLayout(listPanel, BoxLayout.Y_AXIS));
        listPanel.setOpaque(false);
        listPanel.setBorder(new EmptyBorder(2, 10, 10, 10));

        scroll = new JScrollPane(listPanel) {
            @Override
            public boolean isOptimizedDrawingEnabled() {
                return false;
            }

            @Override
            public void setLayout(LayoutManager layout) {
                super.setLayout(new OverlayScrollPaneLayout());
            }
        };
        scroll.setBorder(BorderFactory.createEmptyBorder());
        scroll.setHorizontalScrollBarPolicy(JScrollPane.HORIZONTAL_SCROLLBAR_NEVER);
        scroll.setLayout(new OverlayScrollPaneLayout());
        ScrollBarUtils.applyIdeaScrollBar(scroll);
        
        // 监听视口拉伸，动态重新排版自适应换行
        scroll.getViewport().addComponentListener(new ComponentAdapter() {
            @Override
            public void componentResized(ComponentEvent e) {
                listPanel.revalidate();
                listPanel.repaint();
            }
        });
        add(scroll, BorderLayout.CENTER);

        // 4. 初始化空状态视图
        emptyPanel = createEmptyPanel();
    }

    private NotificationRepository getRepository() {
        if (repository == null && !Beans.isDesignTime()) {
            try {
                repository = AppContext.getService(NotificationRepository.class);
            } catch (Throwable t) {
                log.trace("获取 NotificationRepository 异常: {}", t.getMessage());
            }
        }
        return repository;
    }

    /**
     * 初始化数据（从持久化仓储加载；若为空则展示“暂无通知”空状态；仅在 GUI 可视化设计器中注入占位演示数据）
     */
    private void initData() {
        if (Beans.isDesignTime()) {
            addNotificationInternal(new NotificationItem(I18nUtils.getString(I18nKeys.NOTIFICATION_DEMO_TITLE_1), I18nUtils.getString(I18nKeys.NOTIFICATION_DEMO_SUBTITLE_1), "2026/9/8 10:34", null, null, NotificationItem.NotificationType.INFO), false);
            addNotificationInternal(new NotificationItem(I18nUtils.getString(I18nKeys.NOTIFICATION_DEMO_TITLE_2), I18nUtils.getString(I18nKeys.NOTIFICATION_DEMO_SUBTITLE_2), "2026/9/8 10:31", null, null, NotificationItem.NotificationType.ERROR), false);
            return;
        }

        NotificationRepository repo = getRepository();
        if (repo != null) {
            List<NotificationItem> saved = repo.findAll();
            if (saved != null && !saved.isEmpty()) {
                if (listPanel.isAncestorOf(emptyPanel)) {
                    listPanel.remove(emptyPanel);
                }
                for (NotificationItem item : saved) {
                    if (item != null) {
                        normalizeTime(item);
                        items.add(item);
                    }
                }
                rebuildList();
                return;
            }
        }
        rebuildList();
    }

    /**
     * 运行时事件绑定
     */
    private void initEvents() {
        clearBtn.addActionListener(e -> clearAll());
        try {
            EventBusManager.subscribeWeak(this, NewNotificationEvent.class, event -> {
                SwingUtilities.invokeLater(() -> addNotification(event.getItem()));
            });
        } catch (Throwable t) {
            log.trace("订阅 NewNotificationEvent 异常: {}", t.getMessage());
        }
    }

    /**
     * 添加一条新通知并同步持久化
     *
     * @param item 通知数据模型
     */
    public void addNotification(NotificationItem item) {
        addNotificationInternal(item, true);
    }

    private void normalizeTime(NotificationItem item) {
        if (item == null) return;
        if (item.getTime() == null || item.getTime().isEmpty()) {
            item.setTime(LocalDateTime.now().format(TIME_FMT));
        } else if (!item.getTime().contains("/")) {
            // 将历史纯时间（如 15:53 或 15:53:20）转换为 yyyy/M/d HH:mm 格式
            String timeStr = item.getTime().trim();
            if (timeStr.contains(":")) {
                String[] parts = timeStr.split(":");
                if (parts.length >= 2) {
                    timeStr = parts[0] + ":" + parts[1];
                }
            }
            item.setTime(LocalDate.now().format(DateTimeFormatter.ofPattern("yyyy/M/d")) + " " + timeStr);
        }
    }

    private void addNotificationInternal(NotificationItem item, boolean persist) {
        if (item == null) return;
        normalizeTime(item);
        if (listPanel.isAncestorOf(emptyPanel)) {
            listPanel.remove(emptyPanel);
        }
        items.add(0, item);
        while (items.size() > 200) {
            items.remove(items.size() - 1);
        }
        rebuildList();

        if (persist) {
            NotificationRepository repo = getRepository();
            if (repo != null) {
                repo.add(item);
            }
        }
    }

    /**
     * 重建列表视图（添加卡片与卡片之间的均匀间隙，并在底部填充伸缩区防止卡片高度被拉伸）
     */
    private void rebuildList() {
        listPanel.removeAll();
        if (items.isEmpty()) {
            listPanel.add(emptyPanel);
        } else {
            for (int i = 0; i < items.size(); i++) {
                if (i > 0) {
                    listPanel.add(Box.createVerticalStrut(6));
                }
                listPanel.add(buildCard(items.get(i)));
            }
            // 关键：底部放置伸缩胶水，使所有卡片紧凑贴合顶部，不会被垂直拉大
            listPanel.add(Box.createVerticalGlue());
        }
        listPanel.revalidate();
        listPanel.repaint();
    }

    /**
     * 构建单条现代 IDEA 风格独立圆角浮动卡片
     */
    private JPanel buildCard(NotificationItem item) {
        NotificationCardPanel card = new NotificationCardPanel();
        card.setOpaque(false);
        card.setAlignmentX(Component.LEFT_ALIGNMENT);
        card.setBorder(new EmptyBorder(9, 10, 9, 10));

        MouseAdapter hoverSyncListener = new MouseAdapter() {
            @Override
            public void mouseEntered(MouseEvent e) {
                card.setHovered(true);
            }

            @Override
            public void mouseExited(MouseEvent e) {
                if (card.getMousePosition(true) == null) {
                    card.setHovered(false);
                }
            }
        };
        card.addMouseListener(hoverSyncListener);

        // 1. 左侧：IDEA 风格实心圆形语义状态图标 (16x16)
        Icon statusIcon = createStatusIcon(item);
        JLabel iconLabel = new JLabel(statusIcon);
        iconLabel.setVerticalAlignment(SwingConstants.TOP);
        iconLabel.setBorder(new EmptyBorder(2, 0, 0, 0));
        iconLabel.addMouseListener(hoverSyncListener);
        card.add(iconLabel, BorderLayout.WEST);

        // 2. 中间：通知主体内容 (占据卡片右侧全部可用宽度)
        JPanel content = new JPanel();
        content.setLayout(new BoxLayout(content, BoxLayout.Y_AXIS));
        content.setOpaque(false);
        content.setAlignmentX(Component.LEFT_ALIGNMENT);

        // 标题与时间行 (标题在左，时间戳靠最右，时间戳仅占用第一行，不向下挤压正文宽度)
        JPanel titleRow = new JPanel(new BorderLayout(6, 0)) {
            @Override
            public Dimension getMaximumSize() {
                Dimension pref = getPreferredSize();
                return new Dimension(Integer.MAX_VALUE, pref.height);
            }
        };
        titleRow.setOpaque(false);
        titleRow.setAlignmentX(Component.LEFT_ALIGNMENT);

        // 主信息标题 (IDEA 采用蓝色强调色显示通知操作与核心状态，支持划词选中与复制)
        String mainText = item.getTitle() != null ? item.getTitle() : "";
        WrappingTextArea titleArea = new WrappingTextArea(mainText);
        titleArea.setAlignmentX(Component.LEFT_ALIGNMENT);
        titleArea.setForeground(ThemeUtils.getInfoColor());
        titleArea.setFont(FontUtils.getUIFont(Font.PLAIN, 12f));
        titleArea.addMouseListener(hoverSyncListener);
        installCopyContextMenu(titleArea, item);
        titleRow.add(titleArea, BorderLayout.CENTER);

        // 时间戳 (HH:mm) - 仅在标题行靠右展示
        if (item.getTime() != null && !item.getTime().isEmpty()) {
            JLabel timeLbl = new JLabel(item.getTime());
            timeLbl.setForeground(UIManager.getColor("Label.disabledForeground"));
            timeLbl.setFont(FontUtils.getUIFont(Font.PLAIN, 11f));
            timeLbl.setVerticalAlignment(SwingConstants.TOP);
            timeLbl.setBorder(new EmptyBorder(1, 4, 0, 0));
            timeLbl.addMouseListener(hoverSyncListener);
            titleRow.add(timeLbl, BorderLayout.EAST);
        }
        content.add(titleRow);

        // 详细描述内容 (次级文本颜色，自适应卡片右侧全宽自动换行，支持划词选中与复制)
        if (item.getSubtitle() != null && !item.getSubtitle().isEmpty()) {
            content.add(Box.createVerticalStrut(3));
            WrappingTextArea subArea = new WrappingTextArea(item.getSubtitle());
            subArea.setAlignmentX(Component.LEFT_ALIGNMENT);
            Color subColor = ThemeUtils.isDark() ? new Color(0xAA, 0xAC, 0xB3) : new Color(0x60, 0x63, 0x68);
            subArea.setForeground(subColor);
            subArea.setFont(FontUtils.getUIFont(Font.PLAIN, 11.5f));
            subArea.addMouseListener(hoverSyncListener);
            installCopyContextMenu(subArea, item);
            content.add(subArea);
        }

        // 附加操作按钮 (若存在)
        if (item.getActionText() != null && !item.getActionText().isEmpty()) {
            content.add(Box.createVerticalStrut(4));
            JButton actionBtn = new JButton(item.getActionText());
            actionBtn.setAlignmentX(Component.LEFT_ALIGNMENT);
            actionBtn.putClientProperty("JButton.buttonType", "toolBarButton");
            actionBtn.setFont(FontUtils.getUIFont(Font.PLAIN, 11f));
            actionBtn.setForeground(ThemeUtils.getInfoColor());
            actionBtn.setCursor(Cursor.getPredefinedCursor(Cursor.HAND_CURSOR));
            actionBtn.addMouseListener(hoverSyncListener);
            if (item.getAction() != null) {
                actionBtn.addActionListener(e -> item.getAction().run());
            }
            content.add(actionBtn);
        }

        installCardCopyContextMenu(card, item);
        card.add(content, BorderLayout.CENTER);
        return card;
    }

    private void installCopyContextMenu(WrappingTextArea textArea, NotificationItem item) {
        JPopupMenu popup = new JPopupMenu();

        JMenuItem copyItem = new JMenuItem(I18nUtils.getString(I18nKeys.SYSINFO_COPY));
        copyItem.setIcon(AppIcons.FILE.get(AppIcons.SIZE_SMALL));
        copyItem.addActionListener(e -> {
            String selected = textArea.getSelectedText();
            String toCopy = (selected != null && !selected.isEmpty()) ? selected : formatNotificationCopyText(item);
            copyTextToClipboard(toCopy);
        });
        popup.add(copyItem);

        JMenuItem selectAllItem = new JMenuItem(I18nUtils.getString(I18nKeys.IMPORT_EXPORT_BTN_SELECT_ALL));
        selectAllItem.addActionListener(e -> {
            textArea.requestFocusInWindow();
            textArea.selectAll();
        });
        popup.add(selectAllItem);

        textArea.setComponentPopupMenu(popup);
    }

    private void installCardCopyContextMenu(JPanel card, NotificationItem item) {
        JPopupMenu popup = new JPopupMenu();
        JMenuItem copyItem = new JMenuItem(I18nUtils.getString(I18nKeys.SYSINFO_COPY));
        copyItem.setIcon(AppIcons.FILE.get(AppIcons.SIZE_SMALL));
        copyItem.addActionListener(e -> copyTextToClipboard(formatNotificationCopyText(item)));
        popup.add(copyItem);
        card.setComponentPopupMenu(popup);
    }

    static String formatNotificationCopyText(NotificationItem item) {
        if (item == null) {
            return "";
        }
        String title = item.getTitle() != null ? item.getTitle().trim() : "";
        String subtitle = item.getSubtitle() != null ? item.getSubtitle().trim() : "";
        if (!title.isEmpty() && !subtitle.isEmpty()) {
            return title + "\n" + subtitle;
        }
        return !subtitle.isEmpty() ? subtitle : title;
    }

    private void copyTextToClipboard(String text) {
        if (text == null || text.isEmpty()) {
            return;
        }
        try {
            Toolkit.getDefaultToolkit().getSystemClipboard().setContents(new StringSelection(text), null);
            ToastUtils.showToast(this, I18nUtils.getString(I18nKeys.KEYMANAGER_MSG_COPIED));
        } catch (Exception ex) {
            log.warn("复制通知内容到剪贴板失败: {}", ex.getMessage());
        }
    }

    private static final class NotificationCardPanel extends JPanel {
        private boolean hovered;

        private NotificationCardPanel() {
            super(new BorderLayout(8, 0));
        }

        private void setHovered(boolean hovered) {
            if (this.hovered != hovered) {
                this.hovered = hovered;
                repaint();
            }
        }

        @Override
        public Dimension getMaximumSize() {
            Dimension pref = getPreferredSize();
            return new Dimension(Integer.MAX_VALUE, pref.height);
        }

        @Override
        protected void paintComponent(Graphics g) {
            Graphics2D g2 = (Graphics2D) g.create();
            try {
                g2.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
                Color bg = hovered
                        ? (ThemeUtils.isDark() ? new Color(255, 255, 255, 26) : new Color(0, 0, 0, 16))
                        : (ThemeUtils.isDark() ? new Color(255, 255, 255, 14) : new Color(0, 0, 0, 8));
                g2.setColor(bg);
                g2.fill(new RoundRectangle2D.Float(0, 0, getWidth(), getHeight(), 8, 8));
            } finally {
                g2.dispose();
            }
            super.paintComponent(g);
        }
    }

    /**
     * 强制视口宽度 100% 同步的滚动面板容器 (ScrollableListPanel)
     */
    private static class ScrollableListPanel extends JPanel implements Scrollable {
        public ScrollableListPanel() {
            super();
        }

        @Override
        public Dimension getPreferredScrollableViewportSize() {
            return getPreferredSize();
        }

        @Override
        public int getScrollableUnitIncrement(Rectangle visibleRect, int orientation, int direction) {
            return 16;
        }

        @Override
        public int getScrollableBlockIncrement(Rectangle visibleRect, int orientation, int direction) {
            return 64;
        }

        @Override
        public boolean getScrollableTracksViewportWidth() {
            return true; // 关键：强制跟随 JScrollPane 视口宽度，支持实时拖拽拉伸自适应
        }

        @Override
        public boolean getScrollableTracksViewportHeight() {
            return false;
        }
    }

    /**
     * 自适应动态折行文本组件 (WrappingTextArea)
     * 在任何宽度变化（拖拽、拉伸）下均能精准自动换行并计算高度。
     */
    private static class WrappingTextArea extends JTextArea {
        public WrappingTextArea(String text) {
            super(text);
            setLineWrap(true);
            setWrapStyleWord(true);
            setEditable(false);
            setFocusable(true);
            setOpaque(false);
            setMargin(new Insets(0, 0, 0, 0));
            setBorder(BorderFactory.createEmptyBorder());
            setCursor(Cursor.getPredefinedCursor(Cursor.TEXT_CURSOR));
            setCaretColor(new Color(0, 0, 0, 0));
            if (getCaret() instanceof DefaultCaret caret) {
                caret.setUpdatePolicy(DefaultCaret.NEVER_UPDATE);
            }
            addFocusListener(new FocusAdapter() {
                @Override
                public void focusLost(FocusEvent e) {
                    if (e.isTemporary()) {
                        return;
                    }
                    Component opposite = e.getOppositeComponent();
                    if (opposite != null && SwingUtilities.getAncestorOfClass(JPopupMenu.class, opposite) != null) {
                        return;
                    }
                    if (getSelectionStart() != getSelectionEnd()) {
                        setCaretPosition(getCaretPosition());
                    }
                }
            });
        }

        @Override
        public Dimension getPreferredSize() {
            Dimension d = super.getPreferredSize();
            int w = getTargetWidth();
            if (w > 0) {
                setSize(w, Short.MAX_VALUE);
                return super.getPreferredSize();
            }
            return d;
        }

        @Override
        public Dimension getMaximumSize() {
            Dimension pref = getPreferredSize();
            return new Dimension(Integer.MAX_VALUE, pref.height);
        }

        private int getTargetWidth() {
            if (getWidth() > 0) {
                return getWidth();
            }
            Container p = getParent();
            if (p != null && p.getWidth() > 0) {
                if (p.getLayout() instanceof BorderLayout) {
                    // 若在 BorderLayout.CENTER 中，需扣除 EAST/WEST 宽度
                    BorderLayout bl = (BorderLayout) p.getLayout();
                    Component east = bl.getLayoutComponent(BorderLayout.EAST);
                    int eastW = (east != null && east.isVisible()) ? east.getPreferredSize().width + bl.getHgap() : 0;
                    Component west = bl.getLayoutComponent(BorderLayout.WEST);
                    int westW = (west != null && west.isVisible()) ? west.getPreferredSize().width + bl.getHgap() : 0;
                    return Math.max(50, p.getWidth() - eastW - westW);
                }
                return p.getWidth();
            }
            // 回溯寻找有确定宽度的祖先容器（例如 card, listPanel 或 JViewport）估算可用宽度
            Container ancestor = p;
            while (ancestor != null) {
                if (ancestor.getWidth() > 0) {
                    int w = ancestor.getWidth();
                    if (ancestor instanceof ScrollableListPanel) {
                        w -= 20; // listPanel 左右内边距
                    }
                    w -= 44; // card 左右内边距(20) + 图标与间距(24)
                    if (p != null && p.getLayout() instanceof BorderLayout) {
                        BorderLayout bl = (BorderLayout) p.getLayout();
                        Component east = bl.getLayoutComponent(BorderLayout.EAST);
                        int eastW = (east != null && east.isVisible()) ? east.getPreferredSize().width + bl.getHgap() : 0;
                        w -= eastW;
                    }
                    return Math.max(50, w);
                }
                ancestor = ancestor.getParent();
            }
            return -1;
        }
    }

    /**
     * 根据通知类型创建 IDEA 标准圆形状态图标
     */
    private Icon createStatusIcon(NotificationItem item) {
        NotificationItem.NotificationType type = item.getType();
        if (type == NotificationItem.NotificationType.ERROR) {
            return new CircularStatusIcon(CircularStatusIcon.StatusType.ERROR);
        }
        if (type == NotificationItem.NotificationType.WARNING) {
            return new CircularStatusIcon(CircularStatusIcon.StatusType.WARNING);
        }
        if (type == NotificationItem.NotificationType.SUCCESS) {
            return new CircularStatusIcon(CircularStatusIcon.StatusType.SUCCESS);
        }

        String titleLower = (item.getTitle() != null ? item.getTitle() : "").toLowerCase();
        String subLower = (item.getSubtitle() != null ? item.getSubtitle() : "").toLowerCase();
        CircularStatusIcon.StatusType statusType;
        if (titleLower.contains("fail") || titleLower.contains("error") || titleLower.contains("disconnect")
                || subLower.contains("error") || subLower.contains("disconnect")
                || titleLower.contains("失败") || titleLower.contains("断开")
                || subLower.contains("失败") || subLower.contains("断开")) {
            statusType = CircularStatusIcon.StatusType.ERROR;
        } else if (titleLower.contains("warn") || subLower.contains("warn")
                || titleLower.contains("警告") || subLower.contains("警告")) {
            statusType = CircularStatusIcon.StatusType.WARNING;
        } else if (titleLower.contains("success") || subLower.contains("success")
                || titleLower.contains("成功") || subLower.contains("完成")) {
            statusType = CircularStatusIcon.StatusType.SUCCESS;
        } else {
            statusType = CircularStatusIcon.StatusType.INFO;
        }
        return new CircularStatusIcon(statusType);
    }

    /**
     * 创建无新通知时的优雅空状态视图
     */
    private JPanel createEmptyPanel() {
        JPanel p = new JPanel();
        p.setLayout(new BoxLayout(p, BoxLayout.Y_AXIS));
        p.setOpaque(false);
        p.setBorder(new EmptyBorder(40, 16, 16, 16));

        JLabel emptyIcon = new JLabel(AppIcons.NOTICE_ACTIVE.get(AppIcons.SIZE_LARGE, UIManager.getColor("Label.disabledForeground")));
        emptyIcon.setAlignmentX(Component.CENTER_ALIGNMENT);
        p.add(emptyIcon);
        p.add(Box.createVerticalStrut(10));

        JLabel emptyLbl = new JLabel(I18nUtils.getString(I18nKeys.NOTIFICATION_EMPTY));
        emptyLbl.setFont(FontUtils.getUIFont(Font.PLAIN, 12f));
        emptyLbl.setForeground(UIManager.getColor("Label.disabledForeground"));
        emptyLbl.setAlignmentX(Component.CENTER_ALIGNMENT);
        p.add(emptyLbl);

        return p;
    }

    /**
     * 清空所有通知并展示空状态，同时彻底清空/删除 JSON 文件中保存的数据
     */
    public void clearAll() {
        items.clear();
        rebuildList();
        NotificationRepository repo = getRepository();
        if (repo != null) {
            repo.clearAll();
        }
    }

    /**
     * 获取当前内存中通知列表视图
     */
    public List<NotificationItem> getItems() {
        return Collections.unmodifiableList(items);
    }

    /**
     * IDEA 规范圆形状态图标 (CircularStatusIcon)
     */
    private static class CircularStatusIcon implements Icon {
        public enum StatusType {
            INFO, SUCCESS, WARNING, ERROR
        }

        private final StatusType status;
        private final int size = 16;

        public CircularStatusIcon(StatusType status) {
            this.status = status;
        }

        @Override
        public void paintIcon(Component c, Graphics g, int x, int y) {
            Graphics2D g2 = (Graphics2D) g.create();
            try {
                g2.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
                g2.setRenderingHint(RenderingHints.KEY_TEXT_ANTIALIASING, RenderingHints.VALUE_TEXT_ANTIALIAS_ON);

                Color circleColor;
                switch (status) {
                    case ERROR -> circleColor = ThemeUtils.getDangerColor();
                    case WARNING -> circleColor = ThemeUtils.getWarningColor();
                    case SUCCESS -> circleColor = ThemeUtils.getSuccessColor();
                    default -> circleColor = ThemeUtils.getInfoColor();
                }

                // 1. 绘制实心圆形背景 (15x15)
                g2.setColor(circleColor);
                g2.fillOval(x + 1, y + 1, 14, 14);

                // 2. 绘制白色中心符号
                g2.setColor(Color.WHITE);
                switch (status) {
                    case INFO -> {
                        // 绘制标准 "i"
                        g2.fillOval(x + 7, y + 4, 2, 2);
                        g2.fillRect(x + 7, y + 7, 2, 5);
                    }
                    case SUCCESS -> {
                        // 绘制精细 "✓"
                        g2.setStroke(new BasicStroke(1.5f, BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND));
                        g2.drawLine(x + 4, y + 8, x + 7, y + 11);
                        g2.drawLine(x + 7, y + 11, x + 12, y + 5);
                    }
                    case ERROR -> {
                        // 绘制 "✕"
                        g2.setStroke(new BasicStroke(1.5f, BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND));
                        g2.drawLine(x + 5, y + 5, x + 11, y + 11);
                        g2.drawLine(x + 11, y + 5, x + 5, y + 11);
                    }
                    case WARNING -> {
                        // 绘制 "!"
                        g2.fillRect(x + 7, y + 4, 2, 5);
                        g2.fillOval(x + 7, y + 10, 2, 2);
                    }
                }
            } finally {
                g2.dispose();
            }
        }

        @Override
        public int getIconWidth() {
            return size;
        }

        @Override
        public int getIconHeight() {
            return size;
        }
    }

    /**
     * 悬浮式滚动面板布局 (OverlayScrollPaneLayout)
     * 保持视口 (Viewport) 始终占据容器全部可用区域，不被滚动条挤压。
     * 当垂直滚动条 (vsb) 出现时，将其悬浮定位于右侧 10px 间隙内，
     * 避免破坏卡片的宽度与文本换行排版。
     */
    private static class OverlayScrollPaneLayout extends ScrollPaneLayout {
        @Override
        public void layoutContainer(Container parent) {
            super.layoutContainer(parent);
            Insets insets = parent.getInsets();
            int availW = parent.getWidth() - insets.left - insets.right;
            int availH = parent.getHeight() - insets.top - insets.bottom;
            if (viewport != null) {
                viewport.setBounds(insets.left, insets.top, availW, availH);
            }
            if (vsb != null && vsb.isVisible()) {
                int sbW = vsb.getPreferredSize().width;
                if (sbW <= 0) {
                    sbW = 8;
                }
                // 悬浮定位于右侧间隙内（右贴边留 1px）
                vsb.setBounds(parent.getWidth() - insets.right - sbW - 1, insets.top, sbW, availH);
                try {
                    if (parent.getComponentZOrder(vsb) != 0) {
                        parent.setComponentZOrder(vsb, 0);
                    }
                } catch (Exception e) {
                    log.trace("调整滚动条 Z-Order 异常: {}", e.getMessage());
                }
            }
        }
    }

    @Override
    protected void paintComponent(Graphics g) {
        AreaWallpaperRenderer renderer = AreaWallpaperRenderer.forArea(AreaType.SYSTEM_INFO);
        if (renderer.hasWallpaper()) {
            Graphics2D g2 = (Graphics2D) g.create();
            try {
                renderer.paintWallpaper(g2, getWidth(), getHeight(), getArc(), ThemeUtils.isDark());
            } finally {
                g2.dispose();
            }
        } else {
            super.paintComponent(g);
        }
    }
}

