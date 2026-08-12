package com.jgl.bovinishell.controller;

import com.jgl.bovinishell.config.AppConstants;
import com.jgl.bovinishell.core.AppContext;
import com.jgl.bovinishell.core.EventBusManager;
import com.jgl.bovinishell.core.event.MountSftpEvent;
import com.jgl.bovinishell.core.event.ToggleToolWindowEvent;
import com.jgl.bovinishell.ssh.SftpBrowserWidget;
import com.jgl.bovinishell.utils.SvgUtils;
import javafx.fxml.FXML;
import javafx.scene.control.Button;
import javafx.scene.control.Tab;
import javafx.scene.control.TabPane;
import javafx.scene.layout.Priority;
import javafx.scene.layout.VBox;
import javafx.geometry.Pos;
import javafx.scene.control.Label;

/**
 * SFTP 工具窗口控制器。
 * 负责管理 SFTP 浏览器的挂载、刷新、上传与下载操作。
 */
public class SftpToolWindowController {

    @FXML private VBox rootPane;
    @FXML private VBox sftpContainer;
    @FXML private Button sftpRefreshBtn;
    @FXML private Button sftpUploadBtn;
    @FXML private Button sftpDownloadBtn;
    @FXML private Button minimizeBtn;

    private SftpBrowserWidget currentSftpWidget;

    /**
     * 初始化 SFTP 工具窗口。
     * 订阅 SFTP 挂载事件，并设置各个操作按钮的图标及点击事件。
     */
    public void init() {
        EventBusManager.subscribe(MountSftpEvent.class, this::onMountSftp);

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

        refreshActiveSftp();
    }

    /**
     * 刷新当前活跃的 SFTP 浏览器视图。
     */
    public void refreshActiveSftp() {
        SftpBrowserWidget latest = MountSftpEvent.getLatestWidget();
        if (latest != null) {
            mountSftp(latest);
        } else {
            tryGetActiveTabSftp();
        }
    }

    /**
     * 尝试从当前激活的选项卡中获取并挂载 SFTP 浏览器。
     */
    public void tryGetActiveTabSftp() {
        try {
            MainController mainController = AppContext.getService(MainController.class);
            if (mainController != null && mainController.getTerminalAreaController() != null) {
                TabPane tabPane = mainController.getTerminalAreaController().getTerminalTabPane();
                if (tabPane != null) {
                    Tab selectedTab = tabPane.getSelectionModel().getSelectedItem();
                    if (selectedTab != null) {
                        Object sftpObj = selectedTab.getProperties().get("sftpBrowser");
                        if (sftpObj instanceof SftpBrowserWidget) {
                            mountSftp((SftpBrowserWidget) sftpObj);
                        }
                    }
                }
            }
        } catch (Exception e) {
            // 如果 UI 尚未就绪则忽略异常
        }
    }

    /**
     * 将指定的 SFTP 浏览器挂载到工具窗口中。
     *
     * @param sftpWidget 需要挂载的 SFTP 浏览器实例
     */
    public void mountSftp(SftpBrowserWidget sftpWidget) {
        this.currentSftpWidget = sftpWidget;
        sftpContainer.getChildren().clear();
        if (sftpWidget != null && sftpWidget.getSshService() != null && sftpWidget.getSshService().isConnected()) {
            sftpContainer.setAlignment(Pos.TOP_LEFT);
            VBox.setVgrow(sftpWidget, Priority.ALWAYS);
            sftpContainer.getChildren().add(sftpWidget);
        } else {
            sftpContainer.setAlignment(Pos.CENTER);
            Label emptyLabel = new Label("暂无连接的会话。");
            emptyLabel.setStyle("-fx-text-fill: -fx-color-text-muted; -fx-font-size: 14px;");
            sftpContainer.getChildren().add(emptyLabel);
        }
    }

    private void onMountSftp(MountSftpEvent event) {
        mountSftp(event.getSftpBrowserWidget());
    }

    @FXML
    private void minimizeSftp() {
        EventBusManager.post(new ToggleToolWindowEvent("Sftp"));
    }
}
