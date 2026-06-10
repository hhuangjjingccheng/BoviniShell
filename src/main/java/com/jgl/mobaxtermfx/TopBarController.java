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
import javafx.scene.control.MenuButton;
import javafx.scene.control.MenuItem;
import javafx.scene.control.SeparatorMenuItem;
import javafx.scene.control.ListCell;

import com.jgl.mobaxtermfx.config.AppConfig;
import com.jgl.mobaxtermfx.config.AppConfigManager;
import com.jgl.mobaxtermfx.config.SessionConfig;
import com.jgl.mobaxtermfx.config.SessionManager;
import com.jgl.mobaxtermfx.config.KeyConfig;
import com.jgl.mobaxtermfx.config.AppConstants;

/**
 * 顶栏控制器 (Top Bar)。
 * 负责管理顶部的“文件夹项目下拉框”、新建文件夹、新建会话等入口。
 */

import java.io.File;
import java.util.List;
import java.util.Optional;
import java.util.ResourceBundle;
import java.util.Locale;

public class TopBarController {
    private static final ResourceBundle BUNDLE = ResourceBundle.getBundle(AppConstants.RESOURCE_BUNDLE_NAME);
    @FXML private MenuButton projectDropdown;
    private MainController mainController;

    /**
     * 初始化顶栏。
     * @param mainController 主控制器
     */
    public void init(MainController mainController) {
        this.mainController = mainController;
        updateProjectDropdown(AppConstants.DEFAULT_FOLDER);
    }

    /**
     * 渲染并更新左上角的“项目文件夹下拉框”。
     * @param currentFolder 当前激活的文件夹
     */
    public void updateProjectDropdown(String currentFolder) {
        if (projectDropdown == null) return;
        String displayCurrentFolder = AppConstants.DEFAULT_FOLDER.equals(currentFolder) ? BUNDLE.getString("index.folder.default") : currentFolder;
        projectDropdown.setText("📁 " + displayCurrentFolder);
        projectDropdown.getItems().clear();

        // 1. "New..." actions
        MenuItem newFolderItem = new MenuItem(BUNDLE.getString("index.menu.new_folder"));
        newFolderItem.setOnAction(e -> onNewFolderClick());
        
        MenuItem newSessionItem = new MenuItem(BUNDLE.getString("index.menu.new_session"));
        newSessionItem.setOnAction(e -> onNewSessionClick());
        
        projectDropdown.getItems().addAll(newFolderItem, newSessionItem, new SeparatorMenuItem());

        // 2. List all folders as projects
        AppConfig config = AppConfigManager.loadConfig();
        for (String folder : config.getFolders()) {
            String displayFolder = AppConstants.DEFAULT_FOLDER.equals(folder) ? BUNDLE.getString("index.folder.default") : folder;
            MenuItem folderItem = new MenuItem("📁 " + displayFolder);
            folderItem.setOnAction(e -> {
                projectDropdown.setText("📁 " + displayFolder);
                mainController.switchFolder(folder);
                mainController.getExplorerPanelController().showSessionsView();
            });
            projectDropdown.getItems().add(folderItem);
        }
    }

    /**
     * 同步修改下拉框呈现的文字内容（供其他组件调用）。
     */
    public void setProjectDropdownText(String text) {
        if (projectDropdown != null) {
            projectDropdown.setText(text);
        }
    }

    /**
     * 触发“新建文件夹”弹窗逻辑。
     */
    protected void onNewFolderClick() {
        TextInputDialog dialog = new TextInputDialog();
        dialog.setTitle(BUNDLE.getString("index.dialog.new_folder.title"));
        dialog.setHeaderText(BUNDLE.getString("index.dialog.new_folder.header"));
        dialog.setContentText(BUNDLE.getString("index.dialog.new_folder.prompt"));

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

    /**
     * 触发“新建会话(New Session)”弹窗逻辑。
     * 包括基本信息（Host/Port/User）与高级认证（私钥/密码）的收集。
     */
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

        TextField hostField = new TextField();
        hostField.setPromptText(BUNDLE.getString("index.dialog.prompt.host"));
        TextField nameField = new TextField();
        nameField.setPromptText(BUNDLE.getString("index.dialog.prompt.name"));
        
        // 自动同步主机名到会话名（仅当用户未手动修改过会话名时）
        boolean[] isNameManuallyModified = {false};
        nameField.setOnKeyTyped(e -> isNameManuallyModified[0] = true);
        hostField.textProperty().addListener((obs, oldVal, newVal) -> {
            if (!isNameManuallyModified[0]) {
                nameField.setText(newVal);
            }
        });
        
        TextField portField = new TextField(String.valueOf(AppConstants.DEFAULT_SSH_PORT));
        TextField userField = new TextField();
        userField.setPromptText(BUNDLE.getString("index.dialog.prompt.username"));
        PasswordField passField = new PasswordField();
        passField.setPromptText(BUNDLE.getString("index.dialog.prompt.password"));

        TextField keyField = new TextField();
        keyField.setPromptText(BUNDLE.getString("index.dialog.prompt.private_key"));
        keyField.setEditable(true);

        ComboBox<KeyConfig> keyDropdown = new ComboBox<>();
        keyDropdown.getItems().addAll(AppConfigManager.loadConfig().getImportedKeys());
        keyDropdown.setPromptText(BUNDLE.getString("topbar.prompt.select_key"));
        keyDropdown.setOnAction(e -> {
            KeyConfig selected = keyDropdown.getValue();
            if (selected != null) {
                keyField.setText(selected.getPath());
            }
        });

        Button browseBtn = new Button(BUNDLE.getString("index.dialog.btn.browse"));
        browseBtn.setOnAction(e -> {
            FileChooser fileChooser = new FileChooser();
            Window window = dialog.getDialogPane().getScene().getWindow();
            File file = fileChooser.showOpenDialog(window);
            if (file != null) {
                keyField.setText(file.getAbsolutePath());
            }
        });
        HBox keyBox = new HBox(5, keyDropdown, keyField, browseBtn);
        
        ComboBox<String> folderBox = new ComboBox<>();
        AppConfig appConfig = AppConfigManager.loadConfig();
        folderBox.getItems().addAll(appConfig.getFolders());
        folderBox.setCellFactory(param -> new ListCell<String>() {
            @Override
            protected void updateItem(String item, boolean empty) {
                super.updateItem(item, empty);
                if (empty || item == null) {
                    setText(null);
                } else {
                    setText(AppConstants.DEFAULT_FOLDER.equals(item) ? BUNDLE.getString("index.folder.default") : item);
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
                    setText(AppConstants.DEFAULT_FOLDER.equals(item) ? BUNDLE.getString("index.folder.default") : item);
                }
            }
        });
        String defaultFolder = AppConstants.DEFAULT_FOLDER;
        if (mainController != null && mainController.getTerminalAreaController() != null) {
            defaultFolder = mainController.getTerminalAreaController().getCurrentFolder();
        }
        folderBox.getSelectionModel().select(defaultFolder);

        grid.add(new Label("Folder:"), 0, 0);
        grid.add(folderBox, 1, 0);
        grid.add(new Label(BUNDLE.getString("index.dialog.label.host")), 0, 1);
        grid.add(hostField, 1, 1);
        grid.add(new Label(BUNDLE.getString("index.dialog.label.session_name")), 0, 2);
        grid.add(nameField, 1, 2);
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
                    config.setPort(AppConstants.DEFAULT_SSH_PORT);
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

    // Settings method has been moved to FarLeftBarController
}
