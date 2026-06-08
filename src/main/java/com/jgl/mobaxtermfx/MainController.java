package com.jgl.mobaxtermfx;

import javafx.fxml.FXML;

public class MainController {
    @FXML private TopBarController topBarController;
    @FXML private FarLeftBarController farLeftBarController;
    @FXML private ExplorerPanelController explorerPanelController;
    @FXML private TerminalAreaController terminalAreaController;
    @FXML private FarRightBarController farRightBarController;
    @FXML private javafx.scene.control.SplitPane mainSplitPane;

    @FXML
    public void initialize() {
        if (topBarController != null) topBarController.init(this);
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
        explorerPanelController.loadFolder("default");
    }

    public void switchFolder(String folderName) {
        explorerPanelController.loadFolder(folderName);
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
}
