package com.jgl.bovinishell.ui.dialog;

import com.formdev.flatlaf.FlatClientProperties;
import com.jgl.bovinishell.config.AppConfig;
import com.jgl.bovinishell.config.AppConstants;
import com.jgl.bovinishell.config.AppIcons;
import com.jgl.bovinishell.config.I18nKeys;
import com.jgl.bovinishell.config.KeyConfig;
import com.jgl.bovinishell.config.PortForwardRule;
import com.jgl.bovinishell.config.SessionConfig;
import com.jgl.bovinishell.connection.impl.LocalConnectionProvider;
import com.jgl.bovinishell.core.AppContext;
import com.jgl.bovinishell.core.AppExecutors;
import com.jgl.bovinishell.core.EventBusManager;
import com.jgl.bovinishell.core.event.NewNotificationEvent;
import com.jgl.bovinishell.model.NotificationItem;
import com.jgl.bovinishell.model.domain.ValidationResult;
import com.jgl.bovinishell.remotedesktop.SshTunnelEndpointResolver;
import com.jgl.bovinishell.remotedesktop.SshTunnelEndpointResolver.ResolvedEndpoint;
import com.jgl.bovinishell.remotedesktop.vnc.RfbVncClient;
import com.jgl.bovinishell.repository.ConfigRepository;
import com.jgl.bovinishell.repository.KeyRepository;
import com.jgl.bovinishell.repository.ProjectRepository;
import com.jgl.bovinishell.repository.SessionRepository;
import com.jgl.bovinishell.serial.SerialLineConfig;
import com.jgl.bovinishell.serial.SerialPortChannel;
import com.jgl.bovinishell.serial.SerialPortDescriptor;
import com.jgl.bovinishell.serial.SerialPortDiscoveryService;
import com.jgl.bovinishell.ssh.SshService;
import com.jgl.bovinishell.ui.components.DropdownSelectButton;
import com.jgl.bovinishell.ui.components.RoundedCardPanel;
import com.jgl.bovinishell.utils.FontUtils;
import com.jgl.bovinishell.utils.I18nUtils;
import com.jgl.bovinishell.utils.MacWindowUtils;
import com.jgl.bovinishell.utils.NativeFileChooser;
import com.jgl.bovinishell.utils.PasswordCrypto;
import com.jgl.bovinishell.utils.PopupMenuUtils;
import com.jgl.bovinishell.utils.ScrollBarUtils;
import com.jgl.bovinishell.utils.ThemeUtils;
import com.jgl.bovinishell.utils.ToastUtils;
import com.jgl.bovinishell.utils.WindowUtils;

import javax.swing.*;
import javax.swing.border.EmptyBorder;
import java.awt.*;
import java.beans.Beans;
import java.io.File;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.InetSocketAddress;
import java.net.Socket;
import java.nio.charset.StandardCharsets;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.TimeUnit;

/**
 * 新建/编辑会话对话框 (NewSessionDialog)
 * <p>
 * 完全适配 Eclipse WindowBuilder 可视化设计器。
 */
public class NewSessionDialog extends JDialog {
    private DialogTitleBarPanel titleBarPanel;
    private JLabel titleLabel;
    private JScrollPane formScrollPane;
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
    private JButton passwordRevealBtn;
    private char passwordDefaultEchoChar;
    private JTextField keyFilePathField;
    private JButton browseBtn;
    private JLabel lblKeyPassphrase;
    private JPasswordField keyPassphraseField;
    private JButton keyPassphraseRevealBtn;
    private char keyPassphraseDefaultEchoChar;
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

    // Serial / COM 专属表单控件
    private JLabel lblSerialPort;
    private JPanel serialPortPanel;
    private JTextField serialPortField;
    private DropdownSelectButton<String> serialPortPickBtn;
    private JButton serialRefreshBtn;
    private final List<SerialPortDescriptor> discoveredSerialPorts = new ArrayList<>();
    private JLabel lblSerialPreset;
    private DropdownSelectButton<String> serialPresetSelectBtn;
    private JLabel lblSerialBaud;
    private DropdownSelectButton<Integer> serialBaudSelectBtn;
    private JLabel lblSerialFraming;
    private DropdownSelectButton<String> serialFramingSelectBtn;
    private JLabel lblSerialFlow;
    private DropdownSelectButton<String> serialFlowSelectBtn;
    private JLabel lblSerialPacing;
    private JSpinner serialLineDelaySpinner;

    // VNC / RDP 远程桌面专属表单控件
    private JLabel lblDesktopColorDepth;
    private DropdownSelectButton<String> desktopColorDepthSelectBtn;
    private JLabel lblDesktopResolution;
    private DropdownSelectButton<String> desktopResolutionSelectBtn;
    private JLabel lblRdpDomain;
    private JTextField rdpDomainField;
    private JLabel lblCompanionSsh;
    private DropdownSelectButton<String> companionSshSelectBtn;
    private JLabel lblCompanionSshPort;
    private JTextField companionSshPortField;
    private JLabel lblRdpSharedDrive;
    private JCheckBox rdpSharedDriveCheckBox;
    private RoundedCardPanel rdpClientHintPanel;
    private JTextArea rdpClientHintArea;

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
        formPanel.setBorder(new EmptyBorder(16, 20, 14, 20));

        // 参考 SettingsDialog：外包 ScrollableFormWrapper (BorderLayout.NORTH) 与贴边无框 IDEA 滚动条，
        // 确保表单内容超出窗口高度时（如 RDP / 串口）顶部不被挤压且右侧贴边平滑滚动
        ScrollableFormWrapper scrollWrapper = new ScrollableFormWrapper(new BorderLayout());
        scrollWrapper.setOpaque(false);
        scrollWrapper.add(formPanel, BorderLayout.NORTH);

        formScrollPane = new JScrollPane(scrollWrapper);
        formScrollPane.setBorder(null);
        formScrollPane.setOpaque(false);
        formScrollPane.getViewport().setOpaque(false);
        formScrollPane.getViewport().setScrollMode(JViewport.SIMPLE_SCROLL_MODE);
        formScrollPane.setHorizontalScrollBarPolicy(ScrollPaneConstants.HORIZONTAL_SCROLLBAR_NEVER);
        formScrollPane.setVerticalScrollBarPolicy(ScrollPaneConstants.VERTICAL_SCROLLBAR_AS_NEEDED);
        ScrollBarUtils.applyIdeaScrollBar(formScrollPane);
        getContentPane().add(formScrollPane, BorderLayout.CENTER);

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
                "Kubernetes Pod 直连",
                I18nUtils.getString(I18nKeys.INDEX_DIALOG_PROTOCOL_SERIAL),
                I18nUtils.getString(I18nKeys.INDEX_DIALOG_PROTOCOL_VNC),
                I18nUtils.getString(I18nKeys.INDEX_DIALOG_PROTOCOL_RDP)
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
        passwordDefaultEchoChar = passwordField.getEchoChar() != (char) 0
                ? passwordField.getEchoChar()
                : '\u2022';
        passwordRevealBtn = new JButton(AppIcons.EYE_CLOSE.get(
                AppIcons.SIZE_SMALL, UIManager.getColor("Label.disabledForeground")));
        passwordRevealBtn.putClientProperty("JButton.buttonType", "toolBarButton");
        passwordRevealBtn.putClientProperty(FlatClientProperties.STYLE, "toolbar.margin: 0,4,0,4; toolbar.spacingInsets: 2,2,2,7; arc: 4;");
        passwordRevealBtn.setFocusable(false);
        passwordRevealBtn.setCursor(Cursor.getPredefinedCursor(Cursor.HAND_CURSOR));
        passwordRevealBtn.setToolTipText(I18nUtils.getString(I18nKeys.INDEX_DIALOG_PASSWORD_SHOW));
        passwordRevealBtn.addActionListener(e -> togglePasswordVisibility());
        passwordField.putClientProperty(FlatClientProperties.TEXT_FIELD_TRAILING_COMPONENT, passwordRevealBtn);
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

        // 8.5 私钥口令（Passphrase，仅 SSH + 私钥文件模式显示，可选）
        GridBagConstraints gbc_lblKeyPassphrase = new GridBagConstraints();
        gbc_lblKeyPassphrase.insets = new Insets(4, 6, 4, 6);
        gbc_lblKeyPassphrase.gridx = 0;
        gbc_lblKeyPassphrase.gridy = 9;
        gbc_lblKeyPassphrase.anchor = GridBagConstraints.WEST;
        lblKeyPassphrase = new JLabel(I18nUtils.getString(I18nKeys.INDEX_DIALOG_LABEL_KEY_PASSPHRASE));
        formPanel.add(lblKeyPassphrase, gbc_lblKeyPassphrase);

        GridBagConstraints gbc_keyPassphraseField = new GridBagConstraints();
        gbc_keyPassphraseField.insets = new Insets(4, 6, 4, 6);
        gbc_keyPassphraseField.fill = GridBagConstraints.HORIZONTAL;
        gbc_keyPassphraseField.weightx = 1.0;
        gbc_keyPassphraseField.gridx = 1;
        gbc_keyPassphraseField.gridy = 9;
        keyPassphraseField = new JPasswordField();
        keyPassphraseField.putClientProperty(FlatClientProperties.PLACEHOLDER_TEXT,
                I18nUtils.getString(I18nKeys.INDEX_DIALOG_KEY_PASSPHRASE_PLACEHOLDER));
        keyPassphraseDefaultEchoChar = keyPassphraseField.getEchoChar() != (char) 0
                ? keyPassphraseField.getEchoChar()
                : '\u2022';
        keyPassphraseRevealBtn = new JButton(AppIcons.EYE_CLOSE.get(
                AppIcons.SIZE_SMALL, UIManager.getColor("Label.disabledForeground")));
        keyPassphraseRevealBtn.putClientProperty("JButton.buttonType", "toolBarButton");
        keyPassphraseRevealBtn.putClientProperty(FlatClientProperties.STYLE, "toolbar.margin: 0,4,0,4; toolbar.spacingInsets: 2,2,2,7; arc: 4;");
        keyPassphraseRevealBtn.setFocusable(false);
        keyPassphraseRevealBtn.setCursor(Cursor.getPredefinedCursor(Cursor.HAND_CURSOR));
        keyPassphraseRevealBtn.setToolTipText(I18nUtils.getString(I18nKeys.INDEX_DIALOG_PASSWORD_SHOW));
        keyPassphraseRevealBtn.addActionListener(e -> toggleKeyPassphraseVisibility());
        keyPassphraseField.putClientProperty(FlatClientProperties.TEXT_FIELD_TRAILING_COMPONENT, keyPassphraseRevealBtn);
        formPanel.add(keyPassphraseField, gbc_keyPassphraseField);

        // 9. 跳板机 (ProxyJump)
        GridBagConstraints gbc_lblJumpHost = new GridBagConstraints();
        gbc_lblJumpHost.insets = new Insets(4, 6, 4, 6);
        gbc_lblJumpHost.gridx = 0;
        gbc_lblJumpHost.gridy = 10;
        gbc_lblJumpHost.anchor = GridBagConstraints.WEST;
        lblJumpHost = new JLabel(I18nUtils.getString(I18nKeys.INDEX_DIALOG_LABEL_JUMP_HOST));
        formPanel.add(lblJumpHost, gbc_lblJumpHost);

        GridBagConstraints gbc_jumpHostBox = new GridBagConstraints();
        gbc_jumpHostBox.insets = new Insets(4, 6, 4, 6);
        gbc_jumpHostBox.fill = GridBagConstraints.HORIZONTAL;
        gbc_jumpHostBox.weightx = 1.0;
        gbc_jumpHostBox.gridx = 1;
        gbc_jumpHostBox.gridy = 10;
        jumpHostSelectBtn = new DropdownSelectButton<>();
        jumpHostSelectBtn.setPopupDirection(DropdownSelectButton.PopupDirection.DOWN);
        jumpHostSelectBtn.applyInputFieldStyle();
        formPanel.add(jumpHostSelectBtn, gbc_jumpHostBox);

        // 10. SSH 端口转发隧道 (-L / -R / -D)
        GridBagConstraints gbc_lblPortForward = new GridBagConstraints();
        gbc_lblPortForward.insets = new Insets(4, 6, 4, 6);
        gbc_lblPortForward.gridx = 0;
        gbc_lblPortForward.gridy = 11;
        gbc_lblPortForward.anchor = GridBagConstraints.WEST;
        lblPortForward = new JLabel(I18nUtils.getString(I18nKeys.INDEX_DIALOG_LABEL_PORT_FORWARD));
        formPanel.add(lblPortForward, gbc_lblPortForward);

        GridBagConstraints gbc_portForwardBtn = new GridBagConstraints();
        gbc_portForwardBtn.insets = new Insets(4, 6, 4, 6);
        gbc_portForwardBtn.fill = GridBagConstraints.HORIZONTAL;
        gbc_portForwardBtn.weightx = 1.0;
        gbc_portForwardBtn.gridx = 1;
        gbc_portForwardBtn.gridy = 11;
        portForwardBtn = new JButton(I18nUtils.getString(I18nKeys.INDEX_DIALOG_BTN_PORT_FORWARD, 0));
        portForwardBtn.setFont(FontUtils.getUIFont(Font.PLAIN, 12.5f));
        portForwardBtn.setFocusable(false);
        portForwardBtn.setCursor(Cursor.getPredefinedCursor(Cursor.HAND_CURSOR));
        formPanel.add(portForwardBtn, gbc_portForwardBtn);

        // 11. Serial / COM 专属表单行（默认隐藏，仅在选中串口调试协议时展示）
        GridBagConstraints gbc_lblSerialPort = new GridBagConstraints();
        gbc_lblSerialPort.insets = new Insets(4, 6, 4, 6);
        gbc_lblSerialPort.gridx = 0;
        gbc_lblSerialPort.gridy = 12;
        gbc_lblSerialPort.anchor = GridBagConstraints.WEST;
        lblSerialPort = new JLabel(I18nUtils.getString(I18nKeys.SERIAL_LABEL_PORT));
        formPanel.add(lblSerialPort, gbc_lblSerialPort);

        GridBagConstraints gbc_serialPortPanel = new GridBagConstraints();
        gbc_serialPortPanel.insets = new Insets(4, 6, 4, 6);
        gbc_serialPortPanel.fill = GridBagConstraints.HORIZONTAL;
        gbc_serialPortPanel.weightx = 1.0;
        gbc_serialPortPanel.gridx = 1;
        gbc_serialPortPanel.gridy = 12;
        serialPortPanel = new JPanel(new BorderLayout(4, 0));
        serialPortPanel.setOpaque(false);
        serialPortField = new JTextField(15);
        JPanel serialPortRight = new JPanel(new FlowLayout(FlowLayout.RIGHT, 4, 0));
        serialPortRight.setOpaque(false);
        serialPortPickBtn = new DropdownSelectButton<>();
        serialPortPickBtn.setPopupDirection(DropdownSelectButton.PopupDirection.DOWN);
        serialPortPickBtn.applyInputFieldStyle();
        serialPortPickBtn.setPreferredSize(new Dimension(135, 28));
        serialRefreshBtn = new JButton(AppIcons.REFRESH.get(AppIcons.SIZE_SMALL));
        serialRefreshBtn.putClientProperty("JButton.buttonType", "toolBarButton");
        serialRefreshBtn.setToolTipText(I18nUtils.getString(I18nKeys.SERIAL_BTN_REFRESH_PORTS));
        serialRefreshBtn.setFocusable(false);
        serialRefreshBtn.setCursor(Cursor.getPredefinedCursor(Cursor.HAND_CURSOR));
        serialPortRight.add(serialPortPickBtn);
        serialPortRight.add(serialRefreshBtn);
        serialPortPanel.add(serialPortField, BorderLayout.CENTER);
        serialPortPanel.add(serialPortRight, BorderLayout.EAST);
        formPanel.add(serialPortPanel, gbc_serialPortPanel);

        GridBagConstraints gbc_lblSerialPreset = new GridBagConstraints();
        gbc_lblSerialPreset.insets = new Insets(4, 6, 4, 6);
        gbc_lblSerialPreset.gridx = 0;
        gbc_lblSerialPreset.gridy = 13;
        gbc_lblSerialPreset.anchor = GridBagConstraints.WEST;
        lblSerialPreset = new JLabel(I18nUtils.getString(I18nKeys.SERIAL_LABEL_PRESET));
        formPanel.add(lblSerialPreset, gbc_lblSerialPreset);

        GridBagConstraints gbc_serialPresetBox = new GridBagConstraints();
        gbc_serialPresetBox.insets = new Insets(4, 6, 4, 6);
        gbc_serialPresetBox.fill = GridBagConstraints.HORIZONTAL;
        gbc_serialPresetBox.weightx = 1.0;
        gbc_serialPresetBox.gridx = 1;
        gbc_serialPresetBox.gridy = 13;
        serialPresetSelectBtn = new DropdownSelectButton<>(new String[]{
                I18nUtils.getString(I18nKeys.SERIAL_PRESET_EMBEDDED),
                I18nUtils.getString(I18nKeys.SERIAL_PRESET_SWITCH),
                I18nUtils.getString(I18nKeys.SERIAL_PRESET_MODBUS)
        });
        serialPresetSelectBtn.setPopupDirection(DropdownSelectButton.PopupDirection.DOWN);
        serialPresetSelectBtn.applyInputFieldStyle();
        formPanel.add(serialPresetSelectBtn, gbc_serialPresetBox);

        GridBagConstraints gbc_lblSerialBaud = new GridBagConstraints();
        gbc_lblSerialBaud.insets = new Insets(4, 6, 4, 6);
        gbc_lblSerialBaud.gridx = 0;
        gbc_lblSerialBaud.gridy = 14;
        gbc_lblSerialBaud.anchor = GridBagConstraints.WEST;
        lblSerialBaud = new JLabel(I18nUtils.getString(I18nKeys.SERIAL_LABEL_BAUD));
        formPanel.add(lblSerialBaud, gbc_lblSerialBaud);

        GridBagConstraints gbc_serialBaudBox = new GridBagConstraints();
        gbc_serialBaudBox.insets = new Insets(4, 6, 4, 6);
        gbc_serialBaudBox.fill = GridBagConstraints.HORIZONTAL;
        gbc_serialBaudBox.weightx = 1.0;
        gbc_serialBaudBox.gridx = 1;
        gbc_serialBaudBox.gridy = 14;
        Integer[] baudItems = new Integer[SerialLineConfig.STANDARD_BAUD_RATES.length];
        for (int i = 0; i < SerialLineConfig.STANDARD_BAUD_RATES.length; i++) {
            baudItems[i] = SerialLineConfig.STANDARD_BAUD_RATES[i];
        }
        serialBaudSelectBtn = new DropdownSelectButton<>(baudItems);
        serialBaudSelectBtn.setPopupDirection(DropdownSelectButton.PopupDirection.DOWN);
        serialBaudSelectBtn.applyInputFieldStyle();
        serialBaudSelectBtn.setSelectedItem(AppConstants.DEFAULT_SERIAL_BAUD_RATE);
        formPanel.add(serialBaudSelectBtn, gbc_serialBaudBox);

        GridBagConstraints gbc_lblSerialFraming = new GridBagConstraints();
        gbc_lblSerialFraming.insets = new Insets(4, 6, 4, 6);
        gbc_lblSerialFraming.gridx = 0;
        gbc_lblSerialFraming.gridy = 15;
        gbc_lblSerialFraming.anchor = GridBagConstraints.WEST;
        lblSerialFraming = new JLabel(I18nUtils.getString(I18nKeys.SERIAL_LABEL_FRAMING));
        formPanel.add(lblSerialFraming, gbc_lblSerialFraming);

        GridBagConstraints gbc_serialFramingBox = new GridBagConstraints();
        gbc_serialFramingBox.insets = new Insets(4, 6, 4, 6);
        gbc_serialFramingBox.fill = GridBagConstraints.HORIZONTAL;
        gbc_serialFramingBox.weightx = 1.0;
        gbc_serialFramingBox.gridx = 1;
        gbc_serialFramingBox.gridy = 15;
        serialFramingSelectBtn = new DropdownSelectButton<>(new String[]{"8N1", "8E1", "8O1", "7E1", "8N2"});
        serialFramingSelectBtn.setPopupDirection(DropdownSelectButton.PopupDirection.DOWN);
        serialFramingSelectBtn.applyInputFieldStyle();
        formPanel.add(serialFramingSelectBtn, gbc_serialFramingBox);

        GridBagConstraints gbc_lblSerialFlow = new GridBagConstraints();
        gbc_lblSerialFlow.insets = new Insets(4, 6, 4, 6);
        gbc_lblSerialFlow.gridx = 0;
        gbc_lblSerialFlow.gridy = 16;
        gbc_lblSerialFlow.anchor = GridBagConstraints.WEST;
        lblSerialFlow = new JLabel(I18nUtils.getString(I18nKeys.SERIAL_LABEL_FLOW));
        formPanel.add(lblSerialFlow, gbc_lblSerialFlow);

        GridBagConstraints gbc_serialFlowBox = new GridBagConstraints();
        gbc_serialFlowBox.insets = new Insets(4, 6, 4, 6);
        gbc_serialFlowBox.fill = GridBagConstraints.HORIZONTAL;
        gbc_serialFlowBox.weightx = 1.0;
        gbc_serialFlowBox.gridx = 1;
        gbc_serialFlowBox.gridy = 16;
        serialFlowSelectBtn = new DropdownSelectButton<>(new String[]{"NONE", "RTS_CTS", "XON_XOFF", "DSR_DTR"});
        serialFlowSelectBtn.setPopupDirection(DropdownSelectButton.PopupDirection.DOWN);
        serialFlowSelectBtn.applyInputFieldStyle();
        formPanel.add(serialFlowSelectBtn, gbc_serialFlowBox);

        GridBagConstraints gbc_lblSerialPacing = new GridBagConstraints();
        gbc_lblSerialPacing.insets = new Insets(4, 6, 4, 6);
        gbc_lblSerialPacing.gridx = 0;
        gbc_lblSerialPacing.gridy = 17;
        gbc_lblSerialPacing.anchor = GridBagConstraints.WEST;
        lblSerialPacing = new JLabel(I18nUtils.getString(I18nKeys.SERIAL_LABEL_PACING));
        formPanel.add(lblSerialPacing, gbc_lblSerialPacing);

        GridBagConstraints gbc_serialPacingSpin = new GridBagConstraints();
        gbc_serialPacingSpin.insets = new Insets(4, 6, 4, 6);
        gbc_serialPacingSpin.fill = GridBagConstraints.HORIZONTAL;
        gbc_serialPacingSpin.weightx = 1.0;
        gbc_serialPacingSpin.gridx = 1;
        gbc_serialPacingSpin.gridy = 17;
        serialLineDelaySpinner = new JSpinner(new SpinnerNumberModel(0, 0, 2000, 5));
        formPanel.add(serialLineDelaySpinner, gbc_serialPacingSpin);

        // 12. VNC / RDP 远程图形桌面专属表单行（默认隐藏）
        GridBagConstraints gbc_lblRdpDomain = new GridBagConstraints();
        gbc_lblRdpDomain.insets = new Insets(4, 6, 4, 6);
        gbc_lblRdpDomain.gridx = 0;
        gbc_lblRdpDomain.gridy = 18;
        gbc_lblRdpDomain.anchor = GridBagConstraints.WEST;
        lblRdpDomain = new JLabel(I18nUtils.getString(I18nKeys.DESKTOP_LABEL_DOMAIN));
        formPanel.add(lblRdpDomain, gbc_lblRdpDomain);

        GridBagConstraints gbc_rdpDomainField = new GridBagConstraints();
        gbc_rdpDomainField.insets = new Insets(4, 6, 4, 6);
        gbc_rdpDomainField.fill = GridBagConstraints.HORIZONTAL;
        gbc_rdpDomainField.weightx = 1.0;
        gbc_rdpDomainField.gridx = 1;
        gbc_rdpDomainField.gridy = 18;
        rdpDomainField = new JTextField(15);
        formPanel.add(rdpDomainField, gbc_rdpDomainField);

        GridBagConstraints gbc_lblDesktopRes = new GridBagConstraints();
        gbc_lblDesktopRes.insets = new Insets(4, 6, 4, 6);
        gbc_lblDesktopRes.gridx = 0;
        gbc_lblDesktopRes.gridy = 19;
        gbc_lblDesktopRes.anchor = GridBagConstraints.WEST;
        lblDesktopResolution = new JLabel(I18nUtils.getString(I18nKeys.DESKTOP_LABEL_RESOLUTION));
        formPanel.add(lblDesktopResolution, gbc_lblDesktopRes);

        GridBagConstraints gbc_desktopResBox = new GridBagConstraints();
        gbc_desktopResBox.insets = new Insets(4, 6, 4, 6);
        gbc_desktopResBox.fill = GridBagConstraints.HORIZONTAL;
        gbc_desktopResBox.weightx = 1.0;
        gbc_desktopResBox.gridx = 1;
        gbc_desktopResBox.gridy = 19;
        desktopResolutionSelectBtn = new DropdownSelectButton<>(new String[]{"1600x1080", "1920x1080", "1600x900", "1366x768", "2560x1440"});
        desktopResolutionSelectBtn.setPopupDirection(DropdownSelectButton.PopupDirection.DOWN);
        desktopResolutionSelectBtn.applyInputFieldStyle();
        formPanel.add(desktopResolutionSelectBtn, gbc_desktopResBox);

        GridBagConstraints gbc_lblDesktopDepth = new GridBagConstraints();
        gbc_lblDesktopDepth.insets = new Insets(4, 6, 4, 6);
        gbc_lblDesktopDepth.gridx = 0;
        gbc_lblDesktopDepth.gridy = 20;
        gbc_lblDesktopDepth.anchor = GridBagConstraints.WEST;
        lblDesktopColorDepth = new JLabel(I18nUtils.getString(I18nKeys.DESKTOP_LABEL_COLOR_DEPTH));
        formPanel.add(lblDesktopColorDepth, gbc_lblDesktopDepth);

        GridBagConstraints gbc_desktopDepthBox = new GridBagConstraints();
        gbc_desktopDepthBox.insets = new Insets(4, 6, 4, 6);
        gbc_desktopDepthBox.fill = GridBagConstraints.HORIZONTAL;
        gbc_desktopDepthBox.weightx = 1.0;
        gbc_desktopDepthBox.gridx = 1;
        gbc_desktopDepthBox.gridy = 20;
        desktopColorDepthSelectBtn = new DropdownSelectButton<>(new String[]{
                I18nUtils.getString(I18nKeys.DESKTOP_DEPTH_24),
                I18nUtils.getString(I18nKeys.DESKTOP_DEPTH_16),
                I18nUtils.getString(I18nKeys.DESKTOP_DEPTH_8)
        });
        desktopColorDepthSelectBtn.setPopupDirection(DropdownSelectButton.PopupDirection.DOWN);
        desktopColorDepthSelectBtn.applyInputFieldStyle();
        formPanel.add(desktopColorDepthSelectBtn, gbc_desktopDepthBox);

        // 伴生 SFTP 通道（VNC / RDP 共用：自动复用目标主机 SSH，或绑定已保存 SSH 会话）
        GridBagConstraints gbc_lblCompanionSsh = new GridBagConstraints();
        gbc_lblCompanionSsh.insets = new Insets(4, 6, 4, 6);
        gbc_lblCompanionSsh.gridx = 0;
        gbc_lblCompanionSsh.gridy = 21;
        gbc_lblCompanionSsh.anchor = GridBagConstraints.WEST;
        lblCompanionSsh = new JLabel(I18nUtils.getString(I18nKeys.DESKTOP_LABEL_COMPANION_SSH));
        formPanel.add(lblCompanionSsh, gbc_lblCompanionSsh);

        GridBagConstraints gbc_companionSsh = new GridBagConstraints();
        gbc_companionSsh.insets = new Insets(4, 6, 4, 6);
        gbc_companionSsh.fill = GridBagConstraints.HORIZONTAL;
        gbc_companionSsh.weightx = 1.0;
        gbc_companionSsh.gridx = 1;
        gbc_companionSsh.gridy = 21;
        companionSshSelectBtn = new DropdownSelectButton<>();
        companionSshSelectBtn.setPopupDirection(DropdownSelectButton.PopupDirection.DOWN);
        companionSshSelectBtn.applyInputFieldStyle();
        formPanel.add(companionSshSelectBtn, gbc_companionSsh);

        GridBagConstraints gbc_lblCompanionPort = new GridBagConstraints();
        gbc_lblCompanionPort.insets = new Insets(4, 6, 4, 6);
        gbc_lblCompanionPort.gridx = 0;
        gbc_lblCompanionPort.gridy = 22;
        gbc_lblCompanionPort.anchor = GridBagConstraints.WEST;
        lblCompanionSshPort = new JLabel(I18nUtils.getString(I18nKeys.DESKTOP_LABEL_COMPANION_SSH_PORT));
        formPanel.add(lblCompanionSshPort, gbc_lblCompanionPort);

        GridBagConstraints gbc_companionPort = new GridBagConstraints();
        gbc_companionPort.insets = new Insets(4, 6, 4, 6);
        gbc_companionPort.fill = GridBagConstraints.HORIZONTAL;
        gbc_companionPort.weightx = 1.0;
        gbc_companionPort.gridx = 1;
        gbc_companionPort.gridy = 22;
        companionSshPortField = new JTextField(String.valueOf(AppConstants.DEFAULT_SSH_PORT), 6);
        formPanel.add(companionSshPortField, gbc_companionPort);

        GridBagConstraints gbc_lblRdpDrive = new GridBagConstraints();
        gbc_lblRdpDrive.insets = new Insets(4, 6, 4, 6);
        gbc_lblRdpDrive.gridx = 0;
        gbc_lblRdpDrive.gridy = 23;
        gbc_lblRdpDrive.anchor = GridBagConstraints.WEST;
        lblRdpSharedDrive = new JLabel(I18nUtils.getString(I18nKeys.DESKTOP_LABEL_RDP_SHARED_DRIVE));
        formPanel.add(lblRdpSharedDrive, gbc_lblRdpDrive);

        GridBagConstraints gbc_rdpDrive = new GridBagConstraints();
        gbc_rdpDrive.insets = new Insets(4, 6, 4, 6);
        gbc_rdpDrive.fill = GridBagConstraints.HORIZONTAL;
        gbc_rdpDrive.weightx = 1.0;
        gbc_rdpDrive.gridx = 1;
        gbc_rdpDrive.gridy = 23;
        rdpSharedDriveCheckBox = new JCheckBox(I18nUtils.getString(I18nKeys.DESKTOP_RDP_SHARED_DRIVE_ENABLE), true);
        rdpSharedDriveCheckBox.setOpaque(false);
        rdpSharedDriveCheckBox.setFocusable(false);
        rdpSharedDriveCheckBox.setFont(FontUtils.getUIFont(Font.PLAIN, 12.5f));
        formPanel.add(rdpSharedDriveCheckBox, gbc_rdpDrive);

        // RDP 原生客户端依赖说明提示栏（仅选择 RDP 远程图形桌面时显示）
        rdpClientHintPanel = new RoundedCardPanel();
        rdpClientHintPanel.setArc(8);
        rdpClientHintPanel.setLayout(new BorderLayout(8, 0));
        rdpClientHintPanel.setBorder(new EmptyBorder(8, 10, 8, 10));
        boolean isDarkTheme = ThemeUtils.isDark();
        rdpClientHintPanel.setBackground(isDarkTheme ? new Color(0x26, 0x2F, 0x3D) : new Color(0xEC, 0xF3, 0xFF));

        JLabel rdpHintIcon = new JLabel(AppIcons.NOTICE.get(AppIcons.SIZE_SMALL));
        rdpHintIcon.setVerticalAlignment(SwingConstants.TOP);
        rdpHintIcon.setBorder(new EmptyBorder(1, 0, 0, 0));
        rdpClientHintPanel.add(rdpHintIcon, BorderLayout.WEST);

        rdpClientHintArea = new JTextArea(I18nUtils.getString(I18nKeys.DESKTOP_RDP_CLIENT_HINT)) {
            @Override
            public Dimension getPreferredSize() {
                int w = getParent() != null && getParent().getWidth() > 80
                        ? Math.max(220, getParent().getWidth() - 48)
                        : 376;
                setSize(new Dimension(w, Short.MAX_VALUE));
                Dimension d = super.getPreferredSize();
                return new Dimension(w, d.height);
            }
        };
        rdpClientHintArea.setEditable(false);
        rdpClientHintArea.setFocusable(false);
        rdpClientHintArea.setOpaque(false);
        rdpClientHintArea.setLineWrap(true);
        rdpClientHintArea.setWrapStyleWord(true);
        rdpClientHintArea.setBorder(BorderFactory.createEmptyBorder());
        rdpClientHintArea.setFont(FontUtils.getUIFont(Font.PLAIN, 11.5f));
        rdpClientHintArea.setForeground(isDarkTheme ? new Color(0xB8, 0xC4, 0xD6) : new Color(0x3B, 0x4D, 0x6B));
        rdpClientHintPanel.add(rdpClientHintArea, BorderLayout.CENTER);

        GridBagConstraints gbc_rdpHint = new GridBagConstraints();
        gbc_rdpHint.insets = new Insets(8, 6, 4, 6);
        gbc_rdpHint.gridx = 0;
        gbc_rdpHint.gridy = 24;
        gbc_rdpHint.gridwidth = 2;
        gbc_rdpHint.weightx = 1.0;
        gbc_rdpHint.fill = GridBagConstraints.HORIZONTAL;
        formPanel.add(rdpClientHintPanel, gbc_rdpHint);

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

        // 加载可选跳板机与伴生 SFTP 列表（排除当前自身与非 SSH 会话）
        jumpCandidateSessions.clear();
        jumpHostSelectBtn.addItem(I18nUtils.getString(I18nKeys.INDEX_DIALOG_JUMP_NONE));
        companionSshSelectBtn.addItem(I18nUtils.getString(I18nKeys.DESKTOP_COMPANION_SSH_AUTO));
        SessionRepository repo = AppContext.getService(SessionRepository.class);
        List<SessionConfig> allSessions = repo != null ? repo.findAll() : List.of();
        String selfId = existingConfig != null ? existingConfig.getId() : null;
        int selectedJumpIndex = 0;
        int selectedCompanionIndex = 0;
        String currentJumpId = existingConfig != null ? existingConfig.getJumpSessionId() : null;
        String currentCompanionId = existingConfig != null ? existingConfig.getCompanionSshSessionId() : null;
        if (allSessions != null) {
            for (SessionConfig sc : allSessions) {
                if (sc != null && sc.isSsh() && (selfId == null || !selfId.equals(sc.getId()))) {
                    jumpCandidateSessions.add(sc);
                    String label = sc.getDisplayName() + " (" + sc.getHost() + ":" + sc.getEffectivePort() + ")";
                    jumpHostSelectBtn.addItem(label);
                    companionSshSelectBtn.addItem(label);
                    if (currentJumpId != null && currentJumpId.equals(sc.getId())) {
                        selectedJumpIndex = jumpCandidateSessions.size();
                    }
                    if (currentCompanionId != null && currentCompanionId.equals(sc.getId())) {
                        selectedCompanionIndex = jumpCandidateSessions.size();
                    }
                }
            }
        }
        jumpHostSelectBtn.setSelectedIndex(selectedJumpIndex);
        companionSshSelectBtn.setSelectedIndex(selectedCompanionIndex);
        companionSshPortField.setText(String.valueOf(existingConfig != null
                ? existingConfig.getCompanionSshPort() : AppConstants.DEFAULT_SSH_PORT));
        rdpSharedDriveCheckBox.setSelected(existingConfig == null || existingConfig.isRdpSharedDriveEnabled());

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

        refreshSerialPortsList();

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
            } else if (existingConfig.isSerial()) {
                protocolSelectBtn.setSelectedIndex(4);
                serialPortField.setText(existingConfig.getSerialPortName());
                serialBaudSelectBtn.setSelectedItem(existingConfig.getSerialBaudRate());
                SerialLineConfig lineCfg = SerialLineConfig.fromSessionConfig(existingConfig);
                serialFramingSelectBtn.setSelectedItem(lineCfg.framingSummary());
                serialFlowSelectBtn.setSelectedItem(existingConfig.getSerialFlowControl());
                serialLineDelaySpinner.setValue(existingConfig.getSerialInterLineDelayMs());
            } else if (existingConfig.isVnc()) {
                protocolSelectBtn.setSelectedIndex(5);
                hostField.setText(existingConfig.getHost());
                portField.setText(String.valueOf(existingConfig.getEffectivePort()));
                usernameField.setText(existingConfig.getUsername());
                passwordField.setText(existingConfig.getPassword());
                selectDesktopColorDepth(existingConfig.getRemoteDesktopColorDepth());
            } else if (existingConfig.isRdp()) {
                protocolSelectBtn.setSelectedIndex(6);
                hostField.setText(existingConfig.getHost());
                portField.setText(String.valueOf(existingConfig.getEffectivePort()));
                usernameField.setText(existingConfig.getUsername());
                passwordField.setText(existingConfig.getPassword());
                rdpDomainField.setText(existingConfig.getRdpDomain());
                desktopResolutionSelectBtn.setSelectedItem(existingConfig.getRdpResolution());
                selectDesktopColorDepth(existingConfig.getRemoteDesktopColorDepth());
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
                    if (keyPassphraseField != null && existingConfig.getPrivateKeyPassphrase() != null) {
                        keyPassphraseField.setText(existingConfig.getPrivateKeyPassphrase());
                    }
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

    private void selectDesktopColorDepth(int depth) {
        if (desktopColorDepthSelectBtn == null) {
            return;
        }
        if (depth == 8) {
            desktopColorDepthSelectBtn.setSelectedIndex(2);
        } else if (depth == 16) {
            desktopColorDepthSelectBtn.setSelectedIndex(1);
        } else {
            desktopColorDepthSelectBtn.setSelectedIndex(0);
        }
    }

    private int getSelectedDesktopColorDepth() {
        if (desktopColorDepthSelectBtn == null) {
            return 24;
        }
        return switch (desktopColorDepthSelectBtn.getSelectedIndex()) {
            case 2 -> 8;
            case 1 -> 16;
            default -> 24;
        };
    }

    private void refreshSerialPortsList() {
        if (serialPortPickBtn == null) {
            return;
        }
        discoveredSerialPorts.clear();
        serialPortPickBtn.removeAllItems();
        SerialPortDiscoveryService svc = AppContext.getService(SerialPortDiscoveryService.class);
        List<SerialPortDescriptor> ports = svc != null ? svc.discoverPorts() : List.of();
        if (ports.isEmpty()) {
            serialPortPickBtn.addItem(I18nUtils.getString(I18nKeys.SERIAL_PORT_EMPTY));
        } else {
            for (SerialPortDescriptor desc : ports) {
                discoveredSerialPorts.add(desc);
                serialPortPickBtn.addItem(desc.displayText());
            }
            if (serialPortField != null && serialPortField.getText().isBlank()) {
                serialPortField.setText(ports.get(0).portPath());
            }
        }
    }

    private void applySerialPreset(int presetIdx) {
        String port = serialPortField != null ? serialPortField.getText().trim() : "";
        SerialLineConfig preset = switch (presetIdx) {
            case 1 -> SerialLineConfig.switchConsolePreset(port);
            case 2 -> SerialLineConfig.modbusPreset(port);
            default -> SerialLineConfig.embeddedLinuxPreset(port);
        };
        serialBaudSelectBtn.setSelectedItem(preset.baudRate());
        serialFramingSelectBtn.setSelectedItem(preset.framingSummary());
        serialFlowSelectBtn.setSelectedItem(preset.flowControl());
        serialLineDelaySpinner.setValue(preset.interLineDelayMs());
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

    private String getSelectedCompanionSshSessionId() {
        if (companionSshSelectBtn == null) {
            return "";
        }
        int idx = companionSshSelectBtn.getSelectedIndex();
        if (idx > 0 && idx - 1 < jumpCandidateSessions.size()) {
            return jumpCandidateSessions.get(idx - 1).getId();
        }
        return "";
    }

    private void updateCompanionSshPortVisibility(boolean isRemoteDesktop) {
        boolean showPort = isRemoteDesktop
                && companionSshSelectBtn != null
                && companionSshSelectBtn.getSelectedIndex() <= 0;
        if (lblCompanionSshPort != null) lblCompanionSshPort.setVisible(showPort);
        if (companionSshPortField != null) companionSshPortField.setVisible(showPort);
    }

    private void updateProtocolVisibility() {
        int idx = protocolSelectBtn != null ? protocolSelectBtn.getSelectedIndex() : 0;
        boolean isSsh = idx == 0;
        boolean isLocal = idx == 1;
        boolean isDocker = idx == 2;
        boolean isK8s = idx == 3;
        boolean isSerial = idx == 4;
        boolean isVnc = idx == 5;
        boolean isRdp = idx == 6;
        boolean isRemoteDesktop = isVnc || isRdp;

        if (lblWorkingDir != null) lblWorkingDir.setVisible(isLocal);
        if (workingDirPanel != null) workingDirPanel.setVisible(isLocal);

        boolean showHost = !isLocal && !isSerial;
        if (lblHost != null) {
            lblHost.setVisible(showHost);
            if (isDocker) {
                lblHost.setText(I18nUtils.getString(I18nKeys.INDEX_DIALOG_LABEL_CONTAINER_TARGET));
            } else if (isK8s) {
                lblHost.setText("Pod 名称:");
            } else {
                lblHost.setText(I18nUtils.getString(I18nKeys.INDEX_DIALOG_LABEL_HOST));
            }
        }
        if (hostField != null) hostField.setVisible(showHost);

        boolean showPort = isSsh || isK8s || isRemoteDesktop;
        if (lblPort != null) {
            lblPort.setVisible(showPort);
            if (isK8s) {
                lblPort.setText("命名空间:");
            } else {
                lblPort.setText(I18nUtils.getString(I18nKeys.INDEX_DIALOG_LABEL_PORT));
            }
        }
        if (portField != null) {
            portField.setVisible(showPort);
            String curPort = portField.getText().trim();
            boolean isStandardDefaultPort = curPort.isBlank() || "22".equals(curPort)
                    || "default".equals(curPort) || "5900".equals(curPort) || "3389".equals(curPort);
            if (isK8s && isStandardDefaultPort) {
                portField.setText("default");
            } else if (isVnc && isStandardDefaultPort) {
                portField.setText(String.valueOf(AppConstants.DEFAULT_VNC_PORT));
            } else if (isRdp && isStandardDefaultPort) {
                portField.setText(String.valueOf(AppConstants.DEFAULT_RDP_PORT));
            } else if (isSsh && isStandardDefaultPort && !"22".equals(curPort)) {
                portField.setText(String.valueOf(AppConstants.DEFAULT_SSH_PORT));
            }
        }

        boolean showUser = !isLocal && !isSerial;
        if (lblUser != null) {
            lblUser.setVisible(showUser);
            if (isDocker) {
                lblUser.setText(I18nUtils.getString(I18nKeys.INDEX_DIALOG_LABEL_CONTAINER_USER));
            } else if (isK8s) {
                lblUser.setText("容器名 (可选):");
            } else {
                lblUser.setText(I18nUtils.getString(I18nKeys.INDEX_DIALOG_LABEL_USERNAME));
            }
        }
        if (usernameField != null) usernameField.setVisible(showUser);

        if (lblAuth != null) lblAuth.setVisible(isSsh);
        if (authTypeSelectBtn != null) authTypeSelectBtn.setVisible(isSsh);
        if (lblCred != null) lblCred.setVisible(isSsh || isRemoteDesktop);
        if (authCardPanel != null) {
            authCardPanel.setVisible(isSsh || isRemoteDesktop);
            if (isRemoteDesktop) {
                authCardLayout.show(authCardPanel, "Password");
            } else if (isSsh && authTypeSelectBtn != null) {
                authCardLayout.show(authCardPanel, authTypeSelectBtn.getSelectedIndex() == 0 ? "Password" : "Key");
            }
        }
        updateKeyPassphraseVisibility(isSsh);
        if (lblJumpHost != null) lblJumpHost.setVisible(isSsh || isRemoteDesktop);
        if (jumpHostSelectBtn != null) jumpHostSelectBtn.setVisible(isSsh || isRemoteDesktop);
        if (lblPortForward != null) lblPortForward.setVisible(isSsh);
        if (portForwardBtn != null) portForwardBtn.setVisible(isSsh);
        if (testBtn != null) testBtn.setVisible(true);

        // Serial 专属行显隐
        if (lblSerialPort != null) lblSerialPort.setVisible(isSerial);
        if (serialPortPanel != null) serialPortPanel.setVisible(isSerial);
        if (lblSerialPreset != null) lblSerialPreset.setVisible(isSerial);
        if (serialPresetSelectBtn != null) serialPresetSelectBtn.setVisible(isSerial);
        if (lblSerialBaud != null) lblSerialBaud.setVisible(isSerial);
        if (serialBaudSelectBtn != null) serialBaudSelectBtn.setVisible(isSerial);
        if (lblSerialFraming != null) lblSerialFraming.setVisible(isSerial);
        if (serialFramingSelectBtn != null) serialFramingSelectBtn.setVisible(isSerial);
        if (lblSerialFlow != null) lblSerialFlow.setVisible(isSerial);
        if (serialFlowSelectBtn != null) serialFlowSelectBtn.setVisible(isSerial);
        if (lblSerialPacing != null) lblSerialPacing.setVisible(isSerial);
        if (serialLineDelaySpinner != null) serialLineDelaySpinner.setVisible(isSerial);

        // VNC / RDP 专属行显隐
        if (lblRdpDomain != null) lblRdpDomain.setVisible(isRdp);
        if (rdpDomainField != null) rdpDomainField.setVisible(isRdp);
        if (lblDesktopResolution != null) lblDesktopResolution.setVisible(isRdp);
        if (desktopResolutionSelectBtn != null) desktopResolutionSelectBtn.setVisible(isRdp);
        if (lblDesktopColorDepth != null) lblDesktopColorDepth.setVisible(isRemoteDesktop);
        if (desktopColorDepthSelectBtn != null) desktopColorDepthSelectBtn.setVisible(isRemoteDesktop);
        if (lblCompanionSsh != null) lblCompanionSsh.setVisible(isRemoteDesktop);
        if (companionSshSelectBtn != null) companionSshSelectBtn.setVisible(isRemoteDesktop);
        updateCompanionSshPortVisibility(isRemoteDesktop);
        if (lblRdpSharedDrive != null) lblRdpSharedDrive.setVisible(isRdp);
        if (rdpSharedDriveCheckBox != null) rdpSharedDriveCheckBox.setVisible(isRdp);
        if (rdpClientHintPanel != null) rdpClientHintPanel.setVisible(isRdp);

        if (nameField != null) {
            String currentName = nameField.getText().trim();
            boolean isAutoDefaultName = currentName.isEmpty()
                    || "Local Terminal".equals(currentName)
                    || "Docker Container".equals(currentName)
                    || "Kubernetes Pod".equals(currentName)
                    || "Serial Console".equals(currentName)
                    || "VNC Desktop".equals(currentName)
                    || "RDP Desktop".equals(currentName);
            if (isAutoDefaultName) {
                if (isLocal) nameField.setText("Local Terminal");
                else if (isDocker) nameField.setText("Docker Container");
                else if (isK8s) nameField.setText("Kubernetes Pod");
                else if (isSerial) nameField.setText("Serial Console");
                else if (isVnc) nameField.setText("VNC Desktop");
                else if (isRdp) nameField.setText("RDP Desktop");
                else if (isSsh) nameField.setText("");
            }
        }
        if (formScrollPane != null) {
            formScrollPane.getViewport().setViewPosition(new Point(0, 0));
            formScrollPane.revalidate();
            formScrollPane.repaint();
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
        if (companionSshSelectBtn != null) {
            companionSshSelectBtn.addActionListener(e -> {
                int protoIdx = protocolSelectBtn != null ? protocolSelectBtn.getSelectedIndex() : 0;
                updateCompanionSshPortVisibility(protoIdx == 5 || protoIdx == 6);
                if (formScrollPane != null) {
                    formScrollPane.revalidate();
                    formScrollPane.repaint();
                }
            });
        }

        if (serialRefreshBtn != null) {
            serialRefreshBtn.addActionListener(e -> refreshSerialPortsList());
        }
        if (serialPortPickBtn != null) {
            serialPortPickBtn.addActionListener(e -> {
                int idx = serialPortPickBtn.getSelectedIndex();
                if (idx >= 0 && idx < discoveredSerialPorts.size()) {
                    serialPortField.setText(discoveredSerialPorts.get(idx).portPath());
                }
            });
        }
        if (serialPresetSelectBtn != null) {
            serialPresetSelectBtn.addActionListener(e -> applySerialPreset(serialPresetSelectBtn.getSelectedIndex()));
        }

        workingDirBrowseBtn.addActionListener(e -> {
            File initialDir = NativeFileChooser.resolveInitialDirectory(workingDirField.getText(), null);
            NativeFileChooser.openDirectory(
                    this,
                    NativeFileChooser.cleanTitle(I18nUtils.getString(I18nKeys.INDEX_DIALOG_LABEL_WORKING_DIR)),
                    initialDir
            ).ifPresent(dir -> workingDirField.setText(dir.getAbsolutePath()));
        });

        browseBtn.addActionListener(e -> onBrowsePrivateKey());

        authTypeSelectBtn.addActionListener(e -> {
            if (authTypeSelectBtn.getSelectedIndex() == 0) {
                authCardLayout.show(authCardPanel, "Password");
            } else {
                authCardLayout.show(authCardPanel, "Key");
            }
            boolean isSsh = protocolSelectBtn == null || protocolSelectBtn.getSelectedIndex() == 0;
            updateKeyPassphraseVisibility(isSsh);
            authCardPanel.revalidate();
            authCardPanel.repaint();
            if (formScrollPane != null) {
                formScrollPane.revalidate();
                formScrollPane.repaint();
            }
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
     * 统一测试当前所选协议（SSH / 本地终端 / Docker / K8s / 串口 / VNC / RDP）的连接可用性
     */
    private void testConnection() {
        int idx = protocolSelectBtn != null ? protocolSelectBtn.getSelectedIndex() : 0;
        switch (idx) {
            case 1 -> testLocalConnection();
            case 2 -> testDockerConnection();
            case 3 -> testK8sConnection();
            case 4 -> testSerialConnection();
            case 5 -> testVncConnection();
            case 6 -> testRdpConnection();
            default -> testSshConnection();
        }
    }

    private void beginTestingUiState() {
        testBtn.setEnabled(false);
        testBtn.setText(I18nUtils.getString(I18nKeys.INDEX_DIALOG_BTN_TESTING));
    }

    private void finishTestConnection(SessionConfig testCfg, boolean ok, String errorDetail) {
        SwingUtilities.invokeLater(() -> {
            testBtn.setEnabled(true);
            testBtn.setText(I18nUtils.getString(I18nKeys.INDEX_DIALOG_BTN_TEST));
            postTestConnectionNotification(testCfg, ok, errorDetail);
            if (ok) {
                ToastUtils.showToast(NewSessionDialog.this, I18nUtils.getString(I18nKeys.INDEX_DIALOG_TEST_SUCCESS));
            } else {
                String msg = (errorDetail != null && !errorDetail.isBlank()) ? errorDetail : "";
                JOptionPane.showMessageDialog(NewSessionDialog.this,
                        I18nUtils.getString(I18nKeys.INDEX_DIALOG_TEST_FAILED) + msg,
                        I18nUtils.getString(I18nKeys.INDEX_DIALOG_BTN_TEST),
                        JOptionPane.ERROR_MESSAGE);
            }
        });
    }

    private void testSshConnection() {
        String host = hostField.getText().trim();
        if (host.isEmpty()) {
            JOptionPane.showMessageDialog(this,
                    I18nUtils.getString(I18nKeys.INDEX_DIALOG_ERR_HOST),
                    I18nUtils.getString(I18nKeys.COMMON_ERROR),
                    JOptionPane.ERROR_MESSAGE);
            hostField.requestFocusInWindow();
            return;
        }

        int port;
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
        testConfig.setProtocol(SessionConfig.PROTOCOL_SSH);
        testConfig.setName(nameField.getText().trim());
        testConfig.setHost(host);
        testConfig.setPort(port);
        testConfig.setUsername(usernameField.getText().trim());
        testConfig.setJumpSessionId(getSelectedJumpSessionId());
        if (authTypeSelectBtn.getSelectedIndex() == 0) {
            testConfig.setPassword(new String(passwordField.getPassword()));
            testConfig.setPrivateKeyPath(null);
            testConfig.setPrivateKeyPassphrase(null);
        } else {
            testConfig.setPrivateKeyPath(keyFilePathField.getText().trim());
            testConfig.setPrivateKeyPassphrase(readKeyPassphraseInput());
            testConfig.setPassword(null);
        }

        beginTestingUiState();
        AppExecutors.io().execute(() -> {
            SshService testService = new SshService();
            try {
                boolean ok = testService.connect(testConfig);
                testService.disconnect();
                finishTestConnection(testConfig, ok, null);
            } catch (Exception ex) {
                String msg = ex.getMessage() != null ? ex.getMessage() : ex.toString();
                finishTestConnection(testConfig, false, msg);
            }
        });
    }

    private void testLocalConnection() {
        String rawDir = workingDirField.getText().trim();
        String effectiveDir = rawDir.isEmpty() ? System.getProperty("user.home", ".") : rawDir;
        SessionConfig testCfg = new SessionConfig();
        testCfg.setProtocol(SessionConfig.PROTOCOL_LOCAL);
        testCfg.setName(nameField.getText().trim().isEmpty() ? "Local Terminal" : nameField.getText().trim());
        testCfg.setWorkingDirectory(effectiveDir);

        beginTestingUiState();
        AppExecutors.io().execute(() -> {
            try {
                File dir = new File(effectiveDir);
                if (!dir.exists() || !dir.isDirectory()) {
                    finishTestConnection(testCfg, false, "工作目录不存在或不是目录: " + effectiveDir);
                    return;
                }
                String[] shellCmd = LocalConnectionProvider.resolveShellCommand();
                if (shellCmd == null || shellCmd.length == 0 || shellCmd[0].isBlank()) {
                    finishTestConnection(testCfg, false, "未检测到可用的本地 Shell 解释器");
                    return;
                }
                File shellBin = new File(shellCmd[0]);
                if (shellBin.isAbsolute() && (!shellBin.isFile() || !shellBin.canExecute())) {
                    finishTestConnection(testCfg, false, "本地 Shell 不可执行: " + shellCmd[0]);
                    return;
                }
                finishTestConnection(testCfg, true, null);
            } catch (Exception ex) {
                finishTestConnection(testCfg, false, ex.getMessage() != null ? ex.getMessage() : ex.toString());
            }
        });
    }

    private void testDockerConnection() {
        String container = hostField.getText().trim();
        if (container.isEmpty()) {
            JOptionPane.showMessageDialog(this, "请输入目标 Docker 容器名称或 ID",
                    I18nUtils.getString(I18nKeys.COMMON_ERROR), JOptionPane.ERROR_MESSAGE);
            hostField.requestFocusInWindow();
            return;
        }
        SessionConfig testCfg = new SessionConfig();
        testCfg.setProtocol(SessionConfig.PROTOCOL_DOCKER);
        testCfg.setName(nameField.getText().trim());
        testCfg.setContainerId(container);
        testCfg.setHost(container);

        beginTestingUiState();
        AppExecutors.io().execute(() -> {
            try {
                String out = runProbeCommand(List.of("docker", "inspect", "--format", "{{.State.Running}}", container), 6);
                if ("true".equalsIgnoreCase(out.trim())) {
                    finishTestConnection(testCfg, true, null);
                } else {
                    finishTestConnection(testCfg, false, "容器未处于运行状态 (Running=" + out.trim() + ")");
                }
            } catch (Exception ex) {
                finishTestConnection(testCfg, false, ex.getMessage() != null ? ex.getMessage() : ex.toString());
            }
        });
    }

    private void testK8sConnection() {
        String pod = hostField.getText().trim();
        if (pod.isEmpty()) {
            JOptionPane.showMessageDialog(this, "请输入目标 Kubernetes Pod 名称",
                    I18nUtils.getString(I18nKeys.COMMON_ERROR), JOptionPane.ERROR_MESSAGE);
            hostField.requestFocusInWindow();
            return;
        }
        String ns = portField.getText().trim();
        String namespace = ns.isEmpty() ? "default" : ns;
        String containerName = usernameField.getText().trim();

        SessionConfig testCfg = new SessionConfig();
        testCfg.setProtocol(SessionConfig.PROTOCOL_K8S);
        testCfg.setName(nameField.getText().trim());
        testCfg.setK8sPodName(pod);
        testCfg.setK8sNamespace(namespace);
        testCfg.setContainerId(containerName);
        testCfg.setHost(pod);

        beginTestingUiState();
        AppExecutors.io().execute(() -> {
            try {
                String phase = runProbeCommand(
                        List.of("kubectl", "get", "pod", pod, "-n", namespace, "-o", "jsonpath={.status.phase}"),
                        6
                ).trim();
                if (!"Running".equalsIgnoreCase(phase)) {
                    finishTestConnection(testCfg, false, "Pod 当前状态为: " + (phase.isEmpty() ? "Unknown" : phase));
                    return;
                }
                if (!containerName.isEmpty()) {
                    String containers = runProbeCommand(
                            List.of("kubectl", "get", "pod", pod, "-n", namespace, "-o", "jsonpath={.spec.containers[*].name}"),
                            6
                    ).trim();
                    boolean matched = false;
                    for (String c : containers.split("\\s+")) {
                        if (containerName.equals(c)) {
                            matched = true;
                            break;
                        }
                    }
                    if (!matched) {
                        finishTestConnection(testCfg, false, "Pod 中未找到指定容器: " + containerName);
                        return;
                    }
                }
                finishTestConnection(testCfg, true, null);
            } catch (Exception ex) {
                finishTestConnection(testCfg, false, ex.getMessage() != null ? ex.getMessage() : ex.toString());
            }
        });
    }

    private void testSerialConnection() {
        String serialPort = serialPortField.getText().trim();
        if (serialPort.isEmpty()) {
            JOptionPane.showMessageDialog(this,
                    I18nUtils.getString(I18nKeys.SERIAL_ERR_PORT_EMPTY),
                    I18nUtils.getString(I18nKeys.COMMON_ERROR),
                    JOptionPane.ERROR_MESSAGE);
            serialPortField.requestFocusInWindow();
            return;
        }
        SessionConfig testCfg = new SessionConfig();
        populateSerialFields(testCfg, serialPort);
        beginTestingUiState();

        AppExecutors.io().execute(() -> {
            SerialPortDiscoveryService svc = AppContext.getService(SerialPortDiscoveryService.class);
            if (svc == null) {
                svc = new SerialPortDiscoveryService();
            }
            try (SerialPortChannel ch = svc.openChannel(SerialLineConfig.fromSessionConfig(testCfg))) {
                finishTestConnection(testCfg, ch.isOpen(), null);
            } catch (Exception ex) {
                finishTestConnection(testCfg, false, ex.getMessage() != null ? ex.getMessage() : ex.toString());
            }
        });
    }

    private void testVncConnection() {
        String host = hostField.getText().trim();
        if (host.isEmpty()) {
            JOptionPane.showMessageDialog(this,
                    I18nUtils.getString(I18nKeys.INDEX_DIALOG_ERR_HOST),
                    I18nUtils.getString(I18nKeys.COMMON_ERROR),
                    JOptionPane.ERROR_MESSAGE);
            hostField.requestFocusInWindow();
            return;
        }
        int port;
        try {
            port = Integer.parseInt(portField.getText().trim());
            if (port < 1 || port > 65535) {
                throw new NumberFormatException("Port out of range");
            }
        } catch (NumberFormatException e) {
            JOptionPane.showMessageDialog(this,
                    I18nUtils.getString(I18nKeys.INDEX_DIALOG_ERR_PORT),
                    I18nUtils.getString(I18nKeys.COMMON_ERROR),
                    JOptionPane.ERROR_MESSAGE);
            portField.requestFocusInWindow();
            return;
        }

        SessionConfig testCfg = new SessionConfig();
        testCfg.setProtocol(SessionConfig.PROTOCOL_VNC);
        testCfg.setName(nameField.getText().trim());
        testCfg.setHost(host);
        testCfg.setPort(port);
        testCfg.setPassword(new String(passwordField.getPassword()));
        testCfg.setJumpSessionId(getSelectedJumpSessionId());
        testCfg.setRemoteDesktopColorDepth(getSelectedDesktopColorDepth());

        beginTestingUiState();
        AppExecutors.io().execute(() -> {
            try (RfbVncClient vncClient = new RfbVncClient(testCfg)) {
                vncClient.connect();
                finishTestConnection(testCfg, vncClient.isConnected(), null);
            } catch (Exception ex) {
                finishTestConnection(testCfg, false, ex.getMessage() != null ? ex.getMessage() : ex.toString());
            }
        });
    }

    private void testRdpConnection() {
        String host = hostField.getText().trim();
        if (host.isEmpty()) {
            JOptionPane.showMessageDialog(this,
                    I18nUtils.getString(I18nKeys.INDEX_DIALOG_ERR_HOST),
                    I18nUtils.getString(I18nKeys.COMMON_ERROR),
                    JOptionPane.ERROR_MESSAGE);
            hostField.requestFocusInWindow();
            return;
        }
        int port;
        try {
            port = Integer.parseInt(portField.getText().trim());
            if (port < 1 || port > 65535) {
                throw new NumberFormatException("Port out of range");
            }
        } catch (NumberFormatException e) {
            JOptionPane.showMessageDialog(this,
                    I18nUtils.getString(I18nKeys.INDEX_DIALOG_ERR_PORT),
                    I18nUtils.getString(I18nKeys.COMMON_ERROR),
                    JOptionPane.ERROR_MESSAGE);
            portField.requestFocusInWindow();
            return;
        }

        SessionConfig testCfg = new SessionConfig();
        testCfg.setProtocol(SessionConfig.PROTOCOL_RDP);
        testCfg.setName(nameField.getText().trim());
        testCfg.setHost(host);
        testCfg.setPort(port);
        testCfg.setUsername(usernameField.getText().trim());
        testCfg.setRdpDomain(rdpDomainField.getText().trim());
        testCfg.setJumpSessionId(getSelectedJumpSessionId());

        beginTestingUiState();
        AppExecutors.io().execute(() -> {
            try (ResolvedEndpoint ep = new SshTunnelEndpointResolver().resolve(testCfg)) {
                probeRdpEndpoint(ep.getConnectHost(), ep.getConnectPort(), 5000);
                finishTestConnection(testCfg, true, null);
            } catch (Exception ex) {
                finishTestConnection(testCfg, false, ex.getMessage() != null ? ex.getMessage() : ex.toString());
            }
        });
    }

    /**
     * 对目标 RDP 端口执行 TCP 连通性与标准 X.224 (TPKT/COTP) 协议握手探活。
     */
    public static void probeRdpEndpoint(String host, int port, int timeoutMs) throws IOException {
        try (Socket socket = new Socket()) {
            socket.connect(new InetSocketAddress(host, port), timeoutMs);
            socket.setSoTimeout(timeoutMs);
            // 标准 RDP X.224 Connection Request (TPKT v3, len=19, COTP CR + RDP_NEG_REQ)
            byte[] x224NegReq = new byte[]{
                    0x03, 0x00, 0x00, 0x13,
                    0x0E, (byte) 0xE0, 0x00, 0x00, 0x00, 0x00, 0x00,
                    0x01, 0x00, 0x08, 0x00, 0x03, 0x00, 0x00, 0x00
            };
            OutputStream out = socket.getOutputStream();
            out.write(x224NegReq);
            out.flush();

            InputStream in = socket.getInputStream();
            byte[] header = in.readNBytes(4);
            if (header.length < 4 || header[0] != 0x03) {
                throw new IOException("目标端口未返回有效的 RDP (TPKT/X.224) 握手响应");
            }
        }
    }

    private static String runProbeCommand(List<String> command, int timeoutSeconds) throws IOException {
        ProcessBuilder pb = new ProcessBuilder(command);
        pb.redirectErrorStream(true);
        Process proc = pb.start();
        CompletableFuture<byte[]> outputFuture = CompletableFuture.supplyAsync(() -> {
            try (InputStream is = proc.getInputStream()) {
                return is.readAllBytes();
            } catch (IOException ex) {
                return new byte[0];
            }
        }, AppExecutors.virtualIo());
        try {
            boolean finished = proc.waitFor(timeoutSeconds, TimeUnit.SECONDS);
            if (!finished) {
                proc.destroyForcibly();
                throw new IOException("探测命令超时 (" + timeoutSeconds + "s): " + String.join(" ", command));
            }
            byte[] bytes = outputFuture.get(2, TimeUnit.SECONDS);
            String output = new String(bytes, StandardCharsets.UTF_8).trim();
            if (proc.exitValue() != 0) {
                throw new IOException(output.isEmpty() ? ("命令退出码: " + proc.exitValue()) : output);
            }
            return output;
        } catch (InterruptedException ie) {
            proc.destroyForcibly();
            Thread.currentThread().interrupt();
            throw new IOException("探测命令被中断", ie);
        } catch (IOException ioe) {
            throw ioe;
        } catch (Exception ex) {
            throw new IOException("读取探测命令输出失败: " + ex.getMessage(), ex);
        } finally {
            if (proc.isAlive()) {
                proc.destroyForcibly();
            }
        }
    }

    private void populateSerialFields(SessionConfig config, String serialPort) {
        config.setProtocol(SessionConfig.PROTOCOL_SERIAL);
        config.setSerialPortName(serialPort);
        config.setHost(serialPort);
        config.setPort(0);
        Integer baud = serialBaudSelectBtn != null ? serialBaudSelectBtn.getSelectedItem() : null;
        config.setSerialBaudRate(baud != null ? baud : AppConstants.DEFAULT_SERIAL_BAUD_RATE);
        String framing = serialFramingSelectBtn != null && serialFramingSelectBtn.getSelectedItem() != null
                ? serialFramingSelectBtn.getSelectedItem() : "8N1";
        applyFramingCode(config, framing);
        String flow = serialFlowSelectBtn != null && serialFlowSelectBtn.getSelectedItem() != null
                ? serialFlowSelectBtn.getSelectedItem() : "NONE";
        config.setSerialFlowControl(flow);
        int lineDelay = serialLineDelaySpinner != null && serialLineDelaySpinner.getValue() instanceof Number num
                ? num.intValue() : 0;
        config.setSerialInterLineDelayMs(lineDelay);
        config.setSerialInterCharDelayMs(lineDelay >= 20 ? 2 : 0);
    }

    private static void applyFramingCode(SessionConfig config, String framing) {
        if ("7E1".equals(framing)) {
            config.setSerialDataBits(7);
            config.setSerialParity("EVEN");
            config.setSerialStopBits("1");
        } else if ("8E1".equals(framing)) {
            config.setSerialDataBits(8);
            config.setSerialParity("EVEN");
            config.setSerialStopBits("1");
        } else if ("8O1".equals(framing)) {
            config.setSerialDataBits(8);
            config.setSerialParity("ODD");
            config.setSerialStopBits("1");
        } else if ("8N2".equals(framing)) {
            config.setSerialDataBits(8);
            config.setSerialParity("NONE");
            config.setSerialStopBits("2");
        } else {
            config.setSerialDataBits(8);
            config.setSerialParity("NONE");
            config.setSerialStopBits("1");
        }
    }

    private static final DateTimeFormatter NOTIFICATION_TIME_FMT = DateTimeFormatter.ofPattern("yyyy/M/d HH:mm");

    /**
     * 将测试连接结果同步派发至右侧通知面板与通知徽标。
     */
    public static void postTestConnectionNotification(SessionConfig config, boolean success, String errorDetail) {
        String target;
        if (config != null && (config.isSerial() || config.isLocal() || config.isDocker() || config.isK8s())) {
            target = config.getDisplayName();
        } else {
            String host = config != null && config.getHost() != null ? config.getHost().trim() : "";
            int port = config != null ? config.getEffectivePort() : AppConstants.DEFAULT_SSH_PORT;
            String user = config != null && config.getUsername() != null ? config.getUsername().trim() : "";
            String name = config != null && config.getName() != null ? config.getName().trim() : "";
            String endpoint = (user.isEmpty() ? "" : user + "@") + host + ":" + port;
            target = (!name.isEmpty() && !name.equals(host)) ? name + " (" + endpoint + ")" : endpoint;
        }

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

    /**
     * 打开新建 SSH 会话对话框并预填目标主机地址与端口（供 QuickPing 等运维发现工具一键建连使用）。
     *
     * @param owner         父窗口
     * @param host          预填主机 IP 或域名
     * @param port          预填端口（<= 0 时使用默认 SSH 端口）
     * @param defaultFolder 默认归属分类
     * @return 保存成功后的会话配置，取消返回 null
     */
    public static SessionConfig showNewSessionWithHost(Window owner, String host, int port, String defaultFolder) {
        NewSessionDialog dialog = new NewSessionDialog(owner, null, defaultFolder);
        if (host != null && !host.isBlank()) {
            String trimmed = host.trim();
            dialog.hostField.setText(trimmed);
            dialog.nameField.setText(trimmed);
        }
        if (port > 0 && port <= 65535) {
            dialog.portField.setText(String.valueOf(port));
        }
        dialog.setVisible(true);
        return dialog.resultConfig;
    }

    private boolean saveSession(SessionConfig existingConfig) {
        int idx = protocolSelectBtn != null ? protocolSelectBtn.getSelectedIndex() : 0;
        boolean isLocal = idx == 1;
        boolean isDocker = idx == 2;
        boolean isK8s = idx == 3;
        boolean isSerial = idx == 4;
        boolean isVnc = idx == 5;
        boolean isRdp = idx == 6;
        String name = nameField.getText().trim();
        String folder = folderSelectBtn.getSelectedItem();

        SessionConfig config = existingConfig != null ? existingConfig : new SessionConfig();
        if (name.isEmpty()) {
            if (isLocal) name = "Local Terminal";
            else if (isDocker) name = "Docker Container";
            else if (isK8s) name = "Kubernetes Pod";
            else if (isSerial) name = "Serial Console";
            else if (isVnc) name = "VNC Desktop";
            else if (isRdp) name = "RDP Desktop";
            else name = "Unnamed Session";
        }
        config.setName(name);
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
            config.setPrivateKeyPassphrase(null);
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
            config.setPrivateKeyPassphrase(null);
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
            config.setPrivateKeyPassphrase(null);
            config.setJumpSessionId(null);
            config.setPortForwardRules(null);
        } else if (isSerial) {
            String sp = serialPortField.getText().trim();
            if (sp.isEmpty()) {
                JOptionPane.showMessageDialog(this, I18nUtils.getString(I18nKeys.SERIAL_ERR_PORT_EMPTY),
                        I18nUtils.getString(I18nKeys.COMMON_ERROR), JOptionPane.ERROR_MESSAGE);
                return false;
            }
            populateSerialFields(config, sp);
            config.setUsername(null);
            config.setPassword(null);
            config.setPrivateKeyPath(null);
            config.setPrivateKeyPassphrase(null);
            config.setJumpSessionId(null);
            config.setPortForwardRules(null);
        } else if (isVnc || isRdp) {
            String host = hostField.getText().trim();
            if (host.isEmpty()) {
                JOptionPane.showMessageDialog(this, I18nUtils.getString(I18nKeys.INDEX_DIALOG_ERR_HOST),
                        I18nUtils.getString(I18nKeys.COMMON_ERROR), JOptionPane.ERROR_MESSAGE);
                return false;
            }
            int port;
            try {
                port = Integer.parseInt(portField.getText().trim());
            } catch (NumberFormatException e) {
                JOptionPane.showMessageDialog(this, I18nUtils.getString(I18nKeys.INDEX_DIALOG_ERR_PORT),
                        I18nUtils.getString(I18nKeys.COMMON_ERROR), JOptionPane.ERROR_MESSAGE);
                return false;
            }
            config.setProtocol(isVnc ? SessionConfig.PROTOCOL_VNC : SessionConfig.PROTOCOL_RDP);
            config.setHost(host);
            config.setPort(port);
            config.setUsername(usernameField.getText().trim());
            config.setPassword(new String(passwordField.getPassword()));
            config.setPrivateKeyPath(null);
            config.setPrivateKeyPassphrase(null);
            config.setJumpSessionId(getSelectedJumpSessionId());
            config.setPortForwardRules(null);
            config.setRemoteDesktopColorDepth(getSelectedDesktopColorDepth());
            String companionId = getSelectedCompanionSshSessionId();
            config.setCompanionSshSessionId(companionId);
            if (companionId.isEmpty()) {
                String sshPortText = companionSshPortField != null ? companionSshPortField.getText().trim() : "";
                if (sshPortText.isEmpty()) {
                    config.setCompanionSshPort(AppConstants.DEFAULT_SSH_PORT);
                } else {
                    try {
                        int companionPort = Integer.parseInt(sshPortText);
                        if (companionPort < 1 || companionPort > 65535) {
                            throw new NumberFormatException("out of range");
                        }
                        config.setCompanionSshPort(companionPort);
                    } catch (NumberFormatException e) {
                        JOptionPane.showMessageDialog(this, I18nUtils.getString(I18nKeys.INDEX_DIALOG_ERR_PORT),
                                I18nUtils.getString(I18nKeys.COMMON_ERROR), JOptionPane.ERROR_MESSAGE);
                        return false;
                    }
                }
            } else {
                config.setCompanionSshPort(AppConstants.DEFAULT_SSH_PORT);
            }
            if (isRdp) {
                config.setRdpDomain(rdpDomainField.getText().trim());
                String res = desktopResolutionSelectBtn.getSelectedItem();
                config.setRdpResolution(res != null ? res : "1600x1080");
                config.setRdpSharedDriveEnabled(rdpSharedDriveCheckBox == null || rdpSharedDriveCheckBox.isSelected());
            }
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
                config.setPrivateKeyPassphrase(null);
            } else {
                config.setPrivateKeyPath(keyFilePathField.getText().trim());
                config.setPrivateKeyPassphrase(readKeyPassphraseInput());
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

    private void togglePasswordVisibility() {
        if (passwordField == null || passwordRevealBtn == null) {
            return;
        }
        boolean hidden = passwordField.getEchoChar() != (char) 0;
        if (hidden) {
            passwordField.setEchoChar((char) 0);
            passwordRevealBtn.setIcon(AppIcons.EYE.get(AppIcons.SIZE_SMALL, ThemeUtils.getInfoColor()));
            passwordRevealBtn.setToolTipText(I18nUtils.getString(I18nKeys.INDEX_DIALOG_PASSWORD_HIDE));
        } else {
            passwordField.setEchoChar(passwordDefaultEchoChar);
            passwordRevealBtn.setIcon(AppIcons.EYE_CLOSE.get(
                    AppIcons.SIZE_SMALL, UIManager.getColor("Label.disabledForeground")));
            passwordRevealBtn.setToolTipText(I18nUtils.getString(I18nKeys.INDEX_DIALOG_PASSWORD_SHOW));
        }
    }

    private void onBrowsePrivateKey() {
        if (PopupMenuUtils.shouldBlockPopupReopen(browseBtn)) {
            return;
        }
        List<KeyConfig> managedKeys = loadManagedKeys();
        if (managedKeys.isEmpty()) {
            openNativePrivateKeyChooser();
            return;
        }
        JPopupMenu menu = buildPrivateKeyBrowseMenu(managedKeys);
        PopupMenuUtils.installToggleListener(menu, browseBtn);
        menu.show(browseBtn, 0, browseBtn.getHeight() + 2);
    }

    private List<KeyConfig> loadManagedKeys() {
        KeyRepository keyRepo = AppContext.getService(KeyRepository.class);
        if (keyRepo == null) {
            return List.of();
        }
        List<KeyConfig> all = keyRepo.findAll();
        if (all == null || all.isEmpty()) {
            return List.of();
        }
        List<KeyConfig> valid = new ArrayList<>();
        for (KeyConfig key : all) {
            if (key != null && key.getPath() != null && !key.getPath().isBlank()) {
                valid.add(key);
            }
        }
        return valid;
    }

    /**
     * 构建「浏览...」与 SSH 密钥管理联动的下拉选择菜单：
     * 上方列出密钥管理中已维护的所有密钥（支持一键选中并同步口令），下方提供系统原生文件管理器入口。
     */
    public JPopupMenu buildPrivateKeyBrowseMenu(List<KeyConfig> managedKeys) {
        JPopupMenu menu = new JPopupMenu();
        String currentPath = keyFilePathField != null ? keyFilePathField.getText().trim() : "";

        JMenuItem header = new JMenuItem(I18nUtils.getString(I18nKeys.INDEX_DIALOG_BROWSE_FROM_KEY_MANAGER));
        header.setEnabled(false);
        header.setFont(FontUtils.getUIFont(Font.BOLD, 11.5f));
        menu.add(header);

        for (KeyConfig key : managedKeys) {
            if (key == null || key.getPath() == null || key.getPath().isBlank()) {
                continue;
            }
            String keyPath = key.getPath().trim();
            boolean isSelected = !currentPath.isEmpty() && currentPath.equals(keyPath);
            Icon icon = isSelected
                    ? AppIcons.CHECK_ROUNDED.get(AppIcons.SIZE_SMALL, ThemeUtils.getInfoColor())
                    : AppIcons.KEY.get(AppIcons.SIZE_SMALL);
            JMenuItem item = PopupMenuUtils.createMenuItem(
                    formatManagedKeyMenuLabel(key),
                    icon,
                    evt -> applyManagedKeySelection(key)
            );
            if (isSelected) {
                item.setFont(FontUtils.getUIFont(Font.BOLD, 12.5f));
            }
            item.setToolTipText(keyPath);
            menu.add(item);
        }

        menu.addSeparator();
        menu.add(PopupMenuUtils.createMenuItem(
                I18nUtils.getString(I18nKeys.INDEX_DIALOG_BROWSE_LOCAL_FILE),
                AppIcons.FOLDER,
                evt -> openNativePrivateKeyChooser()
        ));
        return menu;
    }

    private void applyManagedKeySelection(KeyConfig key) {
        if (key == null || key.getPath() == null || key.getPath().isBlank()) {
            return;
        }
        keyFilePathField.setText(key.getPath().trim());
        String encPass = key.getEncryptedPassphrase();
        if (keyPassphraseField != null && encPass != null && !encPass.isBlank()) {
            char[] cur = keyPassphraseField.getPassword();
            boolean isBlank = cur == null || cur.length == 0;
            if (cur != null) {
                Arrays.fill(cur, '\0');
            }
            if (isBlank) {
                String plain = PasswordCrypto.isEncrypted(encPass)
                        ? PasswordCrypto.tryDecrypt(encPass).orElse("")
                        : encPass;
                if (!plain.isEmpty()) {
                    keyPassphraseField.setText(plain);
                }
            }
        }
    }

    private void openNativePrivateKeyChooser() {
        File initialDir = NativeFileChooser.resolveSshKeyInitialDirectory(keyFilePathField.getText());
        NativeFileChooser.builder(NativeFileChooser.Mode.OPEN_FILE)
                .title(I18nUtils.getString(I18nKeys.KEYMANAGER_CHOOSER_TITLE))
                .initialDirectory(initialDir)
                .showHidden(true)
                .showSingle(this)
                .ifPresent(file -> keyFilePathField.setText(file.getAbsolutePath()));
    }

    static String formatManagedKeyMenuLabel(KeyConfig key) {
        String name = key.getName() != null ? key.getName().trim() : "";
        String path = key.getPath() != null ? key.getPath().trim() : "";
        String fileName = path.isEmpty() ? "" : new File(path).getName();
        if (name.isEmpty()) {
            return fileName.isEmpty() ? path : fileName;
        }
        if (fileName.isEmpty() || name.equals(fileName)) {
            return name;
        }
        return name + "  (" + fileName + ")";
    }

    private void updateKeyPassphraseVisibility(boolean isSsh) {
        boolean showKeyPassphrase = isSsh
                && authTypeSelectBtn != null
                && authTypeSelectBtn.getSelectedIndex() == 1;
        if (lblKeyPassphrase != null) {
            lblKeyPassphrase.setVisible(showKeyPassphrase);
        }
        if (keyPassphraseField != null) {
            keyPassphraseField.setVisible(showKeyPassphrase);
        }
    }

    private String readKeyPassphraseInput() {
        if (keyPassphraseField == null) {
            return null;
        }
        char[] chars = keyPassphraseField.getPassword();
        if (chars == null || chars.length == 0) {
            return null;
        }
        try {
            return new String(chars);
        } finally {
            Arrays.fill(chars, '\0');
        }
    }

    private void toggleKeyPassphraseVisibility() {
        if (keyPassphraseField == null || keyPassphraseRevealBtn == null) {
            return;
        }
        boolean hidden = keyPassphraseField.getEchoChar() != (char) 0;
        if (hidden) {
            keyPassphraseField.setEchoChar((char) 0);
            keyPassphraseRevealBtn.setIcon(AppIcons.EYE.get(AppIcons.SIZE_SMALL, ThemeUtils.getInfoColor()));
            keyPassphraseRevealBtn.setToolTipText(I18nUtils.getString(I18nKeys.INDEX_DIALOG_PASSWORD_HIDE));
        } else {
            keyPassphraseField.setEchoChar(keyPassphraseDefaultEchoChar);
            keyPassphraseRevealBtn.setIcon(AppIcons.EYE_CLOSE.get(
                    AppIcons.SIZE_SMALL, UIManager.getColor("Label.disabledForeground")));
            keyPassphraseRevealBtn.setToolTipText(I18nUtils.getString(I18nKeys.INDEX_DIALOG_PASSWORD_SHOW));
        }
    }

    public JPasswordField getPasswordField() {
        return passwordField;
    }

    public JButton getPasswordRevealBtn() {
        return passwordRevealBtn;
    }

    public JTextField getKeyFilePathField() {
        return keyFilePathField;
    }

    public JPasswordField getKeyPassphraseField() {
        return keyPassphraseField;
    }

    public JButton getKeyPassphraseRevealBtn() {
        return keyPassphraseRevealBtn;
    }

    public JTextField getSerialPortField() {
        return serialPortField;
    }

    public DropdownSelectButton<String> getSerialPresetSelectBtn() {
        return serialPresetSelectBtn;
    }

    public DropdownSelectButton<Integer> getSerialBaudSelectBtn() {
        return serialBaudSelectBtn;
    }

    public JSpinner getSerialLineDelaySpinner() {
        return serialLineDelaySpinner;
    }

    public DialogTitleBarPanel getTitleBarPanel() {
        return titleBarPanel;
    }

    public JScrollPane getFormScrollPane() {
        return formScrollPane;
    }

    /**
     * 表单滚动容器（对齐 SettingsDialog.ScrollableFormWrapper）：
     * 宽度始终贴合视口（禁止横向滚动），高度按表单自然内容伸展，超出窗口时由外层贴边垂直滚动条平滑承载。
     */
    private static final class ScrollableFormWrapper extends JPanel implements Scrollable {
        ScrollableFormWrapper(LayoutManager layout) {
            super(layout);
        }

        @Override
        public Dimension getPreferredScrollableViewportSize() {
            return getPreferredSize();
        }

        @Override
        public int getScrollableUnitIncrement(Rectangle visibleRect, int orientation, int direction) {
            return 20;
        }

        @Override
        public int getScrollableBlockIncrement(Rectangle visibleRect, int orientation, int direction) {
            return 60;
        }

        @Override
        public boolean getScrollableTracksViewportWidth() {
            return true;
        }

        @Override
        public boolean getScrollableTracksViewportHeight() {
            return false;
        }
    }
}
