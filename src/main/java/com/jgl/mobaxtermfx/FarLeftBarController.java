package com.jgl.mobaxtermfx;

import javafx.fxml.FXML;
import javafx.scene.layout.VBox;
import javafx.scene.control.Button;
import javafx.geometry.Pos;
import java.util.List;
import java.util.Set;
import java.util.HashSet;
import com.jgl.mobaxtermfx.config.SessionConfig;
import com.jgl.mobaxtermfx.config.SessionManager;

public class FarLeftBarController {
    @FXML private VBox folderContainer;
    private MainController mainController;

    public void init(MainController mainController) {
        this.mainController = mainController;
    }

    public void loadFolders() {
        folderContainer.getChildren().clear();
        
        com.jgl.mobaxtermfx.config.AppConfig appConfig = com.jgl.mobaxtermfx.config.AppConfigManager.loadConfig();
        Set<String> folders = new HashSet<>(appConfig.getFolders());
        
        for (String folder : folders) {
            Button btn = new Button("📁\n" + folder);
            btn.setPrefWidth(40);
            btn.setWrapText(true);
            btn.setAlignment(Pos.CENTER);
            btn.setStyle("-fx-font-size: 10px;");
            btn.setOnAction(e -> {
                mainController.switchFolder(folder);
                mainController.getExplorerPanelController().showSessionsView();
            });
            folderContainer.getChildren().add(btn);
        }
    }
}
