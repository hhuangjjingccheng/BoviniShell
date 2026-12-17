package com.jgl.bovinishell.ui.dialog;

import com.formdev.flatlaf.FlatClientProperties;
import com.google.gson.Gson;
import com.jgl.bovinishell.config.AppConfig;
import com.jgl.bovinishell.config.AppConstants;
import com.jgl.bovinishell.config.AppIcons;
import com.jgl.bovinishell.config.CloudSyncConfig;
import com.jgl.bovinishell.config.I18nKeys;
import com.jgl.bovinishell.config.McpConfig;
import com.jgl.bovinishell.config.TerminalConfig;
import com.jgl.bovinishell.mcp.server.EmbeddedMcpHttpServer;
import com.jgl.bovinishell.repository.ConfigRepository;
import com.jgl.bovinishell.ssh.SshClientManager;
import com.jgl.bovinishell.ui.terminal.TerminalSelectionColorResolver;
import com.jgl.bovinishell.core.AppExecutors;
import com.jgl.bovinishell.core.AppLifecycleManager;
import com.jgl.bovinishell.core.EventBusManager;
import com.jgl.bovinishell.core.event.AppConfigChangedEvent;
import com.jgl.bovinishell.ui.AreaWallpaperRenderer;
import com.jgl.bovinishell.ui.ThemeRefreshable;
import com.jgl.bovinishell.ui.components.AlignedSliderUI;
import com.jgl.bovinishell.ui.components.DropdownSelectButton;
import com.jgl.bovinishell.ui.components.ImageHoverPreviewSupport;
import com.jgl.bovinishell.ui.components.TitledSeparator;
import com.jgl.bovinishell.ui.sync.CloudSyncSettingsPanel;
import com.jgl.bovinishell.ui.dialog.settings.KeymapSettingsPanel;
import com.jgl.bovinishell.ui.dialog.settings.AboutSettingsPanel;
import com.jgl.bovinishell.ui.dialog.settings.IconColorSettingsSection;
import com.jgl.bovinishell.ui.dialog.settings.ImportExportSettingsPanel;
import com.jgl.bovinishell.ui.dialog.settings.JavaRuntimeSettingsPanel;
import com.jgl.bovinishell.ui.dialog.settings.McpSettingsPanel;
import com.jgl.bovinishell.ui.dialog.settings.ScriptEditorSettingsPanel;
import com.jgl.bovinishell.ui.dialog.settings.SystemGeneralSettingsPanel;
import com.jgl.bovinishell.ui.dialog.settings.TerminalConnectionSettingsPanel;
import com.jgl.bovinishell.ui.dialog.settings.ThemePackageImporter;
import com.jgl.bovinishell.utils.FontUtils;
import com.jgl.bovinishell.utils.I18nUtils;
import com.jgl.bovinishell.utils.IconUtils;
import com.jgl.bovinishell.utils.JavaEnvUtils;
import com.jgl.bovinishell.utils.MacWindowUtils;
import com.jgl.bovinishell.utils.ScrollBarUtils;
import com.jgl.bovinishell.utils.ThemeUtils;
import com.jgl.bovinishell.utils.ToastUtils;
import com.jgl.bovinishell.utils.WindowUtils;
import com.jgl.bovinishell.core.AppContext;
import com.jgl.bovinishell.model.AreaType;
import com.jgl.bovinishell.updater.ReleaseInfo;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import com.jgl.bovinishell.utils.ImageDecodeUtils;
import javax.swing.*;
import java.awt.geom.RoundRectangle2D;
import java.awt.image.BufferedImage;
import java.util.EnumMap;
import java.util.Map;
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
import java.beans.Beans;
import java.io.File;
import java.util.ArrayList;
import java.util.Enumeration;
import java.util.List;
import com.jgl.bovinishell.ui.components.FileChooserScrollSupport;
import java.awt.GraphicsEnvironment;
import java.awt.event.WindowAdapter;
import java.awt.event.WindowEvent;
import java.util.Objects;
import java.util.function.Function;
import javax.swing.event.ChangeListener;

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
public class SettingsDialog extends JDialog implements ThemeRefreshable {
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
    private JPanel rightContentPanel;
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

    // 1.2 全局统一选中高亮组件与状态（支持 0~100% 透明度与 RGB 实时微调）
    private String currentGlobalSelectionColorHex = "#2F64CA";
    private int currentGlobalSelectionOpacity = 100;
    private boolean suppressGlobalSelectionSync = false;
    private JSlider globalSelectionOpacitySlider;
    private JButton globalSelectionColorBtn;
    private JLabel globalSelectionColorHexLabel;
    private JSpinner globalSelectionRSpinner;
    private JSpinner globalSelectionGSpinner;
    private JSpinner globalSelectionBSpinner;
    private JPanel globalSelectionPreviewCard;
    private IconColorSettingsSection iconColorSettingsSection;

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
    private JButton topImportThemeBtn;
    private static File lastThemePackageDirectory;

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
    private SystemGeneralSettingsPanel systemGeneralSettingsPanel;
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
    private DropdownSelectButton<Integer> mmapScrollbackSizeSelectBtn;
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
    private boolean isUpdatingSelectionPreset = false;

    // 4. 终端连接组件
    private TerminalConnectionSettingsPanel terminalConnectionSettingsPanel;
    private JTextField defaultPortField;
    private DropdownSelectButton<Integer> timeoutSelectBtn;
    private DropdownSelectButton<Integer> keepAliveSelectBtn;

    // 5. Java 环境组件
    private JavaRuntimeSettingsPanel javaRuntimeSettingsPanel;
    private JTextField javaHomeField;
    private DropdownSelectButton<JavaRuntimeSettingsPanel.JavaEnvItem> detectedJavaSelectBtn;
    private JButton refreshBtn;
    private JButton browseBtn;
    private JLabel javaStatusLabel;
    private JLabel jvmVersionLabel;
    private JLabel jvmPathLabel;

    // 6. 脚本编辑器组件
    private ScriptEditorSettingsPanel scriptEditorSettingsPanel;
    private JCheckBox clearAfterSendCheckBox;
    private JCheckBox appendCRCheckBox;
    private JTextField shfmtPathField;
    private JButton shfmtBrowseBtn;
    private JButton shfmtDetectBtn;
    private JLabel shfmtStatusLabel;
    private DropdownSelectButton<String> playbookPolicySelectBtn;

    // 6.1 MCP 服务组件
    private McpSettingsPanel mcpSettingsPanel;
    private JCheckBox mcpEnabledCheckBox;
    private JTextField mcpPortField;
    private JTextField mcpAuthTokenField;
    private JButton mcpRegenTokenBtn;
    private DropdownSelectButton<String> mcpPolicySelectBtn;
    private DropdownSelectButton<Integer> mcpTimeoutSelectBtn;
    private DropdownSelectButton<Integer> mcpMaxOutputSelectBtn;
    private JButton mcpCopyConfigBtn;
    private CloudSyncSettingsPanel cloudSyncSettingsPanel;
    private KeymapSettingsPanel keymapSettingsPanel;
    private AboutSettingsPanel aboutSettingsPanel;
    private ImportExportSettingsPanel importExportSettingsPanel;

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
     * 切换左侧设置分类时检测到未应用变更的用户决策选项。
     */
    public enum UnsavedChangesChoice {
        APPLY,
        DISCARD,
        CANCEL
    }

    private static final Gson COMPARABLE_GSON = new Gson();
    private AppConfig baselineComparableConfig;
    private boolean settingsBaselineReady = false;
    private boolean suppressNavDirtyPrompt = false;
    private TreePath lastSelectedNavPath;
    private String lastSelectedNavTitle = "";
    private String lastSelectedCardKey = "";
    private Function<String, UnsavedChangesChoice> unsavedChangesPromptHandler;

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
    public static class JavaEnvItem extends JavaRuntimeSettingsPanel.JavaEnvItem {
        public JavaEnvItem(String title, JavaEnvUtils.JavaEnvInfo info) {
            super(title, info);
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
        leftSidebarPanel.setBorder(ThemeUtils.createDynamicMatteBorder(0, 0, 0, 1, ThemeUtils::getHeaderSeparatorColor));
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
            UIManager.put("Tree.collapsedIcon", new OffsetTreeIcon(origCollapsed, 0));
        }
        if (origExpanded != null && !(origExpanded instanceof OffsetTreeIcon)) {
            UIManager.put("Tree.expandedIcon", new OffsetTreeIcon(origExpanded, 0));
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
        // 只有点击左侧展开/折叠箭头才实现子菜单的缩放；点击节点行（文本与空白处）仅负责激活与切换，不触发缩放
        navTree.setToggleClickCount(0);

        // 定制树形节点渲染器（优化文字垂直对齐，去除底部多余边距垫高，实现像素级绝对居中）
        DefaultTreeCellRenderer renderer = new DefaultTreeCellRenderer();
        renderer.setLeafIcon(null);
        renderer.setClosedIcon(null);
        renderer.setOpenIcon(null);
        renderer.setBackgroundNonSelectionColor(new Color(0, 0, 0, 0));
        renderer.setTextNonSelectionColor(UIManager.getColor("Label.foreground"));
        renderer.setTextSelectionColor(Color.WHITE);
        renderer.setFont(FontUtils.getUIFont(Font.PLAIN, 12.5f));
        renderer.setBorder(BorderFactory.createEmptyBorder(1, 0, 0, 0));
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
        rightContentPanel = new JPanel(new BorderLayout());
        rightContentPanel.setOpaque(false);

        // 顶部面包屑栏 (完全透明沉浸式，高度恒定固定，杜绝右侧「导入主题包」按钮显隐切换时导致下方内容跳动闪烁)
        JPanel breadcrumbBar = new JPanel(new BorderLayout()) {
            @Override
            public Dimension getPreferredSize() {
                Dimension d = super.getPreferredSize();
                int labelH = breadcrumbLabel != null ? breadcrumbLabel.getPreferredSize().height : 20;
                int btnH = topImportThemeBtn != null ? topImportThemeBtn.getPreferredSize().height : 28;
                Insets insets = getInsets();
                int insetsH = insets != null ? insets.top + insets.bottom : 20;
                int targetH = Math.max(labelH, btnH) + insetsH;
                return new Dimension(d.width, Math.max(48, targetH));
            }

            @Override
            public Dimension getMinimumSize() {
                return getPreferredSize();
            }

            @Override
            public Dimension getMaximumSize() {
                Dimension d = getPreferredSize();
                return new Dimension(Integer.MAX_VALUE, d.height);
            }
        };
        breadcrumbBar.setOpaque(false);
        breadcrumbBar.setBorder(new EmptyBorder(10, 16, 10, 16));

        breadcrumbLabel = new JLabel(I18nUtils.getString(I18nKeys.SETTINGS_TREE_APPEARANCE_BEHAVIOR) + "  ›  " + I18nUtils.getString(I18nKeys.SETTINGS_TREE_APPEARANCE));
        breadcrumbLabel.setFont(FontUtils.getUIFont(Font.BOLD, TITLE_FONT_SIZE));
        breadcrumbLabel.setForeground(UIManager.getColor("Label.foreground"));
        breadcrumbBar.add(breadcrumbLabel, BorderLayout.CENTER);

        // 顶栏右侧「导入主题包」按钮（初始默认隐藏，当且仅当切换至「区域背景」相关分类时显示）
        topImportThemeBtn = createImportThemePackageButton();
        topImportThemeBtn.setVisible(false);
        breadcrumbBar.add(topImportThemeBtn, BorderLayout.EAST);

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
        systemGeneralSettingsPanel = new SystemGeneralSettingsPanel();
        restoreSessionsCheckBox = systemGeneralSettingsPanel.getRestoreSessionsCheckBox();
        confirmExitCheckBox = systemGeneralSettingsPanel.getConfirmExitCheckBox();
        dataPathValueLabel = systemGeneralSettingsPanel.getDataPathValueLabel();
        cardsPanel.add(createScrollablePanel(systemGeneralSettingsPanel), CARD_SYSTEM);
        keymapSettingsPanel = new KeymapSettingsPanel();
        cardsPanel.add(keymapSettingsPanel, CARD_KEYMAP);
        cardsPanel.add(createScrollablePanel(createTerminalDisplayPanel()), CARD_TERMINAL_DISPLAY);
        terminalConnectionSettingsPanel = new TerminalConnectionSettingsPanel();
        defaultPortField = terminalConnectionSettingsPanel.getDefaultPortField();
        timeoutSelectBtn = terminalConnectionSettingsPanel.getTimeoutSelectBtn();
        keepAliveSelectBtn = terminalConnectionSettingsPanel.getKeepAliveSelectBtn();
        cardsPanel.add(createScrollablePanel(terminalConnectionSettingsPanel), CARD_TERMINAL_CONN);

        javaRuntimeSettingsPanel = new JavaRuntimeSettingsPanel(this);
        javaHomeField = javaRuntimeSettingsPanel.getJavaHomeField();
        browseBtn = javaRuntimeSettingsPanel.getBrowseBtn();
        refreshBtn = javaRuntimeSettingsPanel.getRefreshBtn();
        detectedJavaSelectBtn = javaRuntimeSettingsPanel.getDetectedJavaSelectBtn();
        javaStatusLabel = javaRuntimeSettingsPanel.getJavaStatusLabel();
        jvmVersionLabel = javaRuntimeSettingsPanel.getJvmVersionLabel();
        jvmPathLabel = javaRuntimeSettingsPanel.getJvmPathLabel();
        cardsPanel.add(createScrollablePanel(javaRuntimeSettingsPanel), CARD_JAVA_ENV);

        scriptEditorSettingsPanel = new ScriptEditorSettingsPanel(this);
        clearAfterSendCheckBox = scriptEditorSettingsPanel.getClearAfterSendCheckBox();
        appendCRCheckBox = scriptEditorSettingsPanel.getAppendCRCheckBox();
        shfmtPathField = scriptEditorSettingsPanel.getShfmtPathField();
        shfmtBrowseBtn = scriptEditorSettingsPanel.getShfmtBrowseBtn();
        shfmtDetectBtn = scriptEditorSettingsPanel.getShfmtDetectBtn();
        shfmtStatusLabel = scriptEditorSettingsPanel.getShfmtStatusLabel();
        playbookPolicySelectBtn = scriptEditorSettingsPanel.getPlaybookPolicySelectBtn();
        cardsPanel.add(createScrollablePanel(scriptEditorSettingsPanel), CARD_SCRIPT_EDITOR);

        mcpSettingsPanel = new McpSettingsPanel(this);
        mcpSettingsPanel.setOnExternalConfigSyncedCallback(this::syncMcpBaselineIfReady);
        mcpEnabledCheckBox = mcpSettingsPanel.getMcpEnabledCheckBox();
        mcpPortField = mcpSettingsPanel.getMcpPortField();
        mcpAuthTokenField = mcpSettingsPanel.getMcpAuthTokenField();
        mcpRegenTokenBtn = mcpSettingsPanel.getMcpRegenTokenBtn();
        mcpCopyConfigBtn = mcpSettingsPanel.getMcpCopyConfigBtn();
        mcpPolicySelectBtn = mcpSettingsPanel.getMcpPolicySelectBtn();
        mcpTimeoutSelectBtn = mcpSettingsPanel.getMcpTimeoutSelectBtn();
        mcpMaxOutputSelectBtn = mcpSettingsPanel.getMcpMaxOutputSelectBtn();
        cardsPanel.add(createScrollablePanel(mcpSettingsPanel), CARD_MCP_SERVER);
        importExportSettingsPanel = new ImportExportSettingsPanel(this);
        cardsPanel.add(createScrollablePanel(importExportSettingsPanel), CARD_IMPORT_EXPORT);
        cloudSyncSettingsPanel = new CloudSyncSettingsPanel(this);
        cloudSyncSettingsPanel.setOnAutoPopulatedCallback(this::refreshCloudSyncBaselineIfUnmodified);
        cardsPanel.add(createScrollablePanel(cloudSyncSettingsPanel), CARD_CLOUD_SYNC);
        aboutSettingsPanel = new AboutSettingsPanel(this);
        checkUpdateBtn = aboutSettingsPanel.getCheckUpdateBtn();
        downloadUpdateBtn = aboutSettingsPanel.getDownloadUpdateBtn();
        applyUpdateBtn = aboutSettingsPanel.getApplyUpdateBtn();
        autoCheckUpdateCheckBox = aboutSettingsPanel.getAutoCheckUpdateCheckBox();
        updateStatusLabel = aboutSettingsPanel.getUpdateStatusLabel();
        cardsPanel.add(createScrollablePanel(aboutSettingsPanel), CARD_ABOUT);

        rightContentPanel.add(cardsPanel, BorderLayout.CENTER);

        // 3. 底部操作栏
        JPanel bottomBar = new JPanel(new BorderLayout());
        bottomBar.setBorder(BorderFactory.createCompoundBorder(
                ThemeUtils.createDynamicMatteBorder(1, 0, 0, 0, ThemeUtils::getHeaderSeparatorColor),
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

        cancelBtn = createActionButton(I18nUtils.getString(I18nKeys.COMMON_CANCEL), false);
        applyBtn = createActionButton(I18nUtils.getString(I18nKeys.SETTINGS_BTN_APPLY), false);
        okBtn = createActionButton(I18nUtils.getString(I18nKeys.COMMON_OK), true);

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
                new NavNodeUserObject(appearanceBehaviorTitle, null, CARD_APPEARANCE, "theme language appearance ui font translucency transparency rgb color icon svg 透明度 颜色 四边 毛玻璃 图标 图标颜色"));
        appearanceCategory.add(new DefaultMutableTreeNode(
                new NavNodeUserObject(I18nUtils.getString(I18nKeys.SETTINGS_TREE_APPEARANCE), appearanceBehaviorTitle, CARD_APPEARANCE, "theme language dark light translucency transparency rgb color icon svg 透明度 颜色 四边 毛玻璃 图标 图标颜色")));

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
                new NavNodeUserObject(I18nUtils.getString(I18nKeys.SETTINGS_TREE_SYSTEM), appearanceBehaviorTitle, CARD_SYSTEM, "startup exit confirm restore session file chooser scroll speed 滚动 速度 文件 选择器")));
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
                new NavNodeUserObject(I18nUtils.getString(I18nKeys.SETTINGS_TREE_TERMINAL_CONNECTION), I18nUtils.getString(I18nKeys.SETTINGS_TREE_TERMINAL), CARD_TERMINAL_CONN, "port timeout keepalive idle disconnect 空闲 超时 断连 心跳")));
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
                new NavNodeUserObject(I18nUtils.getString(I18nKeys.MCP_NAV_TITLE), null, CARD_MCP_SERVER,
                        "mcp ai claude codex cursor windsurf agent server token security ping test lan scan "
                                + "output job playbook tunnel lease rate limit circuit prod 租约 限流 熔断 生产 隧道 后台作业 剧本 自检"));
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
            return true;
        }

        @Override
        public boolean getScrollableTracksViewportHeight() {
            return false;
        }
    }

    private JScrollPane createScrollablePanel(JPanel content) {
        JPanel view = content;
        if (!(content instanceof Scrollable)) {
            ScrollableFormWrapper wrapper = new ScrollableFormWrapper(new BorderLayout());
            wrapper.setOpaque(false);
            wrapper.add(content, BorderLayout.CENTER);
            view = wrapper;
        }
        JScrollPane scroll = new JScrollPane(view);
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
        wrapper.setBorder(new EmptyBorder(4, 16, 12, 16));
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
        themeSelectBtn.setMinimumSize(new Dimension(STANDARD_FIELD_WIDTH, 30));
        themeSelectBtn.setPopupDirection(DropdownSelectButton.PopupDirection.DOWN);
        themeSelectBtn.addSelectionListener(item -> {
            if (selectionPreviewCard != null) {
                selectionPreviewCard.repaint();
            }
            if (iconColorSettingsSection != null) {
                iconColorSettingsSection.refreshPreviewForTheme();
            }
        });
        form.add(themeSelectBtn, gbc);

        gbc.gridx = 0;
        gbc.gridy = 2;
        form.add(createFormLabel(I18nUtils.getString(I18nKeys.SETTINGS_LABEL_LANGUAGE)), gbc);

        gbc.gridx = 1;
        langSelectBtn = new DropdownSelectButton<>(new String[]{"简体中文", "English"});
        langSelectBtn.setPreferredSize(new Dimension(STANDARD_FIELD_WIDTH, 30));
        langSelectBtn.setMinimumSize(new Dimension(STANDARD_FIELD_WIDTH, 30));
        langSelectBtn.setPopupDirection(DropdownSelectButton.PopupDirection.DOWN);
        form.add(langSelectBtn, gbc);

        // 2. 界面字体
        gbc.gridx = 0;
        gbc.gridy = 3;
        gbc.gridwidth = 2;
        gbc.fill = GridBagConstraints.HORIZONTAL;
        gbc.weightx = 1.0;
        gbc.insets = new Insets(18, 0, 8, 0);
        form.add(new TitledSeparator(I18nUtils.getString(I18nKeys.SETTINGS_SECTION_UI_FONT)), gbc);

        gbc.gridy = 4;
        gbc.gridwidth = 1;
        gbc.fill = GridBagConstraints.NONE;
        gbc.weightx = 0;
        gbc.insets = new Insets(6, 0, 6, 12);
        form.add(createFormLabel(I18nUtils.getString(I18nKeys.SETTINGS_LABEL_UI_FONT)), gbc);

        gbc.gridx = 1;
        uiFontSelectBtn = new DropdownSelectButton<>();
        uiFontSelectBtn.setPreferredSize(new Dimension(STANDARD_FIELD_WIDTH, 30));
        uiFontSelectBtn.setMinimumSize(new Dimension(STANDARD_FIELD_WIDTH, 30));
        uiFontSelectBtn.setPopupDirection(DropdownSelectButton.PopupDirection.DOWN);
        form.add(uiFontSelectBtn, gbc);

        gbc.gridx = 0;
        gbc.gridy = 5;
        form.add(createFormLabel(I18nUtils.getString(I18nKeys.SETTINGS_LABEL_FONT_SIZE)), gbc);

        gbc.gridx = 1;
        uiFontSizeSelectBtn = new DropdownSelectButton<>(new Integer[]{11, 12, 13, 14, 15, 16, 18});
        uiFontSizeSelectBtn.setPreferredSize(new Dimension(STANDARD_FIELD_WIDTH, 30));
        uiFontSizeSelectBtn.setMinimumSize(new Dimension(STANDARD_FIELD_WIDTH, 30));
        uiFontSizeSelectBtn.setPopupDirection(DropdownSelectButton.PopupDirection.DOWN);
        form.add(uiFontSizeSelectBtn, gbc);

        // 3. 界面排版
        gbc.gridx = 0;
        gbc.gridy = 6;
        gbc.gridwidth = 2;
        gbc.fill = GridBagConstraints.HORIZONTAL;
        gbc.weightx = 1.0;
        gbc.insets = new Insets(18, 0, 8, 0);
        form.add(new TitledSeparator(I18nUtils.getString(I18nKeys.SETTINGS_SECTION_UI_OPTIONS)), gbc);

        gbc.gridy = 7;
        gbc.insets = new Insets(4, 0, 6, 12);
        compactModeCheckBox = new JCheckBox(I18nUtils.getString(I18nKeys.SETTINGS_LABEL_COMPACT_MODE));
        compactModeCheckBox.setFont(FontUtils.getUIFont(Font.PLAIN, LABEL_FONT_SIZE));
        compactModeCheckBox.setOpaque(false);
        form.add(compactModeCheckBox, gbc);

        // 4. 四边半透明与 RGB 颜色
        appendFrameTranslucencySection(form, 8);

        // 5. 选中效果与 RGB 颜色
        appendGlobalSelectionSection(form, 12);

        // 6. SVG 图标颜色自定义（全局颜色 + 60 个独立 SVG 单图标定制）
        iconColorSettingsSection = new IconColorSettingsSection(
                this,
                () -> themeSelectBtn == null || themeSelectBtn.getSelectedIndex() == 0,
                this::repaintAllOpenWindows
        );
        iconColorSettingsSection.appendToForm(
                form,
                16,
                STANDARD_FIELD_WIDTH,
                this::createFormLabel,
                this::createRgbSpinner,
                new TitledSeparator(I18nUtils.getString(I18nKeys.SETTINGS_SECTION_ICON_COLOR))
        );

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

        // 2. 1:1 窗口微缩布局交互预览图 (Mini-Map：支持左/中/右/下点击秒切、双击选图与四区同屏壁纸预览)
        gbc.gridx = 0;
        gbc.gridy = 1;
        gbc.gridwidth = 2;
        gbc.fill = GridBagConstraints.HORIZONTAL;
        gbc.weightx = 1.0;
        gbc.insets = new Insets(4, 0, 8, 0);
        areaWpPreviewCard = createAreaWallpaperPreviewCard();
        form.add(areaWpPreviewCard, gbc);

        // 3. 当前配置区域（按 左 -> 中 -> 右 -> 下 空间顺序排列，与上方微缩布局图双向实时联动）
        gbc.gridx = 0;
        gbc.gridy = 2;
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
        gbc.gridy = 3;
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
        areaWpBrowseBtn.setMinimumSize(new Dimension(64, 30));
        areaWpBrowseBtn.setMaximumSize(new Dimension(Integer.MAX_VALUE, 30));
        areaWpBrowseBtn.putClientProperty(FlatClientProperties.STYLE, "arc: 6; margin: 2,6,2,6;");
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
        areaWpClearBtn.setMinimumSize(new Dimension(64, 30));
        areaWpClearBtn.setMaximumSize(new Dimension(Integer.MAX_VALUE, 30));
        areaWpClearBtn.putClientProperty(FlatClientProperties.STYLE, "arc: 6; margin: 2,6,2,6;");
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

        JPanel wpBtns = new JPanel(new GridLayout(1, 2, 6, 0));
        wpBtns.setOpaque(false);
        wpBtns.setPreferredSize(new Dimension(134, 30));
        wpBtns.setMinimumSize(new Dimension(134, 30));
        wpBtns.setMaximumSize(new Dimension(134, 30));
        wpBtns.add(areaWpBrowseBtn);
        wpBtns.add(areaWpClearBtn);

        wpRow.add(areaWpPathField, BorderLayout.CENTER);
        wpRow.add(wpBtns, BorderLayout.EAST);
        form.add(wpRow, gbc);

        // 5. 适应模式
        gbc.gridx = 0;
        gbc.gridy = 4;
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

        // 6. 壁纸不透明度 (滑块居中显示百分比，满宽 320px 右对齐)
        gbc.gridx = 0;
        gbc.gridy = 5;
        form.add(createFormLabel(I18nUtils.getString(I18nKeys.SETTINGS_LABEL_WALLPAPER_OPACITY)), gbc);

        gbc.gridx = 1;
        areaWpOpacitySlider = new JSlider(5, 95, 25);
        areaWpOpacitySlider.setUI(new AlignedSliderUI(true));
        areaWpOpacitySlider.setOpaque(false);
        areaWpOpacitySlider.setPreferredSize(new Dimension(STANDARD_FIELD_WIDTH, 30));
        areaWpOpacitySlider.setMinimumSize(new Dimension(STANDARD_FIELD_WIDTH, 30));
        areaWpOpacitySlider.setMaximumSize(new Dimension(STANDARD_FIELD_WIDTH, 30));
        areaWpOpacityValLabel = new JLabel("25%");
        areaWpOpacitySlider.addChangeListener(e -> {
            areaWpOpacityValLabel.setText(areaWpOpacitySlider.getValue() + "%");
            areaWpOpacitySlider.repaint();
            AreaWallpaperState state = areaWallpaperStates.computeIfAbsent(currentSelectedArea, k -> new AreaWallpaperState());
            state.opacity = areaWpOpacitySlider.getValue();
            if (currentSelectedArea == AreaType.TERMINAL && wallpaperOpacitySlider != null) {
                wallpaperOpacitySlider.setValue(areaWpOpacitySlider.getValue());
            }
            if (areaWpPreviewCard != null) areaWpPreviewCard.repaint();
        });
        form.add(areaWpOpacitySlider, gbc);

        // 7. 四边半透明与 RGB 颜色（与「外观」面板双向实时联动）
        appendFrameTranslucencySection(form, 6);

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

        // 1. 四边半透明度滑块 (0% ~ 100%) (居中百分比，满宽 320px 右对齐，移除恢复默认毛玻璃按钮)
        gbc.gridy = startRow + 1;
        gbc.gridwidth = 1;
        gbc.fill = GridBagConstraints.NONE;
        gbc.weightx = 0;
        gbc.insets = new Insets(4, 0, 4, 12);
        form.add(createFormLabel(I18nUtils.getString(I18nKeys.SETTINGS_LABEL_FRAME_TRANSPARENCY)), gbc);

        gbc.gridx = 1;
        JSlider slider = new JSlider(0, 100, currentFrameTransparency);
        slider.setUI(new AlignedSliderUI(true));
        slider.setOpaque(false);
        slider.setPreferredSize(new Dimension(STANDARD_FIELD_WIDTH, 30));
        slider.setMinimumSize(new Dimension(STANDARD_FIELD_WIDTH, 30));
        slider.setMaximumSize(new Dimension(STANDARD_FIELD_WIDTH, 30));

        JLabel valLabel = new JLabel(currentFrameTransparency + "%");

        slider.addChangeListener(e -> {
            valLabel.setText(slider.getValue() + "%");
            slider.repaint();
            if (suppressFrameTranslucencySync) {
                return;
            }
            currentFrameTransparency = slider.getValue();
            syncFrameTranslucencyControls();
        });

        form.add(slider, gbc);

        // 2. 四边 RGB 颜色调节 (拾色器按钮 + Hex 预览 + R / G / B 三个 0~255 数值调节器，右对齐优化)
        gbc.gridx = 0;
        gbc.gridy = startRow + 2;
        form.add(createFormLabel(I18nUtils.getString(I18nKeys.SETTINGS_LABEL_FRAME_COLOR)), gbc);

        gbc.gridx = 1;
        JPanel rgbRow = new JPanel(new BorderLayout(8, 0));
        rgbRow.setOpaque(false);
        rgbRow.setPreferredSize(new Dimension(STANDARD_FIELD_WIDTH, 26));
        rgbRow.setMinimumSize(new Dimension(STANDARD_FIELD_WIDTH, 26));
        rgbRow.setMaximumSize(new Dimension(STANDARD_FIELD_WIDTH, 26));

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
        hexLabel.setHorizontalAlignment(SwingConstants.CENTER);
        hexLabel.setPreferredSize(new Dimension(64, 26));

        JPanel leftBox = new JPanel();
        leftBox.setLayout(new BoxLayout(leftBox, BoxLayout.X_AXIS));
        leftBox.setOpaque(false);
        leftBox.add(colorBtn);
        leftBox.add(Box.createHorizontalStrut(6));
        leftBox.add(hexLabel);

        JSpinner rSpinner = createRgbSpinner(initColor.getRed());
        JSpinner gSpinner = createRgbSpinner(initColor.getGreen());
        JSpinner bSpinner = createRgbSpinner(initColor.getBlue());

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

        ChangeListener rgbSpinnerListener = e -> {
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

        JPanel rgbInputsPanel = new JPanel(new GridLayout(1, 3, 6, 0));
        rgbInputsPanel.setOpaque(false);

        JPanel rPanel = new JPanel(new BorderLayout(2, 0));
        rPanel.setOpaque(false);
        rPanel.add(rLabel, BorderLayout.WEST);
        rPanel.add(rSpinner, BorderLayout.CENTER);

        JPanel gPanel = new JPanel(new BorderLayout(2, 0));
        gPanel.setOpaque(false);
        gPanel.add(gLabel, BorderLayout.WEST);
        gPanel.add(gSpinner, BorderLayout.CENTER);

        JPanel bPanel = new JPanel(new BorderLayout(2, 0));
        bPanel.setOpaque(false);
        bPanel.add(bLabel, BorderLayout.WEST);
        bPanel.add(bSpinner, BorderLayout.CENTER);

        rgbInputsPanel.add(rPanel);
        rgbInputsPanel.add(gPanel);
        rgbInputsPanel.add(bPanel);

        rgbRow.add(leftBox, BorderLayout.WEST);
        rgbRow.add(rgbInputsPanel, BorderLayout.CENTER);
        form.add(rgbRow, gbc);

        // 底部垂直弹性填充，吸收多余高度，避免表单垂直居中
        gbc.gridx = 0;
        gbc.gridy = startRow + 3;
        gbc.gridwidth = 2;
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
            this.frameResetDefaultBtn = null;
        }

        frameTranslucencyUiSyncCallbacks.add(() -> {
            Color c = resolveCurrentFrameColor();
            slider.setValue(currentFrameTransparency);
            valLabel.setText(currentFrameTransparency + "%");
            slider.repaint();
            rSpinner.setValue(c.getRed());
            gSpinner.setValue(c.getGreen());
            bSpinner.setValue(c.getBlue());
            colorBtn.repaint();
            hexLabel.setText(String.format("#%02X%02X%02X", c.getRed(), c.getGreen(), c.getBlue()));
            colorBtn.repaint();
        });
    }

    /**
     * 1.2 全局统一选中效果与 RGB 颜色设置 (GlobalSelectionSection)
     */
    private void appendGlobalSelectionSection(JPanel form, int startRow) {
        GridBagConstraints gbc = new GridBagConstraints();
        gbc.gridx = 0;
        gbc.gridy = startRow;
        gbc.gridwidth = 2;
        gbc.fill = GridBagConstraints.HORIZONTAL;
        gbc.weightx = 1.0;
        gbc.anchor = GridBagConstraints.WEST;
        gbc.insets = new Insets(16, 0, 6, 0);
        form.add(new TitledSeparator(I18nUtils.getString(I18nKeys.SETTINGS_SECTION_GLOBAL_SELECTION)), gbc);

        // 1. 选中不透明度滑块 (0% ~ 100%, 默认 100%)
        gbc.gridy = startRow + 1;
        gbc.gridwidth = 1;
        gbc.fill = GridBagConstraints.NONE;
        gbc.weightx = 0;
        gbc.insets = new Insets(4, 0, 4, 12);
        form.add(createFormLabel(I18nUtils.getString(I18nKeys.SETTINGS_LABEL_GLOBAL_SELECTION_OPACITY)), gbc);

        gbc.gridx = 1;
        globalSelectionOpacitySlider = new JSlider(0, 100, currentGlobalSelectionOpacity);
        globalSelectionOpacitySlider.setUI(new AlignedSliderUI(true));
        globalSelectionOpacitySlider.setOpaque(false);
        globalSelectionOpacitySlider.setPreferredSize(new Dimension(STANDARD_FIELD_WIDTH, 30));
        globalSelectionOpacitySlider.setMinimumSize(new Dimension(STANDARD_FIELD_WIDTH, 30));
        globalSelectionOpacitySlider.setMaximumSize(new Dimension(STANDARD_FIELD_WIDTH, 30));

        globalSelectionOpacitySlider.addChangeListener(e -> {
            globalSelectionOpacitySlider.repaint();
            if (suppressGlobalSelectionSync) {
                return;
            }
            currentGlobalSelectionOpacity = globalSelectionOpacitySlider.getValue();
            syncGlobalSelectionControls();
        });
        form.add(globalSelectionOpacitySlider, gbc);

        // 2. 选中 RGB 颜色调节 (拾色器按钮 + Hex 预览 + R / G / B 三个 0~255 数值调节器)
        gbc.gridx = 0;
        gbc.gridy = startRow + 2;
        form.add(createFormLabel(I18nUtils.getString(I18nKeys.SETTINGS_LABEL_GLOBAL_SELECTION_COLOR)), gbc);

        gbc.gridx = 1;
        JPanel rgbRow = new JPanel(new BorderLayout(8, 0));
        rgbRow.setOpaque(false);
        rgbRow.setPreferredSize(new Dimension(STANDARD_FIELD_WIDTH, 26));
        rgbRow.setMinimumSize(new Dimension(STANDARD_FIELD_WIDTH, 26));
        rgbRow.setMaximumSize(new Dimension(STANDARD_FIELD_WIDTH, 26));

        Color initColor = resolveCurrentGlobalSelectionColor();
        globalSelectionColorBtn = new JButton() {
            @Override
            protected void paintComponent(Graphics g) {
                Graphics2D g2 = (Graphics2D) g.create();
                try {
                    g2.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
                    Color c = resolveCurrentGlobalSelectionColor();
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
        globalSelectionColorBtn.setContentAreaFilled(false);
        globalSelectionColorBtn.setBorderPainted(false);
        globalSelectionColorBtn.setFocusPainted(false);
        globalSelectionColorBtn.setOpaque(false);
        Dimension swatchSize = new Dimension(26, 26);
        globalSelectionColorBtn.setPreferredSize(swatchSize);
        globalSelectionColorBtn.setMinimumSize(swatchSize);
        globalSelectionColorBtn.setMaximumSize(swatchSize);
        globalSelectionColorBtn.setCursor(Cursor.getPredefinedCursor(Cursor.HAND_CURSOR));
        globalSelectionColorBtn.setFocusable(false);
        globalSelectionColorBtn.setToolTipText(I18nUtils.getString(I18nKeys.SETTINGS_GLOBAL_SELECTION_CHOOSER_TITLE));

        globalSelectionColorHexLabel = new JLabel(String.format("#%02X%02X%02X", initColor.getRed(), initColor.getGreen(), initColor.getBlue()));
        globalSelectionColorHexLabel.setFont(FontUtils.getUIFont(Font.BOLD, 12f));
        globalSelectionColorHexLabel.setHorizontalAlignment(SwingConstants.CENTER);
        globalSelectionColorHexLabel.setPreferredSize(new Dimension(64, 26));

        JPanel leftBox = new JPanel();
        leftBox.setLayout(new BoxLayout(leftBox, BoxLayout.X_AXIS));
        leftBox.setOpaque(false);
        leftBox.add(globalSelectionColorBtn);
        leftBox.add(Box.createHorizontalStrut(6));
        leftBox.add(globalSelectionColorHexLabel);

        globalSelectionRSpinner = createRgbSpinner(initColor.getRed());
        globalSelectionGSpinner = createRgbSpinner(initColor.getGreen());
        globalSelectionBSpinner = createRgbSpinner(initColor.getBlue());

        globalSelectionColorBtn.addActionListener(e -> {
            Color initial = resolveCurrentGlobalSelectionColor();
            Color chosen = JColorChooser.showDialog(this,
                    I18nUtils.getString(I18nKeys.SETTINGS_GLOBAL_SELECTION_CHOOSER_TITLE), initial);
            if (chosen != null) {
                currentGlobalSelectionColorHex = String.format("#%02X%02X%02X", chosen.getRed(), chosen.getGreen(), chosen.getBlue());
                syncGlobalSelectionControls();
            }
        });

        ChangeListener rgbSpinnerListener = e -> {
            if (suppressGlobalSelectionSync) {
                return;
            }
            int r = ((Number) globalSelectionRSpinner.getValue()).intValue();
            int gVal = ((Number) globalSelectionGSpinner.getValue()).intValue();
            int b = ((Number) globalSelectionBSpinner.getValue()).intValue();
            currentGlobalSelectionColorHex = String.format("#%02X%02X%02X", r, gVal, b);
            syncGlobalSelectionControls();
        };
        globalSelectionRSpinner.addChangeListener(rgbSpinnerListener);
        globalSelectionGSpinner.addChangeListener(rgbSpinnerListener);
        globalSelectionBSpinner.addChangeListener(rgbSpinnerListener);

        JLabel rLabel = new JLabel("R:");
        rLabel.setFont(FontUtils.getUIFont(Font.BOLD, 11.5f));
        JLabel gLabel = new JLabel("G:");
        gLabel.setFont(FontUtils.getUIFont(Font.BOLD, 11.5f));
        JLabel bLabel = new JLabel("B:");
        bLabel.setFont(FontUtils.getUIFont(Font.BOLD, 11.5f));

        JPanel rgbInputsPanel = new JPanel(new GridLayout(1, 3, 6, 0));
        rgbInputsPanel.setOpaque(false);

        JPanel rPanel = new JPanel(new BorderLayout(2, 0));
        rPanel.setOpaque(false);
        rPanel.add(rLabel, BorderLayout.WEST);
        rPanel.add(globalSelectionRSpinner, BorderLayout.CENTER);

        JPanel gPanel = new JPanel(new BorderLayout(2, 0));
        gPanel.setOpaque(false);
        gPanel.add(gLabel, BorderLayout.WEST);
        gPanel.add(globalSelectionGSpinner, BorderLayout.CENTER);

        JPanel bPanel = new JPanel(new BorderLayout(2, 0));
        bPanel.setOpaque(false);
        bPanel.add(bLabel, BorderLayout.WEST);
        bPanel.add(globalSelectionBSpinner, BorderLayout.CENTER);

        rgbInputsPanel.add(rPanel);
        rgbInputsPanel.add(gPanel);
        rgbInputsPanel.add(bPanel);

        rgbRow.add(leftBox, BorderLayout.WEST);
        rgbRow.add(rgbInputsPanel, BorderLayout.CENTER);
        form.add(rgbRow, gbc);

        // 3. 实时微缩预览卡片 (展示统一选中效果与半透明底色)
        gbc.gridx = 0;
        gbc.gridy = startRow + 3;
        gbc.gridwidth = 2;
        gbc.fill = GridBagConstraints.HORIZONTAL;
        gbc.weightx = 1.0;
        gbc.insets = new Insets(6, 0, 8, 12);
        globalSelectionPreviewCard = createGlobalSelectionPreviewCard();
        form.add(globalSelectionPreviewCard, gbc);
    }

    private Color resolveCurrentGlobalSelectionColor() {
        if (currentGlobalSelectionColorHex == null || currentGlobalSelectionColorHex.isBlank()) {
            return Color.decode("#2F64CA");
        }
        try {
            return Color.decode(currentGlobalSelectionColorHex.trim());
        } catch (Exception ex) {
            return Color.decode("#2F64CA");
        }
    }

    private Color resolveCurrentGlobalSelectionColorWithAlpha() {
        Color base = resolveCurrentGlobalSelectionColor();
        int alpha = Math.round(currentGlobalSelectionOpacity * 255.0f / 100.0f);
        return new Color(base.getRed(), base.getGreen(), base.getBlue(), Math.clamp(alpha, 0, 255));
    }

    private void syncGlobalSelectionControls() {
        suppressGlobalSelectionSync = true;
        try {
            Color c = resolveCurrentGlobalSelectionColor();
            String hex = String.format("#%02X%02X%02X", c.getRed(), c.getGreen(), c.getBlue());
            currentGlobalSelectionColorHex = hex;
            if (globalSelectionColorHexLabel != null) {
                globalSelectionColorHexLabel.setText(hex);
            }
            if (globalSelectionColorBtn != null) {
                globalSelectionColorBtn.repaint();
            }
            if (globalSelectionRSpinner != null && !globalSelectionRSpinner.getValue().equals(c.getRed())) {
                globalSelectionRSpinner.setValue(c.getRed());
            }
            if (globalSelectionGSpinner != null && !globalSelectionGSpinner.getValue().equals(c.getGreen())) {
                globalSelectionGSpinner.setValue(c.getGreen());
            }
            if (globalSelectionBSpinner != null && !globalSelectionBSpinner.getValue().equals(c.getBlue())) {
                globalSelectionBSpinner.setValue(c.getBlue());
            }
            if (globalSelectionOpacitySlider != null && globalSelectionOpacitySlider.getValue() != currentGlobalSelectionOpacity) {
                globalSelectionOpacitySlider.setValue(currentGlobalSelectionOpacity);
            }
            if (globalSelectionPreviewCard != null) {
                globalSelectionPreviewCard.repaint();
            }
            // 实时预览同步至左侧导航树
            Color selColorWithAlpha = resolveCurrentGlobalSelectionColorWithAlpha();
            UIManager.put("Tree.selectionBackground", selColorWithAlpha);
            UIManager.put("Tree.selectionInactiveBackground", selColorWithAlpha);
            UIManager.put("Table.selectionBackground", selColorWithAlpha);
            UIManager.put("Table.selectionInactiveBackground", selColorWithAlpha);
            UIManager.put("List.selectionBackground", selColorWithAlpha);
            UIManager.put("List.selectionInactiveBackground", selColorWithAlpha);
            if (navTree != null) {
                navTree.repaint();
            }
        } finally {
            suppressGlobalSelectionSync = false;
        }
    }

    private JPanel createGlobalSelectionPreviewCard() {
        JPanel card = new JPanel() {
            @Override
            protected void paintComponent(Graphics g) {
                Graphics2D g2 = (Graphics2D) g.create();
                try {
                    g2.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
                    g2.setRenderingHint(RenderingHints.KEY_TEXT_ANTIALIASING, RenderingHints.VALUE_TEXT_ANTIALIAS_ON);
                    int w = getWidth();
                    int h = getHeight();

                    // 1. 绘制模拟区域背景与微棋盘格底纹（使半透明度所见即所得直观显现）
                    g2.setColor(ThemeUtils.isDark() ? new Color(24, 25, 28) : new Color(240, 242, 245));
                    g2.fillRoundRect(0, 0, w, h, 8, 8);

                    int checkSize = 10;
                    Color checker = ThemeUtils.isDark() ? new Color(34, 36, 40) : new Color(225, 228, 232);
                    Shape clip = g2.getClip();
                    g2.clip(new RoundRectangle2D.Float(0, 0, w, h, 8, 8));
                    for (int y = 0; y < h; y += checkSize) {
                        for (int x = 0; x < w; x += checkSize) {
                            if (((x / checkSize) + (y / checkSize)) % 2 == 0) {
                                g2.setColor(checker);
                                g2.fillRect(x, y, checkSize, checkSize);
                            }
                        }
                    }
                    g2.setClip(clip);

                    // 2. 绘制示例卡片边框
                    g2.setColor(ThemeUtils.getHeaderSeparatorColor());
                    g2.drawRoundRect(0, 0, w - 1, h - 1, 8, 8);

                    // 3. 绘制选中行示例：标准 26px 行高，arc: 6
                    int rowH = 26;
                    int rowY = (h - rowH) / 2;
                    int rowMargin = 6;
                    int rowW = w - rowMargin * 2;

                    Color selColorWithAlpha = resolveCurrentGlobalSelectionColorWithAlpha();
                    g2.setColor(selColorWithAlpha);
                    g2.fillRoundRect(rowMargin, rowY, rowW, rowH, 6, 6);

                    // 4. 绘制选中项图标与文字（纯白高对比度）
                    g2.setFont(FontUtils.getUIFont(Font.PLAIN, 12f));
                    FontMetrics fm = g2.getFontMetrics();
                    int textY = rowY + (rowH + fm.getAscent() - fm.getDescent()) / 2;

                    Icon icon = AppIcons.UBUNTU.get(AppIcons.SIZE_SMALL);
                    int iconX = rowMargin + 8;
                    int iconY = rowY + (rowH - icon.getIconHeight()) / 2;
                    icon.paintIcon(this, g2, iconX, iconY);

                    g2.setColor(Color.WHITE);
                    int textX = iconX + icon.getIconWidth() + 8;
                    g2.drawString("47.99.33.228  (统一选中效果 · 所见即所得实时预览)", textX, textY);
                } finally {
                    g2.dispose();
                }
            }
        };
        card.setOpaque(false);
        card.setPreferredSize(new Dimension(STANDARD_FIELD_WIDTH, 44));
        card.setMinimumSize(new Dimension(STANDARD_FIELD_WIDTH, 44));
        return card;
    }

    /**
     * 创建风格融为一体的数字微调框（内置加减箭头按钮、水平分隔线、居中数值显示，保持与标准样式一体化）
     */
    private JSpinner createRgbSpinner(int initialValue) {
        JSpinner spinner = new JSpinner(new SpinnerNumberModel(initialValue, 0, 255, 1)) {
            @Override
            protected void paintChildren(Graphics g) {
                super.paintChildren(g);
                for (Component c : getComponents()) {
                    if ("Spinner.nextButton".equals(c.getName())) {
                        Graphics2D g2 = (Graphics2D) g.create();
                        try {
                            Color sep = UIManager.getColor("Spinner.buttonSeparatorColor");
                            if (sep == null) {
                                sep = UIManager.getColor("Component.borderColor");
                            }
                            if (sep == null) {
                                sep = new Color(255, 255, 255, 30);
                            }
                            g2.setColor(sep);
                            int y = c.getY() + c.getHeight() - 1;
                            g2.drawLine(c.getX(), y, c.getX() + c.getWidth() - 1, y);
                        } finally {
                            g2.dispose();
                        }
                        break;
                    }
                }
            }
        };
        spinner.setFont(FontUtils.getUIFont(Font.PLAIN, 11.5f));
        spinner.putClientProperty(FlatClientProperties.STYLE, "buttonStyle: standard; buttonSeparatorWidth: 1; arc: 6;");
        if (spinner.getEditor() instanceof JSpinner.DefaultEditor ed) {
            JTextField tf = ed.getTextField();
            tf.setHorizontalAlignment(JTextField.CENTER);
            tf.setMargin(new Insets(0, 1, 0, 1));
        }
        Dimension spinnerSize = new Dimension(spinner.getPreferredSize().width, 26);
        spinner.setPreferredSize(spinnerSize);
        spinner.setMinimumSize(new Dimension(36, 26));
        spinner.setMaximumSize(new Dimension(Integer.MAX_VALUE, 26));
        return spinner;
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

        // 2. 1:1 弹框与菜单三合一拟真预览画板（模态窗口 + 右键菜单 + 传输记录浮窗，双击直接选图）
        gbc.gridx = 0;
        gbc.gridy = 1;
        gbc.gridwidth = 2;
        gbc.fill = GridBagConstraints.HORIZONTAL;
        gbc.weightx = 1.0;
        gbc.insets = new Insets(4, 0, 8, 0);
        dialogWpPreviewCard = createDialogWallpaperPreviewCard();
        form.add(dialogWpPreviewCard, gbc);

        // 3. 当前配置区域（按 窗 -> 菜 -> 浮 顺序排列，与上方三合一微缩预览画板双向实时联动）
        gbc.gridx = 0;
        gbc.gridy = 2;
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
        gbc.gridy = 3;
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
        dialogWpBrowseBtn.setMinimumSize(new Dimension(64, 30));
        dialogWpBrowseBtn.setMaximumSize(new Dimension(Integer.MAX_VALUE, 30));
        dialogWpBrowseBtn.putClientProperty(FlatClientProperties.STYLE, "arc: 6; margin: 2,6,2,6;");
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
        dialogWpClearBtn.setMinimumSize(new Dimension(64, 30));
        dialogWpClearBtn.setMaximumSize(new Dimension(Integer.MAX_VALUE, 30));
        dialogWpClearBtn.putClientProperty(FlatClientProperties.STYLE, "arc: 6; margin: 2,6,2,6;");
        dialogWpClearBtn.setFocusable(false);
        dialogWpClearBtn.setCursor(Cursor.getPredefinedCursor(Cursor.HAND_CURSOR));
        dialogWpClearBtn.addActionListener(e -> {
            dialogWpPathField.setText("");
            AreaWallpaperState state = areaWallpaperStates.computeIfAbsent(currentSelectedDialogArea, k -> new AreaWallpaperState());
            state.path = "";
            updateAreaWallpaperPreview(currentSelectedDialogArea, "");
        });

        JPanel wpBtns = new JPanel(new GridLayout(1, 2, 6, 0));
        wpBtns.setOpaque(false);
        wpBtns.setPreferredSize(new Dimension(134, 30));
        wpBtns.setMinimumSize(new Dimension(134, 30));
        wpBtns.setMaximumSize(new Dimension(134, 30));
        wpBtns.add(dialogWpBrowseBtn);
        wpBtns.add(dialogWpClearBtn);

        wpRow.add(dialogWpPathField, BorderLayout.CENTER);
        wpRow.add(wpBtns, BorderLayout.EAST);
        form.add(wpRow, gbc);

        // 5. 适应模式
        gbc.gridx = 0;
        gbc.gridy = 4;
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

        // 6. 壁纸不透明度 (滑块居中显示百分比，满宽 320px 右对齐)
        gbc.gridx = 0;
        gbc.gridy = 5;
        form.add(createFormLabel(I18nUtils.getString(I18nKeys.SETTINGS_LABEL_WALLPAPER_OPACITY)), gbc);

        gbc.gridx = 1;
        dialogWpOpacitySlider = new JSlider(5, 95, 25);
        dialogWpOpacitySlider.setUI(new AlignedSliderUI(true));
        dialogWpOpacitySlider.setOpaque(false);
        dialogWpOpacitySlider.setPreferredSize(new Dimension(STANDARD_FIELD_WIDTH, 30));
        dialogWpOpacitySlider.setMinimumSize(new Dimension(STANDARD_FIELD_WIDTH, 30));
        dialogWpOpacitySlider.setMaximumSize(new Dimension(STANDARD_FIELD_WIDTH, 30));
        dialogWpOpacityValLabel = new JLabel("25%");
        dialogWpOpacitySlider.addChangeListener(e -> {
            dialogWpOpacityValLabel.setText(dialogWpOpacitySlider.getValue() + "%");
            dialogWpOpacitySlider.repaint();
            AreaWallpaperState state = areaWallpaperStates.computeIfAbsent(currentSelectedDialogArea, k -> new AreaWallpaperState());
            state.opacity = dialogWpOpacitySlider.getValue();
            if (dialogWpPreviewCard != null) dialogWpPreviewCard.repaint();
        });
        form.add(dialogWpOpacitySlider, gbc);

        // 7. 底部垂直弹性填充，吸收多余高度，避免表单垂直居中
        gbc.gridx = 0;
        gbc.gridy = 6;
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
                    boolean hasDialogWp = AreaWallpaperRenderer.forArea(AreaType.DIALOG).hasWallpaper();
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
            g2.clip(new RoundRectangle2D.Float(r.x + 1, r.y + 1, r.width - 2, r.height - 2, 7, 7));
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

            float maskAlpha = Math.clamp(1.0f - (effectiveOpacity / 100.0f), 0.0f, 1.0f);
            if (maskAlpha > 0.01f) {
                int alpha = Math.min(255, Math.round(maskAlpha * 255));
                g2.setColor(new Color(cardBg.getRed(), cardBg.getGreen(), cardBg.getBlue(), alpha));
                g2.fillRect(r.x, r.y, r.width, r.height);
            }
            g2.setClip(oldClip);
        }

        // 2. 内部拟真骨架
        g2.clip(new RoundRectangle2D.Float(r.x + 1, r.y + 1, r.width - 2, r.height - 2, 7, 7));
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
            final String targetPath = path;
            AppExecutors.io().execute(() -> {
                try {
                    File f = new File(targetPath);
                    BufferedImage img = (f.exists() && f.isFile())
                            ? ImageDecodeUtils.decodeDownsampled(f, ImageDecodeUtils.PREVIEW_MAX_DIMENSION)
                            : null;
                    SwingUtilities.invokeLater(() -> {
                        if (!isDisplayable()) {
                            if (img != null) {
                                img.flush();
                            }
                            return;
                        }
                        BufferedImage old = state.previewImg;
                        state.previewImg = img;
                        if (old != null && old != img) {
                            old.flush();
                        }
                        if (areaWpPreviewCard != null) {
                            areaWpPreviewCard.repaint();
                        }
                        if (dialogWpPreviewCard != null) {
                            dialogWpPreviewCard.repaint();
                        }
                    });
                } catch (Throwable ex) {
                    SwingUtilities.invokeLater(() -> {
                        BufferedImage old = state.previewImg;
                        state.previewImg = null;
                        if (old != null) {
                            old.flush();
                        }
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
            BufferedImage old = state.previewImg;
            state.previewImg = null;
            if (old != null) {
                old.flush();
            }
            if (areaWpPreviewCard != null) {
                areaWpPreviewCard.repaint();
            }
            if (dialogWpPreviewCard != null) {
                dialogWpPreviewCard.repaint();
            }
        }
    }

    /**
     * 构建「导入主题包」按钮组件，支持一键选取包含多区域壁纸的套图文件夹
     */
    private JButton createImportThemePackageButton() {
        JButton btn = new JButton(I18nUtils.getString(I18nKeys.SETTINGS_BTN_IMPORT_THEME_PACKAGE));
        btn.setFont(FontUtils.getUIFont(Font.PLAIN, 12f));
        btn.putClientProperty(FlatClientProperties.STYLE, "borderWidth: 1; default.borderWidth: 1; arc: 8; margin: 2,12,2,12;");
        btn.setOpaque(false);
        btn.setFocusable(false);
        btn.setCursor(Cursor.getPredefinedCursor(Cursor.HAND_CURSOR));
        btn.setToolTipText(I18nUtils.getString(I18nKeys.SETTINGS_WALLPAPER_TOOLTIP_IMPORT_SUITE));
        btn.addActionListener(e -> handleImportThemePackage());
        return btn;
    }

    /**
     * 构建遵循「导入主题包」统一视觉标准的操作按钮，支持方案 A 水晶玻璃微透与圆角边距规范。
     */
    private JButton createActionButton(String text, boolean isDefault) {
        JButton btn = new JButton(text);
        btn.setFont(FontUtils.getUIFont(isDefault ? Font.BOLD : Font.PLAIN, 12.5f));
        btn.putClientProperty(FlatClientProperties.STYLE, "borderWidth: 1; default.borderWidth: 1; arc: 8; margin: 2,14,2,14;");
        btn.setOpaque(false);
        btn.setFocusable(false);
        btn.setCursor(Cursor.getPredefinedCursor(Cursor.HAND_CURSOR));
        if (isDefault) {
            btn.putClientProperty("JButton.buttonType", "default");
        }
        return btn;
    }

    /**
     * 响应点击导入主题包，弹出系统文件夹选择器
     */
    private void handleImportThemePackage() {
        File initialDir = lastThemePackageDirectory;
        if (initialDir == null || !initialDir.isDirectory()) {
            File desktop = new File(System.getProperty("user.home"), "Desktop");
            initialDir = desktop.exists() && desktop.isDirectory() ? desktop : new File(System.getProperty("user.home"));
        }
        JFileChooser chooser = createThemePackageFileChooser(initialDir);
        if (chooser.showOpenDialog(this) == JFileChooser.APPROVE_OPTION) {
            File selectedDir = chooser.getSelectedFile();
            if (selectedDir != null && selectedDir.isDirectory()) {
                lastThemePackageDirectory = selectedDir;
                ThemePackageImporter.ThemePackageMatchResult result = ThemePackageImporter.parseDirectory(selectedDir);
                if (result == null || !result.isStrictValid()) {
                    String failureMsg = result != null ? result.buildValidationFailureMessage()
                            : I18nUtils.getString(I18nKeys.SETTINGS_MSG_IMPORT_THEME_NO_MATCH);
                    JOptionPane.showMessageDialog(
                            this,
                            failureMsg,
                            I18nUtils.getString(I18nKeys.SETTINGS_TITLE_IMPORT_THEME_FAILED, "主题包校验未通过"),
                            JOptionPane.WARNING_MESSAGE
                    );
                    return;
                }

                // 校验完全通过，执行一键应用
                applyThemePackage(selectedDir);

                JOptionPane.showMessageDialog(
                        this,
                        result.buildSuccessMessage(),
                        I18nUtils.getString(I18nKeys.SETTINGS_TITLE_IMPORT_THEME_SUCCESS),
                        JOptionPane.INFORMATION_MESSAGE
                );
            }
        }
    }

    /**
     * 构建带有磨砂玻璃底色和弹框主题的文件夹选择器
     */
    private JFileChooser createThemePackageFileChooser(File initialDir) {
        JFileChooser chooser = new JFileChooser(initialDir) {
            @Override
            protected JDialog createDialog(Component parent) throws HeadlessException {
                JDialog dialog = super.createDialog(parent);
                DialogWallpaperSupport.install(dialog);
                dialog.validate();
                return dialog;
            }
        };
        chooser.setDialogTitle(I18nUtils.getString(I18nKeys.SETTINGS_TITLE_IMPORT_THEME_CHOOSER));
        chooser.setFileSelectionMode(JFileChooser.DIRECTORIES_ONLY);
        chooser.setAcceptAllFileFilterUsed(false);
        return chooser;
    }

    /**
     * 智能解析并一键应用主题包壁纸到所有匹配区域
     *
     * @param selectedDir 主题包文件夹
     * @return 匹配应用结果对象
     */
    public ThemePackageImporter.ThemePackageMatchResult applyThemePackage(File selectedDir) {
        ThemePackageImporter.ThemePackageMatchResult result = ThemePackageImporter.parseDirectory(selectedDir);
        if (result == null || !result.isStrictValid()) {
            return result;
        }

        // 1. 批量更新各区域内存配置并异步刷新预览图
        for (Map.Entry<AreaType, File> entry : result.getMatchedFiles().entrySet()) {
            AreaType area = entry.getKey();
            String path = entry.getValue().getAbsolutePath();
            AreaWallpaperState state = areaWallpaperStates.computeIfAbsent(area, k -> new AreaWallpaperState());
            state.path = path;
            updateAreaWallpaperPreview(area, path);

            // 若匹配到终端工作区，同步更新向后兼容的终端壁纸组件
            if (area == AreaType.TERMINAL) {
                if (wallpaperPathField != null) {
                    wallpaperPathField.setText(path);
                }
                updateWallpaperPreview(path);
            }
        }

        // 2. 刷新主体面板当前正在编辑的表单项
        if (currentSelectedArea != null) {
            AreaWallpaperState curMainState = areaWallpaperStates.get(currentSelectedArea);
            if (curMainState != null && areaWpPathField != null) {
                areaWpPathField.setText(curMainState.path);
            }
        }

        // 3. 刷新弹框面板当前正在编辑的表单项
        if (currentSelectedDialogArea != null) {
            AreaWallpaperState curDlgState = areaWallpaperStates.get(currentSelectedDialogArea);
            if (curDlgState != null && dialogWpPathField != null) {
                dialogWpPathField.setText(curDlgState.path);
            }
        }

        // 4. 重绘微缩预览画板（所见即所得即时渲染）
        if (areaWpPreviewCard != null) {
            areaWpPreviewCard.repaint();
        }
        if (dialogWpPreviewCard != null) {
            dialogWpPreviewCard.repaint();
        }
        DialogWallpaperSupport.syncContainerOpacityForWallpaper(getContentPane());
        getContentPane().repaint();

        return result;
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
                    boolean hasDialogWp = AreaWallpaperRenderer.forArea(AreaType.DIALOG).hasWallpaper();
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
            g2.clip(new RoundRectangle2D.Float(r.x + 1, r.y + 1, r.width - 2, r.height - 2, 7, 7));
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

            float maskAlpha = Math.clamp(1.0f - (effectiveOpacity / 100.0f), 0.0f, 1.0f);
            if (maskAlpha > 0.01f) {
                int alpha = Math.min(255, Math.round(maskAlpha * 255));
                g2.setColor(new Color(cardBg.getRed(), cardBg.getGreen(), cardBg.getBlue(), alpha));
                g2.fillRect(r.x, r.y, r.width, r.height);
            }
            g2.setClip(oldClip);
        }

        // 3. 绘制区块内的拟真 UI 骨架与空间方位标题（左 / 中 / 右 / 下）
        g2.clip(new RoundRectangle2D.Float(r.x + 1, r.y + 1, r.width - 2, r.height - 2, 7, 7));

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

    public SystemGeneralSettingsPanel getSystemGeneralSettingsPanel() {
        return systemGeneralSettingsPanel;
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
        termFontSizeSelectBtn.setPreferredSize(new Dimension(STANDARD_FIELD_WIDTH, 30));
        termFontSizeSelectBtn.setMinimumSize(new Dimension(STANDARD_FIELD_WIDTH, 30));
        termFontSizeSelectBtn.setPopupDirection(DropdownSelectButton.PopupDirection.DOWN);
        form.add(termFontSizeSelectBtn, gbc);

        // 2. 光标样式
        gbc.gridx = 0;
        gbc.gridy = 3;
        gbc.gridwidth = 2;
        gbc.fill = GridBagConstraints.HORIZONTAL;
        gbc.weightx = 1.0;
        gbc.insets = new Insets(18, 0, 8, 0);
        form.add(new TitledSeparator(I18nUtils.getString(I18nKeys.SETTINGS_SECTION_CURSOR_STYLE)), gbc);

        gbc.gridy = 4;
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
        cursorShapeSelectBtn.setPreferredSize(new Dimension(STANDARD_FIELD_WIDTH, 30));
        cursorShapeSelectBtn.setMinimumSize(new Dimension(STANDARD_FIELD_WIDTH, 30));
        cursorShapeSelectBtn.setPopupDirection(DropdownSelectButton.PopupDirection.DOWN);
        form.add(cursorShapeSelectBtn, gbc);

        gbc.gridx = 0;
        gbc.gridy = 5;
        gbc.gridwidth = 2;
        gbc.insets = new Insets(6, 0, 6, 12);
        cursorBlinkCheckBox = new JCheckBox(I18nUtils.getString(I18nKeys.SETTINGS_LABEL_CURSOR_BLINK));
        cursorBlinkCheckBox.setFont(FontUtils.getUIFont(Font.PLAIN, LABEL_FONT_SIZE));
        cursorBlinkCheckBox.setOpaque(false);
        form.add(cursorBlinkCheckBox, gbc);

        // 3. 终端背景壁纸
        gbc.gridx = 0;
        gbc.gridy = 6;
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
        wallpaperBrowseBtn.setMinimumSize(new Dimension(64, 30));
        wallpaperBrowseBtn.setMaximumSize(new Dimension(Integer.MAX_VALUE, 30));
        wallpaperBrowseBtn.putClientProperty(FlatClientProperties.STYLE, "arc: 6; margin: 2,6,2,6;");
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
        wallpaperClearBtn.setMinimumSize(new Dimension(64, 30));
        wallpaperClearBtn.setMaximumSize(new Dimension(Integer.MAX_VALUE, 30));
        wallpaperClearBtn.putClientProperty(FlatClientProperties.STYLE, "arc: 6; margin: 2,6,2,6;");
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

        JPanel wpBtns = new JPanel(new GridLayout(1, 2, 6, 0));
        wpBtns.setOpaque(false);
        wpBtns.setPreferredSize(new Dimension(134, 30));
        wpBtns.setMinimumSize(new Dimension(134, 30));
        wpBtns.setMaximumSize(new Dimension(134, 30));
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

        // 3.3 壁纸不透明度 (滑块居中显示百分比，满宽 320px 右对齐)
        gbc.gridx = 0;
        gbc.gridy = 11;
        form.add(createFormLabel(I18nUtils.getString(I18nKeys.SETTINGS_LABEL_WALLPAPER_OPACITY)), gbc);

        gbc.gridx = 1;
        wallpaperOpacitySlider = new JSlider(5, 95, 25);
        wallpaperOpacitySlider.setUI(new AlignedSliderUI(true));
        wallpaperOpacitySlider.setOpaque(false);
        wallpaperOpacitySlider.setPreferredSize(new Dimension(STANDARD_FIELD_WIDTH, 30));
        wallpaperOpacitySlider.setMinimumSize(new Dimension(STANDARD_FIELD_WIDTH, 30));
        wallpaperOpacitySlider.setMaximumSize(new Dimension(STANDARD_FIELD_WIDTH, 30));
        wallpaperOpacityValLabel = new JLabel("25%");
        wallpaperOpacitySlider.addChangeListener(e -> {
            wallpaperOpacityValLabel.setText(wallpaperOpacitySlider.getValue() + "%");
            wallpaperOpacitySlider.repaint();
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
        form.add(wallpaperOpacitySlider, gbc);

        // 3.4 预览卡片 (右边缘与上方控件 698px 基准线严格右对齐)
        gbc.gridx = 0;
        gbc.gridy = 11;
        gbc.gridwidth = 2;
        gbc.fill = GridBagConstraints.NONE;
        gbc.weightx = 0;
        gbc.insets = new Insets(4, 0, 10, 12);
        wallpaperPreviewCard = createWallpaperPreviewCard();
        form.add(wallpaperPreviewCard, gbc);

        // 4. 终端文本选区效果
        gbc.gridx = 0;
        gbc.gridy = 12;
        gbc.gridwidth = 2;
        gbc.fill = GridBagConstraints.HORIZONTAL;
        gbc.weightx = 1.0;
        gbc.insets = new Insets(18, 0, 8, 0);
        form.add(new TitledSeparator(I18nUtils.getString(I18nKeys.SETTINGS_SECTION_TERMINAL_SELECTION)), gbc);

        // 4.1 选区策略模式
        gbc.gridy = 13;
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
        selectionModeSelectBtn.addSelectionListener(item -> updateSelectionControlsState());
        form.add(selectionModeSelectBtn, gbc);

        // 4.2 自定义背景颜色选择
        gbc.gridx = 0;
        gbc.gridy = 14;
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
                if (selectionModeSelectBtn != null && selectionModeSelectBtn.getSelectedIndex() != 4) {
                    selectionModeSelectBtn.setSelectedIndex(4);
                }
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

        // 4.3 选区透明度 (滑块居中显示百分比，满宽 320px 右对齐)
        gbc.gridx = 0;
        gbc.gridy = 15;
        form.add(createFormLabel(I18nUtils.getString(I18nKeys.SETTINGS_LABEL_SELECTION_OPACITY)), gbc);

        gbc.gridx = 1;
        selectionOpacitySlider = new JSlider(5, 100, 65);
        selectionOpacitySlider.setUI(new AlignedSliderUI(true));
        selectionOpacitySlider.setOpaque(false);
        selectionOpacitySlider.setCursor(Cursor.getPredefinedCursor(Cursor.HAND_CURSOR));
        selectionOpacitySlider.setPreferredSize(new Dimension(STANDARD_FIELD_WIDTH, 30));
        selectionOpacitySlider.setMinimumSize(new Dimension(STANDARD_FIELD_WIDTH, 30));
        selectionOpacitySlider.setMaximumSize(new Dimension(STANDARD_FIELD_WIDTH, 30));
        selectionOpacityValLabel = new JLabel("65%");
        selectionOpacitySlider.addChangeListener(e -> {
            selectionOpacityValLabel.setText(selectionOpacitySlider.getValue() + "%");
            selectionOpacitySlider.repaint();
            if (!isUpdatingSelectionPreset) {
                if (selectionModeSelectBtn != null && selectionModeSelectBtn.getSelectedIndex() != 4) {
                    selectionModeSelectBtn.setSelectedIndex(4);
                }
            }
            if (selectionPreviewCard != null) {
                selectionPreviewCard.repaint();
            }
        });
        form.add(selectionOpacitySlider, gbc);

        // 4.4 预览卡片 (右边缘与上方控件 698px 基准线严格右对齐)
        gbc.gridx = 0;
        gbc.gridy = 16;
        gbc.gridwidth = 2;
        gbc.fill = GridBagConstraints.NONE;
        gbc.weightx = 0;
        gbc.insets = new Insets(4, 0, 10, 12);
        selectionPreviewCard = createSelectionPreviewCard();
        form.add(selectionPreviewCard, gbc);

        // 5. 智能辅助与输出语法高亮
        gbc.gridx = 0;
        gbc.gridy = 17;
        gbc.gridwidth = 2;
        gbc.fill = GridBagConstraints.HORIZONTAL;
        gbc.weightx = 1.0;
        gbc.insets = new Insets(18, 0, 8, 0);
        form.add(new TitledSeparator(I18nUtils.getString(I18nKeys.SETTINGS_SECTION_TERMINAL_ASSIST)), gbc);

        gbc.gridy = 18;
        gbc.fill = GridBagConstraints.NONE;
        gbc.weightx = 0;
        gbc.insets = new Insets(6, 0, 6, 12);
        inlineAutocompleteCheckBox = new JCheckBox(I18nUtils.getString(I18nKeys.SETTINGS_LABEL_INLINE_AUTOCOMPLETE));
        inlineAutocompleteCheckBox.setFont(FontUtils.getUIFont(Font.PLAIN, LABEL_FONT_SIZE));
        inlineAutocompleteCheckBox.setOpaque(false);
        form.add(inlineAutocompleteCheckBox, gbc);

        gbc.gridy = 19;
        gbc.insets = new Insets(6, 0, 6, 12);
        keywordHighlightCheckBox = new JCheckBox(I18nUtils.getString(I18nKeys.SETTINGS_LABEL_KEYWORD_HIGHLIGHT));
        keywordHighlightCheckBox.setFont(FontUtils.getUIFont(Font.PLAIN, LABEL_FONT_SIZE));
        keywordHighlightCheckBox.setOpaque(false);
        form.add(keywordHighlightCheckBox, gbc);

        gbc.gridy = 20;
        gbc.insets = new Insets(6, 0, 6, 12);
        mmapScrollbackCheckBox = new JCheckBox(I18nUtils.getString(I18nKeys.SETTINGS_TERMINAL_MMAP_SCROLLBACK));
        mmapScrollbackCheckBox.setFont(FontUtils.getUIFont(Font.PLAIN, LABEL_FONT_SIZE));
        mmapScrollbackCheckBox.setOpaque(false);
        mmapScrollbackCheckBox.addActionListener(e -> {
            if (mmapScrollbackSizeSelectBtn != null) {
                mmapScrollbackSizeSelectBtn.setEnabled(mmapScrollbackCheckBox.isSelected());
            }
        });
        form.add(mmapScrollbackCheckBox, gbc);

        gbc.gridx = 0;
        gbc.gridy = 21;
        gbc.gridwidth = 1;
        gbc.fill = GridBagConstraints.NONE;
        gbc.weightx = 0;
        gbc.insets = new Insets(6, 22, 6, 12);
        form.add(createFormLabel(I18nUtils.getString(I18nKeys.SETTINGS_TERMINAL_MMAP_SCROLLBACK_SIZE)), gbc);

        gbc.gridx = 1;
        mmapScrollbackSizeSelectBtn = new DropdownSelectButton<>(item -> item != null ? item + " MB" : "");
        mmapScrollbackSizeSelectBtn.addItem(2);
        mmapScrollbackSizeSelectBtn.addItem(4);
        mmapScrollbackSizeSelectBtn.addItem(8);
        mmapScrollbackSizeSelectBtn.addItem(16);
        mmapScrollbackSizeSelectBtn.addItem(32);
        mmapScrollbackSizeSelectBtn.addItem(64);
        mmapScrollbackSizeSelectBtn.addItem(128);
        mmapScrollbackSizeSelectBtn.addItem(256);
        mmapScrollbackSizeSelectBtn.setPreferredSize(new Dimension(STANDARD_FIELD_WIDTH, 30));
        mmapScrollbackSizeSelectBtn.setMinimumSize(new Dimension(STANDARD_FIELD_WIDTH, 30));
        mmapScrollbackSizeSelectBtn.setPopupDirection(DropdownSelectButton.PopupDirection.DOWN);
        form.add(mmapScrollbackSizeSelectBtn, gbc);

        gbc.gridx = 0;
        gbc.gridy = 22;
        gbc.gridwidth = 2;
        gbc.insets = new Insets(6, 0, 6, 12);
        aiErrorInterceptCheckBox = new JCheckBox(I18nUtils.getString(I18nKeys.SETTINGS_TERMINAL_AI_ERROR_INTERCEPT));
        aiErrorInterceptCheckBox.setFont(FontUtils.getUIFont(Font.PLAIN, LABEL_FONT_SIZE));
        aiErrorInterceptCheckBox.setOpaque(false);
        form.add(aiErrorInterceptCheckBox, gbc);

        // 6. 底部垂直弹性填充，吸收多余高度，避免表单垂直居中
        gbc.gridx = 0;
        gbc.gridy = 23;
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
        if (selectionColorBtn != null) selectionColorBtn.setEnabled(true);
        if (selectionOpacitySlider != null) selectionOpacitySlider.setEnabled(true);

        if (!isCustom) {
            int targetOpacity = switch (idx) {
                case 1 -> 65; // IDEA_BLUE
                case 2 -> 45; // CYAN_BLUE
                case 3 -> 22; // FROST_WHITE
                default -> 65; // AUTO
            };
            isUpdatingSelectionPreset = true;
            try {
                if (selectionOpacitySlider != null) selectionOpacitySlider.setValue(targetOpacity);
                if (selectionOpacityValLabel != null) {
                    selectionOpacityValLabel.setText(targetOpacity + "%");
                }
            } finally {
                isUpdatingSelectionPreset = false;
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

    private int computeStandardPreviewCardWidth(Component card, Component targetControl) {
        int fallback = STANDARD_LABEL_WIDTH + 12 + STANDARD_FIELD_WIDTH; // 130 + 12 + 320 = 462
        if (targetControl == null || card == null || targetControl.getParent() == null) {
            return fallback;
        }
        int targetX = targetControl.getX();
        int targetW = targetControl.getWidth();
        int cardX = card.getX();
        if (targetX > 0 && targetW > 0) {
            return (targetX + targetW) - cardX;
        }
        return fallback;
    }

    private JPanel createSelectionPreviewCard() {
        JPanel card = new JPanel() {
            @Override
            public Dimension getPreferredSize() {
                int w = computeStandardPreviewCardWidth(this, selectionOpacitySlider);
                return new Dimension(w, 78);
            }

            @Override
            public Dimension getMinimumSize() {
                return getPreferredSize();
            }

            @Override
            protected void paintComponent(Graphics g) {
                super.paintComponent(g);
                Graphics2D g2 = (Graphics2D) g.create();
                Shape oldClip = g2.getClip();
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
                        g2.clip(new RoundRectangle2D.Float(1, 1, w - 2, h - 2, 7, 7));
                        try {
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
                                float maskAlpha = Math.clamp(1.0f - (val / 100.0f), 0.0f, 1.0f);
                                if (maskAlpha > 0.01f) {
                                    int alpha = Math.min(255, Math.round(maskAlpha * 255));
                                    g2.setColor(new Color(panelBg.getRed(), panelBg.getGreen(), panelBg.getBlue(), alpha));
                                    g2.fillRect(0, 0, w, h);
                                }
                            }
                        } finally {
                            g2.setClip(oldClip);
                        }
                    }

                    // 3. 边框 (恢复原始剪裁区，严禁设为 null 破坏 JViewport 视口限制)
                    g2.setClip(oldClip);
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
        card.setOpaque(false);
        return card;
    }

    private JPanel createWallpaperPreviewCard() {
        JPanel card = new JPanel() {
            @Override
            public Dimension getPreferredSize() {
                int w = computeStandardPreviewCardWidth(this, wallpaperOpacitySlider);
                return new Dimension(w, 75);
            }

            @Override
            public Dimension getMinimumSize() {
                return getPreferredSize();
            }

            @Override
            protected void paintComponent(Graphics g) {
                super.paintComponent(g);
                Graphics2D g2 = (Graphics2D) g.create();
                Shape oldClip = g2.getClip();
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
                        g2.clip(new RoundRectangle2D.Float(1, 1, w - 2, h - 2, 7, 7));
                        try {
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
                                float maskAlpha = Math.clamp(1.0f - (val / 100.0f), 0.0f, 1.0f);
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
                        } finally {
                            g2.setClip(oldClip);
                        }
                    } else {
                        g2.setColor(UIManager.getColor("Label.disabledForeground"));
                        g2.setFont(FontUtils.getUIFont(Font.PLAIN, 11f));
                        FontMetrics fm = g2.getFontMetrics();
                        String txt = "无壁纸";
                        g2.drawString(txt, (w - fm.stringWidth(txt)) / 2, (h + fm.getAscent() - fm.getDescent()) / 2);
                    }
                } finally {
                    g2.setClip(oldClip);
                    g2.dispose();
                }
            }
        };
        card.setOpaque(false);
        return card;
    }

    private void updateWallpaperPreview(String path) {
        if (path != null && !path.isBlank()) {
            final String targetPath = path;
            AppExecutors.io().execute(() -> {
                try {
                    File f = new File(targetPath);
                    BufferedImage img = (f.exists() && f.isFile())
                            ? ImageDecodeUtils.decodeDownsampled(f, ImageDecodeUtils.PREVIEW_MAX_DIMENSION)
                            : null;
                    SwingUtilities.invokeLater(() -> {
                        if (!isDisplayable()) {
                            if (img != null) {
                                img.flush();
                            }
                            return;
                        }
                        BufferedImage old = this.previewImageCache;
                        this.previewImageCache = img;
                        if (old != null && old != img) {
                            old.flush();
                        }
                        if (wallpaperPreviewCard != null) {
                            wallpaperPreviewCard.repaint();
                        }
                        if (selectionPreviewCard != null) {
                            selectionPreviewCard.repaint();
                        }
                    });
                } catch (Throwable ex) {
                    SwingUtilities.invokeLater(() -> {
                        BufferedImage old = this.previewImageCache;
                        this.previewImageCache = null;
                        if (old != null) {
                            old.flush();
                        }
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
            BufferedImage old = this.previewImageCache;
            this.previewImageCache = null;
            if (old != null) {
                old.flush();
            }
            if (wallpaperPreviewCard != null) {
                wallpaperPreviewCard.repaint();
            }
            if (selectionPreviewCard != null) {
                selectionPreviewCard.repaint();
            }
        }
    }

    public TerminalConnectionSettingsPanel getTerminalConnectionSettingsPanel() {
        return terminalConnectionSettingsPanel;
    }

    public JavaRuntimeSettingsPanel getJavaRuntimeSettingsPanel() {
        return javaRuntimeSettingsPanel;
    }

    public ScriptEditorSettingsPanel getScriptEditorSettingsPanel() {
        return scriptEditorSettingsPanel;
    }

    public McpSettingsPanel getMcpSettingsPanel() {
        return mcpSettingsPanel;
    }

    public static class KeymapEntry extends KeymapSettingsPanel.KeymapEntry {
        public KeymapEntry(String categoryKey, String actionKey, String macShortcut, String winShortcut, String keywords) {
            super(categoryKey, actionKey, macShortcut, winShortcut, keywords);
        }
    }

    public static class KeymapBadgeRenderer extends KeymapSettingsPanel.KeymapBadgeRenderer {
        public KeymapBadgeRenderer() {
            super();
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
                boolean hasWp = AreaWallpaperRenderer.forArea(AreaType.DIALOG).hasWallpaper();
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

    private static List<KeymapSettingsPanel.KeymapEntry> buildAllKeymapEntries() {
        return KeymapSettingsPanel.buildAllKeymapEntries();
    }

    public KeymapSettingsPanel getKeymapSettingsPanel() {
        return keymapSettingsPanel;
    }

    public AboutSettingsPanel getAboutSettingsPanel() {
        return aboutSettingsPanel;
    }

    public ImportExportSettingsPanel getImportExportSettingsPanel() {
        return importExportSettingsPanel;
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

    private AppConfig loadConfig() {
        try {
            ConfigRepository repo = AppContext.getService(ConfigRepository.class);
            if (repo != null) {
                return repo.loadConfig();
            }
        } catch (Throwable ignored) {
        }
        return new AppConfig();
    }

    private void saveConfig(AppConfig config) {
        try {
            ConfigRepository repo = AppContext.getService(ConfigRepository.class);
            if (repo != null) {
                repo.saveConfig(config);
            }
        } catch (Throwable t) {
            log.error("保存配置失败: {}", t.getMessage());
        }
    }

    /**
     * 运行时数据加载
     */
    private void initData() {
        loadControlsFromConfig(loadConfig());

        // 默认选中第一项并建立初始未改动基线
        selectFirstNode();
        refreshBaselineSnapshot();
    }

    private void loadControlsFromConfig(AppConfig config) {
        if (config == null) {
            config = new AppConfig();
        }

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
        currentGlobalSelectionColorHex = config.getSelectionColor();
        currentGlobalSelectionOpacity = config.getSelectionOpacity();
        syncGlobalSelectionControls();
        if (iconColorSettingsSection != null) {
            iconColorSettingsSection.loadFromConfig(config);
        }

        // 2. 系统
        if (systemGeneralSettingsPanel != null) {
            systemGeneralSettingsPanel.loadFromConfig(config);
        }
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
        if (mmapScrollbackSizeSelectBtn != null) {
            int mb = config.getTerminalMmapScrollbackMaxMb();
            if (mb <= 0) mb = AppConstants.DEFAULT_MMAP_SCROLLBACK_MB;
            boolean found = false;
            for (int i = 0; i < mmapScrollbackSizeSelectBtn.getItemCount(); i++) {
                if (Integer.valueOf(mb).equals(mmapScrollbackSizeSelectBtn.getItemAt(i))) {
                    found = true;
                    break;
                }
            }
            if (!found) {
                mmapScrollbackSizeSelectBtn.addItem(mb);
            }
            mmapScrollbackSizeSelectBtn.setSelectedItem(mb);
            mmapScrollbackSizeSelectBtn.setEnabled(config.isTerminalMmapScrollbackEnabled());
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
        if (terminalConnectionSettingsPanel != null) {
            terminalConnectionSettingsPanel.loadFromConfig(config);
        }

        // 5. Java 环境
        if (javaRuntimeSettingsPanel != null) {
            javaRuntimeSettingsPanel.loadFromConfig(config);
        }

        // 6. 脚本编辑器与剧本策略
        if (scriptEditorSettingsPanel != null) {
            scriptEditorSettingsPanel.loadFromConfig(config);
        }

        // 6.1 MCP 服务
        if (mcpSettingsPanel != null) {
            mcpSettingsPanel.loadFromConfig(config);
        }
        if (cloudSyncSettingsPanel != null) {
            cloudSyncSettingsPanel.loadFromConfig(config);
        }
    }

    private void selectFirstNode() {
        suppressNavDirtyPrompt = true;
        try {
            if (navTree.getRowCount() > 1) {
                navTree.setSelectionRow(1);
            } else if (navTree.getRowCount() > 0) {
                navTree.setSelectionRow(0);
            }
        } finally {
            suppressNavDirtyPrompt = false;
        }
    }

    private void refreshBaselineSnapshot() {
        this.baselineComparableConfig = captureComparableConfig();
        this.settingsBaselineReady = true;
    }

    /**
     * 当云同步面板后台自动探测并回填本机 Git 路径/作者信息时，同步刷新云同步基线（避免无修改时误判为脏状态）。
     */
    private void refreshCloudSyncBaselineIfUnmodified() {
        if (!settingsBaselineReady || baselineComparableConfig == null) {
            return;
        }
        AppConfig current = captureComparableConfig();
        if (current.getCloudSync() != null && baselineComparableConfig.getCloudSync() != null) {
            CloudSyncConfig baseSync = baselineComparableConfig.getCloudSync();
            CloudSyncConfig curSync = current.getCloudSync();
            if (baseSync.getGitExecutablePath().isBlank() && !curSync.getGitExecutablePath().isBlank()) {
                baseSync.setGitExecutablePath(curSync.getGitExecutablePath());
            }
            if (baseSync.getGitAuthorName().isBlank() && !curSync.getGitAuthorName().isBlank()) {
                baseSync.setGitAuthorName(curSync.getGitAuthorName());
            }
            if (baseSync.getGitAuthorEmail().isBlank() && !curSync.getGitAuthorEmail().isBlank()) {
                baseSync.setGitAuthorEmail(curSync.getGitAuthorEmail());
            }
        }
    }

    /**
     * 当右侧 MCP 服务面板或外部配置热更新同步审批策略/启停状态时，同步刷新设置基线，避免误判为未保存修改。
     */
    private void syncMcpBaselineIfReady(McpConfig updatedMcp) {
        if (!settingsBaselineReady || baselineComparableConfig == null || updatedMcp == null) {
            return;
        }
        McpConfig baseMcp = baselineComparableConfig.getMcp();
        if (baseMcp != null) {
            baseMcp.setSecurityPolicy(updatedMcp.getSecurityPolicy());
            baseMcp.setEnabled(updatedMcp.isEnabled());
            baseMcp.setLanScanToolEnabled(updatedMcp.isLanScanToolEnabled());
        }
    }

    /**
     * 检测当前设置页面表单是否存在尚未应用的配置修改（按当前所在标题分类精确比对）。
     */
    public boolean hasUnsavedChanges() {
        if (!settingsBaselineReady || baselineComparableConfig == null) {
            return false;
        }
        if (lastSelectedCardKey != null && !lastSelectedCardKey.isBlank()) {
            return hasUnsavedChangesForCard(lastSelectedCardKey);
        }
        return !Objects.equals(
                COMPARABLE_GSON.toJson(baselineComparableConfig),
                COMPARABLE_GSON.toJson(captureComparableConfig()));
    }

    /**
     * 精确检测指定设置标题卡片是否存在尚未应用的配置改动。
     */
    public boolean hasUnsavedChangesForCard(String cardKey) {
        if (!settingsBaselineReady || baselineComparableConfig == null || cardKey == null || cardKey.isBlank()) {
            return false;
        }
        AppConfig current = captureComparableConfig();
        String baseSlice = extractCardComparableSlice(baselineComparableConfig, cardKey);
        String curSlice = extractCardComparableSlice(current, cardKey);
        if (baseSlice == null || curSlice == null) {
            return false;
        }
        return !baseSlice.equals(curSlice);
    }

    private String extractCardComparableSlice(AppConfig cfg, String cardKey) {
        if (cfg == null || cardKey == null) {
            return null;
        }
        return switch (cardKey) {
            case CARD_APPEARANCE -> COMPARABLE_GSON.toJson(List.of(
                    nonNull(cfg.getTheme()), nonNull(cfg.getLanguage()),
                    nonNull(cfg.getUiFontFamily()), cfg.getUiFontSize(),
                    cfg.isCompactMode(), nonNull(cfg.getFrameBackgroundColor()),
                    cfg.getFrameBackgroundTransparency(), nonNull(cfg.getSelectionColor()),
                    cfg.getSelectionOpacity(), nonNull(cfg.getIconColor()),
                    cfg.getCustomIconColors()
            ));
            case CARD_AREA_WALLPAPERS -> {
                List<Object> vals = new ArrayList<>();
                for (AreaType area : new AreaType[]{AreaType.EXPLORER, AreaType.SYSTEM_INFO, AreaType.SFTP, AreaType.TERMINAL}) {
                    vals.add(nonNull(cfg.getAreaBackgroundImagePath(area)));
                    vals.add(nonNull(cfg.getAreaBackgroundStyle(area)));
                    vals.add(Math.round(cfg.getAreaBackgroundOpacity(area) * 100f));
                }
                yield COMPARABLE_GSON.toJson(vals);
            }
            case CARD_DIALOG_WALLPAPER -> {
                List<Object> vals = new ArrayList<>();
                for (AreaType area : new AreaType[]{AreaType.DIALOG, AreaType.POPUP_MENU, AreaType.FLOATING_POPOVER}) {
                    vals.add(nonNull(cfg.getAreaBackgroundImagePath(area)));
                    vals.add(nonNull(cfg.getAreaBackgroundStyle(area)));
                    vals.add(Math.round(cfg.getAreaBackgroundOpacity(area) * 100f));
                }
                yield COMPARABLE_GSON.toJson(vals);
            }
            case CARD_SYSTEM -> COMPARABLE_GSON.toJson(List.of(
                    cfg.isRestoreActiveSessions(), cfg.isConfirmExit(), cfg.isAutoCheckUpdate(),
                    cfg.getFileChooserHorizontalScrollSpeed()
            ));
            case CARD_TERMINAL_DISPLAY -> COMPARABLE_GSON.toJson(List.of(
                    nonNull(cfg.getTerminalFontFamily()), cfg.getTerminalFontSize(),
                    nonNull(cfg.getTerminalCursorShape()), cfg.isTerminalCursorBlink(),
                    cfg.isTerminalInlineAutocomplete(), cfg.isTerminalKeywordHighlight(),
                    cfg.isTerminalMmapScrollbackEnabled(), cfg.getTerminalMmapScrollbackMaxMb(),
                    cfg.isTerminalAiErrorInterceptEnabled(), nonNull(cfg.getTerminalSelectionMode()),
                    nonNull(cfg.getTerminalSelectionColor()), Math.round(cfg.getTerminalSelectionOpacity() * 100f)
            ));
            case CARD_TERMINAL_CONN -> COMPARABLE_GSON.toJson(List.of(
                    cfg.getDefaultPort(), cfg.getSshTimeoutSeconds(),
                    cfg.getSshKeepAliveInterval(), cfg.getSshIdleTimeoutMinutes(),
                    nonNull(cfg.getSshHostKeyPolicy())
            ));
            case CARD_JAVA_ENV -> COMPARABLE_GSON.toJson(nonNull(cfg.getJavaHome()));
            case CARD_SCRIPT_EDITOR -> COMPARABLE_GSON.toJson(List.of(
                    cfg.isClearAfterSend(), cfg.isAppendCR(),
                    nonNull(cfg.getCustomShfmtPath()), nonNull(cfg.getPlaybookFailurePolicy())
            ));
            case CARD_MCP_SERVER -> COMPARABLE_GSON.toJson(cfg.getMcp());
            case CARD_CLOUD_SYNC -> COMPARABLE_GSON.toJson(cfg.getCloudSync());
            default -> null;
        };
    }

    private static String nonNull(String s) {
        return s != null ? s : "";
    }

    /**
     * 注入未保存变更提示回调（供单元测试无头验证使用）。
     */
    public void setUnsavedChangesPromptHandler(Function<String, UnsavedChangesChoice> handler) {
        this.unsavedChangesPromptHandler = handler;
    }

    private UnsavedChangesChoice promptUnsavedChanges(String sectionTitle) {
        if (unsavedChangesPromptHandler != null) {
            UnsavedChangesChoice custom = unsavedChangesPromptHandler.apply(sectionTitle);
            return custom != null ? custom : UnsavedChangesChoice.CANCEL;
        }
        if (GraphicsEnvironment.isHeadless() || !isShowing()) {
            return UnsavedChangesChoice.DISCARD;
        }
        String titleDisplay = (sectionTitle != null && !sectionTitle.isBlank()) ? sectionTitle : "当前页面";
        boolean isEn = I18nUtils.isEnglish();
        String dialogTitle = isEn ? "Unapplied Settings Changes" : "未应用的设置变更";
        String message = isEn
                ? "Settings in \"" + titleDisplay + "\" have been modified. Apply changes before switching?"
                : "当前「" + titleDisplay + "」的设置内容已修改，是否先应用更改再切换？";
        Object[] options = isEn
                ? new Object[]{"Apply", "Discard", "Cancel"}
                : new Object[]{"应用", "放弃更改", "取消"};
        int result = JOptionPane.showOptionDialog(
                this,
                message,
                dialogTitle,
                JOptionPane.YES_NO_CANCEL_OPTION,
                JOptionPane.PLAIN_MESSAGE,
                null,
                options,
                options[0]
        );
        if (result == 0) {
            return UnsavedChangesChoice.APPLY;
        }
        if (result == 1) {
            return UnsavedChangesChoice.DISCARD;
        }
        return UnsavedChangesChoice.CANCEL;
    }

    /**
     * 运行时事件绑定
     */
    private void initEvents() {
        // 树选择事件（切换分类前检测当前标题设置是否有未应用改动，提示用户选择应用/放弃/取消）
        navTree.addTreeSelectionListener(e -> {
            TreePath path = e.getPath();
            if (path == null) return;
            DefaultMutableTreeNode node = (DefaultMutableTreeNode) path.getLastPathComponent();
            if (node == null || !(node.getUserObject() instanceof NavNodeUserObject userObj)) return;

            String targetCardKey = userObj.getCardKey();
            if (settingsBaselineReady && !suppressNavDirtyPrompt
                    && lastSelectedNavPath != null
                    && targetCardKey != null
                    && !targetCardKey.equals(lastSelectedCardKey)
                    && hasUnsavedChanges()) {
                UnsavedChangesChoice choice = promptUnsavedChanges(lastSelectedNavTitle);
                if (choice == UnsavedChangesChoice.CANCEL) {
                    suppressNavDirtyPrompt = true;
                    try {
                        navTree.setSelectionPath(lastSelectedNavPath);
                    } finally {
                        suppressNavDirtyPrompt = false;
                    }
                    return;
                } else if (choice == UnsavedChangesChoice.APPLY) {
                    SettingsSaveResult res = saveSettings(this);
                    if (res.restartNeeded()) {
                        promptRestart(res.themeChanged(), res.langChanged());
                    } else {
                        ToastUtils.showToast(this, I18nUtils.getString(I18nKeys.SETTINGS_TOAST_APPLIED));
                    }
                } else if (choice == UnsavedChangesChoice.DISCARD) {
                    AppConfig saved = loadConfig();
                    loadControlsFromConfig(saved);
                    ThemeUtils.applySelectionColors(saved);
                    IconUtils.applyIconColorConfig(saved);
                    repaintAllOpenWindows();
                    refreshBaselineSnapshot();
                }
            }

            lastSelectedNavPath = path;
            lastSelectedNavTitle = userObj.getTitle() != null ? userObj.getTitle() : "";
            lastSelectedCardKey = targetCardKey != null ? targetCardKey : "";

            // 更新顶部面包屑
            if (userObj.getParentCategory() != null) {
                breadcrumbLabel.setText(userObj.getParentCategory() + "  ›  " + userObj.getTitle());
            } else {
                breadcrumbLabel.setText(userObj.getTitle());
            }

            // 控制右上角「导入主题包」按钮的显隐：当且仅当进入「区域背景」（包含主体、弹框）分类时显示
            if (topImportThemeBtn != null) {
                boolean isAreaBg = CARD_AREA_WALLPAPERS.equals(userObj.getCardKey())
                        || CARD_DIALOG_WALLPAPER.equals(userObj.getCardKey());
                topImportThemeBtn.setVisible(isAreaBg);
                Container p = topImportThemeBtn.getParent();
                if (p != null) {
                    p.revalidate();
                    p.repaint();
                }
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

        // 恢复默认按钮
        restoreDefaultsBtn.addActionListener(e -> restoreDefaults());

        // 底部动作按钮
        addWindowListener(new WindowAdapter() {
            @Override
            public void windowClosing(WindowEvent e) {
                AppConfig saved = loadConfig();
                ThemeUtils.applySelectionColors(saved);
                IconUtils.applyIconColorConfig(saved);
                repaintAllOpenWindows();
            }
        });
        cancelBtn.addActionListener(e -> {
            AppConfig saved = loadConfig();
            ThemeUtils.applySelectionColors(saved);
            IconUtils.applyIconColorConfig(saved);
            repaintAllOpenWindows();
            dispose();
        });

        applyBtn.addActionListener(e -> {
            SettingsSaveResult res = saveSettings(this);
            if (res.restartNeeded()) {
                promptRestart(res.themeChanged(), res.langChanged());
            } else {
                ToastUtils.showToast(this, I18nUtils.getString(I18nKeys.SETTINGS_TOAST_APPLIED));
            }
            DialogWallpaperSupport.syncContainerOpacityForWallpaper(getContentPane());
            if (rightContentPanel != null) {
                rightContentPanel.revalidate();
                rightContentPanel.repaint();
            }
            getContentPane().repaint();
        });

        okBtn.addActionListener(e -> {
            SettingsSaveResult res = saveSettings(getOwner());
            if (res.restartNeeded()) {
                promptRestart(res.themeChanged(), res.langChanged());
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
        currentGlobalSelectionColorHex = "#2F64CA";
        currentGlobalSelectionOpacity = 100;
        syncGlobalSelectionControls();
        if (iconColorSettingsSection != null) {
            iconColorSettingsSection.resetDefaults();
        }
        if (systemGeneralSettingsPanel != null) {
            systemGeneralSettingsPanel.resetDefaults();
        }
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
        if (mmapScrollbackSizeSelectBtn != null) {
            mmapScrollbackSizeSelectBtn.setSelectedItem(AppConstants.DEFAULT_MMAP_SCROLLBACK_MB);
            mmapScrollbackSizeSelectBtn.setEnabled(true);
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
        if (terminalConnectionSettingsPanel != null) terminalConnectionSettingsPanel.resetDefaults();
        if (javaRuntimeSettingsPanel != null) javaRuntimeSettingsPanel.resetDefaults();
        if (scriptEditorSettingsPanel != null) scriptEditorSettingsPanel.resetDefaults();
        if (mcpSettingsPanel != null) mcpSettingsPanel.resetDefaults();
        if (cloudSyncSettingsPanel != null) cloudSyncSettingsPanel.resetDefaults();

        ToastUtils.showToast(this, I18nUtils.getString(I18nKeys.SETTINGS_TOAST_RESTORED));
    }

    public record SettingsSaveResult(boolean themeChanged, boolean langChanged) {
        public boolean restartNeeded() {
            // 主题切换已支持类似 IDEA 的实时无重启热生效；仅界面语言变更仍需重启应用
            return langChanged;
        }
    }

    @Override
    public void refreshTheme() {
        Color cardBg = ThemeUtils.getCardBackgroundColor();
        getContentPane().setBackground(cardBg);
        getRootPane().putClientProperty(FlatClientProperties.TITLE_BAR_BACKGROUND, cardBg);
        if (leftSidebarPanel != null) {
            leftSidebarPanel.setBackground(cardBg);
        }
        if (breadcrumbLabel != null) {
            breadcrumbLabel.setForeground(UIManager.getColor("Label.foreground"));
        }
        if (titleLabel != null) {
            titleLabel.setForeground(UIManager.getColor("Label.foreground"));
        }
        if (navTree != null) {
            navTree.repaint();
        }
        if (iconColorSettingsSection != null) {
            iconColorSettingsSection.refreshPreviewForTheme();
        }
        syncFrameTranslucencyControls();
        if (selectionPreviewCard != null) {
            selectionPreviewCard.repaint();
        }
        if (globalSelectionPreviewCard != null) {
            globalSelectionPreviewCard.repaint();
        }
        if (areaWpPreviewCard != null) {
            areaWpPreviewCard.repaint();
        }
        if (dialogWpPreviewCard != null) {
            dialogWpPreviewCard.repaint();
        }
        repaint();
    }

    private SettingsSaveResult saveSettings() {
        return saveSettings(this);
    }

    private SettingsSaveResult saveSettings(Window syncDialogOwner) {
        AppConfig config = loadConfig();

        boolean dark = themeSelectBtn.getSelectedIndex() == 0;
        String currentRunningTheme = ThemeUtils.getEffectiveTheme();
        String newTheme = dark ? AppConstants.THEME_DARK : AppConstants.THEME_LIGHT;
        boolean themeChanged = !newTheme.equalsIgnoreCase(currentRunningTheme);

        boolean en = langSelectBtn.getSelectedIndex() == 1;
        String currentRunningLang = I18nUtils.isEnglish() ? AppConstants.LANG_EN_US : AppConstants.LANG_ZH_CN;
        String newLang = en ? AppConstants.LANG_EN_US : AppConstants.LANG_ZH_CN;
        boolean langChanged = !newLang.equalsIgnoreCase(currentRunningLang);

        populateConfigFromForm(config, true);
        saveConfig(config);
        refreshBaselineSnapshot();

        if (themeChanged) {
            // 类似 IDEA 实时热切换深浅主题（含平滑过渡动画、全窗口 UI 刷新与 macOS NSAppearance 同步）
            ThemeUtils.switchThemeLive(newTheme, config);
        } else {
            ThemeUtils.applySelectionColors(config);
            IconUtils.applyIconColorConfig(config);
            repaintAllOpenWindows();
        }

        // 实时同步全局 SshClient 的心跳保活与客户端空闲超时策略（新建立会话即时生效）
        SshClientManager.syncConnectionProperties(config);

        // 实时同步嵌入式 MCP Server 启停状态与监听端口
        try {
            EmbeddedMcpHttpServer mcpServer = AppContext.getService(EmbeddedMcpHttpServer.class);
            if (mcpServer != null) {
                mcpServer.syncWithConfig(config.getMcp());
            }
        } catch (Throwable t) {
            log.debug("同步 MCP 服务配置异常: {}", t.getMessage());
        }

        // 重新加载全局字体缓存（使新开会话即时生效）
        FontUtils.reloadFonts();

        // 实时同步文件/文件夹选择器水平滚动速度缓存（无需重启立即生效）
        FileChooserScrollSupport.updateCachedSpeedPercent(
                config.getFileChooserHorizontalScrollSpeed());

        // 派发全局配置更新事件（供主窗口、工具栏、脚本编辑器即时响应紧凑排版与发送选项等）
        EventBusManager.post(new AppConfigChangedEvent(config));

        // 若语言发生变更，更新运行时 Locale 与 I18nUtils 缓存
        if (langChanged) {
            Locale targetLocale = en ? Locale.of("en", "US") : Locale.of("zh", "CN");
            I18nUtils.setLocale(targetLocale);
        }

        // 首次配置完成或拉取仓库信息后点击「应用/确定」，自动触发智能同步并在双端冲突时弹出冲突决策框
        if (cloudSyncSettingsPanel != null) {
            cloudSyncSettingsPanel.triggerInitialSyncIfNeeded(syncDialogOwner, config);
        }

        return new SettingsSaveResult(themeChanged, langChanged);
    }

    /**
     * 将设置表单各项值写入目标 {@link AppConfig}；当 {@code mutateUi} 为 false 时仅做只读快照，不修改 UI 状态。
     */
    private void populateConfigFromForm(AppConfig config, boolean mutateUi) {
        if (config == null) {
            return;
        }
        // 外观
        boolean dark = themeSelectBtn.getSelectedIndex() == 0;
        config.setTheme(dark ? AppConstants.THEME_DARK : AppConstants.THEME_LIGHT);

        boolean en = langSelectBtn.getSelectedIndex() == 1;
        config.setLanguage(en ? AppConstants.LANG_EN_US : AppConstants.LANG_ZH_CN);

        String selectedUiFont = uiFontSelectBtn.getSelectedItem();
        config.setUiFontFamily(selectedUiFont != null && !FontUtils.DEFAULT_FONT_OPTION.equals(selectedUiFont) ? selectedUiFont : "");
        Integer uiSize = uiFontSizeSelectBtn.getSelectedItem();
        config.setUiFontSize(uiSize != null ? uiSize : 13);
        config.setCompactMode(compactModeCheckBox.isSelected());
        config.setFrameBackgroundColor(currentFrameColorHex);
        config.setFrameBackgroundTransparency(currentFrameTransparency);
        config.setSelectionColor(currentGlobalSelectionColorHex);
        config.setSelectionOpacity(currentGlobalSelectionOpacity);
        if (iconColorSettingsSection != null) {
            iconColorSettingsSection.populateConfig(config);
        }

        // 系统
        if (systemGeneralSettingsPanel != null) {
            systemGeneralSettingsPanel.applyToConfig(config);
        }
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
        if (mmapScrollbackSizeSelectBtn != null && mmapScrollbackSizeSelectBtn.getSelectedItem() != null) {
            config.setTerminalMmapScrollbackMaxMb(mmapScrollbackSizeSelectBtn.getSelectedItem());
        }
        if (aiErrorInterceptCheckBox != null) {
            config.setTerminalAiErrorInterceptEnabled(aiErrorInterceptCheckBox.isSelected());
        }

        if (mutateUi) {
            if (currentSelectedArea != null) {
                AreaWallpaperState curState = areaWallpaperStates.computeIfAbsent(currentSelectedArea, k -> new AreaWallpaperState());
                if (areaWpPathField != null) curState.path = areaWpPathField.getText().trim();
                if (areaWpStyleSelectBtn != null) curState.style = getStyleByIndex(areaWpStyleSelectBtn.getSelectedIndex());
                if (areaWpOpacitySlider != null) curState.opacity = areaWpOpacitySlider.getValue();
            }
            if (currentSelectedDialogArea != null) {
                AreaWallpaperState dlgState = areaWallpaperStates.computeIfAbsent(currentSelectedDialogArea, k -> new AreaWallpaperState());
                if (dialogWpPathField != null) dlgState.path = dialogWpPathField.getText().trim();
                if (dialogWpStyleSelectBtn != null) dlgState.style = getStyleByIndex(dialogWpStyleSelectBtn.getSelectedIndex());
                if (dialogWpOpacitySlider != null) dlgState.opacity = dialogWpOpacitySlider.getValue();
            }
        }

        // 保存多区域背景壁纸配置
        for (AreaType area : AreaType.values()) {
            String path = null;
            String style = null;
            int opacity = 100;
            AreaWallpaperState state = areaWallpaperStates.get(area);
            if (state != null) {
                path = state.path != null ? state.path.trim() : "";
                style = state.style != null ? state.style : "COVER";
                opacity = state.opacity;
            }
            if (!mutateUi && area == currentSelectedArea) {
                if (areaWpPathField != null) path = areaWpPathField.getText().trim();
                if (areaWpStyleSelectBtn != null) style = getStyleByIndex(areaWpStyleSelectBtn.getSelectedIndex());
                if (areaWpOpacitySlider != null) opacity = areaWpOpacitySlider.getValue();
            }
            if (!mutateUi && area == currentSelectedDialogArea) {
                if (dialogWpPathField != null) path = dialogWpPathField.getText().trim();
                if (dialogWpStyleSelectBtn != null) style = getStyleByIndex(dialogWpStyleSelectBtn.getSelectedIndex());
                if (dialogWpOpacitySlider != null) opacity = dialogWpOpacitySlider.getValue();
            }
            if (path != null) {
                config.setAreaBackgroundImagePath(area, path);
                config.setAreaBackgroundStyle(area, style != null ? style : "COVER");
                config.setAreaBackgroundOpacity(area, opacity / 100.0f);
            }
        }

        // 保持终端专属字段向后完全兼容
        AreaWallpaperState termState = areaWallpaperStates.get(AreaType.TERMINAL);
        if (termState != null) {
            String p = (!mutateUi && currentSelectedArea == AreaType.TERMINAL && areaWpPathField != null)
                    ? areaWpPathField.getText().trim() : (termState.path != null ? termState.path.trim() : "");
            String st = (!mutateUi && currentSelectedArea == AreaType.TERMINAL && areaWpStyleSelectBtn != null)
                    ? getStyleByIndex(areaWpStyleSelectBtn.getSelectedIndex()) : (termState.style != null ? termState.style : "COVER");
            int op = (!mutateUi && currentSelectedArea == AreaType.TERMINAL && areaWpOpacitySlider != null)
                    ? areaWpOpacitySlider.getValue() : termState.opacity;
            config.setTerminalBackgroundImagePath(p);
            config.setTerminalBackgroundStyle(st);
            config.setTerminalBackgroundOpacity(op / 100.0f);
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
        if (terminalConnectionSettingsPanel != null) {
            terminalConnectionSettingsPanel.applyToConfig(config);
        }

        // Java 路径
        if (javaRuntimeSettingsPanel != null) {
            javaRuntimeSettingsPanel.applyToConfig(config);
        }

        // 脚本与运维剧本
        if (scriptEditorSettingsPanel != null) {
            scriptEditorSettingsPanel.applyToConfig(config);
        }

        // MCP 服务配置
        if (mcpSettingsPanel != null) {
            if (mutateUi) {
                mcpSettingsPanel.applyToConfig(config);
            } else {
                mcpSettingsPanel.applyToConfigReadOnly(config);
            }
        }
        if (cloudSyncSettingsPanel != null) {
            if (mutateUi) {
                cloudSyncSettingsPanel.applyToConfig(config);
            } else {
                cloudSyncSettingsPanel.applyToConfigReadOnly(config);
            }
        }
    }

    /**
     * 捕获当前表单的确定性规范化配置快照（将包含随机 GCM IV 的加密字段归一化为确定性比较值，避免误判为已修改）。
     */
    private AppConfig captureComparableConfig() {
        AppConfig base = loadConfig();
        AppConfig snapshot = COMPARABLE_GSON.fromJson(COMPARABLE_GSON.toJson(base), AppConfig.class);
        if (snapshot == null) {
            snapshot = new AppConfig();
        }
        populateConfigFromForm(snapshot, false);
        CloudSyncConfig sync = snapshot.getCloudSync();
        if (sync != null) {
            sync.normalizeSecretsForComparison();
        }
        return snapshot;
    }

    private void promptRestart() {
        promptRestart(false, true);
    }

    private void promptRestart(boolean themeChanged, boolean langChanged) {
        String msg;
        if (themeChanged && langChanged) {
            msg = I18nUtils.getString(I18nKeys.SETTINGS_RESTART_MSG_BOTH);
        } else if (themeChanged) {
            msg = I18nUtils.getString(I18nKeys.SETTINGS_RESTART_MSG_THEME);
        } else {
            msg = I18nUtils.getString(I18nKeys.SETTINGS_RESTART_MSG);
        }

        Object[] options = new Object[]{
                I18nUtils.getString(I18nKeys.SETTINGS_RESTART_NOW),
                I18nUtils.getString(I18nKeys.SETTINGS_RESTART_LATER)
        };
        int choice = JOptionPane.showOptionDialog(
                this,
                msg,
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

    @Override
    public void dispose() {
        BufferedImage oldMain = this.previewImageCache;
        this.previewImageCache = null;
        if (oldMain != null) {
            oldMain.flush();
        }
        if (areaWallpaperStates != null) {
            for (AreaWallpaperState state : areaWallpaperStates.values()) {
                if (state != null && state.previewImg != null) {
                    state.previewImg.flush();
                    state.previewImg = null;
                }
            }
        }
        super.dispose();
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
        Enumeration<?> en = rootNode.breadthFirstEnumeration();
        while (en.hasMoreElements()) {
            Object next = en.nextElement();
            if (next instanceof DefaultMutableTreeNode node
                    && node.getUserObject() instanceof NavNodeUserObject uo
                    && cardKey.equals(uo.getCardKey())) {
                TreePath path = new TreePath(node.getPath());
                suppressNavDirtyPrompt = true;
                try {
                    navTree.setSelectionPath(path);
                    navTree.scrollPathToVisible(path);
                } finally {
                    suppressNavDirtyPrompt = false;
                }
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

    public JSlider getGlobalSelectionOpacitySlider() {
        return globalSelectionOpacitySlider;
    }

    public JButton getGlobalSelectionColorBtn() {
        return globalSelectionColorBtn;
    }

    public JLabel getGlobalSelectionColorHexLabel() {
        return globalSelectionColorHexLabel;
    }

    public JSpinner getGlobalSelectionRSpinner() {
        return globalSelectionRSpinner;
    }

    public JSpinner getGlobalSelectionGSpinner() {
        return globalSelectionGSpinner;
    }

    public JSpinner getGlobalSelectionBSpinner() {
        return globalSelectionBSpinner;
    }

    public JPanel getGlobalSelectionPreviewCard() {
        return globalSelectionPreviewCard;
    }

    public String getCurrentGlobalSelectionColorHex() {
        return currentGlobalSelectionColorHex;
    }

    public int getCurrentGlobalSelectionOpacity() {
        return currentGlobalSelectionOpacity;
    }

    public IconColorSettingsSection getIconColorSettingsSection() {
        return iconColorSettingsSection;
    }

    private void repaintAllOpenWindows() {
        for (Window w : Window.getWindows()) {
            if (w != null && w.isDisplayable()) {
                w.repaint();
            }
        }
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
        return aboutSettingsPanel != null ? aboutSettingsPanel.getUpdateStatusLabel() : updateStatusLabel;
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

    public String getAreaWallpaperPath(AreaType area) {
        AreaWallpaperState state = areaWallpaperStates.get(area);
        return state != null ? state.path : "";
    }

    public Map<AreaType, String> getAreaWallpaperPathMap() {
        Map<AreaType, String> map = new EnumMap<>(AreaType.class);
        for (Map.Entry<AreaType, AreaWallpaperState> entry : areaWallpaperStates.entrySet()) {
            map.put(entry.getKey(), entry.getValue().path);
        }
        return map;
    }

    public JButton getTopImportThemeBtn() {
        return topImportThemeBtn;
    }

    public JButton getAreaImportThemeBtn() {
        return topImportThemeBtn;
    }

    public JCheckBox getMmapScrollbackCheckBox() {
        return mmapScrollbackCheckBox;
    }

    public DropdownSelectButton<Integer> getMmapScrollbackSizeSelectBtn() {
        return mmapScrollbackSizeSelectBtn;
    }

    public JButton getDialogImportThemeBtn() {
        return topImportThemeBtn;
    }

    public DropdownSelectButton<String> getThemeSelectBtn() {
        return themeSelectBtn;
    }

    public DropdownSelectButton<String> getLangSelectBtn() {
        return langSelectBtn;
    }

    public JButton getApplyBtn() {
        return applyBtn;
    }

    public JButton getOkBtn() {
        return okBtn;
    }
}
