package com.jgl.fxshell.ui;

import com.formdev.flatlaf.themes.FlatMacDarkLaf;
import com.formdev.flatlaf.themes.FlatMacLightLaf;
import com.jgl.fxshell.config.AppConfig;
import com.jgl.fxshell.config.AppConfigManager;
import com.jgl.fxshell.config.AppConstants;
import com.jgl.fxshell.config.SessionConfig;
import com.jgl.fxshell.core.EventBusManager;
import com.jgl.fxshell.core.event.EditSessionEvent;
import com.jgl.fxshell.core.event.FolderSwitchedEvent;
import com.jgl.fxshell.core.event.OpenNewSessionDialogEvent;
import com.jgl.fxshell.ui.dialog.NewSessionDialog;
import com.jgl.fxshell.utils.BCSecurityInitializer;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import javax.swing.*;
import java.awt.*;

/**
 * FXShell Swing 主窗口 (MainWindow)
 * 对标 IDEA 三向分割布局（左、右、下面板），
 * 并且左、右、下都有固定图标条 (Strip)。
 */
public class MainWindow extends JFrame {
    private static final Logger log = LoggerFactory.getLogger(MainWindow.class);

    private TopBarPanel topBarPanel;
    private FarLeftBarPanel farLeftBarPanel;
    private FarRightBarPanel farRightBarPanel;
    private BottomBarPanel bottomBarPanel;
    private StatusBarPanel statusBarPanel;

    private ExplorerPanel explorerPanel;
    private FolderTabBarPanel folderTabBarPanel;
    private CommandEditorPanel commandEditorPanel;
    private SystemInfoPanel systemInfoPanel;
    private NotificationPanel notificationPanel;

    private TerminalAreaController terminalAreaController;
    private ToolWindowManager toolWindowManager;

    private JSplitPane leftSplit;
    private JSplitPane rightSplit;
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

        setTitle("FXShell");
        setDefaultCloseOperation(EXIT_ON_CLOSE);
        setSize(1280, 850);
        setLocationRelativeTo(null);

        // 默认展示左侧 Explorer 与底部 SessionTabs
        toolWindowManager.showLeft("Explorer");
        toolWindowManager.showBottom("SessionTabs");
    }

    private void initLookAndFeel() {
        try {
            AppConfig config = AppConfigManager.loadConfig();
            if (AppConstants.THEME_DARK.equalsIgnoreCase(config.getTheme())) {
                UIManager.setLookAndFeel(new FlatMacDarkLaf());
                UIManager.put("Tree.selectionBackground", Color.decode("#2f65ca"));
                UIManager.put("Tree.selectionInactiveBackground", Color.decode("#2f65ca"));
            } else {
                UIManager.setLookAndFeel(new FlatMacLightLaf());
                UIManager.put("Tree.selectionBackground", Color.decode("#3574F0"));
                UIManager.put("Tree.selectionInactiveBackground", Color.decode("#3574F0"));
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
            log.warn("Failed to set FlatLaf LookAndFeel", e);
        }
    }

    private void initComponents() {
        topBarPanel = new TopBarPanel(this);
        farLeftBarPanel = new FarLeftBarPanel(this);
        farRightBarPanel = new FarRightBarPanel(this);
        bottomBarPanel = new BottomBarPanel();
        statusBarPanel = new StatusBarPanel(this);

        terminalAreaController = new TerminalAreaController(this);
        
        explorerPanel = new ExplorerPanel(this);
        folderTabBarPanel = new FolderTabBarPanel(this);
        commandEditorPanel = new CommandEditorPanel(this);
        systemInfoPanel = new SystemInfoPanel();
        notificationPanel = new NotificationPanel();

        leftAnchor = new JPanel(new BorderLayout());
        rightAnchor = new JPanel(new BorderLayout());
        bottomAnchor = new JPanel(new BorderLayout());

        // 构建三向 SplitPane 嵌套
        // 1. 右侧： [ 主内容 | 右面板 ]
        rightSplit = new JSplitPane(JSplitPane.HORIZONTAL_SPLIT, terminalAreaController.getRootPanel(), rightAnchor);
        rightSplit.setDividerSize(4);
        rightSplit.setContinuousLayout(true);
        rightSplit.setResizeWeight(1.0); // 主区域占据多余空间
        rightSplit.setDividerLocation(0.85);

        // 2. 左侧： [ 左面板 | 右侧Split ]
        leftSplit = new JSplitPane(JSplitPane.HORIZONTAL_SPLIT, leftAnchor, rightSplit);
        leftSplit.setDividerSize(4);
        leftSplit.setContinuousLayout(true);
        leftSplit.setResizeWeight(0.0);
        leftSplit.setDividerLocation(220);

        // 3. 上下： [ 左右Split | 底部面板 ]
        verticalSplit = new JSplitPane(JSplitPane.VERTICAL_SPLIT, leftSplit, bottomAnchor);
        verticalSplit.setDividerSize(4);
        verticalSplit.setContinuousLayout(true);
        verticalSplit.setResizeWeight(0.85);

        // 工具窗口管理器
        toolWindowManager = new ToolWindowManager(this, leftSplit, rightSplit, verticalSplit,
            leftAnchor, rightAnchor, bottomAnchor);
            
        // 注册面板
        toolWindowManager.registerToolWindow("Explorer", "left", explorerPanel);
        toolWindowManager.registerToolWindow("SystemInfo", "right", systemInfoPanel);
        toolWindowManager.registerToolWindow("Notification", "right", notificationPanel);
        toolWindowManager.registerToolWindow("SessionTabs", "bottom", folderTabBarPanel);
        toolWindowManager.registerToolWindow("CommandEditor", "bottom", commandEditorPanel);
    }

    private void initLayout() {
        setLayout(new BorderLayout());

        add(topBarPanel, BorderLayout.NORTH);

        add(farLeftBarPanel, BorderLayout.WEST);
        add(farRightBarPanel, BorderLayout.EAST);
        add(verticalSplit, BorderLayout.CENTER);

        // 底部: BottomBarPanel + StatusBarPanel
        JPanel southWrap = new JPanel();
        southWrap.setLayout(new BoxLayout(southWrap, BoxLayout.Y_AXIS));
        southWrap.add(bottomBarPanel);
        southWrap.add(statusBarPanel);
        add(southWrap, BorderLayout.SOUTH);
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
        folderTabBarPanel.updateTabs(folderName);
        explorerPanel.refreshTree();
        EventBusManager.post(new FolderSwitchedEvent(folderName));
    }

    public void refreshData() {
        topBarPanel.updateProjectDropdown(terminalAreaController.getCurrentFolder());
        folderTabBarPanel.refreshTabs();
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
        System.setProperty("fxshell.log.dir", AppConstants.APP_DATA_DIR + java.io.File.separator + "logs");
        BCSecurityInitializer.init();
        com.jgl.fxshell.core.AppContext.init();

        SwingUtilities.invokeLater(() -> {
            try {
                new MainWindow().setVisible(true);
            } catch (Exception e) {
                log.error("Failed to start FXShell MainWindow", e);
                JOptionPane.showMessageDialog(null, "启动失败: " + e.getMessage(), "错误", JOptionPane.ERROR_MESSAGE);
                System.exit(1);
            }
        });
    }
}
