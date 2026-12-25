package com.jgl.bovinishell.ui.sync;

import com.formdev.flatlaf.FlatClientProperties;
import com.jgl.bovinishell.config.AppConfig;
import com.jgl.bovinishell.config.AppConstants;
import com.jgl.bovinishell.config.AppIcons;
import com.jgl.bovinishell.config.CloudSyncConfig;
import com.jgl.bovinishell.config.I18nKeys;
import com.jgl.bovinishell.core.AppContext;
import com.jgl.bovinishell.core.AppExecutors;
import com.jgl.bovinishell.core.EventBusManager;
import com.jgl.bovinishell.core.event.CloudSyncStateEvent;
import com.jgl.bovinishell.repository.ConfigRepository;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import com.jgl.bovinishell.service.ConfigImportExportService.ImportResult;
import com.jgl.bovinishell.service.ConfigImportExportService.ImportStrategy;
import com.jgl.bovinishell.sync.CloudSyncService;
import com.jgl.bovinishell.sync.git.GitEnvironmentService;
import com.jgl.bovinishell.sync.model.CloudSyncProviderType;
import com.jgl.bovinishell.sync.model.RepoMetadata;
import com.jgl.bovinishell.sync.model.SyncPlainSnapshot;
import com.jgl.bovinishell.sync.model.SyncResult;
import com.jgl.bovinishell.sync.model.SyncStatus;
import com.jgl.bovinishell.sync.provider.impl.GitRepoContentsSyncProvider;
import com.jgl.bovinishell.sync.snapshot.SyncSnapshotAssembler;
import com.jgl.bovinishell.ui.MainWindow;
import com.jgl.bovinishell.ui.components.DropdownSelectButton;
import com.jgl.bovinishell.ui.components.TitledSeparator;
import com.jgl.bovinishell.ui.dialog.GitCommitDialog;
import com.jgl.bovinishell.utils.FontUtils;
import com.jgl.bovinishell.utils.I18nUtils;
import com.jgl.bovinishell.utils.NativeFileChooser;
import com.jgl.bovinishell.utils.ThemeUtils;
import com.jgl.bovinishell.utils.ToastUtils;

import javax.swing.BorderFactory;
import javax.swing.Box;
import javax.swing.BoxLayout;
import javax.swing.JButton;
import javax.swing.JCheckBox;
import javax.swing.JComponent;
import javax.swing.JLabel;
import javax.swing.JOptionPane;
import javax.swing.JPanel;
import javax.swing.JPasswordField;
import javax.swing.JTextField;
import javax.swing.Scrollable;
import javax.swing.SwingUtilities;
import javax.swing.UIManager;
import javax.swing.border.EmptyBorder;
import java.awt.BorderLayout;
import java.awt.CardLayout;
import java.awt.Color;
import java.awt.Component;
import java.awt.Cursor;
import java.awt.Dimension;
import java.awt.Font;
import java.awt.GridBagConstraints;
import java.awt.GridBagLayout;
import java.awt.GridLayout;
import java.awt.Insets;
import java.awt.Rectangle;
import java.awt.Window;
import java.beans.Beans;
import java.io.File;
import java.text.MessageFormat;
import java.util.List;
import java.util.concurrent.CompletableFuture;
import java.util.function.Consumer;
import com.jgl.bovinishell.core.event.GitTaskProgressEvent;
import com.jgl.bovinishell.sync.provider.impl.GitNativeSyncProvider;
import java.awt.GraphicsEnvironment;
import java.awt.event.FocusAdapter;
import java.awt.event.FocusEvent;
import java.util.Locale;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicReference;
import java.util.function.Supplier;
import javax.swing.SwingConstants;

/**
 * 系统设置中心内的「云端同步 (Cloud Sync)」专属配置与交互面板。
 * <p>
 * 支持切换 GitHub/Gitee Gist、GitHub/Gitee 私有仓库、WebDAV 及 iCloud Drive 本地云盘目录，
 * 内置零知识主密码配置、同步范围精细勾选及一键智能同步/推送/拉取/备份恢复操作。
 */
@SuppressWarnings({"DuplicatedCode", "SpellCheckingInspection"})
public class CloudSyncSettingsPanel extends JPanel implements Scrollable {
    private static final Logger log = LoggerFactory.getLogger(CloudSyncSettingsPanel.class);
    private static final String SUBCARD_GIST = "subcard_gist";
    private static final String SUBCARD_REPO = "subcard_repo";
    private static final String SUBCARD_GIT_NATIVE = "subcard_git_native";
    private static final String SUBCARD_WEBDAV = "subcard_webdav";
    private static final String SUBCARD_LOCAL = "subcard_local";

    private static final float LABEL_FONT_SIZE = 12.5f;

    // 标准化表单栅格尺寸常数 (遵循 macOS HIG 与 IntelliJ IDEA 严苛对齐体系)
    private static final int STANDARD_LABEL_WIDTH = 140;
    private static final int STANDARD_FIELD_WIDTH = 320;
    private static final int COMPACT_FIELD_WIDTH = 160;

    private final Window ownerWindow;
    private EventBusManager.Subscription syncStateSubscription;

    // 顶部状态与快捷按钮（所有 Git 同步/拉取/推送操作统一收敛至左侧 Commit 与底部 Git Log & Console，此处仅保留测试连接）
    private JCheckBox enabledCheckBox;
    private JLabel statusBadgeLabel;
    private JButton testConnBtn;
    private JPanel statusActionRow;

    // 存储后端切换
    private DropdownSelectButton<CloudSyncProviderType> providerSelectBtn;
    private CardLayout providerCardLayout;
    private JPanel providerCardsPanel;

    // Gist 表单控件
    private JPasswordField gistTokenField;
    private JTextField gistIdField;

    // 私有 Git 仓库表单控件 (REST API)
    private JPasswordField repoTokenField;
    private JTextField repoRemoteUrlField;
    private JButton fetchRepoInfoBtn;
    private JTextField repoOwnerField;
    private JTextField repoNameField;
    private JTextField repoBranchField;
    private JTextField repoPathField;

    // 通用原生 Git 仓库表单控件 (SSH / HTTPS / Local CLI)
    private JTextField gitRemoteUrlField;
    private JButton fetchGitNativeInfoBtn;
    private JTextField gitNativeBranchField;
    private JTextField gitLocalDirField;
    private JButton browseGitLocalDirBtn;

    // 本机 Git 运行环境检测卡片控件（参考 IDEA Git 架构）
    private JTextField gitExecPathField;
    private JButton browseGitExecBtn;
    private JButton testGitBtn;
    private JLabel gitStatusBadgeLabel;
    private JTextField gitAuthorField;
    private JTextField gitCommitTemplateField;
    private JCheckBox gitShowCommitDialogCheckBox;

    // WebDAV 表单控件
    private JTextField webDavUrlField;
    private JTextField webDavUserField;
    private JPasswordField webDavPassField;
    private JTextField webDavDirField;

    // iCloud Drive / 本地目录控件
    private JTextField localFolderField;
    private JButton browseLocalBtn;
    private JButton locateICloudBtn;

    // 端到端加密区控件
    private JLabel masterPasswordLabel;
    private JPasswordField masterPasswordField;
    private JButton masterPasswordEyeBtn;
    private char masterPasswordDefaultEchoChar;
    private JTextField deviceNameField;
    private DropdownSelectButton<String> cipherSuiteSelectBtn;

    // 同步范围与自动化复选框
    private JCheckBox syncSessionsCheckBox;
    private JCheckBox syncProjectsCheckBox;
    private JCheckBox syncKeysCheckBox;
    private JCheckBox includeKeyFilesCheckBox;
    private JCheckBox syncCommandsCheckBox;
    private JCheckBox syncHistoryCheckBox;
    private JCheckBox syncOnStartupCheckBox;
    private JCheckBox autoPushOnChangeCheckBox;

    private static volatile boolean autoSyncOnApplyEnabled = true;

    private boolean userExplicitlyUncheckedEnabled = false;
    private boolean wasConfiguredOnLoad = false;
    private boolean wasEnabledOnLoad = false;
    private String remoteIdentityOnLoad = "";
    private boolean fetchedMetadataInSession = false;
    private Runnable onAutoPopulatedCallback;
    private final Consumer<CloudSyncStateEvent> stateEventSubscriber = this::onSyncStateEvent;

    public static void setAutoSyncOnApplyEnabled(boolean enabled) {
        autoSyncOnApplyEnabled = enabled;
    }

    public void setOnAutoPopulatedCallback(Runnable callback) {
        this.onAutoPopulatedCallback = callback;
    }

    /**
     * 构造云同步设置面板。
     *
     * @param ownerWindow 所属设置窗口
     */
    public CloudSyncSettingsPanel(Window ownerWindow) {
        this.ownerWindow = ownerWindow;
        initComponents();
        if (!Beans.isDesignTime()) {
            initEvents();
        }
    }

    private void initComponents() {
        setLayout(new BorderLayout());
        setOpaque(false);
        setBorder(new EmptyBorder(4, 16, 16, 16));

        JPanel form = new JPanel(new GridBagLayout());
        form.setOpaque(false);
        GridBagConstraints gbc = new GridBagConstraints();
        gbc.gridx = 0;
        gbc.weightx = 1.0;
        gbc.fill = GridBagConstraints.HORIZONTAL;
        gbc.anchor = GridBagConstraints.WEST;

        // ==================== 1. 同步状态与快捷操作 ====================
        gbc.gridy = 0;
        gbc.insets = new Insets(4, 0, 6, 0);
        form.add(new TitledSeparator(I18nUtils.getString(I18nKeys.CLOUD_SYNC_SECTION_STATUS)), gbc);

        gbc.gridy = 1;
        gbc.insets = new Insets(2, 0, 8, 0);
        form.add(createStatusBannerCard(), gbc);

        // ==================== 2. 无服务器存储后端配置 ====================
        gbc.gridy = 2;
        gbc.insets = new Insets(8, 0, 6, 0);
        form.add(new TitledSeparator(I18nUtils.getString(I18nKeys.CLOUD_SYNC_SECTION_PROVIDER)), gbc);

        gbc.gridy = 3;
        gbc.insets = new Insets(2, 0, 8, 0);
        form.add(createProviderConfigCard(), gbc);

        // ==================== 2.1 本机 Git 运行环境（参考 IDEA Git 架构） ====================
        gbc.gridy = 4;
        gbc.insets = new Insets(8, 0, 6, 0);
        form.add(new TitledSeparator(I18nUtils.getString(I18nKeys.CLOUD_SYNC_GIT_SECTION_TITLE)), gbc);

        gbc.gridy = 5;
        gbc.insets = new Insets(2, 0, 8, 0);
        form.add(createGitEnvCard(), gbc);

        // ==================== 3. 零知识端到端加密 ====================
        gbc.gridy = 6;
        gbc.insets = new Insets(8, 0, 6, 0);
        form.add(new TitledSeparator(I18nUtils.getString(I18nKeys.CLOUD_SYNC_SECTION_CRYPTO)), gbc);

        gbc.gridy = 7;
        gbc.insets = new Insets(2, 0, 8, 0);
        form.add(createCryptoFormPanel(), gbc);

        // ==================== 4. 同步范围与自动化策略 ====================
        gbc.gridy = 8;
        gbc.insets = new Insets(8, 0, 6, 0);
        form.add(new TitledSeparator(I18nUtils.getString(I18nKeys.CLOUD_SYNC_SECTION_SCOPE)), gbc);

        gbc.gridy = 9;
        gbc.insets = new Insets(2, 0, 8, 0);
        form.add(createScopeAndAutomationCard(), gbc);

        add(form, BorderLayout.NORTH);
        updateMasterPasswordState(providerSelectBtn.getSelectedItem());
    }

    private JPanel createStatusBannerCard() {
        JPanel card = new JPanel(new BorderLayout(0, 8));
        card.setOpaque(false);
        card.setBorder(BorderFactory.createCompoundBorder(
                BorderFactory.createLineBorder(ThemeUtils.getHeaderSeparatorColor(), 1, true),
                new EmptyBorder(10, 12, 10, 12)
        ));

        JPanel topRow = new JPanel(new BorderLayout(12, 0));
        topRow.setOpaque(false);

        enabledCheckBox = createStyledCheckBox(I18nUtils.getString(I18nKeys.CLOUD_SYNC_ENABLE_CHECKBOX));
        enabledCheckBox.setFont(FontUtils.getUIFont(Font.BOLD, LABEL_FONT_SIZE));
        topRow.add(enabledCheckBox, BorderLayout.WEST);

        statusBadgeLabel = new JLabel(I18nUtils.getString(I18nKeys.CLOUD_SYNC_STATUS_DISABLED)) {
            @Override
            public Dimension getPreferredSize() {
                Dimension d = super.getPreferredSize();
                // 限制首选宽度上限，防止长错误文本撑宽外层 ScrollPane 或与左侧复选框重叠
                return new Dimension(Math.min(d.width, 280), d.height);
            }
        };
        statusBadgeLabel.setIcon(AppIcons.CLOUD_SYNC.get(AppIcons.SIZE_SMALL, UIManager.getColor("Label.disabledForeground")));
        statusBadgeLabel.setFont(FontUtils.getUIFont(Font.PLAIN, 12f));
        statusBadgeLabel.setForeground(UIManager.getColor("Label.disabledForeground"));
        statusBadgeLabel.setHorizontalAlignment(SwingConstants.RIGHT);
        statusBadgeLabel.setMinimumSize(new Dimension(0, 20));
        topRow.add(statusBadgeLabel, BorderLayout.CENTER);
        card.add(topRow, BorderLayout.NORTH);

        statusActionRow = new JPanel();
        statusActionRow.setLayout(new BoxLayout(statusActionRow, BoxLayout.X_AXIS));
        statusActionRow.setOpaque(false);

        Color iconFg = UIManager.getColor("Button.foreground");
        testConnBtn = createActionButton(I18nUtils.getString(I18nKeys.CLOUD_SYNC_BTN_TEST),
                AppIcons.FLASH, iconFg, false);
        statusActionRow.add(testConnBtn);
        card.add(statusActionRow, BorderLayout.SOUTH);

        return card;
    }

    private JPanel createProviderConfigCard() {
        JPanel card = new JPanel(new GridBagLayout());
        card.setOpaque(false);
        card.setBorder(BorderFactory.createCompoundBorder(
                BorderFactory.createLineBorder(ThemeUtils.getHeaderSeparatorColor(), 1, true),
                new EmptyBorder(8, 12, 8, 12)
        ));

        providerSelectBtn = new DropdownSelectButton<>(new CloudSyncProviderType[]{
                CloudSyncProviderType.GITHUB_REPO,
                CloudSyncProviderType.GITEE_REPO,
                CloudSyncProviderType.GITLAB_REPO
        });
        providerSelectBtn.setPreferredSize(new Dimension(STANDARD_FIELD_WIDTH, 30));
        providerSelectBtn.setPopupDirection(DropdownSelectButton.PopupDirection.DOWN);

        addFormRow(card, 0, I18nUtils.getString(I18nKeys.CLOUD_SYNC_PROVIDER_LABEL), providerSelectBtn);

        providerCardLayout = new CardLayout();
        providerCardsPanel = new JPanel(providerCardLayout);
        providerCardsPanel.setOpaque(false);
        providerCardsPanel.add(createGistSubForm(), SUBCARD_GIST);
        providerCardsPanel.add(createRepoSubForm(), SUBCARD_REPO);
        providerCardsPanel.add(createGitNativeSubForm(), SUBCARD_GIT_NATIVE);
        providerCardsPanel.add(createWebDavSubForm(), SUBCARD_WEBDAV);
        providerCardsPanel.add(createLocalFolderSubForm(), SUBCARD_LOCAL);

        GridBagConstraints cardsGbc = new GridBagConstraints();
        cardsGbc.gridx = 0;
        cardsGbc.gridy = 1;
        cardsGbc.gridwidth = 2;
        cardsGbc.weightx = 1.0;
        cardsGbc.fill = GridBagConstraints.HORIZONTAL;
        cardsGbc.insets = new Insets(2, 0, 0, 0);
        card.add(providerCardsPanel, cardsGbc);

        return card;
    }

    private JPanel createGistSubForm() {
        JPanel p = new JPanel(new GridBagLayout());
        p.setOpaque(false);

        gistTokenField = createPasswordField();
        gistIdField = createTextField(STANDARD_FIELD_WIDTH);

        addFormRow(p, 0, I18nUtils.getString(I18nKeys.CLOUD_SYNC_FIELD_TOKEN), wrapPasswordWithEye(gistTokenField));
        addFormRow(p, 1, I18nUtils.getString(I18nKeys.CLOUD_SYNC_FIELD_GIST_ID), gistIdField);
        return p;
    }

    private JPanel createRepoSubForm() {
        JPanel p = new JPanel(new GridBagLayout());
        p.setOpaque(false);

        repoTokenField = createPasswordField();

        repoRemoteUrlField = createTextField(0);
        repoRemoteUrlField.putClientProperty(FlatClientProperties.PLACEHOLDER_TEXT,
                I18nUtils.getString(I18nKeys.CLOUD_SYNC_PLACEHOLDER_REPO_URL));

        fetchRepoInfoBtn = new JButton(I18nUtils.getString(I18nKeys.CLOUD_SYNC_BTN_FETCH_REPO_INFO));
        fetchRepoInfoBtn.setFont(FontUtils.getUIFont(Font.PLAIN, 12f));
        fetchRepoInfoBtn.setPreferredSize(new Dimension(84, 30));
        fetchRepoInfoBtn.setMinimumSize(new Dimension(84, 30));
        fetchRepoInfoBtn.setFocusable(false);
        fetchRepoInfoBtn.setCursor(Cursor.getPredefinedCursor(Cursor.HAND_CURSOR));
        fetchRepoInfoBtn.setIcon(AppIcons.DOWNLOAD.get(AppIcons.SIZE_SMALL, ThemeUtils.getInfoColor()));

        JPanel repoUrlBox = createInputWithActionBox(repoRemoteUrlField, fetchRepoInfoBtn);

        repoOwnerField = createTextField(STANDARD_FIELD_WIDTH);
        repoOwnerField.putClientProperty(FlatClientProperties.PLACEHOLDER_TEXT,
                I18nUtils.getString(I18nKeys.CLOUD_SYNC_PLACEHOLDER_REPO_OWNER));
        repoNameField = createTextField(STANDARD_FIELD_WIDTH);
        repoNameField.putClientProperty(FlatClientProperties.PLACEHOLDER_TEXT,
                I18nUtils.getString(I18nKeys.CLOUD_SYNC_PLACEHOLDER_REPO_NAME));
        repoBranchField = createTextField(COMPACT_FIELD_WIDTH);
        repoBranchField.setText(AppConstants.DEFAULT_CLOUD_SYNC_BRANCH);
        repoPathField = createTextField(STANDARD_FIELD_WIDTH);
        repoPathField.setText(AppConstants.CLOUD_SYNC_VAULT_FILENAME);

        fetchRepoInfoBtn.addActionListener(e -> fetchRepoMetadataFromUi(true));

        repoRemoteUrlField.addFocusListener(new FocusAdapter() {
            @Override
            public void focusLost(FocusEvent e) {
                parseRepoUrlAndFetchIfNeeded();
            }
        });
        repoRemoteUrlField.addActionListener(e -> fetchRepoMetadataFromUi(true));

        repoTokenField.addFocusListener(new FocusAdapter() {
            @Override
            public void focusLost(FocusEvent e) {
                String token = new String(repoTokenField.getPassword()).trim();
                if (!token.isBlank() && !repoRemoteUrlField.getText().trim().isBlank()) {
                    fetchRepoMetadataFromUi(false);
                }
            }
        });

        FocusAdapter repoUrlAdapter = new FocusAdapter() {
            @Override
            public void focusLost(FocusEvent e) {
                splitRepoUrlIfNeeded();
            }
        };
        repoOwnerField.addFocusListener(repoUrlAdapter);
        repoNameField.addFocusListener(repoUrlAdapter);

        // 防御性纠错：如果用户误将远端仓库地址粘贴到同步存储文件输入框中，自动纠正
        repoPathField.addFocusListener(new FocusAdapter() {
            @Override
            public void focusLost(FocusEvent e) {
                String val = repoPathField.getText().trim();
                if (val.contains("github.com") || val.contains("gitee.com") || val.contains("gitlab.com")
                        || (val.contains("://") && val.endsWith(".git"))
                        || val.startsWith("git@")) {
                    repoRemoteUrlField.setText(val);
                    repoPathField.setText(AppConstants.CLOUD_SYNC_VAULT_FILENAME);
                    parseRepoUrlAndFetchIfNeeded();
                }
            }
        });

        // 栅格垂直排版：优化后更直观的自上而下层级配置顺序
        // 0. 个人访问令牌
        addFormRow(p, 0, I18nUtils.getString(I18nKeys.CLOUD_SYNC_FIELD_TOKEN), wrapPasswordWithEye(repoTokenField));
        // 1. 远端仓库路径 (含远端地址输入框与拉取信息按钮)
        addFormRow(p, 1, I18nUtils.getString(I18nKeys.CLOUD_SYNC_FIELD_REPO_REMOTE_URL), repoUrlBox);
        // 2. 仓库所属者 (拉取后自动填充)
        addFormRow(p, 2, I18nUtils.getString(I18nKeys.CLOUD_SYNC_FIELD_REPO_OWNER), repoOwnerField);
        // 3. 仓库名称 (拉取后自动填充)
        addFormRow(p, 3, I18nUtils.getString(I18nKeys.CLOUD_SYNC_FIELD_REPO_NAME), repoNameField);
        // 4. 分支名称 (拉取后自动识别默认分支)
        addFormRow(p, 4, I18nUtils.getString(I18nKeys.CLOUD_SYNC_FIELD_REPO_BRANCH), repoBranchField);
        // 5. 同步存储文件 (默认 bovinishell-vault.json)
        addFormRow(p, 5, I18nUtils.getString(I18nKeys.CLOUD_SYNC_FIELD_REPO_PATH), repoPathField);
        return p;
    }

    private JPanel createGitNativeSubForm() {
        JPanel p = new JPanel(new GridBagLayout());
        p.setOpaque(false);

        gitRemoteUrlField = createTextField(0);
        gitRemoteUrlField.putClientProperty(FlatClientProperties.PLACEHOLDER_TEXT,
                "git@github.com:username/bovini-vault.git 或 https://...");

        fetchGitNativeInfoBtn = new JButton(I18nUtils.getString(I18nKeys.CLOUD_SYNC_BTN_FETCH_REPO_INFO));
        fetchGitNativeInfoBtn.setFont(FontUtils.getUIFont(Font.PLAIN, 12f));
        fetchGitNativeInfoBtn.setPreferredSize(new Dimension(84, 30));
        fetchGitNativeInfoBtn.setMinimumSize(new Dimension(84, 30));
        fetchGitNativeInfoBtn.setFocusable(false);
        fetchGitNativeInfoBtn.setCursor(Cursor.getPredefinedCursor(Cursor.HAND_CURSOR));
        fetchGitNativeInfoBtn.setIcon(AppIcons.DOWNLOAD.get(AppIcons.SIZE_SMALL, ThemeUtils.getInfoColor()));

        fetchGitNativeInfoBtn.addActionListener(e -> fetchGitNativeMetadataFromUi(true));
        gitRemoteUrlField.addActionListener(e -> fetchGitNativeMetadataFromUi(true));

        JPanel nativeRemoteUrlBox = createInputWithActionBox(gitRemoteUrlField, fetchGitNativeInfoBtn);

        gitNativeBranchField = createTextField(COMPACT_FIELD_WIDTH);
        gitNativeBranchField.setText(AppConstants.DEFAULT_CLOUD_SYNC_BRANCH);

        gitLocalDirField = createTextField(0);
        gitLocalDirField.setText(AppConstants.DEFAULT_GIT_LOCAL_REPO_DIR);

        browseGitLocalDirBtn = new JButton(I18nUtils.getString(I18nKeys.CLOUD_SYNC_BTN_BROWSE));
        browseGitLocalDirBtn.setFont(FontUtils.getUIFont(Font.PLAIN, 12f));
        browseGitLocalDirBtn.setPreferredSize(new Dimension(74, 30));
        browseGitLocalDirBtn.setMinimumSize(new Dimension(74, 30));
        browseGitLocalDirBtn.setFocusable(false);

        JPanel localDirBox = createInputWithActionBox(gitLocalDirField, browseGitLocalDirBtn);

        addFormRow(p, 0, I18nUtils.getString(I18nKeys.CLOUD_SYNC_GIT_FIELD_REMOTE_URL), nativeRemoteUrlBox);
        addFormRow(p, 1, I18nUtils.getString(I18nKeys.CLOUD_SYNC_FIELD_REPO_BRANCH), gitNativeBranchField);
        addFormRow(p, 2, I18nUtils.getString(I18nKeys.CLOUD_SYNC_GIT_FIELD_LOCAL_DIR), localDirBox);

        // 底部弹性占位，使 3 行控件紧贴「存储后端类型」下方顶对齐，避免在 CardLayout 中垂直居中产生大片上方留白
        GridBagConstraints fillerGbc = new GridBagConstraints();
        fillerGbc.gridx = 0;
        fillerGbc.gridy = 3;
        fillerGbc.gridwidth = 2;
        fillerGbc.weighty = 1.0;
        fillerGbc.fill = GridBagConstraints.VERTICAL;
        p.add(Box.createVerticalGlue(), fillerGbc);

        return p;
    }

    private JPanel createGitEnvCard() {
        JPanel card = new JPanel(new GridBagLayout());
        card.setOpaque(false);
        card.setBorder(BorderFactory.createCompoundBorder(
                BorderFactory.createLineBorder(ThemeUtils.getHeaderSeparatorColor(), 1, true),
                new EmptyBorder(8, 12, 8, 12)
        ));

        // 行 0: Git 可执行路径输入框 + 浏览 + 测试按钮
        gitExecPathField = createTextField(0);
        gitExecPathField.putClientProperty(FlatClientProperties.PLACEHOLDER_TEXT, "/usr/bin/git 或自动探测");

        browseGitExecBtn = new JButton(I18nUtils.getString(I18nKeys.CLOUD_SYNC_BTN_BROWSE));
        browseGitExecBtn.setFont(FontUtils.getUIFont(Font.PLAIN, 12f));
        browseGitExecBtn.setPreferredSize(new Dimension(68, 30));
        browseGitExecBtn.setMinimumSize(new Dimension(68, 30));
        browseGitExecBtn.setFocusable(false);

        testGitBtn = new JButton(I18nUtils.getString(I18nKeys.CLOUD_SYNC_GIT_BTN_TEST));
        testGitBtn.setIcon(AppIcons.FLASH.get(AppIcons.SIZE_SMALL, ThemeUtils.getInfoColor()));
        testGitBtn.setFont(FontUtils.getUIFont(Font.BOLD, 12f));
        testGitBtn.setPreferredSize(new Dimension(68, 30));
        testGitBtn.setMinimumSize(new Dimension(68, 30));
        testGitBtn.setFocusable(false);
        testGitBtn.setCursor(Cursor.getPredefinedCursor(Cursor.HAND_CURSOR));

        JPanel gitButtons = new JPanel(new GridLayout(1, 2, 6, 0));
        gitButtons.setOpaque(false);
        gitButtons.add(browseGitExecBtn);
        gitButtons.add(testGitBtn);

        JPanel execPathBox = createInputWithActionBox(gitExecPathField, gitButtons);

        addFormRow(card, 0, I18nUtils.getString(I18nKeys.CLOUD_SYNC_GIT_FIELD_EXECUTABLE), execPathBox);

        // 行 1: Git 探活状态徽标显示行 (仿 IDEA Test 结果高亮呈现)
        gitStatusBadgeLabel = new JLabel(I18nUtils.getString(I18nKeys.CLOUD_SYNC_UI_GIT_DETECTING));
        gitStatusBadgeLabel.setFont(FontUtils.getUIFont(Font.PLAIN, 12f));
        gitStatusBadgeLabel.setForeground(UIManager.getColor("Label.disabledForeground"));

        GridBagConstraints badgeGbc = new GridBagConstraints();
        badgeGbc.gridx = 1;
        badgeGbc.gridy = 1;
        badgeGbc.weightx = 1.0;
        badgeGbc.fill = GridBagConstraints.HORIZONTAL;
        badgeGbc.anchor = GridBagConstraints.WEST;
        badgeGbc.insets = new Insets(0, 0, 6, 0);
        card.add(gitStatusBadgeLabel, badgeGbc);

        // 行 2: 提交者身份 (Author)
        gitAuthorField = createTextField(STANDARD_FIELD_WIDTH);
        gitAuthorField.putClientProperty(FlatClientProperties.PLACEHOLDER_TEXT, "Name <email@example.com>");
        addFormRow(card, 2, I18nUtils.getString(I18nKeys.CLOUD_SYNC_GIT_FIELD_AUTHOR), gitAuthorField);

        // 行 3: 提交信息模板
        gitCommitTemplateField = createTextField(STANDARD_FIELD_WIDTH);
        gitCommitTemplateField.setText(AppConstants.DEFAULT_GIT_COMMIT_MESSAGE_TEMPLATE);
        addFormRow(card, 3, I18nUtils.getString(I18nKeys.CLOUD_SYNC_GIT_FIELD_COMMIT_TEMPLATE), gitCommitTemplateField);

        // 行 4: 推送前显示 IDEA 风格提交对话框
        gitShowCommitDialogCheckBox = createStyledCheckBox(I18nUtils.getString(I18nKeys.CLOUD_SYNC_GIT_FIELD_SHOW_DIALOG));
        gitShowCommitDialogCheckBox.setSelected(true);

        GridBagConstraints cbGbc = new GridBagConstraints();
        cbGbc.gridx = 1;
        cbGbc.gridy = 4;
        cbGbc.weightx = 1.0;
        cbGbc.fill = GridBagConstraints.HORIZONTAL;
        cbGbc.anchor = GridBagConstraints.WEST;
        cbGbc.insets = new Insets(2, 0, 2, 0);
        card.add(gitShowCommitDialogCheckBox, cbGbc);

        return card;
    }

    private JPanel createWebDavSubForm() {
        JPanel p = new JPanel(new GridBagLayout());
        p.setOpaque(false);

        webDavUrlField = createTextField(STANDARD_FIELD_WIDTH);
        webDavUrlField.putClientProperty(FlatClientProperties.PLACEHOLDER_TEXT, "https://dav.jianguoyun.com/dav/");
        webDavUserField = createTextField(STANDARD_FIELD_WIDTH);
        webDavPassField = createPasswordField();
        webDavDirField = createTextField(STANDARD_FIELD_WIDTH);
        webDavDirField.setText(AppConstants.DEFAULT_CLOUD_SYNC_WEBDAV_DIR);

        addFormRow(p, 0, I18nUtils.getString(I18nKeys.CLOUD_SYNC_FIELD_WEBDAV_URL), webDavUrlField);
        addFormRow(p, 1, I18nUtils.getString(I18nKeys.CLOUD_SYNC_FIELD_WEBDAV_USER), webDavUserField);
        addFormRow(p, 2, I18nUtils.getString(I18nKeys.CLOUD_SYNC_FIELD_WEBDAV_PASS), wrapPasswordWithEye(webDavPassField));
        addFormRow(p, 3, I18nUtils.getString(I18nKeys.CLOUD_SYNC_FIELD_WEBDAV_DIR), webDavDirField);
        return p;
    }

    private JPanel createLocalFolderSubForm() {
        JPanel p = new JPanel(new GridBagLayout());
        p.setOpaque(false);

        localFolderField = createTextField(0);
        browseLocalBtn = new JButton(I18nUtils.getString(I18nKeys.CLOUD_SYNC_BTN_BROWSE));
        browseLocalBtn.setFont(FontUtils.getUIFont(Font.PLAIN, 12f));
        browseLocalBtn.setPreferredSize(new Dimension(74, 30));
        browseLocalBtn.setMinimumSize(new Dimension(74, 30));
        browseLocalBtn.setFocusable(false);

        locateICloudBtn = new JButton(I18nUtils.getString(I18nKeys.CLOUD_SYNC_BTN_LOCATE_ICLOUD));
        locateICloudBtn.setIcon(AppIcons.FOLDER.get(AppIcons.SIZE_SMALL, UIManager.getColor("Button.foreground")));
        locateICloudBtn.setFont(FontUtils.getUIFont(Font.PLAIN, 12f));
        locateICloudBtn.setFocusable(false);

        JPanel dirButtons = new JPanel();
        dirButtons.setLayout(new BoxLayout(dirButtons, BoxLayout.X_AXIS));
        dirButtons.setOpaque(false);
        dirButtons.add(browseLocalBtn);
        dirButtons.add(Box.createHorizontalStrut(6));
        dirButtons.add(locateICloudBtn);

        JPanel dirBox = createInputWithActionBox(localFolderField, dirButtons);

        addFormRow(p, 0, I18nUtils.getString(I18nKeys.CLOUD_SYNC_FIELD_LOCAL_DIR), dirBox);
        return p;
    }

    private JPanel createCryptoFormPanel() {
        JPanel card = new JPanel(new GridBagLayout());
        card.setOpaque(false);
        card.setBorder(BorderFactory.createCompoundBorder(
                BorderFactory.createLineBorder(ThemeUtils.getHeaderSeparatorColor(), 1, true),
                new EmptyBorder(8, 12, 8, 12)
        ));

        masterPasswordField = createPasswordField();
        masterPasswordDefaultEchoChar = masterPasswordField.getEchoChar();
        deviceNameField = createTextField(STANDARD_FIELD_WIDTH);
        cipherSuiteSelectBtn = new DropdownSelectButton<>(new String[]{
                I18nUtils.getString(I18nKeys.CLOUD_SYNC_CIPHER_AES256),
                I18nUtils.getString(I18nKeys.CLOUD_SYNC_CIPHER_SM4)
        });
        cipherSuiteSelectBtn.setPreferredSize(new Dimension(STANDARD_FIELD_WIDTH, 30));
        cipherSuiteSelectBtn.setPopupDirection(DropdownSelectButton.PopupDirection.DOWN);

        JPanel masterPwdBox = wrapPasswordWithEye(masterPasswordField);
        if (masterPwdBox.getComponentCount() > 1 && masterPwdBox.getComponent(1) instanceof JButton eyeBtn) {
            masterPasswordEyeBtn = eyeBtn;
        }
        masterPasswordLabel = addFormRow(card, 0, I18nUtils.getString(I18nKeys.CLOUD_SYNC_FIELD_MASTER_PASSWORD), masterPwdBox);
        addFormRow(card, 1, I18nUtils.getString(I18nKeys.CLOUD_SYNC_FIELD_DEVICE_NAME), deviceNameField);
        addFormRow(card, 2, I18nUtils.getString(I18nKeys.CLOUD_SYNC_LABEL_CIPHER_SUITE), cipherSuiteSelectBtn);
        return card;
    }

    private JPanel createScopeAndAutomationCard() {
        JPanel card = new JPanel(new GridBagLayout());
        card.setOpaque(false);
        card.setBorder(BorderFactory.createCompoundBorder(
                BorderFactory.createLineBorder(ThemeUtils.getHeaderSeparatorColor(), 1, true),
                new EmptyBorder(8, 12, 8, 12)
        ));

        syncSessionsCheckBox = createStyledCheckBox(I18nUtils.getString(I18nKeys.CLOUD_SYNC_SCOPE_SESSIONS));
        syncProjectsCheckBox = createStyledCheckBox(I18nUtils.getString(I18nKeys.CLOUD_SYNC_SCOPE_PROJECTS));
        syncKeysCheckBox = createStyledCheckBox(I18nUtils.getString(I18nKeys.CLOUD_SYNC_SCOPE_KEYS));
        includeKeyFilesCheckBox = createStyledCheckBox(I18nUtils.getString(I18nKeys.CLOUD_SYNC_SCOPE_KEY_FILES));
        syncCommandsCheckBox = createStyledCheckBox(I18nUtils.getString(I18nKeys.CLOUD_SYNC_SCOPE_COMMANDS));
        syncHistoryCheckBox = createStyledCheckBox(I18nUtils.getString(I18nKeys.CLOUD_SYNC_SCOPE_HISTORY));

        syncOnStartupCheckBox = createStyledCheckBox(I18nUtils.getString(I18nKeys.CLOUD_SYNC_AUTO_STARTUP));
        autoPushOnChangeCheckBox = createStyledCheckBox(I18nUtils.getString(I18nKeys.CLOUD_SYNC_AUTO_DEBOUNCE_PUSH));

        syncKeysCheckBox.addActionListener(e -> includeKeyFilesCheckBox.setEnabled(syncKeysCheckBox.isSelected()));

        JCheckBox[] boxes = {
                syncSessionsCheckBox, syncProjectsCheckBox, syncKeysCheckBox, includeKeyFilesCheckBox,
                syncCommandsCheckBox, syncHistoryCheckBox, syncOnStartupCheckBox, autoPushOnChangeCheckBox
        };
        for (int i = 0; i < boxes.length; i++) {
            GridBagConstraints gbc = new GridBagConstraints();
            gbc.gridx = 0;
            gbc.gridy = i;
            gbc.weightx = 1.0;
            gbc.fill = GridBagConstraints.HORIZONTAL;
            gbc.anchor = GridBagConstraints.WEST;
            int leftIndent = (boxes[i] == includeKeyFilesCheckBox) ? 22 : 0;
            int topGap = (boxes[i] == syncOnStartupCheckBox) ? 10 : 3;
            gbc.insets = new Insets(topGap, leftIndent, 3, 0);
            card.add(boxes[i], gbc);
        }
        return card;
    }

    private void initEvents() {
        enabledCheckBox.addActionListener(e -> userExplicitlyUncheckedEnabled = !enabledCheckBox.isSelected());
        providerSelectBtn.addSelectionListener(this::switchSubFormByProvider);

        browseLocalBtn.addActionListener(e -> {
            File initialDir = NativeFileChooser.resolveInitialDirectory(localFolderField.getText(), null);
            NativeFileChooser.openDirectory(
                    ownerWindow != null ? ownerWindow : this,
                    NativeFileChooser.cleanTitle(I18nUtils.getString(I18nKeys.CLOUD_SYNC_BTN_BROWSE)),
                    initialDir
            ).ifPresent(dir -> localFolderField.setText(dir.getAbsolutePath()));
        });

        locateICloudBtn.addActionListener(e -> {
            String detected = CloudSyncConfig.detectDefaultCloudFolderPath();
            localFolderField.setText(detected);
            ToastUtils.showSuccess(ownerWindow != null ? ownerWindow : this,
                    I18nUtils.getMessage(I18nKeys.CLOUD_SYNC_TOAST_ICLOUD_LOCATED, detected));
        });

        browseGitExecBtn.addActionListener(e -> {
            File initialDir = NativeFileChooser.resolveInitialDirectory(gitExecPathField.getText(), null);
            NativeFileChooser.builder(NativeFileChooser.Mode.OPEN_FILE)
                    .title(NativeFileChooser.cleanTitle(I18nUtils.getString(I18nKeys.CLOUD_SYNC_BTN_BROWSE)))
                    .initialDirectory(initialDir)
                    .showHidden(true)
                    .showSingle(ownerWindow != null ? ownerWindow : this)
                    .ifPresent(file -> {
                        gitExecPathField.setText(file.getAbsolutePath());
                        runTestGitEnv();
                    });
        });

        testGitBtn.addActionListener(e -> runTestGitEnv());

        browseGitLocalDirBtn.addActionListener(e -> {
            File initialDir = NativeFileChooser.resolveInitialDirectory(gitLocalDirField.getText(), null);
            NativeFileChooser.openDirectory(
                    ownerWindow != null ? ownerWindow : this,
                    NativeFileChooser.cleanTitle(I18nUtils.getString(I18nKeys.CLOUD_SYNC_BTN_BROWSE)),
                    initialDir
            ).ifPresent(dir -> gitLocalDirField.setText(dir.getAbsolutePath()));
        });

        testConnBtn.addActionListener(e -> runTestConnection());

        syncStateSubscription = EventBusManager.subscribeWeak(this, CloudSyncStateEvent.class, stateEventSubscriber);
    }

    @Override
    public void removeNotify() {
        super.removeNotify();
        if (syncStateSubscription != null) {
            syncStateSubscription.close();
            syncStateSubscription = null;
        }
    }

    /**
     * 从全局配置实体加载表单值。
     *
     * @param appConfig 全局应用配置
     */
    public void loadFromConfig(AppConfig appConfig) {
        CloudSyncConfig cfg = appConfig != null ? appConfig.getCloudSync() : new CloudSyncConfig();

        userExplicitlyUncheckedEnabled = false;
        wasConfiguredOnLoad = cfg.isConfigured();
        wasEnabledOnLoad = cfg.isEnabled();
        remoteIdentityOnLoad = buildRemoteIdentity(cfg);
        fetchedMetadataInSession = false;
        boolean autoEnabled = cfg.isEnabled() || cfg.hasValidBackendCredentials() || cfg.getLastSyncedRevision() > 0;
        enabledCheckBox.setSelected(autoEnabled);
        CloudSyncProviderType type = cfg.getProviderTypeEnum();
        if ((type == CloudSyncProviderType.GITHUB_GIST
                || type == CloudSyncProviderType.GITEE_GIST
                || type == CloudSyncProviderType.GIT_NATIVE)
                && !cfg.hasValidBackendCredentials()) {
            type = CloudSyncProviderType.GITHUB_REPO;
        }
        providerSelectBtn.setSelectedItem(type);
        switchSubFormByProvider(type);

        String plainToken = cfg.getAccessTokenPlain();
        gistTokenField.setText(plainToken);
        repoTokenField.setText(plainToken);
        gistIdField.setText(cfg.getGistId());

        String rawRemoteUrl = cfg.getRawGitRemoteUrl();
        String effectiveRemoteUrl = !rawRemoteUrl.isBlank() ? rawRemoteUrl : cfg.getEffectiveGitRemoteUrl();
        repoRemoteUrlField.setText(effectiveRemoteUrl);
        repoOwnerField.setText(cfg.getRepoOwner());
        repoNameField.setText(cfg.getRepoName());
        repoBranchField.setText(cfg.getRepoBranch().isBlank() ? AppConstants.DEFAULT_CLOUD_SYNC_BRANCH : cfg.getRepoBranch());
        repoPathField.setText(cfg.getRepoFilePath().isBlank() ? AppConstants.CLOUD_SYNC_VAULT_FILENAME : cfg.getRepoFilePath());

        gitRemoteUrlField.setText(!rawRemoteUrl.isBlank() ? rawRemoteUrl : effectiveRemoteUrl);
        gitNativeBranchField.setText(cfg.getRepoBranch().isBlank() ? AppConstants.DEFAULT_CLOUD_SYNC_BRANCH : cfg.getRepoBranch());
        gitLocalDirField.setText(cfg.getGitLocalRepoDir());

        String loadedGitExecPath = cfg.getGitExecutablePath();
        if (GitEnvironmentService.isCrossPlatformDefaultGitPath(loadedGitExecPath)
                && !new File(loadedGitExecPath).exists()) {
            loadedGitExecPath = "";
        }
        gitExecPathField.setText(loadedGitExecPath);
        gitAuthorField.setText(formatAuthorDisplay(cfg.getGitAuthorName(), cfg.getGitAuthorEmail()));
        gitCommitTemplateField.setText(cfg.getGitCommitMessageTemplate());
        gitShowCommitDialogCheckBox.setSelected(cfg.isGitShowCommitDialog());

        webDavUrlField.setText(cfg.getWebDavUrl());
        webDavUserField.setText(cfg.getWebDavUsername());
        webDavPassField.setText(cfg.getWebDavPasswordPlain());
        webDavDirField.setText(cfg.getWebDavRemoteDir());

        String localDir = cfg.getLocalSyncFolderPath();
        localFolderField.setText(localDir.isEmpty() ? CloudSyncConfig.detectDefaultCloudFolderPath() : localDir);

        masterPasswordField.setText(cfg.getMasterPasswordPlain());
        deviceNameField.setText(cfg.getDeviceName());
        if (cipherSuiteSelectBtn != null) {
            boolean isSm4 = AppConstants.CIPHER_SUITE_GM_SM4_GCM.equalsIgnoreCase(cfg.getCipherSuite());
            cipherSuiteSelectBtn.setSelectedIndex(isSm4 ? 1 : 0);
        }

        syncSessionsCheckBox.setSelected(cfg.isSyncSessions());
        syncProjectsCheckBox.setSelected(cfg.isSyncProjects());
        syncKeysCheckBox.setSelected(cfg.isSyncKeys());
        includeKeyFilesCheckBox.setSelected(cfg.isIncludePrivateKeyFiles());
        includeKeyFilesCheckBox.setEnabled(cfg.isSyncKeys());
        syncCommandsCheckBox.setSelected(cfg.isSyncCommands());
        syncHistoryCheckBox.setSelected(cfg.isSyncHistory());
        syncOnStartupCheckBox.setSelected(cfg.isSyncOnStartup());
        autoPushOnChangeCheckBox.setSelected(cfg.isAutoPushOnChange());

        CloudSyncService service = getSyncServiceSafely();
        if (service != null && service.getCurrentStatus() != SyncStatus.DISABLED) {
            refreshStatusBadge(service.getCurrentStatus(), service.getLastStatusMessage());
        } else if (cfg.getLastSyncedRevision() > 0 && cfg.isConfigured()) {
            refreshStatusBadge(SyncStatus.UP_TO_DATE, I18nUtils.getMessage(
                    I18nKeys.CLOUD_SYNC_STATUS_UP_TO_DATE, cfg.getLastSyncedRevision(), cfg.getLastSyncedAt()));
        } else if (cfg.isConfigured() || autoEnabled) {
            refreshStatusBadge(SyncStatus.IDLE, I18nUtils.getString(I18nKeys.CLOUD_SYNC_STATUS_IDLE));
        } else if (service != null) {
            refreshStatusBadge(service.getCurrentStatus(), service.getLastStatusMessage());
        }

        runTestGitEnv();
    }

    /**
     * 将当前表单各项配置回写到全局配置实体。
     *
     * @param appConfig 全局应用配置
     */
    public void applyToConfig(AppConfig appConfig) {
        if (appConfig == null) {
            return;
        }
        CloudSyncConfig cfg = appConfig.getCloudSync();
        populateSyncConfigFromForm(cfg, true);
    }

    /**
     * 无副作用只读快照：将当前表单内容写入临时配置对象用于变更检测，不修改 UI 控件状态。
     */
    public void applyToConfigReadOnly(AppConfig appConfig) {
        if (appConfig == null) {
            return;
        }
        CloudSyncConfig cfg = appConfig.getCloudSync();
        populateSyncConfigFromForm(cfg, false);
    }

    /**
     * 判断本次点击「应用/确定」保存后是否需要触发首次智能同步与双端冲突检测弹窗。
     * <p>
     * 触发条件：当前配置已完整生效，且满足以下任一情形：
     * <ul>
     *   <li>用户在当前设置会话中刚刚执行了「拉取...」并成功获取远端仓库信息；</li>
     *   <li>首次完成云同步配置或从禁用切换为启用；</li>
     *   <li>远端同步目标仓库发生变更。</li>
     * </ul>
     */
    public boolean shouldTriggerInitialSyncAfterApply(AppConfig appliedConfig) {
        if (appliedConfig == null || appliedConfig.getCloudSync() == null) {
            return false;
        }
        CloudSyncConfig cfg = appliedConfig.getCloudSync();
        if (!cfg.isConfigured()) {
            return false;
        }
        // 通用 Git 仓库模式下：普通切换/保存不触发自动同步（避免静默生成提交）；
        // 仅当用户显式点击了「拉取...」成功探测远端后再点应用，才执行非静默上传的拉取与冲突检测
        if (cfg.getProviderTypeEnum() == CloudSyncProviderType.GIT_NATIVE) {
            return fetchedMetadataInSession;
        }
        String currentIdentity = buildRemoteIdentity(cfg);
        return fetchedMetadataInSession
                || !wasConfiguredOnLoad
                || !wasEnabledOnLoad
                || !currentIdentity.equals(remoteIdentityOnLoad);
    }

    /**
     * 在「应用/确定」保存配置后按需执行首次智能同步：若检测到本地与云端均有数据冲突，
     * 自动弹出 {@link CloudSyncConflictDialog}（「检测到云同步数据冲突」）供用户选择覆盖或合并策略，
     * 并将最终同步结果同步至右侧通知中心。
     * <p>
     * 注意：所有 Git 仓库模式调用均禁用静默自动上传（{@code allowSilentUpload = false}），
     * 绝不自动生成 {@code chore(sync)} 提交记录。
     */
    public void triggerInitialSyncIfNeeded(Window parentWindow, AppConfig appliedConfig) {
        if (!shouldTriggerInitialSyncAfterApply(appliedConfig)) {
            if (appliedConfig != null && appliedConfig.getCloudSync() != null
                    && appliedConfig.getCloudSync().getProviderTypeEnum() == CloudSyncProviderType.GIT_NATIVE) {
                CloudSyncConfig cfg = appliedConfig.getCloudSync();
                wasConfiguredOnLoad = cfg.isConfigured();
                wasEnabledOnLoad = cfg.isEnabled();
                remoteIdentityOnLoad = buildRemoteIdentity(cfg);
                fetchedMetadataInSession = false;
            }
            return;
        }
        CloudSyncConfig cfg = appliedConfig.getCloudSync();
        wasConfiguredOnLoad = cfg.isConfigured();
        wasEnabledOnLoad = cfg.isEnabled();
        remoteIdentityOnLoad = buildRemoteIdentity(cfg);
        fetchedMetadataInSession = false;

        if (!autoSyncOnApplyEnabled || GraphicsEnvironment.isHeadless()) {
            return;
        }
        CloudSyncService service = getSyncServiceSafely();
        if (service == null) {
            return;
        }
        Window target = parentWindow != null ? parentWindow
                : (ownerWindow != null ? ownerWindow : SwingUtilities.getWindowAncestor(this));
        setButtonsBusy(true);
        // 首次应用仅执行拉取与冲突决策检测（allowSilentUpload = false），绝不静默向远端仓库生成自动 commit
        service.syncSmartAsync(info -> CloudSyncConflictDialog.showAndResolve(target, info), false)
                .whenComplete((res, ex) -> SwingUtilities.invokeLater(() -> {
                    setButtonsBusy(false);
                    reloadGistIdFromConfig();
                    handleSyncResultToast(res, ex);
                }));
    }

    private static String buildRemoteIdentity(CloudSyncConfig cfg) {
        if (cfg == null) {
            return "";
        }
        return String.join("|",
                cfg.getProviderType(),
                cfg.getEffectiveGitRemoteUrl(),
                cfg.getRepoOwner(),
                cfg.getRepoName(),
                cfg.getRepoBranch(),
                cfg.getGistId(),
                cfg.getWebDavUrl(),
                cfg.getLocalSyncFolderPath()
        );
    }

    public JButton getTestConnBtn() {
        return testConnBtn;
    }

    public JPanel getStatusActionRow() {
        return statusActionRow;
    }

    public void markFetchedMetadataForTest(boolean fetched) {
        this.fetchedMetadataInSession = fetched;
    }

    /**
     * 恢复云同步表单默认设置（保留已填凭据以免误删密钥，重置开关与选项）。
     */
    public void resetDefaults() {
        enabledCheckBox.setSelected(false);
        providerSelectBtn.setSelectedItem(CloudSyncProviderType.GITHUB_REPO);
        switchSubFormByProvider(CloudSyncProviderType.GITHUB_REPO);
        repoRemoteUrlField.setText("");
        repoOwnerField.setText("");
        repoNameField.setText("");
        repoBranchField.setText(AppConstants.DEFAULT_CLOUD_SYNC_BRANCH);
        repoPathField.setText(AppConstants.CLOUD_SYNC_VAULT_FILENAME);
        gitRemoteUrlField.setText("");
        gitNativeBranchField.setText(AppConstants.DEFAULT_CLOUD_SYNC_BRANCH);
        gitLocalDirField.setText(AppConstants.DEFAULT_GIT_LOCAL_REPO_DIR);
        gitExecPathField.setText("");
        gitCommitTemplateField.setText(AppConstants.DEFAULT_GIT_COMMIT_MESSAGE_TEMPLATE);
        gitShowCommitDialogCheckBox.setSelected(true);
        webDavDirField.setText(AppConstants.DEFAULT_CLOUD_SYNC_WEBDAV_DIR);
        syncSessionsCheckBox.setSelected(true);
        syncProjectsCheckBox.setSelected(true);
        syncKeysCheckBox.setSelected(true);
        includeKeyFilesCheckBox.setSelected(true);
        includeKeyFilesCheckBox.setEnabled(true);
        syncCommandsCheckBox.setSelected(true);
        syncHistoryCheckBox.setSelected(false);
        syncOnStartupCheckBox.setSelected(true);
        autoPushOnChangeCheckBox.setSelected(false);
        if (cipherSuiteSelectBtn != null) {
            cipherSuiteSelectBtn.setSelectedIndex(0);
        }
    }

    private AppConfig loadAppConfig() {
        try {
            ConfigRepository repo = AppContext.getService(ConfigRepository.class);
            if (repo != null) {
                return repo.loadConfig();
            }
        } catch (Throwable ignored) {
        }
        return new AppConfig();
    }

    private void saveAppConfig(AppConfig config) {
        try {
            ConfigRepository repo = AppContext.getService(ConfigRepository.class);
            if (repo != null) {
                repo.saveConfig(config);
            }
        } catch (Throwable t) {
            log.error("保存应用配置失败: {}", t.getMessage());
        }
    }

    /**
     * 构建草稿配置副本（供不落盘连通性测试使用）。
     *
     * @return 草稿 CloudSyncConfig 实例
     */
    public CloudSyncConfig buildDraftConfigFromForm() {
        CloudSyncConfig draft = loadAppConfig().getCloudSync().copy();
        populateSyncConfigFromForm(draft);
        return draft;
    }

    private void splitRepoUrlIfNeeded() {
        if (repoOwnerField == null || repoNameField == null) {
            return;
        }
        String urlText = repoRemoteUrlField != null ? repoRemoteUrlField.getText().trim() : "";
        String ownerText = repoOwnerField.getText().trim();
        String repoText = repoNameField.getText().trim();

        if (!urlText.isBlank()) {
            String[] parts = CloudSyncConfig.parseOwnerAndRepo(urlText);
            if (!parts[0].isBlank()) {
                repoOwnerField.setText(parts[0]);
            }
            if (!parts[1].isBlank()) {
                repoNameField.setText(parts[1]);
            }
        }

        if (ownerText.contains("://") || ownerText.contains("@") || (ownerText.contains("/") && repoText.isBlank())) {
            String[] parts = CloudSyncConfig.parseOwnerAndRepo(ownerText);
            if (!parts[0].isBlank()) {
                repoOwnerField.setText(parts[0]);
            }
            if (!parts[1].isBlank() && repoText.isBlank()) {
                repoNameField.setText(parts[1]);
            }
            if (repoRemoteUrlField != null && repoRemoteUrlField.getText().trim().isBlank()) {
                repoRemoteUrlField.setText(ownerText);
            }
        }
        if (repoText.contains("/") || repoText.contains("://") || repoText.contains("@")) {
            String[] parts = CloudSyncConfig.parseOwnerAndRepo(repoText);
            if (!parts[0].isBlank() && (repoOwnerField.getText().trim().isBlank() || repoOwnerField.getText().trim().equals(parts[1]))) {
                repoOwnerField.setText(parts[0]);
            }
            if (!parts[1].isBlank()) {
                repoNameField.setText(parts[1]);
            }
            if (repoRemoteUrlField != null && repoRemoteUrlField.getText().trim().isBlank()) {
                repoRemoteUrlField.setText(repoText);
            }
        }

        // 若远端仓库路径输入框为空，但所属者与仓库名称已填写，自动合成标准 URL
        if (repoRemoteUrlField != null && repoRemoteUrlField.getText().trim().isBlank()) {
            String o = repoOwnerField.getText().trim();
            String r = repoNameField.getText().trim();
            if (!o.isBlank() && !r.isBlank()) {
                //noinspection SpellCheckingInspection
                CloudSyncProviderType selected = providerSelectBtn != null ? providerSelectBtn.getSelectedItem() : null;
                String host = selected == CloudSyncProviderType.GITEE_REPO ? "gitee.com"
                        : (selected == CloudSyncProviderType.GITLAB_REPO ? "gitlab.com" : "github.com");
                repoRemoteUrlField.setText("https://" + host + "/" + o + "/" + r + ".git");
            }
        }
    }

    private void parseRepoUrlAndFetchIfNeeded() {
        if (repoRemoteUrlField == null) {
            return;
        }
        String urlText = repoRemoteUrlField.getText().trim();
        if (urlText.isEmpty()) {
            return;
        }

        // 根据 URL 智能切换 GitHub / Gitee / GitLab
        String lowerUrl = urlText.toLowerCase(Locale.ROOT);
        if (lowerUrl.contains("gitee.com") && providerSelectBtn != null) {
            if (providerSelectBtn.getSelectedItem() != CloudSyncProviderType.GITEE_REPO) {
                providerSelectBtn.setSelectedItem(CloudSyncProviderType.GITEE_REPO);
            }
        } else if (lowerUrl.contains("github.com") && providerSelectBtn != null) {
            if (providerSelectBtn.getSelectedItem() != CloudSyncProviderType.GITHUB_REPO) {
                providerSelectBtn.setSelectedItem(CloudSyncProviderType.GITHUB_REPO);
            }
        } else if (lowerUrl.contains("gitlab") && providerSelectBtn != null) {
            if (providerSelectBtn.getSelectedItem() != CloudSyncProviderType.GITLAB_REPO) {
                providerSelectBtn.setSelectedItem(CloudSyncProviderType.GITLAB_REPO);
            }
        }

        // 立即执行本地秒级解析
        String[] parts = CloudSyncConfig.parseOwnerAndRepo(urlText);
        if (!parts[0].isBlank()) {
            repoOwnerField.setText(parts[0]);
        }
        if (!parts[1].isBlank()) {
            repoNameField.setText(parts[1]);
        }

        String branchFromUrl = CloudSyncConfig.parseBranchFromUrl(urlText);
        if (!branchFromUrl.isBlank()) {
            repoBranchField.setText(branchFromUrl);
        }

        fetchRepoMetadataFromUi(false);
    }

    private void fetchRepoMetadataFromUi(boolean manualTrigger) {
        if (repoRemoteUrlField == null || repoOwnerField == null || repoNameField == null) {
            return;
        }
        splitRepoUrlIfNeeded();

        String owner = repoOwnerField.getText().trim();
        String repo = repoNameField.getText().trim();
        if (owner.isBlank() || repo.isBlank()) {
            if (manualTrigger) {
                Window target = ownerWindow != null ? ownerWindow : SwingUtilities.getWindowAncestor(this);
                ToastUtils.showWarning(target, I18nUtils.getString(I18nKeys.CLOUD_SYNC_UI_WARN_REPO_EMPTY));
            }
            return;
        }

        CloudSyncConfig draft = buildDraftConfigFromForm();
        draft.setRepoOwner(owner);
        draft.setRepoName(repo);
        draft.setGitRemoteUrl(repoRemoteUrlField.getText().trim());

        if (fetchRepoInfoBtn != null) {
            fetchRepoInfoBtn.setEnabled(false);
            fetchRepoInfoBtn.setText(I18nUtils.getString(I18nKeys.CLOUD_SYNC_UI_BTN_FETCHING));
        }

        CloudSyncService service = getSyncServiceSafely();
        CompletableFuture<RepoMetadata> future;
        if (service != null) {
            future = service.fetchRepoMetadataAsync(draft);
        } else {
            future = runFallbackFetchWithBottomProgress(() -> new GitRepoContentsSyncProvider().fetchRepoMetadata(draft));
        }

        future.whenComplete((meta, ex) -> SwingUtilities.invokeLater(() -> {
            if (fetchRepoInfoBtn != null) {
                fetchRepoInfoBtn.setEnabled(true);
                fetchRepoInfoBtn.setText(I18nUtils.getString(I18nKeys.CLOUD_SYNC_BTN_FETCH_REPO_INFO));
            }
            Window target = ownerWindow != null ? ownerWindow : SwingUtilities.getWindowAncestor(this);
            if (ex != null) {
                if (manualTrigger) {
                    Throwable cause = ex.getCause() != null ? ex.getCause() : ex;
                    String errMsg = MessageFormat.format(
                            I18nUtils.getString(I18nKeys.CLOUD_SYNC_TOAST_FETCH_REPO_ERR),
                            cause.getMessage()
                    );
                    ToastUtils.showError(target, errMsg);
                    CloudSyncNotificationHelper.postError("拉取仓库信息失败", errMsg);
                }
            } else if (meta != null) {
                if (!meta.owner().isBlank()) {
                    repoOwnerField.setText(meta.owner());
                }
                if (!meta.repo().isBlank()) {
                    repoNameField.setText(meta.repo());
                }
                if (!meta.defaultBranch().isBlank()) {
                    repoBranchField.setText(meta.defaultBranch());
                }
                if (repoRemoteUrlField.getText().trim().isEmpty() || !repoRemoteUrlField.getText().trim().contains("://")) {
                    repoRemoteUrlField.setText(!meta.htmlUrl().isBlank()
                            ? meta.htmlUrl() + ".git"
                            : draft.getEffectiveGitRemoteUrl());
                }
                userExplicitlyUncheckedEnabled = false;
                enabledCheckBox.setSelected(true);
                fetchedMetadataInSession = true;
                if (manualTrigger) {
                    String okMsg = MessageFormat.format(
                            I18nUtils.getString(I18nKeys.CLOUD_SYNC_TOAST_FETCH_REPO_OK),
                            meta.owner(), meta.repo(), meta.defaultBranch()
                    );
                    ToastUtils.showSuccess(target, okMsg);
                    CloudSyncNotificationHelper.postSuccess("拉取仓库信息成功", okMsg);
                }
            }
        }));
    }

    private void fetchGitNativeMetadataFromUi(boolean manualTrigger) {
        if (gitRemoteUrlField == null) {
            return;
        }
        String remoteUrl = gitRemoteUrlField.getText().trim();
        if (remoteUrl.isBlank()) {
            if (manualTrigger) {
                Window target = ownerWindow != null ? ownerWindow : SwingUtilities.getWindowAncestor(this);
                ToastUtils.showWarning(target, I18nUtils.getString(I18nKeys.CLOUD_SYNC_UI_WARN_REMOTE_URL_EMPTY));
            }
            return;
        }

        CloudSyncConfig draft = buildDraftConfigFromForm();
        draft.setProviderTypeEnum(CloudSyncProviderType.GIT_NATIVE);
        draft.setGitRemoteUrl(remoteUrl);

        if (fetchGitNativeInfoBtn != null) {
            fetchGitNativeInfoBtn.setEnabled(false);
            fetchGitNativeInfoBtn.setText(I18nUtils.getString(I18nKeys.CLOUD_SYNC_UI_BTN_FETCHING));
        }

        CloudSyncService service = getSyncServiceSafely();
        CompletableFuture<RepoMetadata> future;
        if (service != null) {
            future = service.fetchRepoMetadataAsync(draft);
        } else {
            future = runFallbackFetchWithBottomProgress(
                    () -> new GitNativeSyncProvider(new GitEnvironmentService())
                            .fetchRepoMetadata(draft));
        }

        future.whenComplete((meta, ex) -> SwingUtilities.invokeLater(() -> {
            if (fetchGitNativeInfoBtn != null) {
                fetchGitNativeInfoBtn.setEnabled(true);
                fetchGitNativeInfoBtn.setText(I18nUtils.getString(I18nKeys.CLOUD_SYNC_BTN_FETCH_REPO_INFO));
            }
            Window target = ownerWindow != null ? ownerWindow : SwingUtilities.getWindowAncestor(this);
            if (ex != null) {
                if (manualTrigger) {
                    Throwable cause = ex.getCause() != null ? ex.getCause() : ex;
                    String errMsg = MessageFormat.format(
                            I18nUtils.getString(I18nKeys.CLOUD_SYNC_TOAST_FETCH_REPO_ERR),
                            cause.getMessage()
                    );
                    ToastUtils.showError(target, errMsg);
                    CloudSyncNotificationHelper.postError("拉取仓库信息失败", errMsg);
                }
            } else if (meta != null) {
                if (!meta.defaultBranch().isBlank()) {
                    gitNativeBranchField.setText(meta.defaultBranch());
                    if (repoBranchField != null) {
                        repoBranchField.setText(meta.defaultBranch());
                    }
                }
                if (!meta.owner().isBlank() && repoOwnerField != null) {
                    repoOwnerField.setText(meta.owner());
                }
                if (!meta.repo().isBlank() && repoNameField != null) {
                    repoNameField.setText(meta.repo());
                }
                if (repoRemoteUrlField != null) {
                    repoRemoteUrlField.setText(remoteUrl);
                }
                userExplicitlyUncheckedEnabled = false;
                enabledCheckBox.setSelected(true);
                fetchedMetadataInSession = true;
                if (manualTrigger) {
                    String displayOwner = !meta.owner().isBlank() ? meta.owner() : "origin";
                    String displayRepo = !meta.repo().isBlank() ? meta.repo() : remoteUrl;
                    String okMsg = MessageFormat.format(
                            I18nUtils.getString(I18nKeys.CLOUD_SYNC_TOAST_FETCH_REPO_OK),
                            displayOwner, displayRepo, meta.defaultBranch()
                    );
                    ToastUtils.showSuccess(target, okMsg);
                    CloudSyncNotificationHelper.postSuccess("拉取仓库信息成功", okMsg);
                }
            }
        }));
    }

    private static CompletableFuture<RepoMetadata> runFallbackFetchWithBottomProgress(
            Supplier<RepoMetadata> supplier) {
        AtomicBoolean finished = new AtomicBoolean(false);
        AtomicReference<CompletableFuture<RepoMetadata>> futureRef =
                new AtomicReference<>();
        Runnable finishOnce = () -> {
            if (finished.compareAndSet(false, true)) {
                EventBusManager.post(GitTaskProgressEvent.finish());
            }
        };
        EventBusManager.post(GitTaskProgressEvent.start("Updating branches...", () -> {
            CompletableFuture<RepoMetadata> f = futureRef.get();
            if (f != null) {
                f.cancel(true);
            }
            finishOnce.run();
        }));
        CompletableFuture<RepoMetadata> future = CompletableFuture.supplyAsync(() -> {
            try {
                return supplier.get();
            } finally {
                finishOnce.run();
            }
        }, AppExecutors.virtualExecutor());
        futureRef.set(future);
        future.whenComplete((r, e) -> finishOnce.run());
        return future;
    }

    public JButton getFetchGitNativeInfoBtn() {
        return fetchGitNativeInfoBtn;
    }

    private void populateSyncConfigFromForm(CloudSyncConfig cfg) {
        populateSyncConfigFromForm(cfg, true);
    }

    private void populateSyncConfigFromForm(CloudSyncConfig cfg, boolean mutateUi) {
        cfg.setEnabled(enabledCheckBox.isSelected());
        if (mutateUi) {
            splitRepoUrlIfNeeded();
        }
        CloudSyncProviderType selectedType = providerSelectBtn.getSelectedItem();
        if (selectedType == null) {
            selectedType = CloudSyncProviderType.GITHUB_REPO;
        }
        cfg.setProviderTypeEnum(selectedType);

        if (selectedType == CloudSyncProviderType.GITHUB_GIST || selectedType == CloudSyncProviderType.GITEE_GIST) {
            cfg.setAccessTokenPlain(new String(gistTokenField.getPassword()).trim());
        } else if (selectedType == CloudSyncProviderType.GITHUB_REPO
                || selectedType == CloudSyncProviderType.GITEE_REPO
                || selectedType == CloudSyncProviderType.GITLAB_REPO) {
            cfg.setAccessTokenPlain(new String(repoTokenField.getPassword()).trim());
        }

        cfg.setGistId(gistIdField.getText().trim());
        cfg.setRepoOwner(repoOwnerField.getText().trim());
        cfg.setRepoName(repoNameField.getText().trim());
        if (selectedType == CloudSyncProviderType.GIT_NATIVE) {
            cfg.setRepoBranch(gitNativeBranchField.getText().trim());
            String nativeRemote = gitRemoteUrlField.getText().trim();
            cfg.setGitRemoteUrl(!nativeRemote.isEmpty() ? nativeRemote : repoRemoteUrlField.getText().trim());
        } else if (selectedType == CloudSyncProviderType.GITHUB_REPO
                || selectedType == CloudSyncProviderType.GITEE_REPO
                || selectedType == CloudSyncProviderType.GITLAB_REPO) {
            cfg.setRepoBranch(repoBranchField.getText().trim());
            String repoRemote = repoRemoteUrlField.getText().trim();
            cfg.setGitRemoteUrl(!repoRemote.isEmpty() ? repoRemote : gitRemoteUrlField.getText().trim());
        } else {
            cfg.setRepoBranch(repoBranchField.getText().trim());
            String fallbackRemote = !gitRemoteUrlField.getText().trim().isEmpty()
                    ? gitRemoteUrlField.getText().trim()
                    : repoRemoteUrlField.getText().trim();
            if (!fallbackRemote.isEmpty()) {
                cfg.setGitRemoteUrl(fallbackRemote);
            }
        }
        cfg.setRepoFilePath(repoPathField.getText().trim());
        cfg.setGitLocalRepoDir(gitLocalDirField.getText().trim());
        cfg.setGitExecutablePath(gitExecPathField.getText().trim());
        cfg.setGitCommitMessageTemplate(gitCommitTemplateField.getText().trim());
        cfg.setGitShowCommitDialog(gitShowCommitDialogCheckBox.isSelected());
        parseAuthorToConfig(gitAuthorField.getText().trim(), cfg);

        cfg.setWebDavUrl(webDavUrlField.getText().trim());
        cfg.setWebDavUsername(webDavUserField.getText().trim());
        cfg.setWebDavPasswordPlain(new String(webDavPassField.getPassword()));
        cfg.setWebDavRemoteDir(webDavDirField.getText().trim());

        cfg.setLocalSyncFolderPath(localFolderField.getText().trim());
        cfg.setMasterPasswordPlain(new String(masterPasswordField.getPassword()));
        cfg.setDeviceName(deviceNameField.getText().trim());
        if (cipherSuiteSelectBtn != null) {
            cfg.setCipherSuite(cipherSuiteSelectBtn.getSelectedIndex() == 1
                    ? AppConstants.CIPHER_SUITE_GM_SM4_GCM
                    : AppConstants.CIPHER_SUITE_AES_256_GCM);
        }

        cfg.setSyncSessions(syncSessionsCheckBox.isSelected());
        cfg.setSyncProjects(syncProjectsCheckBox.isSelected());
        cfg.setSyncKeys(syncKeysCheckBox.isSelected());
        cfg.setIncludePrivateKeyFiles(includeKeyFilesCheckBox.isSelected());
        cfg.setSyncCommands(syncCommandsCheckBox.isSelected());
        cfg.setSyncHistory(syncHistoryCheckBox.isSelected());
        cfg.setSyncOnStartup(syncOnStartupCheckBox.isSelected());
        cfg.setAutoPushOnChange(autoPushOnChangeCheckBox.isSelected());

        // 当用户已完整填写存储后端关键连接凭据且未主动取消勾选「启用」时，自动联动开启云端同步开关
        if (mutateUi && !cfg.isEnabled() && !userExplicitlyUncheckedEnabled && cfg.hasValidBackendCredentials()) {
            enabledCheckBox.setSelected(true);
            cfg.setEnabled(true);
        }
    }

    private void flushFormToPersistentConfig() {
        AppConfig config = loadAppConfig();
        applyToConfig(config);
        saveAppConfig(config);
    }

    private void runTestConnection() {
        CloudSyncService service = getSyncServiceSafely();
        if (service == null) {
            return;
        }
        CloudSyncConfig draft = buildDraftConfigFromForm();
        setButtonsBusy(true);
        service.testConnectionAsync(draft).whenComplete((unused, ex) -> SwingUtilities.invokeLater(() -> {
            setButtonsBusy(false);
            Window target = ownerWindow != null ? ownerWindow : SwingUtilities.getWindowAncestor(this);
            if (ex != null) {
                Throwable cause = ex.getCause() != null ? ex.getCause() : ex;
                CloudSyncNotificationHelper.postError("云端同步测试连接失败", cause.getMessage());
                ToastUtils.showError(target, cause.getMessage());
            } else {
                userExplicitlyUncheckedEnabled = false;
                enabledCheckBox.setSelected(true);
                String okMsg = I18nUtils.getString(I18nKeys.CLOUD_SYNC_TOAST_TEST_OK);
                CloudSyncNotificationHelper.postSuccess("云端同步测试连接成功", okMsg);
                ToastUtils.showSuccess(target, okMsg);
            }
        }));
    }

    private void runSmartSync() {
        CloudSyncService service = getSyncServiceSafely();
        if (service == null) {
            return;
        }
        userExplicitlyUncheckedEnabled = false;
        enabledCheckBox.setSelected(true);
        flushFormToPersistentConfig();
        setButtonsBusy(true);
        service.syncSmartAsync(info -> CloudSyncConflictDialog.showAndResolve(this, info))
                .whenComplete((res, ex) -> SwingUtilities.invokeLater(() -> {
                    setButtonsBusy(false);
                    reloadGistIdFromConfig();
                    handleSyncResultToast(res, ex);
                }));
    }

    private void runPushNow() {
        CloudSyncService service = getSyncServiceSafely();
        if (service == null) {
            return;
        }
        userExplicitlyUncheckedEnabled = false;
        enabledCheckBox.setSelected(true);
        flushFormToPersistentConfig();
        CloudSyncConfig cfg = loadAppConfig().getCloudSync();

        CloudSyncProviderType type = cfg.getProviderTypeEnum();
        boolean isGitBackend = type.isGitRepositoryMode();

        if (isGitBackend && cfg.isGitShowCommitDialog()) {
            SyncSnapshotAssembler assembler = getSnapshotAssemblerSafely();
            SyncPlainSnapshot snapshot = assembler != null ? assembler.buildLocalSnapshot(cfg) : null;
            long nextRev = cfg.getLastSyncedRevision() + 1L;
            boolean allowCommitOnly = (type == CloudSyncProviderType.GIT_NATIVE);

            Window parentWindow = ownerWindow != null ? ownerWindow : SwingUtilities.getWindowAncestor(this);
            GitCommitDialog.GitCommitDecision decision = GitCommitDialog.showCommitDialog(
                    parentWindow, cfg, snapshot, nextRev, allowCommitOnly
            );

            if (decision.action() == GitCommitDialog.Action.CANCEL) {
                return;
            }

            if (!decision.authorName().isBlank()) {
                cfg.setGitAuthorName(decision.authorName());
            }
            if (!decision.authorEmail().isBlank()) {
                cfg.setGitAuthorEmail(decision.authorEmail());
            }

            setButtonsBusy(true);
            String commitSummary = decision.commitMessage();
            if (decision.action() == GitCommitDialog.Action.COMMIT_ONLY) {
                service.commitLocallyAsync(commitSummary)
                        .whenComplete((res, ex) -> SwingUtilities.invokeLater(() -> {
                            setButtonsBusy(false);
                            handleSyncResultToast(withCommitSummaryIfSuccess(res, false, commitSummary), ex);
                        }));
            } else {
                service.pushNowAsync(true, commitSummary)
                        .whenComplete((res, ex) -> SwingUtilities.invokeLater(() -> {
                            setButtonsBusy(false);
                            reloadGistIdFromConfig();
                            handleSyncResultToast(withCommitSummaryIfSuccess(res, true, commitSummary), ex);
                        }));
            }
            return;
        }

        setButtonsBusy(true);
        service.pushNowAsync(true).whenComplete((res, ex) -> SwingUtilities.invokeLater(() -> {
            setButtonsBusy(false);
            reloadGistIdFromConfig();
            handleSyncResultToast(res, ex);
        }));
    }

    private void runPullNow() {
        CloudSyncService service = getSyncServiceSafely();
        if (service == null) {
            return;
        }
        userExplicitlyUncheckedEnabled = false;
        enabledCheckBox.setSelected(true);
        flushFormToPersistentConfig();
        setButtonsBusy(true);
        service.pullNowAsync(ImportStrategy.OVERWRITE).whenComplete((res, ex) -> SwingUtilities.invokeLater(() -> {
            setButtonsBusy(false);
            reloadGistIdFromConfig();
            handleSyncResultToast(res, ex);
        }));
    }

    private void openLocalBackupRestoreChooser() {
        CloudSyncService service = getSyncServiceSafely();
        if (service == null) {
            return;
        }
        List<File> backups = service.listLocalBackups();
        Window target = ownerWindow != null ? ownerWindow : SwingUtilities.getWindowAncestor(this);
        if (backups.isEmpty()) {
            ToastUtils.showWarning(target, I18nUtils.getString(I18nKeys.CLOUD_SYNC_ERR_NO_BACKUPS));
            return;
        }
        NativeFileChooser.openFile(
                target != null ? target : this,
                I18nUtils.getString(I18nKeys.CLOUD_SYNC_BACKUP_CHOOSER_TITLE),
                backups.getFirst().getParentFile(),
                NativeFileChooser.FileFilter.of("ZIP (*.zip)", "zip")
        ).ifPresent(chosen -> {
            int confirm = JOptionPane.showConfirmDialog(
                    this,
                    chosen.getName(),
                    I18nUtils.getString(I18nKeys.CLOUD_SYNC_BACKUP_CHOOSER_TITLE),
                    JOptionPane.YES_NO_OPTION
            );
            if (confirm == JOptionPane.YES_OPTION) {
                ImportResult res = service.restoreFromLocalBackup(chosen);
                if (res.isSuccess()) {
                    ToastUtils.showSuccess(target,
                            I18nUtils.getMessage(I18nKeys.CLOUD_SYNC_TOAST_RESTORED_BACKUP, chosen.getName()));
                } else {
                    ToastUtils.showError(target, res.getErrorMessage());
                }
            }
        });
    }

    private static SyncResult withCommitSummaryIfSuccess(SyncResult res, boolean pushed, String commitMessage) {
        if (res == null || !res.success()) {
            return res;
        }
        String formatted = CloudSyncSidePanel.formatCommitSuccessMessage(pushed, commitMessage);
        return SyncResult.ok(res.actionType(), res.revision(), res.updatedCategories(), res.recordCounts(), formatted);
    }

    private void handleSyncResultToast(SyncResult res, Throwable ex) {
        Window target = ownerWindow != null ? ownerWindow : SwingUtilities.getWindowAncestor(this);
        if (ex != null) {
            Throwable cause = ex.getCause() != null ? ex.getCause() : ex;
            ToastUtils.showError(target, cause.getMessage());
            CloudSyncNotificationHelper.postError("云端同步失败", cause.getMessage());
            return;
        }
        if (res == null || res.actionType() == SyncResult.ActionType.CANCELLED) {
            return;
        }
        if (res.success()) {
            ToastUtils.showSuccess(target, res.message());
            String title = switch (res.actionType()) {
                case PULLED -> "云端拉取成功";
                case PUSHED -> "云端推送成功";
                case MERGED -> "云端合并同步成功";
                default -> "云端同步成功";
            };
            CloudSyncNotificationHelper.postSuccess(title, res.message());
            if ((res.actionType() == SyncResult.ActionType.PULLED
                    || res.actionType() == SyncResult.ActionType.MERGED)
                    && ownerWindow instanceof MainWindow mainWindow) {
                mainWindow.refreshData();
            }
        } else if (res.errorMessage() != null && !res.errorMessage().isBlank()) {
            ToastUtils.showError(target, res.errorMessage());
            CloudSyncNotificationHelper.postError("云端同步失败", res.errorMessage());
        }
    }

    private void reloadGistIdFromConfig() {
        String savedGistId = loadAppConfig().getCloudSync().getGistId();
        if (!savedGistId.isEmpty() && gistIdField.getText().trim().isEmpty()) {
            gistIdField.setText(savedGistId);
        }
    }

    private void setButtonsBusy(boolean busy) {
        if (testConnBtn != null) {
            testConnBtn.setEnabled(!busy);
        }
    }

    private void onSyncStateEvent(CloudSyncStateEvent event) {
        if (event == null) {
            return;
        }
        SwingUtilities.invokeLater(() -> refreshStatusBadge(event.getStatus(), event.getDetailMessage()));
    }

    private void refreshStatusBadge(SyncStatus status, String message) {
        Color color = switch (status) {
            case UP_TO_DATE -> ThemeUtils.getSuccessColor();
            case SYNCING, REMOTE_AHEAD -> ThemeUtils.getInfoColor();
            case CONFLICT -> ThemeUtils.getWarningColor();
            case ERROR -> ThemeUtils.getDangerColor();
            case DISABLED, IDLE -> UIManager.getColor("Label.disabledForeground");
        };
        statusBadgeLabel.setIcon(AppIcons.CLOUD_SYNC.get(AppIcons.SIZE_SMALL, color));
        statusBadgeLabel.setForeground(color);
        String raw = (message != null && !message.isBlank())
                ? message.trim()
                : I18nUtils.getString(I18nKeys.CLOUD_SYNC_STATUS_IDLE);
        // 折叠多行错误输出为单行摘要并支持自动省略号截断，完整内容放入悬停 Tooltip 避免遮挡左侧控件
        String singleLine = raw.replaceAll("\\s*\\r?\\n\\s*", " ");
        statusBadgeLabel.setText(singleLine);
        statusBadgeLabel.setToolTipText(raw.length() > 36 || raw.contains("\n")
                ? "<html><body style='width: 380px'>" + escapeHtml(raw).replace("\n", "<br>") + "</body></html>"
                : null);
    }

    private static String escapeHtml(String s) {
        return s.replace("&", "&amp;").replace("<", "&lt;").replace(">", "&gt;");
    }

    public JLabel getStatusBadgeLabel() {
        return statusBadgeLabel;
    }

    private void switchSubFormByProvider(CloudSyncProviderType type) {
        if (type == null) {
            return;
        }
        // 切换 GitHub/Gitee Gist 与 Repo 时保持内存中的 Token 同步一致，避免重复输入
        String gistTok = new String(gistTokenField.getPassword()).trim();
        String repoTok = new String(repoTokenField.getPassword()).trim();
        if (gistTok.isEmpty() && !repoTok.isEmpty()) {
            gistTokenField.setText(repoTok);
        } else if (repoTok.isEmpty() && !gistTok.isEmpty()) {
            repoTokenField.setText(gistTok);
        }

        // 切换私有 Git 仓库与通用原生 Git 仓库时保持远端仓库 URL 与分支名称同步
        if (repoRemoteUrlField != null && gitRemoteUrlField != null) {
            String repoUrl = repoRemoteUrlField.getText().trim();
            String nativeUrl = gitRemoteUrlField.getText().trim();
            if (nativeUrl.isEmpty() && !repoUrl.isEmpty()) {
                gitRemoteUrlField.setText(repoUrl);
            } else if (repoUrl.isEmpty() && !nativeUrl.isEmpty()) {
                repoRemoteUrlField.setText(nativeUrl);
            }
        }
        if (repoBranchField != null && gitNativeBranchField != null) {
            String repoBr = repoBranchField.getText().trim();
            String nativeBr = gitNativeBranchField.getText().trim();
            if ((nativeBr.isEmpty() || AppConstants.DEFAULT_CLOUD_SYNC_BRANCH.equals(nativeBr)) && !repoBr.isEmpty()) {
                gitNativeBranchField.setText(repoBr);
            } else if ((repoBr.isEmpty() || AppConstants.DEFAULT_CLOUD_SYNC_BRANCH.equals(repoBr)) && !nativeBr.isEmpty()) {
                repoBranchField.setText(nativeBr);
            }
        }

        switch (type) {
            case GITHUB_GIST, GITEE_GIST -> providerCardLayout.show(providerCardsPanel, SUBCARD_GIST);
            case GITHUB_REPO, GITEE_REPO, GITLAB_REPO -> providerCardLayout.show(providerCardsPanel, SUBCARD_REPO);
            case GIT_NATIVE -> providerCardLayout.show(providerCardsPanel, SUBCARD_GIT_NATIVE);
            case WEBDAV -> providerCardLayout.show(providerCardsPanel, SUBCARD_WEBDAV);
            case LOCAL_FOLDER -> providerCardLayout.show(providerCardsPanel, SUBCARD_LOCAL);
        }
        updateMasterPasswordState(type);
        revalidate();
        repaint();
    }

    /**
     * 根据存储后端类型动态更新「同步主密码」输入框的启用/置灰状态。
     * <p>
     * 在 Git 仓库模式（{@link CloudSyncProviderType#GITHUB_REPO}、{@link CloudSyncProviderType#GITEE_REPO}、
     * {@link CloudSyncProviderType#GIT_NATIVE}）下，各模块配置已通过内置字段级加密（{@code PasswordCrypto}）保护，
     * 无需填写额外的同步主密码，因此将输入框与显示切换按钮置灰。
     */
    private void updateMasterPasswordState(CloudSyncProviderType type) {
        if (masterPasswordField == null) {
            return;
        }
        boolean required = (type == null || !type.isGitRepositoryMode());
        masterPasswordField.setEnabled(required);
        if (masterPasswordEyeBtn != null) {
            masterPasswordEyeBtn.setEnabled(required);
        }
        if (masterPasswordLabel != null) {
            masterPasswordLabel.setEnabled(required);
        }
        if (!required) {
            masterPasswordField.setEchoChar(masterPasswordDefaultEchoChar);
            if (masterPasswordEyeBtn != null) {
                masterPasswordEyeBtn.setIcon(AppIcons.EYE_CLOSE.get(
                        AppIcons.SIZE_SMALL, UIManager.getColor("Label.disabledForeground")));
            }
            String disabledHint = I18nUtils.getString(I18nKeys.CLOUD_SYNC_PLACEHOLDER_MASTER_PASSWORD_GIT_DISABLED);
            masterPasswordField.putClientProperty(FlatClientProperties.PLACEHOLDER_TEXT, disabledHint);
            masterPasswordField.setToolTipText(disabledHint);
        } else {
            masterPasswordField.putClientProperty(FlatClientProperties.PLACEHOLDER_TEXT, null);
            masterPasswordField.setToolTipText(null);
        }
    }

    private static CloudSyncService getSyncServiceSafely() {
        try {
            return AppContext.getService(CloudSyncService.class);
        } catch (Exception ignored) {
            return null;
        }
    }

    private static JLabel addFormRow(JPanel panel, int row, String labelText, Component fieldComp) {
        GridBagConstraints lGbc = new GridBagConstraints();
        lGbc.gridx = 0;
        lGbc.gridy = row;
        lGbc.anchor = GridBagConstraints.WEST;
        lGbc.insets = new Insets(4, 0, 4, 12);
        JLabel lbl = createFormLabel(labelText);
        lbl.setPreferredSize(new Dimension(STANDARD_LABEL_WIDTH, 28));
        lbl.setMinimumSize(new Dimension(STANDARD_LABEL_WIDTH, 28));
        panel.add(lbl, lGbc);

        GridBagConstraints fGbc = new GridBagConstraints();
        fGbc.gridx = 1;
        fGbc.gridy = row;
        fGbc.weightx = 1.0;
        fGbc.anchor = GridBagConstraints.WEST;
        fGbc.insets = new Insets(4, 0, 4, 0);
        panel.add(fieldComp, fGbc);
        return lbl;
    }

    private static JLabel createFormLabel(String text) {
        JLabel label = new JLabel(text);
        label.setFont(FontUtils.getUIFont(Font.PLAIN, LABEL_FONT_SIZE));
        return label;
    }

    private static JPanel createInputWithActionBox(Component centerComp, Component eastComp) {
        JPanel box = new JPanel(new BorderLayout(6, 0));
        box.setOpaque(false);
        box.setPreferredSize(new Dimension(STANDARD_FIELD_WIDTH, 30));
        box.setMinimumSize(new Dimension(STANDARD_FIELD_WIDTH, 30));
        box.setMaximumSize(new Dimension(STANDARD_FIELD_WIDTH, 30));
        box.add(centerComp, BorderLayout.CENTER);
        if (eastComp != null) {
            box.add(eastComp, BorderLayout.EAST);
        }
        return box;
    }

    private static <T extends JComponent> T applyFieldStyle(T field) {
        field.putClientProperty(FlatClientProperties.STYLE, "arc: 6; margin: 2,6,2,6;");
        field.setFont(FontUtils.getUIFont(Font.PLAIN, 12.5f));
        return field;
    }

    private static JTextField createTextField(int width) {
        JTextField field = applyFieldStyle(new JTextField());
        if (width > 0) {
            field.setPreferredSize(new Dimension(width, 30));
            field.setMinimumSize(new Dimension(width, 30));
        }
        return field;
    }

    private static JPasswordField createPasswordField() {
        return applyFieldStyle(new JPasswordField());
    }

    private static JPanel wrapPasswordWithEye(JPasswordField pwdField) {
        char defaultEcho = pwdField.getEchoChar();
        JButton eyeBtn = new JButton(AppIcons.EYE_CLOSE.get(AppIcons.SIZE_SMALL, UIManager.getColor("Label.disabledForeground")));
        eyeBtn.putClientProperty("JButton.buttonType", "toolBarButton");
        eyeBtn.setPreferredSize(new Dimension(28, 28));
        eyeBtn.setMinimumSize(new Dimension(28, 28));
        eyeBtn.setFocusable(false);
        eyeBtn.setCursor(Cursor.getPredefinedCursor(Cursor.HAND_CURSOR));
        eyeBtn.addActionListener(e -> {
            boolean hidden = pwdField.getEchoChar() != (char) 0;
            if (hidden) {
                pwdField.setEchoChar((char) 0);
                eyeBtn.setIcon(AppIcons.EYE.get(AppIcons.SIZE_SMALL, ThemeUtils.getInfoColor()));
            } else {
                pwdField.setEchoChar(defaultEcho);
                eyeBtn.setIcon(AppIcons.EYE_CLOSE.get(AppIcons.SIZE_SMALL, UIManager.getColor("Label.disabledForeground")));
            }
        });
        return createInputWithActionBox(pwdField, eyeBtn);
    }

    private static JCheckBox createStyledCheckBox(String text) {
        JCheckBox cb = new JCheckBox(text);
        cb.setFont(FontUtils.getUIFont(Font.PLAIN, LABEL_FONT_SIZE));
        cb.setOpaque(false);
        cb.setFocusable(false);
        return cb;
    }

    private static JButton createActionButton(String text, AppIcons icon, Color iconColor, boolean primary) {
        JButton btn = new JButton(text, icon.get(AppIcons.SIZE_SMALL, primary ? Color.WHITE : iconColor));
        if (primary) {
            btn.putClientProperty("JButton.buttonType", "default");
            btn.setFont(FontUtils.getUIFont(Font.BOLD, 12f));
        } else {
            btn.setFont(FontUtils.getUIFont(Font.PLAIN, 12f));
        }
        btn.setFocusable(false);
        btn.setCursor(Cursor.getPredefinedCursor(Cursor.HAND_CURSOR));
        return btn;
    }

    // ==================== 供自动化单元测试读取控件引用 ====================

    public JCheckBox getEnabledCheckBox() {
        return enabledCheckBox;
    }

    public DropdownSelectButton<CloudSyncProviderType> getProviderSelectBtn() {
        return providerSelectBtn;
    }

    public JPasswordField getMasterPasswordField() {
        return masterPasswordField;
    }

    public JLabel getMasterPasswordLabel() {
        return masterPasswordLabel;
    }

    public JButton getMasterPasswordEyeBtn() {
        return masterPasswordEyeBtn;
    }

    public JTextField getGitAuthorField() {
        return gitAuthorField;
    }

    public JTextField getGitRemoteUrlField() {
        return gitRemoteUrlField;
    }

    public JTextField getRepoRemoteUrlField() {
        return repoRemoteUrlField;
    }

    public JButton getFetchRepoInfoBtn() {
        return fetchRepoInfoBtn;
    }

    public JTextField getRepoOwnerField() {
        return repoOwnerField;
    }

    public JTextField getRepoNameField() {
        return repoNameField;
    }

    public JTextField getRepoBranchField() {
        return repoBranchField;
    }

    public JTextField getRepoPathField() {
        return repoPathField;
    }

    public JPasswordField getRepoTokenField() {
        return repoTokenField;
    }

    public JTextField getGitCommitTemplateField() {
        return gitCommitTemplateField;
    }

    public JCheckBox getGitShowCommitDialogCheckBox() {
        return gitShowCommitDialogCheckBox;
    }

    private void runTestGitEnv() {
        GitEnvironmentService gitService = getGitEnvServiceSafely();
        if (gitService == null) {
            if (gitStatusBadgeLabel != null) gitStatusBadgeLabel.setText(I18nUtils.getString(I18nKeys.CLOUD_SYNC_UI_GIT_NOT_READY));
            return;
        }
        if (testGitBtn != null) testGitBtn.setEnabled(false);
        if (gitStatusBadgeLabel != null) {
            gitStatusBadgeLabel.setText(I18nUtils.getString(I18nKeys.CLOUD_SYNC_UI_GIT_PROBING));
            gitStatusBadgeLabel.setForeground(UIManager.getColor("Label.disabledForeground"));
        }

        String pathInput = gitExecPathField != null ? gitExecPathField.getText().trim() : "";
        gitService.testGitAsync(pathInput).whenComplete((res, ex) -> SwingUtilities.invokeLater(() -> {
            if (testGitBtn != null) testGitBtn.setEnabled(true);
            if (gitStatusBadgeLabel == null) return;
            if (ex != null || res == null || !res.available()) {
                gitStatusBadgeLabel.setIcon(AppIcons.CLOSE_ROUNDED.get(AppIcons.SIZE_SMALL, ThemeUtils.getDangerColor()));
                gitStatusBadgeLabel.setForeground(ThemeUtils.getDangerColor());
                gitStatusBadgeLabel.setText(res != null ? res.getFormattedSummary() : I18nUtils.getString(I18nKeys.CLOUD_SYNC_UI_GIT_DETECT_FAILED, (ex != null ? ex.getMessage() : "")));
            } else {
                gitStatusBadgeLabel.setIcon(AppIcons.ADD_ROUNDED.get(AppIcons.SIZE_SMALL, ThemeUtils.getSuccessColor()));
                gitStatusBadgeLabel.setForeground(ThemeUtils.getSuccessColor());
                gitStatusBadgeLabel.setText(res.getFormattedSummary());
                boolean autoFilled = false;
                if (gitExecPathField != null && !res.executablePath().isBlank()) {
                    String currentExec = gitExecPathField.getText().trim();
                    boolean needsReplace = currentExec.isEmpty()
                            || (GitEnvironmentService.isCrossPlatformDefaultGitPath(currentExec)
                            && !new File(currentExec).exists());
                    if (needsReplace) {
                        gitExecPathField.setText(res.executablePath());
                        autoFilled = true;
                    }
                }
                if (gitAuthorField != null && gitAuthorField.getText().trim().isEmpty() && !res.getAuthorIdentity().isBlank()) {
                    gitAuthorField.setText(res.getAuthorIdentity());
                    autoFilled = true;
                }
                if (autoFilled && onAutoPopulatedCallback != null) {
                    onAutoPopulatedCallback.run();
                }
            }
        }));
    }

    private static String formatAuthorDisplay(String name, String email) {
        if (name == null || name.isBlank()) return email != null ? email.trim() : "";
        if (email == null || email.isBlank()) return name.trim();
        return name.trim() + " <" + email.trim() + ">";
    }

    private static void parseAuthorToConfig(String raw, CloudSyncConfig cfg) {
        if (raw == null || raw.isBlank()) {
            cfg.setGitAuthorName("");
            cfg.setGitAuthorEmail("");
            return;
        }
        int lt = raw.indexOf('<');
        int gt = raw.indexOf('>');
        if (lt >= 0 && gt > lt) {
            cfg.setGitAuthorName(raw.substring(0, lt).trim());
            cfg.setGitAuthorEmail(raw.substring(lt + 1, gt).trim());
        } else if (raw.contains("@")) {
            cfg.setGitAuthorName("");
            cfg.setGitAuthorEmail(raw.trim());
        } else {
            cfg.setGitAuthorName(raw.trim());
            cfg.setGitAuthorEmail("");
        }
    }

    private static SyncSnapshotAssembler getSnapshotAssemblerSafely() {
        try {
            return AppContext.getService(SyncSnapshotAssembler.class);
        } catch (Exception ignored) {
            return null;
        }
    }

    private static GitEnvironmentService getGitEnvServiceSafely() {
        try {
            return AppContext.getService(GitEnvironmentService.class);
        } catch (Exception ignored) {
            return new GitEnvironmentService();
        }
    }

    // ==================== Scrollable 实现 ====================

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
