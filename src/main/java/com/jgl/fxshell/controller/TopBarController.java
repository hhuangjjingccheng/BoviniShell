package com.jgl.fxshell.controller;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import com.jgl.fxshell.core.event.ShowExplorerViewEvent;
import com.jgl.fxshell.core.EventBusManager;


import com.jgl.fxshell.MobaxtermFXApplication;
import com.jgl.fxshell.config.*;
import com.jgl.fxshell.utils.I18nUtils;
import com.jgl.fxshell.ui.icon.SvgIconData;
import com.jgl.fxshell.utils.SvgUtils;
import com.jgl.fxshell.utils.TooltipUtils;
import com.jgl.fxshell.core.AppContext;

import com.jgl.fxshell.ui.theme.ThemeExtensionPoint;
import java.net.URL;
import javafx.event.Event;
import javafx.fxml.FXML;
import javafx.fxml.FXMLLoader;
import javafx.geometry.Insets;
import javafx.geometry.Pos;
import javafx.scene.Node;
import javafx.scene.Scene;
import javafx.scene.control.*;
import javafx.scene.layout.GridPane;
import javafx.scene.layout.HBox;
import javafx.scene.layout.StackPane;
import javafx.scene.layout.VBox;
import javafx.stage.Modality;
import javafx.geometry.Side;
import javafx.stage.Stage;
import javafx.scene.shape.Circle;
import com.jgl.fxshell.utils.ThemeUtils;

import java.io.IOException;
import com.jgl.fxshell.config.I18nKeys;
import java.util.*;

/**
 * 顶栏控制器 (Top Bar)。
 * 负责管理顶部的“文件夹项目下拉框”、新建文件夹、新建会话等入口。
 */

public class TopBarController {
    private static final Logger log = LoggerFactory.getLogger(TopBarController.class);

    /**
     * 表示 BUNDLE 的字段。
     */
    @FXML private MenuButton projectDropdown;
    @FXML private StackPane topBarIconColumn;
    @FXML private Button moreBtn;
    /**
     * 表示 mainController 的字段。
     */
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
            SvgIconData iconData = SvgUtils.parseSvg("/icon/more-vertical.svg");
            Node icon = SvgUtils.createSvgIconNode(iconData, AppConstants.COLOR_ICON_NORMAL, 18);
            moreBtn.setGraphic(icon);
            // 更多按钮在右上角，Tooltip 显示在按钮左侧偏上（与右侧栏通知按钮一致）
            TooltipUtils.setupSidebarTooltip(moreBtn, moreBtn.getTooltip(), javafx.geometry.Pos.CENTER_LEFT);
        }

        // AI 图标在左上角，Tooltip 显示在图标右侧偏上（与左侧栏资源管理器一致）
        // StackPane 不是 Control，需要用 Tooltip.install + 手动定位
        if (topBarIconColumn != null) {
            Tooltip aiTooltip = new Tooltip("Ai开发中。。。");
            Tooltip.install(topBarIconColumn, aiTooltip);
            aiTooltip.setShowDelay(javafx.util.Duration.ZERO);
            aiTooltip.setHideDelay(javafx.util.Duration.ZERO);
            aiTooltip.setShowDuration(javafx.util.Duration.seconds(30));
            // CENTER_RIGHT 定位：显示在图标右侧，垂直居中偏上
            double gap = -3;
            aiTooltip.setOnShowing(evt -> {
                javafx.geometry.Bounds b = topBarIconColumn.localToScreen(topBarIconColumn.getBoundsInLocal());
                if (b != null) {
                    double x = b.getMaxX() - 4 + gap;
                    double y = b.getMinY() + (b.getHeight() / 2);
                    aiTooltip.setX(x);
                    aiTooltip.setY(y - 14);
                }
            });
            aiTooltip.setOnShown(evt -> {
                javafx.geometry.Bounds b = topBarIconColumn.localToScreen(topBarIconColumn.getBoundsInLocal());
                if (b != null) {
                    double x = b.getMaxX() - 4 + gap;
                    double y = b.getMinY() + (b.getHeight() / 2) - (aiTooltip.getHeight() / 2);
                    aiTooltip.setX(x);
                    aiTooltip.setY(y);
                }
            });
        }


        projectDropdown.setOnShowing(e -> {
            buildDropdownItems();
        });
    }


    /**
     * 渲染并更新左上角的“项目文件夹下拉框”。
     * @param currentFolder 当前激活的文件夹
     */
    public void updateProjectDropdown(String currentFolder) {
        if (projectDropdown == null) return;
        String displayCurrentFolder = AppConstants.DEFAULT_FOLDER.equals(currentFolder) ? I18nUtils.getString(I18nKeys.INDEX_FOLDER_DEFAULT) : currentFolder;
        
        projectDropdown.setText(displayCurrentFolder);
        Label badge = com.jgl.fxshell.utils.MenuUtils.createProjectBadge(currentFolder);
        projectDropdown.setGraphic(badge);
    }

    /**
     * 构建下拉菜单项
     */
    private void buildDropdownItems() {
        if (projectDropdown == null) return;
        projectDropdown.getItems().clear();

        // 1. 新建会话
        Node openIcon = SvgUtils.createSvgIconNode(SvgUtils.parseSvg("/icon/computer.svg"), com.jgl.fxshell.config.AppConstants.COLOR_ACTIVE, 14.0);
        MenuItem newSessionItem = com.jgl.fxshell.utils.MenuUtils.createCustomMenuItem(I18nUtils.getString(I18nKeys.TOPBAR_NEW_SESSION), openIcon, this::onNewSessionClick);
        newSessionItem.getStyleClass().add("idea-menu-item-new-session");
        projectDropdown.getItems().addAll(newSessionItem);

        // 2. 已打开的项目
        projectDropdown.getItems().add(new SeparatorMenuItem());
        MenuItem openProjItem = new MenuItem();
        Label openProjLabel = new Label(I18nUtils.getString(I18nKeys.TOPBAR_OPENED_PROJECTS));
        openProjItem.setGraphic(openProjLabel);
        openProjItem.getStyleClass().add("idea-menu-header");
        openProjItem.setDisable(true);
        projectDropdown.getItems().add(openProjItem);

        Set<String> activeFolders = mainController.getFolderTabBarController().getActiveFolders();
        for (String folder : activeFolders) {
            projectDropdown.getItems().add(createFolderMenuItem(folder));
        }

        // 3. 除去已打开的全部项目
        projectDropdown.getItems().add(new SeparatorMenuItem());
        MenuItem allProjItem = new MenuItem();
        Label allProjLabel = new Label(I18nUtils.getString(I18nKeys.TOPBAR_ALL_PROJECTS));
        allProjItem.setGraphic(allProjLabel);
        allProjItem.getStyleClass().add("idea-menu-header");
        allProjItem.setDisable(true);
        projectDropdown.getItems().add(allProjItem);

        AppConfig config = AppConfigManager.loadConfig();
        for (String folder : config.getFolders()) {
            if (activeFolders.contains(folder)) {
                continue;
            }
            projectDropdown.getItems().add(createFolderMenuItem(folder));
        }
    }

    private MenuItem createFolderMenuItem(String folder) {
        String displayFolder = AppConstants.DEFAULT_FOLDER.equals(folder) ? I18nUtils.getString(I18nKeys.INDEX_FOLDER_DEFAULT) : folder;
        Label badge = com.jgl.fxshell.utils.MenuUtils.createProjectBadge(folder);
        Label titleLabel = new Label(displayFolder);
        titleLabel.getStyleClass().add("idea-menu-title");

        HBox projectBox = new HBox(12, badge, titleLabel);
        projectBox.setAlignment(Pos.CENTER_LEFT);

        // 使用 CustomMenuItem 并设置 hideOnClick = false 以阻止右键点击时菜单消失
        javafx.scene.control.CustomMenuItem customMenuItem = new javafx.scene.control.CustomMenuItem(projectBox, false);
        customMenuItem.getStyleClass().add("idea-menu-item");

        projectBox.setOnMouseClicked(e -> {
            if (e.getButton() == javafx.scene.input.MouseButton.PRIMARY) {
                projectDropdown.setText(displayFolder);
                Label newBadge = com.jgl.fxshell.utils.MenuUtils.createProjectBadge(folder);
                projectDropdown.setGraphic(newBadge);

                mainController.switchFolder(folder);
                EventBusManager.post(new ShowExplorerViewEvent(
                    ShowExplorerViewEvent.ViewType.SESSIONS));
                
                projectDropdown.hide(); // 左键点击后手动隐藏下拉菜单
            } else if (e.getButton() == javafx.scene.input.MouseButton.SECONDARY) {
                ContextMenu contextMenu = new ContextMenu();
                
                MenuItem connectItem = new MenuItem("连接");
                connectItem.setOnAction(connectEvent -> {
                    projectDropdown.hide();
                    java.util.List<SessionConfig> sessions = SessionManager.loadSessions();
                    for (SessionConfig sc : sessions) {
                        if (folder.equals(sc.getFolderName())) {
                            mainController.getTerminalAreaController().openTerminalTab(sc);
                        }
                    }
                });
                contextMenu.getItems().add(connectItem);

                if (!AppConstants.DEFAULT_FOLDER.equals(folder)) {
                    MenuItem renameItem = new MenuItem("重命名");
                    MenuItem deleteItem = new MenuItem("删除");

                    renameItem.setOnAction(renameEvent -> {
                        projectDropdown.hide(); // 弹出对话框前先隐藏菜单
                        javafx.scene.control.TextInputDialog dialog = new javafx.scene.control.TextInputDialog(folder);
                        dialog.setTitle("重命名文件夹");
                        dialog.setHeaderText(null);
                        dialog.setContentText("请输入新的文件夹名称：");
                        dialog.showAndWait().ifPresent(newName -> {
                            if (newName != null && !newName.trim().isEmpty() && !newName.equals(folder)) {
                                AppConfig config = AppConfigManager.loadConfig();
                                if (config.getFolders().contains(newName)) {
                                    com.jgl.fxshell.config.NotificationManager.addError("重命名失败", "文件夹名称已存在");
                                    return;
                                }
                                config.getFolders().set(config.getFolders().indexOf(folder), newName);
                                AppConfigManager.saveConfig(config);
                                java.util.List<SessionConfig> sessions = SessionManager.loadSessions();
                                for (SessionConfig sc : sessions) {
                                    if (folder.equals(sc.getFolderName())) {
                                        sc.setFolderName(newName);
                                    }
                                }
                                SessionManager.saveSessions(sessions);
                                
                                if (folder.equals(mainController.getTerminalAreaController().getCurrentFolder())) {
                                    mainController.switchFolder(newName);
                                }
                                mainController.refreshData();
                            }
                        });
                    });

                    deleteItem.setOnAction(deleteEvent -> {
                        projectDropdown.hide(); // 弹出对话框前先隐藏菜单
                        
                        if (mainController != null && mainController.getFolderTabBarController() != null &&
                            mainController.getFolderTabBarController().getActiveFolders().contains(folder)) {
                            javafx.scene.control.Alert alert = new javafx.scene.control.Alert(javafx.scene.control.Alert.AlertType.WARNING);
                            alert.setTitle("无法删除");
                            alert.setHeaderText(null);
                            alert.setContentText("文件夹已打开，请关闭后删除！");
                            alert.showAndWait();
                            return;
                        }

                        javafx.scene.control.Alert alert = new javafx.scene.control.Alert(javafx.scene.control.Alert.AlertType.CONFIRMATION);
                        alert.setTitle("删除文件夹");
                        alert.setHeaderText(null);
                        alert.setContentText("确定要删除文件夹 [" + folder + "] 吗？(会话将被移至默认文件夹)");
                        alert.showAndWait().ifPresent(response -> {
                            if (response == javafx.scene.control.ButtonType.OK) {
                                AppConfig config = AppConfigManager.loadConfig();
                                config.getFolders().remove(folder);
                                AppConfigManager.saveConfig(config);
                                
                                java.util.List<SessionConfig> sessions = SessionManager.loadSessions();
                                for (SessionConfig sc : sessions) {
                                    if (folder.equals(sc.getFolderName())) {
                                        sc.setFolderName(AppConstants.DEFAULT_FOLDER);
                                    }
                                }
                                SessionManager.saveSessions(sessions);
                                
                                if (folder.equals(mainController.getTerminalAreaController().getCurrentFolder())) {
                                    mainController.switchFolder(AppConstants.DEFAULT_FOLDER);
                                }
                                mainController.refreshData();
                            }
                        });
                    });

                    contextMenu.getItems().addAll(renameItem, deleteItem);
                }
                
                contextMenu.show(projectBox, e.getScreenX(), e.getScreenY());
            }
        });

        return customMenuItem;
    }


    /**
     * 触发“新建会话(New Session)”弹窗逻辑。
     * 包括基本信息（Host/Port/User）与高级认证（私钥/密码）的收集。
     */
    @FXML
    protected void onNewSessionClick() {
        try {
            FXMLLoader loader = new FXMLLoader(getClass().getResource("/fxml/new-session-dialog.fxml"));
            VBox page = loader.load();
            
            Stage dialogStage = new Stage();
            dialogStage.initModality(Modality.WINDOW_MODAL);
            if (projectDropdown.getScene() != null && projectDropdown.getScene().getWindow() != null) {
                dialogStage.initOwner(projectDropdown.getScene().getWindow());
            }
            
            Scene scene = new Scene(page);
            ThemeUtils.applyCurrentTheme(scene);
            dialogStage.setScene(scene);
            
            NewSessionDialogController controller = loader.getController();
            String defaultFolder = AppConstants.DEFAULT_FOLDER;
            if (mainController != null && mainController.getTerminalAreaController() != null) {
                defaultFolder = mainController.getTerminalAreaController().getCurrentFolder();
            }
            controller.setDialogStage(dialogStage, I18nUtils.getBundle(), defaultFolder);
            
            dialogStage.showAndWait();
            
            SessionConfig result = controller.getResult();
            if (result != null) {
                List<SessionConfig> sessions = SessionManager.loadSessions();
                sessions.add(result);
                SessionManager.saveSessions(sessions);
                if (mainController != null) {
                    mainController.refreshData();
                }
            }
        } catch (IOException e) {
            log.error("Exception occurred: ", e);
        }
    }

    /**
     * 点击“设置(Settings)”齿轮图标时触发。
     * 负责弹出系统级配置窗口（如多语言切换等），并处理重启刷新逻辑。
     */
    @FXML
    public void onSettingsClick() {
        try {
            FXMLLoader loader = new FXMLLoader(getClass().getResource("/fxml/more-menu.fxml"));
            loader.setResources(I18nUtils.getBundle());
            ContextMenu contextMenu = loader.load();
            
            MoreMenuController controller = loader.getController();
            if (projectDropdown.getScene() != null && projectDropdown.getScene().getWindow() != null) {
                controller.setOwnerWindow(projectDropdown.getScene().getWindow());
            }
            if (mainController != null) {
                controller.setOnSettingsClosedCallback(() -> mainController.refreshData());
            }
            
            if (moreBtn != null) {
                contextMenu.show(moreBtn, Side.BOTTOM, 0, 0);
            }
        } catch (IOException e) {
            log.error("Exception occurred: ", e);
        }
    }
}
