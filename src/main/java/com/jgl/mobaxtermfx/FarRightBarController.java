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
            javafx.scene.layout.Region keyIcon = new javafx.scene.layout.Region();
            keyIcon.setMinSize(16, 16);
            keyIcon.setPrefSize(16, 16);
            keyIcon.setMaxSize(16, 16);
            keyIcon.setStyle(
                "-fx-background-color: #7a7a7a;" +
                "-fx-shape: 'M8 9a7 7 0 1 1 5.562 6.852L12 17.414a2 2 0 0 1-1.414.586H10a2 2 0 0 1-2 2a2 2 0 0 1-2 2H4a2 2 0 0 1-2-2v-2.586A2 2 0 0 1 2.586 16l5.562-5.562A7 7 0 0 1 8 9m7-3a1 1 0 1 0 0 2a1 1 0 0 1 1 1a1 1 0 1 0 2 0a3 3 0 0 0-3-3';"
            );
            keyManagerBtn.setGraphic(keyIcon);
            keyManagerBtn.setContentDisplay(ContentDisplay.GRAPHIC_ONLY);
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
