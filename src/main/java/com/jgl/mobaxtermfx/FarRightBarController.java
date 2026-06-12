package com.jgl.mobaxtermfx;

import javafx.fxml.FXML;
import javafx.scene.control.ContentDisplay;
import javafx.scene.control.ToggleButton;

public class FarRightBarController {
    
    private MainController mainController;

    @FXML private ToggleButton keyManagerBtn;
    @FXML private ToggleButton noticeBtn;

    public void init(MainController mainController) {
        this.mainController = mainController;
        if (keyManagerBtn != null) {
            com.jgl.mobaxtermfx.utils.SvgUtils.SvgIconData keyIconData = com.jgl.mobaxtermfx.utils.SvgUtils.parseSvg("/icon/key.svg");
            javafx.scene.Node keyIcon = com.jgl.mobaxtermfx.utils.SvgUtils.createSvgIconNode(keyIconData, "#7a7a7a", 16.0);
            keyManagerBtn.setGraphic(keyIcon);
            keyManagerBtn.setContentDisplay(ContentDisplay.GRAPHIC_ONLY);
            keyManagerBtn.setMaxWidth(Double.MAX_VALUE);
            keyManagerBtn.setToggleGroup(mainController.getSidebarToggleGroup());
        }

        if (noticeBtn != null) {
            com.jgl.mobaxtermfx.utils.SvgUtils.SvgIconData noticeIconData = com.jgl.mobaxtermfx.utils.SvgUtils.parseSvg("/icon/notice-active.svg");
            javafx.scene.Node noticeIcon = com.jgl.mobaxtermfx.utils.SvgUtils.createSvgIconNode(noticeIconData, "#7a7a7a", 16.0);
            noticeBtn.setGraphic(noticeIcon);
            noticeBtn.setContentDisplay(ContentDisplay.GRAPHIC_ONLY);
            noticeBtn.setMaxWidth(Double.MAX_VALUE);
            noticeBtn.setToggleGroup(mainController.getSidebarToggleGroup());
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
}
