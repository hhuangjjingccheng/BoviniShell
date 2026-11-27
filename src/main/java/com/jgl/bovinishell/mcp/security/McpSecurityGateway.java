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
import java.time.LocalTime;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Deque;
import java.util.List;
import java.util.concurrent.ConcurrentLinkedDeque;
import java.util.concurrent.atomic.AtomicReference;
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
    private volatile ApprovalCallback customApprovalCallback;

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
     * 记录一条 MCP 工具调用审计日志并通知 UI 刷新。
     *
     * @param toolName      工具名称
     * @param sessionTarget 目标会话标识
     * @param summary       操作摘要
     * @param status        状态标识
     * @param durationMs    耗时毫秒数
     */
    public void recordAudit(String toolName, String sessionTarget, String summary, String status, long durationMs) {
        String now = LocalTime.now().format(TIME_FMT);
        String cleanSummary = summary != null ? summary.replace('\n', ' ').trim() : "";
        if (cleanSummary.length() > 140) {
            cleanSummary = cleanSummary.substring(0, 140) + "...";
        }
        McpOperationFileLogger.CorrelationContext corr = McpOperationFileLogger.currentCorrelation();
        LocalDate logDate = (corr != null && corr.logDate() != null)
                ? corr.logDate()
                : operationLogger.currentDate();
        Path logFile = (corr != null && corr.logFile() != null)
                ? corr.logFile()
                : operationLogger.resolveDailyLogFile(logDate);
        String traceId = (corr != null) ? corr.traceId() : null;

        McpAuditRecord record = new McpAuditRecord(
                now,
                toolName != null ? toolName : "unknown",
                sessionTarget != null ? sessionTarget : "local",
                cleanSummary,
                status != null ? status : "ALLOWED",
                Math.max(0L, durationMs),
                logDate.toString(),
                logFile != null ? logFile.toAbsolutePath().toString() : null,
                traceId
        );
        auditHistory.addFirst(record);
        while (auditHistory.size() > AppConstants.MCP_AUDIT_LOG_MAX_SIZE) {
            auditHistory.pollLast();
        }
        if (auditRepository != null) {
            auditRepository.add(record);
        }
        EventBusManager.post(new McpAuditEvent(record));
    }

    /**
     * 获取当前所有审计日志快照（按时间倒序排列）。
     *
     * @return 审计记录只读列表
     */
    public List<McpAuditRecord> getAuditHistory() {
        return Collections.unmodifiableList(new ArrayList<>(auditHistory));
    }

    /**
     * 清空内存及持久化文件 ({@code mcp.json}) 中的审计日志记录。
     */
    public void clearAuditHistory() {
        auditHistory.clear();
        if (auditRepository != null) {
            auditRepository.clearAll();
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
