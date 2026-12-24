package com.jgl.bovinishell.utils;

import com.formdev.flatlaf.FlatClientProperties;
import com.formdev.flatlaf.ui.FlatRootPaneUI;
import com.formdev.flatlaf.util.FontUtils;
import com.jgl.bovinishell.config.AppConfig;
import com.jgl.bovinishell.config.AppConstants;
import com.jgl.bovinishell.config.AppIcons;
import com.jgl.bovinishell.core.AppContext;
import com.jgl.bovinishell.repository.ConfigRepository;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import javax.imageio.ImageIO;
import javax.swing.Icon;
import javax.swing.JComponent;
import javax.swing.JFrame;
import javax.swing.JPanel;
import javax.swing.JRootPane;
import javax.swing.RootPaneContainer;
import javax.swing.UIManager;
import javax.swing.plaf.DimensionUIResource;
import java.awt.Color;
import java.awt.Component;
import java.awt.Dialog;
import java.awt.Dimension;
import java.awt.Font;
import java.awt.Frame;
import java.awt.Graphics;
import java.awt.Graphics2D;
import java.awt.GraphicsConfiguration;
import java.awt.GraphicsEnvironment;
import java.awt.Image;
import java.awt.Insets;
import java.awt.Rectangle;
import java.awt.RenderingHints;
import java.awt.Toolkit;
import java.awt.Window;
import java.awt.geom.AffineTransform;
import java.awt.image.BufferedImage;
import java.io.InputStream;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Windows 平台原生无边框沉浸式标题栏控制器 (WindowsWindowUtils)。
 * <p>
 * 参考 JetBrains IntelliJ IDEA New UI 在 Windows 10/11 上的单层融合顶栏架构：
 * <ul>
 *   <li>严格隔离于 Windows 平台（{@link #isWindows()}），对 macOS 端零影响；</li>
 *   <li>基于 FlatLaf 3.7 原生 DWM 边框引擎（{@code FlatClientProperties.FULL_WINDOW_CONTENT}），
 *       将最小化/最大化/关闭按钮无缝融入 42px（紧凑模式 34px）顶栏，同时完整保留 Windows 11 原生
 *       圆角、投影、120Hz 拖拽、Aero Snap、双击最大化/还原、右键系统菜单与 Maximize 悬停 Snap Layouts；</li>
 *   <li>提供高 DPI 锐利品牌应用图标及多分辨率任务栏/Alt+Tab 窗口图标，彻底消除默认 Java 咖啡杯图标；</li>
 *   <li>为采用自定义 {@code DialogTitleBarPanel} 的对话框与独立窗口启用同款单层融合标题栏
 *       （{@link #mergeCustomTitleBar(Window, int)}），杜绝 FlatLaf 标题栏与自定义标题栏双层叠加；</li>
 *   <li>支持深浅主题实时热切换与自定义顶栏背景色的高对比度前景自适应。</li>
 * </ul>
 */
public final class WindowsWindowUtils {
    private static final Logger log = LoggerFactory.getLogger(WindowsWindowUtils.class);

    private static final String OS_NAME = System.getProperty("os.name", "");
    private static final boolean IS_WINDOWS = isWindowsOsName(OS_NAME);
    private static final String APP_ICON_RESOURCE = "/icon/app/bovinishell.png";
    // 覆盖 Windows 100%~300% 全档位 DPI 缩放对应的 SM_CXSMICON (16..48) 与 SM_CXICON (32..96) 及高清预览尺寸，
    // 避免 125% DPI (40px) / 175% DPI (56px) 等档位因缺少精确尺寸被 JDK SunToolkit 回退居中缩小绘制。
    private static final int[] WINDOW_ICON_SIZES = {16, 20, 24, 28, 32, 36, 40, 48, 56, 64, 72, 80, 96, 128, 256};
    private static final int ALPHA_TRIM_THRESHOLD = 4;
    private static final int MIN_TITLE_BAR_HEIGHT = 28;
    private static final int MAX_TITLE_BAR_HEIGHT = 64;
    private static final int IDEA_WIN_BUTTON_WIDTH = 46;
    private static final int IDEA_WIN_BUTTON_DEFAULT_HEIGHT = 30;
    private static final int LUMINANCE_LIGHT_THRESHOLD = 135;
    private static final int STARTUP_HORIZONTAL_MARGIN = 32;
    private static final int STARTUP_VERTICAL_MARGIN_WITH_INSETS = 32;
    private static final int STARTUP_VERTICAL_MARGIN_NO_INSETS = 72;

    private static volatile boolean appIconLoaded = false;
    private static volatile BufferedImage cachedAppLogoImage;
    private static volatile List<Image> cachedWindowIcons;

    private WindowsWindowUtils() {
    }

    /**
     * 判断当前运行环境是否为 Windows 平台（同时确保与 macOS 互斥）。
     */
    public static boolean isWindows() {
        return IS_WINDOWS && !MacWindowUtils.isMac();
    }

    /**
     * 纯函数判定指定 {@code os.name} 字符串是否属于 Windows 平台（便于跨平台单元测试）。
     */
    static boolean isWindowsOsName(String osName) {
        if (osName == null || osName.isBlank()) {
            return false;
        }
        String lower = osName.toLowerCase(Locale.ROOT);
        return lower.contains("win") && !lower.contains("mac") && !lower.contains("darwin");
    }

    /**
     * 在非 macOS 平台上构造具备完整 CJK 中文与 Unicode 符号回退链的复合字体。
     * <p>
     * Windows 物理字体（如 {@code Consolas}、{@code JetBrains Mono}、{@code Cascadia Mono}、
     * {@code Microsoft YaHei UI}）各自存在字形缺口（等宽字体缺中文，雅黑缺 {@code ✓/⚠/✨} 等符号），
     * 直接 {@code new Font(...)} 会导致 Swing 表格、日志与弹窗出现 {@code □□□} 豆腐块乱码。
     * 基于 FlatLaf 复合字体封装后，既保留首选字体家族（及等宽排版指标），
     * 又可在调用 {@code deriveFont} 后持续具备完整的中文与符号系统回退能力。
     */
    public static Font createCompositeFont(String family, int style, int size) {
        int effectiveSize = size > 0 ? size : 13;
        if (family == null || family.isBlank()) {
            return new Font(Font.SANS_SERIF, style, effectiveSize);
        }
        try {
            Font composite = FontUtils.getCompositeFont(family, style, effectiveSize);
            if (composite != null) {
                return composite;
            }
        } catch (Throwable t) {
            log.debug("构造复合字体 [{}] 失败，回退至标准 AWT 字体: {}", family, t.getMessage());
        }
        return new Font(family, style, effectiveSize);
    }

    /**
     * 注册 Windows 平台 FlatLaf 原生标题栏按钮尺寸等 UI 默认令牌（对齐 Windows 11 / IDEA New UI 46px 按钮宽度）。
     * 仅在 Windows 平台生效，macOS 端直接跳过。
     */
    public static void configureTitlePaneDefaults() {
        if (!isWindows()) {
            return;
        }
        UIManager.put("TitlePane.buttonSize", new DimensionUIResource(IDEA_WIN_BUTTON_WIDTH, IDEA_WIN_BUTTON_DEFAULT_HEIGHT));
    }

    /**
     * 确保主窗口 {@link JRootPane} 已安装 {@link FlatRootPaneUI}。
     * <p>
     * 若主窗口构造早于 LookAndFeel 初始化，{@code JFrame} 构造期会默认安装 {@code MetalRootPaneUI}，
     * 导致 Windows 无法启用 FlatLaf 原生 DWM 无边框标题栏并回退为系统白色标题栏。
     */
    public static void ensureFlatRootPaneUi(JFrame frame) {
        if (!isWindows() || frame == null) {
            return;
        }
        JRootPane rootPane = frame.getRootPane();
        if (rootPane != null && !(rootPane.getUI() instanceof FlatRootPaneUI)) {
            rootPane.updateUI();
        }
    }

    /**
     * 为 Windows 主窗口启用 IntelliJ IDEA 风格单层融合标题栏（Full Window Content）。
     *
     * @param frame          主窗口实例
     * @param titleBarHeight 初始顶栏高度（标准 42px / 紧凑 34px）
     */
    public static void configureMainWindowTitleBar(JFrame frame, int titleBarHeight) {
        if (!isWindows() || frame == null) {
            return;
        }
        ensureFlatRootPaneUi(frame);
        JRootPane rootPane = frame.getRootPane();
        if (rootPane == null) {
            return;
        }
        int clampedHeight = clampTitleBarHeight(titleBarHeight);
        rootPane.putClientProperty(FlatClientProperties.USE_WINDOW_DECORATIONS, true);
        rootPane.putClientProperty(FlatClientProperties.FULL_WINDOW_CONTENT, true);
        rootPane.putClientProperty(FlatClientProperties.TITLE_BAR_SHOW_ICON, false);
        rootPane.putClientProperty(FlatClientProperties.TITLE_BAR_SHOW_TITLE, false);
        rootPane.putClientProperty(FlatClientProperties.TITLE_BAR_HEIGHT, clampedHeight);
        syncTitleBarColors(frame);
        applyWindowIcon(frame);
    }

    /**
     * 同步更新 Windows 主窗口原生标题栏高度（响应紧凑模式 42px ↔ 34px 热切换）。
     */
    public static void updateTitleBarHeight(JFrame frame, int titleBarHeight) {
        if (!isWindows() || frame == null) {
            return;
        }
        JRootPane rootPane = frame.getRootPane();
        if (rootPane == null) {
            return;
        }
        rootPane.putClientProperty(FlatClientProperties.TITLE_BAR_HEIGHT, clampTitleBarHeight(titleBarHeight));
        rootPane.revalidate();
        rootPane.repaint();
    }

    /**
     * 为采用自定义 {@code DialogTitleBarPanel} 的独立顶层窗口（JDialog / JFrame）启用单层融合标题栏，
     * 彻底消除 Windows 下「FlatLaf 居中标题栏 + 自定义左对齐标题栏」上下双层叠加的问题。
     * <p>
     * 复用主窗口同款的 FlatLaf 3.7 原生 DWM 边框引擎（{@code FlatClientProperties.FULL_WINDOW_CONTENT}）：
     * <ul>
     *   <li>内容区延伸至窗口顶端，FlatLaf 标题栏退化为仅含窗口控制按钮的透明浮层，并隐藏重复的原生标题与图标；</li>
     *   <li>浮层高度与自定义标题栏基准高度一致，由自定义标题栏在同一行内呈现左对齐标题；</li>
     *   <li>拖拽、双击最大化、右键系统菜单与窗口按钮均由 Win32 原生经 {@code WM_NCHITTEST} 命中测试接管，
     *       因此自定义标题栏容器在 Windows 下严禁挂载 {@code MouseListener}，否则会被判定为非标题栏区域而无法拖拽；</li>
     *   <li>窗口按钮右侧须预留 {@link #createWindowButtonsPlaceholder()} 占位，避免与自定义标题栏右侧工具组件重叠。</li>
     * </ul>
     * 仅在 Windows 非无头桌面且窗口未去除装饰时生效，macOS / Linux 与无头单测环境零影响。
     *
     * @param window        挂载自定义标题栏的顶层窗口
     * @param titleBarHeight 自定义标题栏基准高度（如 34px）
     * @return 是否已启用单层融合标题栏
     */
    public static boolean mergeCustomTitleBar(Window window, int titleBarHeight) {
        if (!isWindows() || window == null || GraphicsEnvironment.isHeadless()) {
            return false;
        }
        if (!(window instanceof RootPaneContainer rootPaneContainer) || isUndecoratedWindow(window)) {
            return false;
        }
        JRootPane rootPane = rootPaneContainer.getRootPane();
        if (rootPane == null) {
            return false;
        }
        rootPane.putClientProperty(FlatClientProperties.USE_WINDOW_DECORATIONS, true);
        rootPane.putClientProperty(FlatClientProperties.FULL_WINDOW_CONTENT, true);
        rootPane.putClientProperty(FlatClientProperties.TITLE_BAR_SHOW_TITLE, false);
        rootPane.putClientProperty(FlatClientProperties.TITLE_BAR_SHOW_ICON, false);
        rootPane.putClientProperty(FlatClientProperties.TITLE_BAR_HEIGHT, clampTitleBarHeight(titleBarHeight));
        return true;
    }

    private static boolean isUndecoratedWindow(Window window) {
        if (window instanceof Dialog dialog) {
            return dialog.isUndecorated();
        }
        return window instanceof Frame frame && frame.isUndecorated();
    }

    /**
     * 同步 Windows 主窗口融合标题栏底色及窗口控制按钮前景色，兼容深浅主题热切换与自定义四边 RGB 色彩。
     */
    public static void syncTitleBarColors(JFrame frame) {
        if (!isWindows() || frame == null) {
            return;
        }
        JRootPane rootPane = frame.getRootPane();
        if (rootPane == null) {
            return;
        }
        Color mainBg = ThemeUtils.getMainBackgroundColor();
        rootPane.putClientProperty(FlatClientProperties.TITLE_BAR_BACKGROUND, mainBg);
        Color customFg = resolveTitleBarForegroundOverride(mainBg, hasCustomFrameBackgroundColor());
        rootPane.putClientProperty(FlatClientProperties.TITLE_BAR_FOREGROUND, customFg);
    }

    /**
     * 计算指定标题栏底色下的窗口按钮前景色覆盖值：
     * 未配置自定义底色时返回 {@code null} 以遵循 FlatLaf 原生激活/失焦自动灰阶；
     * 配置自定义 RGB 底色时按感知亮度自动挑选高对比度浅灰或深炭黑。
     */
    static Color resolveTitleBarForegroundOverride(Color background, boolean hasCustomFrameColor) {
        if (!hasCustomFrameColor || background == null) {
            return null;
        }
        int luminance = computePerceivedLuminance(background);
        return luminance < LUMINANCE_LIGHT_THRESHOLD
                ? new Color(0xE6, 0xE8, 0xEB)
                : new Color(0x1E, 0x1F, 0x22);
    }

    static int computePerceivedLuminance(Color color) {
        if (color == null) {
            return 0;
        }
        return (color.getRed() * 299 + color.getGreen() * 587 + color.getBlue() * 114) / 1000;
    }

    static int clampTitleBarHeight(int titleBarHeight) {
        int effective = titleBarHeight > 0 ? titleBarHeight : AppConstants.DEFAULT_TOP_BAR_HEIGHT;
        return Math.clamp(effective, MIN_TITLE_BAR_HEIGHT, MAX_TITLE_BAR_HEIGHT);
    }

    /**
     * 创建与 FlatLaf {@code FULL_WINDOW_CONTENT} 联动的 Windows 右上角窗口控制按钮动态占位组件。
     * <p>
     * 占位宽度实时跟随 FlatLaf {@code FlatLaf.fullWindowContent.buttonsBounds}（自动适配 100%~250% DPI 缩放），
     * 确保顶栏右侧工具按钮（搜索、更多等）与最小化/最大化/关闭按钮永不重叠；无头单测环境下自动退化为 0×0。
     */
    public static JComponent createWindowButtonsPlaceholder() {
        JPanel placeholder = new JPanel() {
            @Override
            public Dimension getMinimumSize() {
                return getPreferredSize();
            }

            @Override
            public Dimension getMaximumSize() {
                return getPreferredSize();
            }
        };
        placeholder.setOpaque(false);
        placeholder.setAlignmentY(Component.CENTER_ALIGNMENT);
        placeholder.putClientProperty(FlatClientProperties.FULL_WINDOW_CONTENT_BUTTONS_PLACEHOLDER, "win");
        return placeholder;
    }

    /**
     * 为 Windows 主窗口应用适配当前屏幕可用工作区的默认启动尺寸与居中位置。
     * <p>
     * 以 {@link AppConstants#DEFAULT_WINDOW_WIDTH} × {@link AppConstants#DEFAULT_WINDOW_HEIGHT}
     * （1280 × 1020）为基准比例，在当前显示器扣除任务栏后的可用工作区内按原始宽高比等比例缩小并预留呼吸边距，
     * 确保底部状态栏区域（{@code StatusBarPanel}）及侧边栏底部图标完整露出、不被任务栏或屏幕底边遮挡。
     * 仅在 Windows 非无头桌面环境生效，对 macOS/Linux 零影响。
     *
     * @param frame 主窗口实例
     * @return 是否已成功应用 Windows 自适应启动边界
     */
    public static boolean applyDefaultStartupBounds(JFrame frame) {
        if (!isWindows() || frame == null || GraphicsEnvironment.isHeadless()) {
            return false;
        }
        try {
            GraphicsConfiguration gc = frame.getGraphicsConfiguration();
            if (gc == null) {
                gc = GraphicsEnvironment.getLocalGraphicsEnvironment()
                        .getDefaultScreenDevice()
                        .getDefaultConfiguration();
            }
            Rectangle screenBounds = gc != null ? gc.getBounds() : null;
            Insets screenInsets = gc != null ? Toolkit.getDefaultToolkit().getScreenInsets(gc) : null;
            Rectangle targetBounds = computeDefaultStartupBounds(
                    screenBounds,
                    screenInsets,
                    AppConstants.DEFAULT_WINDOW_WIDTH,
                    AppConstants.DEFAULT_WINDOW_HEIGHT
            );
            frame.setBounds(targetBounds);
            return true;
        } catch (Throwable t) {
            log.debug("计算 Windows 默认启动窗口尺寸异常，回退至标准默认尺寸: {}", t.getMessage());
            frame.setSize(AppConstants.DEFAULT_WINDOW_WIDTH, AppConstants.DEFAULT_WINDOW_HEIGHT);
            frame.setLocationRelativeTo(null);
            return false;
        }
    }

    /**
     * 纯函数计算 Windows 默认启动窗口的等比例缩小尺寸与居中边界（便于跨平台与无头单元测试）。
     *
     * @param screenBounds 当前显示器完整逻辑边界
     * @param screenInsets 当前显示器系统边栏（任务栏）占用边距，可为 {@code null}
     * @param baseWidth    原始基准宽度（如 1280）
     * @param baseHeight   原始基准高度（如 1020）
     * @return 等比例适配并居中于可用工作区内的目标窗口边界
     */
    static Rectangle computeDefaultStartupBounds(
            Rectangle screenBounds,
            Insets screenInsets,
            int baseWidth,
            int baseHeight
    ) {
        int safeBaseW = Math.max(1, baseWidth);
        int safeBaseH = Math.max(1, baseHeight);
        if (screenBounds == null || screenBounds.width <= 0 || screenBounds.height <= 0) {
            return new Rectangle(0, 0, safeBaseW, safeBaseH);
        }

        int leftInset = screenInsets != null ? Math.max(0, screenInsets.left) : 0;
        int rightInset = screenInsets != null ? Math.max(0, screenInsets.right) : 0;
        int topInset = screenInsets != null ? Math.max(0, screenInsets.top) : 0;
        int bottomInset = screenInsets != null ? Math.max(0, screenInsets.bottom) : 0;

        int usableX = screenBounds.x + leftInset;
        int usableY = screenBounds.y + topInset;
        int usableW = screenBounds.width - leftInset - rightInset;
        int usableH = screenBounds.height - topInset - bottomInset;
        if (usableW <= 0 || usableH <= 0) {
            return new Rectangle(screenBounds.x, screenBounds.y, safeBaseW, safeBaseH);
        }

        int verticalMargin = (topInset == 0 && bottomInset == 0)
                ? STARTUP_VERTICAL_MARGIN_NO_INSETS
                : STARTUP_VERTICAL_MARGIN_WITH_INSETS;
        int maxW = Math.max(1, usableW - STARTUP_HORIZONTAL_MARGIN);
        int maxH = Math.max(1, usableH - verticalMargin);

        double scale = Math.min(1.0d, Math.min((double) maxW / safeBaseW, (double) maxH / safeBaseH));
        int targetW = Math.clamp(Math.round(safeBaseW * scale), 1, Math.min(usableW, maxW));
        int targetH = Math.clamp(Math.round(safeBaseH * scale), 1, Math.min(usableH, maxH));

        int x = usableX + Math.max(0, (usableW - targetW) / 2);
        int y = usableY + Math.max(0, (usableH - targetH) / 2);
        return new Rectangle(x, y, targetW, targetH);
    }

    /**
     * 为 Windows 窗口设置多分辨率品牌图标，替换任务栏、Alt+Tab 与任务视图中的默认 Java 咖啡杯图标。
     */
    public static void applyWindowIcon(Window window) {
        if (!isWindows() || window == null) {
            return;
        }
        List<Image> icons = loadWindowIconImages();
        if (!icons.isEmpty()) {
            window.setIconImages(icons);
        }
    }

    /**
     * 创建适配 HiDPI 的顶栏品牌 Logo 图标（直接基于高分辨率 PNG 原图进行双三次抗锯齿绘制，任何 DPI 下保持锐利）。
     *
     * @param size 逻辑宽高（像素）
     * @return 品牌 Logo 图标
     */
    public static Icon createTopBarAppIcon(int size) {
        int clampedSize = Math.clamp(size, 14, 48);
        BufferedImage logo = loadAppLogoImage();
        if (logo == null) {
            return AppIcons.APP.get(clampedSize);
        }
        return new HiDpiImageIcon(logo, clampedSize);
    }

    /**
     * 加载并缓存 Windows 专用多分辨率窗口与任务栏图标列表。
     * <p>
     * 原始 {@code bovinishell.png} 保留了约 16% 的 macOS Dock 透明留白；
     * Windows 任务栏与缩略图预览要求图标视觉铺满画布（与微信、Chrome、IDEA 等 Windows 应用体量一致），
     * 因此在生成 Windows 窗口图标时先按透明通道裁切多余留白，再逐级双三次重采样至全档位 DPI 尺寸。
     */
    public static List<Image> loadWindowIconImages() {
        List<Image> cached = cachedWindowIcons;
        if (cached != null) {
            return cached;
        }
        BufferedImage source = loadAppLogoImage();
        if (source == null) {
            return Collections.emptyList();
        }
        BufferedImage trimmed = trimTransparentPadding(source);
        List<Image> images = new ArrayList<>(WINDOW_ICON_SIZES.length);
        for (int size : WINDOW_ICON_SIZES) {
            images.add(scaleHighQuality(trimmed, size, size));
        }
        List<Image> unmodifiable = Collections.unmodifiableList(images);
        cachedWindowIcons = unmodifiable;
        return unmodifiable;
    }

    /**
     * 裁切源图标四周多余的透明留白（保留完整抗锯齿边缘并保持正方形纵横比），
     * 专供 Windows 任务栏/窗口图标使用，不改动原图及 macOS 端展示效果。
     */
    static BufferedImage trimTransparentPadding(BufferedImage source) {
        if (source == null) {
            return null;
        }
        int w = source.getWidth();
        int h = source.getHeight();
        int minX = w;
        int minY = h;
        int maxX = -1;
        int maxY = -1;
        for (int y = 0; y < h; y++) {
            for (int x = 0; x < w; x++) {
                int alpha = (source.getRGB(x, y) >>> 24) & 0xFF;
                if (alpha > ALPHA_TRIM_THRESHOLD) {
                    if (x < minX) minX = x;
                    if (y < minY) minY = y;
                    if (x > maxX) maxX = x;
                    if (y > maxY) maxY = y;
                }
            }
        }
        if (maxX < minX || maxY < minY) {
            return source;
        }
        int contentW = maxX - minX + 1;
        int contentH = maxY - minY + 1;
        int side = Math.max(contentW, contentH);
        if (side >= Math.max(w, h)) {
            return source;
        }
        BufferedImage cropped = new BufferedImage(side, side, BufferedImage.TYPE_INT_ARGB);
        Graphics2D g2 = cropped.createGraphics();
        try {
            int dx = (side - contentW) / 2;
            int dy = (side - contentH) / 2;
            g2.drawImage(source, dx, dy, dx + contentW, dy + contentH,
                    minX, minY, maxX + 1, maxY + 1, null);
        } finally {
            g2.dispose();
        }
        return cropped;
    }

    private static BufferedImage loadAppLogoImage() {
        if (appIconLoaded) {
            return cachedAppLogoImage;
        }
        try (InputStream in = WindowsWindowUtils.class.getResourceAsStream(APP_ICON_RESOURCE)) {
            if (in != null) {
                cachedAppLogoImage = ImageIO.read(in);
            }
        } catch (Exception e) {
            log.debug("加载应用品牌图标资源 [{}] 失败: {}", APP_ICON_RESOURCE, e.getMessage());
        } finally {
            appIconLoaded = true;
        }
        return cachedAppLogoImage;
    }

    private static BufferedImage scaleHighQuality(BufferedImage source, int targetW, int targetH) {
        if (source == null || targetW <= 0 || targetH <= 0) {
            return source;
        }
        int srcW = source.getWidth();
        int srcH = source.getHeight();
        if (srcW == targetW && srcH == targetH) {
            return source;
        }
        if (targetW <= srcW && targetH <= srcH) {
            return downscaleAreaAverage(source, targetW, targetH);
        }
        return drawScaledBicubic(source, targetW, targetH);
    }

    /**
     * 预乘 Alpha 精确面积平均下采样（Premultiplied Area-Averaging Box Filter）：
     * <p>
     * 相比单步 {@code drawImage + BICUBIC}（大倍率缩小时跳采样导致严重锯齿、且非预乘透明边缘混黑产生黑晕），
     * 本算法对每个目标像素精确积分其在源图上覆盖的全部连续浮点面积，并在预乘 Alpha 空间累加后还原 RGB，
     * 彻底消除小尺寸品牌 Logo 的边缘毛刺、锯齿与黑边振铃。
     */
    static BufferedImage downscaleAreaAverage(BufferedImage source, int targetW, int targetH) {
        int srcW = source.getWidth();
        int srcH = source.getHeight();
        int[] srcPixels = source.getRGB(0, 0, srcW, srcH, null, 0, srcW);
        int[] dstPixels = new int[targetW * targetH];

        double scaleX = (double) srcW / targetW;
        double scaleY = (double) srcH / targetH;

        for (int dy = 0; dy < targetH; dy++) {
            double sy0 = dy * scaleY;
            double sy1 = (dy + 1) * scaleY;
            int iy0 = (int) Math.floor(sy0);
            int iy1 = Math.min(srcH - 1, (int) Math.ceil(sy1) - 1);

            for (int dx = 0; dx < targetW; dx++) {
                double sx0 = dx * scaleX;
                double sx1 = (dx + 1) * scaleX;
                int ix0 = (int) Math.floor(sx0);
                int ix1 = Math.min(srcW - 1, (int) Math.ceil(sx1) - 1);

                double sumW = 0.0;
                double sumA = 0.0;
                double sumR = 0.0;
                double sumG = 0.0;
                double sumB = 0.0;

                for (int sy = iy0; sy <= iy1; sy++) {
                    double wy = Math.min(sy1, sy + 1.0) - Math.max(sy0, sy);
                    if (wy <= 0.0) {
                        continue;
                    }
                    int rowOffset = sy * srcW;

                    for (int sx = ix0; sx <= ix1; sx++) {
                        double wx = Math.min(sx1, sx + 1.0) - Math.max(sx0, sx);
                        if (wx <= 0.0) {
                            continue;
                        }
                        double weight = wx * wy;
                        int argb = srcPixels[rowOffset + sx];
                        int a = (argb >>> 24) & 0xFF;
                        sumW += weight;
                        if (a > 0) {
                            double wa = weight * (a / 255.0);
                            sumA += weight * a;
                            sumR += wa * ((argb >>> 16) & 0xFF);
                            sumG += wa * ((argb >>> 8) & 0xFF);
                            sumB += wa * (argb & 0xFF);
                        }
                    }
                }

                if (sumW > 0.0 && sumA > 0.0) {
                    int outA = Math.clamp(Math.round(sumA / sumW), 0, 255);
                    double alphaNorm = sumA / 255.0;
                    int outR = Math.clamp(Math.round(sumR / alphaNorm), 0, 255);
                    int outG = Math.clamp(Math.round(sumG / alphaNorm), 0, 255);
                    int outB = Math.clamp(Math.round(sumB / alphaNorm), 0, 255);
                    dstPixels[dy * targetW + dx] = (outA << 24) | (outR << 16) | (outG << 8) | outB;
                }
            }
        }

        BufferedImage dst = new BufferedImage(targetW, targetH, BufferedImage.TYPE_INT_ARGB);
        dst.setRGB(0, 0, targetW, targetH, dstPixels, 0, targetW);
        return dst;
    }

    private static BufferedImage drawScaledBicubic(BufferedImage source, int targetW, int targetH) {
        BufferedImage dst = new BufferedImage(targetW, targetH, BufferedImage.TYPE_INT_ARGB);
        Graphics2D g2 = dst.createGraphics();
        try {
            g2.setRenderingHint(RenderingHints.KEY_INTERPOLATION, RenderingHints.VALUE_INTERPOLATION_BICUBIC);
            g2.setRenderingHint(RenderingHints.KEY_RENDERING, RenderingHints.VALUE_RENDER_QUALITY);
            g2.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
            g2.drawImage(source, 0, 0, targetW, targetH, null);
        } finally {
            g2.dispose();
        }
        return dst;
    }

    private static boolean hasCustomFrameBackgroundColor() {
        try {
            ConfigRepository repo = AppContext.getService(ConfigRepository.class);
            if (repo != null) {
                AppConfig cfg = repo.loadConfig();
                if (cfg != null) {
                    String hex = cfg.getFrameBackgroundColor();
                    return hex != null && !hex.isBlank();
                }
            }
        } catch (Throwable t) {
            log.trace("读取自定义顶栏颜色配置异常: {}", t.getMessage());
        }
        return false;
    }

    /**
     * 高 DPI 感知位图图标：按当前显示器的实际物理缩放倍率（如 100%/125%/150%/200%）
     * 使用预乘 Alpha 精确面积平均算法生成对应物理像素尺寸的缓存图像，并以 1:1 设备像素对齐直出，
     * 彻底消除大尺寸 PNG 单步缩小造成的锯齿毛刺与透明边缘黑晕。
     */
    private static final class HiDpiImageIcon implements Icon {
        private final BufferedImage source;
        private final int size;
        private final Map<Long, BufferedImage> scaledCache = new ConcurrentHashMap<>();

        private HiDpiImageIcon(BufferedImage source, int size) {
            this.source = source;
            this.size = size;
        }

        @Override
        public void paintIcon(Component c, Graphics g, int x, int y) {
            Graphics2D g2 = (Graphics2D) g.create();
            try {
                AffineTransform tx = g2.getTransform();
                double scaleX = Math.hypot(tx.getScaleX(), tx.getShearY());
                double scaleY = Math.hypot(tx.getShearX(), tx.getScaleY());
                if (scaleX <= 0.0) scaleX = 1.0;
                if (scaleY <= 0.0) scaleY = 1.0;

                int physW = Math.max(1, (int) Math.round(size * scaleX));
                int physH = Math.max(1, (int) Math.round(size * scaleY));
                long cacheKey = (((long) physW) << 32) | (physH & 0xFFFFFFFFL);
                BufferedImage crisp = scaledCache.computeIfAbsent(cacheKey, k -> scaleHighQuality(source, physW, physH));

                boolean axisAligned = Math.abs(tx.getShearX()) < 1e-6
                        && Math.abs(tx.getShearY()) < 1e-6
                        && tx.getScaleX() > 0.0
                        && tx.getScaleY() > 0.0;
                if (axisAligned) {
                    long px = Math.round(tx.getTranslateX() + x * tx.getScaleX());
                    long py = Math.round(tx.getTranslateY() + y * tx.getScaleY());
                    g2.setTransform(AffineTransform.getTranslateInstance(px, py));
                    g2.drawImage(crisp, 0, 0, null);
                } else {
                    g2.setRenderingHint(RenderingHints.KEY_INTERPOLATION, RenderingHints.VALUE_INTERPOLATION_BILINEAR);
                    g2.setRenderingHint(RenderingHints.KEY_RENDERING, RenderingHints.VALUE_RENDER_QUALITY);
                    g2.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
                    g2.drawImage(crisp, x, y, size, size, null);
                }
            } finally {
                g2.dispose();
            }
        }

        @Override
        public int getIconWidth() {
            return size;
        }

        @Override
        public int getIconHeight() {
            return size;
        }
    }
}
