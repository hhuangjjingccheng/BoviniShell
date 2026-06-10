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
    @FXML private ToggleButton settingsBtn;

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

        // Settings icon
        if (settingsBtn != null) {
            settingsBtn.setText("⚙");
            settingsBtn.setContentDisplay(javafx.scene.control.ContentDisplay.TEXT_ONLY);
            settingsBtn.setMaxWidth(Double.MAX_VALUE); // stretch to fill parent width
            settingsBtn.setToggleGroup(mainController.getSidebarToggleGroup());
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
     * 点击“设置(Settings)”齿轮图标时触发。
     * 负责弹出系统级配置窗口（如多语言切换等），并处理重启刷新逻辑。
     */
    @FXML
    protected void onSettingsClick() {
        Dialog<String> dialog = new Dialog<>();
        dialog.setTitle(BUNDLE.getString("index.settings.title"));
        dialog.setHeaderText(BUNDLE.getString("index.settings.header"));

        ButtonType saveButtonType = new ButtonType(BUNDLE.getString("index.settings.btn.save"), ButtonBar.ButtonData.OK_DONE);
        dialog.getDialogPane().getButtonTypes().addAll(saveButtonType, ButtonType.CANCEL);

        GridPane grid = new GridPane();
        grid.setHgap(10);
        grid.setVgap(10);
        grid.setPadding(new Insets(20, 150, 10, 10));

        String zhLang = BUNDLE.getString("index.settings.lang.zh");
        String enLang = BUNDLE.getString("index.settings.lang.en");

        ComboBox<String> langComboBox = new ComboBox<>();
        langComboBox.getItems().addAll(zhLang, enLang);
        
        AppConfig config = AppConfigManager.loadConfig();
        if (AppConstants.LANG_EN_US.equals(config.getLanguage()) || "en".equals(config.getLanguage())) {
            langComboBox.getSelectionModel().select(enLang);
        } else {
            langComboBox.getSelectionModel().select(zhLang);
        }

        grid.add(new Label(BUNDLE.getString("index.settings.label.language")), 0, 0);
        grid.add(langComboBox, 1, 0);

        dialog.getDialogPane().setContent(grid);

        dialog.setResultConverter(dialogButton -> {
            if (dialogButton == saveButtonType) {
                return langComboBox.getValue();
            }
            return null;
        });

        Optional<String> result = dialog.showAndWait();
        result.ifPresent(lang -> {
            String newLang = lang.contains("English") || lang.equals(enLang) ? AppConstants.LANG_EN_US : AppConstants.LANG_ZH_CN;
            if (!newLang.equals(config.getLanguage())) {
                config.setLanguage(newLang);
                AppConfigManager.saveConfig(config);
                
                Alert alert = new Alert(Alert.AlertType.CONFIRMATION);
                alert.setTitle(BUNDLE.getString("index.settings.title"));
                alert.setHeaderText(null);
                alert.setContentText(BUNDLE.getString("index.settings.msg.restart"));
                
                ButtonType restartNowBtn = new ButtonType(BUNDLE.getString("index.settings.btn.restart_now"), ButtonBar.ButtonData.OK_DONE);
                ButtonType laterBtn = new ButtonType(BUNDLE.getString("index.settings.btn.later"), ButtonBar.ButtonData.CANCEL_CLOSE);
                alert.getButtonTypes().setAll(restartNowBtn, laterBtn);
                
                Optional<ButtonType> alertResult = alert.showAndWait();
                if (alertResult.isPresent() && alertResult.get() == restartNowBtn) {
                    if (AppConstants.LANG_EN_US.equals(newLang) || "en".equals(newLang)) {
                        Locale.setDefault(Locale.of("en", "US"));
                    } else {
                        Locale.setDefault(Locale.of("zh", "CN"));
                    }
                    ResourceBundle.clearCache();
                    
                    try {
                        // 重启前，关闭所有已打开的终端选项卡，以防后台线程残留
                        TabPane terminalTabPane = mainController.getTerminalAreaController().getTerminalTabPane();
                        for (Tab t : terminalTabPane.getTabs()) {
                            Event.fireEvent(t, new Event(Tab.CLOSED_EVENT));
                        }
                        terminalTabPane.getTabs().clear();
                        
                        // 重新加载全局布局和资源字典，刷新 UI
                        Scene scene = MobaxtermFXApplication.createMainScene();
                        Stage stage = (Stage) dialog.getDialogPane().getScene().getWindow();
                        stage.setScene(scene);
                    } catch (Exception ex) {
                        ex.printStackTrace();
                    }
                }
            }
        });
    }
}
