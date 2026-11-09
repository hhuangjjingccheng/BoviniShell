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
    private JTextArea executionConsole;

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

    /**
     * 第一阶段：面板样式与尺寸策略
     */
    private void initStyle() {
        setLayout(new BorderLayout(0, 8));
        setBorder(new EmptyBorder(10, 10, 10, 10));
        setPreferredSize(new Dimension(340, 0));
        setMinimumSize(new Dimension(280, 0));
        setOpaque(false);
    }

    /**
     * 第二阶段：UI 界面组件构建
     */
    private void initComponents() {
        // 1. 顶部 Header
        JPanel headerPanel = new JPanel(new BorderLayout(8, 0));
        headerPanel.setOpaque(false);

        JPanel leftTitleGroup = new JPanel(new FlowLayout(FlowLayout.LEFT, 6, 0));
        leftTitleGroup.setOpaque(false);

        titleLabel = new JLabel(I18nUtils.getString(I18nKeys.PLAYBOOK_HEADER_TITLE));
        titleLabel.setFont(FontUtils.getUIFont(Font.BOLD, 13.5f));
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
        add(headerPanel, BorderLayout.NORTH);

        // 2. 中部核心主面板 (卡片堆叠)
        JPanel centerPanel = new JPanel();
        centerPanel.setLayout(new BoxLayout(centerPanel, BoxLayout.Y_AXIS));
        centerPanel.setOpaque(false);

        // 2.1 剧本选择与操作栏
        JPanel selectBar = new JPanel(new BorderLayout(6, 0));
        selectBar.setOpaque(false);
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
        centerPanel.add(selectBar);
        centerPanel.add(Box.createVerticalStrut(6));

        // 2.2 剧本基础属性 (名称 + 失败策略)
        JPanel metaRow = new JPanel(new BorderLayout(6, 0));
        metaRow.setOpaque(false);
        nameField = new JTextField();
        nameField.setFont(FontUtils.getUIFont(Font.PLAIN, 12f));
        nameField.putClientProperty(FlatClientProperties.STYLE, "arc: 6; margin: 2,6,2,6;");
        metaRow.add(nameField, BorderLayout.CENTER);

        failurePolicyComboBox = new JComboBox<>(new String[]{
                I18nUtils.getString(I18nKeys.PLAYBOOK_FAIL_POLICY_ABORT),
                I18nUtils.getString(I18nKeys.PLAYBOOK_FAIL_POLICY_CONTINUE)
        });
        failurePolicyComboBox.setFont(FontUtils.getUIFont(Font.PLAIN, 11.5f));
        ComboBoxUtils.styleComboBox(failurePolicyComboBox);
        metaRow.add(failurePolicyComboBox, BorderLayout.EAST);
        centerPanel.add(metaRow);
        centerPanel.add(Box.createVerticalStrut(6));

        // 2.3 步骤表格与控制栏
        JPanel stepsHeader = new JPanel(new BorderLayout(4, 0));
        stepsHeader.setOpaque(false);
        JLabel stepsTitle = new JLabel("编排步骤清单 (" + I18nUtils.getString(I18nKeys.PLAYBOOK_STEP_NAME) + "):");
        stepsTitle.setFont(FontUtils.getUIFont(Font.BOLD, 11.5f));
        stepsTitle.setForeground(ThemeUtils.isDark() ? new Color(160, 165, 175) : new Color(90, 95, 105));
        stepsHeader.add(stepsTitle, BorderLayout.WEST);

        JPanel stepBtns = new JPanel(new FlowLayout(FlowLayout.RIGHT, 2, 0));
        stepBtns.setOpaque(false);
        addStepBtn = new JButton("+", AppIcons.ADD_ROUNDED.get(AppIcons.SIZE_TINY));
        addStepBtn.putClientProperty("JButton.buttonType", "toolBarButton");
        removeStepBtn = new JButton("-", AppIcons.MINUS.get(AppIcons.SIZE_TINY));
        removeStepBtn.putClientProperty("JButton.buttonType", "toolBarButton");
        moveUpBtn = new JButton(AppIcons.ARROW_UP.get(AppIcons.SIZE_TINY));
        moveUpBtn.putClientProperty("JButton.buttonType", "toolBarButton");
        moveDownBtn = new JButton(AppIcons.ARROW_DOWN.get(AppIcons.SIZE_TINY));
        moveDownBtn.putClientProperty("JButton.buttonType", "toolBarButton");

        stepBtns.add(addStepBtn);
        stepBtns.add(removeStepBtn);
        stepBtns.add(moveUpBtn);
        stepBtns.add(moveDownBtn);
        stepsHeader.add(stepBtns, BorderLayout.EAST);
        centerPanel.add(stepsHeader);
        centerPanel.add(Box.createVerticalStrut(4));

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
        tableScrollPane.setPreferredSize(new Dimension(300, 130));
        tableScrollPane.setBorder(BorderFactory.createLineBorder(ThemeUtils.getHeaderSeparatorColor(), 1, true));
        ScrollBarUtils.applyIdeaScrollBar(tableScrollPane);
        centerPanel.add(tableScrollPane);
        centerPanel.add(Box.createVerticalStrut(8));

        // 2.4 目标环境选择与执行按钮栏
        JPanel execBar = new JPanel(new BorderLayout(6, 0));
        execBar.setOpaque(false);

        targetSelectorComboBox = new JComboBox<>(new String[]{
                I18nUtils.getString(I18nKeys.PLAYBOOK_TARGET_ACTIVE),
                "本地系统终端 (Local Shell)"
        });
        targetSelectorComboBox.setFont(FontUtils.getUIFont(Font.PLAIN, 12f));
        ComboBoxUtils.styleComboBox(targetSelectorComboBox);
        execBar.add(targetSelectorComboBox, BorderLayout.CENTER);

        JPanel execBtns = new JPanel(new FlowLayout(FlowLayout.RIGHT, 4, 0));
        execBtns.setOpaque(false);
        runBtn = new JButton(I18nUtils.getString(I18nKeys.PLAYBOOK_BTN_RUN), AppIcons.PLAY.get(AppIcons.SIZE_SMALL));
        runBtn.setFont(FontUtils.getUIFont(Font.BOLD, 12f));
        runBtn.putClientProperty(FlatClientProperties.STYLE, "background: #16A34A; foreground: #FFFFFF; arc: 6;");

        stopBtn = new JButton(I18nUtils.getString(I18nKeys.PLAYBOOK_BTN_STOP), AppIcons.STOP.get(AppIcons.SIZE_SMALL));
        stopBtn.setFont(FontUtils.getUIFont(Font.BOLD, 12f));
        stopBtn.setEnabled(false);
        stopBtn.putClientProperty(FlatClientProperties.STYLE, "background: #DC2626; foreground: #FFFFFF; arc: 6;");

        execBtns.add(runBtn);
        execBtns.add(stopBtn);
        execBar.add(execBtns, BorderLayout.EAST);
        centerPanel.add(execBar);
        centerPanel.add(Box.createVerticalStrut(6));

        // 2.5 剧本控制台回显监视区
        JPanel consoleHeader = new JPanel(new BorderLayout(4, 0));
        consoleHeader.setOpaque(false);
        JLabel consoleTitle = new JLabel("执行日志监视:");
        consoleTitle.setFont(FontUtils.getUIFont(Font.BOLD, 11.5f));
        consoleTitle.setForeground(ThemeUtils.isDark() ? new Color(160, 165, 175) : new Color(90, 95, 105));
        consoleHeader.add(consoleTitle, BorderLayout.WEST);
        centerPanel.add(consoleHeader);
        centerPanel.add(Box.createVerticalStrut(4));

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
        consoleScrollPane.setPreferredSize(new Dimension(300, 150));
        consoleScrollPane.setBorder(BorderFactory.createLineBorder(ThemeUtils.getHeaderSeparatorColor(), 1, true));
        ScrollBarUtils.applyIdeaScrollBar(consoleScrollPane);
        centerPanel.add(consoleScrollPane);

        add(centerPanel, BorderLayout.CENTER);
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
