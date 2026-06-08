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
import java.util.ResourceBundle;

import com.jgl.mobaxtermfx.MainController;
import com.jgl.mobaxtermfx.config.AppConfig;
import com.jgl.mobaxtermfx.config.AppConfigManager;
import com.jgl.mobaxtermfx.config.KeyConfig;

import com.jgl.mobaxtermfx.config.AppConstants;

/**
 * 密钥管理对话框 (Key Manager Dialog)。
 * 负责展示已导入的 SSH 密钥列表，提供导入、移除、复制公钥以及生成新密钥等功能。
 */
public class KeyManagerDialog {
    private static final ResourceBundle BUNDLE = ResourceBundle.getBundle(AppConstants.RESOURCE_BUNDLE_NAME);

    /**
     * 显示密钥管理主对话框。
     * @param mainController 主界面控制器
     */
    public static void show(MainController mainController) {
        Dialog<Void> dialog = new Dialog<>();
        dialog.setTitle(BUNDLE.getString("keymanager.title"));
        dialog.setHeaderText(BUNDLE.getString("keymanager.header"));

        ButtonType closeButtonType = new ButtonType(BUNDLE.getString("keymanager.btn.close"), ButtonBar.ButtonData.CANCEL_CLOSE);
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
        pubKeyArea.setPromptText(BUNDLE.getString("keymanager.prompt.public_key"));

        Runnable refreshList = () -> {
            List<KeyConfig> keys = AppConfigManager.loadConfig().getImportedKeys();
            keyListView.setItems(FXCollections.observableArrayList(keys));
        };
        
        // 监听选中项变化，动态显示公钥内容
        keyListView.getSelectionModel().selectedItemProperty().addListener((obs, oldVal, newVal) -> {
            if (newVal != null) {
                pubKeyArea.setText(KeyManagerService.getPublicKeyContent(new File(newVal.getPath())));
            } else {
                pubKeyArea.setText("");
            }
        });

        refreshList.run();

        Button copyPubBtn = new Button(BUNDLE.getString("keymanager.btn.copy_pub"));
        copyPubBtn.setOnAction(e -> {
            if (!pubKeyArea.getText().isEmpty() && !pubKeyArea.getText().startsWith("Public key file not found")) {
                Clipboard clipboard = Clipboard.getSystemClipboard();
                ClipboardContent clipboardContent = new ClipboardContent();
                clipboardContent.putString(pubKeyArea.getText());
                clipboard.setContent(clipboardContent);
                
                Alert alert = new Alert(Alert.AlertType.INFORMATION, BUNDLE.getString("keymanager.msg.copied"));
                alert.showAndWait();
            }
        });

        Button importBtn = new Button(BUNDLE.getString("keymanager.btn.import"));
        importBtn.setOnAction(e -> {
            FileChooser fileChooser = new FileChooser();
            fileChooser.setTitle(BUNDLE.getString("keymanager.dialog.import.title"));
            Window window = dialog.getDialogPane().getScene().getWindow();
            File file = fileChooser.showOpenDialog(window);
            
            if (file != null) {
                TextInputDialog nameDialog = new TextInputDialog(file.getName());
                nameDialog.setTitle(BUNDLE.getString("keymanager.dialog.name.title"));
                nameDialog.setHeaderText(BUNDLE.getString("keymanager.dialog.name.header"));
                nameDialog.setContentText(BUNDLE.getString("keymanager.dialog.name.prompt"));
                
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

        Button removeBtn = new Button(BUNDLE.getString("keymanager.btn.remove"));
        removeBtn.setOnAction(e -> {
            KeyConfig selected = keyListView.getSelectionModel().getSelectedItem();
            if (selected != null) {
                AppConfig config = AppConfigManager.loadConfig();
                config.getImportedKeys().removeIf(k -> k.getPath().equals(selected.getPath()));
                AppConfigManager.saveConfig(config);
                refreshList.run();
            }
        });

        Button generateBtn = new Button(BUNDLE.getString("keymanager.btn.generate"));
        generateBtn.setOnAction(e -> showGenerateDialog(refreshList));
        
        HBox btnBox = new HBox(10);
        btnBox.getChildren().addAll(importBtn, generateBtn, copyPubBtn, removeBtn);

        content.getChildren().addAll(new Label(BUNDLE.getString("keymanager.list.imported")), keyListView, new Label(BUNDLE.getString("keymanager.list.public_key")), pubKeyArea, btnBox);

        dialog.getDialogPane().setContent(content);
        dialog.showAndWait();
    }

    /**
     * 显示“生成新密钥”子对话框。
     * 支持 Ed25519 和 RSA 算法，并在成功后回调刷新父列表。
     * @param onSuccess 成功生成后的回调函数
     */
    private static void showGenerateDialog(Runnable onSuccess) {
        Dialog<Void> dialog = new Dialog<>();
        dialog.setTitle(BUNDLE.getString("keymanager.dialog.generate.title"));
        dialog.setHeaderText(BUNDLE.getString("keymanager.dialog.generate.header"));

        ButtonType generateBtnType = new ButtonType(BUNDLE.getString("keymanager.dialog.generate.btn"), ButtonBar.ButtonData.OK_DONE);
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

        grid.add(new Label(BUNDLE.getString("keymanager.dialog.generate.algo")), 0, 0);
        grid.add(algoBox, 1, 0);
        grid.add(new Label(BUNDLE.getString("keymanager.dialog.generate.filename")), 0, 1);
        grid.add(filenameField, 1, 1);
        grid.add(new Label(BUNDLE.getString("keymanager.dialog.generate.comment")), 0, 2);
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
                
                Alert alert = new Alert(Alert.AlertType.INFORMATION, BUNDLE.getString("keymanager.msg.gen_success"));
                alert.showAndWait();
                onSuccess.run();
                
            } catch (Exception ex) {
                event.consume(); // Prevent dialog from closing
                Alert alert = new Alert(Alert.AlertType.ERROR, BUNDLE.getString("keymanager.msg.gen_failed") + ex.getMessage());
                alert.showAndWait();
            }
        });

        dialog.showAndWait();
    }
}
