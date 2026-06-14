package com.jgl.mobaxtermfx.plugin.keymanager;
import javafx.scene.control.SelectionMode;
import javafx.event.ActionEvent;
import javafx.scene.control.cell.CheckBoxTableCell;
import javafx.collections.ObservableList;
import javafx.scene.layout.Priority;
import javafx.scene.layout.Region;
import javafx.beans.Observable;
import javafx.geometry.Pos;
import javafx.beans.property.SimpleStringProperty;
import java.util.stream.Collectors;
import javafx.beans.binding.Bindings;


import com.jgl.mobaxtermfx.components.ExpandableSearchBox;

import com.jgl.mobaxtermfx.config.AppConfig;
import com.jgl.mobaxtermfx.config.AppConfigManager;
import com.jgl.mobaxtermfx.config.AppConstants;
import com.jgl.mobaxtermfx.config.KeyConfig;
import com.jgl.mobaxtermfx.controller.MainController;
import javafx.collections.FXCollections;
import javafx.geometry.Insets;
import javafx.scene.control.*;
import javafx.scene.input.Clipboard;
import javafx.scene.input.ClipboardContent;
import javafx.scene.layout.GridPane;
import javafx.scene.layout.HBox;
import javafx.scene.layout.VBox;
import javafx.stage.FileChooser;
import javafx.stage.Window;

import java.io.File;
import java.util.List;
import java.util.ResourceBundle;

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

        ButtonType closeButtonType = new ButtonType(BUNDLE.getString("keymanager.btn.close"), ButtonBar.ButtonData.CANCEL_CLOSE);
        dialog.getDialogPane().getButtonTypes().add(closeButtonType);

        VBox content = new VBox(10);
        content.setPadding(new Insets(10));
        content.setPrefWidth(550);

        TableView<KeyConfig> keyTableView = new TableView<>();
        keyTableView.setPrefHeight(200);
        keyTableView.setColumnResizePolicy(TableView.CONSTRAINED_RESIZE_POLICY);
        keyTableView.setEditable(true);
        keyTableView.getSelectionModel().setSelectionMode(SelectionMode.MULTIPLE);

        TableColumn<KeyConfig, Boolean> selectCol = new TableColumn<>("");
        selectCol.setPrefWidth(40);
        selectCol.setCellValueFactory(data -> data.getValue().selectedProperty());
        selectCol.setCellFactory(CheckBoxTableCell.forTableColumn(selectCol));
        selectCol.setSortable(false);

        TableColumn<KeyConfig, String> nameCol = new TableColumn<>(BUNDLE.getString("keymanager.col.name"));
        nameCol.setCellValueFactory(data -> new SimpleStringProperty(data.getValue().getName()));
        nameCol.setPrefWidth(150);

        TableColumn<KeyConfig, String> pathCol = new TableColumn<>(BUNDLE.getString("keymanager.col.path"));
        pathCol.setCellValueFactory(data -> new SimpleStringProperty(data.getValue().getPath()));
        pathCol.setPrefWidth(350);

        keyTableView.getColumns().addAll(selectCol, nameCol, pathCol);
        
        TextArea pubKeyArea = new TextArea();
        pubKeyArea.setEditable(false);
        pubKeyArea.setWrapText(true);
        pubKeyArea.setPrefRowCount(4);
        pubKeyArea.setPromptText(BUNDLE.getString("keymanager.prompt.public_key"));

        ObservableList<KeyConfig> items = FXCollections.observableArrayList(
            param -> new Observable[]{param.selectedProperty()}
        );
        keyTableView.setItems(items);

        Runnable refreshList = () -> {
            List<KeyConfig> keys = AppConfigManager.loadConfig().getImportedKeys();
            // Reset selected property when refreshing
            for (KeyConfig key : keys) {
                key.selectedProperty().set(false);
            }
            items.setAll(keys);
        };
        
        // 监听选中项变化，动态显示公钥内容
        keyTableView.getSelectionModel().selectedItemProperty().addListener((obs, oldVal, newVal) -> {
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
        removeBtn.disableProperty().bind(Bindings.createBooleanBinding(
            () -> items.stream().noneMatch(k -> k.selectedProperty().get()),
            items
        ));
        removeBtn.setOnAction(e -> {
            List<KeyConfig> toRemove = items.stream()
                    .filter(k -> k.selectedProperty().get())
                    .collect(Collectors.toList());
            if (!toRemove.isEmpty()) {
                AppConfig config = AppConfigManager.loadConfig();
                for (KeyConfig k : toRemove) {
                    config.getImportedKeys().removeIf(imported -> imported.getPath().equals(k.getPath()));
                }
                AppConfigManager.saveConfig(config);
                refreshList.run();
                pubKeyArea.setText("");
            }
        });

        Button generateBtn = new Button(BUNDLE.getString("keymanager.btn.generate"));
        generateBtn.setOnAction(e -> showGenerateDialog(refreshList));
        
        HBox btnBox = new HBox(10);
        btnBox.getChildren().addAll(importBtn, generateBtn, copyPubBtn, removeBtn);

        Label importedLabel = new Label(BUNDLE.getString("keymanager.list.imported"));
        
        ExpandableSearchBox searchBox = new ExpandableSearchBox();
        searchBox.setPromptText("搜索名称...");
        searchBox.setOnSearch(query -> {
            List<KeyConfig> allKeys = AppConfigManager.loadConfig().getImportedKeys();
            if (query == null || query.trim().isEmpty()) {
                items.setAll(allKeys);
            } else {
                String q = query.trim().toLowerCase();
                items.setAll(allKeys.stream()
                    .filter(k -> k.getName() != null && k.getName().toLowerCase().contains(q))
                    .collect(Collectors.toList()));
            }
        });
        searchBox.setOnCancel(() -> {
            List<KeyConfig> allKeys = AppConfigManager.loadConfig().getImportedKeys();
            items.setAll(allKeys);
        });

        Region spacer = new Region();
        HBox.setHgrow(spacer, Priority.ALWAYS);

        HBox topBox = new HBox(importedLabel, spacer, searchBox);
        topBox.setAlignment(Pos.CENTER_LEFT);

        content.getChildren().addAll(topBox, keyTableView, new Label(BUNDLE.getString("keymanager.list.public_key")), pubKeyArea, btnBox);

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
        generateBtn.addEventFilter(ActionEvent.ACTION, event -> {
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
