package com.jgl.bovinishell.ui;

import com.formdev.flatlaf.FlatClientProperties;
import com.jgl.bovinishell.config.AppConfig;
import com.jgl.bovinishell.config.AppConstants;
import com.jgl.bovinishell.config.AppIcons;
import com.jgl.bovinishell.config.I18nKeys;
import com.jgl.bovinishell.core.AppContext;
import com.jgl.bovinishell.core.EventBusManager;
import com.jgl.bovinishell.core.event.AppConfigChangedEvent;
import com.jgl.bovinishell.core.event.FolderSwitchedEvent;
import com.jgl.bovinishell.core.event.LocalDataSavedEvent;
import com.jgl.bovinishell.core.event.SendCommandEvent;
import com.jgl.bovinishell.core.event.ToggleToolWindowEvent;
import com.jgl.bovinishell.model.AreaType;
import com.jgl.bovinishell.model.CommandCategory;
import com.jgl.bovinishell.model.CommandItem;
import com.jgl.bovinishell.model.TerminalModel;
import com.jgl.bovinishell.model.TerminalTab;
import com.jgl.bovinishell.repository.CommandRepository;
import com.jgl.bovinishell.repository.ConfigRepository;
import com.jgl.bovinishell.ui.components.BroadcastTargetMenuFactory;
import com.jgl.bovinishell.ui.components.DropdownSelectButton;
import com.jgl.bovinishell.ui.dialog.QuickPromptDialog;
import com.jgl.bovinishell.ui.components.FallbackTextAreaUI;
import com.jgl.bovinishell.ui.components.RoundedCardPanel;
import com.jgl.bovinishell.ui.components.WrapLayout;
import com.jgl.bovinishell.ui.dialog.DialogWallpaperSupport;
import com.jgl.bovinishell.utils.FontUtils;
import com.jgl.bovinishell.utils.I18nUtils;
import com.jgl.bovinishell.utils.PopupMenuUtils;
import com.jgl.bovinishell.utils.ScrollBarUtils;
import com.jgl.bovinishell.utils.ShellCodeFormatter;
import com.jgl.bovinishell.utils.ThemeUtils;
import com.jgl.bovinishell.utils.ToastUtils;

import javax.swing.*;
import javax.swing.border.CompoundBorder;
import javax.swing.border.EmptyBorder;
import javax.swing.plaf.basic.BasicSplitPaneDivider;
import javax.swing.plaf.basic.BasicSplitPaneUI;
import java.awt.*;
import java.awt.datatransfer.StringSelection;
import java.awt.event.ActionEvent;
import java.awt.event.KeyAdapter;
import java.awt.event.KeyEvent;
import java.awt.event.MouseAdapter;
import java.awt.event.MouseEvent;
import java.awt.geom.RoundRectangle2D;
import java.beans.Beans;
import java.util.ArrayList;
import java.util.Collection;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;
import java.util.function.Function;
import java.util.function.Supplier;
import javax.swing.border.Border;

/**
 * 底部命令编辑器面板 (CommandEditorPanel)
 * <p>
 * 遵循高级架构规范，将原左右两部分合二为一为一个完整的悬浮圆角卡片整体，
 * 中央使用贯通竖线优雅分割（对齐 SFTP 本机与远程文件管理器的视觉与交互标准），
 * 并且原生接入 SFTP 区域壁纸体系 (AreaType.SFTP)，实现全工作区连贯通透的视觉质感：
 * 1. 左侧分栏：Shell 脚本目录分类与可视化脚本徽标管理面板 (Script Explorer)。
 * 2. 右侧分栏：脚本具体内容编辑与多会话分发控制台 (Script Editor)。
 */
public class CommandEditorPanel extends RoundedCardPanel {
    private static final int DEFAULT_PANEL_HEIGHT = AppConstants.DEFAULT_BOTTOM_PANEL_HEIGHT;
    private static final int DEFAULT_LEFT_WIDTH = 280;
    private static final int BTN_SIZE = 22;

    private final MainWindow mainWindow;

    // 左右分栏与核心布局组件
    private JPanel leftCard;
    private JPanel rightCard;
    private JSplitPane splitPane;
    private JButton categoryBtn;
    private JLabel folderIconLabel;
    private JLabel categoryTitleLabel;
    private JLabel categoryArrowLabel;
    private JButton searchToggleBtn;
    private JButton addScriptBtn;
    private JPanel searchBarPanel;
    private JTextField searchField;
    private JPanel badgesPanel;

    // 右侧分栏组件
    private JLabel editorTitleLabel;
    private JButton foldBtn;
    private JTextArea commandTextArea;
    private JButton saveBtn;
    private JButton formatBtn;
    private JButton optionsBtn;
    private JLabel sendToLabel;
    private DropdownSelectButton<String> targetSelectBtn;
    private JButton sendBtn;

    private CommandRepository repository;

    // 运行状态与配置数据
    private String currentCategory = AppConstants.DEFAULT_SCRIPT_CATEGORY;
    private CommandItem selectedCommand = null;
    private List<CommandItem> displayedCommands = new ArrayList<>();
    private final List<JButton> badgeButtonList = new ArrayList<>();
    private boolean clearAfterSend = false;
    private boolean appendCR = true;
    private boolean isSearchVisible = false;
    private SendCommandEvent.Target broadcastTarget = SendCommandEvent.Target.CURRENT_SESSION;
    private final Set<String> selectedBroadcastFolders = new LinkedHashSet<>();
    private Supplier<List<String>> openedFoldersSupplier;
    private Function<String, Integer> folderSessionCountProvider;

    public CommandRepository getRepository() {
        if (repository == null && !Beans.isDesignTime()) {
            repository = AppContext.getService(CommandRepository.class);
        }
        return repository;
    }

    public void setRepository(CommandRepository repository) {
        this.repository = repository;
    }

    public String getCurrentCategory() {
        return currentCategory;
    }

    public void setCurrentCategory(String currentCategory) {
        this.currentCategory = currentCategory;
        refreshCategories();
        refreshScriptBadges();
    }

    public CommandItem getSelectedCommand() {
        return selectedCommand;
    }

    public List<CommandItem> getDisplayedCommands() {
        return new ArrayList<>(displayedCommands);
    }

    public List<JButton> getBadgeButtonList() {
        return new ArrayList<>(badgeButtonList);
    }

    public JLabel getEditorTitleLabel() {
        return editorTitleLabel;
    }

    public JTextArea getCommandTextArea() {
        return commandTextArea;
    }

    /**
     * 从运维知识库 (RAG) 或其他模块载入多行排查脚本草稿至命令编辑区。
     * <p>
     * 会清空已保存脚本的选中态（避免后续点击「保存」时意外覆写已有快捷脚本），不自动发送到终端，交由用户核对或二次修改后执行。
     *
     * @param scriptTitle   可选来源标题（仅用于标题栏提示）
     * @param scriptContent 待载入的完整 Shell 脚本内容
     */
    public void loadDraftScript(String scriptTitle, String scriptContent) {
        if (commandTextArea == null) {
            return;
        }
        String text = scriptContent != null ? scriptContent : "";
        selectedCommand = null;
        updateBadgeSelectionStyles();
        commandTextArea.setText(text);
        commandTextArea.setCaretPosition(0);
        if (editorTitleLabel != null) {
            String baseTitle = I18nUtils.getString(I18nKeys.CMDEDITOR_TITLE);
            if (scriptTitle != null && !scriptTitle.isBlank()) {
                String shortTitle = scriptTitle.length() > 32 ? scriptTitle.substring(0, 32) + "..." : scriptTitle;
                editorTitleLabel.setText(baseTitle + " · " + shortTitle);
            } else {
                editorTitleLabel.setText(baseTitle);
            }
        }
        SwingUtilities.invokeLater(commandTextArea::requestFocusInWindow);
    }

    public void selectCommandItem(CommandItem item) {
        selectCommand(item);
    }

    public void filterCommandsByKeyword(String keyword) {
        filterCommands(keyword);
    }

    public void reloadData() {
        refreshCategories();
        refreshScriptBadges();
    }

    /**
     * 设计时无参构造函数（专供可视化设计器与无参实例化场景使用）
     */
    public CommandEditorPanel() {
        this(null);
    }

    public CommandEditorPanel(MainWindow mainWindow) {
        super(new BorderLayout());
        this.mainWindow = mainWindow;
        setOpaque(false);
        setPreferredSize(new Dimension(0, DEFAULT_PANEL_HEIGHT));
        setMinimumSize(new Dimension(0, 120));

        ConfigRepository configRepo = AppContext.getService(ConfigRepository.class);
        AppConfig appConfig = configRepo != null ? configRepo.loadConfig() : null;
        if (appConfig != null) {
            this.clearAfterSend = appConfig.isClearAfterSend();
            this.appendCR = appConfig.isAppendCR();
        }

        initComponents();
        if (!Beans.isDesignTime()) {
            initEvents();
            refreshCategories();
            refreshScriptBadges();
            DialogWallpaperSupport.syncAreaGlassStyle(this, AreaType.SFTP);
            AreaWallpaperRenderer.forArea(AreaType.SFTP).addChangeListener(() -> {
                DialogWallpaperSupport.syncAreaGlassStyle(this, AreaType.SFTP);
                repaint();
            });
        }
    }

    /**
     * 纯 UI 组件初始化（合二为一单卡片，中央竖线分割双栏布局）
     */
    private void initComponents() {
        // 构建左侧分栏：脚本分类与徽标库
        leftCard = buildLeftExplorerCard();

        // 构建右侧分栏：代码编辑器与执行操作栏
        rightCard = buildRightEditorCard();

        // 使用 JSplitPane 连接左右双分栏 (合二为一，中央竖线分割，参考 SFTP 双栏架构)
        splitPane = new JSplitPane(JSplitPane.HORIZONTAL_SPLIT, leftCard, rightCard);
        splitPane.setOpaque(false);
        splitPane.setBorder(BorderFactory.createEmptyBorder());
        splitPane.setDividerSize(4);
        splitPane.setContinuousLayout(true);
        splitPane.setDividerLocation(DEFAULT_LEFT_WIDTH);
        splitPane.putClientProperty("JSplitPane.style", "plain");
        splitPane.putClientProperty("JSplitPane.gripDotCount", 0);

        // 自定义分割条竖线视觉样式 (参考 SFTP 本机与远程的中央分割竖线)
        splitPane.setUI(new BasicSplitPaneUI() {
            @Override
            public BasicSplitPaneDivider createDefaultDivider() {
                return new BasicSplitPaneDivider(this) {
                    @Override
                    public void paint(Graphics g) {
                        Graphics2D g2 = (Graphics2D) g.create();
                        try {
                            g2.setColor(ThemeUtils.getHeaderSeparatorColor());
                            // 顶部分割线与左右两边 headerPanel 底部分割线严格平齐贯通
                            g2.fillRect(0, ThemeUtils.getHeaderHeight() - 1, getWidth(), 1);

                            // 中央垂直分割线 (参考 SFTP 本机与远程的中央竖线)
                            int x = getWidth() / 2;
                            g2.drawLine(x, 0, x, getHeight());
                        } finally {
                            g2.dispose();
                        }
                    }
                };
            }
        });

        add(splitPane, BorderLayout.CENTER);
    }

    /**
     * 构建左侧分栏：分类下拉选择、检索与流式脚本徽标库
     */
    private JPanel buildLeftExplorerCard() {
        JPanel card = new JPanel(new BorderLayout());
        card.setOpaque(false);
        card.setMinimumSize(new Dimension(200, 100));

        // 1. 顶栏：分类按钮 (左) + 搜索/新建按钮 (右)
        JPanel headerPanel = new JPanel(new BorderLayout());
        headerPanel.setOpaque(false);
        headerPanel.setPreferredSize(new Dimension(-1, ThemeUtils.getHeaderHeight()));
        headerPanel.setBorder(ThemeUtils.createHeaderBorder());

        categoryBtn = new JButton() {
            @Override
            public Dimension getPreferredSize() {
                Dimension d = super.getPreferredSize();
                return new Dimension(d.width, 24);
            }

            @Override
            public Dimension getMaximumSize() {
                Dimension d = super.getMaximumSize();
                return new Dimension(d.width, 24);
            }

            @Override
            public Dimension getMinimumSize() {
                Dimension d = super.getMinimumSize();
                return new Dimension(d.width, 24);
            }
        };
        categoryBtn.setLayout(new BoxLayout(categoryBtn, BoxLayout.X_AXIS));
        categoryBtn.putClientProperty("JButton.buttonType", "toolBarButton");
        categoryBtn.putClientProperty(FlatClientProperties.STYLE, "arc: 6; margin: 1,6,1,6;");
        categoryBtn.setFocusable(false);
        categoryBtn.setCursor(Cursor.getPredefinedCursor(Cursor.HAND_CURSOR));
        categoryBtn.setToolTipText(I18nUtils.getString(I18nKeys.CMDEDITOR_TOOLTIP_SWITCH_CATEGORY));
        categoryBtn.setAlignmentY(Component.CENTER_ALIGNMENT);

        folderIconLabel = new JLabel(AppIcons.FOLDER.get(AppIcons.SIZE_MEDIUM));
        folderIconLabel.setOpaque(false);

        categoryTitleLabel = new JLabel(currentCategory);
        categoryTitleLabel.setFont(categoryTitleLabel.getFont().deriveFont(Font.BOLD, 12f));
        categoryTitleLabel.setOpaque(false);

        categoryArrowLabel = new JLabel(AppIcons.ARROW.getRotated(90, 13));
        categoryArrowLabel.setOpaque(false);

        categoryBtn.add(folderIconLabel);
        categoryBtn.add(Box.createHorizontalStrut(6));
        categoryBtn.add(categoryTitleLabel);
        categoryBtn.add(Box.createHorizontalStrut(6));
        categoryBtn.add(categoryArrowLabel);

        headerPanel.add(wrapCenteredHeaderAction(categoryBtn), BorderLayout.WEST);

        JPanel rightActions = new JPanel(new GridBagLayout());
        rightActions.setOpaque(false);

        searchToggleBtn = createToolBarBtn(AppIcons.SEARCH, I18nUtils.getString(I18nKeys.CMDEDITOR_TOOLTIP_SEARCH));
        addScriptBtn = createToolBarBtn(AppIcons.ADD_ROUNDED, I18nUtils.getString(I18nKeys.CMDEDITOR_TOOLTIP_NEW_SCRIPT));

        GridBagConstraints gbc = new GridBagConstraints();
        gbc.gridy = 0;
        gbc.anchor = GridBagConstraints.CENTER;
        gbc.insets = new Insets(0, 0, 0, 2);
        rightActions.add(searchToggleBtn, gbc);

        gbc.insets = new Insets(0, 2, 0, 0);
        rightActions.add(addScriptBtn, gbc);

        headerPanel.add(rightActions, BorderLayout.EAST);

        // 2. 快捷搜索条（默认隐藏，点击 🔍 展开）
        searchBarPanel = new JPanel(new BorderLayout(4, 0));
        searchBarPanel.setOpaque(false);
        searchBarPanel.setBorder(new CompoundBorder(
                ThemeUtils.createDynamicMatteBorder(0, 0, 1, 0, ThemeUtils::getHeaderSeparatorColor),
                new EmptyBorder(4, 8, 4, 8)
        ));
        searchBarPanel.setVisible(false);

        searchField = new JTextField();
        searchField.setFont(FontUtils.getUIFont(Font.PLAIN, 11.5f));
        searchField.putClientProperty("JTextField.Search.placeholderText", I18nUtils.getString(I18nKeys.CMDEDITOR_SEARCH_PLACEHOLDER));
        searchField.putClientProperty("JTextField.showClearButton", true);
        searchField.setBackground(ThemeUtils.isDark() ? new Color(0x1E, 0x1F, 0x22) : new Color(0xF2, 0xF3, 0xF5));
        searchBarPanel.add(searchField, BorderLayout.CENTER);

        JPanel topContainer = new JPanel();
        topContainer.setLayout(new BoxLayout(topContainer, BoxLayout.Y_AXIS));
        topContainer.setOpaque(false);
        topContainer.add(headerPanel);
        topContainer.add(searchBarPanel);
        card.add(topContainer, BorderLayout.NORTH);

        // 3. 中心区域：自适应流式徽标面板
        badgesPanel = new JPanel(new WrapLayout(FlowLayout.LEFT, 6, 6));
        badgesPanel.setOpaque(false);
        badgesPanel.setBorder(new EmptyBorder(6, 6, 6, 6));

        JScrollPane badgeScrollPane = createTransparentScrollPane(badgesPanel, null);
        card.add(badgeScrollPane, BorderLayout.CENTER);
        return card;
    }

    /**
     * 构建右侧分栏：代码编辑器与底部发送执行栏
     */
    private JPanel buildRightEditorCard() {
        JPanel card = new JPanel(new BorderLayout());
        card.setOpaque(false);

        // 1. 顶栏：标题 + 折叠按钮
        JPanel headerPanel = new JPanel(new BorderLayout());
        headerPanel.setOpaque(false);
        headerPanel.setPreferredSize(new Dimension(-1, ThemeUtils.getHeaderHeight()));
        headerPanel.setBorder(ThemeUtils.createHeaderBorder());

        editorTitleLabel = new JLabel(I18nUtils.getString(I18nKeys.CMDEDITOR_TITLE));
        editorTitleLabel.setFont(editorTitleLabel.getFont().deriveFont(Font.BOLD, 12f));
        headerPanel.add(editorTitleLabel, BorderLayout.WEST);

        foldBtn = createToolBarBtn(AppIcons.MINUS, I18nUtils.getString(I18nKeys.CMDEDITOR_MINIMIZE));
        headerPanel.add(wrapCenteredHeaderAction(foldBtn), BorderLayout.EAST);
        card.add(headerPanel, BorderLayout.NORTH);

        // 2. 中间：代码编辑视口（无外边距，充满左右及顶部，支持 Shell 语法高亮与中文字体回退）
        commandTextArea = new JTextArea();
        FallbackTextAreaUI.applyShellSyntax(commandTextArea);
        commandTextArea.setFont(FontUtils.getTerminalFont(Font.PLAIN, 13f));
        commandTextArea.setLineWrap(true);
        commandTextArea.setWrapStyleWord(true);
        commandTextArea.setTabSize(4);
        commandTextArea.setOpaque(false);
        commandTextArea.setForeground(UIManager.getColor("Label.foreground"));
        commandTextArea.setCaretColor(UIManager.getColor("Label.foreground"));
        commandTextArea.setBorder(new EmptyBorder(6, 8, 6, 8));

        JScrollPane editorScrollPane = createTransparentScrollPane(
                commandTextArea,
                ThemeUtils.createDynamicMatteBorder(0, 0, 1, 0, ThemeUtils::getHeaderSeparatorColor)
        );
        card.add(editorScrollPane, BorderLayout.CENTER);

        // 3. 底栏：保存、格式化、选项、发送到下拉框、发送按钮
        JPanel bottomPanel = new JPanel(new BorderLayout());
        bottomPanel.setOpaque(false);
        bottomPanel.setBorder(new EmptyBorder(4, 8, 4, 8));

        JPanel leftBtns = new JPanel(new FlowLayout(FlowLayout.LEFT, 4, 0));
        leftBtns.setOpaque(false);

        saveBtn = new JButton(I18nUtils.getString(I18nKeys.COMMON_SAVE));
        saveBtn.putClientProperty("JButton.buttonType", "toolBarButton");
        saveBtn.setFocusable(false);
        saveBtn.setCursor(Cursor.getPredefinedCursor(Cursor.HAND_CURSOR));
        saveBtn.setToolTipText(I18nUtils.getString(I18nKeys.COMMON_SAVE));

        formatBtn = new JButton(AppIcons.FORMAT.get(AppIcons.SIZE_SMALL));
        formatBtn.putClientProperty("JButton.buttonType", "toolBarButton");
        formatBtn.setToolTipText(I18nUtils.getString(I18nKeys.CMDEDITOR_TOOLTIP_FORMAT));
        formatBtn.setFocusable(false);
        formatBtn.setCursor(Cursor.getPredefinedCursor(Cursor.HAND_CURSOR));

        optionsBtn = new JButton(I18nUtils.getString(I18nKeys.CMDEDITOR_OPTIONS));
        optionsBtn.setIcon(AppIcons.ARROW.getRotated(90, 12));
        optionsBtn.setHorizontalTextPosition(SwingConstants.LEFT);
        optionsBtn.setIconTextGap(4);
        optionsBtn.putClientProperty("JButton.buttonType", "toolBarButton");
        optionsBtn.setFocusable(false);
        optionsBtn.setCursor(Cursor.getPredefinedCursor(Cursor.HAND_CURSOR));

        leftBtns.add(saveBtn);
        leftBtns.add(formatBtn);
        leftBtns.add(optionsBtn);

        JPanel rightBtns = new JPanel(new FlowLayout(FlowLayout.RIGHT, 4, 0));
        rightBtns.setOpaque(false);

        sendToLabel = new JLabel(I18nUtils.getString(I18nKeys.CMDEDITOR_SEND_TO));
        sendToLabel.setFont(sendToLabel.getFont().deriveFont(12f));
        sendToLabel.setForeground(UIManager.getColor("Label.disabledForeground"));

        targetSelectBtn = new DropdownSelectButton<>(new String[]{
                I18nUtils.getString(I18nKeys.CMDEDITOR_CURRENT_SESSION),
                I18nUtils.getString(I18nKeys.CMDEDITOR_ALL_SESSIONS),
                I18nUtils.getString(I18nKeys.CMD_EDITOR_SELECTED_PROJECTS)
        }) {
            @Override
            protected void showDropdownMenu() {
                if (PopupMenuUtils.shouldBlockPopupReopen(this)) {
                    return;
                }
                JPopupMenu menu = buildBroadcastTargetPopupMenu();
                PopupMenuUtils.installToggleListener(menu, this);
                Dimension menuPref = menu.getPreferredSize();
                int btnWidth = getWidth() > 0 ? getWidth() : getPreferredSize().width;
                int popupWidth = Math.max(btnWidth, Math.max(220, menuPref.width));
                int menuHeight = menuPref.height;
                menu.setPreferredSize(new Dimension(popupWidth, menuHeight));
                int x = Math.min(0, btnWidth - popupWidth);
                int y = -menuHeight - 2;
                menu.show(this, x, y);
            }
        };
        targetSelectBtn.setPopupDirection(DropdownSelectButton.PopupDirection.UP);
        targetSelectBtn.putClientProperty("JButton.buttonType", "toolBarButton");
        targetSelectBtn.putClientProperty(FlatClientProperties.STYLE, null);
        targetSelectBtn.setIconTextGap(4);
        targetSelectBtn.addSelectionListener(selected -> {
            int idx = targetSelectBtn.getSelectedIndex();
            if (idx == 1) {
                broadcastTarget = SendCommandEvent.Target.ALL_SESSIONS;
            } else if (idx == 2) {
                broadcastTarget = SendCommandEvent.Target.FOLDER_SESSIONS;
            } else {
                broadcastTarget = SendCommandEvent.Target.CURRENT_SESSION;
            }
            updateTargetSelectButtonDisplay();
        });

        sendBtn = new JButton(I18nUtils.getString(I18nKeys.CMDEDITOR_SEND));
        sendBtn.putClientProperty("JButton.buttonType", "toolBarButton");
        sendBtn.setFocusable(false);
        sendBtn.setCursor(Cursor.getPredefinedCursor(Cursor.HAND_CURSOR));
        sendBtn.setToolTipText(I18nUtils.getString(I18nKeys.CMDEDITOR_SEND));

        rightBtns.add(sendToLabel);
        rightBtns.add(targetSelectBtn);
        rightBtns.add(sendBtn);

        bottomPanel.add(leftBtns, BorderLayout.WEST);
        bottomPanel.add(rightBtns, BorderLayout.EAST);
        card.add(bottomPanel, BorderLayout.SOUTH);

        return card;
    }

    /**
     * 运行时事件交互绑定
     */
    private void initEvents() {
        // 1. 折叠按钮
        foldBtn.addActionListener(e -> EventBusManager.post(new ToggleToolWindowEvent("CommandEditor")));

        // 2. 分类切换下拉菜单
        categoryBtn.addActionListener(e -> showCategoryMenu());

        // 3. 搜索栏切换与实时过滤
        searchToggleBtn.addActionListener(e -> {
            isSearchVisible = !isSearchVisible;
            searchBarPanel.setVisible(isSearchVisible);
            if (isSearchVisible) {
                searchField.requestFocusInWindow();
            } else {
                searchField.setText("");
                filterCommands("");
            }
            leftCard.revalidate();
            leftCard.repaint();
        });

        searchField.addKeyListener(new KeyAdapter() {
            @Override
            public void keyReleased(KeyEvent e) {
                filterCommands(searchField.getText().trim());
            }
        });

        // 4. 新建脚本按钮
        addScriptBtn.addActionListener(e -> createNewCommandDialog());

        // 5. 编辑器快捷键绑定
        commandTextArea.getInputMap().put(KeyStroke.getKeyStroke("meta ENTER"), "sendCmd");
        commandTextArea.getInputMap().put(KeyStroke.getKeyStroke("ctrl ENTER"), "sendCmd");
        commandTextArea.getActionMap().put("sendCmd", new AbstractAction() {
            @Override
            public void actionPerformed(ActionEvent e) {
                sendCommands();
            }
        });

        commandTextArea.getInputMap().put(KeyStroke.getKeyStroke("meta S"), "saveScript");
        commandTextArea.getInputMap().put(KeyStroke.getKeyStroke("ctrl S"), "saveScript");
        commandTextArea.getActionMap().put("saveScript", new AbstractAction() {
            @Override
            public void actionPerformed(ActionEvent e) {
                saveCurrentCommand();
            }
        });

        // 格式化快捷键：⌥⌘L (Mac) 或 Ctrl+Alt+L (Win/Linux)
        commandTextArea.getInputMap().put(KeyStroke.getKeyStroke("meta alt L"), "formatScript");
        commandTextArea.getInputMap().put(KeyStroke.getKeyStroke("ctrl alt L"), "formatScript");
        commandTextArea.getActionMap().put("formatScript", new AbstractAction() {
            @Override
            public void actionPerformed(ActionEvent e) {
                formatScriptContent();
            }
        });

        // 6. 保存按钮
        saveBtn.addActionListener(e -> saveCurrentCommand());

        // 7. 格式化按钮
        formatBtn.addActionListener(e -> formatScriptContent());

        // 8. 选项菜单
        optionsBtn.addActionListener(e -> showOptionsMenu());

        // 9. 发送按钮
        sendBtn.addActionListener(e -> sendCommands());

        // 10. 监听全局配置热更新
        subscribeAppConfigUpdates();
    }

    @SuppressWarnings("resource")
    private void subscribeAppConfigUpdates() {
        EventBusManager.subscribeWeak(this, AppConfigChangedEvent.class,
                event -> SwingUtilities.invokeLater(() -> {
                    if (event != null && event.getConfig() != null) {
                        this.clearAfterSend = event.getConfig().isClearAfterSend();
                        this.appendCR = event.getConfig().isAppendCR();
                    }
                }));
        EventBusManager.subscribeWeak(this, FolderSwitchedEvent.class,
                event -> SwingUtilities.invokeLater(this::updateTargetSelectButtonDisplay));
        EventBusManager.subscribeWeak(this, LocalDataSavedEvent.class, event -> {
            String fileName = event != null ? event.getFileName() : "";
            if ("GitSync".equalsIgnoreCase(fileName)
                    || "ConfigImport".equalsIgnoreCase(fileName)
                    || "command_management.json".equalsIgnoreCase(fileName)) {
                SwingUtilities.invokeLater(this::reloadData);
            }
        });
    }

    /**
     * 刷新分类列表
     */
    private void refreshCategories() {
        if (categoryTitleLabel != null) {
            categoryTitleLabel.setText(currentCategory);
        }
    }

    /**
     * 刷新左侧命令胶囊徽标
     */
    private void refreshScriptBadges() {
        CommandRepository repo = getRepository();
        displayedCommands = repo != null ? repo.findCommandsByCategory(currentCategory) : new ArrayList<>();
        renderBadges();
    }

    /**
     * 关键字过滤渲染命令
     */
    private void filterCommands(String keyword) {
        CommandRepository repo = getRepository();
        if (repo == null) return;
        if (keyword.isEmpty()) {
            displayedCommands = repo.findCommandsByCategory(currentCategory);
        } else {
            displayedCommands = new ArrayList<>();
            String lower = keyword.toLowerCase();
            for (CommandCategory cat : repo.findAll()) {
                if (cat.getCommands() != null) {
                    for (CommandItem item : cat.getCommands()) {
                        if ((item.getName() != null && item.getName().toLowerCase().contains(lower))
                                || (item.getCommandText() != null && item.getCommandText().toLowerCase().contains(lower))) {
                            displayedCommands.add(item);
                        }
                    }
                }
            }
        }
        renderBadges();
    }

    /**
     * 渲染流式命令胶囊组件
     */
    private void renderBadges() {
        badgesPanel.removeAll();
        badgeButtonList.clear();

        if (displayedCommands.isEmpty()) {
            JLabel emptyLabel = new JLabel(I18nUtils.getString(I18nKeys.CMDEDITOR_EMPTY_HINT));
            emptyLabel.setFont(emptyLabel.getFont().deriveFont(11.5f));
            emptyLabel.setForeground(UIManager.getColor("Label.disabledForeground"));
            emptyLabel.setBorder(new EmptyBorder(16, 8, 16, 8));
            badgesPanel.add(emptyLabel);
        } else {
            for (CommandItem item : displayedCommands) {
                JButton badgeBtn = createCommandBadgeButton(item);
                badgeButtonList.add(badgeBtn);
                badgesPanel.add(badgeBtn);
            }

            // 若当前未选中命令或选中项已不在列表中，默认选中第一项
            if (selectedCommand == null || !displayedCommands.contains(selectedCommand)) {
                selectCommand(displayedCommands.getFirst());
            } else {
                updateBadgeSelectionStyles();
            }
        }

        badgesPanel.revalidate();
        badgesPanel.repaint();
    }

    /**
     * 创建单个 Shell 命令胶囊徽标按钮
     */
    private JButton createCommandBadgeButton(CommandItem item) {
        JButton btn = new JButton(item.getName()) {
            @Override
            protected void paintComponent(Graphics g) {
                Graphics2D g2 = (Graphics2D) g.create();
                try {
                    g2.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
                    int w = getWidth();
                    int h = getHeight();
                    int arc = 6;
                    boolean isDark = ThemeUtils.isDark();
                    boolean isSelected = item.equals(selectedCommand);
                    ButtonModel model = getModel();
                    boolean hovered = model.isRollover();
                    boolean pressed = model.isPressed();

                    boolean hasWallpaper = AreaWallpaperRenderer.forArea(AreaType.SFTP).hasWallpaper();
                    Color bg;
                    Color border;
                    if (isSelected) {
                        if (hasWallpaper) {
                            border = isDark ? new Color(255, 255, 255, 96) : new Color(0, 0, 0, 72);
                            bg = isDark
                                    ? (pressed ? new Color(255, 255, 255, 64) : (hovered ? new Color(255, 255, 255, 52) : new Color(255, 255, 255, 40)))
                                    : (pressed ? new Color(255, 255, 255, 235) : (hovered ? new Color(255, 255, 255, 220) : new Color(255, 255, 255, 200)));
                        } else {
                            border = new Color(0x35, 0x74, 0xF0);
                            bg = isDark
                                    ? (pressed ? new Color(53, 116, 240, 80) : (hovered ? new Color(53, 116, 240, 65) : new Color(53, 116, 240, 48)))
                                    : (hovered ? new Color(210, 230, 255) : new Color(235, 242, 255));
                        }
                    } else {
                        // 对标右侧通知面板卡片的浅色半透明背景
                        if (isDark) {
                            if (pressed) {
                                bg = new Color(255, 255, 255, 12);
                                border = new Color(255, 255, 255, 22);
                            } else if (hovered) {
                                bg = new Color(255, 255, 255, 28);
                                border = new Color(255, 255, 255, 40);
                            } else {
                                bg = new Color(255, 255, 255, 16);
                                border = new Color(255, 255, 255, 24);
                            }
                        } else {
                            if (pressed) {
                                bg = new Color(0, 0, 0, 18);
                                border = new Color(0, 0, 0, 30);
                            } else if (hovered) {
                                bg = new Color(0, 0, 0, 14);
                                border = new Color(0, 0, 0, 24);
                            } else {
                                bg = new Color(0, 0, 0, 8);
                                border = new Color(0, 0, 0, 18);
                            }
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
        };
        btn.setOpaque(false);
        btn.setContentAreaFilled(false);
        btn.setBorderPainted(false);
        btn.setFocusPainted(false);
        btn.setRolloverEnabled(true);
        btn.setIcon(AppIcons.FILE_SHELL.get(AppIcons.SIZE_SMALL));
        btn.setFont(FontUtils.getUIFont(Font.PLAIN, 12f));
        btn.setFocusable(false);
        btn.setCursor(Cursor.getPredefinedCursor(Cursor.HAND_CURSOR));
        btn.setBorder(new EmptyBorder(3, 8, 3, 8));
        btn.setToolTipText("<html><b>" + item.getName() + "</b><br><pre>" + escapeHtml(item.getCommandText()) + "</pre></html>");

        updateSingleBadgeStyle(btn, item.equals(selectedCommand));

        // 单击选中、双击执行
        btn.addMouseListener(new MouseAdapter() {
            @Override
            public void mouseEntered(MouseEvent e) {
                btn.repaint();
            }

            @Override
            public void mouseExited(MouseEvent e) {
                btn.repaint();
            }

            @Override
            public void mouseClicked(MouseEvent e) {
                if (SwingUtilities.isLeftMouseButton(e)) {
                    selectCommand(item);
                    if (e.getClickCount() == 2) {
                        sendCommands();
                    }
                } else if (SwingUtilities.isRightMouseButton(e)) {
                    selectCommand(item);
                    showBadgeContextMenu(btn, item, e.getX(), e.getY());
                }
            }
        });

        return btn;
    }

    /**
     * 更新单个徽标按钮的外观样式（未选中态 vs 选中亮蓝态）
     */
    private void updateSingleBadgeStyle(JButton btn, boolean isSelected) {
        boolean isDark = ThemeUtils.isDark();
        btn.setIcon(AppIcons.FILE_SHELL.get(AppIcons.SIZE_SMALL));
        if (isSelected) {
            Color activeFg = isDark ? Color.WHITE : new Color(0x1B, 0x59, 0xD4);
            btn.setForeground(activeFg);
            btn.setBackground(isDark ? new Color(53, 116, 240, 48) : new Color(235, 242, 255));
        } else {
            Color normalFg = isDark ? new Color(230, 234, 240) : new Color(30, 36, 45);
            btn.setForeground(normalFg);
            btn.setBackground(isDark ? new Color(255, 255, 255, 16) : new Color(0, 0, 0, 8));
        }
        btn.repaint();
    }

    /**
     * 选中指定命令并载入右侧代码编辑器
     */
    private void selectCommand(CommandItem item) {
        selectedCommand = item;
        if (item != null) {
            editorTitleLabel.setText(I18nUtils.getString(I18nKeys.CMDEDITOR_TITLE) + " - " + item.getName());
            commandTextArea.setText(item.getCommandText() != null ? item.getCommandText() : "");
            commandTextArea.setCaretPosition(0);
            appendCR = item.isAppendCr();
        } else {
            editorTitleLabel.setText(I18nUtils.getString(I18nKeys.CMDEDITOR_TITLE));
            commandTextArea.setText("");
        }
        updateBadgeSelectionStyles();
    }

    /**
     * 批量更新所有徽标的高亮选中状态
     */
    private void updateBadgeSelectionStyles() {
        for (int i = 0; i < displayedCommands.size() && i < badgeButtonList.size(); i++) {
            CommandItem item = displayedCommands.get(i);
            JButton btn = badgeButtonList.get(i);
            updateSingleBadgeStyle(btn, item.equals(selectedCommand));
        }
    }

    /**
     * 弹出分类切换菜单
     */
    private void showCategoryMenu() {
        if (PopupMenuUtils.shouldBlockPopupReopen(categoryBtn)) {
            return;
        }
        JPopupMenu menu = new JPopupMenu();
        CommandRepository repo = getRepository();
        List<String> categories = repo != null ? repo.getCategoryNames() : List.of(AppConstants.DEFAULT_SCRIPT_CATEGORY);

        for (String cat : categories) {
            boolean isCurrent = cat.equals(currentCategory);
            AppIcons icon = isCurrent ? AppIcons.FLASH : AppIcons.FOLDER;
            JMenuItem catItem = PopupMenuUtils.createMenuItem(cat, icon, e -> {
                currentCategory = cat;
                refreshCategories();
                refreshScriptBadges();
            });
            if (isCurrent) {
                catItem.setFont(catItem.getFont().deriveFont(Font.BOLD));
            }
            menu.add(catItem);
        }

        menu.addSeparator();

        menu.add(PopupMenuUtils.createMenuItem(I18nUtils.getString(I18nKeys.CMDEDITOR_NEW_CATEGORY), AppIcons.ADD_ROUNDED, e -> createNewCategoryDialog()));

        if (!AppConstants.DEFAULT_SCRIPT_CATEGORY.equals(currentCategory)) {
            menu.add(PopupMenuUtils.createMenuItem(I18nUtils.getString(I18nKeys.CMDEDITOR_RENAME_CATEGORY), AppIcons.EDIT, e -> renameCurrentCategoryDialog()));
            menu.add(PopupMenuUtils.createMenuItem(I18nUtils.getString(I18nKeys.CMDEDITOR_DELETE_CATEGORY), AppIcons.MINUS, e -> deleteCurrentCategoryDialog()));
        }

        PopupMenuUtils.installToggleListener(menu, categoryBtn);
        menu.show(categoryBtn, 0, categoryBtn.getHeight() + 2);
    }

    /**
     * 弹出命令胶囊徽标右键管理菜单
     */
    private void showBadgeContextMenu(Component invoker, CommandItem item, int x, int y) {
        JPopupMenu menu = new JPopupMenu();

        JMenuItem runItem = new JMenuItem(I18nUtils.getString(I18nKeys.CMDEDITOR_SEND));
        runItem.setIcon(AppIcons.FLASH.get(AppIcons.SIZE_SMALL));
        runItem.addActionListener(e -> sendCommands());
        menu.add(runItem);

        menu.addSeparator();

        JMenuItem renameItem = new JMenuItem(I18nUtils.getString(I18nKeys.COMMON_RENAME) + "...");
        renameItem.setIcon(AppIcons.EDIT.get(AppIcons.SIZE_SMALL));
        renameItem.addActionListener(e -> {
            String newName = QuickPromptDialog.showTextInput(mainWindow,
                    I18nUtils.getString(I18nKeys.COMMON_RENAME),
                    I18nUtils.getString(I18nKeys.CMDEDITOR_PROMPT_SCRIPT_NAME),
                    item.getName());
            if (newName != null && !newName.trim().isEmpty() && !newName.trim().equals(item.getName())) {
                CommandRepository repo = getRepository();
                if (repo != null) {
                    repo.deleteCommand(currentCategory, item.getName());
                    item.setName(newName.trim());
                    repo.saveOrUpdateCommand(currentCategory, item);
                }
                selectCommand(item);
                renderBadges();
            }
        });
        menu.add(renameItem);

        JMenuItem moveCatItem = new JMenuItem(I18nUtils.getString(I18nKeys.CMDEDITOR_TOOLTIP_SWITCH_CATEGORY) + "...");
        moveCatItem.setIcon(AppIcons.FOLDER.get(AppIcons.SIZE_SMALL));
        moveCatItem.addActionListener(e -> {
            CommandRepository repo = getRepository();
            if (repo == null) return;
            List<String> categories = repo.getCategoryNames();
            String chosen = QuickPromptDialog.showSelection(mainWindow,
                    I18nUtils.getString(I18nKeys.CMDEDITOR_RENAME_CATEGORY_TITLE),
                    null,
                    categories,
                    currentCategory);
            if (chosen != null && !chosen.trim().isEmpty() && !chosen.trim().equals(currentCategory)) {
                repo.deleteCommand(currentCategory, item.getName());
                repo.saveOrUpdateCommand(chosen.trim(), item);
                refreshScriptBadges();
            }
        });
        menu.add(moveCatItem);

        JMenuItem copyItem = new JMenuItem(I18nUtils.getString(I18nKeys.SYSINFO_COPY));
        copyItem.setIcon(AppIcons.FILE.get(AppIcons.SIZE_SMALL));
        copyItem.addActionListener(e -> {
            if (item.getCommandText() != null) {
                Toolkit.getDefaultToolkit().getSystemClipboard().setContents(new StringSelection(item.getCommandText()), null);
                ToastUtils.showToast(this, I18nUtils.getString(I18nKeys.KEYMANAGER_MSG_COPIED));
            }
        });
        menu.add(copyItem);

        menu.addSeparator();

        JMenuItem deleteItem = new JMenuItem(I18nUtils.getString(I18nKeys.COMMON_DELETE));
        deleteItem.setIcon(AppIcons.MINUS.get(AppIcons.SIZE_SMALL));
        deleteItem.addActionListener(e -> {
            int confirm = JOptionPane.showConfirmDialog(mainWindow,
                    I18nUtils.getString(I18nKeys.CMDEDITOR_CONFIRM_DELETE_SCRIPT, item.getName()),
                    I18nUtils.getString(I18nKeys.COMMON_CONFIRM_DELETE), JOptionPane.YES_NO_OPTION);
            if (confirm == JOptionPane.YES_OPTION) {
                CommandRepository repo = getRepository();
                if (repo != null) {
                    repo.deleteCommand(currentCategory, item.getName());
                }
                if (item.equals(selectedCommand)) {
                    selectedCommand = null;
                }
                refreshScriptBadges();
                ToastUtils.showToast(this, I18nUtils.getString(I18nKeys.CMDEDITOR_DELETE));
            }
        });
        menu.add(deleteItem);

        menu.show(invoker, x, y);
    }

    /**
     * 弹出右侧底栏选项菜单
     */
    private void showOptionsMenu() {
        JPopupMenu optionsMenu = new JPopupMenu();
        JMenuItem shortcutItem = new JMenuItem(I18nUtils.getString(I18nKeys.CMDEDITOR_SEND_SHORTCUT));
        shortcutItem.setEnabled(false);
        optionsMenu.add(shortcutItem);

        JMenuItem saveShortcutItem = new JMenuItem(I18nUtils.getString(I18nKeys.COMMON_SAVE));
        saveShortcutItem.setEnabled(false);
        optionsMenu.add(saveShortcutItem);
        optionsMenu.addSeparator();

        JCheckBoxMenuItem clearItem = new JCheckBoxMenuItem(I18nUtils.getString(I18nKeys.CMDEDITOR_CLEAR_AFTER_SEND), clearAfterSend);
        clearItem.addActionListener(e -> clearAfterSend = clearItem.isSelected());
        optionsMenu.add(clearItem);

        JCheckBoxMenuItem appendCRItem = new JCheckBoxMenuItem(I18nUtils.getString(I18nKeys.CMDEDITOR_ADD_CR), appendCR);
        appendCRItem.addActionListener(e -> {
            appendCR = appendCRItem.isSelected();
            if (selectedCommand != null) {
                selectedCommand.setAppendCr(appendCR);
                CommandRepository repo = getRepository();
                if (repo != null) {
                    repo.saveOrUpdateCommand(currentCategory, selectedCommand);
                }
            }
        });
        optionsMenu.add(appendCRItem);

        PopupMenuUtils.installToggleListener(optionsMenu, optionsBtn);
        if (PopupMenuUtils.shouldBlockPopupReopen(optionsBtn)) {
            return;
        }
        optionsMenu.show(optionsBtn, 0, -optionsMenu.getPreferredSize().height);
    }

    /**
     * 新建命令对话框
     */
    private void createNewCommandDialog() {
        String name = QuickPromptDialog.showTextInput(mainWindow,
                I18nUtils.getString(I18nKeys.CMDEDITOR_NEW_SCRIPT_TITLE),
                I18nUtils.getString(I18nKeys.CMDEDITOR_PROMPT_SCRIPT_NAME),
                "");
        if (name != null && !name.trim().isEmpty()) {
            CommandItem newItem = new CommandItem(name.trim(), "", true);
            CommandRepository repo = getRepository();
            if (repo != null) {
                repo.saveOrUpdateCommand(currentCategory, newItem);
            }
            refreshScriptBadges();
            selectCommand(newItem);
            commandTextArea.requestFocusInWindow();
        }
    }

    /**
     * 新建分类对话框
     */
    private void createNewCategoryDialog() {
        String name = QuickPromptDialog.showTextInput(mainWindow,
                I18nUtils.getString(I18nKeys.TOPBAR_TITLE_NEW_CATEGORY),
                I18nUtils.getString(I18nKeys.TOPBAR_PROMPT_NEW_CATEGORY),
                "");
        if (name != null && !name.trim().isEmpty()) {
            CommandRepository repo = getRepository();
            if (repo != null) {
                repo.addCategory(name.trim());
            }
            currentCategory = name.trim();
            refreshCategories();
            refreshScriptBadges();
            ToastUtils.showToast(this, I18nUtils.getString(I18nKeys.TOPBAR_TITLE_NEW_CATEGORY));
        }
    }

    /**
     * 重命名分类对话框
     */
    private void renameCurrentCategoryDialog() {
        String newName = QuickPromptDialog.showTextInput(mainWindow,
                I18nUtils.getString(I18nKeys.CMDEDITOR_RENAME_CATEGORY_TITLE),
                I18nUtils.getString(I18nKeys.TOPBAR_PROMPT_NEW_CATEGORY),
                currentCategory);
        if (newName != null && !newName.trim().isEmpty() && !newName.trim().equals(currentCategory)) {
            CommandRepository repo = getRepository();
            if (repo != null) {
                repo.renameCategory(currentCategory, newName.trim());
            }
            currentCategory = newName.trim();
            refreshCategories();
            refreshScriptBadges();
            ToastUtils.showToast(this, I18nUtils.getString(I18nKeys.CMDEDITOR_RENAME_CATEGORY_TITLE));
        }
    }

    /**
     * 删除分类对话框
     */
    private void deleteCurrentCategoryDialog() {
        int confirm = JOptionPane.showConfirmDialog(mainWindow,
                I18nUtils.getString(I18nKeys.CMDEDITOR_CONFIRM_DELETE_CATEGORY, currentCategory),
                I18nUtils.getString(I18nKeys.CMDEDITOR_DELETE_CATEGORY_TITLE), JOptionPane.YES_NO_OPTION);
        if (confirm == JOptionPane.YES_OPTION) {
            CommandRepository repo = getRepository();
            if (repo != null) {
                repo.deleteCategory(currentCategory);
            }
            currentCategory = AppConstants.DEFAULT_SCRIPT_CATEGORY;
            refreshCategories();
            refreshScriptBadges();
            ToastUtils.showToast(this, I18nUtils.getString(I18nKeys.COMMON_DELETE));
        }
    }

    /**
     * 保存当前编辑器中的命令内容
     */
    private void saveCurrentCommand() {
        String content = commandTextArea.getText();
        CommandRepository repo = getRepository();
        if (selectedCommand != null) {
            selectedCommand.setCommandText(content);
            selectedCommand.setAppendCr(appendCR);
            if (repo != null) {
                repo.saveOrUpdateCommand(currentCategory, selectedCommand);
            }
            ToastUtils.showToast(this, I18nUtils.getString(I18nKeys.COMMON_SAVE));
            renderBadges();
        } else {
            String name = QuickPromptDialog.showTextInput(mainWindow,
                    I18nUtils.getString(I18nKeys.CMDEDITOR_NEW_SCRIPT_TITLE),
                    I18nUtils.getString(I18nKeys.CMDEDITOR_PROMPT_SCRIPT_NAME),
                    "");
            if (name != null && !name.trim().isEmpty()) {
                CommandItem newItem = new CommandItem(name.trim(), content, appendCR);
                if (repo != null) {
                    repo.saveOrUpdateCommand(currentCategory, newItem);
                }
                refreshScriptBadges();
                selectCommand(newItem);
                ToastUtils.showToast(this, I18nUtils.getString(I18nKeys.COMMON_SAVE));
            }
        }
    }

    /**
     * 格式化整理当前脚本内容
     */
    private void formatScriptContent() {
        String text = commandTextArea.getText();
        if (text == null || text.trim().isEmpty()) return;
        int caretPos = commandTextArea.getCaretPosition();
        String formatted = ShellCodeFormatter.format(text);
        if (!text.equals(formatted)) {
            commandTextArea.setText(formatted);
            commandTextArea.setCaretPosition(Math.min(caretPos, formatted.length()));
            ToastUtils.showToast(this, I18nUtils.getString(I18nKeys.CMDEDITOR_TOAST_FORMATTED));
        }
    }

    /**
     * 发送指令到目标会话（支持当前会话、全部会话以及多选已打开项目广播）
     */
    void sendCommands() {
        String code = commandTextArea.getText();
        if (code == null || code.trim().isEmpty()) {
            ToastUtils.showToast(this, I18nUtils.getString(I18nKeys.CMDEDITOR_MSG_EMPTY_CONTENT));
            return;
        }
        if (appendCR) {
            if (!code.endsWith("\r") && !code.endsWith("\n")) {
                code += "\r";
            }
        }
        if (broadcastTarget == SendCommandEvent.Target.FOLDER_SESSIONS) {
            List<String> targetFolders = getSelectedOpenedBroadcastFolders();
            if (targetFolders.isEmpty()) {
                ToastUtils.showWarning(this, I18nUtils.getString(I18nKeys.CMD_EDITOR_MSG_SELECT_PROJECTS));
                return;
            }
            EventBusManager.post(new SendCommandEvent(code, SendCommandEvent.Target.FOLDER_SESSIONS, targetFolders));
        } else if (broadcastTarget == SendCommandEvent.Target.ALL_SESSIONS) {
            EventBusManager.post(new SendCommandEvent(code, SendCommandEvent.Target.ALL_SESSIONS));
        } else {
            EventBusManager.post(new SendCommandEvent(code, SendCommandEvent.Target.CURRENT_SESSION));
        }
        if (clearAfterSend) {
            commandTextArea.setText("");
        }
    }

    /**
     * 构建「发送到」三级广播模式及已打开项目多选弹出菜单。
     */
    JPopupMenu buildBroadcastTargetPopupMenu() {
        List<String> openedFolders = getOpenedFolders();
        pruneSelectedBroadcastFolders(openedFolders);
        return BroadcastTargetMenuFactory.build(new BroadcastTargetMenuFactory.Config(
                () -> broadcastTarget,
                target -> broadcastTarget = target != null ? target : SendCommandEvent.Target.CURRENT_SESSION,
                this::getOpenedFolders,
                this::getSelectedOpenedBroadcastFolders,
                (folder, selected) -> {
                    if (selected) {
                        selectedBroadcastFolders.add(folder);
                    } else {
                        selectedBroadcastFolders.remove(folder);
                    }
                },
                folders -> {
                    selectedBroadcastFolders.clear();
                    if (folders != null) {
                        selectedBroadcastFolders.addAll(folders);
                    }
                },
                this::resolveActiveFolderName,
                this::getFolderSessionCount,
                this::updateTargetSelectButtonDisplay
        ));
    }

    public SendCommandEvent.Target getBroadcastTarget() {
        return broadcastTarget;
    }

    public void selectBroadcastTarget(SendCommandEvent.Target target) {
        this.broadcastTarget = target != null ? target : SendCommandEvent.Target.CURRENT_SESSION;
        if (this.broadcastTarget == SendCommandEvent.Target.FOLDER_SESSIONS) {
            List<String> opened = getOpenedFolders();
            pruneSelectedBroadcastFolders(opened);
            if (selectedBroadcastFolders.isEmpty() && !opened.isEmpty()) {
                String active = resolveActiveFolderName();
                selectedBroadcastFolders.add(opened.contains(active) ? active : opened.get(0));
            }
        }
        updateTargetSelectButtonDisplay();
    }

    public void setSelectedBroadcastFolders(Collection<String> folders) {
        selectedBroadcastFolders.clear();
        if (folders != null) {
            for (String f : folders) {
                if (f != null && !f.isBlank()) {
                    selectedBroadcastFolders.add(f.trim());
                }
            }
        }
        updateTargetSelectButtonDisplay();
    }

    public List<String> getSelectedOpenedBroadcastFolders() {
        List<String> opened = getOpenedFolders();
        pruneSelectedBroadcastFolders(opened);
        List<String> ordered = new ArrayList<>();
        for (String folder : opened) {
            if (selectedBroadcastFolders.contains(folder)) {
                ordered.add(folder);
            }
        }
        return ordered;
    }

    void setOpenedFoldersSupplierForTesting(Supplier<List<String>> supplier,
                                            Function<String, Integer> sessionCountProvider) {
        this.openedFoldersSupplier = supplier;
        this.folderSessionCountProvider = sessionCountProvider;
        updateTargetSelectButtonDisplay();
    }

    private List<String> getOpenedFolders() {
        if (openedFoldersSupplier != null) {
            List<String> supplied = openedFoldersSupplier.get();
            if (supplied != null && !supplied.isEmpty()) {
                return new ArrayList<>(supplied);
            }
        }
        if (mainWindow != null && mainWindow.getTerminalAreaController() != null
                && mainWindow.getTerminalAreaController().getModel() != null) {
            TerminalModel model = mainWindow.getTerminalAreaController().getModel();
            List<String> opened = model.getOpenedFolders();
            if (opened != null && !opened.isEmpty()) {
                return new ArrayList<>(opened);
            }
        }
        return List.of(AppConstants.DEFAULT_FOLDER);
    }

    private String resolveActiveFolderName() {
        if (mainWindow != null && mainWindow.getTerminalAreaController() != null) {
            String active = mainWindow.getTerminalAreaController().getCurrentFolder();
            if (active != null && !active.isBlank()) {
                return active;
            }
        }
        return AppConstants.DEFAULT_FOLDER;
    }

    private int getFolderSessionCount(String folderName) {
        if (folderSessionCountProvider != null) {
            Integer count = folderSessionCountProvider.apply(folderName);
            return count != null ? Math.max(0, count) : 0;
        }
        if (mainWindow != null && mainWindow.getTerminalAreaController() != null
                && mainWindow.getTerminalAreaController().getModel() != null) {
            List<TerminalTab> tabs = mainWindow.getTerminalAreaController().getModel()
                    .getFolderTabsMap().get(folderName);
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
        return 0;
    }

    private void pruneSelectedBroadcastFolders(List<String> openedFolders) {
        selectedBroadcastFolders.retainAll(openedFolders);
    }

    private void updateTargetSelectButtonDisplay() {
        if (targetSelectBtn == null) {
            return;
        }
        if (broadcastTarget == SendCommandEvent.Target.ALL_SESSIONS) {
            targetSelectBtn.setText(I18nUtils.getString(I18nKeys.CMDEDITOR_ALL_SESSIONS));
            targetSelectBtn.setToolTipText(null);
        } else if (broadcastTarget == SendCommandEvent.Target.FOLDER_SESSIONS) {
            List<String> selected = getSelectedOpenedBroadcastFolders();
            if (selected.isEmpty()) {
                targetSelectBtn.setText(I18nUtils.getString(I18nKeys.CMD_EDITOR_SELECTED_PROJECTS));
                targetSelectBtn.setToolTipText(I18nUtils.getString(I18nKeys.CMD_EDITOR_MSG_SELECT_PROJECTS));
            } else {
                targetSelectBtn.setText(I18nUtils.getString(I18nKeys.CMD_EDITOR_SELECTED_PROJECTS_COUNT, selected.size()));
                targetSelectBtn.setToolTipText(I18nUtils.getString(
                        I18nKeys.CMD_EDITOR_TOOLTIP_SELECTED_PROJECTS, String.join(", ", selected)));
            }
        } else {
            targetSelectBtn.setText(I18nUtils.getString(I18nKeys.CMDEDITOR_CURRENT_SESSION));
            targetSelectBtn.setToolTipText(null);
        }
        targetSelectBtn.revalidate();
        targetSelectBtn.repaint();
    }

    /**
     * 创建标准化工具栏小图标按钮
     */
    private JButton createToolBarBtn(AppIcons icon, String tooltip) {
        JButton btn = new JButton() {
            @Override
            public void updateUI() {
                super.updateUI();
                if (icon != null) {
                    setIcon(icon.get(AppIcons.SIZE_SMALL));
                }
            }
        };
        btn.setIcon(icon.get(AppIcons.SIZE_SMALL));
        btn.putClientProperty("JButton.buttonType", "toolBarButton");
        btn.putClientProperty(FlatClientProperties.STYLE, "arc: 6; margin: 0,0,0,0;");
        btn.setToolTipText(tooltip);
        btn.setFocusable(false);
        btn.setPreferredSize(new Dimension(BTN_SIZE, BTN_SIZE));
        btn.setMinimumSize(new Dimension(BTN_SIZE, BTN_SIZE));
        btn.setMaximumSize(new Dimension(BTN_SIZE, BTN_SIZE));
        btn.setMargin(new Insets(0, 0, 0, 0));
        btn.setCursor(Cursor.getPredefinedCursor(Cursor.HAND_CURSOR));
        return btn;
    }

    @Override
    public void updateUI() {
        super.updateUI();
        refreshThemeIcons();
    }

    /**
     * 跟随当前深浅主题同步刷新命令编辑器内所有工具栏、分类、底栏及命令胶囊图标着色。
     */
    private void refreshThemeIcons() {
        if (folderIconLabel != null) {
            folderIconLabel.setIcon(AppIcons.FOLDER.get(AppIcons.SIZE_MEDIUM));
        }
        if (categoryArrowLabel != null) {
            categoryArrowLabel.setIcon(AppIcons.ARROW.getRotated(90, 13));
        }
        if (searchToggleBtn != null) {
            searchToggleBtn.setIcon(AppIcons.SEARCH.get(AppIcons.SIZE_SMALL));
        }
        if (addScriptBtn != null) {
            addScriptBtn.setIcon(AppIcons.ADD_ROUNDED.get(AppIcons.SIZE_SMALL));
        }
        if (foldBtn != null) {
            foldBtn.setIcon(AppIcons.MINUS.get(AppIcons.SIZE_SMALL));
        }
        if (formatBtn != null) {
            formatBtn.setIcon(AppIcons.FORMAT.get(AppIcons.SIZE_SMALL));
        }
        if (optionsBtn != null) {
            optionsBtn.setIcon(AppIcons.ARROW.getRotated(90, 12));
        }
        if (searchField != null) {
            searchField.setBackground(ThemeUtils.isDark() ? new Color(0x1E, 0x1F, 0x22) : new Color(0xF2, 0xF3, 0xF5));
        }
        if (sendToLabel != null) {
            sendToLabel.setForeground(UIManager.getColor("Label.disabledForeground"));
        }
        if (commandTextArea != null) {
            Color fg = UIManager.getColor("Label.foreground");
            if (fg != null) {
                commandTextArea.setForeground(fg);
                commandTextArea.setCaretColor(fg);
            }
        }
        if (displayedCommands != null && badgeButtonList != null && !badgeButtonList.isEmpty()) {
            updateBadgeSelectionStyles();
        }
    }

    public JLabel getFolderIconLabel() {
        return folderIconLabel;
    }

    public JLabel getCategoryArrowLabel() {
        return categoryArrowLabel;
    }

    public JButton getSearchToggleBtn() {
        return searchToggleBtn;
    }

    public JButton getAddScriptBtn() {
        return addScriptBtn;
    }

    public JButton getFoldBtn() {
        return foldBtn;
    }

    public JButton getFormatBtn() {
        return formatBtn;
    }

    public JButton getOptionsBtn() {
        return optionsBtn;
    }

    public DropdownSelectButton<String> getTargetSelectBtn() {
        return targetSelectBtn;
    }

    /**
     * HTML 转义工具方法
     */
    private String escapeHtml(String text) {
        if (text == null) return "";
        return text.replace("&", "&amp;")
                .replace("<", "&lt;")
                .replace(">", "&gt;")
                .replace("\"", "&quot;");
    }

    public JPanel getLeftCard() {
        return leftCard;
    }

    public JPanel getRightCard() {
        return rightCard;
    }

    public JSplitPane getSplitPane() {
        return splitPane;
    }

    private static JPanel wrapCenteredHeaderAction(JComponent comp) {
        JPanel wrapper = new JPanel(new GridBagLayout());
        wrapper.setOpaque(false);
        GridBagConstraints gbc = new GridBagConstraints();
        gbc.gridx = 0;
        gbc.gridy = 0;
        gbc.anchor = GridBagConstraints.CENTER;
        wrapper.add(comp, gbc);
        return wrapper;
    }

    private static JScrollPane createTransparentScrollPane(Component view, Border border) {
        JScrollPane sp = new JScrollPane(view);
        sp.setBorder(border);
        sp.setOpaque(false);
        sp.getViewport().setOpaque(false);
        sp.getViewport().setScrollMode(JViewport.SIMPLE_SCROLL_MODE);
        sp.setHorizontalScrollBarPolicy(JScrollPane.HORIZONTAL_SCROLLBAR_NEVER);
        sp.setVerticalScrollBarPolicy(JScrollPane.VERTICAL_SCROLLBAR_AS_NEEDED);
        ScrollBarUtils.applyIdeaScrollBar(sp);
        return sp;
    }

    @Override
    protected void paintComponent(Graphics g) {
        paintComponentWithWallpaper(g, AreaType.SFTP);
    }
}
