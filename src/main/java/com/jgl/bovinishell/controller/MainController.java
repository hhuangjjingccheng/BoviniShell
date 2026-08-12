package com.jgl.bovinishell.controller;

import com.jgl.bovinishell.core.EventBusManager;
import com.jgl.bovinishell.ui.ToolWindowManager;
import com.jgl.bovinishell.core.event.FolderSwitchedEvent;
import com.jgl.bovinishell.core.event.EditSessionEvent;
import com.jgl.bovinishell.config.SessionManager;
import com.jgl.bovinishell.utils.ThemeUtils;
import com.jgl.bovinishell.utils.I18nUtils;
import javafx.fxml.FXMLLoader;
import javafx.stage.Stage;
import javafx.stage.Modality;
import javafx.scene.Scene;
import java.io.IOException;


import com.jgl.bovinishell.config.AppConfig;
import com.jgl.bovinishell.config.AppConfigManager;
import com.jgl.bovinishell.config.AppConstants;
import com.jgl.bovinishell.config.SessionConfig;
import com.jgl.bovinishell.core.AppContext;
import com.jgl.bovinishell.ui.*;
import javafx.fxml.FXML;
import javafx.scene.Node;
import javafx.scene.control.ScrollPane;
import javafx.scene.control.SplitPane;
import javafx.scene.control.ToggleGroup;
import javafx.scene.control.Menu;
import javafx.scene.control.MenuBar;
import javafx.scene.control.MenuItem;
import javafx.scene.layout.HBox;
import javafx.scene.layout.StackPane;
import javafx.scene.layout.VBox;

import java.util.ArrayList;
import java.util.List;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import com.google.common.eventbus.Subscribe;
import com.jgl.bovinishell.core.event.LicenseActivatedEvent;
import com.jgl.bovinishell.core.event.OpenNewSessionDialogEvent;
import com.jgl.bovinishell.utils.LicenseManager;
import javafx.application.Platform;

public class MainController {
    private static final Logger log = LoggerFactory.getLogger(MainController.class);
    private static MainController instance;

    @FXML private HBox topBar;
    @FXML private TopBarController topBarController;
    
    @FXML private ScrollPane folderTabBar;
    @FXML private FolderTabBarController folderTabBarController;
    
    @FXML private VBox farLeftBar;
    @FXML private FarLeftBarController farLeftBarController;
    
    @FXML private StackPane terminalArea;
    @FXML private TerminalAreaController terminalAreaController;
    
    @FXML private VBox farRightBar;
    @FXML private FarRightBarController farRightBarController;
    
    // ToolWindowManager 的锚点
    @FXML private StackPane leftAnchor;
    @FXML private StackPane rightAnchor;
    @FXML private StackPane bottomAnchor;

    @FXML private SplitPane verticalSplitPane;
    @FXML private SplitPane horizontalSplitPane;
    @FXML private SplitPane mainSplitPane;

    @FXML private HBox statusBar;
    @FXML private StatusBarController statusBarController;

    @FXML private StackPane aiCommandPaletteContainer;
    @FXML private AiCommandPaletteController aiCommandPaletteController;

    private ToggleGroup sidebarToggleGroup;
    private ToolWindowManager toolWindowManager;

    /**
     * 切换 AI 对话框侧边栏的显示与隐藏。
     * 如果隐藏，会先关闭同侧其他的面板，以保持只有一个面板展开。
     */
    public void toggleAiChatSidebar() {
        if (toolWindowManager.isVisible("AiChatSidebar")) {
            toolWindowManager.hideToolWindow("AiChatSidebar");
        } else {
            // 收起同侧其他窗口（保持同一时间只有一个右侧面板展开）
            toolWindowManager.hideToolWindow("Notification");
            toolWindowManager.hideToolWindow("SystemInfo");
            toolWindowManager.showToolWindow("AiChatSidebar");
        }
    }

    /** 确保 AI 侧边栏处于展开状态（若已展开则不重复切换）。 */
    public void ensureAiChatSidebarVisible() {
        if (!toolWindowManager.isVisible("AiChatSidebar")) {
            toolWindowManager.hideToolWindow("Notification");
            toolWindowManager.hideToolWindow("SystemInfo");
            toolWindowManager.showToolWindow("AiChatSidebar");
        }
    }

    private long lastAiPaletteToggleTime = 0;

    /**
     * 切换 AI 快捷命令面板的显示状态。
     * 为避免频繁触发，设置了 200 毫秒的防抖控制。
     */
    public void toggleAiCommandPalette() {
        if (System.currentTimeMillis() - lastAiPaletteToggleTime < 200) {
            return;
        }
        lastAiPaletteToggleTime = System.currentTimeMillis();

        if (aiCommandPaletteContainer != null && aiCommandPaletteController != null) {
            if (aiCommandPaletteContainer.isVisible()) {
                hideAiCommandPalette();
            } else {
                aiCommandPaletteContainer.setVisible(true);
                aiCommandPaletteContainer.setManaged(true);
                aiCommandPaletteController.showPalette();
            }
        }
    }

    /**
     * 隐藏 AI 快捷命令面板。
     */
    public void hideAiCommandPalette() {
        lastAiPaletteToggleTime = System.currentTimeMillis();
        if (aiCommandPaletteContainer != null && aiCommandPaletteContainer.isVisible()) {
            aiCommandPaletteContainer.setVisible(false);
            aiCommandPaletteContainer.setManaged(false);
            // Optionally tell controller it's hidden
            if (aiCommandPaletteController != null) {
                // aiCommandPaletteController.hidePalette(); // avoid loop
            }
        }
    }

    /**
     * 获取侧边栏使用的 ToggleGroup。
     * @return 侧边栏按钮所属的 ToggleGroup 实例
     */
    public ToggleGroup getSidebarToggleGroup() {
        return sidebarToggleGroup;
    }

    /**
     * 处理许可激活事件，激活后解锁界面操作。
     * @param event 许可激活事件对象
     */
    @Subscribe
    public void onLicenseActivated(LicenseActivatedEvent event) {
        Platform.runLater(this::unlockUI);
    }

    /**
     * 锁定主界面，在未激活授权时禁用主要组件的操作。
     */
    private void lockUI() {
        if (verticalSplitPane != null) verticalSplitPane.setDisable(true);
        if (folderTabBar != null) folderTabBar.setDisable(true);
        if (farLeftBar != null) farLeftBar.setDisable(true);
        if (farRightBar != null) farRightBar.setDisable(true);
        if (statusBar != null) statusBar.setDisable(true);
        if (topBarController != null) topBarController.setActivationState(false);
    }

    /**
     * 解锁主界面，恢复主要组件的操作。
     */
    private void unlockUI() {
        if (verticalSplitPane != null) verticalSplitPane.setDisable(false);
        if (folderTabBar != null) folderTabBar.setDisable(false);
        if (farLeftBar != null) farLeftBar.setDisable(false);
        if (farRightBar != null) farRightBar.setDisable(false);
        if (statusBar != null) statusBar.setDisable(false);
        if (topBarController != null) topBarController.setActivationState(true);
    }

    /**
     * 初始化主控制器。
     * 加载事件总线、注册侧边栏工具窗口，并检查激活状态。
     */
    @FXML
    public void initialize() {
        instance = this;
        log.info("Initializing MainController");
        EventBusManager.subscribe(EditSessionEvent.class, this::onEditSession);
        EventBusManager.subscribe(OpenNewSessionDialogEvent.class, this::onOpenNewSessionDialog);
        EventBusManager.subscribe(LicenseActivatedEvent.class, this::onLicenseActivated);
        sidebarToggleGroup = new ToggleGroup();
        
        // 从 AppContext 初始化 ToolWindowManager
        toolWindowManager = AppContext.getService(ToolWindowManager.class);
        toolWindowManager.setAnchors(leftAnchor, mainSplitPane, 
                                     rightAnchor, horizontalSplitPane, 
                                     bottomAnchor, verticalSplitPane);
        
        // 从 SplitPane 移除隐藏的锚点，修复 JavaFX 中 managed=false 无法隐藏分割线的怪异行为
        horizontalSplitPane.getItems().remove(rightAnchor);
        verticalSplitPane.getItems().remove(bottomAnchor);
        
        // 注册核心工具窗口
        toolWindowManager.registerToolWindow(new ExplorerToolWindowFactory());
        toolWindowManager.registerToolWindow(new NotificationToolWindowFactory());
        toolWindowManager.registerToolWindow(new SystemInfoToolWindowFactory());
        toolWindowManager.registerToolWindow(new CommandEditorToolWindowFactory());
        toolWindowManager.registerToolWindow(new SftpToolWindowFactory());
        toolWindowManager.registerToolWindow(new AiChatSidebarToolWindowFactory());

        if (topBarController != null) topBarController.init(this);
        
        // macOS 原生菜单栏测试（红绿灯旁边）
        if (System.getProperty("os.name").toLowerCase().contains("mac")) {
            MenuBar menuBar = new MenuBar();
            menuBar.setUseSystemMenuBar(true);
            
            Menu helpMenu = new Menu("help");
            MenuItem baiduItem = new MenuItem("www.baidu.com(测试使用)");
            baiduItem.setOnAction(e -> {
                try {
                    Runtime.getRuntime().exec(new String[]{"open", "https://www.baidu.com"});
                } catch (Exception ex) {
                    log.error("Failed to open browser", ex);
                }
            });
            
            helpMenu.getItems().add(baiduItem);
            menuBar.getMenus().add(helpMenu);
            
            if (topBar != null) {
                topBar.getChildren().add(menuBar);
            }
        }
        
        if (folderTabBarController != null) folderTabBarController.init(this);
        if (farLeftBarController != null) farLeftBarController.init(this);
        if (terminalAreaController != null) terminalAreaController.init(this);
        if (farRightBarController != null) farRightBarController.init(this);

        // 显示默认的工具窗口
        toolWindowManager.showToolWindow("Explorer");

        if (terminalAreaController != null) {
            terminalAreaController.showWelcome();
        }

        if (leftAnchor != null) SplitPane.setResizableWithParent(leftAnchor, false);
        if (rightAnchor != null) SplitPane.setResizableWithParent(rightAnchor, false);
        if (bottomAnchor != null) SplitPane.setResizableWithParent(bottomAnchor, false);

        refreshData();
        
        AppConfig config = AppConfigManager.loadConfig();
        List<SessionConfig> activeSessions = config.getActiveSessions();
        if (activeSessions != null && !activeSessions.isEmpty()) {
            for (SessionConfig session : activeSessions) {
                terminalAreaController.openTerminalTab(session);
            }
            config.setActiveSessions(new ArrayList<>());
            AppConfigManager.saveConfig(config);
        }
        
        // 检查全局激活状态，未激活则锁定界面


        if (!LicenseManager.isActivated()) {
            Platform.runLater(() -> {
                this.lockUI();
            });
        }


    }

    /**
     * 刷新界面数据。更新顶部项目下拉框和标签栏状态。
     */
    public void refreshData() {
        // 保持当前文件夹上下文，不强制切回默认文件夹
        String currentFolder = AppConstants.DEFAULT_FOLDER;
        if (terminalAreaController != null && terminalAreaController.getCurrentFolder() != null) {
            currentFolder = terminalAreaController.getCurrentFolder();
        }
        if (topBarController != null) {
            topBarController.updateProjectDropdown(currentFolder);
        }
        if (folderTabBarController != null) {
            folderTabBarController.updateTabs(currentFolder);
        }
        EventBusManager.post(new FolderSwitchedEvent(currentFolder));
    }

    /**
     * 切换当前操作的文件夹上下文。
     * @param folderName 目标文件夹名称
     */
    public void switchFolder(String folderName) {
        if (folderTabBarController != null) {
            folderTabBarController.updateTabs(folderName);
        }
        if (terminalAreaController != null) {
            terminalAreaController.switchFolder(folderName);
        }
        if (topBarController != null) {
            topBarController.updateProjectDropdown(folderName);
        }
        EventBusManager.post(new FolderSwitchedEvent(folderName));
    }

    /**
     * 如果指定文件夹已空，则将其关闭（目前为空实现，待补充）。
     * @param folderName 要检查和关闭的文件夹名称
     */
    public void closeFolderIfEmpty(String folderName) {
    }

    /**
     * 打开一个新的会话配置。
     * @param config 包含会话参数的配置对象
     */
    public void openSession(SessionConfig config) {
        terminalAreaController.openTerminalTab(config);
    }
    
    /**
     * 获取终端区域控制器。
     * @return TerminalAreaController 实例
     */
    public TerminalAreaController getTerminalAreaController() {
        return terminalAreaController;
    }

    /**
     * 获取 MainController 的单例。
     * @return MainController 当前实例
     */
    public static MainController getInstance() {
        return instance;
    }

    /**
     * 获取顶部工具栏控制器。
     * @return TopBarController 实例
     */
    public TopBarController getTopBarController() {
        return topBarController;
    }

    /**
     * 获取文件夹标签栏控制器。
     * @return FolderTabBarController 实例
     */
    public FolderTabBarController getFolderTabBarController() {
        return folderTabBarController;
    }

    /**
     * 切换命令编辑器面板的显示与隐藏。
     * @param visible 是否显示
     */
    public void toggleCommandEditorVisibility(boolean visible) {
        // 将作为 ToolWindow "commandEditor" 来实现
    }

    /**
     * 切换通知面板的显示与隐藏。
     */
    public void toggleNotificationPanel() {
        if (toolWindowManager.isVisible("Notification")) {
            toolWindowManager.hideToolWindow("Notification");
        } else {
            toolWindowManager.hideToolWindow("SystemInfo");
            toolWindowManager.showToolWindow("Notification");
        }
    }

    /**
     * 切换系统信息面板的显示与隐藏。
     */
    public void toggleSystemInfoPanel() {
        if (toolWindowManager.isVisible("SystemInfo")) {
            toolWindowManager.hideToolWindow("SystemInfo");
        } else {
            toolWindowManager.hideToolWindow("Notification");
            toolWindowManager.showToolWindow("SystemInfo");
        }
    }

    /**
     * 处理编辑会话事件，打开编辑会话的对话框，并在保存后更新界面。
     * @param event 编辑会话事件对象
     */
    public void onEditSession(EditSessionEvent event) {
        try {
            FXMLLoader loader = new FXMLLoader(getClass().getResource("/fxml/new-session-dialog.fxml"));
            VBox page = loader.load();
            
            Stage dialogStage = new Stage();
            dialogStage.initModality(Modality.WINDOW_MODAL);
            if (topBar.getScene() != null && topBar.getScene().getWindow() != null) {
                dialogStage.initOwner(topBar.getScene().getWindow());
            }
            
            Scene scene = new Scene(page);
            ThemeUtils.applyCurrentTheme(scene);
            dialogStage.setScene(scene);
            
            NewSessionDialogController controller = loader.getController();
            String defaultFolder = AppConstants.DEFAULT_FOLDER;
            if (terminalAreaController != null) {
                defaultFolder = terminalAreaController.getCurrentFolder();
            }
            controller.setDialogStage(dialogStage, I18nUtils.getBundle(), defaultFolder);
            
            // 填充现有数据
            controller.initData(event.getSessionConfig());
            
            dialogStage.showAndWait();
            
            SessionConfig result = controller.getResult();
            if (result != null) {
                List<SessionConfig> sessions = SessionManager.loadSessions();
                // 查找并替换现有的 SessionConfig
                for (int i = 0; i < sessions.size(); i++) {
                    if (sessions.get(i).getId().equals(result.getId())) {
                        sessions.set(i, result);
                        break;
                    }
                }
                SessionManager.saveSessions(sessions);
                refreshData();
            }
        } catch (IOException e) {
            log.error("Error occurred in MainController", e);
        }
    }
    /**
     * 处理打开新建会话对话框事件，保存新会话并刷新界面。
     * @param event 打开新建会话事件对象
     */
    public void onOpenNewSessionDialog(OpenNewSessionDialogEvent event) {
        try {
            FXMLLoader loader = new FXMLLoader(getClass().getResource("/fxml/new-session-dialog.fxml"));
            VBox page = loader.load();
            
            Stage dialogStage = new Stage();
            dialogStage.initModality(Modality.WINDOW_MODAL);
            if (topBar.getScene() != null && topBar.getScene().getWindow() != null) {
                dialogStage.initOwner(topBar.getScene().getWindow());
            }
            
            Scene scene = new Scene(page);
            ThemeUtils.applyCurrentTheme(scene);
            dialogStage.setScene(scene);
            
            NewSessionDialogController controller = loader.getController();
            String defaultFolder = AppConstants.DEFAULT_FOLDER;
            if (terminalAreaController != null) {
                defaultFolder = terminalAreaController.getCurrentFolder();
            }
            controller.setDialogStage(dialogStage, I18nUtils.getBundle(), defaultFolder);
            
            dialogStage.showAndWait();
            
            SessionConfig result = controller.getResult();
            if (result != null) {
                List<SessionConfig> sessions = SessionManager.loadSessions();
                sessions.add(result);
                SessionManager.saveSessions(sessions);
                refreshData();
            }
        } catch (IOException e) {
            log.error("Exception occurred: ", e);
        }
    }
}
