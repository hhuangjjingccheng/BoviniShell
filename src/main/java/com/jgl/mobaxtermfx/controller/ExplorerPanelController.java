package com.jgl.mobaxtermfx.controller;

import javafx.fxml.FXML;
import javafx.scene.layout.VBox;
import javafx.scene.layout.StackPane;
import javafx.scene.control.Label;
import javafx.scene.control.TreeView;
import javafx.scene.control.TreeItem;
import java.util.List;
import com.jgl.mobaxtermfx.config.SessionConfig;
import com.jgl.mobaxtermfx.config.SessionManager;
import com.jgl.mobaxtermfx.ssh.SftpBrowserWidget;
import com.jgl.mobaxtermfx.ssh.SshService;
import com.jgl.mobaxtermfx.utils.SvgUtils;
import javafx.scene.control.TreeCell;
import javafx.scene.Node;
import javafx.scene.layout.Priority;

import com.jgl.mobaxtermfx.config.AppConstants;

/**
 * 左侧资源管理器控制器 (Explorer Panel)。
 * 包含“会话管理树(Sessions View)”和“SFTP 视图(SFTP View)”的切换与展示。
 */
public class ExplorerPanelController {
    @FXML private VBox sessionsView;
    @FXML private VBox sftpView;
    @FXML private TreeView<SessionConfig> sessionTreeView;
    @FXML private VBox sftpContainer;
    
    @FXML private javafx.scene.control.Button sftpRefreshBtn;
    @FXML private javafx.scene.control.Button sftpUploadBtn;
    @FXML private javafx.scene.control.Button sftpDownloadBtn;
    
    private MainController mainController;
    @FXML private StackPane rootPane;

    /**
     * 初始化左侧面板，绑定双击事件以打开会话。
     * @param mainController 主控制器
     */
    public void init(MainController mainController) {
        this.mainController = mainController;
        
        javafx.scene.shape.Rectangle clip = new javafx.scene.shape.Rectangle();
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
                    mainController.openSession(selectedItem.getValue());
                }
            }
        });
        
        // Load the terminal icon once
        SvgUtils.SvgIconData terminalIconData = SvgUtils.parseSvg("/icon/terminal.svg");
        
        initSftpButtons();
        
        // Custom CellFactory to display the icon and the session name
        sessionTreeView.setCellFactory(tv -> new TreeCell<SessionConfig>() {
            @Override
            protected void updateItem(SessionConfig item, boolean empty) {
                super.updateItem(item, empty);
                if (empty || item == null) {
                    setText(null);
                    setGraphic(null);
                } else {
                    setText(item.getName());
                    // Only show icon for actual server nodes (not the root folder node)
                    if (getTreeItem() != null && getTreeItem() != sessionTreeView.getRoot()) {
                        Node icon = SvgUtils.createSvgIconNode(terminalIconData, "#000000"); // default to black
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
            java.util.ResourceBundle.getBundle(AppConstants.RESOURCE_BUNDLE_NAME).getString("index.folder.default") : folderName;
        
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
    
    private SftpBrowserWidget currentSftpWidget;
    
    public void mountSftp(SftpBrowserWidget sftpWidget) {
        this.currentSftpWidget = sftpWidget;
        sftpContainer.getChildren().clear();
        VBox.setVgrow(sftpWidget, Priority.ALWAYS);
        sftpContainer.getChildren().add(sftpWidget);
    }
    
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
}
