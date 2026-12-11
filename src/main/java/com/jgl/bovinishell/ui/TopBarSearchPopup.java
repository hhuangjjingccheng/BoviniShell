package com.jgl.bovinishell.ui;

import com.formdev.flatlaf.FlatClientProperties;
import com.jgl.bovinishell.config.AppConstants;
import com.jgl.bovinishell.config.AppIcons;
import com.jgl.bovinishell.config.I18nKeys;
import com.jgl.bovinishell.config.SessionConfig;
import com.jgl.bovinishell.core.AppContext;
import com.jgl.bovinishell.core.EventBusManager;
import com.jgl.bovinishell.core.event.OpenSessionEvent;
import com.jgl.bovinishell.core.event.ShowExplorerViewEvent;
import com.jgl.bovinishell.model.AreaType;
import com.jgl.bovinishell.repository.SessionRepository;
import com.jgl.bovinishell.service.SessionHierarchyService;
import com.jgl.bovinishell.ui.components.FileNameFuzzySearchSupport;
import com.jgl.bovinishell.ui.dialog.DialogWallpaperSupport;
import com.jgl.bovinishell.utils.FontUtils;
import com.jgl.bovinishell.utils.I18nUtils;
import com.jgl.bovinishell.utils.PinyinUtils;
import com.jgl.bovinishell.utils.ScrollBarUtils;
import com.jgl.bovinishell.utils.ThemeUtils;
import com.jgl.bovinishell.utils.ToastUtils;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import javax.swing.BorderFactory;
import javax.swing.DefaultListModel;
import javax.swing.Icon;
import javax.swing.JButton;
import javax.swing.JComponent;
import javax.swing.JLabel;
import javax.swing.JList;
import javax.swing.JMenuItem;
import javax.swing.JPanel;
import javax.swing.JPopupMenu;
import javax.swing.JScrollPane;
import javax.swing.JTextField;
import javax.swing.JWindow;
import javax.swing.KeyStroke;
import javax.swing.ListCellRenderer;
import javax.swing.ListSelectionModel;
import javax.swing.SwingConstants;
import javax.swing.SwingUtilities;
import javax.swing.UIManager;
import javax.swing.border.EmptyBorder;
import javax.swing.event.DocumentEvent;
import javax.swing.event.DocumentListener;
import java.awt.AWTEvent;
import java.awt.BorderLayout;
import java.awt.CardLayout;
import java.awt.Color;
import java.awt.Component;
import java.awt.Cursor;
import java.awt.Dimension;
import java.awt.Font;
import java.awt.Graphics;
import java.awt.Graphics2D;
import java.awt.GraphicsConfiguration;
import java.awt.GridBagLayout;
import java.awt.Insets;
import java.awt.Point;
import java.awt.Rectangle;
import java.awt.RenderingHints;
import java.awt.Toolkit;
import java.awt.Window;
import java.awt.event.AWTEventListener;
import java.awt.event.ComponentAdapter;
import java.awt.event.ComponentEvent;
import java.awt.event.ComponentListener;
import java.awt.event.KeyAdapter;
import java.awt.event.KeyEvent;
import java.awt.event.MouseAdapter;
import java.awt.event.MouseEvent;
import java.awt.event.MouseMotionAdapter;
import java.awt.event.WindowAdapter;
import java.awt.event.WindowEvent;
import java.awt.event.WindowFocusListener;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.function.Function;

/**
 * 顶栏全局快速搜索浮窗 (TopBarSearchPopup)
 * <p>
 * 对标 JetBrains IntelliJ IDEA New UI 顶栏 Search Everywhere 交互规范：
 * <ul>
 *     <li>检索所有项目名称与会话名称（支持模糊子序列、空格多词、拼音首字母与主机地址匹配）；</li>
 *     <li>点击会话名称（或回车）直接切换至对应项目并建立连接；</li>
 *     <li>点击项目名称（或回车）弹出二级操作选择菜单：「打开项目」/「连接项目所有会话」。</li>
 * </ul>
 */
public class TopBarSearchPopup extends JWindow implements ThemeRefreshable {
    private static final Logger log = LoggerFactory.getLogger(TopBarSearchPopup.class);

    static final int POPUP_WIDTH = 440;
    private static final int SEARCH_HEADER_HEIGHT = 42;
    private static final int FOOTER_HEIGHT = 28;
    private static final int SECTION_HEADER_HEIGHT = 24;
    private static final int PROJECT_ROW_HEIGHT = 36;
    private static final int SESSION_ROW_HEIGHT = 38;
    private static final int MAX_LIST_HEIGHT = 310;
    private static final int EMPTY_PANEL_HEIGHT = 86;
    private static final int SCREEN_EDGE_MARGIN = 10;
    private static final int POPUP_OFFSET_Y = 6;
    private static final String CARD_LIST = "list";
    private static final String CARD_EMPTY = "empty";

    public enum EntryType {
        HEADER,
        PROJECT,
        SESSION
    }

    /**
     * 快速搜索结果条目不可变值对象。
     */
    public record SearchEntry(
            EntryType type,
            String title,
            String subtitle,
            String projectName,
            SessionConfig session,
            int sessionCount,
            int score,
            int[] matchedIndices
    ) {
        public boolean isSelectable() {
            return type == EntryType.PROJECT || type == EntryType.SESSION;
        }
    }

    private final MainWindow mainWindow;
    private final JComponent invoker;
    private final Function<String, Icon> projectAvatarProvider;

    private JPanel contentCard;
    private JPanel searchHeaderPanel;
    private JLabel searchIconLabel;
    private JTextField searchField;
    private JLabel countBadgeLabel;
    private JButton clearBtn;
    private JPanel centerCardPanel;
    private CardLayout centerCardLayout;
    private DefaultListModel<SearchEntry> listModel;
    private JList<SearchEntry> resultList;
    private JScrollPane scrollPane;
    private JLabel emptyLabel;
    private JPanel footerPanel;
    private JLabel footerHintLabel;
    private JPopupMenu activeProjectActionMenu;

    private List<String> cachedProjects = List.of();
    private List<SessionConfig> cachedSessions = List.of();
    private AWTEventListener globalClickListener;
    private ComponentListener ownerComponentListener;
    private WindowFocusListener windowFocusListener;
    private final Runnable wallpaperChangeListener = this::repaint;

    public TopBarSearchPopup(MainWindow mainWindow,
                             JComponent invoker,
                             Function<String, Icon> projectAvatarProvider) {
        super(mainWindow);
        this.mainWindow = mainWindow;
        this.invoker = invoker;
        this.projectAvatarProvider = projectAvatarProvider;

        setBackground(new Color(0, 0, 0, 0));
        setFocusableWindowState(true);
        setAutoRequestFocus(true);
        getRootPane().setOpaque(false);
        getRootPane().setBorder(null);
        if (getLayeredPane() != null) {
            getLayeredPane().setOpaque(false);
        }

        initComponents();
        initListeners();
        AreaWallpaperRenderer.forArea(AreaType.FLOATING_POPOVER)
                .addChangeListener(wallpaperChangeListener);
    }

    private void initComponents() {
        contentCard = new JPanel(new BorderLayout()) {
            @Override
            protected void paintComponent(Graphics g) {
                Graphics2D g2 = (Graphics2D) g.create();
                try {
                    int arc = ThemeUtils.getCardArc();
                    DialogWallpaperSupport.paintPopupCardBackground(g2, getWidth(), getHeight(), arc, ThemeUtils.isDark());
                } finally {
                    g2.dispose();
                }
                super.paintComponent(g);
            }

            @Override
            protected void paintChildren(Graphics g) {
                Graphics2D g2 = (Graphics2D) g.create();
                try {
                    int w = getWidth();
                    int h = getHeight();
                    if (w > 0 && h > 0) {
                        g2.clip(ThemeUtils.createCardClip(w, h, ThemeUtils.getCardArc()));
                    }
                    super.paintChildren(g2);
                } finally {
                    g2.dispose();
                }
            }
        };
        contentCard.setOpaque(false);

        // 1. 顶部搜索输入框区域
        searchHeaderPanel = new JPanel(new BorderLayout(8, 0));
        searchHeaderPanel.setOpaque(false);
        searchHeaderPanel.setPreferredSize(new Dimension(POPUP_WIDTH, SEARCH_HEADER_HEIGHT));
        searchHeaderPanel.setBorder(BorderFactory.createCompoundBorder(
                ThemeUtils.createDynamicMatteBorder(0, 0, 1, 0, ThemeUtils::getHeaderSeparatorColor),
                new EmptyBorder(0, 12, 0, 10)
        ));

        searchIconLabel = new JLabel(AppIcons.SEARCH.get(AppIcons.SIZE_SMALL));
        searchIconLabel.setOpaque(false);
        searchHeaderPanel.add(searchIconLabel, BorderLayout.WEST);

        searchField = new JTextField();
        searchField.setOpaque(false);
        searchField.setBorder(BorderFactory.createEmptyBorder(4, 0, 4, 0));
        searchField.setFont(FontUtils.getUIFont(Font.PLAIN, 13f));
        searchField.putClientProperty(FlatClientProperties.PLACEHOLDER_TEXT,
                I18nUtils.getString(I18nKeys.TOPBAR_SEARCH_PLACEHOLDER));
        searchHeaderPanel.add(searchField, BorderLayout.CENTER);

        JPanel trailingPanel = new JPanel(new BorderLayout(4, 0));
        trailingPanel.setOpaque(false);

        countBadgeLabel = new JLabel();
        countBadgeLabel.setFont(FontUtils.getUIFont(Font.PLAIN, 11f));
        countBadgeLabel.setForeground(UIManager.getColor("Label.disabledForeground"));
        trailingPanel.add(countBadgeLabel, BorderLayout.WEST);

        clearBtn = new JButton(AppIcons.CLOSE_ROUNDED.get(AppIcons.SIZE_TINY));
        clearBtn.putClientProperty("JButton.buttonType", "toolBarButton");
        clearBtn.putClientProperty(FlatClientProperties.STYLE, "arc: 6; margin: 2,2,2,2;");
        clearBtn.setFocusable(false);
        clearBtn.setOpaque(false);
        clearBtn.setVisible(false);
        clearBtn.setPreferredSize(new Dimension(20, 20));
        clearBtn.setCursor(Cursor.getPredefinedCursor(Cursor.HAND_CURSOR));
        clearBtn.addActionListener(e -> {
            searchField.setText("");
            searchField.requestFocusInWindow();
        });
        trailingPanel.add(clearBtn, BorderLayout.EAST);
        searchHeaderPanel.add(trailingPanel, BorderLayout.EAST);

        contentCard.add(searchHeaderPanel, BorderLayout.NORTH);

        // 2. 中间检索结果列表 + 空状态切换
        centerCardLayout = new CardLayout();
        centerCardPanel = new JPanel(centerCardLayout);
        centerCardPanel.setOpaque(false);

        listModel = new DefaultListModel<>();
        resultList = new JList<>(listModel);
        resultList.setOpaque(false);
        resultList.setFocusable(false);
        resultList.setSelectionMode(ListSelectionModel.SINGLE_SELECTION);
        resultList.setCellRenderer(new SearchResultCellRenderer());
        resultList.setBorder(new EmptyBorder(4, 6, 4, 6));

        scrollPane = new JScrollPane(resultList);
        scrollPane.setOpaque(false);
        scrollPane.getViewport().setOpaque(false);
        scrollPane.setBorder(BorderFactory.createEmptyBorder());
        scrollPane.setHorizontalScrollBarPolicy(JScrollPane.HORIZONTAL_SCROLLBAR_NEVER);
        scrollPane.setVerticalScrollBarPolicy(JScrollPane.VERTICAL_SCROLLBAR_AS_NEEDED);
        ScrollBarUtils.applyIdeaScrollBar(scrollPane);
        centerCardPanel.add(scrollPane, CARD_LIST);

        JPanel emptyPanel = new JPanel(new GridBagLayout());
        emptyPanel.setOpaque(false);
        emptyPanel.setPreferredSize(new Dimension(POPUP_WIDTH, EMPTY_PANEL_HEIGHT));
        emptyLabel = new JLabel(I18nUtils.getString(I18nKeys.TOPBAR_SEARCH_EMPTY));
        emptyLabel.setFont(FontUtils.getUIFont(Font.PLAIN, 12.5f));
        emptyLabel.setForeground(UIManager.getColor("Label.disabledForeground"));
        emptyPanel.add(emptyLabel);
        centerCardPanel.add(emptyPanel, CARD_EMPTY);

        contentCard.add(centerCardPanel, BorderLayout.CENTER);

        // 3. 底部快捷键与交互提示栏
        footerPanel = new JPanel(new BorderLayout());
        footerPanel.setOpaque(false);
        footerPanel.setPreferredSize(new Dimension(POPUP_WIDTH, FOOTER_HEIGHT));
        footerPanel.setBorder(BorderFactory.createCompoundBorder(
                ThemeUtils.createDynamicMatteBorder(1, 0, 0, 0, ThemeUtils::getHeaderSeparatorColor),
                new EmptyBorder(0, 12, 0, 12)
        ));
        footerHintLabel = new JLabel(I18nUtils.getString(I18nKeys.TOPBAR_SEARCH_FOOTER_HINT));
        footerHintLabel.setFont(FontUtils.getUIFont(Font.PLAIN, 11f));
        footerHintLabel.setForeground(UIManager.getColor("Label.disabledForeground"));
        footerPanel.add(footerHintLabel, BorderLayout.WEST);
        contentCard.add(footerPanel, BorderLayout.SOUTH);

        setContentPane(contentCard);

        getRootPane().registerKeyboardAction(
                e -> handleEscapeAction(),
                KeyStroke.getKeyStroke(KeyEvent.VK_ESCAPE, 0),
                JComponent.WHEN_IN_FOCUSED_WINDOW
        );
    }

    private void initListeners() {
        searchField.getDocument().addDocumentListener(new DocumentListener() {
            @Override
            public void insertUpdate(DocumentEvent e) {
                onQueryChanged();
            }

            @Override
            public void removeUpdate(DocumentEvent e) {
                onQueryChanged();
            }

            @Override
            public void changedUpdate(DocumentEvent e) {
                onQueryChanged();
            }
        });

        searchField.addKeyListener(new KeyAdapter() {
            @Override
            public void keyPressed(KeyEvent e) {
                int code = e.getKeyCode();
                if (code == KeyEvent.VK_DOWN) {
                    moveSelection(1);
                    e.consume();
                } else if (code == KeyEvent.VK_UP) {
                    moveSelection(-1);
                    e.consume();
                } else if (code == KeyEvent.VK_ENTER) {
                    activateSelectedEntry(null);
                    e.consume();
                } else if (code == KeyEvent.VK_ESCAPE) {
                    handleEscapeAction();
                    e.consume();
                }
            }
        });

        resultList.addMouseMotionListener(new MouseMotionAdapter() {
            @Override
            public void mouseMoved(MouseEvent e) {
                int idx = resultList.locationToIndex(e.getPoint());
                Rectangle bounds = idx >= 0 ? resultList.getCellBounds(idx, idx) : null;
                if (idx >= 0 && bounds != null && bounds.contains(e.getPoint())) {
                    SearchEntry entry = listModel.getElementAt(idx);
                    if (entry != null && entry.isSelectable()) {
                        if (resultList.getSelectedIndex() != idx) {
                            resultList.setSelectedIndex(idx);
                        }
                        resultList.setCursor(Cursor.getPredefinedCursor(Cursor.HAND_CURSOR));
                        return;
                    }
                }
                resultList.setCursor(Cursor.getDefaultCursor());
            }
        });

        resultList.addMouseListener(new MouseAdapter() {
            @Override
            public void mousePressed(MouseEvent e) {
                if (!SwingUtilities.isLeftMouseButton(e)) {
                    return;
                }
                int idx = resultList.locationToIndex(e.getPoint());
                Rectangle bounds = idx >= 0 ? resultList.getCellBounds(idx, idx) : null;
                if (idx >= 0 && bounds != null && bounds.contains(e.getPoint())) {
                    SearchEntry entry = listModel.getElementAt(idx);
                    if (entry != null && entry.isSelectable()) {
                        resultList.setSelectedIndex(idx);
                        activateEntry(entry, e.getPoint(), bounds);
                    }
                }
            }
        });

        globalClickListener = event -> {
            if (event instanceof MouseEvent me && me.getID() == MouseEvent.MOUSE_PRESSED && isVisible()) {
                if (isEventInsideActiveProjectMenu(me.getComponent())) {
                    return;
                }
                Point screenPt = me.getLocationOnScreen();
                if (!getBounds().contains(screenPt) && !isPointInInvoker(screenPt)) {
                    hidePopup();
                }
            }
        };

        ownerComponentListener = new ComponentAdapter() {
            @Override
            public void componentMoved(ComponentEvent e) {
                if (isVisible()) {
                    updatePosition();
                }
            }

            @Override
            public void componentResized(ComponentEvent e) {
                if (isVisible()) {
                    updatePosition();
                }
            }
        };

        windowFocusListener = new WindowAdapter() {
            @Override
            public void windowLostFocus(WindowEvent e) {
                if (!isVisible()) {
                    return;
                }
                Window opposite = e.getOppositeWindow();
                if (opposite == null) {
                    // 切换至外部系统应用时自动收起搜索浮窗
                    hidePopup();
                }
            }
        };
        addWindowFocusListener(windowFocusListener);

        Window owner = getOwner();
        if (owner != null) {
            owner.addComponentListener(ownerComponentListener);
        }
    }

    private boolean isEventInsideActiveProjectMenu(Component comp) {
        if (activeProjectActionMenu == null || !activeProjectActionMenu.isVisible() || comp == null) {
            return false;
        }
        return comp == activeProjectActionMenu
                || SwingUtilities.isDescendingFrom(comp, activeProjectActionMenu);
    }

    private boolean isPointInInvoker(Point screenPoint) {
        if (invoker == null || !invoker.isShowing()) {
            return false;
        }
        Point loc = invoker.getLocationOnScreen();
        Rectangle rect = new Rectangle(loc.x, loc.y, invoker.getWidth(), invoker.getHeight());
        return rect.contains(screenPoint);
    }

    private void handleEscapeAction() {
        if (activeProjectActionMenu != null && activeProjectActionMenu.isVisible()) {
            hideProjectActionMenu();
            searchField.requestFocusInWindow();
            return;
        }
        hidePopup();
    }

    private void hideProjectActionMenu() {
        if (activeProjectActionMenu != null) {
            if (activeProjectActionMenu.isVisible()) {
                activeProjectActionMenu.setVisible(false);
            }
            activeProjectActionMenu = null;
        }
    }

    public void showPopup() {
        reloadData();
        searchField.setText("");
        applyFilter("");
        try {
            Toolkit.getDefaultToolkit().addAWTEventListener(globalClickListener, AWTEvent.MOUSE_EVENT_MASK);
        } catch (Exception ex) {
            log.trace("注册顶栏搜索浮窗全局点击监听异常: {}", ex.getMessage());
        }
        updateWindowSizeAndPosition();
        setVisible(true);
        toFront();
        SwingUtilities.invokeLater(() -> {
            requestFocus();
            searchField.requestFocusInWindow();
        });
    }

    public void hidePopup() {
        hideProjectActionMenu();
        try {
            Toolkit.getDefaultToolkit().removeAWTEventListener(globalClickListener);
        } catch (Exception ex) {
            log.trace("移除顶栏搜索浮窗全局点击监听异常: {}", ex.getMessage());
        }
        if (isVisible()) {
            setVisible(false);
        }
    }

    public void togglePopup() {
        if (isVisible()) {
            hidePopup();
        } else {
            showPopup();
        }
    }

    private void reloadData() {
        try {
            SessionHierarchyService hierarchyService = AppContext.getService(SessionHierarchyService.class);
            List<String> folders = hierarchyService != null ? hierarchyService.getFolderNames() : List.of(AppConstants.DEFAULT_FOLDER);
            cachedProjects = folders != null ? new ArrayList<>(folders) : List.of(AppConstants.DEFAULT_FOLDER);
        } catch (Throwable t) {
            log.debug("加载项目列表用于快速搜索失败: {}", t.getMessage());
            cachedProjects = List.of(AppConstants.DEFAULT_FOLDER);
        }
        try {
            SessionRepository sessionRepository = AppContext.getService(SessionRepository.class);
            List<SessionConfig> sessions = sessionRepository != null ? sessionRepository.findAll() : List.of();
            cachedSessions = sessions != null ? new ArrayList<>(sessions) : List.of();
        } catch (Throwable t) {
            log.debug("加载会话列表用于快速搜索失败: {}", t.getMessage());
            cachedSessions = List.of();
        }
    }

    private void onQueryChanged() {
        hideProjectActionMenu();
        String query = searchField.getText();
        clearBtn.setVisible(query != null && !query.isEmpty());
        applyFilter(query);
        if (isVisible()) {
            updateWindowSizeAndPosition();
        }
    }

    private void applyFilter(String query) {
        List<SearchEntry> entries = buildSearchEntries(query, cachedProjects, cachedSessions);
        listModel.clear();
        int selectableCount = 0;
        int firstSelectableIdx = -1;
        for (int i = 0; i < entries.size(); i++) {
            SearchEntry entry = entries.get(i);
            listModel.addElement(entry);
            if (entry.isSelectable()) {
                selectableCount++;
                if (firstSelectableIdx < 0) {
                    firstSelectableIdx = i;
                }
            }
        }
        countBadgeLabel.setText(selectableCount > 0 ? String.valueOf(selectableCount) : "");
        if (selectableCount == 0) {
            centerCardLayout.show(centerCardPanel, CARD_EMPTY);
        } else {
            centerCardLayout.show(centerCardPanel, CARD_LIST);
            resultList.setSelectedIndex(firstSelectableIdx);
            resultList.ensureIndexIsVisible(firstSelectableIdx);
        }
    }

    private void moveSelection(int delta) {
        int size = listModel.getSize();
        if (size == 0) {
            return;
        }
        int current = resultList.getSelectedIndex();
        int idx = current;
        for (int step = 0; step < size; step++) {
            idx = (idx + delta + size) % size;
            if (idx == current && step > 0) {
                break;
            }
            SearchEntry entry = listModel.getElementAt(idx);
            if (entry != null && entry.isSelectable()) {
                resultList.setSelectedIndex(idx);
                resultList.ensureIndexIsVisible(idx);
                return;
            }
        }
    }

    private void activateSelectedEntry(Point clickPoint) {
        int idx = resultList.getSelectedIndex();
        if (idx < 0 || idx >= listModel.getSize()) {
            return;
        }
        SearchEntry entry = listModel.getElementAt(idx);
        if (entry == null || !entry.isSelectable()) {
            return;
        }
        Rectangle bounds = resultList.getCellBounds(idx, idx);
        activateEntry(entry, clickPoint, bounds);
    }

    private void activateEntry(SearchEntry entry, Point clickPoint, Rectangle cellBounds) {
        if (entry.type() == EntryType.SESSION && entry.session() != null) {
            SessionConfig session = entry.session();
            hidePopup();
            connectSession(mainWindow, session);
        } else if (entry.type() == EntryType.PROJECT) {
            showProjectActionChoice(entry, clickPoint, cellBounds);
        }
    }

    private void showProjectActionChoice(SearchEntry projectEntry, Point clickPoint, Rectangle cellBounds) {
        hideProjectActionMenu();
        String projectName = projectEntry.projectName();
        List<SessionConfig> sessionsSnapshot = new ArrayList<>(cachedSessions);
        JPopupMenu actionMenu = buildProjectActionMenu(
                projectName,
                projectEntry.sessionCount(),
                () -> {
                    hidePopup();
                    openProject(mainWindow, projectName);
                },
                () -> {
                    hidePopup();
                    connectAllProjectSessions(mainWindow, projectName, sessionsSnapshot);
                }
        );
        activeProjectActionMenu = actionMenu;

        Dimension menuPref = actionMenu.getPreferredSize();
        int showX;
        int showY;
        if (cellBounds != null) {
            int maxX = Math.max(8, resultList.getWidth() - menuPref.width - 8);
            int preferredX = clickPoint != null ? clickPoint.x + 6 : maxX;
            showX = Math.clamp(preferredX, 8, maxX);
            showY = cellBounds.y + cellBounds.height - 2;
        } else {
            showX = Math.max(8, resultList.getWidth() - menuPref.width - 8);
            showY = 8;
        }
        actionMenu.show(resultList, showX, showY);
    }

    /**
     * 构建点击项目后弹出的二级选择菜单（「打开项目」/「连接项目所有会话」）。
     */
    static JPopupMenu buildProjectActionMenu(String projectName,
                                             int sessionCount,
                                             Runnable onOpenProject,
                                             Runnable onConnectAllSessions) {
        JPopupMenu menu = new JPopupMenu();

        JMenuItem openItem = new JMenuItem(I18nUtils.getString(I18nKeys.TOPBAR_SEARCH_ACTION_OPEN_PROJECT));
        openItem.setIcon(AppIcons.FOLDER.get(AppIcons.SIZE_SMALL));
        openItem.setCursor(Cursor.getPredefinedCursor(Cursor.HAND_CURSOR));
        openItem.addActionListener(e -> {
            if (onOpenProject != null) {
                onOpenProject.run();
            }
        });

        String connectAllText = sessionCount > 0
                ? I18nUtils.getString(I18nKeys.TOPBAR_SEARCH_ACTION_CONNECT_ALL_COUNT, sessionCount)
                : I18nUtils.getString(I18nKeys.TOPBAR_SEARCH_ACTION_CONNECT_ALL);
        JMenuItem connectAllItem = new JMenuItem(connectAllText);
        connectAllItem.setIcon(AppIcons.FLASH.get(AppIcons.SIZE_SMALL));
        connectAllItem.setCursor(Cursor.getPredefinedCursor(Cursor.HAND_CURSOR));
        connectAllItem.addActionListener(e -> {
            if (onConnectAllSessions != null) {
                onConnectAllSessions.run();
            }
        });

        menu.add(openItem);
        menu.add(connectAllItem);
        return menu;
    }

    /**
     * 点击搜索结果中的会话条目：若所属项目未激活则自动切换并立即建立连接。
     */
    static void connectSession(MainWindow mainWindow, SessionConfig session) {
        if (session == null) {
            return;
        }
        String targetFolder = effectiveFolder(session);
        if (mainWindow != null && mainWindow.getTerminalAreaController() != null) {
            String activeFolder = mainWindow.getTerminalAreaController().getCurrentFolder();
            if (!targetFolder.equals(activeFolder)) {
                mainWindow.switchFolder(targetFolder);
            }
        }
        EventBusManager.post(new OpenSessionEvent(session));
    }

    /**
     * 选择「打开项目」：切换并展开对应项目分类视图。
     */
    static void openProject(MainWindow mainWindow, String projectName) {
        String targetFolder = normalizeFolderName(projectName);
        if (mainWindow != null) {
            mainWindow.switchFolder(targetFolder);
        }
        EventBusManager.post(new ShowExplorerViewEvent(ShowExplorerViewEvent.ViewType.SESSIONS));
    }

    /**
     * 选择「连接项目所有会话」：打开该项目并批量发起该项目下全部会话的连接。
     *
     * @return 实际发起连接的会话数量
     */
    static int connectAllProjectSessions(MainWindow mainWindow, String projectName, List<SessionConfig> allSessions) {
        String targetFolder = normalizeFolderName(projectName);
        if (mainWindow != null) {
            mainWindow.switchFolder(targetFolder);
        }
        List<SessionConfig> matched = new ArrayList<>();
        if (allSessions != null) {
            for (SessionConfig session : allSessions) {
                if (session != null && targetFolder.equals(effectiveFolder(session))) {
                    matched.add(session);
                }
            }
        }
        if (matched.isEmpty()) {
            if (mainWindow != null) {
                ToastUtils.showToast(mainWindow,
                        I18nUtils.getString(I18nKeys.TOPBAR_SEARCH_MSG_NO_SESSIONS_IN_PROJECT, targetFolder));
            }
            return 0;
        }
        for (SessionConfig session : matched) {
            EventBusManager.post(new OpenSessionEvent(session));
        }
        return matched.size();
    }

    /**
     * 根据输入关键词检索并排序所有匹配的项目名称与会话名称。
     * 支持模糊子序列匹配、空格多词匹配、中文拼音首字母匹配以及会话主机名匹配。
     */
    public static List<SearchEntry> buildSearchEntries(String query,
                                                       List<String> projects,
                                                       List<SessionConfig> sessions) {
        String normalizedQuery = query != null ? query.trim() : "";
        boolean hasQuery = !normalizedQuery.isEmpty();

        List<SessionConfig> safeSessions = sessions != null ? sessions : List.of();
        Map<String, Integer> sessionCountByFolder = new HashMap<>();
        for (SessionConfig session : safeSessions) {
            if (session != null) {
                String folder = effectiveFolder(session);
                sessionCountByFolder.merge(folder, 1, Integer::sum);
            }
        }

        List<String> safeProjects = projects != null ? projects : List.of();
        List<SearchEntry> matchedProjects = new ArrayList<>();
        for (String rawProject : safeProjects) {
            if (rawProject == null || rawProject.isBlank()) {
                continue;
            }
            String project = rawProject.trim();
            int count = sessionCountByFolder.getOrDefault(project, 0);
            String countText = I18nUtils.getString(I18nKeys.TOPBAR_SEARCH_SESSION_COUNT, count);
            if (!hasQuery) {
                matchedProjects.add(new SearchEntry(
                        EntryType.PROJECT, project, countText, project, null, count, 0, new int[0]));
            } else {
                FileNameFuzzySearchSupport.MatchResult nameMatch = FileNameFuzzySearchSupport.match(project, normalizedQuery);
                if (nameMatch.matched()) {
                    matchedProjects.add(new SearchEntry(
                            EntryType.PROJECT, project, countText, project, null, count,
                            nameMatch.score() + 200, nameMatch.matchedIndices()));
                } else {
                    String initials = PinyinUtils.getInitialLetters(project);
                    FileNameFuzzySearchSupport.MatchResult pyMatch = FileNameFuzzySearchSupport.match(initials, normalizedQuery);
                    if (pyMatch.matched()) {
                        matchedProjects.add(new SearchEntry(
                                EntryType.PROJECT, project, countText, project, null, count,
                                pyMatch.score() + 50, new int[0]));
                    }
                }
            }
        }
        if (hasQuery) {
            matchedProjects.sort(Comparator.comparingInt(SearchEntry::score).reversed());
        }

        List<SearchEntry> matchedSessions = new ArrayList<>();
        for (SessionConfig session : safeSessions) {
            if (session == null) {
                continue;
            }
            String title = resolveSessionTitle(session);
            String subtitle = resolveSessionSubtitle(session);
            String folder = effectiveFolder(session);
            if (!hasQuery) {
                matchedSessions.add(new SearchEntry(
                        EntryType.SESSION, title, subtitle, folder, session, 0, 0, new int[0]));
            } else {
                FileNameFuzzySearchSupport.MatchResult nameMatch = FileNameFuzzySearchSupport.match(title, normalizedQuery);
                if (nameMatch.matched()) {
                    matchedSessions.add(new SearchEntry(
                            EntryType.SESSION, title, subtitle, folder, session, 0,
                            nameMatch.score() + 200, nameMatch.matchedIndices()));
                    continue;
                }
                String initials = PinyinUtils.getInitialLetters(title);
                FileNameFuzzySearchSupport.MatchResult pyMatch = FileNameFuzzySearchSupport.match(initials, normalizedQuery);
                if (pyMatch.matched()) {
                    matchedSessions.add(new SearchEntry(
                            EntryType.SESSION, title, subtitle, folder, session, 0,
                            pyMatch.score() + 80, new int[0]));
                    continue;
                }
                if (subtitle != null && !subtitle.isBlank()) {
                    FileNameFuzzySearchSupport.MatchResult hostMatch = FileNameFuzzySearchSupport.match(subtitle, normalizedQuery);
                    if (hostMatch.matched()) {
                        matchedSessions.add(new SearchEntry(
                                EntryType.SESSION, title, subtitle, folder, session, 0,
                                hostMatch.score(), new int[0]));
                    }
                }
            }
        }
        if (hasQuery) {
            matchedSessions.sort(Comparator.comparingInt(SearchEntry::score).reversed());
        }

        List<SearchEntry> result = new ArrayList<>(matchedProjects.size() + matchedSessions.size() + 2);
        if (!matchedProjects.isEmpty()) {
            result.add(new SearchEntry(
                    EntryType.HEADER,
                    I18nUtils.getString(I18nKeys.TOPBAR_SEARCH_SECTION_PROJECTS),
                    "", "", null, matchedProjects.size(), 0, new int[0]));
            result.addAll(matchedProjects);
        }
        if (!matchedSessions.isEmpty()) {
            result.add(new SearchEntry(
                    EntryType.HEADER,
                    I18nUtils.getString(I18nKeys.TOPBAR_SEARCH_SECTION_SESSIONS),
                    "", "", null, matchedSessions.size(), 0, new int[0]));
            result.addAll(matchedSessions);
        }
        return result;
    }

    static Point computePopupLocation(Rectangle invokerScreenBounds,
                                      Dimension popupSize,
                                      Rectangle usableScreenBounds) {
        int x = invokerScreenBounds.x + invokerScreenBounds.width - popupSize.width;
        int y = invokerScreenBounds.y + invokerScreenBounds.height + POPUP_OFFSET_Y;
        if (usableScreenBounds != null) {
            int minX = usableScreenBounds.x + SCREEN_EDGE_MARGIN;
            int maxX = Math.max(minX, usableScreenBounds.x + usableScreenBounds.width - popupSize.width - SCREEN_EDGE_MARGIN);
            int minY = usableScreenBounds.y + SCREEN_EDGE_MARGIN;
            int maxY = Math.max(minY, usableScreenBounds.y + usableScreenBounds.height - popupSize.height - SCREEN_EDGE_MARGIN);
            x = Math.clamp(x, minX, maxX);
            y = Math.clamp(y, minY, maxY);
        }
        return new Point(x, y);
    }

    private void updateWindowSizeAndPosition() {
        int listHeight = computeContentHeight();
        int totalHeight = SEARCH_HEADER_HEIGHT + listHeight + FOOTER_HEIGHT;
        setSize(POPUP_WIDTH, totalHeight);
        contentCard.revalidate();
        updatePosition();
    }

    private int computeContentHeight() {
        int count = listModel.getSize();
        if (count == 0) {
            return EMPTY_PANEL_HEIGHT;
        }
        int contentHeight = 8;
        for (int i = 0; i < count; i++) {
            SearchEntry entry = listModel.getElementAt(i);
            if (entry.type() == EntryType.HEADER) {
                contentHeight += SECTION_HEADER_HEIGHT;
            } else if (entry.type() == EntryType.PROJECT) {
                contentHeight += PROJECT_ROW_HEIGHT;
            } else {
                contentHeight += SESSION_ROW_HEIGHT;
            }
        }
        return Math.clamp(contentHeight, EMPTY_PANEL_HEIGHT, MAX_LIST_HEIGHT);
    }

    private void updatePosition() {
        if (invoker == null || !invoker.isShowing()) {
            return;
        }
        Point invLoc = invoker.getLocationOnScreen();
        Rectangle invBounds = new Rectangle(invLoc.x, invLoc.y, invoker.getWidth(), invoker.getHeight());
        Rectangle usable = resolveUsableScreenBounds(invoker);
        Point pos = computePopupLocation(invBounds, getSize(), usable);
        setLocation(pos.x, pos.y);
    }

    private static Rectangle resolveUsableScreenBounds(Component anchor) {
        GraphicsConfiguration gc = anchor != null ? anchor.getGraphicsConfiguration() : null;
        if (gc == null) {
            return null;
        }
        Rectangle bounds = gc.getBounds();
        Insets insets = Toolkit.getDefaultToolkit().getScreenInsets(gc);
        return new Rectangle(
                bounds.x + insets.left,
                bounds.y + insets.top,
                Math.max(0, bounds.width - insets.left - insets.right),
                Math.max(0, bounds.height - insets.top - insets.bottom));
    }

    private static String normalizeFolderName(String folderName) {
        return (folderName != null && !folderName.isBlank()) ? folderName.trim() : AppConstants.DEFAULT_FOLDER;
    }

    private static String effectiveFolder(SessionConfig session) {
        if (session == null || session.getFolderName() == null || session.getFolderName().isBlank()) {
            return AppConstants.DEFAULT_FOLDER;
        }
        return session.getFolderName().trim();
    }

    private static String resolveSessionTitle(SessionConfig session) {
        if (session.getName() != null && !session.getName().isBlank()) {
            return session.getName().trim();
        }
        String display = session.getDisplayName();
        return (display != null && !display.isBlank()) ? display.trim() : AppConstants.DEFAULT_FOLDER;
    }

    private static String resolveSessionSubtitle(SessionConfig session) {
        if (session.isLocal()) {
            return SessionConfig.PROTOCOL_LOCAL;
        }
        if (session.isSerial()) {
            return session.getSerialPortName() != null ? session.getSerialPortName() : SessionConfig.PROTOCOL_SERIAL;
        }
        if (session.isDocker() || session.isK8s()) {
            String target = session.isK8s() ? session.getK8sPodName() : session.getContainerId();
            return (target != null && !target.isBlank()) ? target : session.getProtocol();
        }
        String host = session.getHost();
        String user = session.getUsername();
        if (host != null && !host.isBlank()) {
            if (user != null && !user.isBlank()) {
                return user + "@" + host;
            }
            return host;
        }
        return "";
    }

    private static Icon resolveSessionIcon(SessionConfig session) {
        if (session == null) {
            return AppIcons.UBUNTU.get(AppIcons.SIZE_SMALL);
        }
        if (session.isLocal()) {
            return AppIcons.TERMINAL.get(AppIcons.SIZE_SMALL);
        }
        if (session.isDocker() || session.isK8s()) {
            return AppIcons.CONTAINER.get(AppIcons.SIZE_SMALL);
        }
        if (session.isRemoteDesktop() || session.isSerial()) {
            return AppIcons.COMPUTER.get(AppIcons.SIZE_SMALL);
        }
        return AppIcons.UBUNTU.get(AppIcons.SIZE_SMALL);
    }

    @Override
    public void refreshTheme() {
        SwingUtilities.updateComponentTreeUI(contentCard);
        searchIconLabel.setIcon(AppIcons.SEARCH.get(AppIcons.SIZE_SMALL));
        clearBtn.setIcon(AppIcons.CLOSE_ROUNDED.get(AppIcons.SIZE_TINY));
        Color muted = UIManager.getColor("Label.disabledForeground");
        countBadgeLabel.setForeground(muted);
        emptyLabel.setForeground(muted);
        footerHintLabel.setForeground(muted);
        searchField.setForeground(UIManager.getColor("TextField.foreground"));
        searchField.setCaretColor(UIManager.getColor("TextField.caretForeground"));
        resultList.repaint();
        contentCard.repaint();
    }

    @Override
    public void dispose() {
        hidePopup();
        AreaWallpaperRenderer.forArea(AreaType.FLOATING_POPOVER)
                .removeChangeListener(wallpaperChangeListener);
        if (ownerComponentListener != null && getOwner() != null) {
            getOwner().removeComponentListener(ownerComponentListener);
        }
        if (windowFocusListener != null) {
            removeWindowFocusListener(windowFocusListener);
        }
        super.dispose();
    }

    /**
     * 自定义搜索结果列表渲染器（支持分组标题、项目徽标、协议图标、命中字符高亮与右侧辅助标签）。
     */
    private final class SearchResultCellRenderer implements ListCellRenderer<SearchEntry> {
        private final JPanel headerContainer = new JPanel(new BorderLayout());
        private final JLabel headerTextLabel = new JLabel();

        private final RoundedRowPanel rowPanel = new RoundedRowPanel();
        private final JLabel iconLabel = new JLabel();
        private final JPanel textStack = new JPanel(new BorderLayout(0, 1));
        private final JLabel titleLabel = new JLabel();
        private final JLabel subtitleLabel = new JLabel();
        private final JPanel rightMetaPanel = new JPanel(new BorderLayout(4, 0));
        private final JLabel badgeLabel = new JLabel();
        private final JLabel arrowLabel = new JLabel();

        SearchResultCellRenderer() {
            headerContainer.setOpaque(false);
            headerContainer.setBorder(new EmptyBorder(4, 10, 2, 10));
            headerContainer.setPreferredSize(new Dimension(POPUP_WIDTH - 24, SECTION_HEADER_HEIGHT));
            headerTextLabel.setFont(FontUtils.getUIFont(Font.BOLD, 10.5f));
            headerContainer.add(headerTextLabel, BorderLayout.WEST);

            rowPanel.setLayout(new BorderLayout(10, 0));
            rowPanel.setOpaque(false);
            rowPanel.setBorder(new EmptyBorder(4, 10, 4, 10));

            iconLabel.setOpaque(false);
            iconLabel.setHorizontalAlignment(SwingConstants.CENTER);
            iconLabel.setPreferredSize(new Dimension(22, 22));
            rowPanel.add(iconLabel, BorderLayout.WEST);

            textStack.setOpaque(false);
            titleLabel.setFont(FontUtils.getUIFont(Font.PLAIN, 12.5f));
            subtitleLabel.setFont(FontUtils.getUIFont(Font.PLAIN, 11f));
            textStack.add(titleLabel, BorderLayout.CENTER);
            textStack.add(subtitleLabel, BorderLayout.SOUTH);
            rowPanel.add(textStack, BorderLayout.CENTER);

            rightMetaPanel.setOpaque(false);
            badgeLabel.setFont(FontUtils.getUIFont(Font.PLAIN, 11f));
            arrowLabel.setOpaque(false);
            rightMetaPanel.add(badgeLabel, BorderLayout.WEST);
            rightMetaPanel.add(arrowLabel, BorderLayout.EAST);
            rowPanel.add(rightMetaPanel, BorderLayout.EAST);
        }

        @Override
        public Component getListCellRendererComponent(JList<? extends SearchEntry> list,
                                                      SearchEntry value,
                                                      int index,
                                                      boolean isSelected,
                                                      boolean cellHasFocus) {
            Color muted = UIManager.getColor("Label.disabledForeground");
            if (muted == null) {
                muted = ThemeUtils.isDark() ? new Color(0x9D, 0xA0, 0xA8) : new Color(0x6C, 0x70, 0x7E);
            }
            Color primaryFg = UIManager.getColor("Label.foreground");
            if (primaryFg == null) {
                primaryFg = ThemeUtils.isDark() ? Color.WHITE : Color.BLACK;
            }

            if (value == null || value.type() == EntryType.HEADER) {
                headerTextLabel.setText(value != null ? value.title() : "");
                headerTextLabel.setForeground(muted);
                return headerContainer;
            }

            rowPanel.setHighlighted(isSelected);
            titleLabel.setForeground(primaryFg);
            subtitleLabel.setForeground(muted);
            badgeLabel.setForeground(muted);

            String highlightedTitle = buildHighlightedHtml(value.title(), value.matchedIndices());
            titleLabel.setText(highlightedTitle);

            if (value.type() == EntryType.PROJECT) {
                rowPanel.setPreferredSize(new Dimension(POPUP_WIDTH - 24, PROJECT_ROW_HEIGHT));
                Icon avatar = projectAvatarProvider != null
                        ? projectAvatarProvider.apply(value.projectName())
                        : AppIcons.FOLDER.get(AppIcons.SIZE_MEDIUM);
                iconLabel.setIcon(avatar);
                subtitleLabel.setVisible(false);
                badgeLabel.setText(value.subtitle());
                arrowLabel.setIcon(AppIcons.ARROW.get(AppIcons.SIZE_TINY, muted));
                arrowLabel.setVisible(true);
            } else {
                rowPanel.setPreferredSize(new Dimension(POPUP_WIDTH - 24, SESSION_ROW_HEIGHT));
                iconLabel.setIcon(resolveSessionIcon(value.session()));
                boolean hasSubtitle = value.subtitle() != null && !value.subtitle().isBlank()
                        && !value.subtitle().equals(value.title());
                subtitleLabel.setText(hasSubtitle ? value.subtitle() : "");
                subtitleLabel.setVisible(hasSubtitle);
                badgeLabel.setText(value.projectName());
                arrowLabel.setVisible(false);
            }
            return rowPanel;
        }
    }

    private static String buildHighlightedHtml(String text, int[] matchedIndices) {
        if (text == null || text.isEmpty()) {
            return "";
        }
        if (matchedIndices == null || matchedIndices.length == 0) {
            return text;
        }
        String accentHex = ThemeUtils.isDark() ? "#589DF6" : "#2F64CA";
        StringBuilder sb = new StringBuilder(text.length() + matchedIndices.length * 36);
        sb.append("<html>");
        int ptr = 0;
        for (int i = 0; i < text.length(); i++) {
            boolean hit = ptr < matchedIndices.length && matchedIndices[ptr] == i;
            if (hit) {
                ptr++;
                sb.append("<b style='color:").append(accentHex).append("'>");
            }
            char c = text.charAt(i);
            switch (c) {
                case '<' -> sb.append("&lt;");
                case '>' -> sb.append("&gt;");
                case '&' -> sb.append("&amp;");
                default -> sb.append(c);
            }
            if (hit) {
                sb.append("</b>");
            }
        }
        sb.append("</html>");
        return sb.toString();
    }

    private static final class RoundedRowPanel extends JPanel {
        private boolean highlighted;

        void setHighlighted(boolean highlighted) {
            this.highlighted = highlighted;
        }

        @Override
        protected void paintComponent(Graphics g) {
            if (highlighted) {
                Graphics2D g2 = (Graphics2D) g.create();
                try {
                    g2.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
                    Color bg = UIManager.getColor("MenuItem.selectionBackground");
                    if (bg == null) {
                        bg = ThemeUtils.getToolButtonHoverBackground();
                    }
                    g2.setColor(bg);
                    int arc = ThemeUtils.getSmallArc();
                    g2.fillRoundRect(0, 1, getWidth(), Math.max(0, getHeight() - 2), arc, arc);
                } finally {
                    g2.dispose();
                }
            }
            super.paintComponent(g);
        }
    }
}
