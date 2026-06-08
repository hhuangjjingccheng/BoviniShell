package com.jgl.mobaxtermfx;

import javafx.fxml.FXML;
import javafx.scene.control.Label;
import javafx.scene.control.Tab;
import javafx.scene.control.TabPane;
import javafx.scene.layout.VBox;
import javafx.scene.control.TextArea;
import javafx.scene.input.KeyCode;
import javafx.event.Event;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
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
    
    // Map to store tabs grouped by folder name
    private Map<String, List<Tab>> folderTabsMap = new HashMap<>();
    private String currentFolder = "default";

    public void init(MainController mainController) {
        this.mainController = mainController;
        
        terminalTabPane.getTabs().addListener((javafx.collections.ListChangeListener.Change<? extends Tab> c) -> {
            boolean empty = terminalTabPane.getTabs().isEmpty();
            welcomeView.setVisible(empty);
            terminalTabPane.setVisible(!empty);
            
            // Only switch to sessions view if there are genuinely no tabs in the current folder,
            // avoiding flashes during switchFolder().
            if (empty) {
                List<Tab> currentTabs = folderTabsMap.get(currentFolder);
                if (currentTabs == null || currentTabs.isEmpty()) {
                    if (mainController.getExplorerPanelController() != null) {
                        mainController.getExplorerPanelController().showSessionsView();
                    }
                }
            }
        });
        
        welcomeView.setVisible(true);
        terminalTabPane.setVisible(false);
    }

    public TabPane getTerminalTabPane() {
        return terminalTabPane;
    }
    
    public void closeAllTerminals() {
        for (List<Tab> tabs : folderTabsMap.values()) {
            for (Tab t : tabs) {
                Event.fireEvent(t, new Event(Tab.CLOSED_EVENT));
            }
        }
        folderTabsMap.clear();
        terminalTabPane.getTabs().clear();
    }
    
    public void switchFolder(String folderName) {
        this.currentFolder = folderName;
        terminalTabPane.getTabs().clear();
        
        List<Tab> folderTabs = folderTabsMap.get(folderName);
        if (folderTabs != null && !folderTabs.isEmpty()) {
            terminalTabPane.getTabs().addAll(folderTabs);
            // Optionally select the last active tab or the first one
            terminalTabPane.getSelectionModel().select(folderTabs.get(0));
        }
    }

    public void openTerminalTab(SessionConfig config) {
        String folderName = config.getFolderName() != null ? config.getFolderName() : "default";
        
        // Ensure this folder is added to Top Tabs
        if (mainController.getFolderTabBarController() != null) {
            mainController.getFolderTabBarController().addActiveFolder(folderName);
        }

        int count = sessionCounts.getOrDefault(config.getName(), 0) + 1;
        sessionCounts.put(config.getName(), count);
        
        String tabName = count + " " + config.getName();
        Tab tab = new Tab(tabName);
        
        SshService sshService = new SshService();
        if (!sshService.connect(config)) {
            tab.setContent(new Label(BUNDLE.getString("index.err.connection_failed") + config.getHost() + "\n" + BUNDLE.getString("index.err.check_network")));
            addTabToFolder(folderName, tab);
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
            
            editorTab.setOnClosed(e -> {
                removeTabFromFolder(folderName, editorTab);
            });
            
            addTabToFolder(folderName, editorTab);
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
            removeTabFromFolder(folderName, tab);
        });
        
        addTabToFolder(folderName, tab);
    }
    
    private void addTabToFolder(String folderName, Tab tab) {
        folderTabsMap.computeIfAbsent(folderName, k -> new ArrayList<>()).add(tab);
        
        // If we are currently in this folder, show the tab immediately
        if (folderName.equals(currentFolder)) {
            terminalTabPane.getTabs().add(tab);
            terminalTabPane.getSelectionModel().select(tab);
        } else {
            // Otherwise automatically switch to this folder
            mainController.switchFolder(folderName);
        }
    }
    
    private void removeTabFromFolder(String folderName, Tab tab) {
        List<Tab> folderTabs = folderTabsMap.get(folderName);
        if (folderTabs != null) {
            folderTabs.remove(tab);
            
            // If the tab is closed while we are viewing its folder, 
            // JavaFX TabPane handles removing it from UI automatically,
            // but we must check if the folder is now completely empty
            if (folderTabs.isEmpty()) {
                folderTabsMap.remove(folderName);
                mainController.closeFolderIfEmpty(folderName);
            }
        }
    }
}
