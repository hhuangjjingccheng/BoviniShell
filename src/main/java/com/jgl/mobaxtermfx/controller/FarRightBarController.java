package com.jgl.mobaxtermfx.controller;

import com.jgl.mobaxtermfx.plugin.keymanager.KeyManagerDialog;
import com.jgl.mobaxtermfx.utils.SvgUtils;
import javafx.fxml.FXML;
import javafx.scene.Node;
import javafx.scene.control.Button;
import javafx.scene.control.ContentDisplay;
import javafx.scene.control.ToggleButton;

/**
 * 最右侧工具栏控制器，负责处理快捷系统信息面板按钮等的事件交互。
 */
public class FarRightBarController {
    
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
            Node settingsIcon = SvgUtils.createSvgIconNode(settingsIconData, "#7a7a7a", 22);
            settingsBtn.setGraphic(settingsIcon);
            settingsBtn.setContentDisplay(ContentDisplay.GRAPHIC_ONLY);
            settingsBtn.setMaxWidth(Double.MAX_VALUE);
        }
    }

    /**
     * 执行 onSettingsClick 相关的操作逻辑。
     */
    @FXML
    protected void onSettingsClick() {
        if (mainController != null && mainController.getTopBarController() != null) {
            mainController.getTopBarController().onSettingsClick();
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

    /**
     * 执行 openNotice 相关的操作逻辑。
     */
    @FXML
    protected void openNotice() {
        if (mainController != null) {
            mainController.toggleNotificationPanel();
        }
    }

    /**
     * 执行 openSystemInfo 相关的操作逻辑。
     */
    @FXML
    protected void openSystemInfo() {
        if (mainController != null) {
            mainController.toggleSystemInfoPanel();
        }
    }
}
