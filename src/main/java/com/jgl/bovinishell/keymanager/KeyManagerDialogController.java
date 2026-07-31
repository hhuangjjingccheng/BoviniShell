package com.jgl.bovinishell.keymanager;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.jgl.bovinishell.components.ExpandableSearchBox;
import com.jgl.bovinishell.config.AppConfig;
import com.jgl.bovinishell.config.AppConfigManager;
import com.jgl.bovinishell.config.KeyConfig;
import com.jgl.bovinishell.config.KeyManager;
import javafx.beans.Observable;
import javafx.beans.binding.Bindings;
import javafx.beans.property.SimpleStringProperty;
import javafx.collections.FXCollections;
import javafx.collections.ListChangeListener;
import javafx.collections.ObservableList;
import javafx.event.ActionEvent;
import javafx.fxml.FXML;
import javafx.geometry.Insets;
import javafx.scene.control.*;
import javafx.scene.control.cell.CheckBoxTableCell;
import javafx.scene.input.Clipboard;
import javafx.scene.input.ClipboardContent;
import javafx.scene.layout.GridPane;
import javafx.stage.FileChooser;

import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.InputStreamReader;
import java.io.OutputStreamWriter;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.ResourceBundle;
import java.util.stream.Collectors;

/**
 * 密钥管理对话框对应的 Controller。
 * 负责渲染和控制基于 FXML 的界面交互。
 */
public class KeyManagerDialogController {

    @FXML private Button importKeyConfigBtn;
    @FXML private Button exportKeyConfigBtn;
    @FXML private ExpandableSearchBox searchBox;

    @FXML private TableView<KeyConfig> keyTableView;
    @FXML private TableColumn<KeyConfig, Boolean> selectCol;
    @FXML private TableColumn<KeyConfig, String> nameCol;
    @FXML private TableColumn<KeyConfig, String> pathCol;

    @FXML private Label publicKeyLabel;
    @FXML private TextArea pubKeyArea;

    @FXML private Button importBtn;
    @FXML private Button generateBtn;
    @FXML private Button copyPubBtn;
    @FXML private Button removeBtn;
    @FXML private Button closeBtn;

    private javafx.stage.Stage dialogStage;

    public void setDialogStage(javafx.stage.Stage dialogStage) {
        this.dialogStage = dialogStage;
    }

    @FXML
    private void handleClose(ActionEvent event) {
        if (dialogStage != null) {
            dialogStage.close();
        }
    }

    /**
     * 表示 bundle 的字段。
     */
    private ResourceBundle bundle;
    /**
     * 表示 items 的字段。
     */
    private ObservableList<KeyConfig> items;

    /**
     * 初始化操作。FXML 加载完毕后自动调用。
     */
    public void initialize() {
        keyTableView.getSelectionModel().setSelectionMode(SelectionMode.MULTIPLE);

        CheckBox selectAllCheckBox = new CheckBox();
        selectCol.setGraphic(selectAllCheckBox);
        
        selectAllCheckBox.setOnAction(e -> {
            boolean selected = selectAllCheckBox.isSelected();
            for (KeyConfig item : items) {
                item.selectedProperty().set(selected);
            }
        });

        selectCol.setCellValueFactory(data -> data.getValue().selectedProperty());
        selectCol.setCellFactory(CheckBoxTableCell.forTableColumn(selectCol));

        nameCol.setCellValueFactory(data -> new SimpleStringProperty(data.getValue().getName()));
        pathCol.setCellValueFactory(data -> new SimpleStringProperty(data.getValue().getPath()));

        items = FXCollections.observableArrayList(param -> new Observable[]{param.selectedProperty()});
        keyTableView.setItems(items);

        keyTableView.setRowFactory(tv -> {
            TableRow<KeyConfig> row = new TableRow<>();
            row.setOnMouseClicked(event -> {
                if (!row.isEmpty() && event.getButton() == javafx.scene.input.MouseButton.PRIMARY) {
                    // Check if the click was directly on the CheckBox to avoid double-toggling
                    javafx.scene.Node target = (javafx.scene.Node) event.getTarget();
                    boolean clickedOnCheckBox = false;
                    while (target != null && target != row) {
                        if (target instanceof CheckBox) {
                            clickedOnCheckBox = true;
                            break;
                        }
                        target = target.getParent();
                    }
                    if (!clickedOnCheckBox) {
                        KeyConfig item = row.getItem();
                        item.selectedProperty().set(!item.selectedProperty().get());
                    }
                }
            });
            return row;
        });

        items.addListener((ListChangeListener.Change<? extends KeyConfig> c) -> {
            if (items.isEmpty()) {
                selectAllCheckBox.setSelected(false);
                selectAllCheckBox.setIndeterminate(false);
                return;
            }
            int selectedCount = 0;
            for (KeyConfig item : items) {
                if (item.selectedProperty().get()) selectedCount++;
            }
            if (selectedCount == 0) {
                selectAllCheckBox.setSelected(false);
                selectAllCheckBox.setIndeterminate(false);
            } else if (selectedCount == items.size()) {
                selectAllCheckBox.setSelected(true);
                selectAllCheckBox.setIndeterminate(false);
            } else {
                selectAllCheckBox.setIndeterminate(true);
            }
        });

        // 监听选中项变化，动态显示公钥内容
        keyTableView.getSelectionModel().selectedItemProperty().addListener((obs, oldVal, newVal) -> {
            if (newVal != null) {
                pubKeyArea.setText(KeyManagerService.getPublicKeyContent(new File(newVal.getPath())));
            } else {
                pubKeyArea.setText("");
            }
        });

        // 配置搜索栏：根据用户输入过滤密钥列表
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

        // 搜索取消时，重置列表展示所有密钥
        searchBox.setOnCancel(() -> {
            List<KeyConfig> allKeys = AppConfigManager.loadConfig().getImportedKeys();
            items.setAll(allKeys);
        });

        // 复制公钥逻辑：将当前文本框内容复制到系统剪贴板
        copyPubBtn.setOnAction(e -> {
            if (!pubKeyArea.getText().isEmpty() && !pubKeyArea.getText().startsWith("Public key file not found")) {
                Clipboard clipboard = Clipboard.getSystemClipboard();
                ClipboardContent clipboardContent = new ClipboardContent();
                clipboardContent.putString(pubKeyArea.getText());
                clipboard.setContent(clipboardContent);

                Alert alert = new Alert(Alert.AlertType.INFORMATION, bundle.getString("keymanager.msg.copied"));
                com.jgl.bovinishell.utils.ThemeUtils.applyCurrentTheme(alert);
                alert.showAndWait();
            }
        });

        // 导入密钥逻辑：弹出文件选择器，然后询问自定义名称，最后保存到配置中
        importBtn.setOnAction(e -> {
            FileChooser fileChooser = new FileChooser();
            fileChooser.setTitle(bundle.getString("keymanager.dialog.import.title"));
            File file = fileChooser.showOpenDialog(importBtn.getScene().getWindow());

            if (file != null) {
                TextInputDialog nameDialog = new TextInputDialog(file.getName());
                com.jgl.bovinishell.utils.ThemeUtils.applyCurrentTheme(nameDialog);
                nameDialog.setTitle(bundle.getString("keymanager.dialog.name.title"));
                nameDialog.setHeaderText(bundle.getString("keymanager.dialog.name.header"));
                nameDialog.setContentText(bundle.getString("keymanager.dialog.name.prompt"));

                nameDialog.showAndWait().ifPresent(name -> {
                    if (!name.trim().isEmpty()) {
                        AppConfig config = AppConfigManager.loadConfig();
                        config.getImportedKeys().add(new KeyConfig(name.trim(), file.getAbsolutePath()));
                        AppConfigManager.saveConfig(config);
                        refreshList();
                    }
                });
            }
        });

        // 仅当列表中有选中的项时，才允许点击移除按钮
        removeBtn.disableProperty().bind(Bindings.createBooleanBinding(
                () -> items.stream().noneMatch(k -> k.selectedProperty().get()),
                items
        ));

        // 移除密钥逻辑：过滤出所有选中的项，从全局配置中将其剔除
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
                refreshList();
                pubKeyArea.setText("");
            }
        });

        // 生成新密钥按钮，打开生成对话框
        generateBtn.setOnAction(e -> showGenerateDialog());
    }

    /**
     * 设置基础环境，加载多语言配置。
     * @param bundle 国际化资源
     */
    public void setEnvironment(ResourceBundle bundle) {
        this.bundle = bundle;

        if (bundle != null) {
            if (importKeyConfigBtn != null) {
                try {
                    importKeyConfigBtn.setText(bundle.getString("keymanager.btn.import"));
                } catch (Exception e) {
                    importKeyConfigBtn.setText("导入密钥");
                }
            }
            if (exportKeyConfigBtn != null) {
                try {
                    exportKeyConfigBtn.setText(bundle.getString("keymanager.btn.export"));
                } catch (Exception e) {
                    exportKeyConfigBtn.setText("导出密钥");
                }
            }
            nameCol.setText(bundle.getString("keymanager.col.name"));
            pathCol.setText(bundle.getString("keymanager.col.path"));
            publicKeyLabel.setText(bundle.getString("keymanager.list.public_key"));
            pubKeyArea.setPromptText(bundle.getString("keymanager.prompt.public_key"));
            importBtn.setText(bundle.getString("keymanager.btn.add"));
            generateBtn.setText(bundle.getString("keymanager.btn.generate"));
            copyPubBtn.setText(bundle.getString("keymanager.btn.copy_pub"));
            removeBtn.setText(bundle.getString("keymanager.btn.remove"));
        }

        refreshList();
    }

    /**
     * 从 key_management.json (或用户选择的 JSON 文件) 导入密钥配置
     */
    @FXML
    private void handleImportKeyConfig() {
        FileChooser fileChooser = new FileChooser();
        fileChooser.setTitle("选择要导入的 JSON 密钥文件");
        fileChooser.setInitialFileName("key_management.json");
        fileChooser.getExtensionFilters().add(new FileChooser.ExtensionFilter("JSON 文件 (*.json)", "*.json"));

        File file = fileChooser.showOpenDialog(dialogStage != null ? dialogStage : (importKeyConfigBtn != null ? importKeyConfigBtn.getScene().getWindow() : null));
        if (file == null || !file.exists()) {
            return;
        }

        try (InputStreamReader reader = new InputStreamReader(new FileInputStream(file), StandardCharsets.UTF_8)) {
            JsonElement element = JsonParser.parseReader(reader);
            List<KeyConfig> importedKeys = new ArrayList<>();
            Gson gson = new GsonBuilder().create();

            if (element != null && element.isJsonArray()) {
                JsonArray array = element.getAsJsonArray();
                for (JsonElement item : array) {
                    KeyConfig kc = gson.fromJson(item, KeyConfig.class);
                    if (kc != null && kc.getPath() != null) {
                        importedKeys.add(kc);
                    }
                }
            } else if (element != null && element.isJsonObject()) {
                JsonObject obj = element.getAsJsonObject();
                JsonArray array = null;
                if (obj.has("importedKeys") && obj.get("importedKeys").isJsonArray()) {
                    array = obj.getAsJsonArray("importedKeys");
                } else if (obj.has("keys") && obj.get("keys").isJsonArray()) {
                    array = obj.getAsJsonArray("keys");
                }
                if (array != null) {
                    for (JsonElement item : array) {
                        KeyConfig kc = gson.fromJson(item, KeyConfig.class);
                        if (kc != null && kc.getPath() != null) {
                            importedKeys.add(kc);
                        }
                    }
                }
            }

            if (importedKeys.isEmpty()) {
                Alert alert = new Alert(Alert.AlertType.WARNING, "未能在选中的 JSON 文件中读取到有效的密钥配置。", ButtonType.OK);
                com.jgl.bovinishell.utils.ThemeUtils.applyCurrentTheme(alert);
                if (dialogStage != null) alert.initOwner(dialogStage);
                alert.showAndWait();
                return;
            }

            List<KeyConfig> currentKeys = KeyManager.loadKeys();
            int importedCount = 0;
            for (KeyConfig ik : importedKeys) {
                boolean exists = currentKeys.stream()
                        .anyMatch(ck -> ck.getPath() != null && ck.getPath().equals(ik.getPath()));
                if (!exists) {
                    currentKeys.add(new KeyConfig(ik.getName(), ik.getPath()));
                    importedCount++;
                }
            }

            KeyManager.saveKeys(currentKeys);
            refreshList();

            Alert alert = new Alert(Alert.AlertType.INFORMATION);
            com.jgl.bovinishell.utils.ThemeUtils.applyCurrentTheme(alert);
            alert.setTitle("导入密钥成功");
            alert.setHeaderText("导入密钥配置文件成功！");
            alert.setContentText("文件名称：" + file.getName() + "\n成功合并导入 " + importedCount + " 个密钥配置。");
            if (dialogStage != null) alert.initOwner(dialogStage);
            alert.showAndWait();

        } catch (Exception ex) {
            Alert alert = new Alert(Alert.AlertType.ERROR, "导入密钥文件失败：" + ex.getMessage(), ButtonType.OK);
            com.jgl.bovinishell.utils.ThemeUtils.applyCurrentTheme(alert);
            if (dialogStage != null) alert.initOwner(dialogStage);
            alert.showAndWait();
        }
    }

    /**
     * 导出密钥配置到 key_management.json 格式的 JSON 文件
     */
    @FXML
    private void handleExportKeyConfig() {
        List<KeyConfig> keysToExport = items != null ? items.stream()
                .filter(k -> k.selectedProperty().get())
                .collect(Collectors.toList()) : new ArrayList<>();

        if (keysToExport.isEmpty()) {
            keysToExport = KeyManager.loadKeys();
        }

        if (keysToExport.isEmpty()) {
            Alert alert = new Alert(Alert.AlertType.INFORMATION, "暂无可导出的密钥配置。", ButtonType.OK);
            com.jgl.bovinishell.utils.ThemeUtils.applyCurrentTheme(alert);
            if (dialogStage != null) alert.initOwner(dialogStage);
            alert.showAndWait();
            return;
        }

        FileChooser fileChooser = new FileChooser();
        fileChooser.setTitle("保存导出的密钥配置文件");
        fileChooser.setInitialFileName("key_management.json");
        fileChooser.getExtensionFilters().add(new FileChooser.ExtensionFilter("JSON 文件 (*.json)", "*.json"));

        File targetFile = fileChooser.showSaveDialog(dialogStage != null ? dialogStage : (exportKeyConfigBtn != null ? exportKeyConfigBtn.getScene().getWindow() : null));
        if (targetFile == null) {
            return;
        }

        try (OutputStreamWriter writer = new OutputStreamWriter(new FileOutputStream(targetFile), StandardCharsets.UTF_8)) {
            Gson gson = new GsonBuilder().setPrettyPrinting().create();
            List<Map<String, String>> exportList = new ArrayList<>();
            for (KeyConfig kc : keysToExport) {
                Map<String, String> map = new LinkedHashMap<>();
                map.put("name", kc.getName());
                map.put("path", kc.getPath());
                exportList.add(map);
            }
            gson.toJson(exportList, writer);

            Alert alert = new Alert(Alert.AlertType.INFORMATION);
            com.jgl.bovinishell.utils.ThemeUtils.applyCurrentTheme(alert);
            alert.setTitle("导出密钥成功");
            alert.setHeaderText("导出密钥配置文件成功！");
            alert.setContentText("文件名称：" + targetFile.getName() + "\n保存路径：" + targetFile.getAbsolutePath() + "\n共计导出 " + exportList.size() + " 个密钥配置。");
            if (dialogStage != null) alert.initOwner(dialogStage);
            alert.showAndWait();

        } catch (Exception ex) {
            Alert alert = new Alert(Alert.AlertType.ERROR, "导出密钥文件失败：" + ex.getMessage(), ButtonType.OK);
            com.jgl.bovinishell.utils.ThemeUtils.applyCurrentTheme(alert);
            if (dialogStage != null) alert.initOwner(dialogStage);
            alert.showAndWait();
        }
    }

    /**
     * 执行 refreshList 相关的操作逻辑。*/
    private void refreshList() {
        List<KeyConfig> keys = AppConfigManager.loadConfig().getImportedKeys();
        for (KeyConfig key : keys) {
            key.selectedProperty().set(false);
        }
        items.setAll(keys);
    }

    /**
     * 显示“生成新密钥”子对话框。
     */
    private void showGenerateDialog() {
        Dialog<Void> dialog = new Dialog<>();
        dialog.setTitle(bundle.getString("keymanager.dialog.generate.title"));
        dialog.setHeaderText(bundle.getString("keymanager.dialog.generate.header"));

        ButtonType generateBtnType = new ButtonType(bundle.getString("keymanager.dialog.generate.btn"), ButtonBar.ButtonData.OK_DONE);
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

        grid.add(new Label(bundle.getString("keymanager.dialog.generate.algo")), 0, 0);
        grid.add(algoBox, 1, 0);
        grid.add(new Label(bundle.getString("keymanager.dialog.generate.filename")), 0, 1);
        grid.add(filenameField, 1, 1);
        grid.add(new Label(bundle.getString("keymanager.dialog.generate.comment")), 0, 2);
        grid.add(commentField, 1, 2);

        dialog.getDialogPane().setContent(grid);

        Button genBtn = (Button) dialog.getDialogPane().lookupButton(generateBtnType);
        genBtn.addEventFilter(ActionEvent.ACTION, event -> {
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

                AppConfig config = AppConfigManager.loadConfig();
                String sshDir = com.jgl.bovinishell.config.AppConstants.SSH_CONFIG_DIR;
                config.getImportedKeys().add(new KeyConfig(filename, new File(sshDir, filename).getAbsolutePath()));
                AppConfigManager.saveConfig(config);

                Alert alert = new Alert(Alert.AlertType.INFORMATION, bundle.getString("keymanager.msg.gen_success"));
                com.jgl.bovinishell.utils.ThemeUtils.applyCurrentTheme(alert);
                alert.showAndWait();

                refreshList();
            } catch (Exception ex) {
                event.consume();
                Alert alert = new Alert(Alert.AlertType.ERROR, bundle.getString("keymanager.msg.gen_failed") + ex.getMessage());
                com.jgl.bovinishell.utils.ThemeUtils.applyCurrentTheme(alert);
                alert.showAndWait();
            }
        });

        dialog.showAndWait();
    }
}
