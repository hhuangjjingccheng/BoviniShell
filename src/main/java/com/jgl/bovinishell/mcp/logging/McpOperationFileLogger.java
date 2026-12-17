package com.jgl.bovinishell.mcp.logging;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.google.gson.JsonPrimitive;
import com.google.inject.Inject;
import com.google.inject.Singleton;
import com.jgl.bovinishell.config.AppConstants;
import com.jgl.bovinishell.config.LogDirPropertyDefiner;
import com.jgl.bovinishell.mcp.security.McpAuditRecord;
import com.jgl.bovinishell.mcp.security.McpAuditStep;
import com.jgl.bovinishell.mcp.security.McpSecretRedactor;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.io.File;
import java.io.IOException;
import java.io.PrintWriter;
import java.io.StringWriter;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.nio.file.StandardOpenOption;
import java.time.Clock;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.LocalTime;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicReference;
import java.util.concurrent.locks.ReentrantLock;

/**
 * MCP 全量操作审计文件日志引擎 ({@code McpOperationFileLogger})。
 * <p>
 * 面向高级运维排障场景设计：
 * <ul>
 *   <li><b>分级与慢调用标注</b>：每条日志自带 {@code [INFO]/[WARN]/[ERROR]} 级别，耗时 ≥3s 自动标注 {@code [SLOW]}；</li>
 *   <li><b>零截断人性化拆包</b>：自动解析 JSON-RPC 报文，将 {@code command}、多行文件内容与工具输出按真实换行/缩进还原，
 *       告别单行超长转义 JSON 与 {@code \n} 难以阅读的问题；</li>
 *   <li><b>高频噪声降噪</b>：鉴权拦截、OAuth 探测、服务启停与单向通知以紧凑单行 SRE Access Log 格式记录，降低 80% 视觉噪声；</li>
 *   <li><b>上下文关联与双向锚定</b>：自动注入目标主机/会话 ({@code host=})、安全决策 ({@code decision=})、步号 ({@code step=#N})、
 *       {@code traceId} 与 {@code turnId}，与 {@code mcp.json} 审计卡片实现精准区间高亮跳转，并完全向下兼容旧版 {@code ===} 日志格式。</li>
 * </ul>
 * 按自然日切分持久化落盘：
 * <ul>
 *   <li>真机生产路径：macOS 下为 {@code ~/Library/Application Support/BoviniShell/logs/mcp/mcp-yyyy-MM-dd.log}，
 *       Windows/Linux 下为 {@code ~/.bovinishell/logs/mcp/mcp-yyyy-MM-dd.log}；</li>
 *   <li>单元测试沙箱：自动隔离至 {@code target/logs/mcp/mcp-yyyy-MM-dd.log}，避免污染真机日志目录；</li>
 *   <li>显式覆盖：支持通过系统属性 {@code -Dbovinishell.mcp.log.dir=...} 重定向目录。</li>
 * </ul>
 */
@Singleton
public class McpOperationFileLogger {
    private static final Logger log = LoggerFactory.getLogger(McpOperationFileLogger.class);

    public static final String SYSTEM_PROPERTY_KEY = "bovinishell.mcp.log.dir";
    private static final DateTimeFormatter DATE_FMT = DateTimeFormatter.ISO_LOCAL_DATE;
    private static final DateTimeFormatter TS_FMT = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss.SSS");
    private static final DateTimeFormatter COMPACT_TS_FMT = DateTimeFormatter.ofPattern("yyyyMMdd-HHmmss");
    private static final DateTimeFormatter TIME_ONLY_FMT = DateTimeFormatter.ofPattern("HH:mm:ss");

    /** 兼容历史日志文件的分隔线 */
    public static final String LEGACY_ENTRY_SEPARATOR = "================================================================================";
    /** 新版 SRE 分块细分隔线 */
    public static final String BLOCK_SEPARATOR = "────────────────────────────────────────────────────────────────────────────────";

    private static final long SLOW_THRESHOLD_MS = 3_000L;
    private static final String INDENT_SECTION = "  ";
    private static final String INDENT_BODY = "    ";
    private static final Set<String> COMPACT_TRANSPORT_CATEGORIES = Set.of(
            "HTTP_AUTH", "HTTP_REQUEST", "SERVER_START", "SERVER_STOP", "SSE_CONNECT", "SSE_MESSAGE"
    );
    private static final Set<String> MULTILINE_CONTENT_ARG_KEYS = Set.of(
            "content", "markdown", "diff", "patch", "script", "body"
    );
    private static final Gson PRETTY_GSON = new GsonBuilder()
            .setPrettyPrinting()
            .disableHtmlEscaping()
            .create();

    /**
     * 单次 MCP 调用链路的线程上下文关联标识，确保 {@code mcp.json} 审计卡片（及聚合轮次 {@code turnId}）
     * 与 {@code mcp-yyyy-MM-dd.log} 全量输入输出日志块实现精确双向锚定，同时承载主机与安全决策元数据。
     */
    public static final class CorrelationContext {
        private final String traceId;
        private final LocalDate logDate;
        private final Path logFile;
        private final McpOperationFileLogger owner;
        private final AtomicReference<String> turnIdRef = new AtomicReference<>();
        private final AtomicReference<String> sessionTargetRef = new AtomicReference<>();
        private final AtomicReference<String> auditDecisionRef = new AtomicReference<>();
        private final AtomicInteger stepNumberRef = new AtomicInteger(0);

        public CorrelationContext(String traceId, LocalDate logDate, Path logFile, McpOperationFileLogger owner) {
            this.traceId = traceId;
            this.logDate = logDate;
            this.logFile = logFile;
            this.owner = owner;
        }

        public String traceId() {
            return traceId;
        }

        public LocalDate logDate() {
            return logDate;
        }

        public Path logFile() {
            return logFile;
        }

        public McpOperationFileLogger owner() {
            return owner;
        }

        public String turnId() {
            return turnIdRef.get();
        }

        public void setTurnId(String turnId) {
            turnIdRef.set(turnId);
        }

        public String sessionTarget() {
            return sessionTargetRef.get();
        }

        public void setSessionTarget(String sessionTarget) {
            sessionTargetRef.set(sessionTarget);
        }

        public String auditDecision() {
            return auditDecisionRef.get();
        }

        public void setAuditDecision(String auditDecision) {
            auditDecisionRef.set(auditDecision);
        }

        public int stepNumber() {
            return stepNumberRef.get();
        }

        public void setStepNumber(int stepNumber) {
            stepNumberRef.set(Math.max(0, stepNumber));
        }
    }

    /**
     * 在日志文件中定位到目标 MCP 操作（或整轮聚合提问全部执行日志）的精确起止行号与字符偏移区间。
     */
    public record LogEntryLocation(
            int oneBasedLine,
            int endOneBasedLine,
            int startOffset,
            int endOffset,
            String searchMarker,
            String endSearchMarker,
            int stepCount
    ) {
        public LogEntryLocation(int oneBasedLine, int startOffset, int endOffset, String searchMarker) {
            this(oneBasedLine, oneBasedLine, startOffset, endOffset, searchMarker, searchMarker, 1);
        }
    }

    private static final ThreadLocal<CorrelationContext> ACTIVE_CORRELATION = new ThreadLocal<>();
    private static volatile McpOperationFileLogger defaultInstance;

    private final Path customLogDir;
    private final Clock clock;
    private final ReentrantLock writeLock = new ReentrantLock();

    @Inject
    public McpOperationFileLogger() {
        this(null, Clock.systemDefaultZone());
    }

    /**
     * 供单元测试注入独立临时目录与可控时钟的构造器（支持验证跨天切分与完整报文落盘）。
     *
     * @param customLogDir 自定义日志目录（为 null 时按系统属性/运行环境自动解析）
     * @param clock        时钟源
     */
    public McpOperationFileLogger(Path customLogDir, Clock clock) {
        this.customLogDir = customLogDir;
        this.clock = clock != null ? clock : Clock.systemDefaultZone();
    }

    private static final ReentrantLock DEFAULT_INSTANCE_LOCK = new ReentrantLock();

    /**
     * 获取进程级默认实例（供非 Guice 构造的兼容路径或客户端连接器使用）。
     */
    public static McpOperationFileLogger getDefaultInstance() {
        McpOperationFileLogger inst = defaultInstance;
        if (inst == null) {
            DEFAULT_INSTANCE_LOCK.lock();
            try {
                inst = defaultInstance;
                if (inst == null) {
                    inst = new McpOperationFileLogger();
                    defaultInstance = inst;
                }
            } finally {
                DEFAULT_INSTANCE_LOCK.unlock();
            }
        }
        return inst;
    }

    /**
     * 解析当前生效的 MCP 日志目录路径。
     */
    public Path getLogDirectory() {
        if (customLogDir != null) {
            return customLogDir;
        }
        return resolveDefaultLogDirectory();
    }

    /**
     * 解析默认的 MCP 日志目录（真机 macOS 为 {@code ~/Library/Application Support/BoviniShell/logs/mcp}）。
     */
    public static Path resolveDefaultLogDirectory() {
        String explicitDir = System.getProperty(SYSTEM_PROPERTY_KEY);
        if (explicitDir != null && !explicitDir.isBlank()) {
            return Paths.get(explicitDir.trim());
        }
        if (AppConstants.isUnitTestEnvironment()) {
            return Paths.get(LogDirPropertyDefiner.TEST_LOG_DIR, "mcp");
        }
        return resolveProductionLogDirectory();
    }

    /**
     * 解析真机生产环境下的 MCP 日志目录。
     */
    public static Path resolveProductionLogDirectory() {
        String mcpLogDir = AppConstants.MCP_LOG_DIR;
        if (mcpLogDir != null && !mcpLogDir.isBlank()) {
            return Paths.get(mcpLogDir);
        }
        return Paths.get(LogDirPropertyDefiner.resolveFallbackLogDir(), "mcp");
    }

    /**
     * 计算指定日期对应的按天日志文件路径：{@code <logDir>/mcp-yyyy-MM-dd.log}。
     */
    public Path resolveDailyLogFile(LocalDate date) {
        LocalDate effectiveDate = date != null ? date : LocalDate.now(clock);
        return getLogDirectory().resolve("mcp-" + effectiveDate.format(DATE_FMT) + ".log");
    }

    /**
     * 获取当前时钟源对应的自然日。
     */
    public LocalDate currentDate() {
        return LocalDate.now(clock);
    }

    /**
     * 获取当前时钟源对应的本地日期时间。
     */
    public LocalDateTime currentDateTime() {
        return LocalDateTime.now(clock);
    }

    /**
     * 获取当前时钟源对应的 Unix 毫秒时间戳。
     */
    public long currentEpochMillis() {
        return clock.millis();
    }

    /**
     * 生成一次新的提问轮次聚合标识 ({@code turn-yyyyMMdd-HHmmss-xxxxxxxx})。
     */
    public String nextTurnId() {
        LocalDateTime now = LocalDateTime.now(clock);
        return "turn-" + now.format(COMPACT_TS_FMT) + "-" + UUID.randomUUID().toString().substring(0, 8);
    }

    /**
     * 为当前线程开启一次 MCP 调用追踪关联上下文（用于将工具审计记录与全量日志行精准绑定）。
     */
    public CorrelationContext beginCorrelation() {
        LocalDateTime now = LocalDateTime.now(clock);
        LocalDate date = now.toLocalDate();
        String traceId = now.format(COMPACT_TS_FMT) + "-" + UUID.randomUUID().toString().substring(0, 8);
        CorrelationContext ctx = new CorrelationContext(traceId, date, resolveDailyLogFile(date), this);
        ACTIVE_CORRELATION.set(ctx);
        return ctx;
    }

    /**
     * 获取当前线程绑定的 MCP 调用关联上下文（若不在 RPC 调度上下文内则返回 null）。
     */
    public static CorrelationContext currentCorrelation() {
        return ACTIVE_CORRELATION.get();
    }

    /**
     * 恢复或清理当前线程的 MCP 调用关联上下文。
     */
    public static void endCorrelation(CorrelationContext previous) {
        if (previous == null) {
            ACTIVE_CORRELATION.remove();
        } else {
            ACTIVE_CORRELATION.set(previous);
        }
    }

    /**
     * 根据单条审计记录解析其对应的按天 MCP 日志文件路径。
     */
    public Path resolveLogFileForRecord(McpAuditRecord record) {
        if (record != null && record.logFilePath() != null && !record.logFilePath().isBlank()) {
            Path explicit = Paths.get(record.logFilePath().trim());
            if (Files.isRegularFile(explicit)) {
                return explicit;
            }
        }
        LocalDate date = null;
        if (record != null && record.logDate() != null && !record.logDate().isBlank()) {
            try {
                date = LocalDate.parse(record.logDate().trim(), DATE_FMT);
            } catch (Exception e) {
                log.trace("解析审计记录 logDate 失败 [{}]: {}", record.logDate(), e.getMessage());
            }
        }
        return resolveDailyLogFile(date != null ? date : LocalDate.now(clock));
    }

    /**
     * 判断给定行是否为日志块分隔线（同时兼容新版 {@code ────} 与历史 {@code ====}）。
     */
    public static boolean isEntrySeparatorLine(String line) {
        if (line == null || line.length() < 8) {
            return false;
        }
        return line.startsWith(LEGACY_ENTRY_SEPARATOR)
                || line.startsWith(BLOCK_SEPARATOR)
                || line.startsWith("========")
                || line.startsWith("────────");
    }

    /**
     * 判断给定行是否为位于第 0 列的日志条目头行（{@code [yyyy-MM-dd HH:mm:ss.SSS] [...]}）。
     * 由于所有多行块正文均以 2 或 4 个空格缩进，命令输出内容绝不会与顶层条目头行冲突。
     */
    public static boolean isEntryHeaderLine(String line) {
        if (line == null || line.length() < 27) {
            return false;
        }
        return line.charAt(0) == '['
                && line.charAt(5) == '-'
                && line.charAt(8) == '-'
                && line.charAt(11) == ' '
                && line.charAt(14) == ':'
                && line.charAt(17) == ':'
                && line.charAt(20) == '.'
                && line.charAt(24) == ']'
                && line.charAt(25) == ' '
                && line.charAt(26) == '[';
    }

    /**
     * 在完整按天日志文本中精准定位某条审计记录（单步或多步聚合轮次）对应的全部执行日志起止区间。
     * <p>
     * 优先通过 {@code turnId} 与全部子步骤的 {@code traceId} 集合定位首条日志块起始头行与末条日志块结束行，
     * 使双击卡片后能够一次选中并展示本次提问对应的所有执行日志；无追踪标识的历史记录自动多级降级匹配。
     */
    public static LogEntryLocation locateAuditEntry(String logContent, McpAuditRecord record) {
        if (logContent == null || logContent.isEmpty() || record == null) {
            return null;
        }
        String normalized = logContent.replace("\r\n", "\n");
        String[] lines = normalized.split("\n", -1);
        int[] lineStarts = new int[lines.length];
        int offset = 0;
        for (int i = 0; i < lines.length; i++) {
            lineStarts[i] = offset;
            offset += lines[i].length() + 1;
        }

        // 1. 收集本次提问轮次涉及的全部精确标记（turnId + 各子步骤 traceId + 顶层 traceId）
        String turnMarker = (record.turnId() != null && !record.turnId().isBlank())
                ? "turnId=" + record.turnId().trim()
                : null;
        Set<String> traceMarkers = new LinkedHashSet<>();
        if (record.steps() != null) {
            for (McpAuditStep step : record.steps()) {
                if (step != null && step.traceId() != null && !step.traceId().isBlank()) {
                    traceMarkers.add("traceId=" + step.traceId().trim());
                }
            }
        }
        if (record.traceId() != null && !record.traceId().isBlank()) {
            traceMarkers.add("traceId=" + record.traceId().trim());
        }

        int firstMatchedLine = -1;
        int lastMatchedLine = -1;
        String firstMatchedMarker = null;
        String lastMatchedMarker = null;

        if (turnMarker != null || !traceMarkers.isEmpty()) {
            for (int i = 0; i < lines.length; i++) {
                String line = lines[i];
                String hit = null;
                if (turnMarker != null && line.contains(turnMarker)) {
                    hit = turnMarker;
                }
                for (String tm : traceMarkers) {
                    if (line.contains(tm)) {
                        hit = tm;
                        break;
                    }
                }
                if (hit != null) {
                    if (firstMatchedLine < 0) {
                        firstMatchedLine = i;
                        firstMatchedMarker = hit;
                    }
                    lastMatchedLine = i;
                    lastMatchedMarker = hit;
                }
            }
        }

        if (firstMatchedLine >= 0) {
            int startLineIdx = findBlockStartLine(lines, firstMatchedLine);
            int endLineIdx = findBlockEndLine(lines, lastMatchedLine);
            int startOff = lineStarts[startLineIdx];
            int endOff = lineStarts[endLineIdx] + lines[endLineIdx].length();
            return new LogEntryLocation(
                    startLineIdx + 1,
                    endLineIdx + 1,
                    startOff,
                    endOff,
                    firstMatchedMarker,
                    lastMatchedMarker,
                    record.stepCount()
            );
        }

        // 2. 兼容降级：无 traceId / turnId 命中时按时间与工具名定位单块日志
        String toolMarker = (record.toolName() != null && !record.toolName().isBlank())
                ? "target=" + record.toolName().trim()
                : null;
        String ts = record.timestamp() != null ? record.timestamp().trim() : null;

        int matchedLine = -1;
        if (toolMarker != null && ts != null && !ts.isBlank()) {
            matchedLine = findLineContainingBoth(lines, ts, toolMarker);
            if (matchedLine < 0) {
                try {
                    LocalTime parsedTime = LocalTime.parse(ts, TIME_ONLY_FMT);
                    for (int delta : new int[]{1, -1, 2, -2}) {
                        String candidateTs = parsedTime.plusSeconds(delta).format(TIME_ONLY_FMT);
                        matchedLine = findLineContainingBoth(lines, candidateTs, toolMarker);
                        if (matchedLine >= 0) {
                            break;
                        }
                    }
                } catch (Exception ignored) {
                }
            }
        }

        if (matchedLine < 0 && toolMarker != null) {
            String snippet = extractSummarySnippet(record.summary());
            int fallbackToolLine = -1;
            for (int i = lines.length - 1; i >= 0; i--) {
                if (lines[i].contains(toolMarker)) {
                    if (fallbackToolLine < 0) {
                        fallbackToolLine = i;
                    }
                    if (snippet != null) {
                        int blockEnd = findBlockEndLine(lines, i);
                        int scanEnd = Math.min(blockEnd + 1, i + 40);
                        for (int j = i + 1; j < scanEnd; j++) {
                            if (lines[j].contains(snippet)) {
                                matchedLine = i;
                                break;
                            }
                        }
                        if (matchedLine >= 0) {
                            break;
                        }
                    }
                }
            }
            if (matchedLine < 0) {
                matchedLine = fallbackToolLine;
            }
        }

        if (matchedLine < 0 && ts != null && !ts.isBlank()) {
            for (int i = lines.length - 1; i >= 0; i--) {
                if (lines[i].contains(ts)) {
                    matchedLine = i;
                    break;
                }
            }
        }

        if (matchedLine >= 0) {
            int startLineIdx = findBlockStartLine(lines, matchedLine);
            int endLineIdx = findBlockEndLine(lines, matchedLine);
            int startOff = lineStarts[startLineIdx];
            int endOff = lineStarts[endLineIdx] + lines[endLineIdx].length();
            return new LogEntryLocation(
                    startLineIdx + 1,
                    endLineIdx + 1,
                    startOff,
                    endOff,
                    lines[startLineIdx],
                    lines[startLineIdx],
                    record.stepCount()
            );
        }
        return null;
    }

    /**
     * 从命中的锚点行（如新版 {@code meta} 行或旧版头行）向上回溯，找到所属日志块的顶层头行索引。
     */
    public static int findBlockStartLine(String[] lines, int matchedLineIdx) {
        if (lines == null || lines.length == 0) {
            return 0;
        }
        int idx = Math.clamp(matchedLineIdx, 0, lines.length - 1);
        if (isEntryHeaderLine(lines[idx])) {
            return idx;
        }
        for (int i = idx - 1; i >= 0; i--) {
            if (isEntryHeaderLine(lines[i])) {
                return i;
            }
            if (isEntrySeparatorLine(lines[i])) {
                break;
            }
        }
        return idx;
    }

    /**
     * 从某条日志头行（或块内任意行）向下扫描，找到该条日志块（含 COMMAND / ARGS / OUTPUT / ERROR）的末尾有效行索引。
     */
    public static int findBlockEndLine(String[] lines, int headerLineIdx) {
        if (lines == null || lines.length == 0) {
            return 0;
        }
        int idx = Math.clamp(headerLineIdx, 0, lines.length - 1);
        int end = idx;
        for (int i = idx + 1; i < lines.length; i++) {
            if (isEntrySeparatorLine(lines[i]) || isEntryHeaderLine(lines[i])) {
                break;
            }
            end = i;
        }
        while (end > idx && lines[end].isEmpty()) {
            end--;
        }
        return end;
    }

    private static int findLineContainingBoth(String[] lines, String tokenA, String tokenB) {
        for (int i = lines.length - 1; i >= 0; i--) {
            if (lines[i].contains(tokenA) && lines[i].contains(tokenB)) {
                return i;
            }
        }
        return -1;
    }

    private static String extractSummarySnippet(String summary) {
        if (summary == null || summary.isBlank()) {
            return null;
        }
        String trimmed = summary.trim();
        if (trimmed.endsWith("...")) {
            trimmed = trimmed.substring(0, trimmed.length() - 3).trim();
        }
        if (trimmed.length() < 4) {
            return null;
        }
        return trimmed.length() > 36 ? trimmed.substring(0, 36) : trimmed;
    }

    /**
     * 记录一次完整的 MCP JSON-RPC 服务端请求与响应（完整无截断输入输出）。
     */
    public void logServerRpc(String clientId,
                             String method,
                             String target,
                             String rpcId,
                             String status,
                             long durationMs,
                             String fullInput,
                             String fullOutput,
                             Throwable error) {
        appendStructuredEntry("SERVER_RPC", clientId, method, target, rpcId, status, durationMs, fullInput, fullOutput, error);
    }

    /**
     * 记录一次完整的 MCP 客户端外发 JSON-RPC 请求与响应（完整无截断输入输出）。
     */
    public void logClientRpc(String transport,
                             String endpoint,
                             String method,
                             String target,
                             String rpcId,
                             String status,
                             long durationMs,
                             String fullInput,
                             String fullOutput,
                             Throwable error) {
        String clientTag = safeText(transport, "client") + "@" + safeText(endpoint, "unknown");
        appendStructuredEntry("CLIENT_RPC", clientTag, method, target, rpcId, status, durationMs, fullInput, fullOutput, error);
    }

    /**
     * 记录 MCP HTTP 传输层事件（鉴权拒绝、SSE 建连、非法方法、超限请求、服务启停等）。
     */
    public void logTransportEvent(String eventType,
                                  String remoteClient,
                                  String method,
                                  String target,
                                  String status,
                                  String fullInput,
                                  String fullOutput) {
        appendStructuredEntry(safeText(eventType, "HTTP"), remoteClient, method, target, "-", status, 0L, fullInput, fullOutput, null);
    }

    private void appendStructuredEntry(String category,
                                       String clientId,
                                       String method,
                                       String target,
                                       String rpcId,
                                       String status,
                                       long durationMs,
                                       String fullInput,
                                       String fullOutput,
                                       Throwable error) {
        LocalDateTime now = LocalDateTime.now(clock);
        CorrelationContext corr = ACTIVE_CORRELATION.get();
        boolean useCorrelation = corr != null && corr.owner() == this && "SERVER_RPC".equals(category);
        Path targetFile = useCorrelation && corr.logFile() != null
                ? corr.logFile()
                : resolveDailyLogFile(now.toLocalDate());

        String safeCategory = safeText(category, "MCP");
        String safeStatus = safeText(status, "OK");
        String safeClient = safeText(clientId, "unknown");
        String safeMethod = safeText(method, "-");
        String safeTarget = safeText(target, "-");
        String safeRpcId = safeText(rpcId, "-");
        long safeDuration = Math.max(0L, durationMs);

        String sessionHost = (useCorrelation && corr.sessionTarget() != null && !corr.sessionTarget().isBlank())
                ? corr.sessionTarget().trim()
                : null;
        String auditDecision = (useCorrelation && corr.auditDecision() != null && !corr.auditDecision().isBlank())
                ? corr.auditDecision().trim()
                : null;
        int stepNum = useCorrelation ? corr.stepNumber() : 0;

        String level = resolveLogLevel(safeStatus, auditDecision, error);

        String formatted;
        if (isCompactEntry(safeCategory, safeMethod, safeStatus, error)) {
            formatted = formatCompactEntry(now, level, safeCategory, safeStatus, safeDuration,
                    safeClient, safeMethod, safeTarget, fullInput, fullOutput, useCorrelation ? corr : null);
        } else {
            formatted = formatDetailedBlock(now, level, safeCategory, safeStatus, safeDuration,
                    safeClient, safeMethod, safeTarget, safeRpcId, sessionHost, auditDecision, stepNum,
                    useCorrelation ? corr : null, fullInput, fullOutput, error);
        }
        formatted = McpSecretRedactor.redact(formatted);

        writeLock.lock();
        try {
            Path dir = targetFile.getParent();
            if (dir != null && !Files.exists(dir)) {
                Files.createDirectories(dir);
            }
            Files.writeString(
                    targetFile,
                    formatted,
                    StandardCharsets.UTF_8,
                    StandardOpenOption.CREATE,
                    StandardOpenOption.APPEND
            );
        } catch (IOException e) {
            log.warn("写入 MCP 每日操作日志失败 [{}]: {}", targetFile, e.getMessage());
        } finally {
            writeLock.unlock();
        }
    }

    private static String resolveLogLevel(String status, String auditDecision, Throwable error) {
        if (error != null) {
            return "ERROR";
        }
        String st = status != null ? status.toUpperCase(Locale.ROOT) : "OK";
        if ("ERROR".equals(st) || "TOOL_ERROR".equals(st) || st.startsWith("HTTP_5")) {
            return "ERROR";
        }
        if ("UNAUTHORIZED".equals(st) || "METHOD_NOT_ALLOWED".equals(st)
                || "PAYLOAD_TOO_LARGE".equals(st) || "BLOCKED".equals(st)
                || "DRAFT".equals(st) || st.startsWith("HTTP_4")) {
            return "WARN";
        }
        if (auditDecision != null) {
            String dec = auditDecision.toUpperCase(Locale.ROOT);
            if (dec.contains("ERR")) {
                return "ERROR";
            }
            if (dec.contains("BLOCK") || dec.contains("REJECT") || dec.contains("DRAFT")) {
                return "WARN";
            }
        }
        return "INFO";
    }

    private static String formatLevelTag(String level) {
        return switch (level) {
            case "INFO" -> "[INFO] ";
            case "WARN" -> "[WARN] ";
            default -> "[" + level + "]";
        };
    }

    private static boolean isCompactEntry(String category, String method, String status, Throwable error) {
        if (error != null) {
            return false;
        }
        if (COMPACT_TRANSPORT_CATEGORIES.contains(category)) {
            return true;
        }
        if ("NOTIFICATION".equalsIgnoreCase(status)) {
            return true;
        }
        return "ping".equals(method) && "OK".equalsIgnoreCase(status);
    }

    private static String formatCompactEntry(LocalDateTime now,
                                             String level,
                                             String category,
                                             String status,
                                             long durationMs,
                                             String clientId,
                                             String method,
                                             String target,
                                             String fullInput,
                                             String fullOutput,
                                             CorrelationContext corr) {
        StringBuilder sb = new StringBuilder(220);
        sb.append('[').append(now.format(TS_FMT)).append("] ")
                .append(formatLevelTag(level)).append(' ')
                .append('[').append(category).append("] ")
                .append('[').append(status).append("] ")
                .append('[').append(durationMs).append("ms] ")
                .append("method=").append(method)
                .append(" target=").append(target)
                .append(" | client=").append(clientId);

        if (corr != null) {
            if (corr.traceId() != null && !corr.traceId().isBlank()) {
                sb.append(" | traceId=").append(corr.traceId());
            }
            if (corr.turnId() != null && !corr.turnId().isBlank()) {
                sb.append(" | turnId=").append(corr.turnId());
            }
        }

        if ("HTTP_AUTH".equals(category)) {
            String meta = sanitizeInline(fullInput);
            if (!meta.isEmpty()) {
                sb.append(" | ").append(meta);
            }
        } else if (!"NOTIFICATION".equalsIgnoreCase(status) && !"ping".equals(method)) {
            String inSummary = sanitizeInline(fullInput);
            String outSummary = summarizeCompactOutput(fullOutput);
            if (!inSummary.isEmpty() && !outSummary.isEmpty()) {
                sb.append(" | ").append(inSummary).append(" -> ").append(outSummary);
            } else if (!inSummary.isEmpty()) {
                sb.append(" | ").append(inSummary);
            } else if (!outSummary.isEmpty()) {
                sb.append(" | ").append(outSummary);
            }
        }

        sb.append('\n');
        return sb.toString();
    }

    private static String formatDetailedBlock(LocalDateTime now,
                                              String level,
                                              String category,
                                              String status,
                                              long durationMs,
                                              String clientId,
                                              String method,
                                              String target,
                                              String rpcId,
                                              String sessionHost,
                                              String auditDecision,
                                              int stepNum,
                                              CorrelationContext corr,
                                              String fullInput,
                                              String fullOutput,
                                              Throwable error) {
        StringBuilder sb = new StringBuilder(512);
        sb.append(BLOCK_SEPARATOR).append('\n');

        // 1. 主摘要头行（一眼定位时间、级别、状态、耗时、调用目标与操作主机）
        sb.append('[').append(now.format(TS_FMT)).append("] ")
                .append(formatLevelTag(level)).append(' ')
                .append('[').append(category).append("] ")
                .append('[').append(status).append("] ")
                .append('[').append(durationMs).append("ms]");
        if (durationMs >= SLOW_THRESHOLD_MS) {
            sb.append(" [SLOW]");
        }
        sb.append(" method=").append(method)
                .append(" target=").append(target);
        if (sessionHost != null) {
            sb.append(" host=").append(sessionHost);
        }
        sb.append('\n');

        // 2. 元数据行（客户端、RPC ID、步号、安全决策、链路追踪与轮次聚合标识）
        sb.append(INDENT_SECTION).append("meta    : ")
                .append("client=").append(clientId)
                .append(" | rpcId=").append(rpcId);
        if (stepNum > 0) {
            sb.append(" | step=#").append(stepNum);
        }
        if (auditDecision != null) {
            sb.append(" | decision=").append(auditDecision);
        }
        if (corr != null && corr.traceId() != null && !corr.traceId().isBlank()) {
            sb.append(" | traceId=").append(corr.traceId());
        }
        if (corr != null && corr.turnId() != null && !corr.turnId().isBlank()) {
            sb.append(" | turnId=").append(corr.turnId());
        }
        sb.append('\n');

        // 3. 输入区（智能拆包 JSON-RPC，零截断还原真实命令与参数）
        appendFormattedInput(sb, method, fullInput);

        // 4. 输出区（智能拆包 MCP 工具结果/列表/资源/错误，零截断还原多行终端输出）
        appendFormattedOutput(sb, method, fullOutput);

        // 5. 异常堆栈区
        if (error != null) {
            sb.append(INDENT_SECTION).append("✖ EXCEPTION:\n");
            StringWriter sw = new StringWriter();
            error.printStackTrace(new PrintWriter(sw));
            appendIndentedLines(sb, sw.toString(), INDENT_BODY);
        }

        return sb.toString();
    }

    private static void appendFormattedInput(StringBuilder sb, String method, String fullInput) {
        if (fullInput == null || fullInput.isEmpty()) {
            sb.append(INDENT_SECTION).append("▸ INPUT: <empty>\n");
            return;
        }
        JsonObject root = tryParseJsonObject(fullInput);
        if (root == null) {
            sb.append(INDENT_SECTION).append("▸ RAW INPUT:\n");
            appendIndentedLines(sb, fullInput, INDENT_BODY);
            return;
        }

        boolean isJsonRpc = root.has("jsonrpc") && root.has("method");
        if (!isJsonRpc) {
            sb.append(INDENT_SECTION).append("▸ INPUT:\n");
            appendIndentedLines(sb, PRETTY_GSON.toJson(root), INDENT_BODY);
            return;
        }

        JsonObject params = (root.has("params") && root.get("params").isJsonObject())
                ? root.getAsJsonObject("params")
                : null;

        switch (method) {
            case "tools/call" -> appendToolsCallInput(sb, params);
            case "resources/read" -> {
                String uri = params != null ? getStringOrDash(params, "uri") : "-";
                sb.append(INDENT_SECTION).append("▸ RESOURCE: uri=").append(uri).append('\n');
            }
            case "prompts/get" -> {
                String name = params != null ? getStringOrDash(params, "name") : "-";
                sb.append(INDENT_SECTION).append("▸ PROMPT: name=").append(name).append('\n');
                if (params != null && params.has("arguments") && params.get("arguments").isJsonObject()
                        && !params.getAsJsonObject("arguments").isEmpty()) {
                    appendArgumentsObject(sb, params.getAsJsonObject("arguments"));
                }
            }
            case "initialize" -> appendInitializeInput(sb, params);
            case "tools/list", "resources/list", "resources/templates/list", "prompts/list" -> {
                if (params != null && !params.isEmpty()) {
                    sb.append(INDENT_SECTION).append("▸ PARAMS:\n");
                    appendIndentedLines(sb, PRETTY_GSON.toJson(params), INDENT_BODY);
                }
            }
            default -> {
                if (params != null && !params.isEmpty()) {
                    sb.append(INDENT_SECTION).append("▸ PARAMS:\n");
                    appendIndentedLines(sb, PRETTY_GSON.toJson(params), INDENT_BODY);
                } else {
                    sb.append(INDENT_SECTION).append("▸ PARAMS: {}\n");
                }
            }
        }
    }

    private static void appendToolsCallInput(StringBuilder sb, JsonObject params) {
        if (params == null || !params.has("arguments") || !params.get("arguments").isJsonObject()) {
            sb.append(INDENT_SECTION).append("▸ ARGS: (none)\n");
            return;
        }
        JsonObject args = params.getAsJsonObject("arguments");
        if (args.isEmpty()) {
            sb.append(INDENT_SECTION).append("▸ ARGS: (none)\n");
            return;
        }
        appendArgumentsObject(sb, args);
    }

    private static void appendArgumentsObject(StringBuilder sb, JsonObject args) {
        String commandVal = null;
        if (args.has("command") && args.get("command").isJsonPrimitive()
                && args.getAsJsonPrimitive("command").isString()) {
            commandVal = args.get("command").getAsString();
        }

        // 收集剩余标量/结构体参数以及需要多行展开的大文本内容字段
        JsonObject scalarAndOtherArgs = new JsonObject();
        List<Map.Entry<String, String>> multilineBlocks = new ArrayList<>();

        for (Map.Entry<String, JsonElement> entry : args.entrySet()) {
            String key = entry.getKey();
            JsonElement val = entry.getValue();
            if ("command".equals(key) && commandVal != null) {
                continue;
            }
            if (val != null && val.isJsonPrimitive() && val.getAsJsonPrimitive().isString()) {
                String str = val.getAsString();
                if (MULTILINE_CONTENT_ARG_KEYS.contains(key.toLowerCase(Locale.ROOT))
                        && (str.contains("\n") || str.length() > 120)) {
                    multilineBlocks.add(Map.entry(key, str));
                    continue;
                }
            }
            scalarAndOtherArgs.add(key, val);
        }

        if (commandVal != null) {
            sb.append(INDENT_SECTION).append("▸ COMMAND:\n");
            appendIndentedLines(sb, commandVal, INDENT_BODY);
        }

        if (!scalarAndOtherArgs.isEmpty()) {
            String inline = tryFormatCompactArgs(scalarAndOtherArgs);
            if (inline != null) {
                sb.append(INDENT_SECTION).append("▸ ARGS: ").append(inline).append('\n');
            } else {
                sb.append(INDENT_SECTION).append("▸ ARGS:\n");
                appendIndentedLines(sb, PRETTY_GSON.toJson(scalarAndOtherArgs), INDENT_BODY);
            }
        }

        for (Map.Entry<String, String> block : multilineBlocks) {
            String text = block.getValue();
            sb.append(INDENT_SECTION).append("▸ ")
                    .append(block.getKey().toUpperCase(Locale.ROOT))
                    .append(' ').append(describeTextStats(text)).append(":\n");
            appendIndentedLines(sb, text, INDENT_BODY);
        }
    }

    private static String tryFormatCompactArgs(JsonObject obj) {
        StringBuilder sb = new StringBuilder();
        int count = 0;
        for (Map.Entry<String, JsonElement> entry : obj.entrySet()) {
            JsonElement val = entry.getValue();
            if (val == null || (!val.isJsonPrimitive() && !val.isJsonNull())) {
                return null;
            }
            String formattedVal;
            if (val.isJsonNull()) {
                formattedVal = "null";
            } else {
                JsonPrimitive prim = val.getAsJsonPrimitive();
                if (prim.isString()) {
                    String s = prim.getAsString();
                    if (s.contains("\n") || s.contains("\r") || s.length() > 80) {
                        return null;
                    }
                    formattedVal = "\"" + s + "\"";
                } else {
                    formattedVal = prim.getAsString();
                }
            }
            if (count > 0) {
                sb.append(", ");
            }
            sb.append(entry.getKey()).append('=').append(formattedVal);
            count++;
            if (sb.length() > 140) {
                return null;
            }
        }
        return sb.toString();
    }

    private static void appendInitializeInput(StringBuilder sb, JsonObject params) {
        if (params == null || params.isEmpty()) {
            return;
        }
        List<String> parts = new ArrayList<>();
        if (params.has("protocolVersion") && params.get("protocolVersion").isJsonPrimitive()) {
            parts.add("protocol=" + params.get("protocolVersion").getAsString());
        }
        if (params.has("clientInfo") && params.get("clientInfo").isJsonObject()) {
            JsonObject ci = params.getAsJsonObject("clientInfo");
            String name = getStringOrDash(ci, "name");
            String ver = ci.has("version") && !ci.get("version").isJsonNull() ? ci.get("version").getAsString() : "";
            parts.add("clientInfo=" + name + (ver.isBlank() ? "" : " " + ver));
        }
        if (!parts.isEmpty()) {
            sb.append(INDENT_SECTION).append("▸ CLIENT: ").append(String.join(" | ", parts)).append('\n');
        }
    }

    private static void appendFormattedOutput(StringBuilder sb, String method, String fullOutput) {
        if (fullOutput == null || fullOutput.isEmpty()) {
            sb.append(INDENT_SECTION).append("◂ OUTPUT: <no-response>\n");
            return;
        }
        JsonObject root = tryParseJsonObject(fullOutput);
        if (root == null) {
            sb.append(INDENT_SECTION).append("◂ OUTPUT:\n");
            appendIndentedLines(sb, fullOutput, INDENT_BODY);
            return;
        }

        // JSON-RPC Error 报文
        if (root.has("error") && root.get("error").isJsonObject()) {
            JsonObject err = root.getAsJsonObject("error");
            String code = err.has("code") && !err.get("code").isJsonNull() ? err.get("code").getAsString() : "?";
            String msg = err.has("message") && !err.get("message").isJsonNull() ? err.get("message").getAsString() : "";
            sb.append(INDENT_SECTION).append("✖ RPC ERROR (code=").append(code).append("): ").append(msg).append('\n');
            if (err.has("data") && !err.get("data").isJsonNull()) {
                appendIndentedLines(sb, PRETTY_GSON.toJson(err.get("data")), INDENT_BODY);
            }
            return;
        }

        // 标准 JSON-RPC Result 报文
        if (root.has("jsonrpc") && root.has("result") && root.get("result").isJsonObject()) {
            JsonObject result = root.getAsJsonObject("result");
            switch (method) {
                case "tools/call" -> {
                    if (appendToolCallResult(sb, result)) {
                        return;
                    }
                }
                case "tools/list" -> {
                    if (appendNamedArraySummary(sb, "TOOLS", result, "tools", "name")) {
                        return;
                    }
                }
                case "resources/list" -> {
                    if (appendNamedArraySummary(sb, "RESOURCES", result, "resources", "uri")) {
                        return;
                    }
                }
                case "resources/templates/list" -> {
                    if (appendNamedArraySummary(sb, "TEMPLATES", result, "resourceTemplates", "uriTemplate")) {
                        return;
                    }
                }
                case "prompts/list" -> {
                    if (appendNamedArraySummary(sb, "PROMPTS", result, "prompts", "name")) {
                        return;
                    }
                }
                case "resources/read" -> {
                    if (appendResourcesReadResult(sb, result)) {
                        return;
                    }
                }
                case "prompts/get" -> {
                    if (appendPromptsGetResult(sb, result)) {
                        return;
                    }
                }
                case "initialize" -> {
                    if (appendInitializeOutput(sb, result)) {
                        return;
                    }
                }
                default -> {
                    // 交由下方通用 JSON 美化输出
                }
            }
            sb.append(INDENT_SECTION).append("◂ RESULT:\n");
            appendIndentedLines(sb, PRETTY_GSON.toJson(result), INDENT_BODY);
            return;
        }

        // 任意非 JSON-RPC 的普通 JSON（如单测直接调用 logServerRpc）
        sb.append(INDENT_SECTION).append("◂ OUTPUT:\n");
        appendIndentedLines(sb, PRETTY_GSON.toJson(root), INDENT_BODY);
    }

    private static boolean appendToolCallResult(StringBuilder sb, JsonObject result) {
        if (!result.has("content") || !result.get("content").isJsonArray()) {
            return false;
        }
        boolean isError = result.has("isError") && !result.get("isError").isJsonNull()
                && result.get("isError").getAsBoolean();
        String label = isError ? "✖ TOOL ERROR" : "◂ OUTPUT";
        JsonArray content = result.getAsJsonArray("content");
        if (content.isEmpty()) {
            sb.append(INDENT_SECTION).append(label).append(": (empty)\n");
            return true;
        }

        for (int i = 0; i < content.size(); i++) {
            JsonElement item = content.get(i);
            String partSuffix = content.size() > 1 ? (" #" + (i + 1)) : "";
            if (item != null && item.isJsonObject()) {
                JsonObject obj = item.getAsJsonObject();
                String type = obj.has("type") && !obj.get("type").isJsonNull() ? obj.get("type").getAsString() : "";
                if ("text".equals(type) && obj.has("text") && obj.get("text").isJsonPrimitive()) {
                    String text = obj.get("text").getAsString();
                    if (text.isEmpty()) {
                        sb.append(INDENT_SECTION).append(label).append(partSuffix).append(": (empty)\n");
                    } else {
                        String rendered = maybePrettyFormatJsonText(text);
                        sb.append(INDENT_SECTION).append(label).append(partSuffix)
                                .append(' ').append(describeTextStats(text)).append(":\n");
                        appendIndentedLines(sb, rendered, INDENT_BODY);
                    }
                    continue;
                }
            }
            sb.append(INDENT_SECTION).append(label).append(partSuffix).append(":\n");
            appendIndentedLines(sb, PRETTY_GSON.toJson(item), INDENT_BODY);
        }
        return true;
    }

    private static boolean appendNamedArraySummary(StringBuilder sb,
                                                   String label,
                                                   JsonObject result,
                                                   String arrayField,
                                                   String itemField) {
        if (!result.has(arrayField) || !result.get(arrayField).isJsonArray()) {
            return false;
        }
        JsonArray arr = result.getAsJsonArray(arrayField);
        List<String> names = new ArrayList<>(arr.size());
        for (JsonElement el : arr) {
            if (el != null && el.isJsonObject()) {
                JsonObject obj = el.getAsJsonObject();
                if (obj.has(itemField) && !obj.get(itemField).isJsonNull()) {
                    names.add(obj.get(itemField).getAsString());
                }
            }
        }
        sb.append(INDENT_SECTION).append("◂ ").append(label).append(" (").append(arr.size()).append("):");
        if (names.isEmpty()) {
            sb.append(" (none)\n");
            return true;
        }
        String joined = String.join(", ", names);
        if (joined.length() <= 100) {
            sb.append(' ').append(joined).append('\n');
        } else {
            sb.append('\n');
            StringBuilder line = new StringBuilder();
            for (int i = 0; i < names.size(); i++) {
                String token = names.get(i) + (i < names.size() - 1 ? ", " : "");
                if (line.length() > 0 && line.length() + token.length() > 96) {
                    sb.append(INDENT_BODY).append(line.toString().stripTrailing()).append('\n');
                    line.setLength(0);
                }
                line.append(token);
            }
            if (line.length() > 0) {
                sb.append(INDENT_BODY).append(line.toString().stripTrailing()).append('\n');
            }
        }
        return true;
    }

    private static boolean appendResourcesReadResult(StringBuilder sb, JsonObject result) {
        if (!result.has("contents") || !result.get("contents").isJsonArray()) {
            return false;
        }
        JsonArray contents = result.getAsJsonArray("contents");
        if (contents.isEmpty()) {
            sb.append(INDENT_SECTION).append("◂ CONTENT: (empty)\n");
            return true;
        }
        for (JsonElement el : contents) {
            if (el != null && el.isJsonObject()) {
                JsonObject obj = el.getAsJsonObject();
                String mime = obj.has("mimeType") && !obj.get("mimeType").isJsonNull()
                        ? " [" + obj.get("mimeType").getAsString() + "]"
                        : "";
                if (obj.has("text") && obj.get("text").isJsonPrimitive()) {
                    String text = obj.get("text").getAsString();
                    String rendered = maybePrettyFormatJsonText(text);
                    sb.append(INDENT_SECTION).append("◂ CONTENT").append(mime)
                            .append(' ').append(describeTextStats(text)).append(":\n");
                    appendIndentedLines(sb, rendered, INDENT_BODY);
                    continue;
                }
            }
            sb.append(INDENT_SECTION).append("◂ CONTENT:\n");
            appendIndentedLines(sb, PRETTY_GSON.toJson(el), INDENT_BODY);
        }
        return true;
    }

    private static boolean appendPromptsGetResult(StringBuilder sb, JsonObject result) {
        if (!result.has("messages") || !result.get("messages").isJsonArray()) {
            return false;
        }
        if (result.has("description") && result.get("description").isJsonPrimitive()) {
            sb.append(INDENT_SECTION).append("◂ PROMPT DESC: ")
                    .append(result.get("description").getAsString()).append('\n');
        }
        JsonArray messages = result.getAsJsonArray("messages");
        for (JsonElement el : messages) {
            if (el != null && el.isJsonObject()) {
                JsonObject msg = el.getAsJsonObject();
                String role = getStringOrDash(msg, "role");
                if (msg.has("content") && msg.get("content").isJsonObject()) {
                    JsonObject c = msg.getAsJsonObject("content");
                    if (c.has("text") && c.get("text").isJsonPrimitive()) {
                        String text = c.get("text").getAsString();
                        sb.append(INDENT_SECTION).append("◂ MESSAGE [").append(role).append("] ")
                                .append(describeTextStats(text)).append(":\n");
                        appendIndentedLines(sb, text, INDENT_BODY);
                        continue;
                    }
                }
            }
            sb.append(INDENT_SECTION).append("◂ MESSAGE:\n");
            appendIndentedLines(sb, PRETTY_GSON.toJson(el), INDENT_BODY);
        }
        return true;
    }

    private static boolean appendInitializeOutput(StringBuilder sb, JsonObject result) {
        List<String> parts = new ArrayList<>();
        if (result.has("protocolVersion") && result.get("protocolVersion").isJsonPrimitive()) {
            parts.add("protocol=" + result.get("protocolVersion").getAsString());
        }
        if (result.has("serverInfo") && result.get("serverInfo").isJsonObject()) {
            JsonObject si = result.getAsJsonObject("serverInfo");
            String name = getStringOrDash(si, "name");
            String ver = si.has("version") && !si.get("version").isJsonNull() ? si.get("version").getAsString() : "";
            parts.add("server=" + name + (ver.isBlank() ? "" : " " + ver));
        }
        if (result.has("capabilities") && result.get("capabilities").isJsonObject()) {
            parts.add("capabilities=" + result.getAsJsonObject("capabilities").keySet());
        }
        if (parts.isEmpty()) {
            return false;
        }
        sb.append(INDENT_SECTION).append("◂ SERVER: ").append(String.join(" | ", parts)).append('\n');
        return true;
    }

    /**
     * 若工具返回的文本本身是一整行压缩 JSON（如主机指标或会话列表 JSON），自动展开为易读多行 JSON；
     * 否则原样保留（零信息丢失、零截断）。
     */
    private static String maybePrettyFormatJsonText(String text) {
        if (text == null || text.length() <= 100 || text.indexOf('\n') >= 0) {
            return text;
        }
        String trimmed = text.trim();
        if ((trimmed.startsWith("{") && trimmed.endsWith("}"))
                || (trimmed.startsWith("[") && trimmed.endsWith("]"))) {
            try {
                JsonElement parsed = JsonParser.parseString(trimmed);
                if (parsed.isJsonObject() || parsed.isJsonArray()) {
                    return PRETTY_GSON.toJson(parsed);
                }
            } catch (Exception ignored) {
            }
        }
        return text;
    }

    private static void appendIndentedLines(StringBuilder sb, String text, String indent) {
        if (text == null || text.isEmpty()) {
            sb.append(indent).append("<empty>\n");
            return;
        }
        String normalized = text.replace("\r\n", "\n").replace('\r', '\n');
        String[] lines = normalized.split("\n", -1);
        int limit = lines.length;
        // 去掉末尾单个尾随换行导致的冗余空行
        if (limit > 1 && lines[limit - 1].isEmpty()) {
            limit--;
        }
        for (int i = 0; i < limit; i++) {
            sb.append(indent).append(lines[i]).append('\n');
        }
    }

    private static String describeTextStats(String text) {
        if (text == null || text.isEmpty()) {
            return "(0 lines, 0 B)";
        }
        String normalized = text.replace("\r\n", "\n").replace('\r', '\n');
        int lines = 1;
        int end = normalized.endsWith("\n") ? normalized.length() - 1 : normalized.length();
        for (int i = 0; i < end; i++) {
            if (normalized.charAt(i) == '\n') {
                lines++;
            }
        }
        int bytes = text.getBytes(StandardCharsets.UTF_8).length;
        return "(" + lines + (lines == 1 ? " line, " : " lines, ") + formatByteSize(bytes) + ")";
    }

    private static String formatByteSize(long bytes) {
        if (bytes < 1024) {
            return bytes + " B";
        }
        if (bytes < 1024L * 1024L) {
            return String.format(Locale.ROOT, "%.1f KB", bytes / 1024.0);
        }
        return String.format(Locale.ROOT, "%.2f MB", bytes / (1024.0 * 1024.0));
    }

    private static String sanitizeInline(String text) {
        if (text == null || text.isBlank()) {
            return "";
        }
        return sanitizeRequestPath(text.replace("\r\n", " ").replace('\n', ' ').replace('\r', ' ').trim());
    }

    private static String summarizeCompactOutput(String fullOutput) {
        if (fullOutput == null || fullOutput.isBlank()) {
            return "";
        }
        JsonObject obj = tryParseJsonObject(fullOutput);
        if (obj != null && obj.has("error") && obj.get("error").isJsonObject()) {
            JsonObject err = obj.getAsJsonObject("error");
            String msg = err.has("message") && !err.get("message").isJsonNull() ? err.get("message").getAsString() : "";
            String code = err.has("code") && !err.get("code").isJsonNull() ? err.get("code").getAsString() : "";
            return "error(" + code + "): " + msg;
        }
        return sanitizeInline(fullOutput);
    }

    private static JsonObject tryParseJsonObject(String raw) {
        if (raw == null || raw.isBlank()) {
            return null;
        }
        String trimmed = raw.trim();
        if (!trimmed.startsWith("{") || !trimmed.endsWith("}")) {
            return null;
        }
        try {
            JsonElement el = JsonParser.parseString(trimmed);
            return el.isJsonObject() ? el.getAsJsonObject() : null;
        } catch (Exception ignored) {
            return null;
        }
    }

    /**
     * 从 JSON-RPC 请求对象中提取核心元数据目标名称（工具名 / 资源 URI / 提示词名）。
     */
    public static String extractTarget(String method, JsonObject params) {
        if (method == null || params == null) {
            return "-";
        }
        return switch (method) {
            case "tools/call", "prompts/get" -> getStringOrDash(params, "name");
            case "resources/read" -> getStringOrDash(params, "uri");
            default -> "-";
        };
    }

    /**
     * 根据 JSON-RPC 响应对象判定执行状态（OK / TOOL_ERROR / ERROR）。
     */
    public static String resolveResponseStatus(JsonObject responseObj) {
        if (responseObj == null) {
            return "NOTIFICATION";
        }
        if (responseObj.has("error") && !responseObj.get("error").isJsonNull()) {
            return "ERROR";
        }
        if (responseObj.has("result") && responseObj.get("result").isJsonObject()) {
            JsonObject result = responseObj.getAsJsonObject("result");
            if (result.has("isError") && !result.get("isError").isJsonNull()
                    && result.get("isError").getAsBoolean()) {
                return "TOOL_ERROR";
            }
        }
        return "OK";
    }

    public static String stringifyId(JsonElement id) {
        if (id == null || id.isJsonNull()) {
            return "-";
        }
        return id.isJsonPrimitive() ? id.getAsString() : id.toString();
    }

    /**
     * 对 HTTP 查询参数及认证头中的敏感 token 字段脱敏，防止鉴权凭证落入明文日志。
     */
    public static String sanitizeRequestPath(String rawPathAndQuery) {
        if (rawPathAndQuery == null || rawPathAndQuery.isBlank()) {
            return "/";
        }
        String sanitized = rawPathAndQuery.replaceAll("(?i)((?:access_)?token=|api_key=)[^&\\s]+", "$1***");
        return sanitized.replaceAll("(?i)(Bearer\\s+)[A-Za-z0-9._~+/=-]{6,}", "$1***");
    }

    private static String getStringOrDash(JsonObject obj, String key) {
        if (obj.has(key) && !obj.get(key).isJsonNull()) {
            String val = obj.get(key).getAsString();
            if (!val.isBlank()) {
                return val;
            }
        }
        return "-";
    }

    private static String safeText(String value, String fallback) {
        return (value != null && !value.isBlank()) ? value.trim() : fallback;
    }

    /**
     * 确保目录存在并返回 File 句柄，便于外部展示或打开日志目录。
     */
    public File ensureLogDirectoryExists() {
        Path dir = getLogDirectory();
        try {
            if (!Files.exists(dir)) {
                Files.createDirectories(dir);
            }
        } catch (IOException e) {
            log.warn("创建 MCP 日志目录失败 [{}]: {}", dir, e.getMessage());
        }
        return dir.toFile();
    }
}
