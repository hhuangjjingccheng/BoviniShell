package com.jgl.fxshell.controller;
import com.jgl.fxshell.core.event.FolderSwitchedEvent;
import com.jgl.fxshell.core.event.OpenSessionEvent;
import com.jgl.fxshell.core.event.ShowExplorerViewEvent;
import com.jgl.fxshell.core.EventBusManager;
import com.jgl.fxshell.core.event.MountSftpEvent;


import com.jgl.fxshell.config.AppConstants;
import com.jgl.fxshell.config.SessionConfig;
import com.jgl.fxshell.config.SessionManager;
import com.jgl.fxshell.ssh.SftpBrowserWidget;
import com.jgl.fxshell.utils.SvgUtils;
import javafx.fxml.FXML;
import javafx.scene.Node;
import javafx.scene.control.Button;
import javafx.scene.control.TreeCell;
import javafx.scene.control.TreeItem;
import javafx.scene.control.TreeView;
import javafx.scene.layout.Priority;
import javafx.scene.layout.StackPane;
import javafx.scene.layout.VBox;
import javafx.scene.shape.Rectangle;

import java.util.List;
import java.util.ResourceBundle;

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
        EventBusManager.register(this);
        
        Rectangle clip = new Rectangle();
        clip.setArcWidth(16);
        clip.setArcHeight(16);
        clip.widthProperty().bind(rootPane.widthProperty());
        clip.heightProperty().bind(rootPane.heightProperty());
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
        
        // 仅加载一次终端图标
        SvgUtils.SvgIconData terminalIconData = SvgUtils.parseSvg("/icon/terminal.svg");
        
        initSftpButtons();
        
        // 自定义 CellFactory 以显示图标和会话名称
        sessionTreeView.setCellFactory(tv -> new TreeCell<SessionConfig>() {
            @Override
            protected void updateItem(SessionConfig item, boolean empty) {
                super.updateItem(item, empty);
                if (empty || item == null) {
                    setText(null);
                    setGraphic(null);
                } else {
                    setText(item.getName());
                    // 仅为实际的服务器节点显示图标（根文件夹节点除外）
                    if (getTreeItem() != null && getTreeItem() != sessionTreeView.getRoot()) {
                        Node icon = SvgUtils.createSvgIconNode(terminalIconData, "#000000"); // 默认为黑色
                        setGraphic(icon);
                    } else {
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
            ResourceBundle.getBundle(AppConstants.RESOURCE_BUNDLE_NAME).getString("index.folder.default") : folderName;
        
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
        sessionsView.setVisible(true);
        sftpView.setVisible(false);
    }
    
    /**
     * 切换显示为 SFTP 文件浏览器视图。
     */
    public void showSftpView() {
        sessionsView.setVisible(false);
        sftpView.setVisible(true);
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
        VBox.setVgrow(sftpWidget, Priority.ALWAYS);
        sftpContainer.getChildren().add(sftpWidget);
    }
    
    /**
     * 执行 initSftpButtons 相关的操作逻辑。*/
    private void initSftpButtons() {
        if (sftpRefreshBtn != null) {
            sftpRefreshBtn.setGraphic(SvgUtils.createSvgIconNode(SvgUtils.parseSvg("/icon/refresh.svg"), "#7a7a7a", 16));
            sftpRefreshBtn.setOnAction(e -> {
                if (currentSftpWidget != null) currentSftpWidget.refresh();
            });
        }
        if (sftpUploadBtn != null) {
            sftpUploadBtn.setGraphic(SvgUtils.createSvgIconNode(SvgUtils.parseSvg("/icon/upload.svg"), "#7a7a7a", 16));
            sftpUploadBtn.setOnAction(e -> {
                if (currentSftpWidget != null) currentSftpWidget.uploadAction(sftpUploadBtn);
            });
        }
        if (sftpDownloadBtn != null) {
            sftpDownloadBtn.setGraphic(SvgUtils.createSvgIconNode(SvgUtils.parseSvg("/icon/download.svg"), "#7a7a7a", 16));
            sftpDownloadBtn.setOnAction(e -> {
                if (currentSftpWidget != null) currentSftpWidget.downloadSelectedToDesktop();
            });
        }
    }

    @com.google.common.eventbus.Subscribe
    public void onShowExplorerView(ShowExplorerViewEvent event) {
        if (event.getViewType() == ShowExplorerViewEvent.ViewType.SESSIONS) {
            showSessionsView();
        } else if (event.getViewType() == ShowExplorerViewEvent.ViewType.SFTP) {
            showSftpView();
        }
    }

    @com.google.common.eventbus.Subscribe
    public void onMountSftp(MountSftpEvent event) {
        mountSftp(event.getSftpBrowserWidget());
    }

    @com.google.common.eventbus.Subscribe
    public void onFolderSwitched(FolderSwitchedEvent event) {
        loadFolder(event.getFolderName());
    }
}
