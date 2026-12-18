package com.jgl.bovinishell.ui;

import com.formdev.flatlaf.FlatClientProperties;
import com.jgl.bovinishell.config.AppIcons;
import com.jgl.bovinishell.config.I18nKeys;
import com.jgl.bovinishell.core.EventBusManager;
import com.jgl.bovinishell.core.event.FolderSwitchedEvent;
import com.jgl.bovinishell.core.event.SessionSwitchedEvent;
import com.jgl.bovinishell.core.event.SshSessionStatusEvent;
import com.jgl.bovinishell.core.event.TerminalTabSwitchedEvent;
import com.jgl.bovinishell.core.event.ToggleToolWindowEvent;
import com.jgl.bovinishell.model.AreaType;
import com.jgl.bovinishell.model.TerminalTab;
import com.jgl.bovinishell.ssh.SftpBrowserWidget;
import com.jgl.bovinishell.ssh.SftpFileItem;
import com.jgl.bovinishell.ssh.SshService;
import com.jgl.bovinishell.ui.components.RoundedCardPanel;
import com.jgl.bovinishell.utils.FontUtils;
import com.jgl.bovinishell.utils.I18nUtils;
import com.jgl.bovinishell.utils.ThemeUtils;
import com.jgl.bovinishell.utils.ToastUtils;

import javax.swing.*;
import javax.swing.plaf.basic.BasicSplitPaneDivider;
import javax.swing.plaf.basic.BasicSplitPaneUI;
import java.awt.*;
import java.awt.event.ActionEvent;
import java.awt.event.InputEvent;
import java.awt.event.KeyEvent;
import java.beans.Beans;
import java.io.File;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.awt.event.ComponentAdapter;
import java.awt.event.ComponentEvent;
import java.util.ArrayList;

/**
 * 现代化双栏 SFTP 文件管理卡片容器 (SftpPanelWrapper)。
 * <p>
 * 将原有 SFTP 区域一分为二，使用优雅竖向分割线隔开保持为一个整体：
 * <ul>
 *   <li>左栏：默认展示本机 (Local) 文件系统，支持全属性浏览、文件管理、拖拽与上传；</li>
 *   <li>右栏：默认展示当前活跃终端会话所连的远程服务器 (Remote SFTP)，随活动终端标签页无缝联动；</li>
 *   <li>两栏协同：支持跨栏拖拽互传、一键上传下载、双向实时同步刷新。</li>
 * </ul>
 */
public class SftpPanelWrapper extends RoundedCardPanel implements ThemeRefreshable {
    private final TerminalAreaController terminalAreaController;
    private final Map<String, SftpBrowserWidget> widgetCache = new HashMap<>();

    // 双栏核心组件
    private final LocalFileBrowserWidget localBrowserWidget;
    private final JPanel remoteContainerPanel;
    private final JPanel remoteNoSessionPanel;
    private final JSplitPane splitPane;

    // 顶栏控制组件
    private JLabel titleLabel;
    private SftpBrowserWidget currentRemoteWidget;

    @Override
    public void refreshTheme() {
        Color cardBg = ThemeUtils.getCardBackgroundColor();
        if (remoteContainerPanel != null) {
            remoteContainerPanel.setBackground(cardBg);
        }
        if (remoteNoSessionPanel != null) {
            remoteNoSessionPanel.setBackground(cardBg);
        }
        repaint();
    }

    public SftpPanelWrapper() {
        this(null);
    }

    public SftpPanelWrapper(TerminalAreaController terminalAreaController) {
        super(new BorderLayout());
        this.terminalAreaController = terminalAreaController;

        // 1. 初始化两栏核心组件
        // 左栏：本机文件浏览器 (默认展示本机用户主目录)
        localBrowserWidget = new LocalFileBrowserWidget(files -> {
            if (currentRemoteWidget != null) {
                currentRemoteWidget.uploadFiles(files);
            } else {
                ToastUtils.showToast(this, I18nUtils.getString(I18nKeys.SFTP_NO_REMOTE_SESSION));
            }
        });

        // 右栏：远程服务器容器 (无会话时显示引导占位面板)
        remoteContainerPanel = new JPanel(new BorderLayout());
        remoteContainerPanel.setBackground(ThemeUtils.getCardBackgroundColor());
        remoteContainerPanel.setOpaque(false);

        remoteNoSessionPanel = createNoSessionPlaceholder();
        remoteContainerPanel.add(remoteNoSessionPanel, BorderLayout.CENTER);

        // 双栏水平分割面板 (一分为二，竖线隔开，整体统一)
        splitPane = new JSplitPane(JSplitPane.HORIZONTAL_SPLIT, localBrowserWidget, remoteContainerPanel);
        splitPane.setDividerSize(4);
        splitPane.setContinuousLayout(true);
        splitPane.setResizeWeight(0.5);
        splitPane.setBorder(BorderFactory.createEmptyBorder());
        splitPane.setOpaque(false);
        splitPane.putClientProperty("JSplitPane.style", "plain");
        splitPane.putClientProperty("JSplitPane.gripDotCount", 0);

        // 自定义分割条竖线视觉样式
        splitPane.setUI(new BasicSplitPaneUI() {
            @Override
            public BasicSplitPaneDivider createDefaultDivider() {
                return new BasicSplitPaneDivider(this) {
                    @Override
                    public void paint(Graphics g) {
                        Graphics2D g2 = (Graphics2D) g.create();
                        try {
                            g2.setColor(ThemeUtils.getHeaderSeparatorColor());
                            // 表头顶线与底线十字贯通补齐，使左右两栏水平分割线 100% 连贯无缝
                            // 顶部分割线 (与左右两栏 topBar 底部边框 y=25 严格对齐)
                            g2.fillRect(0, 25, getWidth(), 1);
                            // 底部分割线 (与左右两栏 tableHeader 底部边框 y=49 严格对齐)
                            g2.fillRect(0, 49, getWidth(), 1);

                            // 中央垂直分割线
                            int x = getWidth() / 2;
                            g2.drawLine(x, 0, x, getHeight());
                        } finally {
                            g2.dispose();
                        }
                    }
                };
            }
        });

        // 2. 顶栏：标题 + 两端连接状态指示 + 右侧操作按钮组
        JPanel headerPanel = new JPanel(new BorderLayout());
        headerPanel.setBackground(ThemeUtils.getCardBackgroundColor());
        headerPanel.setOpaque(false);
        headerPanel.setPreferredSize(new Dimension(-1, ThemeUtils.getHeaderHeight()));
        headerPanel.setBorder(ThemeUtils.createHeaderBorder());

        titleLabel = new JLabel(I18nUtils.getString(I18nKeys.SFTP_TITLE));
        titleLabel.setFont(titleLabel.getFont().deriveFont(Font.BOLD, 12f));
        headerPanel.add(titleLabel, BorderLayout.WEST);

        JPanel btnPanel = new JPanel(new GridBagLayout());
        btnPanel.setOpaque(false);

        // 刷新按钮：同时刷新本机文件与远程服务器
        JButton refreshBtn = createHeaderBtn(AppIcons.REFRESH, I18nUtils.getString(I18nKeys.COMMON_REFRESH));
        refreshBtn.addActionListener(e -> {
            refreshAll();
            ToastUtils.showToast(this, I18nUtils.getString(I18nKeys.COMMON_REFRESH));
        });

        // 上传按钮：将本地选中的文件上传至当前远程服务器目录
        JButton uploadBtn = createHeaderBtn(AppIcons.UPLOAD, I18nUtils.getString(I18nKeys.COMMON_UPLOAD));
        uploadBtn.addActionListener(e -> {
            if (currentRemoteWidget != null) {
                List<File> selectedLocal = localBrowserWidget.getSelectedFiles();
                if (!selectedLocal.isEmpty()) {
                    currentRemoteWidget.uploadFiles(selectedLocal);
                } else {
                    currentRemoteWidget.showUploadMenu(uploadBtn);
                }
            } else {
                ToastUtils.showToast(this, I18nUtils.getString(I18nKeys.SFTP_NO_REMOTE_SESSION));
            }
        });

        // 下载按钮：默认下载至桌面 BoviniShellDownload 目录（不存在时自动在桌面新建）
        JButton downloadBtn = createHeaderBtn(AppIcons.DOWNLOAD, I18nUtils.getString(I18nKeys.COMMON_DOWNLOAD));
        downloadBtn.addActionListener(e -> {
            if (currentRemoteWidget != null) {
                List<SftpFileItem> remoteSelected = currentRemoteWidget.getSelectedItems();
                if (!remoteSelected.isEmpty()) {
                    currentRemoteWidget.downloadFilesTo(remoteSelected, SftpBrowserWidget.getDefaultDownloadDir());
                } else {
                    currentRemoteWidget.download();
                }
            } else {
                ToastUtils.showToast(this, I18nUtils.getString(I18nKeys.SFTP_NO_REMOTE_SESSION));
            }
        });

        JButton foldBtn = createHeaderBtn(AppIcons.MINUS, I18nUtils.getString(I18nKeys.COMMON_MINIMIZE));
        foldBtn.addActionListener(e -> EventBusManager.post(new ToggleToolWindowEvent("Sftp")));

        GridBagConstraints gbc = new GridBagConstraints();
        gbc.gridy = 0;
        gbc.anchor = GridBagConstraints.CENTER;
        gbc.insets = new Insets(0, 0, 0, 2);
        btnPanel.add(refreshBtn, gbc);

        gbc.insets = new Insets(0, 2, 0, 2);
        btnPanel.add(uploadBtn, gbc);

        gbc.insets = new Insets(0, 2, 0, 2);
        btnPanel.add(downloadBtn, gbc);

        gbc.insets = new Insets(0, 2, 0, 0);
        btnPanel.add(foldBtn, gbc);

        headerPanel.add(btnPanel, BorderLayout.EAST);
        add(headerPanel, BorderLayout.NORTH);
        add(splitPane, BorderLayout.CENTER);

        if (!Beans.isDesignTime()) {
            initEvents();
            AreaWallpaperRenderer.forArea(AreaType.SFTP).addChangeListener(this::repaint);
        }
        updateSftpView(null);

        addComponentListener(new ComponentAdapter() {
            private boolean initialized = false;
            @Override
            public void componentResized(ComponentEvent e) {
                if (!initialized && getWidth() > 0) {
                    splitPane.setDividerLocation(0.5);
                    initialized = true;
                }
            }
        });
    }

    private JPanel createNoSessionPlaceholder() {
        JPanel panel = new JPanel(new GridBagLayout());
        panel.setBackground(ThemeUtils.getCardBackgroundColor());
        panel.setOpaque(false);

        GridBagConstraints gbc = new GridBagConstraints();
        gbc.gridx = 0;
        gbc.gridy = 0;
        gbc.anchor = GridBagConstraints.CENTER;
        gbc.insets = new Insets(0, 0, 8, 0);

        JLabel iconLabel = new JLabel(AppIcons.COMPUTER.get(AppIcons.SIZE_LARGE));
        iconLabel.setHorizontalAlignment(SwingConstants.CENTER);
        panel.add(iconLabel, gbc);

        gbc.gridy = 1;
        gbc.insets = new Insets(0, 0, 4, 0);
        JLabel title = new JLabel(I18nUtils.getString(I18nKeys.SFTP_NO_REMOTE_SESSION));
        title.setFont(FontUtils.getUIFont(Font.BOLD, 13f));
        title.setForeground(UIManager.getColor("Label.disabledForeground"));
        panel.add(title, gbc);

        gbc.gridy = 2;
        gbc.insets = new Insets(0, 0, 0, 0);
        JLabel desc = new JLabel(I18nUtils.getString(I18nKeys.SFTP_NO_REMOTE_SESSION_HINT));
        desc.setFont(FontUtils.getUIFont(Font.PLAIN, 11.5f));
        desc.setForeground(UIManager.getColor("Label.disabledForeground"));
        panel.add(desc, gbc);

        return panel;
    }

    public void refreshAll() {
        localBrowserWidget.refresh();
        if (currentRemoteWidget != null) {
            currentRemoteWidget.refresh();
        }
    }

    private void initEvents() {
        InputMap im = getInputMap(JComponent.WHEN_ANCESTOR_OF_FOCUSED_COMPONENT);
        im.put(KeyStroke.getKeyStroke(KeyEvent.VK_F5, 0), "refreshSftpAll");
        im.put(KeyStroke.getKeyStroke(KeyEvent.VK_R, ShortcutManager.getMenuShortcutMask()), "refreshSftpAll");
        im.put(KeyStroke.getKeyStroke(KeyEvent.VK_R, InputEvent.META_DOWN_MASK), "refreshSftpAll");
        im.put(KeyStroke.getKeyStroke(KeyEvent.VK_R, InputEvent.CTRL_DOWN_MASK), "refreshSftpAll");
        getActionMap().put("refreshSftpAll", new AbstractAction() {
            @Override
            public void actionPerformed(ActionEvent e) {
                refreshAll();
            }
        });

        EventBusManager.subscribeWeak(this, TerminalTabSwitchedEvent.class, event -> {
            SwingUtilities.invokeLater(() -> updateSftpView(event.getTabId()));
        });
        EventBusManager.subscribeWeak(this, SessionSwitchedEvent.class, event -> {
            SwingUtilities.invokeLater(this::refreshCurrentSession);
        });
        EventBusManager.subscribeWeak(this, FolderSwitchedEvent.class, event -> {
            SwingUtilities.invokeLater(this::refreshCurrentSession);
        });
        EventBusManager.subscribeWeak(this, SshSessionStatusEvent.class, event -> {
            SwingUtilities.invokeLater(this::refreshCurrentSession);
        });
    }

    private void refreshCurrentSession() {
        if (terminalAreaController == null || terminalAreaController.getModel() == null) {
            updateSftpView(null);
            return;
        }
        TerminalTab activeTab = terminalAreaController.getActiveTab();
        if (activeTab != null) {
            updateSftpView(activeTab.getId());
            return;
        }
        SwingTerminalPanel currentPanel = terminalAreaController.getSessionManager().getCurrentTerminalPanel();
        if (currentPanel != null) {
            TerminalTab tab = terminalAreaController.getModel().getTabByPanel(currentPanel);
            updateSftpView(tab != null ? tab.getId() : null);
        } else {
            updateSftpView(null);
        }
    }

    /**
     * 获取当前远程 SFTP 视图已打开的目录路径（供远程桌面拖拽上传优先落盘至当前浏览目录）。
     */
    public String getCurrentRemotePath() {
        return currentRemoteWidget != null ? currentRemoteWidget.getCurrentPath() : null;
    }

    /**
     * 若当前远程 SFTP 面板正绑定到指定 {@link SshService}，则刷新远程文件列表。
     */
    public void refreshIfBoundTo(SshService sshService) {
        if (sshService != null && currentRemoteWidget != null && currentRemoteWidget.getSshService() == sshService) {
            SwingUtilities.invokeLater(currentRemoteWidget::refresh);
        }
    }

    private void updateSftpView(String tabId) {
        remoteContainerPanel.removeAll();
        currentRemoteWidget = null;
        String baseTitle = I18nUtils.getString(I18nKeys.SFTP_TITLE);
        String localTitle = I18nUtils.getString(I18nKeys.SFTP_LOCAL_TITLE);

        if (tabId == null || terminalAreaController == null) {
            String fullTitle = baseTitle + " - [" + localTitle + " ⇄ " + I18nUtils.getString(I18nKeys.SFTP_NO_REMOTE_SESSION) + "]";
            titleLabel.setText(fullTitle);
            titleLabel.setToolTipText(fullTitle);
            remoteContainerPanel.add(remoteNoSessionPanel, BorderLayout.CENTER);
        } else {
            TerminalTab tab = terminalAreaController.getModel().getTab(tabId);
            SshService sshService = tab != null ? tab.getSshService() : null;
            if (tab != null && sshService != null && sshService.isConnected()) {
                String name = tab.getConfig() != null && tab.getConfig().getName() != null && !tab.getConfig().getName().isEmpty()
                        ? tab.getConfig().getName() : (tab.getConfig() != null ? tab.getConfig().getHost() : "");
                String fullTitle = baseTitle + " - [" + localTitle + " ⇄ " + (name.isEmpty() ? I18nUtils.getString(I18nKeys.SFTP_REMOTE_TITLE) : name) + "]";
                titleLabel.setText(fullTitle);
                titleLabel.setToolTipText(fullTitle);

                SftpBrowserWidget existing = widgetCache.get(tabId);
                if (existing != null && existing.getSshService() != sshService) {
                    widgetCache.remove(tabId);
                    existing.dispose();
                    existing = null;
                }

                // If file tab, attempt to reuse widget matching same sshService
                if (existing == null) {
                    for (SftpBrowserWidget w : widgetCache.values()) {
                        if (w.getSshService() == sshService) {
                            existing = w;
                            break;
                        }
                    }
                }

                if (existing == null) {
                    existing = new SftpBrowserWidget(sshService, tab.getConfig());
                }
                widgetCache.put(tabId, existing);
                existing.setSessionConfig(tab.getConfig());

                // 绑定两栏双向协同：远程下载优先保存至左侧当前本地目录，下载完成后自动刷新左侧本地视图
                existing.setLocalDirectorySupplier(localBrowserWidget::getCurrentDirectory);
                existing.setOnDownloadCompletedCallback(localBrowserWidget::refresh);

                currentRemoteWidget = existing;
                remoteContainerPanel.add(existing, BorderLayout.CENTER);
            } else {
                String fullTitle = baseTitle + " - [" + localTitle + " ⇄ " + I18nUtils.getString(I18nKeys.SFTP_NO_REMOTE_SESSION) + "]";
                titleLabel.setText(fullTitle);
                titleLabel.setToolTipText(fullTitle);
                remoteContainerPanel.add(remoteNoSessionPanel, BorderLayout.CENTER);
            }
        }

        if (terminalAreaController != null && terminalAreaController.getModel() != null) {
            List<SftpBrowserWidget> removedWidgets = new ArrayList<>();
            widgetCache.entrySet().removeIf(entry -> {
                boolean missing = terminalAreaController.getModel().getTab(entry.getKey()) == null;
                if (missing) {
                    if (entry.getValue() != null) {
                        removedWidgets.add(entry.getValue());
                    }
                    return true;
                }
                return false;
            });
            for (SftpBrowserWidget w : removedWidgets) {
                if (!widgetCache.containsValue(w)) {
                    w.dispose();
                }
            }
        }
        remoteContainerPanel.revalidate();
        remoteContainerPanel.repaint();
    }

    private JButton createHeaderBtn(AppIcons icon, String tooltip) {
        JButton btn = new JButton();
        btn.setIcon(icon.get(AppIcons.SIZE_SMALL));
        btn.setToolTipText(tooltip);
        btn.putClientProperty("JButton.buttonType", "toolBarButton");
        btn.putClientProperty(FlatClientProperties.STYLE, "arc: 6; margin: 0,0,0,0;");
        btn.setFocusable(false);
        btn.setPreferredSize(new Dimension(22, 22));
        btn.setMinimumSize(new Dimension(22, 22));
        btn.setMaximumSize(new Dimension(22, 22));
        btn.setMargin(new Insets(0, 0, 0, 0));
        btn.setCursor(Cursor.getPredefinedCursor(Cursor.HAND_CURSOR));
        return btn;
    }

    public LocalFileBrowserWidget getLocalBrowserWidget() {
        return localBrowserWidget;
    }

    public SftpBrowserWidget getCurrentRemoteWidget() {
        return currentRemoteWidget;
    }

    public void removeWidgetCache(String tabId) {
        SftpBrowserWidget w = widgetCache.remove(tabId);
        // 多个标签页（如终端标签 + 关联的远程文件编辑标签）可能共享同一个 SftpBrowserWidget，
        // 仅当缓存中不再有任何其他标签引用该实例时才执行 dispose()，防止关闭编辑页后误销毁底部 SFTP 视图
        if (w != null && !widgetCache.containsValue(w)) {
            w.dispose();
        }
    }

    public void dispose() {
        for (SftpBrowserWidget w : widgetCache.values()) {
            if (w != null) {
                w.dispose();
            }
        }
        widgetCache.clear();
        currentRemoteWidget = null;
        removeAll();
    }

    @Override
    protected void paintComponent(Graphics g) {
        Graphics2D g2 = (Graphics2D) g.create();
        try {
            boolean isDark = ThemeUtils.isDark();
            int w = getWidth();
            int h = getHeight();
            int arc = getArc();
            ThemeUtils.paintFloatingCard(g2, w, h, arc, isDark);
            AreaWallpaperRenderer renderer = AreaWallpaperRenderer.forArea(AreaType.SFTP);
            if (renderer.hasWallpaper()) {
                renderer.paintWallpaper(g2, w, h, arc, isDark);
                if (isDark) {
                    g2.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
                    g2.setColor(new Color(255, 255, 255, 12));
                    g2.drawRoundRect(0, 0, w - 1, h - 1, arc, arc);
                }
            }
        } finally {
            g2.dispose();
        }
    }
}
