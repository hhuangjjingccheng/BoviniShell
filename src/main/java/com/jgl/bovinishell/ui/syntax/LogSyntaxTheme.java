package com.jgl.bovinishell.ui.syntax;

import com.jgl.bovinishell.utils.ThemeUtils;

import java.awt.Color;
import java.util.EnumMap;
import java.util.Map;

/**
 * SRE 运维日志深浅双主题语义配色方案 ({@code LogSyntaxTheme})。
 * <p>
 * 以高信噪比为原则：正常/警告/错误三色一目了然，分隔线与统计辅文自动降噪，
 * 确保命令与终端输出正文保持高对比度清晰可读。
 */
public final class LogSyntaxTheme {
    private static final Map<LogTokenType, Color> DARK_COLORS = new EnumMap<>(LogTokenType.class);
    private static final Map<LogTokenType, Color> LIGHT_COLORS = new EnumMap<>(LogTokenType.class);

    static {
        // ==================== Dark Theme (IntelliJ Darcula / New UI) ====================
        DARK_COLORS.put(LogTokenType.SEPARATOR, new Color(0x4B, 0x4F, 0x57));
        DARK_COLORS.put(LogTokenType.TIMESTAMP, new Color(0x6C, 0xA6, 0xB8));
        DARK_COLORS.put(LogTokenType.LEVEL_INFO, new Color(0x57, 0xC5, 0x82));
        DARK_COLORS.put(LogTokenType.LEVEL_WARN, new Color(0xE5, 0xA9, 0x3C));
        DARK_COLORS.put(LogTokenType.LEVEL_ERROR, new Color(0xF0, 0x64, 0x64));
        DARK_COLORS.put(LogTokenType.CATEGORY, new Color(0x56, 0xA8, 0xF5));
        DARK_COLORS.put(LogTokenType.DURATION, new Color(0x2A, 0xAC, 0xB8));
        DARK_COLORS.put(LogTokenType.SECTION_LABEL, new Color(0xFF, 0xC6, 0x6D));
        DARK_COLORS.put(LogTokenType.META_KEY, new Color(0xC7, 0x7D, 0xBB));
        DARK_COLORS.put(LogTokenType.TARGET_VALUE, new Color(0x7B, 0xC4, 0xFA));
        DARK_COLORS.put(LogTokenType.DIM, new Color(0x7A, 0x7E, 0x85));
        DARK_COLORS.put(LogTokenType.DEFAULT, new Color(0xDF, 0xE1, 0xE5));

        // ==================== Light Theme (IntelliJ Light) ====================
        LIGHT_COLORS.put(LogTokenType.SEPARATOR, new Color(0xC4, 0xC7, 0xCE));
        LIGHT_COLORS.put(LogTokenType.TIMESTAMP, new Color(0x26, 0x7F, 0x99));
        LIGHT_COLORS.put(LogTokenType.LEVEL_INFO, new Color(0x1B, 0x8A, 0x4B));
        LIGHT_COLORS.put(LogTokenType.LEVEL_WARN, new Color(0xB8, 0x6E, 0x00));
        LIGHT_COLORS.put(LogTokenType.LEVEL_ERROR, new Color(0xD3, 0x2F, 0x2F));
        LIGHT_COLORS.put(LogTokenType.CATEGORY, new Color(0x17, 0x50, 0xEB));
        LIGHT_COLORS.put(LogTokenType.DURATION, new Color(0x00, 0x7C, 0x8C));
        LIGHT_COLORS.put(LogTokenType.SECTION_LABEL, new Color(0x8A, 0x52, 0x00));
        LIGHT_COLORS.put(LogTokenType.META_KEY, new Color(0x7B, 0x2C, 0xBF));
        LIGHT_COLORS.put(LogTokenType.TARGET_VALUE, new Color(0x0B, 0x57, 0xD0));
        LIGHT_COLORS.put(LogTokenType.DIM, new Color(0x8C, 0x8C, 0x8C));
        LIGHT_COLORS.put(LogTokenType.DEFAULT, new Color(0x1E, 0x1F, 0x22));
    }

    private LogSyntaxTheme() {
    }

    public static Color getColor(LogTokenType type) {
        return getColor(type, ThemeUtils.isDark());
    }

    public static Color getColor(LogTokenType type, boolean isDark) {
        if (type == null) {
            return null;
        }
        return (isDark ? DARK_COLORS : LIGHT_COLORS).get(type);
    }
}
