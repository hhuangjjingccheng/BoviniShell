package com.jgl.bovinishell.mcp.security;

import com.google.inject.Inject;
import com.google.inject.Singleton;
import com.jgl.bovinishell.config.AppConfig;
import com.jgl.bovinishell.config.AppConstants;
import com.jgl.bovinishell.config.I18nKeys;
import com.jgl.bovinishell.config.SessionConfig;
import com.jgl.bovinishell.core.AppContext;
import com.jgl.bovinishell.core.EventBusManager;
import com.jgl.bovinishell.core.event.McpAuditEvent;
import com.jgl.bovinishell.core.event.SendCommandEvent;
import com.jgl.bovinishell.mcp.logging.McpOperationFileLogger;
import com.jgl.bovinishell.pipeline.CommandExecutionContext;
import com.jgl.bovinishell.pipeline.CommandPipeline;
import com.jgl.bovinishell.repository.ConfigRepository;
import com.jgl.bovinishell.repository.McpAuditRepository;
import com.jgl.bovinishell.utils.I18nUtils;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import javax.swing.JOptionPane;
import javax.swing.SwingUtilities;
import java.awt.GraphicsEnvironment;
import java.nio.file.Path;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Deque;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.concurrent.ConcurrentLinkedDeque;
import java.util.concurrent.atomic.AtomicReference;
import java.util.concurrent.locks.ReentrantLock;
import java.util.regex.Pattern;

/**
 * MCP 统一安全护栏与审计网关。
 * <p>
 * 串联底层 {@link CommandPipeline} 责任链（变量插值、高危命令拦截、历史审计）与
 * {@link CommandRiskClassifier} 风险分类器，提供只读放行、写操作人工确认、高危阻断及实时审计日志记录能力。
 */
@Singleton
public class McpSecurityGateway {
    private static final Logger log = LoggerFactory.getLogger(McpSecurityGateway.class);
    private static final DateTimeFormatter TIME_FMT = DateTimeFormatter.ofPattern("HH:mm:ss");
    private static final Pattern PROD_PATTERN = Pattern.compile(
            "(?i)\\b(prod|production|prd|online)\\b|生产|线上|核心"
    );

    /**
     * 人工审批回调接口（支持在 UI 模式弹窗确认或在单测环境中注入可编程断言策略）。
     */
    @FunctionalInterface
    public interface ApprovalCallback {
        /**
         * 请求人工审批非只读操作。
         *
         * @param sessionLabel 目标会话显示名称
         * @param toolName     调用的 MCP 工具名
         * @param actionDetail 待执行的命令或文件路径描述
         * @return 用户的审批决策结果
         */
        McpApprovalDecision requestApproval(String sessionLabel, String toolName, String actionDetail);
    }

    /**
     * 网关校验综合结果。
     *
     * @param decision         最终放行决策（ALLOW / DRAFT_ONLY / REJECT）
     * @param processedCommand 经过责任链插值处理后的命令文本
     * @param rejectReason     若被拦截时的原因描述
     */
    public record GatewayCheckResult(
            McpApprovalDecision decision,
            String processedCommand,
            String rejectReason
    ) {
    }

    private final CommandPipeline commandPipeline;
    private final ConfigRepository configRepository;
    private final McpAuditRepository auditRepository;
    private final McpOperationFileLogger operationLogger;
    private final Deque<McpAuditRecord> auditHistory = new ConcurrentLinkedDeque<>();
    private final ReentrantLock auditLock = new ReentrantLock();
    private volatile ApprovalCallback customApprovalCallback;
    private volatile long turnWindowMs = AppConstants.MCP_AUDIT_TURN_WINDOW_MS;
    private volatile boolean turnSealed = false;
    private static final Set<String> GENERIC_TARGETS = Set.of(
            "workspace", "local", "activeterminal", "local-git", "unknown", ""
    );

    /**
     * 通过 Guice 注入命令执行责任链管道、配置仓储、审计持久化仓储与按天日志引擎构造安全网关。
     *
     * @param commandPipeline  命令执行责任链管道
     * @param configRepository 配置仓储
     * @param auditRepository  MCP 审计记录持久化仓储 (mcp.json)
     * @param operationLogger  MCP 按天全量日志引擎
     */
    @Inject
    public McpSecurityGateway(CommandPipeline commandPipeline,
                              ConfigRepository configRepository,
                              McpAuditRepository auditRepository,
                              McpOperationFileLogger operationLogger) {
        this.commandPipeline = commandPipeline;
        this.configRepository = configRepository;
        this.auditRepository = auditRepository;
        this.operationLogger = operationLogger != null ? operationLogger : McpOperationFileLogger.getDefaultInstance();
        hydratePersistedHistory();
    }

    public McpSecurityGateway(CommandPipeline commandPipeline, ConfigRepository configRepository) {
        this(commandPipeline, configRepository, null, McpOperationFileLogger.getDefaultInstance());
    }

    public McpSecurityGateway(CommandPipeline commandPipeline) {
        this(commandPipeline, null, null, McpOperationFileLogger.getDefaultInstance());
    }

    private void hydratePersistedHistory() {
        if (auditRepository == null) {
            return;
        }
        try {
            List<McpAuditRecord> persisted = auditRepository.findAll();
            if (persisted != null && !persisted.isEmpty()) {
                for (McpAuditRecord item : persisted) {
                    if (item != null && auditHistory.size() < AppConstants.MCP_AUDIT_LOG_MAX_SIZE) {
                        auditHistory.addLast(item);
                    }
                }
            }
        } catch (Exception e) {
            log.warn("加载持久化 MCP 调用记录 (mcp.json) 失败: {}", e.getMessage());
        }
    }

    private AppConfig loadConfig() {
        if (configRepository != null) {
            return configRepository.loadConfig();
        }
        try {
            ConfigRepository repo = AppContext.getService(ConfigRepository.class);
            if (repo != null) {
                return repo.loadConfig();
            }
        } catch (Throwable t) {
            log.trace("读取 ConfigRepository 异常: {}", t.getMessage());
        }
        return new AppConfig();
    }

    /**
     * 设置自定义审批回调处理器（主要用于无头环境或单元测试）。
     *
     * @param callback 自定义审批回调
     */
    public void setCustomApprovalCallback(ApprovalCallback callback) {
        this.customApprovalCallback = callback;
    }

    /**
     * 对即将执行的 Shell 命令进行完整责任链过滤与三级安全策略校验。
     *
     * @param toolName      调用的 MCP 工具名
     * @param rawCommand    原始命令文本
     * @param sessionConfig 目标会话配置
     * @return 网关校验结果
     */
    public GatewayCheckResult evaluateCommand(String toolName, String rawCommand, SessionConfig sessionConfig) {
        String sessionLabel = resolveSessionLabel(sessionConfig);
        if (rawCommand == null || rawCommand.isBlank()) {
            return new GatewayCheckResult(McpApprovalDecision.REJECT, "", "Empty command is not allowed.");
        }

        // 1. 送入现有 CommandPipeline 责任链（执行变量插值、DangerousCommandFilter 高危识别与历史审计）
        CommandExecutionContext ctx = commandPipeline.execute(
                rawCommand, SendCommandEvent.Target.CURRENT_SESSION, sessionConfig);
        if (ctx.isCancelled()) {
            String reason = "Cancelled by pipeline: " + ctx.getCancelReason();
            recordAudit(toolName, sessionLabel, rawCommand, "BLOCKED", 0L);
            return new GatewayCheckResult(McpApprovalDecision.REJECT, ctx.getProcessedCommand(), reason);
        }
        if (ctx.isDangerous()) {
            String reason = "Blocked destructive command [" + ctx.getDangerReason() + "]: " + ctx.getProcessedCommand();
            log.warn("[MCP Security] {}", reason);
            recordAudit(toolName, sessionLabel, ctx.getProcessedCommand(), "BLOCKED", 0L);
            return new GatewayCheckResult(McpApprovalDecision.REJECT, ctx.getProcessedCommand(), reason);
        }

        String processed = ctx.getProcessedCommand();

        // 2. 静态评估命令风险等级（只读 vs 状态变更）
        CommandRiskClassifier.RiskLevel riskLevel = CommandRiskClassifier.classify(processed);
        if (riskLevel == CommandRiskClassifier.RiskLevel.READ_ONLY) {
            return new GatewayCheckResult(McpApprovalDecision.ALLOW, processed, null);
        }

        // 3. 生产环境隔离保护：生产环境严禁无感自动放行状态变更命令（AUTO_APPROVE 强制降级为 GUARDED）
        boolean isProd = isProductionEnvironment(sessionConfig);
        McpSecurityPolicy policy = loadCurrentPolicy();
        if (isProd && policy == McpSecurityPolicy.AUTO_APPROVE) {
            log.warn("[MCP Security] Target session [{}] is in PRODUCTION environment. Downgrading policy from AUTO_APPROVE to GUARDED.", sessionLabel);
            policy = McpSecurityPolicy.GUARDED;
        }

        if (policy == McpSecurityPolicy.READ_ONLY) {
            String reason = "Blocked by MCP READ_ONLY policy: mutating command is not permitted (" + processed + ")";
            recordAudit(toolName, sessionLabel, (isProd ? "[PROD] " : "") + processed, "BLOCKED", 0L);
            return new GatewayCheckResult(McpApprovalDecision.REJECT, processed, reason);
        }
        if (policy == McpSecurityPolicy.AUTO_APPROVE) {
            return new GatewayCheckResult(McpApprovalDecision.ALLOW, processed, null);
        }

        // 4. GUARDED 模式下触发人工审批（生产环境带上明确警示标识）
        String promptLabel = isProd ? "【生产环境】" + sessionLabel : sessionLabel;
        McpApprovalDecision decision = promptUserApproval(promptLabel, toolName, processed);
        if (decision == McpApprovalDecision.REJECT) {
            String reason = "Rejected by user in GUARDED mode" + (isProd ? " (Production Guard)" : "") + ": " + processed;
            recordAudit(toolName, sessionLabel, (isProd ? "[PROD] " : "") + processed, "BLOCKED", 0L);
            return new GatewayCheckResult(McpApprovalDecision.REJECT, processed, reason);
        }
        return new GatewayCheckResult(decision, processed, null);
    }

    /**
     * 判定目标会话是否属于生产或高敏感环境。
     * <p>
     * 自动从 4 个维度识别生产环境：
     * 1. 会话显式环境标识 (environment 字段含 prod/production/prd/online/生产/线上)
     * 2. 会话标签列表 (tags 集合中包含 prod/production/生产/线上 等)
     * 3. 会话所属分组/项目目录名称 (folderName 包含 生产环境/Production/prod 等)
     * 4. 会话名称 (name 明确标记为 生产/线上/[PROD]/PRD 等)
     *
     * @param session 会话配置实体
     * @return 若判定为生产环境返回 true，否则返回 false
     */
    public boolean isProductionEnvironment(SessionConfig session) {
        if (session == null) {
            return false;
        }
        if (session.getEnvironment() != null && !session.getEnvironment().isBlank()) {
            if (PROD_PATTERN.matcher(session.getEnvironment()).find()) {
                return true;
            }
        }
        if (session.getTags() != null) {
            for (String tag : session.getTags()) {
                if (tag != null && PROD_PATTERN.matcher(tag).find()) {
                    return true;
                }
            }
        }
        if (session.getFolderName() != null && !session.getFolderName().isBlank()) {
            if (PROD_PATTERN.matcher(session.getFolderName()).find()) {
                return true;
            }
        }
        if (session.getName() != null && !session.getName().isBlank()) {
            if (PROD_PATTERN.matcher(session.getName()).find()) {
                return true;
            }
        }
        return false;
    }

    /**
     * 对 SFTP 写文件、新建目录等修改类操作执行安全策略校验。
     *
     * @param toolName      调用的 MCP 工具名
     * @param actionSummary 操作描述（如 WRITE /etc/nginx/nginx.conf）
     * @param sessionConfig 目标会话配置
     * @return 网关校验结果
     */
    public GatewayCheckResult evaluateMutatingFileAction(String toolName, String actionSummary, SessionConfig sessionConfig) {
        String sessionLabel = resolveSessionLabel(sessionConfig);
        boolean isProd = isProductionEnvironment(sessionConfig);
        McpSecurityPolicy policy = loadCurrentPolicy();
        if (isProd && policy == McpSecurityPolicy.AUTO_APPROVE) {
            log.warn("[MCP Security] Target session [{}] is in PRODUCTION environment. Downgrading file mutation policy from AUTO_APPROVE to GUARDED.", sessionLabel);
            policy = McpSecurityPolicy.GUARDED;
        }

        if (policy == McpSecurityPolicy.READ_ONLY) {
            String reason = "Blocked by MCP READ_ONLY policy: file modification is not permitted (" + actionSummary + ")";
            recordAudit(toolName, sessionLabel, (isProd ? "[PROD] " : "") + actionSummary, "BLOCKED", 0L);
            return new GatewayCheckResult(McpApprovalDecision.REJECT, actionSummary, reason);
        }
        if (policy == McpSecurityPolicy.AUTO_APPROVE) {
            return new GatewayCheckResult(McpApprovalDecision.ALLOW, actionSummary, null);
        }

        String promptLabel = isProd ? "【生产环境】" + sessionLabel : sessionLabel;
        McpApprovalDecision decision = promptUserApproval(promptLabel, toolName, actionSummary);
        if (decision != McpApprovalDecision.ALLOW) {
            String reason = "File modification rejected by user" + (isProd ? " (Production Guard)" : "") + ": " + actionSummary;
            recordAudit(toolName, sessionLabel, (isProd ? "[PROD] " : "") + actionSummary, "BLOCKED", 0L);
            return new GatewayCheckResult(McpApprovalDecision.REJECT, actionSummary, reason);
        }
        return new GatewayCheckResult(McpApprovalDecision.ALLOW, actionSummary, null);
    }

    /**
     * 设置单次提问聚合时间窗口上限（毫秒，主要用于单元测试精确控制边界）。
     */
    public void setTurnWindowMs(long turnWindowMs) {
        this.turnWindowMs = Math.max(0L, turnWindowMs);
    }

    /**
     * 显式封存当前提问轮次（如客户端发送 {@code DELETE /mcp} 结束会话时），
     * 后续新的 MCP 工具调用将立即开启一条全新审计记录。
     */
    public void sealCurrentTurn() {
        auditLock.lock();
        try {
            this.turnSealed = true;
        } finally {
            auditLock.unlock();
        }
    }

    /**
     * 记录一条 MCP 工具调用审计日志并按“单次提问聚合”策略合并/持久化，同时通知 UI 刷新。
     * <p>
     * 在 {@link #turnWindowMs} 窗口内同一天连续触发的多步 MCP 工具调用自动聚合为 1 条问答级记录，
     * 所有子步骤明细及对应 {@code traceId} 完整保存在 {@link McpAuditRecord#steps()} 中。
     *
     * @param toolName      工具名称
     * @param sessionTarget 目标会话标识
     * @param summary       操作摘要
     * @param status        状态标识
     * @param durationMs    耗时毫秒数
     */
    public void recordAudit(String toolName, String sessionTarget, String summary, String status, long durationMs) {
        LocalDateTime nowDt = operationLogger.currentDateTime();
        String now = nowDt.format(TIME_FMT);
        long nowEpochMs = operationLogger.currentEpochMillis();
        long safeDuration = Math.max(0L, durationMs);
        long stepStartEpochMs = Math.max(0L, nowEpochMs - safeDuration);

        String cleanSummary = summary != null ? summary.replace('\n', ' ').trim() : "";
        if (cleanSummary.length() > 140) {
            cleanSummary = cleanSummary.substring(0, 140) + "...";
        }
        String safeTool = (toolName != null && !toolName.isBlank()) ? toolName.trim() : "unknown";
        String safeTarget = (sessionTarget != null && !sessionTarget.isBlank()) ? sessionTarget.trim() : "local";
        String safeStatus = (status != null && !status.isBlank()) ? status.trim() : "ALLOWED";

        McpOperationFileLogger.CorrelationContext corr = McpOperationFileLogger.currentCorrelation();
        LocalDate logDate = (corr != null && corr.logDate() != null)
                ? corr.logDate()
                : nowDt.toLocalDate();
        Path logFile = (corr != null && corr.logFile() != null)
                ? corr.logFile()
                : operationLogger.resolveDailyLogFile(logDate);
        String logDateStr = logDate.toString();
        String logFilePathStr = logFile != null ? logFile.toAbsolutePath().toString() : null;
        String traceId = (corr != null) ? corr.traceId() : null;

        McpAuditStep currentStep = new McpAuditStep(
                now, safeTool, safeTarget, cleanSummary, safeStatus, safeDuration, traceId);

        McpAuditRecord emittedRecord;
        auditLock.lock();
        try {
            McpAuditRecord head = auditHistory.peekFirst();
            if (canMergeIntoTurn(head, logDateStr, stepStartEpochMs)) {
                List<McpAuditStep> mergedSteps = new ArrayList<>();
                if (head.steps() != null && !head.steps().isEmpty()) {
                    mergedSteps.addAll(head.steps());
                } else {
                    mergedSteps.add(new McpAuditStep(
                            head.timestamp(), head.toolName(), head.sessionTarget(),
                            head.summary(), head.status(), head.durationMs(), head.traceId()));
                }
                mergedSteps.add(currentStep);

                emittedRecord = buildAggregatedRecord(
                        head.turnId(),
                        logDateStr,
                        head.logFilePath() != null && !head.logFilePath().isBlank() ? head.logFilePath() : logFilePathStr,
                        nowEpochMs,
                        mergedSteps
                );
                auditHistory.pollFirst();
                auditHistory.addFirst(emittedRecord);
            } else {
                this.turnSealed = false;
                String newTurnId = operationLogger.nextTurnId();
                emittedRecord = new McpAuditRecord(
                        now,
                        safeTool,
                        safeTarget,
                        cleanSummary,
                        safeStatus,
                        safeDuration,
                        logDateStr,
                        logFilePathStr,
                        traceId,
                        newTurnId,
                        nowEpochMs,
                        List.of(currentStep)
                );
                auditHistory.addFirst(emittedRecord);
                while (auditHistory.size() > AppConstants.MCP_AUDIT_LOG_MAX_SIZE) {
                    auditHistory.pollLast();
                }
            }

            if (corr != null) {
                corr.setTurnId(emittedRecord.turnId());
            }
            if (auditRepository != null) {
                auditRepository.upsertByTurnId(emittedRecord);
            }
        } finally {
            auditLock.unlock();
        }
        EventBusManager.post(new McpAuditEvent(emittedRecord));
    }

    private boolean canMergeIntoTurn(McpAuditRecord head, String currentLogDate, long stepStartEpochMs) {
        if (turnSealed || head == null || turnWindowMs <= 0L) {
            return false;
        }
        if (head.turnId() == null || head.turnId().isBlank()) {
            return false;
        }
        if (!Objects.equals(head.logDate(), currentLogDate)) {
            return false;
        }
        long lastActivity = head.lastActivityEpochMs();
        if (lastActivity <= 0L) {
            return false;
        }
        long idleGapMs = stepStartEpochMs - lastActivity;
        return idleGapMs >= -5_000L && idleGapMs <= turnWindowMs;
    }

    private static McpAuditRecord buildAggregatedRecord(String turnId,
                                                        String logDate,
                                                        String logFilePath,
                                                        long lastActivityEpochMs,
                                                        List<McpAuditStep> steps) {
        McpAuditStep first = steps.get(0);
        McpAuditStep latest = steps.get(steps.size() - 1);

        long totalDuration = 0L;
        int errorCount = 0;
        boolean hasBlocked = false;
        Map<String, Integer> toolCounts = new LinkedHashMap<>();
        String bestTarget = latest.sessionTarget();

        for (McpAuditStep step : steps) {
            totalDuration += Math.max(0L, step.durationMs());
            String st = step.status() != null ? step.status().toUpperCase() : "ALLOWED";
            if (st.contains("BLOCK") || st.contains("REJECT")) {
                hasBlocked = true;
            }
            if (st.contains("ERR")) {
                errorCount++;
            }
            toolCounts.merge(step.toolName(), 1, Integer::sum);
            if (!isGenericTarget(step.sessionTarget())) {
                bestTarget = step.sessionTarget();
            }
        }

        String aggregatedTitle;
        if (toolCounts.size() == 1) {
            aggregatedTitle = first.toolName() + " (" + steps.size() + " 步)";
        } else {
            aggregatedTitle = "MCP 任务 (" + steps.size() + " 步)";
        }

        String latestStatus = latest.status() != null ? latest.status().toUpperCase() : "ALLOWED";
        String aggregatedStatus;
        if (hasBlocked) {
            aggregatedStatus = "BLOCKED";
        } else if (latestStatus.contains("ERR")) {
            aggregatedStatus = "ERROR";
        } else if (latestStatus.contains("DRAFT")) {
            aggregatedStatus = "DRAFT";
        } else {
            aggregatedStatus = "ALLOWED";
        }

        StringBuilder summarySb = new StringBuilder();
        String startTs = first.timestamp() != null ? first.timestamp() : "";
        String endTs = latest.timestamp() != null ? latest.timestamp() : "";
        if (!startTs.isEmpty() && !endTs.isEmpty() && !startTs.equals(endTs)) {
            summarySb.append(startTs).append("~").append(endTs).append(" · ");
        }
        int shown = 0;
        for (Map.Entry<String, Integer> entry : toolCounts.entrySet()) {
            if (shown > 0) {
                summarySb.append(", ");
            }
            summarySb.append(entry.getKey()).append("×").append(entry.getValue());
            shown++;
            if (shown >= 3 && toolCounts.size() > 3) {
                summarySb.append(" 等");
                break;
            }
        }
        if (errorCount > 0) {
            summarySb.append(" (含 ").append(errorCount).append(" 步异常)");
        }
        if (latest.summary() != null && !latest.summary().isBlank()) {
            String latestBrief = latest.summary();
            if (latestBrief.length() > 96) {
                latestBrief = latestBrief.substring(0, 96) + "...";
            }
            summarySb.append("\n最新: ").append(latestBrief);
        }

        String firstTraceId = first.traceId();
        if (firstTraceId == null || firstTraceId.isBlank()) {
            for (McpAuditStep s : steps) {
                if (s.traceId() != null && !s.traceId().isBlank()) {
                    firstTraceId = s.traceId();
                    break;
                }
            }
        }

        return new McpAuditRecord(
                latest.timestamp(),
                aggregatedTitle,
                bestTarget != null && !bestTarget.isBlank() ? bestTarget : "local",
                summarySb.toString(),
                aggregatedStatus,
                totalDuration,
                logDate,
                logFilePath,
                firstTraceId,
                turnId,
                lastActivityEpochMs,
                steps
        );
    }

    private static boolean isGenericTarget(String target) {
        if (target == null || target.isBlank()) {
            return true;
        }
        return GENERIC_TARGETS.contains(target.trim().toLowerCase());
    }

    /**
     * 获取当前所有审计日志快照（按时间倒序排列）。
     *
     * @return 审计记录只读列表
     */
    public List<McpAuditRecord> getAuditHistory() {
        auditLock.lock();
        try {
            return Collections.unmodifiableList(new ArrayList<>(auditHistory));
        } finally {
            auditLock.unlock();
        }
    }

    /**
     * 清空内存及持久化文件 ({@code mcp.json}) 中的审计日志记录。
     */
    public void clearAuditHistory() {
        auditLock.lock();
        try {
            auditHistory.clear();
            this.turnSealed = false;
            if (auditRepository != null) {
                auditRepository.clearAll();
            }
        } finally {
            auditLock.unlock();
        }
        EventBusManager.post(new McpAuditEvent(null));
    }

    /**
     * 按配置的字符上限安全截断过长的命令或文件输出。
     *
     * @param output 原始输出字符串
     * @return 截断后的字符串
     */
    public String truncateOutput(String output) {
        if (output == null) {
            return "";
        }
        int maxChars = AppConstants.DEFAULT_MCP_MAX_OUTPUT_CHARS;
        try {
            AppConfig cfg = loadConfig();
            if (cfg != null && cfg.getMcp() != null) {
                maxChars = cfg.getMcp().getMaxOutputChars();
            }
        } catch (Exception e) {
            log.debug("读取 MCP 最大输出字符配置失败，使用默认值: {}", e.getMessage());
        }
        if (output.length() <= maxChars) {
            return output;
        }
        return output.substring(0, maxChars)
                + "\n...[Output truncated by BoviniShell MCP guardrail at " + maxChars + " chars]...";
    }

    private McpSecurityPolicy loadCurrentPolicy() {
        try {
            AppConfig cfg = loadConfig();
            if (cfg != null && cfg.getMcp() != null) {
                return McpSecurityPolicy.fromString(cfg.getMcp().getSecurityPolicy());
            }
        } catch (Exception e) {
            log.debug("读取 MCP 安全策略失败，回退为 GUARDED: {}", e.getMessage());
        }
        return McpSecurityPolicy.GUARDED;
    }

    private McpApprovalDecision promptUserApproval(String sessionLabel, String toolName, String actionDetail) {
        ApprovalCallback cb = this.customApprovalCallback;
        if (cb != null) {
            return cb.requestApproval(sessionLabel, toolName, actionDetail);
        }
        if (GraphicsEnvironment.isHeadless() || AppConstants.isUnitTestEnvironment()) {
            // 无头测试环境未注册自定义回调时默认安全拒绝写操作，防止阻塞测试线程
            return McpApprovalDecision.REJECT;
        }
        AtomicReference<McpApprovalDecision> resultRef = new AtomicReference<>(McpApprovalDecision.REJECT);
        Runnable dialogTask = () -> {
            String[] options = {
                    I18nUtils.getString(I18nKeys.MCP_APPROVAL_BTN_ALLOW),
                    I18nUtils.getString(I18nKeys.MCP_APPROVAL_BTN_DRAFT),
                    I18nUtils.getString(I18nKeys.MCP_APPROVAL_BTN_REJECT)
            };
            String msg = I18nUtils.getString(I18nKeys.MCP_APPROVAL_DIALOG_MSG, sessionLabel, toolName, actionDetail);
            String title = I18nUtils.getString(I18nKeys.MCP_APPROVAL_DIALOG_TITLE);
            int choice = JOptionPane.showOptionDialog(
                    null,
                    msg,
                    title,
                    JOptionPane.DEFAULT_OPTION,
                    JOptionPane.WARNING_MESSAGE,
                    null,
                    options,
                    options[0]
            );
            if (choice == 0) {
                resultRef.set(McpApprovalDecision.ALLOW);
            } else if (choice == 1) {
                resultRef.set(McpApprovalDecision.DRAFT_ONLY);
            } else {
                resultRef.set(McpApprovalDecision.REJECT);
            }
        };
        try {
            if (SwingUtilities.isEventDispatchThread()) {
                dialogTask.run();
            } else {
                SwingUtilities.invokeAndWait(dialogTask);
            }
        } catch (Exception e) {
            log.warn("弹出 MCP 审批对话框异常，默认拦截操作: {}", e.getMessage());
            return McpApprovalDecision.REJECT;
        }
        return resultRef.get();
    }

    private String resolveSessionLabel(SessionConfig config) {
        if (config == null) {
            return "ActiveTerminal";
        }
        if (config.getName() != null && !config.getName().isBlank()) {
            return config.getName().trim();
        }
        if (config.getHost() != null && !config.getHost().isBlank()) {
            return config.getHost().trim();
        }
        return "LocalShell";
    }
}
