package com.jgl.bovinishell.controller;

import com.jgl.bovinishell.BoviniShellApplication;
import com.jgl.bovinishell.config.AppConstants;
import com.jgl.bovinishell.config.I18nKeys;
import com.jgl.bovinishell.config.SessionConfig;
import com.jgl.bovinishell.config.SessionImportExportManager;
import com.jgl.bovinishell.config.SessionManager;
import com.jgl.bovinishell.core.EventBusManager;
import com.jgl.bovinishell.core.event.*;
import com.jgl.bovinishell.ssh.SftpBrowserWidget;
import com.jgl.bovinishell.ui.icon.SvgIconData;
import com.jgl.bovinishell.utils.I18nUtils;
import com.jgl.bovinishell.utils.SvgUtils;
import javafx.fxml.FXML;
import javafx.geometry.Pos;
import javafx.scene.Node;
import javafx.scene.control.*;
import javafx.scene.layout.*;
import javafx.scene.shape.Rectangle;

import java.util.List;

/**
 * 左侧资源管理器控制器 (Explorer Panel)。
 * 包含“会话管理树(Sessions View)”和“SFTP 视图(SFTP View)”的切换与展示。
 */
public class ExplorerPanelController {
    @FXML private VBox sessionsView;
    @FXML private VBox sftpView;
    @FXML private TreeView<SessionConfig> sessionTreeView;
    @FXML private VBox sftpContainer;
    
    @FXML private Button sftpRefreshBtn;
    @FXML private Button sftpUploadBtn;
    @FXML private Button sftpDownloadBtn;
    
    @FXML private StackPane rootPane;

    /**
     * 初始化左侧面板，绑定双击事件以打开会话。
     */
    public void init() {
        EventBusManager.subscribe(ShowExplorerViewEvent.class, this::onShowExplorerView);
        EventBusManager.subscribe(MountSftpEvent.class, this::onMountSftp);
        EventBusManager.subscribe(FolderSwitchedEvent.class, this::onFolderSwitched);
        EventBusManager.subscribe(com.jgl.bovinishell.core.event.SshSessionStatusEvent.class, this::onSshSessionStatusChanged);
        
        Rectangle clip = new Rectangle();
        clip.setX(1);
        clip.setY(1);
        clip.setArcWidth(14);
        clip.setArcHeight(14);
        clip.widthProperty().bind(rootPane.widthProperty().subtract(2));
        clip.heightProperty().bind(rootPane.heightProperty().subtract(2));
        rootPane.setClip(clip);
        
        sessionTreeView.setOnMouseClicked(event -> {
            if (event.getClickCount() == 2) {
                TreeItem<SessionConfig> selectedItem = sessionTreeView.getSelectionModel().getSelectedItem();
                // 确保选中的不是根节点本身（即文件夹节点不响应连接动作）
                if (selectedItem != null && selectedItem != sessionTreeView.getRoot()) {
                    EventBusManager.post(new OpenSessionEvent(selectedItem.getValue()));
                }
            }
        });
        
        // 仅加载一次图标
        SvgIconData terminalIconData = SvgUtils.parseSvg("/icon/terminal.svg");
        SvgIconData editIconData = SvgUtils.parseSvg("/icon/boxicons--edit.svg");
        
        initSftpButtons();
        
        ContextMenu emptySpaceMenu = new ContextMenu();
        MenuItem newSessionItem = new MenuItem(com.jgl.bovinishell.utils.I18nUtils.getString(com.jgl.bovinishell.config.I18nKeys.TOPBAR_NEW_SESSION));
        newSessionItem.setOnAction(e -> {
            com.jgl.bovinishell.core.EventBusManager.post(new com.jgl.bovinishell.core.event.OpenNewSessionDialogEvent());
        });

        MenuItem importItem = new MenuItem("导入会话配置...");
        importItem.setOnAction(e -> {
            javafx.stage.Stage stage = (javafx.stage.Stage) rootPane.getScene().getWindow();
            SessionImportExportManager.importSessions(stage, () -> {
                EventBusManager.post(new ShowExplorerViewEvent(ShowExplorerViewEvent.ViewType.SESSIONS));
            });
        });

        MenuItem exportItem = new MenuItem("导出会话配置...");
        exportItem.setOnAction(e -> {
            javafx.stage.Stage stage = (javafx.stage.Stage) rootPane.getScene().getWindow();
            String currentFolder = sessionTreeView.getRoot() != null && sessionTreeView.getRoot().getValue() != null ? 
                sessionTreeView.getRoot().getValue().getName() : AppConstants.DEFAULT_FOLDER;
            SessionImportExportManager.exportSessions(currentFolder, stage, null);
        });

        emptySpaceMenu.getItems().addAll(newSessionItem, new SeparatorMenuItem(), importItem, exportItem);
        sessionTreeView.setContextMenu(emptySpaceMenu);
        
        // 禁用横向滚动条
        sessionTreeView.setFocusTraversable(true);
        sessionTreeView.widthProperty().addListener((obs, oldW, newW) -> {
            javafx.scene.Node scrollBar = sessionTreeView.lookup(".scroll-bar:horizontal");
            if (scrollBar != null) {
                scrollBar.setVisible(false);
                scrollBar.setManaged(false);
            }
        });

        // 自定义 CellFactory 以显示图标、会话名称和悬浮编辑按钮
        sessionTreeView.setCellFactory(tv -> new TreeCell<SessionConfig>() {
            private final HBox hbox = new HBox();
            private final Label nameLabel = new Label();
            private final Button editBtn = new Button();
            private final Region spacer = new Region();   // 只保留右侧 spacer，让 icon+label 靠左
            private final ContextMenu contextMenu = new ContextMenu();
            
            {
                hbox.setAlignment(Pos.CENTER_LEFT);  // 改为左对齐
                hbox.setSpacing(5);
                
                Node editIcon = SvgUtils.createSvgIconNode(editIconData, "#666666", 16.0);
                editBtn.setGraphic(editIcon);
                editBtn.getStyleClass().add("icon-button");
                editBtn.getStyleClass().add("icon-button");
                editBtn.getStyleClass().add("explorer-edit-button");
                editBtn.setVisible(false);
                editBtn.setManaged(false); // 未悬停时不占用任何布局空间
                
                // 只有右侧弹性空白，使编辑按钮靠右，icon+IP 靠左
                HBox.setHgrow(spacer, Priority.ALWAYS);
                
                nameLabel.textFillProperty().bind(this.textFillProperty()); // 保持选中时的字体颜色变化
                nameLabel.setTextOverrun(OverrunStyle.ELLIPSIS); // 超长 IP/名称自动省略
                
                // 限制底层 HBox 最大宽度，防止溢出产生横向滚动条
                hbox.maxWidthProperty().bind(sessionTreeView.widthProperty().subtract(12));
                
                hbox.getChildren().addAll(nameLabel, spacer, editBtn);
                
                // 单击文件夹卡片区域（包含文本、箭头与右侧空白），统一单次点击实现收放折叠
                this.setOnMouseClicked(e -> {
                    if (e.getButton() == javafx.scene.input.MouseButton.PRIMARY && e.getClickCount() == 1) {
                        TreeItem<SessionConfig> treeItem = getTreeItem();
                        if (treeItem != null && (treeItem == sessionTreeView.getRoot() || !treeItem.isLeaf())) {
                            // 若点击目标在 dNode 内部，由 TreeCellSkin 原生单次点击事件处理，防止双重切换导致抵消
                            Node dNode = getDisclosureNode();
                            if (dNode != null && isNodeOrChildOf(e.getTarget(), dNode)) {
                                return;
                            }
                            treeItem.setExpanded(!treeItem.isExpanded());
                            e.consume();
                        }
                    }
                });
                
                // 悬停时显示编辑按钮并计算布局
                this.hoverProperty().addListener((obs, oldVal, isHover) -> {
                    if (getItem() != null && getTreeItem() != sessionTreeView.getRoot()) {
                        editBtn.setVisible(isHover);
                        editBtn.setManaged(isHover);
                    } else {
                        editBtn.setVisible(false);
                        editBtn.setManaged(false);
                    }
                });
                
                // 点击编辑按钮的事件（防止双击传递给节点）
                editBtn.setOnAction(e -> {
                    SessionConfig config = getItem();
                    if (config != null) {
                        EventBusManager.post(new EditSessionEvent(config));
                    }
                    e.consume();
                });
                
                // Context Menu setup
                MenuItem connectItem = new MenuItem(I18nUtils.getString(I18nKeys.EXPLORER_MENU_CONNECT));
                connectItem.setOnAction(e -> {
                    SessionConfig config = getItem();
                    if (config != null) {
                        EventBusManager.post(new OpenSessionEvent(config));
                    }
                });
                
                MenuItem editItem = new MenuItem(I18nUtils.getString(I18nKeys.EXPLORER_MENU_EDIT));
                editItem.setOnAction(e -> {
                    SessionConfig config = getItem();
                    if (config != null) {
                        EventBusManager.post(new EditSessionEvent(config));
                    }
                });
                
                MenuItem renameItem = new MenuItem(I18nUtils.getString(I18nKeys.EXPLORER_MENU_RENAME));
                renameItem.setOnAction(e -> {
                    SessionConfig config = getItem();
                    if (config != null) {
                        javafx.scene.control.TextInputDialog dialog = new javafx.scene.control.TextInputDialog(config.getName());
                        com.jgl.bovinishell.utils.ThemeUtils.applyCurrentTheme(dialog);
                        dialog.setTitle(I18nUtils.getString(I18nKeys.EXPLORER_MENU_RENAME));
                        dialog.setHeaderText(null);
                        dialog.showAndWait().ifPresent(newName -> {
                            if (!newName.trim().isEmpty() && !newName.equals(config.getName())) {
                                config.setName(newName.trim());
                                java.util.List<SessionConfig> sessions = SessionManager.loadSessions();
                                for (int i = 0; i < sessions.size(); i++) {
                                    if (sessions.get(i).getId() != null && sessions.get(i).getId().equals(config.getId())) {
                                        sessions.get(i).setName(newName.trim());
                                        break;
                                    }
                                }
                                SessionManager.saveSessions(sessions);
                                nameLabel.setText(newName.trim());
                            }
                        });
                    }
                });
                
                MenuItem moveItem = new MenuItem("移动");
                moveItem.setOnAction(e -> {
                    SessionConfig config = getItem();
                    if (config != null) {
                        java.util.List<String> folders = SessionManager.loadFolderNames();
                        String currentFolder = config.getFolderName() != null ? config.getFolderName() : com.jgl.bovinishell.config.AppConstants.DEFAULT_FOLDER;
                        javafx.scene.control.Dialog<String> dialog = new javafx.scene.control.Dialog<>();
                        dialog.setTitle("移动会话");
                        dialog.setHeaderText(null);
                        
                        if (BoviniShellApplication.getPrimaryStage() != null) {
                            dialog.initOwner(BoviniShellApplication.getPrimaryStage());
                        }

                        try {
                            dialog.getDialogPane().getStylesheets().add(getClass().getResource("/css/main.css").toExternalForm());
                        } catch (Exception ex) {
                            // ignore
                        }

                        javafx.scene.control.ButtonType okButtonType = new javafx.scene.control.ButtonType("确定", javafx.scene.control.ButtonBar.ButtonData.OK_DONE);
                        dialog.getDialogPane().getButtonTypes().addAll(okButtonType, javafx.scene.control.ButtonType.CANCEL);

                        javafx.scene.layout.HBox hbox = new javafx.scene.layout.HBox();
                        hbox.setSpacing(10);
                        hbox.setAlignment(javafx.geometry.Pos.CENTER_LEFT);
                        javafx.scene.control.Label label = new javafx.scene.control.Label("请选择目标文件夹：");
                        javafx.scene.control.ComboBox<String> comboBox = new javafx.scene.control.ComboBox<>();
                        comboBox.getItems().addAll(folders);
                        comboBox.setValue(currentFolder);
                        comboBox.getStyleClass().add("flat-combo-box");
                        comboBox.setPrefWidth(150);
                        hbox.getChildren().addAll(label, comboBox);

                        dialog.getDialogPane().setContent(hbox);

                        javafx.scene.Node okButton = dialog.getDialogPane().lookupButton(okButtonType);
                        if (okButton != null) {
                            okButton.getStyleClass().addAll("flat-btn", "flat-btn-success");
                        }
                        javafx.scene.Node cancelBtnNode = dialog.getDialogPane().lookupButton(javafx.scene.control.ButtonType.CANCEL);
                        if (cancelBtnNode != null) {
                            cancelBtnNode.getStyleClass().addAll("flat-btn", "flat-btn-secondary");
                        }

                        dialog.setResultConverter(dialogButton -> {
                            if (dialogButton == okButtonType) {
                                return comboBox.getValue();
                            }
                            return null;
                        });

                        dialog.showAndWait().ifPresent(newFolder -> {
                            if (!newFolder.equals(currentFolder)) {
                                java.util.List<SessionConfig> sessions = SessionManager.loadSessions();
                                for (int i = 0; i < sessions.size(); i++) {
                                    if (sessions.get(i).getId() != null && sessions.get(i).getId().equals(config.getId())) {
                                        sessions.get(i).setFolderName(newFolder);
                                        break;
                                    }
                                }
                                SessionManager.saveSessions(sessions);
                                config.setFolderName(newFolder); // update current instance
                                
                                com.jgl.bovinishell.core.EventBusManager.post(
                                    new com.jgl.bovinishell.core.event.FolderSwitchedEvent(currentFolder)
                                );
                            }
                        });
                    }
                });
                
                MenuItem deleteItem = new MenuItem(I18nUtils.getString(I18nKeys.SFTP_MENU_DELETE));
                deleteItem.setOnAction(e -> {
                    SessionConfig config = getItem();
                    if (config != null) {
                        javafx.scene.control.Alert alert = new javafx.scene.control.Alert(javafx.scene.control.Alert.AlertType.CONFIRMATION);
                        alert.setTitle(I18nUtils.getString(I18nKeys.SFTP_DIALOG_DELETE_TITLE));
                        alert.setHeaderText(I18nUtils.getString(I18nKeys.SFTP_DIALOG_DELETE_HEADER));
                        alert.setContentText(String.format(I18nUtils.getString(I18nKeys.SFTP_DIALOG_DELETE_CONTENT), config.getName()));
                        
                        if (BoviniShellApplication.getPrimaryStage() != null) {
                            alert.initOwner(BoviniShellApplication.getPrimaryStage());
                        }

                        alert.showAndWait().ifPresent(response -> {
                            if (response == javafx.scene.control.ButtonType.OK) {
                                com.jgl.bovinishell.core.EventBusManager.post(
                                    new com.jgl.bovinishell.core.event.CloseSessionTerminalsEvent(config.getName())
                                );
                                java.util.List<SessionConfig> sessions = SessionManager.loadSessions();
                                sessions.removeIf(s -> s.getId() != null && s.getId().equals(config.getId()));
                                SessionManager.saveSessions(sessions);
                                com.jgl.bovinishell.core.EventBusManager.post(
                                    new com.jgl.bovinishell.core.event.FolderSwitchedEvent(
                                        config.getFolderName() != null ? config.getFolderName() : com.jgl.bovinishell.config.AppConstants.DEFAULT_FOLDER
                                    )
                                );
                            }
                        });
                    }
                });
                
                MenuItem itemImportItem = new MenuItem("导入会话配置...");
                itemImportItem.setOnAction(e -> {
                    javafx.stage.Stage stage = (javafx.stage.Stage) rootPane.getScene().getWindow();
                    SessionImportExportManager.importSessions(stage, () -> {
                        EventBusManager.post(new ShowExplorerViewEvent(ShowExplorerViewEvent.ViewType.SESSIONS));
                    });
                });

                MenuItem itemExportItem = new MenuItem("导出会话配置...");
                itemExportItem.setOnAction(e -> {
                    javafx.stage.Stage stage = (javafx.stage.Stage) rootPane.getScene().getWindow();
                    SessionConfig config = getItem();
                    String folder = config != null && config.getFolderName() != null ? config.getFolderName() : AppConstants.DEFAULT_FOLDER;
                    SessionImportExportManager.exportSessions(folder, stage, null);
                });

                contextMenu.getItems().addAll(connectItem, editItem, renameItem, moveItem, new javafx.scene.control.SeparatorMenuItem(), itemImportItem, itemExportItem, new javafx.scene.control.SeparatorMenuItem(), deleteItem);
            }

            @Override
            protected void updateItem(SessionConfig item, boolean empty) {
                super.updateItem(item, empty);
                if (empty || item == null) {
                    setText(null);
                    setGraphic(null);
                } else {
                    if (getTreeItem() != null && getTreeItem() != sessionTreeView.getRoot()) {
                        if (!getStyleClass().contains("session-leaf-node")) getStyleClass().add("session-leaf-node");
                        getStyleClass().remove("session-root-node");
                        
                        setText(null); // 使用 HBox 内的 Label 显示名称
                        nameLabel.setText(item.getName());
                        
                        // 动态更新终端图标
                        Node terminalIcon = SvgUtils.createSvgIconNode(terminalIconData, "#000000");
                        // 设置负的左边距，使其进一步向左移动，从而与右侧图标对称，减小由于展开箭头造成的缩进
                        HBox.setMargin(terminalIcon, new javafx.geometry.Insets(0, 0, 0, -16));
                        
                        // hbox 结构：[terminalIcon, nameLabel, spacer, editBtn]
                        // 第 0 位固定为 terminalIcon
                        if (hbox.getChildren().size() == 3) {
                            // 初次：nameLabel/spacer/editBtn 已在，插入 icon 到头部
                            hbox.getChildren().add(0, terminalIcon);
                        } else {
                            // 复用时：替换头部 icon
                            hbox.getChildren().set(0, terminalIcon);
                        }
                        
                        // 消除默认的展开箭头占位，使得图标可以完全靠左
                        Node dNode = getDisclosureNode();
                        if (dNode != null) {
                            dNode.setVisible(false);
                            dNode.setManaged(false);
                        }
                        
                        // 移除树形结构的默认层级缩进，调整内边距
                        setStyle("-fx-indent: 0; -fx-padding: 4 4 4 4; -fx-alignment: center-left;");
                        
                        setContextMenu(contextMenu);
                        setGraphic(hbox);
                    } else {
                        // 根文件夹节点
                        if (!getStyleClass().contains("session-root-node")) getStyleClass().add("session-root-node");
                        getStyleClass().remove("session-leaf-node");
                        
                        Node dNode = getDisclosureNode();
                        if (dNode != null) {
                            dNode.setVisible(true);
                            dNode.setManaged(true);
                        }
                        setStyle("-fx-padding: 6 8 6 10; -fx-alignment: center-left;");
                        setGraphicTextGap(12.0);
                        setText(item.getName());
                        
                        ContextMenu folderMenu = new ContextMenu();
                        MenuItem connectAllItem = new MenuItem(I18nUtils.getString(I18nKeys.EXPLORER_MENU_CONNECT_ALL));
                        connectAllItem.setOnAction(e -> {
                            for (TreeItem<SessionConfig> child : getTreeItem().getChildren()) {
                                SessionConfig config = child.getValue();
                                if (config != null) {
                                    EventBusManager.post(new OpenSessionEvent(config));
                                }
                            }
                        });

                        MenuItem rootImportItem = new MenuItem("导入会话配置...");
                        rootImportItem.setOnAction(e -> {
                            javafx.stage.Stage stage = (javafx.stage.Stage) rootPane.getScene().getWindow();
                            SessionImportExportManager.importSessions(stage, () -> {
                                EventBusManager.post(new ShowExplorerViewEvent(ShowExplorerViewEvent.ViewType.SESSIONS));
                            });
                        });

                        MenuItem rootExportItem = new MenuItem("导出会话配置...");
                        rootExportItem.setOnAction(e -> {
                            javafx.stage.Stage stage = (javafx.stage.Stage) rootPane.getScene().getWindow();
                            String currentFolder = item.getName() != null ? item.getName() : AppConstants.DEFAULT_FOLDER;
                            SessionImportExportManager.exportSessions(currentFolder, stage, null);
                        });

                        folderMenu.getItems().addAll(connectAllItem, new SeparatorMenuItem(), rootImportItem, rootExportItem);
                        setContextMenu(folderMenu);
                        setGraphic(null);
                    }
                }
            }
        });
    }

    /**
     * 根据文件夹名称过滤并加载对应的会话列表到树形结构中。
     * @param folderName 要加载的文件夹名称
     */
    public void loadFolder(String folderName) {
        String displayFolderName = AppConstants.DEFAULT_FOLDER.equals(folderName) ? 
            I18nUtils.getBundle().getString("index.folder.default") : folderName;
        
        SessionConfig rootConfig = new SessionConfig();
        rootConfig.setName(displayFolderName);
        TreeItem<SessionConfig> rootItem = new TreeItem<>(rootConfig);
        rootItem.setExpanded(true);
        sessionTreeView.setRoot(rootItem);
        
        List<SessionConfig> sessions = SessionManager.loadSessions();
        for (SessionConfig session : sessions) {
            String f = session.getFolderName() != null ? session.getFolderName() : AppConstants.DEFAULT_FOLDER;
            if (f.equals(folderName)) {
                rootItem.getChildren().add(new TreeItem<>(session));
            }
        }
    }
    
    /**
     * 切换显示为会话列表视图。
     */
    public void showSessionsView() {
        sftpView.setVisible(false);
        sftpView.setManaged(false);
        sessionsView.setVisible(true);
        sessionsView.setManaged(true);
        EventBusManager.post(new com.jgl.bovinishell.core.event.ClearStatusBarEvent());
    }
    
    public void onSshSessionStatusChanged(com.jgl.bovinishell.core.event.SshSessionStatusEvent event) {
        if (event.getStatus() == com.jgl.bovinishell.core.event.SshSessionStatusEvent.Status.DISCONNECTED) {
            javafx.application.Platform.runLater(() -> {
                if (currentSftpWidget != null && currentSftpWidget.getSshService() == event.getSshService()) {
                    if (sftpView.isVisible()) {
                        EventBusManager.post(new ShowExplorerViewEvent(ShowExplorerViewEvent.ViewType.SESSIONS));
                    }
                }
            });
        }
    }
    
    /**
     * 切换显示为 SFTP 文件浏览器视图。
     */
    public void showSftpView() {
        sessionsView.setVisible(false);
        sessionsView.setManaged(false);
        sftpView.setVisible(true);
        sftpView.setManaged(true);
        if (currentSftpWidget != null && currentSftpWidget.getCurrentPath() != null) {
            EventBusManager.post(new com.jgl.bovinishell.core.event.SftpPathChangeEvent(currentSftpWidget.getCurrentPath(), currentSftpWidget));
        }
    }
    
    /**
     * 表示 currentSftpWidget 的字段。
     */
    private SftpBrowserWidget currentSftpWidget;
    
    /**
     * 执行 mountSftp 相关的操作逻辑。*/
    public void mountSftp(SftpBrowserWidget sftpWidget) {
        this.currentSftpWidget = sftpWidget;
        sftpContainer.getChildren().clear();
        if (sftpWidget != null) {
            VBox.setVgrow(sftpWidget, Priority.ALWAYS);
            sftpContainer.getChildren().add(sftpWidget);
            if (sftpWidget.getCurrentPath() != null) {
                EventBusManager.post(new com.jgl.bovinishell.core.event.SftpPathChangeEvent(sftpWidget.getCurrentPath(), sftpWidget));
            }
        } else {
            showSessionsView();
            EventBusManager.post(new com.jgl.bovinishell.core.event.SftpPathChangeEvent(null, null));
        }
    }
    
    /**
     * 执行 initSftpButtons 相关的操作逻辑。*/
    private void initSftpButtons() {
        if (sftpRefreshBtn != null) {
            sftpRefreshBtn.setGraphic(SvgUtils.createSvgIconNode(SvgUtils.parseSvg("/icon/refresh.svg"), AppConstants.COLOR_ICON_NORMAL, 16));
            sftpRefreshBtn.setOnAction(e -> {
                if (currentSftpWidget != null) currentSftpWidget.refresh();
            });
        }
        if (sftpUploadBtn != null) {
            sftpUploadBtn.setGraphic(SvgUtils.createSvgIconNode(SvgUtils.parseSvg("/icon/upload.svg"), AppConstants.COLOR_ICON_NORMAL, 16));
            sftpUploadBtn.setOnAction(e -> {
                if (currentSftpWidget != null) currentSftpWidget.uploadAction(sftpUploadBtn);
            });
        }
        if (sftpDownloadBtn != null) {
            sftpDownloadBtn.setGraphic(SvgUtils.createSvgIconNode(SvgUtils.parseSvg("/icon/download.svg"), AppConstants.COLOR_ICON_NORMAL, 16));
            sftpDownloadBtn.setOnAction(e -> {
                if (currentSftpWidget != null) currentSftpWidget.downloadSelectedToDesktop();
            });
        }
    }

    public void onShowExplorerView(ShowExplorerViewEvent event) {
        if (event.getViewType() == ShowExplorerViewEvent.ViewType.SESSIONS) {
            showSessionsView();
        } else if (event.getViewType() == ShowExplorerViewEvent.ViewType.SFTP) {
            showSftpView();
        }
    }

    public void onMountSftp(MountSftpEvent event) {
        mountSftp(event.getSftpBrowserWidget());
    }

    public void onFolderSwitched(FolderSwitchedEvent event) {
        loadFolder(event.getFolderName());
    }

    private static boolean isNodeOrChildOf(Object target, Node parent) {
        if (!(target instanceof Node)) return false;
        Node current = (Node) target;
        while (current != null) {
            if (current == parent) return true;
            current = current.getParent();
        }
        return false;
    }
}
