package com.jgl.bovinishell.ui.dialog;

import com.formdev.flatlaf.FlatClientProperties;
import com.jgl.bovinishell.config.AppConfig;
import com.jgl.bovinishell.config.AppConfigManager;
import com.jgl.bovinishell.config.AppConstants;
import com.jgl.bovinishell.config.AppIcons;
import com.jgl.bovinishell.config.I18nKeys;
import com.jgl.bovinishell.config.McpConfig;
import com.jgl.bovinishell.config.TerminalConfig;
import com.jgl.bovinishell.mcp.security.McpSecurityPolicy;
import com.jgl.bovinishell.mcp.server.EmbeddedMcpHttpServer;
import com.jgl.bovinishell.util.TerminalSelectionColorResolver;
import com.jgl.bovinishell.core.AppExecutors;
import java.util.concurrent.CompletableFuture;
import com.jgl.bovinishell.core.AppLifecycleManager;
import com.jgl.bovinishell.core.EventBusManager;
import com.jgl.bovinishell.core.event.AppConfigChangedEvent;
import com.jgl.bovinishell.ui.ShortcutManager;
import com.jgl.bovinishell.ui.components.AlignedSliderUI;
import com.jgl.bovinishell.ui.components.DropdownSelectButton;
import com.jgl.bovinishell.ui.components.ImageHoverPreviewSupport;
import com.jgl.bovinishell.ui.components.TitledSeparator;
import com.jgl.bovinishell.ui.render.GpuRenderPipeline;
import com.jgl.bovinishell.ui.sync.CloudSyncSettingsPanel;
import com.jgl.bovinishell.utils.FontUtils;
import com.jgl.bovinishell.utils.I18nUtils;
import com.jgl.bovinishell.utils.JavaEnvUtils;
import com.jgl.bovinishell.utils.MacWindowUtils;
import com.jgl.bovinishell.utils.ScrollBarUtils;
import com.jgl.bovinishell.utils.ThemeUtils;
import com.jgl.bovinishell.utils.ToastUtils;
import com.jgl.bovinishell.utils.WindowUtils;
import com.jgl.bovinishell.core.AppContext;
import com.jgl.bovinishell.service.ConfigImportExportService;
import com.jgl.bovinishell.service.ConfigImportExportService.ConfigFileType;
import com.jgl.bovinishell.service.ConfigImportExportService.ImportStrategy;
import com.jgl.bovinishell.model.AreaType;
import com.jgl.bovinishell.updater.AutoUpdateService;
import com.jgl.bovinishell.updater.ReleaseInfo;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import javax.imageio.ImageIO;
import javax.swing.*;
import javax.swing.filechooser.FileNameExtensionFilter;
import javax.swing.table.AbstractTableModel;
import javax.swing.table.DefaultTableCellRenderer;
import javax.swing.table.TableCellRenderer;
import java.awt.image.BufferedImage;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.EnumMap;
import java.util.EnumSet;
import java.util.Map;
import java.util.Set;
import java.util.Locale;
import javax.swing.border.EmptyBorder;
import java.awt.event.ComponentAdapter;
import java.awt.event.ComponentEvent;
import java.awt.event.MouseAdapter;
import java.awt.event.MouseEvent;
import java.awt.event.MouseMotionAdapter;
import javax.swing.event.DocumentEvent;
import javax.swing.event.DocumentListener;
import javax.swing.tree.DefaultMutableTreeNode;
import javax.swing.tree.DefaultTreeCellRenderer;
import javax.swing.tree.DefaultTreeModel;
import javax.swing.tree.TreePath;
import javax.swing.tree.TreeSelectionModel;
import java.awt.*;
import java.awt.datatransfer.StringSelection;
import java.beans.Beans;
import java.io.File;
import java.util.ArrayList;
import java.util.Enumeration;
import java.util.List;

/**
 * 参考 IntelliJ IDEA 架构重构的现代化系统设置中心 (SettingsDialog)
 * <p>
 * 采用 Master-Detail 双栏架构：
 * <ul>
 *   <li>左侧：实时搜索过滤框 + 分类树形导航栏 (JTree)；</li>
 *   <li>顶部：动态面包屑层级路径导航 (Breadcrumb Header)；</li>
 *   <li>右侧：基于 CardLayout 的多分组卡片设置面板；</li>
 *   <li>底部：恢复默认、取消、应用与确定操作栏。</li>
 * </ul>
 */
public class SettingsDialog extends JDialog {
    private static final Logger log = LoggerFactory.getLogger(SettingsDialog.class);

    private static final int DEFAULT_WIDTH = 860;
    private static final int DEFAULT_HEIGHT = 580;
    private static final int MIN_WIDTH = 760;
    private static final int MIN_HEIGHT = 480;
    private static final int SIDEBAR_WIDTH = 220;
    private static final int FORM_HORIZONTAL_GAP = 12;
    private static final int FORM_VERTICAL_GAP = 10;
    private static final float TITLE_FONT_SIZE = 13.5f;
    private static final float LABEL_FONT_SIZE = 12.5f;
    private static final float DESC_FONT_SIZE = 11.5f;

    // 标准化表单栅格尺寸常数 (遵循 macOS HIG 与 IntelliJ IDEA 严苛对齐体系)
    private static final int STANDARD_LABEL_WIDTH = 130;
    private static final int STANDARD_FIELD_WIDTH = 320;
    private static final int MEDIUM_FIELD_WIDTH = 200;
    private static final int COMPACT_FIELD_WIDTH = 140;

    // 卡片面板键名
    private static final String CARD_APPEARANCE = "card_appearance";
    private static final String CARD_AREA_WALLPAPERS = "card_area_wallpapers";
    private static final String CARD_DIALOG_WALLPAPER = "card_dialog_wallpaper";
    private static final String CARD_SYSTEM = "card_system";
    private static final String CARD_KEYMAP = "card_keymap";
    private static final String CARD_TERMINAL_DISPLAY = "card_terminal_display";
    private static final String CARD_TERMINAL_CONN = "card_terminal_conn";
    private static final String CARD_JAVA_ENV = "card_java_env";
    private static final String CARD_SCRIPT_EDITOR = "card_script_editor";
    private static final String CARD_MCP_SERVER = "card_mcp_server";
    private static final String CARD_IMPORT_EXPORT = "card_import_export";
    public static final String CARD_CLOUD_SYNC = "card_cloud_sync";
    private static final String CARD_ABOUT = "card_about";

    // 顶部标题栏
    private JPanel titleBarPanel;
    private JLabel titleLabel;

    // 左侧侧边栏导航
    private JPanel leftSidebarPanel;
    private JTextField searchField;
    private JTree navTree;
    private DefaultMutableTreeNode rootNode;
    private DefaultTreeModel treeModel;

    // 顶部面包屑
    private JLabel breadcrumbLabel;

    // 右侧内容卡片容器
    private JPanel cardsPanel;
    private CardLayout cardLayout;

    // 1. 外观面板组件
    private DropdownSelectButton<String> themeSelectBtn;
    private DropdownSelectButton<String> langSelectBtn;
    private DropdownSelectButton<String> uiFontSelectBtn;
    private DropdownSelectButton<Integer> uiFontSizeSelectBtn;
    private JCheckBox compactModeCheckBox;
    private String currentFrameColorHex = "";
    private int currentFrameTransparency = 100;
    private boolean suppressFrameTranslucencySync = false;
    private final List<Runnable> frameTranslucencyUiSyncCallbacks = new ArrayList<>();
    private JSlider frameTransparencySlider;
    private JButton frameColorBtn;
    private JSpinner frameRedSpinner;
    private JSpinner frameGreenSpinner;
    private JSpinner frameBlueSpinner;
    private JButton frameResetDefaultBtn;

    // 1.1 主体多区域背景壁纸组件与状态（按 左 -> 中 -> 右 -> 下 空间直觉顺序排列）
    private static final AreaType[] ORDERED_AREA_TYPES = {
            AreaType.EXPLORER,    // 左：会话列表
            AreaType.TERMINAL,    // 中：终端与欢迎页
            AreaType.SYSTEM_INFO, // 右：状态与通知
            AreaType.SFTP         // 下：SFTP 与命令
    };
    private static class AreaWallpaperState {
        String path = "";
        String style = "COVER";
        int opacity = 25; // 5 ~ 95
        BufferedImage previewImg = null;
    }
    private final Map<AreaType, AreaWallpaperState> areaWallpaperStates = new EnumMap<>(AreaType.class);
    private AreaType currentSelectedArea = AreaType.EXPLORER;
    private AreaType hoveredMiniMapArea = null;
    private boolean suppressAreaSelectorEvent = false;
    private DropdownSelectButton<String> areaSelectorBtn;
    private JTextField areaWpPathField;
    private JButton areaWpBrowseBtn;
    private JButton areaWpClearBtn;
    private DropdownSelectButton<String> areaWpStyleSelectBtn;
    private JSlider areaWpOpacitySlider;
    private JLabel areaWpOpacityValLabel;
    private JPanel areaWpPreviewCard;

    // 1.2 弹框多区域背景壁纸组件与状态（按 窗 -> 菜 -> 浮 顺序排列：独立对话框、右键与下拉菜单、传输记录悬浮卡片）
    private static final AreaType[] ORDERED_DIALOG_AREA_TYPES = {
            AreaType.DIALOG,          // 窗：独立对话框
            AreaType.POPUP_MENU,      // 菜：右键与下拉操作菜单
            AreaType.FLOATING_POPOVER // 浮：传输记录悬浮卡片
    };
    private AreaType currentSelectedDialogArea = AreaType.DIALOG;
    private AreaType hoveredDialogMiniMapArea = null;
    private boolean suppressDialogSelectorEvent = false;
    private DropdownSelectButton<String> dialogAreaSelectorBtn;
    private JTextField dialogWpPathField;
    private JButton dialogWpBrowseBtn;
    private JButton dialogWpClearBtn;
    private DropdownSelectButton<String> dialogWpStyleSelectBtn;
    private JSlider dialogWpOpacitySlider;
    private JLabel dialogWpOpacityValLabel;
    private JPanel dialogWpPreviewCard;

    // 2. 系统面板组件
    private JCheckBox restoreSessionsCheckBox;
    private JCheckBox confirmExitCheckBox;
    private JLabel dataPathValueLabel;

    // 3. 终端显示组件
    private DropdownSelectButton<String> termFontSelectBtn;
    private DropdownSelectButton<Integer> termFontSizeSelectBtn;
    private DropdownSelectButton<String> cursorShapeSelectBtn;
    private JCheckBox cursorBlinkCheckBox;
    private JCheckBox inlineAutocompleteCheckBox;
    private JCheckBox keywordHighlightCheckBox;
    private JCheckBox mmapScrollbackCheckBox;
    private JCheckBox aiErrorInterceptCheckBox;
    private JTextField wallpaperPathField;
    private JButton wallpaperBrowseBtn;
    private JButton wallpaperClearBtn;
    private DropdownSelectButton<String> wallpaperStyleSelectBtn;
    private JSlider wallpaperOpacitySlider;
    private JLabel wallpaperOpacityValLabel;
    private JPanel wallpaperPreviewCard;
    private BufferedImage previewImageCache;

    // 3.1 终端文本选区组件
    private DropdownSelectButton<String> selectionModeSelectBtn;
    private JButton selectionColorBtn;
    private JLabel selectionColorHexLabel;
    private JSlider selectionOpacitySlider;
    private JLabel selectionOpacityValLabel;
    private JPanel selectionPreviewCard;
    private String currentCustomColorHex = "#2555A0";

    // 4. 终端连接组件
    private JTextField defaultPortField;
    private DropdownSelectButton<Integer> timeoutSelectBtn;
    private DropdownSelectButton<Integer> keepAliveSelectBtn;

    // 5. Java 环境组件
    private JTextField javaHomeField;
    private DropdownSelectButton<JavaEnvItem> detectedJavaSelectBtn;
    private JButton refreshBtn;
    private JButton browseBtn;
    private JLabel javaStatusLabel;
    private JLabel jvmVersionLabel;
    private JLabel jvmPathLabel;

    // 6. 脚本编辑器组件
    private JCheckBox clearAfterSendCheckBox;
    private JCheckBox appendCRCheckBox;
    private JTextField shfmtPathField;
    private JButton shfmtBrowseBtn;
    private JButton shfmtDetectBtn;
    private JLabel shfmtStatusLabel;
    private DropdownSelectButton<String> playbookPolicySelectBtn;

    // 6.1 MCP 服务组件
    private JCheckBox mcpEnabledCheckBox;
    private JTextField mcpPortField;
    private JTextField mcpAuthTokenField;
    private JButton mcpRegenTokenBtn;
    private DropdownSelectButton<String> mcpPolicySelectBtn;
    private DropdownSelectButton<Integer> mcpTimeoutSelectBtn;
    private DropdownSelectButton<Integer> mcpMaxOutputSelectBtn;
    private JButton mcpCopyConfigBtn;
    private CloudSyncSettingsPanel cloudSyncSettingsPanel;

    // 7. 关于与自动更新组件
    private JCheckBox autoCheckUpdateCheckBox;
    private JLabel updateStatusLabel;
    private JButton checkUpdateBtn;
    private JButton downloadUpdateBtn;
    private JButton applyUpdateBtn;
    private JButton openReleasePageBtn;
    private JProgressBar updateProgressBar;
    private JTextArea releaseNotesArea;
    private JScrollPane releaseNotesScroll;
    private ReleaseInfo pendingReleaseInfo;
    private File downloadedUpdateFile;

    // 底部操作按钮
    private JButton restoreDefaultsBtn;
    private JButton cancelBtn;
    private JButton applyBtn;
    private JButton okBtn;

    private Window ownerWindow;

    /**
     * 节点数据模型
     */
    public static class NavNodeUserObject {
        private final String title;
        private final String parentCategory;
        private final String cardKey;
        private final String keywords;

        public NavNodeUserObject(String title, String parentCategory, String cardKey, String keywords) {
            this.title = title;
            this.parentCategory = parentCategory;
            this.cardKey = cardKey;
            this.keywords = keywords != null ? keywords.toLowerCase() : "";
        }

        public String getTitle() {
            return title;
        }

        public String getParentCategory() {
            return parentCategory;
        }

        public String getCardKey() {
            return cardKey;
        }

        public boolean matches(String query) {
            if (query == null || query.isBlank()) {
                return true;
            }
            String q = query.toLowerCase().trim();
            return title.toLowerCase().contains(q) || keywords.contains(q)
                    || (parentCategory != null && parentCategory.toLowerCase().contains(q));
        }

        @Override
        public String toString() {
            return title;
        }
    }

    /**
     * Java 环境条目封装
     */
    public static class JavaEnvItem {
        private final String title;
        private final JavaEnvUtils.JavaEnvInfo info;

        public JavaEnvItem(String title, JavaEnvUtils.JavaEnvInfo info) {
            this.title = title;
            this.info = info;
        }

        public String getTitle() {
            return title;
        }

        public JavaEnvUtils.JavaEnvInfo getInfo() {
            return info;
        }

        @Override
        public String toString() {
            return title;
        }
    }

    /**
     * 微调树形控件折叠/展开箭头垂直基准线的图标适配器
     */
    private static class OffsetTreeIcon implements Icon {
        private final Icon delegate;
        private final int yOffset;

        public OffsetTreeIcon(Icon delegate, int yOffset) {
            this.delegate = delegate;
            this.yOffset = yOffset;
        }

        @Override
        public void paintIcon(Component c, Graphics g, int x, int y) {
            if (delegate != null) {
                delegate.paintIcon(c, g, x, y + yOffset);
            }
        }

        @Override
        public int getIconWidth() {
            return delegate != null ? delegate.getIconWidth() : 11;
        }

        @Override
        public int getIconHeight() {
            return delegate != null ? delegate.getIconHeight() : 11;
        }
    }

    public SettingsDialog() {
        this(null);
    }

    public SettingsDialog(Window owner) {
        super(WindowUtils.resolveDialogOwner(owner), I18nUtils.getString(I18nKeys.SETTINGS_DIALOG_TITLE), ModalityType.APPLICATION_MODAL);
        this.ownerWindow = owner;
        initComponents();
        if (!Beans.isDesignTime()) {
            initData();
            initEvents();
        }
    }

    /**
     * 纯 UI 组件初始化（完全参考 IDEA New UI 左右 Master-Detail 架构）
     */
    private void initComponents() {
        setSize(DEFAULT_WIDTH, DEFAULT_HEIGHT);
        setMinimumSize(new Dimension(MIN_WIDTH, MIN_HEIGHT));
        setLocationRelativeTo(getOwner());
        WindowUtils.installEscapeCloseOperation(this);
        getContentPane().setLayout(new BorderLayout());

        Color cardBg = ThemeUtils.getCardBackgroundColor();
        getContentPane().setBackground(cardBg);

        // 统一顶层窗口样式：macOS 原生全窗口内容与透明标题栏集成，红绿灯 34px 严格垂直居中
        MacWindowUtils.applyDialogTrafficLights(this, DialogTitleBarPanel.DEFAULT_HEIGHT);
        getRootPane().putClientProperty(FlatClientProperties.TITLE_BAR_BACKGROUND, cardBg);

        // 顶部标题栏区域（采用统一 DialogTitleBarPanel 规范，消除不对称 padding）
        titleBarPanel = new DialogTitleBarPanel(this, getTitle());
        titleLabel = ((DialogTitleBarPanel) titleBarPanel).getTitleLabel();
        getContentPane().add(titleBarPanel, BorderLayout.NORTH);

        // 1. 左侧侧边栏面板 (搜索框 + 分类导航树，改为主体深色保持 100% 视觉统合，支持底层弹框壁纸透出)
        leftSidebarPanel = new JPanel(new BorderLayout());
        leftSidebarPanel.setPreferredSize(new Dimension(SIDEBAR_WIDTH, -1));
        leftSidebarPanel.setBorder(BorderFactory.createMatteBorder(0, 0, 0, 1, ThemeUtils.getHeaderSeparatorColor()));
        leftSidebarPanel.setOpaque(false);
        leftSidebarPanel.setBackground(cardBg);

        // 搜索框容器
        JPanel searchBox = new JPanel(new BorderLayout());
        searchBox.setOpaque(false);
        searchBox.setBorder(new EmptyBorder(12, 12, 8, 12));

        searchField = new JTextField();
        searchField.putClientProperty(FlatClientProperties.PLACEHOLDER_TEXT, I18nUtils.getString(I18nKeys.SETTINGS_SEARCH_HINT));
        searchField.putClientProperty(FlatClientProperties.TEXT_FIELD_SHOW_CLEAR_BUTTON, true);
        searchField.putClientProperty(FlatClientProperties.STYLE, "arc: " + ThemeUtils.getComponentArc() + "; margin: 3,6,3,6;");
        searchField.setFont(FontUtils.getUIFont(Font.PLAIN, 12f));
        searchBox.add(searchField, BorderLayout.CENTER);
        leftSidebarPanel.add(searchBox, BorderLayout.NORTH);

        // 微调树形节点折叠展开箭头图标垂直偏移，使箭头与汉字标题在 28px 行高中实现完美的视觉基准线对齐
        Icon origCollapsed = UIManager.getIcon("Tree.collapsedIcon");
        Icon origExpanded = UIManager.getIcon("Tree.expandedIcon");
        if (origCollapsed != null && !(origCollapsed instanceof OffsetTreeIcon)) {
            UIManager.put("Tree.collapsedIcon", new OffsetTreeIcon(origCollapsed, -1));
        }
        if (origExpanded != null && !(origExpanded instanceof OffsetTreeIcon)) {
            UIManager.put("Tree.expandedIcon", new OffsetTreeIcon(origExpanded, -1));
        }

        // 导航树
        rootNode = new DefaultMutableTreeNode("Root");
        buildNavigationNodes(rootNode);
        treeModel = new DefaultTreeModel(rootNode);

        navTree = new JTree(treeModel);
        navTree.setRootVisible(false);
        navTree.setShowsRootHandles(true);
        navTree.setRowHeight(28);
        navTree.setOpaque(false);
        navTree.setFont(FontUtils.getUIFont(Font.PLAIN, 12.5f));
        navTree.getSelectionModel().setSelectionMode(TreeSelectionModel.SINGLE_TREE_SELECTION);
        navTree.putClientProperty(FlatClientProperties.STYLE, "selectionArc: 6;");

        // 定制树形节点渲染器（向上补偿基线偏差，实现像素级垂直绝对居中）
        DefaultTreeCellRenderer renderer = new DefaultTreeCellRenderer();
        renderer.setLeafIcon(null);
        renderer.setClosedIcon(null);
        renderer.setOpenIcon(null);
        renderer.setBackgroundNonSelectionColor(new Color(0, 0, 0, 0));
        renderer.setTextNonSelectionColor(UIManager.getColor("Label.foreground"));
        renderer.setTextSelectionColor(Color.WHITE);
        renderer.setFont(FontUtils.getUIFont(Font.PLAIN, 12.5f));
        renderer.setBorder(BorderFactory.createEmptyBorder(0, 0, 3, 0));
        navTree.setCellRenderer(renderer);

        // 展开全部节点
        expandAllNodes(navTree);

        JScrollPane treeScroll = new JScrollPane(navTree);
        treeScroll.setOpaque(false);
        treeScroll.getViewport().setOpaque(false);
        ScrollBarUtils.applyIdeaScrollBar(treeScroll);
        treeScroll.setBorder(null);

        JPanel treeContainer = new JPanel(new BorderLayout());
        treeContainer.setOpaque(false);
        treeContainer.setBorder(new EmptyBorder(0, 12, 8, 12));
        treeContainer.add(treeScroll, BorderLayout.CENTER);

        leftSidebarPanel.add(treeContainer, BorderLayout.CENTER);

        // 2. 右侧内容区 (顶部面包屑 + 卡片内容)
        JPanel rightContentPanel = new JPanel(new BorderLayout());
        rightContentPanel.setOpaque(false);

        // 顶部面包屑栏
        JPanel breadcrumbBar = new JPanel(new BorderLayout());
        breadcrumbBar.setOpaque(false);
        breadcrumbBar.setBorder(new EmptyBorder(12, 16, 8, 16));

        breadcrumbLabel = new JLabel(I18nUtils.getString(I18nKeys.SETTINGS_TREE_APPEARANCE_BEHAVIOR) + "  ›  " + I18nUtils.getString(I18nKeys.SETTINGS_TREE_APPEARANCE));
        breadcrumbLabel.setFont(FontUtils.getUIFont(Font.BOLD, TITLE_FONT_SIZE));
        breadcrumbLabel.setForeground(UIManager.getColor("Label.foreground"));
        breadcrumbBar.add(breadcrumbLabel, BorderLayout.WEST);
        rightContentPanel.add(breadcrumbBar, BorderLayout.NORTH);

        // 卡片容器（移除多余外边距，使内部卡片滚动条贴合右侧窗口边缘与底部分割线）
        cardLayout = new CardLayout();
        cardsPanel = new JPanel(cardLayout);
        cardsPanel.setOpaque(false);
        cardsPanel.setBorder(BorderFactory.createEmptyBorder(0, 0, 0, 0));
        cardsPanel.addComponentListener(new ComponentAdapter() {
            @Override
            public void componentResized(ComponentEvent e) {
                for (Component comp : cardsPanel.getComponents()) {
                    if (comp.isVisible() && comp instanceof JScrollPane sp) {
                        JViewport vp = sp.getViewport();
                        if (vp != null) {
                            Point pos = vp.getViewPosition();
                            Dimension extent = vp.getExtentSize();
                            Dimension view = vp.getViewSize();
                            if (extent.height >= view.height) {
                                vp.setViewPosition(new Point(0, 0));
                            } else if (pos.y > 0 && pos.y + extent.height > view.height) {
                                vp.setViewPosition(new Point(0, Math.max(0, view.height - extent.height)));
                            }
                        }
                    }
                }
            }
        });

        // 构造各个分类的独立设置子面板
        cardsPanel.add(createScrollablePanel(createAppearancePanel()), CARD_APPEARANCE);
        cardsPanel.add(createScrollablePanel(createAreaWallpapersPanel()), CARD_AREA_WALLPAPERS);
        cardsPanel.add(createScrollablePanel(createDialogWallpaperPanel()), CARD_DIALOG_WALLPAPER);
        cardsPanel.add(createScrollablePanel(createSystemSettingsPanel()), CARD_SYSTEM);
        cardsPanel.add(createKeymapPanel(), CARD_KEYMAP);
        cardsPanel.add(createScrollablePanel(createTerminalDisplayPanel()), CARD_TERMINAL_DISPLAY);
        cardsPanel.add(createScrollablePanel(createTerminalConnectionPanel()), CARD_TERMINAL_CONN);
        cardsPanel.add(createScrollablePanel(createJavaRuntimePanel()), CARD_JAVA_ENV);
        cardsPanel.add(createScrollablePanel(createScriptEditorPanel()), CARD_SCRIPT_EDITOR);
        cardsPanel.add(createScrollablePanel(createMcpServerPanel()), CARD_MCP_SERVER);
        cardsPanel.add(createScrollablePanel(createImportExportPanel()), CARD_IMPORT_EXPORT);
        cloudSyncSettingsPanel = new CloudSyncSettingsPanel(this);
        cardsPanel.add(createScrollablePanel(cloudSyncSettingsPanel), CARD_CLOUD_SYNC);
        cardsPanel.add(createScrollablePanel(createAboutPanel()), CARD_ABOUT);

        rightContentPanel.add(cardsPanel, BorderLayout.CENTER);

        // 3. 底部操作栏
        JPanel bottomBar = new JPanel(new BorderLayout());
        bottomBar.setBorder(BorderFactory.createCompoundBorder(
                BorderFactory.createMatteBorder(1, 0, 0, 0, ThemeUtils.getHeaderSeparatorColor()),
                new EmptyBorder(10, 16, 10, 16)
        ));
        bottomBar.setOpaque(false);

        restoreDefaultsBtn = new JButton(I18nUtils.getString(I18nKeys.SETTINGS_BTN_RESTORE));
        restoreDefaultsBtn.putClientProperty("JButton.buttonType", "toolBarButton");
        restoreDefaultsBtn.setFont(FontUtils.getUIFont(Font.PLAIN, 12f));
        restoreDefaultsBtn.setFocusable(false);
        restoreDefaultsBtn.setCursor(Cursor.getPredefinedCursor(Cursor.HAND_CURSOR));

        JPanel rightBtns = new JPanel(new FlowLayout(FlowLayout.RIGHT, 8, 0));
        rightBtns.setOpaque(false);

        cancelBtn = new JButton(I18nUtils.getString(I18nKeys.COMMON_CANCEL));
        cancelBtn.setFont(FontUtils.getUIFont(Font.PLAIN, 12.5f));
        cancelBtn.setFocusable(false);

        applyBtn = new JButton(I18nUtils.getString(I18nKeys.SETTINGS_BTN_APPLY));
        applyBtn.setFont(FontUtils.getUIFont(Font.PLAIN, 12.5f));
        applyBtn.setFocusable(false);

        okBtn = new JButton(I18nUtils.getString(I18nKeys.COMMON_OK));
        okBtn.putClientProperty("JButton.buttonType", "default");
        okBtn.setFont(FontUtils.getUIFont(Font.BOLD, 12.5f));
        okBtn.setFocusable(false);

        rightBtns.add(cancelBtn);
        rightBtns.add(applyBtn);
        rightBtns.add(okBtn);

        bottomBar.add(restoreDefaultsBtn, BorderLayout.WEST);
        bottomBar.add(rightBtns, BorderLayout.EAST);

        getContentPane().add(leftSidebarPanel, BorderLayout.WEST);
        getContentPane().add(rightContentPanel, BorderLayout.CENTER);
        getContentPane().add(bottomBar, BorderLayout.SOUTH);
        DialogWallpaperSupport.install(this);
    }

    /**
     * 构建分类导航树节点
     */
    private void buildNavigationNodes(DefaultMutableTreeNode root) {
        // 1. 外观与行为
        String appearanceBehaviorTitle = I18nUtils.getString(I18nKeys.SETTINGS_TREE_APPEARANCE_BEHAVIOR);
        DefaultMutableTreeNode appearanceCategory = new DefaultMutableTreeNode(
                new NavNodeUserObject(appearanceBehaviorTitle, null, CARD_APPEARANCE, "theme language appearance ui font translucency transparency rgb color 透明度 颜色 四边 毛玻璃"));
        appearanceCategory.add(new DefaultMutableTreeNode(
                new NavNodeUserObject(I18nUtils.getString(I18nKeys.SETTINGS_TREE_APPEARANCE), appearanceBehaviorTitle, CARD_APPEARANCE, "theme language dark light translucency transparency rgb color 透明度 颜色 四边 毛玻璃")));

        // 1.1 区域背景（下设「主体」与「弹框」两个子节点）
        String areaBgTitle = I18nUtils.getString(I18nKeys.SETTINGS_TREE_AREA_WALLPAPERS);
        String areaBgParentBreadcrumb = appearanceBehaviorTitle + "  ›  " + areaBgTitle;
        DefaultMutableTreeNode areaBgCategory = new DefaultMutableTreeNode(
                new NavNodeUserObject(areaBgTitle, appearanceBehaviorTitle, CARD_AREA_WALLPAPERS, "wallpaper background image theme area translucency transparency rgb color 区域背景 壁纸 透明度 颜色 四边"));
        areaBgCategory.add(new DefaultMutableTreeNode(
                new NavNodeUserObject(I18nUtils.getString(I18nKeys.SETTINGS_TREE_AREA_MAIN), areaBgParentBreadcrumb, CARD_AREA_WALLPAPERS, "wallpaper background image theme area explorer sftp terminal system translucency transparency rgb color 主体 左中右下 壁纸 透明度 颜色 四边")));
        areaBgCategory.add(new DefaultMutableTreeNode(
                new NavNodeUserObject(I18nUtils.getString(I18nKeys.SETTINGS_TREE_AREA_DIALOG), areaBgParentBreadcrumb, CARD_DIALOG_WALLPAPER, "wallpaper background image dialog popup menu modal 弹框 弹窗 菜单 壁纸")));
        appearanceCategory.add(areaBgCategory);

        appearanceCategory.add(new DefaultMutableTreeNode(
                new NavNodeUserObject(I18nUtils.getString(I18nKeys.SETTINGS_TREE_SYSTEM), appearanceBehaviorTitle, CARD_SYSTEM, "startup exit confirm restore session")));
        root.add(appearanceCategory);

        // 2. 快捷键（一级顶级分类，与外观与行为同级）
        DefaultMutableTreeNode keymapCategory = new DefaultMutableTreeNode(
                new NavNodeUserObject(I18nUtils.getString(I18nKeys.SETTINGS_TREE_KEYMAP), null, CARD_KEYMAP, "keymap shortcut key hotkey hotkeys shortcut shortcuts binding command"));
        root.add(keymapCategory);

        // 3. 终端与连接
        DefaultMutableTreeNode terminalCategory = new DefaultMutableTreeNode(
                new NavNodeUserObject(I18nUtils.getString(I18nKeys.SETTINGS_TREE_TERMINAL), null, CARD_TERMINAL_DISPLAY, "terminal font cursor ssh port timeout"));
        terminalCategory.add(new DefaultMutableTreeNode(
                new NavNodeUserObject(I18nUtils.getString(I18nKeys.SETTINGS_TREE_TERMINAL_DISPLAY), I18nUtils.getString(I18nKeys.SETTINGS_TREE_TERMINAL), CARD_TERMINAL_DISPLAY, "font size cursor blink")));
        terminalCategory.add(new DefaultMutableTreeNode(
                new NavNodeUserObject(I18nUtils.getString(I18nKeys.SETTINGS_TREE_TERMINAL_CONNECTION), I18nUtils.getString(I18nKeys.SETTINGS_TREE_TERMINAL), CARD_TERMINAL_CONN, "port timeout keepalive")));
        root.add(terminalCategory);

        // 4. Java 运行环境
        DefaultMutableTreeNode envCategory = new DefaultMutableTreeNode(
                new NavNodeUserObject(I18nUtils.getString(I18nKeys.SETTINGS_TREE_RUNTIME_ENV), null, CARD_JAVA_ENV, "java jvm jre jdk java_home runtime"));
        envCategory.add(new DefaultMutableTreeNode(
                new NavNodeUserObject(I18nUtils.getString(I18nKeys.SETTINGS_TREE_JAVA_ENV), I18nUtils.getString(I18nKeys.SETTINGS_TREE_RUNTIME_ENV), CARD_JAVA_ENV, "java_home jdk jre version detect")));
        root.add(envCategory);

        // 5. 编辑器与脚本
        DefaultMutableTreeNode editorCategory = new DefaultMutableTreeNode(
                new NavNodeUserObject(I18nUtils.getString(I18nKeys.SETTINGS_TREE_EDITOR_SCRIPT), null, CARD_SCRIPT_EDITOR, "script editor send cr clear shortcut format shfmt playbook 剧本 策略"));
        editorCategory.add(new DefaultMutableTreeNode(
                new NavNodeUserObject(I18nUtils.getString(I18nKeys.SETTINGS_TREE_SCRIPT_OPTIONS), I18nUtils.getString(I18nKeys.SETTINGS_TREE_EDITOR_SCRIPT), CARD_SCRIPT_EDITOR, "script send cr clear format shfmt playbook policy 剧本 策略")));
        root.add(editorCategory);

        // 5.1 MCP 服务（一级顶级分类）
        DefaultMutableTreeNode mcpCategory = new DefaultMutableTreeNode(
                new NavNodeUserObject(I18nUtils.getString(I18nKeys.MCP_NAV_TITLE), null, CARD_MCP_SERVER, "mcp ai claude cursor windsurf agent server token security"));
        root.add(mcpCategory);

        // 6. 导入导出（一级顶级分类，与外观与行为同级）
        DefaultMutableTreeNode importExportCategory = new DefaultMutableTreeNode(
                new NavNodeUserObject(I18nUtils.getString(I18nKeys.SETTINGS_TREE_IMPORT_EXPORT), null, CARD_IMPORT_EXPORT, "import export backup restore json zip configuration migration transfer"));
        root.add(importExportCategory);

        // 6.1 无服务器云端同步（一级顶级分类）
        DefaultMutableTreeNode cloudSyncCategory = new DefaultMutableTreeNode(
                new NavNodeUserObject(I18nUtils.getString(I18nKeys.CLOUD_SYNC_NAV_TITLE), null, CARD_CLOUD_SYNC, "cloud sync gist github gitee git repo webdav icloud e2ee encrypt backup 云同步 云端同步 坚果云"));
        root.add(cloudSyncCategory);

        // 7. 关于（一级顶级分类）
        DefaultMutableTreeNode aboutCategory = new DefaultMutableTreeNode(
                new NavNodeUserObject(I18nUtils.getString(I18nKeys.SETTINGS_TREE_ABOUT), null, CARD_ABOUT, "about version copyright author update upgrade 自动更新 检查更新 版本升级"));
        root.add(aboutCategory);
    }

    private static class ScrollableFormWrapper extends JPanel implements Scrollable {
        public ScrollableFormWrapper(LayoutManager layout) {
            super(layout);
        }

        @Override
        public Dimension getPreferredScrollableViewportSize() {
            return getPreferredSize();
        }

        @Override
        public int getScrollableUnitIncrement(Rectangle visibleRect, int orientation, int direction) {
            return 20;
        }

        @Override
        public int getScrollableBlockIncrement(Rectangle visibleRect, int orientation, int direction) {
            return 60;
        }

        @Override
        public boolean getScrollableTracksViewportWidth() {
            Container parent = getParent();
            if (parent instanceof JViewport vp) {
                return vp.getWidth() > getPreferredSize().width;
            }
            return true;
        }

        @Override
        public boolean getScrollableTracksViewportHeight() {
            return false;
        }
    }

    private JScrollPane createScrollablePanel(JPanel content) {
        JScrollPane scroll = new JScrollPane(content);
        scroll.setBorder(null);
        scroll.setOpaque(false);
        scroll.getViewport().setOpaque(false);
        scroll.getViewport().setScrollMode(JViewport.SIMPLE_SCROLL_MODE);
        scroll.setHorizontalScrollBarPolicy(ScrollPaneConstants.HORIZONTAL_SCROLLBAR_NEVER);
        ScrollBarUtils.applyIdeaScrollBar(scroll);
        return scroll;
    }

    private JPanel createFormWrapper(JPanel formContent) {
        ScrollableFormWrapper wrapper = new ScrollableFormWrapper(new BorderLayout());
        wrapper.setOpaque(false);
        wrapper.setBorder(new EmptyBorder(4, 16, 12, 0));
        wrapper.add(formContent, BorderLayout.NORTH);
        return wrapper;
    }

    /**
     * 1. 外观面板 (AppearancePanel)
     */
    private JPanel createAppearancePanel() {
        JPanel form = new JPanel(new GridBagLayout());
        form.setOpaque(false);
        GridBagConstraints gbc = new GridBagConstraints();
        gbc.insets = new Insets(6, 0, 6, 12);
        gbc.anchor = GridBagConstraints.WEST;

        // 1. 主题与语言
        gbc.gridx = 0;
        gbc.gridy = 0;
        gbc.gridwidth = 2;
        gbc.fill = GridBagConstraints.HORIZONTAL;
        gbc.weightx = 1.0;
        gbc.insets = new Insets(4, 0, 8, 0);
        form.add(new TitledSeparator(I18nUtils.getString(I18nKeys.SETTINGS_SECTION_THEME_LANG)), gbc);

        gbc.gridy = 1;
        gbc.gridwidth = 1;
        gbc.fill = GridBagConstraints.NONE;
        gbc.weightx = 0;
        gbc.insets = new Insets(6, 0, 6, 12);
        form.add(createFormLabel(I18nUtils.getString(I18nKeys.SETTINGS_LABEL_THEME)), gbc);

        gbc.gridx = 1;
        themeSelectBtn = new DropdownSelectButton<>(new String[]{"Dark", "Light"});
        themeSelectBtn.setPreferredSize(new Dimension(STANDARD_FIELD_WIDTH, 30));
        themeSelectBtn.setPopupDirection(DropdownSelectButton.PopupDirection.DOWN);
        themeSelectBtn.addSelectionListener(item -> {
            if (selectionPreviewCard != null) {
                selectionPreviewCard.repaint();
            }
        });
        form.add(themeSelectBtn, gbc);

        gbc.gridx = 0;
        gbc.gridy = 2;
        form.add(createFormLabel(I18nUtils.getString(I18nKeys.SETTINGS_LABEL_LANGUAGE)), gbc);

        gbc.gridx = 1;
        langSelectBtn = new DropdownSelectButton<>(new String[]{"简体中文", "English"});
        langSelectBtn.setPreferredSize(new Dimension(STANDARD_FIELD_WIDTH, 30));
        langSelectBtn.setPopupDirection(DropdownSelectButton.PopupDirection.DOWN);
        form.add(langSelectBtn, gbc);

        gbc.gridx = 0;
        gbc.gridy = 3;
        gbc.gridwidth = 2;
        gbc.insets = new Insets(2, 0, 6, 12);
        form.add(createDescriptionLabel("💡 " + I18nUtils.getString(I18nKeys.SETTINGS_DESC_LANGUAGE_RESTART)), gbc);

        // 2. 界面字体
        gbc.gridx = 0;
        gbc.gridy = 4;
        gbc.gridwidth = 2;
        gbc.fill = GridBagConstraints.HORIZONTAL;
        gbc.weightx = 1.0;
        gbc.insets = new Insets(18, 0, 8, 0);
        form.add(new TitledSeparator(I18nUtils.getString(I18nKeys.SETTINGS_SECTION_UI_FONT)), gbc);

        gbc.gridy = 5;
        gbc.gridwidth = 1;
        gbc.fill = GridBagConstraints.NONE;
        gbc.weightx = 0;
        gbc.insets = new Insets(6, 0, 6, 12);
        form.add(createFormLabel(I18nUtils.getString(I18nKeys.SETTINGS_LABEL_UI_FONT)), gbc);

        gbc.gridx = 1;
        uiFontSelectBtn = new DropdownSelectButton<>();
        uiFontSelectBtn.setPreferredSize(new Dimension(STANDARD_FIELD_WIDTH, 30));
        uiFontSelectBtn.setPopupDirection(DropdownSelectButton.PopupDirection.DOWN);
        form.add(uiFontSelectBtn, gbc);

        gbc.gridx = 0;
        gbc.gridy = 6;
        form.add(createFormLabel(I18nUtils.getString(I18nKeys.SETTINGS_LABEL_FONT_SIZE)), gbc);

        gbc.gridx = 1;
        uiFontSizeSelectBtn = new DropdownSelectButton<>(new Integer[]{11, 12, 13, 14, 15, 16, 18});
        uiFontSizeSelectBtn.setPreferredSize(new Dimension(COMPACT_FIELD_WIDTH, 30));
        uiFontSizeSelectBtn.setPopupDirection(DropdownSelectButton.PopupDirection.DOWN);
        form.add(uiFontSizeSelectBtn, gbc);

        gbc.gridx = 0;
        gbc.gridy = 7;
        gbc.gridwidth = 2;
        gbc.insets = new Insets(2, 0, 6, 12);
        form.add(createDescriptionLabel("💡 " + I18nUtils.getString(I18nKeys.SETTINGS_DESC_UI_FONT_RESTART)), gbc);

        // 3. 界面排版
        gbc.gridx = 0;
        gbc.gridy = 8;
        gbc.gridwidth = 2;
        gbc.fill = GridBagConstraints.HORIZONTAL;
        gbc.weightx = 1.0;
        gbc.insets = new Insets(18, 0, 8, 0);
        form.add(new TitledSeparator(I18nUtils.getString(I18nKeys.SETTINGS_SECTION_UI_OPTIONS)), gbc);

        gbc.gridy = 9;
        gbc.insets = new Insets(4, 0, 2, 12);
        compactModeCheckBox = new JCheckBox(I18nUtils.getString(I18nKeys.SETTINGS_LABEL_COMPACT_MODE));
        compactModeCheckBox.setFont(FontUtils.getUIFont(Font.PLAIN, LABEL_FONT_SIZE));
        compactModeCheckBox.setOpaque(false);
        form.add(compactModeCheckBox, gbc);

        gbc.gridy = 10;
        gbc.insets = new Insets(0, 22, 6, 12);
        form.add(createDescriptionLabel(I18nUtils.getString(I18nKeys.SETTINGS_DESC_COMPACT_MODE)), gbc);

        // 4. 四边半透明与 RGB 颜色
        appendFrameTranslucencySection(form, 11);

        return createFormWrapper(form);
    }

    /**
     * 1.1 区域背景壁纸面板 (AreaWallpapersPanel)
     * 采用「1:1 窗口微缩布局图 (Mini-Map) + 左/中/右/下空间方位」交互架构，所见即所得地配置四大区域专属壁纸。
     */
    private JPanel createAreaWallpapersPanel() {
        JPanel form = new JPanel(new GridBagLayout());
        form.setOpaque(false);
        GridBagConstraints gbc = new GridBagConstraints();
        gbc.insets = new Insets(4, 0, 4, 12);
        gbc.anchor = GridBagConstraints.WEST;

        // 1. 区域选择与说明
        gbc.gridx = 0;
        gbc.gridy = 0;
        gbc.gridwidth = 2;
        gbc.fill = GridBagConstraints.HORIZONTAL;
        gbc.weightx = 1.0;
        gbc.insets = new Insets(2, 0, 4, 0);
        form.add(new TitledSeparator(I18nUtils.getString(I18nKeys.SETTINGS_SECTION_AREA_WALLPAPERS)), gbc);

        gbc.gridy = 1;
        gbc.insets = new Insets(0, 0, 6, 12);
        form.add(createDescriptionLabel("✦ " + I18nUtils.getString(I18nKeys.SETTINGS_DESC_AREA_WALLPAPER_HINT)), gbc);

        // 2. 1:1 窗口微缩布局交互预览图 (Mini-Map：支持左/中/右/下点击秒切、双击选图与四区同屏壁纸预览)
        gbc.gridx = 0;
        gbc.gridy = 2;
        gbc.gridwidth = 2;
        gbc.fill = GridBagConstraints.HORIZONTAL;
        gbc.weightx = 1.0;
        gbc.insets = new Insets(2, 0, 8, 12);
        areaWpPreviewCard = createAreaWallpaperPreviewCard();
        form.add(areaWpPreviewCard, gbc);

        // 3. 当前配置区域（按 左 -> 中 -> 右 -> 下 空间顺序排列，与上方微缩布局图双向实时联动）
        gbc.gridx = 0;
        gbc.gridy = 3;
        gbc.gridwidth = 1;
        gbc.fill = GridBagConstraints.NONE;
        gbc.weightx = 0;
        gbc.insets = new Insets(4, 0, 4, 12);
        form.add(createFormLabel(I18nUtils.getString(I18nKeys.SETTINGS_LABEL_SELECT_AREA)), gbc);

        gbc.gridx = 1;
        String[] areaNames = {
                I18nUtils.getString(I18nKeys.SETTINGS_AREA_EXPLORER),    // 左
                I18nUtils.getString(I18nKeys.SETTINGS_AREA_TERMINAL),    // 中
                I18nUtils.getString(I18nKeys.SETTINGS_AREA_SYSTEM_INFO), // 右
                I18nUtils.getString(I18nKeys.SETTINGS_AREA_SFTP)         // 下
        };
        areaSelectorBtn = new DropdownSelectButton<>(areaNames);
        areaSelectorBtn.setPreferredSize(new Dimension(STANDARD_FIELD_WIDTH, 30));
        areaSelectorBtn.setMinimumSize(new Dimension(STANDARD_FIELD_WIDTH, 30));
        areaSelectorBtn.setPopupDirection(DropdownSelectButton.PopupDirection.DOWN);
        areaSelectorBtn.addSelectionListener(selected -> {
            if (suppressAreaSelectorEvent) return;
            int idx = areaSelectorBtn.getSelectedIndex();
            if (idx >= 0 && idx < ORDERED_AREA_TYPES.length) {
                switchAreaWallpaperView(ORDERED_AREA_TYPES[idx]);
            }
        });
        form.add(areaSelectorBtn, gbc);

        // 4. 背景壁纸文件路径
        gbc.gridx = 0;
        gbc.gridy = 4;
        form.add(createFormLabel(I18nUtils.getString(I18nKeys.SETTINGS_LABEL_TERMINAL_WALLPAPER)), gbc);

        gbc.gridx = 1;
        JPanel wpRow = new JPanel(new BorderLayout(6, 0));
        wpRow.setOpaque(false);
        wpRow.setPreferredSize(new Dimension(STANDARD_FIELD_WIDTH, 30));
        wpRow.setMinimumSize(new Dimension(STANDARD_FIELD_WIDTH, 30));
        wpRow.setMaximumSize(new Dimension(STANDARD_FIELD_WIDTH, 30));

        areaWpPathField = new JTextField();
        areaWpPathField.setPreferredSize(new Dimension(180, 30));
        areaWpPathField.setMinimumSize(new Dimension(100, 30));
        areaWpPathField.putClientProperty(FlatClientProperties.STYLE, "arc: 6; margin: 2,6,2,6;");
        areaWpPathField.setFont(FontUtils.getUIFont(Font.PLAIN, 12.5f));
        areaWpPathField.setEditable(false);

        areaWpBrowseBtn = new JButton(I18nUtils.getString(I18nKeys.SETTINGS_LABEL_WALLPAPER_BROWSE));
        areaWpBrowseBtn.setFont(FontUtils.getUIFont(Font.PLAIN, 12f));
        areaWpBrowseBtn.setPreferredSize(new Dimension(64, 30));
        areaWpBrowseBtn.setFocusable(false);
        areaWpBrowseBtn.setCursor(Cursor.getPredefinedCursor(Cursor.HAND_CURSOR));
        areaWpBrowseBtn.addActionListener(e -> {
            JFileChooser chooser = ImageHoverPreviewSupport.createWallpaperFileChooser(areaWpPathField.getText());
            if (chooser.showOpenDialog(this) == JFileChooser.APPROVE_OPTION) {
                File f = chooser.getSelectedFile();
                if (f != null) {
                    areaWpPathField.setText(f.getAbsolutePath());
                    AreaWallpaperState state = areaWallpaperStates.computeIfAbsent(currentSelectedArea, k -> new AreaWallpaperState());
                    state.path = f.getAbsolutePath();
                    updateAreaWallpaperPreview(currentSelectedArea, f.getAbsolutePath());
                    if (currentSelectedArea == AreaType.TERMINAL && wallpaperPathField != null) {
                        wallpaperPathField.setText(f.getAbsolutePath());
                        updateWallpaperPreview(f.getAbsolutePath());
                    }
                }
            }
        });

        areaWpClearBtn = new JButton(I18nUtils.getString(I18nKeys.SETTINGS_LABEL_WALLPAPER_CLEAR));
        areaWpClearBtn.setFont(FontUtils.getUIFont(Font.PLAIN, 12f));
        areaWpClearBtn.setPreferredSize(new Dimension(64, 30));
        areaWpClearBtn.setFocusable(false);
        areaWpClearBtn.setCursor(Cursor.getPredefinedCursor(Cursor.HAND_CURSOR));
        areaWpClearBtn.addActionListener(e -> {
            areaWpPathField.setText("");
            AreaWallpaperState state = areaWallpaperStates.computeIfAbsent(currentSelectedArea, k -> new AreaWallpaperState());
            state.path = "";
            updateAreaWallpaperPreview(currentSelectedArea, "");
            if (currentSelectedArea == AreaType.TERMINAL && wallpaperPathField != null) {
                wallpaperPathField.setText("");
                updateWallpaperPreview("");
            }
        });

        JPanel wpBtns = new JPanel(new FlowLayout(FlowLayout.RIGHT, 6, 0));
        wpBtns.setOpaque(false);
        wpBtns.add(areaWpBrowseBtn);
        wpBtns.add(areaWpClearBtn);

        wpRow.add(areaWpPathField, BorderLayout.CENTER);
        wpRow.add(wpBtns, BorderLayout.EAST);
        form.add(wpRow, gbc);

        // 5. 适应模式
        gbc.gridx = 0;
        gbc.gridy = 5;
        form.add(createFormLabel(I18nUtils.getString(I18nKeys.SETTINGS_LABEL_WALLPAPER_STYLE)), gbc);

        gbc.gridx = 1;
        areaWpStyleSelectBtn = new DropdownSelectButton<>(new String[]{
                I18nUtils.getString(I18nKeys.SETTINGS_WALLPAPER_STYLE_COVER),
                I18nUtils.getString(I18nKeys.SETTINGS_WALLPAPER_STYLE_CONTAIN),
                I18nUtils.getString(I18nKeys.SETTINGS_WALLPAPER_STYLE_STRETCH),
                I18nUtils.getString(I18nKeys.SETTINGS_WALLPAPER_STYLE_CENTER)
        });
        areaWpStyleSelectBtn.setPreferredSize(new Dimension(STANDARD_FIELD_WIDTH, 30));
        areaWpStyleSelectBtn.setMinimumSize(new Dimension(STANDARD_FIELD_WIDTH, 30));
        areaWpStyleSelectBtn.setPopupDirection(DropdownSelectButton.PopupDirection.DOWN);
        areaWpStyleSelectBtn.addSelectionListener(selected -> {
            AreaWallpaperState state = areaWallpaperStates.computeIfAbsent(currentSelectedArea, k -> new AreaWallpaperState());
            state.style = getStyleByIndex(areaWpStyleSelectBtn.getSelectedIndex());
            if (currentSelectedArea == AreaType.TERMINAL && wallpaperStyleSelectBtn != null) {
                wallpaperStyleSelectBtn.setSelectedIndex(areaWpStyleSelectBtn.getSelectedIndex());
            }
            if (areaWpPreviewCard != null) areaWpPreviewCard.repaint();
        });
        form.add(areaWpStyleSelectBtn, gbc);

        // 6. 壁纸不透明度 (滑块 + 实时数字)
        gbc.gridx = 0;
        gbc.gridy = 6;
        form.add(createFormLabel(I18nUtils.getString(I18nKeys.SETTINGS_LABEL_WALLPAPER_OPACITY)), gbc);

        gbc.gridx = 1;
        JPanel opacityRow = new JPanel(new BorderLayout(8, 0));
        opacityRow.setOpaque(false);
        opacityRow.setPreferredSize(new Dimension(STANDARD_FIELD_WIDTH, 30));
        opacityRow.setMinimumSize(new Dimension(STANDARD_FIELD_WIDTH, 30));
        opacityRow.setMaximumSize(new Dimension(STANDARD_FIELD_WIDTH, 30));
        areaWpOpacitySlider = new JSlider(5, 95, 25);
        areaWpOpacitySlider.setUI(new AlignedSliderUI());
        areaWpOpacitySlider.setOpaque(false);
        areaWpOpacityValLabel = new JLabel("25%");
        areaWpOpacityValLabel.setFont(FontUtils.getUIFont(Font.BOLD, 12f));
        areaWpOpacityValLabel.setPreferredSize(new Dimension(45, 30));
        areaWpOpacityValLabel.setMinimumSize(new Dimension(45, 30));
        areaWpOpacitySlider.addChangeListener(e -> {
            areaWpOpacityValLabel.setText(areaWpOpacitySlider.getValue() + "%");
            AreaWallpaperState state = areaWallpaperStates.computeIfAbsent(currentSelectedArea, k -> new AreaWallpaperState());
            state.opacity = areaWpOpacitySlider.getValue();
            if (currentSelectedArea == AreaType.TERMINAL && wallpaperOpacitySlider != null) {
                wallpaperOpacitySlider.setValue(areaWpOpacitySlider.getValue());
            }
            if (areaWpPreviewCard != null) areaWpPreviewCard.repaint();
        });
        opacityRow.add(areaWpOpacitySlider, BorderLayout.CENTER);
        opacityRow.add(areaWpOpacityValLabel, BorderLayout.EAST);
        form.add(opacityRow, gbc);

        // 7. 四边半透明与 RGB 颜色（与「外观」面板双向实时联动）
        appendFrameTranslucencySection(form, 7);

        return createFormWrapper(form);
    }

    /**
     * 解析当前表单正在编辑的四边边框 RGB 颜色（未自定义时返回当前主题默认底色）。
     */
    private Color resolveCurrentFrameColor() {
        boolean isDark = themeSelectBtn == null || themeSelectBtn.getSelectedIndex() == 0;
        Color fallback = isDark ? new Color(0x2B, 0x2D, 0x30) : new Color(0xEB, 0xEC, 0xF0);
        return ThemeUtils.parseHexColor(currentFrameColorHex, fallback);
    }

    /**
     * 同步刷新所有挂载了「四边半透明与 RGB 颜色」区块的滑块、色块与 R/G/B 数值微调框。
     */
    private void syncFrameTranslucencyControls() {
        if (suppressFrameTranslucencySync) {
            return;
        }
        suppressFrameTranslucencySync = true;
        try {
            for (Runnable callback : frameTranslucencyUiSyncCallbacks) {
                callback.run();
            }
            if (areaWpPreviewCard != null) {
                areaWpPreviewCard.repaint();
            }
        } finally {
            suppressFrameTranslucencySync = false;
        }
    }

    /**
     * 向目标设置表单追加「四边半透明与 RGB 颜色」配置区块（支持透明度 0%~100% 滑块、JColorChooser 拾色器及 R/G/B 0-255 精确微调）。
     */
    private void appendFrameTranslucencySection(JPanel form, int startRow) {
        GridBagConstraints gbc = new GridBagConstraints();
        gbc.gridx = 0;
        gbc.gridy = startRow;
        gbc.gridwidth = 2;
        gbc.fill = GridBagConstraints.HORIZONTAL;
        gbc.weightx = 1.0;
        gbc.anchor = GridBagConstraints.WEST;
        gbc.insets = new Insets(12, 0, 6, 0);
        form.add(new TitledSeparator(I18nUtils.getString(I18nKeys.SETTINGS_SECTION_FRAME_TRANSLUCENCY)), gbc);

        // 1. 四边半透明度滑块 (0% ~ 100%) + 恢复默认毛玻璃按钮
        gbc.gridy = startRow + 1;
        gbc.gridwidth = 1;
        gbc.fill = GridBagConstraints.NONE;
        gbc.weightx = 0;
        gbc.insets = new Insets(4, 0, 4, 12);
        form.add(createFormLabel(I18nUtils.getString(I18nKeys.SETTINGS_LABEL_FRAME_TRANSPARENCY)), gbc);

        gbc.gridx = 1;
        JPanel transRow = new JPanel(new BorderLayout(8, 0));
        transRow.setOpaque(false);
        transRow.setPreferredSize(new Dimension(STANDARD_FIELD_WIDTH, 30));
        transRow.setMinimumSize(new Dimension(STANDARD_FIELD_WIDTH, 30));
        transRow.setMaximumSize(new Dimension(STANDARD_FIELD_WIDTH, 30));

        JSlider slider = new JSlider(0, 100, currentFrameTransparency);
        slider.setUI(new AlignedSliderUI());
        slider.setOpaque(false);

        JLabel valLabel = new JLabel(currentFrameTransparency + "%");
        valLabel.setFont(FontUtils.getUIFont(Font.BOLD, 12f));
        valLabel.setPreferredSize(new Dimension(45, 30));

        JButton resetBtn = new JButton(I18nUtils.getString(I18nKeys.SETTINGS_BTN_FRAME_COLOR_RESET));
        resetBtn.setFont(FontUtils.getUIFont(Font.PLAIN, 12f));
        resetBtn.setFocusable(false);
        resetBtn.setCursor(Cursor.getPredefinedCursor(Cursor.HAND_CURSOR));
        resetBtn.addActionListener(e -> {
            currentFrameColorHex = "";
            currentFrameTransparency = 100;
            syncFrameTranslucencyControls();
        });

        slider.addChangeListener(e -> {
            valLabel.setText(slider.getValue() + "%");
            if (suppressFrameTranslucencySync) {
                return;
            }
            currentFrameTransparency = slider.getValue();
            syncFrameTranslucencyControls();
        });

        JPanel transEast = new JPanel();
        transEast.setLayout(new BoxLayout(transEast, BoxLayout.X_AXIS));
        transEast.setOpaque(false);
        transEast.add(valLabel);
        transEast.add(Box.createHorizontalStrut(6));
        transEast.add(resetBtn);

        transRow.add(slider, BorderLayout.CENTER);
        transRow.add(transEast, BorderLayout.EAST);
        form.add(transRow, gbc);

        // 2. 四边 RGB 颜色调节 (拾色器按钮 + Hex 预览 + R / G / B 三个 0~255 数值调节器)
        gbc.gridx = 0;
        gbc.gridy = startRow + 2;
        form.add(createFormLabel(I18nUtils.getString(I18nKeys.SETTINGS_LABEL_FRAME_COLOR)), gbc);

        gbc.gridx = 1;
        JPanel rgbRow = new JPanel();
        rgbRow.setLayout(new BoxLayout(rgbRow, BoxLayout.X_AXIS));
        rgbRow.setOpaque(false);

        Color initColor = resolveCurrentFrameColor();
        JButton colorBtn = new JButton() {
            @Override
            protected void paintComponent(Graphics g) {
                Graphics2D g2 = (Graphics2D) g.create();
                try {
                    g2.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
                    Color c = resolveCurrentFrameColor();
                    int w = getWidth();
                    int h = getHeight();
                    int size = Math.min(w, h);
                    int x = (w - size) / 2;
                    int y = (h - size) / 2;

                    // 1. 绘制纯色方形（精致 4px 微圆角）
                    g2.setColor(c);
                    g2.fillRoundRect(x + 1, y + 1, size - 2, size - 2, 4, 4);

                    // 2. 精致双重边框（内亮白高光 + 外黑暗边缘，保证深浅色下边界清晰不泛糊）
                    g2.setColor(new Color(255, 255, 255, 45));
                    g2.drawRoundRect(x + 1, y + 1, size - 3, size - 3, 4, 4);
                    g2.setColor(new Color(0, 0, 0, 80));
                    g2.drawRoundRect(x, y, size - 1, size - 1, 4, 4);
                } finally {
                    g2.dispose();
                }
            }
        };
        colorBtn.setContentAreaFilled(false);
        colorBtn.setBorderPainted(false);
        colorBtn.setFocusPainted(false);
        colorBtn.setOpaque(false);
        Dimension swatchSize = new Dimension(26, 26);
        colorBtn.setPreferredSize(swatchSize);
        colorBtn.setMinimumSize(swatchSize);
        colorBtn.setMaximumSize(swatchSize);
        colorBtn.setCursor(Cursor.getPredefinedCursor(Cursor.HAND_CURSOR));
        colorBtn.setFocusable(false);
        colorBtn.setToolTipText(I18nUtils.getString(I18nKeys.SETTINGS_FRAME_COLOR_CHOOSER_TITLE));

        JLabel hexLabel = new JLabel(String.format("#%02X%02X%02X", initColor.getRed(), initColor.getGreen(), initColor.getBlue()));
        hexLabel.setFont(FontUtils.getUIFont(Font.BOLD, 12f));
        hexLabel.setPreferredSize(new Dimension(64, 26));

        JSpinner rSpinner = new JSpinner(new SpinnerNumberModel(initColor.getRed(), 0, 255, 1));
        JSpinner gSpinner = new JSpinner(new SpinnerNumberModel(initColor.getGreen(), 0, 255, 1));
        JSpinner bSpinner = new JSpinner(new SpinnerNumberModel(initColor.getBlue(), 0, 255, 1));
        Dimension spinnerDim = new Dimension(58, 26);
        rSpinner.setPreferredSize(spinnerDim);
        gSpinner.setPreferredSize(spinnerDim);
        bSpinner.setPreferredSize(spinnerDim);
        rSpinner.setFont(FontUtils.getUIFont(Font.PLAIN, 11.5f));
        gSpinner.setFont(FontUtils.getUIFont(Font.PLAIN, 11.5f));
        bSpinner.setFont(FontUtils.getUIFont(Font.PLAIN, 11.5f));

        colorBtn.addActionListener(e -> {
            Color initial = resolveCurrentFrameColor();
            Color chosen = JColorChooser.showDialog(this,
                    I18nUtils.getString(I18nKeys.SETTINGS_FRAME_COLOR_CHOOSER_TITLE), initial);
            if (chosen != null) {
                currentFrameColorHex = String.format("#%02X%02X%02X", chosen.getRed(), chosen.getGreen(), chosen.getBlue());
                if (currentFrameTransparency == 100) {
                    currentFrameTransparency = 65;
                }
                syncFrameTranslucencyControls();
            }
        });

        javax.swing.event.ChangeListener rgbSpinnerListener = e -> {
            if (suppressFrameTranslucencySync) {
                return;
            }
            int r = ((Number) rSpinner.getValue()).intValue();
            int gVal = ((Number) gSpinner.getValue()).intValue();
            int b = ((Number) bSpinner.getValue()).intValue();
            currentFrameColorHex = String.format("#%02X%02X%02X", r, gVal, b);
            if (currentFrameTransparency == 100) {
                currentFrameTransparency = 65;
            }
            syncFrameTranslucencyControls();
        };
        rSpinner.addChangeListener(rgbSpinnerListener);
        gSpinner.addChangeListener(rgbSpinnerListener);
        bSpinner.addChangeListener(rgbSpinnerListener);

        JLabel rLabel = new JLabel("R:");
        rLabel.setFont(FontUtils.getUIFont(Font.BOLD, 11.5f));
        JLabel gLabel = new JLabel("G:");
        gLabel.setFont(FontUtils.getUIFont(Font.BOLD, 11.5f));
        JLabel bLabel = new JLabel("B:");
        bLabel.setFont(FontUtils.getUIFont(Font.BOLD, 11.5f));

        rgbRow.add(colorBtn);
        rgbRow.add(Box.createHorizontalStrut(8));
        rgbRow.add(hexLabel);
        rgbRow.add(Box.createHorizontalStrut(8));
        rgbRow.add(rLabel);
        rgbRow.add(Box.createHorizontalStrut(4));
        rgbRow.add(rSpinner);
        rgbRow.add(Box.createHorizontalStrut(6));
        rgbRow.add(gLabel);
        rgbRow.add(Box.createHorizontalStrut(4));
        rgbRow.add(gSpinner);
        rgbRow.add(Box.createHorizontalStrut(6));
        rgbRow.add(bLabel);
        rgbRow.add(Box.createHorizontalStrut(4));
        rgbRow.add(bSpinner);
        form.add(rgbRow, gbc);

        // 3. 说明提示
        gbc.gridx = 0;
        gbc.gridy = startRow + 3;
        gbc.gridwidth = 2;
        gbc.insets = new Insets(2, 0, 4, 12);
        form.add(createDescriptionLabel("💡 " + I18nUtils.getString(I18nKeys.SETTINGS_DESC_FRAME_TRANSLUCENCY)), gbc);

        // 底部垂直弹性填充，吸收多余高度，避免表单垂直居中
        gbc.gridy = startRow + 4;
        gbc.weightx = 1.0;
        gbc.weighty = 1.0;
        gbc.fill = GridBagConstraints.BOTH;
        form.add(Box.createGlue(), gbc);

        if (this.frameTransparencySlider == null) {
            this.frameTransparencySlider = slider;
            this.frameColorBtn = colorBtn;
            this.frameRedSpinner = rSpinner;
            this.frameGreenSpinner = gSpinner;
            this.frameBlueSpinner = bSpinner;
            this.frameResetDefaultBtn = resetBtn;
        }

        frameTranslucencyUiSyncCallbacks.add(() -> {
            Color c = resolveCurrentFrameColor();
            slider.setValue(currentFrameTransparency);
            valLabel.setText(currentFrameTransparency + "%");
            rSpinner.setValue(c.getRed());
            gSpinner.setValue(c.getGreen());
            bSpinner.setValue(c.getBlue());
            hexLabel.setText(String.format("#%02X%02X%02X", c.getRed(), c.getGreen(), c.getBlue()));
            colorBtn.repaint();
        });
    }

    /**
     * 1.2 弹框背景壁纸面板 (DialogWallpaperPanel - 对应「区域背景 › 弹框」子节点)
     */
    private JPanel createDialogWallpaperPanel() {
        JPanel form = new JPanel(new GridBagLayout());
        form.setOpaque(false);
        GridBagConstraints gbc = new GridBagConstraints();
        gbc.insets = new Insets(4, 0, 4, 12);
        gbc.anchor = GridBagConstraints.WEST;

        // 1. 分组标题与说明
        gbc.gridx = 0;
        gbc.gridy = 0;
        gbc.gridwidth = 2;
        gbc.fill = GridBagConstraints.HORIZONTAL;
        gbc.weightx = 1.0;
        gbc.insets = new Insets(2, 0, 4, 0);
        form.add(new TitledSeparator(I18nUtils.getString(I18nKeys.SETTINGS_SECTION_DIALOG_WALLPAPER)), gbc);

        gbc.gridy = 1;
        gbc.insets = new Insets(0, 0, 6, 12);
        form.add(createDescriptionLabel("✦ " + I18nUtils.getString(I18nKeys.SETTINGS_DESC_DIALOG_WALLPAPER_HINT)), gbc);

        // 2. 1:1 弹框与菜单三合一拟真预览画板（模态窗口 + 右键菜单 + 传输记录浮窗，双击直接选图）
        gbc.gridx = 0;
        gbc.gridy = 2;
        gbc.gridwidth = 2;
        gbc.fill = GridBagConstraints.HORIZONTAL;
        gbc.weightx = 1.0;
        gbc.insets = new Insets(2, 0, 8, 12);
        dialogWpPreviewCard = createDialogWallpaperPreviewCard();
        form.add(dialogWpPreviewCard, gbc);

        // 3. 当前配置区域（按 窗 -> 菜 -> 浮 顺序排列，与上方三合一微缩预览画板双向实时联动）
        gbc.gridx = 0;
        gbc.gridy = 3;
        gbc.gridwidth = 1;
        gbc.fill = GridBagConstraints.NONE;
        gbc.weightx = 0;
        gbc.insets = new Insets(4, 0, 4, 12);
        form.add(createFormLabel(I18nUtils.getString(I18nKeys.SETTINGS_LABEL_SELECT_AREA)), gbc);

        gbc.gridx = 1;
        String[] dialogAreaNames = {
                I18nUtils.getString(I18nKeys.SETTINGS_AREA_DIALOG),           // 窗：独立对话框
                I18nUtils.getString(I18nKeys.SETTINGS_AREA_POPUP_MENU),       // 菜：右键与下拉菜单
                I18nUtils.getString(I18nKeys.SETTINGS_AREA_FLOATING_POPOVER)  // 浮：悬浮卡片
        };
        dialogAreaSelectorBtn = new DropdownSelectButton<>(dialogAreaNames);
        dialogAreaSelectorBtn.setPreferredSize(new Dimension(STANDARD_FIELD_WIDTH, 30));
        dialogAreaSelectorBtn.setMinimumSize(new Dimension(STANDARD_FIELD_WIDTH, 30));
        dialogAreaSelectorBtn.setPopupDirection(DropdownSelectButton.PopupDirection.DOWN);
        dialogAreaSelectorBtn.addSelectionListener(selected -> {
            if (suppressDialogSelectorEvent) return;
            int idx = dialogAreaSelectorBtn.getSelectedIndex();
            if (idx >= 0 && idx < ORDERED_DIALOG_AREA_TYPES.length) {
                switchDialogWallpaperView(ORDERED_DIALOG_AREA_TYPES[idx]);
            }
        });
        form.add(dialogAreaSelectorBtn, gbc);

        // 4. 背景壁纸文件路径
        gbc.gridx = 0;
        gbc.gridy = 4;
        form.add(createFormLabel(I18nUtils.getString(I18nKeys.SETTINGS_LABEL_TERMINAL_WALLPAPER)), gbc);

        gbc.gridx = 1;
        JPanel wpRow = new JPanel(new BorderLayout(6, 0));
        wpRow.setOpaque(false);
        wpRow.setPreferredSize(new Dimension(STANDARD_FIELD_WIDTH, 30));
        wpRow.setMinimumSize(new Dimension(STANDARD_FIELD_WIDTH, 30));
        wpRow.setMaximumSize(new Dimension(STANDARD_FIELD_WIDTH, 30));

        dialogWpPathField = new JTextField();
        dialogWpPathField.setPreferredSize(new Dimension(180, 30));
        dialogWpPathField.setMinimumSize(new Dimension(100, 30));
        dialogWpPathField.putClientProperty(FlatClientProperties.STYLE, "arc: 6; margin: 2,6,2,6;");
        dialogWpPathField.setFont(FontUtils.getUIFont(Font.PLAIN, 12.5f));
        dialogWpPathField.setEditable(false);

        dialogWpBrowseBtn = new JButton(I18nUtils.getString(I18nKeys.SETTINGS_LABEL_WALLPAPER_BROWSE));
        dialogWpBrowseBtn.setFont(FontUtils.getUIFont(Font.PLAIN, 12f));
        dialogWpBrowseBtn.setPreferredSize(new Dimension(64, 30));
        dialogWpBrowseBtn.setFocusable(false);
        dialogWpBrowseBtn.setCursor(Cursor.getPredefinedCursor(Cursor.HAND_CURSOR));
        dialogWpBrowseBtn.addActionListener(e -> {
            JFileChooser chooser = ImageHoverPreviewSupport.createWallpaperFileChooser(dialogWpPathField.getText());
            if (chooser.showOpenDialog(this) == JFileChooser.APPROVE_OPTION) {
                File f = chooser.getSelectedFile();
                if (f != null) {
                    dialogWpPathField.setText(f.getAbsolutePath());
                    AreaWallpaperState state = areaWallpaperStates.computeIfAbsent(currentSelectedDialogArea, k -> new AreaWallpaperState());
                    state.path = f.getAbsolutePath();
                    updateAreaWallpaperPreview(currentSelectedDialogArea, f.getAbsolutePath());
                }
            }
        });

        dialogWpClearBtn = new JButton(I18nUtils.getString(I18nKeys.SETTINGS_LABEL_WALLPAPER_CLEAR));
        dialogWpClearBtn.setFont(FontUtils.getUIFont(Font.PLAIN, 12f));
        dialogWpClearBtn.setPreferredSize(new Dimension(64, 30));
        dialogWpClearBtn.setFocusable(false);
        dialogWpClearBtn.setCursor(Cursor.getPredefinedCursor(Cursor.HAND_CURSOR));
        dialogWpClearBtn.addActionListener(e -> {
            dialogWpPathField.setText("");
            AreaWallpaperState state = areaWallpaperStates.computeIfAbsent(currentSelectedDialogArea, k -> new AreaWallpaperState());
            state.path = "";
            updateAreaWallpaperPreview(currentSelectedDialogArea, "");
        });

        JPanel wpBtns = new JPanel(new FlowLayout(FlowLayout.RIGHT, 6, 0));
        wpBtns.setOpaque(false);
        wpBtns.add(dialogWpBrowseBtn);
        wpBtns.add(dialogWpClearBtn);

        wpRow.add(dialogWpPathField, BorderLayout.CENTER);
        wpRow.add(wpBtns, BorderLayout.EAST);
        form.add(wpRow, gbc);

        // 5. 适应模式
        gbc.gridx = 0;
        gbc.gridy = 5;
        form.add(createFormLabel(I18nUtils.getString(I18nKeys.SETTINGS_LABEL_WALLPAPER_STYLE)), gbc);

        gbc.gridx = 1;
        dialogWpStyleSelectBtn = new DropdownSelectButton<>(new String[]{
                I18nUtils.getString(I18nKeys.SETTINGS_WALLPAPER_STYLE_COVER),
                I18nUtils.getString(I18nKeys.SETTINGS_WALLPAPER_STYLE_CONTAIN),
                I18nUtils.getString(I18nKeys.SETTINGS_WALLPAPER_STYLE_STRETCH),
                I18nUtils.getString(I18nKeys.SETTINGS_WALLPAPER_STYLE_CENTER)
        });
        dialogWpStyleSelectBtn.setPreferredSize(new Dimension(STANDARD_FIELD_WIDTH, 30));
        dialogWpStyleSelectBtn.setMinimumSize(new Dimension(STANDARD_FIELD_WIDTH, 30));
        dialogWpStyleSelectBtn.setPopupDirection(DropdownSelectButton.PopupDirection.DOWN);
        dialogWpStyleSelectBtn.addSelectionListener(selected -> {
            AreaWallpaperState state = areaWallpaperStates.computeIfAbsent(currentSelectedDialogArea, k -> new AreaWallpaperState());
            state.style = getStyleByIndex(dialogWpStyleSelectBtn.getSelectedIndex());
            if (dialogWpPreviewCard != null) dialogWpPreviewCard.repaint();
        });
        form.add(dialogWpStyleSelectBtn, gbc);

        // 6. 壁纸不透明度 (滑块 + 实时数字)
        gbc.gridx = 0;
        gbc.gridy = 6;
        form.add(createFormLabel(I18nUtils.getString(I18nKeys.SETTINGS_LABEL_WALLPAPER_OPACITY)), gbc);

        gbc.gridx = 1;
        JPanel opacityRow = new JPanel(new BorderLayout(8, 0));
        opacityRow.setOpaque(false);
        opacityRow.setPreferredSize(new Dimension(STANDARD_FIELD_WIDTH, 30));
        opacityRow.setMinimumSize(new Dimension(STANDARD_FIELD_WIDTH, 30));
        opacityRow.setMaximumSize(new Dimension(STANDARD_FIELD_WIDTH, 30));

        dialogWpOpacitySlider = new JSlider(5, 95, 25);
        dialogWpOpacitySlider.setUI(new AlignedSliderUI());
        dialogWpOpacitySlider.setOpaque(false);
        dialogWpOpacityValLabel = new JLabel("25%");
        dialogWpOpacityValLabel.setFont(FontUtils.getUIFont(Font.BOLD, 12f));
        dialogWpOpacityValLabel.setPreferredSize(new Dimension(45, 30));
        dialogWpOpacitySlider.addChangeListener(e -> {
            dialogWpOpacityValLabel.setText(dialogWpOpacitySlider.getValue() + "%");
            AreaWallpaperState state = areaWallpaperStates.computeIfAbsent(currentSelectedDialogArea, k -> new AreaWallpaperState());
            state.opacity = dialogWpOpacitySlider.getValue();
            if (dialogWpPreviewCard != null) dialogWpPreviewCard.repaint();
        });
        opacityRow.add(dialogWpOpacitySlider, BorderLayout.CENTER);
        opacityRow.add(dialogWpOpacityValLabel, BorderLayout.EAST);
        form.add(opacityRow, gbc);

        // 7. 底部垂直弹性填充，吸收多余高度，避免表单垂直居中
        gbc.gridx = 0;
        gbc.gridy = 7;
        gbc.gridwidth = 2;
        gbc.weightx = 1.0;
        gbc.weighty = 1.0;
        gbc.fill = GridBagConstraints.BOTH;
        form.add(Box.createGlue(), gbc);

        return createFormWrapper(form);
    }

    /**
     * 计算弹框与菜单 1:1 拟真预览画板中 窗(DIALOG)、菜(POPUP_MENU)、浮(FLOATING_POPOVER) 三个区块的几何矩形。
     */
    private Map<AreaType, Rectangle> computeDialogMiniMapZoneBounds(int w, int h) {
        Map<AreaType, Rectangle> map = new EnumMap<>(AreaType.class);
        int pad = 8;
        int gap = 8;
        int topY = 30;
        int availW = Math.max(380, w - pad * 2);
        int availH = Math.max(170, h - topY - pad);

        int leftW = Math.round(availW * 0.56f);
        int rightW = Math.max(80, availW - leftW - gap);
        int menuH = Math.max(65, Math.round(availH * 0.52f));
        int popoverH = Math.max(45, availH - menuH - gap);

        map.put(AreaType.DIALOG, new Rectangle(pad, topY, leftW, availH));
        map.put(AreaType.POPUP_MENU, new Rectangle(pad + leftW + gap, topY, rightW, menuH));
        map.put(AreaType.FLOATING_POPOVER, new Rectangle(pad + leftW + gap, topY + menuH + gap, rightW, popoverH));
        return map;
    }

    private AreaType hitTestDialogMiniMapZone(Point pt, int w, int h) {
        if (pt == null) return null;
        Map<AreaType, Rectangle> zones = computeDialogMiniMapZoneBounds(w, h);
        for (Map.Entry<AreaType, Rectangle> entry : zones.entrySet()) {
            if (entry.getValue().contains(pt)) {
                return entry.getKey();
            }
        }
        return null;
    }

    /**
     * 构建弹框与菜单专属 1:1 拟真交互预览画板（左侧：独立对话框 DIALOG，右上：右键/下拉菜单 POPUP_MENU，右下：传输记录悬浮卡片 FLOATING_POPOVER）
     * 支持单击任意区块切换配置区域、双击任意区块直接弹出文件选择器配置对应壁纸。
     */
    private JPanel createDialogWallpaperPreviewCard() {
        JPanel card = new JPanel() {
            @Override
            protected void paintComponent(Graphics g) {
                super.paintComponent(g);
                Graphics2D g2 = (Graphics2D) g.create();
                try {
                    g2.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
                    g2.setRenderingHint(RenderingHints.KEY_TEXT_ANTIALIASING, RenderingHints.VALUE_TEXT_ANTIALIAS_ON);
                    g2.setRenderingHint(RenderingHints.KEY_INTERPOLATION, RenderingHints.VALUE_INTERPOLATION_BILINEAR);
                    int w = getWidth();
                    int h = getHeight();

                    boolean isDark = themeSelectBtn == null || themeSelectBtn.getSelectedIndex() == 0;
                    boolean isEn = langSelectBtn != null && langSelectBtn.getSelectedIndex() == 1;

                    // 1. 外框与顶栏说明（弹框壁纸开启时自动切换为方案 A 微透水晶玻璃外框）
                    boolean hasDialogWp = com.jgl.bovinishell.ui.AreaWallpaperRenderer.forArea(AreaType.DIALOG).hasWallpaper();
                    Color winFrameBg = hasDialogWp
                            ? ThemeUtils.getGlassCardBackground()
                            : (isDark ? new Color(20, 21, 24) : new Color(238, 241, 246));
                    Color winBorderColor = hasDialogWp
                            ? ThemeUtils.getGlassBorderColor()
                            : (isDark ? new Color(62, 65, 72) : new Color(200, 206, 216));
                    g2.setColor(winFrameBg);
                    g2.fillRoundRect(0, 0, w, h, 12, 12);

                    Color titleBarBg = hasDialogWp
                            ? ThemeUtils.getGlassCardHeaderBackground()
                            : (isDark ? new Color(28, 30, 34) : new Color(226, 230, 238));
                    g2.setColor(titleBarBg);
                    g2.fillRoundRect(1, 1, w - 2, 24, 11, 11);
                    g2.fillRect(1, 14, w - 2, 10);

                    g2.setColor(new Color(255, 95, 86));
                    g2.fillOval(10, 9, 7, 7);
                    g2.setColor(new Color(255, 189, 46));
                    g2.fillOval(21, 9, 7, 7);
                    g2.setColor(new Color(39, 201, 63));
                    g2.fillOval(32, 9, 7, 7);

                    g2.setFont(FontUtils.getUIFont(Font.BOLD, 10.5f));
                    g2.setColor(isDark ? new Color(175, 182, 194) : new Color(80, 86, 98));
                    String headerTitle = isEn
                            ? "Dialog & Menu Preview"
                            : "弹框与菜单 1:1 布局预览";
                    FontMetrics hfm = g2.getFontMetrics();
                    g2.drawString(headerTitle, Math.max(48, (w - hfm.stringWidth(headerTitle)) / 2), 16);

                    g2.setColor(winBorderColor);
                    g2.drawLine(1, 24, w - 2, 24);
                    g2.drawRoundRect(0, 0, w - 1, h - 1, 12, 12);

                    // 2. 依次绘制 窗(DIALOG)、菜(POPUP_MENU)、浮(FLOATING_POPOVER) 三个独立区块
                    Map<AreaType, Rectangle> zones = computeDialogMiniMapZoneBounds(w, h);
                    for (AreaType area : ORDERED_DIALOG_AREA_TYPES) {
                        Rectangle rect = zones.get(area);
                        if (rect != null) {
                            paintDialogPreviewBox(g2, area, rect, isDark, isEn);
                        }
                    }
                } finally {
                    g2.dispose();
                }
            }
        };

        card.setPreferredSize(new Dimension(540, 218));
        card.setMinimumSize(new Dimension(440, 218));
        card.setMaximumSize(new Dimension(Integer.MAX_VALUE, 218));
        card.setOpaque(false);

        card.addMouseMotionListener(new MouseMotionAdapter() {
            @Override
            public void mouseMoved(MouseEvent e) {
                AreaType hit = hitTestDialogMiniMapZone(e.getPoint(), card.getWidth(), card.getHeight());
                if (hit != hoveredDialogMiniMapArea) {
                    hoveredDialogMiniMapArea = hit;
                    card.setCursor(hit != null
                            ? Cursor.getPredefinedCursor(Cursor.HAND_CURSOR)
                            : Cursor.getDefaultCursor());
                    card.repaint();
                }
            }
        });

        card.addMouseListener(new MouseAdapter() {
            @Override
            public void mouseExited(MouseEvent e) {
                if (hoveredDialogMiniMapArea != null) {
                    hoveredDialogMiniMapArea = null;
                    card.setCursor(Cursor.getDefaultCursor());
                    card.repaint();
                }
            }

            @Override
            public void mousePressed(MouseEvent e) {
                if (!SwingUtilities.isLeftMouseButton(e)) return;
                AreaType hit = hitTestDialogMiniMapZone(e.getPoint(), card.getWidth(), card.getHeight());
                if (hit != null) {
                    switchDialogWallpaperView(hit);
                    if (e.getClickCount() == 2 && dialogWpBrowseBtn != null) {
                        dialogWpBrowseBtn.doClick();
                    }
                }
            }
        });
        return card;
    }

    private void paintDialogPreviewBox(Graphics2D g2, AreaType area, Rectangle r, boolean isDark, boolean isEn) {
        boolean isSelected = (area == currentSelectedDialogArea);
        boolean isHovered = (area == hoveredDialogMiniMapArea);
        AreaWallpaperState state = areaWallpaperStates.computeIfAbsent(area, k -> new AreaWallpaperState());
        Color cardBg = isDark ? new Color(30, 31, 34) : Color.WHITE;
        Shape oldClip = g2.getClip();

        // 1. 底色与壁纸绘制
        g2.setColor(cardBg);
        g2.fillRoundRect(r.x, r.y, r.width, r.height, 8, 8);

        BufferedImage img = state.previewImg;
        int effectiveOpacity = (isSelected && dialogWpOpacitySlider != null)
                ? dialogWpOpacitySlider.getValue()
                : (state.opacity > 0 ? state.opacity : 25);

        if (img != null && img.getWidth() > 0 && img.getHeight() > 0) {
            g2.setClip(new java.awt.geom.RoundRectangle2D.Float(r.x + 1, r.y + 1, r.width - 2, r.height - 2, 7, 7));
            int imgW = img.getWidth();
            int imgH = img.getHeight();
            String style = state.style != null ? state.style.toUpperCase() : "COVER";
            int drawX = r.x, drawY = r.y, drawW = r.width, drawH = r.height;
            switch (style) {
                case "CONTAIN" -> {
                    double scale = Math.min((double) r.width / imgW, (double) r.height / imgH);
                    drawW = (int) Math.round(imgW * scale);
                    drawH = (int) Math.round(imgH * scale);
                    drawX = r.x + (r.width - drawW) / 2;
                    drawY = r.y + (r.height - drawH) / 2;
                }
                case "CENTER" -> {
                    double scale = Math.min(1.0, Math.min((double) r.width / imgW, (double) r.height / imgH));
                    drawW = (int) Math.round(imgW * scale);
                    drawH = (int) Math.round(imgH * scale);
                    drawX = r.x + (r.width - drawW) / 2;
                    drawY = r.y + (r.height - drawH) / 2;
                }
                case "STRETCH" -> {
                    drawW = r.width;
                    drawH = r.height;
                }
                default -> {
                    double scale = Math.max((double) r.width / imgW, (double) r.height / imgH);
                    drawW = (int) Math.round(imgW * scale);
                    drawH = (int) Math.round(imgH * scale);
                    drawX = r.x + (r.width - drawW) / 2;
                    drawY = r.y + (r.height - drawH) / 2;
                }
            }
            g2.drawImage(img, drawX, drawY, drawW, drawH, null);

            float maskAlpha = Math.max(0.0f, Math.min(1.0f, 1.0f - (effectiveOpacity / 100.0f)));
            if (maskAlpha > 0.01f) {
                int alpha = Math.min(255, Math.round(maskAlpha * 255));
                g2.setColor(new Color(cardBg.getRed(), cardBg.getGreen(), cardBg.getBlue(), alpha));
                g2.fillRect(r.x, r.y, r.width, r.height);
            }
            g2.setClip(oldClip);
        }

        // 2. 内部拟真骨架
        g2.setClip(new java.awt.geom.RoundRectangle2D.Float(r.x + 1, r.y + 1, r.width - 2, r.height - 2, 7, 7));
        g2.setColor(isDark ? new Color(0, 0, 0, 95) : new Color(240, 243, 248, 195));
        g2.fillRect(r.x, r.y, r.width, 20);

        Color fg = isDark ? new Color(235, 238, 245) : new Color(30, 35, 45);
        Color mutedText = isDark ? new Color(185, 192, 205, 210) : new Color(75, 85, 100, 210);

        switch (area) {
            case DIALOG -> {
                String badge = isEn ? "D" : "窗";
                g2.setColor(new Color(59, 130, 246));
                g2.fillRoundRect(r.x + 5, r.y + 3, 16, 14, 5, 5);
                g2.setFont(FontUtils.getUIFont(Font.BOLD, 9.5f));
                g2.setColor(Color.WHITE);
                FontMetrics bfm = g2.getFontMetrics();
                g2.drawString(badge, r.x + 5 + (16 - bfm.stringWidth(badge)) / 2, r.y + 13);

                g2.setFont(FontUtils.getUIFont(isSelected ? Font.BOLD : Font.PLAIN, 10.5f));
                g2.setColor(fg);
                g2.drawString(isEn ? "Modal Dialog" : "独立对话框", r.x + 25, r.y + 14);

                int sideW = 70;
                g2.setColor(ThemeUtils.getHeaderSeparatorColor());
                g2.drawLine(r.x + sideW, r.y + 20, r.x + sideW, r.y + r.height - 24);
                g2.drawLine(r.x, r.y + r.height - 24, r.x + r.width, r.y + r.height - 24);

                g2.setColor(new Color(59, 130, 246, isDark ? 160 : 120));
                g2.fillRoundRect(r.x + 6, r.y + 28, sideW - 12, 14, 4, 4);
                g2.setFont(FontUtils.getUIFont(Font.PLAIN, 9.5f));
                g2.setColor(Color.WHITE);
                g2.drawString(isEn ? "Appearance" : "外观与行为", r.x + 10, r.y + 38);
                g2.setColor(mutedText);
                g2.drawString(isEn ? "Keymap" : "快捷键", r.x + 10, r.y + 54);
                g2.drawString(isEn ? "Terminal" : "终端设置", r.x + 10, r.y + 70);

                g2.drawString(isEn ? "Theme: Dark" : "界面主题: Dark", r.x + sideW + 10, r.y + 38);
                g2.drawString(isEn ? "Font: JetBrains Mono" : "终端字体: JetBrains Mono", r.x + sideW + 10, r.y + 56);
                g2.drawString(isEn ? "Restore Defaults" : "恢复默认设置", r.x + 8, r.y + r.height - 9);
            }
            case POPUP_MENU -> {
                String badge = isEn ? "M" : "菜";
                g2.setColor(new Color(16, 185, 129));
                g2.fillRoundRect(r.x + 5, r.y + 3, 16, 14, 5, 5);
                g2.setFont(FontUtils.getUIFont(Font.BOLD, 9.5f));
                g2.setColor(Color.WHITE);
                FontMetrics bfm = g2.getFontMetrics();
                g2.drawString(badge, r.x + 5 + (16 - bfm.stringWidth(badge)) / 2, r.y + 13);

                g2.setFont(FontUtils.getUIFont(isSelected ? Font.BOLD : Font.PLAIN, 10.5f));
                g2.setColor(fg);
                g2.drawString(isEn ? "Context & Dropdown Menu" : "右键与下拉操作菜单", r.x + 25, r.y + 14);

                g2.setColor(isDark ? new Color(255, 255, 255, 28) : new Color(0, 0, 0, 18));
                g2.fillRoundRect(r.x + 6, r.y + 25, r.width - 12, 16, 4, 4);
                g2.setFont(FontUtils.getUIFont(Font.PLAIN, 9.5f));
                g2.setColor(fg);
                g2.drawString(isEn ? "• New Local Terminal   ⌘T" : "• 新建本地终端        ⌘T", r.x + 10, r.y + 36);
                g2.setColor(mutedText);
                g2.drawString(isEn ? "• Settings             ⌘," : "• 设置                ⌘,", r.x + 10, r.y + 53);
                g2.drawString(isEn ? "• Upload to Server" : "• 上传至远程当前目录", r.x + 10, r.y + 69);
            }
            case FLOATING_POPOVER -> {
                String badge = isEn ? "P" : "浮";
                g2.setColor(new Color(236, 72, 153));
                g2.fillRoundRect(r.x + 5, r.y + 3, 16, 14, 5, 5);
                g2.setFont(FontUtils.getUIFont(Font.BOLD, 9.5f));
                g2.setColor(Color.WHITE);
                FontMetrics bfm = g2.getFontMetrics();
                g2.drawString(badge, r.x + 5 + (16 - bfm.stringWidth(badge)) / 2, r.y + 13);

                g2.setFont(FontUtils.getUIFont(isSelected ? Font.BOLD : Font.PLAIN, 10.5f));
                g2.setColor(fg);
                g2.drawString(isEn ? "Floating Popover" : "传输记录悬浮卡片", r.x + 25, r.y + 14);

                g2.setFont(FontUtils.getUIFont(Font.PLAIN, 9.5f));
                g2.setColor(mutedText);
                g2.drawString("↑ deploy-release.tar.gz (100%)", r.x + 8, r.y + 36);
                g2.setColor(new Color(46, 204, 113));
                g2.fillRoundRect(r.x + 8, r.y + 42, Math.max(30, r.width - 72), 6, 3, 3);
            }
            default -> {
            }
        }

        // 右下角状态胶囊
        boolean hasWp = (img != null) || (state.path != null && !state.path.isBlank());
        String statusText = hasWp ? ("● " + effectiveOpacity + "%") : (isEn ? "Default" : "纯色");
        g2.setFont(FontUtils.getUIFont(Font.BOLD, 9f));
        FontMetrics sfm = g2.getFontMetrics();
        int pillW = sfm.stringWidth(statusText) + 10;
        int pillH = 14;
        int pillX = r.x + r.width - pillW - 4;
        int pillY = r.y + r.height - pillH - 4;
        g2.setColor(isDark ? new Color(18, 20, 24, 190) : new Color(255, 255, 255, 210));
        g2.fillRoundRect(pillX, pillY, pillW, pillH, 6, 6);
        g2.setColor(hasWp
                ? (isDark ? new Color(74, 222, 128) : new Color(22, 163, 74))
                : (isDark ? new Color(145, 152, 165) : new Color(120, 128, 140)));
        g2.drawString(statusText, pillX + 5, pillY + 10);

        g2.setClip(oldClip);

        // 3. 绘制选中态高亮光晕边框与悬停态微光边框（与「主体」微缩布局图交互体验完全一致）
        Stroke oldStroke = g2.getStroke();
        if (isSelected) {
            g2.setColor(new Color(59, 130, 246, isDark ? 90 : 70));
            g2.setStroke(new BasicStroke(3.5f));
            g2.drawRoundRect(r.x, r.y, r.width - 1, r.height - 1, 8, 8);

            g2.setColor(isDark ? new Color(96, 165, 250) : new Color(37, 99, 235));
            g2.setStroke(new BasicStroke(1.8f));
            g2.drawRoundRect(r.x, r.y, r.width - 1, r.height - 1, 8, 8);
        } else if (isHovered) {
            g2.setColor(isDark ? new Color(130, 160, 210, 180) : new Color(59, 130, 246, 150));
            g2.setStroke(new BasicStroke(1.3f));
            g2.drawRoundRect(r.x, r.y, r.width - 1, r.height - 1, 8, 8);
        } else {
            g2.setColor(ThemeUtils.getHeaderSeparatorColor());
            g2.drawRoundRect(r.x, r.y, r.width - 1, r.height - 1, 8, 8);
        }
        g2.setStroke(oldStroke);
    }

    private int indexOfOrderedDialogArea(AreaType area) {
        for (int i = 0; i < ORDERED_DIALOG_AREA_TYPES.length; i++) {
            if (ORDERED_DIALOG_AREA_TYPES[i] == area) {
                return i;
            }
        }
        return 0;
    }

    private void switchDialogWallpaperView(AreaType newArea) {
        if (newArea == null) return;
        if (newArea == currentSelectedDialogArea) {
            if (dialogWpPreviewCard != null) dialogWpPreviewCard.repaint();
            return;
        }

        // 保存旧弹框区域表单数据
        AreaWallpaperState oldState = areaWallpaperStates.computeIfAbsent(currentSelectedDialogArea, k -> new AreaWallpaperState());
        if (dialogWpPathField != null) oldState.path = dialogWpPathField.getText().trim();
        if (dialogWpStyleSelectBtn != null) oldState.style = getStyleByIndex(dialogWpStyleSelectBtn.getSelectedIndex());
        if (dialogWpOpacitySlider != null) oldState.opacity = dialogWpOpacitySlider.getValue();

        // 切换新弹框区域并同步下拉框与表单数据
        this.currentSelectedDialogArea = newArea;
        if (dialogAreaSelectorBtn != null) {
            int targetIdx = indexOfOrderedDialogArea(newArea);
            if (dialogAreaSelectorBtn.getSelectedIndex() != targetIdx) {
                suppressDialogSelectorEvent = true;
                try {
                    dialogAreaSelectorBtn.setSelectedIndex(targetIdx);
                } finally {
                    suppressDialogSelectorEvent = false;
                }
            }
        }
        AreaWallpaperState newState = areaWallpaperStates.computeIfAbsent(newArea, k -> new AreaWallpaperState());
        if (dialogWpPathField != null) {
            dialogWpPathField.setText(newState.path);
        }
        if (dialogWpStyleSelectBtn != null) {
            dialogWpStyleSelectBtn.setSelectedIndex(getIndexByStyle(newState.style));
        }
        if (dialogWpOpacitySlider != null) {
            dialogWpOpacitySlider.setValue(newState.opacity > 0 ? newState.opacity : 25);
        }
        if (dialogWpOpacityValLabel != null) {
            dialogWpOpacityValLabel.setText((newState.opacity > 0 ? newState.opacity : 25) + "%");
        }
        if (dialogWpPreviewCard != null) {
            dialogWpPreviewCard.repaint();
        }
    }

    private int indexOfOrderedArea(AreaType area) {
        for (int i = 0; i < ORDERED_AREA_TYPES.length; i++) {
            if (ORDERED_AREA_TYPES[i] == area) {
                return i;
            }
        }
        return 0;
    }

    private void switchAreaWallpaperView(AreaType newArea) {
        if (newArea == null) return;
        if (newArea == currentSelectedArea) {
            if (areaWpPreviewCard != null) areaWpPreviewCard.repaint();
            return;
        }

        // 保存旧区域表单数据
        AreaWallpaperState oldState = areaWallpaperStates.computeIfAbsent(currentSelectedArea, k -> new AreaWallpaperState());
        if (areaWpPathField != null) oldState.path = areaWpPathField.getText().trim();
        if (areaWpStyleSelectBtn != null) oldState.style = getStyleByIndex(areaWpStyleSelectBtn.getSelectedIndex());
        if (areaWpOpacitySlider != null) oldState.opacity = areaWpOpacitySlider.getValue();

        // 切换新区域并同步下拉框与表单数据
        this.currentSelectedArea = newArea;
        if (areaSelectorBtn != null) {
            int targetIdx = indexOfOrderedArea(newArea);
            if (areaSelectorBtn.getSelectedIndex() != targetIdx) {
                suppressAreaSelectorEvent = true;
                try {
                    areaSelectorBtn.setSelectedIndex(targetIdx);
                } finally {
                    suppressAreaSelectorEvent = false;
                }
            }
        }
        AreaWallpaperState newState = areaWallpaperStates.computeIfAbsent(newArea, k -> new AreaWallpaperState());
        if (areaWpPathField != null) {
            areaWpPathField.setText(newState.path);
        }
        if (areaWpStyleSelectBtn != null) {
            areaWpStyleSelectBtn.setSelectedIndex(getIndexByStyle(newState.style));
        }
        if (areaWpOpacitySlider != null) {
            areaWpOpacitySlider.setValue(newState.opacity > 0 ? newState.opacity : 25);
        }
        if (areaWpOpacityValLabel != null) {
            areaWpOpacityValLabel.setText((newState.opacity > 0 ? newState.opacity : 25) + "%");
        }
        if (areaWpPreviewCard != null) {
            areaWpPreviewCard.repaint();
        }
    }

    private void updateAreaWallpaperPreview(AreaType area, String path) {
        AreaWallpaperState state = areaWallpaperStates.computeIfAbsent(area, k -> new AreaWallpaperState());
        if (path != null && !path.isBlank()) {
            AppExecutors.io().execute(() -> {
                try {
                    File f = new File(path);
                    BufferedImage img = (f.exists() && f.isFile()) ? ImageIO.read(f) : null;
                    SwingUtilities.invokeLater(() -> {
                        state.previewImg = img;
                        if (areaWpPreviewCard != null) {
                            areaWpPreviewCard.repaint();
                        }
                        if (dialogWpPreviewCard != null) {
                            dialogWpPreviewCard.repaint();
                        }
                    });
                } catch (Exception ex) {
                    SwingUtilities.invokeLater(() -> {
                        state.previewImg = null;
                        if (areaWpPreviewCard != null) {
                            areaWpPreviewCard.repaint();
                        }
                        if (dialogWpPreviewCard != null) {
                            dialogWpPreviewCard.repaint();
                        }
                    });
                }
            });
        } else {
            state.previewImg = null;
            if (areaWpPreviewCard != null) {
                areaWpPreviewCard.repaint();
            }
            if (dialogWpPreviewCard != null) {
                dialogWpPreviewCard.repaint();
            }
        }
    }

    /**
     * 计算 1:1 窗口微缩布局图中 左(EXPLORER)、中(TERMINAL)、右(SYSTEM_INFO)、下(SFTP) 四个区块的几何矩形。
     */
    private Map<AreaType, Rectangle> computeMiniMapZoneBounds(int w, int h) {
        Map<AreaType, Rectangle> map = new EnumMap<>(AreaType.class);
        int pad = 8;
        int gap = 6;
        int topY = 28;
        int availW = Math.max(380, w - pad * 2);
        int availH = Math.max(170, h - topY - pad);

        int topH = Math.max(85, Math.round(availH * 0.63f));
        int botH = Math.max(45, availH - topH - gap);

        int leftW = Math.round(availW * 0.22f);
        int rightW = Math.round(availW * 0.24f);
        int centerW = Math.max(60, availW - leftW - rightW - gap * 2);

        map.put(AreaType.EXPLORER, new Rectangle(pad, topY, leftW, topH));
        map.put(AreaType.TERMINAL, new Rectangle(pad + leftW + gap, topY, centerW, topH));
        map.put(AreaType.SYSTEM_INFO, new Rectangle(pad + leftW + gap + centerW + gap, topY, rightW, topH));
        map.put(AreaType.SFTP, new Rectangle(pad, topY + topH + gap, availW, botH));
        return map;
    }

    private AreaType hitTestMiniMapZone(Point pt, int w, int h) {
        if (pt == null) return null;
        Map<AreaType, Rectangle> zones = computeMiniMapZoneBounds(w, h);
        for (Map.Entry<AreaType, Rectangle> entry : zones.entrySet()) {
            if (entry.getValue().contains(pt)) {
                return entry.getKey();
            }
        }
        return null;
    }

    /**
     * 构建 1:1 窗口微缩布局交互预览图 (Interactive Window Mini-Map)
     * 完整还原主窗口「左 · 会话列表」「中 · 终端与欢迎页」「右 · 状态与通知」「下 · SFTP 与命令」四区空间排布，
     * 支持点击直接切换目标区域、双击选图，并在各区块内实时渲染当前壁纸缩略图、适应模式与透明度。
     */
    private JPanel createAreaWallpaperPreviewCard() {
        JPanel card = new JPanel() {
            @Override
            protected void paintComponent(Graphics g) {
                super.paintComponent(g);
                Graphics2D g2 = (Graphics2D) g.create();
                try {
                    g2.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
                    g2.setRenderingHint(RenderingHints.KEY_TEXT_ANTIALIASING, RenderingHints.VALUE_TEXT_ANTIALIAS_ON);
                    g2.setRenderingHint(RenderingHints.KEY_INTERPOLATION, RenderingHints.VALUE_INTERPOLATION_BILINEAR);
                    int w = getWidth();
                    int h = getHeight();

                    boolean isDark = themeSelectBtn == null || themeSelectBtn.getSelectedIndex() == 0;
                    boolean isEn = langSelectBtn != null && langSelectBtn.getSelectedIndex() == 1;

                    // 1. 绘制微缩主窗口外框与顶部标题栏 (macOS 红绿灯 + 布局说明，实时预览四边自定义 RGB 与透明度)
                    boolean hasDialogWp = com.jgl.bovinishell.ui.AreaWallpaperRenderer.forArea(AreaType.DIALOG).hasWallpaper();
                    Color customBase = resolveCurrentFrameColor();
                    int previewAlpha = currentFrameTransparency < 100
                            ? Math.max(45, Math.round(255 * (100 - currentFrameTransparency) / 100.0f))
                            : (hasDialogWp ? ThemeUtils.getGlassCardBackground().getAlpha() : 255);
                    Color winFrameBg = (!currentFrameColorHex.isBlank() || currentFrameTransparency < 100)
                            ? new Color(customBase.getRed(), customBase.getGreen(), customBase.getBlue(), previewAlpha)
                            : (hasDialogWp
                            ? ThemeUtils.getGlassCardBackground()
                            : (isDark ? new Color(20, 21, 24) : new Color(238, 241, 246)));
                    Color winBorderColor = hasDialogWp
                            ? ThemeUtils.getGlassBorderColor()
                            : (isDark ? new Color(62, 65, 72) : new Color(200, 206, 216));
                    g2.setColor(winFrameBg);
                    g2.fillRoundRect(0, 0, w, h, 12, 12);

                    // 顶部微缩标题栏
                    Color titleBarBg = hasDialogWp
                            ? ThemeUtils.getGlassCardHeaderBackground()
                            : (isDark ? new Color(28, 30, 34) : new Color(226, 230, 238));
                    g2.setColor(titleBarBg);
                    g2.fillRoundRect(1, 1, w - 2, 24, 11, 11);
                    g2.fillRect(1, 14, w - 2, 10);

                    // macOS 红绿灯微缩圆点
                    g2.setColor(new Color(255, 95, 86));
                    g2.fillOval(10, 9, 7, 7);
                    g2.setColor(new Color(255, 189, 46));
                    g2.fillOval(21, 9, 7, 7);
                    g2.setColor(new Color(39, 201, 63));
                    g2.fillOval(32, 9, 7, 7);

                    // 顶栏居中提示标题
                    g2.setFont(FontUtils.getUIFont(Font.BOLD, 10.5f));
                    g2.setColor(isDark ? new Color(175, 182, 194) : new Color(80, 86, 98));
                    String headerTitle = isEn
                            ? "BoviniShell 1:1 Layout Mini-Map"
                            : "BoviniShell 1:1 窗口布局预览";
                    FontMetrics hfm = g2.getFontMetrics();
                    g2.drawString(headerTitle, Math.max(48, (w - hfm.stringWidth(headerTitle)) / 2), 16);

                    g2.setColor(winBorderColor);
                    g2.drawLine(1, 24, w - 2, 24);
                    g2.drawRoundRect(0, 0, w - 1, h - 1, 12, 12);

                    // 2. 依次绘制 左、中、右、下 四个 1:1 空间区块
                    Map<AreaType, Rectangle> zones = computeMiniMapZoneBounds(w, h);
                    for (AreaType area : ORDERED_AREA_TYPES) {
                        Rectangle rect = zones.get(area);
                        if (rect != null) {
                            paintMiniMapZone(g2, area, rect, isDark, isEn);
                        }
                    }
                } finally {
                    g2.dispose();
                }
            }
        };

        card.setPreferredSize(new Dimension(540, 218));
        card.setMinimumSize(new Dimension(440, 218));
        card.setMaximumSize(new Dimension(Integer.MAX_VALUE, 218));
        card.setOpaque(false);

        card.addMouseMotionListener(new MouseMotionAdapter() {
            @Override
            public void mouseMoved(MouseEvent e) {
                AreaType hit = hitTestMiniMapZone(e.getPoint(), card.getWidth(), card.getHeight());
                if (hit != hoveredMiniMapArea) {
                    hoveredMiniMapArea = hit;
                    card.setCursor(hit != null
                            ? Cursor.getPredefinedCursor(Cursor.HAND_CURSOR)
                            : Cursor.getDefaultCursor());
                    card.repaint();
                }
            }
        });

        card.addMouseListener(new MouseAdapter() {
            @Override
            public void mouseExited(MouseEvent e) {
                if (hoveredMiniMapArea != null) {
                    hoveredMiniMapArea = null;
                    card.setCursor(Cursor.getDefaultCursor());
                    card.repaint();
                }
            }

            @Override
            public void mousePressed(MouseEvent e) {
                if (!SwingUtilities.isLeftMouseButton(e)) return;
                AreaType hit = hitTestMiniMapZone(e.getPoint(), card.getWidth(), card.getHeight());
                if (hit != null) {
                    switchAreaWallpaperView(hit);
                    if (e.getClickCount() == 2 && areaWpBrowseBtn != null) {
                        areaWpBrowseBtn.doClick();
                    }
                }
            }
        });

        return card;
    }

    private void paintMiniMapZone(Graphics2D g2, AreaType area, Rectangle r, boolean isDark, boolean isEn) {
        boolean isSelected = (area == currentSelectedArea);
        boolean isHovered = (area == hoveredMiniMapArea);
        AreaWallpaperState state = areaWallpaperStates.computeIfAbsent(area, k -> new AreaWallpaperState());

        Color cardBg = isDark ? new Color(30, 31, 34) : Color.WHITE;
        Shape oldClip = g2.getClip();

        // 1. 绘制区块底色
        g2.setColor(cardBg);
        g2.fillRoundRect(r.x, r.y, r.width, r.height, 8, 8);

        // 2. 若该区块配置了壁纸，按其适应模式与透明度实时绘制 1:1 缩略图
        BufferedImage img = state.previewImg;
        int effectiveOpacity = (isSelected && areaWpOpacitySlider != null)
                ? areaWpOpacitySlider.getValue()
                : (state.opacity > 0 ? state.opacity : 25);

        if (img != null && img.getWidth() > 0 && img.getHeight() > 0) {
            g2.setClip(new java.awt.geom.RoundRectangle2D.Float(r.x + 1, r.y + 1, r.width - 2, r.height - 2, 7, 7));
            int imgW = img.getWidth();
            int imgH = img.getHeight();
            String style = state.style != null ? state.style.toUpperCase() : "COVER";
            int drawX = r.x, drawY = r.y, drawW = r.width, drawH = r.height;
            switch (style) {
                case "CONTAIN": {
                    double scale = Math.min((double) r.width / imgW, (double) r.height / imgH);
                    drawW = (int) Math.round(imgW * scale);
                    drawH = (int) Math.round(imgH * scale);
                    drawX = r.x + (r.width - drawW) / 2;
                    drawY = r.y + (r.height - drawH) / 2;
                    break;
                }
                case "CENTER": {
                    double scale = Math.min(1.0, Math.min((double) r.width / imgW, (double) r.height / imgH));
                    drawW = (int) Math.round(imgW * scale);
                    drawH = (int) Math.round(imgH * scale);
                    drawX = r.x + (r.width - drawW) / 2;
                    drawY = r.y + (r.height - drawH) / 2;
                    break;
                }
                case "STRETCH": {
                    drawW = r.width;
                    drawH = r.height;
                    drawX = r.x;
                    drawY = r.y;
                    break;
                }
                case "COVER":
                default: {
                    double scale = Math.max((double) r.width / imgW, (double) r.height / imgH);
                    drawW = (int) Math.round(imgW * scale);
                    drawH = (int) Math.round(imgH * scale);
                    drawX = r.x + (r.width - drawW) / 2;
                    drawY = r.y + (r.height - drawH) / 2;
                    break;
                }
            }
            g2.drawImage(img, drawX, drawY, drawW, drawH, null);

            float maskAlpha = Math.max(0.0f, Math.min(1.0f, 1.0f - (effectiveOpacity / 100.0f)));
            if (maskAlpha > 0.01f) {
                int alpha = Math.min(255, Math.round(maskAlpha * 255));
                g2.setColor(new Color(cardBg.getRed(), cardBg.getGreen(), cardBg.getBlue(), alpha));
                g2.fillRect(r.x, r.y, r.width, r.height);
            }
            g2.setClip(oldClip);
        }

        // 3. 绘制区块内的拟真 UI 骨架与空间方位标题（左 / 中 / 右 / 下）
        g2.setClip(new java.awt.geom.RoundRectangle2D.Float(r.x + 1, r.y + 1, r.width - 2, r.height - 2, 7, 7));

        // 区块顶部微缩半透明栏
        g2.setColor(isDark ? new Color(0, 0, 0, 95) : new Color(240, 243, 248, 195));
        g2.fillRect(r.x, r.y, r.width, 20);

        String posBadge;
        String zoneTitle;
        Color badgeBg;
        switch (area) {
            case EXPLORER -> {
                posBadge = isEn ? "L" : "左";
                zoneTitle = isEn ? "Sessions" : "会话列表";
                badgeBg = new Color(59, 130, 246);
            }
            case TERMINAL -> {
                posBadge = isEn ? "C" : "中";
                zoneTitle = isEn ? "Terminal & Welcome" : "终端与欢迎页";
                badgeBg = new Color(16, 185, 129);
            }
            case SYSTEM_INFO -> {
                posBadge = isEn ? "R" : "右";
                zoneTitle = isEn ? "Status" : "状态通知";
                badgeBg = new Color(245, 158, 11);
            }
            case SFTP -> {
                posBadge = isEn ? "B" : "下";
                zoneTitle = isEn ? "SFTP & Command Editor" : "SFTP 与命令编辑器";
                badgeBg = new Color(139, 92, 246);
            }
            default -> {
                posBadge = "";
                zoneTitle = "";
                badgeBg = new Color(59, 130, 246);
            }
        }

        // 方位胶囊徽章 [左] [中] [右] [下]
        g2.setColor(isSelected ? new Color(37, 99, 235) : badgeBg);
        g2.fillRoundRect(r.x + 5, r.y + 3, 16, 14, 5, 5);
        g2.setFont(FontUtils.getUIFont(Font.BOLD, 9.5f));
        g2.setColor(Color.WHITE);
        FontMetrics bfm = g2.getFontMetrics();
        g2.drawString(posBadge, r.x + 5 + (16 - bfm.stringWidth(posBadge)) / 2, r.y + 13);

        // 区域简短标题
        g2.setFont(FontUtils.getUIFont(isSelected ? Font.BOLD : Font.PLAIN, 10.5f));
        g2.setColor(isDark ? new Color(235, 238, 245) : new Color(30, 35, 45));
        g2.drawString(zoneTitle, r.x + 25, r.y + 14);

        // 区块内部微缩拟真内容示意
        Color mutedText = isDark ? new Color(185, 192, 205, 210) : new Color(75, 85, 100, 210);
        g2.setFont(FontUtils.getUIFont(Font.PLAIN, 9.5f));
        switch (area) {
            case EXPLORER -> {
                g2.setColor(new Color(59, 130, 246, isDark ? 160 : 120));
                g2.fillRoundRect(r.x + 6, r.y + 26, r.width - 12, 14, 4, 4);
                g2.setColor(Color.WHITE);
                g2.drawString("• 192.168.20.230", r.x + 9, r.y + 36);
                g2.setColor(mutedText);
                g2.drawString("• 10.0.0.12", r.x + 9, r.y + 52);
                g2.drawString("• prod-gateway", r.x + 9, r.y + 66);
            }
            case TERMINAL -> {
                g2.setColor(isDark ? new Color(130, 230, 145) : new Color(22, 130, 55));
                g2.setFont(FontUtils.getTerminalFont(Font.PLAIN, 10f));
                g2.drawString("Welcome to Ubuntu 22.04 LTS", r.x + 8, r.y + 36);
                g2.setColor(isDark ? new Color(225, 230, 238) : new Color(35, 40, 48));
                g2.drawString("root@bovini:~# ls -la", r.x + 8, r.y + 52);
                g2.drawString("root@bovini:~# █", r.x + 8, r.y + 68);
                g2.setFont(FontUtils.getUIFont(Font.PLAIN, 9.5f));
            }
            case SYSTEM_INFO -> {
                g2.setColor(mutedText);
                g2.drawString("CPU", r.x + 6, r.y + 36);
                g2.setColor(isDark ? new Color(55, 60, 70) : new Color(220, 225, 232));
                g2.fillRoundRect(r.x + 30, r.y + 28, r.width - 36, 8, 4, 4);
                g2.setColor(new Color(46, 204, 113));
                g2.fillRoundRect(r.x + 30, r.y + 28, Math.max(10, (r.width - 36) / 3), 8, 4, 4);

                g2.setColor(mutedText);
                g2.drawString("RAM", r.x + 6, r.y + 51);
                g2.setColor(isDark ? new Color(55, 60, 70) : new Color(220, 225, 232));
                g2.fillRoundRect(r.x + 30, r.y + 43, r.width - 36, 8, 4, 4);
                g2.setColor(new Color(46, 204, 113));
                g2.fillRoundRect(r.x + 30, r.y + 43, Math.max(14, (r.width - 36) / 2), 8, 4, 4);

                g2.setColor(mutedText);
                g2.drawString("↑ 3.4 KB/s", r.x + 6, r.y + 67);
            }
            case SFTP -> {
                g2.setColor(mutedText);
                int midX = r.x + r.width / 2;
                g2.drawString(isEn ? "Local: /Users/bovini/project" : "本机: /Users/bovini/project", r.x + 8, r.y + 35);
                g2.drawLine(midX, r.y + 22, midX, r.y + r.height - 4);
                g2.drawString(isEn ? "Remote: /root/deploy/app.jar" : "远程: /root/deploy/app.jar", midX + 8, r.y + 35);
            }
        }

        // 4. 右下角壁纸状态角标（● 25% 已设壁纸 / 默认纯色）
        boolean hasWp = (img != null) || (state.path != null && !state.path.isBlank());
        String statusText = hasWp
                ? ("● " + effectiveOpacity + "%")
                : (isEn ? "Default" : "纯色");
        g2.setFont(FontUtils.getUIFont(Font.BOLD, 9f));
        FontMetrics sfm = g2.getFontMetrics();
        int pillW = sfm.stringWidth(statusText) + 10;
        int pillH = 14;
        int pillX = r.x + r.width - pillW - 4;
        int pillY = r.y + r.height - pillH - 4;
        g2.setColor(isDark ? new Color(18, 20, 24, 190) : new Color(255, 255, 255, 210));
        g2.fillRoundRect(pillX, pillY, pillW, pillH, 6, 6);
        g2.setColor(hasWp
                ? (isDark ? new Color(74, 222, 128) : new Color(22, 163, 74))
                : (isDark ? new Color(145, 152, 165) : new Color(120, 128, 140)));
        g2.drawString(statusText, pillX + 5, pillY + 10);

        g2.setClip(oldClip);

        // 5. 绘制选中高亮边框 / 悬停边框
        Stroke oldStroke = g2.getStroke();
        if (isSelected) {
            Color accent = isDark ? new Color(59, 130, 246) : new Color(37, 99, 235);
            g2.setColor(new Color(accent.getRed(), accent.getGreen(), accent.getBlue(), 70));
            g2.setStroke(new BasicStroke(3.5f));
            g2.drawRoundRect(r.x, r.y, r.width - 1, r.height - 1, 8, 8);

            g2.setColor(accent);
            g2.setStroke(new BasicStroke(1.8f));
            g2.drawRoundRect(r.x, r.y, r.width - 1, r.height - 1, 8, 8);
        } else if (isHovered) {
            g2.setColor(isDark ? new Color(110, 168, 254, 200) : new Color(59, 130, 246, 180));
            g2.setStroke(new BasicStroke(1.5f));
            g2.drawRoundRect(r.x, r.y, r.width - 1, r.height - 1, 8, 8);
        } else {
            g2.setColor(ThemeUtils.getHeaderSeparatorColor());
            g2.setStroke(new BasicStroke(1f));
            g2.drawRoundRect(r.x, r.y, r.width - 1, r.height - 1, 8, 8);
        }
        g2.setStroke(oldStroke);
    }

    private int getIndexByStyle(String style) {
        if (style == null) return 0;
        return switch (style.toUpperCase()) {
            case "CONTAIN" -> 1;
            case "STRETCH" -> 2;
            case "CENTER" -> 3;
            default -> 0;
        };
    }

    private String getStyleByIndex(int index) {
        return switch (index) {
            case 1 -> "CONTAIN";
            case 2 -> "STRETCH";
            case 3 -> "CENTER";
            default -> "COVER";
        };
    }

    /**
     * 2. 系统与常规面板 (SystemSettingsPanel)
     */
    private JPanel createSystemSettingsPanel() {
        JPanel form = new JPanel(new GridBagLayout());
        form.setOpaque(false);
        GridBagConstraints gbc = new GridBagConstraints();
        gbc.insets = new Insets(6, 0, 6, 12);
        gbc.anchor = GridBagConstraints.WEST;

        // 1. 启动与退出
        gbc.gridx = 0;
        gbc.gridy = 0;
        gbc.gridwidth = 1;
        gbc.fill = GridBagConstraints.HORIZONTAL;
        gbc.weightx = 1.0;
        gbc.insets = new Insets(4, 0, 8, 0);
        form.add(new TitledSeparator(I18nUtils.getString(I18nKeys.SETTINGS_SECTION_STARTUP_EXIT)), gbc);

        gbc.gridy = 1;
        gbc.insets = new Insets(4, 0, 2, 12);
        restoreSessionsCheckBox = new JCheckBox(I18nUtils.getString(I18nKeys.SETTINGS_LABEL_RESTORE_SESSIONS));
        restoreSessionsCheckBox.setFont(FontUtils.getUIFont(Font.PLAIN, LABEL_FONT_SIZE));
        restoreSessionsCheckBox.setOpaque(false);
        form.add(restoreSessionsCheckBox, gbc);

        gbc.gridy = 2;
        gbc.insets = new Insets(0, 22, 10, 12);
        form.add(createDescriptionLabel(I18nUtils.getString(I18nKeys.SETTINGS_DESC_RESTORE_SESSIONS)), gbc);

        gbc.gridy = 3;
        gbc.insets = new Insets(4, 0, 2, 12);
        confirmExitCheckBox = new JCheckBox(I18nUtils.getString(I18nKeys.SETTINGS_LABEL_CONFIRM_EXIT));
        confirmExitCheckBox.setFont(FontUtils.getUIFont(Font.PLAIN, LABEL_FONT_SIZE));
        confirmExitCheckBox.setOpaque(false);
        form.add(confirmExitCheckBox, gbc);

        gbc.gridy = 4;
        gbc.insets = new Insets(0, 22, 12, 12);
        form.add(createDescriptionLabel(I18nUtils.getString(I18nKeys.SETTINGS_DESC_CONFIRM_EXIT)), gbc);

        // 2. 数据与工作区
        gbc.gridy = 5;
        gbc.insets = new Insets(18, 0, 8, 0);
        form.add(new TitledSeparator(I18nUtils.getString(I18nKeys.SETTINGS_SECTION_DATA_STORAGE)), gbc);

        gbc.gridy = 6;
        gbc.insets = new Insets(4, 0, 2, 12);
        JPanel pathRow = new JPanel();
        pathRow.setLayout(new BoxLayout(pathRow, BoxLayout.X_AXIS));
        pathRow.setOpaque(false);
        JLabel pLbl = new JLabel(I18nUtils.getString(I18nKeys.SETTINGS_LABEL_DATA_PATH));
        pLbl.setFont(FontUtils.getUIFont(Font.PLAIN, LABEL_FONT_SIZE));
        File configDir = new File(AppConstants.APP_DATA_DIR);
        dataPathValueLabel = new JLabel(configDir.getAbsolutePath());
        dataPathValueLabel.setFont(FontUtils.getTerminalFont(Font.PLAIN, 12f));
        dataPathValueLabel.setForeground(UIManager.getColor("Label.disabledForeground"));
        dataPathValueLabel.setToolTipText(configDir.getAbsolutePath());
        dataPathValueLabel.setCursor(Cursor.getPredefinedCursor(Cursor.HAND_CURSOR));
        dataPathValueLabel.addMouseListener(new MouseAdapter() {
            @Override
            public void mouseClicked(MouseEvent e) {
                try {
                    if (!configDir.exists()) {
                        configDir.mkdirs();
                    }
                    Desktop.getDesktop().open(configDir);
                } catch (Exception ex) {
                    log.warn("Failed to open data directory: {}", ex.getMessage());
                }
            }
        });
        pathRow.add(pLbl);
        pathRow.add(Box.createHorizontalStrut(6));
        pathRow.add(dataPathValueLabel);
        form.add(pathRow, gbc);

        gbc.gridy = 7;
        gbc.insets = new Insets(2, 0, 6, 12);
        form.add(createDescriptionLabel(I18nUtils.getString(I18nKeys.SETTINGS_DESC_DATA_STORAGE)), gbc);

        // 底部垂直弹性填充，吸收多余高度，避免表单垂直居中
        gbc.gridx = 0;
        gbc.gridy = 8;
        gbc.gridwidth = 2;
        gbc.weightx = 1.0;
        gbc.weighty = 1.0;
        gbc.fill = GridBagConstraints.BOTH;
        form.add(Box.createGlue(), gbc);

        return createFormWrapper(form);
    }

    /**
     * 3. 终端显示与字体面板 (TerminalDisplayPanel)
     */
    private JPanel createTerminalDisplayPanel() {
        JPanel form = new JPanel(new GridBagLayout());
        form.setOpaque(false);
        GridBagConstraints gbc = new GridBagConstraints();
        gbc.insets = new Insets(6, 0, 6, 12);
        gbc.anchor = GridBagConstraints.NORTHWEST;

        // 1. 终端字体
        gbc.gridx = 0;
        gbc.gridy = 0;
        gbc.gridwidth = 2;
        gbc.fill = GridBagConstraints.HORIZONTAL;
        gbc.weightx = 1.0;
        gbc.insets = new Insets(4, 0, 8, 0);
        form.add(new TitledSeparator(I18nUtils.getString(I18nKeys.SETTINGS_SECTION_TERMINAL_FONT)), gbc);

        gbc.gridy = 1;
        gbc.gridwidth = 1;
        gbc.fill = GridBagConstraints.NONE;
        gbc.weightx = 0;
        gbc.insets = new Insets(6, 0, 6, 12);
        form.add(createFormLabel(I18nUtils.getString(I18nKeys.SETTINGS_LABEL_TERMINAL_FONT)), gbc);

        gbc.gridx = 1;
        termFontSelectBtn = new DropdownSelectButton<>();
        termFontSelectBtn.setPreferredSize(new Dimension(STANDARD_FIELD_WIDTH, 30));
        termFontSelectBtn.setMinimumSize(new Dimension(STANDARD_FIELD_WIDTH, 30));
        termFontSelectBtn.setPopupDirection(DropdownSelectButton.PopupDirection.DOWN);
        form.add(termFontSelectBtn, gbc);

        gbc.gridx = 0;
        gbc.gridy = 2;
        form.add(createFormLabel(I18nUtils.getString(I18nKeys.SETTINGS_LABEL_FONT_SIZE)), gbc);

        gbc.gridx = 1;
        termFontSizeSelectBtn = new DropdownSelectButton<>(new Integer[]{12, 13, 14, 15, 16, 18, 20});
        termFontSizeSelectBtn.setPreferredSize(new Dimension(COMPACT_FIELD_WIDTH, 30));
        termFontSizeSelectBtn.setMinimumSize(new Dimension(COMPACT_FIELD_WIDTH, 30));
        termFontSizeSelectBtn.setPopupDirection(DropdownSelectButton.PopupDirection.DOWN);
        form.add(termFontSizeSelectBtn, gbc);

        gbc.gridx = 0;
        gbc.gridy = 3;
        gbc.gridwidth = 2;
        gbc.insets = new Insets(2, 0, 6, 12);
        form.add(createDescriptionLabel("💡 " + I18nUtils.getString(I18nKeys.SETTINGS_DESC_TERM_FONT_RESTART)), gbc);

        // 2. 光标样式
        gbc.gridx = 0;
        gbc.gridy = 4;
        gbc.gridwidth = 2;
        gbc.fill = GridBagConstraints.HORIZONTAL;
        gbc.weightx = 1.0;
        gbc.insets = new Insets(18, 0, 8, 0);
        form.add(new TitledSeparator(I18nUtils.getString(I18nKeys.SETTINGS_SECTION_CURSOR_STYLE)), gbc);

        gbc.gridy = 5;
        gbc.gridwidth = 1;
        gbc.fill = GridBagConstraints.NONE;
        gbc.weightx = 0;
        gbc.insets = new Insets(6, 0, 6, 12);
        form.add(createFormLabel(I18nUtils.getString(I18nKeys.SETTINGS_LABEL_CURSOR_SHAPE)), gbc);

        gbc.gridx = 1;
        cursorShapeSelectBtn = new DropdownSelectButton<>(new String[]{
                "BLOCK",
                "UNDERLINE",
                "VERTICAL_BAR"
        });
        cursorShapeSelectBtn.setPreferredSize(new Dimension(MEDIUM_FIELD_WIDTH, 30));
        cursorShapeSelectBtn.setMinimumSize(new Dimension(MEDIUM_FIELD_WIDTH, 30));
        cursorShapeSelectBtn.setPopupDirection(DropdownSelectButton.PopupDirection.DOWN);
        form.add(cursorShapeSelectBtn, gbc);

        gbc.gridx = 0;
        gbc.gridy = 6;
        gbc.gridwidth = 2;
        gbc.insets = new Insets(6, 0, 2, 12);
        cursorBlinkCheckBox = new JCheckBox(I18nUtils.getString(I18nKeys.SETTINGS_LABEL_CURSOR_BLINK));
        cursorBlinkCheckBox.setFont(FontUtils.getUIFont(Font.PLAIN, LABEL_FONT_SIZE));
        cursorBlinkCheckBox.setOpaque(false);
        form.add(cursorBlinkCheckBox, gbc);

        gbc.gridy = 7;
        gbc.insets = new Insets(0, 22, 6, 12);
        form.add(createDescriptionLabel(I18nUtils.getString(I18nKeys.SETTINGS_DESC_CURSOR_BLINK)), gbc);

        // 3. 终端背景壁纸
        gbc.gridx = 0;
        gbc.gridy = 8;
        gbc.gridwidth = 2;
        gbc.fill = GridBagConstraints.HORIZONTAL;
        gbc.weightx = 1.0;
        gbc.insets = new Insets(18, 0, 8, 0);
        form.add(new TitledSeparator(I18nUtils.getString(I18nKeys.SETTINGS_SECTION_TERMINAL_BACKGROUND)), gbc);

        // 3.1 背景壁纸选择
        gbc.gridy = 9;
        gbc.gridwidth = 1;
        gbc.fill = GridBagConstraints.NONE;
        gbc.weightx = 0;
        gbc.insets = new Insets(6, 0, 6, 12);
        form.add(createFormLabel(I18nUtils.getString(I18nKeys.SETTINGS_LABEL_TERMINAL_WALLPAPER)), gbc);

        gbc.gridx = 1;
        JPanel wpRow = new JPanel(new BorderLayout(6, 0));
        wpRow.setOpaque(false);
        wpRow.setPreferredSize(new Dimension(STANDARD_FIELD_WIDTH, 30));
        wpRow.setMinimumSize(new Dimension(STANDARD_FIELD_WIDTH, 30));
        wpRow.setMaximumSize(new Dimension(STANDARD_FIELD_WIDTH, 30));

        wallpaperPathField = new JTextField();
        wallpaperPathField.setPreferredSize(new Dimension(180, 30));
        wallpaperPathField.setMinimumSize(new Dimension(100, 30));
        wallpaperPathField.putClientProperty(FlatClientProperties.STYLE, "arc: 6; margin: 2,6,2,6;");
        wallpaperPathField.setFont(FontUtils.getUIFont(Font.PLAIN, 12.5f));
        wallpaperPathField.setEditable(false);

        wallpaperBrowseBtn = new JButton(I18nUtils.getString(I18nKeys.SETTINGS_LABEL_WALLPAPER_BROWSE));
        wallpaperBrowseBtn.setFont(FontUtils.getUIFont(Font.PLAIN, 12f));
        wallpaperBrowseBtn.setPreferredSize(new Dimension(64, 30));
        wallpaperBrowseBtn.setFocusable(false);
        wallpaperBrowseBtn.setCursor(Cursor.getPredefinedCursor(Cursor.HAND_CURSOR));
        wallpaperBrowseBtn.addActionListener(e -> {
            JFileChooser chooser = ImageHoverPreviewSupport.createWallpaperFileChooser(wallpaperPathField.getText());
            if (chooser.showOpenDialog(this) == JFileChooser.APPROVE_OPTION) {
                File f = chooser.getSelectedFile();
                if (f != null) {
                    wallpaperPathField.setText(f.getAbsolutePath());
                    updateWallpaperPreview(f.getAbsolutePath());
                    AreaWallpaperState termState = areaWallpaperStates.computeIfAbsent(AreaType.TERMINAL, k -> new AreaWallpaperState());
                    termState.path = f.getAbsolutePath();
                    updateAreaWallpaperPreview(AreaType.TERMINAL, f.getAbsolutePath());
                    if (currentSelectedArea == AreaType.TERMINAL) {
                        if (areaWpPathField != null) areaWpPathField.setText(f.getAbsolutePath());
                        if (areaWpPreviewCard != null) areaWpPreviewCard.repaint();
                    }
                }
            }
        });

        wallpaperClearBtn = new JButton(I18nUtils.getString(I18nKeys.SETTINGS_LABEL_WALLPAPER_CLEAR));
        wallpaperClearBtn.setFont(FontUtils.getUIFont(Font.PLAIN, 12f));
        wallpaperClearBtn.setPreferredSize(new Dimension(64, 30));
        wallpaperClearBtn.setFocusable(false);
        wallpaperClearBtn.setCursor(Cursor.getPredefinedCursor(Cursor.HAND_CURSOR));
        wallpaperClearBtn.addActionListener(e -> {
            wallpaperPathField.setText("");
            updateWallpaperPreview("");
            AreaWallpaperState termState = areaWallpaperStates.computeIfAbsent(AreaType.TERMINAL, k -> new AreaWallpaperState());
            termState.path = "";
            updateAreaWallpaperPreview(AreaType.TERMINAL, "");
            if (currentSelectedArea == AreaType.TERMINAL) {
                if (areaWpPathField != null) areaWpPathField.setText("");
                if (areaWpPreviewCard != null) areaWpPreviewCard.repaint();
            }
        });

        JPanel wpBtns = new JPanel(new FlowLayout(FlowLayout.RIGHT, 6, 0));
        wpBtns.setOpaque(false);
        wpBtns.add(wallpaperBrowseBtn);
        wpBtns.add(wallpaperClearBtn);

        wpRow.add(wallpaperPathField, BorderLayout.CENTER);
        wpRow.add(wpBtns, BorderLayout.EAST);
        form.add(wpRow, gbc);

        // 3.2 适应模式
        gbc.gridx = 0;
        gbc.gridy = 10;
        form.add(createFormLabel(I18nUtils.getString(I18nKeys.SETTINGS_LABEL_WALLPAPER_STYLE)), gbc);

        gbc.gridx = 1;
        wallpaperStyleSelectBtn = new DropdownSelectButton<>(new String[]{
                I18nUtils.getString(I18nKeys.SETTINGS_WALLPAPER_STYLE_COVER),
                I18nUtils.getString(I18nKeys.SETTINGS_WALLPAPER_STYLE_CONTAIN),
                I18nUtils.getString(I18nKeys.SETTINGS_WALLPAPER_STYLE_STRETCH),
                I18nUtils.getString(I18nKeys.SETTINGS_WALLPAPER_STYLE_CENTER)
        });
        wallpaperStyleSelectBtn.setPreferredSize(new Dimension(STANDARD_FIELD_WIDTH, 30));
        wallpaperStyleSelectBtn.setMinimumSize(new Dimension(STANDARD_FIELD_WIDTH, 30));
        wallpaperStyleSelectBtn.setPopupDirection(DropdownSelectButton.PopupDirection.DOWN);
        wallpaperStyleSelectBtn.addActionListener(e -> {
            if (wallpaperPreviewCard != null) {
                wallpaperPreviewCard.repaint();
            }
            AreaWallpaperState termState = areaWallpaperStates.computeIfAbsent(AreaType.TERMINAL, k -> new AreaWallpaperState());
            termState.style = getStyleByIndex(wallpaperStyleSelectBtn.getSelectedIndex());
            if (currentSelectedArea == AreaType.TERMINAL) {
                if (areaWpStyleSelectBtn != null) areaWpStyleSelectBtn.setSelectedIndex(wallpaperStyleSelectBtn.getSelectedIndex());
                if (areaWpPreviewCard != null) areaWpPreviewCard.repaint();
            }
        });
        form.add(wallpaperStyleSelectBtn, gbc);

        // 3.3 壁纸不透明度 (滑块 + 实时数字)
        gbc.gridx = 0;
        gbc.gridy = 11;
        form.add(createFormLabel(I18nUtils.getString(I18nKeys.SETTINGS_LABEL_WALLPAPER_OPACITY)), gbc);

        gbc.gridx = 1;
        JPanel opacityRow = new JPanel(new BorderLayout(8, 0));
        opacityRow.setOpaque(false);
        opacityRow.setPreferredSize(new Dimension(STANDARD_FIELD_WIDTH, 30));
        opacityRow.setMinimumSize(new Dimension(STANDARD_FIELD_WIDTH, 30));
        opacityRow.setMaximumSize(new Dimension(STANDARD_FIELD_WIDTH, 30));

        wallpaperOpacitySlider = new JSlider(5, 95, 25);
        wallpaperOpacitySlider.setUI(new AlignedSliderUI());
        wallpaperOpacitySlider.setOpaque(false);
        wallpaperOpacityValLabel = new JLabel("25%");
        wallpaperOpacityValLabel.setFont(FontUtils.getUIFont(Font.BOLD, 12f));
        wallpaperOpacityValLabel.setPreferredSize(new Dimension(45, 30));
        wallpaperOpacitySlider.addChangeListener(e -> {
            wallpaperOpacityValLabel.setText(wallpaperOpacitySlider.getValue() + "%");
            if (wallpaperPreviewCard != null) {
                wallpaperPreviewCard.repaint();
            }
            AreaWallpaperState termState = areaWallpaperStates.computeIfAbsent(AreaType.TERMINAL, k -> new AreaWallpaperState());
            termState.opacity = wallpaperOpacitySlider.getValue();
            if (currentSelectedArea == AreaType.TERMINAL) {
                if (areaWpOpacitySlider != null) areaWpOpacitySlider.setValue(wallpaperOpacitySlider.getValue());
                if (areaWpOpacityValLabel != null) areaWpOpacityValLabel.setText(wallpaperOpacitySlider.getValue() + "%");
                if (areaWpPreviewCard != null) areaWpPreviewCard.repaint();
            }
        });
        opacityRow.add(wallpaperOpacitySlider, BorderLayout.CENTER);
        opacityRow.add(wallpaperOpacityValLabel, BorderLayout.EAST);
        form.add(opacityRow, gbc);

        // 3.4 提示说明
        gbc.gridx = 0;
        gbc.gridy = 12;
        gbc.gridwidth = 2;
        gbc.insets = new Insets(2, 0, 8, 12);
        form.add(createDescriptionLabel("💡 " + I18nUtils.getString(I18nKeys.SETTINGS_DESC_WALLPAPER_HINT)), gbc);

        // 3.5 预览卡片
        gbc.gridy = 13;
        gbc.insets = new Insets(4, 0, 10, 12);
        wallpaperPreviewCard = createWallpaperPreviewCard();
        form.add(wallpaperPreviewCard, gbc);

        // 4. 终端文本选区效果
        gbc.gridx = 0;
        gbc.gridy = 14;
        gbc.gridwidth = 2;
        gbc.fill = GridBagConstraints.HORIZONTAL;
        gbc.weightx = 1.0;
        gbc.insets = new Insets(18, 0, 8, 0);
        form.add(new TitledSeparator(I18nUtils.getString(I18nKeys.SETTINGS_SECTION_TERMINAL_SELECTION)), gbc);

        // 4.1 选区策略模式
        gbc.gridy = 15;
        gbc.gridwidth = 1;
        gbc.fill = GridBagConstraints.NONE;
        gbc.weightx = 0;
        gbc.insets = new Insets(6, 0, 6, 12);
        form.add(createFormLabel(I18nUtils.getString(I18nKeys.SETTINGS_LABEL_SELECTION_MODE)), gbc);

        gbc.gridx = 1;
        selectionModeSelectBtn = new DropdownSelectButton<>(new String[]{
                I18nUtils.getString(I18nKeys.SETTINGS_SELECTION_MODE_AUTO),
                I18nUtils.getString(I18nKeys.SETTINGS_SELECTION_MODE_IDEA_BLUE),
                I18nUtils.getString(I18nKeys.SETTINGS_SELECTION_MODE_CYAN_BLUE),
                I18nUtils.getString(I18nKeys.SETTINGS_SELECTION_MODE_FROST_WHITE),
                I18nUtils.getString(I18nKeys.SETTINGS_SELECTION_MODE_CUSTOM)
        });
        selectionModeSelectBtn.setPreferredSize(new Dimension(STANDARD_FIELD_WIDTH, 30));
        selectionModeSelectBtn.setMinimumSize(new Dimension(STANDARD_FIELD_WIDTH, 30));
        selectionModeSelectBtn.setPopupDirection(DropdownSelectButton.PopupDirection.DOWN);
        selectionModeSelectBtn.addActionListener(e -> updateSelectionControlsState());
        selectionModeSelectBtn.addSelectionListener(item -> updateSelectionControlsState());
        form.add(selectionModeSelectBtn, gbc);

        // 4.2 自定义背景颜色选择
        gbc.gridx = 0;
        gbc.gridy = 16;
        form.add(createFormLabel(I18nUtils.getString(I18nKeys.SETTINGS_LABEL_SELECTION_COLOR)), gbc);

        gbc.gridx = 1;
        JPanel colorRow = new JPanel();
        colorRow.setLayout(new BoxLayout(colorRow, BoxLayout.X_AXIS));
        colorRow.setOpaque(false);

        selectionColorBtn = new JButton() {
            @Override
            protected void paintComponent(Graphics g) {
                Graphics2D g2 = (Graphics2D) g.create();
                try {
                    g2.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
                    int[] rgb = TerminalSelectionColorResolver.parseHexRgb(currentCustomColorHex, new int[]{37, 85, 160});
                    int w = getWidth();
                    int h = getHeight();
                    int size = Math.min(w, h);
                    int x = (w - size) / 2;
                    int y = (h - size) / 2;

                    // 1. 绘制纯色方形（精致 4px 微圆角）
                    g2.setColor(new Color(rgb[0], rgb[1], rgb[2]));
                    g2.fillRoundRect(x + 1, y + 1, size - 2, size - 2, 4, 4);

                    // 2. 精致双重边框（内亮白高光 + 外黑暗边缘，保证深浅色下边界清晰不泛糊）
                    g2.setColor(new Color(255, 255, 255, 45));
                    g2.drawRoundRect(x + 1, y + 1, size - 3, size - 3, 4, 4);
                    g2.setColor(new Color(0, 0, 0, 80));
                    g2.drawRoundRect(x, y, size - 1, size - 1, 4, 4);
                } finally {
                    g2.dispose();
                }
            }
        };
        selectionColorBtn.setContentAreaFilled(false);
        selectionColorBtn.setBorderPainted(false);
        selectionColorBtn.setFocusPainted(false);
        selectionColorBtn.setOpaque(false);
        Dimension swatchSize = new Dimension(26, 26);
        selectionColorBtn.setPreferredSize(swatchSize);
        selectionColorBtn.setMinimumSize(swatchSize);
        selectionColorBtn.setMaximumSize(swatchSize);
        selectionColorBtn.setCursor(Cursor.getPredefinedCursor(Cursor.HAND_CURSOR));
        selectionColorBtn.setFocusable(false);
        selectionColorBtn.setToolTipText(I18nUtils.getString(I18nKeys.SETTINGS_SELECTION_COLOR_CHOOSER_TITLE));
        selectionColorBtn.addActionListener(e -> {
            int[] rgb = TerminalSelectionColorResolver.parseHexRgb(currentCustomColorHex, new int[]{37, 85, 160});
            Color initial = new Color(rgb[0], rgb[1], rgb[2]);
            Color chosen = JColorChooser.showDialog(this,
                    I18nUtils.getString(I18nKeys.SETTINGS_SELECTION_COLOR_CHOOSER_TITLE), initial);
            if (chosen != null) {
                currentCustomColorHex = String.format("#%02X%02X%02X", chosen.getRed(), chosen.getGreen(), chosen.getBlue());
                updateSelectionColorUi();
                if (selectionPreviewCard != null) selectionPreviewCard.repaint();
            }
        });

        selectionColorHexLabel = new JLabel(currentCustomColorHex);
        selectionColorHexLabel.setFont(FontUtils.getUIFont(Font.BOLD, 12f));

        colorRow.add(selectionColorBtn);
        colorRow.add(Box.createHorizontalStrut(8));
        colorRow.add(selectionColorHexLabel);
        form.add(colorRow, gbc);

        // 4.3 选区不透明度 (滑块 + 实时数字)
        gbc.gridx = 0;
        gbc.gridy = 17;
        form.add(createFormLabel(I18nUtils.getString(I18nKeys.SETTINGS_LABEL_SELECTION_OPACITY)), gbc);

        gbc.gridx = 1;
        JPanel selOpacityRow = new JPanel(new BorderLayout(8, 0));
        selOpacityRow.setOpaque(false);
        selOpacityRow.setPreferredSize(new Dimension(STANDARD_FIELD_WIDTH, 30));
        selOpacityRow.setMinimumSize(new Dimension(STANDARD_FIELD_WIDTH, 30));
        selOpacityRow.setMaximumSize(new Dimension(STANDARD_FIELD_WIDTH, 30));

        selectionOpacitySlider = new JSlider(5, 100, 65);
        selectionOpacitySlider.setUI(new AlignedSliderUI());
        selectionOpacitySlider.setOpaque(false);
        selectionOpacityValLabel = new JLabel("65%");
        selectionOpacityValLabel.setFont(FontUtils.getUIFont(Font.BOLD, 12f));
        selectionOpacityValLabel.setPreferredSize(new Dimension(45, 30));
        selectionOpacitySlider.addChangeListener(e -> {
            selectionOpacityValLabel.setText(selectionOpacitySlider.getValue() + "%");
            if (selectionPreviewCard != null) {
                selectionPreviewCard.repaint();
            }
        });
        selOpacityRow.add(selectionOpacitySlider, BorderLayout.CENTER);
        selOpacityRow.add(selectionOpacityValLabel, BorderLayout.EAST);
        form.add(selOpacityRow, gbc);

        // 4.4 提示说明
        gbc.gridx = 0;
        gbc.gridy = 18;
        gbc.gridwidth = 2;
        gbc.insets = new Insets(2, 0, 8, 12);
        form.add(createDescriptionLabel("💡 " + I18nUtils.getString(I18nKeys.SETTINGS_DESC_SELECTION_HINT)), gbc);

        // 4.5 预览卡片
        gbc.gridy = 19;
        gbc.insets = new Insets(4, 0, 10, 12);
        selectionPreviewCard = createSelectionPreviewCard();
        form.add(selectionPreviewCard, gbc);

        // 5. 智能辅助与输出语法高亮
        gbc.gridx = 0;
        gbc.gridy = 20;
        gbc.gridwidth = 2;
        gbc.fill = GridBagConstraints.HORIZONTAL;
        gbc.weightx = 1.0;
        gbc.insets = new Insets(18, 0, 8, 0);
        form.add(new TitledSeparator(I18nUtils.getString(I18nKeys.SETTINGS_SECTION_TERMINAL_ASSIST)), gbc);

        gbc.gridy = 21;
        gbc.fill = GridBagConstraints.NONE;
        gbc.weightx = 0;
        gbc.insets = new Insets(6, 0, 2, 12);
        inlineAutocompleteCheckBox = new JCheckBox(I18nUtils.getString(I18nKeys.SETTINGS_LABEL_INLINE_AUTOCOMPLETE));
        inlineAutocompleteCheckBox.setFont(FontUtils.getUIFont(Font.PLAIN, LABEL_FONT_SIZE));
        inlineAutocompleteCheckBox.setOpaque(false);
        form.add(inlineAutocompleteCheckBox, gbc);

        gbc.gridy = 22;
        gbc.insets = new Insets(0, 22, 6, 12);
        form.add(createDescriptionLabel(I18nUtils.getString(I18nKeys.SETTINGS_DESC_INLINE_AUTOCOMPLETE)), gbc);

        gbc.gridy = 23;
        gbc.insets = new Insets(6, 0, 2, 12);
        keywordHighlightCheckBox = new JCheckBox(I18nUtils.getString(I18nKeys.SETTINGS_LABEL_KEYWORD_HIGHLIGHT));
        keywordHighlightCheckBox.setFont(FontUtils.getUIFont(Font.PLAIN, LABEL_FONT_SIZE));
        keywordHighlightCheckBox.setOpaque(false);
        form.add(keywordHighlightCheckBox, gbc);

        gbc.gridy = 24;
        gbc.insets = new Insets(0, 22, 6, 12);
        form.add(createDescriptionLabel(I18nUtils.getString(I18nKeys.SETTINGS_DESC_KEYWORD_HIGHLIGHT)), gbc);

        gbc.gridy = 25;
        gbc.insets = new Insets(6, 0, 2, 12);
        mmapScrollbackCheckBox = new JCheckBox(I18nUtils.getString(I18nKeys.SETTINGS_TERMINAL_MMAP_SCROLLBACK));
        mmapScrollbackCheckBox.setFont(FontUtils.getUIFont(Font.PLAIN, LABEL_FONT_SIZE));
        mmapScrollbackCheckBox.setOpaque(false);
        form.add(mmapScrollbackCheckBox, gbc);

        gbc.gridy = 26;
        gbc.insets = new Insets(0, 22, 6, 12);
        form.add(createDescriptionLabel(I18nUtils.getString(I18nKeys.SETTINGS_TERMINAL_MMAP_SCROLLBACK_DESC)), gbc);

        gbc.gridy = 27;
        gbc.insets = new Insets(6, 0, 2, 12);
        aiErrorInterceptCheckBox = new JCheckBox(I18nUtils.getString(I18nKeys.SETTINGS_TERMINAL_AI_ERROR_INTERCEPT));
        aiErrorInterceptCheckBox.setFont(FontUtils.getUIFont(Font.PLAIN, LABEL_FONT_SIZE));
        aiErrorInterceptCheckBox.setOpaque(false);
        form.add(aiErrorInterceptCheckBox, gbc);

        gbc.gridy = 28;
        gbc.insets = new Insets(0, 22, 6, 12);
        form.add(createDescriptionLabel(I18nUtils.getString(I18nKeys.SETTINGS_TERMINAL_AI_ERROR_INTERCEPT_DESC)), gbc);

        // 6. 当前激活的 GPU 硬件加速渲染管线（只读状态）
        gbc.gridy = 29;
        gbc.insets = new Insets(8, 0, 10, 12);
        form.add(createDescriptionLabel(I18nUtils.getString(
                I18nKeys.SETTINGS_TERMINAL_GPU_PIPELINE_STATUS, GpuRenderPipeline.describeActivePipeline())), gbc);

        // 7. 底部垂直弹性填充，吸收多余高度，避免表单垂直居中
        gbc.gridx = 0;
        gbc.gridy = 30;
        gbc.gridwidth = 2;
        gbc.weightx = 1.0;
        gbc.weighty = 1.0;
        gbc.fill = GridBagConstraints.BOTH;
        form.add(Box.createGlue(), gbc);

        return createFormWrapper(form);
    }

    private void updateSelectionControlsState() {
        if (selectionModeSelectBtn == null) return;
        int idx = selectionModeSelectBtn.getSelectedIndex();
        boolean isCustom = (idx == 4);
        if (selectionColorBtn != null) selectionColorBtn.setEnabled(isCustom);
        if (selectionOpacitySlider != null) selectionOpacitySlider.setEnabled(isCustom);

        if (!isCustom) {
            int targetOpacity = switch (idx) {
                case 1 -> 65; // IDEA_BLUE
                case 2 -> 45; // CYAN_BLUE
                case 3 -> 22; // FROST_WHITE
                default -> 65; // AUTO
            };
            if (selectionOpacitySlider != null) selectionOpacitySlider.setValue(targetOpacity);
            if (selectionOpacityValLabel != null) {
                selectionOpacityValLabel.setText(targetOpacity + "%");
            }
        } else {
            if (selectionOpacityValLabel != null && selectionOpacitySlider != null) {
                selectionOpacityValLabel.setText(selectionOpacitySlider.getValue() + "%");
            }
        }
        updateSelectionColorUi();
        if (selectionPreviewCard != null) selectionPreviewCard.repaint();
    }

    private void updateSelectionColorUi() {
        if (selectionColorHexLabel != null) {
            selectionColorHexLabel.setText(currentCustomColorHex);
        }
        if (selectionColorBtn != null) {
            selectionColorBtn.repaint();
        }
    }

    private String getSelectionModeByIndex(int index) {
        return switch (index) {
            case 1 -> TerminalSelectionColorResolver.MODE_IDEA_BLUE;
            case 2 -> TerminalSelectionColorResolver.MODE_CYAN_BLUE;
            case 3 -> TerminalSelectionColorResolver.MODE_FROST_WHITE;
            case 4 -> TerminalSelectionColorResolver.MODE_CUSTOM;
            default -> TerminalSelectionColorResolver.MODE_AUTO;
        };
    }

    private int getIndexBySelectionMode(String mode) {
        if (mode == null) return 0;
        return switch (mode.toUpperCase()) {
            case TerminalSelectionColorResolver.MODE_IDEA_BLUE -> 1;
            case TerminalSelectionColorResolver.MODE_CYAN_BLUE -> 2;
            case TerminalSelectionColorResolver.MODE_FROST_WHITE -> 3;
            case TerminalSelectionColorResolver.MODE_CUSTOM -> 4;
            default -> 0;
        };
    }

    private JPanel createSelectionPreviewCard() {
        JPanel card = new JPanel() {
            @Override
            protected void paintComponent(Graphics g) {
                super.paintComponent(g);
                Graphics2D g2 = (Graphics2D) g.create();
                try {
                    g2.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
                    g2.setRenderingHint(RenderingHints.KEY_TEXT_ANTIALIASING, RenderingHints.VALUE_TEXT_ANTIALIAS_ON);
                    int w = getWidth();
                    int h = getHeight();

                    boolean isDark = themeSelectBtn != null && themeSelectBtn.getSelectedIndex() == 0;
                    Color panelBg = isDark ? new Color(28, 30, 34) : new Color(245, 246, 248);

                    // 1. 底色
                    g2.setColor(panelBg);
                    g2.fillRoundRect(0, 0, w, h, 8, 8);

                    // 2. 若存在壁纸则复用壁纸轻量底图
                    if (previewImageCache != null) {
                        g2.setClip(new java.awt.geom.RoundRectangle2D.Float(1, 1, w - 2, h - 2, 7, 7));
                        int imgW = previewImageCache.getWidth();
                        int imgH = previewImageCache.getHeight();
                        if (imgW > 0 && imgH > 0) {
                            double scale = Math.max((double) w / imgW, (double) h / imgH);
                            int dw = (int) Math.round(imgW * scale);
                            int dh = (int) Math.round(imgH * scale);
                            int dx = (w - dw) / 2;
                            int dy = (h - dh) / 2;
                            g2.drawImage(previewImageCache, dx, dy, dw, dh, null);

                            int val = wallpaperOpacitySlider != null ? wallpaperOpacitySlider.getValue() : 25;
                            float maskAlpha = Math.max(0.0f, Math.min(1.0f, 1.0f - (val / 100.0f)));
                            if (maskAlpha > 0.01f) {
                                int alpha = Math.min(255, Math.round(maskAlpha * 255));
                                g2.setColor(new Color(panelBg.getRed(), panelBg.getGreen(), panelBg.getBlue(), alpha));
                                g2.fillRect(0, 0, w, h);
                            }
                        }
                    }

                    // 3. 边框
                    g2.setClip(null);
                    g2.setColor(ThemeUtils.getHeaderSeparatorColor());
                    g2.drawRoundRect(0, 0, w - 1, h - 1, 8, 8);

                    // 4. 解析当前预览的选区颜色
                    int modeIdx = selectionModeSelectBtn != null ? selectionModeSelectBtn.getSelectedIndex() : 0;
                    String mode = getSelectionModeByIndex(modeIdx);
                    boolean hasWp = (previewImageCache != null) || (wallpaperPathField != null && !wallpaperPathField.getText().isBlank());

                    TerminalConfig tempConfig = new TerminalConfig();
                    tempConfig.setSelectionMode(mode);
                    tempConfig.setSelectionColor(currentCustomColorHex);
                    float op = (selectionOpacitySlider != null) ? selectionOpacitySlider.getValue() / 100.0f : 0.65f;
                    tempConfig.setSelectionOpacity(op);

                    TerminalSelectionColorResolver.ResolvedSelectionStyle resolved =
                            TerminalSelectionColorResolver.resolve(tempConfig, hasWp, isDark);

                    // 5. 绘制模拟文本与选区高光
                    Font termFont = FontUtils.getTerminalFont(Font.PLAIN, 11f);
                    g2.setFont(termFont);
                    FontMetrics fm = g2.getFontMetrics();

                    int startX = 14;
                    int y1 = 20;
                    int y2 = 40;
                    int y3 = 60;

                    // 行 1: 正常提示符与输入
                    g2.setColor(isDark ? new Color(110, 180, 255) : new Color(30, 100, 200));
                    g2.drawString("user@bovini-macbook ~ %", startX, y1);
                    g2.setColor(isDark ? new Color(220, 222, 226) : new Color(40, 40, 40));
                    g2.drawString(" tail -n 20 service.log", startX + fm.stringWidth("user@bovini-macbook ~ %"), y1);

                    // 行 2: 选中文本！
                    String line2Prefix = "[INFO] Worker daemon online: ";
                    String line2Selected = "status=READY (conns=48, qps=320)";
                    int selX = startX + fm.stringWidth(line2Prefix);
                    int selW = fm.stringWidth(line2Selected) + 8;
                    int selY = y2 - fm.getAscent() - 1;
                    int selH = fm.getHeight() + 2;

                    // 绘制半透明选区高光底色
                    g2.setColor(resolved.getAwtBackground());
                    g2.fillRect(selX - 4, selY, selW, selH);

                    // 绘制前置非选中文本
                    g2.setColor(isDark ? new Color(130, 200, 130) : new Color(40, 130, 40));
                    g2.drawString(line2Prefix, startX, y2);

                    // 绘制高亮选中文本
                    g2.setColor(resolved.getAwtForeground());
                    g2.drawString(line2Selected, selX, y2);

                    // 行 3: 提示符与光标
                    g2.setColor(isDark ? new Color(200, 200, 205) : new Color(60, 60, 60));
                    g2.drawString("hhuangjjingccheng ~ %", startX, y3);
                    int cursorX = startX + fm.stringWidth("hhuangjjingccheng ~ % ");
                    g2.setColor(isDark ? new Color(80, 210, 120) : new Color(20, 150, 60));
                    g2.fillRect(cursorX, y3 - fm.getAscent() + 1, 7, fm.getHeight() - 2);

                } finally {
                    g2.dispose();
                }
            }
        };
        card.setPreferredSize(new Dimension(380, 78));
        return card;
    }

    private JPanel createWallpaperPreviewCard() {
        JPanel card = new JPanel() {
            @Override
            protected void paintComponent(Graphics g) {
                super.paintComponent(g);
                Graphics2D g2 = (Graphics2D) g.create();
                try {
                    g2.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
                    int w = getWidth();
                    int h = getHeight();

                    // 1. 底色
                    boolean isDark = themeSelectBtn != null && themeSelectBtn.getSelectedIndex() == 0;
                    Color bg = isDark ? new Color(30, 30, 30) : Color.WHITE;
                    g2.setColor(bg);
                    g2.fillRoundRect(0, 0, w, h, 8, 8);

                    // 2. 边框
                    g2.setColor(ThemeUtils.getHeaderSeparatorColor());
                    g2.drawRoundRect(0, 0, w - 1, h - 1, 8, 8);

                    // 3. 图片与遮罩
                    if (previewImageCache != null) {
                        g2.setClip(new java.awt.geom.RoundRectangle2D.Float(1, 1, w - 2, h - 2, 7, 7));
                        int imgW = previewImageCache.getWidth();
                        int imgH = previewImageCache.getHeight();
                        if (imgW > 0 && imgH > 0) {
                            double scale = Math.max((double) w / imgW, (double) h / imgH);
                            int dw = (int) Math.round(imgW * scale);
                            int dh = (int) Math.round(imgH * scale);
                            int dx = (w - dw) / 2;
                            int dy = (h - dh) / 2;
                            g2.drawImage(previewImageCache, dx, dy, dw, dh, null);

                            int val = wallpaperOpacitySlider != null ? wallpaperOpacitySlider.getValue() : 25;
                            float maskAlpha = Math.max(0.0f, Math.min(1.0f, 1.0f - (val / 100.0f)));
                            if (maskAlpha > 0.01f) {
                                int alpha = Math.min(255, Math.round(maskAlpha * 255));
                                g2.setColor(new Color(bg.getRed(), bg.getGreen(), bg.getBlue(), alpha));
                                g2.fillRect(0, 0, w, h);
                            }
                        }
                        // 绘制模拟终端文字预览
                        g2.setColor(isDark ? new Color(130, 220, 130) : new Color(30, 120, 30));
                        g2.setFont(FontUtils.getTerminalFont(Font.PLAIN, 10f));
                        g2.drawString("user@bovini:~$ ls -la", 8, 20);
                        g2.setColor(isDark ? Color.WHITE : Color.BLACK);
                        g2.drawString("total 64", 8, 36);
                        g2.drawString("-rw-r--r-- config.json", 8, 52);
                    } else {
                        g2.setColor(UIManager.getColor("Label.disabledForeground"));
                        g2.setFont(FontUtils.getUIFont(Font.PLAIN, 11f));
                        FontMetrics fm = g2.getFontMetrics();
                        String txt = "无壁纸";
                        g2.drawString(txt, (w - fm.stringWidth(txt)) / 2, (h + fm.getAscent() - fm.getDescent()) / 2);
                    }
                } finally {
                    g2.dispose();
                }
            }
        };
        card.setPreferredSize(new Dimension(240, 75));
        card.setOpaque(false);
        return card;
    }

    private void updateWallpaperPreview(String path) {
        if (path != null && !path.isBlank()) {
            AppExecutors.io().execute(() -> {
                try {
                    File f = new File(path);
                    BufferedImage img = (f.exists() && f.isFile()) ? ImageIO.read(f) : null;
                    SwingUtilities.invokeLater(() -> {
                        this.previewImageCache = img;
                        if (wallpaperPreviewCard != null) {
                            wallpaperPreviewCard.repaint();
                        }
                        if (selectionPreviewCard != null) {
                            selectionPreviewCard.repaint();
                        }
                    });
                } catch (Exception ex) {
                    SwingUtilities.invokeLater(() -> {
                        this.previewImageCache = null;
                        if (wallpaperPreviewCard != null) {
                            wallpaperPreviewCard.repaint();
                        }
                        if (selectionPreviewCard != null) {
                            selectionPreviewCard.repaint();
                        }
                    });
                }
            });
        } else {
            this.previewImageCache = null;
            if (wallpaperPreviewCard != null) {
                wallpaperPreviewCard.repaint();
            }
            if (selectionPreviewCard != null) {
                selectionPreviewCard.repaint();
            }
        }
    }

    /**
     * 4. 终端连接面板 (TerminalConnectionPanel)
     */
    private JPanel createTerminalConnectionPanel() {
        JPanel form = new JPanel(new GridBagLayout());
        form.setOpaque(false);
        GridBagConstraints gbc = new GridBagConstraints();
        gbc.insets = new Insets(6, 0, 6, 12);
        gbc.anchor = GridBagConstraints.WEST;

        // 1. SSH 网络与心跳
        gbc.gridx = 0;
        gbc.gridy = 0;
        gbc.gridwidth = 2;
        gbc.fill = GridBagConstraints.HORIZONTAL;
        gbc.weightx = 1.0;
        gbc.insets = new Insets(4, 0, 8, 0);
        form.add(new TitledSeparator(I18nUtils.getString(I18nKeys.SETTINGS_SECTION_SSH_CONNECTION)), gbc);

        gbc.gridy = 1;
        gbc.gridwidth = 1;
        gbc.fill = GridBagConstraints.NONE;
        gbc.weightx = 0;
        gbc.insets = new Insets(6, 0, 6, 12);
        form.add(createFormLabel(I18nUtils.getString(I18nKeys.SETTINGS_LABEL_DEFAULT_PORT)), gbc);

        gbc.gridx = 1;
        defaultPortField = new JTextField(String.valueOf(AppConstants.DEFAULT_SSH_PORT));
        defaultPortField.setPreferredSize(new Dimension(COMPACT_FIELD_WIDTH, 30));
        defaultPortField.putClientProperty(FlatClientProperties.STYLE, "arc: 6; margin: 2,6,2,6;");
        defaultPortField.setFont(FontUtils.getUIFont(Font.PLAIN, 12.5f));
        form.add(defaultPortField, gbc);

        gbc.gridx = 0;
        gbc.gridy = 2;
        form.add(createFormLabel(I18nUtils.getString(I18nKeys.SETTINGS_LABEL_CONNECT_TIMEOUT)), gbc);

        gbc.gridx = 1;
        timeoutSelectBtn = new DropdownSelectButton<>(new Integer[]{10, 15, 30, 60});
        timeoutSelectBtn.setPreferredSize(new Dimension(MEDIUM_FIELD_WIDTH, 30));
        timeoutSelectBtn.setPopupDirection(DropdownSelectButton.PopupDirection.DOWN);
        form.add(timeoutSelectBtn, gbc);

        gbc.gridx = 0;
        gbc.gridy = 3;
        form.add(createFormLabel(I18nUtils.getString(I18nKeys.SETTINGS_LABEL_KEEPALIVE_INTERVAL)), gbc);

        gbc.gridx = 1;
        keepAliveSelectBtn = new DropdownSelectButton<>(new Integer[]{15, 30, 60, 120});
        keepAliveSelectBtn.setPreferredSize(new Dimension(MEDIUM_FIELD_WIDTH, 30));
        keepAliveSelectBtn.setPopupDirection(DropdownSelectButton.PopupDirection.DOWN);
        form.add(keepAliveSelectBtn, gbc);

        gbc.gridx = 0;
        gbc.gridy = 4;
        gbc.gridwidth = 2;
        gbc.insets = new Insets(6, 0, 6, 12);
        form.add(createDescriptionLabel(I18nUtils.getString(I18nKeys.SETTINGS_DESC_KEEPALIVE)), gbc);

        // 底部垂直弹性填充，吸收多余高度，避免表单垂直居中
        gbc.gridx = 0;
        gbc.gridy = 5;
        gbc.weightx = 1.0;
        gbc.weighty = 1.0;
        gbc.fill = GridBagConstraints.BOTH;
        form.add(Box.createGlue(), gbc);

        return createFormWrapper(form);
    }

    /**
     * 5. Java 环境配置面板 (JavaRuntimePanel)
     */
    private JPanel createJavaRuntimePanel() {
        JPanel form = new JPanel(new GridBagLayout());
        form.setOpaque(false);
        GridBagConstraints gbc = new GridBagConstraints();
        gbc.insets = new Insets(6, 0, 6, 12);
        gbc.anchor = GridBagConstraints.WEST;

        // 1. 当前 JVM 状态
        gbc.gridx = 0;
        gbc.gridy = 0;
        gbc.gridwidth = 2;
        gbc.fill = GridBagConstraints.HORIZONTAL;
        gbc.weightx = 1.0;
        gbc.insets = new Insets(4, 0, 8, 0);
        form.add(new TitledSeparator(I18nUtils.getString(I18nKeys.SETTINGS_SECTION_JVM_RUNTIME)), gbc);

        gbc.gridy = 1;
        gbc.insets = new Insets(6, 0, 6, 16);
        JPanel jvmInfoCard = new JPanel(new GridLayout(2, 1, 2, 4));
        jvmInfoCard.setOpaque(false);
        jvmInfoCard.setBorder(BorderFactory.createCompoundBorder(
                BorderFactory.createLineBorder(ThemeUtils.getHeaderSeparatorColor(), 1, true),
                new EmptyBorder(8, 12, 8, 12)
        ));

        jvmVersionLabel = new JLabel("Java: " + System.getProperty("java.version")
                + " (" + System.getProperty("java.vendor") + ", " + System.getProperty("os.arch") + ")");
        jvmVersionLabel.setFont(FontUtils.getUIFont(Font.BOLD, 12f));

        jvmPathLabel = new JLabel("Home: " + System.getProperty("java.home"));
        jvmPathLabel.setFont(FontUtils.getTerminalFont(Font.PLAIN, 11f));
        jvmPathLabel.setForeground(UIManager.getColor("Label.disabledForeground"));

        jvmInfoCard.add(jvmVersionLabel);
        jvmInfoCard.add(jvmPathLabel);
        form.add(jvmInfoCard, gbc);

        // 2. 自定义 Java 路径
        gbc.gridy = 2;
        gbc.insets = new Insets(18, 0, 8, 0);
        form.add(new TitledSeparator(I18nUtils.getString(I18nKeys.SETTINGS_SECTION_JAVA_HOME)), gbc);

        gbc.gridy = 3;
        gbc.insets = new Insets(6, 0, 6, 12);
        JPanel customHomePanel = new JPanel(new BorderLayout(8, 0));
        customHomePanel.setOpaque(false);

        javaHomeField = new JTextField();
        javaHomeField.putClientProperty(FlatClientProperties.PLACEHOLDER_TEXT, I18nUtils.getString(I18nKeys.SETTINGS_JAVA_HOME_HINT));
        javaHomeField.putClientProperty(FlatClientProperties.STYLE, "arc: 6; margin: 2,6,2,6;");
        javaHomeField.setFont(FontUtils.getUIFont(Font.PLAIN, 12f)); // 使用 UIFont 避免占位符中文乱码

        browseBtn = new JButton(I18nUtils.getString(I18nKeys.SETTINGS_BTN_BROWSE));
        browseBtn.setFont(FontUtils.getUIFont(Font.PLAIN, 12f));
        browseBtn.setPreferredSize(new Dimension(84, 30));
        browseBtn.setFocusable(false);

        customHomePanel.add(javaHomeField, BorderLayout.CENTER);
        customHomePanel.add(browseBtn, BorderLayout.EAST);
        form.add(customHomePanel, gbc);

        // 3. 快速选择与自动检测
        gbc.gridy = 4;
        gbc.insets = new Insets(6, 0, 6, 12);
        JPanel quickSelectPanel = new JPanel(new BorderLayout(8, 0));
        quickSelectPanel.setOpaque(false);

        detectedJavaSelectBtn = new DropdownSelectButton<>(JavaEnvItem::getTitle);
        detectedJavaSelectBtn.setPopupDirection(DropdownSelectButton.PopupDirection.DOWN);

        refreshBtn = new JButton(I18nUtils.getString(I18nKeys.SETTINGS_BTN_AUTO_DETECT));
        refreshBtn.setFont(FontUtils.getUIFont(Font.PLAIN, 12f));
        refreshBtn.setPreferredSize(new Dimension(84, 30));
        refreshBtn.setFocusable(false);

        quickSelectPanel.add(detectedJavaSelectBtn, BorderLayout.CENTER);
        quickSelectPanel.add(refreshBtn, BorderLayout.EAST);
        form.add(quickSelectPanel, gbc);

        // 4. 实时校验状态
        gbc.gridy = 5;
        gbc.insets = new Insets(6, 0, 2, 12);
        javaStatusLabel = new JLabel();
        javaStatusLabel.setFont(FontUtils.getUIFont(Font.PLAIN, 12f));
        form.add(javaStatusLabel, gbc);

        gbc.gridy = 6;
        gbc.insets = new Insets(0, 0, 6, 12);
        form.add(createDescriptionLabel(I18nUtils.getString(I18nKeys.SETTINGS_DESC_JAVA_RESTART)), gbc);

        // 底部垂直弹性填充，吸收多余高度，避免表单垂直居中
        gbc.gridx = 0;
        gbc.gridy = 7;
        gbc.gridwidth = 2;
        gbc.weightx = 1.0;
        gbc.weighty = 1.0;
        gbc.fill = GridBagConstraints.BOTH;
        form.add(Box.createGlue(), gbc);

        return createFormWrapper(form);
    }

    /**
     * 6. 脚本编辑器选项面板 (ScriptEditorPanel)
     */
    private JPanel createScriptEditorPanel() {
        JPanel form = new JPanel(new GridBagLayout());
        form.setOpaque(false);
        GridBagConstraints gbc = new GridBagConstraints();
        gbc.insets = new Insets(6, 0, 6, 12);
        gbc.anchor = GridBagConstraints.WEST;

        // 1. 发送与执行行为
        gbc.gridx = 0;
        gbc.gridy = 0;
        gbc.gridwidth = 1;
        gbc.fill = GridBagConstraints.HORIZONTAL;
        gbc.weightx = 1.0;
        gbc.insets = new Insets(4, 0, 8, 0);
        form.add(new TitledSeparator(I18nUtils.getString(I18nKeys.SETTINGS_SECTION_SCRIPT_EXEC)), gbc);

        gbc.gridy = 1;
        gbc.insets = new Insets(4, 0, 2, 12);
        clearAfterSendCheckBox = new JCheckBox(I18nUtils.getString(I18nKeys.CMDEDITOR_CLEAR_AFTER_SEND));
        clearAfterSendCheckBox.setFont(FontUtils.getUIFont(Font.PLAIN, LABEL_FONT_SIZE));
        clearAfterSendCheckBox.setOpaque(false);
        form.add(clearAfterSendCheckBox, gbc);

        gbc.gridy = 2;
        gbc.insets = new Insets(0, 22, 10, 12);
        form.add(createDescriptionLabel(I18nUtils.getString(I18nKeys.SETTINGS_DESC_CLEAR_AFTER_SEND)), gbc);

        gbc.gridy = 3;
        gbc.insets = new Insets(4, 0, 2, 12);
        appendCRCheckBox = new JCheckBox(I18nUtils.getString(I18nKeys.CMDEDITOR_ADD_CR));
        appendCRCheckBox.setFont(FontUtils.getUIFont(Font.PLAIN, LABEL_FONT_SIZE));
        appendCRCheckBox.setOpaque(false);
        form.add(appendCRCheckBox, gbc);

        gbc.gridy = 4;
        gbc.insets = new Insets(0, 22, 12, 12);
        form.add(createDescriptionLabel(I18nUtils.getString(I18nKeys.SETTINGS_DESC_ADD_CR)), gbc);

        // 2. Shell 格式化引擎配置 (shfmt)
        gbc.gridy = 5;
        gbc.insets = new Insets(14, 0, 8, 0);
        form.add(new TitledSeparator(I18nUtils.getString(I18nKeys.SETTINGS_SECTION_FORMATTING_ENGINE)), gbc);

        gbc.gridy = 6;
        gbc.insets = new Insets(4, 0, 4, 12);
        JPanel shfmtInputPanel = new JPanel(new BorderLayout(8, 0));
        shfmtInputPanel.setOpaque(false);

        shfmtPathField = new JTextField();
        shfmtPathField.putClientProperty(FlatClientProperties.PLACEHOLDER_TEXT, I18nUtils.getString(I18nKeys.SETTINGS_SHFMT_PATH_HINT));
        shfmtPathField.putClientProperty(FlatClientProperties.STYLE, "arc: 6; margin: 2,6,2,6;");
        shfmtPathField.setFont(FontUtils.getUIFont(Font.PLAIN, 12f));

        JPanel shfmtBtnBox = new JPanel(new FlowLayout(FlowLayout.RIGHT, 6, 0));
        shfmtBtnBox.setOpaque(false);

        shfmtBrowseBtn = new JButton(I18nUtils.getString(I18nKeys.SETTINGS_BTN_BROWSE));
        shfmtBrowseBtn.setFont(FontUtils.getUIFont(Font.PLAIN, 12f));
        shfmtBrowseBtn.setPreferredSize(new Dimension(76, 30));
        shfmtBrowseBtn.setFocusable(false);

        shfmtDetectBtn = new JButton(I18nUtils.getString(I18nKeys.SETTINGS_BTN_AUTO_DETECT));
        shfmtDetectBtn.setFont(FontUtils.getUIFont(Font.PLAIN, 12f));
        shfmtDetectBtn.setPreferredSize(new Dimension(84, 30));
        shfmtDetectBtn.setFocusable(false);

        shfmtBtnBox.add(shfmtBrowseBtn);
        shfmtBtnBox.add(shfmtDetectBtn);

        shfmtInputPanel.add(shfmtPathField, BorderLayout.CENTER);
        shfmtInputPanel.add(shfmtBtnBox, BorderLayout.EAST);
        form.add(shfmtInputPanel, gbc);

        gbc.gridy = 7;
        gbc.insets = new Insets(2, 0, 2, 12);
        shfmtStatusLabel = new JLabel();
        shfmtStatusLabel.setFont(FontUtils.getUIFont(Font.PLAIN, 12f));
        form.add(shfmtStatusLabel, gbc);

        gbc.gridy = 8;
        gbc.insets = new Insets(0, 0, 12, 12);
        form.add(createDescriptionLabel(I18nUtils.getString(I18nKeys.SETTINGS_DESC_SHFMT_ENGINE)), gbc);

        // 3. 默认快捷键
        gbc.gridy = 9;
        gbc.insets = new Insets(14, 0, 8, 0);
        form.add(new TitledSeparator(I18nUtils.getString(I18nKeys.SETTINGS_SECTION_SHORTCUTS)), gbc);

        gbc.gridy = 10;
        gbc.insets = new Insets(4, 4, 4, 12);
        JPanel shortcutBox = new JPanel(new GridLayout(3, 1, 4, 6));
        shortcutBox.setOpaque(false);

        JLabel sc1 = new JLabel("• " + I18nUtils.getString(I18nKeys.SETTINGS_SHORTCUT_SEND));
        sc1.setFont(FontUtils.getUIFont(Font.PLAIN, 12f));
        JLabel sc2 = new JLabel("• " + I18nUtils.getString(I18nKeys.COMMON_SAVE) + ": Command / Ctrl + S");
        sc2.setFont(FontUtils.getUIFont(Font.PLAIN, 12f));
        JLabel sc3 = new JLabel("• " + I18nUtils.getString(I18nKeys.SETTINGS_SHORTCUT_FORMAT));
        sc3.setFont(FontUtils.getUIFont(Font.PLAIN, 12f));

        shortcutBox.add(sc1);
        shortcutBox.add(sc2);
        shortcutBox.add(sc3);
        form.add(shortcutBox, gbc);

        // 4. 运维自动化剧本 (Playbook) 策略
        gbc.gridy = 11;
        gbc.insets = new Insets(14, 0, 8, 0);
        form.add(new TitledSeparator("运维剧本编排策略"), gbc);

        gbc.gridy = 12;
        gbc.insets = new Insets(4, 0, 4, 12);
        JPanel policyRow = new JPanel(new FlowLayout(FlowLayout.LEFT, 0, 0));
        policyRow.setOpaque(false);
        JLabel policyLabel = createFormLabel("失败阻断策略: ");
        policyLabel.setPreferredSize(new Dimension(100, 30));
        playbookPolicySelectBtn = new DropdownSelectButton<>(new String[]{
                I18nUtils.getString(I18nKeys.PLAYBOOK_FAIL_POLICY_ABORT),
                I18nUtils.getString(I18nKeys.PLAYBOOK_FAIL_POLICY_CONTINUE)
        });
        playbookPolicySelectBtn.setPreferredSize(new Dimension(240, 30));
        playbookPolicySelectBtn.setPopupDirection(DropdownSelectButton.PopupDirection.DOWN);
        policyRow.add(policyLabel);
        policyRow.add(playbookPolicySelectBtn);
        form.add(policyRow, gbc);

        gbc.gridy = 13;
        gbc.insets = new Insets(0, 0, 12, 12);
        form.add(createDescriptionLabel("💡 运维剧本任一步骤执行失败或退出码非 0 时的全局默认阻断调度行为。"), gbc);

        // 底部垂直弹性填充，吸收多余高度，避免表单垂直居中
        gbc.gridx = 0;
        gbc.gridy = 14;
        gbc.weightx = 1.0;
        gbc.weighty = 1.0;
        gbc.fill = GridBagConstraints.BOTH;
        form.add(Box.createGlue(), gbc);

        return createFormWrapper(form);
    }

    /**
     * 6.1 MCP 服务配置面板 (McpServerPanel)
     */
    private JPanel createMcpServerPanel() {
        JPanel form = new JPanel(new GridBagLayout());
        form.setOpaque(false);
        GridBagConstraints gbc = new GridBagConstraints();
        gbc.insets = new Insets(6, 0, 6, 12);
        gbc.anchor = GridBagConstraints.WEST;

        // 1. 本地 MCP Server 监听与认证
        gbc.gridx = 0;
        gbc.gridy = 0;
        gbc.gridwidth = 2;
        gbc.fill = GridBagConstraints.HORIZONTAL;
        gbc.weightx = 1.0;
        gbc.insets = new Insets(4, 0, 8, 0);
        form.add(new TitledSeparator(I18nUtils.getString(I18nKeys.MCP_SECTION_SERVER)), gbc);

        gbc.gridy = 1;
        gbc.insets = new Insets(4, 0, 4, 12);
        mcpEnabledCheckBox = new JCheckBox(I18nUtils.getString(I18nKeys.MCP_ENABLE_CHECKBOX));
        mcpEnabledCheckBox.setFont(FontUtils.getUIFont(Font.PLAIN, LABEL_FONT_SIZE));
        mcpEnabledCheckBox.setOpaque(false);
        mcpEnabledCheckBox.putClientProperty(FlatClientProperties.STYLE,
                "icon.borderColor: #8C959F; icon.background: #1E1F22; "
                        + "icon.selectedBackground: #3574F0; icon.selectedBorderColor: #3574F0; "
                        + "icon.checkmarkColor: #FFFFFF;");
        form.add(mcpEnabledCheckBox, gbc);

        gbc.gridy = 2;
        gbc.gridwidth = 1;
        gbc.fill = GridBagConstraints.NONE;
        gbc.weightx = 0;
        gbc.insets = new Insets(6, 0, 6, 12);
        form.add(createFormLabel(I18nUtils.getString(I18nKeys.MCP_PORT_LABEL)), gbc);

        gbc.gridx = 1;
        mcpPortField = new JTextField(String.valueOf(AppConstants.DEFAULT_MCP_PORT));
        mcpPortField.setPreferredSize(new Dimension(COMPACT_FIELD_WIDTH, 30));
        mcpPortField.putClientProperty(FlatClientProperties.STYLE, "arc: 6; margin: 2,6,2,6;");
        mcpPortField.setFont(FontUtils.getUIFont(Font.PLAIN, 12.5f));
        form.add(mcpPortField, gbc);

        gbc.gridx = 0;
        gbc.gridy = 3;
        form.add(createFormLabel(I18nUtils.getString(I18nKeys.MCP_TOKEN_LABEL)), gbc);

        gbc.gridx = 1;
        JPanel tokenRow = new JPanel(new BorderLayout(6, 0));
        tokenRow.setOpaque(false);
        tokenRow.setPreferredSize(new Dimension(STANDARD_FIELD_WIDTH, 30));
        tokenRow.setMinimumSize(new Dimension(STANDARD_FIELD_WIDTH, 30));
        tokenRow.setMaximumSize(new Dimension(STANDARD_FIELD_WIDTH, 30));

        mcpAuthTokenField = new JTextField();
        mcpAuthTokenField.putClientProperty(FlatClientProperties.STYLE, "arc: 6; margin: 2,6,2,6;");
        mcpAuthTokenField.setFont(FontUtils.getTerminalFont(Font.PLAIN, 11.5f));

        mcpRegenTokenBtn = new JButton(I18nUtils.getString(I18nKeys.MCP_TOKEN_REGENERATE));
        mcpRegenTokenBtn.setFont(FontUtils.getUIFont(Font.PLAIN, 12f));
        mcpRegenTokenBtn.setPreferredSize(new Dimension(90, 30));
        mcpRegenTokenBtn.setMinimumSize(new Dimension(90, 30));
        mcpRegenTokenBtn.setFocusable(false);

        tokenRow.add(mcpAuthTokenField, BorderLayout.CENTER);
        tokenRow.add(mcpRegenTokenBtn, BorderLayout.EAST);
        form.add(tokenRow, gbc);

        gbc.gridx = 0;
        gbc.gridy = 4;
        gbc.gridwidth = 1;
        gbc.insets = new Insets(6, 0, 6, 12);
        form.add(createFormLabel(I18nUtils.getString(I18nKeys.MCP_CLIENT_CONFIG_LABEL)), gbc);

        gbc.gridx = 1;
        mcpCopyConfigBtn = new JButton(I18nUtils.getString(I18nKeys.MCP_BTN_COPY_CONFIG));
        mcpCopyConfigBtn.setFont(FontUtils.getUIFont(Font.PLAIN, 12f));
        mcpCopyConfigBtn.setPreferredSize(new Dimension(150, 30));
        mcpCopyConfigBtn.setFocusable(false);
        mcpCopyConfigBtn.setCursor(Cursor.getPredefinedCursor(Cursor.HAND_CURSOR));
        form.add(mcpCopyConfigBtn, gbc);

        gbc.gridx = 0;
        gbc.gridy = 5;
        gbc.gridwidth = 2;
        gbc.insets = new Insets(2, 0, 8, 12);
        form.add(createDescriptionLabel("💡 " + I18nUtils.getString(I18nKeys.MCP_DESC_SERVER)), gbc);

        // 2. 安全围栏与执行策略
        gbc.gridx = 0;
        gbc.gridy = 6;
        gbc.gridwidth = 2;
        gbc.fill = GridBagConstraints.HORIZONTAL;
        gbc.weightx = 1.0;
        gbc.insets = new Insets(18, 0, 8, 0);
        form.add(new TitledSeparator(I18nUtils.getString(I18nKeys.MCP_SECTION_SECURITY)), gbc);

        gbc.gridy = 7;
        gbc.gridwidth = 1;
        gbc.fill = GridBagConstraints.NONE;
        gbc.weightx = 0;
        gbc.insets = new Insets(6, 0, 6, 12);
        form.add(createFormLabel(I18nUtils.getString(I18nKeys.MCP_POLICY_LABEL)), gbc);

        gbc.gridx = 1;
        mcpPolicySelectBtn = new DropdownSelectButton<>(new String[]{
                I18nUtils.getString(I18nKeys.MCP_POLICY_READ_ONLY),
                I18nUtils.getString(I18nKeys.MCP_POLICY_GUARDED),
                I18nUtils.getString(I18nKeys.MCP_POLICY_AUTO_APPROVE)
        });
        mcpPolicySelectBtn.setPreferredSize(new Dimension(380, 30));
        mcpPolicySelectBtn.setPopupDirection(DropdownSelectButton.PopupDirection.DOWN);
        form.add(mcpPolicySelectBtn, gbc);

        gbc.gridx = 0;
        gbc.gridy = 8;
        form.add(createFormLabel(I18nUtils.getString(I18nKeys.MCP_TIMEOUT_LABEL)), gbc);

        gbc.gridx = 1;
        mcpTimeoutSelectBtn = new DropdownSelectButton<>(new Integer[]{10, 15, 30, 60, 120});
        mcpTimeoutSelectBtn.setPreferredSize(new Dimension(MEDIUM_FIELD_WIDTH, 30));
        mcpTimeoutSelectBtn.setPopupDirection(DropdownSelectButton.PopupDirection.DOWN);
        form.add(mcpTimeoutSelectBtn, gbc);

        gbc.gridx = 0;
        gbc.gridy = 9;
        form.add(createFormLabel(I18nUtils.getString(I18nKeys.MCP_MAX_OUTPUT_LABEL)), gbc);

        gbc.gridx = 1;
        mcpMaxOutputSelectBtn = new DropdownSelectButton<>(new Integer[]{4096, 8192, 16384, 32768, 65536});
        mcpMaxOutputSelectBtn.setPreferredSize(new Dimension(MEDIUM_FIELD_WIDTH, 30));
        mcpMaxOutputSelectBtn.setMinimumSize(new Dimension(MEDIUM_FIELD_WIDTH, 30));
        mcpMaxOutputSelectBtn.setPopupDirection(DropdownSelectButton.PopupDirection.DOWN);
        form.add(mcpMaxOutputSelectBtn, gbc);

        // 底部垂直弹性填充，吸收多余高度，避免表单垂直居中
        gbc.gridx = 0;
        gbc.gridy = 10;
        gbc.gridwidth = 2;
        gbc.weightx = 1.0;
        gbc.weighty = 1.0;
        gbc.fill = GridBagConstraints.BOTH;
        form.add(Box.createGlue(), gbc);

        return createFormWrapper(form);
    }

    private String getMcpPolicyByIndex(int index) {
        return switch (index) {
            case 0 -> McpSecurityPolicy.READ_ONLY.name();
            case 2 -> McpSecurityPolicy.AUTO_APPROVE.name();
            default -> McpSecurityPolicy.GUARDED.name();
        };
    }

    private int getIndexByMcpPolicy(String policy) {
        McpSecurityPolicy parsed = McpSecurityPolicy.fromString(policy);
        return switch (parsed) {
            case READ_ONLY -> 0;
            case AUTO_APPROVE -> 2;
            case GUARDED -> 1;
        };
    }

    /**
     * 7. 关于面板 (AboutPanel) — 集成 GitHub Releases 版本检测、应用内流式下载与方案 B 一键自替换更新
     */
    private JPanel createAboutPanel() {
        JPanel form = new JPanel(new GridBagLayout());
        form.setOpaque(false);
        GridBagConstraints gbc = new GridBagConstraints();
        gbc.anchor = GridBagConstraints.WEST;
        gbc.fill = GridBagConstraints.HORIZONTAL;
        gbc.weightx = 1.0;

        boolean isEn = I18nUtils.getCurrentLocale() != null
                && "en".equalsIgnoreCase(I18nUtils.getCurrentLocale().getLanguage());

        // 1. 大标题 BoviniShell
        gbc.gridx = 0;
        gbc.gridy = 0;
        gbc.insets = new Insets(8, 0, 4, 12);
        JLabel appTitle = new JLabel("BoviniShell");
        appTitle.setFont(FontUtils.getUIFont(Font.BOLD, 24f));
        form.add(appTitle, gbc);

        // 2. 版本号与版权行
        gbc.gridy = 1;
        gbc.insets = new Insets(0, 0, 10, 12);
        JLabel versionLbl = new JLabel("Version: " + AppConstants.APP_VERSION + "   ·   Copyright © 2026. All rights reserved.");
        versionLbl.setFont(FontUtils.getUIFont(Font.PLAIN, 12.5f));
        versionLbl.setForeground(UIManager.getColor("Label.disabledForeground"));
        form.add(versionLbl, gbc);

        // 3. 自动更新与版本升级區塊 (GitHub Releases 方案 B)
        gbc.gridy = 2;
        gbc.insets = new Insets(4, 0, 8, 16);
        form.add(new TitledSeparator(isEn ? "Software Update" : "版本更新与自动升级"), gbc);

        gbc.gridy = 3;
        gbc.insets = new Insets(2, 4, 6, 16);
        updateStatusLabel = new JLabel(isEn
                ? "Click \"Check for Updates\" to query the latest release from GitHub."
                : "点击「检查更新」获取 GitHub Releases 最新版本信息");
        updateStatusLabel.setFont(FontUtils.getUIFont(Font.PLAIN, 12.5f));
        form.add(updateStatusLabel, gbc);

        // 按钮操作栏
        gbc.gridy = 4;
        gbc.insets = new Insets(2, 0, 6, 16);
        JPanel updateBtnRow = new JPanel();
        updateBtnRow.setLayout(new BoxLayout(updateBtnRow, BoxLayout.X_AXIS));
        updateBtnRow.setOpaque(false);

        checkUpdateBtn = new JButton(isEn ? "Check for Updates" : "检查更新");
        checkUpdateBtn.setFont(FontUtils.getUIFont(Font.PLAIN, 12f));
        checkUpdateBtn.setFocusable(false);
        checkUpdateBtn.setCursor(Cursor.getPredefinedCursor(Cursor.HAND_CURSOR));
        checkUpdateBtn.addActionListener(e -> triggerManualUpdateCheck(isEn));

        downloadUpdateBtn = new JButton(isEn ? "Download Update" : "立即下载更新");
        downloadUpdateBtn.setFont(FontUtils.getUIFont(Font.BOLD, 12f));
        downloadUpdateBtn.setFocusable(false);
        downloadUpdateBtn.setVisible(false);
        downloadUpdateBtn.setCursor(Cursor.getPredefinedCursor(Cursor.HAND_CURSOR));
        downloadUpdateBtn.putClientProperty(FlatClientProperties.STYLE, "background: #3574F0; foreground: #FFFFFF; borderColor: #3574F0;");
        downloadUpdateBtn.addActionListener(e -> triggerDownloadUpdate(isEn));

        applyUpdateBtn = new JButton(isEn ? "Restart & Update Now" : "立即重启并更新");
        applyUpdateBtn.setFont(FontUtils.getUIFont(Font.BOLD, 12f));
        applyUpdateBtn.setFocusable(false);
        applyUpdateBtn.setVisible(false);
        applyUpdateBtn.setCursor(Cursor.getPredefinedCursor(Cursor.HAND_CURSOR));
        applyUpdateBtn.putClientProperty(FlatClientProperties.STYLE, "background: #28A745; foreground: #FFFFFF; borderColor: #28A745;");
        applyUpdateBtn.addActionListener(e -> triggerApplyUpdateAndRestart(isEn));

        openReleasePageBtn = new JButton(isEn ? "GitHub Releases ↗" : "前往 GitHub 发布页 ↗");
        openReleasePageBtn.setFont(FontUtils.getUIFont(Font.PLAIN, 12f));
        openReleasePageBtn.setFocusable(false);
        openReleasePageBtn.setCursor(Cursor.getPredefinedCursor(Cursor.HAND_CURSOR));
        openReleasePageBtn.addActionListener(e -> {
            String url = (pendingReleaseInfo != null && !pendingReleaseInfo.getHtmlUrl().isBlank())
                    ? pendingReleaseInfo.getHtmlUrl()
                    : AppConstants.GITHUB_RELEASES_HTML_URL;
            try {
                if (Desktop.isDesktopSupported()) {
                    Desktop.getDesktop().browse(java.net.URI.create(url));
                }
            } catch (Exception ex) {
                log.warn("Failed to open browser for URL: {}", url, ex);
            }
        });

        updateBtnRow.add(checkUpdateBtn);
        updateBtnRow.add(Box.createHorizontalStrut(8));
        updateBtnRow.add(downloadUpdateBtn);
        updateBtnRow.add(Box.createHorizontalStrut(8));
        updateBtnRow.add(applyUpdateBtn);
        updateBtnRow.add(Box.createHorizontalStrut(8));
        updateBtnRow.add(openReleasePageBtn);
        form.add(updateBtnRow, gbc);

        // 下载进度条
        gbc.gridy = 5;
        gbc.insets = new Insets(2, 4, 6, 16);
        updateProgressBar = new JProgressBar(0, 100);
        updateProgressBar.setStringPainted(true);
        updateProgressBar.setPreferredSize(new Dimension(540, 18));
        updateProgressBar.setVisible(false);
        form.add(updateProgressBar, gbc);

        // Release Notes 更新日志展示框（发现新版本时自动展开）
        gbc.gridy = 6;
        gbc.insets = new Insets(2, 4, 8, 16);
        releaseNotesArea = new JTextArea();
        releaseNotesArea.setFont(FontUtils.getUIFont(Font.PLAIN, 12f));
        releaseNotesArea.setEditable(false);
        releaseNotesArea.setOpaque(false);
        releaseNotesArea.setLineWrap(true);
        releaseNotesArea.setWrapStyleWord(true);
        releaseNotesArea.setMargin(new Insets(6, 8, 6, 8));

        releaseNotesScroll = new JScrollPane(releaseNotesArea);
        releaseNotesScroll.setPreferredSize(new Dimension(540, 96));
        releaseNotesScroll.setOpaque(false);
        releaseNotesScroll.getViewport().setOpaque(false);
        releaseNotesScroll.setHorizontalScrollBarPolicy(ScrollPaneConstants.HORIZONTAL_SCROLLBAR_NEVER);
        releaseNotesScroll.setBorder(BorderFactory.createLineBorder(new Color(0x35, 0x74, 0xF0, 140), 1, true));
        ScrollBarUtils.applyIdeaScrollBar(releaseNotesScroll);
        releaseNotesScroll.setVisible(false);
        form.add(releaseNotesScroll, gbc);

        // 启动时自动检查更新开关
        gbc.gridy = 7;
        gbc.insets = new Insets(0, 0, 12, 16);
        autoCheckUpdateCheckBox = new JCheckBox(isEn
                ? "Automatically check for updates on startup"
                : "启动时自动检查新版本更新");
        autoCheckUpdateCheckBox.setFont(FontUtils.getUIFont(Font.PLAIN, 12.5f));
        autoCheckUpdateCheckBox.setOpaque(false);
        autoCheckUpdateCheckBox.setFocusable(false);
        form.add(autoCheckUpdateCheckBox, gbc);

        // 若后台静默检查已发现新版本，打开关于页时直接回显
        ReleaseInfo cachedRelease = AutoUpdateService.getInstance().getLastDetectedRelease();
        if (cachedRelease != null && com.jgl.bovinishell.updater.VersionComparator.isNewer(cachedRelease.getVersion(), AppConstants.APP_VERSION)) {
            applyDetectedReleaseToUI(cachedRelease, isEn);
        }

        // 4. 开源声明小标题 Third-Party Open Source Licenses:
        gbc.gridy = 8;
        gbc.insets = new Insets(4, 0, 6, 12);
        JLabel licenseTitle = new JLabel("Third-Party Open Source Licenses:");
        licenseTitle.setFont(FontUtils.getUIFont(Font.PLAIN, 13f));
        form.add(licenseTitle, gbc);

        // 5. 开源许可协议多行文本滚动框
        gbc.gridy = 9;
        gbc.insets = new Insets(0, 0, 8, 16);
        JTextArea licenseArea = new JTextArea(AppConstants.THIRD_PARTY_LICENSES);
        licenseArea.setFont(FontUtils.getTerminalFont(Font.PLAIN, 11.5f));
        licenseArea.setEditable(false);
        licenseArea.setOpaque(false);
        licenseArea.setCaretPosition(0);
        licenseArea.setLineWrap(true);
        licenseArea.setWrapStyleWord(true);
        licenseArea.setMargin(new Insets(10, 12, 10, 12));

        JScrollPane licenseScroll = new JScrollPane(licenseArea);
        licenseScroll.setPreferredSize(new Dimension(540, 180));
        licenseScroll.setOpaque(false);
        licenseScroll.getViewport().setOpaque(false);
        licenseScroll.setHorizontalScrollBarPolicy(ScrollPaneConstants.HORIZONTAL_SCROLLBAR_NEVER);
        licenseScroll.setBorder(BorderFactory.createCompoundBorder(
                BorderFactory.createLineBorder(new Color(0x35, 0x74, 0xF0), 1, true),
                new EmptyBorder(2, 2, 2, 2)
        ));
        ScrollBarUtils.applyIdeaScrollBar(licenseScroll);
        form.add(licenseScroll, gbc);

        return createFormWrapper(form);
    }

    private void triggerManualUpdateCheck(boolean isEn) {
        checkUpdateBtn.setEnabled(false);
        downloadUpdateBtn.setVisible(false);
        applyUpdateBtn.setVisible(false);
        updateProgressBar.setVisible(false);
        updateStatusLabel.setText(isEn
                ? "Checking GitHub Releases for updates..."
                : "正在连接 GitHub Releases 检查更新...");

        AutoUpdateService.getInstance().checkForUpdates().thenAccept(result -> SwingUtilities.invokeLater(() -> {
            checkUpdateBtn.setEnabled(true);
            if (!result.success()) {
                updateStatusLabel.setText("<html><font color='#dc3545'>"
                        + (isEn ? "✗ Update check failed: " : "✗ 检查更新失败：")
                        + (result.errorMessage() != null ? result.errorMessage() : "Network error")
                        + "</font></html>");
                return;
            }
            if (result.updateAvailable() && result.latestRelease() != null) {
                applyDetectedReleaseToUI(result.latestRelease(), isEn);
            } else {
                releaseNotesScroll.setVisible(false);
                updateStatusLabel.setText("<html><font color='#28a745'>"
                        + (isEn
                        ? "✓ BoviniShell is up to date (v" + AppConstants.APP_VERSION + ")"
                        : "✓ 当前已是最新版本 (v" + AppConstants.APP_VERSION + ")")
                        + "</font></html>");
            }
        }));
    }

    private void applyDetectedReleaseToUI(ReleaseInfo release, boolean isEn) {
        this.pendingReleaseInfo = release;
        String sizeInfo = release.getAssetSize() > 0
                ? String.format(Locale.ROOT, " (%.1f MB)", release.getAssetSize() / (1024.0 * 1024.0))
                : "";
        updateStatusLabel.setText("<html><font color='#3574F0'><b>"
                + (isEn
                ? "New version available: v" + release.getVersion() + sizeInfo
                : "发现新版本：v" + release.getVersion() + sizeInfo)
                + "</b></font></html>");

        if (!release.getBody().isBlank()) {
            releaseNotesArea.setText(release.getBody());
            releaseNotesArea.setCaretPosition(0);
            releaseNotesScroll.setVisible(true);
        } else {
            releaseNotesScroll.setVisible(false);
        }

        File prevDownloaded = AutoUpdateService.getInstance().getLastDownloadedFile();
        if (prevDownloaded != null && prevDownloaded.exists() && prevDownloaded.getName().equals(release.getAssetName())) {
            this.downloadedUpdateFile = prevDownloaded;
            downloadUpdateBtn.setVisible(false);
            applyUpdateBtn.setVisible(true);
        } else if (release.hasDownloadAsset()) {
            downloadUpdateBtn.setVisible(true);
            downloadUpdateBtn.setEnabled(true);
            applyUpdateBtn.setVisible(false);
        }
        revalidate();
        repaint();
    }

    private void triggerDownloadUpdate(boolean isEn) {
        if (pendingReleaseInfo == null || !pendingReleaseInfo.hasDownloadAsset()) {
            return;
        }
        checkUpdateBtn.setEnabled(false);
        downloadUpdateBtn.setEnabled(false);
        updateProgressBar.setValue(0);
        updateProgressBar.setString("0%");
        updateProgressBar.setVisible(true);
        updateStatusLabel.setText(isEn
                ? "Downloading " + pendingReleaseInfo.getAssetName() + "..."
                : "正在下载更新包 " + pendingReleaseInfo.getAssetName() + " ...");

        AutoUpdateService.getInstance().downloadUpdate(pendingReleaseInfo, prog -> SwingUtilities.invokeLater(() -> {
            int pct = Math.max(0, prog.percent());
            updateProgressBar.setValue(pct);
            String speedStr = prog.speedBytesPerSec() >= 1024 * 1024
                    ? String.format(Locale.ROOT, "%.1f MB/s", prog.speedBytesPerSec() / (1024.0 * 1024.0))
                    : String.format(Locale.ROOT, "%.0f KB/s", prog.speedBytesPerSec() / 1024.0);
            updateProgressBar.setString(pct + "%  (" + speedStr + ")");
        })).whenComplete((file, err) -> SwingUtilities.invokeLater(() -> {
            checkUpdateBtn.setEnabled(true);
            if (err != null || file == null) {
                downloadUpdateBtn.setEnabled(true);
                updateProgressBar.setVisible(false);
                String msg = err != null && err.getCause() != null ? err.getCause().getMessage() : (err != null ? err.getMessage() : "Unknown error");
                updateStatusLabel.setText("<html><font color='#dc3545'>"
                        + (isEn ? "✗ Download failed: " : "✗ 下载失败：") + msg
                        + "</font></html>");
                return;
            }
            this.downloadedUpdateFile = file;
            updateProgressBar.setValue(100);
            updateProgressBar.setString("100%");
            downloadUpdateBtn.setVisible(false);
            applyUpdateBtn.setVisible(true);
            updateStatusLabel.setText("<html><font color='#28a745'><b>"
                    + (isEn
                    ? "✓ Update ready & verified! Click \"Restart & Update Now\" to upgrade."
                    : "✓ 更新包下载并校验完成！点击「立即重启并更新」即可完成升级。")
                    + "</b></font></html>");
            revalidate();
            repaint();
        }));
    }

    private void triggerApplyUpdateAndRestart(boolean isEn) {
        if (downloadedUpdateFile == null || !downloadedUpdateFile.exists()) {
            return;
        }
        int choice = JOptionPane.showConfirmDialog(
                this,
                isEn
                        ? "BoviniShell will save active sessions, replace the application package, and restart automatically.\nProceed now?"
                        : "BoviniShell 将自动保存当前活跃会话快照、替换新版本程序包并立即重启应用。\n是否立即执行更新？",
                isEn ? "Confirm Update & Restart" : "确认重启并更新",
                JOptionPane.YES_NO_OPTION,
                JOptionPane.QUESTION_MESSAGE
        );
        if (choice == JOptionPane.YES_OPTION) {
            AutoUpdateService.getInstance().applyUpdateAndRestart(downloadedUpdateFile, null, true);
        }
    }

    /**
     * 快捷键中心面板 (KeymapPanel) - 参考 IntelliJ IDEA Keymap 架构与排版
     */
    private JPanel createKeymapPanel() {
        JPanel panel = new JPanel(new BorderLayout(0, 10));
        panel.setOpaque(false);
        panel.setBorder(new EmptyBorder(6, 16, 12, 16));

        // 1. 顶部检索与统计栏
        JPanel topBar = new JPanel(new BorderLayout(12, 0));
        topBar.setOpaque(false);

        JTextField keymapSearch = new JTextField();
        keymapSearch.putClientProperty(FlatClientProperties.PLACEHOLDER_TEXT, I18nUtils.getString(I18nKeys.KEYMAP_SEARCH_HINT));
        keymapSearch.putClientProperty(FlatClientProperties.TEXT_FIELD_SHOW_CLEAR_BUTTON, true);
        keymapSearch.putClientProperty(FlatClientProperties.STYLE, "arc: 6; margin: 3,6,3,6;");
        keymapSearch.setFont(FontUtils.getUIFont(Font.PLAIN, 12f));

        JLabel countLabel = new JLabel();
        countLabel.setFont(FontUtils.getUIFont(Font.PLAIN, 12f));
        countLabel.setForeground(UIManager.getColor("Label.disabledForeground"));

        topBar.add(keymapSearch, BorderLayout.CENTER);
        topBar.add(countLabel, BorderLayout.EAST);
        panel.add(topBar, BorderLayout.NORTH);

        // 2. 快捷键清单与过滤
        List<KeymapEntry> allEntries = buildAllKeymapEntries();
        List<KeymapEntry> filtered = new ArrayList<>(allEntries);

        // 3. 表格模型与渲染
        KeymapTableModel tableModel = new KeymapTableModel(filtered);
        JTable table = new JTable(tableModel);
        table.setRowHeight(36);
        table.setShowGrid(false);
        table.setIntercellSpacing(new Dimension(0, 0));
        table.setOpaque(false);
        table.setSelectionMode(ListSelectionModel.SINGLE_SELECTION);
        table.putClientProperty(FlatClientProperties.STYLE, "selectionArc: 6;");

        table.getColumnModel().getColumn(0).setHeaderValue(I18nUtils.getString(I18nKeys.KEYMAP_COL_ACTION));
        table.getColumnModel().getColumn(1).setHeaderValue(I18nUtils.getString(I18nKeys.KEYMAP_COL_SHORTCUT));
        table.getColumnModel().getColumn(0).setPreferredWidth(330);
        table.getColumnModel().getColumn(1).setPreferredWidth(210);

        table.getColumnModel().getColumn(0).setCellRenderer(new KeymapActionRenderer());
        table.getColumnModel().getColumn(1).setCellRenderer(new KeymapBadgeRenderer());

        countLabel.setText(I18nUtils.getMessage(I18nKeys.KEYMAP_MATCH_COUNT, filtered.size()));

        // 搜索框过滤事件
        keymapSearch.getDocument().addDocumentListener(new DocumentListener() {
            private void updateFilter() {
                String q = keymapSearch.getText().trim();
                filtered.clear();
                for (KeymapEntry entry : allEntries) {
                    if (entry.matches(q)) {
                        filtered.add(entry);
                    }
                }
                tableModel.fireTableDataChanged();
                countLabel.setText(I18nUtils.getMessage(I18nKeys.KEYMAP_MATCH_COUNT, filtered.size()));
            }

            @Override public void insertUpdate(DocumentEvent e) { updateFilter(); }
            @Override public void removeUpdate(DocumentEvent e) { updateFilter(); }
            @Override public void changedUpdate(DocumentEvent e) { updateFilter(); }
        });

        JScrollPane scroll = new JScrollPane(table);
        scroll.setBorder(BorderFactory.createCompoundBorder(
                BorderFactory.createLineBorder(ThemeUtils.getHeaderSeparatorColor(), 1, true),
                new EmptyBorder(1, 1, 1, 1)
        ));
        scroll.setOpaque(false);
        scroll.getViewport().setOpaque(false);
        ScrollBarUtils.applyIdeaScrollBar(scroll);

        panel.add(scroll, BorderLayout.CENTER);
        return panel;
    }

    /**
     * 导入导出设置面板 (ImportExportPanel)
     */
    private JPanel createImportExportPanel() {
        JPanel form = new JPanel(new GridBagLayout());
        form.setOpaque(false);
        GridBagConstraints gbc = new GridBagConstraints();
        gbc.insets = new Insets(6, 0, 6, 12);
        gbc.anchor = GridBagConstraints.WEST;
        gbc.fill = GridBagConstraints.HORIZONTAL;
        gbc.weightx = 1.0;

        ConfigImportExportService service = AppContext.getService(ConfigImportExportService.class);

        // 1. 分区：配置导出与备份
        gbc.gridx = 0;
        gbc.gridy = 0;
        gbc.insets = new Insets(4, 0, 4, 0);
        form.add(new TitledSeparator(I18nUtils.getString(I18nKeys.IMPORT_EXPORT_SECTION_EXPORT)), gbc);

        gbc.gridy = 1;
        gbc.insets = new Insets(0, 0, 8, 12);
        form.add(createDescriptionLabel(I18nUtils.getString(I18nKeys.IMPORT_EXPORT_DESC_EXPORT)), gbc);

        // 5 个配置项复选框列表卡片
        JPanel exportCard = new JPanel(new GridBagLayout());
        exportCard.setOpaque(false);
        exportCard.setBorder(BorderFactory.createCompoundBorder(
                BorderFactory.createLineBorder(ThemeUtils.getHeaderSeparatorColor(), 1, true),
                new EmptyBorder(8, 12, 8, 12)
        ));

        ConfigFileType[] allTypes = ConfigFileType.values();
        Map<ConfigFileType, JCheckBox> checkBoxes = new java.util.EnumMap<>(ConfigFileType.class);

        int row = 0;
        for (ConfigFileType type : allTypes) {
            GridBagConstraints rGbc = new GridBagConstraints();
            rGbc.gridx = 0;
            rGbc.gridy = row;
            rGbc.anchor = GridBagConstraints.WEST;
            rGbc.insets = new Insets(4, 0, 4, 8);

            JCheckBox cb = new JCheckBox(I18nUtils.getString(type.getNameKey()), true);
            cb.setFont(FontUtils.getUIFont(Font.BOLD, 12f));
            cb.setOpaque(false);
            cb.putClientProperty("configFileType", type);
            checkBoxes.put(type, cb);
            exportCard.add(cb, rGbc);

            rGbc.gridx = 1;
            rGbc.weightx = 1.0;
            rGbc.fill = GridBagConstraints.HORIZONTAL;
            JLabel desc = new JLabel(I18nUtils.getString(type.getDescKey()));
            desc.setFont(FontUtils.getUIFont(Font.PLAIN, 11f));
            desc.setForeground(UIManager.getColor("Label.disabledForeground"));
            exportCard.add(desc, rGbc);

            rGbc.gridx = 2;
            rGbc.weightx = 0;
            rGbc.fill = GridBagConstraints.NONE;
            rGbc.anchor = GridBagConstraints.EAST;
            JButton exportSingleBtn = new JButton(I18nUtils.getString(I18nKeys.IMPORT_EXPORT_BTN_EXPORT_JSON));
            exportSingleBtn.putClientProperty("JButton.buttonType", "toolBarButton");
            exportSingleBtn.putClientProperty(FlatClientProperties.STYLE, "arc: 6; margin: 2,8,2,8;");
            exportSingleBtn.setFont(FontUtils.getUIFont(Font.PLAIN, 11.5f));
            exportSingleBtn.setFocusable(false);
            exportSingleBtn.setCursor(Cursor.getPredefinedCursor(Cursor.HAND_CURSOR));

            exportSingleBtn.addActionListener(e -> {
                JFileChooser chooser = new JFileChooser();
                chooser.setDialogTitle(I18nUtils.getString(I18nKeys.IMPORT_EXPORT_CHOOSER_EXPORT_JSON));
                chooser.setSelectedFile(new File(type.getFileName()));
                chooser.setFileFilter(new FileNameExtensionFilter("JSON (*.json)", "json"));
                if (chooser.showSaveDialog(this) == JFileChooser.APPROVE_OPTION) {
                    File selected = chooser.getSelectedFile();
                    if (!selected.getName().toLowerCase().endsWith(".json")) {
                        selected = new File(selected.getAbsolutePath() + ".json");
                    }
                    ConfigImportExportService.ExportResult res = service.exportSingle(type, selected);
                    if (res.isSuccess()) {
                        ToastUtils.showSuccess(this, I18nUtils.getMessage(I18nKeys.IMPORT_EXPORT_SUCCESS_EXPORT, selected.getName()));
                    } else {
                        ToastUtils.showError(this, res.getErrorMessage());
                    }
                }
            });
            exportCard.add(exportSingleBtn, rGbc);
            row++;
        }

        gbc.gridy = 2;
        gbc.insets = new Insets(2, 0, 8, 16);
        form.add(exportCard, gbc);

        // 导出操作按钮区（全选、全不选、导出全部 ZIP、导出所选 ZIP）
        gbc.gridy = 3;
        gbc.insets = new Insets(2, 0, 14, 16);
        JPanel exportActionBox = new JPanel(new BorderLayout());
        exportActionBox.setOpaque(false);

        JPanel selectToggleBox = new JPanel();
        selectToggleBox.setLayout(new BoxLayout(selectToggleBox, BoxLayout.X_AXIS));
        selectToggleBox.setOpaque(false);
        JButton selectAllBtn = new JButton(I18nUtils.getString(I18nKeys.IMPORT_EXPORT_BTN_SELECT_ALL));
        selectAllBtn.putClientProperty("JButton.buttonType", "toolBarButton");
        selectAllBtn.setFont(FontUtils.getUIFont(Font.PLAIN, 11.5f));
        selectAllBtn.setFocusable(false);
        selectAllBtn.addActionListener(e -> checkBoxes.values().forEach(c -> c.setSelected(true)));

        JButton deselectAllBtn = new JButton(I18nUtils.getString(I18nKeys.IMPORT_EXPORT_BTN_DESELECT_ALL));
        deselectAllBtn.putClientProperty("JButton.buttonType", "toolBarButton");
        deselectAllBtn.setFont(FontUtils.getUIFont(Font.PLAIN, 11.5f));
        deselectAllBtn.setFocusable(false);
        deselectAllBtn.addActionListener(e -> checkBoxes.values().forEach(c -> c.setSelected(false)));

        selectToggleBox.add(selectAllBtn);
        selectToggleBox.add(Box.createHorizontalStrut(8));
        selectToggleBox.add(deselectAllBtn);
        exportActionBox.add(selectToggleBox, BorderLayout.WEST);

        JPanel zipButtonsBox = new JPanel(new FlowLayout(FlowLayout.RIGHT, 8, 0));
        zipButtonsBox.setOpaque(false);

        JButton exportSelectedZipBtn = new JButton(I18nUtils.getString(I18nKeys.IMPORT_EXPORT_BTN_EXPORT_SELECTED_ZIP));
        exportSelectedZipBtn.setFont(FontUtils.getUIFont(Font.PLAIN, 12f));
        exportSelectedZipBtn.setFocusable(false);
        exportSelectedZipBtn.addActionListener(e -> {
            Set<ConfigFileType> selected = EnumSet.noneOf(ConfigFileType.class);
            for (Map.Entry<ConfigFileType, JCheckBox> entry : checkBoxes.entrySet()) {
                if (entry.getValue().isSelected()) selected.add(entry.getKey());
            }
            if (selected.isEmpty()) {
                ToastUtils.showWarning(this, I18nUtils.getString(I18nKeys.IMPORT_EXPORT_ERR_NO_SELECTION));
                return;
            }
            doExportZip(service, selected);
        });

        JButton exportAllZipBtn = new JButton("📦 " + I18nUtils.getString(I18nKeys.IMPORT_EXPORT_BTN_EXPORT_ALL_ZIP));
        exportAllZipBtn.putClientProperty("JButton.buttonType", "default");
        exportAllZipBtn.setFont(FontUtils.getUIFont(Font.BOLD, 12f));
        exportAllZipBtn.setFocusable(false);
        exportAllZipBtn.addActionListener(e -> doExportZip(service, EnumSet.allOf(ConfigFileType.class)));

        zipButtonsBox.add(exportSelectedZipBtn);
        zipButtonsBox.add(exportAllZipBtn);
        exportActionBox.add(zipButtonsBox, BorderLayout.EAST);
        form.add(exportActionBox, gbc);

        // 2. 分区：配置导入与恢复
        gbc.gridy = 4;
        gbc.insets = new Insets(10, 0, 4, 0);
        form.add(new TitledSeparator(I18nUtils.getString(I18nKeys.IMPORT_EXPORT_SECTION_IMPORT)), gbc);

        gbc.gridy = 5;
        gbc.insets = new Insets(0, 0, 8, 12);
        form.add(createDescriptionLabel(I18nUtils.getString(I18nKeys.IMPORT_EXPORT_DESC_IMPORT)), gbc);

        // 导入策略选择
        gbc.gridy = 6;
        gbc.insets = new Insets(4, 0, 4, 16);
        JPanel strategyPanel = new JPanel(new GridLayout(2, 1, 0, 4));
        strategyPanel.setOpaque(false);

        JRadioButton overwriteRadio = new JRadioButton(I18nUtils.getString(I18nKeys.IMPORT_EXPORT_MODE_OVERWRITE), true);
        overwriteRadio.setFont(FontUtils.getUIFont(Font.PLAIN, 12.5f));
        overwriteRadio.setOpaque(false);

        JRadioButton mergeRadio = new JRadioButton(I18nUtils.getString(I18nKeys.IMPORT_EXPORT_MODE_MERGE), false);
        mergeRadio.setFont(FontUtils.getUIFont(Font.PLAIN, 12.5f));
        mergeRadio.setOpaque(false);

        ButtonGroup strategyGroup = new ButtonGroup();
        strategyGroup.add(overwriteRadio);
        strategyGroup.add(mergeRadio);

        JPanel overwriteRow = new JPanel();
        overwriteRow.setLayout(new BoxLayout(overwriteRow, BoxLayout.X_AXIS));
        overwriteRow.setOpaque(false);
        overwriteRow.add(overwriteRadio);
        overwriteRow.add(Box.createHorizontalStrut(4));
        overwriteRow.add(createDescriptionLabel("— " + I18nUtils.getString(I18nKeys.IMPORT_EXPORT_MODE_OVERWRITE_DESC)));

        JPanel mergeRow = new JPanel();
        mergeRow.setLayout(new BoxLayout(mergeRow, BoxLayout.X_AXIS));
        mergeRow.setOpaque(false);
        mergeRow.add(mergeRadio);
        mergeRow.add(Box.createHorizontalStrut(4));
        mergeRow.add(createDescriptionLabel("— " + I18nUtils.getString(I18nKeys.IMPORT_EXPORT_MODE_MERGE_DESC)));

        strategyPanel.add(overwriteRow);
        strategyPanel.add(mergeRow);
        form.add(strategyPanel, gbc);

        // 导入按钮区
        gbc.gridy = 7;
        gbc.insets = new Insets(12, 0, 8, 16);
        JPanel importButtonsBox = new JPanel();
        importButtonsBox.setLayout(new BoxLayout(importButtonsBox, BoxLayout.X_AXIS));
        importButtonsBox.setOpaque(false);

        JButton importZipBtn = new JButton("📦 " + I18nUtils.getString(I18nKeys.IMPORT_EXPORT_BTN_IMPORT_ZIP));
        importZipBtn.setFont(FontUtils.getUIFont(Font.BOLD, 12f));
        importZipBtn.setPreferredSize(new Dimension(180, 32));
        importZipBtn.setFocusable(false);
        importZipBtn.addActionListener(e -> {
            ImportStrategy strategy = overwriteRadio.isSelected() ? ImportStrategy.OVERWRITE : ImportStrategy.MERGE;
            doImportZip(service, strategy);
        });

        JButton importJsonBtn = new JButton("📄 " + I18nUtils.getString(I18nKeys.IMPORT_EXPORT_BTN_IMPORT_JSON));
        importJsonBtn.setFont(FontUtils.getUIFont(Font.PLAIN, 12f));
        importJsonBtn.setPreferredSize(new Dimension(180, 32));
        importJsonBtn.setFocusable(false);
        importJsonBtn.addActionListener(e -> {
            ImportStrategy strategy = overwriteRadio.isSelected() ? ImportStrategy.OVERWRITE : ImportStrategy.MERGE;
            doImportJson(service, strategy);
        });

        importButtonsBox.add(importZipBtn);
        importButtonsBox.add(Box.createHorizontalStrut(10));
        importButtonsBox.add(importJsonBtn);
        form.add(importButtonsBox, gbc);

        return createFormWrapper(form);
    }

    private void doExportZip(ConfigImportExportService service, Set<ConfigFileType> types) {
        JFileChooser chooser = new JFileChooser();
        chooser.setDialogTitle(I18nUtils.getString(I18nKeys.IMPORT_EXPORT_CHOOSER_EXPORT_ZIP));
        String defaultName = "BoviniShell_Backup_" + LocalDateTime.now().format(DateTimeFormatter.ofPattern("yyyyMMdd_HHmmss")) + ".zip";
        chooser.setSelectedFile(new File(defaultName));
        chooser.setFileFilter(new FileNameExtensionFilter("ZIP Archive (*.zip)", "zip"));

        if (chooser.showSaveDialog(this) == JFileChooser.APPROVE_OPTION) {
            File selected = chooser.getSelectedFile();
            if (!selected.getName().toLowerCase().endsWith(".zip")) {
                selected = new File(selected.getAbsolutePath() + ".zip");
            }
            ConfigImportExportService.ExportResult result = service.exportToZip(selected, types);
            if (result.isSuccess()) {
                ToastUtils.showSuccess(this, I18nUtils.getMessage(I18nKeys.IMPORT_EXPORT_SUCCESS_EXPORT, selected.getName()));
            } else {
                ToastUtils.showError(this, result.getErrorMessage());
            }
        }
    }

    private void doImportZip(ConfigImportExportService service, ImportStrategy strategy) {
        JFileChooser chooser = new JFileChooser();
        chooser.setDialogTitle(I18nUtils.getString(I18nKeys.IMPORT_EXPORT_CHOOSER_IMPORT_ZIP));
        chooser.setFileFilter(new FileNameExtensionFilter("ZIP Archive (*.zip)", "zip"));

        if (chooser.showOpenDialog(this) == JFileChooser.APPROVE_OPTION) {
            File selected = chooser.getSelectedFile();
            Map<ConfigFileType, Integer> inspected = service.inspectZip(selected);
            if (inspected.isEmpty()) {
                ToastUtils.showError(this, I18nUtils.getMessage(I18nKeys.IMPORT_EXPORT_ERR_INVALID_FILE, selected.getName()));
                return;
            }

            StringBuilder sb = new StringBuilder();
            for (Map.Entry<ConfigFileType, Integer> entry : inspected.entrySet()) {
                sb.append("• ").append(I18nUtils.getMessage(I18nKeys.IMPORT_EXPORT_SUMMARY,
                        I18nUtils.getString(entry.getKey().getNameKey()), entry.getValue())).append("\n");
            }

            String strategyText = strategy == ImportStrategy.OVERWRITE
                    ? I18nUtils.getString(I18nKeys.IMPORT_EXPORT_MODE_OVERWRITE)
                    : I18nUtils.getString(I18nKeys.IMPORT_EXPORT_MODE_MERGE);

            String confirmMsg = I18nUtils.getMessage(I18nKeys.IMPORT_EXPORT_CONFIRM_MSG, sb.toString(), strategyText);
            int opt = JOptionPane.showConfirmDialog(this, confirmMsg,
                    I18nUtils.getString(I18nKeys.IMPORT_EXPORT_CONFIRM_TITLE), JOptionPane.YES_NO_OPTION, JOptionPane.QUESTION_MESSAGE);
            if (opt == JOptionPane.YES_OPTION) {
                ConfigImportExportService.ImportResult result = service.importFromZip(selected, strategy);
                if (result.isSuccess()) {
                    ToastUtils.showSuccess(this, I18nUtils.getString(I18nKeys.IMPORT_EXPORT_SUCCESS_IMPORT));
                } else {
                    ToastUtils.showError(this, result.getErrorMessage());
                }
            }
        }
    }

    private void doImportJson(ConfigImportExportService service, ImportStrategy strategy) {
        JFileChooser chooser = new JFileChooser();
        chooser.setDialogTitle(I18nUtils.getString(I18nKeys.IMPORT_EXPORT_CHOOSER_IMPORT_JSON));
        chooser.setFileFilter(new FileNameExtensionFilter("JSON (*.json)", "json"));

        if (chooser.showOpenDialog(this) == JFileChooser.APPROVE_OPTION) {
            File selected = chooser.getSelectedFile();
            ConfigFileType detected = service.detectConfigFileType(selected);
            if (detected == null) {
                ToastUtils.showError(this, I18nUtils.getString(I18nKeys.IMPORT_EXPORT_ERR_UNKNOWN_TYPE));
                return;
            }

            int count = service.inspectSingleJson(detected, selected);
            String summary = "• " + I18nUtils.getMessage(I18nKeys.IMPORT_EXPORT_SUMMARY,
                    I18nUtils.getString(detected.getNameKey()), count);
            String strategyText = strategy == ImportStrategy.OVERWRITE
                    ? I18nUtils.getString(I18nKeys.IMPORT_EXPORT_MODE_OVERWRITE)
                    : I18nUtils.getString(I18nKeys.IMPORT_EXPORT_MODE_MERGE);

            String confirmMsg = I18nUtils.getMessage(I18nKeys.IMPORT_EXPORT_CONFIRM_MSG, summary, strategyText);
            int opt = JOptionPane.showConfirmDialog(this, confirmMsg,
                    I18nUtils.getString(I18nKeys.IMPORT_EXPORT_CONFIRM_TITLE), JOptionPane.YES_NO_OPTION, JOptionPane.QUESTION_MESSAGE);
            if (opt == JOptionPane.YES_OPTION) {
                ConfigImportExportService.ImportResult result = service.importSingle(detected, selected, strategy);
                if (result.isSuccess()) {
                    ToastUtils.showSuccess(this, I18nUtils.getString(I18nKeys.IMPORT_EXPORT_SUCCESS_IMPORT));
                } else {
                    ToastUtils.showError(this, result.getErrorMessage());
                }
            }
        }
    }

    // ================== 快捷键数据模型与定制单元格渲染器 ==================

    public static class KeymapEntry {
        private final String categoryKey;
        private final String actionKey;
        private final String macShortcut;
        private final String winShortcut;
        private final String keywords;

        public KeymapEntry(String categoryKey, String actionKey, String macShortcut, String winShortcut, String keywords) {
            this.categoryKey = categoryKey;
            this.actionKey = actionKey;
            this.macShortcut = macShortcut;
            this.winShortcut = winShortcut;
            this.keywords = keywords != null ? keywords.toLowerCase() : "";
        }

        public String getCategoryKey() {
            return categoryKey;
        }

        public String getActionKey() {
            return actionKey;
        }

        public String getMacShortcut() {
            return macShortcut;
        }

        public String getWinShortcut() {
            return winShortcut;
        }

        public String getCategory() {
            return I18nUtils.getString(categoryKey);
        }

        public String getAction() {
            return I18nUtils.getString(actionKey);
        }

        public String getShortcut() {
            return MacWindowUtils.isMac() ? macShortcut : winShortcut;
        }

        public boolean matches(String query) {
            if (query == null || query.isBlank()) return true;
            String q = query.toLowerCase().trim();
            return getCategory().toLowerCase().contains(q)
                    || getAction().toLowerCase().contains(q)
                    || getShortcut().toLowerCase().contains(q)
                    || macShortcut.toLowerCase().contains(q)
                    || winShortcut.toLowerCase().contains(q)
                    || keywords.contains(q);
        }
    }

    private static List<KeymapEntry> buildAllKeymapEntries() {
        return ShortcutManager.getAllKeymapEntries();
    }

    private static class KeymapTableModel extends AbstractTableModel {
        private final List<KeymapEntry> entries;

        public KeymapTableModel(List<KeymapEntry> entries) {
            this.entries = entries;
        }

        @Override
        public int getRowCount() {
            return entries.size();
        }

        @Override
        public int getColumnCount() {
            return 2;
        }

        @Override
        public Object getValueAt(int rowIndex, int columnIndex) {
            return entries.get(rowIndex);
        }
    }

    private static class KeymapActionRenderer extends DefaultTableCellRenderer {
        private final JPanel panel = new JPanel(new BorderLayout(8, 0));
        private final JLabel nameLabel = new JLabel();
        private final JLabel catLabel = new JLabel();

        public KeymapActionRenderer() {
            panel.setOpaque(true);
            panel.setBorder(new EmptyBorder(4, 10, 4, 10));
            nameLabel.setFont(FontUtils.getUIFont(Font.BOLD, 12f));
            catLabel.setFont(FontUtils.getUIFont(Font.PLAIN, 10.5f));
            catLabel.setForeground(UIManager.getColor("Label.disabledForeground"));
            panel.add(nameLabel, BorderLayout.WEST);
            panel.add(catLabel, BorderLayout.EAST);
        }

        @Override
        public Component getTableCellRendererComponent(JTable table, Object value, boolean isSelected, boolean hasFocus, int row, int column) {
            if (value instanceof KeymapEntry entry) {
                nameLabel.setText(entry.getAction());
                catLabel.setText(entry.getCategory());
                if (isSelected) {
                    panel.setOpaque(true);
                    panel.setBackground(table.getSelectionBackground());
                    nameLabel.setForeground(table.getSelectionForeground());
                    catLabel.setForeground(table.getSelectionForeground());
                } else {
                    panel.setOpaque(row % 2 != 0);
                    panel.setBackground(row % 2 == 0
                            ? new Color(0, 0, 0, 0)
                            : (ThemeUtils.isDark() ? new Color(255, 255, 255, 16) : new Color(0, 0, 0, 12)));
                    nameLabel.setForeground(table.getForeground());
                    catLabel.setForeground(UIManager.getColor("Label.disabledForeground"));
                }
            }
            return panel;
        }
    }

    public static class KeymapBadgeRenderer extends DefaultTableCellRenderer {
        private final JPanel panel = new JPanel(new FlowLayout(FlowLayout.RIGHT, 4, 6));

        public KeymapBadgeRenderer() {
            panel.setOpaque(true);
            panel.setBorder(new EmptyBorder(0, 4, 0, 10));
        }

        @Override
        public Component getTableCellRendererComponent(JTable table, Object value, boolean isSelected, boolean hasFocus, int row, int column) {
            panel.removeAll();
            if (isSelected) {
                panel.setOpaque(true);
                panel.setBackground(table.getSelectionBackground());
            } else {
                panel.setOpaque(row % 2 != 0);
                panel.setBackground(row % 2 == 0
                        ? new Color(0, 0, 0, 0)
                        : (ThemeUtils.isDark() ? new Color(255, 255, 255, 16) : new Color(0, 0, 0, 12)));
            }
            if (value instanceof KeymapEntry entry) {
                String shortcut = entry.getShortcut();
                renderShortcutBadges(panel, shortcut, isSelected);
            }
            return panel;
        }

        public static void renderShortcutBadges(JPanel target, String shortcut, boolean isSelected) {
            if (shortcut == null || shortcut.isBlank()) return;
            String[] rawTokens = shortcut.trim().split("\\s+");
            boolean prevWasKeycap = false;
            String prevToken = null;
            for (int i = 0; i < rawTokens.length; i++) {
                String token = rawTokens[i];
                if (token.isBlank()) continue;
                boolean isSlash = "/".equals(token);
                boolean isConnectorPlus = "+".equals(token)
                        && prevWasKeycap
                        && !isMacModifierSymbol(prevToken)
                        && (i + 1 < rawTokens.length)
                        && !"/".equals(rawTokens[i + 1]);
                if (isSlash || isConnectorPlus) {
                    JLabel sep = new JLabel(token);
                    sep.setFont(FontUtils.getUIFont(Font.PLAIN, 11f));
                    sep.setForeground(isSelected ? Color.WHITE : UIManager.getColor("Label.disabledForeground"));
                    target.add(sep);
                    prevWasKeycap = false;
                } else {
                    KeycapBadge badge = new KeycapBadge(token, isSelected);
                    target.add(badge);
                    prevWasKeycap = true;
                }
                prevToken = token;
            }
        }

        private static boolean isMacModifierSymbol(String token) {
            return "⌘".equals(token) || "⌥".equals(token) || "⇧".equals(token) || "⌃".equals(token);
        }
    }

    /**
     * 高拟真 IntelliJ IDEA 风格键盘按键微胶囊徽章组件
     * 采用原生 Java2D 高性能抗锯齿绘制，杜绝每帧解析样式字符串与非法 Insets 解析报错
     */
    public static class KeycapBadge extends JComponent {
        private final String text;
        private final boolean isSelected;

        public KeycapBadge(String text, boolean isSelected) {
            this.text = text;
            this.isSelected = isSelected;
            setFont(FontUtils.getUIFont(Font.BOLD, 11f));
            setOpaque(false);
        }

        public String getText() {
            return text;
        }

        @Override
        public Dimension getPreferredSize() {
            FontMetrics fm = getFontMetrics(getFont());
            int textWidth = fm.stringWidth(text);
            int w = Math.max(20, textWidth + 12);
            return new Dimension(w, 22);
        }

        @Override
        protected void paintComponent(Graphics g) {
            Graphics2D g2 = (Graphics2D) g.create();
            try {
                g2.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
                g2.setRenderingHint(RenderingHints.KEY_TEXT_ANTIALIASING, RenderingHints.VALUE_TEXT_ANTIALIAS_ON);

                int w = getWidth();
                int h = getHeight();
                int arc = 6;

                boolean dark = ThemeUtils.isDark();
                boolean hasWp = com.jgl.bovinishell.ui.AreaWallpaperRenderer.forArea(AreaType.DIALOG).hasWallpaper();
                Color bg;
                Color border;
                Color fg;

                if (isSelected) {
                    bg = dark ? new Color(0x4E, 0x52, 0x58, 210) : new Color(0x35, 0x74, 0xF0, 220);
                    border = dark ? new Color(0x6A, 0x6E, 0x75, 220) : new Color(0x28, 0x5E, 0xD4, 220);
                    fg = Color.WHITE;
                } else if (hasWp) {
                    bg = dark ? new Color(255, 255, 255, 28) : new Color(255, 255, 255, 180);
                    border = ThemeUtils.getGlassBorderColor();
                    fg = dark ? new Color(0xEC, 0xEF, 0xF4) : new Color(0x2E, 0x31, 0x36);
                } else {
                    bg = dark ? new Color(0x38, 0x3B, 0x3D) : new Color(0xEB, 0xED, 0xF0);
                    border = dark ? new Color(0x52, 0x55, 0x5A) : new Color(0xC4, 0xC8, 0xCE);
                    fg = dark ? new Color(0xDF, 0xE1, 0xE5) : new Color(0x2E, 0x31, 0x36);
                }

                // 1. 填充圆角胶囊背景
                g2.setColor(bg);
                g2.fillRoundRect(0, 0, w, h, arc, arc);

                // 2. 绘制微边框
                g2.setColor(border);
                g2.drawRoundRect(0, 0, w - 1, h - 1, arc, arc);

                // 3. 绘制文字居中
                g2.setColor(fg);
                g2.setFont(getFont());
                FontMetrics fm = g2.getFontMetrics();
                int textX = (w - fm.stringWidth(text)) / 2;
                int textY = (h - fm.getHeight()) / 2 + fm.getAscent();
                g2.drawString(text, textX, textY);
            } finally {
                g2.dispose();
            }
        }
    }

    private JLabel createFormLabel(String text) {
        JLabel label = new JLabel(text);
        label.setFont(FontUtils.getUIFont(Font.PLAIN, LABEL_FONT_SIZE));
        label.setPreferredSize(new Dimension(STANDARD_LABEL_WIDTH, 30));
        label.setMinimumSize(new Dimension(STANDARD_LABEL_WIDTH, 30));
        return label;
    }

    private JLabel createDescriptionLabel(String text) {
        JLabel label = new JLabel("  " + text);
        label.setFont(FontUtils.getUIFont(Font.PLAIN, DESC_FONT_SIZE));
        label.setForeground(UIManager.getColor("Label.disabledForeground"));
        label.setAlignmentX(Component.LEFT_ALIGNMENT);
        return label;
    }

    private JLabel createBulletLabel(String text) {
        JLabel label = new JLabel(text);
        label.setFont(FontUtils.getUIFont(Font.PLAIN, 12f));
        return label;
    }

    private void expandAllNodes(JTree tree) {
        for (int i = 0; i < tree.getRowCount(); i++) {
            tree.expandRow(i);
        }
    }

    /**
     * 运行时数据加载
     */
    private void initData() {
        AppConfig config = AppConfigManager.loadConfig();

        // 1. 外观
        if (AppConstants.THEME_DARK.equalsIgnoreCase(config.getTheme())) {
            themeSelectBtn.setSelectedIndex(0);
        } else {
            themeSelectBtn.setSelectedIndex(1);
        }
        if (AppConstants.LANG_EN_US.equalsIgnoreCase(config.getLanguage())) {
            langSelectBtn.setSelectedIndex(1);
        } else {
            langSelectBtn.setSelectedIndex(0);
        }

        uiFontSelectBtn.removeAllItems();
        List<String> uiFonts = FontUtils.getRecommendedUIFonts();
        String currentUiFont = config.getUiFontFamily();
        if (currentUiFont != null && !currentUiFont.isBlank() && !uiFonts.contains(currentUiFont) && FontUtils.isFontAvailable(currentUiFont)) {
            uiFonts.add(currentUiFont);
        }
        for (String f : uiFonts) {
            uiFontSelectBtn.addItem(f);
        }
        if (currentUiFont != null && !currentUiFont.isBlank() && uiFonts.contains(currentUiFont)) {
            uiFontSelectBtn.setSelectedItem(currentUiFont);
        } else {
            uiFontSelectBtn.setSelectedItem(FontUtils.DEFAULT_FONT_OPTION);
        }
        uiFontSizeSelectBtn.setSelectedItem(config.getUiFontSize() > 0 ? config.getUiFontSize() : 13);

        compactModeCheckBox.setSelected(config.isCompactMode());
        currentFrameColorHex = config.getFrameBackgroundColor();
        currentFrameTransparency = config.getFrameBackgroundTransparency();
        syncFrameTranslucencyControls();

        // 2. 系统
        restoreSessionsCheckBox.setSelected(config.isRestoreActiveSessions());
        confirmExitCheckBox.setSelected(config.isConfirmExit());
        if (autoCheckUpdateCheckBox != null) {
            autoCheckUpdateCheckBox.setSelected(config.isAutoCheckUpdate());
        }

        // 3. 终端显示
        termFontSelectBtn.removeAllItems();
        List<String> termFonts = FontUtils.getRecommendedTerminalFonts();
        String currentTermFont = config.getTerminalFontFamily();
        if (currentTermFont != null && !currentTermFont.isBlank() && !termFonts.contains(currentTermFont) && FontUtils.isFontAvailable(currentTermFont)) {
            termFonts.add(currentTermFont);
        }
        for (String f : termFonts) {
            termFontSelectBtn.addItem(f);
        }
        if (currentTermFont != null && !currentTermFont.isBlank() && termFonts.contains(currentTermFont)) {
            termFontSelectBtn.setSelectedItem(currentTermFont);
        } else {
            termFontSelectBtn.setSelectedItem(FontUtils.DEFAULT_FONT_OPTION);
        }
        termFontSizeSelectBtn.setSelectedItem(config.getTerminalFontSize());
        if ("UNDERLINE".equalsIgnoreCase(config.getTerminalCursorShape())) {
            cursorShapeSelectBtn.setSelectedIndex(1);
        } else if ("VERTICAL_BAR".equalsIgnoreCase(config.getTerminalCursorShape())) {
            cursorShapeSelectBtn.setSelectedIndex(2);
        } else {
            cursorShapeSelectBtn.setSelectedIndex(0);
        }
        cursorBlinkCheckBox.setSelected(config.isTerminalCursorBlink());
        if (inlineAutocompleteCheckBox != null) {
            inlineAutocompleteCheckBox.setSelected(config.isTerminalInlineAutocomplete());
        }
        if (keywordHighlightCheckBox != null) {
            keywordHighlightCheckBox.setSelected(config.isTerminalKeywordHighlight());
        }
        if (mmapScrollbackCheckBox != null) {
            mmapScrollbackCheckBox.setSelected(config.isTerminalMmapScrollbackEnabled());
        }
        if (aiErrorInterceptCheckBox != null) {
            aiErrorInterceptCheckBox.setSelected(config.isTerminalAiErrorInterceptEnabled());
        }

        // 终端背景壁纸初始化
        String wp = config.getTerminalBackgroundImagePath();
        wallpaperPathField.setText(wp != null ? wp : "");
        String ws = config.getTerminalBackgroundStyle();
        if ("CONTAIN".equalsIgnoreCase(ws)) {
            wallpaperStyleSelectBtn.setSelectedIndex(1);
        } else if ("STRETCH".equalsIgnoreCase(ws)) {
            wallpaperStyleSelectBtn.setSelectedIndex(2);
        } else if ("CENTER".equalsIgnoreCase(ws)) {
            wallpaperStyleSelectBtn.setSelectedIndex(3);
        } else {
            wallpaperStyleSelectBtn.setSelectedIndex(0);
        }
        int opacityPercent = Math.round(config.getTerminalBackgroundOpacity() * 100);
        wallpaperOpacitySlider.setValue(opacityPercent > 0 ? opacityPercent : 25);
        wallpaperOpacityValLabel.setText(wallpaperOpacitySlider.getValue() + "%");
        updateWallpaperPreview(wp);

        // 终端选区效果初始化
        if (selectionModeSelectBtn != null) {
            String selMode = config.getTerminalSelectionMode();
            selectionModeSelectBtn.setSelectedIndex(getIndexBySelectionMode(selMode));
            currentCustomColorHex = config.getTerminalSelectionColor();
            if (currentCustomColorHex == null || currentCustomColorHex.isBlank()) {
                currentCustomColorHex = "#2555A0";
            }
            int opacityVal = Math.round(config.getTerminalSelectionOpacity() * 100);
            if (selectionOpacitySlider != null) {
                selectionOpacitySlider.setValue(opacityVal > 0 ? opacityVal : 65);
            }
            updateSelectionControlsState();
        }

        // 初始化多区域背景壁纸配置状态
        for (AreaType area : AreaType.values()) {
            AreaWallpaperState state = new AreaWallpaperState();
            state.path = config.getAreaBackgroundImagePath(area);
            state.style = config.getAreaBackgroundStyle(area);
            int op = Math.round(config.getAreaBackgroundOpacity(area) * 100);
            state.opacity = op > 0 ? op : 25;
            areaWallpaperStates.put(area, state);
            if (!state.path.isBlank()) {
                updateAreaWallpaperPreview(area, state.path);
            }
        }
        // 初始化区域选择器与界面表单控件 (默认选中资源管理器区域)
        if (areaSelectorBtn != null) {
            areaSelectorBtn.setSelectedIndex(0);
            currentSelectedArea = AreaType.EXPLORER;
            AreaWallpaperState expState = areaWallpaperStates.get(AreaType.EXPLORER);
            if (expState != null) {
                if (areaWpPathField != null) areaWpPathField.setText(expState.path);
                if (areaWpStyleSelectBtn != null) areaWpStyleSelectBtn.setSelectedIndex(getIndexByStyle(expState.style));
                if (areaWpOpacitySlider != null) areaWpOpacitySlider.setValue(expState.opacity);
                if (areaWpOpacityValLabel != null) areaWpOpacityValLabel.setText(expState.opacity + "%");
                if (areaWpPreviewCard != null) areaWpPreviewCard.repaint();
            }
        }
        // 初始化弹框区域选择器与表单控件 (默认选中独立对话框区域)
        if (dialogAreaSelectorBtn != null) {
            dialogAreaSelectorBtn.setSelectedIndex(0);
        }
        currentSelectedDialogArea = AreaType.DIALOG;
        AreaWallpaperState dlgState = areaWallpaperStates.get(AreaType.DIALOG);
        if (dlgState != null) {
            if (dialogWpPathField != null) dialogWpPathField.setText(dlgState.path);
            if (dialogWpStyleSelectBtn != null) dialogWpStyleSelectBtn.setSelectedIndex(getIndexByStyle(dlgState.style));
            if (dialogWpOpacitySlider != null) dialogWpOpacitySlider.setValue(dlgState.opacity);
            if (dialogWpOpacityValLabel != null) dialogWpOpacityValLabel.setText(dlgState.opacity + "%");
            if (dialogWpPreviewCard != null) dialogWpPreviewCard.repaint();
        }

        // 4. 终端连接
        defaultPortField.setText(String.valueOf(config.getDefaultPort()));
        timeoutSelectBtn.setSelectedItem(config.getSshTimeoutSeconds());
        keepAliveSelectBtn.setSelectedItem(config.getSshKeepAliveInterval());

        // 5. Java 环境
        javaHomeField.setText(config.getJavaHome());
        updateJavaValidationStatus(config.getJavaHome());
        loadDetectedJavaEnvironments(config.getJavaHome());

        // 6. 脚本编辑器与剧本策略
        clearAfterSendCheckBox.setSelected(config.isClearAfterSend());
        appendCRCheckBox.setSelected(config.isAppendCR());
        shfmtPathField.setText(config.getCustomShfmtPath());
        updateShfmtValidationStatus(config.getCustomShfmtPath());
        if (playbookPolicySelectBtn != null) {
            boolean isAbort = !"CONTINUE".equalsIgnoreCase(config.getPlaybookFailurePolicy());
            playbookPolicySelectBtn.setSelectedIndex(isAbort ? 0 : 1);
        }

        // 6.1 MCP 服务
        McpConfig mcp = config.getMcp();
        if (mcpEnabledCheckBox != null) {
            mcpEnabledCheckBox.setSelected(mcp.isEnabled());
        }
        if (mcpPortField != null) {
            mcpPortField.setText(String.valueOf(mcp.getPort()));
        }
        if (mcpAuthTokenField != null) {
            mcpAuthTokenField.setText(mcp.getAuthToken());
        }
        if (mcpPolicySelectBtn != null) {
            mcpPolicySelectBtn.setSelectedIndex(getIndexByMcpPolicy(mcp.getSecurityPolicy()));
        }
        if (mcpTimeoutSelectBtn != null) {
            mcpTimeoutSelectBtn.setSelectedItem(mcp.getCommandTimeoutSeconds());
        }
        if (mcpMaxOutputSelectBtn != null) {
            mcpMaxOutputSelectBtn.setSelectedItem(mcp.getMaxOutputChars());
        }
        if (cloudSyncSettingsPanel != null) {
            cloudSyncSettingsPanel.loadFromConfig(config);
        }

        // 默认选中第一项
        selectFirstNode();
    }

    private void selectFirstNode() {
        if (navTree.getRowCount() > 1) {
            navTree.setSelectionRow(1);
        } else if (navTree.getRowCount() > 0) {
            navTree.setSelectionRow(0);
        }
    }

    /**
     * 运行时事件绑定
     */
    private void initEvents() {
        // 树选择事件
        navTree.addTreeSelectionListener(e -> {
            TreePath path = e.getPath();
            if (path == null) return;
            DefaultMutableTreeNode node = (DefaultMutableTreeNode) path.getLastPathComponent();
            if (node == null || !(node.getUserObject() instanceof NavNodeUserObject userObj)) return;

            // 若选中的节点存在子节点（如顶级分类「终端设置」「外观与行为」「运行环境」「编辑器与脚本」等），
            // 遵循 IntelliJ IDEA New UI 交互规范：自动级联选中并展开其第一个有效子配置页面，避免展示空白父级或空落差
            if (!node.isLeaf() && node.getChildCount() > 0) {
                DefaultMutableTreeNode firstChild = (DefaultMutableTreeNode) node.getFirstChild();
                TreePath childPath = new TreePath(firstChild.getPath());
                SwingUtilities.invokeLater(() -> {
                    navTree.setSelectionPath(childPath);
                    navTree.scrollPathToVisible(childPath);
                });
                return;
            }

            // 更新顶部面包屑
            if (userObj.getParentCategory() != null) {
                breadcrumbLabel.setText(userObj.getParentCategory() + "  ›  " + userObj.getTitle());
            } else {
                breadcrumbLabel.setText(userObj.getTitle());
            }

            // 切换右侧卡片
            if (userObj.getCardKey() != null) {
                cardLayout.show(cardsPanel, userObj.getCardKey());
                resetActiveCardScroll();
            }
        });

        // 搜索框实时过滤
        searchField.getDocument().addDocumentListener(new DocumentListener() {
            @Override
            public void insertUpdate(DocumentEvent e) {
                filterNavigationTree(searchField.getText());
            }

            @Override
            public void removeUpdate(DocumentEvent e) {
                filterNavigationTree(searchField.getText());
            }

            @Override
            public void changedUpdate(DocumentEvent e) {
                filterNavigationTree(searchField.getText());
            }
        });

        // JAVA_HOME 实时校验
        javaHomeField.getDocument().addDocumentListener(new DocumentListener() {
            @Override
            public void insertUpdate(DocumentEvent e) {
                onPathChanged();
            }

            @Override
            public void removeUpdate(DocumentEvent e) {
                onPathChanged();
            }

            @Override
            public void changedUpdate(DocumentEvent e) {
                onPathChanged();
            }

            private void onPathChanged() {
                updateJavaValidationStatus(javaHomeField.getText());
            }
        });

        // 浏览按钮
        browseBtn.addActionListener(e -> {
            JFileChooser chooser = new JFileChooser();
            chooser.setDialogTitle(I18nUtils.getString(I18nKeys.SETTINGS_JAVA_CHOOSE_DIR_TITLE));
            chooser.setFileSelectionMode(JFileChooser.DIRECTORIES_ONLY);
            String curr = javaHomeField.getText().trim();
            if (!curr.isEmpty() && new File(curr).exists()) {
                chooser.setCurrentDirectory(new File(curr));
            }
            int ret = chooser.showOpenDialog(this);
            if (ret == JFileChooser.APPROVE_OPTION) {
                File selected = chooser.getSelectedFile();
                if (selected != null) {
                    javaHomeField.setText(selected.getAbsolutePath());
                }
            }
        });

        // 自动检测刷新按钮
        refreshBtn.addActionListener(e -> loadDetectedJavaEnvironments(javaHomeField.getText()));

        // Java 下拉框选择事件
        detectedJavaSelectBtn.addActionListener(e -> {
            JavaEnvItem selected = detectedJavaSelectBtn.getSelectedItem();
            if (selected != null && selected.getInfo() != null) {
                javaHomeField.setText(selected.getInfo().getHomePath());
            }
        });

        // shfmt 路径输入监听
        shfmtPathField.getDocument().addDocumentListener(new DocumentListener() {
            @Override
            public void insertUpdate(DocumentEvent e) {
                updateShfmtValidationStatus(shfmtPathField.getText());
            }

            @Override
            public void removeUpdate(DocumentEvent e) {
                updateShfmtValidationStatus(shfmtPathField.getText());
            }

            @Override
            public void changedUpdate(DocumentEvent e) {
                updateShfmtValidationStatus(shfmtPathField.getText());
            }
        });

        // shfmt 浏览文件按钮
        shfmtBrowseBtn.addActionListener(e -> {
            JFileChooser chooser = new JFileChooser();
            chooser.setDialogTitle(I18nUtils.getString(I18nKeys.SETTINGS_SHFMT_CHOOSER_TITLE));
            chooser.setFileSelectionMode(JFileChooser.FILES_ONLY);
            String curr = shfmtPathField.getText().trim();
            if (!curr.isEmpty() && new File(curr).exists()) {
                chooser.setCurrentDirectory(new File(curr).getParentFile());
            }
            int ret = chooser.showOpenDialog(this);
            if (ret == JFileChooser.APPROVE_OPTION) {
                File selected = chooser.getSelectedFile();
                if (selected != null) {
                    shfmtPathField.setText(selected.getAbsolutePath());
                }
            }
        });

        // shfmt 自动检测按钮
        shfmtDetectBtn.addActionListener(e -> {
            String sys = com.jgl.bovinishell.utils.ShellCodeFormatter.detectSystemShfmt();
            if (sys != null) {
                shfmtPathField.setText(sys);
                ToastUtils.showToast(this, I18nUtils.getString(I18nKeys.SETTINGS_SHFMT_TOAST_DETECTED));
            } else {
                updateShfmtValidationStatus(shfmtPathField.getText());
                ToastUtils.showToast(this, I18nUtils.getString(I18nKeys.SETTINGS_SHFMT_TOAST_NOT_FOUND));
            }
        });

        // MCP 令牌重新生成与客户端配置复制按钮
        if (mcpRegenTokenBtn != null) {
            mcpRegenTokenBtn.addActionListener(e -> {
                mcpAuthTokenField.setText(McpConfig.generateRandomToken());
                ToastUtils.showToast(this, I18nUtils.getString(I18nKeys.MCP_TOKEN_REGENERATED_TOAST));
            });
        }
        if (mcpCopyConfigBtn != null) {
            mcpCopyConfigBtn.addActionListener(e -> {
                int portVal = AppConstants.DEFAULT_MCP_PORT;
                try {
                    int p = Integer.parseInt(mcpPortField.getText().trim());
                    if (p > 0 && p <= 65535) {
                        portVal = p;
                    }
                } catch (Exception ignored) {
                }
                String json = EmbeddedMcpHttpServer.buildClientConfigJson(portVal, mcpAuthTokenField.getText().trim());
                try {
                    Toolkit.getDefaultToolkit().getSystemClipboard().setContents(new StringSelection(json), null);
                    ToastUtils.showToast(this, I18nUtils.getString(I18nKeys.MCP_COPY_CONFIG_SUCCESS));
                } catch (Throwable ignored) {
                }
            });
        }

        // 恢复默认按钮
        restoreDefaultsBtn.addActionListener(e -> restoreDefaults());

        // 底部动作按钮
        cancelBtn.addActionListener(e -> dispose());

        applyBtn.addActionListener(e -> {
            boolean langChanged = saveSettings();
            if (langChanged) {
                promptRestart();
            } else {
                ToastUtils.showToast(this, I18nUtils.getString(I18nKeys.SETTINGS_TOAST_APPLIED));
            }
        });

        okBtn.addActionListener(e -> {
            boolean langChanged = saveSettings();
            if (langChanged) {
                promptRestart();
            }
            dispose();
        });
    }

    /**
     * 实时过滤导航树
     */
    private void filterNavigationTree(String query) {
        rootNode.removeAllChildren();
        DefaultMutableTreeNode fullRoot = new DefaultMutableTreeNode("Root");
        buildNavigationNodes(fullRoot);

        if (query == null || query.isBlank()) {
            for (int i = 0; i < fullRoot.getChildCount(); i++) {
                rootNode.add((DefaultMutableTreeNode) fullRoot.getChildAt(i));
            }
        } else {
            for (int i = 0; i < fullRoot.getChildCount(); i++) {
                DefaultMutableTreeNode catNode = (DefaultMutableTreeNode) fullRoot.getChildAt(i);
                DefaultMutableTreeNode matchedCat = filterNode(catNode, query.trim());
                if (matchedCat != null) {
                    rootNode.add(matchedCat);
                }
            }
        }
        treeModel.reload();
        expandAllNodes(navTree);
        selectFirstNode();
    }

    private DefaultMutableTreeNode filterNode(DefaultMutableTreeNode node, String query) {
        if (node.getUserObject() instanceof NavNodeUserObject obj) {
            DefaultMutableTreeNode copy = new DefaultMutableTreeNode(obj);
            boolean matchedSelf = obj.matches(query);
            boolean hasMatchedChild = false;

            for (int i = 0; i < node.getChildCount(); i++) {
                DefaultMutableTreeNode child = (DefaultMutableTreeNode) node.getChildAt(i);
                DefaultMutableTreeNode matchedChild = filterNode(child, query);
                if (matchedChild != null) {
                    copy.add(matchedChild);
                    hasMatchedChild = true;
                }
            }

            if (matchedSelf || hasMatchedChild) {
                return copy;
            }
        }
        return null;
    }

    private void loadDetectedJavaEnvironments(String currentSelection) {
        detectedJavaSelectBtn.removeAllItems();
        detectedJavaSelectBtn.addItem(new JavaEnvItem(I18nUtils.getString(I18nKeys.SETTINGS_JAVA_QUICK_SELECT_PROMPT), null));

        // [P0-UI-03] 异步探测系统 JDK 环境（避免在 EDT 上阻塞调用系统探测与 java -version 子进程）
        CompletableFuture.supplyAsync(JavaEnvUtils::detectAllJavaEnvironments, AppExecutors.virtualExecutor())
                .thenAccept(envs -> SwingUtilities.invokeLater(() -> {
                    if (envs.isEmpty()) {
                        detectedJavaSelectBtn.addItem(new JavaEnvItem(I18nUtils.getString(I18nKeys.SETTINGS_JAVA_NOT_FOUND), null));
                        return;
                    }
                    JavaEnvItem matchedItem = null;
                    for (JavaEnvUtils.JavaEnvInfo env : envs) {
                        JavaEnvItem item = new JavaEnvItem(env.getDisplayText(), env);
                        detectedJavaSelectBtn.addItem(item);
                        if (currentSelection != null && !currentSelection.isBlank()
                                && env.getHomePath().equalsIgnoreCase(currentSelection.trim())) {
                            matchedItem = item;
                        }
                    }
                    if (matchedItem != null) {
                        detectedJavaSelectBtn.setSelectedItem(matchedItem);
                    }
                }));
    }

    private void updateJavaValidationStatus(String path) {
        if (path == null || path.trim().isEmpty()) {
            javaStatusLabel.setIcon(AppIcons.NOTICE_ACTIVE.get(AppIcons.SIZE_SMALL));
            javaStatusLabel.setText("<html><font color='#6c757d'>"
                    + I18nUtils.getString(I18nKeys.SETTINGS_JAVA_EMPTY_HINT) + "</font></html>");
            return;
        }

        // [P0-UI-03] 异步校验 Java 环境（避免在 EDT 文本输入监听中同步执行子进程）
        CompletableFuture.supplyAsync(() -> JavaEnvUtils.inspectJavaHome(path), AppExecutors.virtualExecutor())
                .thenAccept(info -> SwingUtilities.invokeLater(() -> {
                    if (info.isValid()) {
                        javaStatusLabel.setIcon(AppIcons.APP.get(AppIcons.SIZE_SMALL));
                        javaStatusLabel.setText("<html><font color='#28a745'>" + info.getStatusMessage() + "</font></html>");
                    } else {
                        javaStatusLabel.setIcon(AppIcons.CLOSE_ROUNDED.get(AppIcons.SIZE_SMALL));
                        javaStatusLabel.setText("<html><font color='#dc3545'>" + info.getStatusMessage() + "</font></html>");
                    }
                }));
    }

    private void updateShfmtValidationStatus(String path) {
        if (path != null && !path.trim().isEmpty()) {
            File customFile = new File(path.trim());
            if (customFile.exists() && customFile.canExecute()) {
                shfmtStatusLabel.setIcon(AppIcons.APP.get(AppIcons.SIZE_SMALL));
                shfmtStatusLabel.setText("<html><font color='#28a745'>✓ " + I18nUtils.getString(I18nKeys.SETTINGS_SHFMT_CUSTOM_AVAILABLE) + " (" + customFile.getAbsolutePath() + ")</font></html>");
                return;
            } else {
                shfmtStatusLabel.setIcon(AppIcons.CLOSE_ROUNDED.get(AppIcons.SIZE_SMALL));
                shfmtStatusLabel.setText("<html><font color='#dc3545'>✗ " + I18nUtils.getString(I18nKeys.SETTINGS_SHFMT_CUSTOM_UNAVAILABLE) + "</font></html>");
                return;
            }
        }

        // [P0-UI-03] 异步探测系统 shfmt（避免在 EDT 上同步调用 which shfmt / where shfmt 子进程）
        CompletableFuture.supplyAsync(com.jgl.bovinishell.utils.ShellCodeFormatter::detectSystemShfmt, AppExecutors.virtualExecutor())
                .thenAccept(sysPath -> SwingUtilities.invokeLater(() -> {
                    if (sysPath != null) {
                        shfmtStatusLabel.setIcon(AppIcons.APP.get(AppIcons.SIZE_SMALL));
                        shfmtStatusLabel.setText("<html><font color='#28a745'>✓ " + I18nUtils.getString(I18nKeys.SETTINGS_SHFMT_SYSTEM_DETECTED) + " (" + sysPath + ")</font></html>");
                    } else {
                        shfmtStatusLabel.setIcon(AppIcons.NOTICE_ACTIVE.get(AppIcons.SIZE_SMALL));
                        shfmtStatusLabel.setText("<html><font color='#6c757d'>" + I18nUtils.getString(I18nKeys.SETTINGS_SHFMT_FALLBACK_BUILTIN) + "</font></html>");
                    }
                }));
    }

    private void restoreDefaults() {
        int confirm = JOptionPane.showConfirmDialog(this,
                I18nUtils.getString(I18nKeys.SETTINGS_CONFIRM_RESTORE_MSG),
                I18nUtils.getString(I18nKeys.SETTINGS_BTN_RESTORE),
                JOptionPane.YES_NO_OPTION,
                JOptionPane.QUESTION_MESSAGE);
        if (confirm != JOptionPane.YES_OPTION) {
            return;
        }

        themeSelectBtn.setSelectedIndex(0);
        langSelectBtn.setSelectedIndex(0);
        uiFontSelectBtn.setSelectedItem(FontUtils.DEFAULT_FONT_OPTION);
        uiFontSizeSelectBtn.setSelectedItem(13);
        compactModeCheckBox.setSelected(false);
        currentFrameColorHex = "";
        currentFrameTransparency = 100;
        syncFrameTranslucencyControls();
        restoreSessionsCheckBox.setSelected(true);
        confirmExitCheckBox.setSelected(true);
        if (autoCheckUpdateCheckBox != null) {
            autoCheckUpdateCheckBox.setSelected(true);
        }
        termFontSelectBtn.setSelectedItem(FontUtils.DEFAULT_FONT_OPTION);
        termFontSizeSelectBtn.setSelectedItem(13);
        cursorShapeSelectBtn.setSelectedIndex(0);
        cursorBlinkCheckBox.setSelected(true);
        if (inlineAutocompleteCheckBox != null) {
            inlineAutocompleteCheckBox.setSelected(true);
        }
        if (keywordHighlightCheckBox != null) {
            keywordHighlightCheckBox.setSelected(true);
        }
        if (mmapScrollbackCheckBox != null) {
            mmapScrollbackCheckBox.setSelected(true);
        }
        if (aiErrorInterceptCheckBox != null) {
            aiErrorInterceptCheckBox.setSelected(true);
        }
        wallpaperPathField.setText("");
        wallpaperStyleSelectBtn.setSelectedIndex(0);
        wallpaperOpacitySlider.setValue(25);
        wallpaperOpacityValLabel.setText("25%");
        updateWallpaperPreview("");

        // 重置终端选区效果为智能自适应默认
        if (selectionModeSelectBtn != null) selectionModeSelectBtn.setSelectedIndex(0);
        currentCustomColorHex = "#2555A0";
        if (selectionOpacitySlider != null) selectionOpacitySlider.setValue(65);
        updateSelectionControlsState();

        // 清空多区域背景壁纸
        for (AreaType area : AreaType.values()) {
            AreaWallpaperState state = new AreaWallpaperState();
            state.path = "";
            state.style = "COVER";
            state.opacity = 25;
            areaWallpaperStates.put(area, state);
        }
        if (areaWpPathField != null) areaWpPathField.setText("");
        if (areaWpStyleSelectBtn != null) areaWpStyleSelectBtn.setSelectedIndex(0);
        if (areaWpOpacitySlider != null) areaWpOpacitySlider.setValue(25);
        if (areaWpOpacityValLabel != null) areaWpOpacityValLabel.setText("25%");
        if (areaWpPreviewCard != null) areaWpPreviewCard.repaint();
        if (dialogWpPathField != null) dialogWpPathField.setText("");
        if (dialogWpStyleSelectBtn != null) dialogWpStyleSelectBtn.setSelectedIndex(0);
        if (dialogWpOpacitySlider != null) dialogWpOpacitySlider.setValue(25);
        if (dialogWpOpacityValLabel != null) dialogWpOpacityValLabel.setText("25%");
        if (dialogWpPreviewCard != null) dialogWpPreviewCard.repaint();
        timeoutSelectBtn.setSelectedItem(15);
        keepAliveSelectBtn.setSelectedItem(30);
        javaHomeField.setText("");
        clearAfterSendCheckBox.setSelected(false);
        appendCRCheckBox.setSelected(true);
        shfmtPathField.setText("");
        updateShfmtValidationStatus("");
        if (playbookPolicySelectBtn != null) {
            playbookPolicySelectBtn.setSelectedIndex(0);
        }
        if (mcpEnabledCheckBox != null) mcpEnabledCheckBox.setSelected(true);
        if (mcpPortField != null) mcpPortField.setText(String.valueOf(AppConstants.DEFAULT_MCP_PORT));
        if (mcpPolicySelectBtn != null) mcpPolicySelectBtn.setSelectedIndex(1);
        if (mcpTimeoutSelectBtn != null) mcpTimeoutSelectBtn.setSelectedItem(AppConstants.DEFAULT_MCP_TIMEOUT_SECONDS);
        if (mcpMaxOutputSelectBtn != null) mcpMaxOutputSelectBtn.setSelectedItem(AppConstants.DEFAULT_MCP_MAX_OUTPUT_CHARS);
        if (cloudSyncSettingsPanel != null) cloudSyncSettingsPanel.resetDefaults();

        ToastUtils.showToast(this, I18nUtils.getString(I18nKeys.SETTINGS_TOAST_RESTORED));
    }

    private boolean saveSettings() {
        AppConfig config = AppConfigManager.loadConfig();

        // 外观
        boolean dark = themeSelectBtn.getSelectedIndex() == 0;
        String oldTheme = config.getTheme();
        String newTheme = dark ? AppConstants.THEME_DARK : AppConstants.THEME_LIGHT;
        config.setTheme(newTheme);

        boolean en = langSelectBtn.getSelectedIndex() == 1;
        String oldLang = config.getLanguage();
        String newLang = en ? AppConstants.LANG_EN_US : AppConstants.LANG_ZH_CN;
        boolean langChanged = !newLang.equalsIgnoreCase(oldLang);
        config.setLanguage(newLang);

        String selectedUiFont = uiFontSelectBtn.getSelectedItem();
        config.setUiFontFamily(selectedUiFont != null && !FontUtils.DEFAULT_FONT_OPTION.equals(selectedUiFont) ? selectedUiFont : "");
        Integer uiSize = uiFontSizeSelectBtn.getSelectedItem();
        config.setUiFontSize(uiSize != null ? uiSize : 13);
        config.setCompactMode(compactModeCheckBox.isSelected());
        config.setFrameBackgroundColor(currentFrameColorHex);
        config.setFrameBackgroundTransparency(currentFrameTransparency);

        // 系统
        config.setRestoreActiveSessions(restoreSessionsCheckBox.isSelected());
        config.setConfirmExit(confirmExitCheckBox.isSelected());
        if (autoCheckUpdateCheckBox != null) {
            config.setAutoCheckUpdate(autoCheckUpdateCheckBox.isSelected());
        }

        // 终端
        String selectedTermFont = termFontSelectBtn.getSelectedItem();
        config.setTerminalFontFamily(selectedTermFont != null && !FontUtils.DEFAULT_FONT_OPTION.equals(selectedTermFont) ? selectedTermFont : "");
        Integer fontSize = termFontSizeSelectBtn.getSelectedItem();
        config.setTerminalFontSize(fontSize != null ? fontSize : 13);
        int cursorIdx = cursorShapeSelectBtn.getSelectedIndex();
        config.setTerminalCursorShape(cursorIdx == 1 ? "UNDERLINE" : (cursorIdx == 2 ? "VERTICAL_BAR" : "BLOCK"));
        config.setTerminalCursorBlink(cursorBlinkCheckBox.isSelected());
        if (inlineAutocompleteCheckBox != null) {
            config.setTerminalInlineAutocomplete(inlineAutocompleteCheckBox.isSelected());
        }
        if (keywordHighlightCheckBox != null) {
            config.setTerminalKeywordHighlight(keywordHighlightCheckBox.isSelected());
        }
        if (mmapScrollbackCheckBox != null) {
            config.setTerminalMmapScrollbackEnabled(mmapScrollbackCheckBox.isSelected());
        }
        if (aiErrorInterceptCheckBox != null) {
            config.setTerminalAiErrorInterceptEnabled(aiErrorInterceptCheckBox.isSelected());
        }

        // 保存当前正在编辑的主体区域壁纸表单状态
        if (currentSelectedArea != null) {
            AreaWallpaperState curState = areaWallpaperStates.computeIfAbsent(currentSelectedArea, k -> new AreaWallpaperState());
            if (areaWpPathField != null) curState.path = areaWpPathField.getText().trim();
            if (areaWpStyleSelectBtn != null) curState.style = getStyleByIndex(areaWpStyleSelectBtn.getSelectedIndex());
            if (areaWpOpacitySlider != null) curState.opacity = areaWpOpacitySlider.getValue();
        }
        // 保存当前正在编辑的弹框区域壁纸表单状态
        if (currentSelectedDialogArea != null) {
            AreaWallpaperState dlgState = areaWallpaperStates.computeIfAbsent(currentSelectedDialogArea, k -> new AreaWallpaperState());
            if (dialogWpPathField != null) dlgState.path = dialogWpPathField.getText().trim();
            if (dialogWpStyleSelectBtn != null) dlgState.style = getStyleByIndex(dialogWpStyleSelectBtn.getSelectedIndex());
            if (dialogWpOpacitySlider != null) dlgState.opacity = dialogWpOpacitySlider.getValue();
        }

        // 保存多区域背景壁纸配置 (资源管理器、系统信息/通知、SFTP/命令编辑器、终端)
        for (AreaType area : AreaType.values()) {
            AreaWallpaperState state = areaWallpaperStates.get(area);
            if (state != null) {
                config.setAreaBackgroundImagePath(area, state.path != null ? state.path.trim() : "");
                config.setAreaBackgroundStyle(area, state.style != null ? state.style : "COVER");
                config.setAreaBackgroundOpacity(area, state.opacity / 100.0f);
            }
        }

        // 保持终端专属字段向后完全兼容
        AreaWallpaperState termState = areaWallpaperStates.get(AreaType.TERMINAL);
        if (termState != null) {
            config.setTerminalBackgroundImagePath(termState.path != null ? termState.path.trim() : "");
            config.setTerminalBackgroundStyle(termState.style != null ? termState.style : "COVER");
            config.setTerminalBackgroundOpacity(termState.opacity / 100.0f);
        } else if (wallpaperPathField != null) {
            config.setTerminalBackgroundImagePath(wallpaperPathField.getText().trim());
            int styleIdx = wallpaperStyleSelectBtn.getSelectedIndex();
            String styleStr = styleIdx == 1 ? "CONTAIN" : (styleIdx == 2 ? "STRETCH" : (styleIdx == 3 ? "CENTER" : "COVER"));
            config.setTerminalBackgroundStyle(styleStr);
            config.setTerminalBackgroundOpacity(wallpaperOpacitySlider.getValue() / 100.0f);
        }

        // 保存终端选区样式策略与自定义参数
        if (selectionModeSelectBtn != null) {
            int selIdx = selectionModeSelectBtn.getSelectedIndex();
            config.setTerminalSelectionMode(getSelectionModeByIndex(selIdx));
        }
        config.setTerminalSelectionColor(currentCustomColorHex);
        if (selectionOpacitySlider != null) {
            config.setTerminalSelectionOpacity(selectionOpacitySlider.getValue() / 100.0f);
        }

        // 连接
        try {
            int p = Integer.parseInt(defaultPortField.getText().trim());
            if (p > 0 && p <= 65535) {
                config.setDefaultPort(p);
            }
        } catch (Exception ignored) {
        }
        Integer timeout = timeoutSelectBtn.getSelectedItem();
        config.setSshTimeoutSeconds(timeout != null ? timeout : 15);
        Integer keepAlive = keepAliveSelectBtn.getSelectedItem();
        config.setSshKeepAliveInterval(keepAlive != null ? keepAlive : 30);

        // Java 路径
        String customJava = javaHomeField.getText().trim();
        config.setJavaHome(customJava);

        // 脚本与运维剧本
        config.setClearAfterSend(clearAfterSendCheckBox.isSelected());
        config.setAppendCR(appendCRCheckBox.isSelected());
        config.setCustomShfmtPath(shfmtPathField.getText().trim());
        if (playbookPolicySelectBtn != null) {
            config.setPlaybookFailurePolicy(playbookPolicySelectBtn.getSelectedIndex() == 0 ? "ABORT" : "CONTINUE");
        }

        // MCP 服务配置
        McpConfig mcp = config.getMcp();
        if (mcpEnabledCheckBox != null) {
            mcp.setEnabled(mcpEnabledCheckBox.isSelected());
        }
        if (mcpPortField != null) {
            try {
                int mcpPort = Integer.parseInt(mcpPortField.getText().trim());
                if (mcpPort > 0 && mcpPort <= 65535) {
                    mcp.setPort(mcpPort);
                }
            } catch (Exception ignored) {
            }
        }
        if (mcpAuthTokenField != null && !mcpAuthTokenField.getText().isBlank()) {
            mcp.setAuthToken(mcpAuthTokenField.getText().trim());
        }
        if (mcpPolicySelectBtn != null) {
            mcp.setSecurityPolicy(getMcpPolicyByIndex(mcpPolicySelectBtn.getSelectedIndex()));
        }
        if (mcpTimeoutSelectBtn != null && mcpTimeoutSelectBtn.getSelectedItem() != null) {
            mcp.setCommandTimeoutSeconds(mcpTimeoutSelectBtn.getSelectedItem());
        }
        if (mcpMaxOutputSelectBtn != null && mcpMaxOutputSelectBtn.getSelectedItem() != null) {
            mcp.setMaxOutputChars(mcpMaxOutputSelectBtn.getSelectedItem());
        }
        if (cloudSyncSettingsPanel != null) {
            cloudSyncSettingsPanel.applyToConfig(config);
        }

        AppConfigManager.saveConfig(config);

        // 实时同步嵌入式 MCP Server 启停状态与监听端口
        try {
            EmbeddedMcpHttpServer mcpServer = AppContext.getService(EmbeddedMcpHttpServer.class);
            if (mcpServer != null) {
                mcpServer.syncWithConfig(mcp);
            }
        } catch (Throwable ignored) {
        }

        // 重新加载全局字体缓存（使新开会话即时生效）
        FontUtils.reloadFonts();

        // 派发全局配置更新事件（供主窗口、工具栏、脚本编辑器即时响应紧凑排版与发送选项等）
        EventBusManager.post(new AppConfigChangedEvent(config));

        // 若语言发生变更，更新运行时 Locale 与 I18nUtils 缓存
        if (langChanged) {
            Locale targetLocale = en ? Locale.of("en", "US") : Locale.of("zh", "CN");
            I18nUtils.setLocale(targetLocale);
        }

        // 若主题发生变更，触发全局即时热重载
        if (!newTheme.equalsIgnoreCase(oldTheme)) {
            try {
                ThemeUtils.switchThemeGlobal(newTheme);
            } catch (Exception ex) {
                log.error("Failed to switch theme globally", ex);
            }
        }

        return langChanged;
    }

    private void promptRestart() {
        Object[] options = new Object[]{
                I18nUtils.getString(I18nKeys.SETTINGS_RESTART_NOW),
                I18nUtils.getString(I18nKeys.SETTINGS_RESTART_LATER)
        };
        int choice = JOptionPane.showOptionDialog(
                this,
                I18nUtils.getString(I18nKeys.SETTINGS_RESTART_MSG),
                I18nUtils.getString(I18nKeys.SETTINGS_RESTART_TITLE),
                JOptionPane.YES_NO_OPTION,
                JOptionPane.QUESTION_MESSAGE,
                null,
                options,
                options[0]
        );
        if (choice == JOptionPane.YES_OPTION) {
            AppLifecycleManager.restartApplication();
        } else {
            ToastUtils.showToast(this, I18nUtils.getString(I18nKeys.SETTINGS_TOAST_APPLIED));
        }
    }

    public static void showDialog(Window owner) {
        SettingsDialog dialog = new SettingsDialog(owner);
        dialog.setVisible(true);
    }

    /**
     * 打开系统设置窗口并自动定位切换到指定卡片页面。
     *
     * @param owner          父级窗口
     * @param initialCardKey 初始激活的卡片键名（如 {@link #CARD_CLOUD_SYNC}）
     */
    public static void showDialog(Window owner, String initialCardKey) {
        SettingsDialog dialog = new SettingsDialog(owner);
        if (initialCardKey != null && !initialCardKey.isBlank()) {
            dialog.selectCard(initialCardKey);
        }
        dialog.setVisible(true);
    }

    /**
     * 在左侧分类导航树中查找并选中指定卡片对应的节点。
     *
     * @param cardKey 卡片键名
     */
    public void selectCard(String cardKey) {
        if (cardKey == null || rootNode == null || navTree == null) {
            return;
        }
        Enumeration<?> en = rootNode.depthFirstEnumeration();
        while (en.hasMoreElements()) {
            Object next = en.nextElement();
            if (next instanceof DefaultMutableTreeNode node
                    && node.getUserObject() instanceof NavNodeUserObject uo
                    && cardKey.equals(uo.getCardKey())) {
                TreePath path = new TreePath(node.getPath());
                navTree.setSelectionPath(path);
                navTree.scrollPathToVisible(path);
                resetActiveCardScroll();
                return;
            }
        }
    }

    private void resetActiveCardScroll() {
        if (cardsPanel == null) return;
        for (Component comp : cardsPanel.getComponents()) {
            if (comp.isVisible() && comp instanceof JScrollPane sp) {
                JViewport vp = sp.getViewport();
                if (vp != null) {
                    vp.setViewPosition(new Point(0, 0));
                }
            }
        }
    }

    public CloudSyncSettingsPanel getCloudSyncSettingsPanel() {
        return cloudSyncSettingsPanel;
    }

    // ==================== UI Component Getters (供测试与外部访问) ====================

    public JPanel getTitleBarPanel() {
        return titleBarPanel;
    }

    public JLabel getTitleLabel() {
        return titleLabel;
    }

    public JPanel getLeftSidebarPanel() {
        return leftSidebarPanel;
    }

    public JTextField getSearchField() {
        return searchField;
    }

    public JTree getNavTree() {
        return navTree;
    }

    public JPanel getCardsPanel() {
        return cardsPanel;
    }

    public JLabel getBreadcrumbLabel() {
        return breadcrumbLabel;
    }

    public DropdownSelectButton<String> getSelectionModeSelectBtn() {
        return selectionModeSelectBtn;
    }

    public JButton getSelectionColorBtn() {
        return selectionColorBtn;
    }

    public JSlider getSelectionOpacitySlider() {
        return selectionOpacitySlider;
    }

    public JPanel getSelectionPreviewCard() {
        return selectionPreviewCard;
    }

    public String getCurrentCustomColorHex() {
        return currentCustomColorHex;
    }

    public JCheckBox getAutoCheckUpdateCheckBox() {
        return autoCheckUpdateCheckBox;
    }

    public JButton getCheckUpdateBtn() {
        return checkUpdateBtn;
    }

    public JButton getDownloadUpdateBtn() {
        return downloadUpdateBtn;
    }

    public JButton getApplyUpdateBtn() {
        return applyUpdateBtn;
    }

    public JLabel getUpdateStatusLabel() {
        return updateStatusLabel;
    }

    public JCheckBox getMcpEnabledCheckBox() {
        return mcpEnabledCheckBox;
    }

    public JTextField getMcpPortField() {
        return mcpPortField;
    }

    public JTextField getMcpAuthTokenField() {
        return mcpAuthTokenField;
    }

    public DropdownSelectButton<String> getMcpPolicySelectBtn() {
        return mcpPolicySelectBtn;
    }

    public JButton getMcpCopyConfigBtn() {
        return mcpCopyConfigBtn;
    }

    public JSlider getFrameTransparencySlider() {
        return frameTransparencySlider;
    }

    public JButton getFrameColorBtn() {
        return frameColorBtn;
    }

    public JSpinner getFrameRedSpinner() {
        return frameRedSpinner;
    }

    public JSpinner getFrameGreenSpinner() {
        return frameGreenSpinner;
    }

    public JSpinner getFrameBlueSpinner() {
        return frameBlueSpinner;
    }

    public JButton getFrameResetDefaultBtn() {
        return frameResetDefaultBtn;
    }

    public String getCurrentFrameColorHex() {
        return currentFrameColorHex;
    }
}
