package com.jgl.mobaxtermfx;

import com.jgl.mobaxtermfx.config.SessionConfig;
import com.jgl.mobaxtermfx.config.SessionManager;
import javafx.fxml.FXML;
import javafx.geometry.Insets;
import javafx.scene.control.*;
import javafx.scene.layout.GridPane;
import javafx.scene.layout.HBox;
import javafx.stage.FileChooser;
import javafx.stage.Window;
import javafx.scene.input.KeyCode;
import javafx.fxml.FXMLLoader;
import javafx.scene.Scene;
import javafx.stage.Stage;
import javafx.event.Event;

import com.jgl.mobaxtermfx.ssh.SshService;
import com.jgl.mobaxtermfx.ssh.SimpleTerminalWidget;
import com.jgl.mobaxtermfx.ssh.SftpBrowserWidget;
import com.jgl.mobaxtermfx.config.AppConfig;
import com.jgl.mobaxtermfx.config.AppConfigManager;
import com.jgl.mobaxtermfx.MobaxtermFXApplication;

import java.io.File;
import java.util.List;
import java.util.Optional;
import java.util.ResourceBundle;
import java.util.Locale;

/**
 * 主界面的控制器。
 * 
 * 负责处理 index-view.fxml 中定义的所有 UI 逻辑，
 * 包括左侧的会话树形列表管理，和右侧的 Tab 标签页管理（内含 SSH 终端和 SFTP 浏览器）。
 */
public class IndexController {

    // 引入国际化资源包（根据系统语言加载对应文案）
    private static final ResourceBundle BUNDLE = ResourceBundle.getBundle("messages");

    // 通过 @FXML 注解绑定界面中的组件
    @FXML
    private TreeView<SessionConfig> sessionTreeView;

    @FXML
    private TabPane terminalTabPane;

    // 内存中的会话数据列表
    private List<SessionConfig> sessions;

    /**
     * JavaFX 控制器的初始化方法。
     * 当 FXML 文件加载完毕后，会自动调用此方法。
     */
    @FXML
    public void initialize() {
        // 从本地文件加载已保存的会话
        sessions = SessionManager.loadSessions();

        // 初始化左侧的树形视图，创建一个虚拟的根节点
        SessionConfig rootConfig = new SessionConfig();
        rootConfig.setName(BUNDLE.getString("index.tree.root"));
        TreeItem<SessionConfig> rootItem = new TreeItem<>(rootConfig);
        rootItem.setExpanded(true);
        sessionTreeView.setRoot(rootItem);
        
        // 将加载到的历史会话挂载到根节点下
        for (SessionConfig session : sessions) {
            rootItem.getChildren().add(new TreeItem<>(session));
        }

        // 为树形菜单添加鼠标双击监听器
        sessionTreeView.setOnMouseClicked(event -> {
            if (event.getClickCount() == 2) {
                TreeItem<SessionConfig> selectedItem = sessionTreeView.getSelectionModel().getSelectedItem();
                // 只有当点击的不是根节点本身时，才打开新的终端 Tab 页
                if (selectedItem != null && selectedItem != rootItem) {
                    openTerminalTab(selectedItem.getValue());
                }
            }
        });
    }

    /**
     * 打开一个新的终端 Tab 标签页。
     * 
     * @param config 选中的会话配置
     */
    private void openTerminalTab(SessionConfig config) {
        // 创建一个新的 Tab 标签
        Tab tab = new Tab(config.getName());
        
        // 初始化并尝试连接 SSH 服务
        SshService sshService = new SshService();
        if (!sshService.connect(config)) {
            // 如果连接失败，显示错误信息
            tab.setContent(new Label(BUNDLE.getString("index.err.connection_failed") + config.getHost() + "\n" + BUNDLE.getString("index.err.check_network")));
            terminalTabPane.getTabs().add(tab);
            terminalTabPane.getSelectionModel().select(tab);
            return;
        }

        // 如果连接成功，则创建自定义的终端组件和 SFTP 浏览器组件
        SimpleTerminalWidget terminal = new SimpleTerminalWidget(config, sshService);
        SftpBrowserWidget sftpBrowser = new SftpBrowserWidget(sshService);
        
        // 拦截 SFTP 组件发出的文件编辑请求，在右侧新建一个编辑器 Tab
        sftpBrowser.setEditCallback((filename, content, saveFn) -> {
            Tab editorTab = new Tab(BUNDLE.getString("index.tab.edit_prefix") + filename);
            TextArea textArea = new TextArea(content);
            textArea.getStyleClass().add("editor-area");
            editorTab.setContent(textArea);
            
            // 监听 Cmd+S (Mac) 或 Ctrl+S (Windows) 快捷键
            textArea.setOnKeyPressed(event -> {
                if (event.getCode() == KeyCode.S && event.isShortcutDown()) {
                    saveFn.accept(textArea.getText());
                    System.out.println(BUNDLE.getString("index.msg.save_requested"));
                    event.consume();
                }
            });
            
            terminalTabPane.getTabs().add(editorTab);
            terminalTabPane.getSelectionModel().select(editorTab);
        });
        
        // 使用 SplitPane 将界面分为左右两部分（左侧为 SFTP，右侧为终端）
        SplitPane splitPane = new SplitPane();
        splitPane.getItems().addAll(sftpBrowser, terminal);
        // 设置分割线位置：左侧 SFTP 占 25%，右侧终端占 75%
        splitPane.setDividerPositions(0.25); 
        
        // 将组装好的布局设置为 Tab 页的内容
        tab.setContent(splitPane);
        
        // 当用户关闭此 Tab 页时，一定要断开底层的 SSH 连接并释放线程，否则程序无法彻底退出
        tab.setOnClosed(e -> terminal.close());
        
        // 将 Tab 添加到 TabPane 并选中它
        terminalTabPane.getTabs().add(tab);
        terminalTabPane.getSelectionModel().select(tab);
    }

    /**
     * 点击“新建会话”按钮时触发的方法。
     * 弹出一个对话框让用户输入服务器信息，并保存到本地 JSON。
     */
    @FXML
    protected void onNewSessionClick() {
        // 创建一个自定义对象的输入对话框
        Dialog<SessionConfig> dialog = new Dialog<>();
        dialog.setTitle(BUNDLE.getString("index.dialog.title"));
        dialog.setHeaderText(BUNDLE.getString("index.dialog.header"));

        // 设置底部的操作按钮
        ButtonType connectButtonType = new ButtonType(BUNDLE.getString("index.dialog.btn.save"), ButtonBar.ButtonData.OK_DONE);
        dialog.getDialogPane().getButtonTypes().addAll(connectButtonType, ButtonType.CANCEL);

        // 使用网格布局来排列输入框和标签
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
            fileChooser.setTitle(BUNDLE.getString("index.dialog.title.browse_key"));
            Window window = dialog.getDialogPane().getScene().getWindow();
            File file = fileChooser.showOpenDialog(window);
            if (file != null) {
                keyField.setText(file.getAbsolutePath());
            }
        });
        HBox keyBox = new HBox(5, keyField, browseBtn);

        // 将组件放入网格（列索引, 行索引）
        grid.add(new Label(BUNDLE.getString("index.dialog.label.session_name")), 0, 0);
        grid.add(nameField, 1, 0);
        grid.add(new Label(BUNDLE.getString("index.dialog.label.host")), 0, 1);
        grid.add(hostField, 1, 1);
        grid.add(new Label(BUNDLE.getString("index.dialog.label.port")), 0, 2);
        grid.add(portField, 1, 2);
        grid.add(new Label(BUNDLE.getString("index.dialog.label.username")), 0, 3);
        grid.add(userField, 1, 3);
        grid.add(new Label(BUNDLE.getString("index.dialog.label.password")), 0, 4);
        grid.add(passField, 1, 4);
        grid.add(new Label(BUNDLE.getString("index.dialog.label.private_key")), 0, 5);
        grid.add(keyBox, 1, 5);

        dialog.getDialogPane().setContent(grid);

        // 设置结果转换器：当用户点击“保存”按钮时，将输入框的值打包成 SessionConfig 对象返回
        dialog.setResultConverter(dialogButton -> {
            if (dialogButton == connectButtonType) {
                SessionConfig config = new SessionConfig();
                config.setName(nameField.getText());
                config.setHost(hostField.getText());
                try {
                    config.setPort(Integer.parseInt(portField.getText()));
                } catch (NumberFormatException e) {
                    // 如果端口输入不是数字，则回退为默认的 22 端口
                    config.setPort(22);
                }
                config.setUsername(userField.getText());
                config.setPassword(passField.getText());
                if (!keyField.getText().isEmpty()) {
                    config.setPrivateKeyPath(keyField.getText());
                }
                return config;
            }
            return null; // 点击取消时返回 null
        });

        // 显示对话框并等待用户操作
        Optional<SessionConfig> result = dialog.showAndWait();
        // 如果用户完成了输入并点击了保存
        result.ifPresent(sessionConfig -> {
            // 1. 将其加入内存列表
            sessions.add(sessionConfig);
            // 2. 覆盖保存到本地 sessions.json
            SessionManager.saveSessions(sessions);
            // 3. 在左侧树形菜单中新增一个节点显示出来
            sessionTreeView.getRoot().getChildren().add(new TreeItem<>(sessionConfig));
            System.out.println(BUNDLE.getString("index.msg.save_success") + sessionConfig.getHost());
        });
    }

    /**
     * 点击“设置”按钮时触发的方法。
     * 弹出语言选择对话框，并在保存后提示用户重启。
     */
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
                        for (Tab t : terminalTabPane.getTabs()) {
                            Event.fireEvent(t, new Event(Tab.CLOSED_EVENT));
                        }
                        terminalTabPane.getTabs().clear();
                        
                        FXMLLoader fxmlLoader = new FXMLLoader(MobaxtermFXApplication.class.getResource("index-view.fxml"));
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
