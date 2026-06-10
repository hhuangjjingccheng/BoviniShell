package com.jgl.mobaxtermfx;

import javafx.fxml.FXML;
import javafx.scene.control.ToggleButton;

public class FarRightBarController {
    
    private MainController mainController;

    @FXML private ToggleButton keyManagerBtn;

    public void init(MainController mainController) {
        this.mainController = mainController;
        if (keyManagerBtn != null) {
            keyManagerBtn.setToggleGroup(mainController.getSidebarToggleGroup());
        }
    }

    @FXML
    protected void openKeyManager() {
        // We will open the Key Manager dialog here
        com.jgl.mobaxtermfx.plugin.keymanager.KeyManagerDialog.show(mainController);
    }
}
