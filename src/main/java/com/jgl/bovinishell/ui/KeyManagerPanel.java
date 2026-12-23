package com.jgl.bovinishell.ui;

import com.formdev.flatlaf.FlatClientProperties;
import com.jgl.bovinishell.config.AppConstants;
import com.jgl.bovinishell.config.AppIcons;
import com.jgl.bovinishell.config.I18nKeys;
import com.jgl.bovinishell.config.KeyConfig;
import com.jgl.bovinishell.core.AppContext;
import com.jgl.bovinishell.core.AppExecutors;
import com.jgl.bovinishell.core.EventBusManager;
import com.jgl.bovinishell.core.event.LocalDataSavedEvent;
import com.jgl.bovinishell.exception.BaseException;
import com.jgl.bovinishell.exception.ErrorCode;
import com.jgl.bovinishell.exception.ProgramException;
import com.jgl.bovinishell.keymanager.KeyManagerService;
import com.jgl.bovinishell.keymanager.Pkcs11HardwareKeyService;
import com.jgl.bovinishell.model.AreaType;
import com.jgl.bovinishell.repository.KeyRepository;
import com.jgl.bovinishell.ssh.SshService;
import com.jgl.bovinishell.ui.components.FallbackTextAreaUI;
import com.jgl.bovinishell.ui.components.RoundedCardPanel;
import com.jgl.bovinishell.ui.dialog.DialogWallpaperSupport;
import com.jgl.bovinishell.ui.dialog.ExceptionDialog;
import com.jgl.bovinishell.ui.dialog.KeyEditDialog;
import com.jgl.bovinishell.utils.FontUtils;
import com.jgl.bovinishell.utils.I18nUtils;
import com.jgl.bovinishell.utils.NativeFileChooser;
import com.jgl.bovinishell.utils.ScrollBarUtils;
import com.jgl.bovinishell.utils.ThemeUtils;
import com.jgl.bovinishell.utils.ToastUtils;
import com.jgl.bovinishell.utils.WindowUtils;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import javax.swing.*;
import javax.swing.border.EmptyBorder;
import javax.swing.event.DocumentEvent;
import javax.swing.event.DocumentListener;
import javax.swing.event.ListSelectionEvent;
import javax.swing.table.DefaultTableCellRenderer;
import javax.swing.table.DefaultTableModel;
import javax.swing.table.JTableHeader;
import java.awt.*;
import java.awt.datatransfer.StringSelection;
import java.awt.geom.RoundRectangle2D;
import java.awt.event.ActionEvent;
import java.awt.event.KeyEvent;
import java.awt.event.MouseAdapter;
import java.awt.event.MouseEvent;
import java.beans.Beans;
import java.io.File;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

/**
 * 右侧 SSH 密钥管理面板 (KeyManagerPanel)。
 * <p>
 * 完全适配 Eclipse WindowBuilder 可视化设计器。
 * 遵循现代运维工作区卡片设计规范：
 * 1. 深度集成于主窗口右侧工作区 (AreaType.SYSTEM_INFO)，与系统信息面板和通知中心共享停靠抽屉与背景壁纸。
 * 2. 彻底废除打断工作流的传统弹窗模式，提供一体化的侧边栏常驻/抽屉切换体验。
 * 3. 紧凑适配 260~320px 窄宽侧边栏空间，支持即时过滤搜索、密钥列表管理、公钥即时预览、一键生成/导入/复制/删除及全量透明防遮挡渲染。
 */
@SuppressWarnings("DuplicatedCode")
public class KeyManagerPanel extends RoundedCardPanel implements ThemeRefreshable {
    private static final Logger log = LoggerFactory.getLogger(KeyManagerPanel.class);
    private static final int TABLE_ROW_HEIGHT = 24;
    private static final int PUB_SCROLL_HEIGHT = 80;

    private JLabel titleLabel;
    private JLabel countBadgeLabel;
    private JTextField searchField;
    private JTable keyTable;
    private DefaultTableModel tableModel;
    private JScrollPane tableScrollPane;
    private JTextArea publicKeyArea;
    private JScrollPane pubScrollPane;
    private JButton importBtn;
    private JButton generateBtn;
    private JButton copyPubBtn;
    private JButton removeBtn;
    private JButton loadPkcs11Btn;
    private JButton generateSm2Btn;

    private List<KeyConfig> keyList = new ArrayList<>();
    private List<KeyConfig> currentDisplayList = new ArrayList<>();
    private final KeyRepository keyRepository;

    /**
     * 设计时无参构造函数（专供 WindowBuilder 可视化设计器使用）
     */
    public KeyManagerPanel() {
        this(null);
    }

    public KeyManagerPanel(KeyRepository keyRepository) {
        KeyRepository repo = keyRepository;
        if (repo == null) {
            try {
                repo = AppContext.getService(KeyRepository.class);
            } catch (Throwable t) {
                log.debug("AppContext KeyRepository not available: {}", t.getMessage());
            }
        }
        this.keyRepository = repo;

        initComponents();
        if (!Beans.isDesignTime()) {
            initEvents();
            loadKeys();
            DialogWallpaperSupport.syncAreaGlassStyle(this, AreaType.SYSTEM_INFO);
            AreaWallpaperRenderer.forArea(AreaType.SYSTEM_INFO).addChangeListener(() -> {
                DialogWallpaperSupport.syncAreaGlassStyle(this, AreaType.SYSTEM_INFO);
                repaint();
            });
        }
    }

    /**
     * 纯 UI 组件初始化（可由 Eclipse WindowBuilder 直接可视化拖拽维护）
     */
    private void initComponents() {
        setLayout(new BorderLayout());

        // 1. 顶部 Header 标题栏 ("SSH 密钥管理" + 密钥数量计数徽标)
        JPanel headerPanel = new JPanel(new BorderLayout());
        headerPanel.setOpaque(false);
        headerPanel.setPreferredSize(new Dimension(-1, ThemeUtils.getHeaderHeight()));
        headerPanel.setBorder(ThemeUtils.createHeaderBorder());

        JPanel headerLeft = new JPanel(new BorderLayout());
        headerLeft.setOpaque(false);

        titleLabel = new JLabel(I18nUtils.getString(I18nKeys.KEYMANAGER_TITLE));
        titleLabel.setForeground(UIManager.getColor("Label.foreground"));
        titleLabel.setFont(FontUtils.getUIFont(Font.BOLD, 12.5f));
        headerLeft.add(titleLabel, BorderLayout.CENTER);

        JPanel headerRight = new JPanel(new BorderLayout());
        headerRight.setOpaque(false);

        countBadgeLabel = new JLabel();
        countBadgeLabel.setFont(FontUtils.getUIFont(Font.PLAIN, 11.5f));
        countBadgeLabel.setForeground(UIManager.getColor("Label.disabledForeground"));
        headerRight.add(countBadgeLabel, BorderLayout.CENTER);

        headerPanel.add(headerLeft, BorderLayout.WEST);
        headerPanel.add(headerRight, BorderLayout.EAST);

        // 2. 搜索框区域 (紧凑圆角输入框，自适应窄边栏宽度)
        JPanel searchContainer = new JPanel(new BorderLayout());
        searchContainer.setOpaque(false);
        searchContainer.setBorder(new EmptyBorder(6, 10, 6, 10));

        searchField = new JTextField();
        searchField.putClientProperty(FlatClientProperties.PLACEHOLDER_TEXT, I18nUtils.getString(I18nKeys.KEYMANAGER_SEARCH));
        searchField.putClientProperty(FlatClientProperties.TEXT_FIELD_SHOW_CLEAR_BUTTON, true);
        searchField.putClientProperty(FlatClientProperties.STYLE, "arc: " + ThemeUtils.getCardArc() + "; margin: 2,6,2,6;");
        searchField.setFont(FontUtils.getUIFont(Font.PLAIN, 12f));
        searchContainer.add(searchField, BorderLayout.CENTER);

        JPanel northGroup = new JPanel();
        northGroup.setLayout(new BoxLayout(northGroup, BoxLayout.Y_AXIS));
        northGroup.setOpaque(false);
        northGroup.add(headerPanel);
        northGroup.add(searchContainer);
        add(northGroup, BorderLayout.NORTH);

        // 3. 中间核心工作区：密钥表格 + 公钥即时预览区域
        JPanel centerWrap = new JPanel(new BorderLayout(0, 8));
        centerWrap.setOpaque(false);
        centerWrap.setBorder(new EmptyBorder(0, 10, 6, 10));

        tableModel = new DefaultTableModel(new String[]{
                I18nUtils.getString(I18nKeys.KEYMANAGER_COL_NAME),
                I18nUtils.getString(I18nKeys.KEYMANAGER_COL_PATH)
        }, 0) {
            @Override
            public boolean isCellEditable(int row, int column) {
                return false;
            }
        };

        keyTable = new JTable(tableModel) {
            @Override
            public Color getGridColor() {
                return ThemeUtils.getTableHeaderSeparatorColor();
            }

            @Override
            protected void paintComponent(Graphics g) {
                Graphics2D g2 = (Graphics2D) g.create();
                try {
                    g2.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
                    int[] selRows = getSelectedRows();
                    int w = getWidth() - 4;
                    if (w > 0 && selRows != null) {
                        g2.setColor(ThemeUtils.getSelectionBackground());
                        for (int r : selRows) {
                            if (r >= 0 && r < getRowCount()) {
                                Rectangle sr = getCellRect(r, 0, true);
                                g2.fillRoundRect(2, sr.y + 1, w, Math.max(1, sr.height - 3), 6, 6);
                            }
                        }
                    }
                } finally {
                    g2.dispose();
                }
                super.paintComponent(g);
            }
        };
        keyTable.setRowHeight(TABLE_ROW_HEIGHT);
        keyTable.setShowGrid(true);
        keyTable.setShowHorizontalLines(true);
        keyTable.setShowVerticalLines(true);
        keyTable.setIntercellSpacing(new Dimension(1, 1));
        keyTable.setGridColor(ThemeUtils.getTableHeaderSeparatorColor());
        keyTable.setFont(FontUtils.getUIFont(Font.PLAIN, 12f));
        keyTable.setSelectionMode(ListSelectionModel.SINGLE_SELECTION);
        keyTable.setOpaque(false);
        keyTable.setFillsViewportHeight(true);

        keyTable.getColumnModel().getColumn(0).setPreferredWidth(95);
        keyTable.getColumnModel().getColumn(0).setMinWidth(70);
        keyTable.getColumnModel().getColumn(1).setPreferredWidth(145);
        keyTable.getColumnModel().getColumn(1).setMinWidth(90);

        // 表头渲染：纯净透明且带有列间垂直分割线与水平底线，表头高度严格对齐 PlaybookPanel 标准
        JTableHeader tableHeader = keyTable.getTableHeader();
        int standardHeaderHeight = Math.max(24, tableHeader.getPreferredSize().height);
        tableHeader.setOpaque(false);
        tableHeader.setFont(FontUtils.getUIFont(Font.BOLD, 11.5f));
        tableHeader.setReorderingAllowed(false);
        tableHeader.setDefaultRenderer(new DefaultTableCellRenderer() {
            @Override
            public Component getTableCellRendererComponent(JTable table, Object value, boolean isSelected, boolean hasFocus, int row, int col) {
                JLabel l = (JLabel) super.getTableCellRendererComponent(table, value, isSelected, hasFocus, row, col);
                l.setOpaque(false);
                l.setFont(FontUtils.getUIFont(Font.BOLD, 11.5f));
                l.setForeground(UIManager.getColor("Label.disabledForeground"));
                boolean isLast = col >= table.getColumnCount() - 1;
                Color colSepColor = ThemeUtils.getTableHeaderSeparatorColor();
                l.setBorder(BorderFactory.createCompoundBorder(
                        BorderFactory.createMatteBorder(0, 0, 1, isLast ? 0 : 1, colSepColor),
                        new EmptyBorder(2, 8, 2, 8)
                ));
                l.setPreferredSize(new Dimension(l.getPreferredSize().width, standardHeaderHeight));
                return l;
            }
        });

        // 密钥名称列渲染器（带小钥匙图标）
        keyTable.getColumnModel().getColumn(0).setCellRenderer(new DefaultTableCellRenderer() {
            @Override
            public Component getTableCellRendererComponent(JTable table, Object value, boolean isSelected, boolean hasFocus, int row, int col) {
                JLabel label = (JLabel) super.getTableCellRendererComponent(table, value, isSelected, hasFocus, row, col);
                label.setIcon(AppIcons.KEY.get(AppIcons.SIZE_SMALL));
                label.setFont(FontUtils.getUIFont(Font.PLAIN, 12f));
                label.setBorder(new EmptyBorder(0, 6, 0, 6));
                label.setOpaque(false);
                if (isSelected) {
                    label.setForeground(ThemeUtils.getSelectionForeground());
                } else {
                    label.setForeground(UIManager.getColor("Label.foreground"));
                }
                return label;
            }
        });

        // 私钥路径列渲染器（等宽终端字体与全路径提示）
        keyTable.getColumnModel().getColumn(1).setCellRenderer(new DefaultTableCellRenderer() {
            @Override
            public Component getTableCellRendererComponent(JTable table, Object value, boolean isSelected, boolean hasFocus, int row, int col) {
                JLabel label = (JLabel) super.getTableCellRendererComponent(table, value, isSelected, hasFocus, row, col);
                label.setFont(FontUtils.getTerminalFont(Font.PLAIN, 11f));
                label.setBorder(new EmptyBorder(0, 6, 0, 6));
                String fullPath = value != null ? value.toString() : "";
                label.setToolTipText(fullPath);
                label.setOpaque(false);
                if (isSelected) {
                    label.setForeground(ThemeUtils.getSelectionForeground());
                } else {
                    label.setForeground(UIManager.getColor("Label.disabledForeground"));
                }
                return label;
            }
        });

        tableScrollPane = new JScrollPane(keyTable) {
            @Override
            public void setColumnHeaderView(Component view) {
                super.setColumnHeaderView(view);
                if (getColumnHeader() != null) {
                    getColumnHeader().setOpaque(false);
                }
            }

            @Override
            protected void paintComponent(Graphics g) {
                if (AreaWallpaperRenderer.forArea(AreaType.SYSTEM_INFO).hasWallpaper()) {
                    Graphics2D g2 = (Graphics2D) g.create();
                    try {
                        g2.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
                        int arc = ThemeUtils.getCardArc();
                        g2.setColor(ThemeUtils.isDark() ? new Color(18, 20, 24, 140) : new Color(255, 255, 255, 140));
                        g2.fillRoundRect(0, 0, getWidth(), getHeight(), arc, arc);
                    } finally {
                        g2.dispose();
                    }
                }
                super.paintComponent(g);
            }

            @Override
            protected void paintChildren(Graphics g) {
                int w = getWidth();
                int h = getHeight();
                if (w > 2 && h > 2) {
                    Graphics2D g2 = (Graphics2D) g.create();
                    try {
                        int innerArc = Math.max(0, ThemeUtils.getCardArc() - 2);
                        g2.clip(new RoundRectangle2D.Float(1, 1, w - 2, h - 2, innerArc, innerArc));
                        super.paintChildren(g2);
                    } finally {
                        g2.dispose();
                    }
                } else {
                    super.paintChildren(g);
                }
            }
        };
        tableScrollPane.setOpaque(false);
        tableScrollPane.getViewport().setOpaque(false);
        tableScrollPane.getViewport().setScrollMode(JViewport.SIMPLE_SCROLL_MODE);
        tableScrollPane.setColumnHeaderView(keyTable.getTableHeader());
        if (tableScrollPane.getColumnHeader() != null) {
            tableScrollPane.getColumnHeader().setOpaque(false);
        }
        ScrollBarUtils.applyIdeaScrollBar(tableScrollPane);
        tableScrollPane.setBorder(ThemeUtils.createDynamicRoundedBorder(
                1,
                ThemeUtils.getCardArc(),
                () -> AreaWallpaperRenderer.forArea(AreaType.SYSTEM_INFO).hasWallpaper()
                        ? ThemeUtils.getGlassBorderColor()
                        : ThemeUtils.getInputBorderColor()
        ));
        JPanel headerCorner = new JPanel() {
            @Override
            protected void paintComponent(Graphics g) {
                super.paintComponent(g);
                Graphics2D g2 = (Graphics2D) g.create();
                try {
                    g2.setColor(ThemeUtils.getTableHeaderSeparatorColor());
                    g2.drawLine(0, getHeight() - 1, getWidth(), getHeight() - 1);
                } finally {
                    g2.dispose();
                }
            }
        };
        headerCorner.setOpaque(false);
        tableScrollPane.setCorner(JScrollPane.UPPER_RIGHT_CORNER, headerCorner);
        centerWrap.add(tableScrollPane, BorderLayout.CENTER);

        // 公钥内容预览卡片
        JPanel pubPanel = new JPanel(new BorderLayout(0, 4));
        pubPanel.setOpaque(false);

        JLabel pubTitle = new JLabel(I18nUtils.getString(I18nKeys.KEYMANAGER_LIST_PUBLIC_KEY));
        pubTitle.setFont(FontUtils.getUIFont(Font.BOLD, 11.5f));
        pubTitle.setForeground(UIManager.getColor("Label.disabledForeground"));
        pubTitle.setBorder(new EmptyBorder(2, 2, 2, 2));
        pubPanel.add(pubTitle, BorderLayout.NORTH);

        publicKeyArea = new JTextArea();
        FallbackTextAreaUI.apply(publicKeyArea);
        setPlaceholderText(I18nUtils.getString(I18nKeys.KEYMANAGER_EMPTY_HINT));
        publicKeyArea.setEditable(false);
        publicKeyArea.setLineWrap(true);
        publicKeyArea.setWrapStyleWord(true);
        publicKeyArea.setOpaque(false);
        publicKeyArea.setMargin(new Insets(6, 8, 6, 8));

        pubScrollPane = new JScrollPane(publicKeyArea) {
            @Override
            protected void paintComponent(Graphics g) {
                if (AreaWallpaperRenderer.forArea(AreaType.SYSTEM_INFO).hasWallpaper()) {
                    Graphics2D g2 = (Graphics2D) g.create();
                    try {
                        g2.setColor(ThemeUtils.isDark() ? new Color(18, 20, 24, 140) : new Color(255, 255, 255, 140));
                        g2.fillRoundRect(0, 0, getWidth(), getHeight(), 6, 6);
                    } finally {
                        g2.dispose();
                    }
                }
                super.paintComponent(g);
            }
        };
        pubScrollPane.setPreferredSize(new Dimension(-1, PUB_SCROLL_HEIGHT));
        pubScrollPane.setMinimumSize(new Dimension(-1, 55));
        pubScrollPane.setOpaque(false);
        pubScrollPane.getViewport().setOpaque(false);
        pubScrollPane.setHorizontalScrollBarPolicy(ScrollPaneConstants.HORIZONTAL_SCROLLBAR_NEVER);
        pubScrollPane.setBorder(ThemeUtils.createDynamicLineBorder(1, true, ThemeUtils::getHeaderSeparatorColor));
        ScrollBarUtils.applyIdeaScrollBar(pubScrollPane);
        pubPanel.add(pubScrollPane, BorderLayout.CENTER);

        centerWrap.add(pubPanel, BorderLayout.SOUTH);
        add(centerWrap, BorderLayout.CENTER);

        // 4. 底部紧凑操作按钮栏（3x2 规范栅格，按钮图标统一左对齐）
        JPanel bottomBar = new JPanel(new BorderLayout());
        bottomBar.setOpaque(false);
        bottomBar.setBorder(new EmptyBorder(4, 10, 10, 10));

        JPanel gridActions = new JPanel(new GridLayout(3, 2, 8, 6));
        gridActions.setOpaque(false);

        importBtn = createActionButton(I18nUtils.getString(I18nKeys.KEYMANAGER_BTN_IMPORT), AppIcons.UPLOAD);
        generateBtn = createActionButton(I18nUtils.getString(I18nKeys.KEYMANAGER_BTN_GENERATE), AppIcons.KEY);
        generateSm2Btn = createActionButton(I18nUtils.getString(I18nKeys.KEYMANAGER_BTN_GENERATE_SM2), AppIcons.SHIELD_KEY);
        loadPkcs11Btn = createActionButton(I18nUtils.getString(I18nKeys.KEYMANAGER_BTN_LOAD_PKCS11), AppIcons.SHIELD_KEY);
        copyPubBtn = createActionButton(I18nUtils.getString(I18nKeys.KEYMANAGER_BTN_COPY_PUB), AppIcons.FILE);
        removeBtn = createActionButton(I18nUtils.getString(I18nKeys.KEYMANAGER_BTN_REMOVE), AppIcons.MINUS);

        gridActions.add(importBtn);
        gridActions.add(generateBtn);
        gridActions.add(generateSm2Btn);
        gridActions.add(loadPkcs11Btn);
        gridActions.add(copyPubBtn);
        gridActions.add(removeBtn);
        bottomBar.add(gridActions, BorderLayout.CENTER);

        add(bottomBar, BorderLayout.SOUTH);
    }

    private JButton createActionButton(String text, AppIcons icon) {
        JButton btn = new JButton(text, icon.get(AppIcons.SIZE_SMALL));
        btn.putClientProperty("JButton.buttonType", "toolBarButton");
        btn.putClientProperty(FlatClientProperties.STYLE, "arc: " + ThemeUtils.getCardArc() + "; margin: 4,8,4,8;");
        btn.setHorizontalAlignment(SwingConstants.LEFT);
        btn.setHorizontalTextPosition(SwingConstants.RIGHT);
        btn.setIconTextGap(6);
        btn.setFont(FontUtils.getUIFont(Font.PLAIN, 12f));
        btn.setToolTipText(text);
        btn.setFocusable(false);
        btn.setCursor(Cursor.getPredefinedCursor(Cursor.HAND_CURSOR));
        return btn;
    }

    /**
     * 运行时事件绑定
     */
    private void initEvents() {
        searchField.getDocument().addDocumentListener(new DocumentListener() {
            @Override
            public void insertUpdate(DocumentEvent e) {
                filterTable();
            }

            @Override
            public void removeUpdate(DocumentEvent e) {
                filterTable();
            }

            @Override
            public void changedUpdate(DocumentEvent e) {
                filterTable();
            }
        });

        keyTable.getSelectionModel().addListSelectionListener(this::onSelectionChanged);

        EventBusManager.subscribeWeak(this, LocalDataSavedEvent.class, event -> {
            String fileName = event != null ? event.getFileName() : "";
            if ("GitSync".equalsIgnoreCase(fileName)
                    || "ConfigImport".equalsIgnoreCase(fileName)
                    || "key_management.json".equalsIgnoreCase(fileName)) {
                SwingUtilities.invokeLater(this::loadKeys);
            }
        });

        // 双击列表项弹出可视化编辑弹窗（参考可视化运维 Playbook 交互模式）；点击空白处取消选中
        keyTable.addMouseListener(new MouseAdapter() {
            @Override
            public void mousePressed(MouseEvent e) {
                int row = keyTable.rowAtPoint(e.getPoint());
                if (row < 0) {
                    keyTable.clearSelection();
                }
            }

            @Override
            public void mouseClicked(MouseEvent e) {
                int row = keyTable.rowAtPoint(e.getPoint());
                if (row < 0) {
                    keyTable.clearSelection();
                    return;
                }
                if (e.getClickCount() == 2 && SwingUtilities.isLeftMouseButton(e)) {
                    int col = keyTable.columnAtPoint(e.getPoint());
                    if (row < currentDisplayList.size()) {
                        openKeyEditDialog(row, col);
                    }
                } else if (SwingUtilities.isRightMouseButton(e)) {
                    keyTable.setRowSelectionInterval(row, row);
                    showContextMenu(e);
                }
            }
        });

        // 点击滚动容器空白处取消选中
        tableScrollPane.addMouseListener(new MouseAdapter() {
            @Override
            public void mousePressed(MouseEvent e) {
                keyTable.clearSelection();
            }
        });
        tableScrollPane.getViewport().addMouseListener(new MouseAdapter() {
            @Override
            public void mousePressed(MouseEvent e) {
                int row = keyTable.rowAtPoint(e.getPoint());
                if (row < 0) {
                    keyTable.clearSelection();
                }
            }
        });

        // 支持键盘 Esc 键取消选中
        keyTable.getInputMap(JComponent.WHEN_ANCESTOR_OF_FOCUSED_COMPONENT)
                .put(KeyStroke.getKeyStroke(KeyEvent.VK_ESCAPE, 0), "clearTableSelection");
        keyTable.getActionMap().put("clearTableSelection", new AbstractAction() {
            @Override
            public void actionPerformed(ActionEvent e) {
                keyTable.clearSelection();
            }
        });

        // 支持键盘 Enter 键快速打开选中密钥编辑弹窗
        keyTable.getInputMap(JComponent.WHEN_ANCESTOR_OF_FOCUSED_COMPONENT)
                .put(KeyStroke.getKeyStroke(KeyEvent.VK_ENTER, 0), "editSelectedKey");
        keyTable.getActionMap().put("editSelectedKey", new AbstractAction() {
            @Override
            public void actionPerformed(ActionEvent e) {
                int row = keyTable.getSelectedRow();
                if (row >= 0 && row < currentDisplayList.size()) {
                    int col = keyTable.getSelectedColumn();
                    openKeyEditDialog(row, Math.max(col, 0));
                }
            }
        });

        importBtn.addActionListener(e -> importKey());
        generateBtn.addActionListener(e -> generateKey());
        generateSm2Btn.addActionListener(e -> generateSm2Key());
        loadPkcs11Btn.addActionListener(e -> loadPkcs11Keys());
        copyPubBtn.addActionListener(e -> copyPublicKey());
        removeBtn.addActionListener(e -> removeSelectedKey());
    }

    private void showContextMenu(MouseEvent e) {
        int row = keyTable.getSelectedRow();
        if (row < 0 || row >= currentDisplayList.size()) return;

        JPopupMenu menu = new JPopupMenu();

        JMenuItem editItem = new JMenuItem(I18nUtils.getString(I18nKeys.KEYMANAGER_UI_MENU_EDIT), AppIcons.EDIT.get(AppIcons.SIZE_SMALL));
        editItem.addActionListener(ev -> openKeyEditDialog(row, 0));
        menu.add(editItem);

        menu.addSeparator();

        JMenuItem copyItem = new JMenuItem(I18nUtils.getString(I18nKeys.KEYMANAGER_BTN_COPY_PUB), AppIcons.FILE.get(AppIcons.SIZE_SMALL));
        copyItem.addActionListener(ev -> copyPublicKey());
        menu.add(copyItem);

        JMenuItem removeItem = new JMenuItem(I18nUtils.getString(I18nKeys.KEYMANAGER_BTN_REMOVE), AppIcons.MINUS.get(AppIcons.SIZE_SMALL));
        removeItem.addActionListener(ev -> removeSelectedKey());
        menu.add(removeItem);

        menu.show(keyTable, e.getX(), e.getY());
    }

    /**
     * 打开指定密钥的可视化编辑弹窗。
     *
     * @param row 密钥在当前视图中的行号（0-based）
     * @param col 触发列（0: 别名，1: 路径）
     */
    private void openKeyEditDialog(int row, int col) {
        if (row < 0 || row >= currentDisplayList.size()) {
            return;
        }
        KeyConfig key = currentDisplayList.get(row);
        Window owner = WindowUtils.findDialogOwner(this);
        boolean modified = KeyEditDialog.showDialog(
                owner,
                key,
                row + 1,
                currentDisplayList.size(),
                col
        );
        if (modified) {
            if (keyRepository != null) {
                keyRepository.saveAll(keyList);
            }
            refreshTable(keyList);
            selectKeyByPath(key.getPath());
            showPublicKeyFor(key);
            ToastUtils.showSuccess(this, I18nUtils.getString(I18nKeys.KEYMANAGER_UI_TOAST_UPDATED, key.getName()));
        }
    }

    public void loadKeys() {
        if (keyRepository != null) {
            try {
                keyList = new ArrayList<>(keyRepository.findAll());
            } catch (Exception e) {
                log.warn("Failed to load keys from repository: {}", e.getMessage());
                keyList = new ArrayList<>();
            }
        } else {
            keyList = new ArrayList<>();
        }
        refreshTable(keyList);
    }

    private void updateBtnState(int selectedRow) {
        boolean hasSel = selectedRow >= 0;
        copyPubBtn.setEnabled(hasSel);
        removeBtn.setEnabled(hasSel);
    }

    private void setPlaceholderText(String text) {
        if (publicKeyArea != null) {
            publicKeyArea.setFont(FontUtils.getUIFont(Font.PLAIN, 11.5f));
            publicKeyArea.setForeground(UIManager.getColor("Label.disabledForeground"));
            publicKeyArea.setText(text);
        }
    }

    private void setPublicKeyText(String text) {
        if (publicKeyArea != null) {
            publicKeyArea.setFont(FontUtils.getTerminalFont(Font.PLAIN, 11f));
            publicKeyArea.setForeground(UIManager.getColor("TextField.foreground"));
            publicKeyArea.setText(text);
            publicKeyArea.setCaretPosition(0);
        }
    }

    private void onSelectionChanged(ListSelectionEvent e) {
        if (e.getValueIsAdjusting()) return;
        int row = keyTable.getSelectedRow();
        updateBtnState(row);
        if (row >= 0 && row < currentDisplayList.size()) {
            KeyConfig k = currentDisplayList.get(row);
            showPublicKeyFor(k);
        } else {
            setPlaceholderText(I18nUtils.getString(I18nKeys.KEYMANAGER_EMPTY_HINT));
        }
    }

    private void showPublicKeyFor(KeyConfig k) {
        if (k == null || k.getPath() == null) {
            setPlaceholderText("(Invalid path)");
            return;
        }
        if (Pkcs11HardwareKeyService.isPkcs11Uri(k.getPath())) {
            setPublicKeyText(I18nUtils.getString(I18nKeys.KEYMANAGER_BTN_LOAD_PKCS11) + ": " + k.getName()
                    + "\nURI: " + k.getPath()
                    + "\n\n(硬件安全密钥：私钥物理隔离驻留于芯片内部，支持 YubiKey/智能卡免密鉴权)");
            return;
        }
        File pub = new File(k.getPath() + ".pub");
        if (!pub.exists() && k.getPath().endsWith(".pem")) {
            File altPub = new File(k.getPath().substring(0, k.getPath().length() - 4) + ".pub");
            if (altPub.exists()) pub = altPub;
        }
        File targetPub = pub;
        if (AppConstants.isUnitTestEnvironment()) {
            if (!targetPub.exists()) {
                setPlaceholderText("(Not found: " + targetPub.getName() + ")\n" + k.getPath());
                return;
            }
            try {
                setPublicKeyText(Files.readString(targetPub.toPath()).trim());
            } catch (IOException e) {
                log.error("Failed to read public key for: {}", k.getPath(), e);
                setPlaceholderText("(Error reading pub key: " + e.getMessage() + ")");
            }
            return;
        }
        AppExecutors.io().execute(() -> {
            if (!targetPub.exists()) {
                SwingUtilities.invokeLater(() ->
                        setPlaceholderText("(Not found: " + targetPub.getName() + ")\n" + k.getPath()));
                return;
            }
            try {
                String pubText = Files.readString(targetPub.toPath()).trim();
                SwingUtilities.invokeLater(() -> setPublicKeyText(pubText));
            } catch (IOException e) {
                log.error("Failed to read public key for: {}", k.getPath(), e);
                SwingUtilities.invokeLater(() -> {
                    BaseException ex = new ProgramException(ErrorCode.PROGRAM_CONFIG_LOAD_ERROR, "Failed to read public key", e);
                    Window owner = SwingUtilities.getWindowAncestor(this);
                    ExceptionDialog.showDialog(owner, ex);
                    setPlaceholderText("(Error reading pub key: " + e.getMessage() + ")");
                });
            }
        });
    }

    private void refreshTable(List<KeyConfig> list) {
        this.currentDisplayList = list;
        tableModel.setRowCount(0);
        for (KeyConfig k : list) {
            tableModel.addRow(new Object[]{k.getName(), k.getPath()});
        }
        int total = (keyList != null) ? keyList.size() : list.size();
        countBadgeLabel.setText(I18nUtils.getString(I18nKeys.KEYMANAGER_COUNT, total));
        keyTable.clearSelection();
        setPlaceholderText(I18nUtils.getString(I18nKeys.KEYMANAGER_EMPTY_HINT));
        updateBtnState(-1);
    }

    private void filterTable() {
        String q = searchField != null ? searchField.getText().trim().toLowerCase() : "";
        if (q.isEmpty()) {
            refreshTable(keyList);
            return;
        }
        List<KeyConfig> filtered = new ArrayList<>();
        for (KeyConfig k : keyList) {
            if ((k.getName() != null && k.getName().toLowerCase().contains(q))
                    || (k.getPath() != null && k.getPath().toLowerCase().contains(q))) {
                filtered.add(k);
            }
        }
        refreshTable(filtered);
    }

    private void selectKeyByPath(String path) {
        if (path == null) return;
        for (int i = 0; i < currentDisplayList.size(); i++) {
            if (path.equals(currentDisplayList.get(i).getPath())) {
                keyTable.setRowSelectionInterval(i, i);
                Rectangle rect = keyTable.getCellRect(i, 0, true);
                keyTable.scrollRectToVisible(rect);
                break;
            }
        }
    }

    private void importKey() {
        Window owner = SwingUtilities.getWindowAncestor(this);
        Component dialogParent = owner != null ? owner : this;
        File sshDir = NativeFileChooser.resolveSshKeyInitialDirectory(null);
        NativeFileChooser.builder(NativeFileChooser.Mode.OPEN_FILE)
                .title(I18nUtils.getString(I18nKeys.KEYMANAGER_CHOOSER_TITLE))
                .initialDirectory(sshDir)
                .showHidden(true)
                .showSingle(dialogParent)
                .ifPresent(f -> {
                    String name = JOptionPane.showInputDialog(dialogParent,
                            I18nUtils.getString(I18nKeys.KEYMANAGER_PROMPT_ALIAS), f.getName());
                    if (name != null && !name.trim().isEmpty()) {
                        KeyConfig k = new KeyConfig();
                        k.setName(name.trim());
                        k.setPath(f.getAbsolutePath());
                        keyList.add(k);
                        if (keyRepository != null) {
                            keyRepository.saveAll(keyList);
                        }
                        refreshTable(keyList);
                        selectKeyByPath(f.getAbsolutePath());
                        ToastUtils.showSuccess(this, I18nUtils.getString(I18nKeys.KEYMANAGER_UI_TOAST_IMPORTED));
                    }
                });
    }

    private void generateKey() {
        Window owner = SwingUtilities.getWindowAncestor(this);
        String name = JOptionPane.showInputDialog(owner != null ? owner : this,
                I18nUtils.getString(I18nKeys.KEYMANAGER_PROMPT_NEW_KEY_NAME), "id_ed25519");
        if (name == null || name.trim().isEmpty()) return;
        File sshDir = new File(System.getProperty("user.home"), ".ssh");
        if (!sshDir.exists() && !sshDir.mkdirs()) {
            log.warn("无法创建 .ssh 目录: {}", sshDir.getAbsolutePath());
        }
        File privFile = new File(sshDir, name.trim());
        if (privFile.exists()) {
            JOptionPane.showMessageDialog(owner != null ? owner : this,
                    "Key already exists: " + privFile.getAbsolutePath(),
                    I18nUtils.getString(I18nKeys.COMMON_INFO),
                    JOptionPane.WARNING_MESSAGE);
            return;
        }
        AppExecutors.executeVirtual(() -> {
            try {
                Process p = new ProcessBuilder("ssh-keygen", "-t", "ed25519", "-f", privFile.getAbsolutePath(), "-N", "").start();
                int exitCode = p.waitFor();
                if (exitCode == 0) {
                    KeyConfig k = new KeyConfig();
                    k.setName(name.trim());
                    k.setPath(privFile.getAbsolutePath());
                    SwingUtilities.invokeLater(() -> {
                        keyList.add(k);
                        if (keyRepository != null) {
                            keyRepository.saveAll(keyList);
                        }
                        refreshTable(keyList);
                        selectKeyByPath(privFile.getAbsolutePath());
                        ToastUtils.showToast(KeyManagerPanel.this, I18nUtils.getString(I18nKeys.KEYMANAGER_MSG_GENERATE_SUCCESS));
                    });
                } else {
                    SwingUtilities.invokeLater(() -> ToastUtils.showError(KeyManagerPanel.this, I18nUtils.getString(I18nKeys.KEYMANAGER_UI_TOAST_KEYGEN_EXIT, exitCode)));
                }
            } catch (Exception e) {
                log.error("Generate key failed", e);
                SwingUtilities.invokeLater(() -> {
                    BaseException ex = new ProgramException(ErrorCode.PROGRAM_CONFIG_SAVE_ERROR, "Generate key failed", e);
                    ExceptionDialog.showDialog(owner, ex);
                });
            }
        });
    }

    /**
     * 生成国家商用密码标准 SM2 椭圆曲线非对称密钥
     */
    private void generateSm2Key() {
        Window owner = SwingUtilities.getWindowAncestor(this);
        String name = JOptionPane.showInputDialog(owner != null ? owner : this,
                I18nUtils.getString(I18nKeys.KEYMANAGER_PROMPT_NEW_KEY_NAME), "id_sm2");
        if (name == null || name.trim().isEmpty()) return;
        AppExecutors.executeVirtual(() -> {
            try {
                KeyManagerService.generateSM2Key(name.trim() + " SM2 Key", name.trim());
                File privFile = new File(System.getProperty("user.home") + File.separator + ".ssh", name.trim());
                KeyConfig k = new KeyConfig();
                k.setName(name.trim() + " (国密 SM2)");
                k.setPath(privFile.getAbsolutePath());
                SwingUtilities.invokeLater(() -> {
                    keyList.add(k);
                    if (keyRepository != null) {
                        keyRepository.saveAll(keyList);
                    }
                    refreshTable(keyList);
                    selectKeyByPath(privFile.getAbsolutePath());
                    ToastUtils.showToast(KeyManagerPanel.this, I18nUtils.getString(I18nKeys.KEYMANAGER_MSG_GENERATE_SUCCESS));
                });
            } catch (Exception e) {
                log.error("Generate SM2 key failed", e);
                SwingUtilities.invokeLater(() -> {
                    BaseException ex = new ProgramException(ErrorCode.PROGRAM_CONFIG_SAVE_ERROR, "生成国密 SM2 密钥失败: " + e.getMessage(), e);
                    ExceptionDialog.showDialog(owner, ex);
                });
            }
        });
    }

    private void copyPublicKey() {
        String text = publicKeyArea.getText();
        if (text != null && !text.startsWith("(") && !text.startsWith("Please") && !text.isBlank()) {
            Toolkit.getDefaultToolkit().getSystemClipboard().setContents(new StringSelection(text), null);
            ToastUtils.showToast(this, I18nUtils.getString(I18nKeys.KEYMANAGER_MSG_COPIED));
        }
    }

    private void removeSelectedKey() {
        Window owner = SwingUtilities.getWindowAncestor(this);
        int row = keyTable.getSelectedRow();
        if (row < 0 || row >= currentDisplayList.size()) return;
        KeyConfig k = currentDisplayList.get(row);
        int opt = JOptionPane.showConfirmDialog(owner != null ? owner : this,
                I18nUtils.getString(I18nKeys.KEYMANAGER_CONFIRM_REMOVE, k.getName()),
                I18nUtils.getString(I18nKeys.COMMON_CONFIRM_DELETE),
                JOptionPane.YES_NO_OPTION);
        if (opt == JOptionPane.YES_OPTION) {
            keyList.remove(k);
            if (keyRepository != null) {
                keyRepository.saveAll(keyList);
            }
            filterTable();
            ToastUtils.showSuccess(this, I18nUtils.getString(I18nKeys.KEYMANAGER_UI_TOAST_REMOVED));
        }
    }

    /**
     * 发现并加载 PKCS#11 硬件安全密钥（YubiKey / 智能卡）
     */
    private void loadPkcs11Keys() {
        Window owner = SwingUtilities.getWindowAncestor(this);
        List<Path> discovered = Pkcs11HardwareKeyService.discoverLibraries();
        String libPath;
        if (!discovered.isEmpty()) {
            libPath = discovered.getFirst().toString();
        } else {
            libPath = JOptionPane.showInputDialog(owner != null ? owner : this,
                    I18nUtils.getString(I18nKeys.KEYMANAGER_PKCS11_NOT_FOUND) + "\n请输入 PKCS#11 驱动库绝对路径:",
                    "/Library/OpenSC/lib/opensc-pkcs11.dylib");
        }
        if (libPath == null || libPath.isBlank()) {
            return;
        }

        JPasswordField pf = new JPasswordField(24);
        JPanel pinPanel = SshService.createPasswordPromptPanel(
                I18nUtils.getString(I18nKeys.KEYMANAGER_PKCS11_PIN_PROMPT), pf);
        int ok = JOptionPane.showConfirmDialog(owner != null ? owner : this,
                pinPanel,
                I18nUtils.getString(I18nKeys.KEYMANAGER_BTN_LOAD_PKCS11),
                JOptionPane.OK_CANCEL_OPTION,
                JOptionPane.PLAIN_MESSAGE);
        if (ok != JOptionPane.OK_OPTION) {
            return;
        }
        char[] pin = pf.getPassword();
        try {
            List<Pkcs11HardwareKeyService.HardwareKeyEntry> entries =
                    Pkcs11HardwareKeyService.loadHardwareKeys(new Pkcs11HardwareKeyService.Pkcs11Uri(libPath.trim(), 0, ""), pin);
            if (entries.isEmpty()) {
                ToastUtils.showToast(this, I18nUtils.getString(I18nKeys.KEYMANAGER_UI_TOAST_NO_HW_KEYS));
                return;
            }
            int added = 0;
            for (Pkcs11HardwareKeyService.HardwareKeyEntry entry : entries) {
                String uri = Pkcs11HardwareKeyService.buildPkcs11Uri(libPath.trim(), 0, entry.alias());
                boolean exists = keyList.stream().anyMatch(k -> uri.equals(k.getPath()));
                if (!exists) {
                    KeyConfig kc = new KeyConfig();
                    kc.setName("[HSM] " + entry.alias());
                    kc.setPath(uri);
                    keyList.add(kc);
                    added++;
                }
            }
            if (added > 0 && keyRepository != null) {
                keyRepository.saveAll(keyList);
            }
            refreshTable(keyList);
            ToastUtils.showToast(this, I18nUtils.getString(I18nKeys.KEYMANAGER_PKCS11_LOADED_TOAST, added));
        } catch (Exception e) {
            log.error("加载 PKCS#11 硬件安全密钥异常: {}", e.getMessage(), e);
            BaseException ex = new ProgramException(ErrorCode.PROGRAM_CONFIG_LOAD_ERROR, "加载 PKCS#11 硬件安全密钥失败: " + e.getMessage(), e);
            ExceptionDialog.showDialog(owner, ex);
        } finally {
            Arrays.fill(pin, '\0');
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

    // ==================== UI Component Getters (供测试与外部访问) ====================

    public JLabel getTitleLabel() {
        return titleLabel;
    }

    public JLabel getCountBadgeLabel() {
        return countBadgeLabel;
    }

    public JTextField getSearchField() {
        return searchField;
    }

    @Override
    public void refreshTheme() {
        if (countBadgeLabel != null) {
            countBadgeLabel.setForeground(UIManager.getColor("Label.disabledForeground"));
        }
        if (publicKeyArea != null) {
            publicKeyArea.setForeground(UIManager.getColor("TextField.foreground"));
        }
        if (tableScrollPane != null) {
            tableScrollPane.repaint();
        }
        if (keyTable != null) {
            keyTable.setGridColor(ThemeUtils.getTableHeaderSeparatorColor());
            keyTable.repaint();
            if (keyTable.getTableHeader() != null) {
                keyTable.getTableHeader().repaint();
            }
        }
        repaint();
    }

    public JTable getKeyTable() {
        return keyTable;
    }

    public JScrollPane getTableScrollPane() {
        return tableScrollPane;
    }

    public JTextArea getPublicKeyArea() {
        return publicKeyArea;
    }

    public JButton getImportBtn() {
        return importBtn;
    }

    public JButton getGenerateBtn() {
        return generateBtn;
    }

    public JButton getCopyPubBtn() {
        return copyPubBtn;
    }

    public JButton getRemoveBtn() {
        return removeBtn;
    }

    public List<KeyConfig> getCurrentDisplayList() {
        return currentDisplayList;
    }
}
