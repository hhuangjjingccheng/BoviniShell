package com.jgl.bovinishell.ui.dialog;

import com.jgl.bovinishell.config.AppConfig;
import com.jgl.bovinishell.config.AppConfigManager;
import com.jgl.bovinishell.config.AppConstants;
import com.jgl.bovinishell.config.SessionConfig;
import com.jgl.bovinishell.config.SessionManager;

import javax.swing.*;
import java.awt.*;
import java.io.File;
import java.util.List;

/**
 * 新建/编辑会话对话框 (NewSessionDialog)
 * 允许用户输入 SSH 主机、端口、用户名、密码或私钥文件认证信息及项目分类
 */
public class NewSessionDialog extends JDialog {
    private final JTextField nameField;
    private final JComboBox<String> folderComboBox;
    private final JTextField hostField;
    private final JTextField portField;
    private final JTextField usernameField;
    private final JComboBox<String> authTypeComboBox;
    private final JPasswordField passwordField;
    private final JTextField keyFilePathField;

    private final JPanel authCardPanel;
    private final CardLayout authCardLayout;

    private SessionConfig resultConfig;

    public static SessionConfig showDialog(Window owner, SessionConfig existingConfig, String defaultFolder) {
        NewSessionDialog dialog = new NewSessionDialog(owner, existingConfig, defaultFolder);
        dialog.setVisible(true);
        return dialog.resultConfig;
    }

    private NewSessionDialog(Window owner, SessionConfig existingConfig, String defaultFolder) {
        super(owner, existingConfig == null ? "新建 SSH 会话" : "编辑 SSH 会话", ModalityType.APPLICATION_MODAL);
        setSize(480, 420);
        setLocationRelativeTo(owner);
        setLayout(new BorderLayout());

        JPanel formPanel = new JPanel(new GridBagLayout());
        formPanel.setBorder(BorderFactory.createEmptyBorder(16, 20, 16, 20));
        GridBagConstraints gbc = new GridBagConstraints();
        gbc.insets = new Insets(6, 6, 6, 6);
        gbc.fill = GridBagConstraints.HORIZONTAL;

        int row = 0;

        // 会话名称
        gbc.gridx = 0; gbc.gridy = row; gbc.weightx = 0;
        formPanel.add(new JLabel("会话名称:"), gbc);
        gbc.gridx = 1; gbc.weightx = 1.0;
        nameField = new JTextField(15);
        formPanel.add(nameField, gbc);
        row++;

        // 所属分类
        gbc.gridx = 0; gbc.gridy = row; gbc.weightx = 0;
        formPanel.add(new JLabel("所属分类:"), gbc);
        gbc.gridx = 1; gbc.weightx = 1.0;
        folderComboBox = new JComboBox<>();
        AppConfig config = AppConfigManager.loadConfig();
        for (String f : config.getFolders()) {
            folderComboBox.addItem(f);
        }
        if (defaultFolder != null) folderComboBox.setSelectedItem(defaultFolder);
        formPanel.add(folderComboBox, gbc);
        row++;

        // 主机地址
        gbc.gridx = 0; gbc.gridy = row; gbc.weightx = 0;
        formPanel.add(new JLabel("主机 (IP/域名):"), gbc);
        gbc.gridx = 1; gbc.weightx = 1.0;
        hostField = new JTextField(15);
        formPanel.add(hostField, gbc);
        row++;

        // 端口
        gbc.gridx = 0; gbc.gridy = row; gbc.weightx = 0;
        formPanel.add(new JLabel("端口:"), gbc);
        gbc.gridx = 1; gbc.weightx = 1.0;
        portField = new JTextField("22", 6);
        formPanel.add(portField, gbc);
        row++;

        // 用户名
        gbc.gridx = 0; gbc.gridy = row; gbc.weightx = 0;
        formPanel.add(new JLabel("用户名:"), gbc);
        gbc.gridx = 1; gbc.weightx = 1.0;
        usernameField = new JTextField("root", 15);
        formPanel.add(usernameField, gbc);
        row++;

        // 认证方式
        gbc.gridx = 0; gbc.gridy = row; gbc.weightx = 0;
        formPanel.add(new JLabel("认证方式:"), gbc);
        gbc.gridx = 1; gbc.weightx = 1.0;
        authTypeComboBox = new JComboBox<>(new String[]{"密码认证", "私钥文件"});
        formPanel.add(authTypeComboBox, gbc);
        row++;

        // 认证卡片布局
        authCardLayout = new CardLayout();
        authCardPanel = new JPanel(authCardLayout);

        // 密码卡片
        JPanel passwordCard = new JPanel(new FlowLayout(FlowLayout.LEFT, 0, 0));
        passwordField = new JPasswordField(18);
        passwordCard.add(passwordField);

        // 私钥卡片
        JPanel keyCard = new JPanel(new BorderLayout(4, 0));
        keyFilePathField = new JTextField();
        JButton browseBtn = new JButton("浏览...");
        browseBtn.addActionListener(e -> {
            JFileChooser chooser = new JFileChooser();
            if (chooser.showOpenDialog(this) == JFileChooser.APPROVE_OPTION) {
                keyFilePathField.setText(chooser.getSelectedFile().getAbsolutePath());
            }
        });
        keyCard.add(keyFilePathField, BorderLayout.CENTER);
        keyCard.add(browseBtn, BorderLayout.EAST);

        authCardPanel.add(passwordCard, "Password");
        authCardPanel.add(keyCard, "Key");

        gbc.gridx = 0; gbc.gridy = row; gbc.weightx = 0;
        formPanel.add(new JLabel("凭据信息:"), gbc);
        gbc.gridx = 1; gbc.weightx = 1.0;
        formPanel.add(authCardPanel, gbc);
        row++;

        authTypeComboBox.addActionListener(e -> {
            if (authTypeComboBox.getSelectedIndex() == 0) {
                authCardLayout.show(authCardPanel, "Password");
            } else {
                authCardLayout.show(authCardPanel, "Key");
            }
        });

        add(formPanel, BorderLayout.CENTER);

        // 填充现有配置数据（如果是编辑模式）
        if (existingConfig != null) {
            nameField.setText(existingConfig.getName());
            if (existingConfig.getFolderName() != null) folderComboBox.setSelectedItem(existingConfig.getFolderName());
            hostField.setText(existingConfig.getHost());
            portField.setText(String.valueOf(existingConfig.getPort()));
            usernameField.setText(existingConfig.getUsername());
            if (existingConfig.getPrivateKeyPath() != null && !existingConfig.getPrivateKeyPath().isEmpty()) {
                authTypeComboBox.setSelectedIndex(1);
                authCardLayout.show(authCardPanel, "Key");
                keyFilePathField.setText(existingConfig.getPrivateKeyPath());
            } else {
                authTypeComboBox.setSelectedIndex(0);
                authCardLayout.show(authCardPanel, "Password");
                passwordField.setText(existingConfig.getPassword());
            }
        }

        // 底部按钮栏
        JPanel buttonPanel = new JPanel(new FlowLayout(FlowLayout.RIGHT, 10, 10));
        JButton cancelBtn = new JButton("取消");
        cancelBtn.addActionListener(e -> dispose());

        JButton saveBtn = new JButton(existingConfig == null ? "连接 & 保存" : "保存");
        saveBtn.putClientProperty("JButton.buttonType", "default");
        saveBtn.setFont(saveBtn.getFont().deriveFont(Font.BOLD));
        saveBtn.addActionListener(e -> {
            if (saveSession(existingConfig)) {
                dispose();
            }
        });

        buttonPanel.add(cancelBtn);
        buttonPanel.add(saveBtn);
        add(buttonPanel, BorderLayout.SOUTH);
    }

    private boolean saveSession(SessionConfig existingConfig) {
        String host = hostField.getText().trim();
        if (host.isEmpty()) {
            JOptionPane.showMessageDialog(this, "请输入主机地址！", "错误", JOptionPane.ERROR_MESSAGE);
            return false;
        }

        int port = 22;
        try {
            port = Integer.parseInt(portField.getText().trim());
        } catch (NumberFormatException e) {
            JOptionPane.showMessageDialog(this, "端口格式无效！", "错误", JOptionPane.ERROR_MESSAGE);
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
        config.setFolderName((String) folderComboBox.getSelectedItem());

        if (authTypeComboBox.getSelectedIndex() == 0) {
            config.setPassword(new String(passwordField.getPassword()));
            config.setPrivateKeyPath(null);
        } else {
            config.setPrivateKeyPath(keyFilePathField.getText().trim());
            config.setPassword(null);
        }

        List<SessionConfig> sessions = SessionManager.loadSessions();
        if (existingConfig == null) {
            sessions.add(config);
        } else {
            for (int i = 0; i < sessions.size(); i++) {
                if (sessions.get(i).getId().equals(config.getId())) {
                    sessions.set(i, config);
                    break;
                }
            }
        }
        SessionManager.saveSessions(sessions);

        this.resultConfig = config;
        return true;
    }
}
