package com.jgl.bovinishell.ui.dialog;

import com.formdev.flatlaf.FlatClientProperties;
import com.jgl.bovinishell.config.AppIcons;
import com.jgl.bovinishell.config.I18nKeys;
import com.jgl.bovinishell.model.AreaType;
import com.jgl.bovinishell.playbook.PlaybookStep;
import com.jgl.bovinishell.ui.AreaWallpaperRenderer;
import com.jgl.bovinishell.utils.FontUtils;
import com.jgl.bovinishell.utils.I18nUtils;
import com.jgl.bovinishell.utils.MacWindowUtils;
import com.jgl.bovinishell.utils.ScrollBarUtils;
import com.jgl.bovinishell.utils.ThemeUtils;
import com.jgl.bovinishell.utils.ToastUtils;
import com.jgl.bovinishell.utils.WindowUtils;

import javax.swing.*;
import javax.swing.border.EmptyBorder;
import java.awt.*;
import java.awt.event.ActionEvent;
import java.awt.event.KeyEvent;

/**
 * 运维剧本编排步骤编辑弹窗 (PlaybookStepEditDialog)。
 * <p>
 * 提供双击表格步骤名称或命令时弹出的大屏多行可视化编辑对话框：
 * <ul>
 *   <li>解决表格单元格行内编辑时命令过长被严重遮挡、截断的问题；</li>
 *   <li>支持多行 Shell 命令与复杂管道代码块的高亮舒适编辑；</li>
 *   <li>支持步骤名称、执行命令、超时限制、错误忽略及前后置断言完整参数配置；</li>
 *   <li>支持根据双击的具体列（名称 vs 命令）自动智能聚焦到对应输入控件；</li>
 *   <li>遵循 Apple HIG 规范，支持 Esc 取消、⌘+Enter / Ctrl+Enter 快捷保存与弹窗壁纸融合。</li>
 * </ul>
 */
public class PlaybookStepEditDialog extends JDialog {

    private static final int DEFAULT_WIDTH = 560;
    private static final int DEFAULT_HEIGHT = 480;
    private static final int MIN_WIDTH = 480;
    private static final int MIN_HEIGHT = 400;

    private final PlaybookStep step;
    private final int stepIndex;
    private final int totalSteps;
    private final int focusColumn;
    private boolean confirmed = false;

    private JTextField nameField;
    private JTextArea commandArea;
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
        DialogTitleBarPanel titleBarPanel = new DialogTitleBarPanel(
                this,
                "编辑编排步骤",
                AppIcons.PLAYBOOK.get(AppIcons.SIZE_TAB, ThemeUtils.getInfoColor())
        );
        if (stepIndex > 0) {
            titleBarPanel.setBadgeText("#" + stepIndex + (totalSteps > 0 ? (" / " + totalSteps) : ""));
        }
        getContentPane().add(titleBarPanel, BorderLayout.NORTH);

        // 2. 主体表单卡片
        JPanel contentPanel = new JPanel();
        contentPanel.setLayout(new BoxLayout(contentPanel, BoxLayout.Y_AXIS));
        contentPanel.setOpaque(false);
        contentPanel.setBorder(new EmptyBorder(12, 18, 12, 18));

        // 2.1 步骤名称
        contentPanel.add(createNameRow());
        contentPanel.add(Box.createVerticalStrut(12));

        // 2.2 执行命令
        contentPanel.add(createCommandRow());
        contentPanel.add(Box.createVerticalStrut(12));

        // 2.3 执行控制与高级策略卡片
        contentPanel.add(createAdvancedOptionsCard());

        getContentPane().add(contentPanel, BorderLayout.CENTER);

        // 3. 底部操作动作栏
        getContentPane().add(createBottomActionBar(), BorderLayout.SOUTH);

        // 4. 挂载弹框壁纸与毛玻璃效果
        DialogWallpaperSupport.install(this);

        // 5. 依据触发来源智能激活聚焦
        SwingUtilities.invokeLater(() -> {
            if (focusColumn == 2) {
                commandArea.requestFocusInWindow();
                commandArea.selectAll();
            } else {
                nameField.requestFocusInWindow();
                nameField.selectAll();
            }
        });
    }

    private static final int STANDARD_FIELD_HEIGHT = 30;

    private JPanel createNameRow() {
        JPanel panel = new JPanel(new BorderLayout(0, 5)) {
            @Override
            public Dimension getMaximumSize() {
                Dimension pref = getPreferredSize();
                return new Dimension(Integer.MAX_VALUE, pref != null ? pref.height : STANDARD_FIELD_HEIGHT + 24);
            }
        };
        panel.setOpaque(false);
        panel.setAlignmentX(Component.LEFT_ALIGNMENT);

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
        nameField.setMaximumSize(new Dimension(Integer.MAX_VALUE, STANDARD_FIELD_HEIGHT));
        nameField.addActionListener(e -> {
            commandArea.requestFocusInWindow();
            commandArea.selectAll();
        });
        panel.add(nameField, BorderLayout.CENTER);

        return panel;
    }

    private JPanel createCommandRow() {
        JPanel panel = new JPanel(new BorderLayout(0, 5));
        panel.setOpaque(false);
        panel.setAlignmentX(Component.LEFT_ALIGNMENT);

        JPanel headerRow = new JPanel(new BorderLayout());
        headerRow.setOpaque(false);

        JLabel label = new JLabel(I18nUtils.getString(I18nKeys.PLAYBOOK_UI_STEP_COMMAND));
        label.setFont(FontUtils.getUIFont(Font.BOLD, 12f));
        label.setForeground(UIManager.getColor("Label.foreground"));
        headerRow.add(label, BorderLayout.WEST);

        JLabel hint = new JLabel(I18nUtils.getString(I18nKeys.PLAYBOOK_UI_STEP_VAR_HINT));
        hint.setFont(FontUtils.getUIFont(Font.PLAIN, 11f));
        hint.setForeground(UIManager.getColor("Label.disabledForeground"));
        headerRow.add(hint, BorderLayout.EAST);
        panel.add(headerRow, BorderLayout.NORTH);

        commandArea = new JTextArea();
        commandArea.setFont(FontUtils.getTerminalFont(Font.PLAIN, 12f));
        commandArea.setLineWrap(true);
        commandArea.setWrapStyleWord(true);
        commandArea.setTabSize(4);
        commandArea.setText(step.getCommand());
        commandArea.setOpaque(false);
        commandArea.setForeground(ThemeUtils.isDark() ? new Color(223, 225, 229) : new Color(30, 30, 30));
        commandArea.setCaretColor(commandArea.getForeground());
        commandArea.setBorder(new EmptyBorder(6, 8, 6, 8));

        JScrollPane cmdScroll = new JScrollPane(commandArea) {
            @Override
            protected void paintComponent(Graphics g) {
                Graphics2D g2 = (Graphics2D) g.create();
                try {
                    g2.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
                    boolean hasWp = AreaWallpaperRenderer.forArea(AreaType.DIALOG).hasWallpaper();
                    if (hasWp) {
                        g2.setColor(ThemeUtils.getGlassCardBackground());
                    } else {
                        g2.setColor(ThemeUtils.getInputFieldBackground());
                    }
                    g2.fillRoundRect(0, 0, getWidth(), getHeight(), 8, 8);
                } finally {
                    g2.dispose();
                }
                super.paintComponent(g);
            }
        };
        cmdScroll.setOpaque(false);
        cmdScroll.getViewport().setOpaque(false);
        cmdScroll.setPreferredSize(new Dimension(-1, 130));
        cmdScroll.setMinimumSize(new Dimension(-1, 90));
        cmdScroll.setBorder(BorderFactory.createCompoundBorder(
                BorderFactory.createLineBorder(ThemeUtils.getGlassBorderColor(), 1, true),
                new EmptyBorder(2, 2, 2, 2)
        ));
        ScrollBarUtils.applyIdeaScrollBar(cmdScroll);
        panel.add(cmdScroll, BorderLayout.CENTER);

        return panel;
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
        card.setAlignmentX(Component.LEFT_ALIGNMENT);
        card.setBorder(BorderFactory.createCompoundBorder(
                BorderFactory.createLineBorder(ThemeUtils.getGlassBorderColor(), 1, true),
                new EmptyBorder(8, 12, 8, 12)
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
                BorderFactory.createMatteBorder(1, 0, 0, 0, ThemeUtils.getHeaderSeparatorColor()),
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
}
