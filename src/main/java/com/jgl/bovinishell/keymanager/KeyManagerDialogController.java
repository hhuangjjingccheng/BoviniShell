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
    @FXML private TableColumn<KeyConfig, String> keyCol;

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
        selectCol.setCellFactory(column -> {
            TableCell<KeyConfig, Boolean> cell = CheckBoxTableCell.forTableColumn(column).call(column);
            cell.getStyleClass().add("select-col-cell");
            return cell;
        });

        nameCol.setCellValueFactory(data -> new SimpleStringProperty(data.getValue().getKeyName()));
        pathCol.setCellValueFactory(data -> new SimpleStringProperty(data.getValue().getKeyPath()));
        if (keyCol != null) {
            keyCol.setCellValueFactory(data -> {
                String k = data.getValue().getKey();
                if (k != null) {
                    k = k.replaceAll("\\r?\\n", " ");
                }
                return new SimpleStringProperty(k != null ? k : "");
            });
        }

        items = FXCollections.observableArrayList(param -> new Observable[]{param.selectedProperty()});
        keyTableView.setItems(items);

        keyTableView.setRowFactory(tv -> {
            TableRow<KeyConfig> row = new TableRow<>();
            row.setOnMouseClicked(event -> {
                if (!row.isEmpty() && event.getButton() == javafx.scene.input.MouseButton.PRIMARY) {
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

        // 监听选中项变化，动态显示私钥字符内容
        keyTableView.getSelectionModel().selectedItemProperty().addListener((obs, oldVal, newVal) -> {
            if (newVal != null) {
                String keyStr = newVal.getKey();
                if (keyStr != null && (keyStr.startsWith("/") || keyStr.startsWith("C:\\")) && new File(keyStr).exists()) {
                    pubKeyArea.setText(KeyManagerService.getPublicKeyContent(new File(keyStr)));
                } else {
                    pubKeyArea.setText(keyStr != null ? keyStr : "");
                }
            } else {
                pubKeyArea.setText("");
            }
        });

        // 配置搜索栏：根据用户输入过滤密钥列表 (IP 或 密钥字符)
        searchBox.setOnSearch(query -> {
            List<KeyConfig> allKeys = KeyManager.loadKeys();
            if (query == null || query.trim().isEmpty()) {
                items.setAll(allKeys);
            } else {
                String q = query.trim().toLowerCase();
                items.setAll(allKeys.stream()
                        .filter(k -> (k.getIp() != null && k.getIp().toLowerCase().contains(q))
                                  || (k.getKey() != null && k.getKey().toLowerCase().contains(q)))
                        .collect(Collectors.toList()));
            }
        });

        // 搜索取消时，重置列表展示所有密钥
        searchBox.setOnCancel(() -> {
            items.setAll(KeyManager.loadKeys());
        });

        // 复制公钥/私钥逻辑：将当前文本框内容复制到系统剪贴板
        copyPubBtn.setOnAction(e -> {
            if (!pubKeyArea.getText().isEmpty()) {
                Clipboard clipboard = Clipboard.getSystemClipboard();
                ClipboardContent clipboardContent = new ClipboardContent();
                clipboardContent.putString(pubKeyArea.getText());
                clipboard.setContent(clipboardContent);

                Alert alert = new Alert(Alert.AlertType.INFORMATION, bundle != null ? bundle.getString("keymanager.msg.copied") : "复制成功");
                com.jgl.bovinishell.utils.ThemeUtils.applyCurrentTheme(alert);
                alert.showAndWait();
            }
        });

        // 添加密钥逻辑：弹出本地私钥文件选择器，读取文件字符并存储
        importBtn.setOnAction(e -> {
            FileChooser fileChooser = new FileChooser();
            fileChooser.setTitle(bundle != null ? bundle.getString("keymanager.dialog.import.title") : "添加密钥文件");
            File file = fileChooser.showOpenDialog(importBtn.getScene().getWindow());

            if (file != null) {
                TextInputDialog nameDialog = new TextInputDialog(file.getName());
                com.jgl.bovinishell.utils.ThemeUtils.applyCurrentTheme(nameDialog);
                nameDialog.setTitle(bundle != null ? bundle.getString("keymanager.dialog.name.title") : "输入服务器 IP");
                nameDialog.setHeaderText("请输入该密钥对应的服务器 IP 或别名：");
                nameDialog.setContentText("服务器 IP / 别名:");

                nameDialog.showAndWait().ifPresent(ipStr -> {
                    if (!ipStr.trim().isEmpty()) {
                        try {
                            String keyContent = java.nio.file.Files.readString(file.toPath(), StandardCharsets.UTF_8);
                            List<KeyConfig> keys = KeyManager.loadKeys();
                            keys.add(new KeyConfig(ipStr.trim(), file.getAbsolutePath(), keyContent.trim()));
                            KeyManager.saveKeys(keys);
                            refreshList();
                        } catch (Exception ex) {
                            Alert alert = new Alert(Alert.AlertType.ERROR, "读取私钥文件失败：" + ex.getMessage());
                            com.jgl.bovinishell.utils.ThemeUtils.applyCurrentTheme(alert);
                            alert.showAndWait();
                        }
                    }
                });
            }
        });

        // 仅当列表中有选中的项时，才允许点击移除按钮
        removeBtn.disableProperty().bind(Bindings.createBooleanBinding(
                () -> items.stream().noneMatch(k -> k.selectedProperty().get()),
                items
        ));

        // 移除密钥逻辑：过滤出所有选中的项，从保存数据中剔除
        removeBtn.setOnAction(e -> {
            List<KeyConfig> toRemove = items.stream()
                    .filter(k -> k.selectedProperty().get())
                    .collect(Collectors.toList());
            if (!toRemove.isEmpty()) {
                List<KeyConfig> keys = KeyManager.loadKeys();
                for (KeyConfig k : toRemove) {
                    keys.removeIf(imported -> (imported.getIp() != null && imported.getIp().equals(k.getIp()))
                            || (imported.getKey() != null && imported.getKey().equals(k.getKey())));
                }
                KeyManager.saveKeys(keys);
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
            try {
                nameCol.setText("密钥名称");
            } catch (Exception e) {}
            try {
                pathCol.setText("密钥路径");
            } catch (Exception ignored) {}
            try {
                if (keyCol != null) keyCol.setText("密钥");
            } catch (Exception ignored) {}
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
     * 从 key_management.json 导入密钥配置 (支持 ip 和 key 结构)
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

            JsonArray array = null;
            if (element != null && element.isJsonArray()) {
                array = element.getAsJsonArray();
            } else if (element != null && element.isJsonObject()) {
                JsonObject obj = element.getAsJsonObject();
                if (obj.has("importedKeys") && obj.get("importedKeys").isJsonArray()) {
                    array = obj.getAsJsonArray("importedKeys");
                } else if (obj.has("keys") && obj.get("keys").isJsonArray()) {
                    array = obj.getAsJsonArray("keys");
                }
            }

            if (array != null) {
                for (JsonElement item : array) {
                    if (item.isJsonObject()) {
                        JsonObject obj = item.getAsJsonObject();
                        String keyName = null;
                        String keyPath = null;
                        String keyContent = null;

                        if (obj.has("keyName")) keyName = obj.get("keyName").getAsString();
                        else if (obj.has("name")) keyName = obj.get("name").getAsString();

                        if (obj.has("keyPath")) keyPath = obj.get("keyPath").getAsString();
                        else if (obj.has("path")) keyPath = obj.get("path").getAsString();

                        if (obj.has("key")) keyContent = obj.get("key").getAsString();

                        if (keyName != null && keyContent != null) {
                            importedKeys.add(new KeyConfig(keyName, keyPath, keyContent));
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
                        .anyMatch(ck -> (ck.getKeyName() != null && ck.getKeyName().equalsIgnoreCase(ik.getKeyName()))
                                || (ck.getKey() != null && !ck.getKey().isEmpty() && ck.getKey().equals(ik.getKey())));
                if (!exists) {
                    currentKeys.add(ik);
                    importedCount++;
                } else {
                    currentKeys.stream()
                            .filter(ck -> ck.getKeyName() != null && ck.getKeyName().equalsIgnoreCase(ik.getKeyName()))
                            .findFirst()
                            .ifPresent(ck -> {
                                if (ik.getKeyPath() != null && !ik.getKeyPath().trim().isEmpty()) {
                                    ck.setKeyPath(ik.getKeyPath());
                                }
                                if (ik.getKey() != null && !ik.getKey().trim().isEmpty()) {
                                    ck.setKey(ik.getKey());
                                }
                            });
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
     * 导出密钥配置到 key_management.json 格式 (导出 ip 和 key)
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
            Gson gson = new GsonBuilder().setPrettyPrinting().disableHtmlEscaping().create();
            List<Map<String, String>> exportList = new ArrayList<>();
            for (KeyConfig kc : keysToExport) {
                Map<String, String> map = new LinkedHashMap<>();
                map.put("keyName", kc.getKeyName());
                map.put("keyPath", kc.getKeyPath());
                map.put("key", kc.getKey());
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
     * 刷新表格数据列表。
     */
    private void refreshList() {
        List<KeyConfig> keys = KeyManager.loadKeys();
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
        com.jgl.bovinishell.utils.ThemeUtils.applyCurrentTheme(dialog);
        if (dialogStage != null) {
            dialog.initOwner(dialogStage);
        }
        dialog.setTitle(bundle != null ? bundle.getString("keymanager.dialog.generate.title") : "生成新密钥");
        dialog.setHeaderText(bundle != null ? bundle.getString("keymanager.dialog.generate.header") : "生成新的 SSH 密钥对");

        ButtonType generateBtnType = new ButtonType(bundle != null ? bundle.getString("keymanager.dialog.generate.btn") : "生成", ButtonBar.ButtonData.OK_DONE);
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

        grid.add(new Label(bundle != null ? bundle.getString("keymanager.dialog.generate.algo") : "算法:"), 0, 0);
        grid.add(algoBox, 1, 0);
        grid.add(new Label(bundle != null ? bundle.getString("keymanager.dialog.generate.filename") : "服务器 IP / 名称:"), 0, 1);
        grid.add(filenameField, 1, 1);
        grid.add(new Label(bundle != null ? bundle.getString("keymanager.dialog.generate.comment") : "注释:"), 0, 2);
        grid.add(commentField, 1, 2);

        dialog.getDialogPane().setContent(grid);

        Button genBtn = (Button) dialog.getDialogPane().lookupButton(generateBtnType);
        genBtn.addEventFilter(ActionEvent.ACTION, event -> {
            try {
                String algo = algoBox.getValue();
                String filename = filenameField.getText().trim();
                String comment = commentField.getText().trim();

                if (filename.isEmpty()) {
                    throw new Exception("IP / 名称不能为空。");
                }

                if ("Ed25519".equals(algo)) {
                    KeyManagerService.generateEd25519Key(comment, filename);
                } else {
                    KeyManagerService.generateRSAKey(comment, filename);
                }

                String sshDir = com.jgl.bovinishell.config.AppConstants.SSH_CONFIG_DIR;
                File privFile = new File(sshDir, filename);
                String keyContent = java.nio.file.Files.readString(privFile.toPath(), StandardCharsets.UTF_8);

                List<KeyConfig> keys = KeyManager.loadKeys();
                keys.add(new KeyConfig(filename, privFile.getAbsolutePath(), keyContent));
                KeyManager.saveKeys(keys);

                Alert alert = new Alert(Alert.AlertType.INFORMATION, bundle != null ? bundle.getString("keymanager.msg.gen_success") : "密钥生成成功");
                com.jgl.bovinishell.utils.ThemeUtils.applyCurrentTheme(alert);
                alert.showAndWait();

                refreshList();
            } catch (Exception ex) {
                event.consume();
                Alert alert = new Alert(Alert.AlertType.ERROR, (bundle != null ? bundle.getString("keymanager.msg.gen_failed") : "生成失败：") + ex.getMessage());
                com.jgl.bovinishell.utils.ThemeUtils.applyCurrentTheme(alert);
                alert.showAndWait();
            }
        });

        dialog.showAndWait();
    }
}
