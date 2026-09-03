package com.jgl.bovinishell.ui;

import com.jgl.bovinishell.config.AppConstants;
import com.jgl.bovinishell.config.I18nKeys;
import com.jgl.bovinishell.config.SessionConfig;
import com.jgl.bovinishell.core.AppExecutors;
import com.jgl.bovinishell.core.EventBusManager;
import com.jgl.bovinishell.core.event.*;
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
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.CompletableFuture;

/**
 * Swing 版本的终端会话管理器。
 * <p>
 * 负责管理终端标签页的创建、关闭、文件夹切换等生命周期操作。
 */

public class TerminalSessionManager {
    private static final Logger log = LoggerFactory.getLogger(TerminalSessionManager.class);
    private final TerminalModel model;
    private final JTabbedPane terminalTabbedPane;
    private final MainWindow mainWindow;

    public TerminalSessionManager(TerminalModel model, JTabbedPane terminalTabbedPane, MainWindow mainWindow) {
        this.model = model;
        this.terminalTabbedPane = terminalTabbedPane;
        this.mainWindow = mainWindow;
        this.terminalTabbedPane.addChangeListener(e -> onTabSelectionChanged());
        // 订阅事件
        EventBusManager.subscribe(OpenSessionEvent.class, this::onOpenSession);
        EventBusManager.subscribe(SshSessionStatusEvent.class, this::onSshSessionStatus);
        EventBusManager.subscribe(CloseSessionTerminalsEvent.class, this::onCloseSessionTerminals);
        EventBusManager.subscribe(FolderSwitchedEvent.class, this::onFolderSwitched);
    }

    /**
     * 打开新的终端标签页（SSH 或本地）
     */
    public void openTerminalTab(SessionConfig config) {
        String folderName = config.getFolderName() != null ? config.getFolderName() : AppConstants.DEFAULT_FOLDER;
        // 确保文件夹存在
        model.getFolderTabsMap().computeIfAbsent(folderName, k -> new ArrayList<>());
        // 生成标签序号与会话名称
        int count = model.incrementAndGetSessionCount(config.getName());
        String tabTitle = config.getName();
        // 创建终端面板
        SwingTerminalPanel terminalPanel;
        try {
            if (config.getHost() != null && !config.getHost().isEmpty()) {
                // SSH 会话：异步连接
                openSshTerminalTab(config, folderName, count, tabTitle);
                return;
            } else {
                // 本地终端
                terminalPanel = new SwingTerminalPanel();
            }
        } catch (Exception e) {
            log.error("Failed to create terminal panel", e);
            NotificationItem item = new NotificationItem(
                    I18nUtils.getString(I18nKeys.NOTIFICATION_ERROR),
                    LocalDateTime.now().toString(),
                    NotificationItem.NotificationType.ERROR
            );
            item.setSubtitle(I18nUtils.getString(I18nKeys.NOTIFICATION_TERMINAL_CREATE_FAILED) + e.getMessage());
            EventBusManager.post(new NewNotificationEvent(item));
            model.decrementSessionCount(config.getName());
            return;
        }
        // 创建标签页模型并添加到 UI
        TerminalTab tab = new TerminalTab(count, tabTitle, config, terminalPanel);
        tab.setOnClose(() -> closeTab(tab));
        addTabToUI(folderName, tab);
    }

    /**
     * 异步打开 SSH 终端标签页
     */
    private void openSshTerminalTab(SessionConfig config, String folderName, int sessionIndex, String tabTitle) {
        // 先创建一个占位标签页，显示"连接中..."
        String connectingTitle = tabTitle + I18nUtils.getString(I18nKeys.INDEX_TAB_CONNECTING);
        TerminalTab placeholderTab = new TerminalTab(sessionIndex, connectingTitle, config, null);
        placeholderTab.setOnClose(() -> closeTab(placeholderTab));
        addTabToUI(folderName, placeholderTab);
        // 在后台专用 IO 线程池建立 SSH 连接
        CompletableFuture.supplyAsync(() -> {
            try {
                SshService sshService = new SshService();
                boolean connected = sshService.connect(config);
                if (!connected) {
                    throw new RuntimeException("SSH connection failed");
                }
                // 创建 TTY 连接器
                SshTtyConnector connector = new SshTtyConnector(config, sshService);
                return new SshConnectionResult(sshService, connector);
            } catch (Exception e) {
                log.error("SSH connection failed for " + config.getHost(), e);
                throw new RuntimeException(e);
            }
        }, AppExecutors.io()).thenAcceptAsync(result -> {
            // 在 EDT 中创建终端面板并替换占位符
            SwingUtilities.invokeLater(() -> {
                try {
                    SwingTerminalPanel terminalPanel = new SwingTerminalPanel(
                            config, result.sshService, result.connector);
                    int index = terminalTabbedPane.indexOfTab(placeholderTab.getTitle());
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
                    } else {
                        // 如果占位标签页在连接过程中已被关闭或不存在
                        TerminalTab newTab = new TerminalTab(sessionIndex, tabTitle, config, terminalPanel);
                        newTab.setConnected(true);
                        newTab.setOnClose(() -> closeTab(newTab));
                        addTabToUI(folderName, newTab);
                    }
                    // 强制派发会话切换事件，确保右侧状态栏与 SFTP 管理器能监控新会话
                    EventBusManager.post(new TerminalTabSwitchedEvent(placeholderTab.getId()));
                    EventBusManager.post(new SessionSwitchedEvent(result.sshService, config.getHost()));
                    if (mainWindow != null && mainWindow.getToolWindowManager() != null) {
                        mainWindow.getToolWindowManager().showRight("SystemInfo");
                    }
                } catch (Exception e) {
                    log.error("Failed to create terminal panel after SSH connect", e);
                    // 移除占位符
                    int index = terminalTabbedPane.indexOfTab(placeholderTab.getTitle());
                    if (index >= 0) {
                        terminalTabbedPane.removeTabAt(index);
                    }
                    model.decrementSessionCount(config.getName());
                    NotificationItem item = new NotificationItem(
                            I18nUtils.getString(I18nKeys.NOTIFICATION_ERROR),
                            I18nUtils.getString(I18nKeys.NOTIFICATION_SSH_CONNECT_FAILED) + e.getMessage(),
                            LocalDateTime.now().toString(),
                            null, null,
                            NotificationItem.NotificationType.ERROR
                    );
                    EventBusManager.post(new NewNotificationEvent(item));
                }
            });
        }, SwingUtilities::invokeLater).exceptionally(ex -> {
            SwingUtilities.invokeLater(() -> {
                int index = terminalTabbedPane.indexOfTab(placeholderTab.getTitle());
                if (index >= 0) {
                    terminalTabbedPane.removeTabAt(index);
                }
                model.decrementSessionCount(config.getName());
                NotificationItem item = new NotificationItem(
                        I18nUtils.getString(I18nKeys.NOTIFICATION_ERROR),
                        I18nUtils.getString(I18nKeys.NOTIFICATION_SSH_CONNECT_FAILED) + ex.getMessage(),
                        LocalDateTime.now().toString(),
                        null, null,
                        NotificationItem.NotificationType.ERROR
                );
                EventBusManager.post(new NewNotificationEvent(item));
            });
            return null;
        });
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
        // 从 UI 移除
        int index = terminalTabbedPane.indexOfTab(tab.getTitle());
        if (index >= 0) {
            terminalTabbedPane.removeTabAt(index);
        }
        // 关闭终端面板与底层 SSH 服务
        if (tab.getTerminalPanel() != null) {
            tab.getTerminalPanel().close();
            if (tab.getTerminalPanel().getSshService() != null) {
                tab.getTerminalPanel().getSshService().disconnect();
            }
        }
        // 减少会话计数
        if (tab.getConfig() != null) {
            model.decrementSessionCount(tab.getConfig().getName());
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
        if (tab.getTerminalPanel() != null) {
            terminalTabbedPane.setSelectedComponent(tab.getTerminalPanel());
            tab.getTerminalPanel().requestFocusInTerminal();
        } else {
            int idx = terminalTabbedPane.indexOfTab(tab.getTitle());
            if (idx >= 0) {
                terminalTabbedPane.setSelectedIndex(idx);
            }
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
    }

    /**
     * 获取当前选中的终端面板
     */
    public SwingTerminalPanel getCurrentTerminalPanel() {
        int index = terminalTabbedPane.getSelectedIndex();
        if (index >= 0) {
            Component comp = terminalTabbedPane.getComponentAt(index);
            if (comp instanceof SwingTerminalPanel) {
                return (SwingTerminalPanel) comp;
            }
        }
        return null;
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
        int cols = terminalPanel.getTerminalColumns();
        int rows = terminalPanel.getTerminalRows();

        // 关键步骤1：先优雅停止旧终端会话并关闭旧管道流，让旧 EmulatorTask 安全退出
        terminalPanel.prepareForReconnect();

        // 在后台异步重新建立 SSH 连接
        CompletableFuture.supplyAsync(() -> {
            try {
                SshService sshService = new SshService();
                boolean connected = sshService.connect(config);
                if (!connected) {
                    throw new RuntimeException("SSH connect failed");
                }
                SshTtyConnector connector = new SshTtyConnector(config, sshService, cols, rows);
                return new SshConnectionResult(sshService, connector);
            } catch (Exception e) {
                log.error("SSH in-place reconnect failed for {}", config.getHost(), e);
                throw new RuntimeException(e);
            }
        }, AppExecutors.io()).thenAccept(result -> {
            SwingUtilities.invokeLater(() -> {
                try {
                    terminalPanel.reconnect(result.sshService, result.connector);
                    tab.setConnected(true);
                    EventBusManager.post(new SshSessionStatusEvent(config, SshSessionStatusEvent.Status.CONNECTED, result.sshService));
                    EventBusManager.post(new SessionSwitchedEvent(result.sshService, config.getHost()));
                } catch (Exception e) {
                    log.error("Failed to apply reconnected session to tab", e);
                }
            });
        }).exceptionally(ex -> {
            SwingUtilities.invokeLater(() -> {
                tab.setConnected(false);
                NotificationItem item = new NotificationItem(
                        I18nUtils.getString(I18nKeys.NOTIFICATION_ERROR),
                        I18nUtils.getString(I18nKeys.NOTIFICATION_SSH_CONNECT_FAILED) + ex.getMessage(),
                        LocalDateTime.now().toString(),
                        null, null,
                        NotificationItem.NotificationType.ERROR
                );
                EventBusManager.post(new NewNotificationEvent(item));
            });
            return null;
        });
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
        if (event.getStatus() == SshSessionStatusEvent.Status.DISCONNECTED) {
            String folderName = model.getCurrentFolder();
            List<TerminalTab> folderTabs = model.getFolderTabsMap().get(folderName);
            if (folderTabs != null) {
                for (TerminalTab tab : folderTabs) {
                    if (tab.getTerminalPanel() != null && tab.getTerminalPanel().getSshService() == event.getSshService()) {
                        tab.setConnected(false);
                        break;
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
            if (folderTabs != null && index < folderTabs.size()) {
                TerminalTab tab = folderTabs.get(index);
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

    /**
     * SSH 连接结果内部类
     */
    private static class SshConnectionResult {
        final SshService sshService;
        final SshTtyConnector connector;

        SshConnectionResult(SshService sshService, SshTtyConnector connector) {
            this.sshService = sshService;
            this.connector = connector;
        }
    }
}
