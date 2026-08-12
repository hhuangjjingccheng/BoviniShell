package com.jgl.bovinishell.core;

import com.jgl.bovinishell.config.AppConstants;
import com.jgl.bovinishell.config.I18nKeys;
import com.jgl.bovinishell.config.SessionConfig;
import com.jgl.bovinishell.controller.MainController;
import com.jgl.bovinishell.core.event.MountSftpEvent;
import com.jgl.bovinishell.core.event.ShowExplorerViewEvent;
import com.jgl.bovinishell.exception.ExceptionAlertUtils;
import com.jgl.bovinishell.model.TerminalModel;
import com.jgl.bovinishell.ssh.JediTerminalWidget;
import com.jgl.bovinishell.ssh.SftpBrowserWidget;
import com.jgl.bovinishell.ssh.SshService;
import com.jgl.bovinishell.utils.I18nUtils;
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
import java.util.Map;
import java.util.HashMap;
import java.util.concurrent.CompletableFuture;
import javafx.stage.Stage;
import javafx.stage.Modality;
import javafx.scene.Scene;
import javafx.scene.Parent;
import javafx.scene.Node;
import javafx.scene.layout.VBox;
import javafx.geometry.Pos;
import com.jgl.bovinishell.core.event.OpenDetailedSystemInfoEvent;
import com.jgl.bovinishell.core.event.ActiveSessionChangedEvent;
import com.jgl.bovinishell.core.event.SessionSwitchedEvent;
import com.jgl.bovinishell.controller.DetailedSystemInfoController;
import com.jgl.bovinishell.utils.ThemeUtils;
import com.jgl.bovinishell.ssh.SshTtyConnector;
import com.jgl.bovinishell.config.NotificationManager;
import com.jgl.bovinishell.ui.ToolWindowManager;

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
        EventBusManager.subscribe(OpenDetailedSystemInfoEvent.class, this::onOpenDetailedSystemInfo);
    }

    /**
     * 关闭所有的终端会话。
     */
    public void closeAllTerminals() {
        for (List<Tab> tabs : model.getFolderTabsMap().values()) {
            for (Tab t : tabs) {
                Event.fireEvent(t, new Event(Tab.CLOSED_EVENT));
            }
        }
        model.getFolderTabsMap().clear();
        terminalTabPane.getTabs().clear();
    }

    /**
     * 关闭指定文件夹下的所有终端会话。
     *
     * @param folderName 文件夹名称
     */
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
    
    /**
     * 关闭指定会话名称的所有终端。
     *
     * @param sessionName 会话名称
     */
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
    
    /**
     * 判断指定文件夹下是否包含活动的终端会话。
     *
     * @param folderName 文件夹名称
     * @return 如果存在活动会话返回 true，否则返回 false
     */
    public boolean hasActiveSessions(String folderName) {
        return model.getFolderTabsMap().containsKey(folderName) && !model.getFolderTabsMap().get(folderName).isEmpty();
    }

    /**
     * 切换到指定的文件夹并显示对应的终端会话。
     *
     * @param folderName 目标文件夹名称
     */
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

    private final Map<String, Stage> systemInfoDialogMap = new HashMap<>();

    private void onOpenDetailedSystemInfo(OpenDetailedSystemInfoEvent event) {
        String ip = event.getIp();
        String title = "系统信息 - " + ip;
        
        // 如果该 IP 的系统信息弹窗已经打开，直接唤醒并拿到最前
        // 同时检查 isShowing() 和 Stage 对象本身是否还有效（跨屏幕拖动后闪退可能导致 Stage 已关闭但未从 map 清除）
        Stage existingStage = systemInfoDialogMap.get(ip);
        if (existingStage != null) {
            if (existingStage.isShowing()) {
                existingStage.toFront();
                existingStage.requestFocus();
                return;
            } else {
                // Stage 已关闭（例如跨屏幕闪退），清除残留引用，允许重新打开
                systemInfoDialogMap.remove(ip);
            }
        }

        try {
            DetailedSystemInfoController controller = 
                new DetailedSystemInfoController(ip, event.getSshService());
            
            Stage dialogStage = new Stage();
            dialogStage.setTitle(title);
            // 非模态弹窗，允许在看终端的同时查看系统信息
            dialogStage.initModality(Modality.NONE);
            // 不设置 initOwner：在 macOS 多屏环境下，设置了 owner 的子窗口被拖动到
            // 非 owner 所在屏幕时，JavaFX 会触发渲染层崩溃导致闪退。
            // 改为不绑定 owner，使其作为独立顶层窗口运行，完全规避跨屏幕问题。
            
            Scene scene = new Scene((Parent) controller.getView());
            ThemeUtils.applyCurrentTheme(scene);
            dialogStage.setScene(scene);
            
            // 注册关闭事件：停止监控并从 map 中移除，确保下次可以重新打开
            dialogStage.setOnHidden(ev -> {
                controller.stop();
                systemInfoDialogMap.remove(ip);
            });
            
            systemInfoDialogMap.put(ip, dialogStage);
            dialogStage.show();
        } catch (Exception e) {
            log.error("打开系统信息弹窗失败", e);
            // 打开失败时确保 map 中没有残留
            systemInfoDialogMap.remove(ip);
        }
    }

    /**
     * 根据指定的会话配置打开一个新的终端标签页。
     *
     * @param config 终端会话配置
     */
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
        loadingBox.setAlignment(Pos.CENTER);
        tab.getProperties().put("contentNode", loadingBox);
        if (mainController.getTerminalAreaController().getTerminalContentArea() != null) {
            loadingBox.setTranslateX(0);
            loadingBox.setOpacity(1);
            loadingBox.setMouseTransparent(false);
            loadingBox.setVisible(true);
            mainController.getTerminalAreaController().getTerminalContentArea().getChildren().add(loadingBox);
            loadingBox.toFront();
        }
        
        addTabToFolder(folderName, tab);

        final String[] errorDetailHolder = new String[1];

        CompletableFuture.<SshTtyConnector>supplyAsync(() -> {
            try {
                if (!sshService.connect(config)) {
                    return null;
                }
                // 在后台线程创建 SshTtyConnector（内含阻塞式 channel.open()），
                // 避免后续在 AWT EDT 上执行阻塞 I/O 冻结所有终端
                return new SshTtyConnector(config, sshService);
            } catch (Exception e) {
                log.error("Failed to connect to SSH server", e);
                // 弹出异常错误对话框
                ExceptionAlertUtils.showErrorDialog(e);

                Throwable cause = e;
                while (cause.getCause() != null && cause.getCause() != cause) {
                    cause = cause.getCause();
                }
                String msg = cause.getLocalizedMessage();
                errorDetailHolder[0] = (msg != null && !msg.isBlank()) ? msg : cause.getClass().getSimpleName();
                return null;
            }
        }).thenAcceptAsync(connector -> {
            if (connector == null) {
                // 连接失败：移除 loadingBox（转圈动画），显示包含详细原因的错误提示面板
                Platform.runLater(() -> {
                    if (mainController.getTerminalAreaController().getTerminalContentArea() != null) {
                        // 先移除 loadingBox
                        Object oldNode = tab.getProperties().get("contentNode");
                        if (oldNode instanceof Node) {
                            mainController.getTerminalAreaController().getTerminalContentArea().getChildren().remove((Node) oldNode);
                        }
                        // 再添加带有详细失败原因的错误提示面板
                        VBox errorContainer = new VBox(8);
                        errorContainer.setAlignment(Pos.CENTER);
                        
                        Label titleLabel = new Label(I18nUtils.getString(I18nKeys.INDEX_ERR_CONNECTION_FAILED) + " " + config.getHost());
                        titleLabel.setStyle("-fx-font-size: 14px; -fx-font-weight: bold; -fx-text-fill: #FF0000;");
                        errorContainer.getChildren().add(titleLabel);
                        
                        if (errorDetailHolder[0] != null && !errorDetailHolder[0].isBlank()) {
                            Label detailLabel = new Label("原因: " + errorDetailHolder[0]);
                            detailLabel.setStyle("-fx-font-size: 12px; -fx-text-fill: #868a91;");
                            errorContainer.getChildren().add(detailLabel);
                        }

                        // 同步到通知面板
                        NotificationManager.addError(
                                I18nUtils.getString(I18nKeys.INDEX_ERR_CONNECTION_FAILED) + " " + config.getHost(),
                                errorDetailHolder[0] != null ? errorDetailHolder[0] : "Unknown Error"
                        );

                        tab.getProperties().put("contentNode", errorContainer);
                        boolean isSelected = mainController.getTerminalAreaController().getTerminalTabPane().getSelectionModel().getSelectedItem() == tab;
                        errorContainer.setOpacity(isSelected ? 1 : 0);
                        errorContainer.setMouseTransparent(!isSelected);
                        errorContainer.setVisible(isSelected);
                        mainController.getTerminalAreaController().getTerminalContentArea().getChildren().add(errorContainer);
                        if (isSelected) {
                            errorContainer.toFront();
                        } else {
                            errorContainer.toBack();
                        }
                    }
                });
                return;
            }

            JediTerminalWidget terminal = new JediTerminalWidget(config, sshService, connector);
            tab.getProperties().put("terminalWidget", terminal);
            
            // 同步到通知面板
            NotificationManager.addInfo(
                "连接成功",
                "已连接到 " + config.getHost()
            );
            
            SftpBrowserWidget sftpBrowser = new SftpBrowserWidget(sshService);
            tab.getProperties().put("sftpBrowser", sftpBrowser);
            
            sftpBrowser.setEditCallback((filename, content, saveFn) -> {
                Tab editorTab = TerminalEditorFactory.createEditorTab(
                    config.getName(), filename, content, sftpBrowser, sshService, saveFn,
                    () -> {}
                );
                editorTab.setOnClosed(ev -> {
                    try {
                        // 以防未来在这里添加更多的清理逻辑
                    } finally {
                        removeTabFromFolder(model.getCurrentFolder(), editorTab);
                    }
                });
                addTabToFolder(model.getCurrentFolder(), editorTab);
            });
            
            Runnable onDoubleClick = () -> {
                EventBusManager.post(new MountSftpEvent(sftpBrowser));
                EventBusManager.post(new ShowExplorerViewEvent(ShowExplorerViewEvent.ViewType.SFTP));
                AppContext.getService(ToolWindowManager.class).showToolWindow("Explorer");
            };
            tab.getProperties().put("onDoubleClick", onDoubleClick);
            
            EventBusManager.post(new MountSftpEvent(sftpBrowser));
            
            if (mainController.getTerminalAreaController().getTerminalContentArea() != null) {
                // 替换掉原来的 loadingBox 等内容
                Object oldNode = tab.getProperties().get("contentNode");
                if (oldNode instanceof Node) {
                    mainController.getTerminalAreaController().getTerminalContentArea().getChildren().remove((Node) oldNode);
                }
                tab.getProperties().put("contentNode", terminal);
                mainController.getTerminalAreaController().getTerminalContentArea().getChildren().add(terminal);
                
                // 如果当前 Tab 刚好是被选中的，立刻让其展现并获取焦点
                boolean isSelected = (mainController.getTerminalAreaController().getTerminalTabPane().getSelectionModel().getSelectedItem() == tab);
                if (isSelected) {
                    terminal.setTranslateX(0);
                    terminal.setOpacity(1);
                    terminal.setMouseTransparent(false);
                    terminal.setVisible(true);
                    terminal.toFront();

                    terminal.requestFocus();
                    terminal.requestFocusInSwing();
                    
                    // 触发活动会话变更事件，以便侧边栏等 UI 组件更新 IP 地址
                    EventBusManager.post(new ActiveSessionChangedEvent(config.getHost(), terminal));

                    // 强制触发 SwingNode 重绘，避免在已选中的标签页上替换加载动画时终端白屏
                    terminal.scheduleDelayedRepaint(50);
                    terminal.scheduleDelayedRepaint(200);

                    EventBusManager.post(new SessionSwitchedEvent(sshService, config.getHost()));

                    // 修复时序问题：CONNECTED 事件在 Widget 创建前已触发，底部栏被置灰。
                    // 此处 Widget 已挂载，主动刷新底部栏状态使其恢复可用。
                    mainController.getTerminalAreaController().refreshBottomBarState();
                } else {
                    // 非选中状态：隐藏底层 SwingNode，决不抢占 AWT 焦点，避免多 Tab 画面卡死冲突
                    terminal.setTranslateX(0);
                    terminal.setOpacity(0);
                    terminal.setMouseTransparent(true);
                    terminal.setVisible(false);
                    terminal.toBack();
                }
            } else {
                tab.getProperties().put("contentNode", terminal);
            }
        }, Platform::runLater).exceptionally(ex -> {
            log.error("Failed to open terminal tab due to exception", ex);
            Platform.runLater(() -> {
                Label errorLabel = new Label("Error: " + ex.getMessage());
                errorLabel.setStyle("-fx-text-fill: red;");
                tab.getProperties().put("contentNode", errorLabel);
                if (mainController.getTerminalAreaController().getTerminalContentArea() != null) {
                    boolean isSelected = mainController.getTerminalAreaController().getTerminalTabPane().getSelectionModel().getSelectedItem() == tab;
                    errorLabel.setOpacity(isSelected ? 1 : 0);
                    errorLabel.setMouseTransparent(!isSelected);
                    errorLabel.setVisible(true);
                    mainController.getTerminalAreaController().getTerminalContentArea().getChildren().add(errorLabel);
                }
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
