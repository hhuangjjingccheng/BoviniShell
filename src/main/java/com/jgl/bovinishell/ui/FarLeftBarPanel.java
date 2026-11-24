package com.jgl.bovinishell.ui;

import com.jgl.bovinishell.config.AppConfig;
import com.jgl.bovinishell.config.AppIcons;
import com.jgl.bovinishell.config.I18nKeys;
import com.jgl.bovinishell.core.AppContext;
import com.jgl.bovinishell.core.EventBusManager;
import com.jgl.bovinishell.core.event.AppConfigChangedEvent;
import com.jgl.bovinishell.core.event.CloudSyncStateEvent;
import com.jgl.bovinishell.core.event.ToggleToolWindowEvent;
import com.jgl.bovinishell.repository.ConfigRepository;
import com.jgl.bovinishell.sync.CloudSyncService;
import com.jgl.bovinishell.sync.model.SyncStatus;
import com.jgl.bovinishell.ui.dialog.SettingsDialog;
import com.jgl.bovinishell.utils.I18nUtils;
import com.jgl.bovinishell.utils.ThemeUtils;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import javax.swing.*;
import javax.swing.border.EmptyBorder;
import java.awt.*;
import java.awt.event.MouseEvent;
import java.beans.Beans;

/**
 * 最左侧图标导航栏 (FarLeftBarPanel)
 * <p>
 * 完全适配 Eclipse WindowBuilder 可视化设计器。
 */
public class FarLeftBarPanel extends JPanel {
    private static final Logger log = LoggerFactory.getLogger(FarLeftBarPanel.class);
    private MainWindow mainWindow;
    private ToolIconButton explorerIcon;
    private ToolIconButton cloudSyncIcon;
    private ToolIconButton gitLogIcon;
    private ToolIconButton sftpIcon;
    private ToolIconButton cmdIcon;
    private JPanel topGroup;
    private GridBagConstraints gbc_explorer;
    private Color syncBadgeColor;

    public static class ToolIconButton extends JButton {
        public ToolIconButton() {
            this(AppIcons.FOLDER, I18nUtils.getString(I18nKeys.COMMON_INFO));
        }

        public ToolIconButton(AppIcons icon, String tooltip) {
            setIcon(icon.get(AppIcons.SIZE_LARGE));
            setToolTipText(tooltip);
            putClientProperty("JButton.buttonType", "toolBarButton");
            setFocusable(false);
            setAlignmentX(Component.CENTER_ALIGNMENT);
            setCursor(Cursor.getPredefinedCursor(Cursor.HAND_CURSOR));
            setMargin(new Insets(4, 4, 4, 4));
            setMaximumSize(new Dimension(32, 32));
            setPreferredSize(new Dimension(32, 32));
        }

        public ToolIconButton(String iconName, String tooltip) {
            this(AppIcons.fromFileName(iconName), tooltip);
        }

        @Override
        public Point getToolTipLocation(MouseEvent e) {
            return new Point(getWidth() + 4, 0);
        }
    }

    /**
     * @wbp.parser.constructor
     * 设计时无参构造函数（专供 Eclipse WindowBuilder 可视化设计器使用）
     */
    public FarLeftBarPanel() {
        this(null);
    }

    public FarLeftBarPanel(MainWindow mainWindow) {
        this.mainWindow = mainWindow;
        initComponents();
        if (!Beans.isDesignTime()) {
            initEvents();
        }
    }

    /**
     * 纯 UI 组件初始化（可由 Eclipse WindowBuilder 直接可视化拖拽维护）
     */
    private void initComponents() {
        setLayout(new BorderLayout());
        setOpaque(false);
        setBackground(ThemeUtils.getMainBackgroundColor());
        setPreferredSize(new Dimension(36, 0));
        setMinimumSize(new Dimension(36, 0));
        setMaximumSize(new Dimension(36, Integer.MAX_VALUE));
        setBorder(new EmptyBorder(0, 4, 0, 0));

        topGroup = new JPanel(new GridBagLayout());
        topGroup.setOpaque(false);

        explorerIcon = new ToolIconButton(AppIcons.FOLDER,
                I18nUtils.getString(I18nKeys.FARLEFT_EXPLORER) + ShortcutManager.getToolWindowShortcutHint(1));
        gbc_explorer = new GridBagConstraints();
        gbc_explorer.gridx = 0;
        gbc_explorer.gridy = 0;
        gbc_explorer.anchor = GridBagConstraints.CENTER;
        gbc_explorer.insets = new Insets(28, 0, 4, 0);
        topGroup.add(explorerIcon, gbc_explorer);

        cloudSyncIcon = new ToolIconButton(AppIcons.GIT_COMMIT,
                I18nUtils.getString(I18nKeys.CLOUD_SYNC_NAV_TITLE)) {
            @Override
            protected void paintComponent(Graphics g) {
                super.paintComponent(g);
                SideBarBadgePainter.paintBadge(g, getWidth(), getHeight(), syncBadgeColor,
                        SideBarBadgePainter.BadgeCorner.TOP_LEFT);
            }
        };
        GridBagConstraints gbc_cloudSync = new GridBagConstraints();
        gbc_cloudSync.gridx = 0;
        gbc_cloudSync.gridy = 1;
        gbc_cloudSync.anchor = GridBagConstraints.CENTER;
        gbc_cloudSync.insets = new Insets(0, 0, 4, 0);
        topGroup.add(cloudSyncIcon, gbc_cloudSync);

        add(topGroup, BorderLayout.NORTH);

        JPanel bottomGroup = new JPanel(new GridBagLayout());
        bottomGroup.setOpaque(false);

        gitLogIcon = new ToolIconButton(AppIcons.GIT, "Git Log & Console");
        GridBagConstraints gbc_gitLog = new GridBagConstraints();
        gbc_gitLog.gridx = 0;
        gbc_gitLog.gridy = 0;
        gbc_gitLog.anchor = GridBagConstraints.CENTER;
        gbc_gitLog.insets = new Insets(0, 0, 4, 0);
        bottomGroup.add(gitLogIcon, gbc_gitLog);

        sftpIcon = new ToolIconButton(AppIcons.SFTP,
                I18nUtils.getString(I18nKeys.FARLEFT_SFTP) + ShortcutManager.getToolWindowShortcutHint(2));
        GridBagConstraints gbc_sftp = new GridBagConstraints();
        gbc_sftp.gridx = 0;
        gbc_sftp.gridy = 1;
        gbc_sftp.anchor = GridBagConstraints.CENTER;
        gbc_sftp.insets = new Insets(0, 0, 4, 0);
        bottomGroup.add(sftpIcon, gbc_sftp);

        cmdIcon = new ToolIconButton(AppIcons.SHELL_SOLID,
                I18nUtils.getString(I18nKeys.CMDEDITOR_TITLE) + ShortcutManager.getToolWindowShortcutHint(3));
        GridBagConstraints bottomGbc = new GridBagConstraints();
        bottomGbc.gridx = 0;
        bottomGbc.gridy = 2;
        bottomGbc.anchor = GridBagConstraints.CENTER;
        bottomGbc.insets = new Insets(0, 0, 4, 0);
        bottomGroup.add(cmdIcon, bottomGbc);

        add(bottomGroup, BorderLayout.SOUTH);
    }

    /**
     * 运行时事件绑定
     */
    private void initEvents() {
        explorerIcon.addActionListener(e -> EventBusManager.post(new ToggleToolWindowEvent("Explorer")));
        cloudSyncIcon.addActionListener(e -> handleToolWindowToggle("CloudSync"));
        gitLogIcon.addActionListener(e -> handleToolWindowToggle("GitLog"));
        sftpIcon.addActionListener(e -> EventBusManager.post(new ToggleToolWindowEvent("Sftp")));
        cmdIcon.addActionListener(e -> EventBusManager.post(new ToggleToolWindowEvent("CommandEditor")));

        EventBusManager.subscribeWeak(this, CloudSyncStateEvent.class, event -> {
            if (event != null) {
                updateCloudSyncIndicator(event.getStatus(), event.getDetailMessage());
            }
        });
        EventBusManager.subscribeWeak(this, AppConfigChangedEvent.class, event -> {
            refreshInitialCloudSyncIndicator();
            checkAndCloseIfUnconfigured();
        });
        refreshInitialCloudSyncIndicator();
    }

    /**
     * 响应左侧工具栏图标点击，对 Git Log 与 Commit 面板实施未配置前置阻断拦截。
     *
     * @param toolWindowId 工具窗口唯一标识 (如 "CloudSync", "GitLog")
     */
    public void handleToolWindowToggle(String toolWindowId) {
        if ("CloudSync".equalsIgnoreCase(toolWindowId) || "GitLog".equalsIgnoreCase(toolWindowId)) {
            // 如果窗口当前已经处于激活展开状态，允许用户点击该图标将其折叠收起
            if (isToolWindowActive(toolWindowId)) {
                EventBusManager.post(new ToggleToolWindowEvent(toolWindowId));
                return;
            }
            // 校验云端同步是否已启用且配置完整
            if (!isCloudSyncConfigured()) {
                promptConfigureCloudSync();
                return;
            }
        }
        EventBusManager.post(new ToggleToolWindowEvent(toolWindowId));
    }

    /**
     * 检查指定的工具窗口是否正在主窗口中展示。
     */
    public boolean isToolWindowActive(String toolWindowId) {
        if (mainWindow != null && mainWindow.getToolWindowManager() != null) {
            ToolWindowManager twm = mainWindow.getToolWindowManager();
            if ("CloudSync".equalsIgnoreCase(toolWindowId)) {
                return "CloudSync".equalsIgnoreCase(twm.getActiveLeftWindow());
            } else if ("GitLog".equalsIgnoreCase(toolWindowId)) {
                return "GitLog".equalsIgnoreCase(twm.getActiveBottomWindow());
            }
        }
        return false;
    }

    /**
     * 当全局配置变更且云同步被禁用或配置被清空时，若面板处于展开状态则自动收起。
     */
    private void checkAndCloseIfUnconfigured() {
        if (!isCloudSyncConfigured()) {
            if (isToolWindowActive("CloudSync")) {
                EventBusManager.post(new ToggleToolWindowEvent("CloudSync"));
            }
            if (isToolWindowActive("GitLog")) {
                EventBusManager.post(new ToggleToolWindowEvent("GitLog"));
            }
        }
    }

    /**
     * 检查当前系统是否已配置并启用了无服务器云端同步。
     */
    public boolean isCloudSyncConfigured() {
        try {
            ConfigRepository repo = AppContext.getService(ConfigRepository.class);
            if (repo != null) {
                AppConfig cfg = repo.loadConfig();
                if (cfg != null && cfg.getCloudSync() != null) {
                    return cfg.getCloudSync().isConfigured();
                }
            }
        } catch (Exception e) {
            log.debug("读取云端同步配置异常: {}", e.getMessage());
        }
        return false;
    }

    private static boolean promptDialogEnabled = true;

    public static void setPromptDialogEnabled(boolean enabled) {
        promptDialogEnabled = enabled;
    }

    /**
     * 弹出未配置提示对话框，指引用户前往「设置 -> 云端同步」进行配置。
     */
    private void promptConfigureCloudSync() {
        if (!promptDialogEnabled || GraphicsEnvironment.isHeadless()) {
            log.info("测试禁用弹窗或 Headless 模式下拦截未配置云端同步操作");
            return;
        }
        Window owner = resolveOwnerWindow();
        String title = I18nUtils.getString(I18nKeys.CLOUD_SYNC_NOT_CONFIGURED_TITLE);
        String msg = I18nUtils.getString(I18nKeys.CLOUD_SYNC_NOT_CONFIGURED_MSG);
        Object[] options = new Object[]{
                I18nUtils.getString(I18nKeys.CLOUD_SYNC_GO_TO_SETTINGS),
                I18nUtils.getString(I18nKeys.COMMON_CANCEL)
        };
        int choice = JOptionPane.showOptionDialog(
                owner,
                msg,
                title,
                JOptionPane.YES_NO_OPTION,
                JOptionPane.PLAIN_MESSAGE,
                null,
                options,
                options[0]
        );
        if (choice == JOptionPane.YES_OPTION) {
            SettingsDialog.showDialog(owner, SettingsDialog.CARD_CLOUD_SYNC);
        }
    }

    private Window resolveOwnerWindow() {
        if (mainWindow != null) {
            return mainWindow;
        }
        Window w = SwingUtilities.getWindowAncestor(this);
        if (w != null) {
            return w;
        }
        return JOptionPane.getRootFrame();
    }

    public void setMainWindow(MainWindow mainWindow) {
        this.mainWindow = mainWindow;
    }

    private void refreshInitialCloudSyncIndicator() {
        try {
            CloudSyncService service = AppContext.getService(CloudSyncService.class);
            if (service != null) {
                updateCloudSyncIndicator(service.getCurrentStatus(), service.getLastStatusMessage());
                return;
            }
        } catch (Throwable e) {
            log.debug("刷新初始云同步状态指示异常: {}", e.getMessage());
        }
        updateCloudSyncIndicator(SyncStatus.DISABLED, null);
    }

    public void updateCloudSyncIndicator(SyncStatus status, String detailMessage) {
        boolean configured = isCloudSyncConfigured();
        applyIndicatorTooltips(configured, status, detailMessage);
        if (!SwingUtilities.isEventDispatchThread()) {
            SwingUtilities.invokeLater(() -> updateCloudSyncIndicator(status, detailMessage));
            return;
        }
        syncBadgeColor = switch (status) {
            case UP_TO_DATE -> ThemeUtils.getSuccessColor();
            case SYNCING, REMOTE_AHEAD -> ThemeUtils.getInfoColor();
            case CONFLICT -> ThemeUtils.getWarningColor();
            case ERROR -> ThemeUtils.getDangerColor();
            case DISABLED, IDLE -> null;
        };
        cloudSyncIcon.repaint();
        gitLogIcon.repaint();
    }

    private void applyIndicatorTooltips(boolean configured, SyncStatus status, String detailMessage) {
        String baseTitle = I18nUtils.getString(I18nKeys.CLOUD_SYNC_NAV_TITLE);
        if (!configured) {
            cloudSyncIcon.setToolTipText(baseTitle + " (" + I18nUtils.getString(I18nKeys.CLOUD_SYNC_STATUS_UNCONFIGURED) + ")");
            gitLogIcon.setToolTipText("Git Log & Console (" + I18nUtils.getString(I18nKeys.CLOUD_SYNC_STATUS_UNCONFIGURED) + ")");
        } else if (detailMessage != null && !detailMessage.isBlank() && status != SyncStatus.DISABLED) {
            cloudSyncIcon.setToolTipText(baseTitle + " (" + detailMessage + ")");
            gitLogIcon.setToolTipText("Git Log & Console");
        } else {
            cloudSyncIcon.setToolTipText(baseTitle);
            gitLogIcon.setToolTipText("Git Log & Console");
        }
    }

    /**
     * 动态应用紧凑排版模式（缩小左侧导航栏宽度与外边距，与右侧栏保持镜像对称）
     */
    public void applyCompactMode(boolean compact) {
        int width = compact ? 30 : 36;
        setPreferredSize(new Dimension(width, 0));
        setMinimumSize(new Dimension(width, 0));
        setMaximumSize(new Dimension(width, Integer.MAX_VALUE));
        setBorder(new EmptyBorder(0, compact ? 2 : 4, 0, 0));
        revalidate();
        repaint();
    }

    public Color getSyncBadgeColor() {
        return syncBadgeColor;
    }

    public Rectangle getSyncBadgeBounds() {
        int w = cloudSyncIcon.getWidth() > 0 ? cloudSyncIcon.getWidth() : cloudSyncIcon.getPreferredSize().width;
        int h = cloudSyncIcon.getHeight() > 0 ? cloudSyncIcon.getHeight() : cloudSyncIcon.getPreferredSize().height;
        return SideBarBadgePainter.computeBadgeBounds(w, h, SideBarBadgePainter.BadgeCorner.TOP_LEFT);
    }

    /**
     * 动态更新顶部首个图标的外边距，确保与中间主工作区卡片顶部水平对齐
     *
     * @param topInset 顶部间距 (px)
     */
    public void updateTopOffset(int topInset) {
        if (gbc_explorer != null && topGroup != null) {
            gbc_explorer.insets = new Insets(topInset, 0, 4, 0);
            ((GridBagLayout) topGroup.getLayout()).setConstraints(explorerIcon, gbc_explorer);
            topGroup.revalidate();
            topGroup.repaint();
        }
    }

    public ToolIconButton getExplorerIcon() {
        return explorerIcon;
    }

    public ToolIconButton getCloudSyncIcon() {
        return cloudSyncIcon;
    }

    public ToolIconButton getGitLogIcon() {
        return gitLogIcon;
    }

    public ToolIconButton getSftpIcon() {
        return sftpIcon;
    }

    public ToolIconButton getCmdIcon() {
        return cmdIcon;
    }
}
