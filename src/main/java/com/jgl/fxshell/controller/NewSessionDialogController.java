package com.jgl.fxshell.controller;

import com.jgl.fxshell.config.*;
import com.jgl.fxshell.utils.SvgUtils;
import javafx.fxml.FXML;
import javafx.scene.control.*;
import javafx.stage.FileChooser;
import javafx.stage.Stage;
import javafx.stage.Window;

import java.io.File;
import java.util.ResourceBundle;

/**
 * 新建 SSH 会话弹窗控制器。
 * 负责渲染新建会话的 UI 界面，收集用户的连接信息并返回 SessionConfig 对象。
 */
public class NewSessionDialogController {

    @FXML private Label hostLabel;
    @FXML private Label nameLabel;
    @FXML private Label portLabel;
    @FXML private Label userLabel;
    @FXML private Label passLabel;
    @FXML private Label keyLabel;
    
    @FXML private Label hostRegionLabel;
    @FXML private Label authRegionLabel;
    @FXML private Label authMethodLabel;
    @FXML private RadioButton authTypePasswordBtn;
    @FXML private RadioButton authTypeKeyBtn;

    @FXML private ComboBox<String> folderBox;
    @FXML private Button newFolderBtn;
    @FXML private TextField newFolderField;
    @FXML private Button confirmNewFolderBtn;

    @FXML private TextField hostField;
    @FXML private TextField nameField;
    @FXML private TextField portField;
    @FXML private TextField userField;
    @FXML private PasswordField passField;
    @FXML private TextField passTextField;
    @FXML private Button togglePassBtn;

    @FXML private ComboBox<KeyConfig> keyDropdown;
    @FXML private TextField keyField;
    @FXML private Button browseBtn;

    @FXML private Button cancelBtn;
    @FXML private Button saveBtn;
    
    @FXML private Label testResultLabel;
    @FXML private Button testConnBtn;

    /**
     * 表示 dialogStage 的字段。
     */
    private Stage dialogStage;
    /**
     * 表示 result 的字段。
     */
    private SessionConfig result;
    /**
     * 表示 bundle 的字段。
     */
    private ResourceBundle bundle;
    /**
     * 表示 isNameManuallyModified 的字段。
     */
    private boolean isNameManuallyModified = false;
    
    /**
     * 当前正在编辑的会话ID，如果为新建，则为null。
     */
    private String editingSessionId = null;

    /**
     * FXML 加载后自动初始化的 UI 交互逻辑。
     */
    public void initialize() {
        // 自动同步主机名到会话名（仅当用户未手动修改过会话名时）
        nameField.setOnKeyTyped(e -> isNameManuallyModified = true);
        hostField.textProperty().addListener((obs, oldVal, newVal) -> {
            if (!isNameManuallyModified) {
                nameField.setText(newVal);
            }
        });

        // 认证方式单选逻辑
        ToggleGroup authTypeGroup = new ToggleGroup();
        authTypePasswordBtn.setToggleGroup(authTypeGroup);
        authTypeKeyBtn.setToggleGroup(authTypeGroup);
        
        authTypePasswordBtn.setSelected(true);
        
        passField.disableProperty().bind(authTypeKeyBtn.selectedProperty());
        passTextField.disableProperty().bind(authTypeKeyBtn.selectedProperty());
        
        // 密码可见性切换逻辑
        passTextField.managedProperty().bind(passTextField.visibleProperty());
        passField.managedProperty().bind(passField.visibleProperty());
        passTextField.textProperty().bindBidirectional(passField.textProperty());
        
        final boolean[] isPassVisible = {false};
        com.jgl.fxshell.ui.icon.SvgIconData eyeCloseIcon = com.jgl.fxshell.utils.SvgUtils.parseSvg("/icon/eye-close.svg");
        com.jgl.fxshell.ui.icon.SvgIconData eyeOpenIcon = com.jgl.fxshell.utils.SvgUtils.parseSvg("/icon/eye.svg");
        togglePassBtn.setGraphic(com.jgl.fxshell.utils.SvgUtils.createSvgIconNode(eyeCloseIcon, "#666666", 16.0));
        
        togglePassBtn.setOnAction(e -> {
            isPassVisible[0] = !isPassVisible[0];
            if (isPassVisible[0]) {
                passField.setVisible(false);
                passTextField.setVisible(true);
                togglePassBtn.setGraphic(com.jgl.fxshell.utils.SvgUtils.createSvgIconNode(eyeOpenIcon, "#666666", 16.0));
            } else {
                passTextField.setVisible(false);
                passField.setVisible(true);
                togglePassBtn.setGraphic(com.jgl.fxshell.utils.SvgUtils.createSvgIconNode(eyeCloseIcon, "#666666", 16.0));
            }
        });

        keyDropdown.disableProperty().bind(authTypePasswordBtn.selectedProperty());
        keyField.disableProperty().bind(authTypePasswordBtn.selectedProperty());
        browseBtn.disableProperty().bind(authTypePasswordBtn.selectedProperty());

        // 初始化新建文件夹按钮图标
        newFolderBtn.setGraphic(SvgUtils.createSvgIconNode(
                SvgUtils.parseSvg("/icon/add-rounded.svg"), "#666666", 14.0));
        
        // 初始化确认新建文件夹按钮图标
        confirmNewFolderBtn.setGraphic(SvgUtils.createSvgIconNode(
                SvgUtils.parseSvg("/icon/minus.svg"), "#666666", 14.0));

        // 绑定新建文件夹相关操作
        newFolderBtn.setOnAction(e -> {
            boolean isVisible = newFolderField.isVisible();
            newFolderField.setVisible(!isVisible);
            newFolderField.setManaged(!isVisible);
            confirmNewFolderBtn.setVisible(!isVisible);
            confirmNewFolderBtn.setManaged(!isVisible);
            if (!isVisible) {
                newFolderField.requestFocus();
            }
        });

        confirmNewFolderBtn.setOnAction(e -> {
            String newFolder = newFolderField.getText().trim();
            if (!newFolder.isEmpty() && !folderBox.getItems().contains(newFolder)) {
                folderBox.getItems().add(newFolder);
                folderBox.getSelectionModel().select(newFolder);

                AppConfig appConfigToUpdate = AppConfigManager.loadConfig();
                if (!appConfigToUpdate.getFolders().contains(newFolder)) {
                    appConfigToUpdate.getFolders().add(newFolder);
                    AppConfigManager.saveConfig(appConfigToUpdate);
                }
            }
            newFolderField.clear();
            newFolderField.setVisible(false);
            newFolderField.setManaged(false);
            confirmNewFolderBtn.setVisible(false);
            confirmNewFolderBtn.setManaged(false);
        });

        // 绑定回车确认事件
        newFolderField.setOnAction(e -> confirmNewFolderBtn.fire());

        // 绑定私钥下拉选择操作
        keyDropdown.setOnAction(e -> {
            KeyConfig selected = keyDropdown.getValue();
            if (selected != null) {
                keyField.setText(selected.getPath());
            }
        });

        // 绑定私钥浏览按钮操作
        browseBtn.setOnAction(e -> {
            FileChooser fileChooser = new FileChooser();
            Window window = dialogStage != null ? dialogStage : browseBtn.getScene().getWindow();
            File file = fileChooser.showOpenDialog(window);
            if (file != null) {
                keyField.setText(file.getAbsolutePath());
            }
        });
    }

    /**
     * 初始化弹窗数据，包括多语言和初始选中的文件夹。
     *
     * @param dialogStage 绑定的弹窗窗口实例
     * @param bundle 多语言资源包
     * @param defaultFolder 默认选中的目标文件夹
     */
    public void setDialogStage(Stage dialogStage, ResourceBundle bundle, String defaultFolder) {
        this.dialogStage = dialogStage;
        this.bundle = bundle;

        if (bundle != null) {
            dialogStage.setTitle(bundle.getString("index.dialog.title"));
            hostLabel.setText(bundle.getString("index.dialog.label.host"));
            nameLabel.setText(bundle.getString("index.dialog.label.session_name"));
            portLabel.setText(bundle.getString("index.dialog.label.port"));
            userLabel.setText(bundle.getString("index.dialog.label.username"));
            passLabel.setText(bundle.getString("index.dialog.label.password"));
            keyLabel.setText(bundle.getString("index.dialog.label.private_key"));
            
            hostRegionLabel.setText(bundle.getString("index.dialog.region.host"));
            authRegionLabel.setText(bundle.getString("index.dialog.region.auth"));
            authMethodLabel.setText(bundle.getString("index.dialog.label.auth_method"));
            authTypePasswordBtn.setText(bundle.getString("index.dialog.auth.password"));
            authTypeKeyBtn.setText(bundle.getString("index.dialog.auth.public_key"));

            hostField.setPromptText(bundle.getString("index.dialog.prompt.host"));
            nameField.setPromptText(bundle.getString("index.dialog.prompt.name"));
            userField.setPromptText(bundle.getString("index.dialog.prompt.username"));
            passField.setPromptText(bundle.getString("index.dialog.prompt.password"));
            keyField.setPromptText(bundle.getString("index.dialog.prompt.private_key"));
            keyDropdown.setPromptText(bundle.getString("topbar.prompt.select_key"));
            browseBtn.setText(bundle.getString("index.dialog.btn.browse"));

            saveBtn.setText(bundle.getString("index.dialog.btn.save"));
            cancelBtn.setText(bundle.getString("index.tab.close.confirm.cancel")); // 重用取消文本
        }

        // 初始化密钥和文件夹下拉框数据
        keyDropdown.getItems().addAll(AppConfigManager.loadConfig().getImportedKeys());

        AppConfig appConfig = AppConfigManager.loadConfig();
        folderBox.getItems().addAll(appConfig.getFolders());
        
        ListCell<String> cellFactory = new ListCell<String>() {
            @Override
            protected void updateItem(String item, boolean empty) {
                super.updateItem(item, empty);
                if (empty || item == null) {
                    setText(null);
                } else {
                    setText(AppConstants.DEFAULT_FOLDER.equals(item) && bundle != null 
                            ? bundle.getString("index.folder.default") : item);
                }
            }
        };
        
        folderBox.setCellFactory(param -> new ListCell<String>() {
            @Override
            protected void updateItem(String item, boolean empty) {
                super.updateItem(item, empty);
                if (empty || item == null) {
                    setText(null);
                } else {
                    setText(AppConstants.DEFAULT_FOLDER.equals(item) && bundle != null 
                            ? bundle.getString("index.folder.default") : item);
                }
            }
        });
        folderBox.setButtonCell(new ListCell<String>() {
            @Override
            protected void updateItem(String item, boolean empty) {
                super.updateItem(item, empty);
                if (empty || item == null) {
                    setText(null);
                } else {
                    setText(AppConstants.DEFAULT_FOLDER.equals(item) && bundle != null 
                            ? bundle.getString("index.folder.default") : item);
                }
            }
        });

        folderBox.getSelectionModel().select(defaultFolder != null ? defaultFolder : AppConstants.DEFAULT_FOLDER);
    }

    /**
     * 初始化对话框，填充已有会话数据（用于编辑会话）。
     *
     * @param session 待编辑的会话配置
     */
    public void initData(SessionConfig session) {
        if (session == null) return;
        
        // 编辑现有会话时，不自动同步主机名到会话名
        isNameManuallyModified = true;
        
        this.editingSessionId = session.getId();
        folderBox.getSelectionModel().select(session.getFolderName());
        nameField.setText(session.getName());
        hostField.setText(session.getHost());
        portField.setText(String.valueOf(session.getPort()));
        userField.setText(session.getUsername() != null ? session.getUsername() : "");
        passField.setText(session.getPassword() != null ? session.getPassword() : "");
        
        if (session.getPrivateKeyPath() != null && !session.getPrivateKeyPath().isEmpty()) {
            authTypeKeyBtn.setSelected(true);
            keyField.setText(session.getPrivateKeyPath());
            AppConfigManager.loadConfig().getImportedKeys().stream()
                .filter(k -> k.getPath().equals(session.getPrivateKeyPath()))
                .findFirst()
                .ifPresent(k -> keyDropdown.getSelectionModel().select(k));
        } else {
            authTypePasswordBtn.setSelected(true);
        }
    }

    /**
     * 获取最终配置的用户参数。
     *
     * @return 构建好的 SessionConfig，如果点击了取消则返回 null
     */
    public SessionConfig getResult() {
        return result;
    }

    private SessionConfig buildConfigFromInput() {
        SessionConfig config = new SessionConfig();
        if (editingSessionId != null) {
            config.setId(editingSessionId);
        }
        config.setFolderName(folderBox.getValue());
        config.setName(nameField.getText());
        config.setHost(hostField.getText());
        try {
            config.setPort(Integer.parseInt(portField.getText()));
        } catch (NumberFormatException e) {
            config.setPort(AppConstants.DEFAULT_SSH_PORT);
        }
        config.setUsername(userField.getText());
        if (authTypePasswordBtn.isSelected()) {
            config.setPassword(passField.getText());
            config.setPrivateKeyPath(null);
        } else {
            config.setPassword(null);
            if (!keyField.getText().isEmpty()) {
                config.setPrivateKeyPath(keyField.getText());
            }
        }
        return config;
    }

    @FXML
    private void handleTestConnection() {
        SessionConfig config = buildConfigFromInput();
        if (config.getHost() == null || config.getHost().trim().isEmpty() || config.getUsername() == null || config.getUsername().trim().isEmpty()) {
            testResultLabel.setText("请输入主机和用户名");
            testResultLabel.setTextFill(javafx.scene.paint.Color.RED);
            return;
        }
        
        testConnBtn.setDisable(true);
        testResultLabel.setText("连接中...");
        testResultLabel.setTextFill(javafx.scene.paint.Color.GRAY);
        
        new Thread(() -> {
            boolean success = false;
            String errorMsg = null;
            com.jgl.fxshell.ssh.SshService sshService = new com.jgl.fxshell.ssh.SshService();
            try {
                success = sshService.connect(config);
            } catch (Exception e) {
                errorMsg = e.getMessage();
            } finally {
                if (success) {
                    sshService.disconnect();
                }
            }
            
            final boolean finalSuccess = success;
            final String finalErrorMsg = errorMsg;
            
            javafx.application.Platform.runLater(() -> {
                testConnBtn.setDisable(false);
                if (finalSuccess) {
                    testResultLabel.setText("连接成功");
                    testResultLabel.setTextFill(javafx.scene.paint.Color.GREEN);
                } else {
                    testResultLabel.setText("连接失败: " + (finalErrorMsg != null ? finalErrorMsg : "认证失败"));
                    testResultLabel.setTextFill(javafx.scene.paint.Color.RED);
                }
            });
        }).start();
    }

    /**
     * 处理点击保存按钮的逻辑，封装输入的会话信息并关闭弹窗。
     */
    @FXML
    private void handleSave() {
        this.result = buildConfigFromInput();
        dialogStage.close();
    }

    /**
     * 处理点击取消按钮的逻辑，放弃操作并关闭弹窗。
     */
    @FXML
    private void handleCancel() {
        this.result = null;
        dialogStage.close();
    }
}
