package com.jgl.mobaxtermfx.plugin.keymanager;

import javafx.geometry.Insets;
import javafx.scene.control.*;
import javafx.scene.layout.GridPane;
import javafx.scene.layout.HBox;
import javafx.scene.layout.VBox;
import javafx.scene.input.Clipboard;
import javafx.scene.input.ClipboardContent;
import javafx.collections.FXCollections;
import javafx.stage.FileChooser;
import javafx.stage.Window;

import java.io.File;
import java.util.List;
import java.util.Optional;

import com.jgl.mobaxtermfx.MainController;
import com.jgl.mobaxtermfx.config.AppConfig;
import com.jgl.mobaxtermfx.config.AppConfigManager;
import com.jgl.mobaxtermfx.config.KeyConfig;

public class KeyManagerDialog {

    public static void show(MainController mainController) {
        Dialog<Void> dialog = new Dialog<>();
        dialog.setTitle("SSH Key Manager");
        dialog.setHeaderText("Manage your imported SSH keys");

        ButtonType closeButtonType = new ButtonType("Close", ButtonBar.ButtonData.CANCEL_CLOSE);
        dialog.getDialogPane().getButtonTypes().add(closeButtonType);

        VBox content = new VBox(10);
        content.setPadding(new Insets(10));
        content.setPrefWidth(550);

        ListView<KeyConfig> keyListView = new ListView<>();
        keyListView.setPrefHeight(200);
        // Custom cell factory to show Name and Path clearly
        keyListView.setCellFactory(param -> new ListCell<KeyConfig>() {
            @Override
            protected void updateItem(KeyConfig item, boolean empty) {
                super.updateItem(item, empty);
                if (empty || item == null) {
                    setText(null);
                } else {
                    setText(item.getName() + " (" + item.getPath() + ")");
                }
            }
        });
        
        TextArea pubKeyArea = new TextArea();
        pubKeyArea.setEditable(false);
        pubKeyArea.setWrapText(true);
        pubKeyArea.setPrefRowCount(4);
        pubKeyArea.setPromptText("Select a key to view its public key...");

        Runnable refreshList = () -> {
            List<KeyConfig> keys = AppConfigManager.loadConfig().getImportedKeys();
            keyListView.setItems(FXCollections.observableArrayList(keys));
        };
        
        keyListView.getSelectionModel().selectedItemProperty().addListener((obs, oldVal, newVal) -> {
            if (newVal != null) {
                pubKeyArea.setText(KeyManagerService.getPublicKeyContent(new File(newVal.getPath())));
            } else {
                pubKeyArea.setText("");
            }
        });

        refreshList.run();

        Button copyPubBtn = new Button("Copy Public Key");
        copyPubBtn.setOnAction(e -> {
            if (!pubKeyArea.getText().isEmpty() && !pubKeyArea.getText().startsWith("Public key file not found")) {
                Clipboard clipboard = Clipboard.getSystemClipboard();
                ClipboardContent clipboardContent = new ClipboardContent();
                clipboardContent.putString(pubKeyArea.getText());
                clipboard.setContent(clipboardContent);
                
                Alert alert = new Alert(Alert.AlertType.INFORMATION, "Public key copied to clipboard!");
                alert.showAndWait();
            }
        });

        Button importBtn = new Button("Import Key");
        importBtn.setOnAction(e -> {
            FileChooser fileChooser = new FileChooser();
            fileChooser.setTitle("Select Private Key");
            Window window = dialog.getDialogPane().getScene().getWindow();
            File file = fileChooser.showOpenDialog(window);
            
            if (file != null) {
                TextInputDialog nameDialog = new TextInputDialog(file.getName());
                nameDialog.setTitle("Key Name");
                nameDialog.setHeaderText("Enter a name for this imported key");
                nameDialog.setContentText("Name:");
                
                nameDialog.showAndWait().ifPresent(name -> {
                    if (!name.trim().isEmpty()) {
                        AppConfig config = AppConfigManager.loadConfig();
                        config.getImportedKeys().add(new KeyConfig(name.trim(), file.getAbsolutePath()));
                        AppConfigManager.saveConfig(config);
                        refreshList.run();
                    }
                });
            }
        });

        Button removeBtn = new Button("Remove Key");
        removeBtn.setOnAction(e -> {
            KeyConfig selected = keyListView.getSelectionModel().getSelectedItem();
            if (selected != null) {
                AppConfig config = AppConfigManager.loadConfig();
                config.getImportedKeys().removeIf(k -> k.getPath().equals(selected.getPath()));
                AppConfigManager.saveConfig(config);
                refreshList.run();
            }
        });

        Button generateBtn = new Button("Generate New Key");
        generateBtn.setOnAction(e -> showGenerateDialog(refreshList));
        
        HBox btnBox = new HBox(10);
        btnBox.getChildren().addAll(importBtn, generateBtn, copyPubBtn, removeBtn);

        content.getChildren().addAll(new Label("Imported Keys:"), keyListView, new Label("Public Key (*.pub):"), pubKeyArea, btnBox);

        dialog.getDialogPane().setContent(content);
        dialog.showAndWait();
    }

    private static void showGenerateDialog(Runnable onSuccess) {
        Dialog<Void> dialog = new Dialog<>();
        dialog.setTitle("Generate New SSH Key");
        dialog.setHeaderText("Create a new SSH key pair");

        ButtonType generateBtnType = new ButtonType("Generate", ButtonBar.ButtonData.OK_DONE);
        dialog.getDialogPane().getButtonTypes().addAll(generateBtnType, ButtonType.CANCEL);

        GridPane grid = new GridPane();
        grid.setHgap(10);
        grid.setVgap(10);
        grid.setPadding(new Insets(20, 50, 10, 10));

        TextField filenameField = new TextField("id_ed25519_custom");
        TextField commentField = new TextField("user@machine");
        ComboBox<String> algoBox = new ComboBox<>();
        algoBox.getItems().addAll("Ed25519", "RSA");
        algoBox.getSelectionModel().select("Ed25519");

        grid.add(new Label("Algorithm:"), 0, 0);
        grid.add(algoBox, 1, 0);
        grid.add(new Label("Filename:"), 0, 1);
        grid.add(filenameField, 1, 1);
        grid.add(new Label("Comment:"), 0, 2);
        grid.add(commentField, 1, 2);

        dialog.getDialogPane().setContent(grid);

        Button generateBtn = (Button) dialog.getDialogPane().lookupButton(generateBtnType);
        generateBtn.addEventFilter(javafx.event.ActionEvent.ACTION, event -> {
            try {
                String algo = algoBox.getValue();
                String filename = filenameField.getText().trim();
                String comment = commentField.getText().trim();
                
                if (filename.isEmpty()) {
                    throw new Exception("Filename cannot be empty.");
                }

                if ("Ed25519".equals(algo)) {
                    KeyManagerService.generateEd25519Key(comment, filename);
                } else {
                    KeyManagerService.generateRSAKey(comment, filename);
                }
                
                // Add to imported keys
                AppConfig appConfig = AppConfigManager.loadConfig();
                String sshDir = System.getProperty("user.home") + File.separator + ".ssh";
                appConfig.getImportedKeys().add(new KeyConfig(filename, new File(sshDir, filename).getAbsolutePath()));
                AppConfigManager.saveConfig(appConfig);
                
                Alert alert = new Alert(Alert.AlertType.INFORMATION, "Key generated successfully!");
                alert.showAndWait();
                onSuccess.run();
                
            } catch (Exception ex) {
                event.consume(); // Prevent dialog from closing
                Alert alert = new Alert(Alert.AlertType.ERROR, "Failed to generate key: " + ex.getMessage());
                alert.showAndWait();
            }
        });

        dialog.showAndWait();
    }
}
