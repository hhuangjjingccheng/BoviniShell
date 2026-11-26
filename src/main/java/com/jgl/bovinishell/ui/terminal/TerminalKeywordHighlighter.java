package com.jgl.bovinishell.ui.terminal;

import java.awt.Color;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * 终端输出关键字与语义语法高亮引擎（对标 WindTerm / SecureCRT / MobaXterm 的 Keyword Highlighting）。
 * <p>
 * 在终端绘制层对默认前景色的输出文本执行零侵入正则着色，支持：
 * <ul>
 *     <li>错误与异常（ERROR / FATAL / EXCEPTION / FAILED / TIMEOUT / *Exception 等）</li>
 *     <li>警告与弃用（WARN / WARNING / DEPRECATED / RETRY 等）</li>
 *     <li>成功与状态（INFO / SUCCESS / OK / ACTIVE / RUNNING / CONNECTED 等）</li>
 *     <li>网络 URL 链接（http / https / ws / wss / ssh / ftp）</li>
 *     <li>IPv4 地址与端口（如 192.168.1.10:8080）</li>
 *     <li>ISO 日期与日志时间戳（如 2026-11-08 12:30:45.123）</li>
 * </ul>
 * 内置有界 LRU 结果缓存，确保光标闪烁与滚动重绘期间零重复正则开销。
 *
 * @author BoviniShell
 */
public final class TerminalKeywordHighlighter {

    /**
     * 语法高亮语义分类枚举。
     */
    public enum HighlightCategory {
        URL(
                Pattern.compile("\\b(?:https?|wss?|ftp|ssh)://[^\\s\"'<>\\)\\]]+", Pattern.CASE_INSENSITIVE),
                new Color(0x60, 0xA5, 0xFA),
                new Color(0x25, 0x63, 0xEB)
        ),
        IPV4(
                Pattern.compile("\\b(?:25[0-5]|2[0-4]\\d|1?\\d?\\d)(?:\\.(?:25[0-5]|2[0-4]\\d|1?\\d?\\d)){3}(?::\\d{1,5})?\\b"),
                new Color(0xA7, 0x8B, 0xFA),
                new Color(0x7C, 0x3A, 0xED)
        ),
        TIMESTAMP(
                Pattern.compile("\\b\\d{4}[-/]\\d{2}[-/]\\d{2}(?:[T\\s]\\d{2}:\\d{2}:\\d{2}(?:[.,]\\d{1,6})?(?:Z|[+-]\\d{2}:?\\d{2})?)?\\b|\\b\\d{2}:\\d{2}:\\d{2}(?:[.,]\\d{3,6})?\\b"),
                new Color(0x38, 0xBD, 0xF8),
                new Color(0x02, 0x84, 0xC7)
        ),
        ERROR(
                Pattern.compile("\\b(?:ERROR|FATAL|CRITICAL|PANIC|EXCEPTION|FAIL|FAILED|FAILURE|ERR|SEGFAULT|OOM|KILLED|DENIED|REFUSED|TIMEOUT|UNREACHABLE|[A-Z][A-Za-z0-9_]*(?:Exception|Error))\\b"),
                new Color(0xF8, 0x71, 0x71),
                new Color(0xDC, 0x26, 0x26)
        ),
        WARNING(
                Pattern.compile("\\b(?:WARN|WARNING|DEPRECATED|CAUTION|RETRY|RETRYING|DISCONNECTED|ABORTED)\\b"),
                new Color(0xFB, 0xBF, 0x24),
                new Color(0xD9, 0x77, 0x06)
        ),
        SUCCESS_INFO(
                Pattern.compile("\\b(?:INFO|SUCCESS|SUCCEEDED|OK|PASSED|ACTIVE|RUNNING|CONNECTED|ONLINE|READY|ENABLED|LISTENING)\\b"),
                new Color(0x34, 0xD3, 0x99),
                new Color(0x05, 0x96, 0x69)
        );

        private final Pattern pattern;
        private final Color darkColor;
        private final Color lightColor;

        HighlightCategory(Pattern pattern, Color darkColor, Color lightColor) {
            this.pattern = pattern;
            this.darkColor = darkColor;
            this.lightColor = lightColor;
        }

        public Pattern getPattern() {
            return pattern;
        }

        public Color getColor(boolean isDarkTheme) {
            return isDarkTheme ? darkColor : lightColor;
        }
    }

    private static final int MAX_CACHE_ENTRIES = 256;
    private static final Color[] NO_HIGHLIGHT = new Color[0];

    /**
     * 线程安全的有界 LRU 行高亮缓存，避免光标闪烁重绘时重复执行正则匹配。
     */
    private static final Map<String, Color[]> LINE_CACHE = Collections.synchronizedMap(
            new LinkedHashMap<>(MAX_CACHE_ENTRIES, 0.75f, true) {
                @Override
                protected boolean removeEldestEntry(Map.Entry<String, Color[]> eldest) {
                    return size() > MAX_CACHE_ENTRIES;
                }
            }
    );

    private static final List<HighlightCategory> ORDERED_CATEGORIES = List.of(
            HighlightCategory.URL,
            HighlightCategory.IPV4,
            HighlightCategory.TIMESTAMP,
            HighlightCategory.ERROR,
            HighlightCategory.WARNING,
            HighlightCategory.SUCCESS_INFO
    );

    private TerminalKeywordHighlighter() {
    }

    /**
     * 对单行终端字符数组计算每个字符槽位的高亮颜色。
     *
     * @param chars       终端行字符数组
     * @param isDarkTheme 当前是否为暗色主题
     * @return 与有效文本等长的 {@code Color[]} 数组（未命中的槽位为 {@code null}）；若整行无任何关键字命中则返回 {@code null}
     */
    public static Color[] highlightLine(char[] chars, boolean isDarkTheme) {
        if (chars == null || chars.length == 0) {
            return null;
        }
        int effectiveLen = findEffectiveLength(chars);
        if (effectiveLen < 2) {
            return null;
        }
        String text = new String(chars, 0, effectiveLen);
        return highlightText(text, isDarkTheme);
    }

    /**
     * 对给定文本字符串计算每个字符槽位的高亮颜色。
     *
     * @param text        待分析的单行文本
     * @param isDarkTheme 当前是否为暗色主题
     * @return 与文本等长的 {@code Color[]} 数组；若无任何关键字命中则返回 {@code null}
     */
    public static Color[] highlightText(String text, boolean isDarkTheme) {
        if (text == null || text.length() < 2) {
            return null;
        }
        String cacheKey = (isDarkTheme ? "D:" : "L:") + text;
        Color[] cached = LINE_CACHE.get(cacheKey);
        if (cached != null) {
            return cached == NO_HIGHLIGHT ? null : cached;
        }

        Color[] colors = null;
        int len = text.length();
        for (HighlightCategory category : ORDERED_CATEGORIES) {
            Matcher matcher = category.getPattern().matcher(text);
            Color targetColor = category.getColor(isDarkTheme);
            while (matcher.find()) {
                int start = matcher.start();
                int end = Math.min(len, matcher.end());
                if (end > start) {
                    if (colors == null) {
                        colors = new Color[len];
                    }
                    for (int i = start; i < end; i++) {
                        if (colors[i] == null) {
                            colors[i] = targetColor;
                        }
                    }
                }
            }
        }

        LINE_CACHE.put(cacheKey, colors != null ? colors : NO_HIGHLIGHT);
        return colors;
    }

    /**
     * 判断当前画笔颜色是否为终端默认前景色（避免覆盖程序自身输出的 ANSI 彩色字符或选区高亮）。
     *
     * @param color       当前画笔颜色
     * @param isDarkTheme 是否为暗色主题
     * @return true 若为终端默认前景色
     */
    public static boolean isDefaultTerminalForeground(Color color, boolean isDarkTheme) {
        if (color == null) {
            return false;
        }
        if (isDarkTheme) {
            // 暗色主题默认前景色为 (223, 225, 229)，允许微小的颜色空间偏差
            return Math.abs(color.getRed() - 223) <= 8
                    && Math.abs(color.getGreen() - 225) <= 8
                    && Math.abs(color.getBlue() - 229) <= 8;
        } else {
            // 浅色主题默认前景色为 (30, 30, 30)
            return Math.abs(color.getRed() - 30) <= 8
                    && Math.abs(color.getGreen() - 30) <= 8
                    && Math.abs(color.getBlue() - 30) <= 8;
        }
    }

    /**
     * 计算忽略行尾空白与空字符后的有效文本长度。
     */
    private static int findEffectiveLength(char[] chars) {
        int i = chars.length - 1;
        while (i >= 0 && (chars[i] == ' ' || chars[i] == '\0' || chars[i] == '\r' || chars[i] == '\n')) {
            i--;
        }
        return i + 1;
    }
}
