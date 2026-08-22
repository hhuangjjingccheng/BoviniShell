package com.jgl.bovinishell.ui.dialog;

import com.formdev.flatlaf.FlatClientProperties;
import com.formdev.flatlaf.FlatDarkLaf;
import com.formdev.flatlaf.FlatLightLaf;
import com.jgl.bovinishell.config.AppConfig;
import com.jgl.bovinishell.config.AppConfigManager;
import com.jgl.bovinishell.config.AppConstants;
import com.jgl.bovinishell.config.AppIcons;
import com.jgl.bovinishell.config.I18nKeys;
import com.jgl.bovinishell.ui.components.DropdownSelectButton;
import com.jgl.bovinishell.utils.ComboBoxUtils;
import com.jgl.bovinishell.utils.I18nUtils;
import com.jgl.bovinishell.utils.JavaEnvUtils;
import com.jgl.bovinishell.utils.ThemeUtils;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import javax.swing.*;
import javax.swing.border.EmptyBorder;
import javax.swing.border.TitledBorder;
import javax.swing.event.DocumentEvent;
import javax.swing.event.DocumentListener;
import java.awt.*;
import java.beans.Beans;
import java.io.File;
import java.util.List;

/**
 * 系统设置对话框 (SettingsDialog)
 * <p>
 * 提供外观主题、多语言、以及“依赖本机 JRE”的 Java 运行环境路径 (JAVA_HOME) 配置与自动检测。
 * 完全适配 Eclipse WindowBuilder 可视化设计器。
 */
public class SettingsDialog extends JDialog {
    private static final Logger log = LoggerFactory.getLogger(SettingsDialog.class);

    private DropdownSelectButton<String> themeSelectBtn;
    private DropdownSelectButton<String> langSelectBtn;
    private JTextField javaHomeField;
    private DropdownSelectButton<JavaEnvItem> detectedJavaSelectBtn;
    private JButton refreshBtn;
    private JButton browseBtn;
    private JLabel javaStatusLabel;
    private JLabel jvmVersionLabel;
    private JLabel jvmPathLabel;
    private JButton cancelBtn;
    private JButton applyBtn;
    private Window ownerWindow;

    public static class JavaEnvItem {
        private final String title;
        private final JavaEnvUtils.JavaEnvInfo info;

        public JavaEnvItem(String title, JavaEnvUtils.JavaEnvInfo info) {
            this.title = title;
            this.info = info;
        }

        public String getTitle() {
            return title;
        }

        public JavaEnvUtils.JavaEnvInfo getInfo() {
            return info;
        }

        @Override
        public String toString() {
            return title;
        }
    }

    /**
     * @wbp.parser.constructor
     * 设计时无参构造函数（专供 Eclipse WindowBuilder 可视化设计器调用）
     */
    public SettingsDialog() {
        this(null);
    }

    public SettingsDialog(Window owner) {
        super(owner, I18nUtils.getString(I18nKeys.SETTINGS_DIALOG_TITLE), ModalityType.APPLICATION_MODAL);
        this.ownerWindow = owner;
        initComponents();
        if (!Beans.isDesignTime()) {
            initData();
            initEvents();
        }
    }

    /**
     * 纯 UI 组件初始化（可由 Eclipse WindowBuilder 直接可视化拖拽维护）
     */
    private void initComponents() {
        setSize(580, 480);
        setMinimumSize(new Dimension(520, 420));
        setLocationRelativeTo(getOwner());
        getContentPane().setLayout(new BorderLayout());

        JTabbedPane tabbedPane = new JTabbedPane();
        tabbedPane.setBorder(new EmptyBorder(10, 10, 5, 10));

        // ==================== 选项卡 1: 常规偏好 ====================
        JPanel generalPanel = new JPanel(new GridBagLayout());
        generalPanel.setBorder(new EmptyBorder(16, 20, 16, 20));

        // 外观主题
        GridBagConstraints gbc_lblTheme = new GridBagConstraints();
        gbc_lblTheme.insets = new Insets(8, 8, 8, 8);
        gbc_lblTheme.fill = GridBagConstraints.HORIZONTAL;
        gbc_lblTheme.gridx = 0;
        gbc_lblTheme.gridy = 0;
        gbc_lblTheme.weightx = 0;
        generalPanel.add(new JLabel(I18nUtils.getString(I18nKeys.SETTINGS_GENERAL_THEME)), gbc_lblTheme);

        GridBagConstraints gbc_themeComboBox = new GridBagConstraints();
        gbc_themeComboBox.insets = new Insets(8, 8, 8, 8);
        gbc_themeComboBox.fill = GridBagConstraints.HORIZONTAL;
        gbc_themeComboBox.gridx = 1;
        gbc_themeComboBox.gridy = 0;
        gbc_themeComboBox.weightx = 1.0;
        themeSelectBtn = new DropdownSelectButton<>(new String[]{
                I18nUtils.getString(I18nKeys.SETTINGS_GENERAL_THEME_DARK),
                I18nUtils.getString(I18nKeys.SETTINGS_GENERAL_THEME_LIGHT)
        });
        themeSelectBtn.setPopupDirection(DropdownSelectButton.PopupDirection.DOWN);
        generalPanel.add(themeSelectBtn, gbc_themeComboBox);

        // 显示语言
        GridBagConstraints gbc_lblLang = new GridBagConstraints();
        gbc_lblLang.insets = new Insets(8, 8, 8, 8);
        gbc_lblLang.fill = GridBagConstraints.HORIZONTAL;
        gbc_lblLang.gridx = 0;
        gbc_lblLang.gridy = 1;
        gbc_lblLang.weightx = 0;
        generalPanel.add(new JLabel(I18nUtils.getString(I18nKeys.SETTINGS_GENERAL_LANGUAGE)), gbc_lblLang);

        GridBagConstraints gbc_langComboBox = new GridBagConstraints();
        gbc_langComboBox.insets = new Insets(8, 8, 8, 8);
        gbc_langComboBox.fill = GridBagConstraints.HORIZONTAL;
        gbc_langComboBox.gridx = 1;
        gbc_langComboBox.gridy = 1;
        gbc_langComboBox.weightx = 1.0;
        langSelectBtn = new DropdownSelectButton<>(new String[]{
                I18nUtils.getString(I18nKeys.SETTINGS_GENERAL_LANGUAGE_ZH),
                I18nUtils.getString(I18nKeys.SETTINGS_GENERAL_LANGUAGE_EN)
        });
        langSelectBtn.setPopupDirection(DropdownSelectButton.PopupDirection.DOWN);
        generalPanel.add(langSelectBtn, gbc_langComboBox);

        // 占位弹性空间
        GridBagConstraints gbc_filler = new GridBagConstraints();
        gbc_filler.insets = new Insets(8, 8, 8, 8);
        gbc_filler.fill = GridBagConstraints.HORIZONTAL;
        gbc_filler.gridx = 0;
        gbc_filler.gridy = 2;
        gbc_filler.gridwidth = 2;
        gbc_filler.weighty = 1.0;
        generalPanel.add(new JPanel(), gbc_filler);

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

        GridBagConstraints gbc_jvmVersion = new GridBagConstraints();
        gbc_jvmVersion.insets = new Insets(4, 8, 4, 8);
        gbc_jvmVersion.anchor = GridBagConstraints.WEST;
        gbc_jvmVersion.fill = GridBagConstraints.HORIZONTAL;
        gbc_jvmVersion.gridx = 0;
        gbc_jvmVersion.gridy = 0;
        gbc_jvmVersion.weightx = 1.0;
        jvmVersionLabel = new JLabel("Java Runtime Info");
        currentJvmPanel.add(jvmVersionLabel, gbc_jvmVersion);

        GridBagConstraints gbc_jvmPath = new GridBagConstraints();
        gbc_jvmPath.insets = new Insets(4, 8, 4, 8);
        gbc_jvmPath.anchor = GridBagConstraints.WEST;
        gbc_jvmPath.fill = GridBagConstraints.HORIZONTAL;
        gbc_jvmPath.gridx = 0;
        gbc_jvmPath.gridy = 1;
        gbc_jvmPath.weightx = 1.0;
        jvmPathLabel = new JLabel("Java Path");
        currentJvmPanel.add(jvmPathLabel, gbc_jvmPath);

        javaPanel.add(currentJvmPanel);
        javaPanel.add(Box.createVerticalStrut(10));

        // 2. 自定义 Java 路径配置卡片
        JPanel customJavaCard = new JPanel(new GridBagLayout());
        customJavaCard.setBorder(BorderFactory.createTitledBorder(
                BorderFactory.createEtchedBorder(),
                I18nUtils.getString(I18nKeys.SETTINGS_JAVA_CUSTOM_HOME),
                TitledBorder.LEFT, TitledBorder.TOP
        ));

        // 快速选择已检测环境
        GridBagConstraints gbc_lblQuickSelect = new GridBagConstraints();
        gbc_lblQuickSelect.insets = new Insets(6, 8, 6, 8);
        gbc_lblQuickSelect.fill = GridBagConstraints.HORIZONTAL;
        gbc_lblQuickSelect.gridx = 0;
        gbc_lblQuickSelect.gridy = 0;
        gbc_lblQuickSelect.weightx = 0;
        customJavaCard.add(new JLabel(I18nUtils.getString(I18nKeys.SETTINGS_JAVA_QUICK_SELECT)), gbc_lblQuickSelect);

        GridBagConstraints gbc_detectedJava = new GridBagConstraints();
        gbc_detectedJava.insets = new Insets(6, 8, 6, 8);
        gbc_detectedJava.fill = GridBagConstraints.HORIZONTAL;
        gbc_detectedJava.gridx = 1;
        gbc_detectedJava.gridy = 0;
        gbc_detectedJava.weightx = 1.0;
        detectedJavaSelectBtn = new DropdownSelectButton<>(JavaEnvItem::getTitle);
        detectedJavaSelectBtn.setPopupDirection(DropdownSelectButton.PopupDirection.DOWN);
        customJavaCard.add(detectedJavaSelectBtn, gbc_detectedJava);

        GridBagConstraints gbc_refreshBtn = new GridBagConstraints();
        gbc_refreshBtn.insets = new Insets(6, 8, 6, 8);
        gbc_refreshBtn.fill = GridBagConstraints.HORIZONTAL;
        gbc_refreshBtn.gridx = 2;
        gbc_refreshBtn.gridy = 0;
        gbc_refreshBtn.weightx = 0;
        refreshBtn = new JButton(I18nUtils.getString(I18nKeys.SETTINGS_JAVA_AUTO_DETECT));
        customJavaCard.add(refreshBtn, gbc_refreshBtn);

        // 路径输入与浏览
        GridBagConstraints gbc_lblJavaHome = new GridBagConstraints();
        gbc_lblJavaHome.insets = new Insets(6, 8, 6, 8);
        gbc_lblJavaHome.fill = GridBagConstraints.HORIZONTAL;
        gbc_lblJavaHome.gridx = 0;
        gbc_lblJavaHome.gridy = 1;
        gbc_lblJavaHome.weightx = 0;
        customJavaCard.add(new JLabel("JAVA_HOME:"), gbc_lblJavaHome);

        GridBagConstraints gbc_javaHomeField = new GridBagConstraints();
        gbc_javaHomeField.insets = new Insets(6, 8, 6, 8);
        gbc_javaHomeField.fill = GridBagConstraints.HORIZONTAL;
        gbc_javaHomeField.gridx = 1;
        gbc_javaHomeField.gridy = 1;
        gbc_javaHomeField.weightx = 1.0;
        javaHomeField = new JTextField();
        javaHomeField.putClientProperty(FlatClientProperties.PLACEHOLDER_TEXT,
                I18nUtils.getString(I18nKeys.SETTINGS_JAVA_PLACEHOLDER));
        customJavaCard.add(javaHomeField, gbc_javaHomeField);

        GridBagConstraints gbc_browseBtn = new GridBagConstraints();
        gbc_browseBtn.insets = new Insets(6, 8, 6, 8);
        gbc_browseBtn.fill = GridBagConstraints.HORIZONTAL;
        gbc_browseBtn.gridx = 2;
        gbc_browseBtn.gridy = 1;
        gbc_browseBtn.weightx = 0;
        browseBtn = new JButton(I18nUtils.getString(I18nKeys.SETTINGS_JAVA_BROWSE));
        customJavaCard.add(browseBtn, gbc_browseBtn);

        // 校验状态展示
        GridBagConstraints gbc_javaStatus = new GridBagConstraints();
        gbc_javaStatus.insets = new Insets(6, 8, 6, 8);
        gbc_javaStatus.fill = GridBagConstraints.HORIZONTAL;
        gbc_javaStatus.gridx = 0;
        gbc_javaStatus.gridy = 2;
        gbc_javaStatus.gridwidth = 3;
        gbc_javaStatus.weightx = 1.0;
        javaStatusLabel = new JLabel();
        javaStatusLabel.setFont(javaStatusLabel.getFont().deriveFont(12f));
        customJavaCard.add(javaStatusLabel, gbc_javaStatus);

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

        getContentPane().add(tabbedPane, BorderLayout.CENTER);

        // ==================== 底部按钮栏 ====================
        JPanel buttonPanel = new JPanel(new FlowLayout(FlowLayout.RIGHT, 10, 10));
        cancelBtn = new JButton(I18nUtils.getString(I18nKeys.SETTINGS_DIALOG_CANCEL));
        applyBtn = new JButton(I18nUtils.getString(I18nKeys.SETTINGS_DIALOG_SAVE_APPLY));
        applyBtn.setFont(applyBtn.getFont().deriveFont(Font.BOLD));

        buttonPanel.add(cancelBtn);
        buttonPanel.add(applyBtn);
        getContentPane().add(buttonPanel, BorderLayout.SOUTH);
    }

    /**
     * 运行时数据加载
     */
    private void initData() {
        JavaEnvUtils.JavaEnvInfo currentJvm = JavaEnvUtils.getCurrentJvmInfo();
        jvmVersionLabel.setText("<html><b>Java " + currentJvm.getVersion() + "</b> ("
                + (currentJvm.getVendor().isBlank() ? "Unknown Vendor" : currentJvm.getVendor())
                + ", " + currentJvm.getArch() + ")</html>");
        jvmPathLabel.setText("<html><font color='gray'>" + currentJvm.getHomePath() + "</font></html>");

        AppConfig config = AppConfigManager.loadConfig();
        if (AppConstants.THEME_DARK.equalsIgnoreCase(config.getTheme())) {
            themeSelectBtn.setSelectedIndex(0);
        } else {
            themeSelectBtn.setSelectedIndex(1);
        }
        if (AppConstants.LANG_EN_US.equalsIgnoreCase(config.getLanguage())) {
            langSelectBtn.setSelectedIndex(1);
        } else {
            langSelectBtn.setSelectedIndex(0);
        }

        javaHomeField.setText(config.getCustomJavaHome());
        updateJavaValidationStatus(config.getCustomJavaHome());

        // 异步/后台加载检测到的 Java 环境
        loadDetectedJavaEnvironments(config.getCustomJavaHome());
    }

    /**
     * 运行时事件绑定
     */
    private void initEvents() {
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
        detectedJavaSelectBtn.addActionListener(e -> {
            JavaEnvItem selected = detectedJavaSelectBtn.getSelectedItem();
            if (selected != null && selected.getInfo() != null) {
                javaHomeField.setText(selected.getInfo().getHomePath());
            }
        });

        cancelBtn.addActionListener(e -> dispose());

        applyBtn.addActionListener(e -> {
            saveSettings();
            dispose();
        });
    }

    public static void showDialog(Window owner) {
        SettingsDialog dialog = new SettingsDialog(owner);
        dialog.setVisible(true);
    }

    private void loadDetectedJavaEnvironments(String currentSelection) {
        detectedJavaSelectBtn.removeAllItems();
        detectedJavaSelectBtn.addItem(new JavaEnvItem(I18nUtils.getString(I18nKeys.SETTINGS_JAVA_QUICK_SELECT_PROMPT), null));

        SwingUtilities.invokeLater(() -> {
            List<JavaEnvUtils.JavaEnvInfo> envs = JavaEnvUtils.detectAllJavaEnvironments();
            if (envs.isEmpty()) {
                detectedJavaSelectBtn.addItem(new JavaEnvItem(I18nUtils.getString(I18nKeys.SETTINGS_JAVA_NOT_FOUND), null));
                return;
            }
            JavaEnvItem matchedItem = null;
            for (JavaEnvUtils.JavaEnvInfo env : envs) {
                JavaEnvItem item = new JavaEnvItem(env.getDisplayText(), env);
                detectedJavaSelectBtn.addItem(item);
                if (currentSelection != null && !currentSelection.isBlank()
                        && env.getHomePath().equalsIgnoreCase(currentSelection.trim())) {
                    matchedItem = item;
                }
            }
            if (matchedItem != null) {
                detectedJavaSelectBtn.setSelectedItem(matchedItem);
            }
        });
    }

    private void updateJavaValidationStatus(String path) {
        if (path == null || path.trim().isEmpty()) {
            javaStatusLabel.setIcon(AppIcons.NOTICE_ACTIVE.get(AppIcons.SIZE_SMALL));
            javaStatusLabel.setText("<html><font color='#6c757d'>"
                    + I18nUtils.getString(I18nKeys.SETTINGS_JAVA_EMPTY_HINT) + "</font></html>");
            return;
        }

        JavaEnvUtils.JavaEnvInfo info = JavaEnvUtils.inspectJavaHome(path);
        if (info.isValid()) {
            javaStatusLabel.setIcon(AppIcons.APP.get(AppIcons.SIZE_SMALL));
            javaStatusLabel.setText("<html><font color='#28a745'>" + info.getStatusMessage() + "</font></html>");
        } else {
            javaStatusLabel.setIcon(AppIcons.CLOSE_ROUNDED.get(AppIcons.SIZE_SMALL));
            javaStatusLabel.setText("<html><font color='#dc3545'>" + info.getStatusMessage() + "</font></html>");
        }
    }

    private void saveSettings() {
        AppConfig config = AppConfigManager.loadConfig();
        boolean dark = themeSelectBtn.getSelectedIndex() == 0;
        config.setTheme(dark ? AppConstants.THEME_DARK : AppConstants.THEME_LIGHT);
        boolean en = langSelectBtn.getSelectedIndex() == 1;
        config.setLanguage(en ? AppConstants.LANG_EN_US : AppConstants.LANG_ZH_CN);

        String customJava = javaHomeField.getText().trim();
        config.setCustomJavaHome(customJava);

        AppConfigManager.saveConfig(config);

        // 应用全局主题切换与组件刷新
        try {
            ThemeUtils.switchThemeGlobal(dark ? AppConstants.THEME_DARK : AppConstants.THEME_LIGHT);
        } catch (Exception ex) {
            log.warn("主题切换失败", ex);
        }
    }
}
