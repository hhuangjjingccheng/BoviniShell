package com.jgl.mobaxtermfx;

import javafx.fxml.FXML;
import javafx.scene.control.*;
import javafx.scene.layout.GridPane;
import javafx.scene.layout.VBox;
import javafx.geometry.Insets;
import javafx.geometry.Pos;
import javafx.event.Event;
import javafx.scene.Scene;
import javafx.stage.Stage;
import javafx.fxml.FXMLLoader;

import java.util.List;
import java.util.Optional;
import java.util.ResourceBundle;
import java.util.Locale;

import com.jgl.mobaxtermfx.config.AppConfig;
import com.jgl.mobaxtermfx.config.AppConfigManager;
import com.jgl.mobaxtermfx.config.AppConstants;

/**
 * 最左侧导航栏控制器。
 * 负责应用级功能切换（如会话视图、设置弹窗等）。
 */
public class FarLeftBarController {
    /** 绑定到国际化资源包，用于界面文字动态展示 */
    private static final ResourceBundle BUNDLE = ResourceBundle.getBundle(AppConstants.RESOURCE_BUNDLE_NAME);
    private MainController mainController;

    @FXML private ToggleButton folderBtn;
    @FXML private ToggleButton scriptBtn;

    /**
     * 初始化控制器。
     * @param mainController 主控制器，用于跨组件通讯
     */
    public void init(MainController mainController) {
        this.mainController = mainController;

        // Folder icon — use Region with -fx-shape for perfect centering
        if (folderBtn != null) {
            javafx.scene.layout.Region folderIcon = new javafx.scene.layout.Region();
            folderIcon.setMinSize(18, 14);
            folderIcon.setPrefSize(18, 14);
            folderIcon.setMaxSize(18, 14);
            folderIcon.setStyle(
                "-fx-background-color: #7a7a7a;" +
                "-fx-shape: 'M4 20q-.825 0-1.412-.587T2 18V6q0-.825.588-1.412T4 4h6l2 2h8q.825 0 1.413.588T22 8v10q0 .825-.587 1.413T20 20z';"
            );
            folderBtn.setGraphic(folderIcon);
            folderBtn.setContentDisplay(javafx.scene.control.ContentDisplay.GRAPHIC_ONLY);
            folderBtn.setMaxWidth(Double.MAX_VALUE); // stretch to fill parent width
            folderBtn.setToggleGroup(mainController.getSidebarToggleGroup());
            folderBtn.setSelected(true);
        }

        // Script icon
        if (scriptBtn != null) {
            javafx.scene.Node scriptIcon = com.jgl.mobaxtermfx.utils.SvgUtils.createSvgIconNode(
                com.jgl.mobaxtermfx.utils.SvgUtils.parseSvg("/icon/folder-and-script.svg"), "#7a7a7a", 22.0);
            scriptBtn.setGraphic(scriptIcon);
            scriptBtn.setContentDisplay(javafx.scene.control.ContentDisplay.GRAPHIC_ONLY);
            scriptBtn.setMaxWidth(Double.MAX_VALUE);
            scriptBtn.setToggleGroup(mainController.getSidebarToggleGroup());
        }

    }
    public void loadFolders() {
        // Obsolete method, kept empty or removed.
        // Left empty just in case MainController calls it.
    }

    /**
     * 点击“会话(Sessions)”图标时触发。
     * 作用是将主区域视图切换至会话浏览列表（默认页面）。
     */
    @FXML
    protected void showSessionExplorer() {
        if (mainController != null && mainController.getExplorerPanelController() != null) {
            mainController.getExplorerPanelController().showSessionsView();
        }
    }

    /**
     * 切换底部命令编辑器的显示与隐藏
     */
    @FXML
    protected void toggleCommandEditor() {
        if (mainController != null && mainController.getCommandEditorController() != null) {
            boolean isVisible = mainController.getCommandEditorController().isCommandEditorVisible();
            mainController.getCommandEditorController().setCommandEditorVisible(!isVisible);
        }
    }

}
