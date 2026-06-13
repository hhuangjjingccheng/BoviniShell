package com.jgl.mobaxtermfx.controller;

import javafx.fxml.FXML;
import javafx.scene.control.ContentDisplay;
import javafx.scene.control.ToggleButton;

public class FarRightBarController {
    
    private MainController mainController;

    @FXML private ToggleButton keyManagerBtn;
    @FXML private ToggleButton noticeBtn;
    @FXML private ToggleButton systemInfoBtn;
    @FXML private javafx.scene.control.Button settingsBtn;

    public void init(MainController mainController) {
        this.mainController = mainController;
        if (keyManagerBtn != null) {
            com.jgl.mobaxtermfx.utils.SvgUtils.SvgIconData keyIconData = com.jgl.mobaxtermfx.utils.SvgUtils.parseSvg("/icon/key.svg");
            javafx.scene.Node keyIcon = com.jgl.mobaxtermfx.utils.SvgUtils.createSvgIconNode(keyIconData, "#7a7a7a", 22);
            keyManagerBtn.setGraphic(keyIcon);
            keyManagerBtn.setContentDisplay(ContentDisplay.GRAPHIC_ONLY);
            keyManagerBtn.setMaxWidth(Double.MAX_VALUE);
            keyManagerBtn.setToggleGroup(mainController.getSidebarToggleGroup());
        }

        if (noticeBtn != null) {
            com.jgl.mobaxtermfx.utils.SvgUtils.SvgIconData noticeIconData = com.jgl.mobaxtermfx.utils.SvgUtils.parseSvg("/icon/notice-active.svg");
            javafx.scene.Node noticeIcon = com.jgl.mobaxtermfx.utils.SvgUtils.createSvgIconNode(noticeIconData, "#7a7a7a", 22);
            noticeBtn.setGraphic(noticeIcon);
            noticeBtn.setContentDisplay(ContentDisplay.GRAPHIC_ONLY);
            noticeBtn.setMaxWidth(Double.MAX_VALUE);
            noticeBtn.setToggleGroup(mainController.getSidebarToggleGroup());
        }
        
        if (systemInfoBtn != null) {
            com.jgl.mobaxtermfx.utils.SvgUtils.SvgIconData sysIconData = com.jgl.mobaxtermfx.utils.SvgUtils.parseSvg("/icon/boxicons--computer.svg");
            javafx.scene.Node sysIcon = com.jgl.mobaxtermfx.utils.SvgUtils.createSvgIconNode(sysIconData, "#7a7a7a", 22);
            systemInfoBtn.setGraphic(sysIcon);
            systemInfoBtn.setContentDisplay(ContentDisplay.GRAPHIC_ONLY);
            systemInfoBtn.setMaxWidth(Double.MAX_VALUE);
            systemInfoBtn.setToggleGroup(mainController.getSidebarToggleGroup());
        }

        if (settingsBtn != null) {
            com.jgl.mobaxtermfx.utils.SvgUtils.SvgIconData settingsIconData = com.jgl.mobaxtermfx.utils.SvgUtils.parseSvg("/icon/setting.svg");
            javafx.scene.Node settingsIcon = com.jgl.mobaxtermfx.utils.SvgUtils.createSvgIconNode(settingsIconData, "#7a7a7a", 22);
            settingsBtn.setGraphic(settingsIcon);
            settingsBtn.setContentDisplay(ContentDisplay.GRAPHIC_ONLY);
            settingsBtn.setMaxWidth(Double.MAX_VALUE);
        }
    }

    @FXML
    protected void onSettingsClick() {
        if (mainController != null && mainController.getTopBarController() != null) {
            mainController.getTopBarController().onSettingsClick();
        }
    }

    @FXML
    protected void openKeyManager() {
        // We will open the Key Manager dialog here
        com.jgl.mobaxtermfx.plugin.keymanager.KeyManagerDialog.show(mainController);
    }

    @FXML
    protected void openNotice() {
        if (mainController != null) {
            mainController.toggleNotificationPanel();
        }
    }
    
    @FXML
    protected void openSystemInfo() {
        if (mainController != null) {
            mainController.toggleSystemInfoPanel();
        }
    }
}
