package com.jgl.fxshell.controller;
import com.jgl.fxshell.core.EventBusManager;
import com.jgl.fxshell.ui.ToolWindowManager;
import com.jgl.fxshell.core.event.FolderSwitchedEvent;


import com.jgl.fxshell.config.AppConfig;
import com.jgl.fxshell.config.AppConfigManager;
import com.jgl.fxshell.config.AppConstants;
import com.jgl.fxshell.config.SessionConfig;
import com.jgl.fxshell.core.AppContext;
import com.jgl.fxshell.ui.*;
import javafx.fxml.FXML;
import javafx.scene.Node;
import javafx.scene.control.ScrollPane;
import javafx.scene.control.SplitPane;
import javafx.scene.control.ToggleGroup;
import javafx.scene.layout.HBox;
import javafx.scene.layout.StackPane;
import javafx.scene.layout.VBox;

import java.util.ArrayList;
import java.util.List;

public class MainController {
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
    
    // Anchors for ToolWindowManager
    @FXML private StackPane leftAnchor;
    @FXML private StackPane rightAnchor;
    @FXML private StackPane bottomAnchor;

    @FXML private SplitPane verticalSplitPane;
    @FXML private SplitPane horizontalSplitPane;
    @FXML private SplitPane mainSplitPane;

    private ToggleGroup sidebarToggleGroup;
    private ToolWindowManager toolWindowManager;

    public ToggleGroup getSidebarToggleGroup() {
        return sidebarToggleGroup;
    }

    @FXML
    public void initialize() {
        sidebarToggleGroup = new ToggleGroup();
        
        // Initialize ToolWindowManager from AppContext
        toolWindowManager = AppContext.getService(ToolWindowManager.class);
        toolWindowManager.setAnchors(leftAnchor, mainSplitPane, 
                                     rightAnchor, horizontalSplitPane, 
                                     bottomAnchor, verticalSplitPane);
        
        // Remove hidden anchors from SplitPane to fix JavaFX quirk where managed=false doesn't hide the divider
        horizontalSplitPane.getItems().remove(rightAnchor);
        verticalSplitPane.getItems().remove(bottomAnchor);
        
        // Register core tool windows
        toolWindowManager.registerToolWindow(new ExplorerToolWindowFactory());
        toolWindowManager.registerToolWindow(new NotificationToolWindowFactory());
        toolWindowManager.registerToolWindow(new SystemInfoToolWindowFactory());
        toolWindowManager.registerToolWindow(new CommandEditorToolWindowFactory());

        if (topBarController != null) topBarController.init(this);
        if (folderTabBarController != null) folderTabBarController.init(this);
        if (farLeftBarController != null) farLeftBarController.init(this);
        if (terminalAreaController != null) terminalAreaController.init(this);
        if (farRightBarController != null) farRightBarController.init(this);

        // Show default tool windows
        toolWindowManager.showToolWindow("Explorer");

        if (terminalAreaController != null) {
            terminalAreaController.showWelcome();
        }

        if (mainSplitPane != null && !mainSplitPane.getItems().isEmpty()) {
            SplitPane.setResizableWithParent(mainSplitPane.getItems().getFirst(), false);
        }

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
    }

    public void refreshData() {
        if (topBarController != null) {
            topBarController.updateProjectDropdown(AppConstants.DEFAULT_FOLDER);
        }
        if (folderTabBarController != null) {
            folderTabBarController.updateTabs(AppConstants.DEFAULT_FOLDER);
        }
        EventBusManager.post(new FolderSwitchedEvent(AppConstants.DEFAULT_FOLDER));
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

    public TopBarController getTopBarController() {
        return topBarController;
    }

    public FolderTabBarController getFolderTabBarController() {
        return folderTabBarController;
    }

    // Toggle panels using ToolWindowManager
    public void toggleCommandEditorVisibility(boolean visible) {
        // To be implemented as ToolWindow "commandEditor"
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
}
