package com.jgl.mobaxtermfx;

import javafx.fxml.FXML;

public class MainController {
    @FXML private TopBarController topBarController;
    @FXML private FolderTabBarController folderTabBarController;
    @FXML private FarLeftBarController farLeftBarController;
    @FXML private ExplorerPanelController explorerPanelController;
    @FXML private TerminalAreaController terminalAreaController;
    @FXML private FarRightBarController farRightBarController;
    @FXML private javafx.scene.control.SplitPane mainSplitPane;

    @FXML
    public void initialize() {
        if (topBarController != null) topBarController.init(this);
        if (folderTabBarController != null) folderTabBarController.init(this);
        if (farLeftBarController != null) farLeftBarController.init(this);
        if (explorerPanelController != null) explorerPanelController.init(this);
        if (terminalAreaController != null) terminalAreaController.init(this);
        if (farRightBarController != null) farRightBarController.init(this);
        
        // Prevent the left explorer panel from taking up extra space when maximizing window
        if (mainSplitPane != null && !mainSplitPane.getItems().isEmpty()) {
            javafx.scene.control.SplitPane.setResizableWithParent(mainSplitPane.getItems().get(0), false);
        }

        refreshData();
    }

    public void refreshData() {
        if (topBarController != null) {
            topBarController.updateProjectDropdown("default");
        }
        if (folderTabBarController != null) {
            folderTabBarController.updateTabs("default");
        }
        explorerPanelController.loadFolder("default");
    }

    public void switchFolder(String folderName) {
        explorerPanelController.loadFolder(folderName);
        if (folderTabBarController != null) {
            folderTabBarController.updateTabs(folderName);
        }
        if (terminalAreaController != null) {
            terminalAreaController.switchFolder(folderName);
        }
    }

    public void closeFolderIfEmpty(String folderName) {
        if (folderTabBarController != null) {
            folderTabBarController.removeActiveFolder(folderName);
            
            // If the folder we are closing is the one we are currently viewing, fallback
            java.util.Set<String> activeFolders = folderTabBarController.getActiveFolders();
            if (!activeFolders.isEmpty()) {
                // Switch to the first available active folder
                switchFolder(activeFolders.iterator().next());
            } else {
                // No more active folders, switch back to 'default' just to show the empty tree
                switchFolder("default");
            }
        }
    }

    public void openSession(com.jgl.mobaxtermfx.config.SessionConfig config) {
        terminalAreaController.openTerminalTab(config);
        explorerPanelController.showSftpView();
    }
    
    public ExplorerPanelController getExplorerPanelController() {
        return explorerPanelController;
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
}
