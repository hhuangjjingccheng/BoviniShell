package com.jgl.bovinishell.utils;

import com.formdev.flatlaf.FlatLaf;
import com.formdev.flatlaf.extras.FlatAnimatedLafChange;
import com.formdev.flatlaf.themes.FlatMacDarkLaf;
import com.formdev.flatlaf.themes.FlatMacLightLaf;
import com.jgl.bovinishell.config.AppConfig;
import com.jgl.bovinishell.config.AppConstants;
import com.jgl.bovinishell.core.AppContext;
import com.jgl.bovinishell.repository.ConfigRepository;
import com.jgl.bovinishell.ui.ThemeRefreshable;
import com.jgl.bovinishell.ui.dialog.DialogWallpaperSupport;

import javax.swing.*;
import javax.swing.border.AbstractBorder;
import javax.swing.border.Border;
import javax.swing.plaf.ColorUIResource;
import javax.swing.plaf.UIResource;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import java.awt.*;
import java.awt.geom.Rectangle2D;
import java.awt.geom.RoundRectangle2D;
import java.util.function.Supplier;
import com.formdev.flatlaf.FlatClientProperties;

/**
 * 主题工具类，统一管理 FlatLaf 主题、全应用语义化色彩 Token 字典以及全局标准圆角弧度体系。
 */
public class ThemeUtils {
    private static final Logger log = LoggerFactory.getLogger(ThemeUtils.class);
    private static String currentThemeOverride = null;

    /**
     * 获取主工作区与悬浮卡片的标准圆角弧度。
     */
    public static int getCardArc() {
        return AppConstants.DEFAULT_CARD_ARC;
    }

    /**
     * 获取悬浮卡片主体背景色 (深色模式下为深黑 #1E1E1E，浅色模式下为纯白)。
     */
    public static Color getCardBackgroundColor() {
        return isDark() ? new Color(0x1E, 0x1E, 0x1E) : Color.WHITE;
    }

    /**
     * 获取当前生效的应用全局配置对象。
     */
    private static AppConfig getAppConfig() {
        try {
            ConfigRepository repo = AppContext.getService(ConfigRepository.class);
            if (repo != null) {
                return repo.loadConfig();
            }
        } catch (Throwable t) {
            log.trace("获取 ConfigRepository 配置仓储失败: {}", t.getMessage());
        }
        return new AppConfig();
    }

    /**
     * 获取主工作台与外层主体背景色 (深色模式下为质感卡片灰 #2B2D30，浅色模式下为 #EBECF0)。
     * 严格保持 100% 原始不透明度，确保卡片内外层级与对比度精准呈现，杜绝黑底反向混色。
     */
    public static Color getMainBackgroundColor() {
        return getOpaqueMainBackgroundColor();
    }

    /**
     * 获取主工作台与卡片外区域的半透明调和色 (默认纯净毛玻璃：完全透通，alpha = 0；支持用户调节透明度与 RGB 颜色)，
     * 专供主窗口 contentPane 作为透通/着色底色与底层 NSVisualEffectView 原生融合。
     */
    public static Color getTranslucentMainBackgroundColor() {
        Color base = getOpaqueMainBackgroundColor();
        int transparency = 100;
        try {
            AppConfig config = getAppConfig();
            if (config != null) {
                transparency = config.getFrameBackgroundTransparency();
            }
        } catch (Throwable t) {
            log.trace("读取框架半透明度配置异常: {}", t.getMessage());
        }
        int clampedTransparency = Math.clamp(transparency, 0, 100);
        int alpha = Math.round(255 * (100 - clampedTransparency) / 100.0f);
        return new Color(base.getRed(), base.getGreen(), base.getBlue(), alpha);
    }

    /**
     * 获取主题默认的四边纯不透明背景基色 (深色 #2B2D30，浅色 #EBECF0)。
     */
    public static Color getDefaultOpaqueMainBackgroundColor() {
        return isDark() ? new Color(0x2B, 0x2D, 0x30) : new Color(0xEB, 0xEC, 0xF0);
    }

    /**
     * 获取主工作台与外层主体背景色的纯不透明版本 (若用户自定义了四边 RGB 颜色则优先使用，否则深色 #2B2D30，浅色 #EBECF0)。
     */
    public static Color getOpaqueMainBackgroundColor() {
        Color fallback = getDefaultOpaqueMainBackgroundColor();
        try {
            AppConfig config = getAppConfig();
            if (config != null) {
                String customHex = config.getFrameBackgroundColor();
                if (customHex != null && !customHex.isBlank()) {
                    return parseHexColor(customHex, fallback);
                }
            }
        } catch (Throwable t) {
            log.trace("读取自定义背景色配置异常: {}", t.getMessage());
        }
        return fallback;
    }

    /**
     * 解析 #RRGGBB 格式的十六进制颜色字符串，解析失败时安全回退至默认值。
     */
    public static Color parseHexColor(String hex, Color fallback) {
        if (hex == null || hex.isBlank()) {
            return fallback;
        }
        String clean = hex.trim();
        if (clean.startsWith("#")) {
            clean = clean.substring(1);
        }
        if (clean.length() == 6) {
            try {
                int rgb = Integer.parseInt(clean, 16);
                return new Color((rgb >> 16) & 0xFF, (rgb >> 8) & 0xFF, rgb & 0xFF);
            } catch (NumberFormatException e) {
                log.trace("解析十六进制颜色异常 [{}]: {}", hex, e.getMessage());
            }
        }
        return fallback;
    }

    /**
     * 获取通用控件（按钮、输入框、标签页、进度条等）的标准圆角弧度。
     */
    public static int getComponentArc() {
        return AppConstants.DEFAULT_COMPONENT_ARC;
    }

    /**
     * 获取微型控件、头像徽标的标准圆角弧度。
     */
    public static int getSmallArc() {
        return AppConstants.DEFAULT_SMALL_ARC;
    }

    /**
     * 获取顶部工具窗口标题栏与主终端标签页统一基准高度 (30px)。
     */
    public static int getHeaderHeight() {
        return AppConstants.DEFAULT_HEADER_HEIGHT;
    }

    /**
     * 获取统一的标题栏与标签页底部分割线颜色。
     */
    public static Color getHeaderSeparatorColor() {
        return isDark() ? new Color(0x35, 0x37, 0x3C) : new Color(0xEB, 0xEC, 0xF0);
    }

    /**
     * 获取表格标题栏分割线颜色（优先读取 FlatLaf {@code TableHeader.bottomSeparatorColor} /
     * {@code TableHeader.separatorColor}，确保表头与数据行分割线在深浅主题实时热切换下完全一致）。
     */
    public static Color getTableHeaderSeparatorColor() {
        Color color = UIManager.getColor("TableHeader.bottomSeparatorColor");
        if (color == null) {
            color = UIManager.getColor("TableHeader.separatorColor");
        }
        return color != null ? color : getHeaderSeparatorColor();
    }

    /**
     * 获取深浅模式下与搜索框/文本输入框一致的四边描边灰线颜色（优先读取 FlatLaf {@code Component.borderColor}）。
     */
    public static Color getInputBorderColor() {
        Color color = UIManager.getColor("Component.borderColor");
        if (color != null) {
            return color;
        }
        return isDark() ? new Color(0x4E, 0x51, 0x57) : new Color(0xC4, 0xC7, 0xCE);
    }

    /**
     * 创建随深浅主题实时响应的动态单色描边边框（绘制期动态求值颜色，彻底杜绝静态 MatteBorder 主题切换残留旧色）。
     */
    public static Border createDynamicMatteBorder(int top, int left, int bottom, int right, Supplier<Color> colorSupplier) {
        return new AbstractBorder() {
            @Override
            public void paintBorder(Component c, Graphics g, int x, int y, int width, int height) {
                Color color = colorSupplier != null ? colorSupplier.get() : getHeaderSeparatorColor();
                if (color == null) {
                    return;
                }
                Graphics g2 = g.create();
                try {
                    g2.setColor(color);
                    if (top > 0) g2.fillRect(x, y, width, top);
                    if (bottom > 0) g2.fillRect(x, y + height - bottom, width, bottom);
                    if (left > 0) g2.fillRect(x, y, left, height);
                    if (right > 0) g2.fillRect(x + width - right, y, right, height);
                } finally {
                    g2.dispose();
                }
            }

            @Override
            public Insets getBorderInsets(Component c) {
                return new Insets(top, left, bottom, right);
            }

            @Override
            public Insets getBorderInsets(Component c, Insets insets) {
                insets.set(top, left, bottom, right);
                return insets;
            }
        };
    }

    /**
     * 创建随深浅主题实时响应的动态矩形/微圆角描边边框（替代静态 LineBorder）。
     */
    public static Border createDynamicLineBorder(int thickness, boolean rounded, Supplier<Color> colorSupplier) {
        return new AbstractBorder() {
            @Override
            public void paintBorder(Component c, Graphics g, int x, int y, int width, int height) {
                Color color = colorSupplier != null ? colorSupplier.get() : getHeaderSeparatorColor();
                if (color == null || width <= 0 || height <= 0) {
                    return;
                }
                Graphics2D g2 = (Graphics2D) g.create();
                try {
                    g2.setColor(color);
                    if (rounded) {
                        g2.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
                        int arc = Math.max(4, thickness * 4);
                        g2.drawRoundRect(x, y, width - 1, height - 1, arc, arc);
                    } else {
                        for (int i = 0; i < thickness; i++) {
                            g2.drawRect(x + i, y + i, width - 1 - i * 2, height - 1 - i * 2);
                        }
                    }
                } finally {
                    g2.dispose();
                }
            }

            @Override
            public Insets getBorderInsets(Component c) {
                return new Insets(thickness, thickness, thickness, thickness);
            }

            @Override
            public Insets getBorderInsets(Component c, Insets insets) {
                insets.set(thickness, thickness, thickness, thickness);
                return insets;
            }
        };
    }

    /**
     * 创建随深浅主题实时响应的动态圆角四边描边边框（支持指定精确圆角弧度，与搜索框等 FlatLaf 输入控件边框视觉一致）。
     */
    public static Border createDynamicRoundedBorder(int thickness, int arc, Supplier<Color> colorSupplier) {
        return new AbstractBorder() {
            @Override
            public void paintBorder(Component c, Graphics g, int x, int y, int width, int height) {
                Color color = colorSupplier != null ? colorSupplier.get() : getInputBorderColor();
                if (color == null || width <= 0 || height <= 0) {
                    return;
                }
                Graphics2D g2 = (Graphics2D) g.create();
                try {
                    g2.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
                    g2.setRenderingHint(RenderingHints.KEY_STROKE_CONTROL, RenderingHints.VALUE_STROKE_PURE);
                    g2.setColor(color);
                    float strokeWidth = Math.max(1f, thickness);
                    float inset = strokeWidth / 2f;
                    g2.setStroke(new BasicStroke(strokeWidth));
                    if (arc > 0) {
                        float clampedArc = Math.min(arc, Math.min(width - strokeWidth, height - strokeWidth));
                        g2.draw(new RoundRectangle2D.Float(
                                x + inset, y + inset,
                                width - strokeWidth, height - strokeWidth,
                                clampedArc, clampedArc
                        ));
                    } else {
                        g2.draw(new Rectangle2D.Float(
                                x + inset, y + inset,
                                width - strokeWidth, height - strokeWidth
                        ));
                    }
                } finally {
                    g2.dispose();
                }
            }

            @Override
            public Insets getBorderInsets(Component c) {
                return new Insets(thickness, thickness, thickness, thickness);
            }

            @Override
            public Insets getBorderInsets(Component c, Insets insets) {
                insets.set(thickness, thickness, thickness, thickness);
                return insets;
            }
        };
    }

    /**
     * 创建统一对齐基准高度的标题栏复合边框（含实时响应式底部分割线、顶部 1px 卡片高光对称留白与左右 8px 内边距）。
     */
    public static Border createHeaderBorder() {
        return BorderFactory.createCompoundBorder(
                createDynamicMatteBorder(0, 0, 1, 0, ThemeUtils::getHeaderSeparatorColor),
                BorderFactory.createEmptyBorder(1, 8, 0, 8)
        );
    }

    /**
     * 获取工具栏/微型操作按钮在鼠标悬停 (Hover) 状态下的背景色 (与侧边栏工具图标 Hover 保持完全一致)。
     */
    public static Color getToolButtonHoverBackground() {
        Color c = UIManager.getColor("Button.toolbar.hoverBackground");
        if (c != null) return c;
        return isDark() ? new Color(255, 255, 255, 20) : new Color(0, 0, 0, 15);
    }

    /**
     * 获取工具栏/微型操作按钮在鼠标按下 (Pressed) 状态下的背景色。
     */
    public static Color getToolButtonPressedBackground() {
        Color c = UIManager.getColor("Button.toolbar.pressedBackground");
        if (c != null) return c;
        return isDark() ? new Color(255, 255, 255, 32) : new Color(0, 0, 0, 25);
    }

    /**
     * 获取深浅模式下的输入框与搜索栏底色。
     */
    public static Color getInputFieldBackground() {
        return isDark() ? new Color(0x25, 0x27, 0x2A) : new Color(0xF2, 0xF3, 0xF5);
    }

    // ==================== 方案 A：微透水晶玻璃风 (Translucent Crystal Glass) 令牌体系 ====================

    /**
     * 获取壁纸开启时的微透水晶玻璃输入框/下拉框底色（深色 38% 透黑 #10121860，浅色 59% 透白 #FFFFFF96）。
     */
    public static Color getGlassInputBackground() {
        return isDark() ? new Color(0x10, 0x12, 0x18, 96) : new Color(0xFF, 0xFF, 0xFF, 150);
    }

    /**
     * 获取壁纸开启时的微透水晶玻璃聚焦态底色（深色 55% 透黑 #1012188C，浅色 78% 透白 #FFFFFFC8）。
     */
    public static Color getGlassInputFocusedBackground() {
        return isDark() ? new Color(0x10, 0x12, 0x18, 140) : new Color(0xFF, 0xFF, 0xFF, 200);
    }

    /**
     * 获取壁纸开启时的内嵌卡片/表格/代码容器微透玻璃底色（深色 35% 透黑 #10121859，浅色 55% 透白 #FFFFFF8C）。
     */
    public static Color getGlassCardBackground() {
        return isDark() ? new Color(0x10, 0x12, 0x18, 89) : new Color(0xFF, 0xFF, 0xFF, 140);
    }

    /**
     * 获取壁纸开启时的内嵌卡片顶栏/表头微透玻璃底色（深色 48% 透黑 #1012187A，浅色 68% 透白 #FFFFFFAD）。
     */
    public static Color getGlassCardHeaderBackground() {
        return isDark() ? new Color(0x10, 0x12, 0x18, 122) : new Color(0xFF, 0xFF, 0xFF, 173);
    }

    /**
     * 获取壁纸开启时的 1px 冰晶微亮描边色（深色 16% 透白 #FFFFFF2A，浅色 15% 透黑 #00000026）。
     */
    public static Color getGlassBorderColor() {
        return isDark() ? new Color(255, 255, 255, 42) : new Color(0, 0, 0, 38);
    }

    /**
     * 获取方案 A 微透水晶玻璃文本输入框 (JTextField / JPasswordField) 的 FlatLaf 样式声明。
     */
    public static String getGlassInputStyle() {
        return isDark()
                ? "background: #10121860; focusedBackground: #1012188C; borderColor: #FFFFFF2A; focusedBorderColor: #3574F0; arc: 6;"
                : "background: #FFFFFF96; focusedBackground: #FFFFFFC8; borderColor: #00000026; focusedBorderColor: #3574F0; arc: 6;";
    }

    /**
     * 获取方案 A 微透水晶玻璃下拉组合框 (JComboBox) 的 FlatLaf 样式声明。
     */
    public static String getGlassComboBoxStyle() {
        return isDark()
                ? "background: #FFFFFF1A; focusedBackground: #FFFFFF2E; buttonBackground: #00000000; borderColor: #FFFFFF2E; focusedBorderColor: #5C98FFB8; arc: 6;"
                : "background: #FFFFFFA8; focusedBackground: #FFFFFFCC; buttonBackground: #00000000; borderColor: #00000026; focusedBorderColor: #3574F0; arc: 6;";
    }

    /**
     * 获取方案 A 微透水晶玻璃通用下拉按钮 (DropdownSelectButton) 的 FlatLaf 样式声明。
     */
    public static String getGlassDropdownStyle() {
        return isDark()
                ? "background: #FFFFFF1A; hoverBackground: #FFFFFF2E; pressedBackground: #FFFFFF40; focusedBackground: #FFFFFF24; disabledBackground: #FFFFFF12; borderColor: #FFFFFF2E; hoverBorderColor: #FFFFFF4D; focusedBorderColor: #5C98FFB8; disabledBorderColor: #FFFFFF1A; borderWidth: 1; focusWidth: 0; innerFocusWidth: 0; arc: 6; margin: 2,8,2,8;"
                : "background: #FFFFFFA8; hoverBackground: #FFFFFFCC; pressedBackground: #FFFFFFE6; focusedBackground: #FFFFFFB8; disabledBackground: #FFFFFF78; borderColor: #00000026; hoverBorderColor: #00000040; focusedBorderColor: #3574F0; disabledBorderColor: #00000018; borderWidth: 1; focusWidth: 0; innerFocusWidth: 0; arc: 6; margin: 2,8,2,8;";
    }

    /**
     * 获取方案 A 统一浅色微透水晶玻璃操作按钮的 FlatLaf 样式声明。
     * <p>
     * 注意：FlatLaf 中默认按钮相关属性均为 {@code @Styleable(dot = true)}，样式键必须使用点号写法
     * （如 {@code default.background}），写成 {@code defaultBackground} 会抛出 {@code UnknownStyleException}。
     */
    public static String getGlassSecondaryButtonStyle() {
        return isDark()
                ? "borderWidth: 1; default.borderWidth: 1; background: #FFFFFF1A; hoverBackground: #FFFFFF2E; pressedBackground: #FFFFFF40; focusedBackground: #FFFFFF24; disabledBackground: #FFFFFF12; foreground: #F0F2F5; borderColor: #FFFFFF40; hoverBorderColor: #FFFFFF66; focusedBorderColor: #5C98FF; disabledBorderColor: #FFFFFF1A; default.background: #FFFFFF1A; default.hoverBackground: #FFFFFF2E; default.pressedBackground: #FFFFFF40; default.focusedBackground: #FFFFFF24; default.foreground: #F0F2F5; default.borderColor: #FFFFFF4D; default.hoverBorderColor: #FFFFFF80; default.focusedBorderColor: #5C98FF; arc: 8;"
                : "borderWidth: 1; default.borderWidth: 1; background: #FFFFFFA8; hoverBackground: #FFFFFFCC; pressedBackground: #FFFFFFE6; focusedBackground: #FFFFFFB8; disabledBackground: #FFFFFF78; foreground: #1E1F22; borderColor: #00000033; hoverBorderColor: #00000055; focusedBorderColor: #3574F0; disabledBorderColor: #00000018; default.background: #FFFFFFA8; default.hoverBackground: #FFFFFFCC; default.pressedBackground: #FFFFFFE6; default.focusedBackground: #FFFFFFB8; default.foreground: #1E1F22; default.borderColor: #00000033; default.hoverBorderColor: #00000055; default.focusedBorderColor: #3574F0; arc: 8;";
    }

    /**
     * 计算当前生效的主题 ID。
     */
    public static String getEffectiveTheme() {
        if (currentThemeOverride != null) {
            return currentThemeOverride;
        }
        AppConfig config = getAppConfig();
        return config.getTheme() != null ? config.getTheme() : AppConstants.THEME_LIGHT;
    }

    /**
     * 显式设置或重置运行时主题覆盖状态。
     */
    public static void setCurrentThemeOverride(String themeId) {
        currentThemeOverride = themeId;
    }

    public static void resetThemeOverride() {
        currentThemeOverride = null;
    }

    public static boolean isDark() {
        String effectiveTheme = getEffectiveTheme();
        return effectiveTheme != null && effectiveTheme.toLowerCase().contains("dark");
    }

    /**
     * 初始化 FlatLaf Look and Feel 及语义化设计令牌与全局字体和标准圆角。
     */
    public static void initLookAndFeel() {
        // 初始化并注册中英文思源黑体与 JetBrains Mono 等宽字体
        FontUtils.initGlobalFonts();

        String theme = getEffectiveTheme();
        boolean isDark = AppConstants.THEME_DARK.equalsIgnoreCase(theme);
        currentThemeOverride = isDark ? AppConstants.THEME_DARK : AppConstants.THEME_LIGHT;
        if (isDark) {
            FlatMacDarkLaf.setup();
        } else {
            FlatMacLightLaf.setup();
        }

        applyThemeTokens(isDark, getAppConfig());

        // 启用 FlatLaf 的 UI 缩放支持
        FlatLaf.setUseNativeWindowDecorations(true);
    }

    /**
     * 参考 IntelliJ IDEA 实时无重启切换深浅主题：
     * 1. 捕获当前窗口快照并启用 FlatAnimatedLafChange 平滑淡入淡出过渡；
     * 2. 切换 FlatMacDarkLaf / FlatMacLightLaf 并全量重注册 UIManager 语义令牌与图标滤镜；
     * 3. 触发 FlatLaf.updateUI() 刷新全量标准 Swing 组件；
     * 4. 递归通知所有存活窗口及其 ThemeRefreshable 常驻面板刷新自定义着色与壁纸玻璃质感；
     * 5. 同步 macOS NSApplication / NSWindow / NSVisualEffectView 原生深浅外观。
     */
    public static void switchThemeLive(String targetTheme, AppConfig config) {
        if (!SwingUtilities.isEventDispatchThread() && !GraphicsEnvironment.isHeadless()) {
            try {
                SwingUtilities.invokeAndWait(() -> switchThemeLiveOnEdt(targetTheme, config));
                return;
            } catch (Exception e) {
                log.debug("EDT 切换主题调度异常，降级当前线程执行: {}", e.getMessage());
            }
        }
        switchThemeLiveOnEdt(targetTheme, config);
    }

    private static void switchThemeLiveOnEdt(String targetTheme, AppConfig config) {
        boolean isDark = AppConstants.THEME_DARK.equalsIgnoreCase(targetTheme);
        String normalizedTheme = isDark ? AppConstants.THEME_DARK : AppConstants.THEME_LIGHT;
        AppConfig effectiveConfig = config != null ? config : getAppConfig();

        boolean useAnimation = false;
        if (!GraphicsEnvironment.isHeadless()) {
            for (Window w : Window.getWindows()) {
                if (w != null && w.isShowing()) {
                    useAnimation = true;
                    break;
                }
            }
        }

        if (useAnimation) {
            try {
                FlatAnimatedLafChange.showSnapshot();
            } catch (Throwable t) {
                log.trace("捕获主题切换过渡快照跳过: {}", t.getMessage());
                useAnimation = false;
            }
        }

        try {
            currentThemeOverride = normalizedTheme;
            if (isDark) {
                FlatMacDarkLaf.setup();
            } else {
                FlatMacLightLaf.setup();
            }

            applyThemeTokens(isDark, effectiveConfig);

            // 刷新所有存活顶层窗口的标准 Swing UI 委托
            FlatLaf.updateUI();

            // 同步自定义面板、壁纸玻璃样式及顶层窗口标题栏底色
            for (Window w : Window.getWindows()) {
                if (w != null && w.isDisplayable()) {
                    refreshWindowTreeForTheme(w);
                }
            }

            // 同步 macOS 原生深浅外观 (NSApplication + NSWindow + NSVisualEffectView)
            MacWindowUtils.syncAllWindowsAppearance();
        } finally {
            if (useAnimation) {
                try {
                    FlatAnimatedLafChange.hideSnapshotWithAnimation();
                } catch (Throwable t) {
                    log.trace("结束主题切换过渡动画异常: {}", t.getMessage());
                }
            }
        }
    }

    /**
     * 将普通 {@link Color} 包装为实现 {@link UIResource} 标记接口的颜色实例（保留 Alpha 通道），
     * 确保 Swing/FlatLaf 在 {@code FlatLaf.updateUI()} 与 {@code SwingUtilities.updateComponentTreeUI()}
     * 实时切换主题时能自动覆盖组件默认背景/前景色，而不是误判为用户显式设置的静态色导致残留旧主题颜色。
     */
    private static Color asUiColor(Color color) {
        if (color == null || color instanceof UIResource) {
            return color;
        }
        if (color.getAlpha() == 255) {
            return new ColorUIResource(color);
        }
        return new AlphaColorUIResource(color);
    }

    private static final class AlphaColorUIResource extends Color implements UIResource {
        AlphaColorUIResource(Color c) {
            super(c.getRed(), c.getGreen(), c.getBlue(), c.getAlpha());
        }
    }

    /**
     * 统一注册当前深浅主题下的所有 UIManager 颜色令牌、选中高亮、语义色彩、SVG 图标滤镜与标准圆角样式。
     */
    private static void applyThemeTokens(boolean isDark, AppConfig config) {
        Color mainBg = asUiColor(getMainBackgroundColor());
        Color cardBg = asUiColor(getCardBackgroundColor());
        UIManager.put("Panel.background", cardBg);
        UIManager.put("window", cardBg);
        UIManager.put("control", cardBg);
        UIManager.put("RootPane.background", cardBg);
        UIManager.put("Dialog.background", cardBg);
        UIManager.put("OptionPane.background", cardBg);
        UIManager.put("OptionPane.messageArea.background", cardBg);
        UIManager.put("OptionPane.buttonArea.background", cardBg);
        UIManager.put("TitlePane.background", cardBg);
        UIManager.put("TitlePane.inactiveBackground", cardBg);
        WindowsWindowUtils.configureTitlePaneDefaults();
        UIManager.put("SplitPane.background", mainBg);
        UIManager.put("SplitPaneDivider.draggingColor", mainBg);

        // 全局配置统一选中色彩规范（树形、表格、列表及前景色与弧度）
        applySelectionColors(config);

        // 注册 BoviniShell 语义色彩设计令牌字典
        registerSemanticTokens(isDark);

        // 全局配置 FlatSVGIcon 颜色过滤器（自动遵循当前深浅主题默认色及用户自定义全局/单图标颜色）
        IconUtils.applyIconColorConfig(config);

        // 全局注册基于设计规范的标准圆角弧度
        configureGlobalArcStyles();
    }

    private static void refreshWindowTreeForTheme(Window window) {
        if (window instanceof RootPaneContainer rpc) {
            JRootPane rootPane = rpc.getRootPane();
            Container contentPane = rpc.getContentPane();
            if (window instanceof JDialog && contentPane != null) {
                Color cardBg = getCardBackgroundColor();
                contentPane.setBackground(cardBg);
                if (rootPane != null) {
                    rootPane.putClientProperty(FlatClientProperties.TITLE_BAR_BACKGROUND, cardBg);
                }
            }
        }
        invokeThemeRefreshRecursive(window);
        if (window instanceof RootPaneContainer rpc && rpc.getContentPane() != null) {
            if (window instanceof JDialog) {
                DialogWallpaperSupport.syncContainerOpacityForWallpaper(rpc.getContentPane());
            }
        }
        window.revalidate();
        window.repaint();
    }

    private static void invokeThemeRefreshRecursive(Component component) {
        if (component == null) {
            return;
        }
        if (component instanceof ThemeRefreshable refreshable) {
            try {
                refreshable.refreshTheme();
            } catch (Throwable t) {
                log.debug("组件 [{}] 主题热刷新异常: {}", component.getClass().getSimpleName(), t.getMessage());
            }
        }
        if (component instanceof Container container) {
            for (Component child : container.getComponents()) {
                invokeThemeRefreshRecursive(child);
            }
        }
    }

    /**
     * 全局应用统一选中高亮色彩与透明度至 Swing 与 FlatLaf UIManager。
     */
    public static void applySelectionColors(AppConfig config) {
        Color selColor = asUiColor(config != null ? config.getEffectiveSelectionColor() : new Color(47, 100, 202, 255));
        Color fgColor = asUiColor(Color.WHITE);

        UIManager.put("Tree.selectionBackground", selColor);
        UIManager.put("Tree.selectionInactiveBackground", selColor);
        UIManager.put("Tree.selectionForeground", fgColor);
        UIManager.put("Tree.selectionInactiveForeground", fgColor);
        UIManager.put("Tree.selectionArc", 6);

        UIManager.put("Table.selectionBackground", selColor);
        UIManager.put("Table.selectionInactiveBackground", selColor);
        UIManager.put("Table.selectionForeground", fgColor);
        UIManager.put("Table.selectionInactiveForeground", fgColor);
        UIManager.put("Table.selectionArc", 6);

        UIManager.put("List.selectionBackground", selColor);
        UIManager.put("List.selectionInactiveBackground", selColor);
        UIManager.put("List.selectionForeground", fgColor);
        UIManager.put("List.selectionInactiveForeground", fgColor);
        UIManager.put("List.selectionArc", 6);
    }

    /**
     * 获取全局统一生效的选中背景高亮色（含用户配置的 RGB 与透明度 Alpha 通道）。
     */
    public static Color getSelectionBackground() {
        Color c = UIManager.getColor("Tree.selectionBackground");
        if (c != null) {
            return c;
        }
        return getAppConfig().getEffectiveSelectionColor();
    }

    /**
     * 获取全局统一生效的选中文本前景色（默认纯白以保证在蓝调背景下的极致对比度）。
     */
    public static Color getSelectionForeground() {
        Color c = UIManager.getColor("Tree.selectionForeground");
        if (c != null) {
            return c;
        }
        return Color.WHITE;
    }

    /**
     * 全局统一定义并注入所有 Swing 组件的标准圆角弧度体系。
     */
    public static void configureGlobalArcStyles() {
        int compArc = getComponentArc();
        UIManager.put("Button.arc", compArc);
        UIManager.put("Component.arc", compArc);
        UIManager.put("ProgressBar.arc", compArc);
        UIManager.put("TextComponent.arc", compArc);
        UIManager.put("TabbedPane.tabArc", compArc);
        UIManager.put("PopupMenu.arc", compArc);

        Color hoverBg = asUiColor(getToolButtonHoverBackground());
        Color cardBg = asUiColor(getCardBackgroundColor());
        Color inputBg = asUiColor(getInputFieldBackground());
        Color separatorColor = asUiColor(getHeaderSeparatorColor());
        Color transparent = asUiColor(new Color(0, 0, 0, 0));
        boolean dark = isDark();
        Color contrastFg = asUiColor(dark ? Color.WHITE : Color.BLACK);

        // 统一 ComboBox 全局外观，对齐暗色卡片菜单标准，消除 macOS 蓝条高亮
        UIManager.put("ComboBox.buttonStyle", "none");
        UIManager.put("ComboBox.buttonBackground", transparent);
        UIManager.put("ComboBox.buttonArrowColor", contrastFg);
        UIManager.put("ComboBox.buttonHoverArrowColor", contrastFg);
        UIManager.put("ComboBox.buttonPressedArrowColor", contrastFg);
        UIManager.put("ComboBox.background", dark ? inputBg : asUiColor(Color.WHITE));
        UIManager.put("ComboBox.selectionBackground", hoverBg);
        UIManager.put("ComboBox.selectionForeground", contrastFg);
        UIManager.put("ComboBox.popupBackground", cardBg);
        UIManager.put("ComboBox.popupInsets", new Insets(4, 4, 4, 4));
        UIManager.put("ComboBox.selectionArc", compArc);
        UIManager.put("ComboBox.selectionInsets", new Insets(1, 4, 1, 4));
        UIManager.put("ComboBox.padding", new Insets(3, 8, 3, 8));
        UIManager.put("ComboBox.arc", compArc);

        // 统一 PopupMenu / MenuItem 全局菜单标准，消除蓝色选中项，统一使用暗色悬浮圆角与弹框背景壁纸
        UIManager.put("PopupMenuUI", DialogWallpaperSupport.WallpaperPopupMenuUI.class.getName());
        UIManager.put("PopupMenu.background", cardBg);
        UIManager.put("PopupMenu.borderColor", separatorColor);
        UIManager.put("PopupMenu.borderCornerRadius", 8);
        UIManager.put("PopupMenu.borderInsets", new Insets(4, 1, 4, 1));
        UIManager.put("MenuItem.selectionBackground", hoverBg);
        UIManager.put("MenuItem.selectionForeground", contrastFg);
        UIManager.put("CheckBoxMenuItem.selectionBackground", hoverBg);
        UIManager.put("CheckBoxMenuItem.selectionForeground", contrastFg);
        UIManager.put("RadioButtonMenuItem.selectionBackground", hoverBg);
        UIManager.put("RadioButtonMenuItem.selectionForeground", contrastFg);

        // 全局注册弹框与弹窗背景壁纸拦截支持
        DialogWallpaperSupport.initGlobalSupport();

        // 全局注册 IDEA 规范的悬浮极简滚动条
        ScrollBarUtils.configureGlobalScrollBarDefaults();

        // 统一标签页与工具窗口顶部分割线高度与边距，消除深色标签框与下划线，保持 100% 透明平铺 (对标 IDEA)
        UIManager.put("TabbedPane.tabsOpaque", false);
        UIManager.put("TabbedPane.tabAreaBackground", new Color(0, 0, 0, 0));
        UIManager.put("TabbedPane.background", new Color(0, 0, 0, 0));
        UIManager.put("TabbedPane.contentAreaColor", new Color(0, 0, 0, 0));
        UIManager.put("TabbedPane.tabBackground", new Color(0, 0, 0, 0));
        UIManager.put("TabbedPane.selectedBackground", new Color(0, 0, 0, 0));
        UIManager.put("TabbedPane.selectedInactiveBackground", new Color(0, 0, 0, 0));
        UIManager.put("TabbedPane.inactiveBackground", new Color(0, 0, 0, 0));
        UIManager.put("TabbedPane.hoverColor", new Color(0, 0, 0, 0));
        UIManager.put("TabbedPane.focusColor", new Color(0, 0, 0, 0));
        UIManager.put("TabbedPane.showTabSeparators", false);
        UIManager.put("TabbedPane.showHiddenTabs", false);
        UIManager.put("TabbedPane.tabHeight", getHeaderHeight());
        UIManager.put("TabbedPane.tabAreaInsets", new Insets(0, 0, 0, 0));
        UIManager.put("TabbedPane.tabInsets", new Insets(3, 4, 3, 4));
        UIManager.put("TabbedPane.contentBorderInsets", new Insets(0, 0, 0, 0));
        UIManager.put("TabbedPane.underlineHeight", 0);
        UIManager.put("TabbedPane.selectedUnderlineHeight", 0);
        UIManager.put("TabbedPane.selectedInactiveUnderlineHeight", 0);
        UIManager.put("TabbedPane.underlineColor", new Color(0, 0, 0, 0));
        UIManager.put("TabbedPane.selectedUnderlineColor", new Color(0, 0, 0, 0));
        UIManager.put("TabbedPane.selectedInactiveUnderlineColor", new Color(0, 0, 0, 0));
        UIManager.put("TabbedPane.inactiveUnderlineColor", new Color(0, 0, 0, 0));
        UIManager.put("TabbedPane.contentSeparatorHeight", 0);
        UIManager.put("TabbedPane.contentSeparatorColor", new Color(0, 0, 0, 0));

        // 统一全应用 SplitPane 分割栏外观，彻底去除卡片间三个点的效果 (grip dots)，使用纯色极简风格
        UIManager.put("SplitPane.style", "plain");
        UIManager.put("SplitPane.gripDotCount", 0);
        UIManager.put("SplitPane.gripDotSize", 0);
        UIManager.put("SplitPane.gripDotGap", 0);
        UIManager.put("SplitPaneDivider.style", "plain");
        UIManager.put("SplitPaneDivider.gripDotCount", 0);
        UIManager.put("SplitPaneDivider.gripDotSize", 0);
        UIManager.put("SplitPaneDivider.gripDotGap", 0);
        UIManager.put("SplitPaneDivider.gripColor", new Color(0, 0, 0, 0));
        UIManager.put("SplitPaneDivider.draggingColor", new Color(0, 0, 0, 0));
    }

    /**
     * 公共渲染方法：以主工作区圆角标准，绘制带有微投影与高光质感的悬浮圆角卡片背景。
     *
     * @param g2     Graphics2D 绘图上下文
     * @param w      宽度
     * @param h      高度
     * @param arc    圆角弧度
     * @param isDark 是否为暗色主题
     */
    public static void paintFloatingCard(Graphics2D g2, int w, int h, int arc, boolean isDark) {
        if (w <= 0 || h <= 0) return;
        g2.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);

        // 1. 绘制底层柔和环境阴影 (Elevation Drop Shadow)
        if (isDark) {
            g2.setColor(new Color(0, 0, 0, 45));
            g2.fillRoundRect(0, 2, w, h - 2, arc, arc);
            g2.setColor(new Color(0, 0, 0, 60));
            g2.fillRoundRect(0, 1, w, h - 1, arc, arc);
        } else {
            g2.setColor(new Color(0, 0, 0, 15));
            g2.fillRoundRect(0, 2, w, h - 2, arc, arc);
            g2.setColor(new Color(0, 0, 0, 25));
            g2.fillRoundRect(0, 1, w, h - 1, arc, arc);
        }

        // 2. 绘制卡片抬升主体表面 (Elevated Surface)
        Color cardBg = getCardBackgroundColor();
        g2.setColor(cardBg);
        g2.fillRoundRect(0, 0, w, h, arc, arc);

        // 3. 顶部极微弱物理高光（暗色模式呈现物理折射感，无死板灰线）
        if (isDark) {
            g2.setColor(new Color(255, 255, 255, 12));
            g2.drawRoundRect(0, 0, w - 1, h - 1, arc, arc);
        }
    }

    /**
     * 公共方法：根据指定的尺寸与圆角弧度，生成用于边界裁剪的 Shape 实例。
     */
    public static Shape createCardClip(int w, int h, int arc) {
        return new RoundRectangle2D.Float(0, 0, w, h, arc, arc);
    }

    /**
     * 公共渲染方法：参考 IntelliJ IDEA New UI 标签页标准，绘制具有微圆角与选中聚焦状态的标签胶囊背景。
     *
     * @param g2         Graphics2D 绘图上下文
     * @param w          宽度
     * @param h          高度
     * @param arc        圆角弧度
     * @param isDark     是否为暗色模式
     * @param isSelected 是否处于选中状态
     * @param isHovered  是否处于鼠标悬停状态
     */
    public static void paintFloatingTab(Graphics2D g2, int w, int h, int arc, boolean isDark, boolean isSelected, boolean isHovered) {
        if (w <= 0 || h <= 0) return;
        g2.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);

        if (isSelected) {
            // IDEA 选中活动标签：深蓝/微亮胶囊 + 精致聚焦边框
            Color fillColor = isDark ? new Color(0x25, 0x32, 0x4D) : new Color(0xD4, 0xE2, 0xFF);
            Color borderColor = isDark ? new Color(0x35, 0x74, 0xF0, 180) : new Color(0x35, 0x74, 0xF0, 200);

            g2.setColor(fillColor);
            g2.fillRoundRect(0, 0, w, h, arc, arc);

            g2.setColor(borderColor);
            g2.drawRoundRect(0, 0, w - 1, h - 1, arc, arc);
        } else if (isHovered) {
            // IDEA 悬浮标签：半透明高亮胶囊
            Color hoverFill = isDark ? new Color(255, 255, 255, 14) : new Color(0, 0, 0, 12);
            g2.setColor(hoverFill);
            g2.fillRoundRect(0, 0, w, h, arc, arc);
        }
    }

    private static void registerSemanticTokens(boolean isDark) {
        if (isDark) {
            UIManager.put("Bovini.success", new Color(0x30, 0xD1, 0x58));
            UIManager.put("Bovini.danger", new Color(0xFF, 0x45, 0x3A));
            UIManager.put("Bovini.warning", new Color(0xFF, 0x9F, 0x0A));
            UIManager.put("Bovini.info", new Color(0x0A, 0x84, 0xFF));
            UIManager.put("Bovini.ping", new Color(0x64, 0xD2, 0xFF));
        } else {
            UIManager.put("Bovini.success", new Color(0x28, 0xC8, 0x40));
            UIManager.put("Bovini.danger", new Color(0xFF, 0x5F, 0x56));
            UIManager.put("Bovini.warning", new Color(0xF4, 0xBB, 0x45));
            UIManager.put("Bovini.info", new Color(0x35, 0x74, 0xF0));
            UIManager.put("Bovini.ping", new Color(0x00, 0xBE, 0xBE));
        }
    }

    public static Color getSuccessColor() {
        Color c = UIManager.getColor("Bovini.success");
        return c != null ? c : (isDark() ? new Color(0x30, 0xD1, 0x58) : new Color(0x28, 0xC8, 0x40));
    }

    public static Color getDangerColor() {
        Color c = UIManager.getColor("Bovini.danger");
        return c != null ? c : (isDark() ? new Color(0xFF, 0x45, 0x3A) : new Color(0xFF, 0x5F, 0x56));
    }

    public static Color getWarningColor() {
        Color c = UIManager.getColor("Bovini.warning");
        return c != null ? c : (isDark() ? new Color(0xFF, 0x9F, 0x0A) : new Color(0xF4, 0xBB, 0x45));
    }

    public static Color getInfoColor() {
        Color c = UIManager.getColor("Bovini.info");
        return c != null ? c : (isDark() ? new Color(0x0A, 0x84, 0xFF) : new Color(0x35, 0x74, 0xF0));
    }

    public static Color getPingColor() {
        Color c = UIManager.getColor("Bovini.ping");
        return c != null ? c : (isDark() ? new Color(0x64, 0xD2, 0xFF) : new Color(0x00, 0xBE, 0xBE));
    }

    /**
     * 获取当前主题下未自定义时的默认 SVG 图标颜色。
     * <p>
     * 深色主题返回纯白 ({@link Color#WHITE})；
     * 浅色主题返回纯黑 ({@code #000000})，确保在浅色界面下高对比度清晰可读。
     */
    public static Color getDefaultIconColor() {
        return isDark() ? Color.WHITE : new Color(0x00, 0x00, 0x00);
    }

    /**
     * 获取外围导航栏（左右侧边栏与顶栏）矢量图标在当前主题下的自适应着色。
     * <p>
     * 深色主题返回 {@code null}（沿用全局纯白 SVG 渲染）；
     * 浅色主题返回纯黑 ({@code #000000})。
     */
    public static Color getChromeIconColor() {
        if (isDark()) {
            return null;
        }
        return getDefaultIconColor();
    }
}
