package com.jgl.bovinishell.mcp.logging;

import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.inject.Inject;
import com.google.inject.Singleton;
import com.jgl.bovinishell.config.AppConstants;
import com.jgl.bovinishell.config.LogDirPropertyDefiner;
import com.jgl.bovinishell.mcp.security.McpAuditRecord;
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
import java.util.UUID;
import java.util.concurrent.locks.ReentrantLock;

/**
 * MCP 全量操作审计文件日志引擎 ({@code McpOperationFileLogger})。
 * <p>
 * 负责将所有 MCP 协议与传输层操作（含完整输入报文、完整输出报文、耗时、状态、目标与错误堆栈，不做任何截断）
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
    private static final String ENTRY_SEPARATOR = "================================================================================";

    /**
     * 单次 MCP 调用链路的线程上下文关联标识，确保 {@code mcp.json} 审计卡片与
     * {@code mcp-yyyy-MM-dd.log} 全量输入输出日志块实现 1:1 精确双向锚定。
     */
    public record CorrelationContext(
            String traceId,
            LocalDate logDate,
            Path logFile,
            McpOperationFileLogger owner
    ) {
    }

    /**
     * 在日志文件中定位到目标 MCP 操作记录的精确行号与字符偏移区间。
     */
    public record LogEntryLocation(
            int oneBasedLine,
            int startOffset,
            int endOffset,
            String searchMarker
    ) {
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

    /**
     * 获取进程级默认实例（供非 Guice 构造的兼容路径或客户端连接器使用）。
     */
    public static McpOperationFileLogger getDefaultInstance() {
        McpOperationFileLogger inst = defaultInstance;
        if (inst == null) {
            synchronized (McpOperationFileLogger.class) {
                inst = defaultInstance;
                if (inst == null) {
                    inst = new McpOperationFileLogger();
                    defaultInstance = inst;
                }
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
     * 在完整按天日志文本中精准定位某条审计记录对应的日志块起始行（支持 traceId 精确匹配与多级降级匹配）。
     */
    public static LogEntryLocation locateAuditEntry(String logContent, McpAuditRecord record) {
        if (logContent == null || logContent.isEmpty() || record == null) {
            return null;
        }
        // 预先切分每行及对应的起止字符偏移（严格按 \n 计数，与 JTextArea 行号一一对应）
        String normalized = logContent.replace("\r\n", "\n");
        String[] lines = normalized.split("\n", -1);
        int[] lineStarts = new int[lines.length];
        int offset = 0;
        for (int i = 0; i < lines.length; i++) {
            lineStarts[i] = offset;
            offset += lines[i].length() + 1;
        }

        // 1. 最高优先级：traceId 精确 1:1 定位
        if (record.traceId() != null && !record.traceId().isBlank()) {
            String marker = "traceId=" + record.traceId().trim();
            for (int i = 0; i < lines.length; i++) {
                if (lines[i].contains(marker)) {
                    return new LogEntryLocation(i + 1, lineStarts[i], lineStarts[i] + lines[i].length(), marker);
                }
            }
        }

        String toolMarker = (record.toolName() != null && !record.toolName().isBlank())
                ? "target=" + record.toolName().trim()
                : null;
        String ts = record.timestamp() != null ? record.timestamp().trim() : null;

        // 2. 次优先级：精确时间秒（或 ±2 秒窗口） + target=<toolName>
        if (toolMarker != null && ts != null && !ts.isBlank()) {
            int exactIdx = findLineContainingBoth(lines, ts, toolMarker);
            if (exactIdx >= 0) {
                return new LogEntryLocation(exactIdx + 1, lineStarts[exactIdx],
                        lineStarts[exactIdx] + lines[exactIdx].length(), lines[exactIdx]);
            }
            try {
                LocalTime parsedTime = LocalTime.parse(ts, TIME_ONLY_FMT);
                for (int delta : new int[]{1, -1, 2, -2}) {
                    String candidateTs = parsedTime.plusSeconds(delta).format(TIME_ONLY_FMT);
                    int nearIdx = findLineContainingBoth(lines, candidateTs, toolMarker);
                    if (nearIdx >= 0) {
                        return new LogEntryLocation(nearIdx + 1, lineStarts[nearIdx],
                                lineStarts[nearIdx] + lines[nearIdx].length(), lines[nearIdx]);
                    }
                }
            } catch (Exception ignored) {
                // 非标准 HH:mm:ss 格式时跳过窗口匹配
            }
        }

        // 3. 三级降级：target=<toolName>（若 summary 非空，优先匹配后续报文含 summary 特征片段的块）
        if (toolMarker != null) {
            String snippet = extractSummarySnippet(record.summary());
            int fallbackToolLine = -1;
            for (int i = lines.length - 1; i >= 0; i--) {
                if (lines[i].contains(toolMarker)) {
                    if (fallbackToolLine < 0) {
                        fallbackToolLine = i;
                    }
                    if (snippet != null) {
                        int scanEnd = Math.min(lines.length, i + 12);
                        for (int j = i + 1; j < scanEnd; j++) {
                            if (lines[j].startsWith(ENTRY_SEPARATOR)) {
                                break;
                            }
                            if (lines[j].contains(snippet)) {
                                return new LogEntryLocation(i + 1, lineStarts[i],
                                        lineStarts[i] + lines[i].length(), lines[i]);
                            }
                        }
                    }
                }
            }
            if (fallbackToolLine >= 0) {
                return new LogEntryLocation(fallbackToolLine + 1, lineStarts[fallbackToolLine],
                        lineStarts[fallbackToolLine] + lines[fallbackToolLine].length(), lines[fallbackToolLine]);
            }
        }

        // 4. 末级降级：仅匹配时间戳
        if (ts != null && !ts.isBlank()) {
            for (int i = lines.length - 1; i >= 0; i--) {
                if (lines[i].contains(ts)) {
                    return new LogEntryLocation(i + 1, lineStarts[i],
                            lineStarts[i] + lines[i].length(), lines[i]);
                }
            }
        }
        return null;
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

        StringBuilder sb = new StringBuilder(512);
        sb.append(ENTRY_SEPARATOR).append('\n');
        sb.append('[').append(now.format(TS_FMT)).append("] ")
                .append('[').append(safeText(category, "MCP")).append("] ")
                .append('[').append(safeText(status, "OK")).append("] ")
                .append('[').append(Math.max(0L, durationMs)).append("ms] ")
                .append("client=").append(safeText(clientId, "unknown"))
                .append(" method=").append(safeText(method, "-"))
                .append(" target=").append(safeText(target, "-"))
                .append(" rpcId=").append(safeText(rpcId, "-"));
        if (useCorrelation && corr.traceId() != null && !corr.traceId().isBlank()) {
            sb.append(" traceId=").append(corr.traceId());
        }
        sb.append('\n');

        sb.append("INPUT:\n");
        sb.append(fullInput != null ? fullInput : "<empty>").append('\n');

        sb.append("OUTPUT:\n");
        sb.append(fullOutput != null ? fullOutput : "<no-response>").append('\n');

        if (error != null) {
            sb.append("ERROR:\n");
            StringWriter sw = new StringWriter();
            error.printStackTrace(new PrintWriter(sw));
            sb.append(sw).append('\n');
        }

        writeLock.lock();
        try {
            Path dir = targetFile.getParent();
            if (dir != null && !Files.exists(dir)) {
                Files.createDirectories(dir);
            }
            Files.writeString(
                    targetFile,
                    sb.toString(),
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
     * 对 HTTP 查询参数中的敏感 token 字段脱敏，防止鉴权凭证落入明文日志。
     */
    public static String sanitizeRequestPath(String rawPathAndQuery) {
        if (rawPathAndQuery == null || rawPathAndQuery.isBlank()) {
            return "/";
        }
        return rawPathAndQuery.replaceAll("(?i)(token=)[^&\\s]+", "$1***");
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
