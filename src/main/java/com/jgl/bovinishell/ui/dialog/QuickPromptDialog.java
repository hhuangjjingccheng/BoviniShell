package com.jgl.bovinishell.ui.dialog;

import com.formdev.flatlaf.FlatClientProperties;
import com.jgl.bovinishell.config.I18nKeys;
import com.jgl.bovinishell.utils.FontUtils;
import com.jgl.bovinishell.utils.I18nUtils;
import com.jgl.bovinishell.utils.MacWindowUtils;
import com.jgl.bovinishell.utils.ThemeUtils;
import com.jgl.bovinishell.utils.WindowUtils;

import javax.swing.*;
import javax.swing.border.EmptyBorder;
import java.awt.*;
import java.util.List;
import java.util.function.Supplier;

/**
 * 轻量居中提示/选择弹窗 ({@link QuickPromptDialog})。
 * <p>
 * 替代原生带左侧问号图标与右偏布局的 {@link JOptionPane#showInputDialog}，
 * 去除问号图标并将提示文案、输入框/下拉选择框及底部操作按钮严格居中对齐，
 * 同时无缝融合 {@link DialogTitleBarPanel} 与 {@link DialogWallpaperSupport}。
 */
public final class QuickPromptDialog extends JDialog {

    private static final int INPUT_WIDTH = 256;
    private static final int INPUT_HEIGHT = 32;
    private static final int BUTTON_HEIGHT = 30;
    private static final int BUTTON_GAP = 12;

    private final Supplier<String> valueExtractor;
    private boolean confirmed;

    private QuickPromptDialog(Window owner, String title, String promptText, JComponent inputComponent, Supplier<String> valueExtractor) {
        super(owner, title, ModalityType.APPLICATION_MODAL);
        this.valueExtractor = valueExtractor;
        initUI(title, promptText, inputComponent);
    }

    /**
     * 弹出无图标、全元素居中对齐的下拉选择弹窗。
     *
     * @param owner        父窗口
     * @param title        标题栏标题
     * @param promptText   居中提示文案
     * @param options      下拉候选项列表
     * @param initialValue 默认选中项
     * @return 用户确认后的选中项；若取消或无候选项返回 {@code null}
     */
    public static String showSelection(Window owner, String title, String promptText, List<String> options, String initialValue) {
        if (options == null || options.isEmpty()) {
            return null;
        }
        JComboBox<String> comboBox = new JComboBox<>(options.toArray(new String[0]));
        comboBox.setFont(FontUtils.getUIFont(Font.PLAIN, 13f));
        if (initialValue != null && options.contains(initialValue)) {
            comboBox.setSelectedItem(initialValue);
        }
        applyCenteredInputSizing(comboBox);

        Window resolvedOwner = WindowUtils.resolveDialogOwner(owner);
        QuickPromptDialog dialog = new QuickPromptDialog(
                resolvedOwner,
                title,
                promptText,
                comboBox,
                () -> {
                    Object selected = comboBox.getSelectedItem();
                    return selected != null ? selected.toString() : null;
                }
        );
        dialog.setVisible(true);
        return dialog.confirmed ? dialog.valueExtractor.get() : null;
    }

    /**
     * 弹出无图标、全元素居中对齐的文本输入弹窗。
     *
     * @param owner        父窗口
     * @param title        标题栏标题
     * @param promptText   居中提示文案
     * @param initialValue 初始输入内容（可为 {@code null}）
     * @return 用户确认后的输入文本；若取消返回 {@code null}
     */
    public static String showTextInput(Window owner, String title, String promptText, String initialValue) {
        JTextField textField = new JTextField(initialValue != null ? initialValue : "");
        textField.setFont(FontUtils.getUIFont(Font.PLAIN, 13f));
        applyCenteredInputSizing(textField);

        Window resolvedOwner = WindowUtils.resolveDialogOwner(owner);
        QuickPromptDialog dialog = new QuickPromptDialog(
                resolvedOwner,
                title,
                promptText,
                textField,
                textField::getText
        );
        textField.addActionListener(e -> dialog.onConfirm());
        dialog.setVisible(true);
        return dialog.confirmed ? dialog.valueExtractor.get() : null;
    }

    private static void applyCenteredInputSizing(JComponent inputComponent) {
        Dimension size = new Dimension(INPUT_WIDTH, INPUT_HEIGHT);
        inputComponent.setPreferredSize(size);
        inputComponent.setMinimumSize(size);
        inputComponent.setMaximumSize(size);
        inputComponent.setAlignmentX(Component.CENTER_ALIGNMENT);
    }

    /**
     * 构建无问号图标、全元素水平居中且底部按钮组与输入控件左右边界对齐的弹窗主体容器
     * （同时供无头布局回归测试直接验证）。
     */
    static JPanel buildCenteredBodyPanel(String promptText, JComponent inputComponent, JButton cancelBtn, JButton okBtn) {
        boolean hasPrompt = promptText != null && !promptText.isBlank();
        JPanel body = new JPanel();
        body.setLayout(new BoxLayout(body, BoxLayout.Y_AXIS));
        body.setOpaque(false);
        body.setBorder(new EmptyBorder(hasPrompt ? 18 : 20, 28, hasPrompt ? 18 : 20, 28));

        if (hasPrompt) {
            JLabel promptLabel = new JLabel(promptText, SwingConstants.CENTER);
            promptLabel.setFont(FontUtils.getUIFont(Font.PLAIN, 13f));
            promptLabel.setForeground(UIManager.getColor("Label.foreground"));
            promptLabel.setAlignmentX(Component.CENTER_ALIGNMENT);
            body.add(promptLabel);
            body.add(Box.createVerticalStrut(10));
        }

        applyCenteredInputSizing(inputComponent);
        body.add(inputComponent);
        body.add(Box.createVerticalStrut(16));

        // 两个操作按钮与上方输入框/下拉框共享完全一致的总宽度，保证左右边缘严格落在同一竖线上
        JPanel buttonRow = new JPanel(new GridLayout(1, 2, BUTTON_GAP, 0));
        buttonRow.setOpaque(false);
        buttonRow.setAlignmentX(Component.CENTER_ALIGNMENT);
        Dimension rowSize = new Dimension(INPUT_WIDTH, BUTTON_HEIGHT);
        buttonRow.setPreferredSize(rowSize);
        buttonRow.setMinimumSize(rowSize);
        buttonRow.setMaximumSize(rowSize);
        buttonRow.add(cancelBtn);
        buttonRow.add(okBtn);
        body.add(buttonRow);

        return body;
    }

    private void initUI(String title, String promptText, JComponent inputComponent) {
        setResizable(false);
        setDefaultCloseOperation(WindowConstants.DISPOSE_ON_CLOSE);
        WindowUtils.installEscapeCloseOperation(this, this::onCancel);

        Color cardBg = ThemeUtils.getCardBackgroundColor();
        getContentPane().setBackground(cardBg);
        getRootPane().putClientProperty(FlatClientProperties.TITLE_BAR_BACKGROUND, cardBg);

        MacWindowUtils.applyDialogTrafficLights(this, DialogTitleBarPanel.DEFAULT_HEIGHT);
        getContentPane().setLayout(new BorderLayout(0, 0));

        DialogTitleBarPanel titleBar = new DialogTitleBarPanel(this, title);
        getContentPane().add(titleBar, BorderLayout.NORTH);

        JButton cancelBtn = new JButton(I18nUtils.getString(I18nKeys.COMMON_CANCEL));
        cancelBtn.setFont(FontUtils.getUIFont(Font.PLAIN, 12.5f));
        cancelBtn.setFocusable(false);
        cancelBtn.addActionListener(e -> onCancel());

        JButton okBtn = new JButton(I18nUtils.getString(I18nKeys.COMMON_OK));
        okBtn.putClientProperty("JButton.buttonType", "default");
        okBtn.setFont(FontUtils.getUIFont(Font.BOLD, 12.5f));
        okBtn.setFocusable(false);
        okBtn.addActionListener(e -> onConfirm());

        JPanel body = buildCenteredBodyPanel(promptText, inputComponent, cancelBtn, okBtn);
        getContentPane().add(body, BorderLayout.CENTER);
        getRootPane().setDefaultButton(okBtn);

        DialogWallpaperSupport.install(this);
        pack();
        setLocationRelativeTo(getOwner());

        SwingUtilities.invokeLater(() -> {
            inputComponent.requestFocusInWindow();
            if (inputComponent instanceof JTextField tf) {
                tf.selectAll();
            }
        });
    }

    private void onConfirm() {
        this.confirmed = true;
        dispose();
    }

    private void onCancel() {
        this.confirmed = false;
        dispose();
    }
}
