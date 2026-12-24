package com.jgl.bovinishell.utils;

import com.formdev.flatlaf.FlatClientProperties;
import com.formdev.flatlaf.FlatDarkLaf;
import com.formdev.flatlaf.ui.FlatRootPaneUI;
import com.formdev.flatlaf.ui.FlatTitlePane;
import com.jgl.bovinishell.config.AppConstants;
import com.jgl.bovinishell.ui.FarLeftBarPanel;
import com.jgl.bovinishell.ui.MainWindow;
import com.jgl.bovinishell.ui.TopBarPanel;
import com.jgl.bovinishell.ui.dialog.DialogTitleBarPanel;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import javax.swing.Icon;
import javax.swing.JButton;
import javax.swing.JComponent;
import javax.swing.JDialog;
import javax.swing.JLabel;
import javax.swing.JRootPane;
import javax.swing.SwingUtilities;
import javax.swing.UIManager;
import java.awt.BorderLayout;
import java.awt.Color;
import java.awt.Component;
import java.awt.Container;
import java.awt.Dimension;
import java.awt.Dialog;
import java.awt.Frame;
import java.awt.Graphics2D;
import java.awt.GraphicsConfiguration;
import java.awt.GraphicsEnvironment;
import java.awt.Image;
import java.awt.Insets;
import java.awt.Point;
import java.awt.Rectangle;
import java.awt.Toolkit;
import java.awt.image.BufferedImage;
import java.lang.reflect.Field;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

/**
 * Windows 11 融合标题栏与顶栏布局回归测试 (WindowsTitleBarTest)。
 * <p>
 * 覆盖平台判定隔离、高度钳制、自定义底色对比度自适应、高 DPI 品牌图标、
 * 占位符与命中穿透规则，以及真实 Windows 桌面环境下 MainWindow 的 FlatLaf FULL_WINDOW_CONTENT 装配校验。
 */
class WindowsTitleBarTest {

    @BeforeAll
    static void setUpLaf() {
        try {
            FlatDarkLaf.setup();
        } catch (Throwable ignored) {
        }
    }

    @Test
    @DisplayName("验证 Windows 平台识别与 macOS/Linux 严格互斥，避免影响 macOS 端实现")
    void testOsDetectionStrictIsolation() {
        assertTrue(WindowsWindowUtils.isWindowsOsName("Windows 11"));
        assertTrue(WindowsWindowUtils.isWindowsOsName("Windows 10"));
        assertFalse(WindowsWindowUtils.isWindowsOsName("Mac OS X"));
        assertFalse(WindowsWindowUtils.isWindowsOsName("macOS"));
        assertFalse(WindowsWindowUtils.isWindowsOsName("Darwin"));
        assertFalse(WindowsWindowUtils.isWindowsOsName("Linux"));
        assertFalse(WindowsWindowUtils.isWindowsOsName(""));
        assertFalse(WindowsWindowUtils.isWindowsOsName(null));
    }

    @Test
    @DisplayName("验证标题栏高度钳制与自定义背景色前景色对比度自适应计算")
    void testHeightClampingAndForegroundContrast() {
        assertEquals(AppConstants.DEFAULT_TOP_BAR_HEIGHT, WindowsWindowUtils.clampTitleBarHeight(0));
        assertEquals(28, WindowsWindowUtils.clampTitleBarHeight(10));
        assertEquals(34, WindowsWindowUtils.clampTitleBarHeight(34));
        assertEquals(42, WindowsWindowUtils.clampTitleBarHeight(42));
        assertEquals(64, WindowsWindowUtils.clampTitleBarHeight(120));

        assertNull(WindowsWindowUtils.resolveTitleBarForegroundOverride(new Color(0x2B, 0x2D, 0x30), false),
                "未自定义顶栏颜色时应返回 null，沿用 FlatLaf 原生激活/失焦前景态");
        Color lightFg = WindowsWindowUtils.resolveTitleBarForegroundOverride(new Color(0x1E, 0x24, 0x30), true);
        assertNotNull(lightFg);
        assertTrue(WindowsWindowUtils.computePerceivedLuminance(lightFg) > 200,
                "深色自定义底色下应自动采用浅色高对比按钮前景");

        Color darkFg = WindowsWindowUtils.resolveTitleBarForegroundOverride(new Color(0xEC, 0xF0, 0xF5), true);
        assertNotNull(darkFg);
        assertTrue(WindowsWindowUtils.computePerceivedLuminance(darkFg) < 60,
                "浅色自定义底色下应自动采用深色高对比按钮前景");
    }

    @Test
    @DisplayName("验证品牌 Logo 图标与 Windows 全档位 HiDPI 满幅任务栏窗口图标资源正常加载")
    void testBrandAppIconAndWindowIconImages() {
        List<Image> windowIcons = WindowsWindowUtils.loadWindowIconImages();
        assertFalse(windowIcons.isEmpty(), "应成功从 /icon/app/bovinishell.png 生成多分辨率窗口图标");
        List<Integer> widths = windowIcons.stream().map(img -> img.getWidth(null)).toList();
        for (int required : List.of(16, 20, 24, 32, 40, 48, 56, 64, 96, 128, 256)) {
            assertTrue(widths.contains(required),
                    "Windows 任务栏多分辨率图标必须包含精确 DPI 尺寸 " + required + "px，防止被 SunToolkit 回退缩小");
        }

        // 验证 32px / 40px 任务栏图标已裁切原图 macOS Dock 透明留白，有效主体占比 >= 95%（与微信/Chrome 体量一致）
        for (Image img : windowIcons) {
            if (img instanceof BufferedImage bi && (bi.getWidth() == 32 || bi.getWidth() == 40 || bi.getWidth() == 48)) {
                double fillRatio = measureOpaqueFillRatio(bi);
                assertTrue(fillRatio >= 0.95,
                        "Windows 任务栏图标 " + bi.getWidth() + "px 有效图形占比应 >= 95%，实际为: " + fillRatio);
            }
        }

        Icon topBarIcon = WindowsWindowUtils.createTopBarAppIcon(24);
        assertNotNull(topBarIcon);
        assertEquals(24, topBarIcon.getIconWidth());
        assertEquals(24, topBarIcon.getIconHeight());

        BufferedImage canvas = new BufferedImage(24, 24, BufferedImage.TYPE_INT_ARGB);
        Graphics2D g2 = canvas.createGraphics();
        try {
            assertDoesNotThrow(() -> topBarIcon.paintIcon(new JLabel(), g2, 0, 0));
        } finally {
            g2.dispose();
        }
        int centerAlpha = (canvas.getRGB(12, 12) >>> 24) & 0xFF;
        assertTrue(centerAlpha > 200, "顶栏品牌 Logo 中心区域应渲染出清晰不透明像素");

        // 模拟 125% DPI (24px -> 30x30 物理像素) 校验预乘 Alpha 面积平均抗锯齿：
        // 边缘应产生平滑半透明过渡像素且蓝框外缘半透明像素不混黑（消除黑晕毛刺）
        BufferedImage hiDpiCanvas = new BufferedImage(30, 30, BufferedImage.TYPE_INT_ARGB);
        Graphics2D hg2 = hiDpiCanvas.createGraphics();
        try {
            hg2.scale(1.25, 1.25);
            topBarIcon.paintIcon(new JLabel(), hg2, 0, 0);
        } finally {
            hg2.dispose();
        }
        int semiTransparentEdgePixels = 0;
        int darkHaloPixels = 0;
        for (int y = 0; y < 30; y++) {
            for (int x = 0; x < 30; x++) {
                int argb = hiDpiCanvas.getRGB(x, y);
                int a = (argb >>> 24) & 0xFF;
                int r = (argb >>> 16) & 0xFF;
                int g = (argb >>> 8) & 0xFF;
                int b = argb & 0xFF;
                if (a > 10 && a < 245) {
                    semiTransparentEdgePixels++;
                    // 外围蓝框边缘半透明像素应保持纯净蓝色亮度（B 通道高），不应混入透明黑导致 B < 120
                    if (b < 120 && r < 40 && g < 40) {
                        darkHaloPixels++;
                    }
                }
            }
        }
        assertTrue(semiTransparentEdgePixels >= 20,
                "125% DPI 下顶栏品牌 Logo 应具备平滑的抗锯齿半透明过渡边缘，实际为: " + semiTransparentEdgePixels);
        assertEquals(0, darkHaloPixels,
                "预乘 Alpha 面积平均下采样不应在蓝色圆角外缘产生混黑暗边毛刺");
    }

    private static double measureOpaqueFillRatio(BufferedImage img) {
        int w = img.getWidth();
        int h = img.getHeight();
        int minX = w;
        int minY = h;
        int maxX = -1;
        int maxY = -1;
        for (int y = 0; y < h; y++) {
            for (int x = 0; x < w; x++) {
                if (((img.getRGB(x, y) >>> 24) & 0xFF) > 10) {
                    if (x < minX) minX = x;
                    if (y < minY) minY = y;
                    if (x > maxX) maxX = x;
                    if (y > maxY) maxY = y;
                }
            }
        }
        if (maxX < minX || maxY < minY) {
            return 0.0;
        }
        double rx = (double) (maxX - minX + 1) / w;
        double ry = (double) (maxY - minY + 1) / h;
        return Math.min(rx, ry);
    }

    @Test
    @DisplayName("验证 Windows 窗口控制按钮占位组件属性与 BoxLayout 尺寸锁定语义")
    void testWindowButtonsPlaceholderContract() {
        JComponent placeholder = WindowsWindowUtils.createWindowButtonsPlaceholder();
        assertNotNull(placeholder);
        assertFalse(placeholder.isOpaque());
        assertEquals("win", placeholder.getClientProperty(FlatClientProperties.FULL_WINDOW_CONTENT_BUTTONS_PLACEHOLDER));
        assertEquals(placeholder.getPreferredSize(), placeholder.getMinimumSize());
        assertEquals(placeholder.getPreferredSize(), placeholder.getMaximumSize());
    }

    @Test
    @DisplayName("验证 Windows 环境下 TopBarPanel 品牌图标对齐、无遮断 MouseListener 与右侧窗口按钮占位")
    void testWindowsTopBarLayoutAndCaptionHitTestSafety() throws Exception {
        if (!WindowsWindowUtils.isWindows()) {
            return;
        }
        TopBarPanel topBar = new TopBarPanel();
        assertNull(topBar.getClientProperty(FlatClientProperties.COMPONENT_TITLE_BAR_CAPTION),
                "Windows 下 TopBarPanel 容器不应设置静态 Boolean titleBarCaption，避免拦截子按钮点击");
        assertEquals(0, topBar.getMouseListeners().length,
                "Windows 下 TopBarPanel 容器不得挂载 MouseListener，确保 FlatTitlePane 原生 WM_NCHITTEST 准确穿透");

        Field centerBoxField = TopBarPanel.class.getDeclaredField("centerBox");
        centerBoxField.setAccessible(true);
        JComponent centerBox = (JComponent) centerBoxField.get(topBar);
        assertEquals(0, centerBox.getMouseListeners().length,
                "Windows 下 centerBox 不得挂载 MouseListener，由 Win32 原生处理拖拽与双击最大化");

        JLabel appIconLabel = topBar.getWindowsAppIconLabel();
        assertNotNull(appIconLabel, "Windows 顶栏左上角应展示品牌 Logo");
        assertNotNull(appIconLabel.getIcon());
        assertEquals(0, appIconLabel.getMouseListeners().length,
                "品牌 Logo 标签不应挂载 MouseListener，确保左上角标题栏区域可顺畅拖拽");
        assertEquals(36, appIconLabel.getPreferredSize().width,
                "标准模式下品牌 Logo 槽位宽度应与 FarLeftBarPanel (36px) 严格同轴对齐");

        JComponent placeholder = topBar.getWindowsButtonsPlaceholder();
        assertNotNull(placeholder, "Windows 顶栏右侧应挂载窗口控制按钮动态占位符");
        assertEquals("win", placeholder.getClientProperty(FlatClientProperties.FULL_WINDOW_CONTENT_BUTTONS_PLACEHOLDER));

        // 紧凑模式联动校验
        topBar.applyCompactMode(true);
        assertEquals(TopBarPanel.COMPACT_HEIGHT, topBar.getPreferredSize().height);
        assertEquals(30, appIconLabel.getPreferredSize().width,
                "紧凑模式下品牌 Logo 槽位宽度应同步收缩至 30px 以对齐 FarLeftBarPanel");

        // 还原标准模式并验证与 FarLeftBarPanel 图标同轴
        topBar.applyCompactMode(false);
        assertEquals(AppConstants.DEFAULT_TOP_BAR_HEIGHT, topBar.getPreferredSize().height);
        topBar.setSize(900, AppConstants.DEFAULT_TOP_BAR_HEIGHT);
        topBar.doLayout();
        for (var child : topBar.getComponents()) {
            if (child instanceof Container container) {
                container.doLayout();
            }
        }
        FarLeftBarPanel farLeft = new FarLeftBarPanel();
        assertEquals(farLeft.getPreferredSize().width, appIconLabel.getWidth());

        Point iconCenter = SwingUtilities.convertPoint(
                appIconLabel, appIconLabel.getInsets().left + (appIconLabel.getWidth() - appIconLabel.getInsets().left) / 2,
                appIconLabel.getHeight() / 2, topBar);
        assertEquals(20, iconCenter.x, "Windows 顶栏品牌图标中心 X 坐标应与左侧栏导航图标严格同轴 (x=20)");

        JButton localTerminalBtn = topBar.getLocalTerminalBtn();
        assertTrue(localTerminalBtn.getMouseListeners().length > 0,
                "工具栏按钮自身保留 Swing MouseListener，确保 FlatTitlePane 将其识别为可点击控件而非拖拽区");
    }

    @Test
    @DisplayName("验证 Windows 默认启动窗口按 1280x1020 同比例缩小并完整露出底部区域（覆盖主流 DPI 与任务栏场景）")
    void testWindowsDefaultStartupBoundsProportionalScaling() {
        double expectedRatio = (double) AppConstants.DEFAULT_WINDOW_WIDTH / AppConstants.DEFAULT_WINDOW_HEIGHT;

        // 1. 1920x1080 @ 125% DPI (1536x864)，底部任务栏 48px
        Rectangle laptop125 = WindowsWindowUtils.computeDefaultStartupBounds(
                new Rectangle(0, 0, 1536, 864),
                new Insets(0, 0, 48, 0),
                AppConstants.DEFAULT_WINDOW_WIDTH,
                AppConstants.DEFAULT_WINDOW_HEIGHT
        );
        assertEquals(984, laptop125.width);
        assertEquals(784, laptop125.height);
        assertEquals(expectedRatio, (double) laptop125.width / laptop125.height, 0.005,
                "缩小后必须保持 1280:1020 同比例纵横比");
        assertTrue(laptop125.y >= 16, "顶部应留有呼吸间距");
        assertTrue(laptop125.y + laptop125.height <= 864 - 48 - 16,
                "底部必须位于 Windows 任务栏上方并完整露出底部状态栏区域");

        // 2. 1920x1080 @ 125% DPI (1536x864)，任务栏自动隐藏 (insets=0)
        Rectangle laptopAutoHide = WindowsWindowUtils.computeDefaultStartupBounds(
                new Rectangle(0, 0, 1536, 864),
                new Insets(0, 0, 0, 0),
                AppConstants.DEFAULT_WINDOW_WIDTH,
                AppConstants.DEFAULT_WINDOW_HEIGHT
        );
        assertEquals(994, laptopAutoHide.width);
        assertEquals(792, laptopAutoHide.height);
        assertEquals(expectedRatio, (double) laptopAutoHide.width / laptopAutoHide.height, 0.005);
        assertTrue(laptopAutoHide.y + laptopAutoHide.height <= 864 - 36,
                "任务栏自动隐藏场景下也应预留底部空间，完整露出底部区域");

        // 3. 1920x1080 @ 150% DPI (1280x720)，底部任务栏 48px
        Rectangle laptop150 = WindowsWindowUtils.computeDefaultStartupBounds(
                new Rectangle(0, 0, 1280, 720),
                new Insets(0, 0, 48, 0),
                AppConstants.DEFAULT_WINDOW_WIDTH,
                AppConstants.DEFAULT_WINDOW_HEIGHT
        );
        assertEquals(803, laptop150.width);
        assertEquals(640, laptop150.height);
        assertEquals(expectedRatio, (double) laptop150.width / laptop150.height, 0.005);
        assertTrue(laptop150.y + laptop150.height <= 720 - 48 - 16);

        // 4. 1920x1080 @ 100% DPI (1920x1080)，底部任务栏 48px
        Rectangle desktop1080p = WindowsWindowUtils.computeDefaultStartupBounds(
                new Rectangle(0, 0, 1920, 1080),
                new Insets(0, 0, 48, 0),
                AppConstants.DEFAULT_WINDOW_WIDTH,
                AppConstants.DEFAULT_WINDOW_HEIGHT
        );
        assertEquals(1255, desktop1080p.width);
        assertEquals(1000, desktop1080p.height);
        assertEquals(expectedRatio, (double) desktop1080p.width / desktop1080p.height, 0.005);
        assertTrue(desktop1080p.y + desktop1080p.height <= 1080 - 48 - 16);

        // 5. 高分大屏 2560x1440 @ 125% DPI (2048x1152)，应维持 1280x1020 不放大并居中
        Rectangle desktop2k = WindowsWindowUtils.computeDefaultStartupBounds(
                new Rectangle(0, 0, 2048, 1152),
                new Insets(0, 0, 48, 0),
                AppConstants.DEFAULT_WINDOW_WIDTH,
                AppConstants.DEFAULT_WINDOW_HEIGHT
        );
        assertEquals(AppConstants.DEFAULT_WINDOW_WIDTH, desktop2k.width);
        assertEquals(AppConstants.DEFAULT_WINDOW_HEIGHT, desktop2k.height);
        assertEquals((2048 - 1280) / 2, desktop2k.x);
        assertEquals((1152 - 48 - 1020) / 2, desktop2k.y);

        // 6. 副屏负坐标多显示器支持
        Rectangle secondaryMonitor = WindowsWindowUtils.computeDefaultStartupBounds(
                new Rectangle(-1536, 0, 1536, 864),
                new Insets(0, 0, 48, 0),
                AppConstants.DEFAULT_WINDOW_WIDTH,
                AppConstants.DEFAULT_WINDOW_HEIGHT
        );
        assertTrue(secondaryMonitor.x >= -1536 && secondaryMonitor.x + secondaryMonitor.width <= 0,
                "副屏负坐标下居中结果应严格落在副屏水平范围内");
    }

    @Test
    @DisplayName("验证真实 Windows 桌面环境下 MainWindow 启用 FlatRootPaneUI、FULL_WINDOW_CONTENT 与动态高度同步")
    void testMainWindowFullWindowContentOnWindowsDesktop() throws Exception {
        if (!WindowsWindowUtils.isWindows() || GraphicsEnvironment.isHeadless()) {
            return;
        }
        SwingUtilities.invokeAndWait(() -> {
            MainWindow mainWindow = null;
            try {
                ThemeUtils.initLookAndFeel();
                mainWindow = new MainWindow();
                JRootPane rootPane = mainWindow.getRootPane();

                assertInstanceOf(FlatRootPaneUI.class, rootPane.getUI(),
                        "Windows 下 MainWindow 必须安装 FlatRootPaneUI 以启用原生 DWM 标题栏");
                assertEquals(Boolean.TRUE, rootPane.getClientProperty(FlatClientProperties.USE_WINDOW_DECORATIONS));
                assertEquals(Boolean.TRUE, rootPane.getClientProperty(FlatClientProperties.FULL_WINDOW_CONTENT));
                assertEquals(Boolean.FALSE, rootPane.getClientProperty(FlatClientProperties.TITLE_BAR_SHOW_ICON));
                assertEquals(Boolean.FALSE, rootPane.getClientProperty(FlatClientProperties.TITLE_BAR_SHOW_TITLE));
                assertEquals(ThemeUtils.getMainBackgroundColor(),
                        rootPane.getClientProperty(FlatClientProperties.TITLE_BAR_BACKGROUND));
                assertFalse(mainWindow.getIconImages().isEmpty(),
                        "Windows 主窗口应设置多分辨率品牌图标替代默认 Java 咖啡杯");
                Dimension buttonSize = UIManager.getDimension("TitlePane.buttonSize");
                assertNotNull(buttonSize);
                assertEquals(46, buttonSize.width);

                // 校验 Windows 默认启动尺寸已按 1280x1020 同比例适配当前屏幕工作区且完整露出底部
                GraphicsConfiguration gc = mainWindow.getGraphicsConfiguration();
                Rectangle screenBounds = gc.getBounds();
                Insets screenInsets = Toolkit.getDefaultToolkit().getScreenInsets(gc);
                int usableBottom = screenBounds.y + screenBounds.height - screenInsets.bottom;
                Rectangle winBounds = mainWindow.getBounds();
                assertTrue(winBounds.width <= AppConstants.DEFAULT_WINDOW_WIDTH);
                assertTrue(winBounds.height <= AppConstants.DEFAULT_WINDOW_HEIGHT);
                assertTrue(winBounds.y >= screenBounds.y + screenInsets.top,
                        "Windows 主窗口顶部不得超出工作区上边界");
                assertTrue(winBounds.y + winBounds.height < usableBottom,
                        "Windows 主窗口底部必须严格位于任务栏/工作区底边之上以露出底部区域");
                double expectedRatio = (double) AppConstants.DEFAULT_WINDOW_WIDTH / AppConstants.DEFAULT_WINDOW_HEIGHT;
                assertEquals(expectedRatio, (double) winBounds.width / winBounds.height, 0.01,
                        "Windows 主窗口启动尺寸应保持 1280:1020 等比例缩放");

                // 切换紧凑模式时同步更新 TITLE_BAR_HEIGHT
                mainWindow.applyCompactMode(true);
                assertEquals(TopBarPanel.COMPACT_HEIGHT,
                        rootPane.getClientProperty(FlatClientProperties.TITLE_BAR_HEIGHT));

                mainWindow.applyCompactMode(false);
                assertEquals(AppConstants.DEFAULT_TOP_BAR_HEIGHT,
                        rootPane.getClientProperty(FlatClientProperties.TITLE_BAR_HEIGHT));
            } catch (Exception e) {
                throw new RuntimeException(e);
            } finally {
                if (mainWindow != null) {
                    mainWindow.dispose();
                }
            }
        });
    }

    @Test
    @DisplayName("验证真实 Windows 桌面环境下挂载自定义 DialogTitleBarPanel 的对话框融合为单层标题栏（不出现双层叠加）")
    void testDialogCustomTitleBarMergedOnWindowsDesktop() throws Exception {
        if (!WindowsWindowUtils.isWindows() || GraphicsEnvironment.isHeadless()) {
            return;
        }
        SwingUtilities.invokeAndWait(() -> {
            ThemeUtils.initLookAndFeel();
            JDialog dialog = new JDialog((Frame) null, "MergeTest", Dialog.ModalityType.MODELESS);
            try {
                dialog.getContentPane().setLayout(new BorderLayout());
                DialogTitleBarPanel titleBar = new DialogTitleBarPanel(dialog, "MergeTest");
                JButton trailingBtn = new JButton("Action");
                titleBar.setTrailingComponent(trailingBtn);
                dialog.getContentPane().add(titleBar, BorderLayout.NORTH);
                dialog.getContentPane().add(new JLabel("body"), BorderLayout.CENTER);
                dialog.addNotify();
                dialog.setSize(460, 150);
                dialog.validate();

                JRootPane rootPane = dialog.getRootPane();
                assertEquals(Boolean.TRUE, rootPane.getClientProperty(FlatClientProperties.FULL_WINDOW_CONTENT),
                        "Windows 下自定义标题栏对话框应启用 FlatLaf Full Window Content，使内容区延伸至窗口顶端");
                assertEquals(Boolean.FALSE, rootPane.getClientProperty(FlatClientProperties.TITLE_BAR_SHOW_TITLE),
                        "Windows 下应隐藏 FlatLaf 原生标题，避免与自定义左对齐标题重复");
                assertEquals(Boolean.FALSE, rootPane.getClientProperty(FlatClientProperties.TITLE_BAR_SHOW_ICON),
                        "Windows 下应隐藏 FlatLaf 原生标题图标");
                assertEquals(DialogTitleBarPanel.DEFAULT_HEIGHT,
                        rootPane.getClientProperty(FlatClientProperties.TITLE_BAR_HEIGHT),
                        "FlatLaf 窗口按钮浮层高度应与自定义标题栏基准高度一致");
                assertEquals(0, titleBar.getMouseListeners().length,
                        "Windows 融合标题栏由 Win32 原生接管拖拽，自定义标题栏容器不得挂载 MouseListener");
                assertEquals(0, titleBar.getMouseMotionListeners().length,
                        "Windows 融合标题栏容器不得挂载 MouseMotionListener，避免遮断 WM_NCHITTEST");

                // 内容区应铺满整个分层窗格（标题栏浮层叠加其上），不再被 FlatLaf 标题栏向下挤压
                Container contentPane = dialog.getContentPane();
                assertEquals(0, contentPane.getY(), "Full Window Content 下内容区应从窗口顶端开始");
                assertEquals(rootPane.getLayeredPane().getHeight(), contentPane.getHeight());

                // FlatLaf 标题栏应收缩为紧贴右边缘的窗口控制按钮浮层，且高度与自定义标题栏一致
                FlatTitlePane titlePane = (FlatTitlePane) java.util.Arrays.stream(rootPane.getLayeredPane().getComponents())
                        .filter(FlatTitlePane.class::isInstance)
                        .findFirst()
                        .orElseThrow(() -> new AssertionError("未找到 FlatTitlePane 窗口按钮浮层"));
                assertEquals(0, titlePane.getY());
                assertEquals(DialogTitleBarPanel.DEFAULT_HEIGHT, titlePane.getHeight());
                assertEquals(rootPane.getLayeredPane().getWidth() - titlePane.getWidth(), titlePane.getX(),
                        "窗口控制按钮浮层应紧贴窗口右边缘");

                // 窗口按钮占位应位于右侧工具组件右边（二者同处右侧容器，坐标基准一致），避免关闭按钮遮挡工具组件
                JComponent placeholder = findWindowButtonsPlaceholder(titleBar);
                assertNotNull(placeholder, "融合标题栏右侧应挂载窗口控制按钮占位符");
                Container placeholderParent = placeholder.getParent();
                Container trailingWrapper = trailingBtn.getParent();
                assertSame(placeholderParent, trailingWrapper.getParent(), "占位符与工具组件应同处右侧容器");
                assertTrue(placeholder.getX() >= trailingWrapper.getX() + trailingWrapper.getWidth(),
                        "窗口按钮占位必须位于工具组件右侧: placeholder=" + placeholder.getBounds()
                                + ", trailingWrapper=" + trailingWrapper.getBounds());
            } catch (Exception e) {
                throw new RuntimeException(e);
            } finally {
                dialog.dispose();
            }
        });
    }

    private static JComponent findWindowButtonsPlaceholder(Container root) {
        for (Component c : root.getComponents()) {
            if (c instanceof JComponent jc
                    && "win".equals(jc.getClientProperty(FlatClientProperties.FULL_WINDOW_CONTENT_BUTTONS_PLACEHOLDER))) {
                return jc;
            }
            if (c instanceof Container child) {
                JComponent found = findWindowButtonsPlaceholder(child);
                if (found != null) {
                    return found;
                }
            }
        }
        return null;
    }
}
