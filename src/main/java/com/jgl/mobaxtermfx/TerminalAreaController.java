package com.jgl.mobaxtermfx;

import javafx.fxml.FXML;
import javafx.scene.control.Label;
import javafx.scene.control.Tab;
import javafx.scene.control.TabPane;
import javafx.scene.layout.VBox;
import javafx.scene.control.TextArea;
import javafx.scene.control.SplitPane;
import javafx.scene.input.KeyCode;
import java.util.HashMap;
import java.util.Map;
import java.util.ResourceBundle;

import com.jgl.mobaxtermfx.config.SessionConfig;
import com.jgl.mobaxtermfx.ssh.SshService;
import com.jgl.mobaxtermfx.ssh.SimpleTerminalWidget;
import com.jgl.mobaxtermfx.ssh.SftpBrowserWidget;

public class TerminalAreaController {
    private static final ResourceBundle BUNDLE = ResourceBundle.getBundle("messages");
    
    @FXML private VBox welcomeView;
    @FXML private TabPane terminalTabPane;
    
    private MainController mainController;
    private Map<String, Integer> sessionCounts = new HashMap<>();

    public void init(MainController mainController) {
        this.mainController = mainController;
        
        terminalTabPane.getTabs().addListener((javafx.collections.ListChangeListener.Change<? extends Tab> c) -> {
            boolean empty = terminalTabPane.getTabs().isEmpty();
            welcomeView.setVisible(empty);
            terminalTabPane.setVisible(!empty);
            
            if (empty) {
                mainController.getExplorerPanelController().showSessionsView();
            }
        });
        
        welcomeView.setVisible(true);
        terminalTabPane.setVisible(false);
    }

    public TabPane getTerminalTabPane() {
        return terminalTabPane;
    }

    public void openTerminalTab(SessionConfig config) {
        int count = sessionCounts.getOrDefault(config.getName(), 0) + 1;
        sessionCounts.put(config.getName(), count);
        
        String tabName = count + " " + config.getName();
        Tab tab = new Tab(tabName);
        
        SshService sshService = new SshService();
        if (!sshService.connect(config)) {
            tab.setContent(new Label(BUNDLE.getString("index.err.connection_failed") + config.getHost() + "\n" + BUNDLE.getString("index.err.check_network")));
            terminalTabPane.getTabs().add(tab);
            terminalTabPane.getSelectionModel().select(tab);
            return;
        }

        SimpleTerminalWidget terminal = new SimpleTerminalWidget(config, sshService);
        SftpBrowserWidget sftpBrowser = new SftpBrowserWidget(sshService);
        
        sftpBrowser.setEditCallback((filename, content, saveFn) -> {
            Tab editorTab = new Tab(BUNDLE.getString("index.tab.edit_prefix") + filename);
            TextArea textArea = new TextArea(content);
            textArea.getStyleClass().add("editor-area");
            editorTab.setContent(textArea);
            
            textArea.setOnKeyPressed(event -> {
                if (event.getCode() == KeyCode.S && event.isShortcutDown()) {
                    saveFn.accept(textArea.getText());
                    System.out.println(BUNDLE.getString("index.msg.save_requested"));
                    event.consume();
                }
            });
            
            terminalTabPane.getTabs().add(editorTab);
            terminalTabPane.getSelectionModel().select(editorTab);
        });
        
        // Use a Label as graphic to capture double click events
        Label tabLabel = new Label(tabName);
        tabLabel.setMaxWidth(Double.MAX_VALUE);
        tabLabel.setMaxHeight(Double.MAX_VALUE);
        tabLabel.setOnMouseClicked(event -> {
            if (event.getClickCount() == 2) {
                mainController.getExplorerPanelController().mountSftp(sftpBrowser);
                mainController.getExplorerPanelController().showSftpView();
            }
        });
        tab.setGraphic(tabLabel);
        tab.setText("");
        
        // Pass the sftpBrowser to the ExplorerPanel initially
        mainController.getExplorerPanelController().mountSftp(sftpBrowser);
        
        // The center area just shows the terminal
        tab.setContent(terminal);
        
        tab.setOnClosed(e -> {
            terminal.close();
            // Optional: reset SFTP to null if this tab was active
        });
        
        terminalTabPane.getTabs().add(tab);
        terminalTabPane.getSelectionModel().select(tab);
        
        // Handle selection change to mount corresponding SFTP?
        // For simplicity, we just mount the newly opened SFTP browser
        // A true IntelliJ-like UI tracks which terminal is active and switches the SFTP panel
        terminalTabPane.getSelectionModel().selectedItemProperty().addListener((obs, oldVal, newVal) -> {
            // We can add logic later to track which SFTP browser belongs to which Tab
        });
    }
}
