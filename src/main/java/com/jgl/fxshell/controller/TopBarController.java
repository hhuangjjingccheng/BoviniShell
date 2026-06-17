package com.jgl.fxshell.controller;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import com.jgl.fxshell.core.event.ShowExplorerViewEvent;
import com.jgl.fxshell.core.EventBusManager;


import com.jgl.fxshell.MobaxtermFXApplication;
import com.jgl.fxshell.config.*;
import com.jgl.fxshell.utils.I18nUtils;
import com.jgl.fxshell.utils.SvgUtils;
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
            SvgUtils.SvgIconData iconData = SvgUtils.parseSvg("/icon/more-vertical.svg");
            Node icon = SvgUtils.createSvgIconNode(iconData, "#7a7a7a", 18);
            moreBtn.setGraphic(icon);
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
        String initials = generateInitials(displayCurrentFolder);
        String bgColor = getBadgeColor(displayCurrentFolder);
        Label badge = new Label(initials);
        badge.getStyleClass().addAll("idea-menu-badge", bgColor);
        projectDropdown.setGraphic(badge);
    }

    /**
     * 构建下拉菜单项
     */
    private void buildDropdownItems() {
        if (projectDropdown == null) return;
        projectDropdown.getItems().clear();

        // 1. 新建会话
        Label openIcon = new Label(); 
        openIcon.setGraphic(SvgUtils.createSvgIconNode(
                SvgUtils.parseSvg("/icon/computer.svg"), "#4b89c9", 14.0));
        openIcon.getStyleClass().add("new-session-icon");
        Label openLabel = new Label(I18nUtils.getString(I18nKeys.TOPBAR_NEW_SESSION));
        HBox openBox = new HBox(openIcon, openLabel);
        openBox.setAlignment(Pos.CENTER_LEFT);
        MenuItem newSessionItem = new MenuItem();
        newSessionItem.setGraphic(openBox);
        newSessionItem.setOnAction(e -> onNewSessionClick());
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

    /**
     * 执行 createFolderMenuItem 相关的操作逻辑。*/
    private MenuItem createFolderMenuItem(String folder) {
        String displayFolder = AppConstants.DEFAULT_FOLDER.equals(folder) ? I18nUtils.getString(I18nKeys.INDEX_FOLDER_DEFAULT) : folder;
        
        String initials = generateInitials(displayFolder);
        String bgColor = getBadgeColor(displayFolder);

        Label badge = new Label(initials);
        badge.getStyleClass().addAll("idea-menu-badge", bgColor);

        Label titleLabel = new Label(displayFolder);
        titleLabel.getStyleClass().add("idea-menu-title");

        HBox projectBox = new HBox(12, badge, titleLabel);
        projectBox.setAlignment(Pos.CENTER_LEFT);
        
        MenuItem folderItem = new MenuItem();
        folderItem.setGraphic(projectBox);
        // MenuItem 默认为 hideOnClick=true
        folderItem.getStyleClass().add("idea-menu-item");
        
        folderItem.setOnAction(e -> {
            projectDropdown.setText(displayFolder);
            Label newBadge = new Label(initials);
            newBadge.getStyleClass().addAll("idea-menu-badge", bgColor);
            projectDropdown.setGraphic(newBadge);

            mainController.switchFolder(folder);
            EventBusManager.post(new ShowExplorerViewEvent(
                ShowExplorerViewEvent.ViewType.SESSIONS));
        });
        return folderItem;
    }

    /**
     * 执行 generateInitials 相关的操作逻辑。*/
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

    /**
     * 获取 BadgeColor 的值。返回 CSS 变量名。*/
    private String getBadgeColor(String name) {
        String[] classes = {"idea-badge-1", "idea-badge-2", "idea-badge-3", "idea-badge-4", "idea-badge-5", "idea-badge-6", "idea-badge-7", "idea-badge-8"};
        int hash = Math.abs(name.hashCode());
        return classes[hash % classes.length];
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
