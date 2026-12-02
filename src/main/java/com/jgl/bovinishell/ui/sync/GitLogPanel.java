package com.jgl.bovinishell.ui.sync;

import com.formdev.flatlaf.FlatClientProperties;
import com.jgl.bovinishell.config.AppConstants;
import com.jgl.bovinishell.config.AppIcons;
import com.jgl.bovinishell.core.EventBusManager;
import com.jgl.bovinishell.core.event.AppConfigChangedEvent;
import com.jgl.bovinishell.core.event.CloudSyncStateEvent;
import com.jgl.bovinishell.core.event.OpenLocalFileEvent;
import com.jgl.bovinishell.core.event.ToggleToolWindowEvent;
import com.jgl.bovinishell.sync.git.GitEnvironmentService;
import com.jgl.bovinishell.sync.model.SyncStatus;
import com.jgl.bovinishell.sync.git.GitEnvironmentService.GitBranchInfo;
import com.jgl.bovinishell.sync.git.GitEnvironmentService.GitCommandLogEntry;
import com.jgl.bovinishell.sync.git.GitEnvironmentService.GitCommitRecord;
import com.jgl.bovinishell.sync.git.GitEnvironmentService.GitFileChange;
import com.jgl.bovinishell.model.AreaType;
import com.jgl.bovinishell.ui.AreaWallpaperRenderer;
import com.jgl.bovinishell.ui.ThemeRefreshable;
import com.jgl.bovinishell.ui.components.FallbackTextAreaUI;
import com.jgl.bovinishell.ui.dialog.DialogWallpaperSupport;
import com.jgl.bovinishell.ui.MainWindow;
import com.jgl.bovinishell.ui.components.DropdownSelectButton;
import com.jgl.bovinishell.ui.components.RoundedCardPanel;
import com.jgl.bovinishell.utils.FontUtils;
import com.jgl.bovinishell.utils.ScrollBarUtils;
import com.jgl.bovinishell.utils.ThemeUtils;
import com.jgl.bovinishell.utils.ToastUtils;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import javax.swing.BorderFactory;
import javax.swing.DefaultListModel;
import javax.swing.JButton;
import javax.swing.JComponent;
import javax.swing.JLabel;
import javax.swing.JList;
import javax.swing.JPanel;
import javax.swing.JScrollPane;
import javax.swing.JSplitPane;
import javax.swing.JTable;
import javax.swing.JTextArea;
import javax.swing.JTextField;
import javax.swing.JTree;
import javax.swing.ListSelectionModel;
import javax.swing.SwingConstants;
import javax.swing.SwingUtilities;
import javax.swing.UIManager;
import javax.swing.border.EmptyBorder;
import javax.swing.event.DocumentEvent;
import javax.swing.event.DocumentListener;
import javax.swing.plaf.basic.BasicSplitPaneDivider;
import javax.swing.plaf.basic.BasicSplitPaneUI;
import javax.swing.table.DefaultTableCellRenderer;
import javax.swing.tree.DefaultMutableTreeNode;
import javax.swing.tree.DefaultTreeModel;
import javax.swing.tree.TreePath;
import java.awt.BorderLayout;
import java.awt.CardLayout;
import java.awt.Color;
import java.awt.Component;
import java.awt.Container;
import java.awt.Cursor;
import java.awt.Dimension;
import java.awt.FlowLayout;
import java.awt.Font;
import java.awt.Graphics;
import java.awt.Graphics2D;
import java.awt.GridBagConstraints;
import java.awt.GridBagLayout;
import java.awt.Insets;
import java.awt.Point;
import java.awt.Rectangle;
import java.awt.RenderingHints;
import java.awt.Window;
import java.awt.event.KeyAdapter;
import java.awt.event.KeyEvent;
import java.awt.event.MouseAdapter;
import java.awt.event.MouseEvent;
import java.awt.event.MouseMotionAdapter;
import java.beans.Beans;
import java.io.File;
import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Date;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * 1:1 复刻 IntelliJ IDEA 底部「Git (Log + Console)」工具窗口面板 (GitLogPanel)。
 * <p>
 * 采用清晰的 MVP (Model-View-Presenter) 架构设计：
 * <ul>
 *   <li><b>View</b>: {@link GitLogPanel} 实现 {@link GitLogView}，负责 UI 构建、毛玻璃渲染及用户手势监听；</li>
 *   <li><b>Presenter</b>: {@link GitLogPresenter}，统筹异步 Git CLI 调用、多条件过滤、分支合并重置与提交对比；</li>
 *   <li><b>Menu Helper</b>: {@link GitLogContextMenuHelper}，封装分支树、表格及变更文件的右键上下文菜单；</li>
 *   <li><b>Renderers &amp; Models</b>: {@link CommitLogTableModel}、{@link GitGraphSubjectCellRenderer}、
 *       {@link BranchTreeCellRenderer}、{@link CommitFileListCellRenderer} 与 {@link HoverableList}。</li>
 * </ul>
 */
public class GitLogPanel extends RoundedCardPanel implements GitLogView, ThemeRefreshable {
    private static final Logger log = LoggerFactory.getLogger(GitLogPanel.class);

    private static final String CARD_LOG = "card_log";
    private static final String CARD_CONSOLE = "card_console";

    private final MainWindow mainWindow;
    private final GitLogPresenter presenter;

    // 顶栏与标签切换
    private JButton logTabBtn;
    private JButton consoleTabBtn;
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
    private JTextField consoleInputField;
    private JButton runConsoleCmdBtn;

    private String selectedBranchFilter = "All";
    private String selectedUserFilter = "All";
    private String selectedDateFilter = "All";
    private boolean updatingFilters = false;

    public GitLogPanel() {
        this(null);
    }

    public GitLogPanel(MainWindow mainWindow) {
        this.mainWindow = mainWindow;
        this.presenter = new GitLogPresenter(this);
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

    @Override
    public void addNotify() {
        super.addNotify();
        if (!Beans.isDesignTime()) {
            refreshAllAsync();
        }
    }

    public GitLogPresenter getPresenter() {
        return presenter;
    }

    private void applyLogGlassRefinements() {
        boolean hasWallpaper = AreaWallpaperRenderer.forArea(AreaType.SFTP).hasWallpaper();
        String lightGlassFieldStyle = ThemeUtils.isDark()
                ? "background: #FFFFFF1A; focusedBackground: #FFFFFF2E; borderColor: #FFFFFF2E; focusedBorderColor: #5C98FFB8; arc: 6;"
                : "background: #FFFFFFA8; focusedBackground: #FFFFFFCC; borderColor: #00000026; focusedBorderColor: #3574F0; arc: 6;";
        for (JTextField tf : new JTextField[]{branchSearchField, logSearchField, consoleInputField}) {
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
        for (DropdownSelectButton<?> btn : new DropdownSelectButton<?>[]{branchFilterBtn, userFilterBtn, dateFilterBtn}) {
            if (btn != null) {
                btn.applyGlassStyle(hasWallpaper);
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

        JPanel leftHeader = new JPanel(new GridBagLayout());
        leftHeader.setOpaque(false);

        GridBagConstraints gbc = new GridBagConstraints();
        gbc.gridy = 0;
        gbc.anchor = GridBagConstraints.CENTER;
        gbc.insets = new Insets(0, 0, 0, 16);

        JLabel gitTitleLabel = new JLabel("Git", SwingConstants.LEFT);
        gitTitleLabel.setFont(FontUtils.getUIFont(Font.BOLD, 12.5f));
        leftHeader.add(gitTitleLabel, gbc);

        gbc.insets = new Insets(0, 0, 0, 6);
        logTabBtn = createTabButton("Log: main", true);
        consoleTabBtn = createTabButton("Console", false);
        leftHeader.add(logTabBtn, gbc);

        gbc.insets = new Insets(0, 0, 0, 0);
        leftHeader.add(consoleTabBtn, gbc);
        headerBar.add(leftHeader, BorderLayout.WEST);

        JPanel rightHeader = new JPanel(new GridBagLayout());
        rightHeader.setOpaque(false);

        minimizeBtn = createIconToolbarBtn(AppIcons.MINUS, "Minimize");
        GridBagConstraints gbcRight = new GridBagConstraints();
        gbcRight.gridx = 0;
        gbcRight.gridy = 0;
        gbcRight.anchor = GridBagConstraints.CENTER;
        rightHeader.add(minimizeBtn, gbcRight);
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

        branchRootNode = new DefaultMutableTreeNode("Root", true);
        branchTreeModel = new DefaultTreeModel(branchRootNode, true);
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
        JPanel commitsPane = new JPanel(new BorderLayout(0, 0));
        commitsPane.setOpaque(false);
        commitsPane.setMinimumSize(new Dimension(320, 80));
        commitsPane.setBorder(BorderFactory.createEmptyBorder());

        JPanel filterBar = new JPanel(new BorderLayout(6, 0));
        filterBar.setOpaque(false);
        filterBar.setBorder(new EmptyBorder(6, 6, 4, 6));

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
                        // 2. 选中高亮（以左侧 Commit 为标准：四角圆润 arc: 6，统一选中高亮色彩）
                        if (selRows != null) {
                            g2.setColor(ThemeUtils.getSelectionBackground());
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
        commitTable.setFillsViewportHeight(true);
        commitTable.setSelectionBackground(new Color(0, 0, 0, 0));
        commitTable.putClientProperty(FlatClientProperties.STYLE,
                "selectionBackground: #00000000; " +
                "selectionInactiveBackground: #00000000; " +
                "showHorizontalLines: false; " +
                "showVerticalLines: false; " +
                "intercellSpacing: 0,0;");
        commitTable.setSelectionMode(ListSelectionModel.SINGLE_SELECTION);
        commitTable.setFont(FontUtils.getUIFont(Font.PLAIN, 12f));
        commitTable.setTableHeader(null);

        commitTable.getColumnModel().getColumn(0).setCellRenderer(new GitGraphSubjectCellRenderer(commitTableModel));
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
                    setForeground(ThemeUtils.getSelectionForeground());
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

        JScrollPane commitScroll = new JScrollPane(commitTable);
        commitScroll.setBorder(BorderFactory.createEmptyBorder());
        commitScroll.setOpaque(false);
        commitScroll.getViewport().setOpaque(false);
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
        filesScroll.setBorder(new EmptyBorder(0, 4, 4, 4));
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

        // 联动右侧上下分割条与主中央竖向分割条：拖拽或重排时同步刷新 T 字接缝
        rightVertSplit.addPropertyChangeListener(JSplitPane.DIVIDER_LOCATION_PROPERTY, e -> {
            if (fullSplit.getUI() instanceof BasicSplitPaneUI fullUi && fullUi.getDivider() != null) {
                fullUi.getDivider().repaint();
            }
        });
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
        consoleTextArea.setLineWrap(false);
        consoleTextArea.setOpaque(false);
        consoleTextArea.setFont(FontUtils.getTerminalFont(Font.PLAIN, 11.5f));

        JScrollPane scroll = new JScrollPane(consoleTextArea);
        scroll.setBorder(BorderFactory.createEmptyBorder());
        scroll.setOpaque(false);
        scroll.getViewport().setOpaque(false);
        ScrollBarUtils.applyIdeaScrollBar(scroll);
        panel.add(scroll, BorderLayout.CENTER);

        // 底部 Git 交互式命令行输入栏（支持直接执行 status、checkout、branch、log 等命令）
        JPanel bottomRow = new JPanel(new BorderLayout(8, 0));
        bottomRow.setOpaque(false);
        bottomRow.setBorder(new EmptyBorder(6, 2, 2, 2));

        JLabel promptLabel = new JLabel("git >");
        promptLabel.setFont(FontUtils.getTerminalFont(Font.BOLD, 12f));
        promptLabel.setForeground(ThemeUtils.getInfoColor());
        bottomRow.add(promptLabel, BorderLayout.WEST);

        consoleInputField = new JTextField();
        consoleInputField.setFont(FontUtils.getTerminalFont(Font.PLAIN, 12f));
        consoleInputField.putClientProperty(FlatClientProperties.PLACEHOLDER_TEXT, "Enter Git command (e.g. status, log -5, branch -a, checkout main)...");
        consoleInputField.putClientProperty(FlatClientProperties.STYLE, "arc: 6; margin: 2,6,2,6;");
        bottomRow.add(consoleInputField, BorderLayout.CENTER);

        runConsoleCmdBtn = new JButton("Execute");
        runConsoleCmdBtn.putClientProperty("JButton.buttonType", "toolBarButton");
        runConsoleCmdBtn.setFont(FontUtils.getUIFont(Font.BOLD, 11.5f));
        runConsoleCmdBtn.setFocusable(false);
        runConsoleCmdBtn.setCursor(Cursor.getPredefinedCursor(Cursor.HAND_CURSOR));
        bottomRow.add(runConsoleCmdBtn, BorderLayout.EAST);
        panel.add(bottomRow, BorderLayout.SOUTH);

        return panel;
    }

    private void initEvents() {
        logTabBtn.addActionListener(e -> switchTab(true));
        consoleTabBtn.addActionListener(e -> {
            switchTab(false);
            refreshConsoleText();
            if (consoleInputField != null) {
                consoleInputField.requestFocusInWindow();
            }
        });

        minimizeBtn.addActionListener(e -> EventBusManager.post(new ToggleToolWindowEvent("GitLog")));

        clearConsoleBtn.addActionListener(e -> GitEnvironmentService.clearCommandLogs());
        GitEnvironmentService.addWeakCommandLogListener(this, () -> SwingUtilities.invokeLater(this::refreshConsoleText));

        EventBusManager.subscribeWeak(this, CloudSyncStateEvent.class, event -> {
            if (event != null && event.getStatus() == SyncStatus.UP_TO_DATE) {
                refreshAllAsync();
            }
        });
        EventBusManager.subscribeWeak(this, AppConfigChangedEvent.class, event -> refreshAllAsync());

        // Console 命令行执行交互与历史回溯
        List<String> commandHistory = new ArrayList<>();
        int[] historyIndex = new int[]{-1};
        Runnable runAction = () -> {
            if (consoleInputField == null) return;
            String text = consoleInputField.getText();
            if (text == null || text.isBlank()) return;
            String trimmed = text.trim();
            commandHistory.add(trimmed);
            historyIndex[0] = commandHistory.size();
            consoleInputField.setText("");
            presenter.executeConsoleCommand(trimmed);
        };

        if (runConsoleCmdBtn != null) {
            runConsoleCmdBtn.addActionListener(e -> runAction.run());
        }
        if (consoleInputField != null) {
            consoleInputField.addActionListener(e -> runAction.run());
            consoleInputField.addKeyListener(new KeyAdapter() {
                @Override
                public void keyPressed(KeyEvent e) {
                    if (e.getKeyCode() == KeyEvent.VK_UP) {
                        if (!commandHistory.isEmpty() && historyIndex[0] > 0) {
                            historyIndex[0]--;
                            consoleInputField.setText(commandHistory.get(historyIndex[0]));
                        }
                        e.consume();
                    } else if (e.getKeyCode() == KeyEvent.VK_DOWN) {
                        if (historyIndex[0] < commandHistory.size() - 1) {
                            historyIndex[0]++;
                            consoleInputField.setText(commandHistory.get(historyIndex[0]));
                        } else {
                            historyIndex[0] = commandHistory.size();
                            consoleInputField.setText("");
                        }
                        e.consume();
                    }
                }
            });
        }

        // 分支树点击过滤或双击检出
        branchTree.addTreeSelectionListener(e -> {
            TreePath path = e.getPath();
            if (path == null) return;
            DefaultMutableTreeNode node = (DefaultMutableTreeNode) path.getLastPathComponent();
            if (node == null || !node.isLeaf()) return;
            String raw = String.valueOf(node.getUserObject());
            String branch = GitLogContextMenuHelper.extractCleanBranchName(raw);
            if (!branch.isBlank()) {
                if ("HEAD (Current Branch)".equals(raw)) {
                    selectedBranchFilter = "HEAD";
                } else if (GitLogContextMenuHelper.isRemoteBranchNode(path)) {
                    String remoteName = GitLogContextMenuHelper.getRemoteNameFromPath(path);
                    selectedBranchFilter = remoteName + "/" + branch;
                } else {
                    selectedBranchFilter = branch;
                }
                if (!updatingFilters && branchFilterBtn != null) {
                    branchFilterBtn.setSelectedItem(selectedBranchFilter);
                }
                presenter.reloadCommitsAsync();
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
                                String branch = GitLogContextMenuHelper.extractCleanBranchName(raw);
                                if (GitLogContextMenuHelper.isRemoteBranchNode(path)) {
                                    presenter.checkoutRemoteBranch(GitLogContextMenuHelper.getRemoteNameFromPath(path) + "/" + branch);
                                } else {
                                    presenter.checkoutBranchAsync(branch, false);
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
                GitLogContextMenuHelper.showBranchTreeContextMenu(branchTree, e.getX(), e.getY(), path, currentBranchInfo, presenter);
            }
        });

        DocumentListener filterDocListener = new DocumentListener() {
            @Override
            public void insertUpdate(DocumentEvent e) {
                presenter.reloadCommitsAsync();
            }

            @Override
            public void removeUpdate(DocumentEvent e) {
                presenter.reloadCommitsAsync();
            }

            @Override
            public void changedUpdate(DocumentEvent e) {
                presenter.reloadCommitsAsync();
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
                presenter.reloadCommitsAsync();
            }
        });
        userFilterBtn.addSelectionListener(val -> {
            if (!updatingFilters && val != null) {
                selectedUserFilter = val;
                presenter.reloadCommitsAsync();
            }
        });
        dateFilterBtn.addSelectionListener(val -> {
            if (!updatingFilters && val != null) {
                selectedDateFilter = val;
                presenter.reloadCommitsAsync();
            }
        });

        // 选中某条 Commit 时，加载对应的变更文件清单与完整提交说明
        commitTable.getSelectionModel().addListSelectionListener(e -> {
            if (!e.getValueIsAdjusting()) {
                int row = commitTable.getSelectedRow();
                GitCommitRecord commit = commitTableModel.getCommitAt(row);
                presenter.loadSelectedCommitDetails(commit);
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
                        GitLogContextMenuHelper.showCommitTableContextMenu(commitTable, e.getX(), e.getY(), commit, presenter);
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
                            File repoDir = GitLogPresenter.resolveRepoDir(GitLogPresenter.loadSyncConfig());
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
                        GitLogContextMenuHelper.showCommitFilesContextMenu(commitFilesList, e.getX(), e.getY(), change,
                                GitLogPanel.this::openDiffForSelectedCommitFile, presenter);
                    }
                }
            }
        });
    }

    private void switchTab(boolean showLog) {
        centerCardLayout.show(centerCardsPanel, showLog ? CARD_LOG : CARD_CONSOLE);
        styleTabButton(logTabBtn, showLog);
        styleTabButton(consoleTabBtn, !showLog);
    }

    @Override
    public void refreshTheme() {
        if (commitFilesTitleLabel != null) {
            commitFilesTitleLabel.setForeground(UIManager.getColor("Label.disabledForeground"));
        }
        if (commitTable != null) {
            commitTable.repaint();
            if (commitTable.getTableHeader() != null) {
                commitTable.getTableHeader().repaint();
            }
        }
        repaint();
    }

    public void refreshAllAsync() {
        presenter.refreshAllAsync();
    }

    private void rebuildBranchTree(GitBranchInfo info, String filterText) {
        branchRootNode.removeAllChildren();
        String kw = filterText != null ? filterText.trim().toLowerCase() : "";

        DefaultMutableTreeNode headNode = new DefaultMutableTreeNode("HEAD (Current Branch)", false);
        branchRootNode.add(headNode);

        DefaultMutableTreeNode localGroup = new DefaultMutableTreeNode("Local", true);
        for (String b : info.localBranches()) {
            if (kw.isEmpty() || b.toLowerCase().contains(kw)) {
                String label = b.equals(info.currentBranch()) ? ("★ " + b) : b;
                localGroup.add(new DefaultMutableTreeNode(label, false));
            }
        }
        branchRootNode.add(localGroup);

        DefaultMutableTreeNode remoteGroup = new DefaultMutableTreeNode("Remote", true);
        Map<String, DefaultMutableTreeNode> remoteNodes = new LinkedHashMap<>();
        for (String rb : info.remoteBranches()) {
            if (!kw.isEmpty() && !rb.toLowerCase().contains(kw)) {
                continue;
            }
            String remoteName = "origin";
            String branchName = rb;
            if (rb.contains("/")) {
                int slash = rb.indexOf('/');
                remoteName = rb.substring(0, slash);
                branchName = rb.substring(slash + 1);
            }
            DefaultMutableTreeNode rNode = remoteNodes.computeIfAbsent(remoteName, k -> {
                DefaultMutableTreeNode n = new DefaultMutableTreeNode(k, true);
                remoteGroup.add(n);
                return n;
            });
            rNode.add(new DefaultMutableTreeNode(branchName, false));
        }
        branchRootNode.add(remoteGroup);

        DefaultMutableTreeNode tagGroup = new DefaultMutableTreeNode("Tags", true);
        for (String tag : info.tags()) {
            if (kw.isEmpty() || tag.toLowerCase().contains(kw)) {
                tagGroup.add(new DefaultMutableTreeNode(tag, false));
            }
        }
        branchRootNode.add(tagGroup);

        branchTreeModel.reload();
        for (int i = 0; i < branchTree.getRowCount(); i++) {
            branchTree.expandRow(i);
        }
    }

    private void openDiffForSelectedCommitFile() {
        int commitRow = commitTable.getSelectedRow();
        GitCommitRecord commit = commitTableModel.getCommitAt(commitRow);
        if (commit == null || commitFilesListModel.isEmpty()) {
            return;
        }
        int selectedFileIdx = Math.max(0, commitFilesList.getSelectedIndex());
        List<GitFileChange> fileChanges = new ArrayList<>(commitFilesListModel.size());
        for (int i = 0; i < commitFilesListModel.size(); i++) {
            fileChanges.add(commitFilesListModel.getElementAt(i));
        }
        presenter.openDiffForSelectedCommitFile(commit, fileChanges, selectedFileIdx);
    }

    // ==================== GitLogView 契约实现 ====================

    @Override
    public Window getOwnerWindow() {
        return mainWindow != null ? mainWindow : SwingUtilities.getWindowAncestor(this);
    }

    @Override
    public String getSearchKeyword() {
        return logSearchField != null ? logSearchField.getText() : "";
    }

    @Override
    public String getBranchSearchKeyword() {
        return branchSearchField != null ? branchSearchField.getText() : "";
    }

    @Override
    public String getSelectedBranchFilter() {
        return selectedBranchFilter;
    }

    @Override
    public String getSelectedUserFilter() {
        return selectedUserFilter;
    }

    @Override
    public String getSelectedDateFilter() {
        return selectedDateFilter;
    }

    @Override
    public void updateBranchTree(GitBranchInfo info, String filterText) {
        this.currentBranchInfo = info;
        rebuildBranchTree(info, filterText);
        if (logTabBtn != null) {
            String branch = (info != null && info.currentBranch() != null && !info.currentBranch().isBlank())
                    ? info.currentBranch() : "main";
            logTabBtn.setText("Log: " + branch);
        }
    }

    @Override
    public void updateCommitTable(List<GitCommitRecord> commits) {
        commitTableModel.setCommits(commits);
    }

    @Override
    public void updateFilterDropdownOptions(GitBranchInfo branchInfo, List<GitCommitRecord> commits) {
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

    @Override
    public void updateCommitDetails(GitCommitRecord commit, List<GitFileChange> files) {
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

        commitFilesTitleLabel.setText("Changes · " + files.size() + " files");
        for (GitFileChange f : files) {
            commitFilesListModel.addElement(f);
        }
        if (!files.isEmpty()) {
            commitFilesList.setSelectedIndex(0);
        }
    }

    @Override
    public void selectFirstCommitRowIfAvailable() {
        if (commitTableModel.getRowCount() > 0) {
            commitTable.setRowSelectionInterval(0, 0);
        } else {
            updateCommitDetails(null, List.of());
        }
    }

    @Override
    public void showToast(String message) {
        ToastUtils.showToast(getOwnerWindow(), message);
    }

    @Override
    public void showSuccess(String message) {
        ToastUtils.showSuccess(getOwnerWindow(), message);
    }

    @Override
    public void showError(String message) {
        ToastUtils.showError(getOwnerWindow(), message);
    }

    @Override
    public void refreshConsoleText() {
        if (consoleTextArea == null) return;
        List<GitCommandLogEntry> logs = GitEnvironmentService.getCommandLogs();
        StringBuilder sb = new StringBuilder();
        SimpleDateFormat fmt = new SimpleDateFormat("HH:mm:ss");
        int start = Math.max(0, logs.size() - 100);
        for (int i = start; i < logs.size(); i++) {
            GitCommandLogEntry entry = logs.get(i);
            sb.append("[").append(fmt.format(new Date(entry.timestampMs()))).append("] ")
                    .append(entry.commandLine())
                    .append("  (").append(entry.durationMs()).append("ms, exit=").append(entry.exitCode()).append(")\n");
            if (entry.output() != null && !entry.output().isBlank()) {
                sb.append(entry.output()).append("\n");
            }
            sb.append("\n");
        }
        consoleTextArea.setText(sb.toString());
        consoleTextArea.setCaretPosition(consoleTextArea.getDocument().getLength());
    }

    @Override
    public void notifyMainWindowDataRefresh() {
        if (mainWindow != null) {
            mainWindow.refreshData();
        }
    }

    // ==================== 视图外观与工具栏按钮工厂 ====================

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
        btn.putClientProperty(FlatClientProperties.STYLE, "arc: 6; margin: 0,0,0,0;");
        btn.setPreferredSize(new Dimension(22, 22));
        btn.setMinimumSize(new Dimension(22, 22));
        btn.setMaximumSize(new Dimension(22, 22));
        btn.setMargin(new Insets(0, 0, 0, 0));
        btn.setToolTipText(tooltip);
        btn.setFocusable(false);
        btn.setCursor(Cursor.getPredefinedCursor(Cursor.HAND_CURSOR));
        return btn;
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

                            // 补齐左右子分栏的水平分割线接缝 (消除 T 字分栏处的 3px 悬空接缝)
                            paintChildHorizontalBridges(g, x);
                        } else {
                            int y = getHeight() / 2;
                            g.drawLine(0, y, getWidth(), y);
                        }
                    }

                    private void paintChildHorizontalBridges(Graphics g, int centerX) {
                        // 1. 检查右侧组件中是否存在纵向分栏 (VERTICAL_SPLIT)
                        Component rightComp = splitPane.getRightComponent();
                        JSplitPane rightInner = findVerticalSplit(rightComp);
                        if (rightInner != null && rightInner.isVisible()) {
                            if (rightInner.getUI() instanceof BasicSplitPaneUI innerUi) {
                                Component innerDiv = innerUi.getDivider();
                                if (innerDiv != null && innerDiv.isVisible()) {
                                    Point p = SwingUtilities.convertPoint(innerDiv, 0, innerDiv.getHeight() / 2, this);
                                    g.drawLine(centerX, p.y, getWidth(), p.y);
                                }
                            }
                        }

                        // 2. 检查左侧组件中是否存在纵向分栏 (VERTICAL_SPLIT)
                        Component leftComp = splitPane.getLeftComponent();
                        JSplitPane leftInner = findVerticalSplit(leftComp);
                        if (leftInner != null && leftInner.isVisible()) {
                            if (leftInner.getUI() instanceof BasicSplitPaneUI innerUi) {
                                Component innerDiv = innerUi.getDivider();
                                if (innerDiv != null && innerDiv.isVisible()) {
                                    Point p = SwingUtilities.convertPoint(innerDiv, 0, innerDiv.getHeight() / 2, this);
                                    g.drawLine(0, p.y, centerX, p.y);
                                }
                            }
                        }
                    }
                };
                divider.setBorder(BorderFactory.createEmptyBorder());
                return divider;
            }
        });
        return sp;
    }

    private static JSplitPane findVerticalSplit(Component root) {
        if (root instanceof JSplitPane sp && sp.getOrientation() == JSplitPane.VERTICAL_SPLIT) {
            return sp;
        }
        if (root instanceof Container cont) {
            for (Component c : cont.getComponents()) {
                JSplitPane found = findVerticalSplit(c);
                if (found != null) {
                    return found;
                }
            }
        }
        return null;
    }

    @Override
    protected void paintComponent(Graphics g) {
        Graphics2D g2 = (Graphics2D) g.create();
        try {
            boolean isDark = ThemeUtils.isDark();
            int w = getWidth();
            int h = getHeight();
            int arc = getArc();
            ThemeUtils.paintFloatingCard(g2, w, h, arc, isDark);
            AreaWallpaperRenderer renderer = AreaWallpaperRenderer.forArea(AreaType.SFTP);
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

    public JTable getCommitTable() {
        return commitTable;
    }

    public JTree getBranchTree() {
        return branchTree;
    }
}
