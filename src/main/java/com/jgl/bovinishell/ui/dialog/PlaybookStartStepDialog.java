package com.jgl.bovinishell.ui.dialog;

import com.formdev.flatlaf.FlatClientProperties;
import com.jgl.bovinishell.config.AppIcons;
import com.jgl.bovinishell.config.I18nKeys;
import com.jgl.bovinishell.model.AreaType;
import com.jgl.bovinishell.playbook.Playbook;
import com.jgl.bovinishell.playbook.PlaybookStep;
import com.jgl.bovinishell.ui.AreaWallpaperRenderer;
import com.jgl.bovinishell.ui.ThemeRefreshable;
import com.jgl.bovinishell.ui.components.FallbackTextAreaUI;
import com.jgl.bovinishell.utils.ComboBoxUtils;
import com.jgl.bovinishell.utils.FontUtils;
import com.jgl.bovinishell.utils.I18nUtils;
import com.jgl.bovinishell.utils.MacWindowUtils;
import com.jgl.bovinishell.utils.ScrollBarUtils;
import com.jgl.bovinishell.utils.ThemeUtils;
import com.jgl.bovinishell.utils.WindowUtils;

import javax.swing.*;
import javax.swing.border.EmptyBorder;
import java.awt.*;
import java.awt.event.ActionEvent;
import java.awt.event.KeyEvent;
import java.awt.geom.RoundRectangle2D;
import java.util.List;

/**
 * 运维剧本起始步骤选择弹窗 (PlaybookStartStepDialog)。
 * <p>
 * 点击「并发执行剧本」时弹出，允许用户选择从第几步开始执行（默认第 1 步），
 * 实时展示跳过/剩余步骤数摘要及当前选中起始步骤的命令预览。
 */
public class PlaybookStartStepDialog extends JDialog implements ThemeRefreshable {

    private static final int DEFAULT_WIDTH = 480;
    private static final int DEFAULT_HEIGHT = 310;
    private static final int MIN_WIDTH = 420;
    private static final int MIN_HEIGHT = 260;

    private final Playbook playbook;
    private final int initialStepIndex;
    private int selectedStepIndex = -1;

    private DialogTitleBarPanel titleBarPanel;
    private JComboBox<StepOption> stepComboBox;
    private JLabel summaryLabel;
    private JTextArea commandPreviewArea;
    private JScrollPane previewScrollPane;
    private JButton cancelBtn;
    private JButton runBtn;

    /**
     * 起始步骤下拉条目不可变载体。
     */
    record StepOption(int index, String name, String command) {
        @Override
        public String toString() {
            return "#" + (index + 1) + "  " + (name != null ? name : "");
        }
    }

    /**
     * 弹出起始步骤选择弹窗。
     *
     * @param owner             父级窗口
     * @param playbook          待执行剧本
     * @param defaultStartIndex 默认选中的 0-based 起始步骤索引（常规入口传 0 即第 1 步）
     * @return 用户确认后的 0-based 起始步骤索引；若取消或无有效步骤返回 -1
     */
    public static int showDialog(Window owner, Playbook playbook, int defaultStartIndex) {
        if (playbook == null || playbook.getSteps().isEmpty()) {
            return -1;
        }
        Window resolvedOwner = WindowUtils.resolveDialogOwner(owner);
        PlaybookStartStepDialog dialog = new PlaybookStartStepDialog(resolvedOwner, playbook, defaultStartIndex);
        dialog.setVisible(true);
        return dialog.selectedStepIndex;
    }

    public PlaybookStartStepDialog(Window owner, Playbook playbook, int defaultStartIndex) {
        super(owner, I18nUtils.getString(I18nKeys.PLAYBOOK_UI_START_DIALOG_TITLE), ModalityType.APPLICATION_MODAL);
        this.playbook = playbook;
        int totalSteps = playbook != null ? playbook.getSteps().size() : 0;
        this.initialStepIndex = totalSteps > 0 ? Math.clamp(defaultStartIndex, 0, totalSteps - 1) : 0;

        initUI();
        initShortcuts();
        updateSelectionPreview();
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

        MacWindowUtils.applyDialogTrafficLights(this, DialogTitleBarPanel.DEFAULT_HEIGHT);
        getContentPane().setLayout(new BorderLayout(0, 0));

        // 1. 顶部统一 34px 标题栏
        titleBarPanel = new DialogTitleBarPanel(
                this,
                I18nUtils.getString(I18nKeys.PLAYBOOK_UI_START_DIALOG_TITLE),
                AppIcons.PLAY.get(AppIcons.SIZE_TAB, ThemeUtils.getInfoColor())
        );
        if (playbook != null && !playbook.getName().isBlank()) {
            titleBarPanel.setBadgeText(playbook.getName());
        }
        getContentPane().add(titleBarPanel, BorderLayout.NORTH);

        // 2. 主体内容区
        JPanel contentPanel = new JPanel();
        contentPanel.setLayout(new BoxLayout(contentPanel, BoxLayout.Y_AXIS));
        contentPanel.setOpaque(false);
        contentPanel.setBorder(new EmptyBorder(14, 18, 12, 18));

        // 2.1 起始步骤选择器
        contentPanel.add(createStepSelectorRow());
        contentPanel.add(Box.createVerticalStrut(8));

        // 2.2 动态执行摘要提示
        summaryLabel = new JLabel();
        summaryLabel.setFont(FontUtils.getUIFont(Font.PLAIN, 11.5f));
        summaryLabel.setForeground(UIManager.getColor("Label.disabledForeground"));
        summaryLabel.setAlignmentX(Component.LEFT_ALIGNMENT);
        contentPanel.add(summaryLabel);
        contentPanel.add(Box.createVerticalStrut(12));

        // 2.3 当前起始步骤命令只读预览
        contentPanel.add(createCommandPreviewSection());

        getContentPane().add(contentPanel, BorderLayout.CENTER);

        // 3. 底部动作栏
        getContentPane().add(createBottomActionBar(), BorderLayout.SOUTH);

        // 4. 弹窗壁纸融合支持
        DialogWallpaperSupport.install(this);

        SwingUtilities.invokeLater(() -> {
            if (stepComboBox != null) {
                stepComboBox.requestFocusInWindow();
            }
        });
    }

    private JPanel createStepSelectorRow() {
        JPanel panel = new JPanel(new BorderLayout(0, 6)) {
            @Override
            public Dimension getMaximumSize() {
                Dimension pref = getPreferredSize();
                return new Dimension(Integer.MAX_VALUE, pref != null ? pref.height : 56);
            }
        };
        panel.setOpaque(false);
        panel.setAlignmentX(Component.LEFT_ALIGNMENT);

        JLabel label = new JLabel(I18nUtils.getString(I18nKeys.PLAYBOOK_UI_START_DIALOG_LABEL));
        label.setFont(FontUtils.getUIFont(Font.BOLD, 12f));
        label.setForeground(UIManager.getColor("Label.foreground"));
        panel.add(label, BorderLayout.NORTH);

        stepComboBox = new JComboBox<>();
        stepComboBox.setFont(FontUtils.getUIFont(Font.PLAIN, 12.5f));
        if (playbook != null) {
            List<PlaybookStep> steps = playbook.getSteps();
            for (int i = 0; i < steps.size(); i++) {
                PlaybookStep step = steps.get(i);
                stepComboBox.addItem(new StepOption(i, step.getName(), step.getCommand()));
            }
        }
        ComboBoxUtils.styleComboBox(stepComboBox, item -> item != null ? item.toString() : "");
        stepComboBox.setPreferredSize(new Dimension(0, 32));
        stepComboBox.setMinimumSize(new Dimension(0, 32));
        stepComboBox.setMaximumSize(new Dimension(Integer.MAX_VALUE, 32));
        if (stepComboBox.getItemCount() > initialStepIndex) {
            stepComboBox.setSelectedIndex(initialStepIndex);
        }
        stepComboBox.addActionListener(e -> updateSelectionPreview());
        panel.add(stepComboBox, BorderLayout.CENTER);

        return panel;
    }

    private JPanel createCommandPreviewSection() {
        JPanel panel = new JPanel(new BorderLayout(0, 6));
        panel.setOpaque(false);
        panel.setAlignmentX(Component.LEFT_ALIGNMENT);

        JLabel previewLabel = new JLabel(I18nUtils.getString(I18nKeys.PLAYBOOK_UI_START_DIALOG_PREVIEW));
        previewLabel.setFont(FontUtils.getUIFont(Font.BOLD, 11.5f));
        previewLabel.setForeground(UIManager.getColor("Label.disabledForeground"));
        panel.add(previewLabel, BorderLayout.NORTH);

        commandPreviewArea = new JTextArea();
        FallbackTextAreaUI.applyShellSyntax(commandPreviewArea);
        commandPreviewArea.setFont(FontUtils.getTerminalFont(Font.PLAIN, 12f));
        commandPreviewArea.setEditable(false);
        commandPreviewArea.setFocusable(false);
        commandPreviewArea.getCaret().setVisible(false);
        commandPreviewArea.setLineWrap(true);
        commandPreviewArea.setWrapStyleWord(true);
        commandPreviewArea.setOpaque(false);
        commandPreviewArea.setForeground(ThemeUtils.isDark() ? new Color(210, 214, 222) : new Color(45, 50, 60));
        commandPreviewArea.setBorder(new EmptyBorder(8, 10, 8, 12));

        previewScrollPane = new JScrollPane(commandPreviewArea) {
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
        previewScrollPane.setOpaque(false);
        previewScrollPane.getViewport().setOpaque(false);
        previewScrollPane.setPreferredSize(new Dimension(-1, 84));
        previewScrollPane.setMinimumSize(new Dimension(-1, 64));
        previewScrollPane.setBorder(ThemeUtils.createDynamicRoundedBorder(1, 8, ThemeUtils::getGlassBorderColor));
        ScrollBarUtils.applyIdeaScrollBar(previewScrollPane);
        panel.add(previewScrollPane, BorderLayout.CENTER);

        return panel;
    }

    private JPanel createBottomActionBar() {
        JPanel bar = new JPanel(new BorderLayout());
        bar.setOpaque(false);
        bar.setBorder(BorderFactory.createCompoundBorder(
                ThemeUtils.createDynamicMatteBorder(1, 0, 0, 0, ThemeUtils::getHeaderSeparatorColor),
                new EmptyBorder(10, 18, 12, 18)
        ));

        JLabel shortcutHint = new JLabel(I18nUtils.getString(I18nKeys.PLAYBOOK_UI_START_DIALOG_SHORTCUT_HINT, "Enter"));
        shortcutHint.setFont(FontUtils.getUIFont(Font.PLAIN, 11f));
        shortcutHint.setForeground(UIManager.getColor("Label.disabledForeground"));
        bar.add(shortcutHint, BorderLayout.WEST);

        JPanel rightBtns = new JPanel(new FlowLayout(FlowLayout.RIGHT, 8, 0));
        rightBtns.setOpaque(false);

        cancelBtn = new JButton(I18nUtils.getString(I18nKeys.COMMON_CANCEL));
        cancelBtn.setFont(FontUtils.getUIFont(Font.PLAIN, 12f));
        cancelBtn.setFocusable(false);
        cancelBtn.addActionListener(e -> onCancel());

        runBtn = new JButton(I18nUtils.getString(I18nKeys.PLAYBOOK_UI_START_DIALOG_BTN_RUN), AppIcons.PLAY.get(AppIcons.SIZE_SMALL));
        runBtn.putClientProperty("JButton.buttonType", "default");
        runBtn.setFont(FontUtils.getUIFont(Font.BOLD, 12f));
        runBtn.setFocusable(false);
        runBtn.addActionListener(e -> onConfirm());

        rightBtns.add(cancelBtn);
        rightBtns.add(runBtn);
        bar.add(rightBtns, BorderLayout.EAST);

        getRootPane().setDefaultButton(runBtn);
        return bar;
    }

    private void initShortcuts() {
        int mask = Toolkit.getDefaultToolkit().getMenuShortcutKeyMaskEx();
        KeyStroke quickRunKey = KeyStroke.getKeyStroke(KeyEvent.VK_ENTER, mask);
        getRootPane().getInputMap(JComponent.WHEN_IN_FOCUSED_WINDOW).put(quickRunKey, "confirmStartStep");
        getRootPane().getActionMap().put("confirmStartStep", new AbstractAction() {
            @Override
            public void actionPerformed(ActionEvent e) {
                onConfirm();
            }
        });
    }

    private void updateSelectionPreview() {
        if (stepComboBox == null || playbook == null) {
            return;
        }
        int totalSteps = playbook.getSteps().size();
        StepOption opt = (StepOption) stepComboBox.getSelectedItem();
        if (opt == null || totalSteps == 0) {
            summaryLabel.setText("");
            commandPreviewArea.setText("");
            return;
        }
        int idx = opt.index();
        if (idx == 0) {
            summaryLabel.setText(I18nUtils.getString(I18nKeys.PLAYBOOK_UI_START_DIALOG_SUMMARY_ALL, totalSteps));
        } else {
            int remaining = totalSteps - idx;
            summaryLabel.setText(I18nUtils.getString(
                    I18nKeys.PLAYBOOK_UI_START_DIALOG_SUMMARY_PARTIAL,
                    idx,
                    remaining,
                    idx + 1,
                    totalSteps
            ));
        }
        commandPreviewArea.setText(opt.command() != null ? opt.command() : "");
        commandPreviewArea.setCaretPosition(0);
    }

    private void onConfirm() {
        if (stepComboBox != null && stepComboBox.getSelectedIndex() >= 0) {
            this.selectedStepIndex = stepComboBox.getSelectedIndex();
        } else {
            this.selectedStepIndex = 0;
        }
        dispose();
    }

    private void onCancel() {
        this.selectedStepIndex = -1;
        dispose();
    }

    public int getSelectedStepIndex() {
        return selectedStepIndex;
    }

    public JComboBox<StepOption> getStepComboBox() {
        return stepComboBox;
    }

    public JLabel getSummaryLabel() {
        return summaryLabel;
    }

    public JTextArea getCommandPreviewArea() {
        return commandPreviewArea;
    }

    @Override
    public void refreshTheme() {
        Color cardBg = ThemeUtils.getCardBackgroundColor();
        getContentPane().setBackground(cardBg);
        getRootPane().putClientProperty(FlatClientProperties.TITLE_BAR_BACKGROUND, cardBg);
        if (titleBarPanel != null) {
            titleBarPanel.refreshTheme();
        }
        if (summaryLabel != null) {
            summaryLabel.setForeground(UIManager.getColor("Label.disabledForeground"));
        }
        if (commandPreviewArea != null) {
            commandPreviewArea.setForeground(ThemeUtils.isDark() ? new Color(210, 214, 222) : new Color(45, 50, 60));
        }
        if (previewScrollPane != null) {
            previewScrollPane.repaint();
        }
        repaint();
    }
}
