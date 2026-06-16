package com.jgl.fxshell.controller;

import com.jgl.fxshell.config.AppConstants;
import javafx.fxml.FXML;
import javafx.fxml.FXMLLoader;
import javafx.scene.Scene;
import javafx.scene.control.Alert;
import javafx.scene.layout.BorderPane;
import javafx.stage.Modality;
import javafx.stage.Stage;
import javafx.stage.Window;

import java.io.IOException;
import java.util.ResourceBundle;

public class MoreMenuController {

    private static final ResourceBundle BUNDLE = ResourceBundle.getBundle(AppConstants.RESOURCE_BUNDLE_NAME);
    private Runnable onSettingsClosedCallback;
    private Window ownerWindow;

    public void setOnSettingsClosedCallback(Runnable callback) {
        this.onSettingsClosedCallback = callback;
    }

    public void setOwnerWindow(Window ownerWindow) {
        this.ownerWindow = ownerWindow;
    }

    @FXML
    public void onUpdateClick() {
        Alert alert = new Alert(Alert.AlertType.INFORMATION);
        alert.setTitle(BUNDLE.getString("more.menu.update.check.title"));
        alert.setHeaderText(null);
        alert.setContentText(BUNDLE.getString("more.menu.update.check.content"));
        alert.showAndWait();
    }

    @FXML
    public void onSettingsClick() {
        openSettingsDialog("System Settings");
    }

    @FXML
    public void onPluginsClick() {
        openSettingsDialog("Plugins");
    }

    @FXML
    public void onThemeClick() {
        openSettingsDialog("Appearance");
    }

    @FXML
    public void onKeymapClick() {
        openSettingsDialog("Editor");
    }

    private void openSettingsDialog(String targetMenu) {
        try {
            FXMLLoader loader = new FXMLLoader(getClass().getResource("/fxml/settings-dialog.fxml"));
            loader.setResources(BUNDLE);
            BorderPane page = loader.load();
            
            Stage dialogStage = new Stage();
            dialogStage.setTitle(BUNDLE.getString("index.settings.title"));
            dialogStage.initModality(Modality.WINDOW_MODAL);
            if (ownerWindow != null) {
                dialogStage.initOwner(ownerWindow);
            }
            
            Scene scene = new Scene(page);
            dialogStage.setScene(scene);
            
            SettingsDialogController controller = loader.getController();
            controller.init();
            if (targetMenu != null) {
                controller.selectMenu(targetMenu);
            }
            
            dialogStage.showAndWait();
            
            if (onSettingsClosedCallback != null) {
                onSettingsClosedCallback.run();
            }
        } catch (IOException e) {
            e.printStackTrace();
        }
    }
}
