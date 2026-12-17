package com.jgl.bovinishell.mcp.security;

import com.google.inject.Inject;
import com.google.inject.Singleton;
import com.jgl.bovinishell.config.AppConfig;
import com.jgl.bovinishell.config.AppConstants;
import com.jgl.bovinishell.config.McpConfig;
import com.jgl.bovinishell.config.SessionConfig;
import com.jgl.bovinishell.core.AppContext;
import com.jgl.bovinishell.core.EventBusManager;
import com.jgl.bovinishell.core.event.AppConfigChangedEvent;
import com.jgl.bovinishell.core.event.McpAuditEvent;
import com.jgl.bovinishell.core.event.SendCommandEvent;
import com.jgl.bovinishell.mcp.core.McpCancellationToken;
import com.jgl.bovinishell.mcp.core.McpSessionBridge;
import com.jgl.bovinishell.mcp.logging.McpOperationFileLogger;
import com.jgl.bovinishell.mcp.store.McpOutputStore;
import com.jgl.bovinishell.pipeline.CommandExecutionContext;
import com.jgl.bovinishell.pipeline.CommandPipeline;
import com.jgl.bovinishell.repository.ConfigRepository;
import com.jgl.bovinishell.repository.McpAuditRepository;
import com.jgl.bovinishell.ui.MainWindow;
import com.jgl.bovinishell.ui.dialog.McpApprovalDialog;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import javax.swing.SwingUtilities;
import java.awt.GraphicsEnvironment;
import java.awt.Window;
import java.nio.file.Path;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Deque;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ConcurrentLinkedDeque;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicReference;
import java.util.concurrent.locks.ReentrantLock;
import java.util.function.Consumer;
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

    /**
     * 当前线程绑定的 MCP 请求隔离域（承载会话 ID 与协作取消令牌）。
     */
    public record RequestScope(String sessionId, McpCancellationToken cancellationToken) {
    }

    private static final String GLOBAL_TURN_KEY = "__global__";
    private static final ThreadLocal<RequestScope> ACTIVE_REQUEST_SCOPE = new ThreadLocal<>();

    /**
     * 脱敏并截断后的输出封装（发生截断且配置了 {@link McpOutputStore} 时附带可续读的 {@code outputId}）。
     */
    public record TruncatedOutput(String text, boolean truncated, String outputId, int totalChars) {
    }

    private final CommandPipeline commandPipeline;
    private final ConfigRepository configRepository;
    private final McpAuditRepository auditRepository;
    private final McpOperationFileLogger operationLogger;
    private final McpOutputStore outputStore;
    private final Deque<McpAuditRecord> auditHistory = new ConcurrentLinkedDeque<>();
    private final ReentrantLock auditLock = new ReentrantLock();
    private final Map<String, Long> approvalLeases = new ConcurrentHashMap<>();
    private final Map<String, Deque<Long>> sessionMutationTimestamps = new ConcurrentHashMap<>();
    private final Map<String, AtomicInteger> sessionConsecutiveBlocks = new ConcurrentHashMap<>();
    private final Map<String, Boolean> sessionTurnSealed = new ConcurrentHashMap<>();
    private final Map<String, String> turnOwnerSessionMap = new ConcurrentHashMap<>();
    private final List<Consumer<McpSecurityPolicy>> policyDowngradeListeners = new CopyOnWriteArrayList<>();
    private volatile ApprovalCallback customApprovalCallback;
    private volatile long turnWindowMs = AppConstants.MCP_AUDIT_TURN_WINDOW_MS;
    private volatile boolean turnSealed = false;
    private volatile McpSecurityPolicy lastObservedPolicy;
    private volatile boolean lastObservedEnabled = true;
    private volatile boolean lastObservedBackgroundJobsEnabled = true;
    private static final Set<String> GENERIC_TARGETS = Set.of(
            "workspace", "local", "activeterminal", "local-git", "unknown", ""
    );

    /**
     * 通过 Guice 注入命令执行责任链管道、配置仓储、审计持久化仓储、按天日志引擎与事件总线构造安全网关。
     *
     * @param commandPipeline  命令执行责任链管道
     * @param configRepository 配置仓储
     * @param auditRepository  MCP 审计记录持久化仓储 (mcp.json)
     * @param operationLogger  MCP 按天全量日志引擎
     * @param eventBusManager  全局事件总线（通过 DI 注入避免容器初始化期间递归调用 AppContext）
     */
    @Inject
    public McpSecurityGateway(CommandPipeline commandPipeline,
                              ConfigRepository configRepository,
                              McpAuditRepository auditRepository,
                              McpOperationFileLogger operationLogger,
                              EventBusManager eventBusManager,
                              McpOutputStore outputStore) {
        this.commandPipeline = commandPipeline;
        this.configRepository = configRepository;
        this.auditRepository = auditRepository;
        this.operationLogger = operationLogger != null ? operationLogger : McpOperationFileLogger.getDefaultInstance();
        this.outputStore = outputStore;
        McpConfig initial = (configRepository != null && configRepository.loadConfig() != null && configRepository.loadConfig().getMcp() != null)
                ? configRepository.loadConfig().getMcp()
                : new McpConfig();
        this.lastObservedPolicy = McpSecurityPolicy.fromString(initial.getSecurityPolicy());
        this.lastObservedEnabled = initial.isEnabled();
        this.lastObservedBackgroundJobsEnabled = initial.isBackgroundJobsToolEnabled();
        hydratePersistedHistory();
        if (eventBusManager != null) {
            eventBusManager.doSubscribeWeak(this, AppConfigChangedEvent.class, event -> {
                if (event != null && event.getConfig() != null && event.getConfig().getMcp() != null) {
                    onMcpConfigUpdated(event.getConfig().getMcp());
                }
            }, EventBusManager.ThreadMode.BACKGROUND);
        }
    }

    public McpSecurityGateway(CommandPipeline commandPipeline,
                              ConfigRepository configRepository,
                              McpAuditRepository auditRepository,
                              McpOperationFileLogger operationLogger,
                              EventBusManager eventBusManager) {
        this(commandPipeline, configRepository, auditRepository, operationLogger, eventBusManager, null);
    }

    public McpSecurityGateway(CommandPipeline commandPipeline,
                              ConfigRepository configRepository,
                              McpAuditRepository auditRepository,
                              McpOperationFileLogger operationLogger) {
        this(commandPipeline, configRepository, auditRepository, operationLogger, null);
    }

    /**
     * 为当前工作线程绑定 MCP 请求隔离域（会话 ID + 取消令牌），返回前一个隔离域供 {@code finally} 恢复。
     */
    public static RequestScope pushRequestScope(String sessionId, McpCancellationToken cancellationToken) {
        RequestScope previous = ACTIVE_REQUEST_SCOPE.get();
        ACTIVE_REQUEST_SCOPE.set(new RequestScope(sessionId, cancellationToken));
        return previous;
    }

    /**
     * 恢复当前工作线程此前的 MCP 请求隔离域。
     */
    public static void popRequestScope(RequestScope previous) {
        if (previous == null) {
            ACTIVE_REQUEST_SCOPE.remove();
        } else {
            ACTIVE_REQUEST_SCOPE.set(previous);
        }
    }

    /**
     * 注册策略降级或服务关闭监听器（用于即时取消在途高权限工具调用与后台作业）。
     */
    public void addPolicyDowngradeListener(Consumer<McpSecurityPolicy> listener) {
        if (listener != null && !policyDowngradeListeners.contains(listener)) {
            policyDowngradeListeners.add(listener);
        }
    }

    /**
     * 响应配置热更新：一旦安全策略发生降级或 MCP 服务关闭，立即清空所有临时租约并通知在途执行器强杀超权调用。
     */
    public void onMcpConfigUpdated(McpConfig updated) {
        if (updated == null) {
            return;
        }
        McpSecurityPolicy newPolicy = McpSecurityPolicy.fromString(updated.getSecurityPolicy());
        boolean newEnabled = updated.isEnabled();
        boolean newJobsEnabled = updated.isBackgroundJobsToolEnabled();
        McpSecurityPolicy prevPolicy = this.lastObservedPolicy;
        boolean prevEnabled = this.lastObservedEnabled;
        boolean prevJobsEnabled = this.lastObservedBackgroundJobsEnabled;
        this.lastObservedPolicy = newPolicy;
        this.lastObservedEnabled = newEnabled;
        this.lastObservedBackgroundJobsEnabled = newJobsEnabled;

        boolean disabledNow = prevEnabled && !newEnabled;
        boolean jobsDisabledNow = prevJobsEnabled && !newJobsEnabled;
        boolean downgraded = newPolicy.isDowngradeFrom(prevPolicy);
        if (disabledNow || downgraded || jobsDisabledNow) {
            if (disabledNow || downgraded) {
                clearApprovalLeases();
            }
            McpSecurityPolicy effectiveTarget = (disabledNow || jobsDisabledNow) ? McpSecurityPolicy.READ_ONLY : newPolicy;
            log.info("[MCP Security] 检测到策略收紧/停用 ({} -> {}, enabled={}, jobsEnabled={})，已触发在途调用与作业收缩",
                    prevPolicy, newPolicy, newEnabled, newJobsEnabled);
            for (Consumer<McpSecurityPolicy> listener : policyDowngradeListeners) {
                try {
                    listener.accept(effectiveTarget);
                } catch (Throwable t) {
                    log.debug("触发 MCP 策略降级监听器异常: {}", t.getMessage());
                }
            }
        }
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
     * 对即将执行的 Shell 命令进行完整责任链过滤、四级安全策略校验、高敏读取拦截、临时租约与限流熔断。
     *
     * @param toolName      调用的 MCP 工具名
     * @param rawCommand    原始命令文本
     * @param sessionConfig 目标会话配置
     * @return 网关校验结果
     */
    public GatewayCheckResult evaluateCommand(String toolName, String rawCommand, SessionConfig sessionConfig) {
        String sessionLabel = resolveSessionLabel(sessionConfig);
        String sessionKey = resolveSessionKey(sessionConfig, sessionLabel);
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
            incrementConsecutiveBlocks(sessionKey);
            recordAudit(toolName, sessionLabel, "[DANGER] " + ctx.getProcessedCommand(), "BLOCKED", 0L);
            return new GatewayCheckResult(McpApprovalDecision.REJECT, ctx.getProcessedCommand(), reason);
        }

        String processed = ctx.getProcessedCommand();
        McpConfig mcpCfg = loadMcpConfig();
        boolean isProd = isProductionEnvironment(sessionConfig);

        // 1.5 后台非交互通道禁止永不退出的流式追踪命令（如 tail -f / docker logs -f），避免挂死至超时
        if ("bovini_ssh_exec".equals(toolName) && CommandRiskClassifier.isBlockingFollowCommand(processed)) {
            String reason = "Blocked infinite streaming command in background exec (" + processed
                    + "). Please use bounded output flags such as '-n 100' or '--tail 100' instead of '-f/--follow'.";
            recordAudit(toolName, sessionLabel, "[STREAM_GUARD] " + processed, "BLOCKED", 0L);
            return new GatewayCheckResult(McpApprovalDecision.REJECT, processed, reason);
        }

        // 2. 静态评估命令四级风险分档（LOW / MEDIUM / HIGH / CRITICAL）与高敏凭据文件读取检测
        CommandRiskClassifier.RiskAssessment assessment = CommandRiskClassifier.classifyDetailed(processed);
        CommandRiskClassifier.RiskLevel riskLevel = assessment.level();
        boolean isHighRisk = assessment.tier() == CommandRiskClassifier.RiskTier.HIGH
                || assessment.tier() == CommandRiskClassifier.RiskTier.CRITICAL;
        String sensitiveReadHit = mcpCfg.isSensitiveReadProtection()
                ? McpSensitivePathGuard.matchSensitiveReadInCommand(processed)
                : null;
        if (riskLevel == CommandRiskClassifier.RiskLevel.READ_ONLY && sensitiveReadHit == null) {
            return new GatewayCheckResult(McpApprovalDecision.ALLOW, processed, null);
        }

        // 2.5 单会话连续拦截熔断与写操作频率限流
        String circuitReason = checkMutationRateAndCircuit(sessionKey, mcpCfg);
        if (circuitReason != null) {
            recordAudit(toolName, sessionLabel, "[RATE_LIMIT] " + processed, "BLOCKED", 0L);
            return new GatewayCheckResult(McpApprovalDecision.REJECT, processed, circuitReason);
        }

        // 3. 计算最终生效策略：会话级覆盖 > 全局默认策略；生产环境、高风险指令 (HIGH) 与敏感凭据读取严禁 AUTO_APPROVE 静默放行
        McpSecurityPolicy policy = resolveEffectivePolicy(sessionConfig, mcpCfg);
        if ((isProd || isHighRisk || sensitiveReadHit != null) && policy == McpSecurityPolicy.AUTO_APPROVE) {
            log.warn("[MCP Security] Downgrading policy from AUTO_APPROVE to GUARDED on [{}] (prod={}, highRisk={}, sensitive={}).",
                    sessionLabel, isProd, isHighRisk, sensitiveReadHit != null);
            policy = McpSecurityPolicy.GUARDED;
        }

        if (policy == McpSecurityPolicy.READ_ONLY) {
            String tag = sensitiveReadHit != null ? "[SENSITIVE_READ] " : (isProd ? "[PROD] " : "");
            String reason = sensitiveReadHit != null
                    ? "Blocked by MCP sensitive credential read guard: " + sensitiveReadHit
                    : "Blocked by MCP READ_ONLY policy: mutating command is not permitted (" + processed + ")";
            incrementConsecutiveBlocks(sessionKey);
            recordAudit(toolName, sessionLabel, tag + processed, "BLOCKED", 0L);
            return new GatewayCheckResult(McpApprovalDecision.REJECT, processed, reason);
        }

        if (policy == McpSecurityPolicy.DRAFT_ONLY) {
            if (sensitiveReadHit != null) {
                String reason = "Blocked sensitive credential read in DRAFT_ONLY policy: " + sensitiveReadHit;
                incrementConsecutiveBlocks(sessionKey);
                recordAudit(toolName, sessionLabel, "[SENSITIVE_READ] " + processed, "BLOCKED", 0L);
                return new GatewayCheckResult(McpApprovalDecision.REJECT, processed, reason);
            }
            recordMutationEvent(sessionKey);
            resetConsecutiveBlocks(sessionKey);
            return new GatewayCheckResult(McpApprovalDecision.DRAFT_ONLY, processed, null);
        }

        if (policy == McpSecurityPolicy.AUTO_APPROVE) {
            recordMutationEvent(sessionKey);
            resetConsecutiveBlocks(sessionKey);
            return new GatewayCheckResult(McpApprovalDecision.ALLOW, processed, null);
        }

        // 4. GUARDED 模式下优先命中未过期的最小作用域会话租约（生产环境、HIGH 高风险指令与高敏读取禁止使用租约跳过）
        String scopeKey = CommandRiskClassifier.extractApprovalScopeKey(processed);
        boolean leaseEligible = !isProd && !isHighRisk && sensitiveReadHit == null;
        if (leaseEligible && hasValidLease(sessionKey, scopeKey)) {
            recordMutationEvent(sessionKey);
            resetConsecutiveBlocks(sessionKey);
            return new GatewayCheckResult(McpApprovalDecision.ALLOW, processed, null);
        }

        // 5. 触发人工审批弹窗
        String promptLabel = isProd ? "【生产环境】" + sessionLabel : sessionLabel;
        String elevatedReason = sensitiveReadHit != null ? sensitiveReadHit : (isHighRisk ? assessment.reason() : null);
        McpApprovalDialog.ApprovalRequest req = new McpApprovalDialog.ApprovalRequest(
                promptLabel,
                toolName,
                processed,
                null,
                scopeKey,
                isProd,
                elevatedReason,
                sensitiveReadHit == null,
                leaseEligible,
                mcpCfg.getApprovalLeaseMinutes(),
                mcpCfg.getApprovalTimeoutSeconds()
        );
        McpApprovalDecision decision = promptUserApproval(req);
        if (decision == McpApprovalDecision.REJECT) {
            incrementConsecutiveBlocks(sessionKey);
            String reason = "Rejected by user in GUARDED mode"
                    + (isProd ? " (Production Guard)" : (sensitiveReadHit != null ? " (Sensitive Guard)" : ""))
                    + ": " + processed;
            recordAudit(toolName, sessionLabel, (isProd ? "[PROD] " : "") + processed, "BLOCKED", 0L);
            return new GatewayCheckResult(McpApprovalDecision.REJECT, processed, reason);
        }
        if (decision == McpApprovalDecision.ALLOW_SESSION_LEASE) {
            if (leaseEligible) {
                grantLease(sessionKey, scopeKey, mcpCfg.getApprovalLeaseMinutes());
            }
            recordMutationEvent(sessionKey);
            resetConsecutiveBlocks(sessionKey);
            return new GatewayCheckResult(McpApprovalDecision.ALLOW, processed, null);
        }
        recordMutationEvent(sessionKey);
        resetConsecutiveBlocks(sessionKey);
        return new GatewayCheckResult(decision, processed, null);
    }

    /**
     * 判定目标会话是否属于生产或高敏感环境。
     * <p>
     * 自动从 5 个维度识别生产环境：
     * 1. 会话显式环境标识 (environment 字段含 prod/production/prd/online/生产/线上)
     * 2. 会话标签列表 (tags 集合中包含 prod/production/生产/线上 等)
     * 3. 会话所属分组/项目目录名称 (folderName 包含 生产环境/Production/prod 等)
     * 4. 会话名称 (name 明确标记为 生产/线上/[PROD]/PRD 等)
     * 5. 全局自定义生产匹配规则 (McpConfig.customProdPatterns 匹配名称/主机 IP/分组)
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
        String customPatterns = loadMcpConfig().getCustomProdPatterns();
        if (!customPatterns.isBlank()) {
            String host = session.getHost() != null ? session.getHost().toLowerCase(Locale.ROOT) : "";
            String name = session.getName() != null ? session.getName().toLowerCase(Locale.ROOT) : "";
            String folder = session.getFolderName() != null ? session.getFolderName().toLowerCase(Locale.ROOT) : "";
            for (String rawToken : customPatterns.split("[,;\\s]+")) {
                String token = rawToken.trim().toLowerCase(Locale.ROOT);
                if (!token.isEmpty() && (host.contains(token) || name.contains(token) || folder.contains(token))) {
                    return true;
                }
            }
        }
        return false;
    }

    /**
     * 对 SFTP 文件读取执行敏感凭据路径防护校验。
     *
     * @param toolName      调用的 MCP 工具名
     * @param remotePath    待读取的远端文件路径
     * @param sessionConfig 目标会话配置
     * @return 网关校验结果
     */
    public GatewayCheckResult evaluateFileReadAction(String toolName, String remotePath, SessionConfig sessionConfig) {
        McpConfig mcpCfg = loadMcpConfig();
        if (!mcpCfg.isSensitiveReadProtection()) {
            return new GatewayCheckResult(McpApprovalDecision.ALLOW, remotePath, null);
        }
        String sensitiveHit = McpSensitivePathGuard.matchSensitiveReadPath(remotePath);
        if (sensitiveHit == null) {
            return new GatewayCheckResult(McpApprovalDecision.ALLOW, remotePath, null);
        }

        String sessionLabel = resolveSessionLabel(sessionConfig);
        String sessionKey = resolveSessionKey(sessionConfig, sessionLabel);
        boolean isProd = isProductionEnvironment(sessionConfig);
        McpSecurityPolicy policy = resolveEffectivePolicy(sessionConfig, mcpCfg);
        String actionSummary = "READ " + remotePath;

        if (policy == McpSecurityPolicy.READ_ONLY || policy == McpSecurityPolicy.DRAFT_ONLY) {
            incrementConsecutiveBlocks(sessionKey);
            String reason = "Blocked sensitive credential file read (" + sensitiveHit + ")";
            recordAudit(toolName, sessionLabel, "[SENSITIVE_READ] " + actionSummary, "BLOCKED", 0L);
            return new GatewayCheckResult(McpApprovalDecision.REJECT, actionSummary, reason);
        }

        // 即使在 AUTO_APPROVE 下读取私钥/凭据文件也必须经人工显式确认
        String promptLabel = isProd ? "【生产环境】" + sessionLabel : sessionLabel;
        McpApprovalDialog.ApprovalRequest req = new McpApprovalDialog.ApprovalRequest(
                promptLabel,
                toolName,
                actionSummary,
                null,
                null,
                isProd,
                sensitiveHit,
                false,
                false,
                mcpCfg.getApprovalLeaseMinutes(),
                mcpCfg.getApprovalTimeoutSeconds()
        );
        McpApprovalDecision decision = promptUserApproval(req);
        if (decision != McpApprovalDecision.ALLOW) {
            incrementConsecutiveBlocks(sessionKey);
            String reason = "Sensitive credential file read rejected by user: " + remotePath;
            recordAudit(toolName, sessionLabel, "[SENSITIVE_READ] " + actionSummary, "BLOCKED", 0L);
            return new GatewayCheckResult(McpApprovalDecision.REJECT, actionSummary, reason);
        }
        resetConsecutiveBlocks(sessionKey);
        return new GatewayCheckResult(McpApprovalDecision.ALLOW, actionSummary, null);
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
        return evaluateMutatingFileAction(toolName, actionSummary, extractPathFromActionSummary(actionSummary), null, sessionConfig);
    }

    /**
     * 对 SFTP 写文件、新建目录等修改类操作执行安全策略校验（支持高敏路径强护栏与 Diff 变更预览）。
     *
     * @param toolName      调用的 MCP 工具名
     * @param actionSummary 操作描述（如 WRITE /etc/nginx/nginx.conf）
     * @param remotePath    目标远端文件路径
     * @param diffPreview   可选的 Unified Diff 预览文本
     * @param sessionConfig 目标会话配置
     * @return 网关校验结果
     */
    public GatewayCheckResult evaluateMutatingFileAction(String toolName,
                                                         String actionSummary,
                                                         String remotePath,
                                                         String diffPreview,
                                                         SessionConfig sessionConfig) {
        return evaluateMutatingFileActionInternal(toolName, actionSummary, remotePath, diffPreview, sessionConfig, false);
    }

    /**
     * 对高危文件变更操作（如 SFTP {@code delete}）施加固定 HIGH 风险下限：
     * 即使在 {@code AUTO_APPROVE} 模式下也强制降级为人工审批且禁用临时租约。
     */
    public GatewayCheckResult evaluateHighRiskFileAction(String toolName,
                                                         String actionSummary,
                                                         String remotePath,
                                                         String diffPreview,
                                                         SessionConfig sessionConfig) {
        return evaluateMutatingFileActionInternal(toolName, actionSummary, remotePath, diffPreview, sessionConfig, true);
    }

    private GatewayCheckResult evaluateMutatingFileActionInternal(String toolName,
                                                                  String actionSummary,
                                                                  String remotePath,
                                                                  String diffPreview,
                                                                  SessionConfig sessionConfig,
                                                                  boolean forceHighRisk) {
        String sessionLabel = resolveSessionLabel(sessionConfig);
        String sessionKey = resolveSessionKey(sessionConfig, sessionLabel);
        McpConfig mcpCfg = loadMcpConfig();
        boolean isProd = isProductionEnvironment(sessionConfig);
        String sensitiveWriteHit = McpSensitivePathGuard.matchSensitiveWritePath(remotePath);

        String circuitReason = checkMutationRateAndCircuit(sessionKey, mcpCfg);
        if (circuitReason != null) {
            recordAudit(toolName, sessionLabel, "[RATE_LIMIT] " + actionSummary, "BLOCKED", 0L);
            return new GatewayCheckResult(McpApprovalDecision.REJECT, actionSummary, circuitReason);
        }

        McpSecurityPolicy policy = resolveEffectivePolicy(sessionConfig, mcpCfg);
        if ((isProd || forceHighRisk || sensitiveWriteHit != null) && policy == McpSecurityPolicy.AUTO_APPROVE) {
            log.warn("[MCP Security] Downgrading file mutation policy from AUTO_APPROVE to GUARDED on [{}] (prod={}, highRisk={}, sensitive={}).",
                    sessionLabel, isProd, forceHighRisk, sensitiveWriteHit != null);
            policy = McpSecurityPolicy.GUARDED;
        }

        if (policy == McpSecurityPolicy.READ_ONLY) {
            incrementConsecutiveBlocks(sessionKey);
            String reason = "Blocked by MCP READ_ONLY policy: file modification is not permitted (" + actionSummary + ")";
            recordAudit(toolName, sessionLabel, (isProd ? "[PROD] " : "") + actionSummary, "BLOCKED", 0L);
            return new GatewayCheckResult(McpApprovalDecision.REJECT, actionSummary, reason);
        }
        if (policy == McpSecurityPolicy.AUTO_APPROVE) {
            recordMutationEvent(sessionKey);
            resetConsecutiveBlocks(sessionKey);
            return new GatewayCheckResult(McpApprovalDecision.ALLOW, actionSummary, null);
        }

        // DRAFT_ONLY / GUARDED 模式下，SFTP 写文件需经人工审批（生产/高危/高敏路径禁用租约）
        String scopeKey = extractFileDirectoryScopeKey(remotePath);
        boolean leaseEligible = !isProd && !forceHighRisk && sensitiveWriteHit == null && policy == McpSecurityPolicy.GUARDED;
        if (leaseEligible && hasValidLease(sessionKey, scopeKey)) {
            recordMutationEvent(sessionKey);
            resetConsecutiveBlocks(sessionKey);
            return new GatewayCheckResult(McpApprovalDecision.ALLOW, actionSummary, null);
        }

        String promptLabel = isProd ? "【生产环境】" + sessionLabel : sessionLabel;
        String elevatedReason = sensitiveWriteHit != null
                ? sensitiveWriteHit
                : (forceHighRisk ? "High-risk destructive file action requires explicit manual confirmation" : null);
        McpApprovalDialog.ApprovalRequest req = new McpApprovalDialog.ApprovalRequest(
                promptLabel,
                toolName,
                actionSummary,
                diffPreview,
                scopeKey,
                isProd,
                elevatedReason,
                false,
                leaseEligible,
                mcpCfg.getApprovalLeaseMinutes(),
                mcpCfg.getApprovalTimeoutSeconds()
        );
        McpApprovalDecision decision = promptUserApproval(req);
        if (decision == McpApprovalDecision.ALLOW_SESSION_LEASE) {
            if (leaseEligible) {
                grantLease(sessionKey, scopeKey, mcpCfg.getApprovalLeaseMinutes());
            }
            recordMutationEvent(sessionKey);
            resetConsecutiveBlocks(sessionKey);
            return new GatewayCheckResult(McpApprovalDecision.ALLOW, actionSummary, null);
        }
        if (decision != McpApprovalDecision.ALLOW) {
            incrementConsecutiveBlocks(sessionKey);
            String reason = "File modification rejected by user"
                    + (isProd ? " (Production Guard)" : (sensitiveWriteHit != null ? " (Sensitive Path Guard)" : ""))
                    + ": " + actionSummary;
            recordAudit(toolName, sessionLabel, (isProd ? "[PROD] " : "") + actionSummary, "BLOCKED", 0L);
            return new GatewayCheckResult(McpApprovalDecision.REJECT, actionSummary, reason);
        }
        recordMutationEvent(sessionKey);
        resetConsecutiveBlocks(sessionKey);
        return new GatewayCheckResult(McpApprovalDecision.ALLOW, actionSummary, null);
    }

    /**
     * 对多机批量命令执行（如 {@code bovini_ssh_exec_many}）执行统一聚合校验：
     * 固定最低风险下限为 {@code MEDIUM}（多台主机批量操作不静默免审），且仅触发一次聚合弹窗列明全部目标。
     *
     * @param toolName      调用工具名
     * @param rawCommand    待执行的命令
     * @param targetConfigs 全部目标会话配置列表
     * @return 网关校验结果
     */
    public GatewayCheckResult evaluateBatchCommand(String toolName, String rawCommand, List<SessionConfig> targetConfigs) {
        if (rawCommand == null || rawCommand.isBlank()) {
            return new GatewayCheckResult(McpApprovalDecision.REJECT, "", "Empty command is not allowed.");
        }
        List<SessionConfig> targets = targetConfigs != null ? targetConfigs : List.of();
        SessionConfig first = targets.isEmpty() ? null : targets.get(0);
        CommandExecutionContext ctx = commandPipeline.execute(rawCommand, SendCommandEvent.Target.CURRENT_SESSION, first);
        if (ctx.isCancelled()) {
            recordAudit(toolName, "Batch(" + targets.size() + ")", rawCommand, "BLOCKED", 0L);
            return new GatewayCheckResult(McpApprovalDecision.REJECT, ctx.getProcessedCommand(),
                    "Cancelled by pipeline: " + ctx.getCancelReason());
        }
        if (ctx.isDangerous()) {
            String reason = "Blocked destructive command [" + ctx.getDangerReason() + "]: " + ctx.getProcessedCommand();
            recordAudit(toolName, "Batch(" + targets.size() + ")", "[DANGER] " + ctx.getProcessedCommand(), "BLOCKED", 0L);
            return new GatewayCheckResult(McpApprovalDecision.REJECT, ctx.getProcessedCommand(), reason);
        }

        String processed = ctx.getProcessedCommand();
        if (CommandRiskClassifier.isBlockingFollowCommand(processed)) {
            String reason = "Blocked infinite streaming command in batch exec (" + processed + ").";
            recordAudit(toolName, "Batch(" + targets.size() + ")", "[STREAM_GUARD] " + processed, "BLOCKED", 0L);
            return new GatewayCheckResult(McpApprovalDecision.REJECT, processed, reason);
        }

        McpConfig mcpCfg = loadMcpConfig();
        CommandRiskClassifier.RiskAssessment assessment = CommandRiskClassifier.classifyDetailed(processed);
        boolean isHighRisk = assessment.tier() == CommandRiskClassifier.RiskTier.HIGH
                || assessment.tier() == CommandRiskClassifier.RiskTier.CRITICAL;
        String sensitiveReadHit = mcpCfg.isSensitiveReadProtection()
                ? McpSensitivePathGuard.matchSensitiveReadInCommand(processed)
                : null;

        boolean anyProd = false;
        McpSecurityPolicy strictestPolicy = McpSecurityPolicy.AUTO_APPROVE;
        StringBuilder targetSummary = new StringBuilder();
        for (int i = 0; i < targets.size(); i++) {
            SessionConfig sc = targets.get(i);
            boolean prod = isProductionEnvironment(sc);
            if (prod) {
                anyProd = true;
            }
            McpSecurityPolicy p = resolveEffectivePolicy(sc, mcpCfg);
            if (p.privilegeRank() < strictestPolicy.privilegeRank()) {
                strictestPolicy = p;
            }
            if (i > 0) {
                targetSummary.append(", ");
            }
            targetSummary.append(resolveSessionLabel(sc));
            if (prod) {
                targetSummary.append("[PROD]");
            }
        }
        if (targets.isEmpty()) {
            strictestPolicy = resolveEffectivePolicy(null, mcpCfg);
        }

        // 多机只读探测在 READ_ONLY 模式下放行（无敏感凭据读取时），变更或敏感读取按最严策略处理
        boolean isPureRead = assessment.level() == CommandRiskClassifier.RiskLevel.READ_ONLY && sensitiveReadHit == null;
        if (isPureRead && targets.size() <= 1) {
            return new GatewayCheckResult(McpApprovalDecision.ALLOW, processed, null);
        }
        if (strictestPolicy == McpSecurityPolicy.READ_ONLY && !isPureRead) {
            String reason = "Blocked by MCP READ_ONLY policy on multi-host batch (" + targetSummary + "): " + processed;
            recordAudit(toolName, "Batch(" + targets.size() + ")", processed, "BLOCKED", 0L);
            return new GatewayCheckResult(McpApprovalDecision.REJECT, processed, reason);
        }
        if (strictestPolicy == McpSecurityPolicy.READ_ONLY) {
            return new GatewayCheckResult(McpApprovalDecision.ALLOW, processed, null);
        }
        if (strictestPolicy == McpSecurityPolicy.AUTO_APPROVE && !anyProd && !isHighRisk && sensitiveReadHit == null) {
            return new GatewayCheckResult(McpApprovalDecision.ALLOW, processed, null);
        }

        // 多机批量操作固定不低于 MEDIUM，弹出一次聚合确认框列明全部主机
        String batchLabel = (anyProd ? "【生产环境】" : "") + "Batch(" + targets.size() + " hosts): " + targetSummary;
        String detail = "Targets (" + targets.size() + "): " + targetSummary + "\nCommand: " + processed;
        McpApprovalDialog.ApprovalRequest req = new McpApprovalDialog.ApprovalRequest(
                batchLabel,
                toolName,
                detail,
                null,
                null,
                anyProd,
                sensitiveReadHit != null ? sensitiveReadHit : assessment.reason(),
                false,
                false,
                mcpCfg.getApprovalLeaseMinutes(),
                mcpCfg.getApprovalTimeoutSeconds()
        );
        McpApprovalDecision decision = promptUserApproval(req);
        if (decision != McpApprovalDecision.ALLOW) {
            String reason = "Batch execution rejected by user (" + targetSummary + "): " + processed;
            recordAudit(toolName, "Batch(" + targets.size() + ")", processed, "BLOCKED", 0L);
            return new GatewayCheckResult(McpApprovalDecision.REJECT, processed, reason);
        }
        return new GatewayCheckResult(McpApprovalDecision.ALLOW, processed, null);
    }

    /**
     * 解析当前会话最终生效的安全策略（会话级覆盖 > 全局默认策略）。
     */
    public McpSecurityPolicy resolveEffectivePolicy(SessionConfig sessionConfig) {
        return resolveEffectivePolicy(sessionConfig, loadMcpConfig());
    }

    private McpSecurityPolicy resolveEffectivePolicy(SessionConfig sessionConfig, McpConfig mcpCfg) {
        if (sessionConfig != null) {
            McpSecurityPolicy override = McpSecurityPolicy.fromOptionalString(sessionConfig.getMcpSecurityPolicy());
            if (override != null) {
                return override;
            }
        }
        return McpSecurityPolicy.fromString(mcpCfg != null ? mcpCfg.getSecurityPolicy() : null);
    }

    /**
     * 清空全部会话临时审批租约（例如策略切换或紧急降级只读时立即撤销已授予的临时放行）。
     */
    public void clearApprovalLeases() {
        approvalLeases.clear();
    }

    /**
     * 重置所有会话的限流计数与连续拦截熔断器状态。
     */
    public void resetCircuitBreakers() {
        sessionConsecutiveBlocks.clear();
        sessionMutationTimestamps.clear();
    }

    /**
     * 获取当前仍有效的临时授权租约数量（供监控与测试使用）。
     */
    public int getActiveLeaseCount() {
        long now = System.currentTimeMillis();
        approvalLeases.entrySet().removeIf(e -> e.getValue() == null || e.getValue() <= now);
        return approvalLeases.size();
    }

    /**
     * 设置单次提问聚合时间窗口上限（毫秒，主要用于单元测试精确控制边界）。
     */
    public void setTurnWindowMs(long turnWindowMs) {
        this.turnWindowMs = Math.max(0L, turnWindowMs);
    }

    /**
     * 显式封存当前提问轮次（默认作用于当前请求会话域；无会话域时回退全局封存）。
     */
    public void sealCurrentTurn() {
        RequestScope scope = ACTIVE_REQUEST_SCOPE.get();
        sealCurrentTurn(scope != null ? scope.sessionId() : null);
    }

    /**
     * 按 {@code Mcp-Session-Id} 隔离封存指定会话的提问轮次，避免客户端 A 结束会话误伤客户端 B 的聚合轮次。
     *
     * @param mcpSessionId 目标 Streamable HTTP 会话 ID（为空时回退全局封存）
     */
    public void sealCurrentTurn(String mcpSessionId) {
        auditLock.lock();
        try {
            if (mcpSessionId == null || mcpSessionId.isBlank()) {
                this.turnSealed = true;
                sessionTurnSealed.put(GLOBAL_TURN_KEY, Boolean.TRUE);
                sessionConsecutiveBlocks.clear();
            } else {
                sessionTurnSealed.put(mcpSessionId.trim(), Boolean.TRUE);
            }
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
        String activeOwnerKey = resolveActiveTurnOwnerKey();
        auditLock.lock();
        try {
            McpAuditRecord head = auditHistory.peekFirst();
            if (canMergeIntoTurn(head, activeOwnerKey, logDateStr, stepStartEpochMs)) {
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
                if (GLOBAL_TURN_KEY.equals(activeOwnerKey)) {
                    this.turnSealed = false;
                }
                sessionTurnSealed.put(activeOwnerKey, Boolean.FALSE);
                String newTurnId = operationLogger.nextTurnId();
                turnOwnerSessionMap.put(newTurnId, activeOwnerKey);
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
                    McpAuditRecord evicted = auditHistory.pollLast();
                    if (evicted != null && evicted.turnId() != null) {
                        turnOwnerSessionMap.remove(evicted.turnId());
                    }
                }
            }

            if (corr != null) {
                corr.setTurnId(emittedRecord.turnId());
                corr.setSessionTarget(safeTarget);
                corr.setAuditDecision(safeStatus);
                corr.setStepNumber(emittedRecord.stepCount());
            }
            if (auditRepository != null) {
                auditRepository.upsertByTurnId(emittedRecord);
            }
        } finally {
            auditLock.unlock();
        }
        EventBusManager.post(new McpAuditEvent(emittedRecord));
    }

    private String resolveActiveTurnOwnerKey() {
        RequestScope scope = ACTIVE_REQUEST_SCOPE.get();
        if (scope != null && scope.sessionId() != null && !scope.sessionId().isBlank()) {
            return scope.sessionId().trim();
        }
        return GLOBAL_TURN_KEY;
    }

    private boolean canMergeIntoTurn(McpAuditRecord head, String activeOwnerKey, String currentLogDate, long stepStartEpochMs) {
        boolean sealed = Boolean.TRUE.equals(sessionTurnSealed.get(activeOwnerKey))
                || (GLOBAL_TURN_KEY.equals(activeOwnerKey) && turnSealed);
        if (sealed || head == null || turnWindowMs <= 0L) {
            return false;
        }
        if (head.turnId() == null || head.turnId().isBlank()) {
            return false;
        }
        String headOwner = turnOwnerSessionMap.getOrDefault(head.turnId(), GLOBAL_TURN_KEY);
        if (!Objects.equals(headOwner, activeOwnerKey)) {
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
            sessionTurnSealed.clear();
            turnOwnerSessionMap.clear();
            if (auditRepository != null) {
                auditRepository.clearAll();
            }
        } finally {
            auditLock.unlock();
        }
        EventBusManager.post(new McpAuditEvent(null));
    }

    /**
     * 按配置的字符上限安全截断过长的命令或文件输出，并在开启凭据脱敏时自动隐藏私钥与敏感密钥。
     *
     * @param output 原始输出字符串
     * @return 脱敏并截断后的安全字符串
     */
    public String truncateOutput(String output) {
        return truncateOutputWithRetention(output, null, null).text();
    }

    /**
     * 按配置的字符上限安全脱敏并截断长输出；当发生截断且 {@link McpOutputStore} 可用时，
     * 自动保留完整脱敏文本并返回 {@code outputId}，供 AI 通过 {@code bovini_output_read} 分页或正则检索。
     *
     * @param output        原始输出文本
     * @param sourceTool    来源工具名（可选）
     * @param targetSession 目标会话展示名（可选）
     * @return 截断与保留结果封装
     */
    public TruncatedOutput truncateOutputWithRetention(String output, String sourceTool, String targetSession) {
        if (output == null) {
            return new TruncatedOutput("", false, null, 0);
        }
        McpConfig mcpCfg = loadMcpConfig();
        String safeOutput = mcpCfg.isSecretRedactionEnabled()
                ? McpSecretRedactor.redact(output)
                : output;
        int maxChars = mcpCfg.getMaxOutputChars();
        if (safeOutput.length() <= maxChars) {
            return new TruncatedOutput(safeOutput, false, null, safeOutput.length());
        }

        String retainedId = null;
        if (outputStore != null && sourceTool != null && !sourceTool.isBlank()) {
            RequestScope scope = ACTIVE_REQUEST_SCOPE.get();
            String owner = scope != null ? scope.sessionId() : null;
            McpOutputStore.StoredOutputMeta meta = outputStore.put(owner, sourceTool, targetSession, safeOutput);
            retainedId = meta.outputId();
        }
        String suffix = retainedId != null
                ? "\n...[Output truncated by BoviniShell MCP guardrail at " + maxChars + " of " + safeOutput.length()
                + " chars. Full output retained as outputId=" + retainedId
                + " (TTL 10m); call bovini_output_read to paginate, tail, or grep]..."
                : "\n...[Output truncated by BoviniShell MCP guardrail at " + maxChars + " chars]...";
        return new TruncatedOutput(safeOutput.substring(0, maxChars) + suffix, true, retainedId, safeOutput.length());
    }

    /**
     * 获取当前生效的 MCP 配置快照（供工具动态开关 {@code isEnabled()} 与运行态检查复用）。
     *
     * @return 当前 {@link McpConfig}，不可用时回退默认安全配置
     */
    public McpConfig getCurrentMcpConfig() {
        return loadMcpConfig();
    }

    private McpConfig loadMcpConfig() {
        try {
            AppConfig cfg = loadConfig();
            if (cfg != null && cfg.getMcp() != null) {
                return cfg.getMcp();
            }
        } catch (Exception e) {
            log.debug("读取 MCP 配置失败，使用默认安全配置: {}", e.getMessage());
        }
        return new McpConfig();
    }

    private McpApprovalDecision promptUserApproval(McpApprovalDialog.ApprovalRequest request) {
        RequestScope scope = ACTIVE_REQUEST_SCOPE.get();
        McpCancellationToken cancelToken = scope != null ? scope.cancellationToken() : null;
        if (cancelToken != null && cancelToken.isCancelled()) {
            return McpApprovalDecision.REJECT;
        }

        ApprovalCallback cb = this.customApprovalCallback;
        if (cb != null) {
            return cb.requestApproval(request.sessionLabel(), request.toolName(), request.actionDetail());
        }
        if (GraphicsEnvironment.isHeadless() || AppConstants.isUnitTestEnvironment()) {
            // 无头测试环境未注册自定义回调时默认安全拒绝写操作，防止阻塞测试线程
            return McpApprovalDecision.REJECT;
        }
        AtomicReference<McpApprovalDecision> resultRef = new AtomicReference<>(McpApprovalDecision.REJECT);
        Window ownerWindow = resolveApprovalOwnerWindow();
        Runnable dialogTask = () -> {
            if (cancelToken != null && cancelToken.isCancelled()) {
                resultRef.set(McpApprovalDecision.REJECT);
                return;
            }
            if (ownerWindow != null && ownerWindow.isDisplayable()) {
                ownerWindow.toFront();
            }
            McpApprovalDialog dialog = new McpApprovalDialog(ownerWindow, request);
            if (cancelToken != null) {
                cancelToken.onCancel(() -> SwingUtilities.invokeLater(dialog::cancelExternally));
            }
            dialog.setVisible(true);
            resultRef.set(dialog.getDecision());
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

    private static Window resolveApprovalOwnerWindow() {
        try {
            McpSessionBridge bridge = AppContext.getService(McpSessionBridge.class);
            if (bridge != null) {
                MainWindow mw = bridge.getMainWindow();
                if (mw != null) {
                    return mw;
                }
            }
        } catch (Throwable t) {
            log.trace("解析 MCP 审批父窗口异常: {}", t.getMessage());
        }
        return null;
    }

    private String checkMutationRateAndCircuit(String sessionKey, McpConfig mcpCfg) {
        int blockLimit = mcpCfg.getConsecutiveBlockCircuitLimit();
        if (blockLimit > 0) {
            AtomicInteger counter = sessionConsecutiveBlocks.get(sessionKey);
            if (counter != null && counter.get() >= blockLimit) {
                return "Circuit breaker tripped on session [" + sessionKey + "]: "
                        + counter.get() + " consecutive blocked operations. Start a new turn or reset in BoviniShell.";
            }
        }
        int maxPerMin = mcpCfg.getMaxMutationsPerMinute();
        if (maxPerMin > 0) {
            long cutoff = System.currentTimeMillis() - 60_000L;
            Deque<Long> timestamps = sessionMutationTimestamps.computeIfAbsent(sessionKey, k -> new ConcurrentLinkedDeque<>());
            while (true) {
                Long head = timestamps.peekFirst();
                if (head == null || head >= cutoff) {
                    break;
                }
                timestamps.pollFirst();
            }
            if (timestamps.size() >= maxPerMin) {
                return "Rate limit exceeded on session [" + sessionKey + "]: maximum "
                        + maxPerMin + " mutating operations per minute allowed.";
            }
        }
        return null;
    }

    private void recordMutationEvent(String sessionKey) {
        long now = System.currentTimeMillis();
        Deque<Long> timestamps = sessionMutationTimestamps.computeIfAbsent(sessionKey, k -> new ConcurrentLinkedDeque<>());
        timestamps.addLast(now);
        long cutoff = now - 60_000L;
        while (true) {
            Long head = timestamps.peekFirst();
            if (head == null || head >= cutoff) {
                break;
            }
            timestamps.pollFirst();
        }
    }

    private void incrementConsecutiveBlocks(String sessionKey) {
        sessionConsecutiveBlocks.computeIfAbsent(sessionKey, k -> new AtomicInteger(0)).incrementAndGet();
    }

    private void resetConsecutiveBlocks(String sessionKey) {
        AtomicInteger counter = sessionConsecutiveBlocks.get(sessionKey);
        if (counter != null) {
            counter.set(0);
        }
    }

    private boolean hasValidLease(String sessionKey, String scopeKey) {
        if (scopeKey == null || scopeKey.isBlank()) {
            return false;
        }
        String composite = sessionKey + "|" + scopeKey;
        Long expireAt = approvalLeases.get(composite);
        if (expireAt == null) {
            return false;
        }
        if (expireAt <= System.currentTimeMillis()) {
            approvalLeases.remove(composite);
            return false;
        }
        return true;
    }

    private void grantLease(String sessionKey, String scopeKey, int leaseMinutes) {
        if (scopeKey == null || scopeKey.isBlank() || leaseMinutes <= 0) {
            return;
        }
        long expireAt = System.currentTimeMillis() + leaseMinutes * 60_000L;
        approvalLeases.put(sessionKey + "|" + scopeKey, expireAt);
    }

    private static String extractPathFromActionSummary(String summary) {
        if (summary == null || summary.isBlank()) {
            return "";
        }
        int space = summary.indexOf(' ');
        return space >= 0 && space < summary.length() - 1 ? summary.substring(space + 1).trim() : summary.trim();
    }

    private static String extractFileDirectoryScopeKey(String remotePath) {
        String norm = McpSensitivePathGuard.normalizePath(remotePath);
        if (norm.isEmpty()) {
            return "file:/";
        }
        int slash = norm.lastIndexOf('/');
        String dir = slash > 0 ? norm.substring(0, slash) : "/";
        return "file:" + dir;
    }

    private String resolveSessionKey(SessionConfig config, String fallbackLabel) {
        if (config != null && config.getId() != null && !config.getId().isBlank()) {
            return config.getId().trim();
        }
        return fallbackLabel;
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
