package com.jgl.bovinishell.controller;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;


import com.jgl.bovinishell.config.AppConstants;
import javafx.fxml.FXML;
import javafx.fxml.FXMLLoader;
import javafx.scene.Scene;
import javafx.scene.control.Alert;
import javafx.scene.layout.BorderPane;
import javafx.stage.Modality;
import javafx.stage.Stage;
import javafx.stage.Window;

import java.io.IOException;
import com.jgl.bovinishell.utils.ThemeUtils;
import com.jgl.bovinishell.config.I18nKeys;
import com.jgl.bovinishell.utils.I18nUtils;

public class MoreMenuController {
    private static final Logger log = LoggerFactory.getLogger(MoreMenuController.class);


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
        com.jgl.bovinishell.utils.ThemeUtils.applyCurrentTheme(alert);
        alert.setTitle(I18nUtils.getString(I18nKeys.MORE_MENU_UPDATE_CHECK_TITLE));
        alert.setHeaderText(null);
        alert.setContentText(I18nUtils.getString(I18nKeys.MORE_MENU_UPDATE_CHECK_CONTENT));
        alert.showAndWait();
    }

    @FXML
    public void onSettingsClick() {
        openSettingsDialog(I18nUtils.getString(I18nKeys.SETTINGS_TREE_PLUGINS));
    }

    @FXML
    public void onPluginsClick() {
        openSettingsDialog(I18nUtils.getString(I18nKeys.SETTINGS_TREE_PLUGINS));
    }

    @FXML
    public void onThemeClick() {
        openSettingsDialog(I18nUtils.getString(I18nKeys.SETTINGS_TREE_APPEARANCE));
    }

    @FXML
    public void onKeymapClick() {
        openSettingsDialog(I18nUtils.getString(I18nKeys.SETTINGS_TREE_EDITOR));
    }

    private void openSettingsDialog(String targetMenu) {
        try {
            FXMLLoader loader = new FXMLLoader(getClass().getResource("/fxml/settings-dialog.fxml"));
            loader.setResources(I18nUtils.getBundle());
            BorderPane page = loader.load();
            
            Stage dialogStage = new Stage();
            dialogStage.setTitle(I18nUtils.getString(I18nKeys.INDEX_SETTINGS_TITLE));
            dialogStage.initModality(Modality.WINDOW_MODAL);
            if (ownerWindow != null) {
                dialogStage.initOwner(ownerWindow);
            }
            
            Scene scene = new Scene(page);
            ThemeUtils.applyCurrentTheme(scene);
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
            log.error("Exception occurred: ", e);
        }
    }
}
