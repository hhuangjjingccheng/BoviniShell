package com.jgl.bovinishell.ui;

import com.formdev.flatlaf.FlatClientProperties;
import com.jediterm.terminal.ui.TerminalPanel;
import com.jgl.bovinishell.config.AppConfig;
import com.jgl.bovinishell.config.AppConstants;
import com.jgl.bovinishell.config.AppIcons;
import com.jgl.bovinishell.config.I18nKeys;
import com.jgl.bovinishell.config.SessionConfig;
import com.jgl.bovinishell.connection.ConnectionStatus;
import com.jgl.bovinishell.connection.impl.SshConnection;
import com.jgl.bovinishell.core.AppContext;
import com.jgl.bovinishell.core.AppExecutors;
import com.jgl.bovinishell.core.EventBusManager;
import com.jgl.bovinishell.core.event.*;
import com.jgl.bovinishell.pipeline.CommandExecutionContext;
import com.jgl.bovinishell.pipeline.CommandPipeline;
import com.jgl.bovinishell.model.AreaType;
import com.jgl.bovinishell.model.TerminalModel;
import com.jgl.bovinishell.repository.ConfigRepository;
import com.jgl.bovinishell.repository.HistoryRepository;
import com.jgl.bovinishell.repository.SessionRepository;
import com.jgl.bovinishell.model.TerminalTab;
import com.jgl.bovinishell.ui.components.BroadcastTargetMenuFactory;
import com.jgl.bovinishell.ui.components.RoundedCardPanel;
import com.jgl.bovinishell.ui.dialog.DialogWallpaperSupport;
import com.jgl.bovinishell.ui.dialog.ServerDetailDialog;
import com.jgl.bovinishell.ui.editor.SftpFileEditorPanel;
import com.jgl.bovinishell.ui.remotedesktop.RemoteDesktopPanel;
import com.jgl.bovinishell.utils.FontUtils;
import com.jgl.bovinishell.utils.I18nUtils;
import com.jgl.bovinishell.utils.PopupMenuUtils;
import com.jgl.bovinishell.utils.ScrollBarUtils;
import com.jgl.bovinishell.utils.ThemeUtils;
import com.jgl.bovinishell.utils.ToastUtils;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import javax.swing.*;
import java.awt.*;
import java.awt.datatransfer.StringSelection;
import java.awt.event.MouseAdapter;
import java.awt.event.MouseEvent;
import java.awt.event.KeyEvent;
import java.awt.geom.RoundRectangle2D;
import com.jgl.bovinishell.ui.components.TerminalTileCard;
import com.jgl.bovinishell.ui.components.TiledTerminalPanel;
import java.util.Collections;
import java.util.List;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicLong;
import java.awt.event.ActionEvent;
import java.awt.event.KeyAdapter;
import javax.swing.event.DocumentEvent;
import javax.swing.event.DocumentListener;
import javax.swing.plaf.UIResource;

/**
 * Swing 版本的终端区域控制器。
 * <p>
 * 负责管理所有打开的 SSH 终端面板（Tabs）及其生命周期，并按照文件夹（Project）进行分组和切换显示。
 * <p>
 * 对应原 JavaFX 的 TerminalAreaController。
 */

public class TerminalAreaController implements ThemeRefreshable {
    private static final Logger log = LoggerFactory.getLogger(TerminalAreaController.class);
    // UI 组件
    private final JPanel rootPanel;
    private final JPanel welcomeView;
    private final JTabbedPane terminalTabbedPane;
    private final JLayeredPane terminalContentArea;
    private final JPanel terminalAreaView;
    private final JScrollPane customTabScrollPane;
    private final JPanel customTabContainer;
    private final JPanel terminalBottomBar;
    private final JTextField commandInputField;
    private final JButton broadcastBtn;
    private final JButton historyBtn;
    private final JButton optionsBtn;
    private final JButton connectionStatusBtn;
    private final JButton searchBtn;
    // 多终端平铺排版组件（独立悬浮卡片容器与底栏卡片）
    private final TiledTerminalPanel tiledTerminalPanel;
    private final RoundedCardPanel tiledViewContainer;
    private final RoundedCardPanel tiledBottomBarCard;
    // 搜索覆盖层
    private final JPanel searchOverlay;
    private final JTextField searchField;
    private final JLabel searchResultLabel;
    private final JToggleButton searchMatchCaseBtn;
    private final JButton searchPrevBtn;
    private final JButton searchNextBtn;
    private final JButton searchCloseBtn;
    // 历史组件
    private final JList<String> historyListView;
    private final JButton clearHistoryBtn;
    private final JTextField historySearchField;
    private JPopupMenu historyPopup;
    // 文件夹标签栏（左侧）
    private final JTabbedPane folderTabbedPane;
    private final JPanel centerCardPanel;
    // 底栏命令草稿与历史导航索引
    private String commandDraft = "";
    private int historyNavIndex = -1;
    // 核心组件
    private final TerminalModel model;
    private final TerminalSessionManager sessionManager;
    private final HistoryRepository historyRepository;
    // 连接状态指示色彩常量
    private static final Color STATUS_CONNECTED_GREEN = new Color(0x10, 0xB9, 0x81);
    private static final Color STATUS_DISCONNECTED_RED = new Color(0xEF, 0x44, 0x44);
    private static final Color STATUS_CONNECTING_YELLOW = new Color(0xF5, 0x9E, 0x0B);

    // 底部栏显示状态
    private boolean bottomBarVisible = true;
    private boolean searchOverlayVisible = false;
    private boolean clearAfterSend = true;
    private MainWindow mainWindow;
    private String currentFolder = AppConstants.DEFAULT_FOLDER;
    private final Timer connectionStatusTimer = new Timer(5000, e -> updateConnectionStatus());
    private final AtomicBoolean connectionProbeRunning = new AtomicBoolean(false);
    private final AtomicLong lastConnectionProbeRequest = new AtomicLong();
    private final MouseAdapter tabStripDoubleClickAdapter = new MouseAdapter() {
        @Override
        public void mousePressed(MouseEvent e) {
            if (e.isConsumed() || !SwingUtilities.isLeftMouseButton(e) || e.getClickCount() != 2) {
                return;
            }
            if (terminalTabbedPane == null || terminalTabbedPane.getTabCount() <= 0) {
                return;
            }
            Point pt = SwingUtilities.convertPoint(e.getComponent(), e.getPoint(), terminalTabbedPane);
            int headerH = ThemeUtils.getHeaderHeight();
            if (pt.y >= 0 && pt.y <= headerH) {
                e.consume();
                EventBusManager.post(new ToggleTerminalMaximizeEvent());
            }
        }
    };

    /**
     * 为标签栏及 FlatLaf 滚动标签容器绑定双击事件，使双击标签栏空白区域与双击任意标签一样切换终端区最大化。
     */
    private void installTabStripDoubleClickSupport() {
        if (terminalTabbedPane == null) {
            return;
        }
        bindTabStripMouseAdapter(terminalTabbedPane);
        for (Component child : terminalTabbedPane.getComponents()) {
            if (child instanceof JViewport viewport) {
                bindTabStripMouseAdapter(viewport);
                Component view = viewport.getView();
                if (view != null && !(view instanceof AbstractButton)) {
                    bindTabStripMouseAdapter(view);
                }
            } else if (child instanceof UIResource && !(child instanceof AbstractButton)) {
                bindTabStripMouseAdapter(child);
            }
        }
    }

    private void bindTabStripMouseAdapter(Component comp) {
        comp.removeMouseListener(tabStripDoubleClickAdapter);
        comp.addMouseListener(tabStripDoubleClickAdapter);
    }

    public TerminalAreaController(MainWindow mainWindow) {
        this.mainWindow = mainWindow;
        this.model = new TerminalModel();
        this.historyRepository = AppContext.getService(HistoryRepository.class);
        ConfigRepository configRepo = AppContext.getService(ConfigRepository.class);
        AppConfig appConfig = configRepo != null ? configRepo.loadConfig() : null;
        if (appConfig != null) {
            this.clearAfterSend = appConfig.isClearAfterSend();
        }
        // 初始化 UI 组件
        this.rootPanel = new JPanel(new BorderLayout());
        this.rootPanel.setOpaque(false);
        this.welcomeView = createWelcomeView();
        this.terminalTabbedPane = new JTabbedPane(JTabbedPane.TOP) {
            @Override
            public void updateUI() {
                super.updateUI();
                if (tabStripDoubleClickAdapter != null) {
                    SwingUtilities.invokeLater(TerminalAreaController.this::installTabStripDoubleClickSupport);
                }
            }

            @Override
            protected void paintComponent(Graphics g) {
                // 1. 顶栏背景绘制 (高度 30px)
                Graphics2D g2 = (Graphics2D) g.create();
                try {
                    int headerH = ThemeUtils.getHeaderHeight();
                    Color cardBg = ThemeUtils.getCardBackgroundColor();
                    if (!AreaWallpaperRenderer.forArea(AreaType.TERMINAL).hasWallpaper()) {
                        // 无壁纸时：在底层统一绘制整条顶栏背景，消除空白区发黑与背景断层
                        g2.setColor(cardBg);
                        g2.fillRect(0, 0, getWidth(), headerH);
                    } else {
                        // 有壁纸时：顶栏向上包含标签区域，透出大壁纸！并叠加一层极轻微的磨砂遮罩保证标签文字清晰
                        g2.setColor(new Color(cardBg.getRed(), cardBg.getGreen(), cardBg.getBlue(), 35));
                        g2.fillRect(0, 0, getWidth(), headerH);
                    }
                } finally {
                    g2.dispose();
                }
                super.paintComponent(g);
            }

            @Override
            public void paint(Graphics g) {
                super.paint(g);
                // 2. 在所有标签与子组件渲染后，绘制贯穿全宽度的 1px 细分割线，保证 100% 连贯平直
                Graphics2D g2 = (Graphics2D) g.create();
                try {
                    g2.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
                    Color sepColor = ThemeUtils.getHeaderSeparatorColor();
                    if (AreaWallpaperRenderer.forArea(AreaType.TERMINAL).hasWallpaper()) {
                        sepColor = new Color(sepColor.getRed(), sepColor.getGreen(), sepColor.getBlue(), 120);
                    }
                    g2.setColor(sepColor);
                    int headerH = ThemeUtils.getHeaderHeight();
                    g2.drawLine(0, headerH - 1, getWidth(), headerH - 1);
                } finally {
                    g2.dispose();
                }
            }
        };
        this.terminalTabbedPane.setOpaque(false);

        // 搜索覆盖层面板（圆角与边框设计，终端壁纸激活时自动切换为方案A微透水晶玻璃风）
        this.searchOverlay = new JPanel(new BorderLayout(8, 0)) {
            @Override
            protected void paintComponent(Graphics g) {
                Graphics2D g2 = (Graphics2D) g.create();
                try {
                    g2.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
                    boolean hasWallpaper = AreaWallpaperRenderer.forArea(AreaType.TERMINAL).hasWallpaper();
                    Color bg = hasWallpaper
                            ? (ThemeUtils.isDark() ? new Color(16, 18, 24, 185) : new Color(255, 255, 255, 210))
                            : ThemeUtils.getCardBackgroundColor();
                    Color border = hasWallpaper
                            ? ThemeUtils.getGlassBorderColor()
                            : (ThemeUtils.isDark() ? new Color(0x4E, 0x51, 0x57) : new Color(0xD0, 0xD4, 0xDC));
                    g2.setColor(bg);
                    g2.fillRoundRect(0, 0, getWidth(), getHeight(), 8, 8);
                    g2.setColor(border);
                    g2.drawRoundRect(0, 0, getWidth() - 1, getHeight() - 1, 8, 8);
                } finally {
                    g2.dispose();
                }
            }
        };
        this.searchOverlay.setName("searchOverlay");
        this.searchOverlay.setOpaque(false);
        this.searchOverlay.setBorder(BorderFactory.createEmptyBorder(0, 10, 0, 6));
        this.searchOverlay.setVisible(false);

        // 终端内容分层容器
        this.terminalContentArea = new JLayeredPane() {
            @Override
            public void doLayout() {
                int w = getWidth();
                int h = getHeight();
                int headerH = ThemeUtils.getHeaderHeight();
                terminalTabbedPane.setBounds(0, 0, w, h);
                if (searchOverlay != null && searchOverlay.isVisible()) {
                    Dimension pref = searchOverlay.getPreferredSize();
                    int sw = Math.clamp(pref.width, 340, Math.max(340, w - 32));
                    int sh = 32;
                    searchOverlay.setBounds(w - sw - 16, headerH + 8, sw, sh);
                }
            }
        };
        this.terminalContentArea.setOpaque(false);
        this.terminalAreaView = new RoundedCardPanel(new BorderLayout()) {
            @Override
            protected void paintComponent(Graphics g) {
                Graphics2D g2 = (Graphics2D) g.create();
                try {
                    int w = getWidth();
                    int h = getHeight();
                    int arc = getArc();
                    boolean isDark = ThemeUtils.isDark();
                    // 1. 绘制标准圆角卡片基底与立体微投影
                    ThemeUtils.paintFloatingCard(g2, w, h, arc, isDark);
                    // 2. 若配置了壁纸，统一向上覆盖标签栏、向右覆盖滚动条、向下覆盖命令行区域
                    if (AreaWallpaperRenderer.forArea(AreaType.TERMINAL).hasWallpaper()) {
                        AreaWallpaperRenderer.forArea(AreaType.TERMINAL).paintWallpaper(g2, w, h, arc, isDark);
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
        };
        this.customTabScrollPane = new JScrollPane();
        this.customTabScrollPane.setOpaque(false);
        this.customTabScrollPane.getViewport().setOpaque(false);
        this.customTabContainer = new JPanel();
        this.customTabContainer.setOpaque(false);
        this.terminalBottomBar = new JPanel(new BorderLayout()) {
            @Override
            protected void paintComponent(Graphics g) {
                super.paintComponent(g);
                Graphics2D g2 = (Graphics2D) g.create();
                try {
                    g2.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
                    Color sepColor = ThemeUtils.getHeaderSeparatorColor();
                    if (AreaWallpaperRenderer.forArea(AreaType.TERMINAL).hasWallpaper()) {
                        // 壁纸模式下向下包含命令行区域，微弱半透明磨砂质感
                        Color cardBg = ThemeUtils.getCardBackgroundColor();
                        g2.setColor(new Color(cardBg.getRed(), cardBg.getGreen(), cardBg.getBlue(), 35));
                        g2.fillRect(0, 0, getWidth(), getHeight());
                        sepColor = new Color(sepColor.getRed(), sepColor.getGreen(), sepColor.getBlue(), 100);
                    }
                    g2.setColor(sepColor);
                    g2.drawLine(0, 0, getWidth(), 0);
                } finally {
                    g2.dispose();
                }
            }
        };
        this.terminalBottomBar.setOpaque(false);
        this.centerCardPanel = new JPanel(new CardLayout());
        this.centerCardPanel.setOpaque(false);
        this.commandInputField = new JTextField();
        this.broadcastBtn = new JButton();
        this.historyBtn = new JButton();
        this.optionsBtn = new JButton();
        this.connectionStatusBtn = new JButton();
        this.searchBtn = new JButton();
        this.tiledTerminalPanel = new TiledTerminalPanel();
        this.tiledBottomBarCard = new RoundedCardPanel(new BorderLayout()) {
            @Override
            protected void paintComponent(Graphics g) {
                if (!AreaWallpaperRenderer.forArea(AreaType.TERMINAL).hasWallpaper()) {
                    super.paintComponent(g);
                }
            }
        };
        this.tiledBottomBarCard.setArc(10);
        this.tiledBottomBarCard.setOpaque(false);
        this.tiledBottomBarCard.setMinimumSize(new Dimension(0, 0));
        this.tiledViewContainer = new RoundedCardPanel(new BorderLayout(0, 4)) {
            @Override
            protected void paintComponent(Graphics g) {
                Graphics2D g2 = (Graphics2D) g.create();
                try {
                    int w = getWidth();
                    int h = getHeight();
                    int arc = getArc();
                    boolean isDark = ThemeUtils.isDark();
                    // 1. 绘制标准圆角卡片基底与立体微投影
                    ThemeUtils.paintFloatingCard(g2, w, h, arc, isDark);
                    // 2. 若配置了壁纸，统一向上覆盖标签栏、向右覆盖滚动条、向下覆盖命令行区域及所有平铺终端卡片
                    if (AreaWallpaperRenderer.forArea(AreaType.TERMINAL).hasWallpaper()) {
                        AreaWallpaperRenderer.forArea(AreaType.TERMINAL).paintWallpaper(g2, w, h, arc, isDark);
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
        };
        this.tiledViewContainer.setArc(10);
        this.tiledViewContainer.setOpaque(false);
        this.tiledViewContainer.setMinimumSize(new Dimension(0, 0));
        this.tiledViewContainer.add(this.tiledTerminalPanel, BorderLayout.CENTER);
        this.tiledViewContainer.add(this.tiledBottomBarCard, BorderLayout.SOUTH);
        this.sessionManager = new TerminalSessionManager(model, terminalTabbedPane, mainWindow);
        this.searchField = new JTextField();
        this.searchResultLabel = new JLabel();
        this.searchMatchCaseBtn = new JToggleButton();
        this.searchPrevBtn = new JButton();
        this.searchNextBtn = new JButton();
        this.searchCloseBtn = new JButton();
        this.historyListView = new JList<>();
        this.clearHistoryBtn = new JButton();
        this.historySearchField = new JTextField();
        this.folderTabbedPane = new JTabbedPane(JTabbedPane.LEFT);
        initializeComponents();
        initializeLayout();
        initializeEventHandlers();
        subscribeEvents();
        connectionStatusTimer.start();
        // 初始显示欢迎视图
        showWelcomeView();
    }

    private void initializeComponents() {
        // 终端标签页设置
        terminalTabbedPane.setTabLayoutPolicy(JTabbedPane.SCROLL_TAB_LAYOUT);
        terminalTabbedPane.addChangeListener(e -> onTabSelectionChanged());
        terminalTabbedPane.putClientProperty("JTabbedPane.showHiddenTabs", false);
        terminalTabbedPane.putClientProperty(FlatClientProperties.TABBED_PANE_TAB_AREA_INSETS, new Insets(0, 0, 0, 8));
        installTabStripDoubleClickSupport();
        // 文件夹标签栏设置
        folderTabbedPane.setTabLayoutPolicy(JTabbedPane.SCROLL_TAB_LAYOUT);
        folderTabbedPane.addChangeListener(e -> onFolderTabSelectionChanged());
        // 底部命令栏
        commandInputField.putClientProperty("JTextField.placeholderText", I18nUtils.getString(I18nKeys.INDEX_BOTTOMBAR_PLACEHOLDER));
        commandInputField.setFont(FontUtils.getUIFont(Font.PLAIN, 12.5f));

        broadcastBtn.putClientProperty("JButton.buttonType", "toolBarButton");
        broadcastBtn.putClientProperty("JComponent.focusWidth", 0);
        broadcastBtn.putClientProperty("Component.focusWidth", 0);
        broadcastBtn.setFocusable(false);
        broadcastBtn.setFocusPainted(false);
        broadcastBtn.setHorizontalTextPosition(SwingConstants.LEFT);
        broadcastBtn.setIconTextGap(4);
        broadcastBtn.setCursor(Cursor.getPredefinedCursor(Cursor.HAND_CURSOR));
        broadcastBtn.setFont(FontUtils.getUIFont(Font.PLAIN, 12.5f));
        updateBroadcastButtonAppearance();

        historyBtn.setText(I18nUtils.getString(I18nKeys.INDEX_BOTTOMBAR_HISTORY));
        historyBtn.putClientProperty("JButton.buttonType", "toolBarButton");
        historyBtn.putClientProperty("JComponent.focusWidth", 0);
        historyBtn.putClientProperty("Component.focusWidth", 0);
        historyBtn.setFocusable(false);
        historyBtn.setFocusPainted(false);
        historyBtn.setFont(FontUtils.getUIFont(Font.PLAIN, 12.5f));

        optionsBtn.setText(I18nUtils.getString(I18nKeys.INDEX_BOTTOMBAR_OPTIONS));
        optionsBtn.putClientProperty("JButton.buttonType", "toolBarButton");
        optionsBtn.putClientProperty("JComponent.focusWidth", 0);
        optionsBtn.putClientProperty("Component.focusWidth", 0);
        optionsBtn.setFocusable(false);
        optionsBtn.setFocusPainted(false);
        optionsBtn.setFont(FontUtils.getUIFont(Font.PLAIN, 12.5f));

        connectionStatusBtn.setIcon(AppIcons.FLASH.get(AppIcons.SIZE_MEDIUM, STATUS_DISCONNECTED_RED));
        connectionStatusBtn.putClientProperty("JButton.buttonType", "toolBarButton");
        connectionStatusBtn.putClientProperty("JComponent.focusWidth", 0);
        connectionStatusBtn.putClientProperty("Component.focusWidth", 0);
        connectionStatusBtn.setFocusable(false);
        connectionStatusBtn.setFocusPainted(false);
        connectionStatusBtn.setToolTipText(I18nUtils.getString(I18nKeys.INDEX_BOTTOMBAR_RECONNECT));
        updateConnectionStatus();

        searchBtn.setIcon(AppIcons.SEARCH.get(AppIcons.SIZE_MEDIUM));
        searchBtn.putClientProperty("JButton.buttonType", "toolBarButton");
        searchBtn.putClientProperty("JComponent.focusWidth", 0);
        searchBtn.putClientProperty("Component.focusWidth", 0);
        searchBtn.setFocusable(false);
        searchBtn.setFocusPainted(false);
        searchBtn.setToolTipText(I18nUtils.getString(I18nKeys.INDEX_SEARCH_PLACEHOLDER));

        // 平铺容器交互回调绑定
        tiledTerminalPanel.setCallbacks(
                tab -> {
                    if (!isTiledMode() || tab == null) {
                        return;
                    }
                    int idx = -1;
                    if (tab.getTabComponent() != null) {
                        idx = terminalTabbedPane.indexOfTabComponent(tab.getTabComponent());
                    }
                    if (idx < 0) {
                        idx = getCurrentFolderTabs().indexOf(tab);
                    }
                    if (idx >= 0 && idx < terminalTabbedPane.getTabCount()) {
                        if (terminalTabbedPane.getSelectedIndex() != idx) {
                            terminalTabbedPane.setSelectedIndex(idx);
                        } else {
                            tiledTerminalPanel.selectTab(tab);
                            EventBusManager.post(new TerminalTabSwitchedEvent(tab.getId()));
                        }
                    }
                    updateConnectionStatus();
                },
                tab -> sessionManager.closeTab(tab),
                tab -> sessionManager.reconnectTab(tab)
        );
        tiledTerminalPanel.setTabOrderChangeCallback(sessionManager::reorderTabsInCurrentFolder);

        // 搜索覆盖层组件
        searchField.putClientProperty("JTextField.placeholderText", I18nUtils.getString(I18nKeys.INDEX_SEARCH_PLACEHOLDER));
        searchField.setBorder(null);
        searchField.setOpaque(false);
        searchField.setFont(FontUtils.getUIFont(Font.PLAIN, 12.5f));
        searchField.setPreferredSize(new Dimension(140, 26));

        searchResultLabel.setText("0/0");
        searchResultLabel.setFont(FontUtils.getUIFont(Font.PLAIN, 11.5f));
        searchResultLabel.setForeground(UIManager.getColor("Label.disabledForeground"));
        searchResultLabel.setHorizontalAlignment(SwingConstants.CENTER);
        searchResultLabel.setVerticalAlignment(SwingConstants.CENTER);

        searchMatchCaseBtn.setIcon(AppIcons.CASE.get(AppIcons.SIZE_TINY));
        searchMatchCaseBtn.setText("");
        searchMatchCaseBtn.putClientProperty("JButton.buttonType", "toolBarButton");
        searchMatchCaseBtn.putClientProperty("JComponent.focusWidth", 0);
        searchMatchCaseBtn.putClientProperty("Component.focusWidth", 0);
        searchMatchCaseBtn.setToolTipText(I18nUtils.getString(I18nKeys.INDEX_SEARCH_MATCHCASE));
        searchMatchCaseBtn.setPreferredSize(new Dimension(24, 24));
        searchMatchCaseBtn.setMinimumSize(new Dimension(24, 24));
        searchMatchCaseBtn.setMaximumSize(new Dimension(24, 24));
        searchMatchCaseBtn.setMargin(new Insets(0, 0, 0, 0));
        searchMatchCaseBtn.setFocusable(false);
        searchMatchCaseBtn.setFocusPainted(false);

        searchPrevBtn.setIcon(AppIcons.ARROW_UP.get(AppIcons.SIZE_TINY));
        searchPrevBtn.putClientProperty("JButton.buttonType", "toolBarButton");
        searchPrevBtn.putClientProperty("JComponent.focusWidth", 0);
        searchPrevBtn.putClientProperty("Component.focusWidth", 0);
        searchPrevBtn.setToolTipText(I18nUtils.getString(I18nKeys.INDEX_SEARCH_PREV));
        searchPrevBtn.setPreferredSize(new Dimension(24, 24));
        searchPrevBtn.setMinimumSize(new Dimension(24, 24));
        searchPrevBtn.setMaximumSize(new Dimension(24, 24));
        searchPrevBtn.setMargin(new Insets(0, 0, 0, 0));
        searchPrevBtn.setFocusable(false);
        searchPrevBtn.setFocusPainted(false);

        searchNextBtn.setIcon(AppIcons.ARROW_DOWN.get(AppIcons.SIZE_TINY));
        searchNextBtn.putClientProperty("JButton.buttonType", "toolBarButton");
        searchNextBtn.putClientProperty("JComponent.focusWidth", 0);
        searchNextBtn.putClientProperty("Component.focusWidth", 0);
        searchNextBtn.setToolTipText(I18nUtils.getString(I18nKeys.INDEX_SEARCH_NEXT));
        searchNextBtn.setPreferredSize(new Dimension(24, 24));
        searchNextBtn.setMinimumSize(new Dimension(24, 24));
        searchNextBtn.setMaximumSize(new Dimension(24, 24));
        searchNextBtn.setMargin(new Insets(0, 0, 0, 0));
        searchNextBtn.setFocusable(false);
        searchNextBtn.setFocusPainted(false);

        searchCloseBtn.setIcon(AppIcons.CLOSE_ROUNDED.get(AppIcons.SIZE_TINY));
        searchCloseBtn.putClientProperty("JButton.buttonType", "toolBarButton");
        searchCloseBtn.putClientProperty("JComponent.focusWidth", 0);
        searchCloseBtn.putClientProperty("Component.focusWidth", 0);
        searchCloseBtn.setToolTipText(I18nUtils.getString(I18nKeys.INDEX_SEARCH_CLOSE));
        searchCloseBtn.setPreferredSize(new Dimension(24, 24));
        searchCloseBtn.setMinimumSize(new Dimension(24, 24));
        searchCloseBtn.setMaximumSize(new Dimension(24, 24));
        searchCloseBtn.setMargin(new Insets(0, 0, 0, 0));
        searchCloseBtn.setFocusable(false);
        searchCloseBtn.setFocusPainted(false);

        // 历史组件初始化
        historyListView.setModel(new DefaultListModel<>());
        historyListView.setCellRenderer(new HistoryListCellRenderer());
        clearHistoryBtn.setText(I18nUtils.getString(I18nKeys.INDEX_HISTORY_CLEAR));
        historySearchField.putClientProperty(FlatClientProperties.PLACEHOLDER_TEXT, I18nUtils.getString(I18nKeys.INDEX_HISTORY_SEARCH));
        // 默认文件夹
        addDefaultFolder();
    }

    private void initializeLayout() {
        // 终端内容区域 (分层面板)
        terminalContentArea.add(terminalTabbedPane, JLayeredPane.DEFAULT_LAYER);
        terminalContentArea.add(searchOverlay, JLayeredPane.POPUP_LAYER);

        // 搜索覆盖层内部布局（使用 GridBagLayout 确保右侧 4 个元素严格垂直居中对齐）
        JPanel searchControls = new JPanel(new GridBagLayout());
        searchControls.setOpaque(false);
        GridBagConstraints gbc = new GridBagConstraints();
        gbc.gridy = 0;
        gbc.anchor = GridBagConstraints.CENTER;
        gbc.fill = GridBagConstraints.NONE;

        gbc.gridx = 0;
        gbc.insets = new Insets(0, 4, 0, 4);
        searchControls.add(searchResultLabel, gbc);

        gbc.gridx = 1;
        gbc.insets = new Insets(0, 2, 0, 2);
        searchControls.add(searchMatchCaseBtn, gbc);

        gbc.gridx = 2;
        searchControls.add(searchPrevBtn, gbc);

        gbc.gridx = 3;
        searchControls.add(searchNextBtn, gbc);

        gbc.gridx = 4;
        gbc.insets = new Insets(0, 2, 0, 4);
        searchControls.add(searchCloseBtn, gbc);

        searchOverlay.add(searchField, BorderLayout.CENTER);
        searchOverlay.add(searchControls, BorderLayout.EAST);

        // 单会话终端区域视图（整张独立圆角卡片：包含单会话标签页容器与底栏）
        terminalAreaView.add(terminalContentArea, BorderLayout.CENTER);
        terminalAreaView.add(terminalBottomBar, BorderLayout.SOUTH);

        // 底部栏布局 (参考图一)
        JPanel bottomBarLeft = new JPanel(new BorderLayout());
        bottomBarLeft.setOpaque(false);
        bottomBarLeft.add(commandInputField, BorderLayout.CENTER);

        JPanel bottomBarRight = new JPanel(new FlowLayout(FlowLayout.RIGHT, 6, 0));
        bottomBarRight.setOpaque(false);
        bottomBarRight.add(broadcastBtn);
        bottomBarRight.add(historyBtn);
        bottomBarRight.add(optionsBtn);
        bottomBarRight.add(connectionStatusBtn);
        bottomBarRight.add(searchBtn);

        terminalBottomBar.add(bottomBarLeft, BorderLayout.CENTER);
        terminalBottomBar.add(bottomBarRight, BorderLayout.EAST);
        terminalBottomBar.setBorder(BorderFactory.createEmptyBorder(6, 12, 6, 12));

        // 中心卡片区域布局 (欢迎页 vs 单会话整卡片 vs 平铺多独立卡片容器)
        centerCardPanel.setMinimumSize(new Dimension(0, 0));
        centerCardPanel.add(welcomeView, "welcome");
        centerCardPanel.add(terminalAreaView, "terminal");
        centerCardPanel.add(tiledViewContainer, "tiled");
        terminalAreaView.setMinimumSize(new Dimension(0, 0));
        // 根面板布局
        rootPanel.setLayout(new BorderLayout());
        rootPanel.setMinimumSize(new Dimension(0, 0));
        rootPanel.add(centerCardPanel, BorderLayout.CENTER);
    }

    private JPanel createWelcomeView() {
        JPanel panel = new RoundedCardPanel(null) {
            @Override
            public void doLayout() {
                super.doLayout();
                int width = getWidth();
                int height = getHeight();
                if (getComponentCount() == 2) {
                    Component desc = getComponent(0);
                    Component btn = getComponent(1);
                    Dimension dPref = desc.getPreferredSize();
                    Dimension bPref = btn.getPreferredSize();
                    int totalHeight = dPref.height + 30 + bPref.height;
                    int startY = Math.max(0, (height - totalHeight) / 2);
                    desc.setBounds((width - dPref.width) / 2, startY, dPref.width, dPref.height);
                    btn.setBounds((width - bPref.width) / 2, startY + dPref.height + 30, bPref.width, bPref.height);
                }
            }

            @Override
            protected void paintComponent(Graphics g) {
                Graphics2D g2 = (Graphics2D) g.create();
                try {
                    int w = getWidth();
                    int h = getHeight();
                    int arc = getArc();
                    boolean isDark = ThemeUtils.isDark();
                    // 1. 绘制标准圆角卡片基底与立体微投影
                    ThemeUtils.paintFloatingCard(g2, w, h, arc, isDark);
                    // 2. 默认欢迎页与终端共用同一个区域背景：配置壁纸后统一呈现全景壁纸
                    if (AreaWallpaperRenderer.forArea(AreaType.TERMINAL).hasWallpaper()) {
                        AreaWallpaperRenderer.forArea(AreaType.TERMINAL).paintWallpaper(g2, w, h, arc, isDark);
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
        };
        JLabel descLabel = new JLabel(I18nUtils.getString(I18nKeys.INDEX_WELCOME_DESC)) {
            @Override
            public Color getForeground() {
                if (AreaWallpaperRenderer.forArea(AreaType.TERMINAL).hasWallpaper()) {
                    return ThemeUtils.isDark() ? new Color(225, 228, 234) : new Color(30, 36, 45);
                }
                return super.getForeground();
            }
        };
        descLabel.setFont(descLabel.getFont().deriveFont(14f));
        descLabel.setForeground(UIManager.getColor("Label.disabledForeground"));
        descLabel.setHorizontalAlignment(SwingConstants.CENTER);
        JButton newSessionBtn = new JButton(I18nUtils.getString(I18nKeys.INDEX_DIALOG_TITLE)) {
            @Override
            protected void paintComponent(Graphics g) {
                Graphics2D g2 = (Graphics2D) g.create();
                try {
                    g2.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
                    int w = getWidth();
                    int h = getHeight();
                    int arc = 8;
                    boolean isDark = ThemeUtils.isDark();
                    ButtonModel model = getModel();
                    boolean hovered = model.isRollover();
                    boolean pressed = model.isPressed();

                    // 对标右侧通知面板卡片的浅色半透明背景
                    Color bg;
                    Color border;
                    if (isDark) {
                        if (pressed) {
                            bg = new Color(255, 255, 255, 18);
                            border = new Color(255, 255, 255, 35);
                        } else if (hovered) {
                            bg = new Color(255, 255, 255, 36);
                            border = new Color(255, 255, 255, 52);
                        } else {
                            bg = new Color(255, 255, 255, 20);
                            border = new Color(255, 255, 255, 30);
                        }
                    } else {
                        if (pressed) {
                            bg = new Color(0, 0, 0, 20);
                            border = new Color(0, 0, 0, 32);
                        } else if (hovered) {
                            bg = new Color(0, 0, 0, 16);
                            border = new Color(0, 0, 0, 26);
                        } else {
                            bg = new Color(0, 0, 0, 10);
                            border = new Color(0, 0, 0, 20);
                        }
                    }
                    g2.setColor(bg);
                    g2.fill(new RoundRectangle2D.Float(0, 0, w, h, arc, arc));
                    g2.setColor(border);
                    g2.draw(new RoundRectangle2D.Float(0.5f, 0.5f, w - 1f, h - 1f, arc, arc));
                } finally {
                    g2.dispose();
                }
                super.paintComponent(g);
            }

            @Override
            public Color getForeground() {
                return ThemeUtils.isDark() ? new Color(240, 245, 250) : new Color(30, 36, 45);
            }
        };
        newSessionBtn.setOpaque(false);
        newSessionBtn.setContentAreaFilled(false);
        newSessionBtn.setBorderPainted(false);
        newSessionBtn.setFocusPainted(false);
        newSessionBtn.setRolloverEnabled(true);
        newSessionBtn.setFont(FontUtils.getUIFont(Font.BOLD, 13f));
        newSessionBtn.setIcon(AppIcons.ADD_ROUNDED.get(AppIcons.SIZE_MEDIUM));
        newSessionBtn.setIconTextGap(8);
        newSessionBtn.setCursor(Cursor.getPredefinedCursor(Cursor.HAND_CURSOR));
        newSessionBtn.setPreferredSize(new Dimension(200, 40));
        newSessionBtn.addActionListener(e -> showNewSessionDialog());
        newSessionBtn.addMouseListener(new MouseAdapter() {
            @Override
            public void mouseEntered(MouseEvent e) {
                newSessionBtn.repaint();
            }

            @Override
            public void mouseExited(MouseEvent e) {
                newSessionBtn.repaint();
            }
        });
        panel.add(descLabel);
        panel.add(newSessionBtn);
        return panel;
    }

    private void addDefaultFolder() {
        String defaultFolder = AppConstants.DEFAULT_FOLDER;
        JPanel folderPanel = createFolderPanel(defaultFolder);
        folderTabbedPane.addTab(I18nUtils.getString(I18nKeys.INDEX_FOLDER_DEFAULT), folderPanel);
        // 历史冗余引用已清理：会话列表统一由 ExplorerPanel 管理
    }

    private JPanel createFolderPanel(String folderName) {
        JPanel panel = new JPanel(new BorderLayout());
        panel.setName(folderName);
        JLabel folderLabel = new JLabel("  " + folderName);
        folderLabel.setBorder(BorderFactory.createEmptyBorder(8, 8, 8, 8));
        panel.add(folderLabel, BorderLayout.NORTH);
        DefaultListModel<String> listModel = new DefaultListModel<>();
        JList<String> sessionList = new JList<>(listModel);
        sessionList.setCellRenderer(new SessionListCellRenderer());
        sessionList.addMouseListener(new MouseAdapter() {
            @Override
            public void mouseClicked(MouseEvent e) {
                if (e.getClickCount() == 2) {
                    int index = sessionList.locationToIndex(e.getPoint());
                    if (index >= 0) {
                        String sessionName = sessionList.getModel().getElementAt(index);
                        // 双击打开会话
                        openSessionByName(sessionName);
                    }
                }
            }
        });
        panel.add(new JScrollPane(sessionList), BorderLayout.CENTER);
        // 底部按钮
        JPanel buttonPanel = new JPanel(new FlowLayout(FlowLayout.LEFT));
        JButton welcomeAddBtn = new JButton();
        welcomeAddBtn.setIcon(AppIcons.ADD_ROUNDED.get(AppIcons.SIZE_MEDIUM));
        buttonPanel.add(welcomeAddBtn);
        JButton welcomeSearchBtn = new JButton();
        welcomeSearchBtn.setIcon(AppIcons.SEARCH.get(AppIcons.SIZE_MEDIUM));
        buttonPanel.add(welcomeSearchBtn);
        JButton welcomeSettingsBtn = new JButton();
        welcomeSettingsBtn.setIcon(AppIcons.SETTING.get(AppIcons.SIZE_MEDIUM));
        buttonPanel.add(welcomeSettingsBtn);
        panel.add(buttonPanel, BorderLayout.SOUTH);
        return panel;
    }

    private void initializeEventHandlers() {
        // 命令输入框回车发送
        commandInputField.addActionListener(e -> sendCurrentCommand());
        // 闪电按钮（SSH 连接状态指示与快速重连）
        connectionStatusBtn.addActionListener(e -> reconnectCurrentSession());

        // 键盘上下键切换历史
        commandInputField.addKeyListener(new KeyAdapter() {
            @Override
            public void keyTyped(KeyEvent e) {
                if (e.getKeyChar() != KeyEvent.VK_ENTER && e.getKeyChar() != KeyEvent.VK_ESCAPE) {
                    historyNavIndex = -1;
                }
            }

            @Override
            public void keyPressed(KeyEvent e) {
                List<String> history = historyRepository != null ? historyRepository.loadHistory() : List.of();
                if (e.getKeyCode() == KeyEvent.VK_UP) {
                    if (!history.isEmpty()) {
                        if (historyNavIndex == -1) {
                            commandDraft = commandInputField.getText();
                        }
                        if (historyNavIndex < history.size() - 1) {
                            historyNavIndex++;
                            commandInputField.setText(history.get(historyNavIndex));
                        }
                        e.consume();
                    }
                } else if (e.getKeyCode() == KeyEvent.VK_DOWN) {
                    if (!history.isEmpty() && historyNavIndex >= 0) {
                        if (historyNavIndex > 0) {
                            historyNavIndex--;
                            commandInputField.setText(history.get(historyNavIndex));
                        } else if (historyNavIndex == 0) {
                            historyNavIndex = -1;
                            commandInputField.setText(commandDraft != null ? commandDraft : "");
                        }
                        e.consume();
                    }
                }
            }
        });
        // 用户活动探活监听（全局键盘快捷键统一由 ShortcutManager 集中路由与窗口隔离调度）
        if (!GraphicsEnvironment.isHeadless()) {
            Toolkit.getDefaultToolkit().addAWTEventListener(
                    this::onUserActivity, AWTEvent.MOUSE_EVENT_MASK | AWTEvent.KEY_EVENT_MASK);
        }

        // 广播按钮：弹出三级广播目标菜单（当前会话 / 全部会话 / 指定项目多选）
        broadcastBtn.addActionListener(e -> showBroadcastTargetMenu());
        // 历史按钮
        historyBtn.addActionListener(e -> toggleHistoryOverlay());
        // 搜索按钮
        searchBtn.addActionListener(e -> toggleSearchOverlay());
        // 选项按钮
        optionsBtn.addActionListener(e -> showTerminalOptions());
        // 搜索关闭
        searchCloseBtn.addActionListener(e -> hideSearchOverlay());
        // 区分大小写切换
        searchMatchCaseBtn.addActionListener(e -> performSearch());
        // 搜索输入变化
        searchField.getDocument().addDocumentListener(new DocumentListener() {
            @Override
            public void insertUpdate(DocumentEvent e) {
                performSearch();
            }

            @Override
            public void removeUpdate(DocumentEvent e) {
                performSearch();
            }

            @Override
            public void changedUpdate(DocumentEvent e) {
                performSearch();
            }
        });
        // 搜索框回车与上下方向键导航
        searchField.addKeyListener(new KeyAdapter() {
            @Override
            public void keyPressed(KeyEvent e) {
                if (e.getKeyCode() == KeyEvent.VK_ENTER) {
                    if (e.isShiftDown()) {
                        navigateSearch(-1);
                    } else {
                        navigateSearch(1);
                    }
                    e.consume();
                } else if (e.getKeyCode() == KeyEvent.VK_DOWN) {
                    navigateSearch(1);
                    e.consume();
                } else if (e.getKeyCode() == KeyEvent.VK_UP) {
                    navigateSearch(-1);
                    e.consume();
                } else if (e.getKeyCode() == KeyEvent.VK_ESCAPE) {
                    hideSearchOverlay();
                    e.consume();
                }
            }
        });
        // 搜索上下匹配项导航按钮
        searchPrevBtn.addActionListener(e -> navigateSearch(-1));
        searchNextBtn.addActionListener(e -> navigateSearch(1));

        // 历史清除
        clearHistoryBtn.addActionListener(e -> clearHistory());
        // 历史搜索过滤
        historySearchField.getDocument().addDocumentListener(new DocumentListener() {
            @Override
            public void insertUpdate(DocumentEvent e) {
                filterHistory();
            }

            @Override
            public void removeUpdate(DocumentEvent e) {
                filterHistory();
            }

            @Override
            public void changedUpdate(DocumentEvent e) {
                filterHistory();
            }
        });
        // 历史搜索框按键联动（上下键选择、Enter 执行、Shift+Enter 填入、Esc 关闭）
        historySearchField.addKeyListener(new KeyAdapter() {
            @Override
            public void keyPressed(KeyEvent e) {
                if (e.getKeyCode() == KeyEvent.VK_UP) {
                    int idx = historyListView.getSelectedIndex();
                    if (idx > 0) {
                        historyListView.setSelectedIndex(idx - 1);
                        historyListView.ensureIndexIsVisible(idx - 1);
                    }
                    e.consume();
                } else if (e.getKeyCode() == KeyEvent.VK_DOWN) {
                    int idx = historyListView.getSelectedIndex();
                    if (idx < historyListView.getModel().getSize() - 1) {
                        historyListView.setSelectedIndex(idx + 1);
                        historyListView.ensureIndexIsVisible(idx + 1);
                    }
                    e.consume();
                } else if (e.getKeyCode() == KeyEvent.VK_ENTER) {
                    String selected = historyListView.getSelectedValue();
                    if (selected == null && historyListView.getModel().getSize() > 0) {
                        selected = historyListView.getModel().getElementAt(0);
                    }
                    if (selected != null) {
                        if (e.isShiftDown()) {
                            fillCommandToInput(selected);
                        } else {
                            executeHistoryCommand(selected);
                        }
                        if (historyPopup != null) {
                            historyPopup.setVisible(false);
                        }
                    }
                    e.consume();
                } else if (e.getKeyCode() == KeyEvent.VK_ESCAPE) {
                    if (historyPopup != null) {
                        historyPopup.setVisible(false);
                    }
                    e.consume();
                }
            }
        });
        // 历史列表交互（双击执行、右键菜单）
        historyListView.addMouseListener(new MouseAdapter() {
            @Override
            public void mouseClicked(MouseEvent e) {
                if (e.getClickCount() == 2 && SwingUtilities.isLeftMouseButton(e)) {
                    String selected = historyListView.getSelectedValue();
                    if (selected != null) {
                        executeHistoryCommand(selected);
                        if (historyPopup != null) {
                            historyPopup.setVisible(false);
                        }
                    }
                } else if (SwingUtilities.isRightMouseButton(e)) {
                    int row = historyListView.locationToIndex(e.getPoint());
                    if (row >= 0) {
                        historyListView.setSelectedIndex(row);
                        showHistoryContextMenu(historyListView, e.getX(), e.getY());
                    }
                }
            }
        });
        // 历史列表回车执行与 Esc 关闭
        historyListView.addKeyListener(new KeyAdapter() {
            @Override
            public void keyPressed(KeyEvent e) {
                if (e.getKeyCode() == KeyEvent.VK_ENTER) {
                    String selected = historyListView.getSelectedValue();
                    if (selected != null) {
                        if (e.isShiftDown()) {
                            fillCommandToInput(selected);
                        } else {
                            executeHistoryCommand(selected);
                        }
                        if (historyPopup != null) {
                            historyPopup.setVisible(false);
                        }
                    }
                    e.consume();
                } else if (e.getKeyCode() == KeyEvent.VK_ESCAPE) {
                    if (historyPopup != null) {
                        historyPopup.setVisible(false);
                    }
                    e.consume();
                }
            }
        });
        // 快捷键绑定
        setupKeyBindings();
    }

    private void onUserActivity(AWTEvent event) {
        boolean isActivity = (event instanceof MouseEvent mouseEvent && mouseEvent.getID() == MouseEvent.MOUSE_PRESSED)
                || (event instanceof KeyEvent keyEvent && keyEvent.getID() == KeyEvent.KEY_PRESSED);
        if (isActivity) {
            requestConnectionProbe();
        }
    }

    private void requestConnectionProbe() {
        if (connectionProbeRunning.get() || AppExecutors.isShuttingDown()) {
            return;
        }
        SwingTerminalPanel currentPanel = sessionManager.getCurrentTerminalPanel();
        if (!(currentPanel != null && currentPanel.getTerminalConnection() instanceof SshConnection connection)
                || !connection.getStateMachine().isConnected()) {
            return;
        }
        long currentTime = System.currentTimeMillis();
        long lastRequestTime = lastConnectionProbeRequest.get();
        if (lastRequestTime > 0 && currentTime - lastRequestTime < 1_000) {
            return;
        }
        if (!connectionProbeRunning.compareAndSet(false, true)) {
            return;
        }
        lastConnectionProbeRequest.set(currentTime);
        try {
            AppExecutors.io().execute(() -> {
                try {
                    connection.probe();
                } finally {
                    connectionProbeRunning.set(false);
                }
            });
        } catch (RuntimeException e) {
            connectionProbeRunning.set(false);
            if (!AppExecutors.isShuttingDown()) {
                log.warn("Failed to schedule SSH connection probe", e);
            }
        }
    }

    private void setupKeyBindings() {
        // Ctrl+F / Cmd+F 打开搜索
        int shortcutMask = ShortcutManager.getMenuShortcutMask();
        KeyStroke ctrlF = KeyStroke.getKeyStroke(KeyEvent.VK_F, shortcutMask);
        commandInputField.getInputMap(JComponent.WHEN_FOCUSED).put(ctrlF, "openSearch");
        commandInputField.getActionMap().put("openSearch", new AbstractAction() {
            @Override
            public void actionPerformed(ActionEvent e) {
                toggleSearchOverlay();
            }
        });
        // ESC 关闭覆盖层并归还终端焦点
        KeyStroke esc = KeyStroke.getKeyStroke(KeyEvent.VK_ESCAPE, 0);
        for (JComponent comp : new JComponent[]{commandInputField, searchField, historySearchField}) {
            comp.getInputMap(JComponent.WHEN_FOCUSED).put(esc, "closeOverlay");
            comp.getActionMap().put("closeOverlay", new AbstractAction() {
                @Override
                public void actionPerformed(ActionEvent e) {
                    boolean fromCommandBar = (e.getSource() == commandInputField) || commandInputField.isFocusOwner();
                    hideSearchOverlay();
                    hideHistoryOverlay();
                    if (fromCommandBar) {
                        defocusQuickCommandBar();
                    }
                }
            });
        }
    }

    private void subscribeEvents() {
        EventBusManager.subscribeWeak(this, OpenSessionEvent.class, TerminalAreaController::onOpenSession);
        EventBusManager.subscribeWeak(this, ShowExplorerViewEvent.class, TerminalAreaController::onShowExplorerView);
        EventBusManager.subscribeWeak(this, MountSftpEvent.class, TerminalAreaController::onMountSftp);
        EventBusManager.subscribeWeak(this, OpenDetailedSystemInfoEvent.class, TerminalAreaController::onOpenDetailedSystemInfo);
        EventBusManager.subscribeWeak(this, CommandExecutedEvent.class, (self, event) -> {
            if (event != null && event.getCommand() != null) {
                SwingUtilities.invokeLater(() -> {
                    if (self.historyRepository != null) {
                        self.historyRepository.addHistory(event.getCommand());
                    }
                    if (self.historyPopup != null && self.historyPopup.isShowing()) {
                        self.filterHistory();
                    }
                });
            }
        });
        EventBusManager.subscribeWeak(this, SendCommandEvent.class, (self, event) -> {
            SwingUtilities.invokeLater(() -> {
                CommandExecutionContext ctx = self.executePipeline(event.getCommand(), event.getTarget());
                if (ctx == null) {
                    return;
                }
                if (ctx.getTarget() == SendCommandEvent.Target.ALL_SESSIONS) {
                    self.sessionManager.sendCommandToAll(ctx.getProcessedCommand());
                } else if (ctx.getTarget() == SendCommandEvent.Target.FOLDER_SESSIONS) {
                    self.sessionManager.sendCommandToFolders(ctx.getProcessedCommand(), event.getTargetFolders());
                } else {
                    self.sessionManager.sendCommandToCurrent(ctx.getProcessedCommand());
                }
                if (self.historyRepository != null) {
                    self.historyRepository.addHistory(ctx.getProcessedCommand());
                }
                if (self.historyPopup != null && self.historyPopup.isShowing()) {
                    self.filterHistory();
                }
            });
        });
        EventBusManager.subscribeWeak(this, FolderSwitchedEvent.class, TerminalAreaController::onFolderSwitched);
        EventBusManager.subscribeWeak(this, ConnectionStateChangedEvent.class, (self, event) -> self.updateConnectionStatus());
        EventBusManager.subscribeWeak(this, SshSessionStatusEvent.class, (self, event) -> self.updateConnectionStatus());
        EventBusManager.subscribeWeak(this, SessionSwitchedEvent.class, (self, event) -> self.updateConnectionStatus());
        EventBusManager.subscribeWeak(this, TerminalTabSwitchedEvent.class, (self, event) -> self.updateConnectionStatus());
        EventBusManager.subscribeWeak(this, AppConfigChangedEvent.class, (self, event) -> {
            SwingUtilities.invokeLater(() -> {
                if (event != null && event.getConfig() != null) {
                    self.clearAfterSend = event.getConfig().isClearAfterSend();
                }
                AreaWallpaperRenderer.forArea(AreaType.TERMINAL).reloadWallpaperConfig();
                DialogWallpaperSupport.syncAreaGlassStyle(self.terminalBottomBar, AreaType.TERMINAL);
                DialogWallpaperSupport.syncAreaGlassStyle(self.searchOverlay, AreaType.TERMINAL);
                self.terminalAreaView.repaint();
                self.terminalTabbedPane.repaint();
                self.terminalBottomBar.repaint();
                self.tiledViewContainer.repaint();
                self.tiledTerminalPanel.repaint();
                self.tiledBottomBarCard.repaint();
                if (self.tiledTerminalPanel != null) {
                    for (TerminalTileCard card : self.tiledTerminalPanel.getTileCards()) {
                        if (card != null) {
                            card.repaint();
                        }
                    }
                }
                if (self.welcomeView != null) {
                    self.welcomeView.repaint();
                }
            });
        });
        AreaWallpaperRenderer.forArea(AreaType.TERMINAL).addChangeListener(() -> {
            DialogWallpaperSupport.syncAreaGlassStyle(terminalBottomBar, AreaType.TERMINAL);
            DialogWallpaperSupport.syncAreaGlassStyle(searchOverlay, AreaType.TERMINAL);
            terminalAreaView.repaint();
            terminalTabbedPane.repaint();
            terminalBottomBar.repaint();
            tiledViewContainer.repaint();
            tiledTerminalPanel.repaint();
            tiledBottomBarCard.repaint();
            if (tiledTerminalPanel != null) {
                for (TerminalTileCard card : tiledTerminalPanel.getTileCards()) {
                    if (card != null) {
                        card.repaint();
                    }
                }
            }
            if (welcomeView != null) {
                welcomeView.repaint();
            }
        });
        DialogWallpaperSupport.syncAreaGlassStyle(terminalBottomBar, AreaType.TERMINAL);
        DialogWallpaperSupport.syncAreaGlassStyle(searchOverlay, AreaType.TERMINAL);
    }

    private void onFolderSwitched(FolderSwitchedEvent event) {
        String folderName = event.getFolderName();
        switchFolder(folderName);
        if (sessionManager != null) {
            sessionManager.pruneSelectedBroadcastFolders();
        }
        updateBroadcastButtonAppearance();
    }

    // --- 公共方法 ---
    public String getCurrentFolder() {
        return model != null ? model.getCurrentFolder() : currentFolder;
    }

    public void switchFolder(String folderName) {
        if (!folderName.equals(getCurrentFolder())) {
            this.currentFolder = folderName;
            if (model != null) {
                model.setCurrentFolder(folderName);
                model.openFolder(folderName);
            }
        }
    }

    /**
     * 同步关闭已被删除的项目分类：清理该分类下所有已打开的终端标签页，并从已打开项目列表中移除。
     */
    public void closeDeletedFolder(String deletedFolder) {
        if (deletedFolder == null || deletedFolder.isBlank()) {
            return;
        }
        if (sessionManager != null) {
            sessionManager.closeFolderTerminals(deletedFolder);
        }
        if (model != null) {
            model.closeFolder(deletedFolder);
        }
        if (sessionManager != null) {
            sessionManager.pruneSelectedBroadcastFolders();
        }
        updateBroadcastButtonAppearance();
    }

    /**
     * 同步重命名已打开的项目分类：就地更新已打开项目列表、终端标签页分组映射与会话所属分类。
     */
    public void renameOpenedFolder(String oldName, String newName) {
        if (oldName == null || newName == null || oldName.isBlank() || newName.isBlank() || oldName.equals(newName)) {
            return;
        }
        if (oldName.equals(this.currentFolder)) {
            this.currentFolder = newName;
        }
        if (model != null) {
            model.renameFolder(oldName, newName);
            List<TerminalTab> renamedTabs = model.getFolderTabsMap().get(newName);
            if (renamedTabs != null) {
                for (TerminalTab tab : renamedTabs) {
                    if (tab != null && tab.getConfig() != null && oldName.equals(tab.getConfig().getFolderName())) {
                        tab.getConfig().setFolderName(newName);
                    }
                }
            }
        }
        if (sessionManager != null) {
            sessionManager.renameBroadcastFolder(oldName, newName);
        }
        updateBroadcastButtonAppearance();
    }

    public JPanel getRootPanel() {
        return rootPanel;
    }

    public JTabbedPane getTerminalTabbedPane() {
        return terminalTabbedPane;
    }

    public JTabbedPane getFolderTabbedPane() {
        return folderTabbedPane;
    }

    public TerminalSessionManager getSessionManager() {
        return sessionManager;
    }

    public TerminalModel getModel() {
        return model;
    }

    public JPanel getTerminalBottomBar() {
        return terminalBottomBar;
    }

    public void showWelcomeView() {
        if (isTiledMode()) {
            setTiledMode(false);
        }
        CardLayout cl = (CardLayout) centerCardPanel.getLayout();
        cl.show(centerCardPanel, "welcome");
        if (welcomeView != null) {
            welcomeView.repaint();
        }
    }

    public void showTerminalView() {
        if (isTiledMode()) {
            return;
        }
        CardLayout cl = (CardLayout) centerCardPanel.getLayout();
        cl.show(centerCardPanel, "terminal");
    }

    public void showNewSessionDialog() {
        EventBusManager.post(new OpenNewSessionDialogEvent());
    }

    // --- 事件处理 ---
    private void onOpenSession(OpenSessionEvent event) {
        if (!isTiledMode()) {
            showTerminalView();
        }
        updateConnectionStatus();
    }

    private void onShowExplorerView(ShowExplorerViewEvent event) {
        if (event == null) {
            return;
        }
        log.info("Show explorer view: {}", event.getViewType());
        if (mainWindow != null && mainWindow.getToolWindowManager() != null) {
            SwingUtilities.invokeLater(() -> {
                if (event.getViewType() == ShowExplorerViewEvent.ViewType.SFTP) {
                    mainWindow.getToolWindowManager().showBottom("Sftp");
                } else {
                    mainWindow.getToolWindowManager().showLeft("Explorer");
                }
            });
        }
    }

    private void onMountSftp(MountSftpEvent event) {
        log.info("Mount SFTP for SSH service");
        if (mainWindow != null && mainWindow.getToolWindowManager() != null) {
            SwingUtilities.invokeLater(() -> mainWindow.getToolWindowManager().showBottom("Sftp"));
        }
    }

    private void onOpenDetailedSystemInfo(OpenDetailedSystemInfoEvent event) {
        if (event == null || event.getSshService() == null) {
            return;
        }
        log.info("Open detailed system info for: {}", event.getIp());
        SwingUtilities.invokeLater(() -> {
            Window owner = mainWindow != null ? mainWindow : SwingUtilities.getWindowAncestor(rootPanel);
            ServerDetailDialog.openOrFocus(
                    owner,
                    event.getIp(),
                    event.getSshService(),
                    cmd -> sessionManager.sendCommandToCurrent(cmd)
            );
        });
    }

    private void onTabSelectionChanged() {
        if (model != null && model.isSwitchingFolder()) {
            return;
        }
        int index = terminalTabbedPane.getSelectedIndex();
        if (index >= 0 && index < terminalTabbedPane.getTabCount()) {
            if (isTiledMode()) {
                List<TerminalTab> tabs = getCurrentFolderTabs();
                if (index < tabs.size()) {
                    TerminalTab tab = tabs.get(index);
                    tiledTerminalPanel.selectTab(tab);
                    EventBusManager.post(new TerminalTabSwitchedEvent(tab.getId()));
                }
            } else {
                List<TerminalTab> tabs = getCurrentFolderTabs();
                TerminalTab tab = null;
                Component currentTabComp = terminalTabbedPane.getTabComponentAt(index);
                if (currentTabComp != null) {
                    for (TerminalTab t : tabs) {
                        if (t.getTabComponent() == currentTabComp) {
                            tab = t;
                            break;
                        }
                    }
                }
                if (tab == null && index < tabs.size()) {
                    tab = tabs.get(index);
                }
                for (int i = 0; i < terminalTabbedPane.getTabCount(); i++) {
                    Component c = terminalTabbedPane.getComponentAt(i);
                    if (c != null) {
                        c.setVisible(i == index);
                    }
                }
                updateBottomBarVisibilityForTab(tab);
                if (tab != null && tab.getTerminalPanel() != null) {
                    tab.getTerminalPanel().requestFocusInTerminal();
                } else if (tab != null && tab.getContentComponent() instanceof SftpFileEditorPanel editorPanel) {
                    editorPanel.focusEditor();
                } else if (tab != null && tab.getContentComponent() instanceof RemoteDesktopPanel desktopPanel) {
                    desktopPanel.requestFocusInDesktop();
                } else if (tab != null && tab.getContentComponent() != null) {
                    tab.getContentComponent().requestFocusInWindow();
                }
                if (tab != null) {
                    EventBusManager.post(new TerminalTabSwitchedEvent(tab.getId()));
                }
            }
        } else {
            updateBottomBarVisibilityForTab(null);
            EventBusManager.post(new TerminalTabSwitchedEvent(null));
        }
        if (searchOverlayVisible && searchOverlay.isVisible()) {
            performSearch();
        }
        updateConnectionStatus();
        terminalTabbedPane.repaint();
    }

    // --- 多终端平铺排版 (Tiled Arrangement) 控制 ---

    public void toggleArrangeMode() {
        setTiledMode(!isTiledMode());
    }

    public void setTiledMode(boolean enabled) {
        setTiledMode(getCurrentFolder(), enabled);
    }

    public void setTiledMode(String folderName, boolean enabled) {
        String targetFolder = folderName != null ? folderName : getCurrentFolder();
        List<TerminalTab> tabs = model != null
                ? model.getFolderTabsMap().getOrDefault(targetFolder, Collections.emptyList())
                : getCurrentFolderTabs();
        if (enabled && tabs.size() < 2) {
            enabled = false;
        }

        if (enabled) {
            // 点击后将左右下已打开的卡片关闭
            if (mainWindow != null && mainWindow.getToolWindowManager() != null) {
                mainWindow.getToolWindowManager().hideLeft();
                mainWindow.getToolWindowManager().hideRight();
                mainWindow.getToolWindowManager().hideBottom();
            }
        }

        if (model != null) {
            model.setFolderTiled(targetFolder, enabled);
        }

        applyCurrentLayout();
    }

    /**
     * 统一幂等装配当前项目的终端区域视图（平铺多独立卡片 vs 单会话普通标签卡片 vs 欢迎页卡片）
     */
    public void applyCurrentLayout() {
        List<TerminalTab> tabs = getCurrentFolderTabs();
        int count = tabs.size();
        boolean tiled = isTiledMode();
        boolean canArrange = count >= 2;

        // 1. 同步顶栏平铺按钮高亮与提示状态
        if (mainWindow != null && mainWindow.getTopBarPanel() != null) {
            mainWindow.getTopBarPanel().updateArrangeButton(canArrange, tiled);
        }

        if (count == 0) {
            // 0 个会话：释放平铺卡片，全局底栏归位，显示欢迎页
            tiledTerminalPanel.clearCards();
            if (terminalBottomBar.getParent() != terminalAreaView) {
                terminalAreaView.add(terminalBottomBar, BorderLayout.SOUTH);
            }
            CardLayout cl = (CardLayout) centerCardPanel.getLayout();
            cl.show(centerCardPanel, "welcome");
        } else if (tiled) {
            // 2. 先将 tabbedPane 中的组件替换为透明占位 JPanel，防止 Swing 级联删除 Tab 标签并杜绝黑屏闪烁
            for (int i = 0; i < tabs.size() && i < terminalTabbedPane.getTabCount(); i++) {
                terminalTabbedPane.setComponentAt(i, createTransparentPlaceholder());
            }

            // 确保所有终端面板可见性为 true
            for (TerminalTab tab : tabs) {
                if (tab.getTerminalPanel() != null) {
                    tab.getTerminalPanel().setVisible(true);
                }
            }

            // 3. 将全局底栏挂载到底部独立的悬浮圆角卡片中
            if (terminalBottomBar.getParent() != tiledBottomBarCard) {
                tiledBottomBarCard.add(terminalBottomBar, BorderLayout.CENTER);
            }

            // 4. 组织多终端平铺排版（各个终端均为独立圆角卡片）
            TerminalTab activeTab = getActiveTabFromSelection();
            tiledTerminalPanel.arrangeTabs(tabs, activeTab);

            // 5. 切换到平铺独立卡片视图容器
            CardLayout cl = (CardLayout) centerCardPanel.getLayout();
            cl.show(centerCardPanel, "tiled");

            // 仅当当前活动会话支持底栏命令输入且尚无就绪终端面板时，才退化聚焦至底栏命令输入框
            if ((activeTab == null || activeTab.getTerminalPanel() == null) && supportsCommandBottomBar(activeTab)) {
                SwingUtilities.invokeLater(commandInputField::requestFocusInWindow);
            }
        } else {
            // 还原为普通单会话标签页模式
            TerminalTab activeTab = tiledTerminalPanel.getActiveTab();
            tiledTerminalPanel.clearCards();

            int targetIdx = -1;
            if (activeTab != null) {
                if (activeTab.getTabComponent() != null) {
                    targetIdx = terminalTabbedPane.indexOfTabComponent(activeTab.getTabComponent());
                }
                if (targetIdx < 0) {
                    targetIdx = tabs.indexOf(activeTab);
                }
            }
            if (targetIdx < 0 || targetIdx >= terminalTabbedPane.getTabCount()) {
                targetIdx = terminalTabbedPane.getSelectedIndex();
            }
            if (targetIdx < 0 && terminalTabbedPane.getTabCount() > 0) {
                targetIdx = 0;
            }

            restoreTabbedComponents(targetIdx);

            // 将全局底栏移回单会话终端卡片底部
            if (terminalBottomBar.getParent() != terminalAreaView) {
                terminalAreaView.add(terminalBottomBar, BorderLayout.SOUTH);
            }

            TerminalTab currentTab = (targetIdx >= 0 && targetIdx < tabs.size()) ? tabs.get(targetIdx) : null;
            updateBottomBarVisibilityForTab(currentTab);

            if (targetIdx >= 0 && targetIdx < terminalTabbedPane.getTabCount()) {
                terminalTabbedPane.setSelectedIndex(targetIdx);
            }
            CardLayout cl = (CardLayout) centerCardPanel.getLayout();
            cl.show(centerCardPanel, "terminal");
        }

        terminalAreaView.revalidate();
        terminalAreaView.repaint();
        tiledViewContainer.revalidate();
        tiledViewContainer.repaint();
        centerCardPanel.revalidate();
        centerCardPanel.repaint();
        updateConnectionStatus();
    }

    /**
     * 判断指定标签页是否适用底部命令行快捷输入栏（仅终端类会话展示；文件编辑器与 VNC/RDP 远程桌面自动隐藏）。
     */
    public static boolean supportsCommandBottomBar(TerminalTab tab) {
        if (tab == null || tab.isFileTab()) {
            return false;
        }
        if (tab.getConfig() != null && tab.getConfig().isRemoteDesktop()) {
            return false;
        }
        return !(tab.getContentComponent() instanceof RemoteDesktopPanel);
    }

    public void updateBottomBarVisibilityForTab(TerminalTab tab) {
        boolean show = supportsCommandBottomBar(tab);
        if (terminalBottomBar.isVisible() != show) {
            terminalBottomBar.setVisible(show);
            terminalAreaView.revalidate();
            terminalAreaView.repaint();
        }
    }

    public void onTabsCountChanged() {
        SwingUtilities.invokeLater(() -> {
            List<TerminalTab> tabs = getCurrentFolderTabs();
            int count = tabs.size();
            if (count < 2 && model != null) {
                model.setFolderTiled(getCurrentFolder(), false);
            }
            applyCurrentLayout();
        });
    }

    public boolean isTiledMode() {
        return model != null && model.isFolderTiled(getCurrentFolder());
    }

    public SwingTerminalPanel getTiledActiveTerminalPanel() {
        return isTiledMode() ? tiledTerminalPanel.getActiveTerminalPanel() : null;
    }

    /**
     * 获取当前处于活动激活状态的终端面板（平铺模式取聚焦卡片，标签页模式取选中标签）
     *
     * @return 当前活动的 SwingTerminalPanel（无会话时为 null）
     */
    public SwingTerminalPanel getActiveTerminalPanel() {
        if (isTiledMode()) {
            return tiledTerminalPanel != null ? tiledTerminalPanel.getActiveTerminalPanel() : null;
        }
        TerminalTab tab = getActiveTabFromSelection();
        return tab != null ? tab.getTerminalPanel() : null;
    }

    public TiledTerminalPanel getTiledTerminalPanel() {
        return tiledTerminalPanel;
    }

    public RoundedCardPanel getTiledViewContainer() {
        return tiledViewContainer;
    }

    public RoundedCardPanel getTiledBottomBarCard() {
        return tiledBottomBarCard;
    }

    private List<TerminalTab> getCurrentFolderTabs() {
        String folder = model.getCurrentFolder();
        List<TerminalTab> list = model.getFolderTabsMap().get(folder);
        return list != null ? list : Collections.emptyList();
    }

    private TerminalTab getActiveTabFromSelection() {
        int idx = terminalTabbedPane.getSelectedIndex();
        List<TerminalTab> tabs = getCurrentFolderTabs();
        if (idx >= 0 && idx < tabs.size()) {
            return tabs.get(idx);
        }
        return !tabs.isEmpty() ? tabs.get(0) : null;
    }

    private void restoreTabbedComponents() {
        restoreTabbedComponents(terminalTabbedPane.getSelectedIndex());
    }

    private void restoreTabbedComponents(int selectedIdx) {
        List<TerminalTab> tabs = getCurrentFolderTabs();
        for (int i = 0; i < tabs.size() && i < terminalTabbedPane.getTabCount(); i++) {
            TerminalTab tab = tabs.get(i);
            Component expected = tab.getContentComponent() != null ? tab.getContentComponent() : (tab.getTerminalPanel() != null ? tab.getTerminalPanel() : createTransparentPlaceholder());
            if (terminalTabbedPane.getComponentAt(i) != expected) {
                terminalTabbedPane.setComponentAt(i, expected);
            }
            if (tab.getTabComponent() != null && terminalTabbedPane.getTabComponentAt(i) != tab.getTabComponent()) {
                terminalTabbedPane.setTabComponentAt(i, tab.getTabComponent());
            }
            if (expected != null) {
                expected.setVisible(i == selectedIdx);
            }
            tab.setParentContext(terminalTabbedPane, sessionManager);
        }
        for (int i = 0; i < terminalTabbedPane.getTabCount(); i++) {
            Component c = terminalTabbedPane.getComponentAt(i);
            if (c != null) {
                c.setVisible(i == selectedIdx);
            }
        }
        if (selectedIdx >= 0 && selectedIdx < tabs.size()) {
            TerminalTab tab = tabs.get(selectedIdx);
            updateBottomBarVisibilityForTab(tab);
            if (tab != null && tab.getTerminalPanel() != null) {
                tab.getTerminalPanel().requestFocusInTerminal();
            } else if (tab != null && tab.getContentComponent() instanceof SftpFileEditorPanel editorPanel) {
                editorPanel.focusEditor();
            } else if (tab != null && tab.getContentComponent() != null) {
                tab.getContentComponent().requestFocusInWindow();
            }
        } else {
            updateBottomBarVisibilityForTab(null);
        }
    }

    private JPanel createTransparentPlaceholder() {
        JPanel placeholder = new JPanel(new BorderLayout());
        placeholder.setBackground(new Color(0, 0, 0, 0));
        placeholder.setOpaque(false);
        return placeholder;
    }

    private void onFolderTabSelectionChanged() {
        int index = folderTabbedPane.getSelectedIndex();
        if (index >= 0) {
            Component comp = folderTabbedPane.getComponentAt(index);
            if (comp != null && comp.getName() != null) {
                sessionManager.switchFolder(comp.getName());
            }
        }
    }

    // --- 底部栏功能 ---
    public void toggleKeyboardBroadcast() {
        boolean next = !sessionManager.isKeyboardBroadcastEnabled();
        sessionManager.setKeyboardBroadcastEnabled(next);
        updateBroadcastButtonAppearance();
        if (mainWindow != null && mainWindow.isShowing()) {
            ToastUtils.showToast(mainWindow, I18nUtils.getString(
                    next ? I18nKeys.TERMINAL_BROADCAST_TOAST_ON : I18nKeys.TERMINAL_BROADCAST_TOAST_OFF));
        }
    }

    /**
     * 构建终端底栏广播目标选择弹出菜单（当前会话 / 全部会话 / 指定项目多选）。
     */
    JPopupMenu buildBroadcastTargetPopupMenu() {
        if (sessionManager != null) {
            sessionManager.pruneSelectedBroadcastFolders();
        }
        return BroadcastTargetMenuFactory.build(new BroadcastTargetMenuFactory.Config(
                () -> sessionManager != null
                        ? sessionManager.getBroadcastTarget()
                        : SendCommandEvent.Target.CURRENT_SESSION,
                target -> {
                    if (sessionManager != null) {
                        sessionManager.setBroadcastTarget(target);
                    }
                },
                this::getOpenedFoldersForBroadcast,
                () -> sessionManager != null ? sessionManager.getSelectedOpenedBroadcastFolders() : List.of(),
                (folder, selected) -> {
                    if (sessionManager != null) {
                        sessionManager.setBroadcastFolderSelected(folder, selected);
                    }
                },
                folders -> {
                    if (sessionManager != null) {
                        sessionManager.setSelectedBroadcastFolders(folders);
                    }
                },
                this::getCurrentFolder,
                this::getFolderTerminalSessionCount,
                this::updateBroadcastButtonAppearance
        ));
    }

    private void showBroadcastTargetMenu() {
        if (PopupMenuUtils.shouldBlockPopupReopen(broadcastBtn)) {
            return;
        }
        JPopupMenu popup = buildBroadcastTargetPopupMenu();
        PopupMenuUtils.installToggleListener(popup, broadcastBtn);
        Dimension pref = popup.getPreferredSize();
        popup.show(broadcastBtn, 0, -pref.height - 2);
    }

    private List<String> getOpenedFoldersForBroadcast() {
        if (model != null) {
            List<String> opened = model.getOpenedFolders();
            if (opened != null && !opened.isEmpty()) {
                return opened;
            }
        }
        return List.of(AppConstants.DEFAULT_FOLDER);
    }

    private int getFolderTerminalSessionCount(String folderName) {
        if (model == null || folderName == null) {
            return 0;
        }
        List<TerminalTab> tabs = model.getFolderTabsMap().get(folderName);
        if (tabs == null) {
            return 0;
        }
        int count = 0;
        for (TerminalTab tab : tabs) {
            if (tab != null && !tab.isFileTab()) {
                count++;
            }
        }
        return count;
    }

    @Override
    public void refreshTheme() {
        updateBroadcastButtonAppearance();
        if (searchResultLabel != null) {
            searchResultLabel.setForeground(UIManager.getColor("Label.disabledForeground"));
        }
        if (model != null) {
            for (List<TerminalTab> folderTabs : model.getFolderTabsMap().values()) {
                if (folderTabs == null) continue;
                for (TerminalTab tab : folderTabs) {
                    if (tab != null && tab.getTerminalPanel() != null) {
                        tab.getTerminalPanel().applyTheme();
                    }
                }
            }
        }
        if (terminalTabbedPane != null) {
            terminalTabbedPane.repaint();
        }
        if (welcomeView != null) {
            welcomeView.repaint();
        }
        if (tiledTerminalPanel != null) {
            tiledTerminalPanel.repaint();
        }
        if (historyPopup != null) {
            SwingUtilities.updateComponentTreeUI(historyPopup);
        }
        if (historyListView != null && (historyPopup == null || !SwingUtilities.isDescendingFrom(historyListView, historyPopup))) {
            SwingUtilities.updateComponentTreeUI(historyListView);
        }
        if (clearHistoryBtn != null && (historyPopup == null || !SwingUtilities.isDescendingFrom(clearHistoryBtn, historyPopup))) {
            SwingUtilities.updateComponentTreeUI(clearHistoryBtn);
        }
        if (historySearchField != null && (historyPopup == null || !SwingUtilities.isDescendingFrom(historySearchField, historyPopup))) {
            SwingUtilities.updateComponentTreeUI(historySearchField);
        }
    }

    /**
     * 同步裁剪已关闭的广播目标项目并刷新底部广播按钮展示。
     */
    public void syncBroadcastTargetState() {
        if (sessionManager != null) {
            sessionManager.pruneSelectedBroadcastFolders();
        }
        updateBroadcastButtonAppearance();
    }

    public JButton getBroadcastBtn() {
        return broadcastBtn;
    }

    private void updateBroadcastButtonAppearance() {
        SendCommandEvent.Target target = sessionManager != null
                ? sessionManager.getBroadcastTarget()
                : SendCommandEvent.Target.CURRENT_SESSION;
        if (target == SendCommandEvent.Target.ALL_SESSIONS) {
            broadcastBtn.setText(I18nUtils.getString(I18nKeys.TERMINAL_BROADCAST_BTN_ALL));
            broadcastBtn.setForeground(STATUS_CONNECTED_GREEN);
            broadcastBtn.setFont(FontUtils.getUIFont(Font.BOLD, 12.5f));
            broadcastBtn.setIcon(AppIcons.ARROW.getRotated(90, 11, STATUS_CONNECTED_GREEN));
            broadcastBtn.setToolTipText(I18nUtils.getString(I18nKeys.TERMINAL_BROADCAST_TOOLTIP_ON));
        } else if (target == SendCommandEvent.Target.FOLDER_SESSIONS) {
            List<String> selected = sessionManager != null
                    ? sessionManager.getSelectedOpenedBroadcastFolders()
                    : List.of();
            if (selected.isEmpty()) {
                broadcastBtn.setText(I18nUtils.getString(I18nKeys.TERMINAL_BROADCAST_BTN_PROJECTS));
                broadcastBtn.setForeground(UIManager.getColor("Button.foreground"));
                broadcastBtn.setFont(FontUtils.getUIFont(Font.PLAIN, 12.5f));
                broadcastBtn.setIcon(AppIcons.ARROW.getRotated(90, 11));
                broadcastBtn.setToolTipText(I18nUtils.getString(I18nKeys.CMD_EDITOR_MSG_SELECT_PROJECTS));
            } else {
                broadcastBtn.setText(I18nUtils.getString(
                        I18nKeys.TERMINAL_BROADCAST_BTN_PROJECTS_COUNT, selected.size()));
                broadcastBtn.setForeground(STATUS_CONNECTED_GREEN);
                broadcastBtn.setFont(FontUtils.getUIFont(Font.BOLD, 12.5f));
                broadcastBtn.setIcon(AppIcons.ARROW.getRotated(90, 11, STATUS_CONNECTED_GREEN));
                broadcastBtn.setToolTipText(I18nUtils.getString(
                        I18nKeys.TERMINAL_BROADCAST_TOOLTIP_PROJECTS, String.join(", ", selected)));
            }
        } else {
            broadcastBtn.setText(I18nUtils.getString(I18nKeys.TERMINAL_BROADCAST_BTN));
            broadcastBtn.setForeground(UIManager.getColor("Button.foreground"));
            broadcastBtn.setFont(FontUtils.getUIFont(Font.PLAIN, 12.5f));
            broadcastBtn.setIcon(AppIcons.ARROW.getRotated(90, 11));
            broadcastBtn.setToolTipText(I18nUtils.getString(I18nKeys.TERMINAL_BROADCAST_TOOLTIP_OFF));
        }
        broadcastBtn.revalidate();
        broadcastBtn.repaint();
    }

    void sendCurrentCommand() {
        String cmd = commandInputField.getText().trim();
        if (cmd.isEmpty()) {
            return;
        }
        SendCommandEvent.Target target = sessionManager.getBroadcastTarget();
        if (target == SendCommandEvent.Target.FOLDER_SESSIONS) {
            List<String> targetFolders = sessionManager.getSelectedOpenedBroadcastFolders();
            if (targetFolders.isEmpty()) {
                ToastUtils.showWarning(mainWindow != null ? mainWindow : rootPanel,
                        I18nUtils.getString(I18nKeys.CMD_EDITOR_MSG_SELECT_PROJECTS));
                return;
            }
            CommandExecutionContext ctx = executePipeline(cmd, target);
            if (ctx != null) {
                sessionManager.sendCommandToFolders(ctx.getProcessedCommand(), targetFolders);
                if (historyRepository != null) {
                    historyRepository.addHistory(ctx.getProcessedCommand());
                }
                if (historyPopup != null && historyPopup.isShowing()) {
                    filterHistory();
                }
            }
        } else {
            SwingTerminalPanel currentPanel = sessionManager.getCurrentTerminalPanel();
            if (currentPanel == null || !currentPanel.isConnected()) {
                return;
            }
            CommandExecutionContext ctx = executePipeline(cmd, target);
            if (ctx != null) {
                if (target == SendCommandEvent.Target.ALL_SESSIONS) {
                    sessionManager.sendCommandToAll(ctx.getProcessedCommand());
                } else {
                    sessionManager.sendCommandToCurrent(ctx.getProcessedCommand());
                }
                if (historyRepository != null) {
                    historyRepository.addHistory(ctx.getProcessedCommand());
                }
                if (historyPopup != null && historyPopup.isShowing()) {
                    filterHistory();
                }
            }
        }
        if (clearAfterSend) {
            commandInputField.setText("");
        }
        commandDraft = "";
        historyNavIndex = -1;
    }

    /**
     * 通过命令执行管道调度指令（变量插值展开、高危阻断识别、历史记录审计等）。
     * 若检测到高危命令，弹出二次确认弹窗防范误操作。
     *
     * @param rawCommand 原始指令
     * @param target     执行目标（当前会话或全部会话）
     * @return 经过管道处理的有效上下文对象；若被拦截或用户取消则返回 null
     */
    private CommandExecutionContext executePipeline(String rawCommand, SendCommandEvent.Target target) {
        if (rawCommand == null || rawCommand.trim().isEmpty()) {
            return null;
        }
        SessionConfig currentConfig = null;
        SwingTerminalPanel currentPanel = sessionManager.getCurrentTerminalPanel();
        if (currentPanel != null) {
            currentConfig = currentPanel.getSessionConfig();
        }

        CommandPipeline pipeline = AppContext.getService(CommandPipeline.class);
        CommandExecutionContext ctx = pipeline != null
                ? pipeline.execute(rawCommand, target, currentConfig)
                : new CommandExecutionContext(rawCommand, target, currentConfig);

        if (ctx.isCancelled()) {
            return null;
        }

        if (ctx.isDangerous()) {
            int confirm = JOptionPane.showConfirmDialog(
                    mainWindow,
                    "⚠️ 检测到高危破坏性命令:\n" + ctx.getDangerReason() + "\n\n"
                            + "处理后命令:\n" + ctx.getProcessedCommand() + "\n\n"
                            + "确定要发送到终端执行吗？此操作可能导致数据丢失或系统损坏！",
                    "高危命令安全确认",
                    JOptionPane.YES_NO_OPTION,
                    JOptionPane.WARNING_MESSAGE
            );
            if (confirm != JOptionPane.YES_OPTION) {
                return null;
            }
        }
        return ctx;
    }

    private void toggleBottomBar() {
        // 触发命令编辑器的显示/隐藏，而不是隐藏输入框本身
        EventBusManager.post(new ToggleToolWindowEvent("CommandEditor"));
    }

    /**
     * 显示并聚焦终端悬浮搜索栏（若已展示则保持打开并重新聚焦输入框）
     */
    public void showSearchOverlay() {
        if (!searchOverlayVisible || !searchOverlay.isVisible()) {
            searchOverlayVisible = true;
            searchOverlay.setVisible(true);
            terminalContentArea.revalidate();
            terminalContentArea.repaint();
        }
        Runnable focusAndSearch = () -> {
            searchField.requestFocusInWindow();
            searchField.selectAll();
            performSearch();
        };
        if (SwingUtilities.isEventDispatchThread()) {
            focusAndSearch.run();
        } else {
            SwingUtilities.invokeLater(focusAndSearch);
        }
    }

    public void toggleSearchOverlay() {
        if (searchOverlayVisible && searchOverlay.isVisible()) {
            hideSearchOverlay();
        } else {
            showSearchOverlay();
        }
    }

    public void hideSearchOverlay() {
        if (searchOverlayVisible || searchOverlay.isVisible()) {
            searchOverlayVisible = false;
            searchOverlay.setVisible(false);
            SwingTerminalPanel currentPanel = sessionManager.getCurrentTerminalPanel();
            if (currentPanel != null) {
                currentPanel.clearSearch();
                currentPanel.requestFocusInTerminal();
            }
            terminalContentArea.revalidate();
            terminalContentArea.repaint();
        }
    }

    public boolean isSearchOverlayVisible() {
        return searchOverlayVisible && searchOverlay.isVisible();
    }

    /**
     * 聚焦底部快速命令输入框（双击 Ctrl 触发）
     */
    public void focusQuickCommandBar() {
        TerminalTab activeTab = getActiveTab();
        if (!supportsCommandBottomBar(activeTab)) {
            return;
        }
        if (!terminalBottomBar.isVisible()) {
            terminalBottomBar.setVisible(true);
            terminalAreaView.revalidate();
        }
        commandInputField.requestFocusInWindow();
        commandInputField.selectAll();
    }

    /**
     * 取消底部快速命令栏聚焦，将键盘焦点归还给当前活跃终端
     */
    public void defocusQuickCommandBar() {
        hideHistoryOverlay();
        commandInputField.setCaretPosition(commandInputField.getText().length());
        SwingTerminalPanel currentPanel = sessionManager.getCurrentTerminalPanel();
        if (currentPanel != null) {
            if (currentPanel.getTerminalPanel() != null) {
                currentPanel.getTerminalPanel().requestFocusInWindow();
            }
            currentPanel.requestFocusInTerminal();
        } else {
            rootPanel.requestFocusInWindow();
        }
    }

    /**
     * 获取当前处于激活状态的标签页模型（兼容平铺与单标签模式）
     */
    public TerminalTab getActiveTab() {
        if (isTiledMode() && tiledTerminalPanel.getActiveTab() != null) {
            return tiledTerminalPanel.getActiveTab();
        }
        TerminalTab tab = sessionManager.getCurrentTab();
        return tab != null ? tab : getActiveTabFromSelection();
    }

    /**
     * 关闭当前激活的标签页
     */
    public boolean closeCurrentTab() {
        TerminalTab tab = getActiveTab();
        if (tab == null) {
            return false;
        }
        sessionManager.closeTab(tab);
        return true;
    }

    /**
     * 循环切换至下一个打开的标签页
     */
    public boolean selectNextTab() {
        return cycleTabSelection(1);
    }

    /**
     * 循环切换至上一个打开的标签页
     */
    public boolean selectPreviousTab() {
        return cycleTabSelection(-1);
    }

    private boolean cycleTabSelection(int step) {
        List<TerminalTab> tabs = getCurrentFolderTabs();
        int count = Math.min(tabs.size(), terminalTabbedPane.getTabCount());
        if (count < 2) {
            return false;
        }
        int currentIdx = terminalTabbedPane.getSelectedIndex();
        if (isTiledMode() && tiledTerminalPanel.getActiveTab() != null) {
            int tiledIdx = tabs.indexOf(tiledTerminalPanel.getActiveTab());
            if (tiledIdx >= 0) {
                currentIdx = tiledIdx;
            }
        }
        if (currentIdx < 0) {
            currentIdx = 0;
        }
        int nextIdx = (currentIdx + (step % count) + count) % count;
        terminalTabbedPane.setSelectedIndex(nextIdx);
        if (isTiledMode() && nextIdx < tabs.size()) {
            TerminalTab nextTab = tabs.get(nextIdx);
            tiledTerminalPanel.selectTab(nextTab);
            if (nextTab.getTerminalPanel() != null) {
                nextTab.getTerminalPanel().requestFocusInTerminal();
            }
        }
        return true;
    }

    /**
     * 动态缩放所有已打开终端的字体大小
     */
    public int zoomTerminalFont(int delta) {
        int newSize = SwingTerminalPanel.zoomGlobalTerminalFontSize(delta);
        refreshAllTerminalFonts();
        return newSize;
    }

    /**
     * 重置所有已打开终端的字体大小至配置基准字号
     */
    public int resetTerminalFont() {
        int newSize = SwingTerminalPanel.resetGlobalTerminalFontSize();
        refreshAllTerminalFonts();
        return newSize;
    }

    /**
     * 刷新全部会话标签页的终端字体与网格尺寸
     */
    public void refreshAllTerminalFonts() {
        if (model == null) {
            return;
        }
        for (List<TerminalTab> tabs : model.getFolderTabsMap().values()) {
            if (tabs == null) {
                continue;
            }
            for (TerminalTab tab : tabs) {
                if (tab != null && tab.getTerminalPanel() != null) {
                    tab.getTerminalPanel().refreshFontAndCursor();
                }
            }
        }
    }

    public JPanel getSearchOverlay() {
        return searchOverlay;
    }

    public JTextField getSearchField() {
        return searchField;
    }

    public JButton getSearchPrevBtn() {
        return searchPrevBtn;
    }

    public JButton getSearchNextBtn() {
        return searchNextBtn;
    }

    public JButton getSearchCloseBtn() {
        return searchCloseBtn;
    }

    public JLabel getSearchResultLabel() {
        return searchResultLabel;
    }

    public JTextField getCommandInputField() {
        return commandInputField;
    }

    public JPopupMenu getHistoryPopup() {
        return historyPopup;
    }

    public JTextField getHistorySearchField() {
        return historySearchField;
    }

    public JList<String> getHistoryListView() {
        return historyListView;
    }

    private void toggleHistoryOverlay() {
        if (PopupMenuUtils.shouldBlockPopupReopen(historyBtn)) {
            return;
        }
        if (historyPopup != null && historyPopup.isShowing()) {
            historyPopup.setVisible(false);
            return;
        }

        historyPopup = new JPopupMenu();
        PopupMenuUtils.installToggleListener(historyPopup, historyBtn);
        historyPopup.setLayout(new BorderLayout());
        int popupWidth = 520;
        int popupHeight = 300;
        historyPopup.setPreferredSize(new Dimension(popupWidth, popupHeight));

        // 1. 中间历史列表
        historyListView.setSelectionMode(ListSelectionModel.SINGLE_SELECTION);
        historyListView.setCellRenderer(new HistoryListCellRenderer());
        historyListView.setBackground(ThemeUtils.isDark() ? new Color(0x22, 0x24, 0x27) : new Color(0xF8, 0xF9, 0xFA));
        historyListView.setSelectionBackground(ThemeUtils.isDark() ? new Color(0x25, 0x32, 0x4D) : new Color(0xD4, 0xE2, 0xFF));
        historyListView.setSelectionForeground(ThemeUtils.isDark() ? Color.WHITE : Color.BLACK);

        JScrollPane scrollPane = new JScrollPane(historyListView);
        scrollPane.setBorder(BorderFactory.createMatteBorder(0, 0, 1, 0, ThemeUtils.getHeaderSeparatorColor()));
        ScrollBarUtils.applyIdeaScrollBar(scrollPane);
        historyPopup.add(scrollPane, BorderLayout.CENTER);

        // 2. 底部控制区
        JPanel bottomPanel = new JPanel(new BorderLayout(0, 6));
        bottomPanel.setOpaque(false);
        bottomPanel.setBorder(BorderFactory.createEmptyBorder(6, 8, 6, 8));

        // 2.1 提示与清空按钮行
        JPanel hintRow = new JPanel(new BorderLayout());
        hintRow.setOpaque(false);
        JLabel hintLabel = new JLabel(I18nUtils.getString(I18nKeys.INDEX_HISTORY_HINT));
        hintLabel.setForeground(ThemeUtils.isDark() ? new Color(0x30, 0xD1, 0x58) : new Color(0x28, 0xC8, 0x40));
        hintLabel.setFont(FontUtils.getUIFont(Font.PLAIN, 11.5f));

        clearHistoryBtn.setText(I18nUtils.getString(I18nKeys.INDEX_HISTORY_CLEAR));
        clearHistoryBtn.setFont(FontUtils.getUIFont(Font.PLAIN, 11.5f));
        clearHistoryBtn.putClientProperty("JButton.buttonType", "toolBarButton");
        clearHistoryBtn.setFocusable(false);
        clearHistoryBtn.setCursor(Cursor.getPredefinedCursor(Cursor.HAND_CURSOR));

        hintRow.add(hintLabel, BorderLayout.WEST);
        hintRow.add(clearHistoryBtn, BorderLayout.EAST);
        bottomPanel.add(hintRow, BorderLayout.NORTH);

        // 2.2 搜索框
        historySearchField.setFont(FontUtils.getUIFont(Font.PLAIN, 12f));
        historySearchField.putClientProperty(FlatClientProperties.STYLE, "arc: 6; margin: 3,6,3,6;");
        historySearchField.putClientProperty(FlatClientProperties.PLACEHOLDER_TEXT, I18nUtils.getString(I18nKeys.INDEX_HISTORY_SEARCH));
        historySearchField.setText("");
        bottomPanel.add(historySearchField, BorderLayout.SOUTH);

        historyPopup.add(bottomPanel, BorderLayout.SOUTH);

        filterHistory();

        int x = Math.min(0, historyBtn.getWidth() - popupWidth);
        int y = -popupHeight - 4;
        historyPopup.show(historyBtn, x, y);
        SwingUtilities.invokeLater(historySearchField::requestFocusInWindow);
    }

    private void hideHistoryOverlay() {
        if (historyPopup != null && historyPopup.isShowing()) {
            historyPopup.setVisible(false);
        }
    }

    private void filterHistory() {
        String filter = historySearchField.getText() != null ? historySearchField.getText().trim().toLowerCase() : "";
        DefaultListModel<String> model = (DefaultListModel<String>) historyListView.getModel();
        model.clear();
        List<String> all = historyRepository != null ? historyRepository.loadHistory() : List.of();
        for (String cmd : all) {
            if (filter.isEmpty() || cmd.toLowerCase().contains(filter)) {
                model.addElement(cmd);
            }
        }
        if (model.getSize() > 0) {
            historyListView.setSelectedIndex(0);
        }
    }

    private void clearHistory() {
        int confirm = JOptionPane.showConfirmDialog(
                mainWindow,
                I18nUtils.getString(I18nKeys.INDEX_HISTORY_CONFIRM_CLEAR_MSG),
                I18nUtils.getString(I18nKeys.INDEX_HISTORY_CONFIRM_CLEAR_TITLE),
                JOptionPane.YES_NO_OPTION,
                JOptionPane.QUESTION_MESSAGE
        );
        if (confirm == JOptionPane.YES_OPTION) {
            if (historyRepository != null) {
                historyRepository.clearHistory();
            }
            filterHistory();
            ToastUtils.showToast(mainWindow, I18nUtils.getString(I18nKeys.INDEX_HISTORY_CONFIRM_CLEAR_TITLE));
        }
    }

    private void executeHistoryCommand(String cmd) {
        if (cmd == null || cmd.trim().isEmpty()) return;
        sessionManager.sendCommandToCurrent(cmd);
        if (historyRepository != null) {
            historyRepository.addHistory(cmd);
        }
        if (clearAfterSend) {
            commandInputField.setText("");
        } else {
            commandInputField.setText(cmd);
        }
        commandDraft = "";
        historyNavIndex = -1;
    }

    private void fillCommandToInput(String cmd) {
        if (cmd == null) return;
        commandInputField.setText(cmd);
        commandInputField.requestFocusInWindow();
        commandInputField.selectAll();
        commandDraft = "";
        historyNavIndex = -1;
    }

    private void showHistoryContextMenu(Component invoker, int x, int y) {
        String selected = historyListView.getSelectedValue();
        if (selected == null) return;
        JPopupMenu menu = new JPopupMenu();

        JMenuItem runItem = new JMenuItem(I18nUtils.getString(I18nKeys.INDEX_BOTTOMBAR_RUN));
        runItem.setIcon(AppIcons.TERMINAL.get(AppIcons.SIZE_SMALL));
        runItem.setFont(FontUtils.getUIFont(Font.PLAIN, 12f));
        runItem.addActionListener(ev -> {
            executeHistoryCommand(selected);
            if (historyPopup != null) historyPopup.setVisible(false);
        });
        menu.add(runItem);

        JMenuItem fillItem = new JMenuItem(I18nUtils.getString(I18nKeys.INDEX_BOTTOMBAR_FILL));
        fillItem.setIcon(AppIcons.EDIT.get(AppIcons.SIZE_SMALL));
        fillItem.setFont(FontUtils.getUIFont(Font.PLAIN, 12f));
        fillItem.addActionListener(ev -> {
            fillCommandToInput(selected);
            if (historyPopup != null) historyPopup.setVisible(false);
        });
        menu.add(fillItem);

        JMenuItem copyItem = new JMenuItem(I18nUtils.getString(I18nKeys.INDEX_BOTTOMBAR_COPY));
        copyItem.setIcon(AppIcons.FILE_OUTLINE.get(AppIcons.SIZE_SMALL));
        copyItem.setFont(FontUtils.getUIFont(Font.PLAIN, 12f));
        copyItem.addActionListener(ev -> {
            Toolkit.getDefaultToolkit().getSystemClipboard().setContents(new StringSelection(selected), null);
            ToastUtils.showToast(mainWindow, I18nUtils.getString(I18nKeys.KEYMANAGER_MSG_COPIED));
        });
        menu.add(copyItem);

        menu.addSeparator();

        JMenuItem deleteItem = new JMenuItem(I18nUtils.getString(I18nKeys.INDEX_BOTTOMBAR_DELETE_HISTORY));
        deleteItem.setIcon(AppIcons.TAG_MINUS.get(AppIcons.SIZE_SMALL));
        deleteItem.setFont(FontUtils.getUIFont(Font.PLAIN, 12f));
        deleteItem.addActionListener(ev -> {
            if (historyRepository != null) {
                historyRepository.removeHistory(selected);
            }
            filterHistory();
        });
        menu.add(deleteItem);

        menu.show(invoker, x, y);
    }

    private void performSearch() {
        SwingTerminalPanel currentPanel = sessionManager.getCurrentTerminalPanel();
        String query = searchField.getText();
        boolean matchCase = searchMatchCaseBtn.isSelected();
        if (currentPanel == null || query == null || query.isEmpty()) {
            if (currentPanel != null) {
                currentPanel.clearSearch();
            }
            searchResultLabel.setText("0/0");
            searchResultLabel.setForeground(UIManager.getColor("Label.disabledForeground"));
            return;
        }
        currentPanel.search(query, matchCase);
        int total = currentPanel.getFindResultTotalCount();
        int current = currentPanel.getFindResultSelectedIndex();
        if (total > 0) {
            searchResultLabel.setText(current + "/" + total);
            searchResultLabel.setForeground(UIManager.getColor("Label.foreground"));
        } else {
            searchResultLabel.setText("0/0");
            searchResultLabel.setForeground(new Color(0xEF, 0x44, 0x44)); // 红色提示未找到匹配项
        }
    }

    private void navigateSearch(int direction) {
        SwingTerminalPanel currentPanel = sessionManager.getCurrentTerminalPanel();
        if (currentPanel == null) return;
        int total = currentPanel.getFindResultTotalCount();
        if (total == 0) return;
        int current = direction > 0
                ? currentPanel.selectNextFindResultItem()
                : currentPanel.selectPrevFindResultItem();
        searchResultLabel.setText(current + "/" + total);
        searchResultLabel.setForeground(UIManager.getColor("Label.foreground"));
    }

    public void reconnectCurrentSession() {
        sessionManager.reconnectCurrentTab();
        updateConnectionStatus();
    }

    /**
     * 更新当前活动终端会话的连接状态与闪电图标指示颜色
     */
    public void updateConnectionStatus() {
        SwingUtilities.invokeLater(() -> {
            if (isTiledMode() && tiledTerminalPanel != null) {
                tiledTerminalPanel.updateConnectionStatus();
            }
            SwingTerminalPanel currentPanel = sessionManager.getCurrentTerminalPanel();
            if (currentPanel == null) {
                commandInputField.setEnabled(false);
                connectionStatusBtn.setIcon(AppIcons.FLASH.get(AppIcons.SIZE_MEDIUM, STATUS_DISCONNECTED_RED));
                connectionStatusBtn.setToolTipText(I18nUtils.getString(I18nKeys.INDEX_BOTTOMBAR_RECONNECT));
                connectionStatusBtn.revalidate();
                connectionStatusBtn.repaint();
                return;
            }

            if (currentPanel.isReconnecting()) {
                commandInputField.setEnabled(false);
                connectionStatusBtn.setIcon(AppIcons.FLASH.get(AppIcons.SIZE_MEDIUM, STATUS_CONNECTING_YELLOW));
                connectionStatusBtn.setToolTipText(I18nUtils.getString(I18nKeys.INDEX_TAB_CONNECTING));
                TerminalPanel terminalPanel = currentPanel.getTerminalPanel();
                if (terminalPanel != null) {
                    terminalPanel.setCursorVisible(false);
                }
            } else if (currentPanel.getTerminalConnection() != null) {
                ConnectionStatus status = currentPanel.getTerminalConnection().getStatus();
                boolean connected = status == ConnectionStatus.CONNECTED;
                if (status == ConnectionStatus.CONNECTED) {
                    connectionStatusBtn.setIcon(AppIcons.FLASH.get(AppIcons.SIZE_MEDIUM, STATUS_CONNECTED_GREEN));
                    connectionStatusBtn.setToolTipText(I18nUtils.getString(I18nKeys.INDEX_BOTTOMBAR_RECONNECT));
                } else if (status == ConnectionStatus.CONNECTING || status == ConnectionStatus.RECONNECTING) {
                    connectionStatusBtn.setIcon(AppIcons.FLASH.get(AppIcons.SIZE_MEDIUM, STATUS_CONNECTING_YELLOW));
                    connectionStatusBtn.setToolTipText(I18nUtils.getString(I18nKeys.INDEX_TAB_CONNECTING));
                } else {
                    connectionStatusBtn.setIcon(AppIcons.FLASH.get(AppIcons.SIZE_MEDIUM, STATUS_DISCONNECTED_RED));
                    connectionStatusBtn.setToolTipText(I18nUtils.getString(I18nKeys.INDEX_BOTTOMBAR_RECONNECT));
                }
                if (!connected || !currentPanel.isConnected()) {
                    commandInputField.setEnabled(false);
                    TerminalPanel terminalPanel = currentPanel.getTerminalPanel();
                    if (terminalPanel != null) {
                        terminalPanel.setCursorVisible(false);
                    }
                } else {
                    commandInputField.setEnabled(true);
                }
            } else {
                boolean connected = currentPanel.isConnected();
                commandInputField.setEnabled(connected);
                connectionStatusBtn.setIcon(AppIcons.FLASH.get(AppIcons.SIZE_MEDIUM, connected ? STATUS_CONNECTED_GREEN : STATUS_DISCONNECTED_RED));
                connectionStatusBtn.setToolTipText(I18nUtils.getString(I18nKeys.INDEX_BOTTOMBAR_RECONNECT));
                if (!connected) {
                    TerminalPanel terminalPanel = currentPanel.getTerminalPanel();
                    if (terminalPanel != null) {
                        terminalPanel.setCursorVisible(false);
                    }
                }
            }
            connectionStatusBtn.revalidate();
            connectionStatusBtn.repaint();
            commandInputField.revalidate();
            commandInputField.repaint();
        });
    }

    JPopupMenu buildTerminalOptionsPopupMenu() {
        JPopupMenu popup = new JPopupMenu();
        JCheckBoxMenuItem clearItem = new JCheckBoxMenuItem(I18nUtils.getString(I18nKeys.CMDEDITOR_CLEAR_AFTER_SEND), clearAfterSend);
        clearItem.addActionListener(e -> clearAfterSend = clearItem.isSelected());
        popup.add(clearItem);

        ConfigRepository repo = AppContext.getService(ConfigRepository.class);
        AppConfig currentCfg = repo != null ? repo.loadConfig() : new AppConfig();
        if (currentCfg == null) {
            currentCfg = new AppConfig();
        }
        JCheckBoxMenuItem autocompleteItem = new JCheckBoxMenuItem(
                I18nUtils.getString(I18nKeys.TERMINAL_AUTOCOMPLETE_MENU_ITEM),
                currentCfg.isTerminalInlineAutocomplete());
        autocompleteItem.addActionListener(e -> {
            if (repo != null) {
                AppConfig cfg = repo.loadConfig();
                if (cfg != null) {
                    cfg.setTerminalInlineAutocomplete(autocompleteItem.isSelected());
                    repo.saveConfig(cfg);
                    EventBusManager.post(new AppConfigChangedEvent(cfg));
                }
            }
        });
        popup.add(autocompleteItem);

        JCheckBoxMenuItem highlightItem = new JCheckBoxMenuItem(
                I18nUtils.getString(I18nKeys.TERMINAL_HIGHLIGHT_MENU_ITEM),
                currentCfg.isTerminalKeywordHighlight());
        highlightItem.addActionListener(e -> {
            if (repo != null) {
                AppConfig cfg = repo.loadConfig();
                if (cfg != null) {
                    cfg.setTerminalKeywordHighlight(highlightItem.isSelected());
                    repo.saveConfig(cfg);
                    EventBusManager.post(new AppConfigChangedEvent(cfg));
                }
            }
        });
        popup.add(highlightItem);

        popup.addSeparator();

        TerminalTab activeTab = getActiveTab();
        if (activeTab != null && activeTab.getConfig() != null && activeTab.getConfig().isSsh()) {
            JMenuItem tunnelItem = new JMenuItem(I18nUtils.getString(I18nKeys.PORT_FORWARD_MENU_TITLE));
            tunnelItem.setIcon(AppIcons.FLASH.get(AppIcons.SIZE_SMALL));
            tunnelItem.addActionListener(e -> sessionManager.openPortForwardDialog(activeTab));
            popup.add(tunnelItem);
            popup.addSeparator();
        }

        JMenuItem reconnectItem = new JMenuItem(I18nUtils.getString(I18nKeys.INDEX_BOTTOMBAR_RECONNECT));
        reconnectItem.setIcon(AppIcons.REFRESH.get(AppIcons.SIZE_SMALL));
        reconnectItem.addActionListener(e -> reconnectCurrentSession());
        popup.add(reconnectItem);

        JMenuItem reconnectAllItem = new JMenuItem(I18nUtils.getString(I18nKeys.TERMINAL_RECONNECT_ALL_DISCONNECTED));
        reconnectAllItem.setIcon(AppIcons.REFRESH.get(AppIcons.SIZE_SMALL));
        reconnectAllItem.addActionListener(e -> sessionManager.reconnectAllDisconnectedInCurrentFolder());
        popup.add(reconnectAllItem);
        return popup;
    }

    private void showTerminalOptions() {
        if (PopupMenuUtils.shouldBlockPopupReopen(optionsBtn)) {
            return;
        }
        JPopupMenu popup = buildTerminalOptionsPopupMenu();
        PopupMenuUtils.installToggleListener(popup, optionsBtn);
        popup.show(optionsBtn, 0, -popup.getPreferredSize().height);
    }

    private void openSessionByName(String sessionName) {
        if (sessionName == null || sessionName.isBlank()) {
            return;
        }
        String target = sessionName.trim();
        SessionRepository sessionRepo = AppContext.getService(SessionRepository.class);
        if (sessionRepo == null) {
            return;
        }
        for (SessionConfig cfg : sessionRepo.findAll()) {
            if (cfg != null && (target.equals(cfg.getName()) || target.equals(cfg.getDisplayName()))) {
                sessionManager.openTerminalTab(cfg);
                return;
            }
        }
        log.debug("No session configuration found matching name: {}", target);
    }

    // --- 历史命令列表渲染器 ---
    private static class HistoryListCellRenderer extends DefaultListCellRenderer {
        private static final Icon TERMINAL_ICON = AppIcons.TERMINAL.get(14);

        @Override
        public Component getListCellRendererComponent(JList<?> list, Object value, int index, boolean isSelected, boolean cellHasFocus) {
            JLabel label = (JLabel) super.getListCellRendererComponent(list, value, index, isSelected, cellHasFocus);
            label.setIcon(TERMINAL_ICON);
            label.setFont(FontUtils.getTerminalFont(Font.PLAIN, 12.5f));
            label.setBorder(BorderFactory.createEmptyBorder(5, 10, 5, 10));
            String cmd = value != null ? value.toString() : "";
            label.setText(cmd);
            label.setToolTipText(cmd);
            if (isSelected) {
                label.setOpaque(true);
                label.setBackground(ThemeUtils.isDark() ? new Color(0x25, 0x32, 0x4D, 210) : new Color(0xD4, 0xE2, 0xFF, 220));
                label.setForeground(ThemeUtils.isDark() ? Color.WHITE : Color.BLACK);
            } else {
                label.setOpaque(false);
                label.setBackground(list.getBackground());
                label.setForeground(list.getForeground());
            }
            return label;
        }
    }

    // --- 会话列表渲染器 ---
    private static class SessionListCellRenderer extends DefaultListCellRenderer {
        @Override
        public Component getListCellRendererComponent(JList<?> list, Object value, int index, boolean isSelected, boolean cellHasFocus) {
            JLabel label = (JLabel) super.getListCellRendererComponent(list, value, index, isSelected, cellHasFocus);
            label.setBorder(BorderFactory.createEmptyBorder(6, 12, 6, 12));
            return label;
        }
    }
}
