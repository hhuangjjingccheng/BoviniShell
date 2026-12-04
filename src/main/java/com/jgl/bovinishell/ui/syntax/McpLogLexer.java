package com.jgl.bovinishell.ui.syntax;

import com.jgl.bovinishell.mcp.logging.McpOperationFileLogger;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Locale;
import java.util.Set;

/**
 * MCP / SRE 运维日志流式词法高亮分词器 ({@code McpLogLexer})。
 * <p>
 * 单遍 O(N) 扫描，零正则回溯风险，同时兼容新版 SRE 结构化日志与历史 {@code ===} 日志文件。
 */
public final class McpLogLexer {

    private static final Set<String> KNOWN_META_KEYS = Set.of(
            "method", "target", "host", "client", "rpcId", "step",
            "decision", "traceId", "turnId", "reason", "uri", "name",
            "protocol", "clientInfo", "server", "capabilities", "code"
    );

    private McpLogLexer() {
    }

    /**
     * 对整篇日志文本执行单遍词法分析，生成按偏移量严格递增的非重叠 Token 列表。
     */
    public static List<LogToken> tokenize(String text) {
        if (text == null || text.isEmpty()) {
            return Collections.emptyList();
        }
        List<LogToken> tokens = new ArrayList<>(Math.max(64, text.length() / 24));
        int len = text.length();
        int lineStart = 0;

        while (lineStart < len) {
            int lineEnd = text.indexOf('\n', lineStart);
            if (lineEnd < 0) {
                lineEnd = len;
            }
            int contentEnd = (lineEnd > lineStart && text.charAt(lineEnd - 1) == '\r')
                    ? lineEnd - 1
                    : lineEnd;

            if (contentEnd > lineStart) {
                tokenizeLine(text, lineStart, contentEnd, tokens);
            }
            lineStart = lineEnd + 1;
        }
        return tokens;
    }

    private static void tokenizeLine(String text, int start, int end, List<LogToken> out) {
        String line = text.substring(start, end);

        // 1. 分隔线（新版 ──── 或历史 ====）
        if (McpOperationFileLogger.isEntrySeparatorLine(line)) {
            out.add(new LogToken(LogTokenType.SEPARATOR, start, end));
            return;
        }

        // 2. 顶层日志条目头行（[yyyy-MM-dd HH:mm:ss.SSS] [LEVEL] [CATEGORY] [STATUS] [12ms] ...）
        if (McpOperationFileLogger.isEntryHeaderLine(line)) {
            tokenizeHeaderLine(line, start, out);
            return;
        }

        // 3. 新版元数据行（  meta    : client=... | rpcId=... | traceId=...）
        if (line.startsWith("  meta")) {
            int colonIdx = line.indexOf(':');
            if (colonIdx > 0) {
                out.add(new LogToken(LogTokenType.SECTION_LABEL, start, start + colonIdx + 1));
                tokenizeKeyValueSegment(line, colonIdx + 1, line.length(), start, out);
                return;
            }
        }

        // 4. 新版错误区块头（  ✖ TOOL ERROR / ✖ RPC ERROR / ✖ EXCEPTION）
        if (line.startsWith("  ✖ ")) {
            int colonIdx = line.indexOf(':');
            int labelEnd = colonIdx > 0 ? colonIdx + 1 : line.length();
            out.add(new LogToken(LogTokenType.LEVEL_ERROR, start + 2, start + labelEnd));
            return;
        }

        // 5. 新版普通输入输出区块头（  ▸ COMMAND: / ▸ ARGS: / ◂ OUTPUT (3 lines, 98 B):）
        if (line.startsWith("  ▸ ") || line.startsWith("  ◂ ")) {
            tokenizeSectionLine(line, start, out);
            return;
        }

        // 6. 历史格式区块头（INPUT: / OUTPUT: / ERROR:）
        if ("INPUT:".equals(line) || "OUTPUT:".equals(line)) {
            out.add(new LogToken(LogTokenType.SECTION_LABEL, start, end));
            return;
        }
        if ("ERROR:".equals(line)) {
            out.add(new LogToken(LogTokenType.LEVEL_ERROR, start, end));
            return;
        }

        // 7. 过滤提示行（[过滤视图: ...]）
        if (line.startsWith("[过滤视图:")) {
            out.add(new LogToken(LogTokenType.DIM, start, end));
        }
    }

    private static void tokenizeHeaderLine(String line, int baseOffset, List<LogToken> out) {
        int len = line.length();
        // 时间戳固定长度 25: [yyyy-MM-dd HH:mm:ss.SSS]
        out.add(new LogToken(LogTokenType.TIMESTAMP, baseOffset, baseOffset + 25));

        int pos = 25;
        while (pos < len) {
            while (pos < len && line.charAt(pos) == ' ') {
                pos++;
            }
            if (pos >= len) {
                break;
            }
            if (line.charAt(pos) == '[') {
                int close = line.indexOf(']', pos + 1);
                if (close > pos) {
                    String badge = line.substring(pos + 1, close).trim();
                    LogTokenType type = classifyBracketBadge(badge);
                    out.add(new LogToken(type, baseOffset + pos, baseOffset + close + 1));
                    pos = close + 1;
                    continue;
                }
            }
            // 进入后续 key=value 区域
            tokenizeKeyValueSegment(line, pos, len, baseOffset, out);
            break;
        }
    }

    private static LogTokenType classifyBracketBadge(String badge) {
        if (badge.isEmpty()) {
            return LogTokenType.DIM;
        }
        if (badge.endsWith("ms") && badge.length() >= 3 && Character.isDigit(badge.charAt(0))) {
            return LogTokenType.DURATION;
        }
        String upper = badge.toUpperCase(Locale.ROOT);
        return switch (upper) {
            case "INFO", "OK", "ALLOWED" -> LogTokenType.LEVEL_INFO;
            case "WARN", "UNAUTHORIZED", "METHOD_NOT_ALLOWED", "DRAFT", "NOTIFICATION", "SLOW" -> LogTokenType.LEVEL_WARN;
            case "ERROR", "TOOL_ERROR", "BLOCKED", "PAYLOAD_TOO_LARGE" -> LogTokenType.LEVEL_ERROR;
            case "SERVER_RPC", "CLIENT_RPC", "HTTP_AUTH", "HTTP_REQUEST",
                    "SERVER_START", "SERVER_STOP", "SSE_CONNECT", "SSE_MESSAGE", "MCP" -> LogTokenType.CATEGORY;
            default -> {
                if (upper.startsWith("HTTP_5")) {
                    yield LogTokenType.LEVEL_ERROR;
                }
                if (upper.startsWith("HTTP_4")) {
                    yield LogTokenType.LEVEL_WARN;
                }
                yield LogTokenType.CATEGORY;
            }
        };
    }

    private static void tokenizeSectionLine(String line, int baseOffset, List<LogToken> out) {
        int colonIdx = line.indexOf(':');
        if (colonIdx < 0) {
            out.add(new LogToken(LogTokenType.SECTION_LABEL, baseOffset + 2, baseOffset + line.length()));
            return;
        }
        int parenIdx = line.indexOf('(', 2);
        if (parenIdx > 2 && parenIdx < colonIdx) {
            out.add(new LogToken(LogTokenType.SECTION_LABEL, baseOffset + 2, baseOffset + parenIdx));
            out.add(new LogToken(LogTokenType.DIM, baseOffset + parenIdx, baseOffset + colonIdx));
            out.add(new LogToken(LogTokenType.SECTION_LABEL, baseOffset + colonIdx, baseOffset + colonIdx + 1));
        } else {
            out.add(new LogToken(LogTokenType.SECTION_LABEL, baseOffset + 2, baseOffset + colonIdx + 1));
        }
        // 若冒号后存在 key=value 参数（如 ▸ RESOURCE: uri=... 或 ▸ CLIENT: protocol=...）
        if (colonIdx + 1 < line.length()) {
            tokenizeKeyValueSegment(line, colonIdx + 1, line.length(), baseOffset, out);
        }
    }

    private static void tokenizeKeyValueSegment(String line, int from, int to, int baseOffset, List<LogToken> out) {
        int i = from;
        while (i < to) {
            char c = line.charAt(i);
            if (c == ' ') {
                i++;
                continue;
            }
            if (c == '|') {
                out.add(new LogToken(LogTokenType.DIM, baseOffset + i, baseOffset + i + 1));
                i++;
                continue;
            }
            if (c == '-' && i + 1 < to && line.charAt(i + 1) == '>') {
                out.add(new LogToken(LogTokenType.DIM, baseOffset + i, baseOffset + i + 2));
                i += 2;
                continue;
            }

            // 读取当前空白分隔词元
            int wordEnd = i;
            while (wordEnd < to && line.charAt(wordEnd) != ' ' && line.charAt(wordEnd) != '|') {
                wordEnd++;
            }

            int eq = line.indexOf('=', i);
            if (eq > i && eq < wordEnd) {
                String key = line.substring(i, eq);
                if (KNOWN_META_KEYS.contains(key)) {
                    out.add(new LogToken(LogTokenType.META_KEY, baseOffset + i, baseOffset + eq + 1));
                    int valStart = eq + 1;
                    int valEnd = wordEnd;
                    if (valEnd > valStart) {
                        String val = line.substring(valStart, valEnd);
                        LogTokenType valType = classifyMetaValue(key, val);
                        if (valType != null) {
                            out.add(new LogToken(valType, baseOffset + valStart, baseOffset + valEnd));
                        }
                    }
                    i = wordEnd;
                    continue;
                }
            }
            i = wordEnd;
        }
    }

    private static LogTokenType classifyMetaValue(String key, String value) {
        String cleanVal = value.endsWith(",") ? value.substring(0, value.length() - 1) : value;
        if ("decision".equals(key)) {
            String upper = cleanVal.toUpperCase(Locale.ROOT);
            if (upper.contains("BLOCK") || upper.contains("REJECT") || upper.contains("ERR")) {
                return LogTokenType.LEVEL_ERROR;
            }
            if (upper.contains("DRAFT")) {
                return LogTokenType.LEVEL_WARN;
            }
            return LogTokenType.LEVEL_INFO;
        }
        if ("target".equals(key) || "host".equals(key)) {
            return "-".equals(cleanVal) ? LogTokenType.DIM : LogTokenType.TARGET_VALUE;
        }
        if ("reason".equals(key)) {
            return LogTokenType.LEVEL_WARN;
        }
        if ("traceId".equals(key) || "turnId".equals(key)) {
            return LogTokenType.DIM;
        }
        return null;
    }
}
