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
import com.jgl.bovinishell.utils.JavaEnvUtils;
import com.jgl.bovinishell.utils.ThemeUtils;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import javax.swing.BorderFactory;
import javax.swing.Box;
import javax.swing.JButton;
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
import java.awt.Font;
import java.awt.GridBagConstraints;
import java.awt.GridBagLayout;
import java.awt.GridLayout;
import java.awt.Insets;
import java.awt.Window;
import java.io.File;
import java.util.concurrent.CompletableFuture;

/**
 * Java 运行时与 JDK/JRE 环境配置面板 (JavaRuntimeSettingsPanel)。
 * <p>
 * 提供本地已安装 JDK 自动探测、自定义 JAVA_HOME 路径选择与实时环境有效性校验。
 */
public class JavaRuntimeSettingsPanel extends JPanel implements SettingsSection {

    private static final Logger log = LoggerFactory.getLogger(JavaRuntimeSettingsPanel.class);
    public static final String CARD_KEY = "card_java_env";

    private final Window parentWindow;

    private JLabel jvmVersionLabel;
    private JLabel jvmPathLabel;
    private JTextField javaHomeField;
    private JButton browseBtn;
    private JButton refreshBtn;
    private DropdownSelectButton<JavaEnvItem> detectedJavaSelectBtn;
    private JLabel javaStatusLabel;

    public JavaRuntimeSettingsPanel(Window parentWindow) {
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

        // 1. 当前 JVM 状态
        gbc.gridx = 0;
        gbc.gridy = 0;
        gbc.gridwidth = 2;
        gbc.fill = GridBagConstraints.HORIZONTAL;
        gbc.weightx = 1.0;
        gbc.insets = new Insets(4, 0, 8, 0);
        form.add(new TitledSeparator(I18nUtils.getString(I18nKeys.SETTINGS_SECTION_JVM_RUNTIME)), gbc);

        gbc.gridy = 1;
        gbc.insets = new Insets(6, 0, 6, 16);
        JPanel jvmInfoCard = new JPanel(new GridLayout(2, 1, 2, 4));
        jvmInfoCard.setOpaque(false);
        jvmInfoCard.setBorder(BorderFactory.createCompoundBorder(
                BorderFactory.createLineBorder(ThemeUtils.getHeaderSeparatorColor(), 1, true),
                new EmptyBorder(8, 12, 8, 12)
        ));

        jvmVersionLabel = new JLabel("Java: " + System.getProperty("java.version")
                + " (" + System.getProperty("java.vendor") + ", " + System.getProperty("os.arch") + ")");
        jvmVersionLabel.setFont(FontUtils.getUIFont(Font.BOLD, 12f));

        jvmPathLabel = new JLabel("Home: " + System.getProperty("java.home"));
        jvmPathLabel.setFont(FontUtils.getTerminalFont(Font.PLAIN, 11f));
        jvmPathLabel.setForeground(UIManager.getColor("Label.disabledForeground"));

        jvmInfoCard.add(jvmVersionLabel);
        jvmInfoCard.add(jvmPathLabel);
        form.add(jvmInfoCard, gbc);

        // 2. 自定义 Java 路径
        gbc.gridy = 2;
        gbc.insets = new Insets(18, 0, 8, 0);
        form.add(new TitledSeparator(I18nUtils.getString(I18nKeys.SETTINGS_SECTION_JAVA_HOME)), gbc);

        gbc.gridy = 3;
        gbc.insets = new Insets(6, 0, 6, 12);
        JPanel customHomePanel = new JPanel(new BorderLayout(8, 0));
        customHomePanel.setOpaque(false);

        javaHomeField = new JTextField();
        javaHomeField.putClientProperty(FlatClientProperties.PLACEHOLDER_TEXT, I18nUtils.getString(I18nKeys.SETTINGS_JAVA_HOME_HINT));
        javaHomeField.putClientProperty(FlatClientProperties.STYLE, "arc: 6; margin: 2,6,2,6;");
        javaHomeField.setFont(FontUtils.getUIFont(Font.PLAIN, 12f));

        browseBtn = new JButton(I18nUtils.getString(I18nKeys.SETTINGS_BTN_BROWSE));
        browseBtn.setFont(FontUtils.getUIFont(Font.PLAIN, 12f));
        browseBtn.setPreferredSize(new Dimension(84, 30));
        browseBtn.setFocusable(false);

        customHomePanel.add(javaHomeField, BorderLayout.CENTER);
        customHomePanel.add(browseBtn, BorderLayout.EAST);
        form.add(customHomePanel, gbc);

        // 3. 快速选择与自动检测
        gbc.gridy = 4;
        gbc.insets = new Insets(6, 0, 6, 12);
        JPanel quickSelectPanel = new JPanel(new BorderLayout(8, 0));
        quickSelectPanel.setOpaque(false);

        detectedJavaSelectBtn = new DropdownSelectButton<>(JavaEnvItem::getTitle);
        detectedJavaSelectBtn.setPopupDirection(DropdownSelectButton.PopupDirection.DOWN);

        refreshBtn = new JButton(I18nUtils.getString(I18nKeys.SETTINGS_BTN_AUTO_DETECT));
        refreshBtn.setFont(FontUtils.getUIFont(Font.PLAIN, 12f));
        refreshBtn.setPreferredSize(new Dimension(84, 30));
        refreshBtn.setFocusable(false);

        quickSelectPanel.add(detectedJavaSelectBtn, BorderLayout.CENTER);
        quickSelectPanel.add(refreshBtn, BorderLayout.EAST);
        form.add(quickSelectPanel, gbc);

        // 4. 实时校验状态
        gbc.gridy = 5;
        gbc.insets = new Insets(6, 0, 2, 12);
        javaStatusLabel = new JLabel();
        javaStatusLabel.setFont(FontUtils.getUIFont(Font.PLAIN, 12f));
        form.add(javaStatusLabel, gbc);

        gbc.gridy = 6;
        gbc.insets = new Insets(0, 0, 6, 12);
        form.add(createDescriptionLabel(I18nUtils.getString(I18nKeys.SETTINGS_DESC_JAVA_RESTART)), gbc);

        // 底部垂直弹性填充
        gbc.gridx = 0;
        gbc.gridy = 7;
        gbc.gridwidth = 2;
        gbc.weightx = 1.0;
        gbc.weighty = 1.0;
        gbc.fill = GridBagConstraints.BOTH;
        form.add(Box.createGlue(), gbc);

        initListeners();
        return wrapForm(form);
    }

    private void initListeners() {
        javaHomeField.getDocument().addDocumentListener(new DocumentListener() {
            @Override
            public void insertUpdate(DocumentEvent e) {
                updateJavaValidationStatus(javaHomeField.getText());
            }

            @Override
            public void removeUpdate(DocumentEvent e) {
                updateJavaValidationStatus(javaHomeField.getText());
            }

            @Override
            public void changedUpdate(DocumentEvent e) {
                updateJavaValidationStatus(javaHomeField.getText());
            }
        });

        browseBtn.addActionListener(e -> {
            JFileChooser chooser = new JFileChooser();
            chooser.setDialogTitle(I18nUtils.getString(I18nKeys.SETTINGS_JAVA_CHOOSE_DIR_TITLE));
            chooser.setFileSelectionMode(JFileChooser.DIRECTORIES_ONLY);
            String curr = javaHomeField.getText().trim();
            if (!curr.isEmpty()) {
                File f = new File(curr);
                if (f.exists()) {
                    chooser.setCurrentDirectory(f);
                }
            }
            int ret = chooser.showOpenDialog(parentWindow != null ? parentWindow : this);
            if (ret == JFileChooser.APPROVE_OPTION) {
                File selected = chooser.getSelectedFile();
                if (selected != null) {
                    javaHomeField.setText(selected.getAbsolutePath());
                }
            }
        });

        refreshBtn.addActionListener(e -> loadDetectedJavaEnvironments(javaHomeField.getText()));

        detectedJavaSelectBtn.addActionListener(e -> {
            JavaEnvItem selected = detectedJavaSelectBtn.getSelectedItem();
            if (selected != null && selected.getInfo() != null) {
                javaHomeField.setText(selected.getInfo().getHomePath());
            }
        });
    }

    public void loadDetectedJavaEnvironments(String currentSelection) {
        detectedJavaSelectBtn.removeAllItems();
        detectedJavaSelectBtn.addItem(new JavaEnvItem(I18nUtils.getString(I18nKeys.SETTINGS_JAVA_QUICK_SELECT_PROMPT), null));

        CompletableFuture.supplyAsync(JavaEnvUtils::detectAllJavaEnvironments, AppExecutors.virtualExecutor())
                .thenAccept(envs -> SwingUtilities.invokeLater(() -> {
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
                }));
    }

    public void updateJavaValidationStatus(String path) {
        if (path == null || path.trim().isEmpty()) {
            javaStatusLabel.setIcon(AppIcons.NOTICE_ACTIVE.get(AppIcons.SIZE_SMALL));
            javaStatusLabel.setText("<html><font color='#6c757d'>"
                    + I18nUtils.getString(I18nKeys.SETTINGS_JAVA_EMPTY_HINT) + "</font></html>");
            return;
        }

        CompletableFuture.supplyAsync(() -> JavaEnvUtils.inspectJavaHome(path), AppExecutors.virtualExecutor())
                .thenAccept(info -> SwingUtilities.invokeLater(() -> {
                    if (info.isValid()) {
                        javaStatusLabel.setIcon(AppIcons.APP.get(AppIcons.SIZE_SMALL));
                        javaStatusLabel.setText("<html><font color='#28a745'>" + info.getStatusMessage() + "</font></html>");
                    } else {
                        javaStatusLabel.setIcon(AppIcons.CLOSE_ROUNDED.get(AppIcons.SIZE_SMALL));
                        javaStatusLabel.setText("<html><font color='#dc3545'>" + info.getStatusMessage() + "</font></html>");
                    }
                }));
    }

    @Override
    public void loadFromConfig(AppConfig config) {
        if (config == null) return;
        if (javaHomeField != null) {
            javaHomeField.setText(config.getJavaHome());
        }
        loadDetectedJavaEnvironments(config.getJavaHome());
    }

    @Override
    public void applyToConfig(AppConfig config) {
        if (config == null) return;
        if (javaHomeField != null) {
            String customJava = javaHomeField.getText().trim();
            config.setJavaHome(customJava);
        }
    }

    @Override
    public void resetDefaults() {
        if (javaHomeField != null) {
            javaHomeField.setText("");
        }
    }

    private JPanel wrapForm(JPanel formContent) {
        JPanel wrapper = new JPanel(new BorderLayout());
        wrapper.setOpaque(false);
        wrapper.setBorder(new EmptyBorder(12, 16, 16, 16));
        wrapper.add(formContent, BorderLayout.NORTH);
        return wrapper;
    }

    private JLabel createDescriptionLabel(String text) {
        JLabel label = new JLabel(text);
        label.setFont(FontUtils.getUIFont(Font.PLAIN, 11f));
        label.setForeground(UIManager.getColor("Label.disabledForeground"));
        return label;
    }

    public JTextField getJavaHomeField() {
        return javaHomeField;
    }

    public JButton getBrowseBtn() {
        return browseBtn;
    }

    public JButton getRefreshBtn() {
        return refreshBtn;
    }

    public DropdownSelectButton<JavaEnvItem> getDetectedJavaSelectBtn() {
        return detectedJavaSelectBtn;
    }

    public JLabel getJavaStatusLabel() {
        return javaStatusLabel;
    }

    public JLabel getJvmVersionLabel() {
        return jvmVersionLabel;
    }

    public JLabel getJvmPathLabel() {
        return jvmPathLabel;
    }

    /**
     * Java 环境下拉包装条目
     */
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
}
