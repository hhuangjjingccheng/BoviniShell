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

        if (noticeBtn != null) {
            javafx.scene.layout.Region noticeIcon = new javafx.scene.layout.Region();
            noticeIcon.setMinSize(16, 16);
            noticeIcon.setPrefSize(16, 16);
            noticeIcon.setMaxSize(16, 16);
            noticeIcon.setStyle(
                "-fx-background-color: #7a7a7a;" +
                "-fx-shape: 'M15.085 4.853a2.501 2.501 0 1 1 2.572 3.142A6 6 0 0 1 18 10v6h1c.55 0 1 .45 1 1s-.45 1-1 1h-4v1a3 3 0 0 1-6 0v-1H5c-.55 0-1-.45-1-1s.45-1 1-1h1v-6a6 6 0 0 1 5-5.917V3a1 1 0 0 1 2 0v1.083a6 6 0 0 1 2.085.77M12 20a1 1 0 0 0 1-1v-1h-2v1a1 1 0 0 0 1 1m-4-4h8v-6a4 4 0 1 0-8 0z';"
            );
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
