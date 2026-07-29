package com.jgl.fxshell.ui;

import com.formdev.flatlaf.FlatDarkLaf;
import com.formdev.flatlaf.FlatLightLaf;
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
import com.jgl.fxshell.utils.I18nUtils;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import javax.swing.*;
import java.awt.*;

/**
 * FXShell Swing 主窗口 (MainWindow)
 * 完全还原原版 IDE 式的完整三栏多布局结构：
 * - 顶栏 (TopBarPanel) + 分类标签栏 (FolderTabBarPanel)
 * - 最左侧 36px 边栏 (FarLeftBarPanel)
 * - 左侧会话资源管理器树 (ExplorerPanel)
 * - 中心终端/工作区 (TerminalAreaController)
 * - 最右侧 36px 边栏 (FarRightBarPanel)
 * - 底部多行命令编辑器 (CommandEditorPanel)
 * - 底部状态栏 (StatusBarPanel)
 */
public class MainWindow extends JFrame {
    private static final Logger log = LoggerFactory.getLogger(MainWindow.class);

    private TopBarPanel topBarPanel;
    private FolderTabBarPanel folderTabBarPanel;
    private FarLeftBarPanel farLeftBarPanel;
    private FarRightBarPanel farRightBarPanel;
    private StatusBarPanel statusBarPanel;

    private ExplorerPanel explorerPanel;
    private CommandEditorPanel commandEditorPanel;
    private TerminalAreaController terminalAreaController;
    private ToolWindowManager toolWindowManager;

    private JSplitPane mainHorizontalSplit;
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

        // 默认显示左侧会话树与底部命令编辑器
        toolWindowManager.showLeft("Explorer");
        toolWindowManager.showBottom("CommandEditor");
    }

    private void initLookAndFeel() {
        try {
            AppConfig config = AppConfigManager.loadConfig();
            if (AppConstants.THEME_DARK.equalsIgnoreCase(config.getTheme())) {
                UIManager.setLookAndFeel(new FlatDarkLaf());
            } else {
                UIManager.setLookAndFeel(new FlatLightLaf());
            }
            UIManager.put("defaultFont", new Font("SansSerif", Font.PLAIN, 13));
        } catch (Exception e) {
            log.warn("Failed to set FlatLaf LookAndFeel", e);
        }
    }

    private void initComponents() {
        topBarPanel = new TopBarPanel(this);
        folderTabBarPanel = new FolderTabBarPanel(this);
        farLeftBarPanel = new FarLeftBarPanel(this);
        farRightBarPanel = new FarRightBarPanel(this);
        statusBarPanel = new StatusBarPanel(this);

        terminalAreaController = new TerminalAreaController(this);
        explorerPanel = new ExplorerPanel(this);
        commandEditorPanel = new CommandEditorPanel(this);

        leftAnchor = new JPanel(new BorderLayout());
        rightAnchor = new JPanel(new BorderLayout());
        bottomAnchor = new JPanel(new BorderLayout());

        // 构建 SplitPane
        mainHorizontalSplit = new JSplitPane(JSplitPane.HORIZONTAL_SPLIT, leftAnchor, terminalAreaController.getRootPanel());
        mainHorizontalSplit.setDividerSize(4);
        mainHorizontalSplit.setContinuousLayout(true);
        mainHorizontalSplit.setDividerLocation(220);

        verticalSplit = new JSplitPane(JSplitPane.VERTICAL_SPLIT, mainHorizontalSplit, bottomAnchor);
        verticalSplit.setDividerSize(4);
        verticalSplit.setContinuousLayout(true);
        verticalSplit.setResizeWeight(0.85);

        // 初始化工具窗口管理器
        toolWindowManager = new ToolWindowManager(this, mainHorizontalSplit, verticalSplit,
            leftAnchor, rightAnchor, bottomAnchor);
        toolWindowManager.registerToolWindow("Explorer", "left", explorerPanel);
        toolWindowManager.registerToolWindow("CommandEditor", "bottom", commandEditorPanel);
    }

    private void initLayout() {
        setLayout(new BorderLayout());

        // 顶栏 + 项目 Tab 栏组合置于 NORTH
        JPanel northContainer = new JPanel();
        northContainer.setLayout(new BoxLayout(northContainer, BoxLayout.Y_AXIS));
        northContainer.add(topBarPanel);
        northContainer.add(folderTabBarPanel);
        add(northContainer, BorderLayout.NORTH);

        // 左右侧边栏与中心 split 区域
        add(farLeftBarPanel, BorderLayout.WEST);
        add(farRightBarPanel, BorderLayout.EAST);
        add(verticalSplit, BorderLayout.CENTER);

        // 底栏置于 SOUTH
        add(statusBarPanel, BorderLayout.SOUTH);
    }

    private void subscribeEvents() {
        EventBusManager.subscribe(OpenNewSessionDialogEvent.class, event -> {
            SwingUtilities.invokeLater(() -> {
                SessionConfig result = NewSessionDialog.showDialog(this, null, terminalAreaController.getCurrentFolder());
                if (result != null) {
                    refreshData();
                }
            });
        });

        EventBusManager.subscribe(EditSessionEvent.class, event -> {
            SwingUtilities.invokeLater(() -> {
                SessionConfig result = NewSessionDialog.showDialog(this, event.getSessionConfig(), terminalAreaController.getCurrentFolder());
                if (result != null) {
                    refreshData();
                }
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