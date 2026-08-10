package com.jgl.bovinishell.controller;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import com.jgl.bovinishell.core.event.ShowExplorerViewEvent;
import com.jgl.bovinishell.core.EventBusManager;


import com.jgl.bovinishell.config.*;
import com.jgl.bovinishell.utils.I18nUtils;
import com.jgl.bovinishell.ui.icon.SvgIconData;
import com.jgl.bovinishell.utils.SvgUtils;
import com.jgl.bovinishell.utils.TooltipUtils;

import javafx.application.Platform;
import javafx.fxml.FXML;
import javafx.fxml.FXMLLoader;
import javafx.geometry.Pos;
import javafx.scene.Node;
import javafx.scene.control.*;
import javafx.scene.control.skin.MenuButtonSkin;
import javafx.scene.layout.HBox;
import javafx.scene.layout.Region;
import javafx.scene.layout.StackPane;
import javafx.geometry.Side;

import java.io.IOException;
import com.jgl.bovinishell.config.I18nKeys;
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

    @FXML private Region macWindowControlsPlaceholder;

    private double xOffset = 0;
    private double yOffset = 0;

    /**
     * 初始化顶栏。
     * @param mainController 主控制器
     */
    public void init(MainController mainController) {
        this.mainController = mainController;
        // AI 图标不再关联打开下拉菜单
        updateProjectDropdown(AppConstants.DEFAULT_FOLDER);

        if (macWindowControlsPlaceholder != null) {
            if (System.getProperty("os.name").toLowerCase().contains("mac")) {
                macWindowControlsPlaceholder.setManaged(true);
                macWindowControlsPlaceholder.setVisible(true);
            }
        }

        // 实现窗口拖拽
        if (projectDropdown != null && projectDropdown.getParent() != null) {
            Node topBarHBox = projectDropdown.getParent();
            topBarHBox.setOnMousePressed(event -> {
                xOffset = event.getSceneX();
                yOffset = event.getSceneY();
            });
            topBarHBox.setOnMouseDragged(event -> {
                if (topBarHBox.getScene() != null && topBarHBox.getScene().getWindow() != null) {
                    javafx.stage.Window window = topBarHBox.getScene().getWindow();
                    // 仅当窗口未处于全屏状态时才允许拖拽，但 JavaFX 原生没有提供可靠的原生全屏检查，所以这里直接设置坐标
                    window.setX(event.getScreenX() - xOffset);
                    window.setY(event.getScreenY() - yOffset);
                }
            });
        }

        if (moreBtn != null) {
            SvgIconData iconData = SvgUtils.parseSvg("/icon/more-vertical.svg");
            Node icon = SvgUtils.createSvgIconNode(iconData, AppConstants.COLOR_ICON_NORMAL, 18);
            moreBtn.setGraphic(icon);
            // 更多按钮使用 .icon-button (无内边距)
            // xOffset=-4 用于补偿 TooltipUtils 内部的宽度偏移
            // yOffset 用于修正 macOS 菜单栏导致 tooltip 被系统下推的问题
            TooltipUtils.setupSidebarTooltip(moreBtn, moreBtn.getTooltip(), javafx.geometry.Pos.CENTER_LEFT, -4);
        }

        // AI 图标在左上角，Tooltip 显示在图标右侧偏上（与左侧栏资源管理器一致）
        // StackPane 不是 Control，需要用 Tooltip.install + 手动定位
        if (topBarIconColumn != null) {
            final String TRANSPARENT_STYLE = "-fx-background-color: transparent; -fx-background-radius: 6; -fx-cursor: hand;";
            final String HOVER_STYLE = "-fx-background-color: -fx-bg-hover; -fx-background-radius: 6; -fx-cursor: hand;";
            final String PRESSED_STYLE = "-fx-background-color: -fx-bg-pressed; -fx-background-radius: 6; -fx-cursor: hand;";

            topBarIconColumn.setStyle(TRANSPARENT_STYLE);
            topBarIconColumn.setOnMouseEntered(e -> topBarIconColumn.setStyle(HOVER_STYLE));
            topBarIconColumn.setOnMouseExited(e -> topBarIconColumn.setStyle(TRANSPARENT_STYLE));
            topBarIconColumn.setOnMousePressed(e -> topBarIconColumn.setStyle(PRESSED_STYLE));
            topBarIconColumn.setOnMouseReleased(e -> {
                if (topBarIconColumn.isHover()) {
                    topBarIconColumn.setStyle(HOVER_STYLE);
                } else {
                    topBarIconColumn.setStyle(TRANSPARENT_STYLE);
                }
            });
            topBarIconColumn.setOnMouseClicked(e -> {
                if (e.getButton() == javafx.scene.input.MouseButton.PRIMARY && mainController != null) {
                    mainController.toggleAiCommandPalette();
                }
            });

            Tooltip aiTooltip = new Tooltip("BoviniShell AI");
            Tooltip.install(topBarIconColumn, aiTooltip);
            aiTooltip.setShowDelay(javafx.util.Duration.ZERO);
            aiTooltip.setHideDelay(javafx.util.Duration.ZERO);
            aiTooltip.setShowDuration(javafx.util.Duration.seconds(30));
            // CENTER_RIGHT 定位：显示在图标右侧，垂直居中偏上
            double gap = 7;
            aiTooltip.setOnShowing(evt -> {
                javafx.geometry.Bounds b = topBarIconColumn.localToScreen(topBarIconColumn.getBoundsInLocal());
                if (b != null) {
                    double x = b.getMaxX() + gap;
                    double y = b.getMinY() + (b.getHeight() / 2);
                    aiTooltip.setX(x);
                    aiTooltip.setY(y - 14);
                }
            });
            aiTooltip.setOnShown(evt -> {
                javafx.geometry.Bounds b = topBarIconColumn.localToScreen(topBarIconColumn.getBoundsInLocal());
                if (b != null) {
                    double x = b.getMaxX() + gap;
                    double y = b.getMinY() + (b.getHeight() / 2) - (aiTooltip.getHeight() / 2);
                    aiTooltip.setX(x);
                    aiTooltip.setY(y);
                }
            });
        }


        // ── 锁定按钮高度，防止 HBox 因高度重算引发纵向抖动 ──
        projectDropdown.setMinHeight(28);
        projectDropdown.setPrefHeight(28);
        projectDropdown.setMaxHeight(28);

        // ── 首次预构建菜单项，避免首次打开时白屏 ──
        buildDropdownItems();

        // ── 用 Platform.runLater 将 items 刷新推至下一帧执行 ──
        // 关键：避免 getItems().clear() 在 ":showing" 状态切换的同一帧内触发
        // 两次 layout reflow（clear → rebuild），导致按钮内容抖动向右下 1px
        projectDropdown.setOnShowing(e -> Platform.runLater(this::buildDropdownItems));

        // ── 监听 armed 状态，强制在 Java 布局层重置内部 label 偏移 ──
        // ButtonBase 子类 skin 在 layoutChildren() 中可能对 label 施加 (1,1) translate
        projectDropdown.armedProperty().addListener((obs, wasArmed, isArmed) -> {
            Node lbl = projectDropdown.lookup(".label");
            if (lbl != null) {
                lbl.setTranslateX(0);
                lbl.setTranslateY(0);
            }
        });

        // Debug trigger
        Platform.runLater(() -> {
            new Thread(() -> {
                try { Thread.sleep(2000); } catch (Exception e) {}
                Platform.runLater(() -> {
                    System.out.println("===> SIMULATING SETTINGS CLICK <===");
                    onSettingsClick();
                });
            }).start();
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
        Label badge = com.jgl.bovinishell.utils.MenuUtils.createProjectBadge(currentFolder);
        projectDropdown.setGraphic(badge);
    }

    /**
     * 构建下拉菜单项
     */
    private void buildDropdownItems() {
        if (projectDropdown == null) return;
        projectDropdown.getItems().clear();

        // 1. 新建会话
        Node openIcon = SvgUtils.createSvgIconNode(SvgUtils.parseSvg("/icon/computer.svg"), com.jgl.bovinishell.config.AppConstants.COLOR_ACTIVE, 14.0);
        MenuItem newSessionItem = com.jgl.bovinishell.utils.MenuUtils.createCustomMenuItem(I18nUtils.getString(I18nKeys.TOPBAR_NEW_SESSION), openIcon, this::onNewSessionClick);
        newSessionItem.getStyleClass().addAll("idea-menu-item-new-session", "idea-menu-first-item");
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
            projectDropdown.getItems().add(createFolderMenuItem(folder, false));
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
        java.util.List<String> inactiveFolders = new java.util.ArrayList<>();
        for (String folder : config.getFolders()) {
            if (!activeFolders.contains(folder)) {
                inactiveFolders.add(folder);
            }
        }

        for (int i = 0; i < inactiveFolders.size(); i++) {
            boolean isLast = (i == inactiveFolders.size() - 1);
            projectDropdown.getItems().add(createFolderMenuItem(inactiveFolders.get(i), isLast));
        }
    }

    private MenuItem createFolderMenuItem(String folder, boolean isLast) {
        String displayFolder = AppConstants.DEFAULT_FOLDER.equals(folder) ? I18nUtils.getString(I18nKeys.INDEX_FOLDER_DEFAULT) : folder;
        Label badge = com.jgl.bovinishell.utils.MenuUtils.createProjectBadge(folder);
        Label titleLabel = new Label(displayFolder);
        titleLabel.getStyleClass().add("idea-menu-title");

        HBox projectBox = new HBox(12, badge, titleLabel);
        projectBox.setAlignment(Pos.CENTER_LEFT);
        projectBox.getStyleClass().add("idea-menu-box");

        // 使用 CustomMenuItem 并设置 hideOnClick = false 以阻止右键点击时菜单消失
        javafx.scene.control.CustomMenuItem customMenuItem = new javafx.scene.control.CustomMenuItem(projectBox, false);
        customMenuItem.getStyleClass().add("idea-menu-item");
        if (isLast) {
            customMenuItem.getStyleClass().add("idea-menu-last-item");
            projectBox.getStyleClass().add("idea-menu-last-box");
        }

        projectBox.setOnMouseClicked(e -> {
            if (e.getButton() == javafx.scene.input.MouseButton.PRIMARY) {
                projectDropdown.setText(displayFolder);
                Label newBadge = com.jgl.bovinishell.utils.MenuUtils.createProjectBadge(folder);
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
                        com.jgl.bovinishell.utils.ThemeUtils.applyCurrentTheme(dialog);
                        dialog.setTitle("重命名文件夹");
                        dialog.setHeaderText(null);
                        dialog.setContentText("请输入新的文件夹名称：");
                        dialog.showAndWait().ifPresent(newName -> {
                            if (newName != null && !newName.trim().isEmpty() && !newName.equals(folder)) {
                                if (SessionManager.loadFolderNames().contains(newName)) {
                                    com.jgl.bovinishell.config.NotificationManager.addError("重命名失败", "文件夹名称已存在");
                                    return;
                                }
                                SessionManager.renameFolder(folder, newName);
                                
                                if (folder.equals(mainController.getTerminalAreaController().getCurrentFolder())) {
                                    mainController.switchFolder(newName);
                                }
                                mainController.refreshData();
                            }
                        });
                    });

                    deleteItem.setOnAction(deleteEvent -> {
                        projectDropdown.hide(); // 弹出对话框前先隐藏菜单

                        javafx.scene.control.Alert alert = new javafx.scene.control.Alert(javafx.scene.control.Alert.AlertType.CONFIRMATION);
                        com.jgl.bovinishell.utils.ThemeUtils.applyCurrentTheme(alert);
                        alert.setTitle("删除文件夹");
                        alert.setHeaderText(null);
                        alert.setContentText("确定要删除文件夹 [" + folder + "] 吗？(会话将被移至默认文件夹)");
                        alert.showAndWait().ifPresent(response -> {
                            if (response == javafx.scene.control.ButtonType.OK) {
                                SessionManager.deleteFolder(folder);
                                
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
        com.jgl.bovinishell.core.EventBusManager.post(new com.jgl.bovinishell.core.event.OpenNewSessionDialogEvent());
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

    /**
     * 根据激活状态锁定或解锁顶栏元素。
     * 未激活时，禁用项目切换和 AI 按钮，仅保留“设置”按钮可用。
     */
    public void setActivationState(boolean activated) {
        if (projectDropdown != null) {
            projectDropdown.setDisable(!activated);
        }
        if (topBarIconColumn != null) {
            topBarIconColumn.setDisable(!activated);
        }
    }
}
