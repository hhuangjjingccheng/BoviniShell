package com.jgl.bovinishell.ui.dialog.settings;

import com.formdev.flatlaf.FlatClientProperties;
import com.jgl.bovinishell.config.AppConfig;
import com.jgl.bovinishell.config.AppIcons;
import com.jgl.bovinishell.config.I18nKeys;
import com.jgl.bovinishell.core.AppExecutors;
import com.jgl.bovinishell.ui.components.DropdownSelectButton;
import com.jgl.bovinishell.ui.components.TitledSeparator;
import com.jgl.bovinishell.utils.FontUtils;
import com.jgl.bovinishell.utils.I18nUtils;
import com.jgl.bovinishell.utils.ShellCodeFormatter;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import javax.swing.Box;
import javax.swing.JButton;
import javax.swing.JCheckBox;
import javax.swing.JComponent;
import javax.swing.JFileChooser;
import javax.swing.JLabel;
import javax.swing.JPanel;
import javax.swing.JTextField;
import javax.swing.SwingUtilities;
import javax.swing.UIManager;
import javax.swing.border.EmptyBorder;
import javax.swing.event.DocumentEvent;
import javax.swing.event.DocumentListener;
import java.awt.BorderLayout;
import java.awt.Dimension;
import java.awt.FlowLayout;
import java.awt.Font;
import java.awt.GridBagConstraints;
import java.awt.GridBagLayout;
import java.awt.GridLayout;
import java.awt.Insets;
import java.awt.Window;
import java.io.File;
import java.util.concurrent.CompletableFuture;

/**
 * 脚本编辑器与自动化运维剧本策略配置面板 (ScriptEditorSettingsPanel)。
 * <p>
 * 管理发送自动清空、末尾换行符追加、shfmt 格式化引擎检测与剧本失败阻断策略。
 */
public class ScriptEditorSettingsPanel extends JPanel implements SettingsSection {

    private static final Logger log = LoggerFactory.getLogger(ScriptEditorSettingsPanel.class);
    public static final String CARD_KEY = "card_script_editor";

    private static final float LABEL_FONT_SIZE = 12.5f;
    private static final int STANDARD_FIELD_WIDTH = 320;

    private final Window parentWindow;

    private JCheckBox clearAfterSendCheckBox;
    private JCheckBox appendCRCheckBox;
    private JTextField shfmtPathField;
    private JButton shfmtBrowseBtn;
    private JButton shfmtDetectBtn;
    private JLabel shfmtStatusLabel;
    private DropdownSelectButton<String> playbookPolicySelectBtn;

    public ScriptEditorSettingsPanel(Window parentWindow) {
        this.parentWindow = parentWindow;
        setLayout(new BorderLayout());
        setOpaque(false);
        add(createComponent(), BorderLayout.CENTER);
    }

    @Override
    public String getCardKey() {
        return CARD_KEY;
    }

    @Override
    public JComponent createComponent() {
        JPanel form = new JPanel(new GridBagLayout());
        form.setOpaque(false);
        GridBagConstraints gbc = new GridBagConstraints();
        gbc.insets = new Insets(6, 0, 6, 12);
        gbc.anchor = GridBagConstraints.WEST;

        // 1. 发送与执行行为
        gbc.gridx = 0;
        gbc.gridy = 0;
        gbc.gridwidth = 1;
        gbc.fill = GridBagConstraints.HORIZONTAL;
        gbc.weightx = 1.0;
        gbc.insets = new Insets(4, 0, 8, 0);
        form.add(new TitledSeparator(I18nUtils.getString(I18nKeys.SETTINGS_SECTION_SCRIPT_EXEC)), gbc);

        gbc.gridy = 1;
        gbc.insets = new Insets(4, 0, 2, 12);
        clearAfterSendCheckBox = new JCheckBox(I18nUtils.getString(I18nKeys.CMDEDITOR_CLEAR_AFTER_SEND));
        clearAfterSendCheckBox.setFont(FontUtils.getUIFont(Font.PLAIN, LABEL_FONT_SIZE));
        clearAfterSendCheckBox.setOpaque(false);
        form.add(clearAfterSendCheckBox, gbc);

        gbc.gridy = 2;
        gbc.insets = new Insets(0, 22, 10, 12);
        form.add(createDescriptionLabel(I18nUtils.getString(I18nKeys.SETTINGS_DESC_CLEAR_AFTER_SEND)), gbc);

        gbc.gridy = 3;
        gbc.insets = new Insets(4, 0, 2, 12);
        appendCRCheckBox = new JCheckBox(I18nUtils.getString(I18nKeys.CMDEDITOR_ADD_CR));
        appendCRCheckBox.setFont(FontUtils.getUIFont(Font.PLAIN, LABEL_FONT_SIZE));
        appendCRCheckBox.setOpaque(false);
        form.add(appendCRCheckBox, gbc);

        gbc.gridy = 4;
        gbc.insets = new Insets(0, 22, 12, 12);
        form.add(createDescriptionLabel(I18nUtils.getString(I18nKeys.SETTINGS_DESC_ADD_CR)), gbc);

        // 2. Shell 格式化引擎配置 (shfmt)
        gbc.gridy = 5;
        gbc.insets = new Insets(14, 0, 8, 0);
        form.add(new TitledSeparator(I18nUtils.getString(I18nKeys.SETTINGS_SECTION_FORMATTING_ENGINE)), gbc);

        gbc.gridy = 6;
        gbc.insets = new Insets(4, 0, 4, 12);
        JPanel shfmtInputPanel = new JPanel(new BorderLayout(8, 0));
        shfmtInputPanel.setOpaque(false);

        shfmtPathField = new JTextField();
        shfmtPathField.putClientProperty(FlatClientProperties.PLACEHOLDER_TEXT, I18nUtils.getString(I18nKeys.SETTINGS_SHFMT_PATH_HINT));
        shfmtPathField.putClientProperty(FlatClientProperties.STYLE, "arc: 6; margin: 2,6,2,6;");
        shfmtPathField.setFont(FontUtils.getUIFont(Font.PLAIN, 12f));

        JPanel shfmtBtnBox = new JPanel(new FlowLayout(FlowLayout.RIGHT, 6, 0));
        shfmtBtnBox.setOpaque(false);

        shfmtBrowseBtn = new JButton(I18nUtils.getString(I18nKeys.SETTINGS_BTN_BROWSE));
        shfmtBrowseBtn.setFont(FontUtils.getUIFont(Font.PLAIN, 12f));
        shfmtBrowseBtn.setPreferredSize(new Dimension(76, 30));
        shfmtBrowseBtn.setFocusable(false);

        shfmtDetectBtn = new JButton(I18nUtils.getString(I18nKeys.SETTINGS_BTN_AUTO_DETECT));
        shfmtDetectBtn.setFont(FontUtils.getUIFont(Font.PLAIN, 12f));
        shfmtDetectBtn.setPreferredSize(new Dimension(84, 30));
        shfmtDetectBtn.setFocusable(false);

        shfmtBtnBox.add(shfmtBrowseBtn);
        shfmtBtnBox.add(shfmtDetectBtn);

        shfmtInputPanel.add(shfmtPathField, BorderLayout.CENTER);
        shfmtInputPanel.add(shfmtBtnBox, BorderLayout.EAST);
        form.add(shfmtInputPanel, gbc);

        gbc.gridy = 7;
        gbc.insets = new Insets(2, 0, 2, 12);
        shfmtStatusLabel = new JLabel();
        shfmtStatusLabel.setFont(FontUtils.getUIFont(Font.PLAIN, 12f));
        form.add(shfmtStatusLabel, gbc);

        gbc.gridy = 8;
        gbc.insets = new Insets(0, 0, 12, 12);
        form.add(createDescriptionLabel(I18nUtils.getString(I18nKeys.SETTINGS_DESC_SHFMT_ENGINE)), gbc);

        // 3. 默认快捷键
        gbc.gridy = 9;
        gbc.insets = new Insets(14, 0, 8, 0);
        form.add(new TitledSeparator(I18nUtils.getString(I18nKeys.SETTINGS_SECTION_SHORTCUTS)), gbc);

        gbc.gridy = 10;
        gbc.insets = new Insets(4, 4, 4, 12);
        JPanel shortcutBox = new JPanel(new GridLayout(3, 1, 4, 6));
        shortcutBox.setOpaque(false);

        JLabel sc1 = new JLabel("• " + I18nUtils.getString(I18nKeys.SETTINGS_SHORTCUT_SEND));
        sc1.setFont(FontUtils.getUIFont(Font.PLAIN, 12f));
        JLabel sc2 = new JLabel("• " + I18nUtils.getString(I18nKeys.COMMON_SAVE) + ": Command / Ctrl + S");
        sc2.setFont(FontUtils.getUIFont(Font.PLAIN, 12f));
        JLabel sc3 = new JLabel("• " + I18nUtils.getString(I18nKeys.SETTINGS_SHORTCUT_FORMAT));
        sc3.setFont(FontUtils.getUIFont(Font.PLAIN, 12f));

        shortcutBox.add(sc1);
        shortcutBox.add(sc2);
        shortcutBox.add(sc3);
        form.add(shortcutBox, gbc);

        // 4. 运维自动化剧本 (Playbook) 策略
        gbc.gridy = 11;
        gbc.insets = new Insets(14, 0, 8, 0);
        form.add(new TitledSeparator("运维剧本编排策略"), gbc);

        gbc.gridy = 12;
        gbc.insets = new Insets(4, 0, 4, 12);
        JPanel policyRow = new JPanel(new FlowLayout(FlowLayout.LEFT, 0, 0));
        policyRow.setOpaque(false);
        JLabel policyLabel = createFormLabel("失败阻断策略: ");
        policyLabel.setPreferredSize(new Dimension(100, 30));
        playbookPolicySelectBtn = new DropdownSelectButton<>(new String[]{
                I18nUtils.getString(I18nKeys.PLAYBOOK_FAIL_POLICY_ABORT),
                I18nUtils.getString(I18nKeys.PLAYBOOK_FAIL_POLICY_CONTINUE)
        });
        playbookPolicySelectBtn.setPreferredSize(new Dimension(STANDARD_FIELD_WIDTH, 30));
        playbookPolicySelectBtn.setMinimumSize(new Dimension(STANDARD_FIELD_WIDTH, 30));
        playbookPolicySelectBtn.setPopupDirection(DropdownSelectButton.PopupDirection.DOWN);
        policyRow.add(policyLabel);
        policyRow.add(playbookPolicySelectBtn);
        form.add(policyRow, gbc);

        gbc.gridy = 13;
        gbc.insets = new Insets(0, 0, 12, 12);
        form.add(createDescriptionLabel("💡 运维剧本任一步骤执行失败或退出码非 0 时的全局默认阻断调度行为。"), gbc);

        // 底部垂直弹性填充
        gbc.gridx = 0;
        gbc.gridy = 14;
        gbc.weightx = 1.0;
        gbc.weighty = 1.0;
        gbc.fill = GridBagConstraints.BOTH;
        form.add(Box.createGlue(), gbc);

        initListeners();
        return wrapForm(form);
    }

    private void initListeners() {
        shfmtPathField.getDocument().addDocumentListener(new DocumentListener() {
            @Override
            public void insertUpdate(DocumentEvent e) {
                updateShfmtValidationStatus(shfmtPathField.getText());
            }

            @Override
            public void removeUpdate(DocumentEvent e) {
                updateShfmtValidationStatus(shfmtPathField.getText());
            }

            @Override
            public void changedUpdate(DocumentEvent e) {
                updateShfmtValidationStatus(shfmtPathField.getText());
            }
        });

        shfmtBrowseBtn.addActionListener(e -> {
            JFileChooser chooser = new JFileChooser();
            chooser.setDialogTitle(I18nUtils.getString(I18nKeys.SETTINGS_SHFMT_CHOOSER_TITLE));
            chooser.setFileSelectionMode(JFileChooser.FILES_ONLY);
            String curr = shfmtPathField.getText().trim();
            if (!curr.isEmpty()) {
                File f = new File(curr);
                if (f.getParentFile() != null && f.getParentFile().exists()) {
                    chooser.setCurrentDirectory(f.getParentFile());
                }
            }
            int ret = chooser.showOpenDialog(parentWindow != null ? parentWindow : this);
            if (ret == JFileChooser.APPROVE_OPTION) {
                File selected = chooser.getSelectedFile();
                if (selected != null) {
                    shfmtPathField.setText(selected.getAbsolutePath());
                }
            }
        });

        shfmtDetectBtn.addActionListener(e -> {
            String sys = ShellCodeFormatter.detectSystemShfmt();
            if (sys != null) {
                shfmtPathField.setText(sys);
            }
            updateShfmtValidationStatus(shfmtPathField.getText());
        });
    }

    public void updateShfmtValidationStatus(String path) {
        if (path != null && !path.trim().isEmpty()) {
            File customFile = new File(path.trim());
            if (customFile.exists() && customFile.canExecute()) {
                shfmtStatusLabel.setIcon(AppIcons.APP.get(AppIcons.SIZE_SMALL));
                shfmtStatusLabel.setText("<html><font color='#28a745'>✓ " + I18nUtils.getString(I18nKeys.SETTINGS_SHFMT_CUSTOM_AVAILABLE) + " (" + customFile.getAbsolutePath() + ")</font></html>");
                return;
            } else {
                shfmtStatusLabel.setIcon(AppIcons.CLOSE_ROUNDED.get(AppIcons.SIZE_SMALL));
                shfmtStatusLabel.setText("<html><font color='#dc3545'>✗ " + I18nUtils.getString(I18nKeys.SETTINGS_SHFMT_CUSTOM_UNAVAILABLE) + "</font></html>");
                return;
            }
        }

        // 异步探测系统 shfmt（避免在 EDT 上同步调用 which shfmt / where shfmt 子进程）
        CompletableFuture.supplyAsync(ShellCodeFormatter::detectSystemShfmt, AppExecutors.virtualExecutor())
                .thenAccept(sysPath -> SwingUtilities.invokeLater(() -> {
                    if (sysPath != null) {
                        shfmtStatusLabel.setIcon(AppIcons.APP.get(AppIcons.SIZE_SMALL));
                        shfmtStatusLabel.setText("<html><font color='#28a745'>✓ " + I18nUtils.getString(I18nKeys.SETTINGS_SHFMT_SYSTEM_DETECTED) + " (" + sysPath + ")</font></html>");
                    } else {
                        shfmtStatusLabel.setIcon(AppIcons.NOTICE_ACTIVE.get(AppIcons.SIZE_SMALL));
                        shfmtStatusLabel.setText("<html><font color='#6c757d'>" + I18nUtils.getString(I18nKeys.SETTINGS_SHFMT_FALLBACK_BUILTIN) + "</font></html>");
                    }
                }));
    }

    @Override
    public void loadFromConfig(AppConfig config) {
        if (config == null) return;
        if (clearAfterSendCheckBox != null) {
            clearAfterSendCheckBox.setSelected(config.isClearAfterSend());
        }
        if (appendCRCheckBox != null) {
            appendCRCheckBox.setSelected(config.isAppendCR());
        }
        if (shfmtPathField != null) {
            shfmtPathField.setText(config.getCustomShfmtPath());
        }
        if (playbookPolicySelectBtn != null) {
            String policy = config.getPlaybookFailurePolicy();
            int idx = "CONTINUE".equalsIgnoreCase(policy) ? 1 : 0;
            playbookPolicySelectBtn.setSelectedIndex(idx);
        }
    }

    @Override
    public void applyToConfig(AppConfig config) {
        if (config == null) return;
        if (clearAfterSendCheckBox != null) {
            config.setClearAfterSend(clearAfterSendCheckBox.isSelected());
        }
        if (appendCRCheckBox != null) {
            config.setAppendCR(appendCRCheckBox.isSelected());
        }
        if (shfmtPathField != null) {
            config.setCustomShfmtPath(shfmtPathField.getText().trim());
        }
        if (playbookPolicySelectBtn != null) {
            int selectedIdx = playbookPolicySelectBtn.getSelectedIndex();
            config.setPlaybookFailurePolicy(selectedIdx == 1 ? "CONTINUE" : "ABORT");
        }
    }

    @Override
    public void resetDefaults() {
        if (clearAfterSendCheckBox != null) clearAfterSendCheckBox.setSelected(false);
        if (appendCRCheckBox != null) appendCRCheckBox.setSelected(true);
        if (shfmtPathField != null) shfmtPathField.setText("");
        if (playbookPolicySelectBtn != null) playbookPolicySelectBtn.setSelectedIndex(0);
    }

    private JPanel wrapForm(JPanel formContent) {
        JPanel wrapper = new JPanel(new BorderLayout());
        wrapper.setOpaque(false);
        wrapper.setBorder(new EmptyBorder(12, 16, 16, 16));
        wrapper.add(formContent, BorderLayout.NORTH);
        return wrapper;
    }

    private JLabel createFormLabel(String text) {
        JLabel label = new JLabel(text);
        label.setFont(FontUtils.getUIFont(Font.PLAIN, LABEL_FONT_SIZE));
        return label;
    }

    private JLabel createDescriptionLabel(String text) {
        JLabel label = new JLabel(text);
        label.setFont(FontUtils.getUIFont(Font.PLAIN, 11f));
        label.setForeground(UIManager.getColor("Label.disabledForeground"));
        return label;
    }

    public JCheckBox getClearAfterSendCheckBox() {
        return clearAfterSendCheckBox;
    }

    public JCheckBox getAppendCRCheckBox() {
        return appendCRCheckBox;
    }

    public JTextField getShfmtPathField() {
        return shfmtPathField;
    }

    public JButton getShfmtBrowseBtn() {
        return shfmtBrowseBtn;
    }

    public JButton getShfmtDetectBtn() {
        return shfmtDetectBtn;
    }

    public JLabel getShfmtStatusLabel() {
        return shfmtStatusLabel;
    }

    public DropdownSelectButton<String> getPlaybookPolicySelectBtn() {
        return playbookPolicySelectBtn;
    }
}
