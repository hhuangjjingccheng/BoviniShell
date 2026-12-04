package com.jgl.bovinishell.mcp.logging;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/**
 * MCP 日志解析、统计、过滤与异常导航引擎 ({@code McpLogAnalyzer})。
 * <p>
 * 面向高级运维排障场景，同时兼容新版 SRE 结构化日志与历史 {@code ===} 原始 JSON 日志，提供：
 * <ul>
 *   <li>单次线性扫描统计（总条数、工具调用数、异常/拦截数、鉴权探测数、慢调用数）；</li>
 *   <li>多视角快速过滤（全部 / 仅工具调用 / 仅异常与拦截 / 隐藏鉴权与协议噪声）；</li>
 *   <li>上一条 / 下一条异常日志精准定位。</li>
 * </ul>
 */
public final class McpLogAnalyzer {

    /**
     * 日志查看器的快速过滤视角。
     */
    public enum LogFilterMode {
        ALL("全部日志"),
        TOOLS_ONLY("仅工具调用"),
        ERRORS_AND_WARNINGS("仅异常/拦截"),
        HIDE_NOISE("隐藏鉴权噪声");

        private final String displayName;

        LogFilterMode(String displayName) {
            this.displayName = displayName;
        }

        public String getDisplayName() {
            return displayName;
        }

        @Override
        public String toString() {
            return displayName;
        }
    }

    /**
     * 单条解析后的 MCP 日志块元数据（0-based 行号）。
     */
    public record ParsedLogEntry(
            int blockStartLine,
            int headerLine,
            int endLine,
            boolean toolCall,
            boolean errorOrWarn,
            boolean authEvent,
            boolean slow,
            boolean protocolNoise
    ) {
    }

    /**
     * 当前日志文件的运维概览统计快照。
     */
    public record LogSummary(
            int totalEntries,
            int toolCallEntries,
            int errorOrWarnEntries,
            int authEntries,
            int slowEntries
    ) {
        public static final LogSummary EMPTY = new LogSummary(0, 0, 0, 0, 0);

        public String formatBadgeText() {
            if (totalEntries == 0) {
                return "暂无日志条目";
            }
            StringBuilder sb = new StringBuilder();
            sb.append("共 ").append(totalEntries).append(" 条");
            sb.append(" · 工具 ").append(toolCallEntries);
            sb.append(" · 异常/告警 ").append(errorOrWarnEntries);
            if (authEntries > 0) {
                sb.append(" · 鉴权 ").append(authEntries);
            }
            if (slowEntries > 0) {
                sb.append(" · 慢调用 ").append(slowEntries);
            }
            return sb.toString();
        }
    }

    private McpLogAnalyzer() {
    }

    /**
     * 将 MCP 日志文本解析为按条目切分的结构化列表（兼容新版与历史日志格式）。
     */
    public static List<ParsedLogEntry> parseEntries(String logContent) {
        if (logContent == null || logContent.isEmpty()) {
            return List.of();
        }
        String normalized = logContent.replace("\r\n", "\n");
        String[] lines = normalized.split("\n", -1);
        List<ParsedLogEntry> entries = new ArrayList<>();

        int i = 0;
        while (i < lines.length) {
            if (!McpOperationFileLogger.isEntryHeaderLine(lines[i])) {
                i++;
                continue;
            }
            int headerIdx = i;
            int blockStart = (headerIdx > 0 && McpOperationFileLogger.isEntrySeparatorLine(lines[headerIdx - 1]))
                    ? headerIdx - 1
                    : headerIdx;
            int endIdx = McpOperationFileLogger.findBlockEndLine(lines, headerIdx);

            String header = lines[headerIdx];
            String metaLine = (headerIdx + 1 <= endIdx) ? lines[headerIdx + 1] : "";

            boolean isToolCall = header.contains("method=tools/call")
                    || header.contains("method=resources/read")
                    || header.contains("method=prompts/get");

            boolean isAuth = header.contains("[HTTP_AUTH]")
                    || header.contains("oauth-protected-resource")
                    || header.contains("openid-configuration");

            boolean isSlow = header.contains("[SLOW]");

            boolean isErrorOrWarn = isErrorOrWarnHeader(header, metaLine);

            boolean isProtocolNoise = isAuth
                    || header.contains("[NOTIFICATION]")
                    || header.contains("method=ping")
                    || header.contains("method=tools/list")
                    || header.contains("method=resources/list")
                    || header.contains("method=resources/templates/list")
                    || header.contains("method=prompts/list")
                    || header.contains("[METHOD_NOT_ALLOWED]");

            entries.add(new ParsedLogEntry(
                    blockStart, headerIdx, endIdx,
                    isToolCall, isErrorOrWarn, isAuth, isSlow, isProtocolNoise
            ));
            i = Math.max(headerIdx + 1, endIdx + 1);
        }
        return entries;
    }

    private static boolean isErrorOrWarnHeader(String header, String metaLine) {
        if (header.contains("[ERROR]")
                || header.contains("[TOOL_ERROR]")
                || header.contains("[WARN]")
                || header.contains("[UNAUTHORIZED]")
                || header.contains("[BLOCKED]")
                || header.contains("[METHOD_NOT_ALLOWED]")
                || header.contains("[PAYLOAD_TOO_LARGE]")
                || header.contains("[HTTP_4")
                || header.contains("[HTTP_5")
                || header.contains("[SLOW]")) {
            return true;
        }
        if (metaLine != null && !metaLine.isEmpty()) {
            String upper = metaLine.toUpperCase(Locale.ROOT);
            return upper.contains("DECISION=BLOCKED")
                    || upper.contains("DECISION=REJECTED")
                    || upper.contains("DECISION=ERROR")
                    || upper.contains("DECISION=DRAFT");
        }
        return false;
    }

    /**
     * 统计当前日志文件的整体运维指标摘要。
     */
    public static LogSummary summarize(String logContent) {
        List<ParsedLogEntry> entries = parseEntries(logContent);
        if (entries.isEmpty()) {
            return LogSummary.EMPTY;
        }
        int tools = 0;
        int errWarn = 0;
        int auth = 0;
        int slow = 0;
        for (ParsedLogEntry e : entries) {
            if (e.toolCall()) tools++;
            if (e.errorOrWarn()) errWarn++;
            if (e.authEvent()) auth++;
            if (e.slow()) slow++;
        }
        return new LogSummary(entries.size(), tools, errWarn, auth, slow);
    }

    /**
     * 按选定过滤视角生成筛选后的日志视图文本（不修改磁盘原文件）。
     */
    public static String filterContent(String logContent, LogFilterMode mode) {
        if (logContent == null || logContent.isEmpty() || mode == null || mode == LogFilterMode.ALL) {
            return logContent != null ? logContent : "";
        }
        List<ParsedLogEntry> entries = parseEntries(logContent);
        if (entries.isEmpty()) {
            return logContent;
        }
        String normalized = logContent.replace("\r\n", "\n");
        String[] lines = normalized.split("\n", -1);
        StringBuilder sb = new StringBuilder(Math.min(logContent.length(), 4096));
        int matched = 0;
        for (ParsedLogEntry entry : entries) {
            if (!matchesMode(entry, mode)) {
                continue;
            }
            matched++;
            for (int lineIdx = entry.blockStartLine(); lineIdx <= entry.endLine() && lineIdx < lines.length; lineIdx++) {
                sb.append(lines[lineIdx]).append('\n');
            }
        }
        if (matched == 0) {
            return "[过滤视图: " + mode.getDisplayName() + "] 当前日志中没有匹配的条目 (总计 " + entries.size() + " 条)。\n";
        }
        return sb.toString();
    }

    private static boolean matchesMode(ParsedLogEntry entry, LogFilterMode mode) {
        return switch (mode) {
            case ALL -> true;
            case TOOLS_ONLY -> entry.toolCall();
            case ERRORS_AND_WARNINGS -> entry.errorOrWarn();
            case HIDE_NOISE -> !entry.protocolNoise();
        };
    }

    /**
     * 从当前 0-based 行号出发，向前或向后查找下一条异常/告警/拦截日志的头行索引（支持循环回绕）。
     *
     * @return 目标头行的 0-based 行号；若日志中无任何异常/告警条目则返回 -1
     */
    public static int findNextErrorOrWarnLine(String logContent, int currentZeroBasedLine, boolean forward) {
        List<ParsedLogEntry> entries = parseEntries(logContent);
        List<Integer> errorLines = new ArrayList<>();
        for (ParsedLogEntry e : entries) {
            if (e.errorOrWarn()) {
                errorLines.add(e.headerLine());
            }
        }
        if (errorLines.isEmpty()) {
            return -1;
        }
        if (forward) {
            for (int line : errorLines) {
                if (line > currentZeroBasedLine) {
                    return line;
                }
            }
            return errorLines.get(0); // 回绕至首条异常
        } else {
            for (int i = errorLines.size() - 1; i >= 0; i--) {
                int line = errorLines.get(i);
                if (line < currentZeroBasedLine) {
                    return line;
                }
            }
            return errorLines.get(errorLines.size() - 1); // 回绕至末条异常
        }
    }
}
