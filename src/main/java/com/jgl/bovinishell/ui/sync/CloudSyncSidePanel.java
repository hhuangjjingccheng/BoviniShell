package com.jgl.bovinishell.ui.sync;

import com.formdev.flatlaf.FlatClientProperties;
import com.jgl.bovinishell.config.AppConfig;
import com.jgl.bovinishell.config.AppConfigManager;
import com.jgl.bovinishell.config.AppIcons;
import com.jgl.bovinishell.config.CloudSyncConfig;
import com.jgl.bovinishell.config.I18nKeys;
import com.jgl.bovinishell.core.AppContext;
import com.jgl.bovinishell.core.EventBusManager;
import com.jgl.bovinishell.core.event.AppConfigChangedEvent;
import com.jgl.bovinishell.core.event.CloudSyncStateEvent;
import com.jgl.bovinishell.model.AreaType;
import com.jgl.bovinishell.service.ConfigImportExportService.ImportResult;
import com.jgl.bovinishell.service.ConfigImportExportService.ImportStrategy;
import com.jgl.bovinishell.sync.CloudSyncService;
import com.jgl.bovinishell.sync.model.CloudSyncProviderType;
import com.jgl.bovinishell.sync.model.SyncPlainSnapshot;
import com.jgl.bovinishell.sync.model.SyncResult;
import com.jgl.bovinishell.sync.model.SyncResult.ActionType;
import com.jgl.bovinishell.sync.model.SyncStatus;
import com.jgl.bovinishell.sync.snapshot.SyncSnapshotAssembler;
import com.jgl.bovinishell.ui.AreaWallpaperRenderer;
import com.jgl.bovinishell.ui.MainWindow;
import com.jgl.bovinishell.ui.components.RoundedCardPanel;
import com.jgl.bovinishell.ui.dialog.DialogWallpaperSupport;
import com.jgl.bovinishell.ui.dialog.GitCommitDialog;
import com.jgl.bovinishell.ui.dialog.SettingsDialog;
import com.jgl.bovinishell.utils.FontUtils;
import com.jgl.bovinishell.utils.I18nUtils;
import com.jgl.bovinishell.utils.ScrollBarUtils;
import com.jgl.bovinishell.utils.ThemeUtils;
import com.jgl.bovinishell.utils.ToastUtils;

import javax.swing.BorderFactory;
import javax.swing.Icon;
import javax.swing.JButton;
import javax.swing.JLabel;
import javax.swing.JPanel;
import javax.swing.JScrollPane;
import javax.swing.Scrollable;
import javax.swing.SwingConstants;
import javax.swing.SwingUtilities;
import javax.swing.UIManager;
import javax.swing.border.EmptyBorder;
import java.awt.BorderLayout;
import java.awt.Color;
import java.awt.Component;
import java.awt.Cursor;
import java.awt.Dimension;
import java.awt.Font;
import java.awt.Graphics;
import java.awt.Graphics2D;
import java.awt.GridBagConstraints;
import java.awt.GridBagLayout;
import java.awt.GridLayout;
import java.awt.Insets;
import java.awt.Rectangle;
import java.awt.RenderingHints;
import java.awt.Window;
import java.awt.geom.RoundRectangle2D;
import java.beans.Beans;
import java.io.File;
import java.util.List;

/**
 * 左侧无服务器云端同步抽屉面板 (CloudSyncSidePanel)。
 * <p>
 * 挂载于主窗口左侧工作区（与会话资源管理器共享停靠抽屉与毛玻璃背景），
 * 全程采用对称式 {@link GridBagLayout} 与 {@link BorderLayout} 栅格约束（左右统一 10px 安全边距），
 * 提供云同步实时状态卡片、一键智能同步 / 上传 / 拉取、本地同步前安全还原点浏览与恢复能力。
 */
public class CloudSyncSidePanel extends RoundedCardPanel {
    private static final int SIDE_PADDING = 10;
    private static final int INNER_CARD_ARC = 8;
    private static final int PRIMARY_BTN_HEIGHT = 30;
    private static final int SECONDARY_BTN_HEIGHT = 28;
    private static final int BACKUP_ROW_HEIGHT = 36;
    private static final int STATUS_DOT_SIZE = 8;
    private static final int BYTES_PER_KB = 1024;

    private final MainWindow mainWindow;
    private JLabel titleLabel;
    private JButton configureBtn;
    private JPanel statusCard;
    private StatusDotIcon statusDotIcon;
    private JLabel statusTextLabel;
    private JLabel revisionBadgeLabel;
    private JLabel providerMetaLabel;
    private JButton smartSyncBtn;
    private JPanel subBtnRow;
    private JButton pushBtn;
    private JButton pullBtn;
    private JLabel backupsTitleLabel;
    private JLabel backupsCountLabel;
    private ViewportWidthListPanel backupListPanel;
    private JScrollPane backupScrollPane;

    /**
     * 设计时无参构造函数（专供可视化设计器与独立测试使用）。
     */
    public CloudSyncSidePanel() {
        this(null);
    }

    /**
     * 构造绑定主窗口上下文的左侧云同步抽屉面板。
     *
     * @param mainWindow 所属主窗口（可为空）
     */
    public CloudSyncSidePanel(MainWindow mainWindow) {
        this.mainWindow = mainWindow;
        initComponents();
        if (!Beans.isDesignTime()) {
            initEvents();
            refreshPanelState();
            DialogWallpaperSupport.syncAreaGlassStyle(this, AreaType.EXPLORER);
            AreaWallpaperRenderer.forArea(AreaType.EXPLORER).addChangeListener(() -> {
                DialogWallpaperSupport.syncAreaGlassStyle(this, AreaType.EXPLORER);
                repaint();
            });
        }
    }

    private void initComponents() {
        setLayout(new BorderLayout());

        // 1. 顶部标题栏（左右严格对称 SIDE_PADDING 内边距，对齐 ExplorerPanel / McpMonitorPanel 标准头部）
        JPanel topHeader = new JPanel(new BorderLayout(6, 0));
        topHeader.setOpaque(false);
        topHeader.setPreferredSize(new Dimension(0, ThemeUtils.getHeaderHeight()));
        topHeader.setBorder(BorderFactory.createCompoundBorder(
                BorderFactory.createMatteBorder(0, 0, 1, 0, ThemeUtils.getHeaderSeparatorColor()),
                BorderFactory.createEmptyBorder(0, SIDE_PADDING, 0, SIDE_PADDING)
        ));

        JPanel headerLeft = new JPanel(new BorderLayout(6, 0));
        headerLeft.setOpaque(false);
        JLabel headerIcon = new JLabel(AppIcons.CLOUD_SYNC.get(AppIcons.SIZE_SMALL));
        headerLeft.add(headerIcon, BorderLayout.WEST);

        titleLabel = new JLabel(I18nUtils.getString(I18nKeys.CLOUD_SYNC_NAV_TITLE));
        titleLabel.setForeground(UIManager.getColor("Label.foreground"));
        titleLabel.setFont(FontUtils.getUIFont(Font.BOLD, 12.5f));
        headerLeft.add(titleLabel, BorderLayout.CENTER);
        topHeader.add(headerLeft, BorderLayout.WEST);

        configureBtn = new JButton(
                I18nUtils.getString(I18nKeys.CLOUD_SYNC_SIDEBAR_BTN_CONFIGURE),
                AppIcons.SETTING.get(AppIcons.SIZE_SMALL, ThemeUtils.getInfoColor())
        );
        configureBtn.putClientProperty("JButton.buttonType", "toolBarButton");
        configureBtn.putClientProperty(FlatClientProperties.STYLE, "arc: 6; margin: 1,4,1,4;");
        configureBtn.setFocusable(false);
        configureBtn.setFont(FontUtils.getUIFont(Font.PLAIN, 12f));
        configureBtn.setForeground(ThemeUtils.getInfoColor());
        configureBtn.setCursor(Cursor.getPredefinedCursor(Cursor.HAND_CURSOR));
        topHeader.add(configureBtn, BorderLayout.EAST);

        // 2. 控制区（采用 GridBagLayout weightx=1.0 + fill=HORIZONTAL，彻底杜绝 BoxLayout 左右偏移）
        JPanel controlSection = new JPanel(new GridBagLayout());
        controlSection.setOpaque(false);
        controlSection.setBorder(new EmptyBorder(10, SIDE_PADDING, 6, SIDE_PADDING));

        // 2.1 状态概览微透圆角卡片
        statusCard = new InnerGlassCardPanel();
        statusCard.setLayout(new BorderLayout(0, 4));
        statusCard.setBorder(new EmptyBorder(8, 10, 8, 10));

        JPanel statusTopRow = new JPanel(new BorderLayout(6, 0));
        statusTopRow.setOpaque(false);

        statusDotIcon = new StatusDotIcon(UIManager.getColor("Label.disabledForeground"));
        statusTextLabel = new JLabel(I18nUtils.getString(I18nKeys.CLOUD_SYNC_STATUS_DISABLED), statusDotIcon, SwingConstants.LEFT);
        statusTextLabel.setIconTextGap(6);
        statusTextLabel.setFont(FontUtils.getUIFont(Font.BOLD, 12f));
        statusTextLabel.setForeground(UIManager.getColor("Label.foreground"));
        statusTextLabel.setMinimumSize(new Dimension(0, 18));
        statusTopRow.add(statusTextLabel, BorderLayout.CENTER);

        revisionBadgeLabel = new JLabel("");
        revisionBadgeLabel.setFont(FontUtils.getUIFont(Font.PLAIN, 11f));
        revisionBadgeLabel.setForeground(ThemeUtils.getInfoColor());
        statusTopRow.add(revisionBadgeLabel, BorderLayout.EAST);
        statusCard.add(statusTopRow, BorderLayout.NORTH);

        providerMetaLabel = new JLabel("");
        providerMetaLabel.setFont(FontUtils.getUIFont(Font.PLAIN, 11f));
        providerMetaLabel.setForeground(UIManager.getColor("Label.disabledForeground"));
        providerMetaLabel.setMinimumSize(new Dimension(0, 16));
        providerMetaLabel.setPreferredSize(new Dimension(0, 16));
        statusCard.add(providerMetaLabel, BorderLayout.SOUTH);

        GridBagConstraints gbcCard = createFullWidthGbc(0, new Insets(0, 0, 10, 0));
        controlSection.add(statusCard, gbcCard);

        // 2.2 主操作按钮：智能同步（标记为 default 主按钮，壁纸开启时自动呈现半透宝石蓝水晶质感）
        smartSyncBtn = new JButton(
                I18nUtils.getString(I18nKeys.CLOUD_SYNC_BTN_SMART_SYNC),
                AppIcons.REFRESH.get(AppIcons.SIZE_SMALL, Color.WHITE)
        );
        smartSyncBtn.putClientProperty("JButton.buttonType", "default");
        smartSyncBtn.putClientProperty(FlatClientProperties.STYLE, "arc: 6; margin: 2,8,2,8; focusWidth: 0; innerFocusWidth: 0;");
        smartSyncBtn.setBackground(ThemeUtils.getInfoColor());
        smartSyncBtn.setForeground(Color.WHITE);
        smartSyncBtn.setFont(FontUtils.getUIFont(Font.BOLD, 12f));
        smartSyncBtn.setFocusable(false);
        smartSyncBtn.setCursor(Cursor.getPredefinedCursor(Cursor.HAND_CURSOR));
        smartSyncBtn.setPreferredSize(new Dimension(0, PRIMARY_BTN_HEIGHT));
        smartSyncBtn.setMinimumSize(new Dimension(0, PRIMARY_BTN_HEIGHT));

        GridBagConstraints gbcPrimary = createFullWidthGbc(1, new Insets(0, 0, 8, 0));
        controlSection.add(smartSyncBtn, gbcPrimary);

        // 2.3 双列等宽副操作按钮：上传 / 拉取（紧凑文案杜绝窄栏省略号截断）
        subBtnRow = new JPanel(new GridLayout(1, 2, 8, 0));
        subBtnRow.setOpaque(false);

        Color fg = UIManager.getColor("Button.foreground");
        pushBtn = new JButton(
                I18nUtils.getString(I18nKeys.CLOUD_SYNC_SIDEBAR_BTN_PUSH),
                AppIcons.UPLOAD.get(AppIcons.SIZE_SMALL, fg)
        );
        pushBtn.putClientProperty(FlatClientProperties.STYLE, "arc: 6; margin: 2,6,2,6; focusWidth: 0; innerFocusWidth: 0;");
        pushBtn.setFont(FontUtils.getUIFont(Font.PLAIN, 12f));
        pushBtn.setFocusable(false);
        pushBtn.setCursor(Cursor.getPredefinedCursor(Cursor.HAND_CURSOR));
        pushBtn.setToolTipText(I18nUtils.getString(I18nKeys.CLOUD_SYNC_BTN_PUSH));
        pushBtn.setPreferredSize(new Dimension(0, SECONDARY_BTN_HEIGHT));
        pushBtn.setMinimumSize(new Dimension(0, SECONDARY_BTN_HEIGHT));

        pullBtn = new JButton(
                I18nUtils.getString(I18nKeys.CLOUD_SYNC_SIDEBAR_BTN_PULL),
                AppIcons.DOWNLOAD.get(AppIcons.SIZE_SMALL, fg)
        );
        pullBtn.putClientProperty(FlatClientProperties.STYLE, "arc: 6; margin: 2,6,2,6; focusWidth: 0; innerFocusWidth: 0;");
        pullBtn.setFont(FontUtils.getUIFont(Font.PLAIN, 12f));
        pullBtn.setFocusable(false);
        pullBtn.setCursor(Cursor.getPredefinedCursor(Cursor.HAND_CURSOR));
        pullBtn.setToolTipText(I18nUtils.getString(I18nKeys.CLOUD_SYNC_BTN_PULL));
        pullBtn.setPreferredSize(new Dimension(0, SECONDARY_BTN_HEIGHT));
        pullBtn.setMinimumSize(new Dimension(0, SECONDARY_BTN_HEIGHT));

        subBtnRow.add(pushBtn);
        subBtnRow.add(pullBtn);

        GridBagConstraints gbcSub = createFullWidthGbc(2, new Insets(0, 0, 12, 0));
        controlSection.add(subBtnRow, gbcSub);

        // 2.4 本地安全还原点分栏标题行（左标题 + 右数量徽标）
        JPanel backupsHeaderRow = new JPanel(new BorderLayout(6, 0));
        backupsHeaderRow.setOpaque(false);
        backupsHeaderRow.setBorder(new EmptyBorder(2, 2, 2, 2));

        backupsTitleLabel = new JLabel(I18nUtils.getString(I18nKeys.CLOUD_SYNC_SIDEBAR_BACKUPS_TITLE));
        backupsTitleLabel.setFont(FontUtils.getUIFont(Font.BOLD, 11.5f));
        backupsTitleLabel.setForeground(UIManager.getColor("Label.disabledForeground"));
        backupsHeaderRow.add(backupsTitleLabel, BorderLayout.WEST);

        backupsCountLabel = new JLabel("0") {
            @Override
            protected void paintComponent(Graphics g) {
                if (!"0".equals(getText())) {
                    Graphics2D g2 = (Graphics2D) g.create();
                    try {
                        g2.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
                        g2.setColor(ThemeUtils.isDark() ? new Color(255, 255, 255, 20) : new Color(0, 0, 0, 15));
                        g2.fillRoundRect(0, 0, getWidth(), getHeight(), 8, 8);
                    } finally {
                        g2.dispose();
                    }
                }
                super.paintComponent(g);
            }
        };
        backupsCountLabel.setFont(FontUtils.getUIFont(Font.PLAIN, 11f));
        backupsCountLabel.setForeground(UIManager.getColor("Label.disabledForeground"));
        backupsCountLabel.setBorder(new EmptyBorder(1, 6, 1, 6));
        backupsHeaderRow.add(backupsCountLabel, BorderLayout.EAST);

        GridBagConstraints gbcBackupTitle = createFullWidthGbc(3, new Insets(0, 0, 2, 0));
        controlSection.add(backupsHeaderRow, gbcBackupTitle);

        JPanel northWrapper = new JPanel(new BorderLayout());
        northWrapper.setOpaque(false);
        northWrapper.add(topHeader, BorderLayout.NORTH);
        northWrapper.add(controlSection, BorderLayout.CENTER);
        add(northWrapper, BorderLayout.NORTH);

        // 3. 本地安全还原点滚动列表（强制贴合视口宽度，确保左右严格对称）
        backupListPanel = new ViewportWidthListPanel();
        backupListPanel.setBorder(new EmptyBorder(4, SIDE_PADDING, SIDE_PADDING, SIDE_PADDING));

        backupScrollPane = new JScrollPane(backupListPanel);
        backupScrollPane.setBorder(BorderFactory.createEmptyBorder());
        backupScrollPane.setOpaque(false);
        backupScrollPane.getViewport().setOpaque(false);
        backupScrollPane.setHorizontalScrollBarPolicy(JScrollPane.HORIZONTAL_SCROLLBAR_NEVER);
        ScrollBarUtils.applyIdeaScrollBar(backupScrollPane);
        add(backupScrollPane, BorderLayout.CENTER);
    }

    private static GridBagConstraints createFullWidthGbc(int gridY, Insets insets) {
        GridBagConstraints gbc = new GridBagConstraints();
        gbc.gridx = 0;
        gbc.gridy = gridY;
        gbc.weightx = 1.0;
        gbc.fill = GridBagConstraints.HORIZONTAL;
        gbc.anchor = GridBagConstraints.CENTER;
        gbc.insets = insets;
        return gbc;
    }

    private void initEvents() {
        configureBtn.addActionListener(e -> openCloudSyncSettings());
        smartSyncBtn.addActionListener(e -> triggerSmartSync());
        pushBtn.addActionListener(e -> triggerPush());
        pullBtn.addActionListener(e -> triggerPull());

        EventBusManager.subscribe(CloudSyncStateEvent.class, event -> {
            if (event != null) {
                updateStatusDisplay(event.getStatus(), event.getRevision(), event.getDetailMessage());
                reloadBackupList();
            }
        });

        EventBusManager.subscribe(AppConfigChangedEvent.class, event -> refreshPanelState());
    }

    /**
     * 刷新面板状态卡片、存储后端摘要与本地安全还原点列表。
     */
    public void refreshPanelState() {
        if (!SwingUtilities.isEventDispatchThread()) {
            SwingUtilities.invokeLater(this::refreshPanelState);
            return;
        }
        AppConfig appCfg = AppConfigManager.loadConfig();
        CloudSyncConfig syncCfg = appCfg != null ? appCfg.getCloudSync() : new CloudSyncConfig();
        String providerLabel = syncCfg.getProviderTypeEnum().getDisplayName();
        String metaText = providerLabel + " · " + syncCfg.getDeviceName();
        providerMetaLabel.setText(metaText);
        providerMetaLabel.setToolTipText(metaText);

        CloudSyncService service = getSyncServiceSafely();
        if (service != null) {
            updateStatusDisplay(service.getCurrentStatus(), syncCfg.getLastSyncedRevision(), service.getLastStatusMessage());
        } else {
            updateStatusDisplay(SyncStatus.DISABLED, 0L, I18nUtils.getString(I18nKeys.CLOUD_SYNC_STATUS_DISABLED));
        }
        reloadBackupList();
    }

    private void updateStatusDisplay(SyncStatus status, long revision, String detailMessage) {
        if (!SwingUtilities.isEventDispatchThread()) {
            SwingUtilities.invokeLater(() -> updateStatusDisplay(status, revision, detailMessage));
            return;
        }
        Color dotColor = switch (status) {
            case UP_TO_DATE -> ThemeUtils.getSuccessColor();
            case SYNCING, REMOTE_AHEAD -> ThemeUtils.getInfoColor();
            case CONFLICT -> ThemeUtils.getWarningColor();
            case ERROR -> ThemeUtils.getDangerColor();
            case DISABLED, IDLE -> UIManager.getColor("Label.disabledForeground");
        };
        statusDotIcon.setColor(dotColor);
        String msg = (detailMessage != null && !detailMessage.isBlank())
                ? detailMessage
                : I18nUtils.getString(I18nKeys.CLOUD_SYNC_STATUS_IDLE);
        statusTextLabel.setText(msg);
        statusTextLabel.setToolTipText(msg);
        revisionBadgeLabel.setText(revision > 0 && status != SyncStatus.DISABLED ? "#" + revision : "");

        boolean busy = status == SyncStatus.SYNCING;
        boolean enabled = status != SyncStatus.DISABLED;
        smartSyncBtn.setEnabled(!busy);
        pushBtn.setEnabled(enabled && !busy);
        pullBtn.setEnabled(enabled && !busy);
        statusCard.repaint();
    }

    private void reloadBackupList() {
        backupListPanel.removeAll();
        CloudSyncService service = getSyncServiceSafely();
        List<File> backups = service != null ? service.listLocalBackups() : List.of();
        backupsCountLabel.setText(String.valueOf(backups.size()));

        if (backups.isEmpty()) {
            JPanel emptyBox = new InnerGlassCardPanel();
            emptyBox.setLayout(new GridBagLayout());
            emptyBox.setBorder(new EmptyBorder(18, 10, 18, 10));

            GridBagConstraints egbc = new GridBagConstraints();
            egbc.gridx = 0;
            egbc.gridy = 0;
            egbc.anchor = GridBagConstraints.CENTER;
            egbc.insets = new Insets(0, 0, 6, 0);
            Color muted = UIManager.getColor("Label.disabledForeground");
            emptyBox.add(new JLabel(AppIcons.CLOUD_SYNC.get(AppIcons.SIZE_LARGE, muted)), egbc);

            egbc.gridy = 1;
            egbc.insets = new Insets(0, 0, 0, 0);
            JLabel emptyLabel = new JLabel(I18nUtils.getString(I18nKeys.CLOUD_SYNC_SIDEBAR_BACKUPS_EMPTY), SwingConstants.CENTER);
            emptyLabel.setFont(FontUtils.getUIFont(Font.PLAIN, 11.5f));
            emptyLabel.setForeground(muted);
            emptyBox.add(emptyLabel, egbc);

            GridBagConstraints gbcEmpty = createFullWidthGbc(0, new Insets(0, 0, 0, 0));
            backupListPanel.add(emptyBox, gbcEmpty);

            GridBagConstraints glue = new GridBagConstraints();
            glue.gridx = 0;
            glue.gridy = 1;
            glue.weightx = 1.0;
            glue.weighty = 1.0;
            glue.fill = GridBagConstraints.BOTH;
            JPanel spacer = new JPanel();
            spacer.setOpaque(false);
            backupListPanel.add(spacer, glue);
        } else {
            int rowIdx = 0;
            for (File zip : backups) {
                GridBagConstraints gbcRow = createFullWidthGbc(rowIdx++, new Insets(0, 0, 6, 0));
                backupListPanel.add(createBackupItemRow(zip), gbcRow);
            }
            GridBagConstraints glue = new GridBagConstraints();
            glue.gridx = 0;
            glue.gridy = rowIdx;
            glue.weightx = 1.0;
            glue.weighty = 1.0;
            glue.fill = GridBagConstraints.BOTH;
            JPanel spacer = new JPanel();
            spacer.setOpaque(false);
            backupListPanel.add(spacer, glue);
        }
        DialogWallpaperSupport.syncAreaGlassStyle(backupListPanel, AreaType.EXPLORER);
        backupListPanel.revalidate();
        backupListPanel.repaint();
    }

    private JPanel createBackupItemRow(File backupZip) {
        JPanel row = new InnerGlassCardPanel();
        row.setLayout(new BorderLayout(6, 0));
        row.setPreferredSize(new Dimension(0, BACKUP_ROW_HEIGHT));
        row.setBorder(new EmptyBorder(4, 8, 4, 6));

        long sizeKb = Math.max(1L, backupZip.length() / BYTES_PER_KB);
        String displayLabel = backupZip.getName().replace("pre-sync-", "").replace(".zip", "") + " · " + sizeKb + " KB";
        JLabel nameLabel = new JLabel(displayLabel);
        nameLabel.setFont(FontUtils.getUIFont(Font.PLAIN, 11f));
        nameLabel.setForeground(UIManager.getColor("Label.foreground"));
        nameLabel.setMinimumSize(new Dimension(0, 18));
        nameLabel.setToolTipText(backupZip.getAbsolutePath());
        row.add(nameLabel, BorderLayout.CENTER);

        JButton restoreBtn = new JButton(I18nUtils.getString(I18nKeys.CLOUD_SYNC_SIDEBAR_BTN_RESTORE));
        restoreBtn.putClientProperty("JButton.buttonType", "toolBarButton");
        restoreBtn.putClientProperty(FlatClientProperties.STYLE, "arc: 6; margin: 1,6,1,6;");
        restoreBtn.setFocusable(false);
        restoreBtn.setFont(FontUtils.getUIFont(Font.PLAIN, 11f));
        restoreBtn.setForeground(ThemeUtils.getInfoColor());
        restoreBtn.setCursor(Cursor.getPredefinedCursor(Cursor.HAND_CURSOR));
        restoreBtn.addActionListener(e -> restoreBackupFile(backupZip));
        row.add(restoreBtn, BorderLayout.EAST);

        return row;
    }

    private void triggerSmartSync() {
        CloudSyncService service = getSyncServiceSafely();
        if (service == null || service.getCurrentStatus() == SyncStatus.DISABLED) {
            openCloudSyncSettings();
            return;
        }
        Window owner = resolveOwnerWindow();
        service.syncSmartAsync(info -> CloudSyncConflictDialog.showAndResolve(this, info))
                .whenComplete((res, ex) -> SwingUtilities.invokeLater(() -> handleSyncCompletion(owner, res, ex)));
    }

    private void triggerPush() {
        CloudSyncService service = getSyncServiceSafely();
        if (service == null) {
            return;
        }
        Window owner = resolveOwnerWindow();
        AppConfig appConfig = AppConfigManager.loadConfig();
        CloudSyncConfig cfg = appConfig != null ? appConfig.getCloudSync() : null;

        if (cfg != null && cfg.isEnabled()) {
            CloudSyncProviderType type = cfg.getProviderTypeEnum();
            boolean isGitBackend = (type == CloudSyncProviderType.GIT_NATIVE
                    || type == CloudSyncProviderType.GITHUB_REPO
                    || type == CloudSyncProviderType.GITEE_REPO);

            if (isGitBackend && cfg.isGitShowCommitDialog()) {
                SyncSnapshotAssembler assembler = getSnapshotAssemblerSafely();
                SyncPlainSnapshot snapshot = assembler != null ? assembler.buildLocalSnapshot(cfg) : null;
                long nextRev = cfg.getLastSyncedRevision() + 1L;
                boolean allowCommitOnly = (type == CloudSyncProviderType.GIT_NATIVE);

                GitCommitDialog.GitCommitDecision decision = GitCommitDialog.showCommitDialog(
                        owner, cfg, snapshot, nextRev, allowCommitOnly
                );

                if (decision.action() == GitCommitDialog.Action.CANCEL) {
                    return;
                }

                if (decision.action() == GitCommitDialog.Action.COMMIT_ONLY) {
                    service.commitLocallyAsync(decision.commitMessage())
                            .whenComplete((res, ex) -> SwingUtilities.invokeLater(() -> handleSyncCompletion(owner, res, ex)));
                    return;
                }

                service.pushNowAsync(false, decision.commitMessage())
                        .whenComplete((res, ex) -> SwingUtilities.invokeLater(() -> handleSyncCompletion(owner, res, ex)));
                return;
            }
        }

        service.pushNowAsync(false)
                .whenComplete((res, ex) -> SwingUtilities.invokeLater(() -> handleSyncCompletion(owner, res, ex)));
    }

    private void triggerPull() {
        CloudSyncService service = getSyncServiceSafely();
        if (service == null) {
            return;
        }
        Window owner = resolveOwnerWindow();
        service.pullNowAsync(ImportStrategy.OVERWRITE)
                .whenComplete((res, ex) -> SwingUtilities.invokeLater(() -> handleSyncCompletion(owner, res, ex)));
    }

    private void restoreBackupFile(File backupZip) {
        CloudSyncService service = getSyncServiceSafely();
        if (service == null) {
            return;
        }
        Window owner = resolveOwnerWindow();
        ImportResult res = service.restoreFromLocalBackup(backupZip);
        if (res.isSuccess()) {
            if (mainWindow != null) {
                mainWindow.refreshData();
            }
            ToastUtils.showSuccess(owner, I18nUtils.getMessage(I18nKeys.CLOUD_SYNC_TOAST_RESTORED_BACKUP, backupZip.getName()));
        } else {
            ToastUtils.showError(owner, res.getErrorMessage());
        }
    }

    private void handleSyncCompletion(Window owner, SyncResult res, Throwable ex) {
        reloadBackupList();
        if (ex != null) {
            Throwable cause = ex.getCause() != null ? ex.getCause() : ex;
            ToastUtils.showError(owner, cause.getMessage());
            return;
        }
        if (res == null || res.actionType() == ActionType.CANCELLED) {
            return;
        }
        if (res.success()) {
            if (mainWindow != null && (res.actionType() == ActionType.PULLED || res.actionType() == ActionType.MERGED)) {
                mainWindow.refreshData();
            }
            ToastUtils.showSuccess(owner, res.message());
        } else if (res.errorMessage() != null && !res.errorMessage().isBlank()) {
            ToastUtils.showError(owner, res.errorMessage());
        }
    }

    private void openCloudSyncSettings() {
        SettingsDialog.showDialog(resolveOwnerWindow(), SettingsDialog.CARD_CLOUD_SYNC);
    }

    private Window resolveOwnerWindow() {
        return mainWindow != null ? mainWindow : SwingUtilities.getWindowAncestor(this);
    }

    private static CloudSyncService getSyncServiceSafely() {
        try {
            return AppContext.getService(CloudSyncService.class);
        } catch (Exception ignored) {
            return null;
        }
    }

    private static SyncSnapshotAssembler getSnapshotAssemblerSafely() {
        try {
            return AppContext.getService(SyncSnapshotAssembler.class);
        } catch (Exception ignored) {
            return null;
        }
    }

    public JButton getConfigureBtn() {
        return configureBtn;
    }

    public JButton getSmartSyncBtn() {
        return smartSyncBtn;
    }

    public JPanel getStatusCard() {
        return statusCard;
    }

    public JPanel getSubBtnRow() {
        return subBtnRow;
    }

    public JButton getPushBtn() {
        return pushBtn;
    }

    public JButton getPullBtn() {
        return pullBtn;
    }

    @Override
    protected void paintComponent(Graphics g) {
        AreaWallpaperRenderer renderer = AreaWallpaperRenderer.forArea(AreaType.EXPLORER);
        if (renderer.hasWallpaper()) {
            Graphics2D g2 = (Graphics2D) g.create();
            try {
                renderer.paintWallpaper(g2, getWidth(), getHeight(), getArc(), ThemeUtils.isDark());
            } finally {
                g2.dispose();
            }
        } else {
            super.paintComponent(g);
        }
    }

    /**
     * 内嵌微透圆角卡片容器，自适应深浅主题与区域毛玻璃壁纸。
     */
    private static final class InnerGlassCardPanel extends JPanel {
        private InnerGlassCardPanel() {
            setOpaque(false);
        }

        @Override
        protected void paintComponent(Graphics g) {
            Graphics2D g2 = (Graphics2D) g.create();
            try {
                g2.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
                boolean hasWallpaper = AreaWallpaperRenderer.forArea(AreaType.EXPLORER).hasWallpaper();
                Color fill = hasWallpaper
                        ? ThemeUtils.getGlassCardBackground()
                        : (ThemeUtils.isDark() ? new Color(255, 255, 255, 14) : new Color(0, 0, 0, 9));
                Color border = hasWallpaper
                        ? ThemeUtils.getGlassBorderColor()
                        : (ThemeUtils.isDark() ? new Color(255, 255, 255, 26) : new Color(0, 0, 0, 20));
                g2.setColor(fill);
                g2.fill(new RoundRectangle2D.Float(0, 0, getWidth(), getHeight(), INNER_CARD_ARC, INNER_CARD_ARC));
                g2.setColor(border);
                g2.draw(new RoundRectangle2D.Float(0.5f, 0.5f, getWidth() - 1f, getHeight() - 1f, INNER_CARD_ARC, INNER_CARD_ARC));
            } finally {
                g2.dispose();
            }
            super.paintComponent(g);
        }
    }

    /**
     * 抗锯齿纯矢量圆形状态指示点图标，避免字体基线差异导致的不对齐。
     */
    private static final class StatusDotIcon implements Icon {
        private Color color;

        private StatusDotIcon(Color color) {
            this.color = color;
        }

        private void setColor(Color color) {
            this.color = color;
        }

        @Override
        public void paintIcon(Component c, Graphics g, int x, int y) {
            Graphics2D g2 = (Graphics2D) g.create();
            try {
                g2.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
                g2.setColor(color != null ? color : Color.GRAY);
                g2.fillOval(x, y, STATUS_DOT_SIZE, STATUS_DOT_SIZE);
            } finally {
                g2.dispose();
            }
        }

        @Override
        public int getIconWidth() {
            return STATUS_DOT_SIZE;
        }

        @Override
        public int getIconHeight() {
            return STATUS_DOT_SIZE;
        }
    }

    /**
     * 强制跟随 JScrollPane 视口宽度的列表面板，确保子卡片左右边距 100% 对称。
     */
    private static final class ViewportWidthListPanel extends JPanel implements Scrollable {
        private ViewportWidthListPanel() {
            super(new GridBagLayout());
            setOpaque(false);
        }

        @Override
        public Dimension getPreferredScrollableViewportSize() {
            return getPreferredSize();
        }

        @Override
        public int getScrollableUnitIncrement(Rectangle visibleRect, int orientation, int direction) {
            return 16;
        }

        @Override
        public int getScrollableBlockIncrement(Rectangle visibleRect, int orientation, int direction) {
            return Math.max(32, visibleRect.height - 32);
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
