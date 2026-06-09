package com.jgl.mobaxtermfx;

import javafx.fxml.FXML;
import javafx.scene.control.TextArea;
import javafx.scene.input.KeyCode;
import javafx.scene.input.KeyEvent;

import javafx.scene.control.ComboBox;
import javafx.scene.control.CheckMenuItem;
import javafx.scene.control.Tab;
import javafx.scene.control.TabPane;
import com.jgl.mobaxtermfx.ssh.SimpleTerminalWidget;

public class CommandEditorController {

    @FXML private TextArea commandTextArea;
    @FXML private ComboBox<String> sendTargetComboBox;
    @FXML private CheckMenuItem clearAfterSendCheck;
    @FXML private CheckMenuItem addCRCheck;

    private MainController mainController;

    public void init(MainController mainController) {
        this.mainController = mainController;
    }

    @FXML
    public void initialize() {
        sendTargetComboBox.getItems().addAll("当前会话", "全部会话");
        sendTargetComboBox.getSelectionModel().selectFirst();

        // 处理文本区域的键盘事件，按下 Command/Ctrl + Enter 发送
        commandTextArea.addEventFilter(KeyEvent.KEY_PRESSED, event -> {
            if (event.getCode() == KeyCode.ENTER && event.isShortcutDown()) {
                handleSendAction();
                event.consume(); // 阻止默认的换行行为
            }
        });
    }

    @FXML
    private void handleSendAction() {
        String command = commandTextArea.getText();
        if (command.isEmpty()) return;
        
        if (addCRCheck.isSelected() && !command.endsWith("\r")) {
            command += "\r";
        }
        
        String target = sendTargetComboBox.getValue();
        if ("当前会话".equals(target)) {
            sendToActiveTerminal(command);
        } else if ("全部会话".equals(target)) {
            sendToAllTerminals(command);
        }
        
        if (clearAfterSendCheck.isSelected()) {
            commandTextArea.clear();
        }
    }

    private void sendToActiveTerminal(String command) {
        if (mainController != null && mainController.getTerminalAreaController() != null) {
            TabPane tabPane = mainController.getTerminalAreaController().getTerminalTabPane();
            Tab activeTab = tabPane.getSelectionModel().getSelectedItem();
            if (activeTab != null && activeTab.getContent() instanceof SimpleTerminalWidget) {
                ((SimpleTerminalWidget) activeTab.getContent()).sendCommand(command);
            }
        }
    }

    private void sendToAllTerminals(String command) {
        if (mainController != null && mainController.getTerminalAreaController() != null) {
            TabPane tabPane = mainController.getTerminalAreaController().getTerminalTabPane();
            for (Tab tab : tabPane.getTabs()) {
                if (tab.getContent() instanceof SimpleTerminalWidget) {
                    ((SimpleTerminalWidget) tab.getContent()).sendCommand(command);
                }
            }
        }
    }
}
