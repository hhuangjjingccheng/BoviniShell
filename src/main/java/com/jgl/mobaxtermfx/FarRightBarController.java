package com.jgl.mobaxtermfx;

import javafx.fxml.FXML;
import javafx.scene.control.Button;

public class FarRightBarController {
    
    private MainController mainController;

    public void init(MainController mainController) {
        this.mainController = mainController;
    }

    @FXML
    protected void openKeyManager() {
        // We will open the Key Manager dialog here
        com.jgl.mobaxtermfx.plugin.keymanager.KeyManagerDialog.show(mainController);
    }
}
