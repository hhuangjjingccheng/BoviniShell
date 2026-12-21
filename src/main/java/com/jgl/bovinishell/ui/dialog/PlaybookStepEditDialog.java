package com.jgl.bovinishell.ui.dialog;

import com.formdev.flatlaf.FlatClientProperties;
import com.jgl.bovinishell.config.AppIcons;
import com.jgl.bovinishell.config.I18nKeys;
import com.jgl.bovinishell.core.AppExecutors;
import com.jgl.bovinishell.model.AreaType;
import com.jgl.bovinishell.playbook.PlaybookStep;
import com.jgl.bovinishell.ui.AreaWallpaperRenderer;
import com.jgl.bovinishell.ui.ThemeRefreshable;
import com.jgl.bovinishell.ui.components.FallbackTextAreaUI;
import com.jgl.bovinishell.utils.FontUtils;
import com.jgl.bovinishell.utils.I18nUtils;
import com.jgl.bovinishell.utils.MacWindowUtils;
import com.jgl.bovinishell.utils.ScrollBarUtils;
import com.jgl.bovinishell.utils.ShellCodeFormatter;
import com.jgl.bovinishell.utils.ThemeUtils;
import com.jgl.bovinishell.utils.ToastUtils;
import com.jgl.bovinishell.utils.WindowUtils;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import javax.swing.*;
import javax.swing.border.EmptyBorder;
import javax.swing.event.CaretEvent;
import javax.swing.event.CaretListener;
import javax.swing.event.DocumentEvent;
import javax.swing.event.DocumentListener;
import javax.swing.text.BadLocationException;
import javax.swing.text.Element;
import java.awt.*;
import java.awt.event.ActionEvent;
import java.awt.event.ComponentAdapter;
import java.awt.event.ComponentEvent;
import java.awt.event.KeyEvent;
import java.awt.geom.Rectangle2D;
import java.awt.geom.RoundRectangle2D;

/**
 * 运维剧本编排步骤编辑弹窗 (PlaybookStepEditDialog)。
 * <p>
 * 提供双击表格步骤名称或命令时弹出的大屏多行可视化编辑对话框：
 * <ul>
 *   <li>支持 Shell 词法语法高亮、行号边栏、自动换行切换与一键代码格式化（{@code ⌥⌘L} / {@code Ctrl+Alt+L}）；</li>
 *   <li>主体采用 {@link BorderLayout} 弹性分配空间，确保执行命令编辑区充裕舒展且圆角裁剪无溢出；</li>
 *   <li>支持步骤名称、执行命令、超时限制、错误忽略及前后置断言完整参数配置；</li>
 *   <li>遵循 Apple HIG 规范，支持 Esc 取消、⌘+Enter / Ctrl+Enter 快捷保存与弹窗壁纸融合。</li>
 * </ul>
 */
public class PlaybookStepEditDialog extends JDialog implements ThemeRefreshable {
    private static final Logger log = LoggerFactory.getLogger(PlaybookStepEditDialog.class);

    private static final int DEFAULT_WIDTH = 640;
    private static final int DEFAULT_HEIGHT = 540;
    private static final int MIN_WIDTH = 520;
    private static final int MIN_HEIGHT = 440;
    private static final int STANDARD_FIELD_HEIGHT = 30;

    private final PlaybookStep step;
    private final int stepIndex;
    private final int totalSteps;
    private final int focusColumn;
    private boolean confirmed = false;

    private DialogTitleBarPanel titleBarPanel;
    private JTextField nameField;
    private JTextArea commandArea;
    private JScrollPane commandScrollPane;
    private CommandLineNumberGutter lineNumberGutter;
    private JCheckBox wordWrapCheckBox;
    private JButton formatCommandBtn;
    private JSpinner timeoutSpinner;
    private JCheckBox ignoreFailureCheckBox;
    private JTextField preCheckField;
    private JTextField expectedRegexField;

    private JButton saveBtn;
    private JButton cancelBtn;

    /**
     * 弹出剧本步骤编辑对话框。
     *
     * @param owner       父级窗口
     * @param step        待编辑的步骤对象
     * @param stepIndex   步骤当前索引（1-based）
     * @param totalSteps  剧本总步骤数
     * @param focusColumn 触发双击的列索引（1: 名称，2: 命令）
     * @return 若用户保存成功返回 true，取消则返回 false
     */
    public static boolean showDialog(Window owner, PlaybookStep step, int stepIndex, int totalSteps, int focusColumn) {
        if (step == null) {
            return false;
        }
        Window resolvedOwner = WindowUtils.resolveDialogOwner(owner);
        PlaybookStepEditDialog dialog = new PlaybookStepEditDialog(resolvedOwner, step, stepIndex, totalSteps, focusColumn);
        dialog.setVisible(true);
        return dialog.confirmed;
    }

    public PlaybookStepEditDialog(Window owner, PlaybookStep step, int stepIndex, int totalSteps, int focusColumn) {
        super(owner, "编辑编排步骤", ModalityType.APPLICATION_MODAL);
        this.step = step;
        this.stepIndex = stepIndex;
        this.totalSteps = totalSteps;
        this.focusColumn = focusColumn;

        initUI();
        initShortcuts();
    }

    private void initUI() {
        setSize(DEFAULT_WIDTH, DEFAULT_HEIGHT);
        setMinimumSize(new Dimension(MIN_WIDTH, MIN_HEIGHT));
        setLocationRelativeTo(getOwner());
        setResizable(true);
        setDefaultCloseOperation(WindowConstants.DISPOSE_ON_CLOSE);
        WindowUtils.installEscapeCloseOperation(this, this::onCancel);

        Color cardBg = ThemeUtils.getCardBackgroundColor();
        getContentPane().setBackground(cardBg);
        getRootPane().putClientProperty(FlatClientProperties.TITLE_BAR_BACKGROUND, cardBg);

        // macOS 原生透明标题栏与红绿灯融合
        MacWindowUtils.applyDialogTrafficLights(this, DialogTitleBarPanel.DEFAULT_HEIGHT);

        getContentPane().setLayout(new BorderLayout(0, 0));

        // 1. 顶部标准标题栏
        titleBarPanel = new DialogTitleBarPanel(
                this,
                "编辑编排步骤",
                AppIcons.PLAYBOOK.get(AppIcons.SIZE_TAB, ThemeUtils.getInfoColor())
        );
        if (stepIndex > 0) {
            titleBarPanel.setBadgeText("#" + stepIndex + (totalSteps > 0 ? (" / " + totalSteps) : ""));
        }
        getContentPane().add(titleBarPanel, BorderLayout.NORTH);

        // 2. 主体表单区：采用 BorderLayout 让「执行命令」编辑区充分占据全部剩余纵向空间
        JPanel contentPanel = new JPanel(new BorderLayout(0, 12));
        contentPanel.setOpaque(false);
        contentPanel.setBorder(new EmptyBorder(12, 18, 12, 18));

        contentPanel.add(createNameRow(), BorderLayout.NORTH);
        contentPanel.add(createCommandRow(), BorderLayout.CENTER);
        contentPanel.add(createAdvancedOptionsCard(), BorderLayout.SOUTH);

        getContentPane().add(contentPanel, BorderLayout.CENTER);

        // 3. 底部操作动作栏
        getContentPane().add(createBottomActionBar(), BorderLayout.SOUTH);

        // 4. 挂载弹框壁纸与毛玻璃效果
        DialogWallpaperSupport.install(this);

        // 5. 依据触发来源智能激活聚焦
        SwingUtilities.invokeLater(() -> {
            if (focusColumn == 2) {
                commandArea.requestFocusInWindow();
                commandArea.setCaretPosition(0);
            } else {
                nameField.requestFocusInWindow();
                nameField.selectAll();
            }
        });
    }

    private JPanel createNameRow() {
        JPanel panel = new JPanel(new BorderLayout(0, 5));
        panel.setOpaque(false);

        JLabel label = new JLabel(I18nUtils.getString(I18nKeys.PLAYBOOK_UI_STEP_NAME));
        label.setFont(FontUtils.getUIFont(Font.BOLD, 12f));
        label.setForeground(UIManager.getColor("Label.foreground"));
        panel.add(label, BorderLayout.NORTH);

        nameField = new JTextField();
        nameField.setFont(FontUtils.getUIFont(Font.PLAIN, 12.5f));
        nameField.putClientProperty(FlatClientProperties.STYLE, "arc: 6; margin: 2,6,2,6;");
        nameField.putClientProperty(FlatClientProperties.PLACEHOLDER_TEXT, "输入步骤标题，例如：检查系统运行时间与平均负载");
        nameField.setText(step.getName());
        nameField.setPreferredSize(new Dimension(0, STANDARD_FIELD_HEIGHT));
        nameField.setMinimumSize(new Dimension(0, STANDARD_FIELD_HEIGHT));
        nameField.addActionListener(e -> {
            commandArea.requestFocusInWindow();
            commandArea.setCaretPosition(0);
        });
        panel.add(nameField, BorderLayout.CENTER);

        return panel;
    }

    private JPanel createCommandRow() {
        JPanel panel = new JPanel(new BorderLayout(0, 6));
        panel.setOpaque(false);

        // 顶部标签与编辑工具条（语法提示 + 自动换行 + 一键格式化）
        JPanel headerRow = new JPanel(new BorderLayout(8, 0));
        headerRow.setOpaque(false);

        JLabel label = new JLabel(I18nUtils.getString(I18nKeys.PLAYBOOK_UI_STEP_COMMAND));
        label.setFont(FontUtils.getUIFont(Font.BOLD, 12f));
        label.setForeground(UIManager.getColor("Label.foreground"));
        headerRow.add(label, BorderLayout.WEST);

        JPanel rightTools = new JPanel(new FlowLayout(FlowLayout.RIGHT, 8, 0));
        rightTools.setOpaque(false);

        JLabel hint = new JLabel(I18nUtils.getString(I18nKeys.PLAYBOOK_UI_STEP_VAR_HINT));
        hint.setFont(FontUtils.getUIFont(Font.PLAIN, 11f));
        hint.setForeground(UIManager.getColor("Label.disabledForeground"));
        rightTools.add(hint);

        wordWrapCheckBox = new JCheckBox(I18nUtils.getString(I18nKeys.EDITOR_UI_CHECK_WORD_WRAP), true);
        wordWrapCheckBox.setFont(FontUtils.getUIFont(Font.PLAIN, 11.5f));
        wordWrapCheckBox.setForeground(UIManager.getColor("Label.disabledForeground"));
        wordWrapCheckBox.setOpaque(false);
        wordWrapCheckBox.setFocusable(false);
        wordWrapCheckBox.setCursor(Cursor.getPredefinedCursor(Cursor.HAND_CURSOR));
        wordWrapCheckBox.addActionListener(e -> applyWordWrapSetting(wordWrapCheckBox.isSelected()));
        rightTools.add(wordWrapCheckBox);

        formatCommandBtn = new JButton(AppIcons.FORMAT.get(AppIcons.SIZE_SMALL));
        formatCommandBtn.putClientProperty("JButton.buttonType", "toolBarButton");
        formatCommandBtn.setFocusable(false);
        formatCommandBtn.setCursor(Cursor.getPredefinedCursor(Cursor.HAND_CURSOR));
        formatCommandBtn.setToolTipText(I18nUtils.getString(I18nKeys.CMDEDITOR_TOOLTIP_FORMAT));
        formatCommandBtn.addActionListener(e -> formatCommandAsync());
        rightTools.add(formatCommandBtn);

        headerRow.add(rightTools, BorderLayout.EAST);
        panel.add(headerRow, BorderLayout.NORTH);

        // 代码编辑区：Shell 语法高亮 + 中文字体回退 + 舒展留白
        commandArea = new JTextArea();
        FallbackTextAreaUI.applyShellSyntax(commandArea);
        commandArea.setFont(FontUtils.getTerminalFont(Font.PLAIN, 12.5f));
        commandArea.setLineWrap(true);
        commandArea.setWrapStyleWord(true);
        commandArea.setTabSize(4);
        commandArea.setText(step.getCommand());
        commandArea.setCaretPosition(0);
        commandArea.setOpaque(false);
        commandArea.setForeground(ThemeUtils.isDark() ? new Color(223, 225, 229) : new Color(30, 30, 30));
        commandArea.setCaretColor(commandArea.getForeground());
        commandArea.setBorder(new EmptyBorder(10, 12, 10, 14));

        lineNumberGutter = new CommandLineNumberGutter(commandArea);

        commandScrollPane = new JScrollPane(commandArea) {
            @Override
            protected void paintComponent(Graphics g) {
                Graphics2D g2 = (Graphics2D) g.create();
                try {
                    g2.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
                    boolean hasWp = AreaWallpaperRenderer.forArea(AreaType.DIALOG).hasWallpaper();
                    g2.setColor(hasWp ? ThemeUtils.getGlassCardBackground() : ThemeUtils.getInputFieldBackground());
                    g2.fillRoundRect(0, 0, getWidth(), getHeight(), 8, 8);
                } finally {
                    g2.dispose();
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
                        g2.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
                        g2.clip(new RoundRectangle2D.Float(1, 1, w - 2, h - 2, 7, 7));
                        super.paintChildren(g2);
                    } finally {
                        g2.dispose();
                    }
                } else {
                    super.paintChildren(g);
                }
            }
        };
        commandScrollPane.setOpaque(false);
        commandScrollPane.getViewport().setOpaque(false);
        commandScrollPane.getViewport().setScrollMode(JViewport.SIMPLE_SCROLL_MODE);
        commandScrollPane.setRowHeaderView(lineNumberGutter);
        if (commandScrollPane.getRowHeader() != null) {
            commandScrollPane.getRowHeader().setOpaque(false);
            commandScrollPane.getRowHeader().setScrollMode(JViewport.SIMPLE_SCROLL_MODE);
        }
        commandScrollPane.getViewport().addChangeListener(e -> {
            if (lineNumberGutter != null) {
                lineNumberGutter.syncSize();
            }
        });
        commandScrollPane.setPreferredSize(new Dimension(-1, 210));
        commandScrollPane.setMinimumSize(new Dimension(-1, 120));
        commandScrollPane.setBorder(ThemeUtils.createDynamicRoundedBorder(1, 8, ThemeUtils::getGlassBorderColor));
        ScrollBarUtils.applyIdeaScrollBar(commandScrollPane);
        panel.add(commandScrollPane, BorderLayout.CENTER);

        return panel;
    }

    private void applyWordWrapSetting(boolean enabled) {
        if (commandArea == null) {
            return;
        }
        commandArea.setLineWrap(enabled);
        commandArea.setWrapStyleWord(enabled);
        if (lineNumberGutter != null) {
            SwingUtilities.invokeLater(lineNumberGutter::syncSize);
        }
    }

    /**
     * 在后台虚拟线程执行 Shell 代码格式化并回投至编辑区（严禁阻塞 Swing EDT）。
     */
    private void formatCommandAsync() {
        if (commandArea == null) {
            return;
        }
        String raw = commandArea.getText();
        if (raw == null || raw.isBlank()) {
            return;
        }
        if (formatCommandBtn != null) {
            formatCommandBtn.setEnabled(false);
        }
        AppExecutors.virtualIo().execute(() -> {
            String formatted = raw;
            try {
                String result = ShellCodeFormatter.format(raw);
                if (result != null && !result.isBlank()) {
                    formatted = result.stripTrailing();
                }
            } catch (Exception ex) {
                log.warn("格式化编排步骤命令异常: {}", ex.getMessage());
            }
            final String finalText = formatted;
            SwingUtilities.invokeLater(() -> {
                if (formatCommandBtn != null) {
                    formatCommandBtn.setEnabled(true);
                }
                if (!finalText.equals(commandArea.getText())) {
                    commandArea.setText(finalText);
                    commandArea.setCaretPosition(0);
                    if (lineNumberGutter != null) {
                        lineNumberGutter.syncSize();
                    }
                    ToastUtils.showToast(this, I18nUtils.getString(I18nKeys.CMDEDITOR_TOAST_FORMATTED));
                }
            });
        });
    }

    private JPanel createAdvancedOptionsCard() {
        JPanel card = new JPanel(new GridBagLayout()) {
            @Override
            protected void paintComponent(Graphics g) {
                Graphics2D g2 = (Graphics2D) g.create();
                try {
                    g2.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
                    boolean hasWp = AreaWallpaperRenderer.forArea(AreaType.DIALOG).hasWallpaper();
                    if (hasWp) {
                        g2.setColor(ThemeUtils.getGlassCardBackground());
                        g2.fillRoundRect(0, 0, getWidth(), getHeight(), 8, 8);
                    }
                } finally {
                    g2.dispose();
                }
                super.paintComponent(g);
            }
        };
        card.setOpaque(false);
        card.setBorder(BorderFactory.createCompoundBorder(
                ThemeUtils.createDynamicRoundedBorder(1, 8, ThemeUtils::getGlassBorderColor),
                new EmptyBorder(10, 14, 10, 14)
        ));

        GridBagConstraints gbc = new GridBagConstraints();
        gbc.insets = new Insets(3, 4, 3, 4);
        gbc.anchor = GridBagConstraints.WEST;

        // 1. 超时时间
        gbc.gridx = 0;
        gbc.gridy = 0;
        gbc.fill = GridBagConstraints.NONE;
        JLabel timeoutLabel = new JLabel(I18nUtils.getString(I18nKeys.PLAYBOOK_UI_STEP_TIMEOUT));
        timeoutLabel.setFont(FontUtils.getUIFont(Font.PLAIN, 12f));
        card.add(timeoutLabel, gbc);

        gbc.gridx = 1;
        gbc.fill = GridBagConstraints.NONE;
        timeoutSpinner = createStyledNumberSpinner(Math.max(1, step.getTimeoutSeconds()), 1, 3600, 5, 80);
        card.add(timeoutSpinner, gbc);

        gbc.gridx = 2;
        JLabel secLabel = new JLabel(I18nUtils.getString(I18nKeys.PLAYBOOK_UI_STEP_SECONDS));
        secLabel.setFont(FontUtils.getUIFont(Font.PLAIN, 12f));
        secLabel.setForeground(UIManager.getColor("Label.disabledForeground"));
        card.add(secLabel, gbc);

        // 2. 失败容错
        gbc.gridx = 3;
        gbc.weightx = 1.0;
        gbc.insets = new Insets(3, 16, 3, 4);
        ignoreFailureCheckBox = new JCheckBox(I18nUtils.getString(I18nKeys.PLAYBOOK_UI_STEP_IGNORE_FAILURE));
        ignoreFailureCheckBox.setFont(FontUtils.getUIFont(Font.PLAIN, 12f));
        ignoreFailureCheckBox.setSelected(step.isIgnoreFailure());
        ignoreFailureCheckBox.setOpaque(false);
        card.add(ignoreFailureCheckBox, gbc);

        // 3. 可选前置检查
        gbc.gridx = 0;
        gbc.gridy = 1;
        gbc.weightx = 0.0;
        gbc.insets = new Insets(6, 4, 3, 4);
        JLabel preCheckLabel = new JLabel(I18nUtils.getString(I18nKeys.PLAYBOOK_UI_STEP_PRECHECK));
        preCheckLabel.setFont(FontUtils.getUIFont(Font.PLAIN, 11.5f));
        preCheckLabel.setForeground(UIManager.getColor("Label.disabledForeground"));
        card.add(preCheckLabel, gbc);

        gbc.gridx = 1;
        gbc.gridwidth = 3;
        gbc.weightx = 1.0;
        gbc.fill = GridBagConstraints.HORIZONTAL;
        preCheckField = new JTextField(step.getPreCheck());
        preCheckField.setFont(FontUtils.getTerminalFont(Font.PLAIN, 11.5f));
        preCheckField.putClientProperty(FlatClientProperties.PLACEHOLDER_TEXT, "可选：执行前先运行此命令，退出码 0 时方继续执行");
        preCheckField.putClientProperty(FlatClientProperties.STYLE, "arc: 4; margin: 1,4,1,4;");
        card.add(preCheckField, gbc);

        // 4. 可选后置正则断言
        gbc.gridx = 0;
        gbc.gridy = 2;
        gbc.gridwidth = 1;
        gbc.weightx = 0.0;
        gbc.fill = GridBagConstraints.NONE;
        JLabel regexLabel = new JLabel(I18nUtils.getString(I18nKeys.PLAYBOOK_UI_STEP_EXPECT_REGEX));
        regexLabel.setFont(FontUtils.getUIFont(Font.PLAIN, 11.5f));
        regexLabel.setForeground(UIManager.getColor("Label.disabledForeground"));
        card.add(regexLabel, gbc);

        gbc.gridx = 1;
        gbc.gridwidth = 3;
        gbc.weightx = 1.0;
        gbc.fill = GridBagConstraints.HORIZONTAL;
        expectedRegexField = new JTextField(step.getExpectedRegex());
        expectedRegexField.setFont(FontUtils.getTerminalFont(Font.PLAIN, 11.5f));
        expectedRegexField.putClientProperty(FlatClientProperties.PLACEHOLDER_TEXT, "可选：输出内容匹配该正则表达式时方判定为成功");
        expectedRegexField.putClientProperty(FlatClientProperties.STYLE, "arc: 4; margin: 1,4,1,4;");
        card.add(expectedRegexField, gbc);

        return card;
    }

    /**
     * 创建与设置界面 RGB 微调框风格一致的一体化数字微调框
     * （内置标准上下箭头按钮、水平分隔线、圆角边框与居中数值显示）
     */
    private JSpinner createStyledNumberSpinner(int initialValue, int min, int max, int stepSize, int width) {
        JSpinner spinner = new JSpinner(new SpinnerNumberModel(initialValue, min, max, stepSize)) {
            @Override
            protected void paintChildren(Graphics g) {
                super.paintChildren(g);
                for (Component c : getComponents()) {
                    if ("Spinner.nextButton".equals(c.getName())) {
                        Graphics2D g2 = (Graphics2D) g.create();
                        try {
                            Color sep = UIManager.getColor("Spinner.buttonSeparatorColor");
                            if (sep == null) {
                                sep = UIManager.getColor("Component.borderColor");
                            }
                            if (sep == null) {
                                sep = new Color(255, 255, 255, 30);
                            }
                            g2.setColor(sep);
                            int y = c.getY() + c.getHeight() - 1;
                            g2.drawLine(c.getX(), y, c.getX() + c.getWidth() - 1, y);
                        } finally {
                            g2.dispose();
                        }
                        break;
                    }
                }
            }
        };
        spinner.setFont(FontUtils.getUIFont(Font.PLAIN, 12f));
        spinner.putClientProperty(FlatClientProperties.STYLE, "buttonStyle: standard; buttonSeparatorWidth: 1; arc: 6;");
        if (spinner.getEditor() instanceof JSpinner.DefaultEditor ed) {
            JTextField tf = ed.getTextField();
            tf.setHorizontalAlignment(JTextField.CENTER);
            tf.setMargin(new Insets(0, 2, 0, 2));
        }
        Dimension size = new Dimension(width, 26);
        spinner.setPreferredSize(size);
        spinner.setMinimumSize(size);
        spinner.setMaximumSize(size);
        return spinner;
    }

    private JPanel createBottomActionBar() {
        JPanel bar = new JPanel(new BorderLayout());
        bar.setOpaque(false);
        bar.setBorder(BorderFactory.createCompoundBorder(
                ThemeUtils.createDynamicMatteBorder(1, 0, 0, 0, ThemeUtils::getHeaderSeparatorColor),
                new EmptyBorder(10, 18, 12, 18)
        ));

        String shortcutKey = MacWindowUtils.isMac() ? "⌘+Enter" : "Ctrl+Enter";
        JLabel shortcutHint = new JLabel(I18nUtils.getString(I18nKeys.KEYMANAGER_UI_HINT_QUICK_SAVE, shortcutKey));
        shortcutHint.setFont(FontUtils.getUIFont(Font.PLAIN, 11f));
        shortcutHint.setForeground(UIManager.getColor("Label.disabledForeground"));
        shortcutHint.setIcon(AppIcons.KEY.get(12, ThemeUtils.getInfoColor()));
        bar.add(shortcutHint, BorderLayout.WEST);

        JPanel rightBtns = new JPanel(new FlowLayout(FlowLayout.RIGHT, 8, 0));
        rightBtns.setOpaque(false);

        cancelBtn = new JButton(I18nUtils.getString(I18nKeys.COMMON_CANCEL));
        cancelBtn.setFont(FontUtils.getUIFont(Font.PLAIN, 12f));
        cancelBtn.setFocusable(false);
        cancelBtn.addActionListener(e -> onCancel());

        saveBtn = new JButton(I18nUtils.getString(I18nKeys.COMMON_SAVE));
        saveBtn.putClientProperty("JButton.buttonType", "default");
        saveBtn.setFont(FontUtils.getUIFont(Font.BOLD, 12f));
        saveBtn.setFocusable(false);
        saveBtn.addActionListener(e -> onSave());

        rightBtns.add(cancelBtn);
        rightBtns.add(saveBtn);
        bar.add(rightBtns, BorderLayout.EAST);

        return bar;
    }

    private void initShortcuts() {
        int mask = Toolkit.getDefaultToolkit().getMenuShortcutKeyMaskEx();
        KeyStroke saveKey = KeyStroke.getKeyStroke(KeyEvent.VK_ENTER, mask);
        getRootPane().getInputMap(JComponent.WHEN_IN_FOCUSED_WINDOW).put(saveKey, "saveStepAction");
        getRootPane().getActionMap().put("saveStepAction", new AbstractAction() {
            @Override
            public void actionPerformed(ActionEvent e) {
                onSave();
            }
        });

        KeyStroke formatKey = KeyStroke.getKeyStroke(KeyEvent.VK_L, mask | KeyEvent.ALT_DOWN_MASK);
        getRootPane().getInputMap(JComponent.WHEN_IN_FOCUSED_WINDOW).put(formatKey, "formatStepCommand");
        getRootPane().getActionMap().put("formatStepCommand", new AbstractAction() {
            @Override
            public void actionPerformed(ActionEvent e) {
                formatCommandAsync();
            }
        });
    }

    private void onSave() {
        String name = nameField.getText().trim();
        if (name.isEmpty()) {
            ToastUtils.showToast(this, I18nUtils.getString(I18nKeys.PLAYBOOK_UI_STEP_NAME_EMPTY));
            nameField.requestFocusInWindow();
            return;
        }

        String command = commandArea.getText().trim();
        if (command.isEmpty()) {
            ToastUtils.showToast(this, I18nUtils.getString(I18nKeys.PLAYBOOK_UI_STEP_CMD_EMPTY));
            commandArea.requestFocusInWindow();
            return;
        }

        step.setName(name);
        step.setCommand(command);
        step.setTimeoutSeconds((Integer) timeoutSpinner.getValue());
        step.setIgnoreFailure(ignoreFailureCheckBox.isSelected());
        step.setPreCheck(preCheckField != null ? preCheckField.getText().trim() : "");
        step.setExpectedRegex(expectedRegexField != null ? expectedRegexField.getText().trim() : "");

        this.confirmed = true;
        dispose();
    }

    private void onCancel() {
        this.confirmed = false;
        dispose();
    }

    @Override
    public void refreshTheme() {
        Color cardBg = ThemeUtils.getCardBackgroundColor();
        getContentPane().setBackground(cardBg);
        getRootPane().putClientProperty(FlatClientProperties.TITLE_BAR_BACKGROUND, cardBg);
        if (titleBarPanel != null) {
            titleBarPanel.refreshTheme();
        }
        if (commandArea != null) {
            commandArea.setForeground(ThemeUtils.isDark() ? new Color(223, 225, 229) : new Color(30, 30, 30));
            commandArea.setCaretColor(commandArea.getForeground());
            commandArea.repaint();
        }
        if (lineNumberGutter != null) {
            lineNumberGutter.repaint();
        }
        if (commandScrollPane != null) {
            commandScrollPane.repaint();
        }
        repaint();
    }

    /**
     * 弹窗内嵌轻量级行号边栏（透明底色完美融入圆角输入框，自动同步自动换行与光标高亮）。
     */
    private static final class CommandLineNumberGutter extends JComponent implements DocumentListener, CaretListener {
        private static final int LEFT_PADDING = 10;
        private static final int RIGHT_PADDING = 10;

        private final JTextArea textArea;
        private int lastDigits = 0;
        private int lastHeight = 0;

        CommandLineNumberGutter(JTextArea textArea) {
            this.textArea = textArea;
            setFont(FontUtils.getTerminalFont(Font.PLAIN, 11.5f));
            setOpaque(false);
            textArea.getDocument().addDocumentListener(this);
            textArea.addCaretListener(this);
            textArea.addComponentListener(new ComponentAdapter() {
                @Override
                public void componentResized(ComponentEvent e) {
                    syncSize();
                }
            });
            syncSize();
        }

        private int computeGutterWidth() {
            Element root = textArea.getDocument().getDefaultRootElement();
            int lines = Math.max(1, root.getElementCount());
            int digits = Math.max(2, String.valueOf(lines).length());
            FontMetrics fm = getFontMetrics(getFont());
            return fm.charWidth('0') * digits + LEFT_PADDING + RIGHT_PADDING + 1;
        }

        private int computeGutterHeight() {
            return Math.max(Math.max(textArea.getHeight(), textArea.getPreferredSize().height), 120);
        }

        @Override
        public Dimension getPreferredSize() {
            return new Dimension(computeGutterWidth(), computeGutterHeight());
        }

        void syncSize() {
            Element root = textArea.getDocument().getDefaultRootElement();
            int lines = Math.max(1, root.getElementCount());
            int digits = Math.max(2, String.valueOf(lines).length());
            int areaHeight = computeGutterHeight();
            if (digits != lastDigits || areaHeight != lastHeight || getHeight() != areaHeight) {
                lastDigits = digits;
                lastHeight = areaHeight;
                Dimension d = new Dimension(computeGutterWidth(), areaHeight);
                setPreferredSize(d);
                setSize(d);
                revalidate();
            }
            repaint();
        }

        @Override
        protected void paintComponent(Graphics g) {
            super.paintComponent(g);
            Graphics2D g2 = (Graphics2D) g.create();
            try {
                g2.setRenderingHint(RenderingHints.KEY_TEXT_ANTIALIASING, RenderingHints.VALUE_TEXT_ANTIALIAS_ON);
                g2.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);

                // 轻柔区分行号槽底色
                Color gutterTint = ThemeUtils.isDark() ? new Color(255, 255, 255, 8) : new Color(0, 0, 0, 6);
                g2.setColor(gutterTint);
                g2.fillRect(0, 0, getWidth() - 1, getHeight());

                g2.setFont(getFont());
                FontMetrics fm = g2.getFontMetrics();
                FontMetrics areaFm = textArea.getFontMetrics(textArea.getFont());
                int baselineOffset = (areaFm.getHeight() - fm.getHeight()) / 2 + fm.getAscent();

                Rectangle clip = g2.getClipBounds();
                if (clip == null) {
                    clip = new Rectangle(0, 0, getWidth(), getHeight());
                }

                Element root = textArea.getDocument().getDefaultRootElement();
                int totalLines = root.getElementCount();
                int caretLine = 0;
                try {
                    caretLine = root.getElementIndex(textArea.getCaretPosition());
                } catch (Exception ex) {
                    log.trace("计算编辑区光标所在行号失败: {}", ex.getMessage());
                }

                Color normalColor = ThemeUtils.isDark() ? new Color(0x6E, 0x73, 0x82) : new Color(0x96, 0x9B, 0xA6);
                Color activeColor = ThemeUtils.isDark() ? new Color(0xDF, 0xE2, 0xE8) : new Color(0x2D, 0x31, 0x3A);

                int startOffset = textArea.viewToModel2D(new Point(0, clip.y));
                int endOffset = textArea.viewToModel2D(new Point(0, clip.y + clip.height));
                int startLine = Math.max(0, root.getElementIndex(startOffset));
                int endLine = Math.min(totalLines - 1, root.getElementIndex(endOffset));

                for (int line = startLine; line <= endLine; line++) {
                    Element lineElem = root.getElement(line);
                    try {
                        Rectangle2D rect = textArea.modelToView2D(lineElem.getStartOffset());
                        if (rect == null) {
                            continue;
                        }
                        int y = (int) Math.round(rect.getY()) + baselineOffset;
                        String lineStr = String.valueOf(line + 1);
                        int x = getWidth() - RIGHT_PADDING - fm.stringWidth(lineStr) - 1;
                        g2.setColor(line == caretLine ? activeColor : normalColor);
                        g2.drawString(lineStr, x, y);
                    } catch (BadLocationException ex) {
                        log.trace("计算行号视图位置失败 [line={}]: {}", line, ex.getMessage());
                    }
                }

                // 右侧微细竖向分割线
                g2.setColor(ThemeUtils.getHeaderSeparatorColor());
                g2.drawLine(getWidth() - 1, 0, getWidth() - 1, getHeight());
            } finally {
                g2.dispose();
            }
        }

        @Override
        public void insertUpdate(DocumentEvent e) {
            SwingUtilities.invokeLater(this::syncSize);
        }

        @Override
        public void removeUpdate(DocumentEvent e) {
            SwingUtilities.invokeLater(this::syncSize);
        }

        @Override
        public void changedUpdate(DocumentEvent e) {
            SwingUtilities.invokeLater(this::syncSize);
        }

        @Override
        public void caretUpdate(CaretEvent e) {
            repaint();
        }
    }
}
