package com.jgl.bovinishell.ui;

import com.formdev.flatlaf.FlatClientProperties;
import com.jgl.bovinishell.BoviniShellLauncher;
import com.jgl.bovinishell.config.AppConfig;
import com.jgl.bovinishell.config.AppConstants;
import com.jgl.bovinishell.config.I18nKeys;
import com.jgl.bovinishell.config.SessionConfig;
import com.jgl.bovinishell.core.AppContext;
import com.jgl.bovinishell.core.EventBusManager;
import com.jgl.bovinishell.core.event.AppConfigChangedEvent;
import com.jgl.bovinishell.core.event.EditSessionEvent;
import com.jgl.bovinishell.core.event.FolderSwitchedEvent;
import com.jgl.bovinishell.core.event.OpenNewSessionDialogEvent;
import com.jgl.bovinishell.mcp.core.McpSessionBridge;
import com.jgl.bovinishell.model.TerminalModel;
import com.jgl.bovinishell.model.TerminalTab;
import com.jgl.bovinishell.repository.ConfigRepository;
import com.jgl.bovinishell.ui.dialog.NewSessionDialog;
import com.jgl.bovinishell.ui.dialog.SettingsDialog;
import com.jgl.bovinishell.ui.rag.KnowledgeBaseSidePanel;
import com.jgl.bovinishell.ui.sync.CloudSyncSidePanel;
import com.jgl.bovinishell.ui.sync.GitLogPanel;
import com.jgl.bovinishell.utils.FontUtils;
import com.jgl.bovinishell.utils.I18nUtils;
import com.jgl.bovinishell.utils.IconUtils;
import com.jgl.bovinishell.utils.MacWindowUtils;
import com.jgl.bovinishell.utils.ThemeUtils;
import com.jgl.bovinishell.utils.WindowsWindowUtils;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import javax.swing.*;
import javax.swing.border.EmptyBorder;
import java.awt.*;
import java.beans.Beans;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.awt.event.WindowAdapter;
import java.awt.event.WindowEvent;

/**
 * 主窗口 (MainWindow)
 * <p>
 * 完全适配 Eclipse WindowBuilder 可视化设计器。
 */
public class MainWindow extends JFrame implements ThemeRefreshable {
    private static final Logger log = LoggerFactory.getLogger(MainWindow.class);

    private TopBarPanel topBarPanel;
    private ProjectTabBarPanel projectTabBarPanel;
    private FarLeftBarPanel farLeftBarPanel;
    private FarRightBarPanel farRightBarPanel;
    private StatusBarPanel statusBarPanel;
    private ExplorerPanel explorerPanel;
    private CloudSyncSidePanel cloudSyncSidePanel;
    private GitLogPanel gitLogPanel;
    private CommandEditorPanel commandEditorPanel;
    private SystemInfoPanel systemInfoPanel;
    private NotificationPanel notificationPanel;
    private KeyManagerPanel keyManagerPanel;
    private McpMonitorPanel mcpMonitorPanel;
    private PlaybookPanel playbookPanel;
    private KnowledgeBaseSidePanel knowledgeBaseSidePanel;
    private OpsHubSidePanel opsHubSidePanel;
    private SftpPanelWrapper sftpPanelWrapper;
    private TerminalAreaController terminalAreaController;
    private ToolWindowManager toolWindowManager;
    private ShortcutManager shortcutManager;
    private JSplitPane mainSplit;
    private JSplitPane horizSplit;
    private JSplitPane verticalSplit;
    private JPanel leftAnchor;
    private JPanel rightAnchor;
    private JPanel bottomAnchor;
    private JPanel centerWrapper;
    private JPanel northPanel;

    /**
     * @wbp.parser.constructor
     * 设计时无参构造函数（专供 Eclipse WindowBuilder 可视化设计器使用）
     */
    public MainWindow() throws Exception {
        setTitle("BoviniShell");
        loadConfigAndLocale();
        initLookAndFeel();
        initMacWindowStyle();
        initComponents();
        if (!Beans.isDesignTime()) {
            initToolWindows();
            subscribeEvents();
            initGlobalShortcuts();
            bindMcpSessionBridge();
            toolWindowManager.showLeft("Explorer");
            restoreActiveSessionsIfNeeded();
        }
        setDefaultCloseOperation(DO_NOTHING_ON_CLOSE);
        addWindowListener(new WindowAdapter() {
            @Override
            public void windowClosing(WindowEvent e) {
                handleWindowClosing();
            }
        });
        if (WindowsWindowUtils.isWindows() && !Beans.isDesignTime() && !GraphicsEnvironment.isHeadless()) {
            WindowsWindowUtils.applyDefaultStartupBounds(this);
        } else {
            setSize(AppConstants.DEFAULT_WINDOW_WIDTH, AppConstants.DEFAULT_WINDOW_HEIGHT);
            setLocationRelativeTo(null);
        }
    }

    /**
     * 开发期快速启动与调试入口，统一转发至全局启动器。
     *
     * @param args 命令行参数
     */
    public static void main(String[] args) {
        BoviniShellLauncher.main(args);
    }

    private void initLookAndFeel() {
        try {
            ThemeUtils.initLookAndFeel();
            AppConfig config = loadAppConfig();
            if (AppConstants.THEME_DARK.equalsIgnoreCase(config.getTheme())) {
                UIManager.put("SplitPane.background", ThemeUtils.getMainBackgroundColor());
                UIManager.put("SplitPaneDivider.draggingColor", ThemeUtils.getMainBackgroundColor());
            } else {
                UIManager.put("SplitPane.background", new Color(0xEB, 0xEC, 0xF0));
                UIManager.put("SplitPaneDivider.draggingColor", new Color(0xEB, 0xEC, 0xF0));
            }
            UIManager.put("Component.focusWidth", 0);
            UIManager.put("Component.innerFocusWidth", 0);
            ThemeUtils.configureGlobalArcStyles();
            ThemeUtils.applySelectionColors(config);
            UIManager.put("SplitPane.dividerSize", 1);
            UIManager.put("defaultFont", FontUtils.getUIFont(Font.PLAIN, config.getUiFontSize() > 0 ? config.getUiFontSize() : 13f));
            WindowsWindowUtils.ensureFlatRootPaneUi(this);
        } catch (Exception e) {
            log.warn("Failed to set FlatLaf", e);
        }
    }

    /**
     * 纯 UI 组件初始化（可由 Eclipse WindowBuilder 直接可视化拖拽维护）
     */
    private void initComponents() {
        Color gapColor = ThemeUtils.getMainBackgroundColor();
        JPanel contentPane = new JPanel(new BorderLayout()) {
            @Override
            protected void paintComponent(Graphics g) {
                Graphics2D g2 = (Graphics2D) g.create();
                try {
                    // 1. 始终先使用 AlphaComposite.Clear 清空 Swing 后备缓冲区默认灰底 (#EEEEEE)，
                    //    彻底恢复底层 macOS 原生 NSVisualEffectView 高斯模糊毛玻璃的透光效果
                    g2.setComposite(AlphaComposite.Clear);
                    g2.fillRect(0, 0, getWidth(), getHeight());

                    // 2. 若用户在设置中调节了四边透明度（透明度 < 100%，alpha > 0）与自定义 RGB 颜色，
                    //    则在透明毛玻璃基底之上叠加对应的半透明 RGB 着色层
                    Color tint = ThemeUtils.getTranslucentMainBackgroundColor();
                    if (tint.getAlpha() > 0) {
                        g2.setComposite(AlphaComposite.SrcOver);
                        g2.setColor(tint);
                        g2.fillRect(0, 0, getWidth(), getHeight());
                    }
                } finally {
                    g2.dispose();
                }
                super.paintComponent(g);
            }
        };
        contentPane.setOpaque(false);
        contentPane.setBackground(gapColor);
        setContentPane(contentPane);

        getRootPane().setOpaque(false);
        if (getLayeredPane() != null) {
            getLayeredPane().setOpaque(false);
        }

        // 1. 顶栏
        topBarPanel = new TopBarPanel(this);
        if (WindowsWindowUtils.isWindows() && Boolean.TRUE.equals(lastCompactMode)) {
            topBarPanel.applyCompactMode(true);
        }
        northPanel = new JPanel() {
            @Override
            protected void paintComponent(Graphics g) {
                Graphics2D g2 = (Graphics2D) g.create();
                try {
                    g2.setComposite(AlphaComposite.Clear);
                    g2.fillRect(0, 0, getWidth(), getHeight());

                    Color tint = ThemeUtils.getTranslucentMainBackgroundColor();
                    if (tint.getAlpha() > 0) {
                        g2.setComposite(AlphaComposite.SrcOver);
                        g2.setColor(tint);
                        g2.fillRect(0, 0, getWidth(), getHeight());
                    }
                } finally {
                    g2.dispose();
                }
                super.paintComponent(g);
            }
        };
        northPanel.setBackground(gapColor);
        northPanel.setOpaque(false);
        northPanel.setLayout(new BoxLayout(northPanel, BoxLayout.Y_AXIS));
        northPanel.add(topBarPanel);
        getContentPane().add(northPanel, BorderLayout.NORTH);

        // 2. 侧边栏与底部状态栏
        farLeftBarPanel = new FarLeftBarPanel(this);
        farRightBarPanel = new FarRightBarPanel(this);
        statusBarPanel = new StatusBarPanel(this);

        getContentPane().add(farLeftBarPanel, BorderLayout.WEST);
        getContentPane().add(farRightBarPanel, BorderLayout.EAST);
        getContentPane().add(statusBarPanel, BorderLayout.SOUTH);

        // 3. 中间工作区（首屏骨架优先：仅立即构造默认可见的 Explorer 与低开销事件监听面板，其余重型抽屉延后到首次展开时懒创建）
        terminalAreaController = new TerminalAreaController(this);
        projectTabBarPanel = new ProjectTabBarPanel(this, terminalAreaController.getModel(), terminalAreaController.getTerminalTabbedPane());

        explorerPanel = new ExplorerPanel(this);
        systemInfoPanel = new SystemInfoPanel();
        notificationPanel = new NotificationPanel();
        sftpPanelWrapper = new SftpPanelWrapper(terminalAreaController);

        leftAnchor = new JPanel(new BorderLayout());
        leftAnchor.setOpaque(false);
        leftAnchor.setMinimumSize(new Dimension(0, 0));
        rightAnchor = new JPanel(new BorderLayout());
        rightAnchor.setOpaque(false);
        rightAnchor.setMinimumSize(new Dimension(0, 0));
        bottomAnchor = new JPanel(new BorderLayout());
        bottomAnchor.setOpaque(false);
        bottomAnchor.setMinimumSize(new Dimension(0, 80));

        // 3-way split pane
        mainSplit = new JSplitPane(JSplitPane.HORIZONTAL_SPLIT, leftAnchor, terminalAreaController.getRootPanel());
        mainSplit.setDividerSize(4);
        mainSplit.setContinuousLayout(true);
        mainSplit.setResizeWeight(0.0);
        mainSplit.setDividerLocation(AppConstants.DEFAULT_LEFT_PANEL_WIDTH);
        mainSplit.setMinimumSize(new Dimension(0, 0));
        mainSplit.putClientProperty("JSplitPane.style", "plain");
        mainSplit.putClientProperty("JSplitPane.gripDotCount", 0);
        mainSplit.putClientProperty("SplitPane.style", "plain");
        makeSplitPaneTransparent(mainSplit);

        horizSplit = new JSplitPane(JSplitPane.HORIZONTAL_SPLIT, mainSplit, rightAnchor);
        horizSplit.setDividerSize(4);
        horizSplit.setContinuousLayout(true);
        horizSplit.setResizeWeight(1.0);
        horizSplit.setDividerLocation(0.85);
        // 顶部工作区设置 80px 防护下限，确保分割条向上拖拽不受子网格级联累加限制，底栏可自由大范围拉伸
        horizSplit.setMinimumSize(new Dimension(0, 80));
        horizSplit.putClientProperty("JSplitPane.style", "plain");
        horizSplit.putClientProperty("JSplitPane.gripDotCount", 0);
        horizSplit.putClientProperty("SplitPane.style", "plain");
        makeSplitPaneTransparent(horizSplit);

        verticalSplit = new JSplitPane(JSplitPane.VERTICAL_SPLIT, horizSplit, bottomAnchor);
        verticalSplit.setDividerSize(4);
        verticalSplit.setContinuousLayout(true);
        verticalSplit.setResizeWeight(0.85);
        verticalSplit.putClientProperty("JSplitPane.style", "plain");
        verticalSplit.putClientProperty("JSplitPane.gripDotCount", 0);
        verticalSplit.putClientProperty("SplitPane.style", "plain");
        makeSplitPaneTransparent(verticalSplit);

        centerWrapper = new JPanel(new BorderLayout());
        centerWrapper.setOpaque(false);
        centerWrapper.setBorder(new EmptyBorder(0, 4, 4, 4));
        centerWrapper.add(projectTabBarPanel, BorderLayout.NORTH);
        centerWrapper.add(verticalSplit, BorderLayout.CENTER);

        getContentPane().add(centerWrapper, BorderLayout.CENTER);
    }

    private void initToolWindows() {
        toolWindowManager = new ToolWindowManager(mainSplit, horizSplit, verticalSplit,
                leftAnchor, rightAnchor, bottomAnchor, this);
        toolWindowManager.registerToolWindow("Explorer", "left", explorerPanel);
        toolWindowManager.registerLazyToolWindow("CloudSync", "left", this::getCloudSyncSidePanel);
        toolWindowManager.registerLazyToolWindow("GitLog", "bottom", this::getGitLogPanel);
        toolWindowManager.registerToolWindow("Sftp", "bottom", sftpPanelWrapper);
        toolWindowManager.registerToolWindow("SystemInfo", "right", systemInfoPanel);
        toolWindowManager.registerToolWindow("Notification", "right", notificationPanel);
        toolWindowManager.registerLazyToolWindow("KeyManager", "right", this::getKeyManagerPanel);
        toolWindowManager.registerLazyToolWindow("McpMonitor", "right", this::getMcpMonitorPanel);
        toolWindowManager.registerLazyToolWindow("OpsHub", "right", this::getOpsHubSidePanel);
        toolWindowManager.registerToolWindowAlias("KnowledgeBase", "OpsHub",
                () -> getOpsHubSidePanel().showKnowledgeTab(),
                () -> opsHubSidePanel != null && opsHubSidePanel.isKnowledgeTabActive());
        toolWindowManager.registerToolWindowAlias("Playbook", "OpsHub",
                () -> getOpsHubSidePanel().showPlaybookTab(),
                () -> opsHubSidePanel != null && opsHubSidePanel.isPlaybookTabActive());
        toolWindowManager.registerLazyToolWindow("CommandEditor", "bottom", this::getCommandEditorPanel);

        // 默认显示左侧资源管理器，系统信息仅在有活动 SSH 会话时显示
        toolWindowManager.showLeft("Explorer");
    }

    public ToolWindowManager getToolWindowManager() {
        return toolWindowManager;
    }

    private void initMacWindowStyle() {
        if (MacWindowUtils.isMac()) {
            getRootPane().putClientProperty("apple.awt.fullWindowContent", true);
            getRootPane().putClientProperty("apple.awt.transparentTitleBar", true);
            getRootPane().putClientProperty("apple.awt.windowTitleVisible", false);
            MacWindowUtils.applyTrafficLightsOffset(this, 2);
        } else if (WindowsWindowUtils.isWindows()) {
            int initialTitleBarHeight = Boolean.TRUE.equals(lastCompactMode)
                    ? TopBarPanel.COMPACT_HEIGHT
                    : AppConstants.DEFAULT_TOP_BAR_HEIGHT;
            WindowsWindowUtils.configureMainWindowTitleBar(this, initialTitleBarHeight);
        }
        getRootPane().putClientProperty(FlatClientProperties.TITLE_BAR_BACKGROUND, ThemeUtils.getMainBackgroundColor());

        getRootPane().addPropertyChangeListener("apple.awt.fullscreenMode", e -> {
            boolean isFullScreen = Boolean.TRUE.equals(e.getNewValue());
            topBarPanel.updateMacPadding(isFullScreen);
            MacWindowUtils.onFullScreenChanged(this, isFullScreen);
            SwingUtilities.invokeLater(() -> {
                topBarPanel.revalidate();
                topBarPanel.repaint();
                getContentPane().revalidate();
                getContentPane().repaint();
            });
        });
    }

    public TerminalAreaController getTerminalAreaController() {
        return terminalAreaController;
    }

    public SwingTerminalPanel getActiveTerminalPanel() {
        return terminalAreaController != null ? terminalAreaController.getActiveTerminalPanel() : null;
    }

    public TopBarPanel getTopBarPanel() {
        return topBarPanel;
    }

    public FarRightBarPanel getFarRightBarPanel() {
        return farRightBarPanel;
    }

    public JPanel getCenterWrapper() {
        return centerWrapper;
    }

    public SftpPanelWrapper getSftpPanelWrapper() {
        return sftpPanelWrapper;
    }

    public KeyManagerPanel getKeyManagerPanel() {
        if (keyManagerPanel == null) {
            keyManagerPanel = new KeyManagerPanel();
        }
        return keyManagerPanel;
    }

    public McpMonitorPanel getMcpMonitorPanel() {
        if (mcpMonitorPanel == null) {
            mcpMonitorPanel = new McpMonitorPanel();
        }
        return mcpMonitorPanel;
    }

    public OpsHubSidePanel getOpsHubSidePanel() {
        if (opsHubSidePanel == null) {
            if (playbookPanel == null) {
                playbookPanel = new PlaybookPanel(this, null, null);
            }
            if (knowledgeBaseSidePanel == null) {
                knowledgeBaseSidePanel = new KnowledgeBaseSidePanel();
            }
            opsHubSidePanel = new OpsHubSidePanel(this, playbookPanel, knowledgeBaseSidePanel);
        }
        return opsHubSidePanel;
    }

    public GitLogPanel getGitLogPanel() {
        if (gitLogPanel == null) {
            gitLogPanel = new GitLogPanel(this);
        }
        return gitLogPanel;
    }

    private void bindMcpSessionBridge() {
        try {
            McpSessionBridge bridge = AppContext.getService(McpSessionBridge.class);
            if (bridge != null) {
                bridge.bindMainWindow(this);
            }
        } catch (Throwable t) {
            log.debug("绑定 McpSessionBridge 异常: {}", t.getMessage());
        }
    }

    public ShortcutManager getShortcutManager() {
        return shortcutManager;
    }

    public ExplorerPanel getExplorerPanel() {
        return explorerPanel;
    }

    public CloudSyncSidePanel getCloudSyncSidePanel() {
        if (cloudSyncSidePanel == null) {
            cloudSyncSidePanel = new CloudSyncSidePanel(this);
        }
        return cloudSyncSidePanel;
    }

    public CommandEditorPanel getCommandEditorPanel() {
        if (commandEditorPanel == null) {
            commandEditorPanel = new CommandEditorPanel(this);
        }
        return commandEditorPanel;
    }

    /**
     * 展开底部多行命令编辑器并载入排查脚本草稿（不自动执行）。
     *
     * @param scriptTitle   脚本来源标题（可为空）
     * @param scriptContent 完整脚本内容
     * @return 成功展开并载入返回 true
     */
    public boolean openCommandEditorWithDraft(String scriptTitle, String scriptContent) {
        CommandEditorPanel editor = getCommandEditorPanel();
        if (editor == null) {
            return false;
        }
        if (toolWindowManager != null) {
            toolWindowManager.showBottom("CommandEditor");
        }
        editor.loadDraftScript(scriptTitle, scriptContent);
        return true;
    }

    public FarLeftBarPanel getFarLeftBarPanel() {
        return farLeftBarPanel;
    }

    private void subscribeEvents() {
        EventBusManager.subscribeWeak(this, OpenNewSessionDialogEvent.class, (self, event) -> {
            SwingUtilities.invokeLater(() -> {
                SessionConfig result = NewSessionDialog.showDialog(self, null, self.terminalAreaController.getCurrentFolder());
                if (result != null) self.refreshData();
            });
        });
        EventBusManager.subscribeWeak(this, EditSessionEvent.class, (self, event) -> {
            SwingUtilities.invokeLater(() -> {
                SessionConfig result = NewSessionDialog.showDialog(self, event.getSessionConfig(), self.terminalAreaController.getCurrentFolder());
                if (result != null) self.refreshData();
            });
        });
        EventBusManager.subscribeWeak(this, AppConfigChangedEvent.class, (self, event) -> {
            SwingUtilities.invokeLater(() -> {
                if (event != null && event.getConfig() != null) {
                    self.applyCompactMode(event.getConfig().isCompactMode());
                    self.refreshFrameTranslucency();
                    ThemeUtils.applySelectionColors(event.getConfig());
                    IconUtils.applyIconColorConfig(event.getConfig());
                    self.repaint();
                }
            });
        });
    }

    @Override
    public void refreshTheme() {
        refreshFrameTranslucency();
        if (projectTabBarPanel != null) {
            projectTabBarPanel.refreshProjectTabs();
        }
        if (terminalAreaController != null) {
            terminalAreaController.refreshTheme();
        }
        revalidate();
        repaint();
    }

    /**
     * 刷新主窗口四边半透明背景与自定义 RGB 着色配置，确保在系统设置中点击「应用」后即时热更新生效。
     */
    public void refreshFrameTranslucency() {
        Color gapColor = ThemeUtils.getMainBackgroundColor();
        if (getContentPane() != null) {
            getContentPane().setBackground(gapColor);
        }
        if (northPanel != null) {
            northPanel.setBackground(gapColor);
        }
        if (farLeftBarPanel != null) {
            farLeftBarPanel.setBackground(gapColor);
        }
        if (farRightBarPanel != null) {
            farRightBarPanel.setBackground(gapColor);
        }
        if (statusBarPanel != null) {
            statusBarPanel.setBackground(gapColor);
        }
        getRootPane().putClientProperty(FlatClientProperties.TITLE_BAR_BACKGROUND, gapColor);
        if (WindowsWindowUtils.isWindows()) {
            WindowsWindowUtils.syncTitleBarColors(this);
        }
        if (MacWindowUtils.isMac()) {
            MacWindowUtils.enableWindowTranslucency(this);
        }
        if (getContentPane() != null) {
            getContentPane().repaint();
        }
        repaint();
    }

    private void initGlobalShortcuts() {
        shortcutManager = new ShortcutManager(this);
        shortcutManager.install();

        // macOS 原生系统菜单栏 Preferences (⌘ ,) 与 Quit (⌘ Q) 处理器安全注册
        if (MacWindowUtils.isMac() && !GraphicsEnvironment.isHeadless() && Desktop.isDesktopSupported()) {
            try {
                Desktop desktop = Desktop.getDesktop();
                if (desktop.isSupported(Desktop.Action.APP_PREFERENCES)) {
                    desktop.setPreferencesHandler(e -> SwingUtilities.invokeLater(() -> SettingsDialog.showDialog(this)));
                }
                if (desktop.isSupported(Desktop.Action.APP_QUIT_HANDLER)) {
                    desktop.setQuitHandler((e, response) -> SwingUtilities.invokeLater(() -> {
                        handleWindowClosing();
                        // 若用户在二次确认框中选择取消，通知 macOS 取消本次退出请求
                        if (isDisplayable()) {
                            response.cancelQuit();
                        }
                    }));
                }
            } catch (Throwable ex) {
                log.debug("Failed to register macOS Desktop handlers: {}", ex.getMessage());
            }
        }
    }

    @Override
    public void dispose() {
        if (shortcutManager != null) {
            shortcutManager.uninstall();
        }
        super.dispose();
    }

    public void switchFolder(String folderName) {
        terminalAreaController.switchFolder(folderName);
        topBarPanel.updateProjectDropdown(folderName);
        projectTabBarPanel.refreshProjectTabs();
        explorerPanel.refreshTree();
        EventBusManager.post(new FolderSwitchedEvent(folderName));
    }

    /**
     * 项目分类被删除后的全量 UI 同步：关闭该分类已打开的终端与项目标签页；
     * 若被删分类正好是当前激活分类，则自动回退切换至可用项目，否则停留在当前项目并刷新界面。
     */
    public void handleFolderDeleted(String deletedFolder, String fallbackFolder) {
        if (deletedFolder == null || deletedFolder.isBlank()) {
            return;
        }
        String fallback = (fallbackFolder != null && !fallbackFolder.isBlank())
                ? fallbackFolder
                : AppConstants.DEFAULT_FOLDER;
        String activeFolder = terminalAreaController.getCurrentFolder();
        terminalAreaController.closeDeletedFolder(deletedFolder);

        if (deletedFolder.equals(activeFolder)) {
            String nextFolder = fallback;
            TerminalModel model = terminalAreaController.getModel();
            if (model != null && !model.getOpenedFolders().contains(fallback) && !model.getOpenedFolders().isEmpty()) {
                nextFolder = model.getOpenedFolders().get(model.getOpenedFolders().size() - 1);
            }
            switchFolder(nextFolder);
        } else {
            refreshData();
        }
    }

    /**
     * 项目分类被重命名后的全量 UI 同步：就地更新已打开项目标签与终端分组，不残留旧分类标签页。
     */
    public void handleFolderRenamed(String oldName, String newName) {
        if (oldName == null || newName == null || oldName.isBlank() || newName.isBlank() || oldName.equals(newName)) {
            return;
        }
        String activeFolder = terminalAreaController.getCurrentFolder();
        terminalAreaController.renameOpenedFolder(oldName, newName);
        if (oldName.equals(activeFolder)) {
            topBarPanel.updateProjectDropdown(newName);
            projectTabBarPanel.refreshProjectTabs();
            explorerPanel.refreshTree();
            EventBusManager.post(new FolderSwitchedEvent(newName));
        } else {
            refreshData();
        }
    }

    public void refreshData() {
        topBarPanel.updateProjectDropdown(terminalAreaController.getCurrentFolder());
        projectTabBarPanel.refreshProjectTabs();
        explorerPanel.refreshTree();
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

    private void loadConfigAndLocale() {
        AppConfig config = loadAppConfig();
        Locale targetLocale = (config != null && AppConstants.LANG_EN_US.equalsIgnoreCase(config.getLanguage()))
                ? Locale.of("en", "US") : Locale.of("zh", "CN");
        I18nUtils.setLocale(targetLocale);
        applyCompactMode(config != null && config.isCompactMode());
    }

    private void restoreActiveSessionsIfNeeded() {
        AppConfig config = loadAppConfig();
        if (config != null && config.isRestoreActiveSessions()
                && terminalAreaController != null && terminalAreaController.getSessionManager() != null) {
            SwingUtilities.invokeLater(() -> terminalAreaController.getSessionManager().restoreActiveSessions());
        }
    }

    public void handleWindowClosing() {
        AppConfig config = loadAppConfig();
        boolean hasConnectedSessions = false;
        if (terminalAreaController != null && terminalAreaController.getModel() != null) {
            Map<String, List<TerminalTab>> folderTabs =
                    terminalAreaController.getModel().getFolderTabsMap();
            for (List<TerminalTab> tabs : folderTabs.values()) {
                if (tabs != null) {
                    for (TerminalTab tab : tabs) {
                        if (tab.isConnected()) {
                            hasConnectedSessions = true;
                            break;
                        }
                    }
                }
                if (hasConnectedSessions) break;
            }
        }

        if (config != null && config.isConfirmExit() && hasConnectedSessions) {
            int ret = JOptionPane.showConfirmDialog(
                    this,
                    I18nUtils.getString(I18nKeys.WINDOW_EXIT_CONFIRM_MSG),
                    I18nUtils.getString(I18nKeys.WINDOW_EXIT_CONFIRM_TITLE),
                    JOptionPane.YES_NO_OPTION,
                    JOptionPane.WARNING_MESSAGE
            );
            if (ret != JOptionPane.YES_OPTION) {
                return;
            }
        }

        // 保存活跃会话快照（若开启）或清理快照文件
        if (terminalAreaController != null && terminalAreaController.getSessionManager() != null) {
            if (config != null && config.isRestoreActiveSessions()) {
                terminalAreaController.getSessionManager().saveActiveSessionsSnapshot();
            } else {
                terminalAreaController.getSessionManager().clearActiveSessionsSnapshot();
            }
            terminalAreaController.getSessionManager().closeAllTerminals();
        }

        dispose();
        System.exit(0);
    }

    private Boolean lastCompactMode = null;

    public void applyCompactMode(boolean compact) {
        if (lastCompactMode != null && lastCompactMode.booleanValue() == compact) {
            return;
        }
        lastCompactMode = compact;
        if (topBarPanel != null) topBarPanel.applyCompactMode(compact);
        if (WindowsWindowUtils.isWindows()) {
            WindowsWindowUtils.updateTitleBarHeight(this, compact ? TopBarPanel.COMPACT_HEIGHT : AppConstants.DEFAULT_TOP_BAR_HEIGHT);
        }
        if (farLeftBarPanel != null) farLeftBarPanel.applyCompactMode(compact);
        if (farRightBarPanel != null) farRightBarPanel.applyCompactMode(compact);
        if (statusBarPanel != null) statusBarPanel.applyCompactMode(compact);
        if (centerWrapper != null) {
            int gap = compact ? 2 : 4;
            centerWrapper.setBorder(new EmptyBorder(0, gap, gap, gap));
        }
        revalidate();
        repaint();
    }

    /**
     * 保持中间工作区卡片容器四边统一的半透明外边距。
     *
     * @param leftVisible 左侧停靠抽屉是否处于展开可见状态
     */
    public void updateLeftAnchorGap(boolean leftVisible) {
        if (centerWrapper != null) {
            AppConfig config = loadAppConfig();
            boolean compact = config != null && config.isCompactMode();
            int gap = compact ? 2 : 4;
            centerWrapper.setBorder(new EmptyBorder(0, gap, gap, gap));
            centerWrapper.revalidate();
            centerWrapper.repaint();
        }
    }

    /**
     * 联动更新左右侧边栏顶部图标的垂直外边距，确保始终与中间主工作区卡片顶部在同一水平线上
     *
     * @param hasProjectTabBar 是否显示项目标签栏 (高度 28px)
     */
    public void updateSidebarTopOffset(boolean hasProjectTabBar) {
        int offset = hasProjectTabBar ? 28 : 0;
        if (farLeftBarPanel != null) {
            farLeftBarPanel.updateTopOffset(offset);
        }
        if (farRightBarPanel != null) {
            farRightBarPanel.updateTopOffset(offset);
        }
    }

    /**
     * 将 JSplitPane 分割面板及其内部拖拽条设置为完全透明，确保卡片间的 4px 间隙能够完整透射底层毛玻璃背景。
     */
    private static void makeSplitPaneTransparent(JSplitPane splitPane) {
        splitPane.setOpaque(false);
        splitPane.setBorder(null);
        splitPane.setBackground(new Color(0, 0, 0, 0));
        for (Component c : splitPane.getComponents()) {
            if (c instanceof JComponent jc) {
                jc.setOpaque(false);
                jc.setBackground(new Color(0, 0, 0, 0));
            }
        }
    }
}
