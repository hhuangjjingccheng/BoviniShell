package com.jgl.bovinishell.ui;

import com.formdev.flatlaf.themes.FlatMacDarkLaf;
import com.formdev.flatlaf.themes.FlatMacLightLaf;
import com.jgl.bovinishell.config.AppConfig;
import com.jgl.bovinishell.config.AppConfigManager;
import com.jgl.bovinishell.config.AppConstants;
import com.jgl.bovinishell.config.SessionConfig;
import com.jgl.bovinishell.core.EventBusManager;
import com.jgl.bovinishell.core.event.EditSessionEvent;
import com.jgl.bovinishell.core.event.FolderSwitchedEvent;
import com.jgl.bovinishell.core.event.OpenNewSessionDialogEvent;
import com.jgl.bovinishell.ui.dialog.NewSessionDialog;
import com.jgl.bovinishell.utils.BCSecurityInitializer;
import com.jgl.bovinishell.utils.ThemeUtils;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import javax.swing.*;
import java.awt.*;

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

    public MainWindow() throws Exception {
        initLookAndFeel();
        initComponents();
        initLayout();
        subscribeEvents();
        loadConfigAndLocale();

        setTitle("BoviniShell");
        setDefaultCloseOperation(EXIT_ON_CLOSE);
        setSize(1280, 850);
        setLocationRelativeTo(null);

        toolWindowManager.showLeft("Explorer");
    }

    private void initLookAndFeel() {
        try {
            ThemeUtils.initLookAndFeel();
            
            AppConfig config = AppConfigManager.loadConfig();
            if (AppConstants.THEME_DARK.equalsIgnoreCase(config.getTheme())) {
                UIManager.put("SplitPane.background", new Color(0x1E, 0x1F, 0x22));
                UIManager.put("SplitPaneDivider.draggingColor", new Color(0x1E, 0x1F, 0x22));
            } else {
                UIManager.put("Tree.selectionBackground", Color.decode("#3574F0"));
                UIManager.put("Tree.selectionInactiveBackground", Color.decode("#3574F0"));
                UIManager.put("SplitPane.background", new Color(0xEB, 0xEC, 0xF0));
                UIManager.put("SplitPaneDivider.draggingColor", new Color(0xEB, 0xEC, 0xF0));
            }
            UIManager.put("Component.focusWidth", 0);
            UIManager.put("Component.innerFocusWidth", 0);
            UIManager.put("Button.arc", 6);
            UIManager.put("Component.arc", 6);
            UIManager.put("ProgressBar.arc", 6);
            UIManager.put("TextComponent.arc", 6);
            UIManager.put("Tree.selectionForeground", Color.WHITE);
            UIManager.put("Tree.selectionInactiveForeground", Color.WHITE);
            UIManager.put("Table.selectionBackground", UIManager.getColor("Tree.selectionBackground"));
            UIManager.put("Table.selectionInactiveBackground", UIManager.getColor("Tree.selectionInactiveBackground"));
            UIManager.put("Table.selectionForeground", Color.WHITE);
            UIManager.put("Table.selectionInactiveForeground", Color.WHITE);
            UIManager.put("SplitPane.dividerSize", 1);
            UIManager.put("defaultFont", new Font("SansSerif", Font.PLAIN, 13));
        } catch (Exception e) {
            log.warn("Failed to set FlatLaf", e);
        }
    }

    private void initComponents() {
        topBarPanel = new TopBarPanel(this);
        
        farLeftBarPanel = new FarLeftBarPanel(this);
        farRightBarPanel = new FarRightBarPanel(this);
        statusBarPanel = new StatusBarPanel(this);

        terminalAreaController = new TerminalAreaController(this);
        
        projectTabBarPanel = new ProjectTabBarPanel(this, terminalAreaController.getModel(), terminalAreaController.getTerminalTabbedPane());
        
        explorerPanel = new ExplorerPanel(this);
        commandEditorPanel = new CommandEditorPanel(this);
        systemInfoPanel = new SystemInfoPanel();
        notificationPanel = new NotificationPanel();
        sftpPanelWrapper = new SftpPanelWrapper(terminalAreaController);

        leftAnchor = new JPanel(new BorderLayout());
        rightAnchor = new JPanel(new BorderLayout());
        bottomAnchor = new JPanel(new BorderLayout());

        // 3-way split pane mimicking JavaFX main-layout.fxml
        // 1. mainSplitPane (leftAnchor | terminalArea)
        mainSplit = new JSplitPane(JSplitPane.HORIZONTAL_SPLIT, leftAnchor, terminalAreaController.getRootPanel());
        mainSplit.setDividerSize(4);
        mainSplit.setContinuousLayout(true);
        mainSplit.setResizeWeight(0.0);
        mainSplit.setDividerLocation(220);

        // 2. horizontalSplitPane (mainSplit | rightAnchor)
        horizSplit = new JSplitPane(JSplitPane.HORIZONTAL_SPLIT, mainSplit, rightAnchor);
        horizSplit.setDividerSize(4);
        horizSplit.setContinuousLayout(true);
        horizSplit.setResizeWeight(1.0); // terminal area expands
        horizSplit.setDividerLocation(0.85);

        // 3. verticalSplitPane (horizSplit | bottomAnchor)
        verticalSplit = new JSplitPane(JSplitPane.VERTICAL_SPLIT, horizSplit, bottomAnchor);
        verticalSplit.setDividerSize(4);
        verticalSplit.setContinuousLayout(true);
        verticalSplit.setResizeWeight(0.85);

        toolWindowManager = new ToolWindowManager(this, mainSplit, horizSplit, verticalSplit,
            leftAnchor, rightAnchor, bottomAnchor);
            
        toolWindowManager.registerToolWindow("Explorer", "left", explorerPanel);
        toolWindowManager.registerToolWindow("Sftp", "left", sftpPanelWrapper);
        toolWindowManager.registerToolWindow("SystemInfo", "right", systemInfoPanel);
        toolWindowManager.registerToolWindow("Notification", "right", notificationPanel);
        toolWindowManager.registerToolWindow("CommandEditor", "bottom", commandEditorPanel);
    }

    public TerminalAreaController getTerminalAreaController() {
        return terminalAreaController;
    }

    private void initLayout() {
        setLayout(new BorderLayout());

        AppConfig config = AppConfigManager.loadConfig();
        boolean isDark = AppConstants.THEME_DARK.equalsIgnoreCase(config.getTheme());
        Color gapColor = isDark ? new Color(0x1E, 0x1F, 0x22) : new Color(0xEB, 0xEC, 0xF0);
        getContentPane().setBackground(gapColor);

        // macOS: 扩展内容区域到系统标题栏背后，实现类似 IDEA 的沉浸式标题栏
        String os = System.getProperty("os.name").toLowerCase();
        if (os.contains("mac")) {
            getRootPane().putClientProperty("apple.awt.fullWindowContent", true);
            getRootPane().putClientProperty("apple.awt.transparentTitleBar", true);
            getRootPane().putClientProperty("apple.awt.windowTitleVisible", false);
        }

        JPanel northPanel = new JPanel();
        northPanel.setLayout(new BoxLayout(northPanel, BoxLayout.Y_AXIS));
        northPanel.add(topBarPanel);
        add(northPanel, BorderLayout.NORTH);

        add(farLeftBarPanel, BorderLayout.WEST);
        add(farRightBarPanel, BorderLayout.EAST);
        
        // 监听全屏状态变化，在 Mac 上动态调整 TopBarPanel 左侧间距
        addWindowStateListener(e -> {
            boolean isFullScreen = (e.getNewState() & Frame.MAXIMIZED_BOTH) == Frame.MAXIMIZED_BOTH;
            topBarPanel.updateMacPadding(isFullScreen);
        });
        
        // 专门针对 macOS 原生全屏事件（点击绿灯进入的全屏空间）的监听
        getRootPane().addPropertyChangeListener("apple.awt.fullscreenMode", e -> {
            boolean isFullScreen = Boolean.TRUE.equals(e.getNewValue());
            topBarPanel.updateMacPadding(isFullScreen);
        });
        
        verticalSplit.setOpaque(false);
        horizSplit.setOpaque(false);
        mainSplit.setOpaque(false);
        
        JPanel centerWrapper = new JPanel(new BorderLayout());
        centerWrapper.setOpaque(false);
        centerWrapper.setBorder(BorderFactory.createEmptyBorder(0, 4, 4, 4));
        centerWrapper.add(projectTabBarPanel, BorderLayout.NORTH);
        centerWrapper.add(verticalSplit, BorderLayout.CENTER);
        
        add(centerWrapper, BorderLayout.CENTER);

        add(statusBarPanel, BorderLayout.SOUTH);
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
            java.util.Locale.setDefault(java.util.Locale.of("en", "US"));
        } else {
            java.util.Locale.setDefault(java.util.Locale.of("zh", "CN"));
        }
    }

    public static void main(String[] args) {
        System.setProperty("bovinishell.log.dir", AppConstants.APP_DATA_DIR + java.io.File.separator + "logs");
        BCSecurityInitializer.init();
        com.jgl.bovinishell.core.AppContext.init();

        SwingUtilities.invokeLater(() -> {
            try {
                new MainWindow().setVisible(true);
            } catch (Exception e) {
                log.error("Failed to start BoviniShell MainWindow", e);
                JOptionPane.showMessageDialog(null, "Startup failed: " + e.getMessage(), "Error", JOptionPane.ERROR_MESSAGE);
                System.exit(1);
            }
        });
    }
}
