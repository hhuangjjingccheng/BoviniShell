package com.jgl.bovinishell.ui;

import com.formdev.flatlaf.FlatClientProperties;
import com.jgl.bovinishell.config.AppConstants;
import com.jgl.bovinishell.config.AppIcons;
import com.jgl.bovinishell.config.I18nKeys;
import com.jgl.bovinishell.config.SessionConfig;
import com.jgl.bovinishell.core.AppContext;
import com.jgl.bovinishell.core.AppExecutors;
import com.jgl.bovinishell.core.EventBusManager;
import com.jgl.bovinishell.core.event.AppConfigChangedEvent;
import com.jgl.bovinishell.core.event.LocalDataSavedEvent;
import com.jgl.bovinishell.mcp.core.McpSessionBridge;
import com.jgl.bovinishell.model.AreaType;
import com.jgl.bovinishell.model.TerminalTab;
import com.jgl.bovinishell.playbook.Playbook;
import com.jgl.bovinishell.playbook.PlaybookExecutionEngine;
import com.jgl.bovinishell.playbook.PlaybookRepository;
import com.jgl.bovinishell.playbook.PlaybookStep;
import com.jgl.bovinishell.playbook.RunbookPlaybookBridge;
import com.jgl.bovinishell.rag.index.HybridRagQueryEngine;
import com.jgl.bovinishell.ssh.SshService;
import com.jgl.bovinishell.ui.components.FallbackTextAreaUI;
import com.jgl.bovinishell.ui.components.RoundedCardPanel;
import com.jgl.bovinishell.ui.dialog.DialogWallpaperSupport;
import com.jgl.bovinishell.ui.dialog.PlaybookStartStepDialog;
import com.jgl.bovinishell.ui.dialog.PlaybookStepEditDialog;
import com.jgl.bovinishell.utils.ComboBoxUtils;
import com.jgl.bovinishell.utils.FontUtils;
import com.jgl.bovinishell.utils.I18nUtils;
import com.jgl.bovinishell.utils.ScrollBarUtils;
import com.jgl.bovinishell.utils.ThemeUtils;
import com.jgl.bovinishell.utils.ToastUtils;
import com.jgl.bovinishell.utils.WindowUtils;
import com.jgl.bovinishell.utils.WindowsWindowUtils;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import javax.swing.*;
import javax.swing.border.EmptyBorder;
import javax.swing.table.DefaultTableCellRenderer;
import javax.swing.table.DefaultTableModel;
import javax.swing.table.JTableHeader;
import javax.swing.plaf.basic.BasicSplitPaneDivider;
import javax.swing.plaf.basic.BasicSplitPaneUI;
import java.awt.*;
import java.awt.event.ActionEvent;
import java.awt.event.ComponentAdapter;
import java.awt.event.ComponentEvent;
import java.awt.geom.RoundRectangle2D;
import java.awt.event.KeyEvent;
import java.awt.event.MouseAdapter;
import java.awt.event.MouseEvent;
import java.io.BufferedReader;
import java.io.InputStreamReader;
import java.nio.charset.Charset;
import java.nio.charset.StandardCharsets;
import java.nio.file.Path;
import java.util.List;
import java.util.concurrent.TimeUnit;
import java.util.function.Consumer;

/**
 * 右侧抽屉式交互式自动化运维剧本工作台面板 (PlaybookPanel)。
 * <p>
 * 严格遵循 WindowBuilder 三段式架构生命周期与圆角毛玻璃卡片规范，
 * 提供剧本可视化编排、步骤拖拽调整、动态变量配置、本地/远程命令执行与实时控制台日志回显。
 */
public class PlaybookPanel extends RoundedCardPanel implements ThemeRefreshable {
    private static final Logger log = LoggerFactory.getLogger(PlaybookPanel.class);
    /** 默认上下分割比例：上半步骤与控制区与下半执行日志监视区各占 50% */
    private static final double DEFAULT_TOP_SPLIT_RATIO = 0.50;

    private final PlaybookRepository playbookRepository;
    private final PlaybookExecutionEngine executionEngine;
    private final MainWindow mainWindow;

    private JPanel topHeader;
    private JLabel titleLabel;
    private JLabel countBadgeLabel;

    private JComboBox<PlaybookItemWrapper> playbookComboBox;
    private JButton newPlaybookBtn;
    private JButton deletePlaybookBtn;
    private JButton exportRunbookBtn;
    private JButton savePlaybookBtn;
    private Consumer<Path> onExportedRunbook;

    private JTable stepsTable;
    private DefaultTableModel stepsTableModel;
    private JScrollPane stepsTableScrollPane;
    private JButton addStepBtn;
    private JButton removeStepBtn;
    private JButton moveUpBtn;
    private JButton moveDownBtn;

    private JComboBox<String> targetSelectorComboBox;
    private JButton runBtn;
    private JButton stopBtn;
    private JButton clearConsoleBtn;
    private JTextArea executionConsole;
    private JSplitPane splitPane;

    private Playbook currentPlaybook;
    private volatile boolean isRunning = false;
    private boolean initialSplitApplied = false;

    private record PlaybookItemWrapper(Playbook playbook) {
        @Override
        public String toString() {
            return playbook != null ? playbook.getName() : "";
        }
    }

    public PlaybookPanel() {
        this(null, null, null);
    }

    public PlaybookPanel(MainWindow mainWindow, PlaybookRepository repository, PlaybookExecutionEngine engine) {
        super(new BorderLayout(0, 8));
        this.mainWindow = mainWindow;
        this.playbookRepository = repository != null ? repository : AppContext.getService(PlaybookRepository.class);
        this.executionEngine = engine != null ? engine : AppContext.getService(PlaybookExecutionEngine.class);

        initStyle();
        initComponents();
        initEvents();
        loadData();
    }

    public JSplitPane getSplitPane() {
        return splitPane;
    }

    public JScrollPane getStepsTableScrollPane() {
        return stepsTableScrollPane;
    }

    public JTable getStepsTable() {
        return stepsTable;
    }

    /**
     * 第一阶段：面板样式与尺寸策略
     */
    private void initStyle() {
        setLayout(new BorderLayout(0, 0));
        setBorder(null);
        setPreferredSize(new Dimension(340, 0));
        setMinimumSize(new Dimension(280, 0));
        setOpaque(false);
    }

    /**
     * 第二阶段：UI 界面组件构建
     */
    private void initComponents() {
        // 1. 顶部主标题栏 ("可视化运维剧本编排引擎"，严格对标 NotificationPanel / McpMonitorPanel 标题条结构与分割线规范)
        topHeader = new JPanel(new BorderLayout());
        topHeader.setOpaque(false);
        topHeader.setPreferredSize(new Dimension(-1, ThemeUtils.getHeaderHeight()));
        topHeader.setMaximumSize(new Dimension(Integer.MAX_VALUE, ThemeUtils.getHeaderHeight()));
        topHeader.setBorder(ThemeUtils.createHeaderBorder());

        JPanel leftTitleGroup = new JPanel(new BorderLayout(6, 0));
        leftTitleGroup.setOpaque(false);

        titleLabel = new JLabel(I18nUtils.getString(I18nKeys.PLAYBOOK_HEADER_TITLE));
        titleLabel.setForeground(UIManager.getColor("Label.foreground"));
        titleLabel.setFont(FontUtils.getUIFont(Font.BOLD, 12.5f));
        leftTitleGroup.add(titleLabel, BorderLayout.WEST);

        countBadgeLabel = new JLabel("0");
        countBadgeLabel.setFont(FontUtils.getUIFont(Font.BOLD, 11f));
        countBadgeLabel.setForeground(new Color(99, 102, 241));
        leftTitleGroup.add(countBadgeLabel, BorderLayout.EAST);

        topHeader.add(leftTitleGroup, BorderLayout.WEST);

        // 2. 标题栏下方配置与操作栏 (单一剧本选择下拉框 + 新建/删除/保存操作)
        JPanel toolContainer = new JPanel(new BorderLayout(6, 0));
        toolContainer.setOpaque(false);
        toolContainer.setPreferredSize(new Dimension(-1, 40));
        toolContainer.setMaximumSize(new Dimension(Integer.MAX_VALUE, 40));
        toolContainer.setBorder(new EmptyBorder(6, 10, 6, 10));

        playbookComboBox = new JComboBox<>();
        playbookComboBox.setFont(FontUtils.getUIFont(Font.BOLD, 12f));
        ComboBoxUtils.styleComboBox(playbookComboBox, item -> item != null ? item.toString() : "");
        toolContainer.add(playbookComboBox, BorderLayout.CENTER);

        JPanel selectActions = new JPanel(new FlowLayout(FlowLayout.RIGHT, 2, 0));
        selectActions.setOpaque(false);

        newPlaybookBtn = new JButton(AppIcons.ADD_ROUNDED.get(AppIcons.SIZE_SMALL));
        newPlaybookBtn.setToolTipText(I18nUtils.getString(I18nKeys.PLAYBOOK_BTN_NEW));
        newPlaybookBtn.putClientProperty("JButton.buttonType", "toolBarButton");

        deletePlaybookBtn = new JButton(AppIcons.TAG_MINUS.get(AppIcons.SIZE_SMALL));
        deletePlaybookBtn.setToolTipText(I18nUtils.getString(I18nKeys.PLAYBOOK_BTN_DELETE));
        deletePlaybookBtn.putClientProperty("JButton.buttonType", "toolBarButton");

        exportRunbookBtn = new JButton(AppIcons.FOLDER_SCRIPT.get(AppIcons.SIZE_SMALL));
        exportRunbookBtn.setToolTipText(I18nUtils.getString(I18nKeys.OPS_HUB_BTN_EXPORT_RUNBOOK));
        exportRunbookBtn.putClientProperty("JButton.buttonType", "toolBarButton");
        exportRunbookBtn.setCursor(Cursor.getPredefinedCursor(Cursor.HAND_CURSOR));

        savePlaybookBtn = new JButton(I18nUtils.getString(I18nKeys.COMMON_SAVE));
        savePlaybookBtn.setFont(FontUtils.getUIFont(Font.PLAIN, 11.5f));
        savePlaybookBtn.putClientProperty("JButton.buttonType", "toolBarButton");
        savePlaybookBtn.putClientProperty(FlatClientProperties.STYLE, "arc: 4; margin: 1,6,1,6;");
        savePlaybookBtn.setForeground(ThemeUtils.getInfoColor());
        savePlaybookBtn.setCursor(Cursor.getPredefinedCursor(Cursor.HAND_CURSOR));
        savePlaybookBtn.setToolTipText(I18nUtils.getString(I18nKeys.PLAYBOOK_BTN_SAVE));

        selectActions.add(newPlaybookBtn);
        selectActions.add(deletePlaybookBtn);
        selectActions.add(exportRunbookBtn);
        selectActions.add(savePlaybookBtn);
        toolContainer.add(selectActions, BorderLayout.EAST);

        // 组合顶部区域并挂载至 NORTH
        JPanel headerContainer = new JPanel();
        headerContainer.setLayout(new BoxLayout(headerContainer, BoxLayout.Y_AXIS));
        headerContainer.setOpaque(false);
        headerContainer.add(topHeader);
        headerContainer.add(toolContainer);
        add(headerContainer, BorderLayout.NORTH);

        // 2. 中部核心工作区分割面板 (JSplitPane - 支撑步骤表/控制区与日志控制台之间上下灵活拉伸)
        // 2.1 上半工作区：步骤表格与目标环境/执行操作控制栏
        JPanel topWorkArea = new JPanel(new BorderLayout(0, 6));
        topWorkArea.setOpaque(false);
        topWorkArea.setMinimumSize(new Dimension(0, 160));
        topWorkArea.setBorder(new EmptyBorder(0, 10, 4, 10));

        JPanel stepsPanel = new JPanel(new BorderLayout(0, 4));
        stepsPanel.setOpaque(false);

        // 步骤表头与工具栏
        JPanel stepsHeader = new JPanel(new BorderLayout(4, 0));
        stepsHeader.setOpaque(false);
        stepsHeader.setPreferredSize(new Dimension(-1, 24));
        stepsHeader.setMaximumSize(new Dimension(Integer.MAX_VALUE, 24));

        JLabel stepsTitle = new JLabel(I18nUtils.getString(I18nKeys.PLAYBOOK_UI_STEPS_TITLE));
        stepsTitle.setFont(FontUtils.getUIFont(Font.BOLD, 11.5f));
        stepsTitle.setForeground(ThemeUtils.isDark() ? new Color(160, 165, 175) : new Color(90, 95, 105));
        stepsHeader.add(stepsTitle, BorderLayout.WEST);

        JPanel stepBtns = new JPanel(new FlowLayout(FlowLayout.RIGHT, 2, 0));
        stepBtns.setOpaque(false);
        addStepBtn = new JButton(AppIcons.ADD_ROUNDED.get(AppIcons.SIZE_TINY));
        addStepBtn.setToolTipText(I18nUtils.getString(I18nKeys.PLAYBOOK_BTN_ADD_STEP));
        addStepBtn.putClientProperty("JButton.buttonType", "toolBarButton");

        removeStepBtn = new JButton(AppIcons.MINUS.get(AppIcons.SIZE_TINY));
        removeStepBtn.setToolTipText(I18nUtils.getString(I18nKeys.COMMON_DELETE));
        removeStepBtn.putClientProperty("JButton.buttonType", "toolBarButton");

        moveUpBtn = new JButton(AppIcons.ARROW_UP.get(AppIcons.SIZE_TINY));
        moveUpBtn.setToolTipText(I18nUtils.getString(I18nKeys.PLAYBOOK_UI_MOVE_UP));
        moveUpBtn.putClientProperty("JButton.buttonType", "toolBarButton");

        moveDownBtn = new JButton(AppIcons.ARROW_DOWN.get(AppIcons.SIZE_TINY));
        moveDownBtn.setToolTipText(I18nUtils.getString(I18nKeys.PLAYBOOK_UI_MOVE_DOWN));
        moveDownBtn.putClientProperty("JButton.buttonType", "toolBarButton");

        stepBtns.add(addStepBtn);
        stepBtns.add(removeStepBtn);
        stepBtns.add(moveUpBtn);
        stepBtns.add(moveDownBtn);
        stepsHeader.add(stepBtns, BorderLayout.EAST);
        stepsPanel.add(stepsHeader, BorderLayout.NORTH);

        // 步骤数据表格 (双击名称或命令弹出大屏编辑弹窗，禁用局促的单元格行内编辑)
        stepsTableModel = new DefaultTableModel(new Object[]{
                "#",
                I18nUtils.getString(I18nKeys.PLAYBOOK_UI_COL_NAME),
                I18nUtils.getString(I18nKeys.PLAYBOOK_UI_COL_COMMAND)
        }, 0) {
            @Override
            public boolean isCellEditable(int row, int column) {
                return false;
            }
        };
        stepsTable = new JTable(stepsTableModel) {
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
        stepsTable.setFont(FontUtils.getTerminalFont(Font.PLAIN, 11.5f));
        stepsTable.setRowHeight(24);
        stepsTable.setOpaque(false);
        stepsTable.setShowGrid(true);
        stepsTable.setShowHorizontalLines(true);
        stepsTable.setShowVerticalLines(true);
        stepsTable.setIntercellSpacing(new Dimension(1, 1));
        stepsTable.setGridColor(ThemeUtils.getTableHeaderSeparatorColor());
        stepsTable.setSelectionBackground(ThemeUtils.getSelectionBackground());
        stepsTable.setSelectionForeground(ThemeUtils.getSelectionForeground());
        stepsTable.getColumnModel().getColumn(0).setPreferredWidth(28);
        stepsTable.getColumnModel().getColumn(0).setMaxWidth(36);

        DefaultTableCellRenderer cellRenderer = new DefaultTableCellRenderer() {
            @Override
            public Component getTableCellRendererComponent(JTable table, Object value, boolean isSelected, boolean hasFocus, int row, int column) {
                JLabel label = (JLabel) super.getTableCellRendererComponent(table, value, isSelected, hasFocus, row, column);
                if (column == 0) {
                    label.setHorizontalAlignment(SwingConstants.CENTER);
                    label.setFont(FontUtils.getUIFont(Font.PLAIN, 11.5f));
                } else if (column == 1) {
                    label.setHorizontalAlignment(SwingConstants.LEFT);
                    label.setFont(FontUtils.getUIFont(Font.PLAIN, 12f));
                } else {
                    label.setHorizontalAlignment(SwingConstants.LEFT);
                    label.setFont(FontUtils.getTerminalFont(Font.PLAIN, 11.5f));
                    if (value instanceof String cmdText && (cmdText.contains("\n") || cmdText.contains("\r"))) {
                        label.setText(cmdText.replaceAll("\\s*\\R\\s*", " ").trim());
                    }
                }
                label.setOpaque(false);
                if (isSelected) {
                    label.setForeground(ThemeUtils.getSelectionForeground());
                } else {
                    label.setForeground(column == 0 ? UIManager.getColor("Label.disabledForeground") : UIManager.getColor("Label.foreground"));
                }
                return label;
            }
        };
        stepsTable.getColumnModel().getColumn(0).setCellRenderer(cellRenderer);
        stepsTable.getColumnModel().getColumn(1).setCellRenderer(cellRenderer);
        stepsTable.getColumnModel().getColumn(2).setCellRenderer(cellRenderer);

        // 自定义表头渲染器（对齐 KeyManagerPanel 规范）：
        // 关闭 FlatLaf 内置表头边线，仅在列间绘制 1px 竖向分割线，末列（「命令」）右侧不画竖线；
        // 表头底部通栏 1px 水平分割线统一由 stepsTableScrollPane.paintChildren 一次性跨全宽绘制，
        // 从根本上杜绝表头与右上角滚动条占位区 (UPPER_RIGHT_CORNER) 之间在 Retina/HiDPI 下出现 1px 错位台阶
        JTableHeader stepsHeaderComp = stepsTable.getTableHeader();
        int standardHeaderHeight = Math.max(24, stepsHeaderComp.getPreferredSize().height);
        stepsHeaderComp.setOpaque(false);
        stepsHeaderComp.setReorderingAllowed(false);
        stepsHeaderComp.putClientProperty(FlatClientProperties.STYLE,
                "bottomSeparatorColor: #00000000; separatorColor: #00000000;");
        stepsHeaderComp.setDefaultRenderer(new DefaultTableCellRenderer() {
            @Override
            public Component getTableCellRendererComponent(JTable table, Object value, boolean isSelected, boolean hasFocus, int row, int col) {
                JLabel label = (JLabel) super.getTableCellRendererComponent(table, value, isSelected, hasFocus, row, col);
                label.setOpaque(false);
                label.setHorizontalAlignment(SwingConstants.CENTER);
                label.setFont(FontUtils.getUIFont(Font.BOLD, 12f));
                label.setForeground(UIManager.getColor("Label.foreground"));
                boolean isLast = col >= table.getColumnCount() - 1;
                Color sepColor = ThemeUtils.getTableHeaderSeparatorColor();
                label.setBorder(BorderFactory.createCompoundBorder(
                        BorderFactory.createMatteBorder(0, 0, 0, isLast ? 0 : 1, sepColor),
                        new EmptyBorder(2, 6, 3, 6)
                ));
                label.setPreferredSize(new Dimension(label.getPreferredSize().width, standardHeaderHeight));
                return label;
            }
        });

        EventBusManager.subscribeWeak(this, AppConfigChangedEvent.class, event -> {
            SwingUtilities.invokeLater(() -> {
                if (stepsTable != null) {
                    stepsTable.repaint();
                }
            });
        });
        EventBusManager.subscribeWeak(this, LocalDataSavedEvent.class, event -> {
            String fileName = event != null ? event.getFileName() : "";
            if ("GitSync".equalsIgnoreCase(fileName)
                    || "ConfigImport".equalsIgnoreCase(fileName)
                    || "playbooks.json".equalsIgnoreCase(fileName)) {
                SwingUtilities.invokeLater(() -> {
                    String previousId = currentPlaybook != null ? currentPlaybook.getId() : null;
                    if (playbookRepository != null) {
                        playbookRepository.reload();
                    }
                    loadData();
                    if (previousId != null && !previousId.isBlank()) {
                        selectPlaybook(previousId);
                    }
                });
            }
        });

        stepsTableScrollPane = new JScrollPane(stepsTable) {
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
                        JViewport colHead = getColumnHeader();
                        if (colHead != null && colHead.isVisible() && colHead.getHeight() > 0) {
                            int lineY = colHead.getY() + colHead.getHeight() - 1;
                            g2.setColor(ThemeUtils.getTableHeaderSeparatorColor());
                            g2.fillRect(1, lineY, Math.max(0, w - 2), 1);
                        }
                    } finally {
                        g2.dispose();
                    }
                } else {
                    super.paintChildren(g);
                }
            }
        };
        stepsTableScrollPane.setOpaque(false);
        stepsTableScrollPane.getViewport().setOpaque(false);
        stepsTableScrollPane.getViewport().setScrollMode(JViewport.SIMPLE_SCROLL_MODE);
        stepsTableScrollPane.setColumnHeaderView(stepsTable.getTableHeader());
        if (stepsTableScrollPane.getColumnHeader() != null) {
            stepsTableScrollPane.getColumnHeader().setOpaque(false);
        }
        stepsTableScrollPane.setMinimumSize(new Dimension(0, 60));
        stepsTableScrollPane.setPreferredSize(new Dimension(300, 180));
        ScrollBarUtils.applyIdeaScrollBar(stepsTableScrollPane);
        stepsTableScrollPane.setBorder(ThemeUtils.createDynamicRoundedBorder(
                1,
                ThemeUtils.getCardArc(),
                () -> AreaWallpaperRenderer.forArea(AreaType.SYSTEM_INFO).hasWallpaper()
                        ? ThemeUtils.getGlassBorderColor()
                        : ThemeUtils.getInputBorderColor()
        ));
        JPanel stepsHeaderCorner = new JPanel();
        stepsHeaderCorner.setOpaque(false);
        stepsTableScrollPane.setCorner(JScrollPane.UPPER_RIGHT_CORNER, stepsHeaderCorner);
        stepsPanel.add(stepsTableScrollPane, BorderLayout.CENTER);
        topWorkArea.add(stepsPanel, BorderLayout.CENTER);

        // 目标环境与执行操作控制区 (固定高度，置于上半工作区底部)
        JPanel execControlPanel = new JPanel();
        execControlPanel.setLayout(new BoxLayout(execControlPanel, BoxLayout.Y_AXIS));
        execControlPanel.setOpaque(false);
        execControlPanel.setAlignmentX(Component.LEFT_ALIGNMENT);

        // 目标环境选择行
        JPanel targetRow = new JPanel(new BorderLayout(6, 0));
        targetRow.setOpaque(false);
        targetRow.setAlignmentX(Component.LEFT_ALIGNMENT);
        targetRow.setPreferredSize(new Dimension(-1, 28));
        targetRow.setMaximumSize(new Dimension(Integer.MAX_VALUE, 28));

        JLabel targetLabel = new JLabel(I18nUtils.getString(I18nKeys.PLAYBOOK_UI_TARGET_ENV));
        targetLabel.setFont(FontUtils.getUIFont(Font.PLAIN, 11.5f));
        targetLabel.setForeground(UIManager.getColor("Label.disabledForeground"));
        targetRow.add(targetLabel, BorderLayout.WEST);

        targetSelectorComboBox = new JComboBox<>(new String[]{
                I18nUtils.getString(I18nKeys.PLAYBOOK_TARGET_ACTIVE),
                "本地系统终端"
        });
        targetSelectorComboBox.setFont(FontUtils.getUIFont(Font.PLAIN, 12f));
        ComboBoxUtils.styleComboBox(targetSelectorComboBox);
        targetRow.add(targetSelectorComboBox, BorderLayout.CENTER);
        execControlPanel.add(targetRow);
        execControlPanel.add(Box.createVerticalStrut(6));

        // 执行操作按钮栏 (左右等分网格布局)
        JPanel execBtnsRow = new JPanel(new GridLayout(1, 2, 8, 0));
        execBtnsRow.setOpaque(false);
        execBtnsRow.setAlignmentX(Component.LEFT_ALIGNMENT);
        execBtnsRow.setPreferredSize(new Dimension(-1, 30));
        execBtnsRow.setMaximumSize(new Dimension(Integer.MAX_VALUE, 30));

        runBtn = new JButton(I18nUtils.getString(I18nKeys.PLAYBOOK_BTN_RUN), AppIcons.PLAY.get(AppIcons.SIZE_SMALL));
        runBtn.putClientProperty(FlatClientProperties.STYLE, "arc: 6; margin: 2,6,2,6; focusWidth: 0; innerFocusWidth: 0;");
        runBtn.setFont(FontUtils.getUIFont(Font.PLAIN, 12f));
        runBtn.setFocusable(false);
        runBtn.setCursor(Cursor.getPredefinedCursor(Cursor.HAND_CURSOR));

        stopBtn = new JButton(I18nUtils.getString(I18nKeys.PLAYBOOK_BTN_STOP), AppIcons.STOP.get(AppIcons.SIZE_SMALL));
        stopBtn.setFont(FontUtils.getUIFont(Font.BOLD, 12f));
        stopBtn.setEnabled(false);
        stopBtn.setCursor(Cursor.getPredefinedCursor(Cursor.HAND_CURSOR));
        stopBtn.putClientProperty(FlatClientProperties.STYLE, "background: #DC2626; foreground: #FFFFFF; arc: 6;");

        execBtnsRow.add(runBtn);
        execBtnsRow.add(stopBtn);
        execControlPanel.add(execBtnsRow);
        topWorkArea.add(execControlPanel, BorderLayout.SOUTH);

        // 2.2 下半日志回显区：日志标题与滚动控制台 (支持随 SplitPane 拖拽扩展)
        JPanel logConsoleArea = new JPanel(new BorderLayout(0, 4));
        logConsoleArea.setOpaque(false);
        logConsoleArea.setMinimumSize(new Dimension(0, 70));
        logConsoleArea.setBorder(new EmptyBorder(6, 10, 10, 10));

        // 执行日志监视栏与清空动作
        JPanel consoleHeader = new JPanel(new BorderLayout(4, 0));
        consoleHeader.setOpaque(false);
        consoleHeader.setAlignmentX(Component.LEFT_ALIGNMENT);
        consoleHeader.setPreferredSize(new Dimension(-1, 22));
        consoleHeader.setMaximumSize(new Dimension(Integer.MAX_VALUE, 22));

        JLabel consoleTitle = new JLabel(I18nUtils.getString(I18nKeys.PLAYBOOK_UI_CONSOLE_TITLE));
        consoleTitle.setFont(FontUtils.getUIFont(Font.BOLD, 11.5f));
        consoleTitle.setForeground(UIManager.getColor("Label.disabledForeground"));
        consoleHeader.add(consoleTitle, BorderLayout.WEST);

        clearConsoleBtn = new JButton(I18nUtils.getString(I18nKeys.PLAYBOOK_UI_BTN_CLEAR));
        clearConsoleBtn.putClientProperty("JButton.buttonType", "toolBarButton");
        clearConsoleBtn.setFont(FontUtils.getUIFont(Font.PLAIN, 11f));
        clearConsoleBtn.setForeground(ThemeUtils.getInfoColor());
        clearConsoleBtn.setCursor(Cursor.getPredefinedCursor(Cursor.HAND_CURSOR));
        consoleHeader.add(clearConsoleBtn, BorderLayout.EAST);
        logConsoleArea.add(consoleHeader, BorderLayout.NORTH);

        // 日志控制台
        executionConsole = new JTextArea();
        executionConsole.setUI(new FallbackTextAreaUI());
        executionConsole.setFont(FontUtils.getTerminalFont(Font.PLAIN, 11f));
        executionConsole.setEditable(false);
        executionConsole.setLineWrap(true);
        executionConsole.setWrapStyleWord(true);
        executionConsole.setOpaque(false);
        executionConsole.setForeground(ThemeUtils.isDark() ? new Color(223, 225, 229) : new Color(30, 30, 30));
        executionConsole.setBorder(new EmptyBorder(6, 8, 6, 8));
        executionConsole.setText(I18nUtils.getString(I18nKeys.PLAYBOOK_LOG_READY) + "\n");

        JScrollPane consoleScrollPane = new JScrollPane(executionConsole) {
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
        consoleScrollPane.setOpaque(false);
        consoleScrollPane.getViewport().setOpaque(false);
        consoleScrollPane.getViewport().setScrollMode(JViewport.SIMPLE_SCROLL_MODE);
        consoleScrollPane.setPreferredSize(new Dimension(300, 240));
        consoleScrollPane.setMinimumSize(new Dimension(0, 50));
        consoleScrollPane.setBorder(ThemeUtils.createDynamicLineBorder(1, true, ThemeUtils::getHeaderSeparatorColor));
        ScrollBarUtils.applyIdeaScrollBar(consoleScrollPane);
        logConsoleArea.add(consoleScrollPane, BorderLayout.CENTER);

        // 2.3 竖向分割面板组装 (放置于执行按钮下方、日志监视标题上方)
        splitPane = new JSplitPane(JSplitPane.VERTICAL_SPLIT, topWorkArea, logConsoleArea);
        splitPane.setOpaque(false);
        splitPane.setBackground(new Color(0, 0, 0, 0));
        splitPane.setBorder(BorderFactory.createEmptyBorder());
        splitPane.setDividerSize(6);
        splitPane.setContinuousLayout(true);
        splitPane.setResizeWeight(DEFAULT_TOP_SPLIT_RATIO);
        splitPane.addComponentListener(new ComponentAdapter() {
            @Override
            public void componentResized(ComponentEvent e) {
                if (!initialSplitApplied && splitPane.getHeight() > 0) {
                    initialSplitApplied = true;
                    splitPane.setDividerLocation(DEFAULT_TOP_SPLIT_RATIO);
                }
            }
        });
        splitPane.putClientProperty("JSplitPane.style", "plain");
        splitPane.putClientProperty("JSplitPane.gripDotCount", 0);
        splitPane.putClientProperty("SplitPane.style", "plain");

        splitPane.setUI(new BasicSplitPaneUI() {
            @Override
            public BasicSplitPaneDivider createDefaultDivider() {
                BasicSplitPaneDivider divider = new BasicSplitPaneDivider(this) {
                    @Override
                    public void paint(Graphics g) {
                        Graphics2D g2 = (Graphics2D) g.create();
                        try {
                            g2.setColor(ThemeUtils.getHeaderSeparatorColor());
                            int y = getHeight() / 2;
                            g2.drawLine(0, y, getWidth(), y);
                        } finally {
                            g2.dispose();
                        }
                    }
                };
                divider.setBorder(null);
                divider.setBackground(new Color(0, 0, 0, 0));
                divider.setCursor(Cursor.getPredefinedCursor(Cursor.N_RESIZE_CURSOR));
                return divider;
            }
        });

        add(splitPane, BorderLayout.CENTER);
    }

    /**
     * 第三阶段：交互事件绑定
     */
    @Override
    public void refreshTheme() {
        if (executionConsole != null) {
            executionConsole.setForeground(ThemeUtils.isDark() ? new Color(223, 225, 229) : new Color(30, 30, 30));
        }
        if (savePlaybookBtn != null) {
            savePlaybookBtn.setForeground(ThemeUtils.getInfoColor());
        }
        if (exportRunbookBtn != null) {
            exportRunbookBtn.setIcon(AppIcons.FOLDER_SCRIPT.get(AppIcons.SIZE_SMALL));
        }
        if (clearConsoleBtn != null) {
            clearConsoleBtn.setForeground(ThemeUtils.getInfoColor());
        }
        if (stepsTableScrollPane != null) {
            stepsTableScrollPane.repaint();
        }
        if (stepsTable != null) {
            stepsTable.setGridColor(ThemeUtils.getTableHeaderSeparatorColor());
            stepsTable.repaint();
            if (stepsTable.getTableHeader() != null) {
                stepsTable.getTableHeader().repaint();
            }
        }
        repaint();
    }

    private void initEvents() {
        DialogWallpaperSupport.syncAreaGlassStyle(this, AreaType.SYSTEM_INFO);
        AreaWallpaperRenderer.forArea(AreaType.SYSTEM_INFO).addChangeListener(() -> {
            DialogWallpaperSupport.syncAreaGlassStyle(this, AreaType.SYSTEM_INFO);
            repaint();
        });

        playbookComboBox.addActionListener(e -> {
            PlaybookItemWrapper wrapper = (PlaybookItemWrapper) playbookComboBox.getSelectedItem();
            if (wrapper != null) {
                displayPlaybook(wrapper.playbook());
            }
        });

        // 绑定右键重命名菜单
        JPopupMenu playbookMenu = new JPopupMenu();
        JMenuItem renameItem = new JMenuItem(I18nUtils.getString(I18nKeys.PLAYBOOK_UI_MENU_RENAME));
        renameItem.setFont(FontUtils.getUIFont(Font.PLAIN, 12f));
        renameItem.addActionListener(e -> renameCurrentPlaybook());
        playbookMenu.add(renameItem);
        playbookComboBox.setComponentPopupMenu(playbookMenu);

        if (exportRunbookBtn != null) {
            exportRunbookBtn.addActionListener(e -> exportCurrentPlaybookToRunbook());
        }

        newPlaybookBtn.addActionListener(e -> {
            String name = JOptionPane.showInputDialog(
                    this,
                    "请输入新剧本名称:",
                    "新建运维剧本",
                    JOptionPane.PLAIN_MESSAGE
            );
            if (name == null || name.trim().isEmpty()) {
                return;
            }
            Playbook pb = new Playbook(name.trim(), "");
            pb.getSteps().add(new PlaybookStep("步骤 1", "echo 'Hello Playbook'", "", ""));
            if (playbookRepository != null) {
                playbookRepository.save(pb);
            }
            loadData();
            selectPlaybook(pb.getId());
        });

        deletePlaybookBtn.addActionListener(e -> {
            if (currentPlaybook == null) return;
            int ret = JOptionPane.showConfirmDialog(
                    this,
                    "确定要删除当前运维剧本 [" + currentPlaybook.getName() + "] 吗？",
                    "删除剧本确认",
                    JOptionPane.YES_NO_OPTION,
                    JOptionPane.WARNING_MESSAGE
            );
            if (ret == JOptionPane.YES_OPTION) {
                if (playbookRepository != null) {
                    playbookRepository.delete(currentPlaybook.getId());
                }
                loadData();
            }
        });

        savePlaybookBtn.addActionListener(e -> syncAndSaveCurrentPlaybook());

        addStepBtn.addActionListener(e -> {
            if (currentPlaybook == null) return;
            PlaybookStep newStep = new PlaybookStep("新步骤 " + (currentPlaybook.getSteps().size() + 1), "echo 'step'", "", "");
            currentPlaybook.getSteps().add(newStep);
            refreshStepsTable();
            stepsTable.setRowSelectionInterval(currentPlaybook.getSteps().size() - 1, currentPlaybook.getSteps().size() - 1);
        });

        removeStepBtn.addActionListener(e -> {
            int row = stepsTable.getSelectedRow();
            if (currentPlaybook == null || row < 0 || row >= currentPlaybook.getSteps().size()) return;
            currentPlaybook.getSteps().remove(row);
            refreshStepsTable();
            int remaining = currentPlaybook.getSteps().size();
            if (remaining > 0) {
                int nextSel = Math.min(row, remaining - 1);
                stepsTable.setRowSelectionInterval(nextSel, nextSel);
            }
        });

        moveUpBtn.addActionListener(e -> {
            int row = stepsTable.getSelectedRow();
            if (currentPlaybook == null || row <= 0 || row >= currentPlaybook.getSteps().size()) return;
            PlaybookStep step = currentPlaybook.getSteps().remove(row);
            currentPlaybook.getSteps().add(row - 1, step);
            refreshStepsTable();
            stepsTable.setRowSelectionInterval(row - 1, row - 1);
        });

        moveDownBtn.addActionListener(e -> {
            int row = stepsTable.getSelectedRow();
            if (currentPlaybook == null || row < 0 || row >= currentPlaybook.getSteps().size() - 1) return;
            PlaybookStep step = currentPlaybook.getSteps().remove(row);
            currentPlaybook.getSteps().add(row + 1, step);
            refreshStepsTable();
            stepsTable.setRowSelectionInterval(row + 1, row + 1);
        });

        runBtn.addActionListener(e -> onRunButtonClicked());

        stopBtn.addActionListener(e -> {
            if (currentPlaybook != null && executionEngine != null) {
                executionEngine.cancel(currentPlaybook.getId());
                appendConsoleLog("⚠️ 正在向引擎发送终止信号...\n");
            }
        });

        clearConsoleBtn.addActionListener(e -> executionConsole.setText(""));

        // 双击步骤名称或命令时弹出可视化编辑弹窗；右键弹出步骤上下文菜单（支持直接从该步骤开始执行）
        JPopupMenu stepContextMenu = new JPopupMenu();
        JMenuItem runFromStepItem = new JMenuItem(
                I18nUtils.getString(I18nKeys.PLAYBOOK_UI_MENU_RUN_FROM_STEP),
                AppIcons.PLAY.get(AppIcons.SIZE_TINY)
        );
        runFromStepItem.setFont(FontUtils.getUIFont(Font.PLAIN, 12f));
        runFromStepItem.addActionListener(e -> {
            int row = stepsTable.getSelectedRow();
            if (currentPlaybook != null && !isRunning && row >= 0 && row < currentPlaybook.getSteps().size()) {
                runPlaybook(row);
            }
        });
        JMenuItem editStepItem = new JMenuItem(I18nUtils.getString(I18nKeys.PLAYBOOK_UI_MENU_EDIT_STEP));
        editStepItem.setFont(FontUtils.getUIFont(Font.PLAIN, 12f));
        editStepItem.addActionListener(e -> {
            int row = stepsTable.getSelectedRow();
            if (currentPlaybook != null && row >= 0 && row < currentPlaybook.getSteps().size()) {
                openStepEditDialog(row, 1);
            }
        });
        stepContextMenu.add(runFromStepItem);
        stepContextMenu.addSeparator();
        stepContextMenu.add(editStepItem);

        stepsTable.addMouseListener(new MouseAdapter() {
            @Override
            public void mouseClicked(MouseEvent e) {
                if (e.getClickCount() == 2 && SwingUtilities.isLeftMouseButton(e)) {
                    int row = stepsTable.rowAtPoint(e.getPoint());
                    int col = stepsTable.columnAtPoint(e.getPoint());
                    if (row >= 0 && currentPlaybook != null && row < currentPlaybook.getSteps().size()) {
                        openStepEditDialog(row, col);
                    }
                }
            }

            @Override
            public void mousePressed(MouseEvent e) {
                maybeShowStepContextMenu(e);
            }

            @Override
            public void mouseReleased(MouseEvent e) {
                maybeShowStepContextMenu(e);
            }

            private void maybeShowStepContextMenu(MouseEvent e) {
                if (!e.isPopupTrigger()) {
                    return;
                }
                int row = stepsTable.rowAtPoint(e.getPoint());
                if (row >= 0 && currentPlaybook != null && row < currentPlaybook.getSteps().size()) {
                    stepsTable.setRowSelectionInterval(row, row);
                    runFromStepItem.setEnabled(!isRunning);
                    stepContextMenu.show(stepsTable, e.getX(), e.getY());
                }
            }
        });

        // 支持键盘 Enter 键快速打开选中步骤编辑弹窗
        stepsTable.getInputMap(JComponent.WHEN_ANCESTOR_OF_FOCUSED_COMPONENT)
                .put(KeyStroke.getKeyStroke(KeyEvent.VK_ENTER, 0), "editSelectedStep");
        stepsTable.getActionMap().put("editSelectedStep", new AbstractAction() {
            @Override
            public void actionPerformed(ActionEvent e) {
                int row = stepsTable.getSelectedRow();
                if (row >= 0 && currentPlaybook != null && row < currentPlaybook.getSteps().size()) {
                    int col = stepsTable.getSelectedColumn();
                    openStepEditDialog(row, col > 0 ? col : 1);
                }
            }
        });
    }

    /**
     * 打开指定步骤的可视化编辑弹窗。
     *
     * @param row 步骤行号（0-based）
     * @param col 触发列（1: 名称，2: 命令）
     */
    private void openStepEditDialog(int row, int col) {
        if (currentPlaybook == null || row < 0 || row >= currentPlaybook.getSteps().size()) {
            return;
        }
        PlaybookStep step = currentPlaybook.getSteps().get(row);
        Window owner = WindowUtils.findDialogOwner(this);
        boolean modified = PlaybookStepEditDialog.showDialog(
                owner,
                step,
                row + 1,
                currentPlaybook.getSteps().size(),
                col
        );
        if (modified) {
            refreshStepsTable();
            if (row < stepsTable.getRowCount()) {
                stepsTable.setRowSelectionInterval(row, row);
            }
            if (playbookRepository != null) {
                playbookRepository.save(currentPlaybook);
            }
            ToastUtils.showToast(this, I18nUtils.getString(I18nKeys.PLAYBOOK_UI_TOAST_STEP_UPDATED));
        }
    }

    private void syncAndSaveCurrentPlaybook() {
        if (currentPlaybook == null) return;

        // 同步表格内容
        for (int i = 0; i < stepsTableModel.getRowCount(); i++) {
            if (i < currentPlaybook.getSteps().size()) {
                PlaybookStep step = currentPlaybook.getSteps().get(i);
                Object nameObj = stepsTableModel.getValueAt(i, 1);
                Object cmdObj = stepsTableModel.getValueAt(i, 2);
                if (nameObj != null) step.setName(nameObj.toString());
                if (cmdObj != null) step.setCommand(cmdObj.toString());
            }
        }

        if (playbookRepository != null) {
            playbookRepository.save(currentPlaybook);
        }
        EventBusManager.post(new LocalDataSavedEvent(AppConstants.PLAYBOOKS_FILENAME));
        ToastUtils.showToast(this, I18nUtils.getString(I18nKeys.PLAYBOOK_TOAST_SAVED));
        int selectedIndex = playbookComboBox.getSelectedIndex();
        loadData();
        if (selectedIndex >= 0 && selectedIndex < playbookComboBox.getItemCount()) {
            playbookComboBox.setSelectedIndex(selectedIndex);
        }
    }

    /**
     * 控制内部标题栏显隐（嵌入统一 {@link OpsHubSidePanel} 时由外层统一标题栏接管）。
     */
    public void setHeaderVisible(boolean visible) {
        if (topHeader != null) {
            topHeader.setVisible(visible);
        }
    }

    public void setOnExportedRunbook(Consumer<Path> onExportedRunbook) {
        this.onExportedRunbook = onExportedRunbook;
    }

    public int getPlaybookCount() {
        return playbookComboBox != null ? playbookComboBox.getItemCount() : 0;
    }

    public Playbook getCurrentPlaybook() {
        return currentPlaybook;
    }

    public JButton getExportRunbookBtn() {
        return exportRunbookBtn;
    }

    /**
     * 按 ID 选中指定剧本（若当前下拉框尚未包含则自动重载仓储）。
     */
    public boolean selectPlaybookById(String playbookId) {
        if (playbookId == null || playbookId.isBlank() || playbookComboBox == null) {
            return false;
        }
        if (selectComboItemById(playbookId)) {
            return true;
        }
        if (playbookRepository != null) {
            playbookRepository.reload();
        }
        loadData();
        return selectComboItemById(playbookId);
    }

    private boolean selectComboItemById(String playbookId) {
        for (int i = 0; i < playbookComboBox.getItemCount(); i++) {
            PlaybookItemWrapper wrapper = playbookComboBox.getItemAt(i);
            if (wrapper != null && wrapper.playbook() != null && playbookId.equals(wrapper.playbook().getId())) {
                playbookComboBox.setSelectedIndex(i);
                displayPlaybook(wrapper.playbook());
                return true;
            }
        }
        return false;
    }

    /**
     * 定位到指定剧本并直接发起执行。
     */
    public void openAndRunPlaybookById(String playbookId) {
        if (selectPlaybookById(playbookId)) {
            onRunButtonClicked();
        }
    }

    /**
     * 接收由知识手册转换生成的剧本草稿，持久化至仓储并立即选中呈现。
     */
    public void importDraftPlaybook(Playbook draft) {
        if (draft == null) {
            return;
        }
        if (playbookRepository != null) {
            playbookRepository.save(draft);
        }
        loadData();
        selectPlaybookById(draft.getId());
        EventBusManager.post(new LocalDataSavedEvent(AppConstants.PLAYBOOKS_FILENAME));
    }

    /**
     * 将当前选中的自动化剧本一键导出并沉淀为本地 Markdown 知识文档，自动触发混合 RAG 增量入库。
     */
    public void exportCurrentPlaybookToRunbook() {
        if (currentPlaybook == null) {
            return;
        }
        Playbook snapshot = currentPlaybook;
        String title = !snapshot.getName().isBlank() ? snapshot.getName() : "Playbook Runbook";
        String markdown = RunbookPlaybookBridge.toRunbookMarkdown(snapshot);
        if (exportRunbookBtn != null) {
            exportRunbookBtn.setEnabled(false);
        }
        AppExecutors.executeVirtual(() -> {
            try {
                HybridRagQueryEngine engine = AppContext.getService(HybridRagQueryEngine.class);
                if (engine == null) {
                    SwingUtilities.invokeLater(() -> {
                        if (exportRunbookBtn != null) {
                            exportRunbookBtn.setEnabled(true);
                        }
                    });
                    return;
                }
                Path saved = engine.saveRunbook(title, markdown, List.of("playbook", "automation"));
                SwingUtilities.invokeLater(() -> {
                    if (exportRunbookBtn != null) {
                        exportRunbookBtn.setEnabled(true);
                    }
                    ToastUtils.showToast(this, I18nUtils.getMessage(
                            I18nKeys.OPS_HUB_TOAST_EXPORTED_RUNBOOK, saved.getFileName().toString()));
                    if (onExportedRunbook != null) {
                        onExportedRunbook.accept(saved);
                    }
                });
            } catch (Exception ex) {
                log.warn("Failed to export playbook [{}] to runbook: {}", title, ex.getMessage());
                SwingUtilities.invokeLater(() -> {
                    if (exportRunbookBtn != null) {
                        exportRunbookBtn.setEnabled(true);
                    }
                    ToastUtils.showToast(this, I18nUtils.getMessage(I18nKeys.RAG_TOAST_CREATE_FAILED, ex.getMessage()));
                });
            }
        });
    }

    private void renameCurrentPlaybook() {
        if (currentPlaybook == null) return;
        String newName = (String) JOptionPane.showInputDialog(
                this,
                "请输入剧本新名称:",
                "重命名运维剧本",
                JOptionPane.PLAIN_MESSAGE,
                null,
                null,
                currentPlaybook.getName()
        );
        if (newName != null && !newName.trim().isEmpty() && !newName.trim().equals(currentPlaybook.getName())) {
            currentPlaybook.setName(newName.trim());
            if (playbookRepository != null) {
                playbookRepository.save(currentPlaybook);
            }
            int idx = playbookComboBox.getSelectedIndex();
            loadData();
            if (idx >= 0 && idx < playbookComboBox.getItemCount()) {
                playbookComboBox.setSelectedIndex(idx);
            }
            ToastUtils.showToast(this, I18nUtils.getString(I18nKeys.PLAYBOOK_UI_TOAST_RENAMED, currentPlaybook.getName()));
        }
    }

    private void onRunButtonClicked() {
        if (currentPlaybook == null || isRunning) {
            return;
        }
        int stepCount = currentPlaybook.getSteps().size();
        if (stepCount <= 1) {
            runPlaybook(0);
            return;
        }

        // 若目标为远程 SSH 但无活跃会话，直接走前置安全拦截，避免先弹步骤选择框再被阻断
        int targetIndex = (targetSelectorComboBox != null) ? targetSelectorComboBox.getSelectedIndex() : 0;
        if (targetIndex == 0) {
            SwingTerminalPanel activeTerm = resolveActiveTerminalPanel();
            SshService sshService = (activeTerm != null) ? activeTerm.getSshService() : null;
            if (sshService == null || !sshService.isConnected()) {
                runPlaybook(0);
                return;
            }
        }

        Window owner = WindowUtils.findDialogOwner(this);
        int chosenStartStep = PlaybookStartStepDialog.showDialog(owner, currentPlaybook, 0);
        if (chosenStartStep >= 0) {
            runPlaybook(chosenStartStep);
        }
    }

    private void runPlaybook() {
        runPlaybook(0);
    }

    private void runPlaybook(int startStepIndex) {
        if (currentPlaybook == null || isRunning) return;
        syncAndSaveCurrentPlaybook();

        int targetIndex = (targetSelectorComboBox != null) ? targetSelectorComboBox.getSelectedIndex() : 0;
        boolean isRemoteSsh = (targetIndex == 0);

        SwingTerminalPanel activeTerm = resolveActiveTerminalPanel();
        SshService sshService = (activeTerm != null) ? activeTerm.getSshService() : null;
        SessionConfig sessionConfig = (activeTerm != null) ? activeTerm.getSessionConfig() : null;
        boolean hasValidSsh = (sshService != null && sshService.isConnected());

        // 1. 严格安全拦截：当目标选定为远程 SSH 且当前无有效活跃连接时，禁止偷跑本地命令，立即拦截阻断
        if (isRemoteSsh && !hasValidSsh) {
            executionConsole.setText("");
            appendConsoleLog("🛑 剧本执行已被安全拦截！\n");
            appendConsoleLog("━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━\n");
            appendConsoleLog("❌ 拦截原因: 目标环境已选定为「当前焦点 SSH 会话」，但当前主窗口未检测到任何处于连接状态的活跃远程终端。\n\n");
            appendConsoleLog("💡 解决指引:\n");
            appendConsoleLog("  1. 请在左侧会话列表中双击目标 Linux 服务器，建立活动终端连接；\n");
            appendConsoleLog("  2. 若需在本地机器执行，请将上方「目标环境」切换为「本地系统终端」。\n");
            appendConsoleLog("━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━\n");
            ToastUtils.showToast(this, I18nUtils.getString(I18nKeys.PLAYBOOK_UI_TOAST_NO_ACTIVE_SSH));
            return;
        }

        int totalSteps = currentPlaybook.getSteps().size();
        int effectiveStartIndex = totalSteps > 0 ? Math.clamp(startStepIndex, 0, totalSteps - 1) : 0;

        setRunningState(true);
        executionConsole.setText("");
        if (effectiveStartIndex > 0) {
            appendConsoleLog("🚀 " + I18nUtils.getString(
                    I18nKeys.PLAYBOOK_UI_LOG_START_FROM_STEP,
                    currentPlaybook.getName(),
                    effectiveStartIndex + 1,
                    totalSteps,
                    effectiveStartIndex
            ) + "\n");
        } else {
            appendConsoleLog("🚀 正在启动剧本: " + currentPlaybook.getName() + " (共 " + totalSteps + " 个步骤)\n");
        }

        if (isRemoteSsh) {
            String hostLabel = (sessionConfig != null && sessionConfig.getDisplayName() != null)
                    ? (sessionConfig.getDisplayName() + " [" + sessionConfig.getHost() + "]")
                    : "远程 SSH 活跃终端";
            appendConsoleLog("🌐 目标环境: " + hostLabel + "\n");
        } else {
            appendConsoleLog("💻 目标环境: 本地系统终端\n");
        }

        PlaybookExecutionEngine.CommandRunner runner = (command, timeoutSeconds) -> {
            if (isRemoteSsh) {
                try {
                    SshService.RemoteExecResult res = sshService.executeRemoteCommandWithExitCode(command, timeoutSeconds);
                    return new PlaybookExecutionEngine.StepExecutionResult(res.exitCode(), res.output());
                } catch (Exception e) {
                    return new PlaybookExecutionEngine.StepExecutionResult(-1, "SSH 执行异常: " + e.getMessage());
                }
            } else {
                return runCommandLocally(command, timeoutSeconds);
            }
        };

        if (executionEngine != null) {
            executionEngine.executeAsync(currentPlaybook, effectiveStartIndex, runner, new PlaybookExecutionEngine.PlaybookExecutionListener() {
                @Override
                public void onPlaybookStart(Playbook playbook, int totalSteps) {
                    SwingUtilities.invokeLater(() -> appendConsoleLog("▶ 剧本流水线开始调度，并发线程池就绪\n"));
                }

                @Override
                public void onStepStart(PlaybookStep step, int stepIndex, int totalSteps) {
                    SwingUtilities.invokeLater(() -> appendConsoleLog("\n[" + stepIndex + "/" + totalSteps + "] 正在执行: " + step.getName() + " ...\n"));
                }

                @Override
                public void onStepOutput(PlaybookStep step, String outputChunk) {
                    SwingUtilities.invokeLater(() -> appendConsoleLog(outputChunk + (outputChunk.endsWith("\n") ? "" : "\n")));
                }

                @Override
                public void onStepSuccess(PlaybookStep step, int stepIndex, long durationMs) {
                    SwingUtilities.invokeLater(() -> appendConsoleLog("  ↳ ✔ 步骤成功 (" + durationMs + "ms)\n"));
                }

                @Override
                public void onStepFail(PlaybookStep step, int stepIndex, String reason, long durationMs) {
                    SwingUtilities.invokeLater(() -> appendConsoleLog("  ↳ ✘ 步骤失败: " + reason + " (" + durationMs + "ms)\n"));
                }

                @Override
                public void onPlaybookComplete(Playbook playbook, boolean allPassed, long totalDurationMs) {
                    SwingUtilities.invokeLater(() -> {
                        setRunningState(false);
                        if (allPassed) {
                            appendConsoleLog("\n✨ 剧本全部执行完毕！所有步骤均成功通过 (耗时: " + (totalDurationMs / 1000.0) + "s)\n");
                        } else {
                            appendConsoleLog("\n⚠️ 剧本执行结束，部分步骤未通过 (耗时: " + (totalDurationMs / 1000.0) + "s)\n");
                        }
                    });
                }

                @Override
                public void onPlaybookAbort(Playbook playbook, String reason) {
                    SwingUtilities.invokeLater(() -> {
                        setRunningState(false);
                        appendConsoleLog("\n🛑 剧本执行已阻断终止: " + reason + "\n");
                    });
                }
            });
        }
    }

    private PlaybookExecutionEngine.StepExecutionResult runCommandLocally(String command, int timeoutSeconds) throws Exception {
        ProcessBuilder pb;
        boolean isWin = WindowsWindowUtils.isWindows();
        if (isWin) {
            pb = new ProcessBuilder("cmd.exe", "/c", command);
        } else {
            pb = new ProcessBuilder("/bin/sh", "-c", command);
        }
        pb.redirectErrorStream(true);
        Process p = pb.start();

        Charset outputCharset = resolveLocalCommandCharset(isWin);
        StringBuilder out = new StringBuilder();
        try (var reader = new BufferedReader(new InputStreamReader(p.getInputStream(), outputCharset))) {
            String line;
            while ((line = reader.readLine()) != null) {
                out.append(line).append("\n");
            }
        }
        boolean finished = p.waitFor(timeoutSeconds, TimeUnit.SECONDS);
        if (!finished) {
            p.destroyForcibly();
            return new PlaybookExecutionEngine.StepExecutionResult(-1, "执行超时 (" + timeoutSeconds + "s)");
        }
        return new PlaybookExecutionEngine.StepExecutionResult(p.exitValue(), out.toString().trim());
    }

    /**
     * 解析本地子进程输出字符集：Windows 下 {@code cmd.exe} 默认采用系统原生代码页（如中文环境 CP936/GBK），
     * 优先使用 {@code native.encoding} 防止本地命令回显中文乱码；macOS / Linux 保持 UTF-8。
     */
    static Charset resolveLocalCommandCharset(boolean isWindows) {
        if (!isWindows) {
            return StandardCharsets.UTF_8;
        }
        String nativeEnc = System.getProperty("native.encoding", "");
        if (nativeEnc != null && !nativeEnc.isBlank()) {
            try {
                return Charset.forName(nativeEnc.trim());
            } catch (Exception e) {
                log.debug("解析本地原生字符集 [{}] 失败，回退默认字符集: {}", nativeEnc, e.getMessage());
            }
        }
        return Charset.defaultCharset();
    }

    /**
     * 智能解析当前处于焦点或活动状态的终端面板。
     *
     * @return 当前活动的 SwingTerminalPanel，若无或未连接则返回 null
     */
    private SwingTerminalPanel resolveActiveTerminalPanel() {
        if (mainWindow != null) {
            SwingTerminalPanel panel = mainWindow.getActiveTerminalPanel();
            if (panel != null) {
                return panel;
            }
        }
        try {
            McpSessionBridge bridge = AppContext.getService(McpSessionBridge.class);
            if (bridge != null) {
                TerminalTab tab = bridge.getActiveTerminalTab();
                if (tab != null && tab.getTerminalPanel() != null) {
                    return tab.getTerminalPanel();
                }
            }
        } catch (Throwable t) {
            log.trace("通过 McpSessionBridge 获取活跃终端面板异常: {}", t.getMessage());
        }
        return null;
    }

    private void appendConsoleLog(String text) {
        executionConsole.append(text);
        executionConsole.setCaretPosition(executionConsole.getDocument().getLength());
    }

    private void setRunningState(boolean running) {
        this.isRunning = running;
        runBtn.setEnabled(!running);
        stopBtn.setEnabled(running);
        playbookComboBox.setEnabled(!running);
        newPlaybookBtn.setEnabled(!running);
        deletePlaybookBtn.setEnabled(!running);
        savePlaybookBtn.setEnabled(!running);
    }

    private void loadData() {
        playbookComboBox.removeAllItems();
        if (playbookRepository == null) return;
        List<Playbook> playbooks = playbookRepository.getAll();
        countBadgeLabel.setText(String.valueOf(playbooks.size()));
        for (Playbook pb : playbooks) {
            playbookComboBox.addItem(new PlaybookItemWrapper(pb));
        }
        if (!playbooks.isEmpty()) {
            displayPlaybook(playbooks.get(0));
        } else {
            clearDisplay();
        }
    }

    private void selectPlaybook(String id) {
        for (int i = 0; i < playbookComboBox.getItemCount(); i++) {
            PlaybookItemWrapper item = playbookComboBox.getItemAt(i);
            if (item != null && item.playbook() != null && id.equals(item.playbook().getId())) {
                playbookComboBox.setSelectedIndex(i);
                break;
            }
        }
    }

    private void displayPlaybook(Playbook playbook) {
        this.currentPlaybook = playbook;
        if (playbook == null) {
            clearDisplay();
            return;
        }
        refreshStepsTable();
    }

    private void refreshStepsTable() {
        stepsTableModel.setRowCount(0);
        if (currentPlaybook == null) return;
        List<PlaybookStep> steps = currentPlaybook.getSteps();
        for (int i = 0; i < steps.size(); i++) {
            PlaybookStep step = steps.get(i);
            stepsTableModel.addRow(new Object[]{i + 1, step.getName(), step.getCommand()});
        }
    }

    private void clearDisplay() {
        this.currentPlaybook = null;
        stepsTableModel.setRowCount(0);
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
