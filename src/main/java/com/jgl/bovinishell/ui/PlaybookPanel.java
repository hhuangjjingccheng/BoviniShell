package com.jgl.bovinishell.ui;

import com.formdev.flatlaf.FlatClientProperties;
import com.jgl.bovinishell.config.AppIcons;
import com.jgl.bovinishell.config.I18nKeys;
import com.jgl.bovinishell.core.AppContext;
import com.jgl.bovinishell.core.EventBusManager;
import com.jgl.bovinishell.core.event.ToggleToolWindowEvent;
import com.jgl.bovinishell.model.AreaType;
import com.jgl.bovinishell.playbook.Playbook;
import com.jgl.bovinishell.playbook.PlaybookExecutionEngine;
import com.jgl.bovinishell.playbook.PlaybookRepository;
import com.jgl.bovinishell.playbook.PlaybookStep;
import com.jgl.bovinishell.ui.components.FallbackTextAreaUI;
import com.jgl.bovinishell.ui.components.RoundedCardPanel;
import com.jgl.bovinishell.ui.dialog.DialogWallpaperSupport;
import com.jgl.bovinishell.utils.ComboBoxUtils;
import com.jgl.bovinishell.utils.FontUtils;
import com.jgl.bovinishell.utils.I18nUtils;
import com.jgl.bovinishell.utils.ScrollBarUtils;
import com.jgl.bovinishell.utils.ThemeUtils;
import com.jgl.bovinishell.utils.ToastUtils;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import javax.swing.*;
import javax.swing.border.EmptyBorder;
import javax.swing.table.DefaultTableCellRenderer;
import javax.swing.table.DefaultTableModel;
import javax.swing.plaf.basic.BasicSplitPaneDivider;
import javax.swing.plaf.basic.BasicSplitPaneUI;
import java.awt.*;
import java.util.ArrayList;
import java.util.List;

/**
 * 右侧抽屉式交互式自动化运维剧本工作台面板 (PlaybookPanel)。
 * <p>
 * 严格遵循 WindowBuilder 三段式架构生命周期与圆角毛玻璃卡片规范，
 * 提供剧本可视化编排、步骤拖拽调整、动态变量配置、本地/远程命令执行与实时控制台日志回显。
 */
public class PlaybookPanel extends RoundedCardPanel {
    private static final Logger log = LoggerFactory.getLogger(PlaybookPanel.class);

    private final PlaybookRepository playbookRepository;
    private final PlaybookExecutionEngine executionEngine;
    private final MainWindow mainWindow;

    private JLabel titleLabel;
    private JLabel countBadgeLabel;
    private JButton closeBtn;

    private JComboBox<PlaybookItemWrapper> playbookComboBox;
    private JButton newPlaybookBtn;
    private JButton deletePlaybookBtn;
    private JButton savePlaybookBtn;

    private JTextField nameField;
    private JComboBox<String> failurePolicyComboBox;

    private JTable stepsTable;
    private DefaultTableModel stepsTableModel;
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
        // 1. 顶部综合标题与工具栏容器 (NORTH)
        JPanel northContainer = new JPanel();
        northContainer.setLayout(new BoxLayout(northContainer, BoxLayout.Y_AXIS));
        northContainer.setOpaque(false);
        northContainer.setAlignmentX(Component.LEFT_ALIGNMENT);
        northContainer.setBorder(new EmptyBorder(10, 10, 6, 10));

        // 1.1 顶部 Header (标题 + 徽标 + 关闭按钮)
        JPanel headerPanel = new JPanel(new BorderLayout(8, 0));
        headerPanel.setOpaque(false);
        headerPanel.setAlignmentX(Component.LEFT_ALIGNMENT);
        headerPanel.setPreferredSize(new Dimension(-1, 30));
        headerPanel.setMaximumSize(new Dimension(Integer.MAX_VALUE, 30));

        JPanel leftTitleGroup = new JPanel(new FlowLayout(FlowLayout.LEFT, 6, 0));
        leftTitleGroup.setOpaque(false);

        titleLabel = new JLabel(I18nUtils.getString(I18nKeys.PLAYBOOK_HEADER_TITLE));
        titleLabel.setFont(FontUtils.getUIFont(Font.BOLD, 13f));
        titleLabel.setIcon(AppIcons.PLAYBOOK.get(AppIcons.SIZE_MEDIUM));
        leftTitleGroup.add(titleLabel);

        countBadgeLabel = new JLabel("0");
        countBadgeLabel.setFont(FontUtils.getUIFont(Font.BOLD, 11f));
        countBadgeLabel.setForeground(new Color(99, 102, 241));
        countBadgeLabel.setBorder(BorderFactory.createEmptyBorder(1, 6, 1, 6));
        leftTitleGroup.add(countBadgeLabel);
        headerPanel.add(leftTitleGroup, BorderLayout.WEST);

        closeBtn = new JButton(AppIcons.CLOSE_ROUNDED.get(AppIcons.SIZE_SMALL));
        closeBtn.putClientProperty("JButton.buttonType", "toolBarButton");
        closeBtn.setCursor(Cursor.getPredefinedCursor(Cursor.HAND_CURSOR));
        closeBtn.setFocusable(false);
        headerPanel.add(closeBtn, BorderLayout.EAST);
        northContainer.add(headerPanel);
        northContainer.add(Box.createVerticalStrut(6));

        // 1.2 剧本选择与操作栏
        JPanel selectBar = new JPanel(new BorderLayout(6, 0));
        selectBar.setOpaque(false);
        selectBar.setAlignmentX(Component.LEFT_ALIGNMENT);
        selectBar.setPreferredSize(new Dimension(-1, 28));
        selectBar.setMaximumSize(new Dimension(Integer.MAX_VALUE, 28));

        playbookComboBox = new JComboBox<>();
        playbookComboBox.setFont(FontUtils.getUIFont(Font.BOLD, 12f));
        ComboBoxUtils.styleComboBox(playbookComboBox, item -> item != null ? item.toString() : "");
        selectBar.add(playbookComboBox, BorderLayout.CENTER);

        JPanel selectActions = new JPanel(new FlowLayout(FlowLayout.RIGHT, 2, 0));
        selectActions.setOpaque(false);
        newPlaybookBtn = new JButton(AppIcons.ADD_ROUNDED.get(AppIcons.SIZE_SMALL));
        newPlaybookBtn.setToolTipText(I18nUtils.getString(I18nKeys.PLAYBOOK_BTN_NEW));
        newPlaybookBtn.putClientProperty("JButton.buttonType", "toolBarButton");

        deletePlaybookBtn = new JButton(AppIcons.TAG_MINUS.get(AppIcons.SIZE_SMALL));
        deletePlaybookBtn.setToolTipText(I18nUtils.getString(I18nKeys.PLAYBOOK_BTN_DELETE));
        deletePlaybookBtn.putClientProperty("JButton.buttonType", "toolBarButton");

        savePlaybookBtn = new JButton(AppIcons.FILE_SHELL.get(AppIcons.SIZE_SMALL));
        savePlaybookBtn.setToolTipText(I18nUtils.getString(I18nKeys.PLAYBOOK_BTN_SAVE));
        savePlaybookBtn.putClientProperty("JButton.buttonType", "toolBarButton");

        selectActions.add(newPlaybookBtn);
        selectActions.add(deletePlaybookBtn);
        selectActions.add(savePlaybookBtn);
        selectBar.add(selectActions, BorderLayout.EAST);
        northContainer.add(selectBar);
        northContainer.add(Box.createVerticalStrut(6));

        // 1.3 剧本属性配置行 (名称 + 失败策略)
        JPanel metaRow = new JPanel(new BorderLayout(6, 0));
        metaRow.setOpaque(false);
        metaRow.setAlignmentX(Component.LEFT_ALIGNMENT);
        metaRow.setPreferredSize(new Dimension(-1, 28));
        metaRow.setMaximumSize(new Dimension(Integer.MAX_VALUE, 28));

        nameField = new JTextField();
        nameField.setFont(FontUtils.getUIFont(Font.PLAIN, 12f));
        nameField.putClientProperty(FlatClientProperties.PLACEHOLDER_TEXT, "剧本名称 (Playbook Name)");
        nameField.putClientProperty(FlatClientProperties.STYLE, "arc: 6; margin: 2,6,2,6;");
        metaRow.add(nameField, BorderLayout.CENTER);

        failurePolicyComboBox = new JComboBox<>(new String[]{
                I18nUtils.getString(I18nKeys.PLAYBOOK_FAIL_POLICY_ABORT),
                I18nUtils.getString(I18nKeys.PLAYBOOK_FAIL_POLICY_CONTINUE)
        });
        failurePolicyComboBox.setFont(FontUtils.getUIFont(Font.PLAIN, 11.5f));
        failurePolicyComboBox.setPreferredSize(new Dimension(112, 28));
        ComboBoxUtils.styleComboBox(failurePolicyComboBox);
        metaRow.add(failurePolicyComboBox, BorderLayout.EAST);
        northContainer.add(metaRow);

        add(northContainer, BorderLayout.NORTH);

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

        JLabel stepsTitle = new JLabel("编排步骤清单 (" + I18nUtils.getString(I18nKeys.PLAYBOOK_STEP_NAME) + "):");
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
        moveUpBtn.setToolTipText("上移步骤");
        moveUpBtn.putClientProperty("JButton.buttonType", "toolBarButton");

        moveDownBtn = new JButton(AppIcons.ARROW_DOWN.get(AppIcons.SIZE_TINY));
        moveDownBtn.setToolTipText("下移步骤");
        moveDownBtn.putClientProperty("JButton.buttonType", "toolBarButton");

        stepBtns.add(addStepBtn);
        stepBtns.add(removeStepBtn);
        stepBtns.add(moveUpBtn);
        stepBtns.add(moveDownBtn);
        stepsHeader.add(stepBtns, BorderLayout.EAST);
        stepsPanel.add(stepsHeader, BorderLayout.NORTH);

        // 步骤数据表格
        stepsTableModel = new DefaultTableModel(new Object[]{"#", "名称", "命令 (Command)"}, 0) {
            @Override
            public boolean isCellEditable(int row, int column) {
                return column > 0;
            }
        };
        stepsTable = new JTable(stepsTableModel);
        stepsTable.setFont(FontUtils.getTerminalFont(Font.PLAIN, 11.5f));
        stepsTable.setRowHeight(24);
        stepsTable.setOpaque(false);
        stepsTable.setShowGrid(false);
        stepsTable.getColumnModel().getColumn(0).setPreferredWidth(28);
        stepsTable.getColumnModel().getColumn(0).setMaxWidth(36);

        DefaultTableCellRenderer cellRenderer = new DefaultTableCellRenderer() {
            @Override
            public Component getTableCellRendererComponent(JTable table, Object value, boolean isSelected, boolean hasFocus, int row, int column) {
                JLabel label = (JLabel) super.getTableCellRendererComponent(table, value, isSelected, hasFocus, row, column);
                if (column == 0) {
                    label.setHorizontalAlignment(SwingConstants.CENTER);
                } else {
                    label.setHorizontalAlignment(SwingConstants.LEFT);
                }
                if (isSelected) {
                    label.setOpaque(true);
                    label.setBackground(ThemeUtils.isDark() ? new Color(255, 255, 255, 32) : new Color(0, 0, 0, 22));
                } else {
                    label.setOpaque(false);
                }
                return label;
            }
        };
        stepsTable.getColumnModel().getColumn(0).setCellRenderer(cellRenderer);
        stepsTable.getColumnModel().getColumn(1).setCellRenderer(cellRenderer);
        stepsTable.getColumnModel().getColumn(2).setCellRenderer(cellRenderer);

        JScrollPane tableScrollPane = new JScrollPane(stepsTable) {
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
                        g2.setColor(ThemeUtils.isDark() ? new Color(18, 20, 24, 140) : new Color(255, 255, 255, 140));
                        g2.fillRoundRect(0, 0, getWidth(), getHeight(), 6, 6);
                    } finally {
                        g2.dispose();
                    }
                }
                super.paintComponent(g);
            }
        };
        tableScrollPane.setOpaque(false);
        tableScrollPane.getViewport().setOpaque(false);
        tableScrollPane.getViewport().setScrollMode(JViewport.SIMPLE_SCROLL_MODE);
        tableScrollPane.setColumnHeaderView(stepsTable.getTableHeader());
        if (tableScrollPane.getColumnHeader() != null) {
            tableScrollPane.getColumnHeader().setOpaque(false);
        }
        tableScrollPane.setMinimumSize(new Dimension(0, 60));
        tableScrollPane.setPreferredSize(new Dimension(300, 180));
        tableScrollPane.setBorder(BorderFactory.createLineBorder(ThemeUtils.getHeaderSeparatorColor(), 1, true));
        ScrollBarUtils.applyIdeaScrollBar(tableScrollPane);
        stepsPanel.add(tableScrollPane, BorderLayout.CENTER);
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

        JLabel targetLabel = new JLabel("目标环境:");
        targetLabel.setFont(FontUtils.getUIFont(Font.PLAIN, 11.5f));
        targetLabel.setForeground(ThemeUtils.isDark() ? new Color(160, 165, 175) : new Color(90, 95, 105));
        targetRow.add(targetLabel, BorderLayout.WEST);

        targetSelectorComboBox = new JComboBox<>(new String[]{
                I18nUtils.getString(I18nKeys.PLAYBOOK_TARGET_ACTIVE),
                "本地系统终端 (Local Shell)"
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
        runBtn.setFont(FontUtils.getUIFont(Font.BOLD, 12f));
        runBtn.setCursor(Cursor.getPredefinedCursor(Cursor.HAND_CURSOR));
        runBtn.putClientProperty(FlatClientProperties.STYLE, "background: #16A34A; foreground: #FFFFFF; arc: 6;");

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

        JLabel consoleTitle = new JLabel("执行日志监视:");
        consoleTitle.setFont(FontUtils.getUIFont(Font.BOLD, 11.5f));
        consoleTitle.setForeground(ThemeUtils.isDark() ? new Color(160, 165, 175) : new Color(90, 95, 105));
        consoleHeader.add(consoleTitle, BorderLayout.WEST);

        clearConsoleBtn = new JButton("清空");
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
        consoleScrollPane.setPreferredSize(new Dimension(300, 130));
        consoleScrollPane.setMinimumSize(new Dimension(0, 50));
        consoleScrollPane.setBorder(BorderFactory.createLineBorder(ThemeUtils.getHeaderSeparatorColor(), 1, true));
        ScrollBarUtils.applyIdeaScrollBar(consoleScrollPane);
        logConsoleArea.add(consoleScrollPane, BorderLayout.CENTER);

        // 2.3 竖向分割面板组装 (放置于执行按钮下方、日志监视标题上方)
        splitPane = new JSplitPane(JSplitPane.VERTICAL_SPLIT, topWorkArea, logConsoleArea);
        splitPane.setOpaque(false);
        splitPane.setBackground(new Color(0, 0, 0, 0));
        splitPane.setBorder(BorderFactory.createEmptyBorder());
        splitPane.setDividerSize(6);
        splitPane.setContinuousLayout(true);
        splitPane.setResizeWeight(0.65);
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
    private void initEvents() {
        DialogWallpaperSupport.syncAreaGlassStyle(this, AreaType.SYSTEM_INFO);
        AreaWallpaperRenderer.forArea(AreaType.SYSTEM_INFO).addChangeListener(() -> {
            DialogWallpaperSupport.syncAreaGlassStyle(this, AreaType.SYSTEM_INFO);
            repaint();
        });

        closeBtn.addActionListener(e -> EventBusManager.post(new ToggleToolWindowEvent("Playbook")));

        playbookComboBox.addActionListener(e -> {
            PlaybookItemWrapper wrapper = (PlaybookItemWrapper) playbookComboBox.getSelectedItem();
            if (wrapper != null) {
                displayPlaybook(wrapper.playbook());
            }
        });

        newPlaybookBtn.addActionListener(e -> {
            Playbook pb = new Playbook("新建运维剧本", "");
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

        runBtn.addActionListener(e -> runPlaybook());

        stopBtn.addActionListener(e -> {
            if (currentPlaybook != null && executionEngine != null) {
                executionEngine.cancel(currentPlaybook.getId());
                appendConsoleLog("⚠️ 正在向引擎发送终止信号...\n");
            }
        });

        clearConsoleBtn.addActionListener(e -> executionConsole.setText(""));
    }

    private void syncAndSaveCurrentPlaybook() {
        if (currentPlaybook == null) return;
        currentPlaybook.setName(nameField.getText().trim());
        boolean isAbort = failurePolicyComboBox.getSelectedIndex() == 0;
        currentPlaybook.setFailurePolicy(isAbort ? Playbook.POLICY_ABORT : Playbook.POLICY_CONTINUE);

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
        ToastUtils.showToast(this, I18nUtils.getString(I18nKeys.PLAYBOOK_TOAST_SAVED));
        int selectedIndex = playbookComboBox.getSelectedIndex();
        loadData();
        if (selectedIndex >= 0 && selectedIndex < playbookComboBox.getItemCount()) {
            playbookComboBox.setSelectedIndex(selectedIndex);
        }
    }

    private void runPlaybook() {
        if (currentPlaybook == null || isRunning) return;
        syncAndSaveCurrentPlaybook();

        setRunningState(true);
        executionConsole.setText("");
        appendConsoleLog("🚀 正在启动剧本: " + currentPlaybook.getName() + " (共 " + currentPlaybook.getSteps().size() + " 个步骤)\n");

        PlaybookExecutionEngine.CommandRunner runner = (command, timeoutSeconds) -> {
            // 本地执行或向活跃终端下发执行
            return runCommandLocally(command, timeoutSeconds);
        };

        if (executionEngine != null) {
            executionEngine.executeAsync(currentPlaybook, runner, new PlaybookExecutionEngine.PlaybookExecutionListener() {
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
        String os = System.getProperty("os.name", "").toLowerCase();
        if (os.contains("win")) {
            pb = new ProcessBuilder("cmd.exe", "/c", command);
        } else {
            pb = new ProcessBuilder("/bin/sh", "-c", command);
        }
        pb.redirectErrorStream(true);
        Process p = pb.start();

        StringBuilder out = new StringBuilder();
        try (var reader = new java.io.BufferedReader(new java.io.InputStreamReader(p.getInputStream(), java.nio.charset.StandardCharsets.UTF_8))) {
            String line;
            while ((line = reader.readLine()) != null) {
                out.append(line).append("\n");
            }
        }
        boolean finished = p.waitFor(timeoutSeconds, java.util.concurrent.TimeUnit.SECONDS);
        if (!finished) {
            p.destroyForcibly();
            return new PlaybookExecutionEngine.StepExecutionResult(-1, "执行超时 (" + timeoutSeconds + "s)");
        }
        return new PlaybookExecutionEngine.StepExecutionResult(p.exitValue(), out.toString().trim());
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
        nameField.setText(playbook.getName());
        boolean isAbort = Playbook.POLICY_ABORT.equalsIgnoreCase(playbook.getFailurePolicy());
        failurePolicyComboBox.setSelectedIndex(isAbort ? 0 : 1);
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
        nameField.setText("");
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
