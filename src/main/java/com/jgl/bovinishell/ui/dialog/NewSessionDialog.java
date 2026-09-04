package com.jgl.bovinishell.ui.dialog;
import com.jgl.bovinishell.config.AppConstants;
import com.jgl.bovinishell.config.I18nKeys;
import com.jgl.bovinishell.utils.I18nUtils;

import com.jgl.bovinishell.config.AppConfig;
import com.jgl.bovinishell.config.AppConfigManager;
import com.jgl.bovinishell.config.AppIcons;
import com.jgl.bovinishell.config.SessionConfig;
import com.jgl.bovinishell.config.SessionManager;
import com.jgl.bovinishell.core.AppContext;
import com.jgl.bovinishell.model.domain.ValidationResult;
import com.jgl.bovinishell.repository.SessionRepository;
import com.jgl.bovinishell.ui.components.DropdownSelectButton;

import javax.swing.*;
import javax.swing.border.EmptyBorder;
import java.awt.*;
import java.beans.Beans;
import java.util.List;

/**
 * 新建/编辑会话对话框 (NewSessionDialog)
 * <p>
 * 完全适配 Eclipse WindowBuilder 可视化设计器。
 */
public class NewSessionDialog extends JDialog {
    private JTextField nameField;
    private DropdownSelectButton<String> folderSelectBtn;
    private JTextField hostField;
    private JTextField portField;
    private JTextField usernameField;
    private DropdownSelectButton<String> authTypeSelectBtn;
    private JPasswordField passwordField;
    private JTextField keyFilePathField;
    private JButton browseBtn;
    private JPanel authCardPanel;
    private CardLayout authCardLayout;
    private JButton cancelBtn;
    private JButton saveBtn;
    private SessionConfig resultConfig;

    /**
     * @wbp.parser.constructor
     * 设计时无参构造函数（专供 Eclipse WindowBuilder 可视化设计器使用）
     */
    public NewSessionDialog() {
        this(null, null, null);
    }

    public NewSessionDialog(Window owner, SessionConfig existingConfig, String defaultFolder) {
        super(owner, existingConfig == null ?
                I18nUtils.getString(I18nKeys.INDEX_DIALOG_TITLE) :
                I18nUtils.getString(I18nKeys.INDEX_DIALOG_EDIT_TITLE), ModalityType.APPLICATION_MODAL);
        initComponents();
        if (!Beans.isDesignTime()) {
            initData(existingConfig, defaultFolder);
            initEvents(existingConfig);
        }
    }

    /**
     * 纯 UI 组件初始化（可由 Eclipse WindowBuilder 直接可视化拖拽维护）
     */
    private void initComponents() {
        setSize(480, 420);
        setLocationRelativeTo(getOwner());
        getContentPane().setLayout(new BorderLayout());

        JPanel formPanel = new JPanel(new GridBagLayout());
        formPanel.setBorder(new EmptyBorder(16, 20, 16, 20));
        getContentPane().add(formPanel, BorderLayout.CENTER);

        // 1. 会话名称
        GridBagConstraints gbc_lblName = new GridBagConstraints();
        gbc_lblName.insets = new Insets(6, 6, 6, 6);
        gbc_lblName.gridx = 0;
        gbc_lblName.gridy = 0;
        formPanel.add(new JLabel(I18nUtils.getString(I18nKeys.INDEX_DIALOG_LABEL_SESSION_NAME)), gbc_lblName);

        GridBagConstraints gbc_nameField = new GridBagConstraints();
        gbc_nameField.insets = new Insets(6, 6, 6, 6);
        gbc_nameField.fill = GridBagConstraints.HORIZONTAL;
        gbc_nameField.weightx = 1.0;
        gbc_nameField.gridx = 1;
        gbc_nameField.gridy = 0;
        nameField = new JTextField(15);
        formPanel.add(nameField, gbc_nameField);

        // 2. 所属分类
        GridBagConstraints gbc_lblFolder = new GridBagConstraints();
        gbc_lblFolder.insets = new Insets(6, 6, 6, 6);
        gbc_lblFolder.gridx = 0;
        gbc_lblFolder.gridy = 1;
        formPanel.add(new JLabel(I18nUtils.getString(I18nKeys.INDEX_DIALOG_LABEL_CATEGORY)), gbc_lblFolder);

        GridBagConstraints gbc_folderComboBox = new GridBagConstraints();
        gbc_folderComboBox.insets = new Insets(6, 6, 6, 6);
        gbc_folderComboBox.fill = GridBagConstraints.HORIZONTAL;
        gbc_folderComboBox.weightx = 1.0;
        gbc_folderComboBox.gridx = 1;
        gbc_folderComboBox.gridy = 1;
        folderSelectBtn = new DropdownSelectButton<>();
        folderSelectBtn.setPopupDirection(DropdownSelectButton.PopupDirection.DOWN);
        formPanel.add(folderSelectBtn, gbc_folderComboBox);

        // 3. 主机地址
        GridBagConstraints gbc_lblHost = new GridBagConstraints();
        gbc_lblHost.insets = new Insets(6, 6, 6, 6);
        gbc_lblHost.gridx = 0;
        gbc_lblHost.gridy = 2;
        formPanel.add(new JLabel(I18nUtils.getString(I18nKeys.INDEX_DIALOG_LABEL_HOST)), gbc_lblHost);

        GridBagConstraints gbc_hostField = new GridBagConstraints();
        gbc_hostField.insets = new Insets(6, 6, 6, 6);
        gbc_hostField.fill = GridBagConstraints.HORIZONTAL;
        gbc_hostField.weightx = 1.0;
        gbc_hostField.gridx = 1;
        gbc_hostField.gridy = 2;
        hostField = new JTextField(15);
        formPanel.add(hostField, gbc_hostField);

        // 4. 端口
        GridBagConstraints gbc_lblPort = new GridBagConstraints();
        gbc_lblPort.insets = new Insets(6, 6, 6, 6);
        gbc_lblPort.gridx = 0;
        gbc_lblPort.gridy = 3;
        formPanel.add(new JLabel(I18nUtils.getString(I18nKeys.INDEX_DIALOG_LABEL_PORT)), gbc_lblPort);

        GridBagConstraints gbc_portField = new GridBagConstraints();
        gbc_portField.insets = new Insets(6, 6, 6, 6);
        gbc_portField.fill = GridBagConstraints.HORIZONTAL;
        gbc_portField.weightx = 1.0;
        gbc_portField.gridx = 1;
        gbc_portField.gridy = 3;
        portField = new JTextField(String.valueOf(AppConstants.DEFAULT_SSH_PORT), 6);
        formPanel.add(portField, gbc_portField);

        // 5. 用户名
        GridBagConstraints gbc_lblUser = new GridBagConstraints();
        gbc_lblUser.insets = new Insets(6, 6, 6, 6);
        gbc_lblUser.gridx = 0;
        gbc_lblUser.gridy = 4;
        formPanel.add(new JLabel(I18nUtils.getString(I18nKeys.INDEX_DIALOG_LABEL_USERNAME)), gbc_lblUser);

        GridBagConstraints gbc_usernameField = new GridBagConstraints();
        gbc_usernameField.insets = new Insets(6, 6, 6, 6);
        gbc_usernameField.fill = GridBagConstraints.HORIZONTAL;
        gbc_usernameField.weightx = 1.0;
        gbc_usernameField.gridx = 1;
        gbc_usernameField.gridy = 4;
        usernameField = new JTextField("root", 15);
        formPanel.add(usernameField, gbc_usernameField);

        // 6. 认证方式
        GridBagConstraints gbc_lblAuth = new GridBagConstraints();
        gbc_lblAuth.insets = new Insets(6, 6, 6, 6);
        gbc_lblAuth.gridx = 0;
        gbc_lblAuth.gridy = 5;
        formPanel.add(new JLabel(I18nUtils.getString(I18nKeys.INDEX_DIALOG_LABEL_AUTH_METHOD)), gbc_lblAuth);

        GridBagConstraints gbc_authTypeComboBox = new GridBagConstraints();
        gbc_authTypeComboBox.insets = new Insets(6, 6, 6, 6);
        gbc_authTypeComboBox.fill = GridBagConstraints.HORIZONTAL;
        gbc_authTypeComboBox.weightx = 1.0;
        gbc_authTypeComboBox.gridx = 1;
        gbc_authTypeComboBox.gridy = 5;
        authTypeSelectBtn = new DropdownSelectButton<>(new String[]{
                I18nUtils.getString(I18nKeys.INDEX_DIALOG_AUTH_PASSWORD),
                I18nUtils.getString(I18nKeys.INDEX_DIALOG_AUTH_PUBLIC_KEY)
        });
        authTypeSelectBtn.setPopupDirection(DropdownSelectButton.PopupDirection.DOWN);
        formPanel.add(authTypeSelectBtn, gbc_authTypeComboBox);

        // 7. 认证卡片布局
        authCardLayout = new CardLayout();
        authCardPanel = new JPanel(authCardLayout);

        // 密码卡片
        JPanel passwordCard = new JPanel(new FlowLayout(FlowLayout.LEFT, 0, 0));
        passwordField = new JPasswordField(18);
        passwordCard.add(passwordField);

        // 私钥卡片
        JPanel keyCard = new JPanel(new BorderLayout(4, 0));
        keyFilePathField = new JTextField();
        browseBtn = new JButton(I18nUtils.getString(I18nKeys.INDEX_DIALOG_BTN_BROWSE));
        browseBtn.setIcon(AppIcons.FOLDER.get(AppIcons.SIZE_SMALL));
        keyCard.add(keyFilePathField, BorderLayout.CENTER);
        keyCard.add(browseBtn, BorderLayout.EAST);

        authCardPanel.add(passwordCard, "Password");
        authCardPanel.add(keyCard, "Key");

        GridBagConstraints gbc_lblCred = new GridBagConstraints();
        gbc_lblCred.insets = new Insets(6, 6, 6, 6);
        gbc_lblCred.gridx = 0;
        gbc_lblCred.gridy = 6;
        formPanel.add(new JLabel(I18nUtils.getString(I18nKeys.INDEX_DIALOG_LABEL_PASSWORD)), gbc_lblCred);

        GridBagConstraints gbc_authCardPanel = new GridBagConstraints();
        gbc_authCardPanel.insets = new Insets(6, 6, 6, 6);
        gbc_authCardPanel.fill = GridBagConstraints.HORIZONTAL;
        gbc_authCardPanel.weightx = 1.0;
        gbc_authCardPanel.gridx = 1;
        gbc_authCardPanel.gridy = 6;
        formPanel.add(authCardPanel, gbc_authCardPanel);

        // 底部按钮栏
        JPanel buttonPanel = new JPanel(new FlowLayout(FlowLayout.RIGHT, 10, 10));
        cancelBtn = new JButton(I18nUtils.getString(I18nKeys.COMMON_CANCEL));
        saveBtn = new JButton(I18nUtils.getString(I18nKeys.COMMON_OK));
        saveBtn.putClientProperty("JButton.buttonType", "default");
        saveBtn.setFont(saveBtn.getFont().deriveFont(Font.BOLD));
        buttonPanel.add(cancelBtn);
        buttonPanel.add(saveBtn);
        getContentPane().add(buttonPanel, BorderLayout.SOUTH);
    }

    /**
     * 运行时数据加载
     */
    private void initData(SessionConfig existingConfig, String defaultFolder) {
        AppConfig config = AppConfigManager.loadConfig();
        for (String f : config.getFolders()) {
            folderSelectBtn.addItem(f);
        }
        if (defaultFolder != null) {
            folderSelectBtn.setSelectedItem(defaultFolder);
        }

        saveBtn.setText(existingConfig == null ?
                I18nUtils.getString(I18nKeys.INDEX_DIALOG_BTN_SAVE) :
                I18nUtils.getString(I18nKeys.COMMON_SAVE));

        if (existingConfig != null) {
            nameField.setText(existingConfig.getName());
            if (existingConfig.getFolderName() != null) {
                folderSelectBtn.setSelectedItem(existingConfig.getFolderName());
            }
            hostField.setText(existingConfig.getHost());
            portField.setText(String.valueOf(existingConfig.getPort()));
            usernameField.setText(existingConfig.getUsername());
            if (existingConfig.getPrivateKeyPath() != null && !existingConfig.getPrivateKeyPath().isEmpty()) {
                authTypeSelectBtn.setSelectedIndex(1);
                authCardLayout.show(authCardPanel, "Key");
                keyFilePathField.setText(existingConfig.getPrivateKeyPath());
            } else {
                authTypeSelectBtn.setSelectedIndex(0);
                authCardLayout.show(authCardPanel, "Password");
                passwordField.setText(existingConfig.getPassword());
            }
        }
    }

    /**
     * 运行时事件绑定
     */
    private void initEvents(SessionConfig existingConfig) {
        browseBtn.addActionListener(e -> {
            JFileChooser chooser = new JFileChooser();
            if (chooser.showOpenDialog(this) == JFileChooser.APPROVE_OPTION) {
                keyFilePathField.setText(chooser.getSelectedFile().getAbsolutePath());
            }
        });

        authTypeSelectBtn.addActionListener(e -> {
            if (authTypeSelectBtn.getSelectedIndex() == 0) {
                authCardLayout.show(authCardPanel, "Password");
            } else {
                authCardLayout.show(authCardPanel, "Key");
            }
        });

        cancelBtn.addActionListener(e -> dispose());

        saveBtn.addActionListener(e -> {
            if (saveSession(existingConfig)) {
                dispose();
            }
        });
    }

    public static SessionConfig showDialog(Window owner, SessionConfig existingConfig, String defaultFolder) {
        NewSessionDialog dialog = new NewSessionDialog(owner, existingConfig, defaultFolder);
        dialog.setVisible(true);
        return dialog.resultConfig;
    }

    private boolean saveSession(SessionConfig existingConfig) {
        String host = hostField.getText().trim();
        int port = 22;
        try {
            port = Integer.parseInt(portField.getText().trim());
        } catch (NumberFormatException e) {
            JOptionPane.showMessageDialog(this, I18nUtils.getString(I18nKeys.INDEX_DIALOG_ERR_PORT), I18nUtils.getString(I18nKeys.COMMON_ERROR), JOptionPane.ERROR_MESSAGE);
            return false;
        }
        String name = nameField.getText().trim();
        if (name.isEmpty()) {
            name = host;
        }
        SessionConfig config = existingConfig != null ? existingConfig : new SessionConfig();
        config.setName(name);
        config.setHost(host);
        config.setPort(port);
        config.setUsername(usernameField.getText().trim());
        config.setFolderName(folderSelectBtn.getSelectedItem());
        if (authTypeSelectBtn.getSelectedIndex() == 0) {
            config.setPassword(new String(passwordField.getPassword()));
            config.setPrivateKeyPath(null);
        } else {
            config.setPrivateKeyPath(keyFilePathField.getText().trim());
            config.setPassword(null);
        }

        ValidationResult validation = config.validate();
        if (!validation.isValid()) {
            JOptionPane.showMessageDialog(this, validation.getFirstError(), I18nUtils.getString(I18nKeys.COMMON_ERROR), JOptionPane.ERROR_MESSAGE);
            return false;
        }

        SessionRepository repo = AppContext.getService(SessionRepository.class);
        if (repo != null) {
            repo.save(config);
        } else {
            List<SessionConfig> sessions = SessionManager.loadSessions();
            sessions.removeIf(s -> s.getId().equals(config.getId()));
            sessions.add(config);
            SessionManager.saveSessions(sessions);
        }
        this.resultConfig = config;
        return true;
    }
}
