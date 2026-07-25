package com.jgl.fxshell.core;

import com.jgl.fxshell.config.AppConstants;
import com.jgl.fxshell.config.I18nKeys;
import com.jgl.fxshell.config.SessionConfig;
import com.jgl.fxshell.controller.MainController;
import com.jgl.fxshell.core.event.MountSftpEvent;
import com.jgl.fxshell.core.event.ShowExplorerViewEvent;
import com.jgl.fxshell.model.TerminalModel;
import com.jgl.fxshell.ssh.JediTerminalWidget;
import com.jgl.fxshell.ssh.SftpBrowserWidget;
import com.jgl.fxshell.ssh.SshService;
import com.jgl.fxshell.utils.I18nUtils;
import javafx.application.Platform;
import javafx.event.Event;
import javafx.scene.control.*;
import javafx.scene.input.KeyCode;
import javafx.scene.input.KeyCodeCombination;
import javafx.scene.input.KeyCombination;
import javafx.scene.layout.HBox;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.util.ArrayList;
import java.util.List;

/**
 * 负责管理终端会话的创建、关闭以及多文件夹隔离逻辑。
 */
public class TerminalSessionManager {
    private static final Logger log = LoggerFactory.getLogger(TerminalSessionManager.class);

    private final TerminalModel model;
    private final TabPane terminalTabPane;
    private final MainController mainController;

    public TerminalSessionManager(TerminalModel model, TabPane terminalTabPane, MainController mainController) {
        this.model = model;
        this.terminalTabPane = terminalTabPane;
        this.mainController = mainController;
    }

    public void closeAllTerminals() {
        for (List<Tab> tabs : model.getFolderTabsMap().values()) {
            for (Tab t : tabs) {
                Event.fireEvent(t, new Event(Tab.CLOSED_EVENT));
            }
        }
        model.getFolderTabsMap().clear();
        terminalTabPane.getTabs().clear();
    }

    public void closeFolderTerminals(String folderName) {
        List<Tab> folderTabs = new ArrayList<>(model.getFolderTabsMap().getOrDefault(folderName, new ArrayList<>()));
        for (Tab t : folderTabs) {
            terminalTabPane.getTabs().remove(t);
            if (t.getOnClosed() != null) {
                t.getOnClosed().handle(new Event(Tab.CLOSED_EVENT));
            } else {
                Event.fireEvent(t, new Event(Tab.CLOSED_EVENT));
            }
        }
    }
    
    public void closeSessionTerminals(String sessionName) {
        List<Tab> tabsToClose = new ArrayList<>();
        for (List<Tab> folderTabs : model.getFolderTabsMap().values()) {
            for (Tab t : folderTabs) {
                if (sessionName.equals(t.getProperties().get("serverName"))) {
                    tabsToClose.add(t);
                }
            }
        }
        for (Tab t : tabsToClose) {
            terminalTabPane.getTabs().remove(t);
            if (t.getOnClosed() != null) {
                t.getOnClosed().handle(new Event(Tab.CLOSED_EVENT));
            } else {
                Event.fireEvent(t, new Event(Tab.CLOSED_EVENT));
            }
        }
    }
    
    public boolean hasActiveSessions(String folderName) {
        return model.getFolderTabsMap().containsKey(folderName) && !model.getFolderTabsMap().get(folderName).isEmpty();
    }

    public void switchFolder(String folderName) {
        model.setSwitchingFolder(true);
        try {
            model.setCurrentFolder(folderName);
            terminalTabPane.getTabs().clear();
            
            List<Tab> folderTabs = model.getFolderTabsMap().get(folderName);
            if (folderTabs != null && !folderTabs.isEmpty()) {
                terminalTabPane.getTabs().addAll(folderTabs);
                terminalTabPane.getSelectionModel().select(folderTabs.get(0));
            }
        } finally {
            model.setSwitchingFolder(false);
        }
    }

    public void openTerminalTab(SessionConfig config) {
        String folderName = config.getFolderName() != null ? config.getFolderName() : AppConstants.DEFAULT_FOLDER;
        
        if (mainController != null && mainController.getFolderTabBarController() != null) {
            mainController.getFolderTabBarController().addActiveFolder(folderName);
        }

        int count = model.getSessionCounts().getOrDefault(config.getName(), 0) + 1;
        model.getSessionCounts().put(config.getName(), count);
        
        Tab tab = new Tab(config.getName());
        tab.getProperties().put("tabNumber", String.valueOf(count));
        tab.getProperties().put("tabType", AppConstants.TAB_TYPE_TERMINAL);
        tab.getProperties().put("serverName", config.getName());
        
        setupTabContextMenu(tab, config, folderName);
        
        SshService sshService = new SshService();
        tab.getProperties().put("sshService", sshService);
        
        tab.setOnClosed(e -> {
            try {
                JediTerminalWidget widget = (JediTerminalWidget) tab.getProperties().get("terminalWidget");
                if (widget != null) {
                    widget.close();
                }
                
                SftpBrowserWidget sftpBrowser = (SftpBrowserWidget) tab.getProperties().get("sftpBrowser");
                if (sftpBrowser != null) {
                    sftpBrowser.shutdown();
                    
                    List<Tab> tabsToClose = new ArrayList<>();
                    for (List<Tab> folderTabsList : model.getFolderTabsMap().values()) {
                        for (Tab t2 : folderTabsList) {
                            if (AppConstants.TAB_TYPE_EDITOR.equals(t2.getProperties().get("tabType")) && 
                                sftpBrowser.equals(t2.getProperties().get("sftpBrowser"))) {
                                tabsToClose.add(t2);
                            }
                        }
                    }
                    
                    for (Tab t2 : tabsToClose) {
                        terminalTabPane.getTabs().remove(t2);
                        removeTabFromFolder(folderName, t2);
                    }
                }
                
                if (sshService != null) {
                    sshService.disconnect();
                }
                
                String configName = config.getName();
                if (model.getSessionCounts().containsKey(configName)) {
                    int newCount = model.getSessionCounts().get(configName) - 1;
                    if (newCount <= 0) {
                        model.getSessionCounts().remove(configName);
                    } else {
                        model.getSessionCounts().put(configName, newCount);
                    }
                }
            } catch (Exception ex) {
                log.error("Error during tab cleanup", ex);
            } finally {
                removeTabFromFolder(folderName, tab);
            }
        });

        ProgressIndicator progress = new ProgressIndicator();
        progress.setMaxSize(24, 24);
        Label loadingLabel = new Label(" 正在连接 " + config.getHost() + "...");
        HBox loadingBox = new HBox(10, progress, loadingLabel);
        loadingBox.setAlignment(javafx.geometry.Pos.CENTER);
        tab.setContent(loadingBox);
        
        addTabToFolder(folderName, tab);

        java.util.concurrent.CompletableFuture.<Boolean>supplyAsync(() -> {
            try {
                return sshService.connect(config);
            } catch (Exception e) {
                log.error("Failed to connect to SSH server", e);
                return false;
            }
        }).thenAcceptAsync(connected -> {
            if (Boolean.FALSE.equals(connected)) {
                tab.setContent(new Label(I18nUtils.getString(I18nKeys.INDEX_ERR_CONNECTION_FAILED) + " " + config.getHost()));
                return;
            }

            JediTerminalWidget terminal = new JediTerminalWidget(config, sshService);
            tab.getProperties().put("terminalWidget", terminal);
            
            SftpBrowserWidget sftpBrowser = new SftpBrowserWidget(sshService);
            tab.getProperties().put("sftpBrowser", sftpBrowser);
            
            sftpBrowser.setEditCallback((filename, content, saveFn) -> {
                Tab editorTab = com.jgl.fxshell.core.TerminalEditorFactory.createEditorTab(
                    config.getName(), filename, content, sftpBrowser, sshService, saveFn,
                    () -> {}
                );
                editorTab.setOnClosed(ev -> {
                    try {
                        // In case we add more cleanup here in the future
                    } finally {
                        removeTabFromFolder(model.getCurrentFolder(), editorTab);
                    }
                });
                addTabToFolder(model.getCurrentFolder(), editorTab);
            });
            
            Runnable onDoubleClick = () -> {
                EventBusManager.post(new MountSftpEvent(sftpBrowser));
                EventBusManager.post(new ShowExplorerViewEvent(ShowExplorerViewEvent.ViewType.SFTP));
                com.jgl.fxshell.core.AppContext.getService(com.jgl.fxshell.ui.ToolWindowManager.class).showToolWindow("Explorer");
            };
            tab.getProperties().put("onDoubleClick", onDoubleClick);
            
            EventBusManager.post(new MountSftpEvent(sftpBrowser));
            
            tab.setContent(terminal);
            terminal.requestFocus();
            terminal.requestFocusInSwing();
        }, Platform::runLater).exceptionally(ex -> {
            log.error("Failed to open terminal tab due to exception", ex);
            Platform.runLater(() -> {
                javafx.scene.control.Label errorLabel = new javafx.scene.control.Label("Error: " + ex.getMessage());
                errorLabel.setStyle("-fx-text-fill: red;");
                tab.setContent(errorLabel);
            });
            return null;
        });
    }
    
    private void addTabToFolder(String folderName, Tab tab) {
        model.getFolderTabsMap().computeIfAbsent(folderName, k -> new ArrayList<>()).add(tab);
        
        if (folderName.equals(model.getCurrentFolder())) {
            terminalTabPane.getTabs().add(tab);
            terminalTabPane.getSelectionModel().select(tab);
        } else if (mainController != null) {
            mainController.switchFolder(folderName);
        }
    }
    
    private void removeTabFromFolder(String folderName, Tab tab) {
        List<Tab> folderTabs = model.getFolderTabsMap().get(folderName);
        if (folderTabs != null) {
            folderTabs.remove(tab);
            
            if (folderTabs.isEmpty()) {
                model.getFolderTabsMap().remove(folderName);
                if (mainController != null) {
                    mainController.closeFolderIfEmpty(folderName);
                }
            }
        }
    }

    private void setupTabContextMenu(Tab tab, SessionConfig config, String folderName) {
        ContextMenu contextMenu = new ContextMenu();
        
        MenuItem duplicateItem = new MenuItem(I18nUtils.getString(I18nKeys.INDEX_TAB_MENU_DUPLICATE));
        MenuItem sftpItem = new MenuItem("Open SFTP");
        sftpItem.setOnAction(e -> {
            Runnable r = (Runnable) tab.getProperties().get("onDoubleClick");
            if (r != null) r.run();
        });
        
        MenuItem reconnectItem = new MenuItem(I18nUtils.getString(I18nKeys.INDEX_TAB_MENU_RECONNECT));
        reconnectItem.setOnAction(e -> {
            terminalTabPane.getTabs().remove(tab);
            Event.fireEvent(tab, new Event(Tab.CLOSED_EVENT));
            openTerminalTab(config);
        });
        
        MenuItem closeItem = new MenuItem(I18nUtils.getString(I18nKeys.INDEX_TAB_MENU_CLOSE));
        closeItem.setAccelerator(new KeyCodeCombination(KeyCode.W, KeyCombination.SHORTCUT_DOWN));
        
        MenuItem closeOtherItem = new MenuItem(I18nUtils.getString(I18nKeys.INDEX_TAB_MENU_CLOSE_OTHER));
        MenuItem closeAllItem = new MenuItem(I18nUtils.getString(I18nKeys.INDEX_TAB_MENU_CLOSE_ALL));
        MenuItem closeUnmodifiedItem = new MenuItem(I18nUtils.getString(I18nKeys.INDEX_TAB_MENU_CLOSE_UNMODIFIED));
        MenuItem closeLeftItem = new MenuItem(I18nUtils.getString(I18nKeys.INDEX_TAB_MENU_CLOSE_LEFT));
        MenuItem closeRightItem = new MenuItem(I18nUtils.getString(I18nKeys.INDEX_TAB_MENU_CLOSE_RIGHT));
        
        duplicateItem.setOnAction(e -> {
            openTerminalTab(config); 
        });
        
        closeItem.setOnAction(e -> {
            terminalTabPane.getTabs().remove(tab);
            fireTabClosedEvent(tab);
        });
        
        closeOtherItem.setOnAction(e -> {
            List<Tab> folderTabs = new ArrayList<>(model.getFolderTabsMap().getOrDefault(folderName, new ArrayList<>()));
            for (Tab t : folderTabs) {
                if (t != tab) {
                    terminalTabPane.getTabs().remove(t);
                    fireTabClosedEvent(t);
                }
            }
        });
        
        closeAllItem.setOnAction(e -> {
            List<Tab> folderTabs = new ArrayList<>(model.getFolderTabsMap().getOrDefault(folderName, new ArrayList<>()));
            for (Tab t : folderTabs) {
                terminalTabPane.getTabs().remove(t);
                fireTabClosedEvent(t);
            }
        });
        
        closeLeftItem.setOnAction(e -> {
            List<Tab> folderTabs = model.getFolderTabsMap().getOrDefault(folderName, new ArrayList<>());
            int index = folderTabs.indexOf(tab);
            if (index > 0) {
                List<Tab> toClose = new ArrayList<>(folderTabs.subList(0, index));
                for (Tab t : toClose) {
                    terminalTabPane.getTabs().remove(t);
                    fireTabClosedEvent(t);
                }
            }
        });
        
        closeRightItem.setOnAction(e -> {
            List<Tab> folderTabs = model.getFolderTabsMap().getOrDefault(folderName, new ArrayList<>());
            int index = folderTabs.indexOf(tab);
            if (index >= 0 && index < folderTabs.size() - 1) {
                List<Tab> toClose = new ArrayList<>(folderTabs.subList(index + 1, folderTabs.size()));
                for (Tab t : toClose) {
                    terminalTabPane.getTabs().remove(t);
                    fireTabClosedEvent(t);
                }
            }
        });
        
        contextMenu.getItems().addAll(
            duplicateItem, 
            sftpItem,
            reconnectItem,
            new SeparatorMenuItem(), 
            closeItem, 
            closeOtherItem, 
            closeAllItem, 
            closeUnmodifiedItem, 
            closeLeftItem, 
            closeRightItem
        );
        tab.setContextMenu(contextMenu);
    }

    private void fireTabClosedEvent(Tab t) {
        Event.fireEvent(t, new Event(Tab.CLOSED_EVENT));
    }
}
