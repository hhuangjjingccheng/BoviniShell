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


/**
 * 最左侧导航栏控制器。
 * 负责应用级功能切换（如会话视图、设置弹窗等）。
 */
public class FarLeftBarController {
    /** 绑定到国际化资源包，用于界面文字动态展示 */
    /**
     * 表示 mainController 的字段。
     */
    private MainController mainController;

    @FXML private ToggleButton folderBtn;
    @FXML private ToggleButton sftpBtn;
    @FXML private ToggleButton scriptBtn;

    /**
     * 初始化控制器。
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
                SvgUtils.parseSvg("/icon/folder.svg"), "#FFFFFF", com.jgl.bovinishell.config.AppConfigManager.loadConfig().getSvgSize());
            folderBtn.setStyle(TRANSPARENT_BTN_STYLE);
            folderBtn.setGraphic(folderIcon);
            folderBtn.setContentDisplay(ContentDisplay.GRAPHIC_ONLY);
            folderBtn.setMinSize(30, 30);
            folderBtn.setPrefSize(30, 30);
            folderBtn.setMaxSize(30, 30);
            folderBtn.setToggleGroup(mainController.getSidebarToggleGroup());
            folderBtn.setSelected(true);
            folderBtn.setOnMouseEntered(e -> folderBtn.setStyle(HOVER_BTN_STYLE));
            folderBtn.setOnMouseExited(e -> folderBtn.setStyle(folderBtn.isSelected() ? PRESSED_BTN_STYLE : TRANSPARENT_BTN_STYLE));
            folderBtn.selectedProperty().addListener((obs, old, selected) -> {
                if (!folderBtn.isHover()) folderBtn.setStyle(selected ? PRESSED_BTN_STYLE : TRANSPARENT_BTN_STYLE);
            });
            TooltipUtils.setupSidebarTooltip(folderBtn, folderBtn.getTooltip(), Pos.CENTER_RIGHT);

            ContextMenu folderContextMenu = new ContextMenu();
            MenuItem newSessionItem = new MenuItem(com.jgl.bovinishell.utils.I18nUtils.getString(com.jgl.bovinishell.config.I18nKeys.TOPBAR_NEW_SESSION));
            newSessionItem.setOnAction(e -> EventBusManager.post(new com.jgl.bovinishell.core.event.OpenNewSessionDialogEvent()));

            MenuItem importItem = new MenuItem("导入会话配置...");
            importItem.setOnAction(e -> {
                javafx.stage.Stage stage = (javafx.stage.Stage) folderBtn.getScene().getWindow();
                com.jgl.bovinishell.config.SessionImportExportManager.importSessions(stage, () -> mainController.refreshData());
            });

            MenuItem exportItem = new MenuItem("导出会话配置...");
            exportItem.setOnAction(e -> {
                javafx.stage.Stage stage = (javafx.stage.Stage) folderBtn.getScene().getWindow();
                String currentFolder = mainController.getTerminalAreaController() != null ? 
                    mainController.getTerminalAreaController().getCurrentFolder() : AppConstants.DEFAULT_FOLDER;
                com.jgl.bovinishell.config.SessionImportExportManager.exportSessions(currentFolder, stage, () -> mainController.refreshData());
            });

            folderContextMenu.getItems().addAll(newSessionItem, new javafx.scene.control.SeparatorMenuItem(), importItem, exportItem);

            folderBtn.setOnContextMenuRequested(e -> {
                folderContextMenu.show(folderBtn, e.getScreenX(), e.getScreenY());
            });
        }
        
        // SFTP 图标
        if (sftpBtn != null) {
            Node sftpIcon = SvgUtils.createSvgIconNode(
                SvgUtils.parseSvg("/icon/sftp.svg"), "#FFFFFF", com.jgl.bovinishell.config.AppConfigManager.loadConfig().getSvgSize());
            sftpBtn.setStyle(TRANSPARENT_BTN_STYLE);
            sftpBtn.setGraphic(sftpIcon);
            sftpBtn.setContentDisplay(ContentDisplay.GRAPHIC_ONLY);
            sftpBtn.setMinSize(30, 30);
            sftpBtn.setPrefSize(30, 30);
            sftpBtn.setMaxSize(30, 30);
            sftpBtn.setToggleGroup(mainController.getSidebarToggleGroup());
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
                SvgUtils.parseSvg("/icon/folder-and-script.svg"), "#FFFFFF", com.jgl.bovinishell.config.AppConfigManager.loadConfig().getSvgSize());
            scriptBtn.setStyle(TRANSPARENT_BTN_STYLE);
            scriptBtn.setGraphic(scriptIcon);
            scriptBtn.setContentDisplay(ContentDisplay.GRAPHIC_ONLY);
            scriptBtn.setMinSize(30, 30);
            scriptBtn.setPrefSize(30, 30);
            scriptBtn.setMaxSize(30, 30);
            scriptBtn.setToggleGroup(mainController.getSidebarToggleGroup());
            scriptBtn.setOnMouseEntered(e -> scriptBtn.setStyle(HOVER_BTN_STYLE));
            scriptBtn.setOnMouseExited(e -> scriptBtn.setStyle(scriptBtn.isSelected() ? PRESSED_BTN_STYLE : TRANSPARENT_BTN_STYLE));
            scriptBtn.selectedProperty().addListener((obs, old, selected) -> {
                if (!scriptBtn.isHover()) scriptBtn.setStyle(selected ? PRESSED_BTN_STYLE : TRANSPARENT_BTN_STYLE);
            });
            TooltipUtils.setupSidebarTooltip(scriptBtn, scriptBtn.getTooltip(), Pos.CENTER_RIGHT);
        }

        EventBusManager.subscribe(ShowExplorerViewEvent.class, this::onShowExplorerView);
    }
    /**
     * 加载当前配置的文件夹列表，并自动选中“默认”文件夹以展开主视图。
     */
    public void loadFolders() {
        // 已废弃的方法，保持为空或移除。
        // 为防止 MainController 调用，在此处留空。
    }

    /**
     * 点击“会话(Sessions)”图标时触发。
     * 作用是将主区域视图切换至会话浏览列表（默认页面）。
     */
    @FXML
    protected void showSessionExplorer() {
        if (folderBtn.isSelected()) {
            EventBusManager.post(new ShowExplorerViewEvent(ShowExplorerViewEvent.ViewType.SESSIONS));
            AppContext.getService(ToolWindowManager.class)
                .showToolWindow("Explorer");
        } else {
            AppContext.getService(ToolWindowManager.class)
                .hideToolWindow("Explorer");
        }
    }

    /**
     * 点击“SFTP”图标时触发。
     * 作用是将主区域视图切换至 SFTP 文件浏览器。
     */
    @FXML
    protected void showSftpExplorer() {
        if (sftpBtn.isSelected()) {
            EventBusManager.post(new ShowExplorerViewEvent(ShowExplorerViewEvent.ViewType.SFTP));
            AppContext.getService(ToolWindowManager.class)
                .showToolWindow("Explorer");
        } else {
            AppContext.getService(ToolWindowManager.class)
                .hideToolWindow("Explorer");
        }
    }

    /**
     * 切换底部命令编辑器的显示与隐藏
     */
    @FXML
    protected void toggleCommandEditor() {
        EventBusManager.post(new ToggleToolWindowEvent("CommandEditor"));
    }

    public void onShowExplorerView(ShowExplorerViewEvent event) {
        if (event.getViewType() == ShowExplorerViewEvent.ViewType.SESSIONS) {
            if (folderBtn != null && !folderBtn.isSelected()) {
                folderBtn.setSelected(true);
            }
        } else if (event.getViewType() == ShowExplorerViewEvent.ViewType.SFTP) {
            if (sftpBtn != null && !sftpBtn.isSelected()) {
                sftpBtn.setSelected(true);
            }
        }
    }
}
