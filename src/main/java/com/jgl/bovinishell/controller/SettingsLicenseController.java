package com.jgl.bovinishell.controller;

import com.jgl.bovinishell.utils.LicenseManager;
import com.jgl.bovinishell.utils.MachineUtils;
import javafx.beans.property.BooleanProperty;
import javafx.beans.property.SimpleBooleanProperty;
import javafx.event.ActionEvent;
import javafx.fxml.FXML;
import javafx.scene.control.Button;
import javafx.scene.control.Label;
import javafx.scene.control.TextArea;
import javafx.scene.control.TextField;
import javafx.scene.input.Clipboard;
import javafx.scene.input.ClipboardContent;
import javafx.scene.layout.VBox;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

public class SettingsLicenseController implements ISettingsPage {
    private static final Logger log = LoggerFactory.getLogger(SettingsLicenseController.class);

    @FXML private Label statusLabel;
    @FXML private TextField machineIdField;
    @FXML private Button copyBtn;
    @FXML private TextArea licenseArea;
    @FXML private Label msgLabel;
    @FXML private Button activateBtn;
    @FXML private VBox activationBox;

    private final BooleanProperty dirty = new SimpleBooleanProperty(false);
    
    private boolean originalActivatedState;

    public void init() {
        machineIdField.setText(MachineUtils.getMachineId());
        
        originalActivatedState = LicenseManager.isActivated();
        updateStatusLabel(originalActivatedState);
        
        licenseArea.textProperty().addListener((obs, oldVal, newVal) -> {
            msgLabel.setText("");
            if (newVal != null && !newVal.trim().isEmpty() && !originalActivatedState) {
                dirty.set(true);
            } else {
                dirty.set(false);
            }
        });
    }

    private void updateStatusLabel(boolean activated) {
        if (activated) {
            statusLabel.setText("已激活");
            statusLabel.setStyle("-fx-font-size: 14px; -fx-text-fill: #4caf50; -fx-font-weight: bold;");
            if (activationBox != null) {
                activationBox.setVisible(false);
                activationBox.setManaged(false);
            }
            licenseArea.setDisable(true);
            activateBtn.setDisable(true);
            msgLabel.setText("软件已成功激活。");
            msgLabel.setStyle("-fx-text-fill: #4caf50;");
        } else {
            statusLabel.setText("未激活");
            statusLabel.setStyle("-fx-font-size: 14px; -fx-text-fill: #e57373; -fx-font-weight: bold;");
            if (activationBox != null) {
                activationBox.setVisible(true);
                activationBox.setManaged(true);
            }
            licenseArea.setDisable(false);
            activateBtn.setDisable(false);
        }
    }

    @FXML
    private void onCopyMachineId(ActionEvent event) {
        Clipboard clipboard = Clipboard.getSystemClipboard();
        ClipboardContent content = new ClipboardContent();
        content.putString(machineIdField.getText());
        clipboard.setContent(content);
        msgLabel.setText("机器码已复制！");
        msgLabel.setStyle("-fx-text-fill: #4caf50;");
    }

    @FXML
    private void onActivate(ActionEvent event) {
        String key = licenseArea.getText();
        if (key == null || key.trim().isEmpty()) {
            msgLabel.setText("请输入激活密钥");
            msgLabel.setStyle("-fx-text-fill: #e57373;");
            return;
        }
        
        if (LicenseManager.activate(key)) {
            updateStatusLabel(true);
            originalActivatedState = true;
            dirty.set(false); // Applied immediately
            com.jgl.bovinishell.core.EventBusManager.post(new com.jgl.bovinishell.core.event.LicenseActivatedEvent());
        } else {
            msgLabel.setText("无效的激活密钥！");
            msgLabel.setStyle("-fx-text-fill: #e57373;");
        }
    }

    @Override
    public BooleanProperty dirtyProperty() {
        return dirty;
    }

    @Override
    public void applyChanges() {
        // Validation and save already happen in onActivate.
        // We can re-trigger here if the user didn't click "Activate" but just clicked "Apply" in the main dialog.
        if (dirty.get()) {
            onActivate(null);
        }
    }

    @Override
    public void cancelChanges() {
        licenseArea.clear();
        dirty.set(false);
        msgLabel.setText("");
    }
}
