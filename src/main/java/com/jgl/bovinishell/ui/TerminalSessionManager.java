package com.jgl.bovinishell.ui;

import com.jgl.bovinishell.config.AppConstants;
import com.jgl.bovinishell.config.I18nKeys;
import com.jgl.bovinishell.config.SessionConfig;
import com.jgl.bovinishell.connection.ConnectionManager;
import com.jgl.bovinishell.connection.TerminalConnection;
import com.jgl.bovinishell.core.AppContext;
import com.jgl.bovinishell.core.AppExecutors;
import com.jgl.bovinishell.core.EventBusManager;
import com.jgl.bovinishell.core.event.*;
import com.jgl.bovinishell.model.ActiveSessionInfo;
import com.jgl.bovinishell.model.NotificationItem;
import com.jgl.bovinishell.model.TerminalModel;
import com.jgl.bovinishell.model.TerminalTab;
import com.jgl.bovinishell.ssh.SshService;
import com.jgl.bovinishell.ssh.SshTtyConnector;
import com.jgl.bovinishell.utils.I18nUtils;
import com.jgl.bovinishell.utils.ThemeUtils;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import javax.swing.*;
import java.awt.*;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.CompletableFuture;

/**
 * Swing 版本的终端会话管理器。
 * <p>
 * 负责管理终端标签页的创建、关闭、文件夹切换等生命周期操作。
 */

public class TerminalSessionManager {
    private static final DateTimeFormatter NOTIFICATION_TIME_FMT = DateTimeFormatter.ofPattern("yyyy/M/d HH:mm");
    private static final Logger log = LoggerFactory.getLogger(TerminalSessionManager.class);
    private final TerminalModel model;
    private final JTabbedPane terminalTabbedPane;
    private final MainWindow mainWindow;
    private final ConnectionManager connectionManager;

    public TerminalSessionManager(TerminalModel model, JTabbedPane terminalTabbedPane, MainWindow mainWindow) {
        this(model, terminalTabbedPane, mainWindow, AppContext.getService(ConnectionManager.class));
    }

    public TerminalSessionManager(TerminalModel model, JTabbedPane terminalTabbedPane, MainWindow mainWindow, ConnectionManager connectionManager) {
        this.model = model;
        this.terminalTabbedPane = terminalTabbedPane;
        this.mainWindow = mainWindow;
        this.connectionManager = connectionManager != null ? connectionManager : AppContext.getService(ConnectionManager.class);
        this.terminalTabbedPane.addChangeListener(e -> onTabSelectionChanged());
        // 订阅事件
        EventBusManager.subscribe(OpenSessionEvent.class, this::onOpenSession);
        EventBusManager.subscribe(SshSessionStatusEvent.class, this::onSshSessionStatus);
        EventBusManager.subscribe(CloseSessionTerminalsEvent.class, this::onCloseSessionTerminals);
        EventBusManager.subscribe(FolderSwitchedEvent.class, this::onFolderSwitched);
    }

    /**
     * 打开新的终端标签页（统一通过策略模式路由 SSH 或本地终端）
     */
    public void openTerminalTab(SessionConfig config) {
        String folderName = config.getFolderName() != null ? config.getFolderName() : AppConstants.DEFAULT_FOLDER;
        // 确保文件夹存在
        model.getFolderTabsMap().computeIfAbsent(folderName, k -> new ArrayList<>());
        // 生成标签序号与会话名称（基于当前文件夹中该会话的存量动态计算）
        int count = getNextSessionIndex(folderName, config.getName());
        String tabTitle = config.getName();

        // 统一创建占位标签页，显示"连接中..."
        String connectingTitle = tabTitle + I18nUtils.getString(I18nKeys.INDEX_TAB_CONNECTING);
        TerminalTab placeholderTab = new TerminalTab(count, connectingTitle, config, null);
        placeholderTab.setOnClose(() -> closeTab(placeholderTab));
        addTabToUI(folderName, placeholderTab);

        // 通过连接管理器路由对应协议策略并异步建立连接
        connectionManager.connect(config).thenAcceptAsync(connection -> {
            SwingUtilities.invokeLater(() -> {
                try {
                    SwingTerminalPanel terminalPanel = new SwingTerminalPanel(config, connection);
                    int index = placeholderTab.getTabComponent() != null
                            ? terminalTabbedPane.indexOfTabComponent(placeholderTab.getTabComponent())
                            : terminalTabbedPane.indexOfTab(placeholderTab.getTitle());
                    if (index >= 0) {
                        // 原地无缝替换占位标签页，彻底杜绝标签页销毁重建与黑屏闪烁
                        placeholderTab.setTitle(tabTitle);
                        placeholderTab.setTerminalPanel(terminalPanel);
                        placeholderTab.setConnected(true);
                        terminalTabbedPane.setTitleAt(index, tabTitle);
                        terminalTabbedPane.setComponentAt(index, terminalPanel);
                        terminalTabbedPane.setTabComponentAt(index, placeholderTab.getTabComponent());
                        terminalTabbedPane.setSelectedIndex(index);
                        terminalPanel.requestFocusInTerminal();
                        notifyTabsCountChanged();
                    } else {
                        // 如果占位标签页在连接过程中已被关闭或不存在
                        int newCount = getNextSessionIndex(folderName, config.getName());
                        TerminalTab newTab = new TerminalTab(newCount, tabTitle, config, terminalPanel);
                        newTab.setConnected(true);
                        newTab.setOnClose(() -> closeTab(newTab));
                        addTabToUI(folderName, newTab);
                    }
                    // 派发会话切换事件，确保右侧状态栏与 SFTP 管理器能监控新会话（不再默认强行自动弹出右侧同步状态卡片）
                    EventBusManager.post(new TerminalTabSwitchedEvent(placeholderTab.getId()));
                    if (connection.getNativeHandle() instanceof SshService sshSvc) {
                        EventBusManager.post(new SessionSwitchedEvent(sshSvc, config.getHost()));
                        sendSshConnectSuccessNotification(config);
                    }
                } catch (Exception e) {
                    handleConnectFailure(placeholderTab, config, e);
                }
            });
        }, AppExecutors.io()).exceptionally(ex -> {
            SwingUtilities.invokeLater(() -> handleConnectFailure(placeholderTab, config, ex));
            return null;
        });
    }

    private void handleConnectFailure(TerminalTab placeholderTab, SessionConfig config, Throwable ex) {
        log.error("Failed to connect terminal session for {}", config != null ? config.getName() : "unknown", ex);
        String folderName = config != null && config.getFolderName() != null ? config.getFolderName() : model.getCurrentFolder();
        List<TerminalTab> folderTabs = model.getFolderTabsMap().get(folderName);
        if (folderTabs != null) {
            folderTabs.remove(placeholderTab);
            if (folderTabs.isEmpty()) {
                model.getFolderTabsMap().remove(folderName);
            }
        }
        reindexTabs(folderName);
        int index = placeholderTab.getTabComponent() != null
                ? terminalTabbedPane.indexOfTabComponent(placeholderTab.getTabComponent())
                : terminalTabbedPane.indexOfTab(placeholderTab.getTitle());
        if (index >= 0) {
            terminalTabbedPane.removeTabAt(index);
        }
        String errorMsg = ex != null && ex.getCause() != null ? ex.getCause().getMessage() : (ex != null ? ex.getMessage() : "Unknown error");
        NotificationItem item = new NotificationItem(
                I18nUtils.getString(I18nKeys.NOTIFICATION_ERROR),
                I18nUtils.getString(I18nKeys.NOTIFICATION_SSH_CONNECT_FAILED, errorMsg),
                LocalDateTime.now().format(NOTIFICATION_TIME_FMT),
                null, null,
                NotificationItem.NotificationType.ERROR
        );
        EventBusManager.post(new NewNotificationEvent(item));
        notifyTabsCountChanged();
    }

    /**
     * 计算指定文件夹下特定会话的下一个可用自然序号
     */
    private int getNextSessionIndex(String folderName, String configName) {
        List<TerminalTab> tabs = model.getFolderTabsMap().get(folderName);
        if (tabs == null || tabs.isEmpty()) {
            return 1;
        }
        int count = 0;
        for (TerminalTab t : tabs) {
            String name = t.getConfig() != null ? t.getConfig().getName() : "";
            if (name.equals(configName)) {
                count++;
            }
        }
        return count + 1;
    }

    /**
     * 动态对指定文件夹下的所有会话标签页重新按序编号 (1, 2, 3...)
     * 确保相同主机/配置的会话序号始终从 1 开始严格连续递增，杜绝序号重复、空洞或关闭后残留错位
     */
    public void reindexTabs(String folderName) {
        List<TerminalTab> tabs = model.getFolderTabsMap().get(folderName);
        if (tabs == null || tabs.isEmpty()) {
            model.getSessionCounts().clear();
            return;
        }
        Map<String, Integer> counter = new HashMap<>();
        for (TerminalTab t : tabs) {
            String configName = t.getConfig() != null ? t.getConfig().getName() : "";
            int nextIdx = counter.getOrDefault(configName, 0) + 1;
            counter.put(configName, nextIdx);
            t.setSessionIndex(nextIdx);
        }
        // 同步当前文件夹各会话的活动计数
        for (Map.Entry<String, Integer> entry : counter.entrySet()) {
            model.getSessionCounts().put(entry.getKey(), entry.getValue());
        }
    }

    /**
     * 创建占位内容面板（带卡片背景，防止未连接时黑屏）
     */
    private JPanel createPlaceholderPanel() {
        JPanel placeholder = new JPanel(new BorderLayout());
        placeholder.setBackground(ThemeUtils.getCardBackgroundColor());
        placeholder.setOpaque(true);
        return placeholder;
    }

    /**
     * 将标签页添加到 UI
     */
    private void addTabToUI(String folderName, TerminalTab tab) {
        model.addTabToFolder(folderName, tab);
        tab.setParentContext(terminalTabbedPane, this);
        reindexTabs(folderName);
        // 只有当前文件夹的标签页才显示在 TabbedPane 中
        if (folderName.equals(model.getCurrentFolder())) {
            Component content = tab.getTerminalPanel() != null ? tab.getTerminalPanel() : createPlaceholderPanel();
            terminalTabbedPane.addTab(tab.getTitle(), content);
            terminalTabbedPane.setTabComponentAt(terminalTabbedPane.getTabCount() - 1, tab.getTabComponent());
            // 选中新标签页
            terminalTabbedPane.setSelectedIndex(terminalTabbedPane.getTabCount() - 1);
            // 请求焦点
            if (tab.getTerminalPanel() != null) {
                tab.getTerminalPanel().requestFocusInTerminal();
            }
        }
        terminalTabbedPane.repaint();
        notifyTabsCountChanged();
    }

    /**
     * 关闭指定标签页
     */
    public void closeTab(int tabIndex) {
        if (tabIndex < 0 || tabIndex >= terminalTabbedPane.getTabCount()) {
            return;
        }
        // 从模型中获取对应的 TerminalTab
        String folderName = model.getCurrentFolder();
        List<TerminalTab> folderTabs = model.getFolderTabsMap().get(folderName);
        if (folderTabs != null && tabIndex < folderTabs.size()) {
            TerminalTab tab = folderTabs.get(tabIndex);
            closeTab(tab);
        }
    }

    /**
     * 关闭指定的标签页
     */
    public void closeTab(TerminalTab tab) {
        String folderName = model.getCurrentFolder();
        List<TerminalTab> folderTabs = model.getFolderTabsMap().get(folderName);
        if (folderTabs != null) {
            folderTabs.remove(tab);
            if (folderTabs.isEmpty()) {
                model.getFolderTabsMap().remove(folderName);
            }
        }
        reindexTabs(folderName);
        // 从 UI 移除
        int index = -1;
        if (tab.getTabComponent() != null) {
            index = terminalTabbedPane.indexOfTabComponent(tab.getTabComponent());
        }
        if (index < 0 && tab.getTerminalPanel() != null) {
            index = terminalTabbedPane.indexOfComponent(tab.getTerminalPanel());
        }
        if (index < 0) {
            index = terminalTabbedPane.indexOfTab(tab.getTitle());
        }
        if (index >= 0 && index < terminalTabbedPane.getTabCount()) {
            terminalTabbedPane.removeTabAt(index);
        }
        // 关闭终端面板与底层 SSH 服务
        if (tab.getTerminalPanel() != null) {
            tab.getTerminalPanel().close();
            if (tab.getTerminalPanel().getSshService() != null) {
                tab.getTerminalPanel().getSshService().disconnect();
            }
        }
        // 如果关闭的是最后一个标签页，展示欢迎页面并隐藏右侧系统信息面板
        if (terminalTabbedPane.getTabCount() == 0) {
            if (mainWindow != null && mainWindow.getTerminalAreaController() != null) {
                mainWindow.getTerminalAreaController().showWelcomeView();
            }
            if (mainWindow != null && mainWindow.getToolWindowManager() != null) {
                mainWindow.getToolWindowManager().hideRight();
            }
            EventBusManager.post(new TerminalTabSwitchedEvent(null));
            EventBusManager.post(new SessionSwitchedEvent(null, null));
        }
        terminalTabbedPane.repaint();
        notifyTabsCountChanged();
    }

    /**
     * 关闭当前文件夹中除指定标签外的所有其他标签页
     */
    public void closeOtherTabs(TerminalTab keepTab) {
        String folderName = model.getCurrentFolder();
        List<TerminalTab> tabs = new ArrayList<>(model.getFolderTabsMap().getOrDefault(folderName, new ArrayList<>()));
        for (TerminalTab tab : tabs) {
            if (tab != keepTab) {
                closeTab(tab);
            }
        }
    }

    /**
     * 关闭当前文件夹中指定标签右侧的所有标签页
     */
    public void closeRightTabs(TerminalTab targetTab) {
        String folderName = model.getCurrentFolder();
        List<TerminalTab> tabs = new ArrayList<>(model.getFolderTabsMap().getOrDefault(folderName, new ArrayList<>()));
        int idx = tabs.indexOf(targetTab);
        if (idx >= 0) {
            for (int i = tabs.size() - 1; i > idx; i--) {
                closeTab(tabs.get(i));
            }
        }
    }

    /**
     * 关闭当前文件夹中的所有标签页
     */
    public void closeAllTabsInCurrentFolder() {
        String folderName = model.getCurrentFolder();
        closeFolderTerminals(folderName);
    }

    /**
     * 选中并激活指定标签页
     */
    public void selectTab(TerminalTab tab) {
        if (tab == null) return;
        int idx = -1;
        if (tab.getTabComponent() != null) {
            idx = terminalTabbedPane.indexOfTabComponent(tab.getTabComponent());
        }
        if (idx < 0 && tab.getTerminalPanel() != null) {
            idx = terminalTabbedPane.indexOfComponent(tab.getTerminalPanel());
        }
        if (idx < 0) {
            String folderName = model.getCurrentFolder();
            List<TerminalTab> folderTabs = model.getFolderTabsMap().get(folderName);
            if (folderTabs != null) {
                idx = folderTabs.indexOf(tab);
            }
        }
        if (idx < 0) {
            idx = terminalTabbedPane.indexOfTab(tab.getTitle());
        }
        if (idx >= 0 && idx < terminalTabbedPane.getTabCount()) {
            terminalTabbedPane.setSelectedIndex(idx);
        }
        if (tab.getTerminalPanel() != null) {
            tab.getTerminalPanel().requestFocusInTerminal();
        }
        terminalTabbedPane.repaint();
    }

    /**
     * 复制/克隆指定的终端标签页（使用相同的会话配置发起新连接）
     */
    public void duplicateTab(TerminalTab tab) {
        if (tab == null) return;
        SessionConfig cfg = tab.getConfig();
        if (cfg != null) {
            openTerminalTab(cfg);
        }
    }

    /**
     * 关闭所有终端
     */
    public void closeAllTerminals() {
        for (List<TerminalTab> tabs : model.getFolderTabsMap().values()) {
            for (TerminalTab tab : tabs) {
                if (tab.getTerminalPanel() != null) {
                    tab.getTerminalPanel().close();
                    if (tab.getTerminalPanel().getSshService() != null) {
                        tab.getTerminalPanel().getSshService().disconnect();
                    }
                }
            }
        }
        model.getFolderTabsMap().clear();
        terminalTabbedPane.removeAll();
        if (mainWindow != null && mainWindow.getToolWindowManager() != null) {
            mainWindow.getToolWindowManager().hideRight();
        }
        EventBusManager.post(new TerminalTabSwitchedEvent(null));
        EventBusManager.post(new SessionSwitchedEvent(null, null));
    }

    /**
     * 关闭指定文件夹的所有终端
     */
    public void closeFolderTerminals(String folderName) {
        List<TerminalTab> folderTabs = new ArrayList<>(model.getFolderTabsMap().getOrDefault(folderName, new ArrayList<>()));
        for (TerminalTab tab : folderTabs) {
            closeTab(tab);
        }
    }

    /**
     * 切换文件夹
     */
    public void switchFolder(String folderName) {
        model.setSwitchingFolder(true);
        try {
            model.setCurrentFolder(folderName);
            terminalTabbedPane.removeAll();
            List<TerminalTab> folderTabs = model.getFolderTabsMap().get(folderName);
            if (folderTabs != null && !folderTabs.isEmpty()) {
                reindexTabs(folderName);
                for (TerminalTab tab : folderTabs) {
                    tab.setParentContext(terminalTabbedPane, this);
                    Component content = tab.getTerminalPanel() != null ? tab.getTerminalPanel() : createPlaceholderPanel();
                    terminalTabbedPane.addTab(tab.getTitle(), content);
                    terminalTabbedPane.setTabComponentAt(terminalTabbedPane.getTabCount() - 1, tab.getTabComponent());
                }
                terminalTabbedPane.setSelectedIndex(0);
                // 请求焦点
                TerminalTab firstTab = folderTabs.get(0);
                if (firstTab.getTerminalPanel() != null) {
                    firstTab.getTerminalPanel().requestFocusInTerminal();
                }
            }
        } finally {
            model.setSwitchingFolder(false);
        }
        terminalTabbedPane.repaint();
        notifyTabsCountChanged();
    }

    /**
     * 获取当前选中的终端面板
     */
    public SwingTerminalPanel getCurrentTerminalPanel() {
        if (mainWindow != null && mainWindow.getTerminalAreaController() != null
                && mainWindow.getTerminalAreaController().isTiledMode()) {
            SwingTerminalPanel panel = mainWindow.getTerminalAreaController().getTiledActiveTerminalPanel();
            if (panel != null) {
                return panel;
            }
        }
        int index = terminalTabbedPane.getSelectedIndex();
        if (index >= 0) {
            String folderName = model.getCurrentFolder();
            List<TerminalTab> folderTabs = model.getFolderTabsMap().get(folderName);
            if (folderTabs != null && index < folderTabs.size()) {
                TerminalTab tab = folderTabs.get(index);
                if (tab != null && tab.getTerminalPanel() != null) {
                    return tab.getTerminalPanel();
                }
            }
            Component comp = terminalTabbedPane.getComponentAt(index);
            if (comp instanceof SwingTerminalPanel) {
                return (SwingTerminalPanel) comp;
            }
        }
        return null;
    }

    private void notifyTabsCountChanged() {
        if (mainWindow != null && mainWindow.getTerminalAreaController() != null) {
            mainWindow.getTerminalAreaController().onTabsCountChanged();
        }
    }

    /**
     * 发送命令到当前终端
     */
    public void sendCommandToCurrent(String command) {
        SwingTerminalPanel panel = getCurrentTerminalPanel();
        if (panel != null) {
            panel.sendCommand(command);
        } else {
            JOptionPane.showMessageDialog(terminalTabbedPane,
                    com.jgl.bovinishell.utils.I18nUtils.getString(com.jgl.bovinishell.config.I18nKeys.INDEX_TAB_NO_SERVER_CONNECTED),
                    com.jgl.bovinishell.utils.I18nUtils.getString(com.jgl.bovinishell.config.I18nKeys.COMMON_INFO),
                    JOptionPane.WARNING_MESSAGE);
        }
    }

    /**
     * 发送命令到当前文件夹下的所有活动终端
     */
    public void sendCommandToAll(String command) {
        String folderName = model.getCurrentFolder();
        List<TerminalTab> folderTabs = model.getFolderTabsMap().get(folderName);
        if (folderTabs != null && !folderTabs.isEmpty()) {
            for (TerminalTab tab : folderTabs) {
                if (tab.getTerminalPanel() != null) {
                    tab.getTerminalPanel().sendCommand(command);
                }
            }
        } else {
            JOptionPane.showMessageDialog(terminalTabbedPane,
                    com.jgl.bovinishell.utils.I18nUtils.getString(com.jgl.bovinishell.config.I18nKeys.INDEX_TAB_NO_SERVER_CONNECTED),
                    com.jgl.bovinishell.utils.I18nUtils.getString(com.jgl.bovinishell.config.I18nKeys.COMMON_INFO),
                    JOptionPane.WARNING_MESSAGE);
        }
    }

    /**
     * 原地重连指定终端标签页的 SSH 会话（不关闭/销毁标签页，不重复弹窗）
     *
     * @param tab 要重连的终端标签页
     */
    public void reconnectTab(TerminalTab tab) {
        if (tab == null || tab.getConfig() == null) {
            return;
        }
        SessionConfig config = tab.getConfig();
        SwingTerminalPanel terminalPanel = tab.getTerminalPanel();
        if (terminalPanel == null) {
            return;
        }
        tab.setConnected(false);

        // 关键步骤1：先优雅停止旧终端会话并关闭旧管道流，让旧 EmulatorTask 安全退出
        terminalPanel.prepareForReconnect();

        // 通过连接管理器统一重新发起连接
        connectionManager.connect(config).thenAccept(connection -> {
            SwingUtilities.invokeLater(() -> {
                try {
                    terminalPanel.reconnect(connection);
                    tab.setConnected(true);
                    if (connection.getNativeHandle() instanceof SshService sshService) {
                        EventBusManager.post(new SshSessionStatusEvent(config, SshSessionStatusEvent.Status.CONNECTED, sshService));
                        EventBusManager.post(new SessionSwitchedEvent(sshService, config.getHost()));
                        sendSshConnectSuccessNotification(config);
                    }
                } catch (Exception e) {
                    log.error("Failed to apply reconnected session to tab", e);
                }
            });
        }).exceptionally(ex -> {
            SwingUtilities.invokeLater(() -> {
                tab.setConnected(false);
                String errorMsg = ex != null && ex.getCause() != null ? ex.getCause().getMessage() : (ex != null ? ex.getMessage() : "Reconnect failed");
                NotificationItem item = new NotificationItem(
                        I18nUtils.getString(I18nKeys.NOTIFICATION_ERROR),
                        I18nUtils.getString(I18nKeys.NOTIFICATION_SSH_CONNECT_FAILED, errorMsg),
                        LocalDateTime.now().format(NOTIFICATION_TIME_FMT),
                        null, null,
                        NotificationItem.NotificationType.ERROR
                );
                EventBusManager.post(new NewNotificationEvent(item));
            });
            return null;
        });
    }

    private void sendSshConnectSuccessNotification(SessionConfig config) {
        if (config == null) return;
        String host = config.getHost() != null ? config.getHost() : config.getName();
        String user = config.getUsername() != null && !config.getUsername().isEmpty()
                ? config.getUsername() + "@" : "";
        String portSuffix = (config.getPort() > 0 && config.getPort() != 22) ? ":" + config.getPort() : "";
        String target = user + host + portSuffix;

        NotificationItem item = new NotificationItem(
                I18nUtils.getString(I18nKeys.NOTIFICATION_SSH_CONNECT_SUCCESS),
                I18nUtils.getString(I18nKeys.NOTIFICATION_SSH_CONNECT_SUCCESS_SUBTITLE, target),
                LocalDateTime.now().format(NOTIFICATION_TIME_FMT),
                null, null,
                NotificationItem.NotificationType.SUCCESS
        );
        EventBusManager.post(new NewNotificationEvent(item));
    }

    /**
     * 原地重连当前选中的终端标签页
     */
    public void reconnectCurrentTab() {
        SwingTerminalPanel panel = getCurrentTerminalPanel();
        if (panel != null) {
            TerminalTab tab = model.getTabByPanel(panel);
            if (tab != null) {
                reconnectTab(tab);
            }
        }
    }

    // --- 事件处理 ---
    private void onOpenSession(OpenSessionEvent event) {
        openTerminalTab(event.getSessionConfig());
    }

    private void onSshSessionStatus(SshSessionStatusEvent event) {
        boolean isConnected = (event.getStatus() == SshSessionStatusEvent.Status.CONNECTED);
        for (List<TerminalTab> folderTabs : model.getFolderTabsMap().values()) {
            if (folderTabs != null) {
                for (TerminalTab tab : folderTabs) {
                    if (tab.getTerminalPanel() != null && tab.getTerminalPanel().getSshService() == event.getSshService()) {
                        tab.setConnected(isConnected);
                    }
                }
            }
        }
    }

    private void onCloseSessionTerminals(CloseSessionTerminalsEvent event) {
        closeSessionTerminals(event.getSessionName());
    }

    private void onFolderSwitched(FolderSwitchedEvent event) {
        switchFolder(event.getFolderName());
    }

    /**
     * 关闭指定会话名称的所有终端
     */
    public void closeSessionTerminals(String sessionName) {
        List<TerminalTab> tabsToClose = new ArrayList<>();
        for (List<TerminalTab> folderTabs : model.getFolderTabsMap().values()) {
            for (TerminalTab tab : folderTabs) {
                if (sessionName.equals(tab.getConfig().getName())) {
                    tabsToClose.add(tab);
                }
            }
        }
        for (TerminalTab tab : tabsToClose) {
            closeTab(tab);
        }
    }

    /**
     * 标签页切换响应：自动派发对应会话状态切换事件
     */
    private void onTabSelectionChanged() {
        if (model.isSwitchingFolder()) {
            return;
        }
        int index = terminalTabbedPane.getSelectedIndex();
        if (index >= 0 && index < terminalTabbedPane.getTabCount()) {
            String folderName = model.getCurrentFolder();
            List<TerminalTab> folderTabs = model.getFolderTabsMap().get(folderName);
            Component currentTabComp = terminalTabbedPane.getTabComponentAt(index);
            TerminalTab tab = null;
            if (folderTabs != null) {
                if (currentTabComp != null) {
                    for (TerminalTab t : folderTabs) {
                        if (t.getTabComponent() == currentTabComp) {
                            tab = t;
                            break;
                        }
                    }
                }
                if (tab == null && index < folderTabs.size()) {
                    tab = folderTabs.get(index);
                }
            }
            if (tab != null) {
                if (tab.getTerminalPanel() != null) {
                    tab.getTerminalPanel().requestFocusInTerminal();
                }
                EventBusManager.post(new TerminalTabSwitchedEvent(tab.getId()));
                if (tab.getTerminalPanel() != null && tab.getTerminalPanel().getSshService() != null) {
                    SshService sshService = tab.getTerminalPanel().getSshService();
                    if (sshService.getSession() != null && !sshService.getSession().isClosed()) {
                        String host = tab.getConfig() != null ? tab.getConfig().getHost() : "";
                        EventBusManager.post(new SessionSwitchedEvent(sshService, host));
                        return;
                    }
                }
            }
        }
        EventBusManager.post(new TerminalTabSwitchedEvent(null));
        EventBusManager.post(new SessionSwitchedEvent(null, null));
    }

    public static final String ACTIVE_SESSIONS_FILE = AppConstants.APP_DATA_DIR + java.io.File.separator + "active_sessions.json";

    /**
     * 获取当前所有活跃打开的会话快照列表
     */
    public List<ActiveSessionInfo> getActiveSessionSnapshots() {
        List<ActiveSessionInfo> snapshots = new ArrayList<>();
        for (Map.Entry<String, List<TerminalTab>> entry : model.getFolderTabsMap().entrySet()) {
            String folder = entry.getKey();
            List<TerminalTab> tabs = entry.getValue();
            if (tabs != null) {
                for (TerminalTab tab : tabs) {
                    if (tab.getConfig() != null) {
                        snapshots.add(new ActiveSessionInfo(tab.getConfig().getId(), folder, tab.getConfig().getName()));
                    }
                }
            }
        }
        return snapshots;
    }

    /**
     * 将当前打开的活跃会话快照持久化到本地文件
     */
    public void saveActiveSessionsSnapshot() {
        List<ActiveSessionInfo> snapshots = getActiveSessionSnapshots();
        java.io.File file = new java.io.File(ACTIVE_SESSIONS_FILE);
        try {
            if (file.getParentFile() != null && !file.getParentFile().exists()) {
                file.getParentFile().mkdirs();
            }
            com.google.gson.Gson gson = new com.google.gson.GsonBuilder().setPrettyPrinting().create();
            try (java.io.Writer writer = new java.io.OutputStreamWriter(new java.io.FileOutputStream(file), java.nio.charset.StandardCharsets.UTF_8)) {
                gson.toJson(snapshots, writer);
            }
            log.info("Saved {} active sessions snapshot to {}", snapshots.size(), file.getAbsolutePath());
        } catch (Exception e) {
            log.error("Failed to save active sessions snapshot", e);
        }
    }

    /**
     * 清理活跃会话快照文件
     */
    public void clearActiveSessionsSnapshot() {
        try {
            java.io.File file = new java.io.File(ACTIVE_SESSIONS_FILE);
            if (file.exists()) {
                file.delete();
            }
        } catch (Exception e) {
            log.warn("Failed to clear active sessions snapshot", e);
        }
    }

    /**
     * 从本地快照恢复上次打开的活跃会话
     */
    public void restoreActiveSessions() {
        java.io.File file = new java.io.File(ACTIVE_SESSIONS_FILE);
        if (!file.exists() || file.length() == 0) {
            return;
        }
        try {
            com.google.gson.Gson gson = new com.google.gson.Gson();
            java.lang.reflect.Type listType = new com.google.gson.reflect.TypeToken<List<ActiveSessionInfo>>(){}.getType();
            List<ActiveSessionInfo> snapshots;
            try (java.io.Reader reader = new java.io.InputStreamReader(new java.io.FileInputStream(file), java.nio.charset.StandardCharsets.UTF_8)) {
                snapshots = gson.fromJson(reader, listType);
            }
            if (snapshots == null || snapshots.isEmpty()) {
                return;
            }
            com.jgl.bovinishell.repository.SessionRepository sessionRepo = AppContext.getService(com.jgl.bovinishell.repository.SessionRepository.class);
            if (sessionRepo == null) {
                return;
            }
            for (ActiveSessionInfo info : snapshots) {
                java.util.Optional<SessionConfig> opt = sessionRepo.findById(info.getSessionId());
                if (opt.isEmpty() && info.getSessionName() != null) {
                    opt = sessionRepo.findByName(info.getSessionName());
                }
                opt.ifPresent(cfg -> {
                    if (info.getFolderName() != null && !info.getFolderName().isBlank()) {
                        cfg.setFolderName(info.getFolderName());
                    }
                    openTerminalTab(cfg);
                });
            }
            log.info("Successfully restored {} active sessions on startup", snapshots.size());
        } catch (Exception e) {
            log.error("Failed to restore active sessions", e);
        }
    }
}
