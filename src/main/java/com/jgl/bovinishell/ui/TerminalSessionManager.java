package com.jgl.bovinishell.ui;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import com.google.gson.reflect.TypeToken;
import com.jgl.bovinishell.config.AppConstants;
import com.jgl.bovinishell.config.I18nKeys;
import com.jgl.bovinishell.config.SessionConfig;
import com.jgl.bovinishell.connection.ConnectionManager;
import com.jgl.bovinishell.connection.ConnectionStatus;
import com.jgl.bovinishell.connection.TerminalConnection;
import com.jgl.bovinishell.core.AppContext;
import com.jgl.bovinishell.core.EventBusManager;
import com.jgl.bovinishell.core.event.*;
import com.jgl.bovinishell.exception.ServerException;
import com.jgl.bovinishell.model.ActiveSessionInfo;
import com.jgl.bovinishell.model.NotificationItem;
import com.jgl.bovinishell.model.TerminalModel;
import com.jgl.bovinishell.model.TerminalTab;
import com.jgl.bovinishell.repository.SessionRepository;
import com.jgl.bovinishell.ssh.SshService;
import com.jgl.bovinishell.terminal.buffer.MmapScrollbackBuffer;
import com.jgl.bovinishell.ui.dialog.PortForwardDialog;
import com.jgl.bovinishell.ui.editor.SftpFileEditorPanel;
import com.jgl.bovinishell.ui.remotedesktop.RemoteDesktopPanel;
import com.jgl.bovinishell.utils.I18nUtils;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import javax.swing.*;
import java.awt.*;
import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.InputStreamReader;
import java.io.OutputStreamWriter;
import java.io.Reader;
import java.io.Writer;
import java.lang.reflect.Type;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.StandardCopyOption;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.Collection;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CopyOnWriteArraySet;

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
    private volatile SendCommandEvent.Target broadcastTarget = SendCommandEvent.Target.CURRENT_SESSION;
    private final Set<String> selectedBroadcastFolders = new CopyOnWriteArraySet<>();

    public TerminalSessionManager(TerminalModel model, JTabbedPane terminalTabbedPane, MainWindow mainWindow) {
        this(model, terminalTabbedPane, mainWindow, AppContext.getService(ConnectionManager.class));
    }

    public TerminalSessionManager(TerminalModel model, JTabbedPane terminalTabbedPane, MainWindow mainWindow, ConnectionManager connectionManager) {
        this.model = model;
        this.terminalTabbedPane = terminalTabbedPane;
        this.mainWindow = mainWindow;
        this.connectionManager = connectionManager != null ? connectionManager : AppContext.getService(ConnectionManager.class);
        this.terminalTabbedPane.addChangeListener(e -> onTabSelectionChanged());
        // 启动时自动清理：扫描回滚缓存目录并清除历史残留的孤儿 MMAP 临时文件
        MmapScrollbackBuffer.cleanupOrphanBackingFiles();
        // 订阅事件（采用无捕获方法引用 BiConsumer，杜绝控制器强引用驻留）
        EventBusManager.subscribeWeak(this, OpenSessionEvent.class, TerminalSessionManager::onOpenSession);
        EventBusManager.subscribeWeak(this, OpenRemoteFileEvent.class, TerminalSessionManager::onOpenRemoteFile);
        EventBusManager.subscribeWeak(this, OpenLocalFileEvent.class, TerminalSessionManager::onOpenLocalFile);
        EventBusManager.subscribeWeak(this, SshSessionStatusEvent.class, TerminalSessionManager::onSshSessionStatus);
        EventBusManager.subscribeWeak(this, ConnectionStateChangedEvent.class, TerminalSessionManager::onConnectionStateChanged);
        EventBusManager.subscribeWeak(this, CloseSessionTerminalsEvent.class, TerminalSessionManager::onCloseSessionTerminals);
        EventBusManager.subscribeWeak(this, FolderSwitchedEvent.class, TerminalSessionManager::onFolderSwitched);
    }

    /**
     * 打开新的终端标签页（统一通过策略模式路由 SSH 或本地终端）
     */
    public void openTerminalTab(SessionConfig config) {
        if (config == null) {
            log.warn("Cannot open terminal tab: config is null");
            return;
        }
        String folderName = config.getFolderName() != null ? config.getFolderName() : AppConstants.DEFAULT_FOLDER;
        // 确保文件夹存在并在模型中标记为已打开项目
        model.getFolderTabsMap().computeIfAbsent(folderName, k -> new ArrayList<>());
        model.openFolder(folderName);
        // 生成标签序号与会话名称（基于当前文件夹中该会话的存量动态计算）
        String sessionName = (config.getName() != null && !config.getName().trim().isEmpty())
                ? config.getName().trim()
                : config.getDisplayName();
        int count = getNextSessionIndex(folderName, sessionName);
        String tabTitle = sessionName;

        // 统一创建占位标签页（直接使用会话名称，状态由状态指示圆点动态呈现，杜绝“连接中...”污染）
        TerminalTab placeholderTab = new TerminalTab(count, tabTitle, config, null);
        placeholderTab.setOnClose(() -> closeTab(placeholderTab));
        addTabToUI(folderName, placeholderTab);

        // VNC / RDP 远程图形桌面会话统一路由至 RemoteDesktopPanel（嵌入式 RFB 画布或自动 SSH 隧道托管原生 RDP）
        if (config.isRemoteDesktop()) {
            openRemoteDesktopTab(config, folderName, tabTitle, placeholderTab);
            return;
        }

        // 通过连接管理器路由对应协议策略并异步建立连接（连接完成后直接投递 Swing EDT，避免二次进入 IO 线程池排队）
        CompletableFuture<TerminalConnection> connectFuture;
        try {
            connectFuture = connectionManager.connect(config);
        } catch (Throwable ex) {
            SwingUtilities.invokeLater(() -> handleConnectFailure(placeholderTab, config, ex));
            return;
        }

        connectFuture.thenAccept(connection -> {
            SwingUtilities.invokeLater(() -> {
                try {
                    List<TerminalTab> tabs = model.getFolderTabsMap().get(folderName);
                    if (tabs == null || !tabs.contains(placeholderTab)) {
                        // 占位标签页在异步连接期间已被关闭或移除，安全释放新建的终端连接
                        log.info("Placeholder tab was removed while connecting for session: {}", config.getName());
                        if (connection.getNativeHandle() instanceof SshService sshSvc) {
                            sshSvc.disconnect();
                        } else {
                            connection.disconnect();
                        }
                        return;
                    }

                    SwingTerminalPanel terminalPanel = new SwingTerminalPanel(config, connection);
                    bindTerminalPanelCallbacks(placeholderTab, terminalPanel);
                    // 原地就地绑定终端面板并同步真实连接状态，彻底杜绝新建 duplicate 幽灵标签
                    placeholderTab.setTitle(tabTitle);
                    placeholderTab.setTerminalPanel(terminalPanel);
                    placeholderTab.setConnected(connection.isConnected());

                    // 仅当该标签属于当前展示的文件夹时，才原地更新 JTabbedPane
                    if (folderName.equals(model.getCurrentFolder())) {
                        int index = placeholderTab.getTabComponent() != null
                                ? terminalTabbedPane.indexOfTabComponent(placeholderTab.getTabComponent())
                                : terminalTabbedPane.indexOfTab(placeholderTab.getTitle());
                        if (index >= 0) {
                            terminalTabbedPane.setTitleAt(index, tabTitle);
                            terminalTabbedPane.setComponentAt(index, model.isFolderTiled(folderName) ? createPlaceholderPanel() : terminalPanel);
                            terminalTabbedPane.setTabComponentAt(index, placeholderTab.getTabComponent());
                            int currentIndex = terminalTabbedPane.getSelectedIndex();
                            if (currentIndex < 0 || currentIndex == index) {
                                terminalTabbedPane.setSelectedIndex(index);
                                if (!model.isFolderTiled(folderName)) {
                                    terminalPanel.requestFocusInTerminal();
                                }
                            }
                            notifyTabsCountChanged();
                        }
                        EventBusManager.post(new TerminalTabSwitchedEvent(placeholderTab.getId()));
                        if (connection.getNativeHandle() instanceof SshService sshSvc) {
                            EventBusManager.post(new SessionSwitchedEvent(sshSvc, config.getHost()));
                        } else {
                            EventBusManager.post(new SessionSwitchedEvent(null, null));
                        }
                    }

                    // 派发连接状态与成功通知
                    if (connection.getNativeHandle() instanceof SshService sshSvc) {
                        EventBusManager.post(new SshSessionStatusEvent(config, SshSessionStatusEvent.Status.CONNECTED, sshSvc));
                        sendSshConnectSuccessNotification(config);
                    }
                } catch (Throwable e) {
                    handleConnectFailure(placeholderTab, config, e);
                }
            });
        }).exceptionally(ex -> {
            SwingUtilities.invokeLater(() -> handleConnectFailure(placeholderTab, config, ex));
            return null;
        });
    }

    private void openRemoteDesktopTab(SessionConfig config, String folderName, String tabTitle, TerminalTab placeholderTab) {
        RemoteDesktopPanel desktopPanel = new RemoteDesktopPanel(config);
        desktopPanel.setConnectionStateListener(placeholderTab::setConnected);
        desktopPanel.setOnReconnectRequested(() -> reconnectTab(placeholderTab));
        desktopPanel.setRemoteUploadDirSupplier(() -> mainWindow != null && mainWindow.getSftpPanelWrapper() != null
                ? mainWindow.getSftpPanelWrapper().getCurrentRemotePath()
                : null);
        desktopPanel.setOnRemoteUploadCompleted(ssh -> {
            if (mainWindow != null && mainWindow.getSftpPanelWrapper() != null) {
                mainWindow.getSftpPanelWrapper().refreshIfBoundTo(ssh);
            }
        });
        desktopPanel.setCompanionSftpReadyListener(ssh -> SwingUtilities.invokeLater(() -> {
            List<TerminalTab> tabs = model.getFolderTabsMap().get(folderName);
            if (tabs == null || !tabs.contains(placeholderTab)) {
                return;
            }
            placeholderTab.setSshService(ssh);
            if (folderName.equals(model.getCurrentFolder()) && getCurrentTab() == placeholderTab) {
                EventBusManager.post(new TerminalTabSwitchedEvent(placeholderTab.getId()));
                EventBusManager.post(new SessionSwitchedEvent(ssh, ssh != null ? config.getHost() : null));
            }
        }));

        desktopPanel.connectAsync().thenRun(() -> SwingUtilities.invokeLater(() -> {
            try {
                List<TerminalTab> tabs = model.getFolderTabsMap().get(folderName);
                if (tabs == null || !tabs.contains(placeholderTab)) {
                    desktopPanel.close();
                    return;
                }
                placeholderTab.setTitle(tabTitle);
                placeholderTab.setCustomContent(desktopPanel);
                SshService effectiveSsh = desktopPanel.getEffectiveSshService();
                placeholderTab.setSshService(effectiveSsh);
                placeholderTab.setConnected(desktopPanel.isConnected());

                if (folderName.equals(model.getCurrentFolder())) {
                    int index = placeholderTab.getTabComponent() != null
                            ? terminalTabbedPane.indexOfTabComponent(placeholderTab.getTabComponent())
                            : terminalTabbedPane.indexOfTab(placeholderTab.getTitle());
                    if (index >= 0) {
                        terminalTabbedPane.setTitleAt(index, tabTitle);
                        terminalTabbedPane.setComponentAt(
                                index,
                                model.isFolderTiled(folderName) ? createPlaceholderPanel() : desktopPanel
                        );
                        terminalTabbedPane.setTabComponentAt(index, placeholderTab.getTabComponent());
                        int currentIndex = terminalTabbedPane.getSelectedIndex();
                        if (currentIndex < 0 || currentIndex == index) {
                            terminalTabbedPane.setSelectedIndex(index);
                            if (!model.isFolderTiled(folderName)) {
                                desktopPanel.requestFocusInDesktop();
                            }
                        }
                        notifyTabsCountChanged();
                    }
                    EventBusManager.post(new TerminalTabSwitchedEvent(placeholderTab.getId()));
                    EventBusManager.post(new SessionSwitchedEvent(effectiveSsh, effectiveSsh != null ? config.getHost() : null));
                }
            } catch (Throwable e) {
                desktopPanel.close();
                handleConnectFailure(placeholderTab, config, e);
            }
        })).exceptionally(ex -> {
            desktopPanel.close();
            SwingUtilities.invokeLater(() -> handleConnectFailure(placeholderTab, config, ex));
            return null;
        });
    }

    private void handleConnectFailure(TerminalTab placeholderTab, SessionConfig config, Throwable ex) {
        String folderName = getFolderForTab(placeholderTab);
        if (folderName == null) {
            folderName = config != null && config.getFolderName() != null ? config.getFolderName() : model.getCurrentFolder();
        }
        List<TerminalTab> existingTabs = model.getFolderTabsMap().get(folderName);
        if (existingTabs == null || !existingTabs.contains(placeholderTab)) {
            log.info("Pending terminal tab for {} was already closed before connect failure surfaced, suppressing stale error popup.",
                    config != null ? config.getName() : "unknown");
            return;
        }
        log.error("Failed to connect terminal session for {}", config != null ? config.getName() : "unknown", ex);
        model.removeTabFromFolder(folderName, placeholderTab);
        reindexTabs(folderName);
        if (folderName.equals(model.getCurrentFolder())) {
            int index = placeholderTab.getTabComponent() != null
                    ? terminalTabbedPane.indexOfTabComponent(placeholderTab.getTabComponent())
                    : terminalTabbedPane.indexOfTab(placeholderTab.getTitle());
            if (index >= 0) {
                terminalTabbedPane.removeTabAt(index);
            }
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
        String errorMsg = "Unknown error";
        Throwable curr = ex;
        while (curr != null) {
            if (curr.getMessage() != null && !curr.getMessage().isBlank()) {
                errorMsg = curr.getMessage();
            }
            if (curr instanceof ServerException) {
                break;
            }
            curr = curr.getCause();
        }
        String failI18nKey = (config != null && config.isLocal())
                ? I18nKeys.NOTIFICATION_TERMINAL_CREATE_FAILED
                : I18nKeys.NOTIFICATION_SSH_CONNECT_FAILED;
        NotificationItem item = new NotificationItem(
                I18nUtils.getString(I18nKeys.NOTIFICATION_ERROR),
                I18nUtils.getString(failI18nKey, errorMsg),
                LocalDateTime.now().format(NOTIFICATION_TIME_FMT),
                null, null,
                NotificationItem.NotificationType.ERROR
        );
        EventBusManager.post(new NewNotificationEvent(item));
        notifyTabsCountChanged();
    }

    /**
     * 获取标签页对应会话的标准匹配名称（安全防御 null 值）
     */
    private String getTabSessionName(TerminalTab t) {
        if (t == null) return "";
        if (t.getConfig() != null) {
            String name = t.getConfig().getName();
            if (name != null && !name.trim().isEmpty()) {
                return name.trim();
            }
            return t.getConfig().getDisplayName();
        }
        return t.getTitle() != null ? t.getTitle().trim() : "";
    }

    /**
     * 计算指定文件夹下特定会话的下一个可用自然序号
     */
    private int getNextSessionIndex(String folderName, String configName) {
        List<TerminalTab> tabs = model.getFolderTabsMap().get(folderName);
        if (tabs == null || tabs.isEmpty()) {
            return 1;
        }
        String target = configName != null ? configName.trim() : "";
        int count = 0;
        for (TerminalTab t : tabs) {
            String name = getTabSessionName(t);
            if (Objects.equals(target, name)) {
                count++;
            }
        }
        return count + 1;
    }

    /**
     * 动态对指定文件夹下的所有会话标签页重新按序编号 (1, 2, 3...)
     * 确保相同主机/配置的会话序号始终从 1 开始严格连续递增，杜绝序号重复、空洞或关闭后残留错位；
     * 自动跳过文件类型标签，避免污染终端序号。
     */
    public void reindexTabs(String folderName) {
        List<TerminalTab> tabs = model.getFolderTabsMap().get(folderName);
        if (tabs == null || tabs.isEmpty()) {
            model.getSessionCounts().clear();
            return;
        }
        Map<String, Integer> counter = new HashMap<>();
        for (TerminalTab t : tabs) {
            if (t.isFileTab()) {
                t.setSessionIndex(0);
                continue;
            }
            String configName = getTabSessionName(t);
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
     * 创建占位内容面板（保持完全透明，使底层的圆角卡片背景与壁纸无缝透出，消除连接过程中的黑屏/灰屏闪烁）
     */
    private JPanel createPlaceholderPanel() {
        JPanel placeholder = new JPanel(new BorderLayout());
        placeholder.setBackground(new Color(0, 0, 0, 0));
        placeholder.setOpaque(false);
        return placeholder;
    }

    /**
     * 将标签页插入到指定位置 (支持就近插入同级文件标签)
     */
    public void insertTabToUI(String folderName, TerminalTab tab, int insertIndex) {
        model.insertTabToFolder(folderName, tab, insertIndex);
        tab.setParentContext(terminalTabbedPane, this);
        if (tab.getTerminalPanel() != null) {
            bindTerminalPanelCallbacks(tab, tab.getTerminalPanel());
        }
        reindexTabs(folderName);
        // 只有当前文件夹的标签页才显示在 TabbedPane 中
        if (folderName.equals(model.getCurrentFolder())) {
            boolean isTiled = model.isFolderTiled(folderName);
            Component content = (isTiled || tab.getContentComponent() == null)
                    ? createPlaceholderPanel()
                    : tab.getContentComponent();
            int tabCount = terminalTabbedPane.getTabCount();
            int actualIdx = Math.clamp(insertIndex, 0, tabCount);
            terminalTabbedPane.insertTab(tab.getTitle(), null, content, null, actualIdx);
            terminalTabbedPane.setTabComponentAt(actualIdx, tab.getTabComponent());
            // 选中新标签页
            terminalTabbedPane.setSelectedIndex(actualIdx);
            for (int i = 0; i < terminalTabbedPane.getTabCount(); i++) {
                Component c = terminalTabbedPane.getComponentAt(i);
                if (c != null) {
                    c.setVisible(i == actualIdx);
                }
            }
            content.setVisible(true);
            content.revalidate();
            content.repaint();
            // 请求焦点
            if (!isTiled) {
                if (tab.getTerminalPanel() != null) {
                    tab.getTerminalPanel().requestFocusInTerminal();
                } else if (tab.getContentComponent() instanceof SftpFileEditorPanel editorPanel) {
                    editorPanel.focusEditor();
                }
            }
        }
        terminalTabbedPane.repaint();
        notifyTabsCountChanged();
    }

    /**
     * 将标签页添加到 UI 尾部
     */
    private void addTabToUI(String folderName, TerminalTab tab) {
        insertTabToUI(folderName, tab, Integer.MAX_VALUE);
    }

    /**
     * 响应 SFTP 打开远程配置文件事件：在当前服务器 SSH 终端标签右侧新建同级编辑标签页
     */
    public void onOpenRemoteFile(OpenRemoteFileEvent event) {
        if (event == null || event.getRemotePath() == null) return;
        SwingUtilities.invokeLater(() -> {
            try {
                String folderName = model.getCurrentFolder();
                model.getFolderTabsMap().computeIfAbsent(folderName, k -> new ArrayList<>());

                SessionConfig config = event.getSessionConfig();
                if (config == null) {
                    TerminalTab currentTab = getCurrentTab();
                    if (currentTab != null && currentTab.getConfig() != null) {
                        config = currentTab.getConfig();
                    }
                }

                // 1. 检查是否已经打开该文件的编辑标签，若是则直接激活
                TerminalTab existingTab = model.findFileTab(folderName, event.getRemotePath(), config);
                if (existingTab != null) {
                    selectTab(existingTab);
                    return;
                }

                // 2. 标签标题：例如 192.168.20.230-redis.conf
                String serverLabel = config != null && config.getName() != null && !config.getName().isEmpty()
                        ? config.getName()
                        : (config != null && config.getHost() != null ? config.getHost() : "Server");
                String tabTitle = serverLabel + "-" + event.getFileName();

                // 3. 构建编辑器面板组件
                SftpFileEditorPanel editorPanel = new SftpFileEditorPanel(
                        event.getSshService(),
                        config,
                        event.getRemotePath(),
                        event.getFileName(),
                        event.getFileSize()
                );

                // 4. 创建 TerminalTab 并关联
                TerminalTab fileTab = new TerminalTab(tabTitle, config, editorPanel, true);
                fileTab.setRemoteFilePath(event.getRemotePath());
                fileTab.setSshService(event.getSshService());
                fileTab.setOnClose(() -> closeTab(fileTab));
                editorPanel.setOnDirtyStateChanged(fileTab::setDirty);

                // 5. 计算插入位置：当前选中的标签页右侧 (currentIndex + 1)
                List<TerminalTab> tabs = model.getFolderTabsMap().get(folderName);
                int currentSelectedIdx = terminalTabbedPane.getSelectedIndex();
                int insertIndex;
                if (currentSelectedIdx >= 0 && tabs != null && currentSelectedIdx < tabs.size()) {
                    insertIndex = currentSelectedIdx + 1;
                } else {
                    insertIndex = tabs != null ? tabs.size() : 0;
                }

                insertTabToUI(folderName, fileTab, insertIndex);
            } catch (Exception e) {
                log.error("Failed to open remote file in editor tab: {}", event.getRemotePath(), e);
            }
        });
    }

    /**
     * 响应打开本地文件（如左侧 Commit 面板中的 JSON 配置文件）事件：在中央 Terminal 区域展示文件具体内容。
     */
    public void onOpenLocalFile(OpenLocalFileEvent event) {
        if (event == null || event.getLocalFile() == null) return;
        SwingUtilities.invokeLater(() -> {
            try {
                File localFile = event.getLocalFile();
                String absPath = localFile.getAbsolutePath();
                String folderName = model.getCurrentFolder();
                model.getFolderTabsMap().computeIfAbsent(folderName, k -> new ArrayList<>());

                TerminalTab existingTab = model.findFileTab(folderName, absPath, null);
                if (existingTab != null) {
                    selectTab(existingTab);
                    if (existingTab.getContentComponent() instanceof SftpFileEditorPanel editorPanel) {
                        editorPanel.reloadIfClean();
                        if (event.hasNavigationTarget()) {
                            editorPanel.navigateToRange(
                                    event.getTargetLine(),
                                    event.getEndTargetLine(),
                                    event.getSearchMarker(),
                                    event.getEndSearchMarker(),
                                    event.getStepCount()
                            );
                        }
                    }
                    return;
                }

                SftpFileEditorPanel editorPanel = new SftpFileEditorPanel(localFile, event.getOnSavedCallback());
                TerminalTab fileTab = new TerminalTab(localFile.getName(), null, editorPanel, true);
                fileTab.setRemoteFilePath(absPath);
                fileTab.setOnClose(() -> closeTab(fileTab));
                editorPanel.setOnDirtyStateChanged(fileTab::setDirty);

                List<TerminalTab> tabs = model.getFolderTabsMap().get(folderName);
                int currentSelectedIdx = terminalTabbedPane.getSelectedIndex();
                int insertIndex;
                if (currentSelectedIdx >= 0 && tabs != null && currentSelectedIdx < tabs.size()) {
                    insertIndex = currentSelectedIdx + 1;
                } else {
                    insertIndex = tabs != null ? tabs.size() : 0;
                }

                insertTabToUI(folderName, fileTab, insertIndex);
                if (event.hasNavigationTarget()) {
                    editorPanel.navigateToRange(
                            event.getTargetLine(),
                            event.getEndTargetLine(),
                            event.getSearchMarker(),
                            event.getEndSearchMarker(),
                            event.getStepCount()
                    );
                }
            } catch (Exception e) {
                log.error("Failed to open local file in editor tab: {}", event.getLocalFile(), e);
            }
        });
    }

    /**
     * 解析指定终端标签页所属的项目（文件夹）名称
     */
    public String getFolderForTab(TerminalTab tab) {
        if (tab == null) {
            return model.getCurrentFolder();
        }
        for (Map.Entry<String, List<TerminalTab>> entry : model.getFolderTabsMap().entrySet()) {
            if (entry.getValue() != null && entry.getValue().contains(tab)) {
                return entry.getKey();
            }
        }
        if (tab.getConfig() != null && tab.getConfig().getFolderName() != null) {
            return tab.getConfig().getFolderName();
        }
        return model.getCurrentFolder();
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
     * 关闭指定的标签页（自适应识别标签所属的项目文件夹，支持未保存文件确认）
     */
    public void closeTab(TerminalTab tab) {
        if (tab == null) return;
        if (tab.getCustomContent() instanceof SftpFileEditorPanel editorPanel) {
            if (!editorPanel.confirmClose()) {
                return;
            }
        }
        String folderName = getFolderForTab(tab);
        model.removeTabFromFolder(folderName, tab);
        reindexTabs(folderName);
        // 从 UI 移除（仅当关闭的是当前活动文件夹中的标签时）
        if (folderName.equals(model.getCurrentFolder())) {
            int index = -1;
            if (tab.getTabComponent() != null) {
                index = terminalTabbedPane.indexOfTabComponent(tab.getTabComponent());
            }
            if (index < 0 && tab.getContentComponent() != null) {
                index = terminalTabbedPane.indexOfComponent(tab.getContentComponent());
            }
            if (index < 0) {
                index = terminalTabbedPane.indexOfTab(tab.getTitle());
            }
            if (index >= 0 && index < terminalTabbedPane.getTabCount()) {
                terminalTabbedPane.removeTabAt(index);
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
        // 彻底关闭标签页关联的终端面板、堆外 MMAP 回滚缓存及底层连接资源
        tab.close();
        if (mainWindow != null && mainWindow.getSftpPanelWrapper() != null) {
            mainWindow.getSftpPanelWrapper().removeWidgetCache(tab.getId());
        }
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
     * 同步更新当前文件夹下的标签页排列顺序（如平铺模式下拖拽卡片顶栏移动位置后同步底层模型与标签栏顺序），
     * 保持各会话原有的序号标识与连接上下文不变。
     */
    public void reorderTabsInCurrentFolder(List<TerminalTab> newOrder) {
        if (newOrder == null || newOrder.isEmpty()) {
            return;
        }
        String folderName = model.getCurrentFolder();
        List<TerminalTab> folderTabs = model.getFolderTabsMap().get(folderName);
        if (folderTabs == null || folderTabs.size() < 2) {
            return;
        }
        TerminalTab selectedTab = getCurrentTab();
        List<TerminalTab> merged = new ArrayList<>(newOrder);
        for (TerminalTab t : folderTabs) {
            if (!merged.contains(t)) {
                merged.add(t);
            }
        }
        folderTabs.clear();
        folderTabs.addAll(merged);

        boolean prevSwitching = model.isSwitchingFolder();
        model.setSwitchingFolder(true);
        try {
            boolean isTiled = model.isFolderTiled(folderName);
            terminalTabbedPane.removeAll();
            int selectedIdx = 0;
            for (int i = 0; i < folderTabs.size(); i++) {
                TerminalTab tab = folderTabs.get(i);
                tab.setParentContext(terminalTabbedPane, this);
                Component content = (isTiled || tab.getContentComponent() == null)
                        ? createPlaceholderPanel()
                        : tab.getContentComponent();
                terminalTabbedPane.addTab(tab.getTitle(), content);
                terminalTabbedPane.setTabComponentAt(i, tab.getTabComponent());
                if (tab == selectedTab) {
                    selectedIdx = i;
                }
            }
            if (terminalTabbedPane.getTabCount() > 0) {
                terminalTabbedPane.setSelectedIndex(selectedIdx);
            }
        } finally {
            model.setSwitchingFolder(prevSwitching);
        }
        terminalTabbedPane.revalidate();
        terminalTabbedPane.repaint();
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
        if (idx < 0 && tab.getContentComponent() != null) {
            idx = terminalTabbedPane.indexOfComponent(tab.getContentComponent());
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
            for (int i = 0; i < terminalTabbedPane.getTabCount(); i++) {
                Component c = terminalTabbedPane.getComponentAt(i);
                if (c != null) {
                    c.setVisible(i == idx);
                }
            }
            Component sel = terminalTabbedPane.getSelectedComponent();
            if (sel != null) {
                sel.setVisible(true);
                sel.revalidate();
                sel.repaint();
            }
        }
        if (tab.getTerminalPanel() != null) {
            tab.getTerminalPanel().requestFocusInTerminal();
        } else if (tab.getContentComponent() instanceof SftpFileEditorPanel editorPanel) {
            editorPanel.focusEditor();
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
                if (tab != null) {
                    tab.close();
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
        model.getFolderTabsMap().remove(folderName);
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
                boolean isTiled = model.isFolderTiled(folderName);
                for (TerminalTab tab : folderTabs) {
                    tab.setParentContext(terminalTabbedPane, this);
                    Component content = (isTiled || tab.getContentComponent() == null)
                            ? createPlaceholderPanel()
                            : tab.getContentComponent();
                    terminalTabbedPane.addTab(tab.getTitle(), content);
                    terminalTabbedPane.setTabComponentAt(terminalTabbedPane.getTabCount() - 1, tab.getTabComponent());
                }
                terminalTabbedPane.setSelectedIndex(0);
                // 确保视图从欢迎界面切回终端主视窗
                if (mainWindow != null && mainWindow.getTerminalAreaController() != null) {
                    mainWindow.getTerminalAreaController().showTerminalView();
                }
                // 请求焦点
                TerminalTab firstTab = folderTabs.get(0);
                if (!isTiled) {
                    if (firstTab.getTerminalPanel() != null) {
                        firstTab.getTerminalPanel().requestFocusInTerminal();
                    } else if (firstTab.getContentComponent() instanceof SftpFileEditorPanel editorPanel) {
                        editorPanel.focusEditor();
                    }
                }
            } else {
                // 如果切换到的文件夹没有任何打开的标签页，展示欢迎界面
                if (mainWindow != null && mainWindow.getTerminalAreaController() != null) {
                    mainWindow.getTerminalAreaController().showWelcomeView();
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

    /**
     * 获取当前选中的标签页模型
     */
    public TerminalTab getCurrentTab() {
        int index = terminalTabbedPane.getSelectedIndex();
        if (index >= 0) {
            String folderName = model.getCurrentFolder();
            List<TerminalTab> folderTabs = model.getFolderTabsMap().get(folderName);
            if (folderTabs != null && index < folderTabs.size()) {
                return folderTabs.get(index);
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
     * 为终端面板绑定原地重连、多终端实时键盘广播与右键查找路由钩子
     */
    private void bindTerminalPanelCallbacks(TerminalTab tab, SwingTerminalPanel terminalPanel) {
        if (tab == null || terminalPanel == null) {
            return;
        }
        terminalPanel.setOnReconnectRequested(() -> reconnectTab(tab));
        terminalPanel.setRawInputBroadcastListener(bytes -> broadcastRawInputFrom(tab, bytes));
        terminalPanel.setOnFindRequested(() -> {
            if (mainWindow != null && mainWindow.getTerminalAreaController() != null) {
                mainWindow.getTerminalAreaController().showSearchOverlay();
            }
        });
    }

    /**
     * 获取当前终端广播目标模式（当前会话 / 全部会话 / 指定项目）
     */
    public SendCommandEvent.Target getBroadcastTarget() {
        return broadcastTarget;
    }

    /**
     * 设置终端广播目标模式
     */
    public void setBroadcastTarget(SendCommandEvent.Target target) {
        this.broadcastTarget = target != null ? target : SendCommandEvent.Target.CURRENT_SESSION;
    }

    /**
     * 勾选或取消勾选指定项目的广播目标
     */
    public void setBroadcastFolderSelected(String folderName, boolean selected) {
        if (folderName == null || folderName.isBlank()) {
            return;
        }
        String trimmed = folderName.trim();
        if (selected) {
            selectedBroadcastFolders.add(trimmed);
        } else {
            selectedBroadcastFolders.remove(trimmed);
        }
    }

    /**
     * 批量替换指定项目广播目标集合
     */
    public void setSelectedBroadcastFolders(Collection<String> folders) {
        selectedBroadcastFolders.clear();
        if (folders != null) {
            for (String f : folders) {
                if (f != null && !f.isBlank()) {
                    selectedBroadcastFolders.add(f.trim());
                }
            }
        }
    }

    /**
     * 项目重命名时同步更新已勾选的广播目标名称
     */
    public void renameBroadcastFolder(String oldName, String newName) {
        if (oldName == null || newName == null || oldName.isBlank() || newName.isBlank()) {
            return;
        }
        if (selectedBroadcastFolders.remove(oldName)) {
            selectedBroadcastFolders.add(newName.trim());
        }
    }

    /**
     * 清理已被关闭的已选广播项目
     */
    public void pruneSelectedBroadcastFolders() {
        List<String> opened = model != null ? model.getOpenedFolders() : List.of();
        selectedBroadcastFolders.retainAll(opened);
    }

    /**
     * 获取按已打开顺序排列且当前仍处于打开状态的已选广播项目列表
     */
    public List<String> getSelectedOpenedBroadcastFolders() {
        List<String> opened = model != null ? model.getOpenedFolders() : List.of();
        selectedBroadcastFolders.retainAll(opened);
        List<String> ordered = new ArrayList<>();
        for (String folder : opened) {
            if (selectedBroadcastFolders.contains(folder)) {
                ordered.add(folder);
            }
        }
        return ordered;
    }

    /**
     * 判断当前是否处于广播激活状态（全部会话，或指定项目且至少选中 1 个已打开项目）
     */
    public boolean isKeyboardBroadcastEnabled() {
        SendCommandEvent.Target target = this.broadcastTarget;
        if (target == SendCommandEvent.Target.ALL_SESSIONS) {
            return true;
        }
        if (target == SendCommandEvent.Target.FOLDER_SESSIONS) {
            return !getSelectedOpenedBroadcastFolders().isEmpty();
        }
        return false;
    }

    /**
     * 快捷开关多终端实时键盘广播（兼容旧调用：true 切换为全部会话，false 切回当前会话）
     */
    public void setKeyboardBroadcastEnabled(boolean enabled) {
        this.broadcastTarget = enabled
                ? SendCommandEvent.Target.ALL_SESSIONS
                : SendCommandEvent.Target.CURRENT_SESSION;
    }

    /**
     * 将源终端的实时键盘输入字节按当前广播目标（全部会话 / 指定多个已打开项目）同步广播至其他活动终端
     */
    public void broadcastRawInputFrom(TerminalTab sourceTab, byte[] bytes) {
        if (bytes == null || bytes.length == 0) {
            return;
        }
        SendCommandEvent.Target target = this.broadcastTarget;
        if (target == SendCommandEvent.Target.CURRENT_SESSION) {
            return;
        }
        if (target == SendCommandEvent.Target.FOLDER_SESSIONS) {
            List<String> targetFolders = getSelectedOpenedBroadcastFolders();
            if (targetFolders.isEmpty()) {
                return;
            }
            for (String folderName : targetFolders) {
                broadcastRawBytesToFolder(folderName, sourceTab, bytes);
            }
            return;
        }
        String folderName = sourceTab != null ? getFolderForTab(sourceTab) : model.getCurrentFolder();
        broadcastRawBytesToFolder(folderName, sourceTab, bytes);
    }

    private void broadcastRawBytesToFolder(String folderName, TerminalTab sourceTab, byte[] bytes) {
        if (folderName == null) {
            return;
        }
        List<TerminalTab> folderTabs = model.getFolderTabsMap().get(folderName);
        if (folderTabs == null || folderTabs.isEmpty()) {
            return;
        }
        for (TerminalTab targetTab : folderTabs) {
            if (targetTab != null && targetTab != sourceTab && !targetTab.isFileTab()) {
                SwingTerminalPanel targetPanel = targetTab.getTerminalPanel();
                if (targetPanel != null && targetPanel.isConnected()) {
                    targetPanel.sendRawBytes(bytes);
                }
            }
        }
    }

    /**
     * 打开指定会话标签页的 SSH 端口转发隧道管理弹窗
     */
    public void openPortForwardDialog(TerminalTab tab) {
        TerminalTab target = tab != null ? tab : getCurrentTab();
        if (target == null || target.getConfig() == null || !target.getConfig().isSsh()) {
            return;
        }
        PortForwardDialog.showLiveDialog(mainWindow, target.getConfig(), target.getSshService());
    }

    /**
     * 一键原地重连当前文件夹下所有已断开的终端会话
     */
    public void reconnectAllDisconnectedInCurrentFolder() {
        String folderName = model.getCurrentFolder();
        List<TerminalTab> folderTabs = model.getFolderTabsMap().get(folderName);
        if (folderTabs == null || folderTabs.isEmpty()) {
            return;
        }
        for (TerminalTab tab : folderTabs) {
            if (tab != null && !tab.isFileTab() && tab.getTerminalPanel() != null && !tab.isConnected()) {
                reconnectTab(tab);
            }
        }
    }

    /**
     * 判断是否允许弹出「未连接服务器」模态提示。
     * <p>
     * 无头环境与自动化单测环境一律静默：单测中先前用例创建的 {@code TerminalAreaController} 可能仍订阅全局事件总线，
     * 非 headless 运行时会弹出模态对话框并让 EDT 陷入嵌套事件循环，污染后续用例。
     */
    private static boolean canShowNoServerDialog() {
        return !GraphicsEnvironment.isHeadless() && !AppConstants.isUnitTestEnvironment();
    }

    /**
     * 发送命令到当前终端
     */
    public void sendCommandToCurrent(String command) {
        SwingTerminalPanel panel = getCurrentTerminalPanel();
        if (panel != null) {
            panel.sendCommand(command);
        } else if (canShowNoServerDialog()) {
            JOptionPane.showMessageDialog(terminalTabbedPane,
                    I18nUtils.getString(I18nKeys.INDEX_TAB_NO_SERVER_CONNECTED),
                    I18nUtils.getString(I18nKeys.COMMON_INFO),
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
        } else if (canShowNoServerDialog()) {
            JOptionPane.showMessageDialog(terminalTabbedPane,
                    I18nUtils.getString(I18nKeys.INDEX_TAB_NO_SERVER_CONNECTED),
                    I18nUtils.getString(I18nKeys.COMMON_INFO),
                    JOptionPane.WARNING_MESSAGE);
        }
    }

    /**
     * 发送命令到指定的一个或多个已打开项目下的所有活动终端会话
     *
     * @param command     要发送的命令内容
     * @param folderNames 目标项目名称集合（自动去重保序）
     * @return 实际投递命令的终端会话数量
     */
    public int sendCommandToFolders(String command, Collection<String> folderNames) {
        Set<String> uniqueFolders = new LinkedHashSet<>();
        if (folderNames != null) {
            for (String name : folderNames) {
                if (name != null && !name.isBlank()) {
                    uniqueFolders.add(name.trim());
                }
            }
        }
        int sentCount = 0;
        for (String folderName : uniqueFolders) {
            List<TerminalTab> folderTabs = model.getFolderTabsMap().get(folderName);
            if (folderTabs == null || folderTabs.isEmpty()) {
                continue;
            }
            for (TerminalTab tab : folderTabs) {
                if (tab != null && !tab.isFileTab() && tab.getTerminalPanel() != null) {
                    tab.getTerminalPanel().sendCommand(command);
                    sentCount++;
                }
            }
        }
        if (sentCount == 0 && canShowNoServerDialog()) {
            JOptionPane.showMessageDialog(terminalTabbedPane,
                    I18nUtils.getString(I18nKeys.INDEX_TAB_NO_SERVER_CONNECTED),
                    I18nUtils.getString(I18nKeys.COMMON_INFO),
                    JOptionPane.WARNING_MESSAGE);
        }
        return sentCount;
    }

    /**
     * 原地重连指定终端标签页（统一支持 SSH 会话与本地 PTY 终端原地重生，不关闭/销毁标签页，不重复弹窗）
     *
     * @param tab 要重连的终端标签页
     */
    public void reconnectTab(TerminalTab tab) {
        if (tab == null || tab.getConfig() == null) {
            return;
        }
        SessionConfig config = tab.getConfig();
        if (tab.getCustomContent() instanceof RemoteDesktopPanel desktopPanel) {
            tab.setConnected(false);
            desktopPanel.reconnectAsync().thenRun(() -> SwingUtilities.invokeLater(() -> {
                tab.setConnected(desktopPanel.isConnected());
                SshService effectiveSsh = desktopPanel.getEffectiveSshService();
                tab.setSshService(effectiveSsh);
                EventBusManager.post(new TerminalTabSwitchedEvent(tab.getId()));
                EventBusManager.post(new SessionSwitchedEvent(effectiveSsh, effectiveSsh != null ? config.getHost() : null));
            })).exceptionally(ex -> {
                SwingUtilities.invokeLater(() -> notifyReconnectFailure(tab, config, ex));
                return null;
            });
            return;
        }
        SwingTerminalPanel terminalPanel = tab.getTerminalPanel();
        if (terminalPanel == null || terminalPanel.isReconnecting()) {
            return;
        }
        SshService previousSshService = tab.getSshService();
        tab.setConnected(false);

        // 关键步骤1：先标记重连状态并异步释放旧终端管道流，绝不阻塞 Swing EDT
        terminalPanel.prepareForReconnect();
        EventBusManager.post(new TerminalTabSwitchedEvent(tab.getId()));

        // 通过连接管理器统一重新发起连接
        CompletableFuture<TerminalConnection> connectFuture;
        try {
            connectFuture = connectionManager.connect(config);
        } catch (Throwable ex) {
            SwingUtilities.invokeLater(() -> notifyReconnectFailure(tab, config, ex));
            return;
        }

        connectFuture.thenAccept(connection -> {
            SwingUtilities.invokeLater(() -> {
                try {
                    bindTerminalPanelCallbacks(tab, terminalPanel);
                    terminalPanel.reconnect(connection);
                    tab.setConnected(connection.isConnected());
                    if (connection.getNativeHandle() instanceof SshService sshService) {
                        rebindOpenFileTabsAfterReconnect(previousSshService, config, sshService);
                    }
                    EventBusManager.post(new TerminalTabSwitchedEvent(tab.getId()));
                    if (connection.getNativeHandle() instanceof SshService sshService) {
                        EventBusManager.post(new SshSessionStatusEvent(config, SshSessionStatusEvent.Status.CONNECTED, sshService));
                        EventBusManager.post(new SessionSwitchedEvent(sshService, config.getHost()));
                        sendSshConnectSuccessNotification(config);
                    } else {
                        EventBusManager.post(new SessionSwitchedEvent(null, null));
                    }
                } catch (Throwable e) {
                    log.error("Failed to apply reconnected session to tab", e);
                    notifyReconnectFailure(tab, config, e);
                }
            });
        }).exceptionally(ex -> {
            SwingUtilities.invokeLater(() -> notifyReconnectFailure(tab, config, ex));
            return null;
        });
    }

    /**
     * 终端会话原地重连成功后，将所有关联旧 SSH 会话（或同一主机已断开会话）的远程文件编辑标签同步切换至新 SshService，
     * 防止后续点击刷新/保存时抛出 "SSH session is not active"。
     */
    private void rebindOpenFileTabsAfterReconnect(SshService previousSshService, SessionConfig config, SshService newSshService) {
        if (newSshService == null || model == null) {
            return;
        }
        for (List<TerminalTab> folderTabs : model.getFolderTabsMap().values()) {
            if (folderTabs == null) continue;
            for (TerminalTab openTab : folderTabs) {
                if (openTab == null || !openTab.isFileTab()) continue;
                SshService tabSsh = openTab.getSshService();
                boolean matchedByRef = previousSshService != null && tabSsh == previousSshService;
                boolean matchedByHost = (tabSsh == null || !tabSsh.isConnected())
                        && config != null && openTab.getConfig() != null
                        && config.getHost() != null && config.getHost().equals(openTab.getConfig().getHost())
                        && config.getEffectivePort() == openTab.getConfig().getEffectivePort();
                if (matchedByRef || matchedByHost) {
                    openTab.setSshService(newSshService);
                    if (openTab.getCustomContent() instanceof SftpFileEditorPanel editorPanel) {
                        editorPanel.rebindSshService(newSshService);
                    }
                }
            }
        }
    }

    private void notifyReconnectFailure(TerminalTab tab, SessionConfig config, Throwable ex) {
        if (tab.getTerminalPanel() != null) {
            tab.getTerminalPanel().setReconnecting(false);
        }
        tab.setConnected(false);
        String errorMsg = ex != null && ex.getCause() != null ? ex.getCause().getMessage() : (ex != null ? ex.getMessage() : "Reconnect failed");
        String failI18nKey = (config != null && config.isLocal())
                ? I18nKeys.NOTIFICATION_TERMINAL_CREATE_FAILED
                : I18nKeys.NOTIFICATION_SSH_CONNECT_FAILED;
        NotificationItem item = new NotificationItem(
                I18nUtils.getString(I18nKeys.NOTIFICATION_ERROR),
                I18nUtils.getString(failI18nKey, errorMsg),
                LocalDateTime.now().format(NOTIFICATION_TIME_FMT),
                null, null,
                NotificationItem.NotificationType.ERROR
        );
        EventBusManager.post(new NewNotificationEvent(item));
    }

    private void sendSshConnectSuccessNotification(SessionConfig config) {
        if (config == null) return;
        String host = config.getHost() != null && !config.getHost().isBlank()
                ? config.getHost()
                : (config.getName() != null && !config.getName().isBlank() ? config.getName() : "localhost");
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

    private void onConnectionStateChanged(ConnectionStateChangedEvent event) {
        if (event == null || event.getConnectionId() == null) {
            return;
        }
        boolean isConnected = (event.getNewStatus() == ConnectionStatus.CONNECTED);
        for (List<TerminalTab> folderTabs : model.getFolderTabsMap().values()) {
            if (folderTabs != null) {
                for (TerminalTab tab : folderTabs) {
                    SwingTerminalPanel panel = tab.getTerminalPanel();
                    if (panel != null && panel.getTerminalConnection() != null
                            && Objects.equals(panel.getTerminalConnection().getId(), event.getConnectionId())) {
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
        if (sessionName == null) return;
        String target = sessionName.trim();
        List<TerminalTab> tabsToClose = new ArrayList<>();
        for (List<TerminalTab> folderTabs : model.getFolderTabsMap().values()) {
            if (folderTabs == null) continue;
            for (TerminalTab tab : folderTabs) {
                String name = getTabSessionName(tab);
                if (target.equals(name)) {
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
                for (int i = 0; i < terminalTabbedPane.getTabCount(); i++) {
                    Component c = terminalTabbedPane.getComponentAt(i);
                    if (c != null) {
                        c.setVisible(i == index);
                    }
                }
                boolean isTiled = model.isFolderTiled(folderName);
                if (tab.getTerminalPanel() != null && !isTiled) {
                    tab.getTerminalPanel().requestFocusInTerminal();
                } else if (tab.getContentComponent() instanceof SftpFileEditorPanel editorPanel && !isTiled) {
                    editorPanel.focusEditor();
                } else if (tab.getContentComponent() != null && !isTiled) {
                    tab.getContentComponent().requestFocusInWindow();
                }
                EventBusManager.post(new TerminalTabSwitchedEvent(tab.getId()));
                SshService sshService = tab.getSshService();
                if (sshService != null && sshService.getSession() != null && !sshService.getSession().isClosed()) {
                    String host = tab.getConfig() != null ? tab.getConfig().getHost() : "";
                    SessionSwitchedEvent last = SessionSwitchedEvent.getLastEvent();
                    if (last == null || last.getSshService() != sshService || !Objects.equals(last.getIp(), host)) {
                        EventBusManager.post(new SessionSwitchedEvent(sshService, host));
                    }
                } else {
                    SessionSwitchedEvent last = SessionSwitchedEvent.getLastEvent();
                    if (last != null && (last.getSshService() != null || last.getIp() != null)) {
                        EventBusManager.post(new SessionSwitchedEvent(null, null));
                    }
                }
                return;
            }
        }
        SessionSwitchedEvent last = SessionSwitchedEvent.getLastEvent();
        if (last == null || last.getSshService() != null || last.getIp() != null) {
            EventBusManager.post(new TerminalTabSwitchedEvent(null));
            EventBusManager.post(new SessionSwitchedEvent(null, null));
        }
    }

    public static final String ACTIVE_SESSIONS_FILE = AppConstants.APP_DATA_DIR + File.separator + "active_sessions.json";
    private volatile File activeSessionsFileOverride;

    public void setActiveSessionsFileForTesting(File file) {
        this.activeSessionsFileOverride = file;
    }

    private File resolveActiveSessionsFile() {
        return activeSessionsFileOverride != null ? activeSessionsFileOverride : new File(ACTIVE_SESSIONS_FILE);
    }

    /**
     * 获取当前所有活跃打开的会话快照列表（严格校验真实已连接状态）
     */
    public List<ActiveSessionInfo> getActiveSessionSnapshots() {
        List<ActiveSessionInfo> snapshots = new ArrayList<>();
        String currentActiveFolder = model.getCurrentFolder();
        for (Map.Entry<String, List<TerminalTab>> entry : model.getFolderTabsMap().entrySet()) {
            String folder = entry.getKey();
            List<TerminalTab> tabs = entry.getValue();
            if (tabs != null) {
                for (int i = 0; i < tabs.size(); i++) {
                    TerminalTab tab = tabs.get(i);
                    // 仅当会话配置存在且当前处于活跃已连接状态时记录快照
                    if (tab.getConfig() != null && tab.isConnected()) {
                        String sessionName = getTabSessionName(tab);
                        ActiveSessionInfo info = new ActiveSessionInfo(
                                tab.getConfig().getId(),
                                folder,
                                sessionName
                        );
                        info.setSessionIndex(tab.getSessionIndex());
                        if (folder.equals(currentActiveFolder)) {
                            int selectedIdx = terminalTabbedPane.getSelectedIndex();
                            info.setActiveFolder(true);
                            info.setActiveTab(selectedIdx == i);
                        } else {
                            info.setActiveFolder(false);
                            info.setActiveTab(i == 0);
                        }
                        snapshots.add(info);
                    }
                }
            }
        }
        return snapshots;
    }

    /**
     * 将当前打开的活跃会话快照原子持久化到本地文件
     */
    public void saveActiveSessionsSnapshot() {
        List<ActiveSessionInfo> snapshots = getActiveSessionSnapshots();
        File file = resolveActiveSessionsFile();
        File tmpFile = new File(file.getParentFile(), file.getName() + ".tmp");
        try {
            if (file.getParentFile() != null && !file.getParentFile().exists()) {
                file.getParentFile().mkdirs();
            }
            Gson gson = new GsonBuilder().setPrettyPrinting().create();
            try (Writer writer = new OutputStreamWriter(new FileOutputStream(tmpFile), StandardCharsets.UTF_8)) {
                gson.toJson(snapshots, writer);
                writer.flush();
            }
            try {
                Files.move(tmpFile.toPath(), file.toPath(),
                        StandardCopyOption.REPLACE_EXISTING,
                        StandardCopyOption.ATOMIC_MOVE);
            } catch (Exception moveEx) {
                Files.move(tmpFile.toPath(), file.toPath(), StandardCopyOption.REPLACE_EXISTING);
            }
            log.info("Saved {} active sessions snapshot to {}", snapshots.size(), file.getAbsolutePath());
        } catch (Exception e) {
            log.error("Failed to save active sessions snapshot", e);
        } finally {
            if (tmpFile.exists()) {
                tmpFile.delete();
            }
        }
    }

    /**
     * 清理活跃会话快照文件
     */
    public void clearActiveSessionsSnapshot() {
        try {
            File file = resolveActiveSessionsFile();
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
        File file = resolveActiveSessionsFile();
        if (!file.exists() || file.length() == 0) {
            return;
        }
        try {
            Gson gson = new Gson();
            Type listType = new TypeToken<List<ActiveSessionInfo>>(){}.getType();
            List<ActiveSessionInfo> snapshots;
            try (Reader reader = new InputStreamReader(new FileInputStream(file), StandardCharsets.UTF_8)) {
                snapshots = gson.fromJson(reader, listType);
            }
            if (snapshots == null || snapshots.isEmpty()) {
                return;
            }
            SessionRepository sessionRepo = AppContext.getService(SessionRepository.class);
            if (sessionRepo == null) {
                return;
            }

            // 1. 去重清洗：防止历史异常积累的完全重复快照条目导致无意义多连
            List<ActiveSessionInfo> validSnapshots = new ArrayList<>();
            Set<String> seen = new HashSet<>();
            for (ActiveSessionInfo info : snapshots) {
                if (info == null) continue;
                String fName = info.getFolderName() != null ? info.getFolderName() : AppConstants.DEFAULT_FOLDER;
                String sId = info.getSessionId() != null ? info.getSessionId() : (info.getSessionName() != null ? info.getSessionName() : "");
                int sIdx = info.getSessionIndex() > 0 ? info.getSessionIndex() : 1;
                String key = fName + "#" + sId + "#" + sIdx;
                if (seen.add(key)) {
                    validSnapshots.add(info);
                }
            }

            // 2. 批量注册并打开所有快照涉及的项目（文件夹）
            for (ActiveSessionInfo info : validSnapshots) {
                String fName = info.getFolderName() != null && !info.getFolderName().isBlank()
                        ? info.getFolderName() : AppConstants.DEFAULT_FOLDER;
                model.openFolder(fName);
            }

            // 3. 确定并恢复上次关闭前所聚焦的项目（文件夹）
            String targetActiveFolder = AppConstants.DEFAULT_FOLDER;
            for (ActiveSessionInfo info : validSnapshots) {
                if (info.isActiveFolder() && info.getFolderName() != null && !info.getFolderName().isBlank()) {
                    targetActiveFolder = info.getFolderName();
                    break;
                }
            }
            if (AppConstants.DEFAULT_FOLDER.equals(targetActiveFolder) && !validSnapshots.isEmpty()) {
                String firstFolder = validSnapshots.get(0).getFolderName();
                if (firstFolder != null && !firstFolder.isBlank()) {
                    targetActiveFolder = firstFolder;
                }
            }

            if (mainWindow != null) {
                mainWindow.switchFolder(targetActiveFolder);
            } else {
                model.setCurrentFolder(targetActiveFolder);
            }

            // 4. 按序恢复连接各会话
            for (ActiveSessionInfo info : validSnapshots) {
                Optional<SessionConfig> opt = sessionRepo.findById(info.getSessionId());
                if (opt.isEmpty() && info.getSessionName() != null) {
                    opt = sessionRepo.findByName(info.getSessionName());
                }
                opt.ifPresent(cfg -> {
                    SessionConfig restoreCfg = cfg.copy();
                    if (info.getFolderName() != null && !info.getFolderName().isBlank()) {
                        restoreCfg.setFolderName(info.getFolderName());
                    }
                    openTerminalTab(restoreCfg);
                });
            }

            // 5. 联动刷新主窗口 UI 状态（多项目标签栏、顶部项目下拉框、资源管理器）
            if (mainWindow != null) {
                mainWindow.refreshData();
            }

            log.info("Successfully restored {} active sessions on startup across opened folders", validSnapshots.size());
        } catch (Exception e) {
            log.error("Failed to restore active sessions", e);
        }
    }
}
