package com.jgl.mobaxtermfx;

import javafx.fxml.FXML;
import javafx.scene.layout.VBox;
import javafx.scene.control.Label;
import javafx.scene.control.TreeView;
import javafx.scene.control.TreeItem;
import java.util.List;
import com.jgl.mobaxtermfx.config.SessionConfig;
import com.jgl.mobaxtermfx.config.SessionManager;
import com.jgl.mobaxtermfx.ssh.SftpBrowserWidget;
import com.jgl.mobaxtermfx.ssh.SshService;

public class ExplorerPanelController {
    @FXML private VBox sessionsView;
    @FXML private VBox sftpView;
    @FXML private TreeView<SessionConfig> sessionTreeView;
    @FXML private Label folderLabel;
    @FXML private VBox sftpContainer;
    
    private MainController mainController;

    public void init(MainController mainController) {
        this.mainController = mainController;
        
        sessionTreeView.setOnMouseClicked(event -> {
            if (event.getClickCount() == 2) {
                TreeItem<SessionConfig> selectedItem = sessionTreeView.getSelectionModel().getSelectedItem();
                if (selectedItem != null && selectedItem != sessionTreeView.getRoot()) {
                    mainController.openSession(selectedItem.getValue());
                }
            }
        });
    }

    public void loadFolder(String folderName) {
        String displayFolderName = "default".equals(folderName) ? 
            java.util.ResourceBundle.getBundle("messages").getString("index.folder.default") : folderName;
        folderLabel.setText("Folder: " + displayFolderName);
        
        SessionConfig rootConfig = new SessionConfig();
        rootConfig.setName(displayFolderName);
        TreeItem<SessionConfig> rootItem = new TreeItem<>(rootConfig);
        rootItem.setExpanded(true);
        sessionTreeView.setRoot(rootItem);
        
        List<SessionConfig> sessions = SessionManager.loadSessions();
        for (SessionConfig session : sessions) {
            String f = session.getFolderName() != null ? session.getFolderName() : "default";
            if (f.equals(folderName)) {
                rootItem.getChildren().add(new TreeItem<>(session));
            }
        }
    }
    
    public void showSessionsView() {
        sessionsView.setVisible(true);
        sftpView.setVisible(false);
    }
    
    public void showSftpView() {
        sessionsView.setVisible(false);
        sftpView.setVisible(true);
    }
    
    public void mountSftp(SftpBrowserWidget sftpWidget) {
        sftpContainer.getChildren().clear();
        sftpContainer.getChildren().add(sftpWidget);
    }
}
