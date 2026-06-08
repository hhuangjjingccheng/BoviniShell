package com.jgl.mobaxtermfx.plugin.keymanager;

import javafx.geometry.Insets;
import javafx.scene.control.*;
import javafx.scene.layout.GridPane;
import javafx.scene.layout.HBox;
import javafx.scene.layout.VBox;
import javafx.scene.input.Clipboard;
import javafx.scene.input.ClipboardContent;
import javafx.collections.FXCollections;

import java.io.File;
import java.util.List;
import java.util.Optional;

import com.jgl.mobaxtermfx.MainController;

public class KeyManagerDialog {

    public static void show(MainController mainController) {
        Dialog<Void> dialog = new Dialog<>();
        dialog.setTitle("SSH Key Manager");
        dialog.setHeaderText("Manage your local SSH keys (~/.ssh)");

        ButtonType closeButtonType = new ButtonType("Close", ButtonBar.ButtonData.CANCEL_CLOSE);
        dialog.getDialogPane().getButtonTypes().add(closeButtonType);

        VBox content = new VBox(10);
        content.setPadding(new Insets(10));
        content.setPrefWidth(500);

        ListView<File> keyListView = new ListView<>();
        keyListView.setPrefHeight(200);
        
        TextArea pubKeyArea = new TextArea();
        pubKeyArea.setEditable(false);
        pubKeyArea.setWrapText(true);
        pubKeyArea.setPrefRowCount(4);
        pubKeyArea.setPromptText("Select a key to view its public key...");

        Runnable refreshList = () -> {
            List<File> keys = KeyManagerService.listPrivateKeys();
            keyListView.setItems(FXCollections.observableArrayList(keys));
        };
        
        keyListView.getSelectionModel().selectedItemProperty().addListener((obs, oldVal, newVal) -> {
            if (newVal != null) {
                pubKeyArea.setText(KeyManagerService.getPublicKeyContent(newVal));
            } else {
                pubKeyArea.setText("");
            }
        });

        refreshList.run();

        Button copyPubBtn = new Button("Copy Public Key");
        copyPubBtn.setOnAction(e -> {
            if (!pubKeyArea.getText().isEmpty()) {
                Clipboard clipboard = Clipboard.getSystemClipboard();
                ClipboardContent clipboardContent = new ClipboardContent();
                clipboardContent.putString(pubKeyArea.getText());
                clipboard.setContent(clipboardContent);
                
                Alert alert = new Alert(Alert.AlertType.INFORMATION, "Public key copied to clipboard!");
                alert.showAndWait();
            }
        });

        HBox btnBox = new HBox(10);
        Button generateBtn = new Button("Generate New Key");
        generateBtn.setOnAction(e -> showGenerateDialog(refreshList));
        
        btnBox.getChildren().addAll(generateBtn, copyPubBtn);

        content.getChildren().addAll(new Label("Local Keys:"), keyListView, new Label("Public Key:"), pubKeyArea, btnBox);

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
