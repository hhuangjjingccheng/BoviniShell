package com.jgl.bovinishell.controller;

import com.jgl.bovinishell.config.AppConstants;
import com.jgl.bovinishell.config.I18nKeys;
import com.jgl.bovinishell.config.SessionConfig;
import com.jgl.bovinishell.core.EventBusManager;
import com.jgl.bovinishell.core.event.*;
import com.jgl.bovinishell.ssh.JediTerminalWidget;
import com.jgl.bovinishell.ssh.SftpBrowserWidget;
import com.jgl.bovinishell.ssh.SshService;
import com.jgl.bovinishell.utils.I18nUtils;
import com.jgl.bovinishell.utils.SvgUtils;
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
import com.jgl.bovinishell.config.I18nKeys;

/**
 * 终端主区域控制器 (Terminal Area)。
 * 负责管理所有打开的 SSH 终端面板（Tabs）及其生命周期，并按照文件夹（Project）进行分组和切换显示。
 */
public class TerminalAreaController {
    private static final Logger log = LoggerFactory.getLogger(TerminalAreaController.class);

    /**
     * 表示 BUNDLE 的字段。
     */
    private long lastCtrlPressTime = 0;
    
    @FXML private StackPane rootPane;
    @FXML private VBox welcomeView;
    @FXML private Button welcomeNewSessionBtn;
    @FXML private TabPane terminalTabPane;
    @FXML private StackPane terminalContentArea;
    @FXML private VBox terminalAreaView;
    @FXML private ScrollPane customTabScrollPane;
    @FXML private HBox customTabContainer;
    
    @FXML
    private void handleNewSessionAction() {
        com.jgl.bovinishell.core.EventBusManager.post(new com.jgl.bovinishell.core.event.OpenNewSessionDialogEvent());
    }
    @FXML private HBox terminalBottomBar;
    @FXML private TextField commandInputField;
    @FXML private Button historyBtn;
    @FXML private Button optionsBtn;
    @FXML private Button reconnectBtn;
    @FXML private Button searchBtn;
    @FXML private Button toggleBottomBarBtn;

    @FXML private HBox searchOverlay;
    @FXML private TextField searchField;
    @FXML private Label searchResultLabel;
    @FXML private ToggleButton searchMatchCaseBtn;
    @FXML private Button searchPrevBtn;
    @FXML private Button searchNextBtn;
    @FXML private Button searchCloseBtn;

    @FXML private VBox historyOverlay;
    @FXML private ListView<String> historyListView;
    @FXML private Button clearHistoryBtn;
    @FXML private TextField historySearchField;
    
    private boolean clearAfterSend = true;
    private final javafx.collections.ObservableList<String> commandHistory = javafx.collections.FXCollections.observableArrayList();
    private int historyIndex = -1;
    private int historySelectedFieldIndex = -1;
    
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
    private final com.jgl.bovinishell.model.TerminalModel model = new com.jgl.bovinishell.model.TerminalModel();
    private com.jgl.bovinishell.core.TerminalTabManager tabManager;
    private com.jgl.bovinishell.core.TerminalSessionManager sessionManager;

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
    public void initialize() {
        // 设置底部状态栏为空的区域，后续可以在此添加状态信息
        System.out.println("TerminalAreaController initialized.");
        initBottomBar();
        initSearchOverlay();
        initHistoryOverlay();

        loadHistory();

        // 监听双击 'Ctrl' 键，快速聚焦到命令输入框
        rootPane.addEventFilter(javafx.scene.input.KeyEvent.KEY_PRESSED, event -> {
            if (event.getCode() == javafx.scene.input.KeyCode.CONTROL) {
                long currentTime = System.currentTimeMillis();
                // 400ms 适合修饰键双击
                if (currentTime - lastCtrlPressTime < 400) {
                    javafx.scene.Node focusOwner = rootPane.getScene() != null ? rootPane.getScene().getFocusOwner() : null;
                    boolean inTextField = focusOwner instanceof javafx.scene.control.TextInputControl;
                    if (!inTextField) {
                        commandInputField.requestFocus();
                        event.consume();
                    }
                    lastCtrlPressTime = 0;
                } else {
                    lastCtrlPressTime = currentTime;
                }
            } else {
                lastCtrlPressTime = 0;
            }
        });

        // 监听整个 rootPane 的鼠标点击事件，用于实现点击 historyOverlay 外部关闭面板
        rootPane.addEventFilter(javafx.scene.input.MouseEvent.MOUSE_PRESSED, event -> {
            if (historyOverlay != null && historyOverlay.isVisible()) {
                javafx.scene.Node target = (javafx.scene.Node) event.getTarget();
                boolean insideOverlay = false;
                boolean insideBtn = false;
                javafx.scene.Node current = target;
                while (current != null) {
                    if (current == historyOverlay) {
                        insideOverlay = true;
                        break;
                    }
                    if (current == historyBtn) {
                        insideBtn = true;
                        break;
                    }
                    current = current.getParent();
                }
                
                if (!insideOverlay && !insideBtn) {
                    historyOverlay.setVisible(false);
                    commandInputField.clear();
                }
            }
        });
    }
    
    public com.jgl.bovinishell.core.TerminalSessionManager getTerminalSessionManager() {
        return this.sessionManager;
    }

    /**
     * 刷新底部命令栏的按钮状态（连接/断开/禁用）。
     * 由 TerminalSessionManager 在终端组件挂载完成后调用，
     * 修复首次连接时 CONNECTED 事件先于 Widget 创建导致底部栏永久置灰的时序问题。
     */
    public void refreshBottomBarState() {
        updateReconnectButtonState();
    }

    public void init(MainController mainController) {
        this.mainController = mainController;
        this.tabManager = new com.jgl.bovinishell.core.TerminalTabManager(customTabScrollPane, customTabContainer, terminalTabPane);
        this.sessionManager = new com.jgl.bovinishell.core.TerminalSessionManager(model, terminalTabPane, mainController);
        EventBusManager.subscribe(com.jgl.bovinishell.core.event.CloseSessionTerminalsEvent.class, this::onCloseSessionTerminals);
        EventBusManager.subscribe(CheckSessionEvent.class, this::onCheckSession);
        EventBusManager.subscribe(SendCommandEvent.class, this::onSendCommand);
        EventBusManager.subscribe(OpenSessionEvent.class, this::onOpenSession);
        EventBusManager.subscribe(SshSessionStatusEvent.class, this::onSshSessionStatusChanged);
        EventBusManager.subscribe(com.jgl.bovinishell.event.CommandExecutedEvent.class, this::onCommandExecuted);
        
        Rectangle clip = new Rectangle();
        clip.setX(1);
        clip.setY(1);
        clip.setArcWidth(14);
        clip.setArcHeight(14);
        clip.widthProperty().bind(rootPane.widthProperty().subtract(2));
        clip.heightProperty().bind(rootPane.heightProperty().subtract(2));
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
                        // 从内容区域中移除对应的真实节点
                        Object nodeObj = tab.getProperties().get("contentNode");
                        if (nodeObj instanceof javafx.scene.Node && terminalContentArea != null) {
                            terminalContentArea.getChildren().remove((javafx.scene.Node) nodeObj);
                        }
                    }
                }
            }
        });
        
        terminalTabPane.getSelectionModel().selectedItemProperty().addListener((obs, oldTab, newTab) -> {
            if (oldTab != null) {
                oldTab.textProperty().removeListener(activeTabTextListener);
                Object oldContentObj = oldTab.getProperties().get("contentNode");
                if (oldContentObj instanceof javafx.scene.Node) {
                    javafx.scene.Node oldNode = (javafx.scene.Node) oldContentObj;
                    oldNode.setVisible(false);
                    oldNode.setMouseTransparent(true);
                    oldNode.setOpacity(0);
                }
            }
            if (newTab != null) {
                newTab.textProperty().addListener(activeTabTextListener);
                ToggleButton btn = tabManager.getTabToButtonMap().get(newTab);
                if (btn != null) {
                    btn.setSelected(true);
                    tabManager.scrollToButton(btn);
                }
                
                JediTerminalWidget widget = getJediTerminalWidget(newTab);
                String ip = widget != null && widget.getSessionConfig() != null ? widget.getSessionConfig().getHost() : null;
                EventBusManager.post(new com.jgl.bovinishell.core.event.ActiveSessionChangedEvent(ip, widget));
            } else {
                EventBusManager.post(new com.jgl.bovinishell.core.event.ActiveSessionChangedEvent(null, null));
            }
            
            updateReconnectButtonState();
            
            if (newTab != null) {
                Object contentObj = newTab.getProperties().get("contentNode");
                
                String folderName = model.getCurrentFolder();
                boolean folderHasActiveSession = false;
                if (folderName != null && model.getFolderTabsMap().containsKey(folderName)) {
                    folderHasActiveSession = !model.getFolderTabsMap().get(folderName).isEmpty();
                }
                terminalBottomBar.setVisible(folderHasActiveSession);
                terminalBottomBar.setManaged(folderHasActiveSession);
                
                if (contentObj instanceof javafx.scene.Node) {
                    javafx.scene.Node contentNode = (javafx.scene.Node) contentObj;
                    // 文件夹切换时 wasRemoved 会将节点从 contentArea 移除，
                    // 切回时需要重新挂载，否则节点不在场景图中导致黑屏。
                    if (terminalContentArea != null && !terminalContentArea.getChildren().contains(contentNode)) {
                        terminalContentArea.getChildren().add(contentNode);
                    }
                    contentNode.setTranslateX(0);
                    contentNode.setOpacity(1);
                    contentNode.setMouseTransparent(false);
                    contentNode.setVisible(true);
                    contentNode.toFront();
                }

                // 给终端组件赋予焦点
                if (contentObj instanceof JediTerminalWidget) {
                    JediTerminalWidget widget = (JediTerminalWidget) contentObj;
                    
                    javafx.application.Platform.runLater(() -> {
                        widget.requestFocus();
                        widget.requestFocusInSwing();

                        // 切换到该 Tab 时，触发一次强制刷新，
                        // 以显示在 Tab 不可见期间积累的未渲染输出（paintImmediately 绕过 isShowing() 检查）
                        widget.scheduleDelayedRepaint(50);
                    });

                    EventBusManager.post(new SessionSwitchedEvent(
                        widget.getSshService(), widget.getSessionConfig().getHost()));
                }

                
                Object sftpObj = newTab.getProperties().get("sftpBrowser");
                if (sftpObj instanceof com.jgl.bovinishell.ssh.SftpBrowserWidget) {
                    EventBusManager.post(new com.jgl.bovinishell.core.event.MountSftpEvent((com.jgl.bovinishell.ssh.SftpBrowserWidget) sftpObj));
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
                if (terminalTabPane.getTabs().isEmpty()) {
                    EventBusManager.post(new SessionSwitchedEvent(null, null));
                }
                if (!model.isSwitchingFolder()) {
                    EventBusManager.post(new com.jgl.bovinishell.core.event.MountSftpEvent(null));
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

    public StackPane getTerminalContentArea() {
        return terminalContentArea;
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
                    if (com.jgl.bovinishell.config.AppConstants.TAB_TYPE_TERMINAL.equals(tabType)) {
                        JediTerminalWidget widget = getJediTerminalWidget(tab);
                        if (widget != null) {
                            if (event.getStatus() == SshSessionStatusEvent.Status.DISCONNECTED) {
                                widget.printDisconnectMessage();
                            } else if (event.getStatus() == SshSessionStatusEvent.Status.CONNECTED) {
                                widget.removeDisconnectMessage();
                                Tab selectedTab = terminalTabPane.getSelectionModel().getSelectedItem();
                                if (selectedTab == tab) {
                                    EventBusManager.post(new SessionSwitchedEvent(event.getSshService(), event.getConfig().getHost()));
                                }
                            }
                        }
                        StackPane stackPane = (StackPane) tab.getProperties().get("numStackPane");
                        if (stackPane != null) {
                            String color = event.getStatus() == SshSessionStatusEvent.Status.CONNECTED ? com.jgl.bovinishell.config.AppConstants.COLOR_SUCCESS : com.jgl.bovinishell.config.AppConstants.COLOR_DANGER;
                            Platform.runLater(() -> {
                                Node newCircle = SvgUtils.createSvgIconNode(SvgUtils.parseSvg("/icon/hollow--circle.svg"), color, 20.0);
                                if (stackPane.getChildren().size() > 0) {
                                    stackPane.getChildren().set(0, newCircle);
                                }
                            });
                        }
                    } else if (com.jgl.bovinishell.config.AppConstants.TAB_TYPE_EDITOR.equals(tabType)) {
                        hasOpenEditor = true;
                    }
                }
            }
        }
        
        updateReconnectButtonState();
        
        log.info("TerminalAreaController processed status event: " + event.getStatus() + ", hasOpenEditor=" + hasOpenEditor);
        if (event.getStatus() == SshSessionStatusEvent.Status.DISCONNECTED) {
            String title = "连接已断开";
            String subtitle = "服务器 [" + serverName + "] 已断开连接。";
            if (hasOpenEditor) {
                subtitle += "注意：检测到有处于编辑中的文件被中断，请注意数据丢失风险。";
            }
            final String finalSubtitle = subtitle;
            log.info("Posting notification for disconnect: " + finalSubtitle);
            Platform.runLater(() -> com.jgl.bovinishell.config.NotificationManager.addError(title, finalSubtitle));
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
    public static JediTerminalWidget getJediTerminalWidget(Tab tab) {
        if (tab == null) return null;
        Object tw = tab.getProperties().get("terminalWidget");
        if (tw instanceof JediTerminalWidget) {
            return (JediTerminalWidget) tw;
        }
        Object nodeObj = tab.getProperties().get("contentNode");
        if (nodeObj instanceof JediTerminalWidget) {
            return (JediTerminalWidget) nodeObj;
        }
        if (tab.getContent() instanceof JediTerminalWidget) {
            return (JediTerminalWidget) tab.getContent();
        }
        return null;
    }

    public SshService getCurrentSshService() {
        Tab selectedTab = terminalTabPane.getSelectionModel().getSelectedItem();
        JediTerminalWidget widget = getJediTerminalWidget(selectedTab);
        return widget != null ? widget.getSshService() : null;
    }

    public String getCurrentIp() {
        Tab selectedTab = terminalTabPane.getSelectionModel().getSelectedItem();
        JediTerminalWidget widget = getJediTerminalWidget(selectedTab);
        return widget != null ? widget.getSessionConfig().getHost() : null;
    }

    public void onCheckSession(CheckSessionEvent event) {
        if (event.getTarget() == SendCommandEvent.Target.CURRENT_SESSION) {
            Tab activeTab = terminalTabPane.getSelectionModel().getSelectedItem();
            event.setHasSession(getJediTerminalWidget(activeTab) != null);
        } else if (event.getTarget() == SendCommandEvent.Target.FOLDER_SESSIONS) {
            boolean hasSession = false;
            for (Tab tab : terminalTabPane.getTabs()) {
                if (getJediTerminalWidget(tab) != null) {
                    hasSession = true;
                    break;
                }
            }
            event.setHasSession(hasSession);
        } else if (event.getTarget() == SendCommandEvent.Target.ALL_SESSIONS) {
            boolean hasSession = false;
            for (java.util.List<Tab> folderTabs : model.getFolderTabsMap().values()) {
                for (Tab tab : folderTabs) {
                    if (getJediTerminalWidget(tab) != null) {
                        hasSession = true;
                        break;
                    }
                }
                if (hasSession) break;
            }
            event.setHasSession(hasSession);
        }
    }

    public void onSendCommand(SendCommandEvent event) {
        String command = event.getCommand();
        if (event.getTarget() == SendCommandEvent.Target.CURRENT_SESSION) {
            Tab activeTab = terminalTabPane.getSelectionModel().getSelectedItem();
            JediTerminalWidget widget = getJediTerminalWidget(activeTab);
            if (widget != null) {
                widget.sendCommand(command);
            }
        } else if (event.getTarget() == SendCommandEvent.Target.FOLDER_SESSIONS) {
            List<Tab> snapshot = new ArrayList<>(terminalTabPane.getTabs());
            for (Tab tab : snapshot) {
                JediTerminalWidget widget = getJediTerminalWidget(tab);
                if (widget != null) {
                    widget.sendCommand(command);
                }
            }
        } else if (event.getTarget() == SendCommandEvent.Target.ALL_SESSIONS) {
            List<List<Tab>> folderSnapshot = new ArrayList<>(model.getFolderTabsMap().values());
            for (List<Tab> folderTabs : folderSnapshot) {
                List<Tab> tabSnapshot = new ArrayList<>(folderTabs);
                for (Tab tab : tabSnapshot) {
                    JediTerminalWidget widget = getJediTerminalWidget(tab);
                    if (widget != null) {
                        widget.sendCommand(command);
                    }
                }
            }
        }
    }

    public List<SessionConfig> getActiveSessionsSnapshot() {
        List<SessionConfig> snapshots = new ArrayList<>();
        for (List<Tab> folderTabs : model.getFolderTabsMap().values()) {
            for (Tab tab : folderTabs) {
                JediTerminalWidget widget = getJediTerminalWidget(tab);
                if (widget != null) {
                    snapshots.add(widget.getSessionConfig());
                }
            }
        }
        return snapshots;
    }

    private void onCommandExecuted(com.jgl.bovinishell.event.CommandExecutedEvent event) {
        String cmd = event.getCommand();
        if (cmd != null && cmd.trim().length() > 0) {
            javafx.application.Platform.runLater(() -> {
                commandHistory.remove(cmd);
                commandHistory.add(cmd);
                historyIndex = commandHistory.size();
                saveHistory();
            });
        }
    }

    private void onOpenSession(OpenSessionEvent event) {
        openTerminalTab(event.getSessionConfig());
    }

    public JediTerminalWidget getActiveTerminalWidget() {
        Tab activeTab = terminalTabPane.getSelectionModel().getSelectedItem();
        return getJediTerminalWidget(activeTab);
    }

    private final ContextMenu historyMenu = new ContextMenu();

    private void updateReconnectButtonState() {
        if (terminalBottomBar == null) return;
        Platform.runLater(() -> {
            JediTerminalWidget widget = getActiveTerminalWidget();
            if (widget != null) {
                boolean isConnected = widget.isConnected();
                String color = isConnected ? com.jgl.bovinishell.config.AppConstants.COLOR_SUCCESS : com.jgl.bovinishell.config.AppConstants.COLOR_DANGER;
                try {
                    reconnectBtn.setGraphic(SvgUtils.createSvgIconNode(SvgUtils.parseSvg("/icon/flash.svg"), color, 16));
                } catch (Exception e) {
                    log.warn("Failed to update reconnectBtn icon", e);
                }
                searchBtn.setDisable(!isConnected);
                historyBtn.setDisable(!isConnected);
                commandInputField.setDisable(!isConnected);
                if (!isConnected && searchOverlay != null && searchOverlay.isVisible()) {
                    searchOverlay.setVisible(false);
                }
                if (!isConnected && historyOverlay != null && historyOverlay.isVisible()) {
                    historyOverlay.setVisible(false);
                }
            } else {
                try {
                    reconnectBtn.setGraphic(SvgUtils.createSvgIconNode(SvgUtils.parseSvg("/icon/flash.svg"), "#666666", 16));
                } catch (Exception e) {}
                searchBtn.setDisable(true);
                historyBtn.setDisable(true);
                commandInputField.setDisable(true);
                if (searchOverlay != null && searchOverlay.isVisible()) {
                    searchOverlay.setVisible(false);
                }
                if (historyOverlay != null && historyOverlay.isVisible()) {
                    historyOverlay.setVisible(false);
                }
            }
        });
    }

    private void initBottomBar() {
        if (terminalBottomBar == null) return;
        
        historyMenu.setStyle("-fx-base: #ffffff; -fx-control-inner-background: rgba(255,255,255,0.95); -fx-background-color: rgba(255,255,255,0.95); -fx-text-fill: #333333; -fx-effect: dropshadow(three-pass-box, rgba(0,0,0,0.15), 15, 0, 0, 5); -fx-background-radius: 8; -fx-padding: 4;");
        
        try {
            reconnectBtn.setGraphic(SvgUtils.createSvgIconNode(SvgUtils.parseSvg("/icon/flash.svg"), com.jgl.bovinishell.config.AppConstants.COLOR_SUCCESS, 16));
            searchBtn.setGraphic(SvgUtils.createSvgIconNode(SvgUtils.parseSvg("/icon/search.svg"), "#ffffff", 16));
            Node arrowUp = SvgUtils.createSvgIconNode(SvgUtils.parseSvg("/icon/arrow-up.svg"), "#ffffff", 16);
            toggleBottomBarBtn.setGraphic(arrowUp);
        } catch (Exception e) {
            log.warn("Failed to load icons for bottom bar", e);
        }

        commandInputField.setOnKeyPressed(event -> {
            if (event.getCode() == KeyCode.ENTER) {
                String cmd = commandInputField.getText();
                if (cmd != null && !cmd.trim().isEmpty()) {
                    JediTerminalWidget widget = getActiveTerminalWidget();
                    if (widget != null) {
                        if (cmd.trim().length() > 0) {
                            commandHistory.remove(cmd);
                            commandHistory.add(cmd);
                            historyIndex = commandHistory.size();
                            saveHistory();
                        }
                        widget.sendCommand(cmd + "\n");
                        if (clearAfterSend) {
                            commandInputField.clear();
                        }
                    }
                }
            } else if (event.getCode() == KeyCode.UP) {
                if (!commandHistory.isEmpty() && historyIndex > 0) {
                    historyIndex--;
                    commandInputField.setText(commandHistory.get(historyIndex));
                    commandInputField.positionCaret(commandInputField.getText().length());
                }
            } else if (event.getCode() == KeyCode.DOWN) {
                if (!commandHistory.isEmpty() && historyIndex < commandHistory.size() - 1) {
                    historyIndex++;
                    commandInputField.setText(commandHistory.get(historyIndex));
                    commandInputField.positionCaret(commandInputField.getText().length());
                } else {
                    historyIndex = commandHistory.size();
                    commandInputField.clear();
                }
            }
        });

        historyBtn.setOnAction(e -> {
            if (historyOverlay.isVisible()) {
                historyOverlay.setVisible(false);
            } else {
                showHistoryOverlay();
            }
        });

        ContextMenu optionsMenu = new ContextMenu();
        CheckMenuItem clearAfterSendItem = new CheckMenuItem("发送后清空");
        clearAfterSendItem.getStyleClass().addAll("idea-menu-first-item", "idea-menu-last-item");
        clearAfterSendItem.setSelected(true);
        clearAfterSendItem.selectedProperty().addListener((obs, oldVal, newVal) -> {
            clearAfterSend = newVal;
        });
        optionsMenu.getItems().add(clearAfterSendItem);

        optionsBtn.setOnMouseClicked(event -> {
            optionsMenu.show(optionsBtn, javafx.geometry.Side.TOP, 0, 0);
        });

        reconnectBtn.setOnAction(e -> {
            JediTerminalWidget widget = getActiveTerminalWidget();
            if (widget != null) {
                if (widget.isConnected()) {
                    widget.disconnect();
                } else {
                    widget.reconnect();
                }
                updateReconnectButtonState();
            }
        });

        toggleBottomBarBtn.setOnAction(e -> {
            EventBusManager.post(new ToggleToolWindowEvent("CommandEditor"));
        });

        EventBusManager.subscribe(com.jgl.bovinishell.core.event.ToolWindowStateChangedEvent.class, e -> {
            if ("CommandEditor".equals(e.getToolWindowId())) {
                javafx.application.Platform.runLater(() -> {
                    try {
                        javafx.scene.Node arrow = SvgUtils.createSvgIconNode(SvgUtils.parseSvg("/icon/arrow-up.svg"), "#ffffff", 16);
                        if (e.isVisible()) {
                            arrow.setRotate(180);
                        }
                        toggleBottomBarBtn.setGraphic(arrow);
                    } catch (Exception ex) {}
                });
            }
        });

        searchBtn.setOnAction(e -> {
            JediTerminalWidget widget = getActiveTerminalWidget();
            if (widget != null) {
                boolean show = !searchOverlay.isVisible();
                searchOverlay.setVisible(show);
                if (show) {
                    searchBtn.setStyle("-fx-background-color: rgba(255, 255, 255, 0.18); -fx-background-radius: 4px; -fx-cursor: hand; -fx-padding: 3; -fx-min-width: 22px; -fx-min-height: 22px; -fx-max-width: 22px; -fx-max-height: 22px; -fx-alignment: center;");
                    searchField.requestFocus();
                } else {
                    searchBtn.setStyle("-fx-background-color: transparent; -fx-background-radius: 4px; -fx-cursor: hand; -fx-padding: 3; -fx-min-width: 22px; -fx-min-height: 22px; -fx-max-width: 22px; -fx-max-height: 22px; -fx-alignment: center;");
                    widget.clearSearch();
                }
            }
        });
    }

    private void initSearchOverlay() {
        if (searchOverlay == null) return;
        searchField.textProperty().addListener((obs, oldV, newV) -> performSearch());
        try {
            javafx.scene.Node unselectedIcon = SvgUtils.createSvgIconNode(SvgUtils.parseSvg("/icon/case.svg"), "#ffffff", 12);
            javafx.scene.Node selectedIcon = SvgUtils.createSvgIconNode(SvgUtils.parseSvg("/icon/case.svg"), com.jgl.bovinishell.config.AppConstants.COLOR_SUCCESS, 12);
            searchMatchCaseBtn.setGraphic(searchMatchCaseBtn.isSelected() ? selectedIcon : unselectedIcon);
            if (searchMatchCaseBtn.isSelected()) {
                searchMatchCaseBtn.setStyle("-fx-background-color: rgba(255, 255, 255, 0.18); -fx-background-radius: 3px; -fx-cursor: hand; -fx-padding: 2; -fx-min-width: 17px; -fx-min-height: 17px; -fx-max-width: 17px; -fx-max-height: 17px; -fx-alignment: center;");
            } else {
                searchMatchCaseBtn.setStyle("-fx-background-color: transparent; -fx-background-radius: 3px; -fx-cursor: hand; -fx-padding: 2; -fx-min-width: 17px; -fx-min-height: 17px; -fx-max-width: 17px; -fx-max-height: 17px; -fx-alignment: center;");
            }
        } catch (Exception e) {}

        searchMatchCaseBtn.selectedProperty().addListener((obs, oldV, newV) -> {
            try {
                if (newV) {
                    searchMatchCaseBtn.setGraphic(SvgUtils.createSvgIconNode(SvgUtils.parseSvg("/icon/case.svg"), com.jgl.bovinishell.config.AppConstants.COLOR_SUCCESS, 12));
                    searchMatchCaseBtn.setStyle("-fx-background-color: rgba(255, 255, 255, 0.18); -fx-background-radius: 3px; -fx-cursor: hand; -fx-padding: 2; -fx-min-width: 17px; -fx-min-height: 17px; -fx-max-width: 17px; -fx-max-height: 17px; -fx-alignment: center;");
                } else {
                    searchMatchCaseBtn.setGraphic(SvgUtils.createSvgIconNode(SvgUtils.parseSvg("/icon/case.svg"), "#ffffff", 12));
                    searchMatchCaseBtn.setStyle("-fx-background-color: transparent; -fx-background-radius: 3px; -fx-cursor: hand; -fx-padding: 2; -fx-min-width: 17px; -fx-min-height: 17px; -fx-max-width: 17px; -fx-max-height: 17px; -fx-alignment: center;");
                }
            } catch (Exception e) {}
            performSearch();
        });
        
        searchNextBtn.setOnAction(e -> {
            JediTerminalWidget widget = getActiveTerminalWidget();
            if (widget != null) {
                updateSearchResult(widget.findNext());
            }
        });
        
        searchPrevBtn.setOnAction(e -> {
            JediTerminalWidget widget = getActiveTerminalWidget();
            if (widget != null) {
                updateSearchResult(widget.findPrev());
            }
        });
        try {
            javafx.scene.Node prevIcon = SvgUtils.createSvgIconNode(SvgUtils.parseSvg("/icon/arrow-up.svg"), "#ffffff", 12);
            searchPrevBtn.setGraphic(prevIcon);

            javafx.scene.Node nextIcon = SvgUtils.createSvgIconNode(SvgUtils.parseSvg("/icon/arrow-up.svg"), "#ffffff", 12);
            nextIcon.setRotate(180);
            searchNextBtn.setGraphic(nextIcon);

            searchCloseBtn.setGraphic(SvgUtils.createSvgIconNode(SvgUtils.parseSvg("/icon/close-rounded.svg"), "#ffffff", 9.0));
        } catch (Exception e) {}

        searchCloseBtn.setOnAction(e -> {
            searchOverlay.setVisible(false);
            searchBtn.setStyle("-fx-background-color: transparent; -fx-background-radius: 4px; -fx-cursor: hand; -fx-padding: 3; -fx-min-width: 22px; -fx-min-height: 22px; -fx-max-width: 22px; -fx-max-height: 22px; -fx-alignment: center;");
            JediTerminalWidget widget = getActiveTerminalWidget();
            if (widget != null) {
                widget.clearSearch();
                widget.requestFocus();
            }
        });
    }

    private void initHistoryOverlay() {
        if (historyOverlay == null) return;
        
        historyListView.setFixedCellSize(34.0);
        historyListView.setCellFactory(lv -> {
            ListCell<String> cell = new ListCell<String>() {
                private javafx.scene.text.TextFlow textFlow = new javafx.scene.text.TextFlow();
                private ContextMenu contextMenu;
                
                {
                    contextMenu = new ContextMenu();
                    MenuItem deleteItem = new MenuItem("删除");
                    deleteItem.setOnAction(e -> {
                        String itemToRemove = getItem();
                        if (itemToRemove != null) {
                            commandHistory.remove(itemToRemove);
                            saveHistory();
                            updateHistoryListView();
                        }
                    });
                    contextMenu.getItems().add(deleteItem);
                }

                @Override
                protected void updateItem(String item, boolean empty) {
                    super.updateItem(item, empty);
                    if (empty || item == null) {
                        setGraphic(null);
                        setText(null);
                        setStyle("-fx-background-color: transparent;");
                        setContextMenu(null);
                    } else {
                        setContextMenu(contextMenu);
                        setText(null);
                        textFlow.getChildren().clear();
                        
                        java.util.List<String> tokens = new java.util.ArrayList<>();
                        java.util.regex.Matcher m = java.util.regex.Pattern.compile("\\S+|\\s+").matcher(item);
                        while (m.find()) {
                            tokens.add(m.group());
                        }
                        
                        boolean isSelectedRow = isSelected();
                        for (int i = 0; i < tokens.size(); i++) {
                            String token = tokens.get(i);
                            javafx.scene.text.Text t = new javafx.scene.text.Text(token);
                            t.getStyleClass().add("history-item-text");
                            if (!token.trim().isEmpty() && isSelectedRow && i == historySelectedFieldIndex) {
                                t.getStyleClass().add("history-item-text-highlighted");
                            }
                            textFlow.getChildren().add(t);
                        }
                        setGraphic(textFlow);
                    }
                }
            };
            cell.hoverProperty().addListener((obs, wasHovered, isNowHovered) -> {
                if (isNowHovered && !cell.isEmpty()) {
                    historyListView.getSelectionModel().select(cell.getIndex());
                    historyListView.requestFocus();
                }
            });
            return cell;
        });

        historyListView.getSelectionModel().selectedItemProperty().addListener((obs, oldVal, newVal) -> {
            if (historySelectedFieldIndex != -1) {
                historySelectedFieldIndex = -1;
                historyListView.refresh();
            }
        });

        historyListView.setOnKeyPressed(e -> {
            String selectedItem = historyListView.getSelectionModel().getSelectedItem();
            if (e.getCode() == javafx.scene.input.KeyCode.ENTER) {
                if (selectedItem != null) {
                    String toInsert = selectedItem;
                    if (historySelectedFieldIndex >= 0) {
                        java.util.List<String> tokens = new java.util.ArrayList<>();
                        java.util.regex.Matcher m = java.util.regex.Pattern.compile("\\S+|\\s+").matcher(selectedItem);
                        while (m.find()) tokens.add(m.group());
                        if (historySelectedFieldIndex < tokens.size()) {
                            toInsert = tokens.get(historySelectedFieldIndex);
                        }
                    }
                    commandInputField.setText(toInsert);
                    commandInputField.positionCaret(toInsert.length());
                    historyOverlay.setVisible(false);
                    commandInputField.requestFocus();
                }
                e.consume();
            } else if (e.getCode() == javafx.scene.input.KeyCode.ESCAPE) {
                historyOverlay.setVisible(false);
                commandInputField.requestFocus();
                e.consume();
            } else if (e.getCode() == javafx.scene.input.KeyCode.LEFT) {
                if (selectedItem != null) {
                    java.util.List<String> tokens = new java.util.ArrayList<>();
                    java.util.regex.Matcher m = java.util.regex.Pattern.compile("\\S+|\\s+").matcher(selectedItem);
                    while (m.find()) tokens.add(m.group());
                    
                    int nextIndex = historySelectedFieldIndex;
                    if (nextIndex == -1) nextIndex = tokens.size();
                    do {
                        nextIndex--;
                    } while (nextIndex >= 0 && tokens.get(nextIndex).trim().isEmpty());
                    
                    if (nextIndex >= 0) {
                        historySelectedFieldIndex = nextIndex;
                    } else {
                        historySelectedFieldIndex = -1;
                    }
                    historyListView.refresh();
                }
                e.consume();
            } else if (e.getCode() == javafx.scene.input.KeyCode.RIGHT) {
                if (selectedItem != null) {
                    java.util.List<String> tokens = new java.util.ArrayList<>();
                    java.util.regex.Matcher m = java.util.regex.Pattern.compile("\\S+|\\s+").matcher(selectedItem);
                    while (m.find()) tokens.add(m.group());
                    
                    int nextIndex = historySelectedFieldIndex;
                    do {
                        nextIndex++;
                    } while (nextIndex < tokens.size() && tokens.get(nextIndex).trim().isEmpty());
                    
                    if (nextIndex < tokens.size()) {
                        historySelectedFieldIndex = nextIndex;
                    } else {
                        historySelectedFieldIndex = -1;
                    }
                    historyListView.refresh();
                }
                e.consume();
            }
        });

        historyListView.setOnMouseClicked(e -> {
            if (e.getButton() == javafx.scene.input.MouseButton.PRIMARY && (e.getClickCount() == 1 || e.getClickCount() == 2)) {
                String selectedItem = historyListView.getSelectionModel().getSelectedItem();
                if (selectedItem != null) {
                    String toInsert = selectedItem;
                    if (historySelectedFieldIndex >= 0) {
                        java.util.List<String> tokens = new java.util.ArrayList<>();
                        java.util.regex.Matcher m = java.util.regex.Pattern.compile("\\S+|\\s+").matcher(selectedItem);
                        while (m.find()) tokens.add(m.group());
                        if (historySelectedFieldIndex < tokens.size()) {
                            toInsert = tokens.get(historySelectedFieldIndex);
                        }
                    }
                    commandInputField.setText(toInsert);
                    commandInputField.positionCaret(toInsert.length());
                    historyOverlay.setVisible(false);
                    commandInputField.requestFocus();
                }
            }
        });

        clearHistoryBtn.setOnAction(e -> {
            commandHistory.clear();
            historyListView.getItems().clear();
            historyIndex = 0;
            saveHistory();
            commandInputField.clear();
            historyOverlay.setVisible(false);
        });

        historySearchField.textProperty().addListener((obs, oldV, newV) -> updateHistoryListView());
        
        historySearchField.setOnKeyPressed(e -> {
            if (e.getCode() == javafx.scene.input.KeyCode.DOWN || e.getCode() == javafx.scene.input.KeyCode.UP) {
                historyListView.requestFocus();
                if (historyListView.getSelectionModel().getSelectedIndex() < 0 && !historyListView.getItems().isEmpty()) {
                    historyListView.getSelectionModel().select(0);
                }
            } else if (e.getCode() == javafx.scene.input.KeyCode.ENTER) {
                String selected = historyListView.getSelectionModel().getSelectedItem();
                if (selected != null) {
                    commandInputField.setText(selected);
                    commandInputField.positionCaret(selected.length());
                }
                historyOverlay.setVisible(false);
                commandInputField.requestFocus();
            } else if (e.getCode() == javafx.scene.input.KeyCode.ESCAPE) {
                historyOverlay.setVisible(false);
                commandInputField.requestFocus();
            }
        });
    }

    private void updateHistoryListView() {
        if (historyListView == null || historySearchField == null) return;
        String filter = historySearchField.getText();
        if (filter == null) filter = "";
        filter = filter.trim().toLowerCase();
        
        historyListView.getItems().clear();
        for (int i = commandHistory.size() - 1; i >= 0; i--) {
            String cmd = commandHistory.get(i);
            if (filter.isEmpty() || cmd.toLowerCase().contains(filter)) {
                historyListView.getItems().add(cmd);
            }
        }
        
        int itemCount = historyListView.getItems().size();
        int displayCount = Math.min(10, itemCount);
        double targetHeight = Math.max(0, displayCount * 34.0 + 2.0);
        historyListView.setPrefHeight(targetHeight);
        historyListView.setMinHeight(targetHeight);
        historyListView.setMaxHeight(targetHeight);

        if (!historyListView.getItems().isEmpty()) {
            historyListView.getSelectionModel().select(0);
        }
    }

    private void showHistoryOverlay() {
        if (historyOverlay == null) return;
        historySearchField.clear();
        updateHistoryListView();
        historyOverlay.setVisible(true);
        historySearchField.requestFocus();
    }

    private void loadHistory() {
        java.util.List<String> lines = com.jgl.bovinishell.config.LocalDataManager.loadData(
            "command_history.json",
            null,
            new com.google.gson.reflect.TypeToken<java.util.List<String>>() {},
            java.util.ArrayList::new
        );
        if (lines != null) {
            commandHistory.addAll(lines);
            historyIndex = commandHistory.size();
        }
    }

    private void saveHistory() {
        com.jgl.bovinishell.config.LocalDataManager.saveData("command_history.json", new java.util.ArrayList<>(commandHistory));
    }

    private void performSearch() {
        JediTerminalWidget widget = getActiveTerminalWidget();
        if (widget != null) {
            String text = searchField.getText();
            if (text == null || text.isEmpty()) {
                widget.clearSearch();
                searchResultLabel.setText("0/0");
            } else {
                updateSearchResult(widget.findTextInTerminal(text, !searchMatchCaseBtn.isSelected()));
            }
        }
    }

    private void updateSearchResult(com.jediterm.terminal.SubstringFinder.FindResult result) {
        if (result != null && !result.getItems().isEmpty()) {
            com.jediterm.terminal.SubstringFinder.FindResult.FindItem item = result.selectedItem();
            searchResultLabel.setText((item.getIndex()) + " of " + result.getItems().size());
        } else {
            searchResultLabel.setText("0/0");
        }
    }

    private java.nio.file.Path getHistoryFilePath() {
        java.io.File dir = new java.io.File(com.jgl.bovinishell.config.AppConstants.APP_DATA_DIR);
        if (!dir.exists()) {
            dir.mkdirs();
        }
        return java.nio.file.Paths.get(dir.getAbsolutePath(), "history.txt");
    }

    private void onCloseSessionTerminals(com.jgl.bovinishell.core.event.CloseSessionTerminalsEvent event) {
        if (sessionManager != null) {
            sessionManager.closeSessionTerminals(event.getSessionName());
        }
    }

}
