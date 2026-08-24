package com.jgl.bovinishell.ui;

import com.jgl.bovinishell.config.AppConstants;
import com.jgl.bovinishell.config.AppIcons;
import com.jgl.bovinishell.config.I18nKeys;
import com.jgl.bovinishell.config.SessionConfig;
import com.jgl.bovinishell.core.EventBusManager;
import com.jgl.bovinishell.core.event.*;
import com.jgl.bovinishell.core.event.TerminalTabSwitchedEvent;
import com.jgl.bovinishell.core.event.ToggleToolWindowEvent;
import com.jgl.bovinishell.model.TerminalModel;
import com.jgl.bovinishell.model.TerminalTab;
import com.jgl.bovinishell.ui.components.RoundedCardPanel;
import com.jgl.bovinishell.utils.FontUtils;
import com.jgl.bovinishell.utils.I18nUtils;
import com.jgl.bovinishell.utils.PopupMenuUtils;
import com.jgl.bovinishell.utils.ScrollBarUtils;
import com.jgl.bovinishell.utils.ThemeUtils;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import javax.swing.*;
import java.awt.*;
import java.awt.AWTEvent;
import java.awt.event.KeyEvent;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * Swing 版本的终端区域控制器。
 * <p>
 * 负责管理所有打开的 SSH 终端面板（Tabs）及其生命周期，并按照文件夹（Project）进行分组和切换显示。
 * <p>
 * 对应原 JavaFX 的 TerminalAreaController。
 */

public class TerminalAreaController {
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
    private final JButton historyBtn;
    private final JButton optionsBtn;
    private final JButton connectionStatusBtn;
    private final JButton searchBtn;
    // 搜索覆盖层
    private final JPanel searchOverlay;
    private final JTextField searchField;
    private final JLabel searchResultLabel;
    private final JToggleButton searchMatchCaseBtn;
    private final JButton searchPrevBtn;
    private final JButton searchCloseBtn;
    // 历史覆盖层
    private final JPanel historyOverlay;
    private final JList<String> historyListView;
    private final JButton clearHistoryBtn;
    private final JTextField historySearchField;
    // 文件夹标签栏（左侧）
    private final JTabbedPane folderTabbedPane;
    private final Map<String, JList<String>> folderSessionLists = new HashMap<>();
    private final JPanel centerCardPanel;
    // 命令历史
    private final List<String> commandHistory = new ArrayList<>();
    // 核心组件
    private final TerminalModel model;
    private final TerminalSessionManager sessionManager;
    // 连接状态指示色彩常量
    private static final Color STATUS_CONNECTED_GREEN = new Color(0x10, 0xB9, 0x81);
    private static final Color STATUS_DISCONNECTED_RED = new Color(0xEF, 0x44, 0x44);

    // 底部栏显示状态
    private boolean bottomBarVisible = true;
    private boolean searchOverlayVisible = false;
    private int historyIndex = -1;
    private boolean clearAfterSend = true;
    private MainWindow mainWindow;
    private String currentFolder = AppConstants.DEFAULT_FOLDER;
    private final Timer connectionStatusTimer = new Timer(2000, e -> updateConnectionStatus());

    public TerminalAreaController(MainWindow mainWindow) {
        this.mainWindow = mainWindow;
        this.model = new TerminalModel();
        // 初始化 UI 组件
        this.rootPanel = new JPanel(new BorderLayout());
        this.rootPanel.setOpaque(false);
        this.welcomeView = createWelcomeView();
        this.terminalTabbedPane = new JTabbedPane(JTabbedPane.TOP) {
            @Override
            protected void paintComponent(Graphics g) {
                // 1. 在底层统一绘制整条顶栏背景 (从 x=0 到 x=width，高度 30px)，消除空白区发黑与背景断层
                Graphics2D g2 = (Graphics2D) g.create();
                try {
                    int headerH = ThemeUtils.getHeaderHeight();
                    Color cardBg = ThemeUtils.isDark() ? new Color(0x2B, 0x2D, 0x30) : Color.WHITE;
                    g2.setColor(cardBg);
                    g2.fillRect(0, 0, getWidth(), headerH);
                } finally {
                    g2.dispose();
                }
                super.paintComponent(g);
            }

            @Override
            public void paint(Graphics g) {
                super.paint(g);
                // 2. 在所有标签与子组件渲染后，绘制贯穿全宽度的 1px 灰色底部分割线，保证 100% 连贯平直
                Graphics2D g2 = (Graphics2D) g.create();
                try {
                    g2.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
                    g2.setColor(ThemeUtils.getHeaderSeparatorColor());
                    int headerH = ThemeUtils.getHeaderHeight();
                    g2.drawLine(0, headerH - 1, getWidth(), headerH - 1);
                } finally {
                    g2.dispose();
                }
            }
        };
        this.terminalTabbedPane.setOpaque(false);

        // 搜索覆盖层面板（圆角与边框设计）
        this.searchOverlay = new JPanel(new BorderLayout(8, 0)) {
            @Override
            protected void paintComponent(Graphics g) {
                Graphics2D g2 = (Graphics2D) g.create();
                try {
                    g2.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
                    Color bg = ThemeUtils.isDark() ? new Color(0x2B, 0x2D, 0x30) : new Color(0xF2, 0xF3, 0xF5);
                    Color border = ThemeUtils.isDark() ? new Color(0x4E, 0x51, 0x57) : new Color(0xD0, 0xD4, 0xDC);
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
                terminalTabbedPane.setBounds(0, 0, w, h);
                if (searchOverlay != null && searchOverlay.isVisible()) {
                    Dimension pref = searchOverlay.getPreferredSize();
                    int sw = Math.min(w - 32, Math.max(340, pref.width));
                    int sh = 32;
                    int headerH = ThemeUtils.getHeaderHeight();
                    searchOverlay.setBounds(w - sw - 16, headerH + 8, sw, sh);
                }
            }
        };
        this.terminalContentArea.setOpaque(false);
        this.terminalAreaView = new RoundedCardPanel(new BorderLayout());
        this.customTabScrollPane = new JScrollPane();
        this.customTabScrollPane.setOpaque(false);
        this.customTabScrollPane.getViewport().setOpaque(false);
        this.customTabContainer = new JPanel();
        this.customTabContainer.setOpaque(false);
        this.terminalBottomBar = new JPanel(new BorderLayout());
        this.terminalBottomBar.setOpaque(false);
        this.centerCardPanel = new JPanel(new CardLayout());
        this.centerCardPanel.setOpaque(false);
        this.commandInputField = new JTextField();
        this.historyBtn = new JButton();
        this.optionsBtn = new JButton();
        this.connectionStatusBtn = new JButton();
        this.searchBtn = new JButton();
        this.sessionManager = new TerminalSessionManager(model, terminalTabbedPane, mainWindow);
        this.searchField = new JTextField();
        this.searchResultLabel = new JLabel();
        this.searchMatchCaseBtn = new JToggleButton();
        this.searchPrevBtn = new JButton();
        this.searchCloseBtn = new JButton();
        this.historyOverlay = new JPanel(new BorderLayout());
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
        // 文件夹标签栏设置
        folderTabbedPane.setTabLayoutPolicy(JTabbedPane.SCROLL_TAB_LAYOUT);
        folderTabbedPane.addChangeListener(e -> onFolderTabSelectionChanged());
        // 底部命令栏
        commandInputField.putClientProperty("JTextField.placeholderText", "命令输入（1、双击 Ctrl 输入 2、上下键切换）");
        commandInputField.setFont(FontUtils.getUIFont(Font.PLAIN, 12.5f));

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
        connectionStatusBtn.setToolTipText("SSH 未连接 (点击重新连接)");
        updateConnectionStatus();

        searchBtn.setIcon(AppIcons.SEARCH.get(AppIcons.SIZE_MEDIUM));
        searchBtn.putClientProperty("JButton.buttonType", "toolBarButton");
        searchBtn.putClientProperty("JComponent.focusWidth", 0);
        searchBtn.putClientProperty("Component.focusWidth", 0);
        searchBtn.setFocusable(false);
        searchBtn.setFocusPainted(false);
        searchBtn.setToolTipText("搜索终端内容 (Ctrl+F)");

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
        searchMatchCaseBtn.setToolTipText("区分大小写");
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
        searchPrevBtn.setToolTipText("下一个匹配项 (Enter)");
        searchPrevBtn.setPreferredSize(new Dimension(24, 24));
        searchPrevBtn.setMinimumSize(new Dimension(24, 24));
        searchPrevBtn.setMaximumSize(new Dimension(24, 24));
        searchPrevBtn.setMargin(new Insets(0, 0, 0, 0));
        searchPrevBtn.setFocusable(false);
        searchPrevBtn.setFocusPainted(false);

        searchCloseBtn.setIcon(AppIcons.CLOSE_ROUNDED.get(AppIcons.SIZE_TINY));
        searchCloseBtn.putClientProperty("JButton.buttonType", "toolBarButton");
        searchCloseBtn.putClientProperty("JComponent.focusWidth", 0);
        searchCloseBtn.putClientProperty("Component.focusWidth", 0);
        searchCloseBtn.setToolTipText(I18nUtils.getString(I18nKeys.INDEX_SEARCH_CLOSE) + " (Esc)");
        searchCloseBtn.setPreferredSize(new Dimension(24, 24));
        searchCloseBtn.setMinimumSize(new Dimension(24, 24));
        searchCloseBtn.setMaximumSize(new Dimension(24, 24));
        searchCloseBtn.setMargin(new Insets(0, 0, 0, 0));
        searchCloseBtn.setFocusable(false);
        searchCloseBtn.setFocusPainted(false);

        // 历史覆盖层
        historyOverlay.setVisible(false);
        historyListView.setModel(new DefaultListModel<>());
        clearHistoryBtn.setText(I18nUtils.getString(I18nKeys.INDEX_HISTORY_CLEAR));
        historySearchField.putClientProperty("JTextField.placeholderText", I18nUtils.getString(I18nKeys.INDEX_HISTORY_SEARCH));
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
        gbc.insets = new Insets(0, 2, 0, 4);
        searchControls.add(searchCloseBtn, gbc);

        searchOverlay.add(searchField, BorderLayout.CENTER);
        searchOverlay.add(searchControls, BorderLayout.EAST);

        // 终端区域视图（包含终端内容、底部栏）
        terminalAreaView.add(terminalContentArea, BorderLayout.CENTER);
        terminalAreaView.add(terminalBottomBar, BorderLayout.SOUTH);

        // 底部栏布局 (参考图一)
        JPanel bottomBarLeft = new JPanel(new BorderLayout());
        bottomBarLeft.setOpaque(false);
        bottomBarLeft.add(commandInputField, BorderLayout.CENTER);

        JPanel bottomBarRight = new JPanel(new FlowLayout(FlowLayout.RIGHT, 6, 0));
        bottomBarRight.setOpaque(false);
        bottomBarRight.add(historyBtn);
        bottomBarRight.add(optionsBtn);
        bottomBarRight.add(connectionStatusBtn);
        bottomBarRight.add(searchBtn);

        terminalBottomBar.add(bottomBarLeft, BorderLayout.CENTER);
        terminalBottomBar.add(bottomBarRight, BorderLayout.EAST);
        terminalBottomBar.setBorder(BorderFactory.createEmptyBorder(6, 12, 6, 12));

        // 历史覆盖层布局
        JPanel historyTop = new JPanel(new BorderLayout());
        historyTop.add(historySearchField, BorderLayout.CENTER);
        historyTop.add(clearHistoryBtn, BorderLayout.EAST);
        historyOverlay.add(historyTop, BorderLayout.NORTH);
        historyOverlay.add(new JScrollPane(historyListView), BorderLayout.CENTER);
        historyOverlay.setBorder(BorderFactory.createCompoundBorder(
                BorderFactory.createMatteBorder(0, 0, 1, 0, UIManager.getColor("Separator.foreground")),
                BorderFactory.createEmptyBorder(4, 8, 4, 8)
        ));

        // 中心卡片区域布局
        centerCardPanel.add(welcomeView, "welcome");
        centerCardPanel.add(terminalAreaView, "terminal");
        // 根面板布局
        rootPanel.setLayout(new BorderLayout());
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
        };
        JLabel descLabel = new JLabel(I18nUtils.getString(I18nKeys.INDEX_WELCOME_DESC));
        descLabel.setFont(descLabel.getFont().deriveFont(14f));
        descLabel.setForeground(UIManager.getColor("Label.disabledForeground"));
        descLabel.setHorizontalAlignment(SwingConstants.CENTER);
        JButton newSessionBtn = new JButton(I18nUtils.getString(I18nKeys.INDEX_DIALOG_TITLE));
        newSessionBtn.setPreferredSize(new Dimension(200, 40));
        newSessionBtn.addActionListener(e -> showNewSessionDialog());
        panel.add(descLabel);
        panel.add(newSessionBtn);
        return panel;
    }

    private void addDefaultFolder() {
        String defaultFolder = AppConstants.DEFAULT_FOLDER;
        JPanel folderPanel = createFolderPanel(defaultFolder);
        folderTabbedPane.addTab(I18nUtils.getString(I18nKeys.INDEX_FOLDER_DEFAULT), folderPanel);
        folderSessionLists.put(defaultFolder, (JList<String>) ((JScrollPane) ((BorderLayout) folderPanel.getLayout()).getLayoutComponent(BorderLayout.CENTER)).getViewport().getView());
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
        sessionList.addMouseListener(new java.awt.event.MouseAdapter() {
            @Override
            public void mouseClicked(java.awt.event.MouseEvent e) {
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
        commandInputField.addKeyListener(new java.awt.event.KeyAdapter() {
            @Override
            public void keyPressed(KeyEvent e) {
                if (e.getKeyCode() == KeyEvent.VK_UP) {
                    if (!commandHistory.isEmpty()) {
                        if (historyIndex < commandHistory.size() - 1) {
                            historyIndex++;
                            commandInputField.setText(commandHistory.get(historyIndex));
                        }
                    }
                } else if (e.getKeyCode() == KeyEvent.VK_DOWN) {
                    if (!commandHistory.isEmpty()) {
                        if (historyIndex > 0) {
                            historyIndex--;
                            commandInputField.setText(commandHistory.get(historyIndex));
                        } else if (historyIndex == 0) {
                            historyIndex = -1;
                            commandInputField.setText("");
                        }
                    }
                }
            }
        });
        // 全局按键监听（双击 Ctrl 聚焦输入框、Ctrl+F/Cmd+F 打开搜索、Esc 关闭搜索）
        Toolkit.getDefaultToolkit().addAWTEventListener(event -> {
            if (event instanceof KeyEvent ke) {
                if (ke.getID() == KeyEvent.KEY_PRESSED) {
                    if (ke.getKeyCode() == KeyEvent.VK_CONTROL) {
                        long currentTime = System.currentTimeMillis();
                        Long lastTime = (Long) commandInputField.getClientProperty("lastCtrlTime");
                        if (lastTime != null && (currentTime - lastTime < 300)) {
                            SwingUtilities.invokeLater(() -> {
                                if (!bottomBarVisible) {
                                    toggleBottomBar();
                                }
                                commandInputField.requestFocusInWindow();
                            });
                            commandInputField.putClientProperty("lastCtrlTime", 0L);
                        } else {
                            commandInputField.putClientProperty("lastCtrlTime", currentTime);
                        }
                    } else if (ke.getKeyCode() == KeyEvent.VK_F && (ke.isControlDown() || ke.isMetaDown())) {
                        if (terminalAreaView.isShowing()) {
                            SwingUtilities.invokeLater(this::toggleSearchOverlay);
                            ke.consume();
                        }
                    } else if (ke.getKeyCode() == KeyEvent.VK_ESCAPE && searchOverlayVisible) {
                        SwingUtilities.invokeLater(this::hideSearchOverlay);
                        ke.consume();
                    }
                }
            }
        }, AWTEvent.KEY_EVENT_MASK);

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
        searchField.getDocument().addDocumentListener(new javax.swing.event.DocumentListener() {
            @Override
            public void insertUpdate(javax.swing.event.DocumentEvent e) {
                performSearch();
            }

            @Override
            public void removeUpdate(javax.swing.event.DocumentEvent e) {
                performSearch();
            }

            @Override
            public void changedUpdate(javax.swing.event.DocumentEvent e) {
                performSearch();
            }
        });
        // 搜索框回车与快捷键
        searchField.addKeyListener(new java.awt.event.KeyAdapter() {
            @Override
            public void keyPressed(KeyEvent e) {
                if (e.getKeyCode() == KeyEvent.VK_ENTER) {
                    if (e.isShiftDown()) {
                        navigateSearch(-1);
                    } else {
                        navigateSearch(1);
                    }
                    e.consume();
                } else if (e.getKeyCode() == KeyEvent.VK_ESCAPE) {
                    hideSearchOverlay();
                    e.consume();
                }
            }
        });
        // 搜索导航按钮
        searchPrevBtn.addActionListener(e -> navigateSearch(1));

        // 历史清除
        clearHistoryBtn.addActionListener(e -> clearHistory());
        // 历史搜索过滤
        historySearchField.getDocument().addDocumentListener(new javax.swing.event.DocumentListener() {
            @Override
            public void insertUpdate(javax.swing.event.DocumentEvent e) {
                filterHistory();
            }

            @Override
            public void removeUpdate(javax.swing.event.DocumentEvent e) {
                filterHistory();
            }

            @Override
            public void changedUpdate(javax.swing.event.DocumentEvent e) {
                filterHistory();
            }
        });
        // 历史双击发送
        historyListView.addMouseListener(new java.awt.event.MouseAdapter() {
            @Override
            public void mouseClicked(java.awt.event.MouseEvent e) {
                if (e.getClickCount() == 2) {
                    String selected = historyListView.getSelectedValue();
                    if (selected != null) {
                        commandInputField.setText(selected);
                        hideHistoryOverlay();
                    }
                }
            }
        });
        // 快捷键绑定
        setupKeyBindings();
    }

    private void setupKeyBindings() {
        // Ctrl+F / Cmd+F 打开搜索
        KeyStroke ctrlF = KeyStroke.getKeyStroke(KeyEvent.VK_F, Toolkit.getDefaultToolkit().getMenuShortcutKeyMaskEx());
        commandInputField.getInputMap(JComponent.WHEN_FOCUSED).put(ctrlF, "openSearch");
        commandInputField.getActionMap().put("openSearch", new AbstractAction() {
            @Override
            public void actionPerformed(java.awt.event.ActionEvent e) {
                toggleSearchOverlay();
            }
        });
        // ESC 关闭覆盖层
        KeyStroke esc = KeyStroke.getKeyStroke(KeyEvent.VK_ESCAPE, 0);
        for (JComponent comp : new JComponent[]{commandInputField, searchField, historySearchField}) {
            comp.getInputMap(JComponent.WHEN_FOCUSED).put(esc, "closeOverlay");
            comp.getActionMap().put("closeOverlay", new AbstractAction() {
                @Override
                public void actionPerformed(java.awt.event.ActionEvent e) {
                    hideSearchOverlay();
                    hideHistoryOverlay();
                }
            });
        }
    }

    private void subscribeEvents() {
        EventBusManager.subscribe(OpenSessionEvent.class, this::onOpenSession);
        EventBusManager.subscribe(ShowExplorerViewEvent.class, this::onShowExplorerView);
        EventBusManager.subscribe(MountSftpEvent.class, this::onMountSftp);
        EventBusManager.subscribe(OpenDetailedSystemInfoEvent.class, this::onOpenDetailedSystemInfo);
        EventBusManager.subscribe(SendCommandEvent.class, event -> {
            SwingUtilities.invokeLater(() -> {
                if (event.getTarget() == SendCommandEvent.Target.ALL_SESSIONS) {
                    sessionManager.sendCommandToAll(event.getCommand());
                } else {
                    sessionManager.sendCommandToCurrent(event.getCommand());
                }
            });
        });
        EventBusManager.subscribe(FolderSwitchedEvent.class, this::onFolderSwitched);
        EventBusManager.subscribe(SshSessionStatusEvent.class, event -> updateConnectionStatus());
        EventBusManager.subscribe(SessionSwitchedEvent.class, event -> updateConnectionStatus());
        EventBusManager.subscribe(TerminalTabSwitchedEvent.class, event -> updateConnectionStatus());
    }

    private void onFolderSwitched(FolderSwitchedEvent event) {
        String folderName = event.getFolderName();
        switchFolder(folderName);
    }

    // --- 公共方法 ---
    public String getCurrentFolder() {
        return currentFolder;
    }

    public void switchFolder(String folderName) {
        if (!folderName.equals(this.currentFolder)) {
            this.currentFolder = folderName;
            model.setCurrentFolder(folderName);
            model.openFolder(folderName);
        }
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

    public void showWelcomeView() {
        CardLayout cl = (CardLayout) centerCardPanel.getLayout();
        cl.show(centerCardPanel, "welcome");
    }

    public void showTerminalView() {
        CardLayout cl = (CardLayout) centerCardPanel.getLayout();
        cl.show(centerCardPanel, "terminal");
    }

    public void showNewSessionDialog() {
        EventBusManager.post(new OpenNewSessionDialogEvent());
    }

    // --- 事件处理 ---
    private void onOpenSession(OpenSessionEvent event) {
        showTerminalView();
        updateConnectionStatus();
    }

    private void onShowExplorerView(ShowExplorerViewEvent event) {
        // TODO: 显示 SFTP 文件浏览器
        log.info("Show explorer view: {}", event.getViewType());
    }

    private void onMountSftp(MountSftpEvent event) {
        // TODO: 挂载 SFTP
        log.info("Mount SFTP for SSH service");
    }

    private void onOpenDetailedSystemInfo(OpenDetailedSystemInfoEvent event) {
        // TODO: 打开系统信息详情
        log.info("Open detailed system info for: {}", event.getIp());
    }

    private void onTabSelectionChanged() {
        int index = terminalTabbedPane.getSelectedIndex();
        if (index >= 0 && index < terminalTabbedPane.getTabCount()) {
            Component comp = terminalTabbedPane.getComponentAt(index);
            if (comp instanceof SwingTerminalPanel) {
                ((SwingTerminalPanel) comp).requestFocusInWindow();
                TerminalTab tab = model.getTabByPanel((SwingTerminalPanel) comp);
                if (tab != null) {
                    EventBusManager.post(new TerminalTabSwitchedEvent(tab.getId()));
                }
            }
        } else {
            EventBusManager.post(new TerminalTabSwitchedEvent(null));
        }
        if (searchOverlayVisible && searchOverlay.isVisible()) {
            performSearch();
        }
        updateConnectionStatus();
        terminalTabbedPane.repaint();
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
    private void sendCurrentCommand() {
        String cmd = commandInputField.getText().trim();
        if (!cmd.isEmpty()) {
            sessionManager.sendCommandToCurrent(cmd);
            addToHistory(cmd);
            if (clearAfterSend) {
                commandInputField.setText("");
            }
        }
    }

    private void toggleBottomBar() {
        // 触发命令编辑器的显示/隐藏，而不是隐藏输入框本身
        EventBusManager.post(new ToggleToolWindowEvent("CommandEditor"));
    }

    private void toggleSearchOverlay() {
        searchOverlayVisible = !searchOverlayVisible;
        searchOverlay.setVisible(searchOverlayVisible);
        if (searchOverlayVisible) {
            terminalContentArea.revalidate();
            terminalContentArea.repaint();
            SwingUtilities.invokeLater(() -> {
                searchField.requestFocusInWindow();
                searchField.selectAll();
                performSearch();
            });
        } else {
            hideSearchOverlay();
        }
    }

    private void hideSearchOverlay() {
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

    private void toggleHistoryOverlay() {
        if (PopupMenuUtils.shouldBlockPopupReopen(historyBtn)) {
            return;
        }
        JPopupMenu popup = new JPopupMenu();
        PopupMenuUtils.installToggleListener(popup, historyBtn);
        popup.setLayout(new BorderLayout());
        popup.setPreferredSize(new Dimension(500, 250));
        // 顶部列表
        historyListView.setSelectionMode(ListSelectionModel.SINGLE_SELECTION);
        JScrollPane scrollPane = new JScrollPane(historyListView);
        ScrollBarUtils.applyIdeaScrollBar(scrollPane);
        popup.add(scrollPane, BorderLayout.CENTER);
        // 底部控制区
        JPanel bottomPanel = new JPanel(new BorderLayout());
        bottomPanel.setBorder(BorderFactory.createEmptyBorder(8, 8, 8, 8));
        JPanel controls = new JPanel(new BorderLayout());
        JLabel hintLabel = new JLabel("按左右方向键选择字段");
        hintLabel.setForeground(new Color(0x4C, 0xAF, 0x50)); // 绿色文本
        hintLabel.setFont(hintLabel.getFont().deriveFont(12f));
        clearHistoryBtn.setText("清空列表");
        controls.add(hintLabel, BorderLayout.WEST);
        controls.add(clearHistoryBtn, BorderLayout.EAST);
        bottomPanel.add(controls, BorderLayout.NORTH);
        bottomPanel.add(Box.createVerticalStrut(8), BorderLayout.CENTER);
        historySearchField.putClientProperty("JTextField.placeholderText", "搜索历史记录（模糊匹配）...");
        bottomPanel.add(historySearchField, BorderLayout.SOUTH);
        popup.add(bottomPanel, BorderLayout.SOUTH);
        updateHistoryList();
        popup.show(historyBtn, 0, -250);
        SwingUtilities.invokeLater(historySearchField::requestFocusInWindow);
    }

    private void hideHistoryOverlay() {
        // JPopupMenu 会自动隐藏，此处保留方法以防其他地方调用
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

    private void addToHistory(String cmd) {
        if (cmd.isEmpty()) return;
        // 避免重复
        commandHistory.remove(cmd);
        commandHistory.add(0, cmd);
        if (commandHistory.size() > 1000) {
            commandHistory.remove(commandHistory.size() - 1);
        }
        historyIndex = -1;
        updateHistoryList();
    }

    private void updateHistoryList() {
        DefaultListModel<String> model = (DefaultListModel<String>) historyListView.getModel();
        model.clear();
        for (String cmd : commandHistory) {
            model.addElement(cmd);
        }
    }

    private void filterHistory() {
        String filter = historySearchField.getText().toLowerCase();
        DefaultListModel<String> model = (DefaultListModel<String>) historyListView.getModel();
        model.clear();
        for (String cmd : commandHistory) {
            if (filter.isEmpty() || cmd.toLowerCase().contains(filter)) {
                model.addElement(cmd);
            }
        }
    }

    private void clearHistory() {
        commandHistory.clear();
        updateHistoryList();
    }

    private void reconnectCurrentSession() {
        sessionManager.reconnectCurrentTab();
        updateConnectionStatus();
    }

    /**
     * 更新当前活动终端会话的 SSH 连接状态与闪电图标指示颜色
     */
    public void updateConnectionStatus() {
        SwingUtilities.invokeLater(() -> {
            SwingTerminalPanel currentPanel = sessionManager.getCurrentTerminalPanel();
            boolean connected = currentPanel != null && currentPanel.isConnected();
            if (connected) {
                connectionStatusBtn.setIcon(AppIcons.FLASH.get(AppIcons.SIZE_MEDIUM, STATUS_CONNECTED_GREEN));
                connectionStatusBtn.setToolTipText("SSH 已连接 (点击重新连接)");
            } else {
                connectionStatusBtn.setIcon(AppIcons.FLASH.get(AppIcons.SIZE_MEDIUM, STATUS_DISCONNECTED_RED));
                connectionStatusBtn.setToolTipText("SSH 未连接 (点击重新连接)");
            }
            connectionStatusBtn.revalidate();
            connectionStatusBtn.repaint();
        });
    }

    private void showTerminalOptions() {
        if (PopupMenuUtils.shouldBlockPopupReopen(optionsBtn)) {
            return;
        }
        JPopupMenu popup = new JPopupMenu();
        PopupMenuUtils.installToggleListener(popup, optionsBtn);
        JCheckBoxMenuItem clearItem = new JCheckBoxMenuItem("发送后清空", clearAfterSend);
        clearItem.addActionListener(e -> clearAfterSend = clearItem.isSelected());
        popup.add(clearItem);
        popup.addSeparator();
        JMenuItem reconnectItem = new JMenuItem("重连当前会话");
        reconnectItem.setIcon(AppIcons.REFRESH.get(AppIcons.SIZE_SMALL));
        reconnectItem.addActionListener(e -> reconnectCurrentSession());
        popup.add(reconnectItem);
        popup.show(optionsBtn, 0, -popup.getPreferredSize().height);
    }

    private void openSessionByName(String sessionName) {
        // TODO: 根据名称查找配置并打开
        log.info("Open session by name: {}", sessionName);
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
