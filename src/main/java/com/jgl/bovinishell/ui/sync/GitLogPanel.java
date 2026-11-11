package com.jgl.bovinishell.ui.sync;

import com.formdev.flatlaf.FlatClientProperties;
import com.jgl.bovinishell.config.AppConfig;
import com.jgl.bovinishell.config.AppConfigManager;
import com.jgl.bovinishell.config.AppConstants;
import com.jgl.bovinishell.config.AppIcons;
import com.jgl.bovinishell.config.CloudSyncConfig;
import com.jgl.bovinishell.core.AppContext;
import com.jgl.bovinishell.core.AppExecutors;
import com.jgl.bovinishell.core.EventBusManager;
import com.jgl.bovinishell.core.event.CloudSyncStateEvent;
import com.jgl.bovinishell.core.event.LocalDataSavedEvent;
import com.jgl.bovinishell.core.event.OpenLocalFileEvent;
import com.jgl.bovinishell.core.event.ToggleToolWindowEvent;
import com.jgl.bovinishell.model.AreaType;
import com.jgl.bovinishell.sync.git.GitEnvironmentService;
import com.jgl.bovinishell.sync.git.GitEnvironmentService.GitBranchInfo;
import com.jgl.bovinishell.sync.git.GitEnvironmentService.GitChangeStatus;
import com.jgl.bovinishell.sync.git.GitEnvironmentService.GitCommandLogEntry;
import com.jgl.bovinishell.sync.git.GitEnvironmentService.GitCommitRecord;
import com.jgl.bovinishell.sync.git.GitEnvironmentService.GitFileChange;
import com.jgl.bovinishell.sync.snapshot.SyncSnapshotAssembler;
import com.jgl.bovinishell.ui.AreaWallpaperRenderer;
import com.jgl.bovinishell.ui.MainWindow;
import com.jgl.bovinishell.ui.components.DropdownSelectButton;
import com.jgl.bovinishell.ui.components.FallbackTextAreaUI;
import com.jgl.bovinishell.ui.components.RoundedCardPanel;
import com.jgl.bovinishell.ui.dialog.DialogWallpaperSupport;
import com.jgl.bovinishell.ui.dialog.GitDiffDialog;
import com.jgl.bovinishell.ui.dialog.GitDiffDialog.DiffFileItem;
import com.jgl.bovinishell.utils.FontUtils;
import com.jgl.bovinishell.utils.ScrollBarUtils;
import com.jgl.bovinishell.utils.ThemeUtils;
import com.jgl.bovinishell.utils.ToastUtils;

import java.util.LinkedHashMap;
import java.util.Map;
import javax.swing.*;
import javax.swing.border.EmptyBorder;
import javax.swing.event.DocumentEvent;
import javax.swing.event.DocumentListener;
import javax.swing.plaf.basic.BasicSplitPaneDivider;
import javax.swing.plaf.basic.BasicSplitPaneUI;
import javax.swing.table.AbstractTableModel;
import javax.swing.table.DefaultTableCellRenderer;
import javax.swing.table.JTableHeader;
import javax.swing.tree.DefaultMutableTreeNode;
import javax.swing.tree.DefaultTreeCellRenderer;
import javax.swing.tree.DefaultTreeModel;
import javax.swing.tree.TreePath;
import java.awt.*;
import java.awt.datatransfer.StringSelection;
import java.awt.event.InputEvent;
import java.awt.event.KeyEvent;
import java.awt.event.MouseAdapter;
import java.awt.event.MouseEvent;
import java.awt.event.MouseMotionAdapter;
import java.awt.geom.RoundRectangle2D;
import java.beans.Beans;
import java.io.File;
import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Date;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;
import java.util.concurrent.CompletableFuture;

/**
 * 1:1 复刻 IntelliJ IDEA 底部「Git (Log + Console)」工具窗口面板 (GitLogPanel)。
 * <p>
 * 架构布局：
 * <ul>
 *   <li>顶栏：Git 标题、{@code Log: <branch>} 与 {@code Console} 标签页切换器、Refresh / Fetch / Pull / Push / 最小化工具按钮；</li>
 *   <li>Log 视图（三栏水平分割）：
 *     <ol>
 *       <li>左栏：Branches &amp; Tags 树（HEAD、Local、Remote、Tags，支持分支过滤、切换与新建分支）；</li>
 *       <li>中栏：顶部过滤栏（Text or hash 搜索框 + Branch / User / Date 过滤器）与带多泳道拓扑图谱渲染的提交历史表格；</li>
 *       <li>右栏（上下分割）：上半部展示选中 Commit 的变更文件清单（双击打开双栏 Diff 对比器），下半部展示完整 Commit 详情（Hash、Author、Date、Message）。</li>
 *     </ol>
 *   </li>
 *   <li>Console 视图：实时回显底层执行的每一条 Git CLI 命令、耗时与输出流。</li>
 * </ul>
 */
public class GitLogPanel extends RoundedCardPanel {

    private static final String CARD_LOG = "card_log";
    private static final String CARD_CONSOLE = "card_console";

    private static final Color[] GRAPH_LANE_COLORS = {
            new Color(0x35, 0x74, 0xF0), // IDEA Blue
            new Color(0x59, 0xA8, 0x69), // IDEA Green
            new Color(0x98, 0x76, 0xAA), // IDEA Purple
            new Color(0xE0, 0x88, 0x55), // IDEA Orange
            new Color(0x29, 0x99, 0x99)  // IDEA Cyan
    };

    private final MainWindow mainWindow;

    // 顶栏与标签切换
    private JButton logTabBtn;
    private JButton consoleTabBtn;
    private JButton refreshBtn;
    private JButton fetchBtn;
    private JButton pullBtn;
    private JButton pushBtn;
    private JButton newBranchBtn;
    private JButton minimizeBtn;
    private CardLayout centerCardLayout;
    private JPanel centerCardsPanel;

    // 左栏：分支树
    private JTextField branchSearchField;
    private JTree branchTree;
    private DefaultTreeModel branchTreeModel;
    private DefaultMutableTreeNode branchRootNode;
    private GitBranchInfo currentBranchInfo = new GitBranchInfo("main", List.of("main"), List.of(), List.of());

    // 中栏：搜索过滤与 Commit Graph 表格
    private JTextField logSearchField;
    private DropdownSelectButton<String> branchFilterBtn;
    private DropdownSelectButton<String> userFilterBtn;
    private DropdownSelectButton<String> dateFilterBtn;
    private JTable commitTable;
    private CommitLogTableModel commitTableModel;

    // 右栏：Commit 变更文件列表与提交详情
    private JLabel commitFilesTitleLabel;
    private JButton openCommitDiffBtn;
    private DefaultListModel<GitFileChange> commitFilesListModel;
    private JList<GitFileChange> commitFilesList;
    private JTextArea commitDetailArea;

    // Console 视图
    private JTextArea consoleTextArea;
    private JButton clearConsoleBtn;

    private String selectedBranchFilter = "All";
    private String selectedUserFilter = "All";
    private String selectedDateFilter = "All";
    private boolean updatingFilters = false;

    public GitLogPanel() {
        this(null);
    }

    public GitLogPanel(MainWindow mainWindow) {
        this.mainWindow = mainWindow;
        setPreferredSize(new Dimension(900, AppConstants.DEFAULT_BOTTOM_PANEL_HEIGHT));
        initComponents();
        if (!Beans.isDesignTime()) {
            initEvents();
            refreshAllAsync();
            DialogWallpaperSupport.syncAreaGlassStyle(this, AreaType.SFTP);
            applyLogGlassRefinements();
            AreaWallpaperRenderer.forArea(AreaType.SFTP).addChangeListener(() -> {
                DialogWallpaperSupport.syncAreaGlassStyle(this, AreaType.SFTP);
                applyLogGlassRefinements();
                repaint();
            });
        }
    }

    private void applyLogGlassRefinements() {
        boolean hasWallpaper = AreaWallpaperRenderer.forArea(AreaType.SFTP).hasWallpaper();
        String lightGlassFieldStyle = ThemeUtils.isDark()
                ? "background: #FFFFFF1A; focusedBackground: #FFFFFF2E; borderColor: #FFFFFF2E; focusedBorderColor: #5C98FFB8; arc: 6;"
                : "background: #FFFFFFA8; focusedBackground: #FFFFFFCC; borderColor: #00000026; focusedBorderColor: #3574F0; arc: 6;";
        for (JTextField tf : new JTextField[]{branchSearchField, logSearchField}) {
            if (tf != null) {
                if (hasWallpaper) {
                    tf.setOpaque(false);
                    tf.setBackground(ThemeUtils.isDark() ? new Color(255, 255, 255, 26) : new Color(255, 255, 255, 168));
                    tf.putClientProperty(FlatClientProperties.STYLE, lightGlassFieldStyle + " margin: 2,8,2,8;");
                } else {
                    tf.putClientProperty(FlatClientProperties.STYLE, "arc: 6; margin: 2,8,2,8;");
                }
            }
        }
        if (commitTable != null && commitTable.getTableHeader() != null) {
            commitTable.getTableHeader().setOpaque(false);
            commitTable.getTableHeader().setBackground(new Color(0, 0, 0, 0));
        }
    }

    private void initComponents() {
        setLayout(new BorderLayout());

        // ==================== 1. 顶部工具栏 (Git | Log | Console) ====================
        JPanel headerBar = new JPanel(new BorderLayout(8, 0));
        headerBar.setOpaque(false);
        headerBar.setPreferredSize(new Dimension(0, ThemeUtils.getHeaderHeight()));
        headerBar.setBorder(ThemeUtils.createHeaderBorder());

        JPanel leftHeader = new JPanel(new FlowLayout(FlowLayout.LEFT, 6, 0));
        leftHeader.setOpaque(false);

        JLabel gitTitleLabel = new JLabel("Git", AppIcons.CLOUD_SYNC.get(AppIcons.SIZE_SMALL), SwingConstants.LEFT);
        gitTitleLabel.setFont(FontUtils.getUIFont(Font.BOLD, 12.5f));
        leftHeader.add(gitTitleLabel);

        leftHeader.add(createVerticalDivider());

        logTabBtn = createTabButton("Log: main", true);
        consoleTabBtn = createTabButton("Console", false);
        leftHeader.add(logTabBtn);
        leftHeader.add(consoleTabBtn);
        headerBar.add(leftHeader, BorderLayout.WEST);

        JPanel rightHeader = new JPanel(new FlowLayout(FlowLayout.RIGHT, 4, 0));
        rightHeader.setOpaque(false);

        refreshBtn = createIconToolbarBtn(AppIcons.REFRESH, "Refresh Git Log");
        fetchBtn = createTextToolbarBtn("Fetch", AppIcons.DOWNLOAD);
        pullBtn = createTextToolbarBtn("Pull", AppIcons.ARROW_DOWN);
        pushBtn = createTextToolbarBtn("Push", AppIcons.UPLOAD);
        newBranchBtn = createTextToolbarBtn("Branch...", AppIcons.ADD_ROUNDED);
        minimizeBtn = createIconToolbarBtn(AppIcons.MINIMIZE, "Minimize");

        rightHeader.add(refreshBtn);
        rightHeader.add(fetchBtn);
        rightHeader.add(pullBtn);
        rightHeader.add(pushBtn);
        rightHeader.add(newBranchBtn);
        rightHeader.add(minimizeBtn);
        headerBar.add(rightHeader, BorderLayout.EAST);

        add(headerBar, BorderLayout.NORTH);

        // ==================== 2. 主体 CardLayout (Log 视图 vs Console 视图) ====================
        centerCardLayout = new CardLayout();
        centerCardsPanel = new JPanel(centerCardLayout);
        centerCardsPanel.setOpaque(false);

        centerCardsPanel.add(buildLogThreePaneView(), CARD_LOG);
        centerCardsPanel.add(buildConsoleView(), CARD_CONSOLE);

        add(centerCardsPanel, BorderLayout.CENTER);
    }

    /**
     * 构建 1:1 复刻 IDEA 的左（分支树）、中（提交图谱表）、右（变更文件+详情）三栏视图。
     */
    private JComponent buildLogThreePaneView() {
        // 1. 左栏：Branches & Tags 树
        JPanel branchesPane = new JPanel(new BorderLayout(0, 4));
        branchesPane.setOpaque(false);
        branchesPane.setMinimumSize(new Dimension(150, 80));
        branchesPane.setPreferredSize(new Dimension(185, 240));
        branchesPane.setBorder(new EmptyBorder(6, 8, 6, 4));

        branchSearchField = new JTextField();
        branchSearchField.setFont(FontUtils.getUIFont(Font.PLAIN, 11.5f));
        branchSearchField.putClientProperty(FlatClientProperties.PLACEHOLDER_TEXT, "Branch or tag");
        branchSearchField.putClientProperty(FlatClientProperties.STYLE, "arc: 6; margin: 2,6,2,6;");
        branchesPane.add(branchSearchField, BorderLayout.NORTH);

        branchRootNode = new DefaultMutableTreeNode("Root");
        branchTreeModel = new DefaultTreeModel(branchRootNode);
        branchTree = new JTree(branchTreeModel);
        branchTree.setRootVisible(false);
        branchTree.setShowsRootHandles(true);
        branchTree.setRowHeight(22);
        branchTree.setOpaque(false);
        branchTree.putClientProperty("JTree.wideSelection", false);
        branchTree.setFont(FontUtils.getUIFont(Font.PLAIN, 12f));
        branchTree.setCellRenderer(new BranchTreeCellRenderer());

        JScrollPane branchScroll = new JScrollPane(branchTree);
        branchScroll.setBorder(BorderFactory.createEmptyBorder());
        branchScroll.setOpaque(false);
        branchScroll.getViewport().setOpaque(false);
        branchScroll.setHorizontalScrollBarPolicy(JScrollPane.HORIZONTAL_SCROLLBAR_NEVER);
        ScrollBarUtils.applyIdeaScrollBar(branchScroll);
        branchesPane.add(branchScroll, BorderLayout.CENTER);

        // 2. 中栏：过滤栏 + Git Graph 提交历史表格
        JPanel commitsPane = new JPanel(new BorderLayout(0, 4));
        commitsPane.setOpaque(false);
        commitsPane.setMinimumSize(new Dimension(320, 80));
        commitsPane.setBorder(BorderFactory.createEmptyBorder());

        JPanel filterBar = new JPanel(new BorderLayout(6, 0));
        filterBar.setOpaque(false);
        filterBar.setBorder(new EmptyBorder(6, 6, 2, 6));

        logSearchField = new JTextField();
        logSearchField.setFont(FontUtils.getUIFont(Font.PLAIN, 12f));
        logSearchField.putClientProperty(FlatClientProperties.PLACEHOLDER_TEXT, "Text or hash");
        logSearchField.putClientProperty(FlatClientProperties.STYLE, "arc: 6; margin: 2,8,2,8;");
        filterBar.add(logSearchField, BorderLayout.CENTER);

        JPanel dropdownFilters = new JPanel(new FlowLayout(FlowLayout.RIGHT, 4, 0));
        dropdownFilters.setOpaque(false);

        branchFilterBtn = new DropdownSelectButton<>(s -> "Branch: " + s);
        branchFilterBtn.addItem("All");

        userFilterBtn = new DropdownSelectButton<>(s -> "User: " + s);
        userFilterBtn.addItem("All");

        dateFilterBtn = new DropdownSelectButton<>(s -> "Date: " + s);
        dateFilterBtn.addItem("All");
        dateFilterBtn.addItem("Today");
        dateFilterBtn.addItem("7 Days");
        dateFilterBtn.addItem("30 Days");

        dropdownFilters.add(branchFilterBtn);
        dropdownFilters.add(userFilterBtn);
        dropdownFilters.add(dateFilterBtn);
        filterBar.add(dropdownFilters, BorderLayout.EAST);
        commitsPane.add(filterBar, BorderLayout.NORTH);

        commitTableModel = new CommitLogTableModel();
        commitTable = new JTable(commitTableModel) {
            private int hoveredRow = -1;

            {
                addMouseMotionListener(new MouseMotionAdapter() {
                    @Override
                    public void mouseMoved(MouseEvent e) {
                        int r = rowAtPoint(e.getPoint());
                        if (r != hoveredRow) {
                            hoveredRow = r;
                            repaint();
                        }
                    }
                });
                addMouseListener(new MouseAdapter() {
                    @Override
                    public void mouseExited(MouseEvent e) {
                        if (hoveredRow != -1) {
                            hoveredRow = -1;
                            repaint();
                        }
                    }
                });
            }

            @Override
            protected void paintComponent(Graphics g) {
                Graphics2D g2 = (Graphics2D) g.create();
                try {
                    g2.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
                    int[] selRows = getSelectedRows();
                    int w = getWidth() - 4;
                    if (w > 0) {
                        // 1. 悬停高亮（未选中的行）
                        if (hoveredRow >= 0 && hoveredRow < getRowCount() && !isRowSelected(hoveredRow)) {
                            Rectangle hr = getCellRect(hoveredRow, 0, true);
                            g2.setColor(ThemeUtils.isDark() ? new Color(255, 255, 255, 14) : new Color(0, 0, 0, 12));
                            g2.fillRoundRect(2, hr.y + 1, w, hr.height - 2, 6, 6);
                        }
                        // 2. 选中高亮（以左侧 Commit 为标准：四角圆润 arc: 6，淡雅半透明质感）
                        if (selRows != null) {
                            g2.setColor(ThemeUtils.isDark() ? new Color(45, 90, 150, 95) : new Color(53, 116, 240, 45));
                            for (int r : selRows) {
                                if (r >= 0 && r < getRowCount()) {
                                    Rectangle sr = getCellRect(r, 0, true);
                                    g2.fillRoundRect(2, sr.y + 1, w, sr.height - 2, 6, 6);
                                }
                            }
                        }
                    }
                } finally {
                    g2.dispose();
                }
                super.paintComponent(g);
            }
        };
        commitTable.setRowHeight(24);
        commitTable.setShowGrid(false);
        commitTable.setIntercellSpacing(new Dimension(0, 0));
        commitTable.setOpaque(false);
        commitTable.setSelectionBackground(new Color(0, 0, 0, 0));
        commitTable.putClientProperty(FlatClientProperties.STYLE,
                "selectionBackground: #00000000; " +
                "selectionInactiveBackground: #00000000; " +
                "showHorizontalLines: false; " +
                "showVerticalLines: false; " +
                "intercellSpacing: 0,0;");
        commitTable.setSelectionMode(ListSelectionModel.SINGLE_SELECTION);
        commitTable.setFont(FontUtils.getUIFont(Font.PLAIN, 12f));

        JTableHeader tableHeader = commitTable.getTableHeader();
        tableHeader.setReorderingAllowed(false);
        tableHeader.setOpaque(false);
        tableHeader.setBackground(new Color(0, 0, 0, 0));
        tableHeader.putClientProperty(FlatClientProperties.STYLE,
                "separatorColor: #00000000; bottomSeparatorColor: #00000000;");
        DefaultTableCellRenderer headerRenderer = new DefaultTableCellRenderer() {
            @Override
            public Component getTableCellRendererComponent(JTable table, Object value,
                                                           boolean isSelected, boolean hasFocus, int row, int column) {
                super.getTableCellRendererComponent(table, value, isSelected, hasFocus, row, column);
                setOpaque(false);
                setBackground(new Color(0, 0, 0, 0));
                setForeground(UIManager.getColor("Label.disabledForeground"));
                setFont(FontUtils.getUIFont(Font.BOLD, 11.5f));
                setHorizontalAlignment(SwingConstants.LEFT);
                setBorder(BorderFactory.createCompoundBorder(
                        BorderFactory.createMatteBorder(0, 0, 1, 0, ThemeUtils.getHeaderSeparatorColor()),
                        new EmptyBorder(4, 8, 4, 8)
                ));
                return this;
            }
        };
        tableHeader.setDefaultRenderer(headerRenderer);

        commitTable.getColumnModel().getColumn(0).setCellRenderer(new GitGraphSubjectCellRenderer());
        commitTable.getColumnModel().getColumn(0).setPreferredWidth(420);

        DefaultTableCellRenderer metaRenderer = new DefaultTableCellRenderer() {
            @Override
            public Component getTableCellRendererComponent(JTable table, Object value,
                                                           boolean isSelected, boolean hasFocus, int row, int column) {
                super.getTableCellRendererComponent(table, value, isSelected, hasFocus, row, column);
                setBorder(new EmptyBorder(0, 8, 0, 8));
                setOpaque(false);
                setBackground(new Color(0, 0, 0, 0));
                if (isSelected) {
                    setForeground(ThemeUtils.isDark() ? new Color(0xDF, 0xE1, 0xE5) : new Color(0x47, 0x55, 0x69));
                } else {
                    setForeground(UIManager.getColor("Label.disabledForeground"));
                }
                return this;
            }

            @Override
            protected void paintComponent(Graphics g) {
                setOpaque(false);
                super.paintComponent(g);
            }
        };
        commitTable.getColumnModel().getColumn(1).setCellRenderer(metaRenderer);
        commitTable.getColumnModel().getColumn(1).setPreferredWidth(120);
        commitTable.getColumnModel().getColumn(1).setMaxWidth(180);

        commitTable.getColumnModel().getColumn(2).setCellRenderer(metaRenderer);
        commitTable.getColumnModel().getColumn(2).setPreferredWidth(125);
        commitTable.getColumnModel().getColumn(2).setMaxWidth(160);

        JScrollPane commitScroll = new JScrollPane(commitTable) {
            @Override
            public void setColumnHeaderView(Component view) {
                super.setColumnHeaderView(view);
                if (getColumnHeader() != null) {
                    getColumnHeader().setOpaque(false);
                    getColumnHeader().setBackground(new Color(0, 0, 0, 0));
                }
            }
        };
        commitScroll.setBorder(BorderFactory.createEmptyBorder());
        commitScroll.setOpaque(false);
        commitScroll.getViewport().setOpaque(false);
        if (commitScroll.getColumnHeader() != null) {
            commitScroll.getColumnHeader().setOpaque(false);
            commitScroll.getColumnHeader().setBackground(new Color(0, 0, 0, 0));
        }
        ScrollBarUtils.applyIdeaScrollBar(commitScroll);
        commitsPane.add(commitScroll, BorderLayout.CENTER);

        // 3. 右栏：选中 Commit 的变更文件树（上）与 Commit 详情说明（下）
        JPanel detailsRightPane = new JPanel(new BorderLayout());
        detailsRightPane.setOpaque(false);
        detailsRightPane.setMinimumSize(new Dimension(200, 80));
        detailsRightPane.setPreferredSize(new Dimension(270, 240));
        detailsRightPane.setBorder(BorderFactory.createEmptyBorder());

        JPanel filesPanel = new JPanel(new BorderLayout(0, 4));
        filesPanel.setOpaque(false);

        JPanel filesHeader = new JPanel(new BorderLayout(4, 0));
        filesHeader.setOpaque(false);
        filesHeader.setBorder(new EmptyBorder(6, 8, 2, 8));
        commitFilesTitleLabel = new JLabel("Changes");
        commitFilesTitleLabel.setFont(FontUtils.getUIFont(Font.BOLD, 11.5f));
        commitFilesTitleLabel.setForeground(UIManager.getColor("Label.disabledForeground"));
        filesHeader.add(commitFilesTitleLabel, BorderLayout.WEST);

        openCommitDiffBtn = new JButton("Diff", AppIcons.EDIT.get(AppIcons.SIZE_TINY));
        openCommitDiffBtn.putClientProperty("JButton.buttonType", "toolBarButton");
        openCommitDiffBtn.setFont(FontUtils.getUIFont(Font.PLAIN, 11f));
        openCommitDiffBtn.setFocusable(false);
        filesHeader.add(openCommitDiffBtn, BorderLayout.EAST);
        filesPanel.add(filesHeader, BorderLayout.NORTH);

        commitFilesListModel = new DefaultListModel<>();
        commitFilesList = new HoverableList<>(commitFilesListModel);
        commitFilesList.setOpaque(false);
        commitFilesList.setSelectionBackground(new Color(0, 0, 0, 0));
        commitFilesList.putClientProperty(FlatClientProperties.STYLE,
                "selectionBackground: #00000000; selectionInactiveBackground: #00000000;");
        commitFilesList.setFixedCellHeight(24);
        commitFilesList.setCellRenderer(new CommitFileListCellRenderer());

        JScrollPane filesScroll = new JScrollPane(commitFilesList);
        filesScroll.setBorder( new EmptyBorder(0, 4, 4, 4));
        filesScroll.setOpaque(false);
        filesScroll.getViewport().setOpaque(false);
        filesScroll.setHorizontalScrollBarPolicy(JScrollPane.HORIZONTAL_SCROLLBAR_NEVER);
        ScrollBarUtils.applyIdeaScrollBar(filesScroll);
        filesPanel.add(filesScroll, BorderLayout.CENTER);

        commitDetailArea = new JTextArea();
        commitDetailArea.setUI(new FallbackTextAreaUI());
        commitDetailArea.setEditable(false);
        commitDetailArea.setLineWrap(true);
        commitDetailArea.setWrapStyleWord(true);
        commitDetailArea.setOpaque(false);
        commitDetailArea.setFont(FontUtils.getUIFont(Font.PLAIN, 11.5f));
        commitDetailArea.setBorder(new EmptyBorder(6, 8, 6, 8));

        JScrollPane detailScroll = new JScrollPane(commitDetailArea);
        detailScroll.setBorder(BorderFactory.createEmptyBorder());
        detailScroll.setOpaque(false);
        detailScroll.getViewport().setOpaque(false);
        ScrollBarUtils.applyIdeaScrollBar(detailScroll);

        JSplitPane rightVertSplit = createStyledSplitPane(JSplitPane.VERTICAL_SPLIT, filesPanel, detailScroll);
        rightVertSplit.setResizeWeight(0.6);
        detailsRightPane.add(rightVertSplit, BorderLayout.CENTER);

        // 组合左、中、右三栏
        JSplitPane leftCenterSplit = createStyledSplitPane(JSplitPane.HORIZONTAL_SPLIT, branchesPane, commitsPane);
        leftCenterSplit.setDividerLocation(185);
        leftCenterSplit.setResizeWeight(0.0);

        JSplitPane fullSplit = createStyledSplitPane(JSplitPane.HORIZONTAL_SPLIT, leftCenterSplit, detailsRightPane);
        fullSplit.setResizeWeight(0.75);
        return fullSplit;
    }

    private JComponent buildConsoleView() {
        JPanel panel = new JPanel(new BorderLayout(0, 4));
        panel.setOpaque(false);
        panel.setBorder(new EmptyBorder(6, 10, 6, 10));

        JPanel topRow = new JPanel(new BorderLayout());
        topRow.setOpaque(false);
        JLabel title = new JLabel("Git Command Console");
        title.setFont(FontUtils.getUIFont(Font.BOLD, 11.5f));
        title.setForeground(UIManager.getColor("Label.disabledForeground"));
        topRow.add(title, BorderLayout.WEST);

        clearConsoleBtn = new JButton("Clear");
        clearConsoleBtn.putClientProperty("JButton.buttonType", "toolBarButton");
        clearConsoleBtn.setFont(FontUtils.getUIFont(Font.PLAIN, 11f));
        clearConsoleBtn.setFocusable(false);
        topRow.add(clearConsoleBtn, BorderLayout.EAST);
        panel.add(topRow, BorderLayout.NORTH);

        consoleTextArea = new JTextArea();
        consoleTextArea.setUI(new FallbackTextAreaUI());
        consoleTextArea.setEditable(false);
        consoleTextArea.setLineWrap(true);
        consoleTextArea.setWrapStyleWord(true);
        consoleTextArea.setOpaque(false);
        consoleTextArea.setFont(FontUtils.getTerminalFont(Font.PLAIN, 11.5f));

        JScrollPane scroll = new JScrollPane(consoleTextArea);
        scroll.setBorder(BorderFactory.createEmptyBorder());
        scroll.setOpaque(false);
        scroll.getViewport().setOpaque(false);
        ScrollBarUtils.applyIdeaScrollBar(scroll);
        panel.add(scroll, BorderLayout.CENTER);
        return panel;
    }

    private void initEvents() {
        logTabBtn.addActionListener(e -> switchTab(true));
        consoleTabBtn.addActionListener(e -> {
            switchTab(false);
            refreshConsoleText();
        });

        refreshBtn.addActionListener(e -> refreshAllAsync());
        fetchBtn.addActionListener(e -> runGitRemoteAction("Fetch", true, false, false));
        pullBtn.addActionListener(e -> runGitRemoteAction("Pull", false, true, false));
        pushBtn.addActionListener(e -> runGitRemoteAction("Push", false, false, true));
        newBranchBtn.addActionListener(e -> promptNewBranch());
        minimizeBtn.addActionListener(e -> EventBusManager.post(new ToggleToolWindowEvent("GitLog")));

        clearConsoleBtn.addActionListener(e -> GitEnvironmentService.clearCommandLogs());
        GitEnvironmentService.addCommandLogListener(() -> SwingUtilities.invokeLater(this::refreshConsoleText));

        // 分支树点击过滤或双击检出
        branchTree.addTreeSelectionListener(e -> {
            TreePath path = e.getPath();
            if (path == null) return;
            DefaultMutableTreeNode node = (DefaultMutableTreeNode) path.getLastPathComponent();
            if (node == null || !node.isLeaf()) return;
            String raw = String.valueOf(node.getUserObject());
            String branch = extractCleanBranchName(raw);
            if (!branch.isBlank()) {
                if ("HEAD (Current Branch)".equals(raw)) {
                    selectedBranchFilter = "HEAD";
                } else if (isRemoteBranchNode(path)) {
                    String remoteName = getRemoteNameFromPath(path);
                    selectedBranchFilter = remoteName + "/" + branch;
                } else {
                    selectedBranchFilter = branch;
                }
                reloadCommitsAsync();
            }
        });

        branchTree.addMouseListener(new MouseAdapter() {
            private boolean popupTriggered = false;

            @Override
            public void mousePressed(MouseEvent e) {
                if (e.isPopupTrigger()) {
                    popupTriggered = true;
                    handleBranchTreePopup(e);
                }
            }

            @Override
            public void mouseReleased(MouseEvent e) {
                if (e.isPopupTrigger()) {
                    popupTriggered = true;
                    handleBranchTreePopup(e);
                }
            }

            @Override
            public void mouseClicked(MouseEvent e) {
                if (SwingUtilities.isRightMouseButton(e)) {
                    if (!popupTriggered) {
                        handleBranchTreePopup(e);
                    }
                    popupTriggered = false;
                } else if (SwingUtilities.isLeftMouseButton(e)) {
                    popupTriggered = false;
                    if (e.getClickCount() == 2) {
                        TreePath path = branchTree.getPathForLocation(e.getX(), e.getY());
                        if (path == null) return;
                        DefaultMutableTreeNode node = (DefaultMutableTreeNode) path.getLastPathComponent();
                        if (node != null && node.isLeaf()) {
                            String raw = String.valueOf(node.getUserObject());
                            if (!"HEAD (Current Branch)".equals(raw)) {
                                String branch = extractCleanBranchName(raw);
                                if (isRemoteBranchNode(path)) {
                                    checkoutRemoteBranch(getRemoteNameFromPath(path) + "/" + branch);
                                } else {
                                    checkoutBranchAsync(branch, false);
                                }
                            }
                        }
                    }
                }
            }

            private void handleBranchTreePopup(MouseEvent e) {
                TreePath path = branchTree.getPathForLocation(e.getX(), e.getY());
                if (path == null) return;
                branchTree.setSelectionPath(path);
                showBranchTreeContextMenu(branchTree, e.getX(), e.getY(), path);
            }
        });

        DocumentListener filterDocListener = new DocumentListener() {
            @Override
            public void insertUpdate(DocumentEvent e) {
                reloadCommitsAsync();
            }

            @Override
            public void removeUpdate(DocumentEvent e) {
                reloadCommitsAsync();
            }

            @Override
            public void changedUpdate(DocumentEvent e) {
                reloadCommitsAsync();
            }
        };
        logSearchField.getDocument().addDocumentListener(filterDocListener);

        branchSearchField.getDocument().addDocumentListener(new DocumentListener() {
            @Override
            public void insertUpdate(DocumentEvent e) {
                rebuildBranchTree(currentBranchInfo, branchSearchField.getText());
            }

            @Override
            public void removeUpdate(DocumentEvent e) {
                rebuildBranchTree(currentBranchInfo, branchSearchField.getText());
            }

            @Override
            public void changedUpdate(DocumentEvent e) {
                rebuildBranchTree(currentBranchInfo, branchSearchField.getText());
            }
        });

        branchFilterBtn.addSelectionListener(val -> {
            if (!updatingFilters && val != null) {
                selectedBranchFilter = val;
                reloadCommitsAsync();
            }
        });
        userFilterBtn.addSelectionListener(val -> {
            if (!updatingFilters && val != null) {
                selectedUserFilter = val;
                reloadCommitsAsync();
            }
        });
        dateFilterBtn.addSelectionListener(val -> {
            if (!updatingFilters && val != null) {
                selectedDateFilter = val;
                reloadCommitsAsync();
            }
        });

        // 选中某条 Commit 时，加载对应的变更文件清单与完整提交说明
        commitTable.getSelectionModel().addListSelectionListener(e -> {
            if (!e.getValueIsAdjusting()) {
                int row = commitTable.getSelectedRow();
                GitCommitRecord commit = commitTableModel.getCommitAt(row);
                loadSelectedCommitDetails(commit);
            }
        });

        commitTable.addMouseListener(new MouseAdapter() {
            private boolean popupTriggered = false;

            @Override
            public void mousePressed(MouseEvent e) {
                if (e.isPopupTrigger()) {
                    popupTriggered = true;
                    handleTablePopup(e);
                }
            }

            @Override
            public void mouseReleased(MouseEvent e) {
                if (e.isPopupTrigger()) {
                    popupTriggered = true;
                    handleTablePopup(e);
                }
            }

            @Override
            public void mouseClicked(MouseEvent e) {
                if (SwingUtilities.isRightMouseButton(e)) {
                    if (!popupTriggered) {
                        handleTablePopup(e);
                    }
                    popupTriggered = false;
                }
            }

            private void handleTablePopup(MouseEvent e) {
                int row = commitTable.rowAtPoint(e.getPoint());
                if (row >= 0 && row < commitTable.getRowCount()) {
                    if (!commitTable.isRowSelected(row)) {
                        commitTable.setRowSelectionInterval(row, row);
                    }
                    GitCommitRecord commit = commitTableModel.getCommitAt(row);
                    if (commit != null) {
                        showCommitTableContextMenu(commitTable, e.getX(), e.getY(), commit);
                    }
                }
            }
        });

        openCommitDiffBtn.addActionListener(e -> openDiffForSelectedCommitFile());
        commitFilesList.addMouseListener(new MouseAdapter() {
            private boolean popupTriggered = false;

            @Override
            public void mousePressed(MouseEvent e) {
                if (e.isPopupTrigger()) {
                    popupTriggered = true;
                    handleListPopup(e);
                }
            }

            @Override
            public void mouseReleased(MouseEvent e) {
                if (e.isPopupTrigger()) {
                    popupTriggered = true;
                    handleListPopup(e);
                }
            }

            @Override
            public void mouseClicked(MouseEvent e) {
                if (SwingUtilities.isRightMouseButton(e)) {
                    if (!popupTriggered) {
                        handleListPopup(e);
                    }
                    popupTriggered = false;
                } else if (SwingUtilities.isLeftMouseButton(e)) {
                    popupTriggered = false;
                    if (e.getClickCount() == 1) {
                        GitFileChange selected = commitFilesList.getSelectedValue();
                        if (selected != null) {
                            File repoDir = resolveRepoDir(loadSyncConfig());
                            File workingFile = new File(repoDir, selected.relativePath());
                            if (workingFile.exists()) {
                                EventBusManager.post(new OpenLocalFileEvent(workingFile));
                            }
                        }
                    } else if (e.getClickCount() == 2) {
                        openDiffForSelectedCommitFile();
                    }
                }
            }

            private void handleListPopup(MouseEvent e) {
                int idx = commitFilesList.locationToIndex(e.getPoint());
                if (idx >= 0 && idx < commitFilesListModel.size()) {
                    commitFilesList.setSelectedIndex(idx);
                    GitFileChange change = commitFilesListModel.getElementAt(idx);
                    if (change != null) {
                        showCommitFilesContextMenu(commitFilesList, e.getX(), e.getY(), change);
                    }
                }
            }
        });

        EventBusManager.subscribe(CloudSyncStateEvent.class, ev -> refreshAllAsync());
        EventBusManager.subscribe(LocalDataSavedEvent.class, ev -> refreshAllAsync());
    }

    private void switchTab(boolean showLog) {
        centerCardLayout.show(centerCardsPanel, showLog ? CARD_LOG : CARD_CONSOLE);
        styleTabButton(logTabBtn, showLog);
        styleTabButton(consoleTabBtn, !showLog);
    }

    /**
     * 异步全量刷新分支树与提交图谱。
     */
    public void refreshAllAsync() {
        CompletableFuture.runAsync(() -> {
            GitEnvironmentService gitService = getGitService();
            CloudSyncConfig cfg = loadSyncConfig();
            String gitPath = gitService.detectGitExecutable(cfg.getGitExecutablePath());
            if (gitPath.isBlank()) {
                return;
            }
            File repoDir = resolveRepoDir(cfg);
            String effectiveRemote = cfg.getEffectiveGitRemoteUrl();
            gitService.ensureRepository(gitPath, repoDir, effectiveRemote, cfg.getRepoBranch());
            SyncSnapshotAssembler assembler = getAssemblerSafely();
            if (assembler != null) {
                assembler.syncWorkingTreeFromRepositories(repoDir, cfg);
            }

            GitBranchInfo branchInfo = gitService.getBranchesAndTags(gitPath, repoDir);
            List<GitCommitRecord> commits = queryFilteredCommits(gitService, gitPath, repoDir);

            SwingUtilities.invokeLater(() -> {
                this.currentBranchInfo = branchInfo;
                logTabBtn.setText("Log: " + branchInfo.currentBranch());
                rebuildBranchTree(branchInfo, branchSearchField.getText());
                updateFilterDropdownOptions(branchInfo, commits);
                commitTableModel.setCommits(commits);
                if (!commits.isEmpty()) {
                    commitTable.setRowSelectionInterval(0, 0);
                } else {
                    loadSelectedCommitDetails(null);
                }
                refreshConsoleText();
            });

            // 自动加载远端分支：若本地尚未有 Remote 分支记录，但在有效仓库配置下，异步触发静默 fetch
            if (branchInfo.remoteBranches().isEmpty() && (!effectiveRemote.isBlank() || gitService.hasRemote(gitPath, repoDir, "origin"))) {
                fetchRemoteBranchesAsync(gitPath, repoDir, gitService);
            }
        }, AppExecutors.virtualExecutor());
    }

    private void fetchRemoteBranchesAsync(String gitPath, File repoDir, GitEnvironmentService gitService) {
        CompletableFuture.runAsync(() -> {
            GitEnvironmentService.GitExecResult fetchRes = gitService.fetch(gitPath, repoDir);
            if (fetchRes.isSuccess()) {
                GitBranchInfo updated = gitService.getBranchesAndTags(gitPath, repoDir);
                if (!updated.remoteBranches().isEmpty()) {
                    List<GitCommitRecord> updatedCommits = queryFilteredCommits(gitService, gitPath, repoDir);
                    SwingUtilities.invokeLater(() -> {
                        this.currentBranchInfo = updated;
                        rebuildBranchTree(updated, branchSearchField.getText());
                        updateFilterDropdownOptions(updated, updatedCommits);
                        commitTableModel.setCommits(updatedCommits);
                    });
                }
            }
        }, AppExecutors.virtualExecutor());
    }

    private void reloadCommitsAsync() {
        CompletableFuture.runAsync(() -> {
            GitEnvironmentService gitService = getGitService();
            CloudSyncConfig cfg = loadSyncConfig();
            String gitPath = gitService.detectGitExecutable(cfg.getGitExecutablePath());
            if (gitPath.isBlank()) return;
            File repoDir = resolveRepoDir(cfg);
            List<GitCommitRecord> commits = queryFilteredCommits(gitService, gitPath, repoDir);
            SwingUtilities.invokeLater(() -> {
                commitTableModel.setCommits(commits);
                if (!commits.isEmpty()) {
                    commitTable.setRowSelectionInterval(0, 0);
                } else {
                    loadSelectedCommitDetails(null);
                }
            });
        }, AppExecutors.virtualExecutor());
    }

    private List<GitCommitRecord> queryFilteredCommits(GitEnvironmentService gitService, String gitPath, File repoDir) {
        String since = switch (selectedDateFilter) {
            case "Today" -> "midnight";
            case "7 Days" -> "7 days ago";
            case "30 Days" -> "30 days ago";
            default -> "";
        };
        String search = logSearchField != null ? logSearchField.getText().trim() : "";
        List<GitCommitRecord> raw = gitService.getCommitLog(
                gitPath, repoDir, selectedBranchFilter, "", selectedUserFilter, since, 250);
        if (search.isEmpty()) {
            return raw;
        }
        String lower = search.toLowerCase();
        List<GitCommitRecord> filtered = new ArrayList<>();
        for (GitCommitRecord c : raw) {
            if (c.subject().toLowerCase().contains(lower)
                    || c.hash().toLowerCase().startsWith(lower)
                    || c.shortHash().toLowerCase().startsWith(lower)
                    || c.authorName().toLowerCase().contains(lower)) {
                filtered.add(c);
            }
        }
        return filtered;
    }

    private void rebuildBranchTree(GitBranchInfo info, String filterText) {
        branchRootNode.removeAllChildren();
        String kw = filterText != null ? filterText.trim().toLowerCase() : "";

        DefaultMutableTreeNode headNode = new DefaultMutableTreeNode("HEAD (Current Branch)");
        branchRootNode.add(headNode);

        DefaultMutableTreeNode localGroup = new DefaultMutableTreeNode("Local");
        for (String b : info.localBranches()) {
            if (kw.isEmpty() || b.toLowerCase().contains(kw)) {
                String label = b.equals(info.currentBranch()) ? ("★ " + b) : b;
                localGroup.add(new DefaultMutableTreeNode(label));
            }
        }
        branchRootNode.add(localGroup);

        DefaultMutableTreeNode remoteGroup = new DefaultMutableTreeNode("Remote");
        Map<String, DefaultMutableTreeNode> remoteNodes = new LinkedHashMap<>();
        for (String rb : info.remoteBranches()) {
            if (!kw.isEmpty() && !rb.toLowerCase().contains(kw)) {
                continue;
            }
            String remoteName = "origin";
            String branchName = rb;
            int slashIdx = rb.indexOf('/');
            if (slashIdx > 0) {
                remoteName = rb.substring(0, slashIdx);
                branchName = rb.substring(slashIdx + 1);
            }
            if ("HEAD".equals(branchName)) {
                continue;
            }
            DefaultMutableTreeNode rNode = remoteNodes.computeIfAbsent(remoteName, DefaultMutableTreeNode::new);
            String label = branchName.equals(info.currentBranch()) ? ("★ " + branchName) : branchName;
            rNode.add(new DefaultMutableTreeNode(label));
        }
        for (DefaultMutableTreeNode rNode : remoteNodes.values()) {
            remoteGroup.add(rNode);
        }
        // 如果远端暂无分支数据，但在仓库配置中有有效远程，展示 origin 节点与 IDEA 对齐
        if (remoteNodes.isEmpty()) {
            CloudSyncConfig cfg = loadSyncConfig();
            if (!cfg.getEffectiveGitRemoteUrl().isBlank()) {
                remoteGroup.add(new DefaultMutableTreeNode("origin"));
            }
        }
        branchRootNode.add(remoteGroup);

        DefaultMutableTreeNode tagGroup = new DefaultMutableTreeNode("Tags");
        for (String t : info.tags()) {
            if (kw.isEmpty() || t.toLowerCase().contains(kw)) {
                tagGroup.add(new DefaultMutableTreeNode(t));
            }
        }
        branchRootNode.add(tagGroup);

        branchTreeModel.reload();
        for (int i = 0; i < branchTree.getRowCount(); i++) {
            branchTree.expandRow(i);
        }
    }

    private void updateFilterDropdownOptions(GitBranchInfo branchInfo, List<GitCommitRecord> commits) {
        updatingFilters = true;
        try {
            branchFilterBtn.removeAllItems();
            branchFilterBtn.addItem("All");
            branchFilterBtn.addItem("HEAD");
            for (String b : branchInfo.localBranches()) {
                branchFilterBtn.addItem(b);
            }
            for (String rb : branchInfo.remoteBranches()) {
                branchFilterBtn.addItem(rb);
            }
            branchFilterBtn.setSelectedItem(selectedBranchFilter);

            Set<String> authors = new LinkedHashSet<>();
            for (GitCommitRecord c : commits) {
                if (c.authorName() != null && !c.authorName().isBlank()) {
                    authors.add(c.authorName());
                }
            }
            userFilterBtn.removeAllItems();
            userFilterBtn.addItem("All");
            for (String a : authors) {
                userFilterBtn.addItem(a);
            }
            userFilterBtn.setSelectedItem(selectedUserFilter);
        } finally {
            updatingFilters = false;
        }
    }

    private void loadSelectedCommitDetails(GitCommitRecord commit) {
        commitFilesListModel.clear();
        if (commit == null) {
            commitFilesTitleLabel.setText("Changes");
            commitDetailArea.setText("Select a commit in the log table to view changed files and commit details.");
            return;
        }

        StringBuilder sb = new StringBuilder();
        sb.append(commit.subject()).append("\n");
        if (commit.body() != null && !commit.body().isBlank()) {
            sb.append("\n").append(commit.body()).append("\n");
        }
        sb.append("\nCommit: ").append(commit.hash());
        sb.append("\nAuthor: ").append(commit.authorName()).append(" <").append(commit.authorEmail()).append(">");
        sb.append("\nDate:   ").append(commit.dateIso());
        if (!commit.parentHashes().isEmpty()) {
            sb.append("\nParent: ").append(String.join(", ", commit.parentHashes()));
        }
        commitDetailArea.setText(sb.toString());
        commitDetailArea.setCaretPosition(0);

        CompletableFuture.runAsync(() -> {
            GitEnvironmentService gitService = getGitService();
            CloudSyncConfig cfg = loadSyncConfig();
            String gitPath = gitService.detectGitExecutable(cfg.getGitExecutablePath());
            if (gitPath.isBlank()) return;
            File repoDir = resolveRepoDir(cfg);
            List<GitFileChange> files = gitService.getCommitChangedFiles(gitPath, repoDir, commit.hash());
            SwingUtilities.invokeLater(() -> {
                commitFilesTitleLabel.setText("Changes · " + files.size() + " files");
                commitFilesListModel.clear();
                for (GitFileChange f : files) {
                    commitFilesListModel.addElement(f);
                }
                if (!files.isEmpty()) {
                    commitFilesList.setSelectedIndex(0);
                }
            });
        }, AppExecutors.virtualExecutor());
    }

    private void openDiffForSelectedCommitFile() {
        int commitRow = commitTable.getSelectedRow();
        GitCommitRecord commit = commitTableModel.getCommitAt(commitRow);
        if (commit == null || commitFilesListModel.isEmpty()) {
            return;
        }
        int selectedFileIdx = Math.max(0, commitFilesList.getSelectedIndex());

        GitEnvironmentService gitService = getGitService();
        CloudSyncConfig cfg = loadSyncConfig();
        String gitPath = gitService.detectGitExecutable(cfg.getGitExecutablePath());
        File repoDir = resolveRepoDir(cfg);
        String parentRev = commit.parentHashes().isEmpty() ? "" : commit.parentHashes().get(0);

        List<DiffFileItem> diffItems = new ArrayList<>();
        for (int i = 0; i < commitFilesListModel.size(); i++) {
            GitFileChange fc = commitFilesListModel.getElementAt(i);
            String before = parentRev.isEmpty()
                    ? ""
                    : gitService.getFileContentAtRevision(gitPath, repoDir, parentRev, fc.path());
            String after = fc.status() == GitChangeStatus.DELETED
                    ? ""
                    : gitService.getFileContentAtRevision(gitPath, repoDir, commit.hash(), fc.path());
            String leftTitle = parentRev.isEmpty() ? "Empty (Initial Commit)" : ("Parent " + parentRev.substring(0, Math.min(7, parentRev.length())));
            String rightTitle = "Commit " + commit.shortHash() + " (" + commit.subject() + ")";
            diffItems.add(new DiffFileItem(fc.path(), leftTitle, before, rightTitle, after));
        }

        Window owner = mainWindow != null ? mainWindow : SwingUtilities.getWindowAncestor(this);
        GitDiffDialog.showDiff(owner, diffItems, selectedFileIdx);
    }

    private void runGitRemoteAction(String actionName, boolean isFetch, boolean isPull, boolean isPush) {
        Window owner = mainWindow != null ? mainWindow : SwingUtilities.getWindowAncestor(this);
        CompletableFuture.runAsync(() -> {
            GitEnvironmentService gitService = getGitService();
            CloudSyncConfig cfg = loadSyncConfig();
            String gitPath = gitService.detectGitExecutable(cfg.getGitExecutablePath());
            if (gitPath.isBlank()) {
                SwingUtilities.invokeLater(() -> ToastUtils.showError(owner, "Git executable not found"));
                return;
            }
            File repoDir = resolveRepoDir(cfg);
            String effectiveRemote = cfg.getEffectiveGitRemoteUrl();
            gitService.ensureRepository(gitPath, repoDir, effectiveRemote, cfg.getRepoBranch());
            String branch = currentBranchInfo.currentBranch();
            GitEnvironmentService.GitExecResult res;
            if (isFetch) {
                res = gitService.fetch(gitPath, repoDir);
            } else if (isPull) {
                res = gitService.pullRebase(gitPath, repoDir, branch);
                if (res.isSuccess()) {
                    SyncSnapshotAssembler assembler = getAssemblerSafely();
                    if (assembler != null) {
                        assembler.applyWorkingTreeFilesToRepositories(repoDir, List.of(
                                "sessions.json", "command_management.json", "key_management.json",
                                "project_management.json", "history.json", "playbooks.json"
                        ));
                    }
                }
            } else {
                res = gitService.push(gitPath, repoDir, branch);
            }

            SwingUtilities.invokeLater(() -> {
                if (res.isSuccess()) {
                    if (isPull && mainWindow != null) {
                        mainWindow.refreshData();
                    }
                    ToastUtils.showSuccess(owner, "Git " + actionName + " succeeded");
                    refreshAllAsync();
                } else {
                    ToastUtils.showError(owner, "Git " + actionName + " failed: " + res.getMergedOutput());
                }
            });
        }, AppExecutors.virtualExecutor());
    }

    private void promptNewBranch() {
        Window owner = mainWindow != null ? mainWindow : SwingUtilities.getWindowAncestor(this);
        String name = JOptionPane.showInputDialog(owner, "New branch name:", "Create New Branch", JOptionPane.PLAIN_MESSAGE);
        if (name != null && !name.isBlank()) {
            checkoutBranchAsync(name.trim(), true);
        }
    }

    private void checkoutBranchAsync(String branchName, boolean createNew) {
        Window owner = mainWindow != null ? mainWindow : SwingUtilities.getWindowAncestor(this);
        CompletableFuture.runAsync(() -> {
            GitEnvironmentService gitService = getGitService();
            CloudSyncConfig cfg = loadSyncConfig();
            String gitPath = gitService.detectGitExecutable(cfg.getGitExecutablePath());
            File repoDir = resolveRepoDir(cfg);
            GitEnvironmentService.GitExecResult res = gitService.checkoutBranch(gitPath, repoDir, branchName, createNew);
            SwingUtilities.invokeLater(() -> {
                if (res.isSuccess()) {
                    syncWorkingTreeToLocalRepoSafely(repoDir);
                    ToastUtils.showSuccess(owner, "Switched to branch " + branchName);
                    refreshAllAsync();
                } else {
                    ToastUtils.showError(owner, res.getMergedOutput());
                }
            });
        }, AppExecutors.virtualExecutor());
    }

    private void syncWorkingTreeToLocalRepoSafely(File repoDir) {
        SyncSnapshotAssembler assembler = getAssemblerSafely();
        if (assembler != null) {
            assembler.applyWorkingTreeFilesToRepositories(repoDir, List.of(
                    "sessions.json", "command_management.json", "key_management.json",
                    "project_management.json", "history.json", "playbooks.json"
            ));
        }
        if (mainWindow != null) {
            mainWindow.refreshData();
        }
        EventBusManager.post(new LocalDataSavedEvent("GitSync"));
    }

    private static JMenuItem createMenuItem(String text, Icon icon, Runnable action) {
        JMenuItem item = new JMenuItem(text, icon);
        item.setFont(FontUtils.getUIFont(Font.PLAIN, 12f));
        if (action != null) {
            item.addActionListener(e -> action.run());
        }
        return item;
    }

    private static JMenuItem createMenuItem(String text, Icon icon, KeyStroke accelerator, Runnable action) {
        JMenuItem item = createMenuItem(text, icon, action);
        if (accelerator != null) {
            item.setAccelerator(accelerator);
        }
        return item;
    }

    private void openDiffWithWorkingTree(String ref) {
        if (ref == null || ref.isBlank()) return;
        Window owner = mainWindow != null ? mainWindow : SwingUtilities.getWindowAncestor(this);
        CompletableFuture.runAsync(() -> {
            GitEnvironmentService gitService = getGitService();
            CloudSyncConfig cfg = loadSyncConfig();
            String gitPath = gitService.detectGitExecutable(cfg.getGitExecutablePath());
            if (gitPath.isBlank()) {
                SwingUtilities.invokeLater(() -> ToastUtils.showError(owner, "Git executable not found"));
                return;
            }
            File repoDir = resolveRepoDir(cfg);
            List<String> changedFiles = gitService.getDiffFileList(gitPath, repoDir, ref, null);
            if (changedFiles.isEmpty()) {
                SwingUtilities.invokeLater(() -> ToastUtils.showToast(owner, "No differences between '" + ref + "' and Working Tree"));
                return;
            }

            List<DiffFileItem> diffItems = new ArrayList<>();
            for (String file : changedFiles) {
                String before = gitService.getFileContentAtRevision(gitPath, repoDir, ref, file);
                String after = gitService.getWorkingTreeFileContent(repoDir, file);
                String leftTitle = ref + " (" + (ref.length() > 7 ? ref.substring(0, 7) : ref) + ")";
                String rightTitle = "Working Tree";
                diffItems.add(new DiffFileItem(file, leftTitle, before, rightTitle, after));
            }

            SwingUtilities.invokeLater(() -> GitDiffDialog.showDiff(owner, diffItems, 0));
        }, AppExecutors.virtualExecutor());
    }

    private void openCompareWithBranch(String targetRef, String currentBranch) {
        if (targetRef == null || currentBranch == null) return;
        Window owner = mainWindow != null ? mainWindow : SwingUtilities.getWindowAncestor(this);
        CompletableFuture.runAsync(() -> {
            GitEnvironmentService gitService = getGitService();
            CloudSyncConfig cfg = loadSyncConfig();
            String gitPath = gitService.detectGitExecutable(cfg.getGitExecutablePath());
            if (gitPath.isBlank()) {
                SwingUtilities.invokeLater(() -> ToastUtils.showError(owner, "Git executable not found"));
                return;
            }
            File repoDir = resolveRepoDir(cfg);
            List<String> changedFiles = gitService.getDiffFileList(gitPath, repoDir, currentBranch, targetRef);
            if (changedFiles.isEmpty()) {
                SwingUtilities.invokeLater(() -> ToastUtils.showToast(owner, "Branches '" + currentBranch + "' and '" + targetRef + "' are identical"));
                return;
            }

            List<DiffFileItem> diffItems = new ArrayList<>();
            for (String file : changedFiles) {
                String leftContent = gitService.getFileContentAtRevision(gitPath, repoDir, currentBranch, file);
                String rightContent = gitService.getFileContentAtRevision(gitPath, repoDir, targetRef, file);
                diffItems.add(new DiffFileItem(file, currentBranch, leftContent, targetRef, rightContent));
            }

            SwingUtilities.invokeLater(() -> GitDiffDialog.showDiff(owner, diffItems, 0));
        }, AppExecutors.virtualExecutor());
    }

    private void promptNewBranchFrom(String baseRef) {
        Window owner = mainWindow != null ? mainWindow : SwingUtilities.getWindowAncestor(this);
        String title = "New Branch from '" + baseRef + "'";
        String name = JOptionPane.showInputDialog(owner, "Enter new branch name:", title, JOptionPane.PLAIN_MESSAGE);
        if (name == null || name.isBlank()) return;

        CompletableFuture.runAsync(() -> {
            GitEnvironmentService gitService = getGitService();
            CloudSyncConfig cfg = loadSyncConfig();
            String gitPath = gitService.detectGitExecutable(cfg.getGitExecutablePath());
            File repoDir = resolveRepoDir(cfg);
            GitEnvironmentService.GitExecResult res = gitService.execGit(gitPath, repoDir, List.of("checkout", "-b", name.trim(), baseRef.trim()), 10);
            SwingUtilities.invokeLater(() -> {
                if (res.isSuccess()) {
                    syncWorkingTreeToLocalRepoSafely(repoDir);
                    ToastUtils.showSuccess(owner, "Created and switched to branch " + name.trim());
                    refreshAllAsync();
                } else {
                    ToastUtils.showError(owner, "Failed to create branch: " + res.getMergedOutput());
                }
            });
        }, AppExecutors.virtualExecutor());
    }

    private void checkoutAndRebaseOnto(String branchToCheckout, String ontoBranch) {
        Window owner = mainWindow != null ? mainWindow : SwingUtilities.getWindowAncestor(this);
        CompletableFuture.runAsync(() -> {
            GitEnvironmentService gitService = getGitService();
            CloudSyncConfig cfg = loadSyncConfig();
            String gitPath = gitService.detectGitExecutable(cfg.getGitExecutablePath());
            File repoDir = resolveRepoDir(cfg);
            GitEnvironmentService.GitExecResult coRes;
            if (branchToCheckout.contains("/")) {
                String localName = branchToCheckout.substring(branchToCheckout.indexOf('/') + 1);
                coRes = gitService.execGit(gitPath, repoDir, List.of("checkout", "-B", localName, branchToCheckout), 10);
            } else {
                coRes = gitService.execGit(gitPath, repoDir, List.of("checkout", branchToCheckout), 10);
            }
            if (!coRes.isSuccess()) {
                SwingUtilities.invokeLater(() -> ToastUtils.showError(owner, "Checkout failed: " + coRes.getMergedOutput()));
                return;
            }
            GitEnvironmentService.GitExecResult rbRes = gitService.rebase(gitPath, repoDir, ontoBranch);
            SwingUtilities.invokeLater(() -> {
                if (rbRes.isSuccess()) {
                    syncWorkingTreeToLocalRepoSafely(repoDir);
                    ToastUtils.showToast(owner, "Checked out and rebased onto " + ontoBranch);
                    refreshAllAsync();
                } else {
                    ToastUtils.showError(owner, "Rebase failed:\n" + rbRes.getMergedOutput());
                }
            });
        }, AppExecutors.virtualExecutor());
    }

    private void checkoutRemoteBranch(String fullRemoteBranch) {
        Window owner = mainWindow != null ? mainWindow : SwingUtilities.getWindowAncestor(this);
        CompletableFuture.runAsync(() -> {
            GitEnvironmentService gitService = getGitService();
            CloudSyncConfig cfg = loadSyncConfig();
            String gitPath = gitService.detectGitExecutable(cfg.getGitExecutablePath());
            File repoDir = resolveRepoDir(cfg);
            String localName = fullRemoteBranch.contains("/")
                    ? fullRemoteBranch.substring(fullRemoteBranch.indexOf('/') + 1)
                    : fullRemoteBranch;
            boolean localExists = currentBranchInfo.localBranches().contains(localName);
            GitEnvironmentService.GitExecResult res;
            if (localExists) {
                res = gitService.checkoutBranch(gitPath, repoDir, localName, false);
            } else {
                res = gitService.execGit(gitPath, repoDir, List.of("checkout", "--track", fullRemoteBranch), 10);
                if (!res.isSuccess()) {
                    res = gitService.execGit(gitPath, repoDir, List.of("checkout", "-b", localName, fullRemoteBranch), 10);
                }
            }
            GitEnvironmentService.GitExecResult finalRes = res;
            SwingUtilities.invokeLater(() -> {
                if (finalRes.isSuccess()) {
                    syncWorkingTreeToLocalRepoSafely(repoDir);
                    ToastUtils.showSuccess(owner, "Switched to branch " + localName);
                    refreshAllAsync();
                } else {
                    ToastUtils.showError(owner, finalRes.getMergedOutput());
                }
            });
        }, AppExecutors.virtualExecutor());
    }

    private void promptMergeIntoCurrent(String targetRef) {
        Window owner = mainWindow != null ? mainWindow : SwingUtilities.getWindowAncestor(this);
        String currentBranch = currentBranchInfo.currentBranch();
        int opt = JOptionPane.showConfirmDialog(owner,
                "Merge '" + targetRef + "' into current branch '" + currentBranch + "'?",
                "Merge",
                JOptionPane.YES_NO_OPTION);
        if (opt != JOptionPane.YES_OPTION) return;

        CompletableFuture.runAsync(() -> {
            GitEnvironmentService gitService = getGitService();
            CloudSyncConfig cfg = loadSyncConfig();
            String gitPath = gitService.detectGitExecutable(cfg.getGitExecutablePath());
            File repoDir = resolveRepoDir(cfg);
            GitEnvironmentService.GitExecResult res = gitService.merge(gitPath, repoDir, targetRef);
            SwingUtilities.invokeLater(() -> {
                if (res.isSuccess()) {
                    syncWorkingTreeToLocalRepoSafely(repoDir);
                    ToastUtils.showToast(owner, "Merged '" + targetRef + "' into '" + currentBranch + "'");
                    refreshAllAsync();
                } else {
                    ToastUtils.showError(owner, "Merge failed:\n" + res.getMergedOutput());
                }
            });
        }, AppExecutors.virtualExecutor());
    }

    private void promptRebaseCurrentOnto(String targetRef) {
        Window owner = mainWindow != null ? mainWindow : SwingUtilities.getWindowAncestor(this);
        String currentBranch = currentBranchInfo.currentBranch();
        int opt = JOptionPane.showConfirmDialog(owner,
                "Rebase current branch '" + currentBranch + "' onto '" + targetRef + "'?",
                "Rebase",
                JOptionPane.YES_NO_OPTION);
        if (opt != JOptionPane.YES_OPTION) return;

        CompletableFuture.runAsync(() -> {
            GitEnvironmentService gitService = getGitService();
            CloudSyncConfig cfg = loadSyncConfig();
            String gitPath = gitService.detectGitExecutable(cfg.getGitExecutablePath());
            File repoDir = resolveRepoDir(cfg);
            GitEnvironmentService.GitExecResult res = gitService.rebase(gitPath, repoDir, targetRef);
            SwingUtilities.invokeLater(() -> {
                if (res.isSuccess()) {
                    syncWorkingTreeToLocalRepoSafely(repoDir);
                    ToastUtils.showToast(owner, "Rebased '" + currentBranch + "' onto '" + targetRef + "'");
                    refreshAllAsync();
                } else {
                    ToastUtils.showError(owner, "Rebase failed:\n" + res.getMergedOutput());
                }
            });
        }, AppExecutors.virtualExecutor());
    }

    private void pullIntoCurrent(String remote, String branch, boolean rebase) {
        Window owner = mainWindow != null ? mainWindow : SwingUtilities.getWindowAncestor(this);
        String currentBranch = currentBranchInfo.currentBranch();
        CompletableFuture.runAsync(() -> {
            GitEnvironmentService gitService = getGitService();
            CloudSyncConfig cfg = loadSyncConfig();
            String gitPath = gitService.detectGitExecutable(cfg.getGitExecutablePath());
            File repoDir = resolveRepoDir(cfg);
            GitEnvironmentService.GitExecResult res = gitService.pullBranch(gitPath, repoDir, remote, branch, rebase);
            SwingUtilities.invokeLater(() -> {
                if (res.isSuccess()) {
                    syncWorkingTreeToLocalRepoSafely(repoDir);
                    ToastUtils.showToast(owner, "Pulled " + remote + "/" + branch + " into " + currentBranch + (rebase ? " (Rebase)" : " (Merge)"));
                    refreshAllAsync();
                } else {
                    ToastUtils.showError(owner, "Pull failed:\n" + res.getMergedOutput());
                }
            });
        }, AppExecutors.virtualExecutor());
    }

    private void promptNewWorktree(String ref) {
        Window owner = mainWindow != null ? mainWindow : SwingUtilities.getWindowAncestor(this);
        JFileChooser chooser = new JFileChooser();
        chooser.setDialogTitle("New Worktree from '" + ref + "'");
        chooser.setFileSelectionMode(JFileChooser.DIRECTORIES_ONLY);
        if (chooser.showOpenDialog(owner) == JFileChooser.APPROVE_OPTION) {
            File selectedDir = chooser.getSelectedFile();
            if (selectedDir != null) {
                CompletableFuture.runAsync(() -> {
                    GitEnvironmentService gitService = getGitService();
                    CloudSyncConfig cfg = loadSyncConfig();
                    String gitPath = gitService.detectGitExecutable(cfg.getGitExecutablePath());
                    File repoDir = resolveRepoDir(cfg);
                    GitEnvironmentService.GitExecResult res = gitService.addWorktree(gitPath, repoDir, selectedDir.getAbsolutePath(), ref);
                    SwingUtilities.invokeLater(() -> {
                        if (res.isSuccess()) {
                            ToastUtils.showToast(owner, "Worktree created at " + selectedDir.getName());
                            refreshAllAsync();
                        } else {
                            ToastUtils.showError(owner, "Failed to create worktree: " + res.getMergedOutput());
                        }
                    });
                }, AppExecutors.virtualExecutor());
            }
        }
    }

    private void promptRenameBranch(String oldName) {
        Window owner = mainWindow != null ? mainWindow : SwingUtilities.getWindowAncestor(this);
        String newName = JOptionPane.showInputDialog(owner, "Rename branch '" + oldName + "' to:", oldName);
        if (newName == null || newName.isBlank() || newName.trim().equals(oldName)) {
            return;
        }
        CompletableFuture.runAsync(() -> {
            GitEnvironmentService gitService = getGitService();
            CloudSyncConfig cfg = loadSyncConfig();
            String gitPath = gitService.detectGitExecutable(cfg.getGitExecutablePath());
            File repoDir = resolveRepoDir(cfg);
            GitEnvironmentService.GitExecResult res = gitService.renameBranch(gitPath, repoDir, oldName, newName.trim());
            SwingUtilities.invokeLater(() -> {
                if (res.isSuccess()) {
                    ToastUtils.showToast(owner, "Renamed branch to '" + newName.trim() + "'");
                    refreshAllAsync();
                } else {
                    ToastUtils.showError(owner, "Failed to rename: " + res.getMergedOutput());
                }
            });
        }, AppExecutors.virtualExecutor());
    }

    private void promptDelete(String name, boolean isRemote, String remoteName, boolean isTag) {
        Window owner = mainWindow != null ? mainWindow : SwingUtilities.getWindowAncestor(this);
        String targetDesc = isTag ? ("tag '" + name + "'") : (isRemote ? ("remote branch '" + remoteName + "/" + name + "'") : ("branch '" + name + "'"));
        int opt = JOptionPane.showConfirmDialog(owner,
                "Are you sure you want to delete " + targetDesc + "?",
                "Delete " + (isTag ? "Tag" : "Branch"),
                JOptionPane.YES_NO_OPTION,
                JOptionPane.WARNING_MESSAGE);
        if (opt != JOptionPane.YES_OPTION) {
            return;
        }

        CompletableFuture.runAsync(() -> {
            GitEnvironmentService gitService = getGitService();
            CloudSyncConfig cfg = loadSyncConfig();
            String gitPath = gitService.detectGitExecutable(cfg.getGitExecutablePath());
            File repoDir = resolveRepoDir(cfg);
            GitEnvironmentService.GitExecResult res;
            if (isTag) {
                res = gitService.deleteTag(gitPath, repoDir, name);
            } else if (isRemote) {
                res = gitService.deleteRemoteBranch(gitPath, repoDir, remoteName, name);
            } else {
                res = gitService.deleteBranch(gitPath, repoDir, name, false);
                if (!res.isSuccess() && res.getMergedOutput().contains("not fully merged")) {
                    int forceOpt = JOptionPane.showConfirmDialog(owner,
                            "Branch '" + name + "' is not fully merged. Force delete (-D)?",
                            "Force Delete",
                            JOptionPane.YES_NO_OPTION,
                            JOptionPane.WARNING_MESSAGE);
                    if (forceOpt == JOptionPane.YES_OPTION) {
                        res = gitService.deleteBranch(gitPath, repoDir, name, true);
                    }
                }
            }

            GitEnvironmentService.GitExecResult finalRes = res;
            SwingUtilities.invokeLater(() -> {
                if (finalRes.isSuccess()) {
                    ToastUtils.showToast(owner, "Deleted " + targetDesc);
                    refreshAllAsync();
                } else {
                    ToastUtils.showError(owner, "Failed to delete: " + finalRes.getMergedOutput());
                }
            });
        }, AppExecutors.virtualExecutor());
    }

    private void pushTagToOrigin(String tagName) {
        Window owner = mainWindow != null ? mainWindow : SwingUtilities.getWindowAncestor(this);
        CompletableFuture.runAsync(() -> {
            GitEnvironmentService gitService = getGitService();
            CloudSyncConfig cfg = loadSyncConfig();
            String gitPath = gitService.detectGitExecutable(cfg.getGitExecutablePath());
            File repoDir = resolveRepoDir(cfg);
            GitEnvironmentService.GitExecResult res = gitService.pushTag(gitPath, repoDir, "origin", tagName);
            SwingUtilities.invokeLater(() -> {
                if (res.isSuccess()) {
                    ToastUtils.showToast(owner, "Pushed tag '" + tagName + "' to origin");
                } else {
                    ToastUtils.showError(owner, "Failed to push tag: " + res.getMergedOutput());
                }
            });
        }, AppExecutors.virtualExecutor());
    }

    private void promptResetCurrentBranch(String targetSha) {
        Window owner = mainWindow != null ? mainWindow : SwingUtilities.getWindowAncestor(this);
        String[] options = {"Mixed (Keep local changes)", "Soft (Keep staged changes)", "Hard (Discard all changes)"};
        int choice = JOptionPane.showOptionDialog(owner,
                "Reset current branch to revision " + (targetSha.length() > 7 ? targetSha.substring(0, 7) : targetSha) + "?",
                "Reset Current Branch",
                JOptionPane.DEFAULT_OPTION,
                JOptionPane.WARNING_MESSAGE,
                null,
                options,
                options[0]);
        if (choice < 0 || choice > 2) return;
        String mode = switch (choice) {
            case 1 -> "soft";
            case 2 -> "hard";
            default -> "mixed";
        };

        CompletableFuture.runAsync(() -> {
            GitEnvironmentService gitService = getGitService();
            CloudSyncConfig cfg = loadSyncConfig();
            String gitPath = gitService.detectGitExecutable(cfg.getGitExecutablePath());
            File repoDir = resolveRepoDir(cfg);
            GitEnvironmentService.GitExecResult res = gitService.reset(gitPath, repoDir, mode, targetSha);
            SwingUtilities.invokeLater(() -> {
                if (res.isSuccess()) {
                    syncWorkingTreeToLocalRepoSafely(repoDir);
                    ToastUtils.showToast(owner, "Reset current branch (" + mode + ") to " + (targetSha.length() > 7 ? targetSha.substring(0, 7) : targetSha));
                    refreshAllAsync();
                } else {
                    ToastUtils.showError(owner, "Reset failed: " + res.getMergedOutput());
                }
            });
        }, AppExecutors.virtualExecutor());
    }

    private void promptRevertCommit(String targetSha) {
        Window owner = mainWindow != null ? mainWindow : SwingUtilities.getWindowAncestor(this);
        String shortSha = targetSha.length() > 7 ? targetSha.substring(0, 7) : targetSha;
        int opt = JOptionPane.showConfirmDialog(owner,
                "Revert commit " + shortSha + "?",
                "Revert Commit",
                JOptionPane.YES_NO_OPTION);
        if (opt != JOptionPane.YES_OPTION) return;

        CompletableFuture.runAsync(() -> {
            GitEnvironmentService gitService = getGitService();
            CloudSyncConfig cfg = loadSyncConfig();
            String gitPath = gitService.detectGitExecutable(cfg.getGitExecutablePath());
            File repoDir = resolveRepoDir(cfg);
            GitEnvironmentService.GitExecResult res = gitService.revert(gitPath, repoDir, targetSha);
            SwingUtilities.invokeLater(() -> {
                if (res.isSuccess()) {
                    syncWorkingTreeToLocalRepoSafely(repoDir);
                    ToastUtils.showToast(owner, "Reverted commit " + shortSha);
                    refreshAllAsync();
                } else {
                    ToastUtils.showError(owner, "Revert failed:\n" + res.getMergedOutput());
                }
            });
        }, AppExecutors.virtualExecutor());
    }

    private void promptCreateTag(String targetSha) {
        Window owner = mainWindow != null ? mainWindow : SwingUtilities.getWindowAncestor(this);
        String tagName = JOptionPane.showInputDialog(owner, "Enter tag name:", "New Tag", JOptionPane.PLAIN_MESSAGE);
        if (tagName == null || tagName.isBlank()) return;

        CompletableFuture.runAsync(() -> {
            GitEnvironmentService gitService = getGitService();
            CloudSyncConfig cfg = loadSyncConfig();
            String gitPath = gitService.detectGitExecutable(cfg.getGitExecutablePath());
            File repoDir = resolveRepoDir(cfg);
            GitEnvironmentService.GitExecResult res = gitService.createTag(gitPath, repoDir, tagName.trim(), targetSha);
            SwingUtilities.invokeLater(() -> {
                if (res.isSuccess()) {
                    ToastUtils.showToast(owner, "Created tag '" + tagName.trim() + "'");
                    refreshAllAsync();
                } else {
                    ToastUtils.showError(owner, "Failed to create tag: " + res.getMergedOutput());
                }
            });
        }, AppExecutors.virtualExecutor());
    }

    private void copyToClipboard(String text, String successMsg) {
        if (text == null || text.isBlank()) return;
        Toolkit.getDefaultToolkit().getSystemClipboard().setContents(new StringSelection(text), null);
        Window owner = mainWindow != null ? mainWindow : SwingUtilities.getWindowAncestor(this);
        ToastUtils.showToast(owner, successMsg);
    }

    private void showBranchTreeContextMenu(Component invoker, int x, int y, TreePath path) {
        if (invoker == null || !invoker.isShowing() || path == null) return;
        DefaultMutableTreeNode node = (DefaultMutableTreeNode) path.getLastPathComponent();
        if (node == null) return;
        String raw = String.valueOf(node.getUserObject());

        if (isLocalBranchNode(path)) {
            String branch = extractCleanBranchName(raw);
            String currentBranch = currentBranchInfo.currentBranch();
            boolean isCurrent = branch.equals(currentBranch);
            showLocalBranchMenu(invoker, x, y, branch, isCurrent);
        } else if (isRemoteBranchNode(path)) {
            String branch = extractCleanBranchName(raw);
            String remoteName = getRemoteNameFromPath(path);
            showRemoteBranchMenu(invoker, x, y, remoteName, branch);
        } else if (isTagNode(path)) {
            showTagMenu(invoker, x, y, raw);
        } else if (isHeadNode(path)) {
            String currentBranch = currentBranchInfo.currentBranch();
            showLocalBranchMenu(invoker, x, y, currentBranch.isBlank() ? "HEAD" : currentBranch, true);
        } else if (path.getPathCount() == 3 && "Remote".equals(String.valueOf(((DefaultMutableTreeNode) path.getPathComponent(1)).getUserObject()))) {
            JPopupMenu menu = new JPopupMenu();
            menu.add(createMenuItem("Fetch", AppIcons.DOWNLOAD.get(AppIcons.SIZE_SMALL), () -> runGitRemoteAction("Fetch", true, false, false)));
            CloudSyncConfig cfg = loadSyncConfig();
            if (!cfg.getEffectiveGitRemoteUrl().isBlank()) {
                menu.add(createMenuItem("Remote URL: " + cfg.getEffectiveGitRemoteUrl(), AppIcons.CLOUD_SYNC.get(AppIcons.SIZE_SMALL), null));
            }
            menu.show(invoker, x, y);
        }
    }

    private void showLocalBranchMenu(Component invoker, int x, int y, String branch, boolean isCurrent) {
        JPopupMenu menu = new JPopupMenu();
        String currentBranch = currentBranchInfo.currentBranch();

        if (isCurrent) {
            menu.add(createMenuItem("New Branch from '" + branch + "'...", AppIcons.CLOUD_SYNC.get(AppIcons.SIZE_SMALL), () -> promptNewBranchFrom(branch)));
            menu.add(createMenuItem("Show Diff with Working Tree", AppIcons.EYE.get(AppIcons.SIZE_SMALL), () -> openDiffWithWorkingTree(branch)));
            menu.add(createMenuItem("New Worktree from '" + branch + "'...", AppIcons.FOLDER.get(AppIcons.SIZE_SMALL), () -> promptNewWorktree(branch)));
            menu.addSeparator();
            menu.add(createMenuItem("Update", AppIcons.DOWNLOAD.get(AppIcons.SIZE_SMALL), () -> runGitRemoteAction("Pull", false, true, false)));
            menu.add(createMenuItem("Push...", AppIcons.UPLOAD.get(AppIcons.SIZE_SMALL),
                    KeyStroke.getKeyStroke(KeyEvent.VK_K, Toolkit.getDefaultToolkit().getMenuShortcutKeyMaskEx() | InputEvent.SHIFT_DOWN_MASK),
                    () -> runGitRemoteAction("Push", false, false, true)));

            CloudSyncConfig cfg = loadSyncConfig();
            String effectiveRemote = "origin";
            JMenu trackedMenu = new JMenu("Tracked Branch '" + effectiveRemote + "/" + branch + "'");
            trackedMenu.setFont(FontUtils.getUIFont(Font.PLAIN, 12f));
            trackedMenu.setIcon(AppIcons.CLOUD_SYNC.get(AppIcons.SIZE_SMALL));
            JMenuItem retrackItem = createMenuItem("Set Upstream to '" + effectiveRemote + "/" + branch + "'", null, () -> {
                CompletableFuture.runAsync(() -> {
                    GitEnvironmentService gitService = getGitService();
                    String gitPath = gitService.detectGitExecutable(cfg.getGitExecutablePath());
                    File repoDir = resolveRepoDir(cfg);
                    gitService.execGit(gitPath, repoDir, List.of("branch", "--set-upstream-to=" + effectiveRemote + "/" + branch, branch), 5);
                    SwingUtilities.invokeLater(() -> ToastUtils.showToast(invoker, "Upstream set to " + effectiveRemote + "/" + branch));
                }, AppExecutors.virtualExecutor());
            });
            trackedMenu.add(retrackItem);
            menu.add(trackedMenu);

            menu.addSeparator();
            menu.add(createMenuItem("Rename...", AppIcons.EDIT.get(AppIcons.SIZE_SMALL),
                    KeyStroke.getKeyStroke(KeyEvent.VK_F2, 0),
                    () -> promptRenameBranch(branch)));
        } else {
            menu.add(createMenuItem("Checkout", AppIcons.SWITCH_RIGHT.get(AppIcons.SIZE_SMALL), () -> checkoutBranchAsync(branch, false)));
            menu.add(createMenuItem("New Branch from '" + branch + "'...", AppIcons.CLOUD_SYNC.get(AppIcons.SIZE_SMALL), () -> promptNewBranchFrom(branch)));
            menu.add(createMenuItem("Checkout and Rebase onto '" + currentBranch + "'", AppIcons.SWITCH_LEFT.get(AppIcons.SIZE_SMALL), () -> checkoutAndRebaseOnto(branch, currentBranch)));
            menu.addSeparator();
            menu.add(createMenuItem("Compare with '" + currentBranch + "'", AppIcons.EYE.get(AppIcons.SIZE_SMALL), () -> openCompareWithBranch(branch, currentBranch)));
            menu.add(createMenuItem("Show Diff with Working Tree", AppIcons.EYE.get(AppIcons.SIZE_SMALL), () -> openDiffWithWorkingTree(branch)));
            menu.addSeparator();
            menu.add(createMenuItem("Rebase '" + currentBranch + "' onto '" + branch + "'", AppIcons.SWITCH_LEFT.get(AppIcons.SIZE_SMALL), () -> promptRebaseCurrentOnto(branch)));
            menu.add(createMenuItem("Merge '" + branch + "' into '" + currentBranch + "'", AppIcons.CLOUD_SYNC.get(AppIcons.SIZE_SMALL), () -> promptMergeIntoCurrent(branch)));
            menu.addSeparator();
            menu.add(createMenuItem("New Worktree from '" + branch + "'...", AppIcons.FOLDER.get(AppIcons.SIZE_SMALL), () -> promptNewWorktree(branch)));
            menu.addSeparator();
            menu.add(createMenuItem("Push...", AppIcons.UPLOAD.get(AppIcons.SIZE_SMALL),
                    KeyStroke.getKeyStroke(KeyEvent.VK_K, Toolkit.getDefaultToolkit().getMenuShortcutKeyMaskEx() | InputEvent.SHIFT_DOWN_MASK),
                    () -> {
                        CompletableFuture.runAsync(() -> {
                            GitEnvironmentService gitService = getGitService();
                            CloudSyncConfig c = loadSyncConfig();
                            String gp = gitService.detectGitExecutable(c.getGitExecutablePath());
                            File rd = resolveRepoDir(c);
                            gitService.push(gp, rd, branch);
                            SwingUtilities.invokeLater(() -> ToastUtils.showToast(invoker, "Pushed branch " + branch));
                        }, AppExecutors.virtualExecutor());
                    }));
            menu.addSeparator();
            menu.add(createMenuItem("Rename...", AppIcons.EDIT.get(AppIcons.SIZE_SMALL),
                    KeyStroke.getKeyStroke(KeyEvent.VK_F2, 0),
                    () -> promptRenameBranch(branch)));
            menu.add(createMenuItem("Delete", AppIcons.CLOSE_ROUNDED.get(AppIcons.SIZE_SMALL),
                    KeyStroke.getKeyStroke(KeyEvent.VK_BACK_SPACE, 0),
                    () -> promptDelete(branch, false, "", false)));
        }

        menu.show(invoker, x, y);
    }

    private void showRemoteBranchMenu(Component invoker, int x, int y, String remoteName, String branchName) {
        JPopupMenu menu = new JPopupMenu();
        String fullRemote = remoteName + "/" + branchName;
        String currentBranch = currentBranchInfo.currentBranch();

        menu.add(createMenuItem("Checkout", AppIcons.SWITCH_RIGHT.get(AppIcons.SIZE_SMALL), () -> checkoutRemoteBranch(fullRemote)));
        menu.add(createMenuItem("New Branch from '" + fullRemote + "'...", AppIcons.CLOUD_SYNC.get(AppIcons.SIZE_SMALL), () -> promptNewBranchFrom(fullRemote)));
        menu.add(createMenuItem("Checkout and Rebase onto '" + currentBranch + "'", AppIcons.SWITCH_LEFT.get(AppIcons.SIZE_SMALL), () -> checkoutAndRebaseOnto(fullRemote, currentBranch)));
        menu.addSeparator();
        menu.add(createMenuItem("Compare with '" + currentBranch + "'", AppIcons.EYE.get(AppIcons.SIZE_SMALL), () -> openCompareWithBranch(fullRemote, currentBranch)));
        menu.add(createMenuItem("Show Diff with Working Tree", AppIcons.EYE.get(AppIcons.SIZE_SMALL), () -> openDiffWithWorkingTree(fullRemote)));
        menu.addSeparator();
        menu.add(createMenuItem("Rebase '" + currentBranch + "' onto '" + fullRemote + "'", AppIcons.SWITCH_LEFT.get(AppIcons.SIZE_SMALL), () -> promptRebaseCurrentOnto(fullRemote)));
        menu.add(createMenuItem("Merge '" + fullRemote + "' into '" + currentBranch + "'", AppIcons.CLOUD_SYNC.get(AppIcons.SIZE_SMALL), () -> promptMergeIntoCurrent(fullRemote)));
        menu.addSeparator();
        menu.add(createMenuItem("New Worktree from '" + fullRemote + "'...", AppIcons.FOLDER.get(AppIcons.SIZE_SMALL), () -> promptNewWorktree(fullRemote)));
        menu.addSeparator();
        menu.add(createMenuItem("Pull into '" + currentBranch + "' Using Rebase", AppIcons.DOWNLOAD.get(AppIcons.SIZE_SMALL), () -> pullIntoCurrent(remoteName, branchName, true)));
        menu.add(createMenuItem("Pull into '" + currentBranch + "' Using Merge", AppIcons.DOWNLOAD.get(AppIcons.SIZE_SMALL), () -> pullIntoCurrent(remoteName, branchName, false)));
        menu.addSeparator();
        menu.add(createMenuItem("Delete", AppIcons.CLOSE_ROUNDED.get(AppIcons.SIZE_SMALL), () -> promptDelete(branchName, true, remoteName, false)));

        menu.show(invoker, x, y);
    }

    private void showTagMenu(Component invoker, int x, int y, String tagName) {
        JPopupMenu menu = new JPopupMenu();
        String currentBranch = currentBranchInfo.currentBranch();

        menu.add(createMenuItem("Checkout", AppIcons.SWITCH_RIGHT.get(AppIcons.SIZE_SMALL), () -> checkoutBranchAsync(tagName, false)));
        menu.add(createMenuItem("Show Diff with Working Tree", AppIcons.EYE.get(AppIcons.SIZE_SMALL), () -> openDiffWithWorkingTree(tagName)));
        menu.add(createMenuItem("Merge '" + tagName + "' into '" + currentBranch + "'", AppIcons.CLOUD_SYNC.get(AppIcons.SIZE_SMALL), () -> promptMergeIntoCurrent(tagName)));
        menu.add(createMenuItem("New Worktree from '" + tagName + "'...", AppIcons.FOLDER.get(AppIcons.SIZE_SMALL), () -> promptNewWorktree(tagName)));
        menu.add(createMenuItem("Push to origin", AppIcons.UPLOAD.get(AppIcons.SIZE_SMALL), () -> pushTagToOrigin(tagName)));
        menu.add(createMenuItem("Delete", AppIcons.CLOSE_ROUNDED.get(AppIcons.SIZE_SMALL), () -> promptDelete(tagName, false, "", true)));

        menu.show(invoker, x, y);
    }

    private void showCommitTableContextMenu(Component invoker, int x, int y, GitCommitRecord commit) {
        if (invoker == null || !invoker.isShowing() || commit == null) return;
        JPopupMenu menu = new JPopupMenu();
        String shortHash = commit.shortHash();
        String fullHash = commit.hash();

        menu.add(createMenuItem("Checkout Revision '" + shortHash + "'", AppIcons.SWITCH_RIGHT.get(AppIcons.SIZE_SMALL), () -> checkoutBranchAsync(fullHash, false)));
        menu.add(createMenuItem("New Branch from Here...", AppIcons.CLOUD_SYNC.get(AppIcons.SIZE_SMALL), () -> promptNewBranchFrom(fullHash)));
        menu.add(createMenuItem("New Tag...", AppIcons.EDIT.get(AppIcons.SIZE_SMALL), () -> promptCreateTag(fullHash)));
        menu.addSeparator();
        menu.add(createMenuItem("Show Diff with Working Tree", AppIcons.EYE.get(AppIcons.SIZE_SMALL), () -> openDiffWithWorkingTree(fullHash)));
        menu.addSeparator();
        menu.add(createMenuItem("Reset Current Branch to Here...", AppIcons.SWITCH_LEFT.get(AppIcons.SIZE_SMALL), () -> promptResetCurrentBranch(fullHash)));
        menu.add(createMenuItem("Revert Commit", AppIcons.CLOSE_ROUNDED.get(AppIcons.SIZE_SMALL), () -> promptRevertCommit(fullHash)));
        menu.addSeparator();
        menu.add(createMenuItem("Copy Revision Number", AppIcons.FILE.get(AppIcons.SIZE_SMALL), () -> copyToClipboard(fullHash, "Copied revision number " + shortHash)));
        menu.add(createMenuItem("Copy Commit Message", AppIcons.FILE.get(AppIcons.SIZE_SMALL), () -> copyToClipboard(commit.subject() + (commit.body() != null && !commit.body().isBlank() ? ("\n\n" + commit.body()) : ""), "Copied commit message")));

        menu.show(invoker, x, y);
    }

    private void showCommitFilesContextMenu(Component invoker, int x, int y, GitFileChange change) {
        if (invoker == null || !invoker.isShowing() || change == null) return;
        JPopupMenu menu = new JPopupMenu();
        menu.add(createMenuItem("Show Diff", AppIcons.EYE.get(AppIcons.SIZE_SMALL),
                KeyStroke.getKeyStroke(KeyEvent.VK_ENTER, 0),
                this::openDiffForSelectedCommitFile));
        menu.add(createMenuItem("Open in Editor", AppIcons.EDIT.get(AppIcons.SIZE_SMALL), () -> {
            File repoDir = resolveRepoDir(loadSyncConfig());
            File workingFile = new File(repoDir, change.relativePath());
            if (workingFile.exists()) {
                EventBusManager.post(new OpenLocalFileEvent(workingFile));
            } else {
                ToastUtils.showToast(invoker, "File does not exist in working tree");
            }
        }));
        menu.addSeparator();
        menu.add(createMenuItem("Copy File Path", AppIcons.FILE.get(AppIcons.SIZE_SMALL), () -> copyToClipboard(change.relativePath(), "Copied file path: " + change.relativePath())));

        menu.show(invoker, x, y);
    }

    private static boolean isLocalBranchNode(TreePath path) {
        if (path == null || path.getPathCount() != 3) return false;
        Object groupNode = path.getPathComponent(1);
        return groupNode instanceof DefaultMutableTreeNode dmt && "Local".equals(String.valueOf(dmt.getUserObject()));
    }

    private static boolean isTagNode(TreePath path) {
        if (path == null || path.getPathCount() != 3) return false;
        Object groupNode = path.getPathComponent(1);
        return groupNode instanceof DefaultMutableTreeNode dmt && "Tags".equals(String.valueOf(dmt.getUserObject()));
    }

    private static boolean isHeadNode(TreePath path) {
        if (path == null || path.getPathCount() < 2) return false;
        Object node = path.getPathComponent(1);
        return node instanceof DefaultMutableTreeNode dmt && String.valueOf(dmt.getUserObject()).startsWith("HEAD");
    }

    private void refreshConsoleText() {
        if (consoleTextArea == null) return;
        List<GitCommandLogEntry> logs = GitEnvironmentService.getCommandLogs();
        StringBuilder sb = new StringBuilder();
        SimpleDateFormat fmt = new SimpleDateFormat("HH:mm:ss");
        for (GitCommandLogEntry entry : logs) {
            sb.append("[").append(fmt.format(new Date(entry.timestampMs()))).append("] ")
                    .append(entry.commandLine())
                    .append("  (").append(entry.durationMs()).append("ms, exit=").append(entry.exitCode()).append(")\n");
            if (entry.output() != null && !entry.output().isBlank()) {
                sb.append(entry.output()).append("\n");
            }
            sb.append("\n");
        }
        consoleTextArea.setText(sb.toString());
    }

    private static String extractCleanBranchName(String raw) {
        if (raw == null) return "";
        String clean = raw.trim();
        if (clean.startsWith("★ ")) {
            clean = clean.substring(2).trim();
        }
        return clean;
    }

    private static boolean isRemoteBranchNode(TreePath path) {
        if (path == null || path.getPathCount() < 4) return false;
        Object groupNode = path.getPathComponent(1);
        return groupNode != null && "Remote".equals(String.valueOf(((DefaultMutableTreeNode) groupNode).getUserObject()));
    }

    private static String getRemoteNameFromPath(TreePath path) {
        if (path == null || path.getPathCount() < 4) return "origin";
        Object remoteNode = path.getPathComponent(2);
        return remoteNode != null ? String.valueOf(((DefaultMutableTreeNode) remoteNode).getUserObject()) : "origin";
    }

    // ==================== 辅助 UI 工厂与渲染器 ====================

    private static JButton createTabButton(String text, boolean active) {
        JButton btn = new JButton(text);
        btn.putClientProperty("JButton.buttonType", "toolBarButton");
        btn.setFocusable(false);
        btn.setCursor(Cursor.getPredefinedCursor(Cursor.HAND_CURSOR));
        styleTabButton(btn, active);
        return btn;
    }

    private static void styleTabButton(JButton btn, boolean active) {
        btn.setFont(FontUtils.getUIFont(active ? Font.BOLD : Font.PLAIN, 12f));
        btn.setForeground(active ? ThemeUtils.getInfoColor() : UIManager.getColor("Label.disabledForeground"));
    }

    private static JButton createIconToolbarBtn(AppIcons icon, String tooltip) {
        JButton btn = new JButton(icon.get(AppIcons.SIZE_SMALL));
        btn.putClientProperty("JButton.buttonType", "toolBarButton");
        btn.setToolTipText(tooltip);
        btn.setFocusable(false);
        btn.setCursor(Cursor.getPredefinedCursor(Cursor.HAND_CURSOR));
        return btn;
    }

    private static JButton createTextToolbarBtn(String text, AppIcons icon) {
        JButton btn = new JButton(text, icon.get(AppIcons.SIZE_TINY));
        btn.putClientProperty("JButton.buttonType", "toolBarButton");
        btn.setFont(FontUtils.getUIFont(Font.PLAIN, 11.5f));
        btn.setFocusable(false);
        btn.setCursor(Cursor.getPredefinedCursor(Cursor.HAND_CURSOR));
        return btn;
    }

    private static JComponent createVerticalDivider() {
        JPanel div = new JPanel() {
            @Override
            protected void paintComponent(Graphics g) {
                g.setColor(ThemeUtils.getHeaderSeparatorColor());
                g.drawLine(0, 2, 0, getHeight() - 3);
            }
        };
        div.setOpaque(false);
        div.setPreferredSize(new Dimension(1, 16));
        return div;
    }

    private static JSplitPane createStyledSplitPane(int orientation, Component left, Component right) {
        JSplitPane sp = new JSplitPane(orientation, left, right);
        sp.setOpaque(false);
        sp.setBorder(BorderFactory.createEmptyBorder());
        sp.setDividerSize(5);
        sp.setContinuousLayout(true);
        sp.putClientProperty("JSplitPane.style", "plain");
        sp.putClientProperty("JSplitPane.gripDotCount", 0);
        sp.setUI(new BasicSplitPaneUI() {
            @Override
            public BasicSplitPaneDivider createDefaultDivider() {
                BasicSplitPaneDivider divider = new BasicSplitPaneDivider(this) {
                    @Override
                    public void paint(Graphics g) {
                        g.setColor(ThemeUtils.getHeaderSeparatorColor());
                        if (orientation == JSplitPane.HORIZONTAL_SPLIT) {
                            int x = getWidth() / 2;
                            g.drawLine(x, 0, x, getHeight());
                        } else {
                            int y = getHeight() / 2;
                            g.drawLine(0, y, getWidth(), y);
                        }
                    }
                };
                divider.setBorder(BorderFactory.createEmptyBorder());
                return divider;
            }
        });
        return sp;
    }

    @Override
    protected void paintComponent(Graphics g) {
        AreaWallpaperRenderer renderer = AreaWallpaperRenderer.forArea(AreaType.SFTP);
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

    private static GitEnvironmentService getGitService() {
        try {
            GitEnvironmentService s = AppContext.getService(GitEnvironmentService.class);
            if (s != null) return s;
        } catch (Exception ignored) {
        }
        return new GitEnvironmentService();
    }

    private static SyncSnapshotAssembler getAssemblerSafely() {
        try {
            return AppContext.getService(SyncSnapshotAssembler.class);
        } catch (Exception ignored) {
            return null;
        }
    }

    private static CloudSyncConfig loadSyncConfig() {
        AppConfig appCfg = AppConfigManager.loadConfig();
        return (appCfg != null && appCfg.getCloudSync() != null) ? appCfg.getCloudSync() : new CloudSyncConfig();
    }

    private static File resolveRepoDir(CloudSyncConfig cfg) {
        String custom = cfg != null ? cfg.getGitLocalRepoDir() : "";
        return new File((custom != null && !custom.isBlank()) ? custom : AppConstants.DEFAULT_GIT_LOCAL_REPO_DIR);
    }

    public JTable getCommitTable() {
        return commitTable;
    }

    public JTree getBranchTree() {
        return branchTree;
    }

    // ==================== 内部数据模型与 IDEA 拓扑渲染器 ====================

    private static final class CommitLogTableModel extends AbstractTableModel {
        private static final String[] COLUMNS = {"Commit", "Author", "Date"};
        private List<GitCommitRecord> commits = List.of();
        private List<Integer> commitLanes = List.of();

        public void setCommits(List<GitCommitRecord> list) {
            this.commits = list != null ? new ArrayList<>(list) : List.of();
            this.commitLanes = computeGraphLanes(this.commits);
            fireTableDataChanged();
        }

        public GitCommitRecord getCommitAt(int row) {
            if (row >= 0 && row < commits.size()) {
                return commits.get(row);
            }
            return null;
        }

        public int getLaneAt(int row) {
            if (row >= 0 && row < commitLanes.size()) {
                return commitLanes.get(row);
            }
            return 0;
        }

        private static List<Integer> computeGraphLanes(List<GitCommitRecord> commits) {
            List<Integer> lanes = new ArrayList<>(commits.size());
            List<String> activeHeads = new ArrayList<>();
            for (GitCommitRecord c : commits) {
                int lane = activeHeads.indexOf(c.hash());
                if (lane < 0) {
                    lane = activeHeads.indexOf(null);
                    if (lane < 0) {
                        lane = activeHeads.size();
                        activeHeads.add(c.hash());
                    } else {
                        activeHeads.set(lane, c.hash());
                    }
                }
                lanes.add(lane);
                if (!c.parentHashes().isEmpty()) {
                    activeHeads.set(lane, c.parentHashes().get(0));
                    for (int p = 1; p < c.parentHashes().size(); p++) {
                        String mergeParent = c.parentHashes().get(p);
                        if (!activeHeads.contains(mergeParent)) {
                            activeHeads.add(mergeParent);
                        }
                    }
                } else {
                    activeHeads.set(lane, null);
                }
            }
            return lanes;
        }

        @Override
        public int getRowCount() {
            return commits.size();
        }

        @Override
        public int getColumnCount() {
            return COLUMNS.length;
        }

        @Override
        public String getColumnName(int column) {
            return COLUMNS[column];
        }

        @Override
        public Object getValueAt(int rowIndex, int columnIndex) {
            GitCommitRecord c = commits.get(rowIndex);
            return switch (columnIndex) {
                case 0 -> c;
                case 1 -> c.authorName();
                case 2 -> c.formattedDate();
                default -> "";
            };
        }
    }

    /**
     * 1:1 复刻 IDEA Git Log 第一列（彩色拓扑节点连线 + 分支胶囊徽标 + 提交说明）的自定义渲染器。
     */
    private final class GitGraphSubjectCellRenderer extends JPanel implements javax.swing.table.TableCellRenderer {
        private GitCommitRecord commit;
        private int rowIndex;
        private int laneIndex;
        private boolean selected;

        private GitGraphSubjectCellRenderer() {
            setOpaque(false);
        }

        @Override
        public Component getTableCellRendererComponent(JTable table, Object value,
                                                       boolean isSelected, boolean hasFocus, int row, int column) {
            this.commit = (value instanceof GitCommitRecord c) ? c : null;
            this.rowIndex = row;
            this.laneIndex = commitTableModel.getLaneAt(row);
            this.selected = isSelected;
            setOpaque(false);
            return this;
        }

        @Override
        protected void paintComponent(Graphics g) {
            super.paintComponent(g);
            if (commit == null) return;

            Graphics2D g2 = (Graphics2D) g.create();
            try {
                g2.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
                g2.setRenderingHint(RenderingHints.KEY_TEXT_ANTIALIASING, RenderingHints.VALUE_TEXT_ANTIALIAS_ON);

                int h = getHeight();
                int laneSpacing = 14;
                int baseX = 12 + (laneIndex % 4) * laneSpacing;
                int centerY = h / 2;

                Color laneColor = GRAPH_LANE_COLORS[laneIndex % GRAPH_LANE_COLORS.length];
                g2.setStroke(new BasicStroke(1.8f));
                g2.setColor(laneColor);

                // 绘制上下拓扑连接线
                if (rowIndex > 0) {
                    g2.drawLine(baseX, 0, baseX, centerY);
                }
                if (rowIndex < commitTableModel.getRowCount() - 1) {
                    int nextLane = commitTableModel.getLaneAt(rowIndex + 1);
                    int nextX = 12 + (nextLane % 4) * laneSpacing;
                    g2.drawLine(baseX, centerY, nextX, h);
                }

                // 绘制当前 Commit 圆点
                g2.fillOval(baseX - 4, centerY - 4, 8, 8);

                int cursorX = 32 + Math.min(laneIndex, 3) * laneSpacing;

                Color textColor = selected
                        ? (ThemeUtils.isDark() ? Color.WHITE : new Color(0x1E, 0x29, 0x3B))
                        : UIManager.getColor("Label.foreground");

                // 绘制分支与 Tag 引用胶囊徽标（如 main, origin/main）
                g2.setFont(FontUtils.getUIFont(Font.BOLD, 10.5f));
                FontMetrics badgeFm = g2.getFontMetrics();
                for (String ref : commit.refs()) {
                    int textW = badgeFm.stringWidth(ref);
                    int pillW = textW + 12;
                    int pillH = 16;
                    int pillY = (h - pillH) / 2;

                    boolean isRemote = ref.contains("/");
                    Color pillBg = isRemote
                            ? new Color(0x98, 0x76, 0xAA, 55)
                            : new Color(0x35, 0x74, 0xF0, 55);
                    Color pillBorder = isRemote
                            ? new Color(0x98, 0x76, 0xAA, 160)
                            : new Color(0x35, 0x74, 0xF0, 160);

                    g2.setColor(pillBg);
                    g2.fill(new RoundRectangle2D.Float(cursorX, pillY, pillW, pillH, 6, 6));
                    g2.setColor(pillBorder);
                    g2.setStroke(new BasicStroke(1f));
                    g2.draw(new RoundRectangle2D.Float(cursorX, pillY, pillW, pillH, 6, 6));

                    g2.setColor(textColor);
                    g2.drawString(ref, cursorX + 6, pillY + badgeFm.getAscent() + 1);
                    cursorX += pillW + 6;
                }

                // 绘制提交标题 Subject
                g2.setFont(FontUtils.getUIFont(Font.PLAIN, 12f));
                FontMetrics fm = g2.getFontMetrics();
                g2.setColor(textColor);
                g2.drawString(commit.subject(), cursorX, (h + fm.getAscent() - fm.getDescent()) / 2);
            } finally {
                g2.dispose();
            }
        }
    }

    private static final class BranchTreeCellRenderer extends DefaultTreeCellRenderer {
        private boolean isSelected;

        BranchTreeCellRenderer() {
            setOpaque(false);
            setBorderSelectionColor(null);
            setBackgroundSelectionColor(new Color(0, 0, 0, 0));
            setBackgroundNonSelectionColor(new Color(0, 0, 0, 0));
            setBorder(new EmptyBorder(1, 4, 1, 6));
        }

        @Override
        public Component getTreeCellRendererComponent(JTree tree, Object value, boolean sel,
                                                      boolean expanded, boolean leaf, int row, boolean hasFocus) {
            super.getTreeCellRendererComponent(tree, value, sel, expanded, leaf, row, hasFocus);
            this.isSelected = sel;
            setOpaque(false);
            setBackgroundSelectionColor(new Color(0, 0, 0, 0));
            setBackgroundNonSelectionColor(new Color(0, 0, 0, 0));
            setBorderSelectionColor(null);
            String text = String.valueOf(value);
            if (!leaf) {
                setIcon(AppIcons.FOLDER.get(AppIcons.SIZE_TINY));
                setFont(FontUtils.getUIFont(Font.BOLD, 11.5f));
                setForeground(isSelected
                        ? (ThemeUtils.isDark() ? Color.WHITE : new Color(0x1E, 0x29, 0x3B))
                        : UIManager.getColor("Label.foreground"));
            } else {
                setIcon(AppIcons.CLOUD_SYNC.get(AppIcons.SIZE_TINY,
                        text.startsWith("★") ? new Color(0xE0, 0xA8, 0x2E) : ThemeUtils.getInfoColor()));
                setFont(FontUtils.getUIFont(text.startsWith("★") ? Font.BOLD : Font.PLAIN, 12f));
                setForeground(isSelected
                        ? (ThemeUtils.isDark() ? Color.WHITE : new Color(0x1E, 0x29, 0x3B))
                        : UIManager.getColor("Label.foreground"));
            }
            return this;
        }

        @Override
        protected void paintComponent(Graphics g) {
            if (isSelected) {
                Graphics2D g2 = (Graphics2D) g.create();
                try {
                    g2.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
                    g2.setColor(ThemeUtils.isDark() ? new Color(45, 90, 150, 95) : new Color(53, 116, 240, 45));
                    g2.fillRoundRect(1, 1, getWidth() - 2, getHeight() - 2, 6, 6);
                } finally {
                    g2.dispose();
                }
            }
            super.paintComponent(g);
        }
    }

    private static class HoverableList<T> extends JList<T> {
        private int hoveredIndex = -1;

        HoverableList(ListModel<T> dataModel) {
            super(dataModel);
            addMouseMotionListener(new MouseMotionAdapter() {
                @Override
                public void mouseMoved(MouseEvent e) {
                    int idx = locationToIndex(e.getPoint());
                    if (idx >= 0) {
                        Rectangle r = getCellBounds(idx, idx);
                        if (r == null || !r.contains(e.getPoint())) {
                            idx = -1;
                        }
                    }
                    if (idx != hoveredIndex) {
                        hoveredIndex = idx;
                        repaint();
                    }
                }
            });
            addMouseListener(new MouseAdapter() {
                @Override
                public void mouseExited(MouseEvent e) {
                    if (hoveredIndex != -1) {
                        hoveredIndex = -1;
                        repaint();
                    }
                }
            });
        }

        public int getHoveredIndex() {
            return hoveredIndex;
        }
    }

    private static final class CommitFileListCellRenderer extends JPanel implements ListCellRenderer<GitFileChange> {
        private final JLabel nameLabel = new JLabel();
        private final JLabel statsLabel = new JLabel();
        private boolean isSelected;
        private boolean isHovered;

        private CommitFileListCellRenderer() {
            super(new BorderLayout(6, 0));
            setOpaque(false);
            setBorder(new EmptyBorder(2, 8, 2, 8));
            nameLabel.setFont(FontUtils.getUIFont(Font.PLAIN, 12f));
            statsLabel.setFont(FontUtils.getUIFont(Font.PLAIN, 11f));
            add(nameLabel, BorderLayout.CENTER);
            add(statsLabel, BorderLayout.EAST);
        }

        @Override
        public Component getListCellRendererComponent(JList<? extends GitFileChange> list, GitFileChange value,
                                                      int index, boolean isSelected, boolean cellHasFocus) {
            this.isSelected = isSelected;
            this.isHovered = (list instanceof HoverableList<?> hl) && (index == hl.getHoveredIndex()) && !isSelected;
            setOpaque(false);
            if (value != null) {
                nameLabel.setIcon(AppIcons.FILE.get(AppIcons.SIZE_TINY, resolveGitStatusColor(value.status())));
                nameLabel.setText(value.getFileName());
                if (isSelected) {
                    nameLabel.setForeground(ThemeUtils.isDark() ? Color.WHITE : resolveGitStatusColor(value.status()));
                    statsLabel.setForeground(ThemeUtils.isDark() ? new Color(0xDF, 0xE1, 0xE5) : UIManager.getColor("Label.disabledForeground"));
                } else {
                    nameLabel.setForeground(resolveGitStatusColor(value.status()));
                    statsLabel.setForeground(UIManager.getColor("Label.disabledForeground"));
                }
                statsLabel.setText("+" + value.addedLines() + " -" + value.deletedLines());
            }
            return this;
        }

        @Override
        protected void paintComponent(Graphics g) {
            if (isSelected || isHovered) {
                Graphics2D g2 = (Graphics2D) g.create();
                try {
                    g2.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
                    if (isSelected) {
                        g2.setColor(ThemeUtils.isDark() ? new Color(45, 90, 150, 95) : new Color(53, 116, 240, 45));
                    } else {
                        g2.setColor(ThemeUtils.isDark() ? new Color(255, 255, 255, 14) : new Color(0, 0, 0, 12));
                    }
                    g2.fillRoundRect(2, 1, getWidth() - 4, getHeight() - 2, 6, 6);
                } finally {
                    g2.dispose();
                }
            }
            super.paintComponent(g);
        }

        static Color resolveGitStatusColor(GitChangeStatus status) {
            boolean isDark = ThemeUtils.isDark();
            return switch (status) {
                case ADDED, UNTRACKED -> isDark ? new Color(0x62, 0x97, 0x55) : new Color(0x06, 0x7D, 0x17);
                case DELETED -> isDark ? new Color(0x80, 0x80, 0x80) : new Color(0x6C, 0x70, 0x7E);
                default -> isDark ? new Color(0x68, 0x97, 0xBB) : new Color(0x00, 0x33, 0xB3);
            };
        }
    }
}
