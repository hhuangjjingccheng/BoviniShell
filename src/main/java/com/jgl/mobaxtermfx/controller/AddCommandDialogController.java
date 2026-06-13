package com.jgl.mobaxtermfx.controller;

import com.jgl.mobaxtermfx.model.CommandItem;
import javafx.fxml.FXML;
import javafx.scene.control.CheckBox;
import javafx.scene.control.TextArea;
import javafx.scene.control.TextField;
import javafx.stage.Stage;

public class AddCommandDialogController {

    @FXML private TextField nameField;
    @FXML private TextArea commandArea;
    @FXML private CheckBox appendCrCheck;

    private boolean isOkClicked = false;
    private CommandItem commandItem;
    private Stage dialogStage;

    public void setDialogStage(Stage dialogStage) {
        this.dialogStage = dialogStage;
    }

    public boolean isOkClicked() {
        return isOkClicked;
    }

    public CommandItem getCommandItem() {
        return commandItem;
    }

    @FXML
    private void insertParam1() { insertParam("<参数1>"); }

    @FXML
    private void insertParam2() { insertParam("<参数2>"); }

    @FXML
    private void insertParam3() { insertParam("<参数3>"); }

    @FXML
    private void insertParam4() { insertParam("<参数4>"); }

    @FXML
    private void insertParam5() { insertParam("<参数5>"); }

    private void insertParam(String param) {
        int caretPosition = commandArea.getCaretPosition();
        commandArea.insertText(caretPosition, param);
        commandArea.requestFocus();
    }

    @FXML
    private void handleOk() {
        if (nameField.getText() == null || nameField.getText().trim().isEmpty()) {
            return; // Could show an error message here
        }
        commandItem = new CommandItem(
            nameField.getText().trim(),
            commandArea.getText() != null ? commandArea.getText() : "",
            appendCrCheck.isSelected()
        );
        isOkClicked = true;
        dialogStage.close();
    }

    @FXML
    private void handleCancel() {
        dialogStage.close();
    }
}
