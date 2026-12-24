package com.jgl.bovinishell.ui;

import com.formdev.flatlaf.FlatClientProperties;
import com.jgl.bovinishell.config.AppConstants;
import com.jgl.bovinishell.config.AppIcons;
import com.jgl.bovinishell.config.I18nKeys;
import com.jgl.bovinishell.config.SessionConfig;
import com.jgl.bovinishell.core.AppContext;
import com.jgl.bovinishell.core.EventBusManager;
import com.jgl.bovinishell.service.SessionHierarchyService;
import com.jgl.bovinishell.core.event.FolderSwitchedEvent;
import com.jgl.bovinishell.core.event.LocalDataSavedEvent;
import com.jgl.bovinishell.core.event.OpenNewSessionDialogEvent;
import com.jgl.bovinishell.core.event.OpenSessionEvent;
import com.jgl.bovinishell.core.event.ShowExplorerViewEvent;
import com.jgl.bovinishell.core.event.UpdateAvailableEvent;
import com.jgl.bovinishell.ui.dialog.AboutDialog;
import com.jgl.bovinishell.ui.dialog.LanScannerDialog;
import com.jgl.bovinishell.ui.dialog.SessionReplayDialog;
import com.jgl.bovinishell.ui.dialog.SettingsDialog;
import com.jgl.bovinishell.updater.AutoUpdateService;
import com.jgl.bovinishell.updater.ReleaseInfo;
import com.jgl.bovinishell.utils.ToastUtils;
import com.jgl.bovinishell.utils.FontUtils;
import com.jgl.bovinishell.utils.I18nUtils;
import com.jgl.bovinishell.utils.IconUtils;
import com.jgl.bovinishell.utils.MacWindowUtils;
import com.jgl.bovinishell.utils.PinyinUtils;
import com.jgl.bovinishell.utils.PopupMenuUtils;
import com.jgl.bovinishell.utils.ThemeUtils;
import com.jgl.bovinishell.utils.WindowsWindowUtils;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import javax.swing.*;
import javax.swing.border.EmptyBorder;
import javax.swing.event.PopupMenuEvent;
import javax.swing.event.PopupMenuListener;
import java.awt.*;
import java.awt.event.HierarchyEvent;
import java.awt.event.InputEvent;
import java.awt.event.KeyEvent;
import java.awt.event.MouseAdapter;
import java.awt.event.MouseEvent;
import java.awt.geom.Ellipse2D;
import java.awt.geom.RoundRectangle2D;
import java.beans.Beans;
import java.nio.file.Path;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicBoolean;

/**
 * 顶栏主工具栏组件 (TopBarPanel)
 * <p>
 * 深度参考 JetBrains IntelliJ IDEA New UI 顶栏架构：
 * 1. 左侧区域 (Left Section)：macOS 原生红绿灯安全占位 + 统一项目/分类胶囊按钮 (ProjectWidget)。
 * 2. 中间区域 (Center Section)：沉浸式标题栏拖拽与双击缩放交互区。
 * 3. 右侧工具栏 (Action Toolbar)：密钥管理、设置、通知中心、更多选项快捷操作组。
 */
public class TopBarPanel extends JPanel implements ThemeRefreshable {
    private static final Logger log = LoggerFactory.getLogger(TopBarPanel.class);
    public static final int COMPACT_HEIGHT = 34;
    private static final int TOOLBAR_ICON_SIZE = 15;
    private static final int TOOLBAR_BTN_SIZE = 32;
    private static final int TRAFFIC_LIGHTS_WIDTH = 70;
    private static final int AVATAR_GAP_WIDTH = 14;
    private static final int WINDOWS_APP_ICON_SIZE = 24;
    private static final int WINDOWS_APP_ICON_COMPACT_SIZE = 22;
    private static final int WINDOWS_APP_ICON_SLOT_WIDTH = 36;
    private static final int WINDOWS_APP_ICON_COMPACT_SLOT_WIDTH = 30;
    private static final int WINDOWS_CONTROLS_GAP = 6;
    private static final int COMPONENT_GAP = 4;

    private static final Color[] AVATAR_COLORS = {
            new Color(0x5B, 0x2D, 0xCF),
            new Color(0x0D, 0x71, 0xBB),
            new Color(0xE8, 0x4B, 0x3A),
            new Color(0x1F, 0xAA, 0x55),
            new Color(0xE6, 0x7E, 0x23),
            new Color(0xC0, 0x39, 0x8D),
            new Color(0x20, 0x83, 0x8D),
            new Color(0x8B, 0x44, 0xC1),
    };

    private MainWindow mainWindow;
    private JButton projectDropdownBtn;
    private JLabel projectAvatarLabel;
    private JLabel projectTitleLabel;
    private JLabel projectArrowLabel;
    private JButton arrangeBtn;
    private JButton searchBtn;
    private JButton quickPingBtn;
    private JButton moreBtn;
    private Component updateAppGap;
    private UpdateActionPillButton updateAppBtn;
    private Component updateAppTrailingGap;
    private JButton localTerminalBtn;
    private TopBarSearchPopup searchPopup;
    private LanScannerDialog lanScannerDialog;
    private Component nativeTrafficLightsPlaceholder;
    private Component avatarGapStrut;
    private JLabel windowsAppIconLabel;
    private JPanel windowsAppIconGap;
    private JComponent windowsButtonsPlaceholder;
    private JPanel leftBox;
    private JPanel centerBox;
    private JPanel rightBox;
    private String currentFolder = AppConstants.DEFAULT_FOLDER;
    private final Map<String, Icon> avatarIconCache = new ConcurrentHashMap<>();
    private final Map<String, JMenuItem> folderMenuItemCache = new ConcurrentHashMap<>();
    private final AtomicBoolean popupSubsystemPrewarmed = new AtomicBoolean(false);
    private JPopupMenu reusableProjectPopupMenu;
    private JMenuItem cachedNewSessionItem;
    private JMenuItem cachedAddFolderItem;
    private JLabel cachedOpenedHeader;
    private JLabel cachedAllHeader;
    private SideContextPopupMenu reusableFolderContextPopup;
    private SidePopupMenuItem cachedRenameFolderItem;
    private SidePopupMenuItem cachedDeleteFolderItem;
    private FolderMenuItem activeContextFolderItem;
    private String activeContextFolder;
    private Point lastContextPopupLocation;
    private Boolean lastProjectPopupDarkTheme;

    /**
     * @wbp.parser.constructor
     * 设计时无参构造函数（专供 Eclipse WindowBuilder 可视化设计器使用）
     */
    public TopBarPanel() {
        this(null);
    }

    public TopBarPanel(MainWindow mainWindow) {
        this.mainWindow = mainWindow;
        initComponents();
        initData();
        if (!Beans.isDesignTime()) {
            initEvents();
        }
    }

    /**
     * 纯 UI 组件初始化（完全参考 IDEA New UI 布局模式）
     */
    private void initComponents() {
        setLayout(new BorderLayout());
        setOpaque(false);
        boolean isWindows = WindowsWindowUtils.isWindows();
        if (!isWindows) {
            putClientProperty(FlatClientProperties.COMPONENT_TITLE_BAR_CAPTION, true);
        }
        setPreferredSize(new Dimension(-1, AppConstants.DEFAULT_TOP_BAR_HEIGHT));
        setMinimumSize(new Dimension(-1, AppConstants.DEFAULT_TOP_BAR_HEIGHT));
        setBorder(new EmptyBorder(0, 0, 0, isWindows ? 0 : 4));

        // 1. 左侧：macOS 红绿灯安全占位 / Windows 品牌 Logo + IDEA 规范项目胶囊选择器 (ProjectWidget)
        leftBox = new JPanel();
        leftBox.setLayout(new BoxLayout(leftBox, BoxLayout.X_AXIS));
        leftBox.setOpaque(false);
        leftBox.setAlignmentY(Component.CENTER_ALIGNMENT);

        if (MacWindowUtils.isMac()) {
            nativeTrafficLightsPlaceholder = Box.createHorizontalStrut(TRAFFIC_LIGHTS_WIDTH);
            if (nativeTrafficLightsPlaceholder instanceof JComponent comp) {
                comp.setAlignmentY(Component.CENTER_ALIGNMENT);
            }
            leftBox.add(nativeTrafficLightsPlaceholder);

            avatarGapStrut = Box.createHorizontalStrut(AVATAR_GAP_WIDTH);
            if (avatarGapStrut instanceof JComponent comp) {
                comp.setAlignmentY(Component.CENTER_ALIGNMENT);
            }
            leftBox.add(avatarGapStrut);
        } else if (isWindows) {
            windowsAppIconLabel = new JLabel(WindowsWindowUtils.createTopBarAppIcon(WINDOWS_APP_ICON_SIZE));
            windowsAppIconLabel.setOpaque(false);
            windowsAppIconLabel.setHorizontalAlignment(SwingConstants.CENTER);
            windowsAppIconLabel.setVerticalAlignment(SwingConstants.CENTER);
            windowsAppIconLabel.setAlignmentY(Component.CENTER_ALIGNMENT);
            applyWindowsAppIconSlotSize(false);
            leftBox.add(windowsAppIconLabel);

            windowsAppIconGap = new JPanel();
            windowsAppIconGap.setOpaque(false);
            windowsAppIconGap.setAlignmentY(Component.CENTER_ALIGNMENT);
            applyWindowsAppIconGapSize(false);
            leftBox.add(windowsAppIconGap);
        } else {
            leftBox.add(Box.createHorizontalStrut(8));
        }

        // IDEA New UI ProjectWidget：一体化胶囊按钮（Avatar 图标 + 分类名 + 下拉箭头）
        projectDropdownBtn = new JButton() {
            @Override
            public Dimension getPreferredSize() {
                Dimension d = super.getPreferredSize();
                return new Dimension(d.width, TOOLBAR_BTN_SIZE);
            }

            @Override
            public Dimension getMaximumSize() {
                Dimension d = super.getMaximumSize();
                return new Dimension(d.width, TOOLBAR_BTN_SIZE);
            }

            @Override
            public Dimension getMinimumSize() {
                Dimension d = super.getMinimumSize();
                return new Dimension(d.width, TOOLBAR_BTN_SIZE);
            }

            @Override
            protected void paintComponent(Graphics g) {
                Graphics2D g2 = (Graphics2D) g.create();
                try {
                    // 深度清空背景区域脏像素，防止全屏或重绘时的抗锯齿字符/图标边缘残影叠加
                    g2.setComposite(AlphaComposite.Clear);
                    g2.fillRect(0, 0, getWidth(), getHeight());

                    Color tint = ThemeUtils.getTranslucentMainBackgroundColor();
                    if (tint.getAlpha() > 0) {
                        g2.setComposite(AlphaComposite.SrcOver);
                        g2.setColor(tint);
                        g2.fillRect(0, 0, getWidth(), getHeight());
                    }
                } finally {
                    g2.dispose();
                }
                super.paintComponent(g);
            }
        };
        projectDropdownBtn.setLayout(new BoxLayout(projectDropdownBtn, BoxLayout.X_AXIS));
        projectDropdownBtn.putClientProperty("JButton.buttonType", "toolBarButton");
        projectDropdownBtn.putClientProperty(FlatClientProperties.STYLE, "arc: 6; margin: 2,6,2,6;");
        projectDropdownBtn.setFocusable(false);
        projectDropdownBtn.setAlignmentY(Component.CENTER_ALIGNMENT);

        projectAvatarLabel = new JLabel();
        projectAvatarLabel.setOpaque(false);
        projectAvatarLabel.setAlignmentY(Component.CENTER_ALIGNMENT);

        projectTitleLabel = new JLabel();
        projectTitleLabel.setFont(projectTitleLabel.getFont().deriveFont(Font.BOLD, 13f));
        projectTitleLabel.setOpaque(false);
        projectTitleLabel.setAlignmentY(Component.CENTER_ALIGNMENT);

        projectArrowLabel = new JLabel(AppIcons.ARROW.getRotated(90, 14));
        projectArrowLabel.setOpaque(false);
        projectArrowLabel.setAlignmentY(Component.CENTER_ALIGNMENT);

        projectDropdownBtn.add(projectAvatarLabel);
        projectDropdownBtn.add(Box.createHorizontalStrut(6));
        projectDropdownBtn.add(projectTitleLabel);
        projectDropdownBtn.add(Box.createHorizontalStrut(6));
        projectDropdownBtn.add(projectArrowLabel);

        leftBox.add(projectDropdownBtn);

        // 新建本地终端按钮 (位于项目胶囊选择器右侧，与右侧工具栏按钮中心保持严格水平对齐)
        Component btnGap = Box.createHorizontalStrut(6);
        if (btnGap instanceof JComponent comp) {
            comp.setAlignmentY(Component.CENTER_ALIGNMENT);
        }
        leftBox.add(btnGap);

        localTerminalBtn = createToolbarButton(AppIcons.TERMINAL, I18nUtils.getString(I18nKeys.TOPBAR_NEW_LOCAL_TERMINAL));
        leftBox.add(localTerminalBtn);

        // 2. 中间：沉浸式标题栏拖拽与双击缩放区域
        centerBox = new JPanel();
        centerBox.setOpaque(false);

        // 3. 右侧：IDEA 风格快捷动作工具栏 (Action Toolbar)
        rightBox = new JPanel();
        rightBox.setLayout(new BoxLayout(rightBox, BoxLayout.X_AXIS));
        rightBox.setOpaque(false);
        rightBox.setAlignmentY(Component.CENTER_ALIGNMENT);

        arrangeBtn = createToolbarButton(AppIcons.ARRANGE, "平铺排版");
        arrangeBtn.setVisible(false);
        arrangeBtn.addActionListener(e -> {
            if (mainWindow != null && mainWindow.getTerminalAreaController() != null) {
                mainWindow.getTerminalAreaController().toggleArrangeMode();
            }
        });
        rightBox.add(arrangeBtn);

        searchBtn = createToolbarButton(AppIcons.SEARCH, I18nUtils.getString(I18nKeys.TOPBAR_SEARCH_TOOLTIP));
        rightBox.add(searchBtn);

        quickPingBtn = createToolbarButton(AppIcons.QUICK_PING, I18nUtils.getString(I18nKeys.TOPBAR_QUICKPING_TOOLTIP));
        rightBox.add(quickPingBtn);

        moreBtn = createToolbarButton(AppIcons.MORE_VERTICAL, I18nUtils.getString(I18nKeys.TOPBAR_MORE));
        rightBox.add(moreBtn);

        updateAppGap = Box.createHorizontalStrut(6);
        if (updateAppGap instanceof JComponent comp) {
            comp.setAlignmentY(Component.CENTER_ALIGNMENT);
        }
        updateAppGap.setVisible(false);
        rightBox.add(updateAppGap);

        updateAppBtn = new UpdateActionPillButton();
        updateAppBtn.setVisible(false);
        updateAppBtn.addActionListener(e -> openUpdateSettingsDialog());
        rightBox.add(updateAppBtn);

        if (isWindows) {
            Component controlsGap = Box.createHorizontalStrut(WINDOWS_CONTROLS_GAP);
            if (controlsGap instanceof JComponent comp) {
                comp.setAlignmentY(Component.CENTER_ALIGNMENT);
            }
            rightBox.add(controlsGap);

            windowsButtonsPlaceholder = WindowsWindowUtils.createWindowButtonsPlaceholder();
            rightBox.add(windowsButtonsPlaceholder);
        } else {
            // macOS / Linux 下当 Update 胶囊展示时补充右侧留白（叠加顶栏 4px 右边距共 12px），
            // 与顶栏 8px 顶部间距及窗口外圆角保持同心呼吸感，且隐藏时零影响右侧工具按钮位置
            updateAppTrailingGap = Box.createHorizontalStrut(8);
            if (updateAppTrailingGap instanceof JComponent comp) {
                comp.setAlignmentY(Component.CENTER_ALIGNMENT);
            }
            updateAppTrailingGap.setVisible(false);
            rightBox.add(updateAppTrailingGap);
        }

        add(leftBox, BorderLayout.WEST);
        add(centerBox, BorderLayout.CENTER);
        add(rightBox, BorderLayout.EAST);
    }

    private JButton createToolbarButton(AppIcons icon, String tooltip) {
        return new CircularToolbarButton(icon, tooltip);
    }

    @Override
    public void updateUI() {
        super.updateUI();
        if (projectArrowLabel != null) {
            projectArrowLabel.setIcon(AppIcons.ARROW.getRotated(90, 14));
        }
        refreshCachedProjectPopupTheme();
    }

    @Override
    public void refreshTheme() {
        if (projectArrowLabel != null) {
            projectArrowLabel.setIcon(AppIcons.ARROW.getRotated(90, 14));
        }
        refreshCachedProjectPopupTheme();
        if (searchPopup != null) {
            searchPopup.refreshTheme();
        }
        if (lanScannerDialog != null && lanScannerDialog.isDisplayable()) {
            lanScannerDialog.refreshTheme();
        }
        if (updateAppBtn != null) {
            updateAppBtn.repaint();
        }
        revalidate();
        repaint();
    }

    private void refreshCachedProjectPopupTheme() {
        boolean currentDark = ThemeUtils.isDark();
        if (reusableProjectPopupMenu != null) {
            SwingUtilities.updateComponentTreeUI(reusableProjectPopupMenu);
        }
        if (cachedNewSessionItem != null) {
            if (cachedNewSessionItem.getParent() != reusableProjectPopupMenu) {
                SwingUtilities.updateComponentTreeUI(cachedNewSessionItem);
            }
            cachedNewSessionItem.setIcon(AppIcons.FILE.get(AppIcons.SIZE_SMALL));
        }
        if (cachedAddFolderItem != null) {
            if (cachedAddFolderItem.getParent() != reusableProjectPopupMenu) {
                SwingUtilities.updateComponentTreeUI(cachedAddFolderItem);
            }
            cachedAddFolderItem.setIcon(AppIcons.FOLDER.get(AppIcons.SIZE_SMALL));
        }
        Color headerFg = UIManager.getColor("Label.disabledForeground");
        if (cachedOpenedHeader != null) {
            if (cachedOpenedHeader.getParent() != reusableProjectPopupMenu) {
                SwingUtilities.updateComponentTreeUI(cachedOpenedHeader);
            }
            cachedOpenedHeader.setForeground(headerFg);
        }
        if (cachedAllHeader != null) {
            if (cachedAllHeader.getParent() != reusableProjectPopupMenu) {
                SwingUtilities.updateComponentTreeUI(cachedAllHeader);
            }
            cachedAllHeader.setForeground(headerFg);
        }
        if (folderMenuItemCache != null) {
            for (JMenuItem item : folderMenuItemCache.values()) {
                if (item != null && item.getParent() != reusableProjectPopupMenu) {
                    SwingUtilities.updateComponentTreeUI(item);
                }
            }
        }
        if (reusableFolderContextPopup != null) {
            SwingUtilities.updateComponentTreeUI(reusableFolderContextPopup);
        }
        if (cachedRenameFolderItem != null) {
            if (cachedRenameFolderItem.getParent() != reusableFolderContextPopup) {
                SwingUtilities.updateComponentTreeUI(cachedRenameFolderItem);
            }
            cachedRenameFolderItem.setText(I18nUtils.getString(I18nKeys.COMMON_RENAME));
            cachedRenameFolderItem.setIcon(AppIcons.EDIT.get(AppIcons.SIZE_SMALL));
        }
        if (cachedDeleteFolderItem != null) {
            if (cachedDeleteFolderItem.getParent() != reusableFolderContextPopup) {
                SwingUtilities.updateComponentTreeUI(cachedDeleteFolderItem);
            }
            cachedDeleteFolderItem.setText(I18nUtils.getString(I18nKeys.COMMON_DELETE));
            cachedDeleteFolderItem.setIcon(AppIcons.MINUS.get(AppIcons.SIZE_SMALL));
        }
        if (reusableProjectPopupMenu != null) {
            reusableProjectPopupMenu.revalidate();
            reusableProjectPopupMenu.repaint();
            lastProjectPopupDarkTheme = currentDark;
        }
        if (reusableFolderContextPopup != null) {
            reusableFolderContextPopup.revalidate();
            reusableFolderContextPopup.repaint();
        }
    }

    /**
     * 参考 IntelliJ IDEA New UI 顶栏「Update IntelliJ IDEA」的蓝色描边胶囊更新按钮（Update BoviniShell）。
     * 遵循顶栏 AlphaComposite.Clear + 四边着色管线，杜绝毛玻璃与缩放残影。
     */
    private static class UpdateActionPillButton extends JButton {
        private static final int DEFAULT_PILL_HEIGHT = 26;
        private static final int COMPACT_PILL_HEIGHT = 22;
        private static final int HORIZONTAL_PADDING = 14;
        private boolean compactMode = false;

        UpdateActionPillButton() {
            super(I18nUtils.getString(I18nKeys.TOPBAR_UPDATE_BTN));
            setFont(FontUtils.getUIFont(Font.PLAIN, 12.5f));
            setFocusable(false);
            setContentAreaFilled(false);
            setBorderPainted(false);
            setOpaque(false);
            setCursor(Cursor.getPredefinedCursor(Cursor.HAND_CURSOR));
            setAlignmentY(Component.CENTER_ALIGNMENT);
            applyCompactMode(false);
        }

        void applyCompactMode(boolean compact) {
            this.compactMode = compact;
            setFont(FontUtils.getUIFont(Font.PLAIN, compact ? 11.5f : 12.5f));
            revalidate();
            repaint();
        }

        private int getPillHeight() {
            return compactMode ? COMPACT_PILL_HEIGHT : DEFAULT_PILL_HEIGHT;
        }

        @Override
        public Dimension getPreferredSize() {
            FontMetrics fm = getFontMetrics(getFont());
            String text = getText() != null ? getText() : "";
            int w = fm.stringWidth(text) + HORIZONTAL_PADDING * 2 + 4;
            int h = getPillHeight();
            return new Dimension(w, h);
        }

        @Override
        public Dimension getMinimumSize() {
            return getPreferredSize();
        }

        @Override
        public Dimension getMaximumSize() {
            return getPreferredSize();
        }

        @Override
        protected void paintComponent(Graphics g) {
            Graphics2D g2 = (Graphics2D) g.create();
            try {
                int w = getWidth();
                int h = getHeight();
                // 1. 深度清空透明脏像素，防止 macOS 毛玻璃与缩放残影叠加
                g2.setComposite(AlphaComposite.Clear);
                g2.fillRect(0, 0, w, h);

                Color tint = ThemeUtils.getTranslucentMainBackgroundColor();
                if (tint.getAlpha() > 0) {
                    g2.setComposite(AlphaComposite.SrcOver);
                    g2.setColor(tint);
                    g2.fillRect(0, 0, w, h);
                }

                g2.setComposite(AlphaComposite.SrcOver);
                g2.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
                g2.setRenderingHint(RenderingHints.KEY_TEXT_ANTIALIASING, RenderingHints.VALUE_TEXT_ANTIALIAS_ON);
                g2.setRenderingHint(RenderingHints.KEY_STROKE_CONTROL, RenderingHints.VALUE_STROKE_PURE);

                boolean dark = ThemeUtils.isDark();
                ButtonModel m = getModel();
                Color fill;
                if (m.isArmed() && m.isPressed()) {
                    fill = dark ? new Color(0x35, 0x74, 0xF0, 92) : new Color(0x35, 0x74, 0xF0, 64);
                } else if (m.isRollover()) {
                    fill = dark ? new Color(0x35, 0x74, 0xF0, 62) : new Color(0x35, 0x74, 0xF0, 42);
                } else {
                    fill = dark ? new Color(0x35, 0x74, 0xF0, 32) : new Color(0x35, 0x74, 0xF0, 22);
                }
                Color borderColor = dark ? new Color(0x4A, 0x88, 0xFF) : new Color(0x35, 0x74, 0xF0);
                Color textColor = dark ? new Color(0x6C, 0xA4, 0xFF) : new Color(0x2B, 0x64, 0xD8);

                double inset = 1.0;
                double rw = Math.max(2.0, w - inset * 2.0);
                double rh = Math.max(2.0, h - inset * 2.0);
                // 四角采用全胶囊圆角（arc = rh，半径 12px），与 macOS 窗口外圆角保持同心弧度一致
                double arc = rh;
                RoundRectangle2D pill = new RoundRectangle2D.Double(inset, inset, rw, rh, arc, arc);

                g2.setColor(fill);
                g2.fill(pill);

                g2.setColor(borderColor);
                g2.setStroke(new BasicStroke(1.5f));
                g2.draw(pill);

                String text = getText();
                if (text != null && !text.isEmpty()) {
                    g2.setFont(getFont());
                    g2.setColor(textColor);
                    FontMetrics fm = g2.getFontMetrics();
                    int tx = (w - fm.stringWidth(text)) / 2;
                    int ty = (h - fm.getHeight()) / 2 + fm.getAscent();
                    g2.drawString(text, tx, ty);
                }
            } finally {
                g2.dispose();
            }
        }
    }

    /**
     * 顶栏正圆形悬浮背景图标按钮
     * 确保悬浮/按下背景为纯几何正圆，且圆心与图标几何中心 100% 像素级对齐。
     */
    private static class CircularToolbarButton extends JButton {
        private static final int CIRCLE_DIAMETER = 28;
        private final AppIcons appIcon;
        private boolean activeAccent = false;

        public CircularToolbarButton(AppIcons appIcon, String tooltip) {
            super();
            this.appIcon = appIcon;
            refreshThemeIcon();
            setToolTipText(tooltip);
            setFocusable(false);
            setContentAreaFilled(false);
            setBorderPainted(false);
            setOpaque(false);
            setCursor(Cursor.getPredefinedCursor(Cursor.HAND_CURSOR));
            setPreferredSize(new Dimension(TOOLBAR_BTN_SIZE, TOOLBAR_BTN_SIZE));
            setMaximumSize(new Dimension(TOOLBAR_BTN_SIZE, TOOLBAR_BTN_SIZE));
            setMinimumSize(new Dimension(TOOLBAR_BTN_SIZE, TOOLBAR_BTN_SIZE));
            setAlignmentY(Component.CENTER_ALIGNMENT);
        }

        public void setActiveAccent(boolean activeAccent) {
            this.activeAccent = activeAccent;
            refreshThemeIcon();
        }

        public void refreshThemeIcon() {
            if (appIcon == null) {
                return;
            }
            Color iconColor = activeAccent ? Color.decode("#3574F0") : null;
            setIcon(appIcon.get(TOOLBAR_ICON_SIZE, iconColor));
        }

        @Override
        public void updateUI() {
            super.updateUI();
            refreshThemeIcon();
        }

        @Override
        protected void paintComponent(Graphics g) {
            Graphics2D g2 = (Graphics2D) g.create();
            try {
                g2.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
                g2.setRenderingHint(RenderingHints.KEY_RENDERING, RenderingHints.VALUE_RENDER_QUALITY);
                g2.setRenderingHint(RenderingHints.KEY_STROKE_CONTROL, RenderingHints.VALUE_STROKE_PURE);

                double cx = getWidth() / 2.0;
                double cy = getHeight() / 2.0;

                ButtonModel model = getModel();
                if (model.isArmed() && model.isPressed()) {
                    Color pressedBg = UIManager.getColor("Button.pressedBackground");
                    if (pressedBg == null) {
                        pressedBg = new Color(255, 255, 255, 38);
                    }
                    g2.setColor(pressedBg);
                    g2.fill(new Ellipse2D.Double(cx - CIRCLE_DIAMETER / 2.0, cy - CIRCLE_DIAMETER / 2.0, CIRCLE_DIAMETER, CIRCLE_DIAMETER));
                } else if (model.isRollover()) {
                    Color hoverBg = UIManager.getColor("Button.hoverBackground");
                    if (hoverBg == null) {
                        hoverBg = new Color(255, 255, 255, 26);
                    }
                    g2.setColor(hoverBg);
                    g2.fill(new Ellipse2D.Double(cx - CIRCLE_DIAMETER / 2.0, cy - CIRCLE_DIAMETER / 2.0, CIRCLE_DIAMETER, CIRCLE_DIAMETER));
                }

                Icon icon = getIcon();
                if (icon != null) {
                    int iconX = (int) Math.round(cx - icon.getIconWidth() / 2.0);
                    int iconY = (int) Math.round(cy - icon.getIconHeight() / 2.0);
                    icon.paintIcon(this, g2, iconX, iconY);
                }
            } finally {
                g2.dispose();
            }
        }
    }

    /**
     * 运行时数据加载与后台冷启动预热
     */
    private void initData() {
        updateProjectDropdown(currentFolder);
        if (!Beans.isDesignTime()) {
            warmupProjectDropdownAsync();
        }
    }

    /**
     * 后台异步预热项目下拉菜单依赖的拼音字典、项目分类仓储数据、2x HiDPI 徽标位图与常用 SVG 图标，
     * 并在主窗口显示后于 EDT 空闲帧预热 JPopupMenu 组件树及 macOS 原生 HeavyWeightWindow 缓冲池，
     * 彻底消除首次点击顶栏项目下拉框时的冷启动 I/O、类加载与原生窗口创建卡顿。
     */
    private void warmupProjectDropdownAsync() {
        PinyinUtils.warmupAsync();
        Thread warmupThread = new Thread(() -> {
            try {
                SessionHierarchyService hierarchyService = AppContext.getService(SessionHierarchyService.class);
                List<String> folders = hierarchyService.getFolderNames();
                for (String folder : folders) {
                    Icon icon = getOrCreateAvatarIcon(folder);
                    if (icon instanceof AvatarIcon avatarIcon) {
                        avatarIcon.warmup();
                    }
                }
                IconUtils.warmupIcon(AppIcons.FILE, AppIcons.SIZE_SMALL);
                IconUtils.warmupIcon(AppIcons.FOLDER, AppIcons.SIZE_SMALL);
                IconUtils.warmupIcon(AppIcons.EDIT, AppIcons.SIZE_SMALL);
                IconUtils.warmupIcon(AppIcons.MINUS, AppIcons.SIZE_SMALL);
                IconUtils.warmupIcon(AppIcons.TERMINAL, AppIcons.SIZE_SMALL);
                IconUtils.warmupIcon(AppIcons.SETTING, AppIcons.SIZE_SMALL);
                IconUtils.warmupIcon(AppIcons.APP, AppIcons.SIZE_SMALL);
                IconUtils.warmupIcon(AppIcons.CLOSE_ROUNDED, AppIcons.SIZE_SMALL);
                IconUtils.warmupIcon(AppIcons.SEARCH, AppIcons.SIZE_SMALL);
                IconUtils.warmupIcon(AppIcons.QUICK_PING, AppIcons.SIZE_SMALL);
                IconUtils.warmupIcon(AppIcons.FLASH, AppIcons.SIZE_SMALL);
                IconUtils.warmupIcon(AppIcons.UBUNTU, AppIcons.SIZE_SMALL);
            } catch (Throwable t) {
                log.trace("顶栏图标预热异常: {}", t.getMessage());
            }
        }, "bovini-topbar-warmup");
        warmupThread.setDaemon(true);
        warmupThread.setPriority(Thread.NORM_PRIORITY - 1);
        warmupThread.start();

        addHierarchyListener(e -> {
            if ((e.getChangeFlags() & HierarchyEvent.SHOWING_CHANGED) != 0) {
                if (isShowing()) {
                    if (popupSubsystemPrewarmed.compareAndSet(false, true)) {
                        SwingUtilities.invokeLater(this::prewarmPopupSubsystemOnEdt);
                    }
                } else {
                    hideFolderContextMenu();
                    if (searchPopup != null) {
                        searchPopup.hidePopup();
                    }
                }
            }
        });
    }

    /**
     * 在主窗口可见后的空闲 EDT 帧中预构建项目下拉菜单组件树并预热 Swing PopupFactory 的原生 HeavyWeightWindow 缓存池。
     */
    private void prewarmPopupSubsystemOnEdt() {
        try {
            if (!isShowing()) {
                return;
            }
            JPopupMenu menu = prepareProjectPopupMenu(projectDropdownBtn);
            menu.getPreferredSize();
            ensureFolderContextPopup(projectDropdownBtn).getPreferredSize();

            // 预热 Swing / FlatLaf 的 HeavyWeightWindow (JWindow + macOS NSWindow + Metal 渲染层) 缓存池
            JPopupMenu dummy = new JPopupMenu();
            dummy.setPreferredSize(new Dimension(1, 1));
            Popup popup = PopupFactory.getSharedInstance().getPopup(this, dummy, -10000, -10000);
            Window popupWin = SwingUtilities.getWindowAncestor(dummy);
            if (popupWin != null) {
                try {
                    popupWin.setOpacity(0.0f);
                } catch (Throwable t) {
                    log.trace("设置预热窗口透明度异常: {}", t.getMessage());
                }
            }
            popup.show();
            popup.hide();
            if (popupWin != null) {
                try {
                    popupWin.setOpacity(1.0f);
                } catch (Throwable t) {
                    log.trace("重置预热窗口透明度异常: {}", t.getMessage());
                }
            }
        } catch (Throwable t) {
            log.trace("预热弹出菜单缓存池异常: {}", t.getMessage());
        }
    }

    /**
     * 运行时事件绑定
     */
    private void initEvents() {
        projectDropdownBtn.addActionListener(e -> {
            if (PopupMenuUtils.shouldBlockPopupReopen(projectDropdownBtn)) {
                return;
            }
            showProjectPopupMenu(projectDropdownBtn);
        });

        localTerminalBtn.addActionListener(e -> {
            SessionConfig localConfig = SessionConfig.createLocalSession();
            localConfig.setFolderName(resolveCurrentFolder());
            EventBusManager.post(new OpenSessionEvent(localConfig));
        });

        searchBtn.addActionListener(e -> toggleSearchPopup());

        quickPingBtn.addActionListener(e -> openLanScannerDialog());

        moreBtn.addActionListener(e -> {
            if (PopupMenuUtils.shouldBlockPopupReopen(moreBtn)) {
                return;
            }
            if (searchPopup != null && searchPopup.isVisible()) {
                searchPopup.hidePopup();
            }
            showMorePopupMenu(moreBtn);
        });

        EventBusManager.subscribeWeak(this, FolderSwitchedEvent.class, event -> {
            SwingUtilities.invokeLater(() -> updateProjectDropdown(event.getFolderName()));
        });

        EventBusManager.subscribeWeak(this, LocalDataSavedEvent.class, event -> {
            SwingUtilities.invokeLater(() -> updateProjectDropdown(resolveCurrentFolder()));
        });

        EventBusManager.subscribeWeak(this, UpdateAvailableEvent.class, event -> {
            if (event != null) {
                setUpdateAvailable(event.isUpdateAvailable() ? event.getReleaseInfo() : null);
            }
        });

        // 若启动阶段更新检测早于顶栏订阅完成，初始化时立即同步按钮可见态
        AutoUpdateService updater = AutoUpdateService.getInstance();
        if (updater.hasDetectedNewerUpdate()) {
            setUpdateAvailable(updater.getLastDetectedRelease());
        }

        // 双击顶部空白区域触发 macOS 原生平滑窗口缩放（zoom:）；
        // Windows 融合标题栏由 FlatLaf + Win32 WM_NCHITTEST 原生接管拖拽、Aero Snap、右键系统菜单与双击最大化/还原，
        // 严禁在 Windows 顶栏容器挂载 MouseListener，避免遮断 FlatTitlePane.isTitleBarCaptionAt 子组件命中判定。
        if (!WindowsWindowUtils.isWindows()) {
            MouseAdapter doubleClickListener = new MouseAdapter() {
                @Override
                public void mouseClicked(MouseEvent e) {
                    if (SwingUtilities.isLeftMouseButton(e) && e.getClickCount() == 2) {
                        e.consume();
                        if (mainWindow != null) {
                            MacWindowUtils.toggleNativeZoom(mainWindow);
                        }
                    }
                }
            };
            addMouseListener(doubleClickListener);
            centerBox.addMouseListener(doubleClickListener);
            if (leftBox != null) {
                leftBox.addMouseListener(doubleClickListener);
            }
        }
    }

    @Override
    protected void paintComponent(Graphics g) {
        Graphics2D g2 = (Graphics2D) g.create();
        try {
            // 彻底清除顶栏区域历史脏像素，杜绝全屏切换、窗口重塑与悬停重绘时的文本/图标残影
            g2.setComposite(AlphaComposite.Clear);
            g2.fillRect(0, 0, getWidth(), getHeight());

            Color tint = ThemeUtils.getTranslucentMainBackgroundColor();
            if (tint.getAlpha() > 0) {
                g2.setComposite(AlphaComposite.SrcOver);
                g2.setColor(tint);
                g2.fillRect(0, 0, getWidth(), getHeight());
            }
        } finally {
            g2.dispose();
        }
        super.paintComponent(g);
    }

    public void updateMacPadding(boolean isFullScreen) {
        // macOS 下红绿灯占位与项目按钮间距始终保持可见，保障任何状态下红绿灯安全间距与顶栏布局零跳变
        if (nativeTrafficLightsPlaceholder != null) {
            nativeTrafficLightsPlaceholder.setVisible(true);
        }
        if (avatarGapStrut != null) {
            avatarGapStrut.setVisible(true);
        }
        revalidate();
        repaint();
    }

    private String resolveCurrentFolder() {
        if (mainWindow != null && mainWindow.getTerminalAreaController() != null) {
            String activeFolder = mainWindow.getTerminalAreaController().getCurrentFolder();
            if (activeFolder != null && !activeFolder.isBlank()) {
                return activeFolder;
            }
        }
        return (currentFolder != null && !currentFolder.isBlank()) ? currentFolder : AppConstants.DEFAULT_FOLDER;
    }

    public void updateProjectDropdown(String folderName) {
        this.currentFolder = folderName;
        String display = (folderName != null && !folderName.isBlank()) ? folderName : AppConstants.DEFAULT_FOLDER;
        if (projectAvatarLabel != null) {
            projectAvatarLabel.setIcon(getOrCreateAvatarIcon(display));
        }
        if (projectTitleLabel != null) {
            projectTitleLabel.setText(display);
        }
    }

    private Icon getOrCreateAvatarIcon(String folderName) {
        String display = (folderName != null && !folderName.isBlank()) ? folderName : AppConstants.DEFAULT_FOLDER;
        return avatarIconCache.computeIfAbsent(display, name -> {
            String initial = PinyinUtils.getInitialLetters(name);
            return new AvatarIcon(initial, getAvatarColor(name));
        });
    }

    private Color getAvatarColor(String name) {
        return resolveAvatarColor(name);
    }

    /**
     * 按项目/分类名称计算确定性的品牌头像主题色（与顶部项目徽标保持一致）。
     */
    public static Color resolveAvatarColor(String name) {
        String key = (name != null && !name.isBlank()) ? name : AppConstants.DEFAULT_FOLDER;
        int hash = key.hashCode();
        int idx = (hash == Integer.MIN_VALUE ? 0 : Math.abs(hash)) % AVATAR_COLORS.length;
        return AVATAR_COLORS[idx];
    }

    private void showProjectPopupMenu(JComponent invoker) {
        JPopupMenu menu = prepareProjectPopupMenu(invoker);
        int avatarX = (projectAvatarLabel != null && projectAvatarLabel.getX() > 0) ? projectAvatarLabel.getX() : 6;
        int popupX = avatarX - 12;
        menu.show(invoker, popupX, invoker.getHeight() + 4);
    }

    private JPopupMenu prepareProjectPopupMenu(JComponent invoker) {
        hideFolderContextMenu();
        SessionHierarchyService hierarchyService = AppContext.getService(SessionHierarchyService.class);
        List<String> folders = hierarchyService.getFolderNames();

        if (reusableProjectPopupMenu == null) {
            reusableProjectPopupMenu = new JPopupMenu();
            PopupMenuUtils.installToggleListener(reusableProjectPopupMenu, invoker);
            reusableProjectPopupMenu.addPopupMenuListener(new PopupMenuListener() {
                @Override
                public void popupMenuWillBecomeVisible(PopupMenuEvent e) {
                }

                @Override
                public void popupMenuWillBecomeInvisible(PopupMenuEvent e) {
                    hideFolderContextMenu();
                }

                @Override
                public void popupMenuCanceled(PopupMenuEvent e) {
                    hideFolderContextMenu();
                }
            });
            reusableProjectPopupMenu.addPropertyChangeListener("visible", evt -> {
                if (Boolean.FALSE.equals(evt.getNewValue())) {
                    hideFolderContextMenu();
                }
            });
            MouseAdapter dismissSidePopupOnBlankClick = new MouseAdapter() {
                @Override
                public void mousePressed(MouseEvent e) {
                    hideFolderContextMenu();
                }
            };
            reusableProjectPopupMenu.addMouseListener(dismissSidePopupOnBlankClick);

            cachedNewSessionItem = new JMenuItem(I18nUtils.getString(I18nKeys.TOPBAR_NEW_SESSION));
            cachedNewSessionItem.setIcon(AppIcons.FILE.get(AppIcons.SIZE_SMALL));
            cachedNewSessionItem.addActionListener(e -> EventBusManager.post(new OpenNewSessionDialogEvent()));

            cachedAddFolderItem = new JMenuItem(I18nUtils.getString(I18nKeys.TOPBAR_NEW_CATEGORY));
            cachedAddFolderItem.setIcon(AppIcons.FOLDER.get(AppIcons.SIZE_SMALL));
            cachedAddFolderItem.addActionListener(e -> {
                String name = JOptionPane.showInputDialog(mainWindow,
                        I18nUtils.getString(I18nKeys.TOPBAR_PROMPT_NEW_CATEGORY),
                        I18nUtils.getString(I18nKeys.TOPBAR_TITLE_NEW_CATEGORY),
                        JOptionPane.PLAIN_MESSAGE);
                if (name != null && !name.trim().isEmpty()) {
                    String cleanName = name.trim();
                    if (!hierarchyService.getFolderNames().contains(cleanName)) {
                        hierarchyService.addFolder(cleanName);
                        if (mainWindow != null) {
                            mainWindow.switchFolder(cleanName);
                            mainWindow.refreshData();
                        }
                    } else {
                        JOptionPane.showMessageDialog(mainWindow,
                                I18nUtils.getString(I18nKeys.TOPBAR_MSG_CATEGORY_EXISTS),
                                I18nUtils.getString(I18nKeys.COMMON_INFO),
                                JOptionPane.WARNING_MESSAGE);
                    }
                }
            });

            Font headerFont = FontUtils.getUIFont(Font.BOLD, 10f);
            Color headerFg = UIManager.getColor("Label.disabledForeground");

            cachedOpenedHeader = new JLabel(I18nUtils.getString(I18nKeys.TOPBAR_OPENED_PROJECTS));
            cachedOpenedHeader.setFont(headerFont);
            cachedOpenedHeader.setForeground(headerFg);
            cachedOpenedHeader.setBorder(new EmptyBorder(6, 12, 4, 12));
            cachedOpenedHeader.addMouseListener(dismissSidePopupOnBlankClick);

            cachedAllHeader = new JLabel(I18nUtils.getString(I18nKeys.TOPBAR_ALL_PROJECTS));
            cachedAllHeader.setFont(headerFont);
            cachedAllHeader.setForeground(headerFg);
            cachedAllHeader.setBorder(new EmptyBorder(6, 12, 4, 12));
            cachedAllHeader.addMouseListener(dismissSidePopupOnBlankClick);
        }

        reusableProjectPopupMenu.removeAll();
        reusableProjectPopupMenu.add(cachedNewSessionItem);
        reusableProjectPopupMenu.add(cachedAddFolderItem);
        reusableProjectPopupMenu.addSeparator();
        reusableProjectPopupMenu.add(cachedOpenedHeader);
        reusableProjectPopupMenu.add(getOrCreateFolderMenuItem(currentFolder, reusableProjectPopupMenu, invoker));
        reusableProjectPopupMenu.addSeparator();
        reusableProjectPopupMenu.add(cachedAllHeader);

        for (String folder : folders) {
            if (!folder.equals(currentFolder)) {
                reusableProjectPopupMenu.add(getOrCreateFolderMenuItem(folder, reusableProjectPopupMenu, invoker));
            }
        }
        if (lastProjectPopupDarkTheme == null || lastProjectPopupDarkTheme != ThemeUtils.isDark()) {
            refreshCachedProjectPopupTheme();
        }
        return reusableProjectPopupMenu;
    }

    private JMenuItem getOrCreateFolderMenuItem(String folder, JPopupMenu menu, JComponent invoker) {
        String key = (folder != null && !folder.isBlank()) ? folder : AppConstants.DEFAULT_FOLDER;
        return folderMenuItemCache.computeIfAbsent(key, k -> buildFolderMenuItem(k, menu, invoker));
    }

    private JMenuItem buildFolderMenuItem(String folder, JPopupMenu menu, JComponent invoker) {
        String displayName = (folder != null && !folder.isBlank()) ? folder : AppConstants.DEFAULT_FOLDER;
        FolderMenuItem item = new FolderMenuItem(displayName, displayName, menu, invoker);
        item.setFont(FontUtils.getUIFont(Font.PLAIN, 12.5f));
        item.setIcon(getOrCreateAvatarIcon(displayName));
        item.setIconTextGap(8);
        item.setBorder(new EmptyBorder(5, 12, 5, 16));
        item.addActionListener(e -> {
            hideFolderContextMenu();
            if (mainWindow != null) {
                mainWindow.switchFolder(displayName);
            }
            EventBusManager.post(new ShowExplorerViewEvent(ShowExplorerViewEvent.ViewType.SESSIONS));
        });
        return item;
    }

    private void handleFolderItemRightClick(FolderMenuItem item, JPopupMenu parentMenu, JComponent invoker) {
        if (parentMenu != null && parentMenu.isVisible()) {
            MenuSelectionManager.defaultManager().setSelectedPath(new MenuElement[]{parentMenu, item});
        }
        String folder = item.getFolderName();
        if (AppConstants.DEFAULT_FOLDER.equals(folder)) {
            hideFolderContextMenu();
            return;
        }
        showFolderContextMenuBesideItem(invoker, parentMenu, item, folder);
    }

    private SideContextPopupMenu ensureFolderContextPopup(JComponent invoker) {
        if (reusableFolderContextPopup == null) {
            reusableFolderContextPopup = new SideContextPopupMenu();
            cachedRenameFolderItem = new SidePopupMenuItem(
                    I18nUtils.getString(I18nKeys.COMMON_RENAME),
                    AppIcons.EDIT.get(AppIcons.SIZE_SMALL),
                    this::handleContextRenameAction);
            cachedDeleteFolderItem = new SidePopupMenuItem(
                    I18nUtils.getString(I18nKeys.COMMON_DELETE),
                    AppIcons.MINUS.get(AppIcons.SIZE_SMALL),
                    this::handleContextDeleteAction);
            reusableFolderContextPopup.add(cachedRenameFolderItem);
            reusableFolderContextPopup.add(cachedDeleteFolderItem);
        }
        cachedRenameFolderItem.setText(I18nUtils.getString(I18nKeys.COMMON_RENAME));
        cachedRenameFolderItem.setIcon(AppIcons.EDIT.get(AppIcons.SIZE_SMALL));
        cachedDeleteFolderItem.setText(I18nUtils.getString(I18nKeys.COMMON_DELETE));
        cachedDeleteFolderItem.setIcon(AppIcons.MINUS.get(AppIcons.SIZE_SMALL));
        reusableFolderContextPopup.setOwnerInvoker(invoker);
        return reusableFolderContextPopup;
    }

    private void showFolderContextMenuBesideItem(JComponent invoker, JPopupMenu parentMenu, FolderMenuItem targetItem, String folder) {
        SideContextPopupMenu contextPopup = ensureFolderContextPopup(invoker);
        if (activeContextFolderItem != null && activeContextFolderItem != targetItem) {
            activeContextFolderItem.setContextMenuActive(false);
        }
        activeContextFolderItem = targetItem;
        activeContextFolder = folder;
        targetItem.setContextMenuActive(true);
        contextPopup.clearArmedItems(null);

        Dimension contextPref = contextPopup.getPreferredSize();
        Point parentScreenLoc;
        Point itemScreenLoc;
        int parentWidth;
        boolean canShowOnScreen = !GraphicsEnvironment.isHeadless()
                && parentMenu != null && parentMenu.isShowing()
                && targetItem.isShowing();
        if (canShowOnScreen) {
            parentScreenLoc = parentMenu.getLocationOnScreen();
            itemScreenLoc = targetItem.getLocationOnScreen();
            parentWidth = parentMenu.getWidth() > 0 ? parentMenu.getWidth() : parentMenu.getPreferredSize().width;
        } else {
            parentScreenLoc = parentMenu != null ? parentMenu.getLocation() : new Point(0, 0);
            Point relItemLoc = targetItem.getLocation();
            itemScreenLoc = new Point(parentScreenLoc.x + relItemLoc.x, parentScreenLoc.y + relItemLoc.y);
            parentWidth = parentMenu != null && parentMenu.getWidth() > 0
                    ? parentMenu.getWidth()
                    : (parentMenu != null ? parentMenu.getPreferredSize().width : targetItem.getWidth());
        }

        Rectangle usableScreenBounds = resolveUsableScreenBounds(targetItem);
        Point popupPos = computeFolderContextPopupLocation(
                parentScreenLoc, parentWidth, itemScreenLoc, contextPref, usableScreenBounds);
        lastContextPopupLocation = popupPos;
        contextPopup.setLocation(popupPos.x, popupPos.y);
        if (canShowOnScreen && !contextPopup.isVisible()) {
            contextPopup.setVisible(true);
        }
    }

    static Point computeFolderContextPopupLocation(Point parentScreenLoc,
                                                   int parentWidth,
                                                   Point itemScreenLoc,
                                                   Dimension contextPref,
                                                   Rectangle usableScreenBounds) {
        int x = parentScreenLoc.x + parentWidth + COMPONENT_GAP;
        int y = itemScreenLoc.y;
        if (usableScreenBounds != null && contextPref != null) {
            int usableLeft = usableScreenBounds.x;
            int usableRight = usableScreenBounds.x + usableScreenBounds.width;
            int usableTop = usableScreenBounds.y;
            int usableBottom = usableScreenBounds.y + usableScreenBounds.height;
            if (x + contextPref.width > usableRight && parentScreenLoc.x - COMPONENT_GAP - contextPref.width >= usableLeft) {
                x = parentScreenLoc.x - COMPONENT_GAP - contextPref.width;
            }
            int maxY = Math.max(usableTop, usableBottom - contextPref.height);
            y = Math.clamp(y, usableTop, maxY);
        }
        return new Point(x, y);
    }

    private static Rectangle resolveUsableScreenBounds(Component anchor) {
        if (GraphicsEnvironment.isHeadless() || anchor == null) {
            return null;
        }
        GraphicsConfiguration gc = anchor.getGraphicsConfiguration();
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

    private void hideFolderContextMenu() {
        if (activeContextFolderItem != null) {
            activeContextFolderItem.setContextMenuActive(false);
            activeContextFolderItem = null;
        }
        activeContextFolder = null;
        if (reusableFolderContextPopup != null) {
            reusableFolderContextPopup.clearArmedItems(null);
            if (reusableFolderContextPopup.isVisible()) {
                reusableFolderContextPopup.setVisible(false);
            }
        }
    }

    private void dismissAllProjectPopups() {
        hideFolderContextMenu();
        MenuSelectionManager.defaultManager().clearSelectedPath();
        if (reusableProjectPopupMenu != null && reusableProjectPopupMenu.isVisible()) {
            reusableProjectPopupMenu.setVisible(false);
        }
    }

    private void handleContextRenameAction() {
        String folder = activeContextFolder;
        dismissAllProjectPopups();
        if (folder == null || folder.isBlank() || AppConstants.DEFAULT_FOLDER.equals(folder)) {
            return;
        }
        String newName = JOptionPane.showInputDialog(mainWindow,
                I18nUtils.getString(I18nKeys.TOPBAR_PROMPT_NEW_CATEGORY), folder);
        if (newName != null && !newName.trim().isEmpty()) {
            String cleanName = newName.trim();
            if (!cleanName.equals(folder)) {
                SessionHierarchyService hierarchyService = AppContext.getService(SessionHierarchyService.class);
                if (hierarchyService.getFolderNames().contains(cleanName)) {
                    JOptionPane.showMessageDialog(mainWindow,
                            I18nUtils.getString(I18nKeys.TOPBAR_MSG_CATEGORY_EXISTS),
                            I18nUtils.getString(I18nKeys.COMMON_INFO),
                            JOptionPane.WARNING_MESSAGE);
                    return;
                }
                folderMenuItemCache.remove(folder);
                avatarIconCache.remove(folder);
                hierarchyService.renameFolder(folder, cleanName);
                if (mainWindow != null) {
                    mainWindow.handleFolderRenamed(folder, cleanName);
                } else {
                    updateProjectDropdown(cleanName);
                }
            }
        }
    }

    private void handleContextDeleteAction() {
        String folder = activeContextFolder;
        dismissAllProjectPopups();
        if (folder == null || folder.isBlank() || AppConstants.DEFAULT_FOLDER.equals(folder)) {
            return;
        }
        int confirm = JOptionPane.showConfirmDialog(mainWindow,
                I18nUtils.getString(I18nKeys.TOPBAR_CONFIRM_DELETE_CATEGORY, folder),
                I18nUtils.getString(I18nKeys.COMMON_CONFIRM_DELETE),
                JOptionPane.YES_NO_OPTION);
        if (confirm == JOptionPane.YES_OPTION) {
            folderMenuItemCache.remove(folder);
            avatarIconCache.remove(folder);
            AppContext.getService(SessionHierarchyService.class).deleteFolder(folder, AppConstants.DEFAULT_FOLDER);
            if (mainWindow != null) {
                mainWindow.handleFolderDeleted(folder, AppConstants.DEFAULT_FOLDER);
            } else if (folder.equals(currentFolder)) {
                updateProjectDropdown(AppConstants.DEFAULT_FOLDER);
            }
        }
    }

    /**
     * 项目分类菜单项：拦截右键/PopupTrigger 点击与抬起事件，保证右键展开侧边操作菜单时主下拉框不收起且不误触发左键切换。
     */
    private final class FolderMenuItem extends JMenuItem {
        private final String folderName;
        private final JPopupMenu parentMenu;
        private final JComponent dropdownInvoker;
        private boolean contextMenuActive;
        private boolean rightGestureActive;

        FolderMenuItem(String displayName, String folderName, JPopupMenu parentMenu, JComponent dropdownInvoker) {
            super(displayName);
            this.folderName = folderName;
            this.parentMenu = parentMenu;
            this.dropdownInvoker = dropdownInvoker;
            setModel(new DefaultButtonModel() {
                @Override
                public boolean isArmed() {
                    return super.isArmed() || contextMenuActive;
                }
            });
        }

        String getFolderName() {
            return folderName;
        }

        boolean isContextMenuActive() {
            return contextMenuActive;
        }

        void setContextMenuActive(boolean active) {
            if (this.contextMenuActive != active) {
                this.contextMenuActive = active;
                repaint();
            }
        }

        @Override
        protected void processMouseEvent(MouseEvent e) {
            int id = e.getID();
            boolean isRightOrPopup = SwingUtilities.isRightMouseButton(e) || e.isPopupTrigger();
            if (id == MouseEvent.MOUSE_PRESSED && isRightOrPopup) {
                rightGestureActive = true;
                e.consume();
                handleFolderItemRightClick(this, parentMenu, dropdownInvoker);
                return;
            }
            if (id == MouseEvent.MOUSE_RELEASED) {
                if (rightGestureActive || isRightOrPopup) {
                    boolean alreadyHandled = rightGestureActive;
                    rightGestureActive = false;
                    e.consume();
                    if (!alreadyHandled && isRightOrPopup) {
                        handleFolderItemRightClick(this, parentMenu, dropdownInvoker);
                    }
                    return;
                }
            }
            if (id == MouseEvent.MOUSE_CLICKED && (rightGestureActive || isRightOrPopup)) {
                rightGestureActive = false;
                e.consume();
                return;
            }
            super.processMouseEvent(e);
        }

        @Override
        public void processMouseEvent(MouseEvent e, MenuElement[] path, MenuSelectionManager manager) {
            if (rightGestureActive || SwingUtilities.isRightMouseButton(e) || e.isPopupTrigger()) {
                if (e.getID() == MouseEvent.MOUSE_RELEASED) {
                    rightGestureActive = false;
                }
                e.consume();
                return;
            }
            super.processMouseEvent(e, path, manager);
        }
    }

    /**
     * 附着于项目下拉框选中项右侧弹出的二级上下文菜单（重命名 / 删除）。
     * 保持底层 super.invoker 为 null 以避免 JPopupMenu.setVisible 抢占 MenuSelectionManager 导致主下拉框收起，
     * 同时通过 getInvoker() 向 PopupFactory 与主题壁纸引擎暴露宿主组件。
     */
    private static final class SideContextPopupMenu extends JPopupMenu {
        private Component ownerInvoker;

        SideContextPopupMenu() {
            setLightWeightPopupEnabled(GraphicsEnvironment.isHeadless());
        }

        void setOwnerInvoker(Component ownerInvoker) {
            this.ownerInvoker = ownerInvoker;
        }

        @Override
        public Component getInvoker() {
            return ownerInvoker;
        }

        void clearArmedItems(SidePopupMenuItem except) {
            for (Component comp : getComponents()) {
                if (comp instanceof SidePopupMenuItem sideItem && sideItem != except) {
                    ButtonModel model = sideItem.getModel();
                    if (model.isArmed() || model.isPressed()) {
                        model.setPressed(false);
                        model.setArmed(false);
                        sideItem.repaint();
                    }
                }
            }
        }
    }

    /**
     * 二级侧边弹出菜单项：独立管理悬停高亮与左键点击触发，不改写全局 MenuSelectionManager 路径，确保一级下拉框持续展开。
     */
    private static final class SidePopupMenuItem extends JMenuItem {
        SidePopupMenuItem(String text, Icon icon, Runnable action) {
            super(text, icon);
            setCursor(Cursor.getPredefinedCursor(Cursor.HAND_CURSOR));
            enableEvents(AWTEvent.MOUSE_EVENT_MASK | AWTEvent.MOUSE_MOTION_EVENT_MASK);
            if (action != null) {
                addActionListener(e -> action.run());
            }
        }

        @Override
        protected void processMouseEvent(MouseEvent e) {
            if (!isEnabled()) {
                return;
            }
            int id = e.getID();
            Container parent = getParent();
            if (id == MouseEvent.MOUSE_ENTERED) {
                if (parent instanceof SideContextPopupMenu sideMenu) {
                    sideMenu.clearArmedItems(this);
                }
                getModel().setArmed(true);
                repaint();
                e.consume();
                return;
            }
            if (id == MouseEvent.MOUSE_EXITED) {
                getModel().setArmed(false);
                repaint();
                e.consume();
                return;
            }
            if (id == MouseEvent.MOUSE_PRESSED) {
                if (SwingUtilities.isLeftMouseButton(e) && !e.isPopupTrigger()) {
                    if (parent instanceof SideContextPopupMenu sideMenu) {
                        sideMenu.clearArmedItems(this);
                    }
                    getModel().setArmed(true);
                    repaint();
                }
                e.consume();
                return;
            }
            if (id == MouseEvent.MOUSE_RELEASED) {
                boolean wasLeft = SwingUtilities.isLeftMouseButton(e) && !e.isPopupTrigger();
                boolean inside = contains(e.getPoint());
                getModel().setArmed(false);
                repaint();
                e.consume();
                if (wasLeft && inside) {
                    doClick(0);
                }
                return;
            }
            if (id == MouseEvent.MOUSE_CLICKED) {
                e.consume();
            }
        }

        @Override
        protected void processMouseMotionEvent(MouseEvent e) {
            if (!isEnabled()) {
                return;
            }
            int id = e.getID();
            if (id == MouseEvent.MOUSE_MOVED || id == MouseEvent.MOUSE_DRAGGED) {
                boolean inside = contains(e.getPoint());
                if (inside && !getModel().isArmed()) {
                    if (getParent() instanceof SideContextPopupMenu sideMenu) {
                        sideMenu.clearArmedItems(this);
                    }
                    getModel().setArmed(true);
                    repaint();
                } else if (!inside && getModel().isArmed()) {
                    getModel().setArmed(false);
                    repaint();
                }
                e.consume();
            }
        }

        @Override
        public void processMouseEvent(MouseEvent e, MenuElement[] path, MenuSelectionManager manager) {
            e.consume();
        }
    }

    private void showMorePopupMenu(JComponent invoker) {
        JPopupMenu menu = new JPopupMenu();
        boolean isMac = MacWindowUtils.isMac();
        int shortcutMask = ShortcutManager.getMenuShortcutMask();

        SwingTerminalPanel activeTerm = mainWindow != null ? mainWindow.getActiveTerminalPanel() : null;
        boolean isRec = activeTerm != null && activeTerm.isRecording();
        JMenuItem recordItem = new JMenuItem(isRec
                ? I18nUtils.getString(I18nKeys.RECORDING_MENU_STOP)
                : I18nUtils.getString(I18nKeys.RECORDING_MENU_START));
        recordItem.setIcon(AppIcons.RECORD.get(AppIcons.SIZE_SMALL, isRec ? Color.decode("#EF4444") : null));
        recordItem.setEnabled(activeTerm != null);
        recordItem.addActionListener(e -> {
            if (activeTerm == null) return;
            if (activeTerm.isRecording()) {
                Path saved = activeTerm.stopRecording();
                if (saved != null) {
                    ToastUtils.showToast(mainWindow, I18nUtils.getString(I18nKeys.RECORDING_TOAST_SAVED, saved.getFileName().toString()));
                }
            } else {
                activeTerm.startRecording();
                ToastUtils.showToast(mainWindow, I18nUtils.getString(I18nKeys.RECORDING_TOAST_STARTED));
            }
        });
        menu.add(recordItem);

        JMenuItem replayItem = new JMenuItem(I18nUtils.getString(I18nKeys.RECORDING_MENU_REPLAY));
        replayItem.setIcon(AppIcons.PLAY.get(AppIcons.SIZE_SMALL));
        replayItem.addActionListener(e -> {
            SessionReplayDialog dlg = new SessionReplayDialog(mainWindow, null);
            dlg.setVisible(true);
        });
        menu.add(replayItem);
        menu.addSeparator();

        JMenuItem settingsItem = new JMenuItem(I18nUtils.getString(I18nKeys.SETTINGS_DIALOG_TITLE));
        settingsItem.setIcon(AppIcons.SETTING.get(AppIcons.SIZE_SMALL));
        settingsItem.setAccelerator(isMac
                ? KeyStroke.getKeyStroke(KeyEvent.VK_COMMA, shortcutMask)
                : KeyStroke.getKeyStroke(KeyEvent.VK_S, InputEvent.CTRL_DOWN_MASK | InputEvent.ALT_DOWN_MASK));
        settingsItem.addActionListener(e -> SettingsDialog.showDialog(mainWindow));
        menu.add(settingsItem);

        JMenuItem aboutItem = new JMenuItem(I18nUtils.getString(I18nKeys.ABOUT_TITLE));
        aboutItem.setIcon(AppIcons.APP.get(AppIcons.SIZE_SMALL));
        aboutItem.addActionListener(e -> AboutDialog.showDialog(mainWindow));
        menu.add(aboutItem);

        menu.addSeparator();

        JMenuItem exitItem = new JMenuItem(I18nUtils.getString(I18nKeys.COMMON_CLOSE));
        exitItem.setIcon(AppIcons.CLOSE_ROUNDED.get(AppIcons.SIZE_SMALL));
        exitItem.setAccelerator(isMac
                ? KeyStroke.getKeyStroke(KeyEvent.VK_Q, shortcutMask)
                : KeyStroke.getKeyStroke(KeyEvent.VK_F4, InputEvent.ALT_DOWN_MASK));
        exitItem.addActionListener(e -> {
            if (mainWindow != null) {
                mainWindow.handleWindowClosing();
            } else {
                System.exit(0);
            }
        });
        menu.add(exitItem);

        PopupMenuUtils.installToggleListener(menu, invoker);
        menu.show(invoker, 0, invoker.getHeight());
    }

    /**
     * 更新顶栏平铺排版图标的可见性与激活高亮状态。
     *
     * @param visible 是否可见（当会话标签数 >= 2 时显示）
     * @param active  是否处于激活高亮状态（平铺模式下高亮主题蓝并显示还原提示）
     */
    public void updateArrangeButton(boolean visible, boolean active) {
        if (arrangeBtn == null) {
            return;
        }
        SwingUtilities.invokeLater(() -> {
            arrangeBtn.setVisible(visible);
            if (active) {
                if (arrangeBtn instanceof CircularToolbarButton circular) {
                    circular.setActiveAccent(true);
                } else {
                    arrangeBtn.setIcon(AppIcons.ARRANGE.get(TOOLBAR_ICON_SIZE, Color.decode("#3574F0")));
                }
                arrangeBtn.setToolTipText(I18nUtils.getString(I18nKeys.TOPBAR_ARRANGE_RESTORE_TABS));
            } else {
                if (arrangeBtn instanceof CircularToolbarButton circular) {
                    circular.setActiveAccent(false);
                } else {
                    arrangeBtn.setIcon(AppIcons.ARRANGE.get(TOOLBAR_ICON_SIZE));
                }
                arrangeBtn.setToolTipText(I18nUtils.getString(I18nKeys.TOPBAR_ARRANGE_TILE_GRID));
            }
            rightBox.revalidate();
            rightBox.repaint();
        });
    }

    private void toggleSearchPopup() {
        if (GraphicsEnvironment.isHeadless()) {
            return;
        }
        hideFolderContextMenu();
        if (searchPopup == null) {
            searchPopup = new TopBarSearchPopup(mainWindow, searchBtn, this::getOrCreateAvatarIcon);
        }
        searchPopup.togglePopup();
    }

    private void openLanScannerDialog() {
        if (GraphicsEnvironment.isHeadless()) {
            return;
        }
        hideFolderContextMenu();
        if (searchPopup != null && searchPopup.isVisible()) {
            searchPopup.hidePopup();
        }
        if (lanScannerDialog != null && lanScannerDialog.isDisplayable()) {
            if ((lanScannerDialog.getExtendedState() & Frame.ICONIFIED) != 0) {
                lanScannerDialog.setExtendedState(lanScannerDialog.getExtendedState() & ~Frame.ICONIFIED);
            }
            if (!lanScannerDialog.isVisible()) {
                lanScannerDialog.setVisible(true);
            }
            lanScannerDialog.toFront();
            lanScannerDialog.requestFocus();
            return;
        }
        lanScannerDialog = new LanScannerDialog(mainWindow);
        lanScannerDialog.setVisible(true);
    }

    /**
     * 根据检测到的更新信息显隐顶栏「Update BoviniShell」胶囊按钮（传入 {@code null} 时隐藏）。
     */
    public void setUpdateAvailable(ReleaseInfo release) {
        if (updateAppBtn == null) {
            return;
        }
        Runnable apply = () -> {
            boolean show = release != null && release.getVersion() != null && !release.getVersion().isBlank();
            updateAppBtn.setVisible(show);
            if (updateAppGap != null) {
                updateAppGap.setVisible(show);
            }
            if (updateAppTrailingGap != null) {
                updateAppTrailingGap.setVisible(show);
            }
            if (show) {
                updateAppBtn.setText(I18nUtils.getString(I18nKeys.TOPBAR_UPDATE_BTN));
                updateAppBtn.setToolTipText(I18nUtils.getString(I18nKeys.TOPBAR_UPDATE_TOOLTIP, release.getVersion()));
            }
            if (rightBox != null) {
                rightBox.revalidate();
                rightBox.repaint();
            }
        };
        if (SwingUtilities.isEventDispatchThread()) {
            apply.run();
        } else {
            SwingUtilities.invokeLater(apply);
        }
    }

    private void openUpdateSettingsDialog() {
        if (GraphicsEnvironment.isHeadless()) {
            return;
        }
        hideFolderContextMenu();
        if (searchPopup != null && searchPopup.isVisible()) {
            searchPopup.hidePopup();
        }
        Window owner = mainWindow != null ? mainWindow : SwingUtilities.getWindowAncestor(this);
        SettingsDialog.showDialog(owner, SettingsDialog.CARD_ABOUT);
    }

    public JButton getUpdateAppBtn() {
        return updateAppBtn;
    }

    public JButton getSearchBtn() {
        return searchBtn;
    }

    public JButton getQuickPingBtn() {
        return quickPingBtn;
    }

    public JButton getArrangeBtn() {
        return arrangeBtn;
    }

    public JButton getLocalTerminalBtn() {
        return localTerminalBtn;
    }

    public JLabel getWindowsAppIconLabel() {
        return windowsAppIconLabel;
    }

    public JComponent getWindowsButtonsPlaceholder() {
        return windowsButtonsPlaceholder;
    }

    private void applyWindowsAppIconSlotSize(boolean compact) {
        if (windowsAppIconLabel == null) {
            return;
        }
        int slotWidth = compact ? WINDOWS_APP_ICON_COMPACT_SLOT_WIDTH : WINDOWS_APP_ICON_SLOT_WIDTH;
        int leftInset = compact ? 2 : 4;
        int iconSize = compact ? WINDOWS_APP_ICON_COMPACT_SIZE : WINDOWS_APP_ICON_SIZE;
        Dimension slotDim = new Dimension(slotWidth, TOOLBAR_BTN_SIZE);
        windowsAppIconLabel.setBorder(new EmptyBorder(0, leftInset, 0, 0));
        windowsAppIconLabel.setIcon(WindowsWindowUtils.createTopBarAppIcon(iconSize));
        windowsAppIconLabel.setPreferredSize(slotDim);
        windowsAppIconLabel.setMinimumSize(slotDim);
        windowsAppIconLabel.setMaximumSize(slotDim);
    }

    private void applyWindowsAppIconGapSize(boolean compact) {
        if (windowsAppIconGap == null) {
            return;
        }
        Dimension gapDim = new Dimension(compact ? 2 : 4, TOOLBAR_BTN_SIZE);
        windowsAppIconGap.setPreferredSize(gapDim);
        windowsAppIconGap.setMinimumSize(gapDim);
        windowsAppIconGap.setMaximumSize(gapDim);
    }

    /**
     * 动态应用紧凑排版模式（缩小顶栏高度与留白）
     */
    public void applyCompactMode(boolean compact) {
        int height = compact ? COMPACT_HEIGHT : AppConstants.DEFAULT_TOP_BAR_HEIGHT;
        setPreferredSize(new Dimension(-1, height));
        setMinimumSize(new Dimension(-1, height));
        applyWindowsAppIconSlotSize(compact);
        applyWindowsAppIconGapSize(compact);
        if (updateAppBtn != null) {
            updateAppBtn.applyCompactMode(compact);
        }
        revalidate();
        repaint();
    }
}
