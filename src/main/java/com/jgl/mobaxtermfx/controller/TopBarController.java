package com.jgl.mobaxtermfx.controller;

import com.jgl.mobaxtermfx.MobaxtermFXApplication;
import com.jgl.mobaxtermfx.config.*;
import javafx.event.Event;
import javafx.fxml.FXML;
import javafx.geometry.Insets;
import javafx.scene.Scene;
import javafx.scene.control.*;
import javafx.scene.layout.GridPane;
import javafx.scene.layout.HBox;
import javafx.scene.layout.StackPane;
import javafx.stage.FileChooser;
import javafx.stage.Stage;
import javafx.stage.Window;

import java.io.File;
import java.util.List;
import java.util.Locale;
import java.util.Optional;
import java.util.ResourceBundle;

/**
 * 顶栏控制器 (Top Bar)。
 * 负责管理顶部的“文件夹项目下拉框”、新建文件夹、新建会话等入口。
 */

public class TopBarController {
    private static final ResourceBundle BUNDLE = ResourceBundle.getBundle(AppConstants.RESOURCE_BUNDLE_NAME);
    @FXML private MenuButton projectDropdown;
    @FXML private StackPane topBarIconColumn;
    @FXML private Button moreBtn;
    private MainController mainController;

    /**
     * 初始化顶栏。
     * @param mainController 主控制器
     */
    public void init(MainController mainController) {
        this.mainController = mainController;
        // AI 图标不再关联打开下拉菜单
        updateProjectDropdown(AppConstants.DEFAULT_FOLDER);

        if (moreBtn != null) {
            com.jgl.mobaxtermfx.utils.SvgUtils.SvgIconData iconData = com.jgl.mobaxtermfx.utils.SvgUtils.parseSvg("/icon/more-vertical.svg");
            javafx.scene.Node icon = com.jgl.mobaxtermfx.utils.SvgUtils.createSvgIconNode(iconData, "#7a7a7a", 18);
            moreBtn.setGraphic(icon);
        }
    }

    /**
     * 渲染并更新左上角的“项目文件夹下拉框”。
     * @param currentFolder 当前激活的文件夹
     */
    public void updateProjectDropdown(String currentFolder) {
        if (projectDropdown == null) return;
        String displayCurrentFolder = AppConstants.DEFAULT_FOLDER.equals(currentFolder) ? BUNDLE.getString("index.folder.default") : currentFolder;
        
        projectDropdown.setText(displayCurrentFolder);
        projectDropdown.setGraphic(com.jgl.mobaxtermfx.utils.SvgUtils.createSvgIconNode(
                com.jgl.mobaxtermfx.utils.SvgUtils.parseSvg("/icon/folder.svg"), "#7a7a7a"));
        projectDropdown.getItems().clear();

        // 1. 新建文件夹和新建会话
        Label newFolderIcon = new Label();
        newFolderIcon.setGraphic(com.jgl.mobaxtermfx.utils.SvgUtils.createSvgIconNode(
                com.jgl.mobaxtermfx.utils.SvgUtils.parseSvg("/icon/add-rounded.svg"), "#4b89c9", 14.0));
        newFolderIcon.getStyleClass().add("new-folder-icon");
        Label newFolderLabel = new Label("新建文件夹...");
        HBox newFolderBox = new HBox(newFolderIcon, newFolderLabel);
        newFolderBox.setAlignment(javafx.geometry.Pos.CENTER_LEFT);
        CustomMenuItem newFolderItem = new CustomMenuItem(newFolderBox);
        newFolderItem.setHideOnClick(true);
        newFolderItem.setOnAction(e -> onNewFolderClick());
        newFolderItem.getStyleClass().add("idea-menu-item");

        Label openIcon = new Label("📁"); 
        openIcon.getStyleClass().add("new-session-icon");
        Label openLabel = new Label("新建会话...");
        HBox openBox = new HBox(openIcon, openLabel);
        openBox.setAlignment(javafx.geometry.Pos.CENTER_LEFT);
        CustomMenuItem newSessionItem = new CustomMenuItem(openBox);
        newSessionItem.setHideOnClick(true);
        newSessionItem.setOnAction(e -> onNewSessionClick());
        newSessionItem.getStyleClass().add("idea-menu-item");

        projectDropdown.getItems().addAll(newFolderItem, newSessionItem);

        // 2. 已打开的项目
        projectDropdown.getItems().add(new SeparatorMenuItem());
        Label openProjHeader = new Label("已打开的项目");
        openProjHeader.getStyleClass().add("idea-menu-header");
        HBox openProjBox = new HBox(openProjHeader);
        openProjBox.setAlignment(javafx.geometry.Pos.CENTER_LEFT);
        CustomMenuItem openProjItem = new CustomMenuItem(openProjBox);
        openProjItem.setHideOnClick(false);
        openProjItem.getStyleClass().add("idea-menu-separator");
        projectDropdown.getItems().add(openProjItem);

        projectDropdown.getItems().add(createFolderMenuItem(currentFolder));

        // 3. 除去已打开的全部项目
        projectDropdown.getItems().add(new SeparatorMenuItem());
        Label allProjHeader = new Label("全部项目");
        allProjHeader.getStyleClass().add("idea-menu-header");
        HBox allProjBox = new HBox(allProjHeader);
        allProjBox.setAlignment(javafx.geometry.Pos.CENTER_LEFT);
        CustomMenuItem allProjItem = new CustomMenuItem(allProjBox);
        allProjItem.setHideOnClick(false);
        allProjItem.getStyleClass().add("idea-menu-separator");
        projectDropdown.getItems().add(allProjItem);

        AppConfig config = AppConfigManager.loadConfig();
        for (String folder : config.getFolders()) {
            if (folder.equals(currentFolder)) {
                continue;
            }
            projectDropdown.getItems().add(createFolderMenuItem(folder));
        }
    }

    private CustomMenuItem createFolderMenuItem(String folder) {
        String displayFolder = AppConstants.DEFAULT_FOLDER.equals(folder) ? BUNDLE.getString("index.folder.default") : folder;
        
        String initials = generateInitials(displayFolder);
        String bgColor = getBadgeColor(displayFolder);

        Label badge = new Label(initials);
        badge.getStyleClass().add("idea-menu-badge");
        badge.setStyle("-fx-background-color: " + bgColor + ";");

        Label titleLabel = new Label(displayFolder);
        titleLabel.getStyleClass().add("idea-menu-title");

        HBox projectBox = new HBox(10, badge, titleLabel);
        projectBox.setAlignment(javafx.geometry.Pos.CENTER_LEFT);
        
        CustomMenuItem folderItem = new CustomMenuItem(projectBox);
        folderItem.setHideOnClick(true);
        folderItem.getStyleClass().add("idea-menu-item");
        
        folderItem.setOnAction(e -> {
            projectDropdown.setText(displayFolder);
            mainController.switchFolder(folder);
            mainController.getExplorerPanelController().showSessionsView();
        });
        return folderItem;
    }

    private String generateInitials(String name) {
        if (name == null || name.isEmpty()) return "P";
        String[] parts = name.split("[\\s-_]+");
        if (parts.length >= 2) {
            return (parts[0].substring(0, 1) + parts[1].substring(0, 1)).toUpperCase();
        } else if (name.length() >= 2) {
            return name.substring(0, 2).toUpperCase();
        }
        return name.substring(0, 1).toUpperCase();
    }

    private String getBadgeColor(String name) {
        String[] colors = {"#5cb85c", "#f0ad4e", "#5bc0de", "#d9534f", "#6f42c1", "#e83e8c", "#20c997", "#fd7e14"};
        int hash = Math.abs(name.hashCode());
        return colors[hash % colors.length];
    }

    /**
     * 同步修改下拉框呈现的文字内容（供其他组件调用）。
     */
    public void setProjectDropdownText(String text) {
        if (projectDropdown != null) {
            projectDropdown.setText(text);
            projectDropdown.setGraphic(com.jgl.mobaxtermfx.utils.SvgUtils.createSvgIconNode(
                    com.jgl.mobaxtermfx.utils.SvgUtils.parseSvg("/icon/folder.svg"), "#7a7a7a"));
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

        HBox folderBoxRow = new HBox(5);
        folderBoxRow.setAlignment(javafx.geometry.Pos.CENTER_LEFT);
        
        Button newFolderBtn = new Button();
        newFolderBtn.setGraphic(com.jgl.mobaxtermfx.utils.SvgUtils.createSvgIconNode(
                com.jgl.mobaxtermfx.utils.SvgUtils.parseSvg("/icon/add-rounded.svg"), "#666666", 14.0));
        newFolderBtn.getStyleClass().add("add-folder-btn");
        
        TextField newFolderField = new TextField();
        newFolderField.setPromptText("输入新文件夹名称");
        newFolderField.setVisible(false);
        newFolderField.setManaged(false);
        
        Button confirmNewFolderBtn = new Button("确定");
        confirmNewFolderBtn.setVisible(false);
        confirmNewFolderBtn.setManaged(false);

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
                    if (mainController != null) {
                        mainController.refreshData();
                    }
                }
            }
            newFolderField.clear();
            newFolderField.setVisible(false);
            newFolderField.setManaged(false);
            confirmNewFolderBtn.setVisible(false);
            confirmNewFolderBtn.setManaged(false);
        });

        folderBoxRow.getChildren().addAll(folderBox, newFolderBtn, newFolderField, confirmNewFolderBtn);

        grid.add(new Label("Folder:"), 0, 0);
        grid.add(folderBoxRow, 1, 0);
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

    /**
     * 点击“设置(Settings)”齿轮图标时触发。
     * 负责弹出系统级配置窗口（如多语言切换等），并处理重启刷新逻辑。
     */
    @FXML
    public void onSettingsClick() {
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
        if (AppConstants.LANG_EN_US.equals(config.getLanguage()) || "en".equals(config.getLanguage())) {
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
            String newLang = lang.contains("English") || lang.equals(enLang) ? AppConstants.LANG_EN_US : AppConstants.LANG_ZH_CN;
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
                    if (AppConstants.LANG_EN_US.equals(newLang) || "en".equals(newLang)) {
                        Locale.setDefault(Locale.of("en", "US"));
                    } else {
                        Locale.setDefault(Locale.of("zh", "CN"));
                    }
                    ResourceBundle.clearCache();
                    
                    try {
                        // 重启前，关闭所有已打开的终端选项卡，以防后台线程残留
                        TabPane terminalTabPane = mainController.getTerminalAreaController().getTerminalTabPane();
                        for (Tab t : terminalTabPane.getTabs()) {
                            Event.fireEvent(t, new Event(Tab.CLOSED_EVENT));
                        }
                        terminalTabPane.getTabs().clear();
                        
                        // 重新加载全局布局和资源字典，刷新 UI
                        Scene scene = MobaxtermFXApplication.createMainScene();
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
