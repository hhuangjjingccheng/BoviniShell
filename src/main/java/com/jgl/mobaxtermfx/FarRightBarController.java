package com.jgl.mobaxtermfx;

import javafx.fxml.FXML;
import javafx.scene.control.ContentDisplay;
import javafx.scene.control.ToggleButton;

public class FarRightBarController {
    
    private MainController mainController;

    @FXML private ToggleButton keyManagerBtn;

    public void init(MainController mainController) {
        this.mainController = mainController;
        if (keyManagerBtn != null) {
            keyManagerBtn.setText("🔑");
            keyManagerBtn.setContentDisplay(ContentDisplay.TEXT_ONLY);
            keyManagerBtn.setMaxWidth(Double.MAX_VALUE);
            keyManagerBtn.setToggleGroup(mainController.getSidebarToggleGroup());
        }
    }

    @FXML
    protected void openKeyManager() {
        // We will open the Key Manager dialog here
        com.jgl.mobaxtermfx.plugin.keymanager.KeyManagerDialog.show(mainController);
    }
}
