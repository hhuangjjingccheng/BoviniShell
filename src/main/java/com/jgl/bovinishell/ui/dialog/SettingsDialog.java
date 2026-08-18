package com.jgl.bovinishell.ui.dialog;

import com.formdev.flatlaf.FlatClientProperties;
import com.formdev.flatlaf.FlatDarkLaf;
import com.formdev.flatlaf.FlatLightLaf;
import com.jgl.bovinishell.config.AppConfig;
import com.jgl.bovinishell.config.AppConfigManager;
import com.jgl.bovinishell.config.AppConstants;
import com.jgl.bovinishell.config.I18nKeys;
import com.jgl.bovinishell.utils.I18nUtils;
import com.jgl.bovinishell.utils.JavaEnvUtils;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import javax.swing.*;
import javax.swing.border.EmptyBorder;
import javax.swing.border.TitledBorder;
import javax.swing.event.DocumentEvent;
import javax.swing.event.DocumentListener;
import java.awt.*;
import java.io.File;
import java.util.List;

/**
 * 系统设置对话框 (SettingsDialog)
 * <p>
 * 提供外观主题、多语言、以及“依赖本机 JRE”的 Java 运行环境路径 (JAVA_HOME) 配置与自动检测。
 */
public class SettingsDialog extends JDialog {
    private static final Logger log = LoggerFactory.getLogger(SettingsDialog.class);

    private final JComboBox<String> themeComboBox;
    private final JComboBox<String> langComboBox;
    private final JTextField javaHomeField;
    private final JComboBox<JavaEnvItem> detectedJavaComboBox;
    private final JLabel javaStatusLabel;
    private final Window ownerWindow;

    private static class JavaEnvItem {
        private final String title;
        private final JavaEnvUtils.JavaEnvInfo info;

        public JavaEnvItem(String title, JavaEnvUtils.JavaEnvInfo info) {
            this.title = title;
            this.info = info;
        }

        public JavaEnvUtils.JavaEnvInfo getInfo() {
            return info;
        }

        @Override
        public String toString() {
            return title;
        }
    }

    private SettingsDialog(Window owner) {
        super(owner, I18nUtils.getString(I18nKeys.SETTINGS_DIALOG_TITLE), ModalityType.APPLICATION_MODAL);
        this.ownerWindow = owner;
        setSize(580, 480);
        setMinimumSize(new Dimension(520, 420));
        setLocationRelativeTo(owner);
        setLayout(new BorderLayout());

        JTabbedPane tabbedPane = new JTabbedPane();
        tabbedPane.setBorder(new EmptyBorder(10, 10, 5, 10));

        // ==================== 选项卡 1: 常规偏好 ====================
        JPanel generalPanel = new JPanel(new GridBagLayout());
        generalPanel.setBorder(new EmptyBorder(16, 20, 16, 20));
        GridBagConstraints gbc = new GridBagConstraints();
        gbc.insets = new Insets(8, 8, 8, 8);
        gbc.fill = GridBagConstraints.HORIZONTAL;

        int row = 0;
        // 外观主题
        gbc.gridx = 0;
        gbc.gridy = row;
        gbc.weightx = 0;
        generalPanel.add(new JLabel(I18nUtils.getString(I18nKeys.SETTINGS_GENERAL_THEME)), gbc);

        gbc.gridx = 1;
        gbc.weightx = 1.0;
        themeComboBox = new JComboBox<>(new String[]{
                I18nUtils.getString(I18nKeys.SETTINGS_GENERAL_THEME_DARK),
                I18nUtils.getString(I18nKeys.SETTINGS_GENERAL_THEME_LIGHT)
        });
        generalPanel.add(themeComboBox, gbc);

        row++;
        // 显示语言
        gbc.gridx = 0;
        gbc.gridy = row;
        gbc.weightx = 0;
        generalPanel.add(new JLabel(I18nUtils.getString(I18nKeys.SETTINGS_GENERAL_LANGUAGE)), gbc);

        gbc.gridx = 1;
        gbc.weightx = 1.0;
        langComboBox = new JComboBox<>(new String[]{
                I18nUtils.getString(I18nKeys.SETTINGS_GENERAL_LANGUAGE_ZH),
                I18nUtils.getString(I18nKeys.SETTINGS_GENERAL_LANGUAGE_EN)
        });
        generalPanel.add(langComboBox, gbc);

        // 占位弹性空间
        row++;
        gbc.gridx = 0;
        gbc.gridy = row;
        gbc.gridwidth = 2;
        gbc.weighty = 1.0;
        generalPanel.add(new JPanel(), gbc);

        tabbedPane.addTab(I18nUtils.getString(I18nKeys.SETTINGS_TAB_GENERAL), generalPanel);

        // ==================== 选项卡 2: Java 运行环境 ====================
        JPanel javaPanel = new JPanel();
        javaPanel.setLayout(new BoxLayout(javaPanel, BoxLayout.Y_AXIS));
        javaPanel.setBorder(new EmptyBorder(14, 16, 14, 16));

        // 1. 当前运行 JVM 卡片
        JPanel currentJvmPanel = new JPanel(new GridBagLayout());
        currentJvmPanel.setBorder(BorderFactory.createTitledBorder(
                BorderFactory.createEtchedBorder(),
                I18nUtils.getString(I18nKeys.SETTINGS_JAVA_CURRENT_JVM),
                TitledBorder.LEFT, TitledBorder.TOP
        ));
        GridBagConstraints gbcJvm = new GridBagConstraints();
        gbcJvm.insets = new Insets(4, 8, 4, 8);
        gbcJvm.anchor = GridBagConstraints.WEST;
        gbcJvm.fill = GridBagConstraints.HORIZONTAL;

        JavaEnvUtils.JavaEnvInfo currentJvm = JavaEnvUtils.getCurrentJvmInfo();
        gbcJvm.gridx = 0;
        gbcJvm.gridy = 0;
        gbcJvm.weightx = 1.0;
        JLabel jvmVersionLabel = new JLabel("<html><b>Java " + currentJvm.getVersion() + "</b> ("
                + (currentJvm.getVendor().isBlank() ? "Unknown Vendor" : currentJvm.getVendor())
                + ", " + currentJvm.getArch() + ")</html>");
        currentJvmPanel.add(jvmVersionLabel, gbcJvm);

        gbcJvm.gridy = 1;
        JLabel jvmPathLabel = new JLabel("<html><font color='gray'>" + currentJvm.getHomePath() + "</font></html>");
        currentJvmPanel.add(jvmPathLabel, gbcJvm);

        javaPanel.add(currentJvmPanel);
        javaPanel.add(Box.createVerticalStrut(10));

        // 2. 自定义 Java 路径配置卡片
        JPanel customJavaCard = new JPanel(new GridBagLayout());
        customJavaCard.setBorder(BorderFactory.createTitledBorder(
                BorderFactory.createEtchedBorder(),
                I18nUtils.getString(I18nKeys.SETTINGS_JAVA_CUSTOM_HOME),
                TitledBorder.LEFT, TitledBorder.TOP
        ));
        GridBagConstraints gbcCust = new GridBagConstraints();
        gbcCust.insets = new Insets(6, 8, 6, 8);
        gbcCust.fill = GridBagConstraints.HORIZONTAL;

        // 快速选择已检测环境
        gbcCust.gridx = 0;
        gbcCust.gridy = 0;
        gbcCust.weightx = 0;
        customJavaCard.add(new JLabel(I18nUtils.getString(I18nKeys.SETTINGS_JAVA_QUICK_SELECT)), gbcCust);

        gbcCust.gridx = 1;
        gbcCust.weightx = 1.0;
        detectedJavaComboBox = new JComboBox<>();
        customJavaCard.add(detectedJavaComboBox, gbcCust);

        gbcCust.gridx = 2;
        gbcCust.weightx = 0;
        JButton refreshBtn = new JButton(I18nUtils.getString(I18nKeys.SETTINGS_JAVA_AUTO_DETECT));
        customJavaCard.add(refreshBtn, gbcCust);

        // 路径输入与浏览
        gbcCust.gridx = 0;
        gbcCust.gridy = 1;
        gbcCust.weightx = 0;
        customJavaCard.add(new JLabel("JAVA_HOME:"), gbcCust);

        gbcCust.gridx = 1;
        gbcCust.weightx = 1.0;
        javaHomeField = new JTextField();
        javaHomeField.putClientProperty(FlatClientProperties.PLACEHOLDER_TEXT,
                I18nUtils.getString(I18nKeys.SETTINGS_JAVA_PLACEHOLDER));
        customJavaCard.add(javaHomeField, gbcCust);

        gbcCust.gridx = 2;
        gbcCust.weightx = 0;
        JButton browseBtn = new JButton(I18nUtils.getString(I18nKeys.SETTINGS_JAVA_BROWSE));
        customJavaCard.add(browseBtn, gbcCust);

        // 校验状态展示
        gbcCust.gridx = 0;
        gbcCust.gridy = 2;
        gbcCust.gridwidth = 3;
        gbcCust.weightx = 1.0;
        javaStatusLabel = new JLabel();
        javaStatusLabel.setFont(javaStatusLabel.getFont().deriveFont(12f));
        customJavaCard.add(javaStatusLabel, gbcCust);

        javaPanel.add(customJavaCard);
        javaPanel.add(Box.createVerticalStrut(10));

        // 3. 提示卡片
        JPanel hintsPanel = new JPanel();
        hintsPanel.setLayout(new BoxLayout(hintsPanel, BoxLayout.Y_AXIS));
        hintsPanel.setBorder(new EmptyBorder(4, 6, 4, 6));

        JLabel hint1 = new JLabel(I18nUtils.getString(I18nKeys.SETTINGS_JAVA_EMPTY_HINT));
        hint1.setForeground(UIManager.getColor("Label.disabledForeground"));
        JLabel hint2 = new JLabel(I18nUtils.getString(I18nKeys.SETTINGS_JAVA_RESTART_HINT));
        hint2.setForeground(UIManager.getColor("Label.disabledForeground"));

        hintsPanel.add(hint1);
        hintsPanel.add(Box.createVerticalStrut(4));
        hintsPanel.add(hint2);
        javaPanel.add(hintsPanel);

        tabbedPane.addTab(I18nUtils.getString(I18nKeys.SETTINGS_TAB_JAVA_ENV), javaPanel);

        add(tabbedPane, BorderLayout.CENTER);

        // ==================== 数据初始化与事件绑定 ====================
        AppConfig config = AppConfigManager.loadConfig();
        if (AppConstants.THEME_DARK.equalsIgnoreCase(config.getTheme())) {
            themeComboBox.setSelectedIndex(0);
        } else {
            themeComboBox.setSelectedIndex(1);
        }
        if (AppConstants.LANG_EN_US.equalsIgnoreCase(config.getLanguage())) {
            langComboBox.setSelectedIndex(1);
        } else {
            langComboBox.setSelectedIndex(0);
        }

        javaHomeField.setText(config.getCustomJavaHome());
        updateJavaValidationStatus(config.getCustomJavaHome());

        // 异步/后台加载检测到的 Java 环境
        loadDetectedJavaEnvironments(config.getCustomJavaHome());

        // 监听输入框变化实时验证
        javaHomeField.getDocument().addDocumentListener(new DocumentListener() {
            @Override
            public void insertUpdate(DocumentEvent e) {
                onPathChanged();
            }

            @Override
            public void removeUpdate(DocumentEvent e) {
                onPathChanged();
            }

            @Override
            public void changedUpdate(DocumentEvent e) {
                onPathChanged();
            }

            private void onPathChanged() {
                updateJavaValidationStatus(javaHomeField.getText());
            }
        });

        // 浏览按钮
        browseBtn.addActionListener(e -> {
            JFileChooser chooser = new JFileChooser();
            chooser.setDialogTitle(I18nUtils.getString(I18nKeys.SETTINGS_JAVA_CHOOSE_DIR_TITLE));
            chooser.setFileSelectionMode(JFileChooser.DIRECTORIES_ONLY);
            String curr = javaHomeField.getText().trim();
            if (!curr.isEmpty() && new File(curr).exists()) {
                chooser.setCurrentDirectory(new File(curr));
            }
            int ret = chooser.showOpenDialog(this);
            if (ret == JFileChooser.APPROVE_OPTION) {
                File selected = chooser.getSelectedFile();
                if (selected != null) {
                    javaHomeField.setText(selected.getAbsolutePath());
                }
            }
        });

        // 自动检测刷新按钮
        refreshBtn.addActionListener(e -> loadDetectedJavaEnvironments(javaHomeField.getText()));

        // 下拉框选择事件
        detectedJavaComboBox.addActionListener(e -> {
            JavaEnvItem selected = (JavaEnvItem) detectedJavaComboBox.getSelectedItem();
            if (selected != null && selected.getInfo() != null) {
                javaHomeField.setText(selected.getInfo().getHomePath());
            }
        });

        // ==================== 底部按钮栏 ====================
        JPanel buttonPanel = new JPanel(new FlowLayout(FlowLayout.RIGHT, 10, 10));
        JButton cancelBtn = new JButton(I18nUtils.getString(I18nKeys.SETTINGS_DIALOG_CANCEL));
        cancelBtn.addActionListener(e -> dispose());

        JButton applyBtn = new JButton(I18nUtils.getString(I18nKeys.SETTINGS_DIALOG_SAVE_APPLY));
        applyBtn.setFont(applyBtn.getFont().deriveFont(Font.BOLD));
        applyBtn.addActionListener(e -> {
            saveSettings();
            dispose();
        });

        buttonPanel.add(cancelBtn);
        buttonPanel.add(applyBtn);
        add(buttonPanel, BorderLayout.SOUTH);
    }

    public static void showDialog(Window owner) {
        SettingsDialog dialog = new SettingsDialog(owner);
        dialog.setVisible(true);
    }

    private void loadDetectedJavaEnvironments(String currentSelection) {
        detectedJavaComboBox.removeAllItems();
        detectedJavaComboBox.addItem(new JavaEnvItem(I18nUtils.getString(I18nKeys.SETTINGS_JAVA_QUICK_SELECT_PROMPT), null));

        SwingUtilities.invokeLater(() -> {
            List<JavaEnvUtils.JavaEnvInfo> envs = JavaEnvUtils.detectAllJavaEnvironments();
            if (envs.isEmpty()) {
                detectedJavaComboBox.addItem(new JavaEnvItem(I18nUtils.getString(I18nKeys.SETTINGS_JAVA_NOT_FOUND), null));
                return;
            }
            JavaEnvItem matchedItem = null;
            for (JavaEnvUtils.JavaEnvInfo env : envs) {
                JavaEnvItem item = new JavaEnvItem(env.getDisplayText(), env);
                detectedJavaComboBox.addItem(item);
                if (currentSelection != null && !currentSelection.isBlank()
                        && env.getHomePath().equalsIgnoreCase(currentSelection.trim())) {
                    matchedItem = item;
                }
            }
            if (matchedItem != null) {
                detectedJavaComboBox.setSelectedItem(matchedItem);
            }
        });
    }

    private void updateJavaValidationStatus(String path) {
        if (path == null || path.trim().isEmpty()) {
            javaStatusLabel.setText("<html><font color='#6c757d'>ℹ "
                    + I18nUtils.getString(I18nKeys.SETTINGS_JAVA_EMPTY_HINT) + "</font></html>");
            return;
        }

        JavaEnvUtils.JavaEnvInfo info = JavaEnvUtils.inspectJavaHome(path);
        if (info.isValid()) {
            javaStatusLabel.setText("<html><font color='#28a745'>✓ " + info.getStatusMessage() + "</font></html>");
        } else {
            javaStatusLabel.setText("<html><font color='#dc3545'>✗ " + info.getStatusMessage() + "</font></html>");
        }
    }

    private void saveSettings() {
        AppConfig config = AppConfigManager.loadConfig();
        boolean dark = themeComboBox.getSelectedIndex() == 0;
        config.setTheme(dark ? AppConstants.THEME_DARK : AppConstants.THEME_LIGHT);
        boolean en = langComboBox.getSelectedIndex() == 1;
        config.setLanguage(en ? AppConstants.LANG_EN_US : AppConstants.LANG_ZH_CN);

        String customJava = javaHomeField.getText().trim();
        config.setCustomJavaHome(customJava);

        AppConfigManager.saveConfig(config);

        // 应用 FlatLaf 主题切换
        try {
            if (dark) {
                UIManager.setLookAndFeel(new FlatDarkLaf());
            } else {
                UIManager.setLookAndFeel(new FlatLightLaf());
            }
            if (ownerWindow != null) {
                SwingUtilities.updateComponentTreeUI(ownerWindow);
            }
            SwingUtilities.updateComponentTreeUI(this);
        } catch (Exception ex) {
            log.warn("主题切换失败", ex);
        }
    }
}
