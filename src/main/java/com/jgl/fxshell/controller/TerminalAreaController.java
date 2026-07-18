package com.jgl.fxshell.controller;

import com.jgl.fxshell.config.AppConstants;
import com.jgl.fxshell.config.I18nKeys;
import com.jgl.fxshell.config.SessionConfig;
import com.jgl.fxshell.core.EventBusManager;
import com.jgl.fxshell.core.event.*;
import com.jgl.fxshell.ssh.JediTerminalWidget;
import com.jgl.fxshell.ssh.SftpBrowserWidget;
import com.jgl.fxshell.ssh.SshService;
import com.jgl.fxshell.utils.I18nUtils;
import com.jgl.fxshell.utils.SvgUtils;
import javafx.application.Platform;
import javafx.beans.value.ChangeListener;
import javafx.collections.ListChangeListener;
import javafx.event.Event;
import javafx.fxml.FXML;
import javafx.geometry.Pos;
import javafx.scene.Cursor;
import javafx.scene.Node;
import javafx.scene.control.*;
import javafx.scene.input.KeyCode;
import javafx.scene.input.KeyCombination;
import javafx.scene.input.KeyCodeCombination;
import javafx.scene.input.MouseButton;
import javafx.scene.layout.*;
import javafx.scene.shape.Rectangle;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import com.jgl.fxshell.config.I18nKeys;

/**
 * 终端主区域控制器 (Terminal Area)。
 * 负责管理所有打开的 SSH 终端面板（Tabs）及其生命周期，并按照文件夹（Project）进行分组和切换显示。
 */
public class TerminalAreaController {
    private static final Logger log = LoggerFactory.getLogger(TerminalAreaController.class);

    /**
     * 表示 BUNDLE 的字段。
     */
    
    @FXML private StackPane rootPane;
    @FXML private VBox welcomeView;
    @FXML private TabPane terminalTabPane;
    @FXML private VBox terminalAreaView;
    @FXML private ScrollPane customTabScrollPane;
    @FXML private HBox customTabContainer;
    
    /**
     * 表示 tabToggleGroup 的字段。
     */
    
    /**
     * 表示 tabToButtonMap 的字段。
     */
    
    
    /**
     * 表示 mainController 的字段。
     */
    private MainController mainController;
    /** 记录同一会话开启的数量（用于生成标签名称，如 1 myserver, 2 myserver） */
    
    
    /** 按照文件夹名称分组存储的所有终端 Tab，实现多项目之间的会话隔离 */
    
    
    /** 当前激活的文件夹，默认为 AppConstants.DEFAULT_FOLDER */
    private final com.jgl.fxshell.model.TerminalModel model = new com.jgl.fxshell.model.TerminalModel();
    private com.jgl.fxshell.core.TerminalTabManager tabManager;
    private com.jgl.fxshell.core.TerminalSessionManager sessionManager;

    /** 监听当前激活标签的文本变化 */
    private final ChangeListener<String> activeTabTextListener = (obs, oldText, newText) -> {
        if (mainController != null && mainController.getFolderTabBarController() != null) {
            Tab activeTab = terminalTabPane.getSelectionModel().getSelectedItem();
            if (activeTab != null) {
                String srvName = (String) activeTab.getProperties().get("serverName");
                String folderText = (srvName != null && !srvName.isEmpty()) ? srvName : newText;
                mainController.getFolderTabBarController().updateSubTabName(model.getCurrentFolder(), folderText);
            }
        }
    };

    /**
     * 获取 CurrentFolder 的值。*/
    public String getCurrentFolder() {
        return model.getCurrentFolder();
    }

    /**
     * 初始化终端区域控制器，绑定 TabPane 的变化监听器。
     * @param mainController 主控制器实例
     */
    public void init(MainController mainController) {
        this.mainController = mainController;
        this.tabManager = new com.jgl.fxshell.core.TerminalTabManager(customTabScrollPane, customTabContainer, terminalTabPane);
        this.sessionManager = new com.jgl.fxshell.core.TerminalSessionManager(model, terminalTabPane, mainController);
        EventBusManager.subscribe(CheckSessionEvent.class, this::onCheckSession);
        EventBusManager.subscribe(SendCommandEvent.class, this::onSendCommand);
        EventBusManager.subscribe(OpenSessionEvent.class, this::onOpenSession);
        EventBusManager.subscribe(SshSessionStatusEvent.class, this::onSshSessionStatusChanged);
        
        Rectangle clip = new Rectangle();
        clip.setArcWidth(16);
        clip.setArcHeight(16);
        clip.widthProperty().bind(rootPane.widthProperty());
        clip.heightProperty().bind(rootPane.heightProperty());
        rootPane.setClip(clip);
        
        terminalTabPane.getTabs().addListener((ListChangeListener.Change<? extends Tab> c) -> {
            boolean empty = terminalTabPane.getTabs().isEmpty();
            welcomeView.setVisible(empty);
            terminalAreaView.setVisible(!empty);
            
            // 仅在当前文件夹中确实没有标签页时，才切换到会话视图，
            // 以避免在 switchFolder() 期间出现闪烁。
            if (empty) {
                List<Tab> currentTabs = model.getFolderTabsMap().get(model.getCurrentFolder());
                if (currentTabs == null || currentTabs.isEmpty()) {
                    EventBusManager.post(new ShowExplorerViewEvent(
                        ShowExplorerViewEvent.ViewType.SESSIONS));
                }
            }
            
            while (c.next()) {
                if (c.wasAdded()) {
                    for (Tab tab : c.getAddedSubList()) {
                        tabManager.addTabButton(tab);
                    }
                }
                if (c.wasRemoved()) {
                    for (Tab tab : c.getRemoved()) {
                        tabManager.removeTabButton(tab);
                    }
                }
            }
        });
        
        terminalTabPane.getSelectionModel().selectedItemProperty().addListener((obs, oldTab, newTab) -> {
            if (oldTab != null) {
                oldTab.textProperty().removeListener(activeTabTextListener);
            }
            if (newTab != null) {
                newTab.textProperty().addListener(activeTabTextListener);
                ToggleButton btn = tabManager.getTabToButtonMap().get(newTab);
                if (btn != null) {
                    btn.setSelected(true);
                    tabManager.scrollToButton(btn);
                }
                
                // 给终端组件赋予焦点
                if (newTab.getContent() instanceof JediTerminalWidget) {
                    JediTerminalWidget widget = (JediTerminalWidget) newTab.getContent();
                    widget.requestFocus();
                    widget.requestFocusInSwing();
                    
                    EventBusManager.post(new SessionSwitchedEvent(
                        widget.getSshService(), widget.getSessionConfig().getHost()));
                }
                
                Object sftpObj = newTab.getProperties().get("sftpBrowser");
                if (sftpObj instanceof com.jgl.fxshell.ssh.SftpBrowserWidget) {
                    EventBusManager.post(new com.jgl.fxshell.core.event.MountSftpEvent((com.jgl.fxshell.ssh.SftpBrowserWidget) sftpObj));
                }
                
                if (mainController != null && mainController.getFolderTabBarController() != null) {
                    String srvName = (String) newTab.getProperties().get("serverName");
                    String folderText = (srvName != null && !srvName.isEmpty()) ? srvName : newTab.getText();
                    mainController.getFolderTabBarController().updateSubTabName(model.getCurrentFolder(), folderText);
                }
            } else {
                if (mainController != null && mainController.getFolderTabBarController() != null) {
                    mainController.getFolderTabBarController().updateSubTabName(model.getCurrentFolder(), null);
                }
                EventBusManager.post(new SessionSwitchedEvent(null, null));
                if (!model.isSwitchingFolder()) {
                    EventBusManager.post(new com.jgl.fxshell.core.event.MountSftpEvent(null));
                }
            }
        });

        customTabScrollPane.setOnScroll(event -> {
            if (event.getDeltaY() != 0) {
                double delta = event.getDeltaY() * 2;
                double width = customTabContainer.getBoundsInLocal().getWidth() - customTabScrollPane.getViewportBounds().getWidth();
                if (width > 0) {
                    double hvalue = customTabScrollPane.getHvalue() - delta / width;
                    customTabScrollPane.setHvalue(Math.max(0, Math.min(1, hvalue)));
                }
                event.consume();
            }
        });
        
        welcomeView.setVisible(true);
        terminalAreaView.setVisible(false);
    }

    /**
     * 获取管理所有终端会话的 TabPane 容器。
     * @return 终端 TabPane 对象
     */
    public TabPane getTerminalTabPane() {
        return terminalTabPane;
    }
    
    /**
     * 执行 showWelcome 相关的操作逻辑。*/
    public void showWelcome() {
        if (terminalTabPane.getTabs().isEmpty()) {
            welcomeView.setVisible(true);
            terminalAreaView.setVisible(false);
        }
    }
    
    /**
     * 执行 scrollToButton 相关的操作逻辑。*/
    public void onSshSessionStatusChanged(SshSessionStatusEvent event) {
        log.info("TerminalAreaController onSshSessionStatusChanged received event: " + event.getStatus() + " for server: " + event.getConfig().getName());
        String serverName = event.getConfig().getName();
        boolean hasOpenEditor = false;
        
        for (java.util.List<Tab> folderTabs : model.getFolderTabsMap().values()) {
            for (Tab tab : folderTabs) {
                SshService tabSshService = (SshService) tab.getProperties().get("sshService");
                
                // Only update if it's the exact same SSH connection that disconnected
                if (tabSshService == event.getSshService()) {
                    String tabType = (String) tab.getProperties().get("tabType");
                    log.info("Matched tab of type: " + tabType + " for server: " + serverName);
                    if (com.jgl.fxshell.config.AppConstants.TAB_TYPE_TERMINAL.equals(tabType)) {
                        StackPane stackPane = (StackPane) tab.getProperties().get("numStackPane");
                        if (stackPane != null) {
                            String color = event.getStatus() == SshSessionStatusEvent.Status.CONNECTED ? com.jgl.fxshell.config.AppConstants.COLOR_SUCCESS : com.jgl.fxshell.config.AppConstants.COLOR_DANGER;
                            Platform.runLater(() -> {
                                Node newCircle = SvgUtils.createSvgIconNode(SvgUtils.parseSvg("/icon/hollow--circle.svg"), color, 20.0);
                                if (stackPane.getChildren().size() > 0) {
                                    stackPane.getChildren().set(0, newCircle);
                                }
                            });
                        }
                    } else if (com.jgl.fxshell.config.AppConstants.TAB_TYPE_EDITOR.equals(tabType)) {
                        hasOpenEditor = true;
                    }
                }
            }
        }
        
        log.info("TerminalAreaController processing disconnected status, hasOpenEditor=" + hasOpenEditor);
        if (event.getStatus() == SshSessionStatusEvent.Status.DISCONNECTED) {
            String title = "连接已断开";
            String subtitle = "服务器 [" + serverName + "] 已断开连接。";
            if (hasOpenEditor) {
                subtitle += "注意：检测到有处于编辑中的文件被中断，请注意数据丢失风险。";
            }
            final String finalSubtitle = subtitle;
            log.info("Posting notification for disconnect: " + finalSubtitle);
            Platform.runLater(() -> com.jgl.fxshell.config.NotificationManager.addError(title, finalSubtitle));
        }
    }

    /**
     * 关闭所有终端，彻底清理资源。
     * 通常在系统退出或重启界面时调用。
     */
        public void closeAllTerminals() {
        sessionManager.closeAllTerminals();
    }

    /**
     * 关闭指定文件夹下的所有终端会话
     * @param folderName 文件夹名称
     */
        public void closeFolderTerminals(String folderName) {
        sessionManager.closeFolderTerminals(folderName);
    }
    
    /**
     * 切换当前激活的文件夹，显示该文件夹下的所有会话
     * 隐藏其他文件夹下的终端，恢复该文件夹下的终端。
     * @param folderName 目标文件夹名称
     */
        public void switchFolder(String folderName) {
        sessionManager.switchFolder(folderName);
    }

    /**
     * 打开一个新的 SSH 终端 Tab，并自动进行分组挂载与 SFTP 挂载。
     * @param config 会话配置参数
     */
        public void openTerminalTab(SessionConfig config) {
        sessionManager.openTerminalTab(config);
    }
    
    /**
     * 将创建好的 Tab 注册到对应的文件夹分组缓存中，并更新 UI。
     * @param folderName 目标文件夹
     * @param tab 要挂载的终端/编辑器面板
     */
    
    
    /**
     * 从指定的文件夹缓存中移除 Tab。
     * 并在检测到该文件夹为空时触发父级的回收机制。
     * @param folderName 文件夹名称
     * @param tab 待移除的面板
     */
    

    /**
     * 获取当前处于活动状态的 SSH 服务对象。
     * @return 当前选中的 SshService 实例，若无则返回 null
     */
    public SshService getCurrentSshService() {
        Tab selectedTab = terminalTabPane.getSelectionModel().getSelectedItem();
        if (selectedTab != null && selectedTab.getContent() instanceof JediTerminalWidget) {
            return ((JediTerminalWidget) selectedTab.getContent()).getSshService();
        }
        return null;
    }

    /**
     * 获取当前选中的会话绑定的服务器 IP 地址。
     * @return 服务器 IP 字符串，若无法获取则返回 null
     */
    public String getCurrentIp() {
        Tab selectedTab = terminalTabPane.getSelectionModel().getSelectedItem();
        if (selectedTab != null && selectedTab.getContent() instanceof JediTerminalWidget) {
            return ((JediTerminalWidget) selectedTab.getContent()).getSessionConfig().getHost();
        }
        return null;
    }

    public void onCheckSession(CheckSessionEvent event) {
        if (event.getTarget() == SendCommandEvent.Target.CURRENT_SESSION) {
            Tab activeTab = terminalTabPane.getSelectionModel().getSelectedItem();
            event.setHasSession(activeTab != null && activeTab.getContent() instanceof JediTerminalWidget);
        } else if (event.getTarget() == SendCommandEvent.Target.ALL_SESSIONS) {
            boolean hasSession = false;
            for (Tab tab : terminalTabPane.getTabs()) {
                if (tab.getContent() instanceof JediTerminalWidget) {
                    hasSession = true;
                    break;
                }
            }
            event.setHasSession(hasSession);
        }
    }

    /**
     * 提取当前所有已打开的 SSH 会话配置快照（包含所有文件夹中的标签页）。
     */
    public void onSendCommand(SendCommandEvent event) {
        if (event.getTarget() == SendCommandEvent.Target.CURRENT_SESSION) {
            Tab activeTab = terminalTabPane.getSelectionModel().getSelectedItem();
            if (activeTab != null && activeTab.getContent() instanceof JediTerminalWidget) {
                ((JediTerminalWidget) activeTab.getContent()).sendCommand(event.getCommand());
            }
        } else if (event.getTarget() == SendCommandEvent.Target.ALL_SESSIONS) {
            for (Tab tab : terminalTabPane.getTabs()) {
                if (tab.getContent() instanceof JediTerminalWidget) {
                    ((JediTerminalWidget) tab.getContent()).sendCommand(event.getCommand());
                }
            }
        }
    }

    public List<SessionConfig> getActiveSessionsSnapshot() {
        List<SessionConfig> snapshots = new ArrayList<>();
        for (List<Tab> folderTabs : model.getFolderTabsMap().values()) {
            for (Tab tab : folderTabs) {
                if (tab.getContent() instanceof JediTerminalWidget) {
                    snapshots.add(((JediTerminalWidget) tab.getContent()).getSessionConfig());
                }
            }
        }
        return snapshots;
    }

    public void onOpenSession(OpenSessionEvent event) {
        openTerminalTab(event.getSessionConfig());
    }

    
}
