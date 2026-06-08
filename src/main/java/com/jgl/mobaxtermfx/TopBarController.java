package com.jgl.mobaxtermfx;

import javafx.fxml.FXML;
import javafx.scene.control.*;
import javafx.scene.layout.GridPane;
import javafx.scene.layout.HBox;
import javafx.stage.FileChooser;
import javafx.stage.Window;
import javafx.geometry.Insets;
import javafx.event.Event;
import javafx.scene.Scene;
import javafx.stage.Stage;
import javafx.fxml.FXMLLoader;

import com.jgl.mobaxtermfx.config.AppConfig;
import com.jgl.mobaxtermfx.config.AppConfigManager;
import com.jgl.mobaxtermfx.config.SessionConfig;
import com.jgl.mobaxtermfx.config.SessionManager;

import java.io.File;
import java.util.List;
import java.util.Optional;
import java.util.ResourceBundle;
import java.util.Locale;

public class TopBarController {
    private static final ResourceBundle BUNDLE = ResourceBundle.getBundle("messages");
    private MainController mainController;

    public void init(MainController mainController) {
        this.mainController = mainController;
    }

    @FXML
    protected void onNewFolderClick() {
        TextInputDialog dialog = new TextInputDialog();
        dialog.setTitle("New Folder");
        dialog.setHeaderText("Create a new session folder");
        dialog.setContentText("Folder Name:");

        Optional<String> result = dialog.showAndWait();
        result.ifPresent(name -> {
            if (!name.trim().isEmpty()) {
                AppConfig config = AppConfigManager.loadConfig();
                if (!config.getFolders().contains(name.trim())) {
                    config.getFolders().add(name.trim());
                    AppConfigManager.saveConfig(config);
                    mainController.refreshData();
                }
            }
        });
    }

    @FXML
    protected void onNewSessionClick() {
        Dialog<SessionConfig> dialog = new Dialog<>();
        dialog.setTitle(BUNDLE.getString("index.dialog.title"));
        dialog.setHeaderText(BUNDLE.getString("index.dialog.header"));

        ButtonType connectButtonType = new ButtonType(BUNDLE.getString("index.dialog.btn.save"), ButtonBar.ButtonData.OK_DONE);
        dialog.getDialogPane().getButtonTypes().addAll(connectButtonType, ButtonType.CANCEL);

        GridPane grid = new GridPane();
        grid.setHgap(10);
        grid.setVgap(10);
        grid.setPadding(new Insets(20, 150, 10, 10));

        TextField nameField = new TextField();
        nameField.setPromptText(BUNDLE.getString("index.dialog.prompt.name"));
        TextField hostField = new TextField();
        hostField.setPromptText(BUNDLE.getString("index.dialog.prompt.host"));
        TextField portField = new TextField("22");
        TextField userField = new TextField();
        userField.setPromptText(BUNDLE.getString("index.dialog.prompt.username"));
        PasswordField passField = new PasswordField();
        passField.setPromptText(BUNDLE.getString("index.dialog.prompt.password"));

        TextField keyField = new TextField();
        keyField.setPromptText(BUNDLE.getString("index.dialog.prompt.private_key"));
        keyField.setEditable(false);
        Button browseBtn = new Button(BUNDLE.getString("index.dialog.btn.browse"));
        browseBtn.setOnAction(e -> {
            FileChooser fileChooser = new FileChooser();
            Window window = dialog.getDialogPane().getScene().getWindow();
            File file = fileChooser.showOpenDialog(window);
            if (file != null) {
                keyField.setText(file.getAbsolutePath());
            }
        });
        HBox keyBox = new HBox(5, keyField, browseBtn);
        
        ComboBox<String> folderBox = new ComboBox<>();
        AppConfig appConfig = AppConfigManager.loadConfig();
        folderBox.getItems().addAll(appConfig.getFolders());
        folderBox.getSelectionModel().select("default");

        grid.add(new Label("Folder:"), 0, 0);
        grid.add(folderBox, 1, 0);
        grid.add(new Label(BUNDLE.getString("index.dialog.label.session_name")), 0, 1);
        grid.add(nameField, 1, 1);
        grid.add(new Label(BUNDLE.getString("index.dialog.label.host")), 0, 2);
        grid.add(hostField, 1, 2);
        grid.add(new Label(BUNDLE.getString("index.dialog.label.port")), 0, 3);
        grid.add(portField, 1, 3);
        grid.add(new Label(BUNDLE.getString("index.dialog.label.username")), 0, 4);
        grid.add(userField, 1, 4);
        grid.add(new Label(BUNDLE.getString("index.dialog.label.password")), 0, 5);
        grid.add(passField, 1, 5);
        grid.add(new Label(BUNDLE.getString("index.dialog.label.private_key")), 0, 6);
        grid.add(keyBox, 1, 6);

        dialog.getDialogPane().setContent(grid);

        dialog.setResultConverter(dialogButton -> {
            if (dialogButton == connectButtonType) {
                SessionConfig config = new SessionConfig();
                config.setFolderName(folderBox.getValue());
                config.setName(nameField.getText());
                config.setHost(hostField.getText());
                try {
                    config.setPort(Integer.parseInt(portField.getText()));
                } catch (NumberFormatException e) {
                    config.setPort(22);
                }
                config.setUsername(userField.getText());
                config.setPassword(passField.getText());
                if (!keyField.getText().isEmpty()) {
                    config.setPrivateKeyPath(keyField.getText());
                }
                return config;
            }
            return null;
        });

        Optional<SessionConfig> result = dialog.showAndWait();
        result.ifPresent(sessionConfig -> {
            List<SessionConfig> sessions = SessionManager.loadSessions();
            sessions.add(sessionConfig);
            SessionManager.saveSessions(sessions);
            mainController.refreshData();
        });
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

        ComboBox<String> langComboBox = new ComboBox<>();
        langComboBox.getItems().addAll("中文 (zh_CN)", "English (en_US)");
        
        AppConfig config = AppConfigManager.loadConfig();
        if ("en_US".equals(config.getLanguage()) || "en".equals(config.getLanguage())) {
            langComboBox.getSelectionModel().select("English (en_US)");
        } else {
            langComboBox.getSelectionModel().select("中文 (zh_CN)");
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
            String newLang = lang.contains("English") ? "en_US" : "zh_CN";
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
