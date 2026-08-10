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

public class MainController {
    private static final org.slf4j.Logger log = org.slf4j.LoggerFactory.getLogger(MainController.class);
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

    public ToggleGroup getSidebarToggleGroup() {
        return sidebarToggleGroup;
    }

    @com.google.common.eventbus.Subscribe
    public void onLicenseActivated(com.jgl.bovinishell.core.event.LicenseActivatedEvent event) {
        javafx.application.Platform.runLater(this::unlockUI);
    }

    private void lockUI() {
        if (verticalSplitPane != null) verticalSplitPane.setDisable(true);
        if (folderTabBar != null) folderTabBar.setDisable(true);
        if (farLeftBar != null) farLeftBar.setDisable(true);
        if (farRightBar != null) farRightBar.setDisable(true);
        if (statusBar != null) statusBar.setDisable(true);
        if (topBarController != null) topBarController.setActivationState(false);
    }

    private void unlockUI() {
        if (verticalSplitPane != null) verticalSplitPane.setDisable(false);
        if (folderTabBar != null) folderTabBar.setDisable(false);
        if (farLeftBar != null) farLeftBar.setDisable(false);
        if (farRightBar != null) farRightBar.setDisable(false);
        if (statusBar != null) statusBar.setDisable(false);
        if (topBarController != null) topBarController.setActivationState(true);
    }

    @FXML
    public void initialize() {
        instance = this;
        log.info("Initializing MainController");
        EventBusManager.subscribe(EditSessionEvent.class, this::onEditSession);
        EventBusManager.subscribe(com.jgl.bovinishell.core.event.OpenNewSessionDialogEvent.class, this::onOpenNewSessionDialog);
        EventBusManager.subscribe(com.jgl.bovinishell.core.event.LicenseActivatedEvent.class, this::onLicenseActivated);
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
        toolWindowManager.registerToolWindow(new com.jgl.bovinishell.ui.SftpToolWindowFactory());
        toolWindowManager.registerToolWindow(new com.jgl.bovinishell.ui.AiChatSidebarToolWindowFactory());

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


        if (!com.jgl.bovinishell.utils.LicenseManager.isActivated()) {
            javafx.application.Platform.runLater(() -> {
                this.lockUI();
            });
        }


    }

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

    public void closeFolderIfEmpty(String folderName) {
    }

    public void openSession(SessionConfig config) {
        terminalAreaController.openTerminalTab(config);
    }
    
    public TerminalAreaController getTerminalAreaController() {
        return terminalAreaController;
    }

    public static MainController getInstance() {
        return instance;
    }

    public TopBarController getTopBarController() {
        return topBarController;
    }

    public FolderTabBarController getFolderTabBarController() {
        return folderTabBarController;
    }

    // 使用 ToolWindowManager 切换面板
    public void toggleCommandEditorVisibility(boolean visible) {
        // 将作为 ToolWindow "commandEditor" 来实现
    }

    public void toggleNotificationPanel() {
        if (toolWindowManager.isVisible("Notification")) {
            toolWindowManager.hideToolWindow("Notification");
        } else {
            toolWindowManager.hideToolWindow("SystemInfo");
            toolWindowManager.showToolWindow("Notification");
        }
    }

    public void toggleSystemInfoPanel() {
        if (toolWindowManager.isVisible("SystemInfo")) {
            toolWindowManager.hideToolWindow("SystemInfo");
        } else {
            toolWindowManager.hideToolWindow("Notification");
            toolWindowManager.showToolWindow("SystemInfo");
        }
    }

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
    public void onOpenNewSessionDialog(com.jgl.bovinishell.core.event.OpenNewSessionDialogEvent event) {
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
