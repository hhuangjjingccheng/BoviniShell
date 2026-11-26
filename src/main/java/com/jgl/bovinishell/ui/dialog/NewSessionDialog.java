package com.jgl.bovinishell.ui.dialog;

import com.formdev.flatlaf.FlatClientProperties;
import com.jgl.bovinishell.config.AppConfig;
import com.jgl.bovinishell.config.AppConstants;
import com.jgl.bovinishell.config.AppIcons;
import com.jgl.bovinishell.config.I18nKeys;
import com.jgl.bovinishell.config.PortForwardRule;
import com.jgl.bovinishell.config.SessionConfig;
import com.jgl.bovinishell.core.AppContext;
import com.jgl.bovinishell.core.AppExecutors;
import com.jgl.bovinishell.core.EventBusManager;
import com.jgl.bovinishell.core.event.NewNotificationEvent;
import com.jgl.bovinishell.model.NotificationItem;
import com.jgl.bovinishell.model.domain.ValidationResult;
import com.jgl.bovinishell.repository.ConfigRepository;
import com.jgl.bovinishell.repository.ProjectRepository;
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
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.List;

/**
 * 新建/编辑会话对话框 (NewSessionDialog)
 * <p>
 * 完全适配 Eclipse WindowBuilder 可视化设计器。
 */
public class NewSessionDialog extends JDialog {
    private DialogTitleBarPanel titleBarPanel;
    private JLabel titleLabel;
    private DropdownSelectButton<String> protocolSelectBtn;
    private JLabel lblProtocol;
    private JTextField nameField;
    private DropdownSelectButton<String> folderSelectBtn;
    private JLabel lblHost;
    private JTextField hostField;
    private JLabel lblPort;
    private JTextField portField;
    private JLabel lblUser;
    private JTextField usernameField;
    private JLabel lblAuth;
    private DropdownSelectButton<String> authTypeSelectBtn;
    private JLabel lblCred;
    private JPasswordField passwordField;
    private JTextField keyFilePathField;
    private JButton browseBtn;
    private JPanel authCardPanel;
    private CardLayout authCardLayout;
    private JLabel lblWorkingDir;
    private JPanel workingDirPanel;
    private JTextField workingDirField;
    private JButton workingDirBrowseBtn;
    private JLabel lblJumpHost;
    private DropdownSelectButton<String> jumpHostSelectBtn;
    private final List<SessionConfig> jumpCandidateSessions = new ArrayList<>();
    private JLabel lblPortForward;
    private JButton portForwardBtn;
    private List<PortForwardRule> pendingPortForwardRules = new ArrayList<>();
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
        setSize(480, 510);
        setLocationRelativeTo(getOwner());
        WindowUtils.installEscapeCloseOperation(this);
        getContentPane().setLayout(new BorderLayout());

        Color cardBg = ThemeUtils.getCardBackgroundColor();
        getContentPane().setBackground(cardBg);

        // 统一顶层窗口样式：macOS 原生全窗口内容与透明标题栏集成，红绿灯 34px 严格垂直居中
        MacWindowUtils.applyDialogTrafficLights(this, DialogTitleBarPanel.DEFAULT_HEIGHT);
        getRootPane().putClientProperty(FlatClientProperties.TITLE_BAR_BACKGROUND, cardBg);

        // 顶部标题栏区域（采用统一 DialogTitleBarPanel 规范，消除不对称 padding）
        titleBarPanel = new DialogTitleBarPanel(this, getTitle());
        titleLabel = titleBarPanel.getTitleLabel();
        getContentPane().add(titleBarPanel, BorderLayout.NORTH);

        JPanel formPanel = new JPanel(new GridBagLayout());
        formPanel.setOpaque(false);
        formPanel.setBorder(new EmptyBorder(18, 20, 2, 20));
        getContentPane().add(formPanel, BorderLayout.CENTER);

        // 0. 连接协议
        GridBagConstraints gbc_lblProtocol = new GridBagConstraints();
        gbc_lblProtocol.insets = new Insets(4, 6, 4, 6);
        gbc_lblProtocol.gridx = 0;
        gbc_lblProtocol.gridy = 0;
        gbc_lblProtocol.anchor = GridBagConstraints.WEST;
        lblProtocol = new JLabel(I18nUtils.getString(I18nKeys.INDEX_DIALOG_LABEL_PROTOCOL));
        formPanel.add(lblProtocol, gbc_lblProtocol);

        GridBagConstraints gbc_protocolBox = new GridBagConstraints();
        gbc_protocolBox.insets = new Insets(4, 6, 4, 6);
        gbc_protocolBox.fill = GridBagConstraints.HORIZONTAL;
        gbc_protocolBox.weightx = 1.0;
        gbc_protocolBox.gridx = 1;
        gbc_protocolBox.gridy = 0;
        protocolSelectBtn = new DropdownSelectButton<>(new String[]{
                I18nUtils.getString(I18nKeys.INDEX_DIALOG_PROTOCOL_SSH),
                I18nUtils.getString(I18nKeys.INDEX_DIALOG_PROTOCOL_LOCAL),
                "Docker 容器直连",
                "Kubernetes Pod 直连"
        });
        protocolSelectBtn.setPopupDirection(DropdownSelectButton.PopupDirection.DOWN);
        protocolSelectBtn.applyInputFieldStyle();
        formPanel.add(protocolSelectBtn, gbc_protocolBox);

        // 1. 会话名称
        GridBagConstraints gbc_lblName = new GridBagConstraints();
        gbc_lblName.insets = new Insets(4, 6, 4, 6);
        gbc_lblName.gridx = 0;
        gbc_lblName.gridy = 1;
        gbc_lblName.anchor = GridBagConstraints.WEST;
        formPanel.add(new JLabel(I18nUtils.getString(I18nKeys.INDEX_DIALOG_LABEL_SESSION_NAME)), gbc_lblName);

        GridBagConstraints gbc_nameField = new GridBagConstraints();
        gbc_nameField.insets = new Insets(4, 6, 4, 6);
        gbc_nameField.fill = GridBagConstraints.HORIZONTAL;
        gbc_nameField.weightx = 1.0;
        gbc_nameField.gridx = 1;
        gbc_nameField.gridy = 1;
        nameField = new JTextField(15);
        formPanel.add(nameField, gbc_nameField);

        // 2. 所属分类
        GridBagConstraints gbc_lblFolder = new GridBagConstraints();
        gbc_lblFolder.insets = new Insets(4, 6, 4, 6);
        gbc_lblFolder.gridx = 0;
        gbc_lblFolder.gridy = 2;
        gbc_lblFolder.anchor = GridBagConstraints.WEST;
        formPanel.add(new JLabel(I18nUtils.getString(I18nKeys.INDEX_DIALOG_LABEL_CATEGORY)), gbc_lblFolder);

        GridBagConstraints gbc_folderComboBox = new GridBagConstraints();
        gbc_folderComboBox.insets = new Insets(4, 6, 4, 6);
        gbc_folderComboBox.fill = GridBagConstraints.HORIZONTAL;
        gbc_folderComboBox.weightx = 1.0;
        gbc_folderComboBox.gridx = 1;
        gbc_folderComboBox.gridy = 2;
        folderSelectBtn = new DropdownSelectButton<>();
        folderSelectBtn.setPopupDirection(DropdownSelectButton.PopupDirection.DOWN);
        folderSelectBtn.applyInputFieldStyle();
        formPanel.add(folderSelectBtn, gbc_folderComboBox);

        // 3. 初始工作目录 (本地终端)
        GridBagConstraints gbc_lblWorkingDir = new GridBagConstraints();
        gbc_lblWorkingDir.insets = new Insets(4, 6, 4, 6);
        gbc_lblWorkingDir.gridx = 0;
        gbc_lblWorkingDir.gridy = 3;
        gbc_lblWorkingDir.anchor = GridBagConstraints.WEST;
        lblWorkingDir = new JLabel(I18nUtils.getString(I18nKeys.INDEX_DIALOG_LABEL_WORKING_DIR));
        formPanel.add(lblWorkingDir, gbc_lblWorkingDir);

        GridBagConstraints gbc_workingDirPanel = new GridBagConstraints();
        gbc_workingDirPanel.insets = new Insets(4, 6, 4, 6);
        gbc_workingDirPanel.fill = GridBagConstraints.HORIZONTAL;
        gbc_workingDirPanel.weightx = 1.0;
        gbc_workingDirPanel.gridx = 1;
        gbc_workingDirPanel.gridy = 3;
        workingDirPanel = new JPanel(new BorderLayout(4, 0));
        workingDirPanel.setOpaque(false);
        workingDirField = new JTextField(System.getProperty("user.home"));
        workingDirBrowseBtn = new JButton(I18nUtils.getString(I18nKeys.INDEX_DIALOG_BTN_BROWSE));
        workingDirBrowseBtn.setIcon(AppIcons.FOLDER.get(AppIcons.SIZE_SMALL));
        workingDirBrowseBtn.putClientProperty("JButton.buttonType", "toolBarButton");
        workingDirBrowseBtn.setFocusable(false);
        workingDirBrowseBtn.setCursor(Cursor.getPredefinedCursor(Cursor.HAND_CURSOR));
        workingDirPanel.add(workingDirField, BorderLayout.CENTER);
        workingDirPanel.add(workingDirBrowseBtn, BorderLayout.EAST);
        formPanel.add(workingDirPanel, gbc_workingDirPanel);

        // 4. 主机地址
        GridBagConstraints gbc_lblHost = new GridBagConstraints();
        gbc_lblHost.insets = new Insets(4, 6, 4, 6);
        gbc_lblHost.gridx = 0;
        gbc_lblHost.gridy = 4;
        gbc_lblHost.anchor = GridBagConstraints.WEST;
        lblHost = new JLabel(I18nUtils.getString(I18nKeys.INDEX_DIALOG_LABEL_HOST));
        formPanel.add(lblHost, gbc_lblHost);

        GridBagConstraints gbc_hostField = new GridBagConstraints();
        gbc_hostField.insets = new Insets(4, 6, 4, 6);
        gbc_hostField.fill = GridBagConstraints.HORIZONTAL;
        gbc_hostField.weightx = 1.0;
        gbc_hostField.gridx = 1;
        gbc_hostField.gridy = 4;
        hostField = new JTextField(15);
        formPanel.add(hostField, gbc_hostField);

        // 5. 端口
        GridBagConstraints gbc_lblPort = new GridBagConstraints();
        gbc_lblPort.insets = new Insets(4, 6, 4, 6);
        gbc_lblPort.gridx = 0;
        gbc_lblPort.gridy = 5;
        gbc_lblPort.anchor = GridBagConstraints.WEST;
        lblPort = new JLabel(I18nUtils.getString(I18nKeys.INDEX_DIALOG_LABEL_PORT));
        formPanel.add(lblPort, gbc_lblPort);

        GridBagConstraints gbc_portField = new GridBagConstraints();
        gbc_portField.insets = new Insets(4, 6, 4, 6);
        gbc_portField.fill = GridBagConstraints.HORIZONTAL;
        gbc_portField.weightx = 1.0;
        gbc_portField.gridx = 1;
        gbc_portField.gridy = 5;
        ConfigRepository configRepo = AppContext.getService(ConfigRepository.class);
        AppConfig appConfig = configRepo != null ? configRepo.loadConfig() : null;
        int defPort = appConfig != null && appConfig.getDefaultPort() > 0 ? appConfig.getDefaultPort() : AppConstants.DEFAULT_SSH_PORT;
        portField = new JTextField(String.valueOf(defPort), 6);
        formPanel.add(portField, gbc_portField);

        // 6. 用户名
        GridBagConstraints gbc_lblUser = new GridBagConstraints();
        gbc_lblUser.insets = new Insets(4, 6, 4, 6);
        gbc_lblUser.gridx = 0;
        gbc_lblUser.gridy = 6;
        gbc_lblUser.anchor = GridBagConstraints.WEST;
        lblUser = new JLabel(I18nUtils.getString(I18nKeys.INDEX_DIALOG_LABEL_USERNAME));
        formPanel.add(lblUser, gbc_lblUser);

        GridBagConstraints gbc_usernameField = new GridBagConstraints();
        gbc_usernameField.insets = new Insets(4, 6, 4, 6);
        gbc_usernameField.fill = GridBagConstraints.HORIZONTAL;
        gbc_usernameField.weightx = 1.0;
        gbc_usernameField.gridx = 1;
        gbc_usernameField.gridy = 6;
        usernameField = new JTextField("root", 15);
        formPanel.add(usernameField, gbc_usernameField);

        // 7. 认证方式
        GridBagConstraints gbc_lblAuth = new GridBagConstraints();
        gbc_lblAuth.insets = new Insets(4, 6, 4, 6);
        gbc_lblAuth.gridx = 0;
        gbc_lblAuth.gridy = 7;
        gbc_lblAuth.anchor = GridBagConstraints.WEST;
        lblAuth = new JLabel(I18nUtils.getString(I18nKeys.INDEX_DIALOG_LABEL_AUTH_METHOD));
        formPanel.add(lblAuth, gbc_lblAuth);

        GridBagConstraints gbc_authTypeComboBox = new GridBagConstraints();
        gbc_authTypeComboBox.insets = new Insets(4, 6, 4, 6);
        gbc_authTypeComboBox.fill = GridBagConstraints.HORIZONTAL;
        gbc_authTypeComboBox.weightx = 1.0;
        gbc_authTypeComboBox.gridx = 1;
        gbc_authTypeComboBox.gridy = 7;
        authTypeSelectBtn = new DropdownSelectButton<>(new String[]{
                I18nUtils.getString(I18nKeys.INDEX_DIALOG_AUTH_PASSWORD),
                I18nUtils.getString(I18nKeys.INDEX_DIALOG_AUTH_PUBLIC_KEY)
        });
        authTypeSelectBtn.setPopupDirection(DropdownSelectButton.PopupDirection.DOWN);
        authTypeSelectBtn.applyInputFieldStyle();
        formPanel.add(authTypeSelectBtn, gbc_authTypeComboBox);

        // 8. 认证卡片布局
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
        gbc_lblCred.gridy = 8;
        gbc_lblCred.anchor = GridBagConstraints.WEST;
        lblCred = new JLabel(I18nUtils.getString(I18nKeys.INDEX_DIALOG_LABEL_PASSWORD));
        formPanel.add(lblCred, gbc_lblCred);

        GridBagConstraints gbc_authCardPanel = new GridBagConstraints();
        gbc_authCardPanel.insets = new Insets(4, 6, 4, 6);
        gbc_authCardPanel.fill = GridBagConstraints.HORIZONTAL;
        gbc_authCardPanel.weightx = 1.0;
        gbc_authCardPanel.gridx = 1;
        gbc_authCardPanel.gridy = 8;
        formPanel.add(authCardPanel, gbc_authCardPanel);

        // 9. 跳板机 (ProxyJump)
        GridBagConstraints gbc_lblJumpHost = new GridBagConstraints();
        gbc_lblJumpHost.insets = new Insets(4, 6, 4, 6);
        gbc_lblJumpHost.gridx = 0;
        gbc_lblJumpHost.gridy = 9;
        gbc_lblJumpHost.anchor = GridBagConstraints.WEST;
        lblJumpHost = new JLabel(I18nUtils.getString(I18nKeys.INDEX_DIALOG_LABEL_JUMP_HOST));
        formPanel.add(lblJumpHost, gbc_lblJumpHost);

        GridBagConstraints gbc_jumpHostBox = new GridBagConstraints();
        gbc_jumpHostBox.insets = new Insets(4, 6, 4, 6);
        gbc_jumpHostBox.fill = GridBagConstraints.HORIZONTAL;
        gbc_jumpHostBox.weightx = 1.0;
        gbc_jumpHostBox.gridx = 1;
        gbc_jumpHostBox.gridy = 9;
        jumpHostSelectBtn = new DropdownSelectButton<>();
        jumpHostSelectBtn.setPopupDirection(DropdownSelectButton.PopupDirection.DOWN);
        jumpHostSelectBtn.applyInputFieldStyle();
        formPanel.add(jumpHostSelectBtn, gbc_jumpHostBox);

        // 10. SSH 端口转发隧道 (-L / -R / -D)
        GridBagConstraints gbc_lblPortForward = new GridBagConstraints();
        gbc_lblPortForward.insets = new Insets(4, 6, 4, 6);
        gbc_lblPortForward.gridx = 0;
        gbc_lblPortForward.gridy = 10;
        gbc_lblPortForward.anchor = GridBagConstraints.WEST;
        lblPortForward = new JLabel(I18nUtils.getString(I18nKeys.INDEX_DIALOG_LABEL_PORT_FORWARD));
        formPanel.add(lblPortForward, gbc_lblPortForward);

        GridBagConstraints gbc_portForwardBtn = new GridBagConstraints();
        gbc_portForwardBtn.insets = new Insets(4, 6, 4, 6);
        gbc_portForwardBtn.fill = GridBagConstraints.HORIZONTAL;
        gbc_portForwardBtn.weightx = 1.0;
        gbc_portForwardBtn.gridx = 1;
        gbc_portForwardBtn.gridy = 10;
        portForwardBtn = new JButton(I18nUtils.getString(I18nKeys.INDEX_DIALOG_BTN_PORT_FORWARD, 0));
        portForwardBtn.setFont(FontUtils.getUIFont(Font.PLAIN, 12.5f));
        portForwardBtn.setFocusable(false);
        portForwardBtn.setCursor(Cursor.getPredefinedCursor(Cursor.HAND_CURSOR));
        formPanel.add(portForwardBtn, gbc_portForwardBtn);

        // 11. 底部弹性占位，确保表单所有行紧贴顶部排列，消除顶部多余留白
        GridBagConstraints gbc_spacer = new GridBagConstraints();
        gbc_spacer.gridx = 0;
        gbc_spacer.gridy = 11;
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
        DialogWallpaperSupport.install(this);
    }

    /**
     * 运行时数据加载
     */
    private void initData(SessionConfig existingConfig, String defaultFolder) {
        ProjectRepository projectRepo = AppContext.getService(ProjectRepository.class);
        List<String> projects = projectRepo != null ? projectRepo.findAll() : List.of(AppConstants.DEFAULT_FOLDER);
        for (String f : projects) {
            folderSelectBtn.addItem(f);
        }
        if (defaultFolder != null) {
            folderSelectBtn.setSelectedItem(defaultFolder);
        }

        if (titleLabel != null) {
            titleLabel.setText(getTitle());
        }

        // 加载可选跳板机列表（排除当前自身与本地终端）
        jumpCandidateSessions.clear();
        jumpHostSelectBtn.addItem(I18nUtils.getString(I18nKeys.INDEX_DIALOG_JUMP_NONE));
        SessionRepository repo = AppContext.getService(SessionRepository.class);
        List<SessionConfig> allSessions = repo != null ? repo.findAll() : List.of();
        String selfId = existingConfig != null ? existingConfig.getId() : null;
        int selectedJumpIndex = 0;
        String currentJumpId = existingConfig != null ? existingConfig.getJumpSessionId() : null;
        if (allSessions != null) {
            for (SessionConfig sc : allSessions) {
                if (sc != null && sc.isSsh() && (selfId == null || !selfId.equals(sc.getId()))) {
                    jumpCandidateSessions.add(sc);
                    String label = sc.getDisplayName() + " (" + sc.getHost() + ":" + sc.getEffectivePort() + ")";
                    jumpHostSelectBtn.addItem(label);
                    if (currentJumpId != null && currentJumpId.equals(sc.getId())) {
                        selectedJumpIndex = jumpCandidateSessions.size();
                    }
                }
            }
        }
        jumpHostSelectBtn.setSelectedIndex(selectedJumpIndex);

        pendingPortForwardRules.clear();
        if (existingConfig != null && existingConfig.getPortForwardRules() != null) {
            for (PortForwardRule r : existingConfig.getPortForwardRules()) {
                if (r != null) {
                    pendingPortForwardRules.add(r.copy());
                }
            }
        }
        updatePortForwardBtnText();

        saveBtn.setText(existingConfig == null ?
                I18nUtils.getString(I18nKeys.INDEX_DIALOG_BTN_SAVE) :
                I18nUtils.getString(I18nKeys.COMMON_SAVE));

        if (existingConfig != null) {
            nameField.setText(existingConfig.getName());
            if (existingConfig.getFolderName() != null) {
                folderSelectBtn.setSelectedItem(existingConfig.getFolderName());
            }
            if (existingConfig.isDocker()) {
                protocolSelectBtn.setSelectedIndex(2);
                hostField.setText(existingConfig.getContainerId());
                usernameField.setText(existingConfig.getUsername());
            } else if (existingConfig.isK8s()) {
                protocolSelectBtn.setSelectedIndex(3);
                hostField.setText(existingConfig.getK8sPodName());
                portField.setText(existingConfig.getK8sNamespace());
                usernameField.setText(existingConfig.getContainerId());
            } else if (existingConfig.isLocal()) {
                protocolSelectBtn.setSelectedIndex(1);
                workingDirField.setText(existingConfig.getWorkingDirectory() != null && !existingConfig.getWorkingDirectory().isBlank()
                        ? existingConfig.getWorkingDirectory() : System.getProperty("user.home"));
            } else {
                protocolSelectBtn.setSelectedIndex(0);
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
        } else {
            protocolSelectBtn.setSelectedIndex(0);
            workingDirField.setText(System.getProperty("user.home"));
        }
        updateProtocolVisibility();
    }

    private void updatePortForwardBtnText() {
        if (portForwardBtn != null) {
            portForwardBtn.setText(I18nUtils.getString(I18nKeys.INDEX_DIALOG_BTN_PORT_FORWARD, pendingPortForwardRules.size()));
        }
    }

    private String getSelectedJumpSessionId() {
        if (jumpHostSelectBtn == null) {
            return null;
        }
        int idx = jumpHostSelectBtn.getSelectedIndex();
        if (idx > 0 && idx - 1 < jumpCandidateSessions.size()) {
            return jumpCandidateSessions.get(idx - 1).getId();
        }
        return null;
    }

    private void updateProtocolVisibility() {
        int idx = protocolSelectBtn != null ? protocolSelectBtn.getSelectedIndex() : 0;
        boolean isSsh = idx == 0;
        boolean isLocal = idx == 1;
        boolean isDocker = idx == 2;
        boolean isK8s = idx == 3;

        if (lblWorkingDir != null) lblWorkingDir.setVisible(isLocal);
        if (workingDirPanel != null) workingDirPanel.setVisible(isLocal);

        if (lblHost != null) {
            lblHost.setVisible(!isLocal);
            if (isDocker) {
                lblHost.setText("容器名称/ID:");
            } else if (isK8s) {
                lblHost.setText("Pod 名称:");
            } else {
                lblHost.setText(I18nUtils.getString(I18nKeys.INDEX_DIALOG_LABEL_HOST));
            }
        }
        if (hostField != null) hostField.setVisible(!isLocal);

        if (lblPort != null) {
            lblPort.setVisible(isSsh || isK8s);
            if (isK8s) {
                lblPort.setText("命名空间:");
            } else {
                lblPort.setText(I18nUtils.getString(I18nKeys.INDEX_DIALOG_LABEL_PORT));
            }
        }
        if (portField != null) {
            portField.setVisible(isSsh || isK8s);
            if (isK8s && (portField.getText().isBlank() || "22".equals(portField.getText().trim()))) {
                portField.setText("default");
            } else if (isSsh && "default".equals(portField.getText().trim())) {
                portField.setText("22");
            }
        }

        if (lblUser != null) {
            lblUser.setVisible(!isLocal);
            if (isDocker) {
                lblUser.setText("执行用户 (可选):");
            } else if (isK8s) {
                lblUser.setText("容器名 (可选):");
            } else {
                lblUser.setText(I18nUtils.getString(I18nKeys.INDEX_DIALOG_LABEL_USERNAME));
            }
        }
        if (usernameField != null) usernameField.setVisible(!isLocal);

        if (lblAuth != null) lblAuth.setVisible(isSsh);
        if (authTypeSelectBtn != null) authTypeSelectBtn.setVisible(isSsh);
        if (lblCred != null) lblCred.setVisible(isSsh);
        if (authCardPanel != null) authCardPanel.setVisible(isSsh);
        if (lblJumpHost != null) lblJumpHost.setVisible(isSsh);
        if (jumpHostSelectBtn != null) jumpHostSelectBtn.setVisible(isSsh);
        if (lblPortForward != null) lblPortForward.setVisible(isSsh);
        if (portForwardBtn != null) portForwardBtn.setVisible(isSsh);
        if (testBtn != null) testBtn.setVisible(isSsh);

        if (nameField != null) {
            String currentName = nameField.getText().trim();
            boolean isAutoDefaultName = currentName.isEmpty()
                    || "Local Terminal".equals(currentName)
                    || "Docker Container".equals(currentName)
                    || "Kubernetes Pod".equals(currentName);
            if (isAutoDefaultName) {
                if (isLocal) nameField.setText("Local Terminal");
                else if (isDocker) nameField.setText("Docker Container");
                else if (isK8s) nameField.setText("Kubernetes Pod");
                else if (isSsh) nameField.setText("");
            }
        }
        getContentPane().revalidate();
        getContentPane().repaint();
        if (getRootPane() != null) {
            getRootPane().revalidate();
            getRootPane().repaint();
        }
    }

    /**
     * 运行时事件绑定
     */
    private void initEvents(SessionConfig existingConfig) {
        protocolSelectBtn.addActionListener(e -> updateProtocolVisibility());

        workingDirBrowseBtn.addActionListener(e -> {
            JFileChooser chooser = new JFileChooser(workingDirField.getText().trim());
            chooser.setFileSelectionMode(JFileChooser.DIRECTORIES_ONLY);
            if (chooser.showOpenDialog(this) == JFileChooser.APPROVE_OPTION) {
                workingDirField.setText(chooser.getSelectedFile().getAbsolutePath());
            }
        });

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
            authCardPanel.revalidate();
            authCardPanel.repaint();
        });

        portForwardBtn.addActionListener(e -> {
            List<PortForwardRule> updated = PortForwardDialog.showConfigDialog(this, pendingPortForwardRules);
            if (updated != null) {
                pendingPortForwardRules = updated;
                updatePortForwardBtnText();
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
        testConfig.setName(nameField.getText().trim());
        testConfig.setHost(host);
        testConfig.setPort(port);
        testConfig.setUsername(usernameField.getText().trim());
        testConfig.setJumpSessionId(getSelectedJumpSessionId());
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
                        postTestConnectionNotification(testConfig, true, null);
                        ToastUtils.showToast(NewSessionDialog.this, I18nUtils.getString(I18nKeys.INDEX_DIALOG_TEST_SUCCESS));
                    } else {
                        postTestConnectionNotification(testConfig, false, null);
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
                    postTestConnectionNotification(testConfig, false, msg);
                    JOptionPane.showMessageDialog(NewSessionDialog.this,
                            I18nUtils.getString(I18nKeys.INDEX_DIALOG_TEST_FAILED) + msg,
                            I18nUtils.getString(I18nKeys.INDEX_DIALOG_BTN_TEST),
                            JOptionPane.ERROR_MESSAGE);
                });
            }
        });
    }

    private static final DateTimeFormatter NOTIFICATION_TIME_FMT = DateTimeFormatter.ofPattern("yyyy/M/d HH:mm");

    /**
     * 将测试连接结果同步派发至右侧通知面板与通知徽标。
     */
    public static void postTestConnectionNotification(SessionConfig config, boolean success, String errorDetail) {
        String host = config != null && config.getHost() != null ? config.getHost().trim() : "";
        int port = config != null && config.getPort() > 0 ? config.getPort() : AppConstants.DEFAULT_SSH_PORT;
        String user = config != null && config.getUsername() != null ? config.getUsername().trim() : "";
        String name = config != null && config.getName() != null ? config.getName().trim() : "";
        String endpoint = (user.isEmpty() ? "" : user + "@") + host + ":" + port;
        String target = (!name.isEmpty() && !name.equals(host)) ? name + " (" + endpoint + ")" : endpoint;

        String testLabel = I18nUtils.getString(I18nKeys.INDEX_DIALOG_BTN_TEST);
        String title;
        String subtitle;
        NotificationItem.NotificationType type;
        if (success) {
            title = testLabel + " · " + I18nUtils.getString(I18nKeys.INDEX_DIALOG_TEST_SUCCESS);
            subtitle = target;
            type = NotificationItem.NotificationType.SUCCESS;
        } else {
            title = testLabel + " · " + target;
            String failPrefix = I18nUtils.getString(I18nKeys.INDEX_DIALOG_TEST_FAILED);
            subtitle = (errorDetail != null && !errorDetail.isBlank())
                    ? failPrefix + errorDetail.trim()
                    : failPrefix.replaceAll("[:：\\s]+$", "");
            type = NotificationItem.NotificationType.ERROR;
        }

        NotificationItem item = new NotificationItem(
                title,
                subtitle,
                LocalDateTime.now().format(NOTIFICATION_TIME_FMT),
                null,
                null,
                type
        ).withSuppressExceptionDialog(!success);
        EventBusManager.post(new NewNotificationEvent(item));
    }

    public static SessionConfig showDialog(Window owner, SessionConfig existingConfig, String defaultFolder) {
        NewSessionDialog dialog = new NewSessionDialog(owner, existingConfig, defaultFolder);
        dialog.setVisible(true);
        return dialog.resultConfig;
    }

    private boolean saveSession(SessionConfig existingConfig) {
        int idx = protocolSelectBtn != null ? protocolSelectBtn.getSelectedIndex() : 0;
        boolean isSsh = idx == 0;
        boolean isLocal = idx == 1;
        boolean isDocker = idx == 2;
        boolean isK8s = idx == 3;
        String name = nameField.getText().trim();
        String folder = folderSelectBtn.getSelectedItem();

        SessionConfig config = existingConfig != null ? existingConfig : new SessionConfig();
        config.setName(name.isEmpty() ? (isLocal ? "Local Terminal" : (isDocker ? "Docker Container" : (isK8s ? "Kubernetes Pod" : "Unnamed Session"))) : name);
        config.setFolderName(folder);

        if (isLocal) {
            config.setProtocol(SessionConfig.PROTOCOL_LOCAL);
            String workDir = workingDirField.getText().trim();
            config.setWorkingDirectory(workDir.isEmpty() ? System.getProperty("user.home") : workDir);
            config.setHost(null);
            config.setPort(0);
            config.setUsername(null);
            config.setPassword(null);
            config.setPrivateKeyPath(null);
            config.setJumpSessionId(null);
            config.setPortForwardRules(null);
        } else if (isDocker) {
            String container = hostField.getText().trim();
            if (container.isEmpty()) {
                JOptionPane.showMessageDialog(this, "请输入目标 Docker 容器名称或 ID", I18nUtils.getString(I18nKeys.COMMON_ERROR), JOptionPane.ERROR_MESSAGE);
                return false;
            }
            config.setProtocol(SessionConfig.PROTOCOL_DOCKER);
            config.setContainerId(container);
            config.setHost(container);
            config.setPort(0);
            config.setUsername(usernameField.getText().trim());
            config.setPassword(null);
            config.setPrivateKeyPath(null);
            config.setJumpSessionId(null);
            config.setPortForwardRules(null);
        } else if (isK8s) {
            String pod = hostField.getText().trim();
            if (pod.isEmpty()) {
                JOptionPane.showMessageDialog(this, "请输入目标 Kubernetes Pod 名称", I18nUtils.getString(I18nKeys.COMMON_ERROR), JOptionPane.ERROR_MESSAGE);
                return false;
            }
            config.setProtocol(SessionConfig.PROTOCOL_K8S);
            config.setK8sPodName(pod);
            String ns = portField.getText().trim();
            config.setK8sNamespace(ns.isEmpty() ? "default" : ns);
            config.setContainerId(usernameField.getText().trim());
            config.setHost(pod);
            config.setPort(0);
            config.setPassword(null);
            config.setPrivateKeyPath(null);
            config.setJumpSessionId(null);
            config.setPortForwardRules(null);
        } else {
            String host = hostField.getText().trim();
            if (host.isEmpty()) {
                JOptionPane.showMessageDialog(this, I18nUtils.getString(I18nKeys.INDEX_DIALOG_ERR_HOST), I18nUtils.getString(I18nKeys.COMMON_ERROR), JOptionPane.ERROR_MESSAGE);
                return false;
            }
            int port = 22;
            try {
                port = Integer.parseInt(portField.getText().trim());
            } catch (NumberFormatException e) {
                JOptionPane.showMessageDialog(this, I18nUtils.getString(I18nKeys.INDEX_DIALOG_ERR_PORT), I18nUtils.getString(I18nKeys.COMMON_ERROR), JOptionPane.ERROR_MESSAGE);
                return false;
            }
            config.setProtocol(SessionConfig.PROTOCOL_SSH);
            config.setHost(host);
            config.setPort(port);
            config.setUsername(usernameField.getText().trim());
            config.setJumpSessionId(getSelectedJumpSessionId());
            config.setPortForwardRules(pendingPortForwardRules);
            if (authTypeSelectBtn.getSelectedIndex() == 0) {
                config.setPassword(new String(passwordField.getPassword()));
                config.setPrivateKeyPath(null);
            } else {
                config.setPrivateKeyPath(keyFilePathField.getText().trim());
                config.setPassword(null);
            }
        }

        ValidationResult validation = config.validate();
        if (!validation.isValid()) {
            JOptionPane.showMessageDialog(this, validation.getFirstError(), I18nUtils.getString(I18nKeys.COMMON_ERROR), JOptionPane.ERROR_MESSAGE);
            return false;
        }

        SessionRepository repo = AppContext.getService(SessionRepository.class);
        if (repo != null) {
            repo.save(config);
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

    public DropdownSelectButton<String> getProtocolSelectBtn() {
        return protocolSelectBtn;
    }

    public DropdownSelectButton<String> getJumpHostSelectBtn() {
        return jumpHostSelectBtn;
    }

    public JButton getPortForwardBtn() {
        return portForwardBtn;
    }

    public JTextField getWorkingDirField() {
        return workingDirField;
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

    public DialogTitleBarPanel getTitleBarPanel() {
        return titleBarPanel;
    }
}
