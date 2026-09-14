package com.jgl.bovinishell.ui.dialog;

import com.formdev.flatlaf.FlatClientProperties;
import com.jgl.bovinishell.config.AppConfig;
import com.jgl.bovinishell.config.AppConfigManager;
import com.jgl.bovinishell.config.AppConstants;
import com.jgl.bovinishell.config.AppIcons;
import com.jgl.bovinishell.config.I18nKeys;
import com.jgl.bovinishell.config.ProjectManager;
import com.jgl.bovinishell.config.SessionConfig;
import com.jgl.bovinishell.config.SessionManager;
import com.jgl.bovinishell.core.AppContext;
import com.jgl.bovinishell.core.AppExecutors;
import com.jgl.bovinishell.model.domain.ValidationResult;
import com.jgl.bovinishell.repository.SessionRepository;
import com.jgl.bovinishell.ssh.SshService;
import com.jgl.bovinishell.ui.components.DropdownSelectButton;
import com.jgl.bovinishell.utils.FontUtils;
import com.jgl.bovinishell.utils.I18nUtils;
import com.jgl.bovinishell.utils.MacWindowUtils;
import com.jgl.bovinishell.utils.ThemeUtils;
import com.jgl.bovinishell.utils.ToastUtils;
import com.jgl.bovinishell.utils.WindowUtils;

import javax.swing.*;
import javax.swing.border.EmptyBorder;
import java.awt.*;
import java.awt.event.MouseAdapter;
import java.awt.event.MouseEvent;
import java.awt.event.MouseMotionAdapter;
import java.beans.Beans;
import java.util.List;

/**
 * 新建/编辑会话对话框 (NewSessionDialog)
 * <p>
 * 完全适配 Eclipse WindowBuilder 可视化设计器。
 */
public class NewSessionDialog extends JDialog {
    private JLabel titleLabel;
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
    private JButton testBtn;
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
        super(WindowUtils.resolveDialogOwner(owner), existingConfig == null ?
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
        setSize(480, 410);
        setLocationRelativeTo(getOwner());
        getContentPane().setLayout(new BorderLayout());

        Color cardBg = ThemeUtils.getCardBackgroundColor();
        getContentPane().setBackground(cardBg);

        // 统一顶层窗口样式：macOS 原生全窗口内容与透明标题栏集成，其他平台统一深色背景
        if (MacWindowUtils.isMac()) {
            getRootPane().putClientProperty("apple.awt.fullWindowContent", true);
            getRootPane().putClientProperty("apple.awt.transparentTitleBar", true);
            getRootPane().putClientProperty("apple.awt.windowTitleVisible", false);
        }
        getRootPane().putClientProperty(FlatClientProperties.TITLE_BAR_BACKGROUND, cardBg);
        getRootPane().putClientProperty(FlatClientProperties.TITLE_BAR_SHOW_TITLE, false);

        // 顶部标题栏区域（与主体黑色 100% 融合保持一致，标题左对齐并与红绿灯垂直居中对齐）
        JPanel titleBarPanel = new JPanel(new BorderLayout());
        titleBarPanel.setOpaque(false);
        titleBarPanel.setPreferredSize(new Dimension(-1, MacWindowUtils.isMac() ? 33 : 34));
        int leftPad = MacWindowUtils.isMac() ? 86 : 20;
        int topPad = MacWindowUtils.isMac() ? 4 : 8;
        int bottomPad = MacWindowUtils.isMac() ? 2 : 0;
        titleBarPanel.setBorder(new EmptyBorder(topPad, leftPad, bottomPad, 20));

        titleLabel = new JLabel(getTitle());
        titleLabel.setFont(FontUtils.getUIFont(Font.BOLD, 13.5f));
        titleLabel.setForeground(UIManager.getColor("Label.foreground"));
        titleLabel.setHorizontalAlignment(SwingConstants.LEFT);
        titleBarPanel.add(titleLabel, BorderLayout.WEST);

        // 支持通过顶部标题区域拖拽移动对话框
        Point[] dragPoint = new Point[1];
        titleBarPanel.addMouseListener(new MouseAdapter() {
            @Override
            public void mousePressed(MouseEvent e) {
                dragPoint[0] = e.getPoint();
            }
        });
        titleBarPanel.addMouseMotionListener(new MouseMotionAdapter() {
            @Override
            public void mouseDragged(MouseEvent e) {
                if (dragPoint[0] != null) {
                    Point loc = getLocation();
                    setLocation(loc.x + e.getX() - dragPoint[0].x, loc.y + e.getY() - dragPoint[0].y);
                }
            }
        });
        getContentPane().add(titleBarPanel, BorderLayout.NORTH);

        JPanel formPanel = new JPanel(new GridBagLayout());
        formPanel.setBorder(new EmptyBorder(18, 20, 2, 20));
        getContentPane().add(formPanel, BorderLayout.CENTER);

        // 1. 会话名称
        GridBagConstraints gbc_lblName = new GridBagConstraints();
        gbc_lblName.insets = new Insets(4, 6, 4, 6);
        gbc_lblName.gridx = 0;
        gbc_lblName.gridy = 0;
        gbc_lblName.anchor = GridBagConstraints.WEST;
        formPanel.add(new JLabel(I18nUtils.getString(I18nKeys.INDEX_DIALOG_LABEL_SESSION_NAME)), gbc_lblName);

        GridBagConstraints gbc_nameField = new GridBagConstraints();
        gbc_nameField.insets = new Insets(4, 6, 4, 6);
        gbc_nameField.fill = GridBagConstraints.HORIZONTAL;
        gbc_nameField.weightx = 1.0;
        gbc_nameField.gridx = 1;
        gbc_nameField.gridy = 0;
        nameField = new JTextField(15);
        formPanel.add(nameField, gbc_nameField);

        // 2. 所属分类
        GridBagConstraints gbc_lblFolder = new GridBagConstraints();
        gbc_lblFolder.insets = new Insets(4, 6, 4, 6);
        gbc_lblFolder.gridx = 0;
        gbc_lblFolder.gridy = 1;
        gbc_lblFolder.anchor = GridBagConstraints.WEST;
        formPanel.add(new JLabel(I18nUtils.getString(I18nKeys.INDEX_DIALOG_LABEL_CATEGORY)), gbc_lblFolder);

        GridBagConstraints gbc_folderComboBox = new GridBagConstraints();
        gbc_folderComboBox.insets = new Insets(4, 6, 4, 6);
        gbc_folderComboBox.fill = GridBagConstraints.HORIZONTAL;
        gbc_folderComboBox.weightx = 1.0;
        gbc_folderComboBox.gridx = 1;
        gbc_folderComboBox.gridy = 1;
        folderSelectBtn = new DropdownSelectButton<>();
        folderSelectBtn.setPopupDirection(DropdownSelectButton.PopupDirection.DOWN);
        folderSelectBtn.applyInputFieldStyle();
        formPanel.add(folderSelectBtn, gbc_folderComboBox);

        // 3. 主机地址
        GridBagConstraints gbc_lblHost = new GridBagConstraints();
        gbc_lblHost.insets = new Insets(4, 6, 4, 6);
        gbc_lblHost.gridx = 0;
        gbc_lblHost.gridy = 2;
        gbc_lblHost.anchor = GridBagConstraints.WEST;
        formPanel.add(new JLabel(I18nUtils.getString(I18nKeys.INDEX_DIALOG_LABEL_HOST)), gbc_lblHost);

        GridBagConstraints gbc_hostField = new GridBagConstraints();
        gbc_hostField.insets = new Insets(4, 6, 4, 6);
        gbc_hostField.fill = GridBagConstraints.HORIZONTAL;
        gbc_hostField.weightx = 1.0;
        gbc_hostField.gridx = 1;
        gbc_hostField.gridy = 2;
        hostField = new JTextField(15);
        formPanel.add(hostField, gbc_hostField);

        // 4. 端口
        GridBagConstraints gbc_lblPort = new GridBagConstraints();
        gbc_lblPort.insets = new Insets(4, 6, 4, 6);
        gbc_lblPort.gridx = 0;
        gbc_lblPort.gridy = 3;
        gbc_lblPort.anchor = GridBagConstraints.WEST;
        formPanel.add(new JLabel(I18nUtils.getString(I18nKeys.INDEX_DIALOG_LABEL_PORT)), gbc_lblPort);

        GridBagConstraints gbc_portField = new GridBagConstraints();
        gbc_portField.insets = new Insets(4, 6, 4, 6);
        gbc_portField.fill = GridBagConstraints.HORIZONTAL;
        gbc_portField.weightx = 1.0;
        gbc_portField.gridx = 1;
        gbc_portField.gridy = 3;
        AppConfig appConfig = AppConfigManager.loadConfig();
        int defPort = appConfig != null && appConfig.getDefaultPort() > 0 ? appConfig.getDefaultPort() : AppConstants.DEFAULT_SSH_PORT;
        portField = new JTextField(String.valueOf(defPort), 6);
        formPanel.add(portField, gbc_portField);

        // 5. 用户名
        GridBagConstraints gbc_lblUser = new GridBagConstraints();
        gbc_lblUser.insets = new Insets(4, 6, 4, 6);
        gbc_lblUser.gridx = 0;
        gbc_lblUser.gridy = 4;
        gbc_lblUser.anchor = GridBagConstraints.WEST;
        formPanel.add(new JLabel(I18nUtils.getString(I18nKeys.INDEX_DIALOG_LABEL_USERNAME)), gbc_lblUser);

        GridBagConstraints gbc_usernameField = new GridBagConstraints();
        gbc_usernameField.insets = new Insets(4, 6, 4, 6);
        gbc_usernameField.fill = GridBagConstraints.HORIZONTAL;
        gbc_usernameField.weightx = 1.0;
        gbc_usernameField.gridx = 1;
        gbc_usernameField.gridy = 4;
        usernameField = new JTextField("root", 15);
        formPanel.add(usernameField, gbc_usernameField);

        // 6. 认证方式
        GridBagConstraints gbc_lblAuth = new GridBagConstraints();
        gbc_lblAuth.insets = new Insets(4, 6, 4, 6);
        gbc_lblAuth.gridx = 0;
        gbc_lblAuth.gridy = 5;
        gbc_lblAuth.anchor = GridBagConstraints.WEST;
        formPanel.add(new JLabel(I18nUtils.getString(I18nKeys.INDEX_DIALOG_LABEL_AUTH_METHOD)), gbc_lblAuth);

        GridBagConstraints gbc_authTypeComboBox = new GridBagConstraints();
        gbc_authTypeComboBox.insets = new Insets(4, 6, 4, 6);
        gbc_authTypeComboBox.fill = GridBagConstraints.HORIZONTAL;
        gbc_authTypeComboBox.weightx = 1.0;
        gbc_authTypeComboBox.gridx = 1;
        gbc_authTypeComboBox.gridy = 5;
        authTypeSelectBtn = new DropdownSelectButton<>(new String[]{
                I18nUtils.getString(I18nKeys.INDEX_DIALOG_AUTH_PASSWORD),
                I18nUtils.getString(I18nKeys.INDEX_DIALOG_AUTH_PUBLIC_KEY)
        });
        authTypeSelectBtn.setPopupDirection(DropdownSelectButton.PopupDirection.DOWN);
        authTypeSelectBtn.applyInputFieldStyle();
        formPanel.add(authTypeSelectBtn, gbc_authTypeComboBox);

        // 7. 认证卡片布局
        authCardLayout = new CardLayout();
        authCardPanel = new JPanel(authCardLayout);

        // 密码卡片
        JPanel passwordCard = new JPanel(new BorderLayout());
        passwordCard.setOpaque(false);
        passwordField = new JPasswordField();
        passwordCard.add(passwordField, BorderLayout.CENTER);

        // 私钥卡片
        JPanel keyCard = new JPanel(new BorderLayout(4, 0));
        keyCard.setOpaque(false);
        keyFilePathField = new JTextField();
        browseBtn = new JButton(I18nUtils.getString(I18nKeys.INDEX_DIALOG_BTN_BROWSE));
        browseBtn.setIcon(AppIcons.FOLDER.get(AppIcons.SIZE_SMALL));
        browseBtn.putClientProperty("JButton.buttonType", "toolBarButton");
        browseBtn.setFocusable(false);
        browseBtn.setCursor(Cursor.getPredefinedCursor(Cursor.HAND_CURSOR));
        keyCard.add(keyFilePathField, BorderLayout.CENTER);
        keyCard.add(browseBtn, BorderLayout.EAST);

        authCardPanel.setOpaque(false);
        authCardPanel.add(passwordCard, "Password");
        authCardPanel.add(keyCard, "Key");

        GridBagConstraints gbc_lblCred = new GridBagConstraints();
        gbc_lblCred.insets = new Insets(4, 6, 4, 6);
        gbc_lblCred.gridx = 0;
        gbc_lblCred.gridy = 6;
        gbc_lblCred.anchor = GridBagConstraints.WEST;
        formPanel.add(new JLabel(I18nUtils.getString(I18nKeys.INDEX_DIALOG_LABEL_PASSWORD)), gbc_lblCred);

        GridBagConstraints gbc_authCardPanel = new GridBagConstraints();
        gbc_authCardPanel.insets = new Insets(4, 6, 4, 6);
        gbc_authCardPanel.fill = GridBagConstraints.HORIZONTAL;
        gbc_authCardPanel.weightx = 1.0;
        gbc_authCardPanel.gridx = 1;
        gbc_authCardPanel.gridy = 6;
        formPanel.add(authCardPanel, gbc_authCardPanel);

        // 8. 底部弹性占位，确保表单所有行紧贴顶部排列，消除顶部多余留白
        GridBagConstraints gbc_spacer = new GridBagConstraints();
        gbc_spacer.gridx = 0;
        gbc_spacer.gridy = 7;
        gbc_spacer.gridwidth = 2;
        gbc_spacer.weighty = 1.0;
        gbc_spacer.fill = GridBagConstraints.VERTICAL;
        formPanel.add(Box.createVerticalGlue(), gbc_spacer);

        // 底部按钮栏：对齐 Settings 按钮规范（左侧辅助操作，右侧次要/主要实体圆角按钮，全宽水平分割线）
        JPanel buttonPanel = new JPanel(new BorderLayout());
        buttonPanel.setOpaque(false);
        buttonPanel.setBorder(BorderFactory.createCompoundBorder(
                BorderFactory.createMatteBorder(1, 0, 0, 0, ThemeUtils.getHeaderSeparatorColor()),
                new EmptyBorder(10, 20, 10, 20)
        ));

        JPanel leftBtns = new JPanel(new FlowLayout(FlowLayout.LEFT, 0, 0));
        leftBtns.setOpaque(false);

        testBtn = new JButton(I18nUtils.getString(I18nKeys.INDEX_DIALOG_BTN_TEST));
        testBtn.putClientProperty("JButton.buttonType", "toolBarButton");
        testBtn.setFocusable(false);
        testBtn.setCursor(Cursor.getPredefinedCursor(Cursor.HAND_CURSOR));
        testBtn.setFont(FontUtils.getUIFont(Font.PLAIN, 12.5f));
        leftBtns.add(testBtn);
        buttonPanel.add(leftBtns, BorderLayout.WEST);

        JPanel rightBtns = new JPanel(new FlowLayout(FlowLayout.RIGHT, 8, 0));
        rightBtns.setOpaque(false);

        cancelBtn = new JButton(I18nUtils.getString(I18nKeys.COMMON_CANCEL));
        cancelBtn.setFont(FontUtils.getUIFont(Font.PLAIN, 12.5f));
        cancelBtn.setFocusable(false);

        saveBtn = new JButton(I18nUtils.getString(I18nKeys.COMMON_OK));
        saveBtn.putClientProperty("JButton.buttonType", "default");
        saveBtn.setFont(FontUtils.getUIFont(Font.BOLD, 12.5f));
        saveBtn.setFocusable(false);

        rightBtns.add(cancelBtn);
        rightBtns.add(saveBtn);
        buttonPanel.add(rightBtns, BorderLayout.EAST);

        getContentPane().add(buttonPanel, BorderLayout.SOUTH);
    }

    /**
     * 运行时数据加载
     */
    private void initData(SessionConfig existingConfig, String defaultFolder) {
        for (String f : ProjectManager.getProjects()) {
            folderSelectBtn.addItem(f);
        }
        if (defaultFolder != null) {
            folderSelectBtn.setSelectedItem(defaultFolder);
        }

        if (titleLabel != null) {
            titleLabel.setText(getTitle());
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

        testBtn.addActionListener(e -> testConnection());

        cancelBtn.addActionListener(e -> dispose());

        saveBtn.addActionListener(e -> {
            if (saveSession(existingConfig)) {
                dispose();
            }
        });
    }

    /**
     * 测试 SSH 连接可用性
     */
    private void testConnection() {
        String host = hostField.getText().trim();
        if (host.isEmpty()) {
            JOptionPane.showMessageDialog(this,
                    I18nUtils.getString(I18nKeys.INDEX_DIALOG_ERR_HOST),
                    I18nUtils.getString(I18nKeys.COMMON_ERROR),
                    JOptionPane.ERROR_MESSAGE);
            hostField.requestFocusInWindow();
            return;
        }

        int port = 22;
        try {
            port = Integer.parseInt(portField.getText().trim());
        } catch (NumberFormatException e) {
            JOptionPane.showMessageDialog(this,
                    I18nUtils.getString(I18nKeys.INDEX_DIALOG_ERR_PORT),
                    I18nUtils.getString(I18nKeys.COMMON_ERROR),
                    JOptionPane.ERROR_MESSAGE);
            portField.requestFocusInWindow();
            return;
        }

        SessionConfig testConfig = new SessionConfig();
        testConfig.setHost(host);
        testConfig.setPort(port);
        testConfig.setUsername(usernameField.getText().trim());
        if (authTypeSelectBtn.getSelectedIndex() == 0) {
            testConfig.setPassword(new String(passwordField.getPassword()));
            testConfig.setPrivateKeyPath(null);
        } else {
            testConfig.setPrivateKeyPath(keyFilePathField.getText().trim());
            testConfig.setPassword(null);
        }

        testBtn.setEnabled(false);
        testBtn.setText(I18nUtils.getString(I18nKeys.INDEX_DIALOG_BTN_TESTING));

        AppExecutors.io().execute(() -> {
            SshService testService = new SshService();
            try {
                boolean ok = testService.connect(testConfig);
                testService.disconnect();
                SwingUtilities.invokeLater(() -> {
                    testBtn.setEnabled(true);
                    testBtn.setText(I18nUtils.getString(I18nKeys.INDEX_DIALOG_BTN_TEST));
                    if (ok) {
                        ToastUtils.showToast(NewSessionDialog.this, I18nUtils.getString(I18nKeys.INDEX_DIALOG_TEST_SUCCESS));
                    } else {
                        JOptionPane.showMessageDialog(NewSessionDialog.this,
                                I18nUtils.getString(I18nKeys.INDEX_DIALOG_TEST_FAILED),
                                I18nUtils.getString(I18nKeys.INDEX_DIALOG_BTN_TEST),
                                JOptionPane.ERROR_MESSAGE);
                    }
                });
            } catch (Exception ex) {
                SwingUtilities.invokeLater(() -> {
                    testBtn.setEnabled(true);
                    testBtn.setText(I18nUtils.getString(I18nKeys.INDEX_DIALOG_BTN_TEST));
                    String msg = ex.getMessage() != null ? ex.getMessage() : ex.toString();
                    JOptionPane.showMessageDialog(NewSessionDialog.this,
                            I18nUtils.getString(I18nKeys.INDEX_DIALOG_TEST_FAILED) + msg,
                            I18nUtils.getString(I18nKeys.INDEX_DIALOG_BTN_TEST),
                            JOptionPane.ERROR_MESSAGE);
                });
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

    public JLabel getTitleLabel() {
        return titleLabel;
    }

    public JButton getTestBtn() {
        return testBtn;
    }

    public JButton getCancelBtn() {
        return cancelBtn;
    }

    public JButton getSaveBtn() {
        return saveBtn;
    }

    public JButton getBrowseBtn() {
        return browseBtn;
    }

    public DropdownSelectButton<String> getFolderSelectBtn() {
        return folderSelectBtn;
    }

    public DropdownSelectButton<String> getAuthTypeSelectBtn() {
        return authTypeSelectBtn;
    }

    public JTextField getNameField() {
        return nameField;
    }

    public JTextField getHostField() {
        return hostField;
    }

    public JTextField getPortField() {
        return portField;
    }

    public JTextField getUsernameField() {
        return usernameField;
    }

    public JPasswordField getPasswordField() {
        return passwordField;
    }

    public JTextField getKeyFilePathField() {
        return keyFilePathField;
    }
}
