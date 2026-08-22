package com.jgl.bovinishell.utils;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import javax.swing.*;
import java.awt.*;
import java.io.InputStream;

/**
 * 字体管理器 (FontUtils)
 * <p>
 * 统一管理和单例加载项目内置的高清矢量字体：
 * <ul>
 *   <li><b>UI 与中英文通用界面字体</b>：Source Han Sans CN (思源黑体)</li>
 *   <li><b>终端、代码与等宽符号字体</b>：JetBrains Mono Nerd Font Mono</li>
 * </ul>
 */
public final class FontUtils {
    private static final Logger log = LoggerFactory.getLogger(FontUtils.class);

    private static Font uiFont;
    private static Font terminalFont;
    private static volatile boolean initialized = false;

    private FontUtils() {
    }

    /**
     * 在主线程预加载并注册所有内置字体，同时设置 FlatLaf 全局默认 UI 字体。
     */
    public static synchronized void initGlobalFonts() {
        if (initialized) {
            return;
        }
        // 必须立即置为 true，防止在 getUIFont 或 FlatLaf 回调中产生重入与死循环
        initialized = true;

        long startTime = System.currentTimeMillis();
        GraphicsEnvironment ge = GraphicsEnvironment.getLocalGraphicsEnvironment();

        // 1. 加载思源黑体 (中英文 UI 界面字体)
        uiFont = loadAndRegisterFont(ge, "font/SourceHanSansCN-Regular.otf", "Source Han Sans CN");

        // 2. 加载 JetBrains Mono Nerd Font (终端、代码与等宽符号字体)
        terminalFont = loadAndRegisterFont(ge, "font/JetBrainsMonoNerdFontMono-Regular.ttf", "JetBrainsMono Nerd Font Mono");

        // 3. 将思源黑体注册为 FlatLaf / Swing 全局默认 UI 字体 (基准大小 13pt)
        Font baseUiFont = getUIFont(Font.PLAIN, 13f);
        UIManager.put("defaultFont", baseUiFont);

        log.info("Global fonts initialized successfully in {}ms (UI: {}, Terminal: {})",
                (System.currentTimeMillis() - startTime),
                uiFont != null ? uiFont.getFontName() : "System Fallback",
                terminalFont != null ? terminalFont.getFontName() : "System Fallback");
    }

    /**
     * 获取全局 UI 字体 (基于思源黑体，支持任意 Style 与 Size)
     */
    public static Font getUIFont(int style, float size) {
        if (!initialized) {
            initGlobalFonts();
        }
        if (uiFont != null) {
            return uiFont.deriveFont(style, size);
        }
        String os = System.getProperty("os.name", "").toLowerCase();
        String fallback = os.contains("mac") ? ".AppleSystemUIFont" : (os.contains("win") ? "Microsoft YaHei" : Font.SANS_SERIF);
        return new Font(fallback, style, (int) size);
    }

    /**
     * 获取全局 UI 加粗字体
     */
    public static Font getUIBoldFont(float size) {
        return getUIFont(Font.BOLD, size);
    }

    /**
     * 获取全局终端与代码等宽字体 (基于 JetBrains Mono Nerd Font Mono，支持 Nerd 符号)
     */
    public static Font getTerminalFont(int style, float size) {
        if (!initialized) {
            initGlobalFonts();
        }
        if (terminalFont != null) {
            return terminalFont.deriveFont(style, size);
        }
        String os = System.getProperty("os.name", "").toLowerCase();
        String fallback = os.contains("mac") ? "Menlo" : (os.contains("win") ? "Consolas" : Font.MONOSPACED);
        return new Font(fallback, style, (int) size);
    }

    /**
     * 获取全局终端与代码等宽加粗字体
     */
    public static Font getTerminalBoldFont(float size) {
        return getTerminalFont(Font.BOLD, size);
    }

    /**
     * 获取全局 CJK 中文字体回退基准字体 (思源黑体)
     */
    public static Font getFallbackFont() {
        if (!initialized) {
            initGlobalFonts();
        }
        return uiFont;
    }

    private static Font loadAndRegisterFont(GraphicsEnvironment ge, String resourcePath, String debugName) {
        try (InputStream is = FontUtils.class.getClassLoader().getResourceAsStream(resourcePath)) {
            if (is == null) {
                log.warn("Font resource not found in classpath: {}", resourcePath);
                return null;
            }
            Font font = Font.createFont(Font.TRUETYPE_FONT, is);
            ge.registerFont(font);
            log.info("Registered font: {} ({})", font.getFontName(), debugName);
            return font;
        } catch (Exception e) {
            log.error("Failed to load font from {}: {}", resourcePath, e.getMessage(), e);
            return null;
        }
    }
}
