package com.jgl.bovinishell.utils;

import com.jgl.bovinishell.config.AppConfig;
import com.jgl.bovinishell.core.AppContext;
import com.jgl.bovinishell.repository.ConfigRepository;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import javax.swing.*;
import java.awt.*;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.locks.ReentrantLock;

/**
 * 字体管理器 (FontUtils)
 * <p>
 * 统一管理跨平台系统原生字体与用户自定义字体的智能加载、优先级探测与全局样式注册：
 * <ul>
 *   <li><b>macOS</b>: UI 优先 PingFang SC / .AppleSystemUIFont，终端优先 Menlo / Monaco；</li>
 *   <li><b>Windows</b>: UI 优先 Microsoft YaHei UI / Microsoft YaHei / Segoe UI，终端优先 Cascadia Mono / Consolas；</li>
 *   <li><b>Linux</b>: UI 优先 Noto Sans CJK SC / Source Han Sans SC / WenQuanYi Micro Hei，终端优先 DejaVu Sans Mono / Ubuntu Mono；</li>
 *   <li><b>自定义配置</b>: 优先读取 AppConfig 中的用户自定义字体与字号，若不可用则平滑回退至系统原生最佳字体。</li>
 * </ul>
 */
public final class FontUtils {
    private static final Logger log = LoggerFactory.getLogger(FontUtils.class);

    public static final String DEFAULT_FONT_OPTION = "System Default";

    private static Font uiFont;
    private static Font terminalFont;
    private static volatile boolean initialized = false;
    private static final ReentrantLock FONT_LOCK = new ReentrantLock();

    // 缓存已探测字体的可用性状态（按需懒加载，避免应用启动时全量扫描系统字体造成几十兆内存和延迟开销）
    private static final Map<String, Boolean> FONT_AVAILABILITY_CACHE = new ConcurrentHashMap<>();
    // 缓存系统所有字体名称（仅在显式调用 getAllSystemFontFamilies 时懒加载）
    private static volatile List<String> cachedAllFontFamilies = null;

    // macOS 候选字体
    private static final String[] MAC_UI_FONTS = {
            "PingFang SC", ".AppleSystemUIFont", "Hiragino Sans GB", "Helvetica Neue", "Arial", Font.SANS_SERIF
    };
    private static final String[] MAC_TERMINAL_FONTS = {
            "JetBrains Mono", "SF Mono", "Menlo", "Monaco", "PT Mono", "Courier New", Font.MONOSPACED
    };

    // Windows 候选字体
    private static final String[] WIN_UI_FONTS = {
            "Microsoft YaHei UI", "Microsoft YaHei", "Segoe UI", "SimSun", Font.SANS_SERIF
    };
    private static final String[] WIN_TERMINAL_FONTS = {
            "JetBrains Mono", "Cascadia Mono", "Cascadia Code", "Consolas", "Lucida Console", "Courier New", Font.MONOSPACED
    };

    // Linux 候选字体
    private static final String[] LINUX_UI_FONTS = {
            "Noto Sans CJK SC", "Source Han Sans SC", "WenQuanYi Micro Hei", "WenQuanYi Zen Hei",
            "DejaVu Sans", "Ubuntu", "Droid Sans Fallback", Font.DIALOG, Font.SANS_SERIF
    };
    private static final String[] LINUX_TERMINAL_FONTS = {
            "JetBrains Mono", "DejaVu Sans Mono", "Ubuntu Mono", "Noto Sans Mono", "Liberation Mono",
            "Monospace", Font.MONOSPACED
    };

    private FontUtils() {
    }

    /**
     * 刷新/清理字体可用性缓存
     */
    public static void refreshAvailableFonts() {
        FONT_LOCK.lock();
        try {
            FONT_AVAILABILITY_CACHE.clear();
            cachedAllFontFamilies = null;
        } finally {
            FONT_LOCK.unlock();
        }
    }

    /**
     * 检查某个字体家族在本机是否可用（轻量级按需探测并缓存，无需枚举全系统字体）
     */
    public static boolean isFontAvailable(String family) {
        if (family == null || family.isBlank()) {
            return false;
        }
        String trimmed = family.trim();
        // 标准逻辑字体在所有平台均天然可用
        if (Font.DIALOG.equalsIgnoreCase(trimmed)
                || Font.SANS_SERIF.equalsIgnoreCase(trimmed)
                || Font.MONOSPACED.equalsIgnoreCase(trimmed)
                || Font.SERIF.equalsIgnoreCase(trimmed)
                || "Monospace".equalsIgnoreCase(trimmed)) {
            return true;
        }
        return FONT_AVAILABILITY_CACHE.computeIfAbsent(trimmed, name -> {
            try {
                Font font = new Font(name, Font.PLAIN, 12);
                // Java AWT 下，若物理字体未安装，font.getFamily() 将自动回退为 "Dialog"
                return !Font.DIALOG.equalsIgnoreCase(font.getFamily());
            } catch (Exception e) {
                return false;
            }
        });
    }

    /**
     * 获取本机所有已安装字体名称列表 (按字母升序排列，按需懒加载)
     */
    public static List<String> getAllSystemFontFamilies() {
        if (cachedAllFontFamilies == null) {
            FONT_LOCK.lock();
            try {
                if (cachedAllFontFamilies == null) {
                    GraphicsEnvironment ge = GraphicsEnvironment.getLocalGraphicsEnvironment();
                    String[] fonts = ge.getAvailableFontFamilyNames();
                    List<String> list = new ArrayList<>();
                    if (fonts != null) {
                        Collections.addAll(list, fonts);
                    }
                    Collections.sort(list);
                    cachedAllFontFamilies = Collections.unmodifiableList(list);
                }
            } catch (Exception e) {
                log.warn("Failed to query system available fonts", e);
                return Collections.emptyList();
            } finally {
                FONT_LOCK.unlock();
            }
        }
        return new ArrayList<>(cachedAllFontFamilies);
    }

    /**
     * 获取适用于当前操作系统的推荐 UI 界面字体列表（首项为“系统默认”）
     */
    public static List<String> getRecommendedUIFonts() {
        List<String> result = new ArrayList<>();
        result.add(DEFAULT_FONT_OPTION);
        String[] candidates = getUiCandidatesForCurrentOS();
        for (String f : candidates) {
            if (!f.equals(Font.SANS_SERIF) && !f.equals(Font.DIALOG) && isFontAvailable(f) && !result.contains(f)) {
                result.add(f);
            }
        }
        return result;
    }

    /**
     * 获取适用于当前操作系统的推荐终端等宽字体列表（首项为“系统默认”）
     */
    public static List<String> getRecommendedTerminalFonts() {
        List<String> result = new ArrayList<>();
        result.add(DEFAULT_FONT_OPTION);
        String[] candidates = getTerminalCandidatesForCurrentOS();
        for (String f : candidates) {
            if (!f.equals(Font.MONOSPACED) && !f.equals("Monospace") && isFontAvailable(f) && !result.contains(f)) {
                result.add(f);
            }
        }
        // 如果系统还装有常用等宽字体，也可补充进入推荐
        String[] extraMonos = {"Fira Code", "Source Code Pro", "Hack", "Inconsolata", "JetBrains Mono Nerd Font", "JetBrainsMono Nerd Font Mono", "MesloLGS NF"};
        for (String f : extraMonos) {
            if (isFontAvailable(f) && !result.contains(f)) {
                result.add(f);
            }
        }
        return result;
    }

    /**
     * 在主线程解析并初始化全局字体，同时设置 FlatLaf 全局默认 UI 字体。
     */
    public static void initGlobalFonts() {
        if (initialized) {
            return;
        }
        FONT_LOCK.lock();
        try {
            if (initialized) {
                return;
            }
            initialized = true;

            long startTime = System.currentTimeMillis();
            AppConfig config = null;
            try {
                ConfigRepository repo = AppContext.getService(ConfigRepository.class);
                if (repo != null) {
                    config = repo.loadConfig();
                }
            } catch (Throwable t) {
                log.trace("读取 ConfigRepository 异常: {}", t.getMessage());
            }
            if (config == null) {
                config = new AppConfig();
            }

            String configuredUiFont = config.getUiFontFamily();
            int configuredUiSize = config.getUiFontSize();
            String configuredTermFont = config.getTerminalFontFamily();
            int configuredTermSize = config.getTerminalFontSize();

            // 1. 解析最佳 UI 字体
            String effectiveUiFamily = resolveEffectiveFont(configuredUiFont, getUiCandidatesForCurrentOS(), Font.SANS_SERIF);
            uiFont = createPlatformFont(effectiveUiFamily, Font.PLAIN, configuredUiSize > 0 ? configuredUiSize : 13);

            // 2. 解析最佳终端等宽字体
            String effectiveTermFamily = resolveEffectiveFont(configuredTermFont, getTerminalCandidatesForCurrentOS(), Font.MONOSPACED);
            terminalFont = createPlatformFont(effectiveTermFamily, Font.PLAIN, configuredTermSize > 0 ? configuredTermSize : 13);

            // 3. 将解析出的 UI 字体注册为 FlatLaf / Swing 全局默认 UI 字体
            UIManager.put("defaultFont", uiFont);

            log.info("Global fonts initialized successfully in {}ms (OS: {}, UI: '{}' {}pt, Terminal: '{}' {}pt)",
                    (System.currentTimeMillis() - startTime),
                    System.getProperty("os.name", "Unknown"),
                    uiFont.getFamily(), uiFont.getSize(),
                    terminalFont.getFamily(), terminalFont.getSize());
        } finally {
            FONT_LOCK.unlock();
        }
    }

    /**
     * 重新加载并更新全局字体设置（在用户修改字体或字号后调用）。
     */
    public static void reloadFonts() {
        FONT_LOCK.lock();
        try {
            initialized = false;
            initGlobalFonts();
        } finally {
            FONT_LOCK.unlock();
        }
    }

    /**
     * 获取全局 UI 字体 (支持任意 Style 与 Size)
     */
    public static Font getUIFont(int style, float size) {
        if (!initialized) {
            initGlobalFonts();
        }
        if (uiFont != null) {
            return uiFont.deriveFont(style, size);
        }
        return createPlatformFont(Font.SANS_SERIF, style, (int) size);
    }

    /**
     * 获取全局 UI 加粗字体
     */
    public static Font getUIBoldFont(float size) {
        return getUIFont(Font.BOLD, size);
    }

    /**
     * 获取全局终端与代码等宽字体
     */
    public static Font getTerminalFont(int style, float size) {
        if (!initialized) {
            initGlobalFonts();
        }
        if (terminalFont != null) {
            return terminalFont.deriveFont(style, size);
        }
        return createPlatformFont(Font.MONOSPACED, style, (int) size);
    }

    /**
     * 获取全局终端与代码等宽加粗字体
     */
    public static Font getTerminalBoldFont(float size) {
        return getTerminalFont(Font.BOLD, size);
    }

    /**
     * 获取全局中文字体回退基准字体
     */
    public static Font getFallbackFont() {
        if (!initialized) {
            initGlobalFonts();
        }
        return uiFont != null ? uiFont : createPlatformFont(Font.SANS_SERIF, Font.PLAIN, 13);
    }

    // 专用于头像与徽标英文字母渲染的西文字体候选列表（确保英文字符高挑挺拔、不压扁、留白舒适）
    private static final String[] AVATAR_LATIN_FONTS = {
            "SF Pro Text", "SF Pro Display", "SF Pro", "Inter", "Helvetica Neue", "Arial", "Segoe UI", Font.SANS_SERIF
    };
    private static volatile Font cachedAvatarBaseFont;

    /**
     * 获取专用于头像/徽标英文字母渲染的西文字体
     */
    public static Font getAvatarFont(int style, float size) {
        Font base = cachedAvatarBaseFont;
        if (base == null) {
            for (String family : AVATAR_LATIN_FONTS) {
                if (isFontAvailable(family)) {
                    base = createPlatformFont(family, Font.PLAIN, 12);
                    cachedAvatarBaseFont = base;
                    break;
                }
            }
        }
        if (base != null) {
            return base.deriveFont(style, size);
        }
        return getUIFont(style, size);
    }

    /**
     * 按当前操作系统创建字体：macOS 保持原生 {@link Font}（CoreText 自带全系统回退链），
     * Windows / Linux 构造具备完整 CJK 中文与 Unicode 符号回退能力的复合字体，杜绝豆腐块乱码。
     */
    private static Font createPlatformFont(String family, int style, int size) {
        if (MacWindowUtils.isMac()) {
            return new Font(family, style, size);
        }
        return WindowsWindowUtils.createCompositeFont(family, style, size);
    }

    private static String resolveEffectiveFont(String configuredFamily, String[] osCandidates, String ultimateFallback) {
        if (configuredFamily != null && !configuredFamily.isBlank() && !DEFAULT_FONT_OPTION.equalsIgnoreCase(configuredFamily.trim())) {
            String trimmed = configuredFamily.trim();
            if (isFontAvailable(trimmed)) {
                return trimmed;
            }
            log.warn("Configured font '{}' is not installed on this system, falling back to system default.", configuredFamily);
        }
        for (String candidate : osCandidates) {
            if (isFontAvailable(candidate) || candidate.equals(Font.SANS_SERIF) || candidate.equals(Font.MONOSPACED) || candidate.equals(Font.DIALOG)) {
                return candidate;
            }
        }
        return ultimateFallback;
    }

    private static String[] getUiCandidatesForCurrentOS() {
        String os = System.getProperty("os.name", "").toLowerCase();
        if (os.contains("mac")) {
            return MAC_UI_FONTS;
        } else if (os.contains("win")) {
            return WIN_UI_FONTS;
        } else {
            return LINUX_UI_FONTS;
        }
    }

    private static String[] getTerminalCandidatesForCurrentOS() {
        String os = System.getProperty("os.name", "").toLowerCase();
        if (os.contains("mac")) {
            return MAC_TERMINAL_FONTS;
        } else if (os.contains("win")) {
            return WIN_TERMINAL_FONTS;
        } else {
            return LINUX_TERMINAL_FONTS;
        }
    }
}
