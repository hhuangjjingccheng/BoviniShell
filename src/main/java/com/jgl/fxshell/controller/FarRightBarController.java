package com.jgl.fxshell.controller;

import com.jgl.fxshell.config.I18nKeys;
import com.jgl.fxshell.core.EventBusManager;
import com.jgl.fxshell.core.event.ToggleToolWindowEvent;
import com.jgl.fxshell.keymanager.KeyManagerDialog;
import com.jgl.fxshell.utils.I18nUtils;
import com.jgl.fxshell.utils.SvgUtils;
import javafx.fxml.FXML;
import javafx.fxml.FXMLLoader;
import javafx.scene.Node;
import javafx.scene.Scene;
import javafx.scene.control.Button;
import javafx.scene.control.ContentDisplay;
import javafx.scene.control.ToggleButton;
import javafx.scene.layout.BorderPane;
import javafx.stage.Modality;
import javafx.stage.Stage;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.io.IOException;

/**
 * 最右侧工具栏控制器，负责处理快捷系统信息面板按钮等的事件交互。
 */
public class FarRightBarController {
    private static final Logger log = LoggerFactory.getLogger(FarRightBarController.class);

    
    /**
     * 表示 mainController 的字段。
     */
    private MainController mainController;

    @FXML private ToggleButton keyManagerBtn;
    @FXML private ToggleButton noticeBtn;
    @FXML private ToggleButton systemInfoBtn;
    @FXML private Button settingsBtn;

    /**
     * 初始化控制器。
     * @param mainController 绑定的主界面控制器
     */
    public void init(MainController mainController) {
        this.mainController = mainController;
        if (keyManagerBtn != null) {
            SvgUtils.SvgIconData keyIconData = SvgUtils.parseSvg("/icon/key.svg");
            Node keyIcon = SvgUtils.createSvgIconNode(keyIconData, "#7a7a7a", 22);
            keyManagerBtn.setGraphic(keyIcon);
            keyManagerBtn.setContentDisplay(ContentDisplay.GRAPHIC_ONLY);
            keyManagerBtn.setMaxWidth(Double.MAX_VALUE);
            keyManagerBtn.setToggleGroup(mainController.getSidebarToggleGroup());
        }

        if (noticeBtn != null) {
            SvgUtils.SvgIconData noticeIconData = SvgUtils.parseSvg("/icon/notice-active.svg");
            Node noticeIcon = SvgUtils.createSvgIconNode(noticeIconData, "#7a7a7a", 22);
            noticeBtn.setGraphic(noticeIcon);
            noticeBtn.setContentDisplay(ContentDisplay.GRAPHIC_ONLY);
            noticeBtn.setMaxWidth(Double.MAX_VALUE);
            noticeBtn.setToggleGroup(mainController.getSidebarToggleGroup());
        }
        
        if (systemInfoBtn != null) {
            SvgUtils.SvgIconData sysIconData = SvgUtils.parseSvg("/icon/boxicons--computer.svg");
            Node sysIcon = SvgUtils.createSvgIconNode(sysIconData, "#7a7a7a", 22);
            systemInfoBtn.setGraphic(sysIcon);
            systemInfoBtn.setContentDisplay(ContentDisplay.GRAPHIC_ONLY);
            systemInfoBtn.setMaxWidth(Double.MAX_VALUE);
            systemInfoBtn.setToggleGroup(mainController.getSidebarToggleGroup());
        }

        if (settingsBtn != null) {
            SvgUtils.SvgIconData settingsIconData = SvgUtils.parseSvg("/icon/setting.svg");
            Node settingsIcon = SvgUtils.createSvgIconNode(settingsIconData, "#546E7A", 22);
            settingsBtn.setGraphic(settingsIcon);
            settingsBtn.setContentDisplay(ContentDisplay.GRAPHIC_ONLY);
            settingsBtn.setMaxWidth(Double.MAX_VALUE);
        }
    }

    /**
     * 执行 onSettingsClick 相关的操作逻辑。
     * 直接弹出设置面板。
     */
    @FXML
    protected void onSettingsClick() {
        try {
            FXMLLoader loader = new FXMLLoader(getClass().getResource("/fxml/settings-dialog.fxml"));
            loader.setResources(I18nUtils.getBundle());
            BorderPane page = loader.load();
            
            Stage dialogStage = new Stage();
            dialogStage.setTitle(I18nUtils.getString(I18nKeys.INDEX_SETTINGS_TITLE));
            dialogStage.initModality(Modality.WINDOW_MODAL);
            if (settingsBtn != null && settingsBtn.getScene() != null && settingsBtn.getScene().getWindow() != null) {
                dialogStage.initOwner(settingsBtn.getScene().getWindow());
            }
            
            Scene scene = new Scene(page);
            com.jgl.fxshell.utils.ThemeUtils.applyCurrentTheme(scene);
            dialogStage.setScene(scene);
            
            SettingsDialogController controller = loader.getController();
            controller.init();
            controller.selectMenu("System Settings"); // 默认选中系统设置
            
            dialogStage.showAndWait();
            
            if (mainController != null) {
                mainController.refreshData();
            }
        } catch (IOException e) {
            log.error("Exception occurred: ", e);
        }
    }

    /**
     * 执行 openKeyManager 相关的操作逻辑。
     */
    @FXML
    protected void openKeyManager() {
        // 我们将在此处打开密钥管理器对话框
        KeyManagerDialog.show();
    }

    @FXML
    protected void openNotice() {
        EventBusManager.post(new ToggleToolWindowEvent("Notification"));
    }

    /**
     * 执行 openSystemInfo 相关的操作逻辑。
     */
    @FXML
    protected void openSystemInfo() {
        EventBusManager.post(new ToggleToolWindowEvent("SystemInfo"));
    }
}
