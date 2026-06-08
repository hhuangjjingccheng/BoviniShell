package com.jgl.mobaxtermfx;

import javafx.fxml.FXML;
import javafx.scene.control.*;
import javafx.scene.layout.GridPane;
import javafx.scene.layout.VBox;
import javafx.geometry.Insets;
import javafx.geometry.Pos;
import javafx.event.Event;
import javafx.scene.Scene;
import javafx.stage.Stage;
import javafx.fxml.FXMLLoader;

import java.util.List;
import java.util.Optional;
import java.util.ResourceBundle;
import java.util.Locale;

import com.jgl.mobaxtermfx.config.AppConfig;
import com.jgl.mobaxtermfx.config.AppConfigManager;

public class FarLeftBarController {
    private static final ResourceBundle BUNDLE = ResourceBundle.getBundle("messages");
    private MainController mainController;

    public void init(MainController mainController) {
        this.mainController = mainController;
    }

    public void loadFolders() {
        // Obsolete method, kept empty or removed.
        // Left empty just in case MainController calls it.
    }

    @FXML
    protected void showSessionExplorer() {
        if (mainController != null && mainController.getExplorerPanelController() != null) {
            mainController.getExplorerPanelController().showSessionsView();
        }
    }

    @FXML
    protected void onSettingsClick() {
        Dialog<String> dialog = new Dialog<>();
        dialog.setTitle(BUNDLE.getString("index.settings.title"));
        dialog.setHeaderText(BUNDLE.getString("index.settings.header"));

        ButtonType saveButtonType = new ButtonType(BUNDLE.getString("index.settings.btn.save"), ButtonBar.ButtonData.OK_DONE);
        dialog.getDialogPane().getButtonTypes().addAll(saveButtonType, ButtonType.CANCEL);

        GridPane grid = new GridPane();
        grid.setHgap(10);
        grid.setVgap(10);
        grid.setPadding(new Insets(20, 150, 10, 10));

        String zhLang = BUNDLE.getString("index.settings.lang.zh");
        String enLang = BUNDLE.getString("index.settings.lang.en");

        ComboBox<String> langComboBox = new ComboBox<>();
        langComboBox.getItems().addAll(zhLang, enLang);
        
        AppConfig config = AppConfigManager.loadConfig();
        if ("en_US".equals(config.getLanguage()) || "en".equals(config.getLanguage())) {
            langComboBox.getSelectionModel().select(enLang);
        } else {
            langComboBox.getSelectionModel().select(zhLang);
        }

        grid.add(new Label(BUNDLE.getString("index.settings.label.language")), 0, 0);
        grid.add(langComboBox, 1, 0);

        dialog.getDialogPane().setContent(grid);

        dialog.setResultConverter(dialogButton -> {
            if (dialogButton == saveButtonType) {
                return langComboBox.getValue();
            }
            return null;
        });

        Optional<String> result = dialog.showAndWait();
        result.ifPresent(lang -> {
            String newLang = lang.contains("English") || lang.equals(enLang) ? "en_US" : "zh_CN";
            if (!newLang.equals(config.getLanguage())) {
                config.setLanguage(newLang);
                AppConfigManager.saveConfig(config);
                
                Alert alert = new Alert(Alert.AlertType.CONFIRMATION);
                alert.setTitle(BUNDLE.getString("index.settings.title"));
                alert.setHeaderText(null);
                alert.setContentText(BUNDLE.getString("index.settings.msg.restart"));
                
                ButtonType restartNowBtn = new ButtonType(BUNDLE.getString("index.settings.btn.restart_now"), ButtonBar.ButtonData.OK_DONE);
                ButtonType laterBtn = new ButtonType(BUNDLE.getString("index.settings.btn.later"), ButtonBar.ButtonData.CANCEL_CLOSE);
                alert.getButtonTypes().setAll(restartNowBtn, laterBtn);
                
                Optional<ButtonType> alertResult = alert.showAndWait();
                if (alertResult.isPresent() && alertResult.get() == restartNowBtn) {
                    if ("en_US".equals(newLang) || "en".equals(newLang)) {
                        Locale.setDefault(new Locale("en", "US"));
                    } else {
                        Locale.setDefault(new Locale("zh", "CN"));
                    }
                    ResourceBundle.clearCache();
                    
                    try {
                        // close all terminals
                        TabPane terminalTabPane = mainController.getTerminalAreaController().getTerminalTabPane();
                        for (Tab t : terminalTabPane.getTabs()) {
                            Event.fireEvent(t, new Event(Tab.CLOSED_EVENT));
                        }
                        terminalTabPane.getTabs().clear();
                        
                        FXMLLoader fxmlLoader = new FXMLLoader(MobaxtermFXApplication.class.getResource("main-layout.fxml"));
                        fxmlLoader.setResources(ResourceBundle.getBundle("messages"));
                        Scene scene = new Scene(fxmlLoader.load(), 800, 600);
                        scene.getStylesheets().add(MobaxtermFXApplication.class.getResource("/styles.css").toExternalForm());
                        
                        Stage stage = (Stage) dialog.getDialogPane().getScene().getWindow();
                        stage.setScene(scene);
                    } catch (Exception ex) {
                        ex.printStackTrace();
                    }
                }
            }
        });
    }
}
