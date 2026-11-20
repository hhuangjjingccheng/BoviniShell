package com.jgl.bovinishell.ui;

import com.formdev.flatlaf.FlatClientProperties;
import com.jgl.bovinishell.config.AppConstants;
import com.jgl.bovinishell.config.AppIcons;
import com.jgl.bovinishell.config.I18nKeys;
import com.jgl.bovinishell.config.SessionConfig;
import com.jgl.bovinishell.config.SessionManager;
import com.jgl.bovinishell.core.AppContext;
import com.jgl.bovinishell.core.EventBusManager;
import com.jgl.bovinishell.model.AreaType;
import com.jgl.bovinishell.repository.SessionRepository;
import com.jgl.bovinishell.service.SessionHierarchyService;
import com.jgl.bovinishell.core.event.EditSessionEvent;
import com.jgl.bovinishell.core.event.FolderSwitchedEvent;
import com.jgl.bovinishell.core.event.LocalDataSavedEvent;
import com.jgl.bovinishell.core.event.OpenNewSessionDialogEvent;
import com.jgl.bovinishell.core.event.OpenSessionEvent;
import com.jgl.bovinishell.ui.components.RoundedCardPanel;
import com.jgl.bovinishell.ui.dialog.DialogWallpaperSupport;
import com.jgl.bovinishell.utils.FontUtils;
import com.jgl.bovinishell.utils.I18nUtils;
import com.jgl.bovinishell.utils.ScrollBarUtils;
import com.jgl.bovinishell.utils.ThemeUtils;

import javax.swing.AbstractAction;
import javax.swing.BorderFactory;
import javax.swing.Icon;
import javax.swing.JButton;
import javax.swing.JComponent;
import javax.swing.JLabel;
import javax.swing.JMenuItem;
import javax.swing.JOptionPane;
import javax.swing.JPanel;
import javax.swing.JPopupMenu;
import javax.swing.JScrollPane;
import javax.swing.JTree;
import javax.swing.KeyStroke;
import javax.swing.SwingUtilities;
import javax.swing.UIManager;
import javax.swing.border.EmptyBorder;
import javax.swing.tree.DefaultMutableTreeNode;
import javax.swing.tree.DefaultTreeCellRenderer;
import javax.swing.tree.DefaultTreeModel;
import javax.swing.tree.TreePath;
import javax.swing.tree.TreeSelectionModel;
import java.awt.BorderLayout;
import java.awt.Color;
import java.awt.Component;
import java.awt.Cursor;
import java.awt.Dimension;
import java.awt.Font;
import java.awt.Graphics;
import java.awt.Graphics2D;
import java.awt.GridBagConstraints;
import java.awt.GridBagLayout;
import java.awt.Insets;
import java.awt.Point;
import java.awt.Rectangle;
import java.awt.RenderingHints;
import java.awt.event.ActionEvent;
import java.awt.event.InputEvent;
import java.awt.event.KeyEvent;
import java.awt.event.MouseAdapter;
import java.awt.event.MouseEvent;
import java.beans.Beans;
import java.util.List;

/**
 * 左侧会话资源管理器 (ExplorerPanel)
 * <p>
 * 完全适配 Eclipse WindowBuilder 可视化设计器。
 */
public class ExplorerPanel extends RoundedCardPanel {
    private MainWindow mainWindow;
    private JLabel titleLabel;
    private JButton addBtn;
    private JTree sessionTree;
    private DefaultTreeModel treeModel;
    private DefaultMutableTreeNode rootNode;
    private JScrollPane scrollPane;
    private String currentFolder = AppConstants.DEFAULT_FOLDER;

    private int hoveredRow = -1;
    private boolean isEditIconHovered = false;
    private static final int EDIT_BTN_SIZE = 20;
    private static final int EDIT_RIGHT_MARGIN = 8;

    private final SessionRepository sessionRepository;
    private final SessionHierarchyService hierarchyService;

    /**
     * @wbp.parser.constructor
     * 设计时无参构造函数（专供 Eclipse WindowBuilder 可视化设计器使用）
     */
    public ExplorerPanel() {
        this(null);
    }

    public ExplorerPanel(MainWindow mainWindow) {
        this(mainWindow, AppContext.getService(SessionRepository.class), AppContext.getService(SessionHierarchyService.class));
    }

    public ExplorerPanel(MainWindow mainWindow, SessionRepository sessionRepository, SessionHierarchyService hierarchyService) {
        this.mainWindow = mainWindow;
        this.sessionRepository = sessionRepository != null ? sessionRepository : AppContext.getService(SessionRepository.class);
        this.hierarchyService = hierarchyService != null ? hierarchyService : AppContext.getService(SessionHierarchyService.class);
        initComponents();
        initData();
        if (!Beans.isDesignTime()) {
            initEvents();
            DialogWallpaperSupport.syncAreaGlassStyle(this, AreaType.EXPLORER);
            AreaWallpaperRenderer.forArea(AreaType.EXPLORER).addChangeListener(() -> {
                DialogWallpaperSupport.syncAreaGlassStyle(this, AreaType.EXPLORER);
                if (sessionTree != null) {
                    sessionTree.repaint();
                }
                if (scrollPane != null) {
                    scrollPane.repaint();
                }
                repaint();
            });
        }
    }

    /**
     * 纯 UI 组件初始化（可由 Eclipse WindowBuilder 直接可视化拖拽维护）
     */
    private void initComponents() {
        setLayout(new BorderLayout());

        // 1. 顶栏：标题 + "+" 新建按钮
        JPanel headerPanel = new JPanel(new BorderLayout());
        headerPanel.setOpaque(false);
        headerPanel.setPreferredSize(new Dimension(-1, ThemeUtils.getHeaderHeight()));
        headerPanel.setBorder(ThemeUtils.createHeaderBorder());

        titleLabel = new JLabel(I18nUtils.getString(I18nKeys.EXPLORER_TITLE));
        titleLabel.setFont(titleLabel.getFont().deriveFont(Font.BOLD, 12f));
        headerPanel.add(titleLabel, BorderLayout.WEST);

        JPanel rightActions = new JPanel(new GridBagLayout());
        rightActions.setOpaque(false);

        addBtn = new JButton();
        addBtn.setIcon(AppIcons.ADD_ROUNDED.get(AppIcons.SIZE_SMALL));
        addBtn.putClientProperty("JButton.buttonType", "toolBarButton");
        addBtn.putClientProperty(FlatClientProperties.STYLE, "arc: 6; margin: 0,0,0,0;");
        addBtn.setToolTipText(I18nUtils.getString(I18nKeys.EXPLORER_NEW_SESSION));
        addBtn.setFocusable(false);
        addBtn.setPreferredSize(new Dimension(22, 22));
        addBtn.setMinimumSize(new Dimension(22, 22));
        addBtn.setMaximumSize(new Dimension(22, 22));
        addBtn.setMargin(new Insets(0, 0, 0, 0));
        addBtn.setCursor(Cursor.getPredefinedCursor(Cursor.HAND_CURSOR));

        GridBagConstraints gbc = new GridBagConstraints();
        gbc.gridx = 0;
        gbc.gridy = 0;
        gbc.anchor = GridBagConstraints.CENTER;
        gbc.insets = new Insets(0, 0, 0, 0); // 与左侧标题 8px 内边距对称
        rightActions.add(addBtn, gbc);

        headerPanel.add(rightActions, BorderLayout.EAST);
        add(headerPanel, BorderLayout.NORTH);

        // 2. 树形控件初始化
        rootNode = new DefaultMutableTreeNode("Root");
        treeModel = new DefaultTreeModel(rootNode);
        sessionTree = new JTree(treeModel) {
            @Override
            protected void paintComponent(Graphics g) {
                super.paintComponent(g);
                paintHoverEditButton(g);
            }
        };
        sessionTree.setRootVisible(false);
        sessionTree.setShowsRootHandles(false);
        sessionTree.setRowHeight(28);
        sessionTree.setFont(FontUtils.getUIFont(Font.PLAIN, 12.5f));
        sessionTree.getSelectionModel().setSelectionMode(TreeSelectionModel.SINGLE_TREE_SELECTION);
        sessionTree.putClientProperty(FlatClientProperties.STYLE, "selectionArc: 6;");
        sessionTree.setCellRenderer(new SessionTreeCellRenderer());
        sessionTree.setOpaque(false);

        scrollPane = new JScrollPane(sessionTree);
        scrollPane.setOpaque(false);
        scrollPane.getViewport().setOpaque(false);
        scrollPane.setBorder(null);
        scrollPane.setHorizontalScrollBarPolicy(JScrollPane.HORIZONTAL_SCROLLBAR_NEVER);
        ScrollBarUtils.applyIdeaScrollBar(scrollPane);

        JPanel treeContainer = new JPanel(new BorderLayout());
        treeContainer.setOpaque(false);
        treeContainer.setBorder(new EmptyBorder(4, 8, 4, 8));
        treeContainer.add(scrollPane, BorderLayout.CENTER);
        add(treeContainer, BorderLayout.CENTER);
    }

    /**
     * 运行时数据加载
     */
    private void initData() {
        if (Beans.isDesignTime()) {
            rootNode.removeAllChildren();
            SessionConfig s1 = new SessionConfig();
            s1.setName("Server 1 (47.98.179.188)");
            SessionConfig s2 = new SessionConfig();
            s2.setName("Server 2 (43.112.68.39)");
            rootNode.add(new DefaultMutableTreeNode(s1));
            rootNode.add(new DefaultMutableTreeNode(s2));
            treeModel.reload();
        } else {
            refreshTree();
        }
    }

    /**
     * 运行时事件绑定
     */
    private void initEvents() {
        addBtn.addActionListener(e -> EventBusManager.post(new OpenNewSessionDialogEvent()));

        sessionTree.addTreeSelectionListener(e -> {
            Point p = sessionTree.getMousePosition();
            if (p != null) {
                int row = getTreeRowForLocation(p.x, p.y);
                if (row >= 0 && sessionTree.isRowSelected(row)) {
                    hoveredRow = row;
                    isEditIconHovered = isInsideEditButton(row, p.x, p.y);
                } else {
                    hoveredRow = -1;
                    isEditIconHovered = false;
                }
            } else {
                hoveredRow = -1;
                isEditIconHovered = false;
            }
            sessionTree.repaint();
        });

        MouseAdapter mouseHandler = new MouseAdapter() {
            @Override
            public void mouseMoved(MouseEvent e) {
                int row = getTreeRowForLocation(e.getX(), e.getY());
                boolean wasEditHovered = isEditIconHovered;
                int oldHoveredRow = hoveredRow;

                // 核心逻辑：仅当该行处于选中状态且鼠标悬浮在其上时，才激活编辑图标交互
                if (row >= 0 && sessionTree.isRowSelected(row)) {
                    hoveredRow = row;
                    isEditIconHovered = isInsideEditButton(row, e.getX(), e.getY());
                } else {
                    hoveredRow = -1;
                    isEditIconHovered = false;
                }

                if (isEditIconHovered) {
                    sessionTree.setCursor(Cursor.getPredefinedCursor(Cursor.HAND_CURSOR));
                } else {
                    sessionTree.setCursor(Cursor.getDefaultCursor());
                }

                if (oldHoveredRow != hoveredRow || wasEditHovered != isEditIconHovered) {
                    sessionTree.repaint();
                }
            }

            @Override
            public void mouseExited(MouseEvent e) {
                if (hoveredRow != -1 || isEditIconHovered) {
                    hoveredRow = -1;
                    isEditIconHovered = false;
                    sessionTree.setCursor(Cursor.getDefaultCursor());
                    sessionTree.repaint();
                }
            }

            @Override
            public void mousePressed(MouseEvent e) {
                if (!SwingUtilities.isLeftMouseButton(e)) {
                    return;
                }
                int row = getTreeRowForLocation(e.getX(), e.getY());
                if (row >= 0 && isInsideEditButton(row, e.getX(), e.getY())) {
                    TreePath path = sessionTree.getPathForRow(row);
                    if (path != null) {
                        DefaultMutableTreeNode node = (DefaultMutableTreeNode) path.getLastPathComponent();
                        if (node.getUserObject() instanceof SessionConfig session) {
                            EventBusManager.post(new EditSessionEvent(session));
                            e.consume();
                        }
                    }
                }
            }

            @Override
            public void mouseClicked(MouseEvent e) {
                if (e.isConsumed()) {
                    return;
                }
                int row = getTreeRowForLocation(e.getX(), e.getY());
                if (row >= 0 && isInsideEditButton(row, e.getX(), e.getY())) {
                    e.consume();
                    return;
                }
                TreePath path = sessionTree.getPathForLocation(e.getX(), e.getY());
                if (path == null) return;
                DefaultMutableTreeNode node = (DefaultMutableTreeNode) path.getLastPathComponent();
                Object userObj = node.getUserObject();
                if (e.getClickCount() == 2 && SwingUtilities.isLeftMouseButton(e)) {
                    if (userObj instanceof SessionConfig session) {
                        EventBusManager.post(new OpenSessionEvent(session));
                    }
                } else if (SwingUtilities.isRightMouseButton(e)) {
                    sessionTree.setSelectionPath(path);
                    if (userObj instanceof SessionConfig session) {
                        showSessionContextMenu(sessionTree, session, e.getX(), e.getY());
                    }
                }
            }
        };

        sessionTree.addMouseListener(mouseHandler);
        sessionTree.addMouseMotionListener(mouseHandler);

        // 键盘快捷键绑定：Enter 连接选中会话；Delete / Backspace / ⌘+Backspace 删除选中会话
        sessionTree.getInputMap(JComponent.WHEN_FOCUSED)
                .put(KeyStroke.getKeyStroke(KeyEvent.VK_ENTER, 0), "connectSelectedSession");
        sessionTree.getActionMap().put("connectSelectedSession", new AbstractAction() {
            @Override
            public void actionPerformed(ActionEvent e) {
                connectSelectedSession();
            }
        });

        sessionTree.getInputMap(JComponent.WHEN_FOCUSED)
                .put(KeyStroke.getKeyStroke(KeyEvent.VK_DELETE, 0), "deleteSelectedSession");
        sessionTree.getInputMap(JComponent.WHEN_FOCUSED)
                .put(KeyStroke.getKeyStroke(KeyEvent.VK_BACK_SPACE, 0), "deleteSelectedSession");
        sessionTree.getInputMap(JComponent.WHEN_FOCUSED)
                .put(KeyStroke.getKeyStroke(KeyEvent.VK_BACK_SPACE, InputEvent.META_DOWN_MASK), "deleteSelectedSession");
        sessionTree.getActionMap().put("deleteSelectedSession", new AbstractAction() {
            @Override
            public void actionPerformed(ActionEvent e) {
                deleteSelectedSession();
            }
        });

        EventBusManager.subscribe(FolderSwitchedEvent.class, event -> {
            SwingUtilities.invokeLater(() -> {
                this.currentFolder = event.getFolderName();
                refreshTree();
            });
        });

        EventBusManager.subscribe(LocalDataSavedEvent.class, event -> {
            SwingUtilities.invokeLater(this::refreshTree);
        });
    }

    public JTree getSessionTree() {
        return sessionTree;
    }

    public SessionConfig getSelectedSession() {
        TreePath path = sessionTree.getSelectionPath();
        if (path == null) {
            return null;
        }
        Object last = path.getLastPathComponent();
        if (last instanceof DefaultMutableTreeNode node && node.getUserObject() instanceof SessionConfig session) {
            return session;
        }
        return null;
    }

    public boolean connectSelectedSession() {
        SessionConfig session = getSelectedSession();
        if (session != null) {
            EventBusManager.post(new OpenSessionEvent(session));
            return true;
        }
        return false;
    }

    public void deleteSelectedSession() {
        SessionConfig session = getSelectedSession();
        if (session != null) {
            confirmAndDeleteSession(session);
        }
    }

    private void confirmAndDeleteSession(SessionConfig session) {
        int confirm = JOptionPane.showConfirmDialog(mainWindow,
                I18nUtils.getString(I18nKeys.EXPLORER_CONFIRM_DELETE_MSG, getSessionDisplayName(session)),
                I18nUtils.getString(I18nKeys.COMMON_CONFIRM_DELETE),
                JOptionPane.YES_NO_OPTION);
        if (confirm == JOptionPane.YES_OPTION) {
            if (sessionRepository != null) {
                sessionRepository.deleteById(session.getId());
            } else {
                List<SessionConfig> list = SessionManager.loadSessions();
                list.removeIf(s -> s.getId().equals(session.getId()));
                SessionManager.saveSessions(list);
            }
            refreshTree();
        }
    }

    private static String getSessionDisplayName(SessionConfig session) {
        return session != null ? session.getDisplayName() : "";
    }

    public void refreshTree() {
        rootNode.removeAllChildren();
        String displayFolder = (currentFolder != null && !currentFolder.isBlank()) ? currentFolder : AppConstants.DEFAULT_FOLDER;
        titleLabel.setText(displayFolder);
        List<SessionConfig> sessions = sessionRepository != null ? sessionRepository.findAll() : SessionManager.loadSessions();
        for (SessionConfig session : sessions) {
            String sFolder = session.getFolderName() != null ? session.getFolderName() : AppConstants.DEFAULT_FOLDER;
            if (sFolder.equals(currentFolder)) {
                rootNode.add(new DefaultMutableTreeNode(session));
            }
        }
        treeModel.reload();
        for (int i = 0; i < sessionTree.getRowCount(); i++) {
            sessionTree.expandRow(i);
        }
    }

    private void showSessionContextMenu(Component invoker, SessionConfig session, int x, int y) {
        JPopupMenu menu = new JPopupMenu();
        JMenuItem connectItem = new JMenuItem(I18nUtils.getString(I18nKeys.EXPLORER_MENU_CONNECT));
        connectItem.setIcon(AppIcons.FLASH.get(AppIcons.SIZE_SMALL));
        connectItem.setFont(connectItem.getFont().deriveFont(Font.BOLD));
        connectItem.addActionListener(e -> EventBusManager.post(new OpenSessionEvent(session)));
        menu.add(connectItem);

        JMenuItem editItem = new JMenuItem(I18nUtils.getString(I18nKeys.EXPLORER_MENU_EDIT));
        editItem.setIcon(AppIcons.EDIT.get(AppIcons.SIZE_SMALL));
        editItem.addActionListener(e -> EventBusManager.post(new EditSessionEvent(session)));
        menu.add(editItem);

        JMenuItem duplicateItem = new JMenuItem(I18nUtils.getString(I18nKeys.EXPLORER_MENU_DUPLICATE));
        duplicateItem.setIcon(AppIcons.FILE.get(AppIcons.SIZE_SMALL));
        duplicateItem.addActionListener(e -> {
            if (hierarchyService != null) {
                hierarchyService.duplicateSession(session.getId(), session.getDisplayName() + "_Copy");
            } else if (sessionRepository != null) {
                SessionConfig dup = session.cloneWithNewName(session.getDisplayName() + "_Copy");
                sessionRepository.save(dup);
            } else {
                SessionConfig dup = session.cloneWithNewName(session.getDisplayName() + "_Copy");
                List<SessionConfig> list = SessionManager.loadSessions();
                list.add(dup);
                SessionManager.saveSessions(list);
            }
            refreshTree();
        });
        menu.add(duplicateItem);
        menu.addSeparator();

        JMenuItem deleteItem = new JMenuItem(I18nUtils.getString(I18nKeys.EXPLORER_MENU_DELETE));
        deleteItem.setIcon(AppIcons.MINUS.get(AppIcons.SIZE_SMALL));
        deleteItem.addActionListener(e -> confirmAndDeleteSession(session));
        menu.add(deleteItem);
        menu.show(invoker, x, y);
    }

    private int getTreeRowForLocation(int x, int y) {
        int row = sessionTree.getClosestRowForLocation(x, y);
        if (row >= 0 && row < sessionTree.getRowCount()) {
            Rectangle bounds = sessionTree.getRowBounds(row);
            if (bounds != null && y >= bounds.y && y < bounds.y + bounds.height) {
                return row;
            }
        }
        return -1;
    }

    private boolean isInsideEditButton(int row, int x, int y) {
        if (row < 0 || row >= sessionTree.getRowCount()) {
            return false;
        }
        // 核心约束：仅当该行处于选中状态时才允许触发编辑按钮
        if (!sessionTree.isRowSelected(row)) {
            return false;
        }
        TreePath path = sessionTree.getPathForRow(row);
        if (path == null) {
            return false;
        }
        DefaultMutableTreeNode node = (DefaultMutableTreeNode) path.getLastPathComponent();
        if (!(node.getUserObject() instanceof SessionConfig)) {
            return false;
        }
        Rectangle rowBounds = sessionTree.getRowBounds(row);
        if (rowBounds == null) {
            return false;
        }
        int btnX = sessionTree.getWidth() - EDIT_RIGHT_MARGIN - EDIT_BTN_SIZE;
        int btnY = rowBounds.y + (rowBounds.height - EDIT_BTN_SIZE) / 2;
        Rectangle btnRect = new Rectangle(btnX - 2, btnY - 2, EDIT_BTN_SIZE + 4, EDIT_BTN_SIZE + 4);
        return btnRect.contains(x, y);
    }

    private void paintHoverEditButton(Graphics g) {
        if (hoveredRow < 0 || hoveredRow >= sessionTree.getRowCount()) {
            return;
        }
        // 核心约束：仅当该悬浮行处于选中状态时才绘制编辑图标
        if (!sessionTree.isRowSelected(hoveredRow)) {
            return;
        }
        TreePath path = sessionTree.getPathForRow(hoveredRow);
        if (path == null) {
            return;
        }
        DefaultMutableTreeNode node = (DefaultMutableTreeNode) path.getLastPathComponent();
        if (!(node.getUserObject() instanceof SessionConfig)) {
            return;
        }
        Rectangle rowBounds = sessionTree.getRowBounds(hoveredRow);
        if (rowBounds == null) {
            return;
        }

        int btnX = sessionTree.getWidth() - EDIT_RIGHT_MARGIN - EDIT_BTN_SIZE;
        int btnY = rowBounds.y + (rowBounds.height - EDIT_BTN_SIZE) / 2;

        Graphics2D g2 = (Graphics2D) g.create();
        try {
            g2.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
            if (isEditIconHovered) {
                g2.setColor(ThemeUtils.getToolButtonHoverBackground());
                g2.fillRoundRect(btnX, btnY, EDIT_BTN_SIZE, EDIT_BTN_SIZE, 6, 6);
            }
            Icon editIcon = AppIcons.EDIT.get(AppIcons.SIZE_SMALL);
            int iconX = btnX + (EDIT_BTN_SIZE - editIcon.getIconWidth()) / 2;
            int iconY = btnY + (EDIT_BTN_SIZE - editIcon.getIconHeight()) / 2;
            editIcon.paintIcon(sessionTree, g2, iconX, iconY);
        } finally {
            g2.dispose();
        }
    }

    private static class SessionTreeCellRenderer extends DefaultTreeCellRenderer {
        public SessionTreeCellRenderer() {
            setLeafIcon(null);
            setClosedIcon(null);
            setOpenIcon(null);
            setBackgroundNonSelectionColor(new Color(0, 0, 0, 0));
            setTextNonSelectionColor(UIManager.getColor("Label.foreground"));
            setTextSelectionColor(Color.WHITE);
            setFont(FontUtils.getUIFont(Font.PLAIN, 12.5f));
            setBorder(BorderFactory.createEmptyBorder(0, 6, 0, 0));
        }

        @Override
        public Component getTreeCellRendererComponent(JTree tree, Object value, boolean sel,
                                                      boolean expanded, boolean leaf, int row, boolean hasFocus) {
            super.getTreeCellRendererComponent(tree, value, sel, expanded, leaf, row, hasFocus);
            if (value instanceof DefaultMutableTreeNode node) {
                Object obj = node.getUserObject();
                if (obj instanceof SessionConfig session) {
                    setText(getSessionDisplayName(session));
                    setIcon(AppIcons.UBUNTU.get(AppIcons.SIZE_SMALL));
                } else if (obj instanceof String str) {
                    setText(str);
                    setIcon(AppIcons.FOLDER.get(AppIcons.SIZE_SMALL));
                }
            }
            return this;
        }
    }

    @Override
    protected void paintComponent(Graphics g) {
        Graphics2D g2 = (Graphics2D) g.create();
        try {
            boolean isDark = ThemeUtils.isDark();
            int w = getWidth();
            int h = getHeight();
            int arc = getArc();

            // 1. 始终先绘制标准的圆角浮动卡片基底与微立体阴影，确保冷启动阶段或壁纸解码期间具有坚实的暗色遮光基础，杜绝透明度穿透到底层 NSVisualEffectView
            ThemeUtils.paintFloatingCard(g2, w, h, arc, isDark);

            // 2. 若壁纸已就绪，覆盖绘制区域壁纸与暗色模式物理高光
            AreaWallpaperRenderer renderer = AreaWallpaperRenderer.forArea(AreaType.EXPLORER);
            if (renderer.hasWallpaper()) {
                renderer.paintWallpaper(g2, w, h, arc, isDark);
                if (isDark) {
                    g2.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
                    g2.setColor(new Color(255, 255, 255, 12));
                    g2.drawRoundRect(0, 0, w - 1, h - 1, arc, arc);
                }
            }
        } finally {
            g2.dispose();
        }
    }
}
