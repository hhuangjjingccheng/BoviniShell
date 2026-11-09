package com.jgl.bovinishell.ui.sync;

import com.formdev.flatlaf.FlatClientProperties;
import com.jgl.bovinishell.config.AppConfig;
import com.jgl.bovinishell.config.AppConfigManager;
import com.jgl.bovinishell.config.AppConstants;
import com.jgl.bovinishell.config.AppIcons;
import com.jgl.bovinishell.config.CloudSyncConfig;
import com.jgl.bovinishell.config.I18nKeys;
import com.jgl.bovinishell.core.AppContext;
import com.jgl.bovinishell.core.EventBusManager;
import com.jgl.bovinishell.core.event.CloudSyncStateEvent;
import com.jgl.bovinishell.service.ConfigImportExportService.ImportResult;
import com.jgl.bovinishell.service.ConfigImportExportService.ImportStrategy;
import com.jgl.bovinishell.sync.CloudSyncService;
import com.jgl.bovinishell.sync.model.CloudSyncProviderType;
import com.jgl.bovinishell.sync.model.SyncResult;
import com.jgl.bovinishell.sync.model.SyncStatus;
import com.jgl.bovinishell.ui.components.DropdownSelectButton;
import com.jgl.bovinishell.ui.components.TitledSeparator;
import com.jgl.bovinishell.utils.FontUtils;
import com.jgl.bovinishell.utils.I18nUtils;
import com.jgl.bovinishell.utils.ThemeUtils;
import com.jgl.bovinishell.utils.ToastUtils;

import javax.swing.BorderFactory;
import javax.swing.JButton;
import javax.swing.JCheckBox;
import javax.swing.JFileChooser;
import javax.swing.JLabel;
import javax.swing.JOptionPane;
import javax.swing.JPanel;
import javax.swing.JPasswordField;
import javax.swing.JTextField;
import javax.swing.SwingUtilities;
import javax.swing.UIManager;
import javax.swing.border.EmptyBorder;
import javax.swing.filechooser.FileNameExtensionFilter;
import java.awt.BorderLayout;
import java.awt.CardLayout;
import java.awt.Color;
import java.awt.Component;
import java.awt.Cursor;
import java.awt.Dimension;
import java.awt.FlowLayout;
import java.awt.Font;
import java.awt.GridBagConstraints;
import java.awt.GridBagLayout;
import java.awt.Insets;
import java.awt.Window;
import java.beans.Beans;
import java.io.File;
import java.util.List;
import java.util.function.Consumer;

/**
 * 系统设置中心内的「云端同步 (Cloud Sync)」专属配置与交互面板。
 * <p>
 * 支持切换 GitHub/Gitee Gist、GitHub/Gitee 私有仓库、WebDAV 及 iCloud Drive 本地云盘目录，
 * 内置零知识主密码配置、同步范围精细勾选及一键智能同步/推送/拉取/备份恢复操作。
 */
public class CloudSyncSettingsPanel extends JPanel {
    private static final String SUBCARD_GIST = "subcard_gist";
    private static final String SUBCARD_REPO = "subcard_repo";
    private static final String SUBCARD_WEBDAV = "subcard_webdav";
    private static final String SUBCARD_LOCAL = "subcard_local";

    private static final float LABEL_FONT_SIZE = 12.5f;
    private static final float DESC_FONT_SIZE = 11.5f;

    private final Window ownerWindow;

    // 顶部状态与快捷按钮
    private JCheckBox enabledCheckBox;
    private JLabel statusBadgeLabel;
    private JButton smartSyncBtn;
    private JButton pushBtn;
    private JButton pullBtn;
    private JButton testConnBtn;
    private JButton backupsBtn;

    // 存储后端切换
    private DropdownSelectButton<CloudSyncProviderType> providerSelectBtn;
    private CardLayout providerCardLayout;
    private JPanel providerCardsPanel;

    // Gist 表单控件
    private JPasswordField gistTokenField;
    private JTextField gistIdField;

    // 私有 Git 仓库表单控件
    private JPasswordField repoTokenField;
    private JTextField repoOwnerField;
    private JTextField repoNameField;
    private JTextField repoBranchField;
    private JTextField repoPathField;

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
    private JPasswordField masterPasswordField;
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

    private final Consumer<CloudSyncStateEvent> stateEventSubscriber = this::onSyncStateEvent;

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

        int row = 0;

        // ==================== 1. 同步状态与快捷操作 ====================
        gbc.gridy = row++;
        gbc.insets = new Insets(4, 0, 6, 0);
        form.add(new TitledSeparator(I18nUtils.getString(I18nKeys.CLOUD_SYNC_SECTION_STATUS)), gbc);

        gbc.gridy = row++;
        gbc.insets = new Insets(2, 0, 8, 0);
        form.add(createStatusBannerCard(), gbc);

        // ==================== 2. 无服务器存储后端配置 ====================
        gbc.gridy = row++;
        gbc.insets = new Insets(8, 0, 6, 0);
        form.add(new TitledSeparator(I18nUtils.getString(I18nKeys.CLOUD_SYNC_SECTION_PROVIDER)), gbc);

        gbc.gridy = row++;
        gbc.insets = new Insets(2, 0, 6, 0);
        JPanel providerSelectorRow = new JPanel(new FlowLayout(FlowLayout.LEFT, 0, 0));
        providerSelectorRow.setOpaque(false);
        JLabel providerLabel = createFormLabel(I18nUtils.getString(I18nKeys.CLOUD_SYNC_PROVIDER_LABEL));
        providerLabel.setPreferredSize(new Dimension(145, 30));
        providerSelectorRow.add(providerLabel);

        providerSelectBtn = new DropdownSelectButton<>(CloudSyncProviderType.values());
        providerSelectBtn.setPreferredSize(new Dimension(340, 30));
        providerSelectBtn.setPopupDirection(DropdownSelectButton.PopupDirection.DOWN);
        providerSelectorRow.add(providerSelectBtn);
        form.add(providerSelectorRow, gbc);

        providerCardLayout = new CardLayout();
        providerCardsPanel = new JPanel(providerCardLayout);
        providerCardsPanel.setOpaque(false);
        providerCardsPanel.setBorder(BorderFactory.createCompoundBorder(
                BorderFactory.createLineBorder(ThemeUtils.getHeaderSeparatorColor(), 1, true),
                new EmptyBorder(10, 12, 10, 12)
        ));
        providerCardsPanel.add(createGistSubForm(), SUBCARD_GIST);
        providerCardsPanel.add(createRepoSubForm(), SUBCARD_REPO);
        providerCardsPanel.add(createWebDavSubForm(), SUBCARD_WEBDAV);
        providerCardsPanel.add(createLocalFolderSubForm(), SUBCARD_LOCAL);

        gbc.gridy = row++;
        gbc.insets = new Insets(2, 0, 8, 0);
        form.add(providerCardsPanel, gbc);

        // ==================== 3. 零知识端到端加密 ====================
        gbc.gridy = row++;
        gbc.insets = new Insets(8, 0, 6, 0);
        form.add(new TitledSeparator(I18nUtils.getString(I18nKeys.CLOUD_SYNC_SECTION_CRYPTO)), gbc);

        gbc.gridy = row++;
        gbc.insets = new Insets(2, 0, 4, 0);
        form.add(createCryptoFormPanel(), gbc);

        gbc.gridy = row++;
        gbc.insets = new Insets(0, 2, 8, 0);
        form.add(createDescriptionLabel(I18nUtils.getString(I18nKeys.CLOUD_SYNC_DESC_MASTER_PASSWORD)), gbc);

        // ==================== 4. 同步范围与自动化策略 ====================
        gbc.gridy = row++;
        gbc.insets = new Insets(8, 0, 6, 0);
        form.add(new TitledSeparator(I18nUtils.getString(I18nKeys.CLOUD_SYNC_SECTION_SCOPE)), gbc);

        gbc.gridy = row++;
        gbc.insets = new Insets(2, 0, 8, 0);
        form.add(createScopeAndAutomationCard(), gbc);

        add(form, BorderLayout.NORTH);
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

        statusBadgeLabel = new JLabel(I18nUtils.getString(I18nKeys.CLOUD_SYNC_STATUS_DISABLED));
        statusBadgeLabel.setIcon(AppIcons.CLOUD_SYNC.get(AppIcons.SIZE_SMALL, UIManager.getColor("Label.disabledForeground")));
        statusBadgeLabel.setFont(FontUtils.getUIFont(Font.PLAIN, 12f));
        statusBadgeLabel.setForeground(UIManager.getColor("Label.disabledForeground"));
        topRow.add(statusBadgeLabel, BorderLayout.EAST);
        card.add(topRow, BorderLayout.NORTH);

        JPanel actionRow = new JPanel(new FlowLayout(FlowLayout.LEFT, 8, 0));
        actionRow.setOpaque(false);

        Color iconFg = UIManager.getColor("Button.foreground");
        smartSyncBtn = createActionButton(I18nUtils.getString(I18nKeys.CLOUD_SYNC_BTN_SMART_SYNC),
                AppIcons.REFRESH, ThemeUtils.getInfoColor(), true);
        pushBtn = createActionButton(I18nUtils.getString(I18nKeys.CLOUD_SYNC_BTN_PUSH),
                AppIcons.UPLOAD, iconFg, false);
        pullBtn = createActionButton(I18nUtils.getString(I18nKeys.CLOUD_SYNC_BTN_PULL),
                AppIcons.DOWNLOAD, iconFg, false);
        testConnBtn = createActionButton(I18nUtils.getString(I18nKeys.CLOUD_SYNC_BTN_TEST),
                AppIcons.FLASH, iconFg, false);
        backupsBtn = createActionButton(I18nUtils.getString(I18nKeys.CLOUD_SYNC_BTN_BACKUPS),
                AppIcons.FOLDER, iconFg, false);

        actionRow.add(smartSyncBtn);
        actionRow.add(pushBtn);
        actionRow.add(pullBtn);
        actionRow.add(testConnBtn);
        actionRow.add(backupsBtn);
        card.add(actionRow, BorderLayout.SOUTH);

        return card;
    }

    private JPanel createGistSubForm() {
        JPanel p = new JPanel(new GridBagLayout());
        p.setOpaque(false);

        gistTokenField = createPasswordField(320);
        gistIdField = createTextField(320);

        addFormRow(p, 0, I18nUtils.getString(I18nKeys.CLOUD_SYNC_FIELD_TOKEN), wrapPasswordWithEye(gistTokenField));
        addFormRow(p, 1, I18nUtils.getString(I18nKeys.CLOUD_SYNC_FIELD_GIST_ID), gistIdField);

        GridBagConstraints hintGbc = new GridBagConstraints();
        hintGbc.gridx = 1;
        hintGbc.gridy = 2;
        hintGbc.weightx = 1.0;
        hintGbc.fill = GridBagConstraints.HORIZONTAL;
        hintGbc.anchor = GridBagConstraints.WEST;
        hintGbc.insets = new Insets(0, 0, 2, 0);
        p.add(createDescriptionLabel(I18nUtils.getString(I18nKeys.CLOUD_SYNC_FIELD_GIST_HINT)), hintGbc);
        return p;
    }

    private JPanel createRepoSubForm() {
        JPanel p = new JPanel(new GridBagLayout());
        p.setOpaque(false);

        repoTokenField = createPasswordField(320);
        repoOwnerField = createTextField(180);
        repoNameField = createTextField(180);
        repoBranchField = createTextField(140);
        repoBranchField.setText(AppConstants.DEFAULT_CLOUD_SYNC_BRANCH);
        repoPathField = createTextField(260);
        repoPathField.setText(AppConstants.CLOUD_SYNC_VAULT_FILENAME);

        addFormRow(p, 0, I18nUtils.getString(I18nKeys.CLOUD_SYNC_FIELD_TOKEN), wrapPasswordWithEye(repoTokenField));
        addFormRow(p, 1, I18nUtils.getString(I18nKeys.CLOUD_SYNC_FIELD_REPO_OWNER), repoOwnerField);
        addFormRow(p, 2, I18nUtils.getString(I18nKeys.CLOUD_SYNC_FIELD_REPO_NAME), repoNameField);
        addFormRow(p, 3, I18nUtils.getString(I18nKeys.CLOUD_SYNC_FIELD_REPO_BRANCH), repoBranchField);
        addFormRow(p, 4, I18nUtils.getString(I18nKeys.CLOUD_SYNC_FIELD_REPO_PATH), repoPathField);
        return p;
    }

    private JPanel createWebDavSubForm() {
        JPanel p = new JPanel(new GridBagLayout());
        p.setOpaque(false);

        webDavUrlField = createTextField(340);
        webDavUrlField.putClientProperty(FlatClientProperties.PLACEHOLDER_TEXT, "https://dav.jianguoyun.com/dav/");
        webDavUserField = createTextField(240);
        webDavPassField = createPasswordField(240);
        webDavDirField = createTextField(240);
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

        localFolderField = createTextField(260);
        browseLocalBtn = new JButton(I18nUtils.getString(I18nKeys.CLOUD_SYNC_BTN_BROWSE));
        browseLocalBtn.setFont(FontUtils.getUIFont(Font.PLAIN, 12f));
        browseLocalBtn.setFocusable(false);

        locateICloudBtn = new JButton(I18nUtils.getString(I18nKeys.CLOUD_SYNC_BTN_LOCATE_ICLOUD));
        locateICloudBtn.setIcon(AppIcons.FOLDER.get(AppIcons.SIZE_SMALL, UIManager.getColor("Button.foreground")));
        locateICloudBtn.setFont(FontUtils.getUIFont(Font.PLAIN, 12f));
        locateICloudBtn.setFocusable(false);

        JPanel dirBox = new JPanel(new FlowLayout(FlowLayout.LEFT, 6, 0));
        dirBox.setOpaque(false);
        dirBox.add(localFolderField);
        dirBox.add(browseLocalBtn);
        dirBox.add(locateICloudBtn);

        addFormRow(p, 0, I18nUtils.getString(I18nKeys.CLOUD_SYNC_FIELD_LOCAL_DIR), dirBox);

        GridBagConstraints hintGbc = new GridBagConstraints();
        hintGbc.gridx = 1;
        hintGbc.gridy = 1;
        hintGbc.weightx = 1.0;
        hintGbc.fill = GridBagConstraints.HORIZONTAL;
        hintGbc.anchor = GridBagConstraints.WEST;
        hintGbc.insets = new Insets(2, 0, 2, 0);
        p.add(createDescriptionLabel(I18nUtils.getString(I18nKeys.CLOUD_SYNC_FIELD_LOCAL_HINT)), hintGbc);
        return p;
    }

    private JPanel createCryptoFormPanel() {
        JPanel p = new JPanel(new GridBagLayout());
        p.setOpaque(false);

        masterPasswordField = createPasswordField(280);
        deviceNameField = createTextField(240);
        cipherSuiteSelectBtn = new DropdownSelectButton<>(new String[]{
                I18nUtils.getString(I18nKeys.CLOUD_SYNC_CIPHER_AES256),
                I18nUtils.getString(I18nKeys.CLOUD_SYNC_CIPHER_SM4)
        });
        cipherSuiteSelectBtn.setPreferredSize(new Dimension(320, 30));
        cipherSuiteSelectBtn.setPopupDirection(DropdownSelectButton.PopupDirection.DOWN);

        addFormRow(p, 0, I18nUtils.getString(I18nKeys.CLOUD_SYNC_FIELD_MASTER_PASSWORD), wrapPasswordWithEye(masterPasswordField));
        addFormRow(p, 1, I18nUtils.getString(I18nKeys.CLOUD_SYNC_FIELD_DEVICE_NAME), deviceNameField);
        addFormRow(p, 2, I18nUtils.getString(I18nKeys.CLOUD_SYNC_LABEL_CIPHER_SUITE), cipherSuiteSelectBtn);
        return p;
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
        providerSelectBtn.addSelectionListener(item -> switchSubFormByProvider(item));

        browseLocalBtn.addActionListener(e -> {
            JFileChooser chooser = new JFileChooser();
            chooser.setFileSelectionMode(JFileChooser.DIRECTORIES_ONLY);
            String current = localFolderField.getText().trim();
            if (!current.isEmpty()) {
                chooser.setSelectedFile(new File(current));
            }
            if (chooser.showOpenDialog(this) == JFileChooser.APPROVE_OPTION && chooser.getSelectedFile() != null) {
                localFolderField.setText(chooser.getSelectedFile().getAbsolutePath());
            }
        });

        locateICloudBtn.addActionListener(e -> {
            String detected = CloudSyncConfig.detectDefaultCloudFolderPath();
            localFolderField.setText(detected);
            ToastUtils.showSuccess(ownerWindow != null ? ownerWindow : this,
                    I18nUtils.getMessage(I18nKeys.CLOUD_SYNC_TOAST_ICLOUD_LOCATED, detected));
        });

        testConnBtn.addActionListener(e -> runTestConnection());
        smartSyncBtn.addActionListener(e -> runSmartSync());
        pushBtn.addActionListener(e -> runPushNow());
        pullBtn.addActionListener(e -> runPullNow());
        backupsBtn.addActionListener(e -> openLocalBackupRestoreChooser());

        EventBusManager.subscribe(CloudSyncStateEvent.class, stateEventSubscriber);
    }

    /**
     * 从全局配置实体加载表单值。
     *
     * @param appConfig 全局应用配置
     */
    public void loadFromConfig(AppConfig appConfig) {
        CloudSyncConfig cfg = appConfig != null ? appConfig.getCloudSync() : new CloudSyncConfig();

        enabledCheckBox.setSelected(cfg.isEnabled());
        CloudSyncProviderType type = cfg.getProviderTypeEnum();
        providerSelectBtn.setSelectedItem(type);
        switchSubFormByProvider(type);

        String plainToken = cfg.getAccessTokenPlain();
        gistTokenField.setText(plainToken);
        repoTokenField.setText(plainToken);
        gistIdField.setText(cfg.getGistId());

        repoOwnerField.setText(cfg.getRepoOwner());
        repoNameField.setText(cfg.getRepoName());
        repoBranchField.setText(cfg.getRepoBranch());
        repoPathField.setText(cfg.getRepoFilePath());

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
        if (service != null) {
            refreshStatusBadge(service.getCurrentStatus(), service.getLastStatusMessage());
        }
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
        populateSyncConfigFromForm(cfg);
    }

    /**
     * 恢复云同步表单默认设置（保留已填凭据以免误删密钥，重置开关与选项）。
     */
    public void resetDefaults() {
        enabledCheckBox.setSelected(false);
        providerSelectBtn.setSelectedItem(CloudSyncProviderType.GITHUB_GIST);
        switchSubFormByProvider(CloudSyncProviderType.GITHUB_GIST);
        repoBranchField.setText(AppConstants.DEFAULT_CLOUD_SYNC_BRANCH);
        repoPathField.setText(AppConstants.CLOUD_SYNC_VAULT_FILENAME);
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

    /**
     * 构建草稿配置副本（供不落盘连通性测试使用）。
     *
     * @return 草稿 CloudSyncConfig 实例
     */
    public CloudSyncConfig buildDraftConfigFromForm() {
        CloudSyncConfig draft = AppConfigManager.loadConfig().getCloudSync().copy();
        populateSyncConfigFromForm(draft);
        return draft;
    }

    private void populateSyncConfigFromForm(CloudSyncConfig cfg) {
        cfg.setEnabled(enabledCheckBox.isSelected());
        CloudSyncProviderType selectedType = providerSelectBtn.getSelectedItem();
        if (selectedType == null) {
            selectedType = CloudSyncProviderType.GITHUB_GIST;
        }
        cfg.setProviderTypeEnum(selectedType);

        if (selectedType == CloudSyncProviderType.GITHUB_GIST || selectedType == CloudSyncProviderType.GITEE_GIST) {
            cfg.setAccessTokenPlain(new String(gistTokenField.getPassword()).trim());
        } else if (selectedType == CloudSyncProviderType.GITHUB_REPO || selectedType == CloudSyncProviderType.GITEE_REPO) {
            cfg.setAccessTokenPlain(new String(repoTokenField.getPassword()).trim());
        }

        cfg.setGistId(gistIdField.getText().trim());
        cfg.setRepoOwner(repoOwnerField.getText().trim());
        cfg.setRepoName(repoNameField.getText().trim());
        cfg.setRepoBranch(repoBranchField.getText().trim());
        cfg.setRepoFilePath(repoPathField.getText().trim());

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
    }

    private void flushFormToPersistentConfig() {
        AppConfig config = AppConfigManager.loadConfig();
        applyToConfig(config);
        AppConfigManager.saveConfig(config);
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
                ToastUtils.showError(target, cause.getMessage());
            } else {
                ToastUtils.showSuccess(target, I18nUtils.getString(I18nKeys.CLOUD_SYNC_TOAST_TEST_OK));
            }
        }));
    }

    private void runSmartSync() {
        CloudSyncService service = getSyncServiceSafely();
        if (service == null) {
            return;
        }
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
        flushFormToPersistentConfig();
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
        JFileChooser chooser = new JFileChooser(backups.get(0).getParentFile());
        chooser.setDialogTitle(I18nUtils.getString(I18nKeys.CLOUD_SYNC_BACKUP_CHOOSER_TITLE));
        chooser.setSelectedFile(backups.get(0));
        chooser.setFileFilter(new FileNameExtensionFilter("ZIP (*.zip)", "zip"));
        if (chooser.showOpenDialog(this) == JFileChooser.APPROVE_OPTION && chooser.getSelectedFile() != null) {
            File chosen = chooser.getSelectedFile();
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
        }
    }

    private void handleSyncResultToast(SyncResult res, Throwable ex) {
        Window target = ownerWindow != null ? ownerWindow : SwingUtilities.getWindowAncestor(this);
        if (ex != null) {
            Throwable cause = ex.getCause() != null ? ex.getCause() : ex;
            ToastUtils.showError(target, cause.getMessage());
            return;
        }
        if (res == null || res.actionType() == SyncResult.ActionType.CANCELLED) {
            return;
        }
        if (res.success()) {
            ToastUtils.showSuccess(target, res.message());
        } else if (res.errorMessage() != null && !res.errorMessage().isBlank()) {
            ToastUtils.showError(target, res.errorMessage());
        }
    }

    private void reloadGistIdFromConfig() {
        String savedGistId = AppConfigManager.loadConfig().getCloudSync().getGistId();
        if (!savedGistId.isEmpty() && gistIdField.getText().trim().isEmpty()) {
            gistIdField.setText(savedGistId);
        }
    }

    private void setButtonsBusy(boolean busy) {
        smartSyncBtn.setEnabled(!busy);
        pushBtn.setEnabled(!busy);
        pullBtn.setEnabled(!busy);
        testConnBtn.setEnabled(!busy);
        backupsBtn.setEnabled(!busy);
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
        statusBadgeLabel.setText(message != null && !message.isBlank()
                ? message : I18nUtils.getString(I18nKeys.CLOUD_SYNC_STATUS_IDLE));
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

        switch (type) {
            case GITHUB_GIST, GITEE_GIST -> providerCardLayout.show(providerCardsPanel, SUBCARD_GIST);
            case GITHUB_REPO, GITEE_REPO -> providerCardLayout.show(providerCardsPanel, SUBCARD_REPO);
            case WEBDAV -> providerCardLayout.show(providerCardsPanel, SUBCARD_WEBDAV);
            case LOCAL_FOLDER -> providerCardLayout.show(providerCardsPanel, SUBCARD_LOCAL);
        }
        revalidate();
        repaint();
    }

    private static CloudSyncService getSyncServiceSafely() {
        try {
            return AppContext.getService(CloudSyncService.class);
        } catch (Exception ignored) {
            return null;
        }
    }

    private static void addFormRow(JPanel panel, int row, String labelText, Component fieldComp) {
        GridBagConstraints lGbc = new GridBagConstraints();
        lGbc.gridx = 0;
        lGbc.gridy = row;
        lGbc.anchor = GridBagConstraints.WEST;
        lGbc.insets = new Insets(4, 0, 4, 12);
        JLabel lbl = createFormLabel(labelText);
        lbl.setPreferredSize(new Dimension(135, 28));
        panel.add(lbl, lGbc);

        GridBagConstraints fGbc = new GridBagConstraints();
        fGbc.gridx = 1;
        fGbc.gridy = row;
        fGbc.weightx = 1.0;
        fGbc.anchor = GridBagConstraints.WEST;
        fGbc.insets = new Insets(4, 0, 4, 0);
        panel.add(fieldComp, fGbc);
    }

    private static JLabel createFormLabel(String text) {
        JLabel label = new JLabel(text);
        label.setFont(FontUtils.getUIFont(Font.PLAIN, LABEL_FONT_SIZE));
        return label;
    }

    private static JLabel createDescriptionLabel(String text) {
        JLabel label = new JLabel("<html><body style='width: 480px;'>" + text + "</body></html>");
        label.setFont(FontUtils.getUIFont(Font.PLAIN, DESC_FONT_SIZE));
        label.setForeground(UIManager.getColor("Label.disabledForeground"));
        return label;
    }

    private static JTextField createTextField(int width) {
        JTextField field = new JTextField();
        field.setPreferredSize(new Dimension(width, 30));
        field.putClientProperty(FlatClientProperties.STYLE, "arc: 6; margin: 2,6,2,6;");
        field.setFont(FontUtils.getUIFont(Font.PLAIN, 12.5f));
        return field;
    }

    private static JPasswordField createPasswordField(int width) {
        JPasswordField field = new JPasswordField();
        field.setPreferredSize(new Dimension(width, 30));
        field.putClientProperty(FlatClientProperties.STYLE, "arc: 6; margin: 2,6,2,6;");
        field.setFont(FontUtils.getUIFont(Font.PLAIN, 12.5f));
        return field;
    }

    private static JPanel wrapPasswordWithEye(JPasswordField pwdField) {
        JPanel box = new JPanel(new FlowLayout(FlowLayout.LEFT, 4, 0));
        box.setOpaque(false);
        box.add(pwdField);

        char defaultEcho = pwdField.getEchoChar();
        JButton eyeBtn = new JButton(AppIcons.EYE_CLOSE.get(AppIcons.SIZE_SMALL, UIManager.getColor("Label.disabledForeground")));
        eyeBtn.putClientProperty("JButton.buttonType", "toolBarButton");
        eyeBtn.setPreferredSize(new Dimension(28, 28));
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
        box.add(eyeBtn);
        return box;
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

    public DropdownSelectButton<String> getCipherSuiteSelectBtn() {
        return cipherSuiteSelectBtn;
    }

    public JCheckBox getIncludeKeyFilesCheckBox() {
        return includeKeyFilesCheckBox;
    }
}
