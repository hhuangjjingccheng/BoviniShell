package com.jgl.bovinishell.ui;

import com.formdev.flatlaf.FlatClientProperties;
import com.jgl.bovinishell.BoviniShellLauncher;
import com.jgl.bovinishell.config.AppConfig;
import com.jgl.bovinishell.config.AppConfigManager;
import com.jgl.bovinishell.config.AppConstants;
import com.jgl.bovinishell.config.SessionConfig;
import com.jgl.bovinishell.core.AppContext;
import com.jgl.bovinishell.core.EventBusManager;
import com.jgl.bovinishell.core.event.EditSessionEvent;
import com.jgl.bovinishell.core.event.FolderSwitchedEvent;
import com.jgl.bovinishell.core.event.OpenNewSessionDialogEvent;
import com.jgl.bovinishell.ui.dialog.NewSessionDialog;
import com.jgl.bovinishell.utils.FontUtils;
import com.jgl.bovinishell.utils.MacWindowUtils;
import com.jgl.bovinishell.utils.ThemeUtils;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import javax.swing.*;
import javax.swing.border.EmptyBorder;
import java.awt.*;
import java.beans.Beans;
import java.io.File;
import java.util.Locale;

/**
 * 主窗口 (MainWindow)
 * <p>
 * 完全适配 Eclipse WindowBuilder 可视化设计器。
 */
public class MainWindow extends JFrame {
    private static final Logger log = LoggerFactory.getLogger(MainWindow.class);

    private TopBarPanel topBarPanel;
    private ProjectTabBarPanel projectTabBarPanel;
    private FarLeftBarPanel farLeftBarPanel;
    private FarRightBarPanel farRightBarPanel;
    private StatusBarPanel statusBarPanel;
    private ExplorerPanel explorerPanel;
    private CommandEditorPanel commandEditorPanel;
    private SystemInfoPanel systemInfoPanel;
    private NotificationPanel notificationPanel;
    private SftpPanelWrapper sftpPanelWrapper;
    private TerminalAreaController terminalAreaController;
    private ToolWindowManager toolWindowManager;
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
        initLookAndFeel();
        initMacWindowStyle();
        initComponents();
        if (!Beans.isDesignTime()) {
            initToolWindows();
            subscribeEvents();
            loadConfigAndLocale();
            toolWindowManager.showLeft("Explorer");
        }
        setTitle("BoviniShell");
        setDefaultCloseOperation(EXIT_ON_CLOSE);
        setSize(AppConstants.DEFAULT_WINDOW_WIDTH, AppConstants.DEFAULT_WINDOW_HEIGHT);
        setLocationRelativeTo(null);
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
            AppConfig config = AppConfigManager.loadConfig();
            if (AppConstants.THEME_DARK.equalsIgnoreCase(config.getTheme())) {
                UIManager.put("SplitPane.background", ThemeUtils.getMainBackgroundColor());
                UIManager.put("SplitPaneDivider.draggingColor", ThemeUtils.getMainBackgroundColor());
            } else {
                UIManager.put("Tree.selectionBackground", Color.decode("#3574F0"));
                UIManager.put("Tree.selectionInactiveBackground", Color.decode("#3574F0"));
                UIManager.put("SplitPane.background", new Color(0xEB, 0xEC, 0xF0));
                UIManager.put("SplitPaneDivider.draggingColor", new Color(0xEB, 0xEC, 0xF0));
            }
            UIManager.put("Component.focusWidth", 0);
            UIManager.put("Component.innerFocusWidth", 0);
            ThemeUtils.configureGlobalArcStyles();
            UIManager.put("Tree.selectionForeground", Color.WHITE);
            UIManager.put("Tree.selectionInactiveForeground", Color.WHITE);
            UIManager.put("Table.selectionBackground", UIManager.getColor("Tree.selectionBackground"));
            UIManager.put("Table.selectionInactiveBackground", UIManager.getColor("Tree.selectionInactiveBackground"));
            UIManager.put("Table.selectionForeground", Color.WHITE);
            UIManager.put("Table.selectionInactiveForeground", Color.WHITE);
            UIManager.put("SplitPane.dividerSize", 1);
            UIManager.put("defaultFont", FontUtils.getUIFont(Font.PLAIN, config.getUiFontSize() > 0 ? config.getUiFontSize() : 13f));
        } catch (Exception e) {
            log.warn("Failed to set FlatLaf", e);
        }
    }

    /**
     * 纯 UI 组件初始化（可由 Eclipse WindowBuilder 直接可视化拖拽维护）
     */
    private void initComponents() {
        getContentPane().setLayout(new BorderLayout());

        Color gapColor = ThemeUtils.getMainBackgroundColor();
        getContentPane().setBackground(gapColor);

        // 1. 顶栏
        topBarPanel = new TopBarPanel(this);
        northPanel = new JPanel();
        northPanel.setBackground(gapColor);
        northPanel.setOpaque(true);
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

        // 3. 中间工作区
        terminalAreaController = new TerminalAreaController(this);
        projectTabBarPanel = new ProjectTabBarPanel(this, terminalAreaController.getModel(), terminalAreaController.getTerminalTabbedPane());

        explorerPanel = new ExplorerPanel(this);
        commandEditorPanel = new CommandEditorPanel(this);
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
        mainSplit.setOpaque(false);
        mainSplit.setMinimumSize(new Dimension(0, 0));
        mainSplit.putClientProperty("JSplitPane.style", "plain");
        mainSplit.putClientProperty("JSplitPane.gripDotCount", 0);
        mainSplit.putClientProperty("SplitPane.style", "plain");

        horizSplit = new JSplitPane(JSplitPane.HORIZONTAL_SPLIT, mainSplit, rightAnchor);
        horizSplit.setDividerSize(4);
        horizSplit.setContinuousLayout(true);
        horizSplit.setResizeWeight(1.0);
        horizSplit.setDividerLocation(0.85);
        horizSplit.setOpaque(false);
        // 顶部工作区设置 80px 防护下限，确保分割条向上拖拽不受子网格级联累加限制，底栏可自由大范围拉伸
        horizSplit.setMinimumSize(new Dimension(0, 80));
        horizSplit.putClientProperty("JSplitPane.style", "plain");
        horizSplit.putClientProperty("JSplitPane.gripDotCount", 0);
        horizSplit.putClientProperty("SplitPane.style", "plain");

        verticalSplit = new JSplitPane(JSplitPane.VERTICAL_SPLIT, horizSplit, bottomAnchor);
        verticalSplit.setDividerSize(4);
        verticalSplit.setContinuousLayout(true);
        verticalSplit.setResizeWeight(0.85);
        verticalSplit.setOpaque(false);
        verticalSplit.putClientProperty("JSplitPane.style", "plain");
        verticalSplit.putClientProperty("JSplitPane.gripDotCount", 0);
        verticalSplit.putClientProperty("SplitPane.style", "plain");

        centerWrapper = new JPanel(new BorderLayout());
        centerWrapper.setOpaque(false);
        centerWrapper.setBorder(new EmptyBorder(0, 4, 4, 4));
        centerWrapper.add(projectTabBarPanel, BorderLayout.NORTH);
        centerWrapper.add(verticalSplit, BorderLayout.CENTER);

        getContentPane().add(centerWrapper, BorderLayout.CENTER);
    }

    private void initToolWindows() {
        toolWindowManager = new ToolWindowManager(mainSplit, horizSplit, verticalSplit,
                leftAnchor, rightAnchor, bottomAnchor);
        toolWindowManager.registerToolWindow("Explorer", "left", explorerPanel);
        toolWindowManager.registerToolWindow("Sftp", "bottom", sftpPanelWrapper);
        toolWindowManager.registerToolWindow("SystemInfo", "right", systemInfoPanel);
        toolWindowManager.registerToolWindow("Notification", "right", notificationPanel);
        toolWindowManager.registerToolWindow("CommandEditor", "bottom", commandEditorPanel);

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
        }
        getRootPane().putClientProperty(FlatClientProperties.TITLE_BAR_BACKGROUND, ThemeUtils.getMainBackgroundColor());

        getRootPane().addPropertyChangeListener("apple.awt.fullscreenMode", e -> {
            boolean isFullScreen = Boolean.TRUE.equals(e.getNewValue());
            topBarPanel.updateMacPadding(isFullScreen);
        });
    }

    public TerminalAreaController getTerminalAreaController() {
        return terminalAreaController;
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

    private void subscribeEvents() {
        EventBusManager.subscribe(OpenNewSessionDialogEvent.class, event -> {
            SwingUtilities.invokeLater(() -> {
                SessionConfig result = NewSessionDialog.showDialog(this, null, terminalAreaController.getCurrentFolder());
                if (result != null) refreshData();
            });
        });
        EventBusManager.subscribe(EditSessionEvent.class, event -> {
            SwingUtilities.invokeLater(() -> {
                SessionConfig result = NewSessionDialog.showDialog(this, event.getSessionConfig(), terminalAreaController.getCurrentFolder());
                if (result != null) refreshData();
            });
        });
    }

    public void switchFolder(String folderName) {
        terminalAreaController.switchFolder(folderName);
        topBarPanel.updateProjectDropdown(folderName);
        projectTabBarPanel.refreshProjectTabs();
        explorerPanel.refreshTree();
        EventBusManager.post(new FolderSwitchedEvent(folderName));
    }

    public void refreshData() {
        topBarPanel.updateProjectDropdown(terminalAreaController.getCurrentFolder());
        projectTabBarPanel.refreshProjectTabs();
        explorerPanel.refreshTree();
    }

    private void loadConfigAndLocale() {
        AppConfig config = AppConfigManager.loadConfig();
        if (AppConstants.LANG_EN_US.equalsIgnoreCase(config.getLanguage())) {
            Locale.setDefault(Locale.of("en", "US"));
        } else {
            Locale.setDefault(Locale.of("zh", "CN"));
        }
    }
}
