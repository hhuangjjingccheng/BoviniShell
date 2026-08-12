package com.jgl.bovinishell.controller;

import com.jgl.bovinishell.config.AppConstants;
import com.jgl.bovinishell.core.AppContext;
import com.jgl.bovinishell.core.EventBusManager;
import com.jgl.bovinishell.core.event.ShowExplorerViewEvent;
import com.jgl.bovinishell.core.event.ToggleToolWindowEvent;
import com.jgl.bovinishell.ui.ToolWindowManager;
import com.jgl.bovinishell.utils.SvgUtils;
import com.jgl.bovinishell.config.SessionImportExportManager;
import javafx.fxml.FXML;
import javafx.scene.Node;
import javafx.scene.control.ContentDisplay;
import javafx.scene.control.ContextMenu;
import javafx.scene.control.MenuItem;
import javafx.scene.control.SeparatorMenuItem;
import javafx.scene.control.ToggleButton;
import javafx.scene.layout.Region;
import com.jgl.bovinishell.utils.TooltipUtils;
import javafx.geometry.Pos;
import com.jgl.bovinishell.config.AppConfigManager;
import com.jgl.bovinishell.config.I18nKeys;
import com.jgl.bovinishell.core.event.OpenNewSessionDialogEvent;
import com.jgl.bovinishell.core.event.ToolWindowStateChangedEvent;
import com.jgl.bovinishell.ssh.SftpBrowserWidget;
import com.jgl.bovinishell.utils.I18nUtils;
import com.jgl.bovinishell.utils.ToastUtils;
import javafx.application.Platform;
import javafx.scene.control.Tab;
import javafx.scene.control.TabPane;
import javafx.stage.Stage;


/**
 * 最左侧导航栏控制器。
 * 负责应用级功能切换（如会话视图、设置弹窗等）。
 */
public class FarLeftBarController {
    /** 表示 mainController 的字段，用于跨组件通讯 */
    private MainController mainController;

    @FXML private ToggleButton folderBtn;
    @FXML private ToggleButton sftpBtn;
    @FXML private ToggleButton scriptBtn;

    /**
     * 初始化控制器。
     *
     * @param mainController 主控制器，用于跨组件通讯
     */
    public void init(MainController mainController) {
        this.mainController = mainController;
        // Modena 对 ToggleButton 渲染四层背景：shadow-highlight + outer-border + inner-border + body-color
        // 内联样式优先级最高，直接重写为单层透明 + 清除所有 insets，是彻底消除灯笼的唯一可靠方式
        final String TRANSPARENT_BTN_STYLE = "-fx-background-color: transparent; -fx-background-insets: 0; -fx-background-radius: 6; -fx-border-color: transparent; -fx-border-width: 0; -fx-border-radius: 6; -fx-border-insets: 0; -fx-padding: 0;";
        // 悬停时显示背景色，但不渲染 Modena 的外框线
        final String HOVER_BTN_STYLE = "-fx-background-color: -fx-bg-hover; -fx-background-insets: 0; -fx-background-radius: 6; -fx-border-color: transparent; -fx-border-width: 0; -fx-border-radius: 6; -fx-border-insets: 0; -fx-padding: 0;";
        final String PRESSED_BTN_STYLE = "-fx-background-color: -fx-bg-pressed; -fx-background-insets: 0; -fx-background-radius: 6; -fx-border-color: transparent; -fx-border-width: 0; -fx-border-radius: 6; -fx-border-insets: 0; -fx-padding: 0;";
        // 文件夹图标 — 统一使用 SvgUtils 渲染，与其他图标保持一致
        if (folderBtn != null) {
            Node folderIcon = SvgUtils.createSvgIconNode(
                SvgUtils.parseSvg("/icon/folder.svg"), "#FFFFFF", AppConfigManager.loadConfig().getSvgSize());
            folderBtn.setStyle(TRANSPARENT_BTN_STYLE);
            folderBtn.setGraphic(folderIcon);
            folderBtn.setContentDisplay(ContentDisplay.GRAPHIC_ONLY);
            folderBtn.setMinSize(30, 30);
            folderBtn.setPrefSize(30, 30);
            folderBtn.setMaxSize(30, 30);
            folderBtn.setSelected(true);
            folderBtn.setOnMouseEntered(e -> folderBtn.setStyle(HOVER_BTN_STYLE));
            folderBtn.setOnMouseExited(e -> folderBtn.setStyle(folderBtn.isSelected() ? PRESSED_BTN_STYLE : TRANSPARENT_BTN_STYLE));
            folderBtn.selectedProperty().addListener((obs, old, selected) -> {
                if (!folderBtn.isHover()) folderBtn.setStyle(selected ? PRESSED_BTN_STYLE : TRANSPARENT_BTN_STYLE);
            });
            TooltipUtils.setupSidebarTooltip(folderBtn, folderBtn.getTooltip(), Pos.CENTER_RIGHT);

            ContextMenu folderContextMenu = new ContextMenu();
            MenuItem newSessionItem = new MenuItem(I18nUtils.getString(I18nKeys.TOPBAR_NEW_SESSION));
            newSessionItem.setOnAction(e -> EventBusManager.post(new OpenNewSessionDialogEvent()));

            MenuItem importItem = new MenuItem("导入会话配置...");
            importItem.setOnAction(e -> {
                Stage stage = (Stage) folderBtn.getScene().getWindow();
                SessionImportExportManager.importSessions(stage, () -> mainController.refreshData());
            });

            MenuItem exportItem = new MenuItem("导出会话配置...");
            exportItem.setOnAction(e -> {
                Stage stage = (Stage) folderBtn.getScene().getWindow();
                String currentFolder = mainController.getTerminalAreaController() != null ? 
                    mainController.getTerminalAreaController().getCurrentFolder() : AppConstants.DEFAULT_FOLDER;
                SessionImportExportManager.exportSessions(currentFolder, stage, () -> mainController.refreshData());
            });

            folderContextMenu.getItems().addAll(newSessionItem, new SeparatorMenuItem(), importItem, exportItem);

            folderBtn.setOnContextMenuRequested(e -> {
                folderContextMenu.show(folderBtn, e.getScreenX(), e.getScreenY());
            });
        }
        
        // SFTP 图标
        if (sftpBtn != null) {
            Node sftpIcon = SvgUtils.createSvgIconNode(
                SvgUtils.parseSvg("/icon/sftp.svg"), "#FFFFFF", AppConfigManager.loadConfig().getSvgSize());
            sftpBtn.setStyle(TRANSPARENT_BTN_STYLE);
            sftpBtn.setGraphic(sftpIcon);
            sftpBtn.setContentDisplay(ContentDisplay.GRAPHIC_ONLY);
            sftpBtn.setMinSize(30, 30);
            sftpBtn.setPrefSize(30, 30);
            sftpBtn.setMaxSize(30, 30);
            sftpBtn.setOnMouseEntered(e -> sftpBtn.setStyle(HOVER_BTN_STYLE));
            sftpBtn.setOnMouseExited(e -> sftpBtn.setStyle(sftpBtn.isSelected() ? PRESSED_BTN_STYLE : TRANSPARENT_BTN_STYLE));
            sftpBtn.selectedProperty().addListener((obs, old, selected) -> {
                if (!sftpBtn.isHover()) sftpBtn.setStyle(selected ? PRESSED_BTN_STYLE : TRANSPARENT_BTN_STYLE);
            });
            TooltipUtils.setupSidebarTooltip(sftpBtn, sftpBtn.getTooltip(), Pos.CENTER_RIGHT);
        }

        // 脚本图标
        if (scriptBtn != null) {
            Node scriptIcon = SvgUtils.createSvgIconNode(
                SvgUtils.parseSvg("/icon/shell-solid.svg"), "#FFFFFF", AppConfigManager.loadConfig().getSvgSize());
            scriptBtn.setStyle(TRANSPARENT_BTN_STYLE);
            scriptBtn.setGraphic(scriptIcon);
            scriptBtn.setContentDisplay(ContentDisplay.GRAPHIC_ONLY);
            scriptBtn.setMinSize(30, 30);
            scriptBtn.setPrefSize(30, 30);
            scriptBtn.setMaxSize(30, 30);
            scriptBtn.setOnMouseEntered(e -> scriptBtn.setStyle(HOVER_BTN_STYLE));
            scriptBtn.setOnMouseExited(e -> scriptBtn.setStyle(scriptBtn.isSelected() ? PRESSED_BTN_STYLE : TRANSPARENT_BTN_STYLE));
            scriptBtn.selectedProperty().addListener((obs, old, selected) -> {
                if (!scriptBtn.isHover()) scriptBtn.setStyle(selected ? PRESSED_BTN_STYLE : TRANSPARENT_BTN_STYLE);
            });
            TooltipUtils.setupSidebarTooltip(scriptBtn, scriptBtn.getTooltip(), Pos.CENTER_RIGHT);
        }

        EventBusManager.subscribe(ShowExplorerViewEvent.class, this::onShowExplorerView);
        EventBusManager.subscribe(ToolWindowStateChangedEvent.class, e -> {
            Platform.runLater(() -> {
                if ("Explorer".equals(e.getToolWindowId())) {
                    if (folderBtn != null) folderBtn.setSelected(e.isVisible());
                } else if ("Sftp".equals(e.getToolWindowId())) {
                    if (sftpBtn != null) sftpBtn.setSelected(e.isVisible());
                } else if ("CommandEditor".equals(e.getToolWindowId())) {
                    if (scriptBtn != null) scriptBtn.setSelected(e.isVisible());
                }
            });
        });
    }

    /**
     * 加载文件夹配置。
     */
    public void loadFolders() {
    }

    /**
     * 显示会话资源管理器工具窗口。
     */
    @FXML
    protected void showSessionExplorer() {
        // 触发切换资源管理器窗口事件
        EventBusManager.post(new ToggleToolWindowEvent("Explorer"));
    }

    private boolean hasActiveConnectedSession() {
        try {
            MainController mc = mainController != null ? mainController : AppContext.getService(MainController.class);
            if (mc != null && mc.getTerminalAreaController() != null) {
                TabPane tabPane = mc.getTerminalAreaController().getTerminalTabPane();
                if (tabPane != null && !tabPane.getTabs().isEmpty()) {
                    for (Tab tab : tabPane.getTabs()) {
                        Object sftpObj = tab.getProperties().get("sftpBrowser");
                        if (sftpObj instanceof SftpBrowserWidget) {
                            SftpBrowserWidget widget = (SftpBrowserWidget) sftpObj;
                            if (widget.getSshService() != null && widget.getSshService().isConnected()) {
                                return true;
                            }
                        }
                    }
                }
            }
        } catch (Exception e) {
            // 忽略异常
        }
        return false;
    }

    private Node getWelcomeCenterOwnerNode() {
        try {
            MainController mc = mainController != null ? mainController : AppContext.getService(MainController.class);
            if (mc != null && mc.getTerminalAreaController() != null) {
                Node area = mc.getTerminalAreaController().getTerminalContentArea();
                if (area != null && area.getScene() != null) {
                    return area;
                }
            }
        } catch (Exception e) {
            // 忽略异常
        }
        return sftpBtn;
    }

    /**
     * 显示 SFTP 资源管理器工具窗口。
     */
    @FXML
    protected void showSftpExplorer() {
        if (!hasActiveConnectedSession()) {
            if (sftpBtn != null) sftpBtn.setSelected(false);
            Node owner = getWelcomeCenterOwnerNode();
            ToastUtils.showToast(owner, "暂无连接的会话。", false);
            return;
        }
        // 触发切换 SFTP 窗口事件
        EventBusManager.post(new ToggleToolWindowEvent("Sftp"));
    }

    /**
     * 切换命令编辑器工具窗口。
     */
    @FXML
    protected void toggleCommandEditor() {
        // 触发切换命令编辑器窗口事件
        EventBusManager.post(new ToggleToolWindowEvent("CommandEditor"));
    }

    /**
     * 处理显示资源管理器视图事件。
     *
     * @param event 显示资源管理器视图事件
     */
    public void onShowExplorerView(ShowExplorerViewEvent event) {
        if (event.getViewType() == ShowExplorerViewEvent.ViewType.SESSIONS) {
            AppContext.getService(ToolWindowManager.class).showToolWindow("Explorer");
        } else if (event.getViewType() == ShowExplorerViewEvent.ViewType.SFTP) {
            AppContext.getService(ToolWindowManager.class).showToolWindow("Sftp");
        }
    }
}
