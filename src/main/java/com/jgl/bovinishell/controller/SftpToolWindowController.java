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

public class SftpToolWindowController {

    @FXML private VBox rootPane;
    @FXML private VBox sftpContainer;
    @FXML private Button sftpRefreshBtn;
    @FXML private Button sftpUploadBtn;
    @FXML private Button sftpDownloadBtn;
    @FXML private Button minimizeBtn;

    private SftpBrowserWidget currentSftpWidget;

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

    public void refreshActiveSftp() {
        SftpBrowserWidget latest = MountSftpEvent.getLatestWidget();
        if (latest != null) {
            mountSftp(latest);
        } else {
            tryGetActiveTabSftp();
        }
    }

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
            // ignore if ui not ready
        }
    }

    public void mountSftp(SftpBrowserWidget sftpWidget) {
        this.currentSftpWidget = sftpWidget;
        sftpContainer.getChildren().clear();
        if (sftpWidget != null && sftpWidget.getSshService() != null && sftpWidget.getSshService().isConnected()) {
            sftpContainer.setAlignment(javafx.geometry.Pos.TOP_LEFT);
            VBox.setVgrow(sftpWidget, Priority.ALWAYS);
            sftpContainer.getChildren().add(sftpWidget);
        } else {
            sftpContainer.setAlignment(javafx.geometry.Pos.CENTER);
            javafx.scene.control.Label emptyLabel = new javafx.scene.control.Label("暂无连接的会话。");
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
