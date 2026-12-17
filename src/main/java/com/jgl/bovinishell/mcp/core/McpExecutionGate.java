package com.jgl.bovinishell.mcp.core;

import com.google.gson.JsonObject;
import com.google.inject.Inject;
import com.google.inject.Singleton;
import com.jgl.bovinishell.mcp.protocol.JsonRpcMessage;
import com.jgl.bovinishell.mcp.protocol.McpResourceSchema.McpResourceContent;
import com.jgl.bovinishell.mcp.protocol.McpToolSchema.McpToolCallResult;
import com.jgl.bovinishell.mcp.security.McpSecretRedactor;
import com.jgl.bovinishell.mcp.security.McpSecurityGateway;
import com.jgl.bovinishell.mcp.security.McpSecurityPolicy;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicInteger;

/**
 * MCP 单门禁统一执行总闸 ({@code McpExecutionGate})。
 * <p>
 * 收敛所有 {@code tools/call} 与 {@code resources/read} 的入口治理：
 * <ol>
 *     <li>通过 {@link McpCapabilityRegistry#snapshotEnabledTools()} 强制校验工具存在且处于启用白名单（禁用即返回 {@code -32602}）</li>
 *     <li>前置执行全局 {@link McpSecurityPolicy} 策略闸门（{@code READ_ONLY} 下阻断非只读工具类，杜绝单个工具漏检）</li>
 *     <li>对工具与资源执行实施故障隔离（捕获非预期 {@link Throwable} 转为受控工具错误，防止打挂服务端）</li>
 *     <li>对所有 {@code resources/read} 文本输出统一施加凭据脱敏与安全截断，封堵资源通道绕过脱敏的盲区</li>
 * </ol>
 */
@Singleton
public class McpExecutionGate {
    private static final Logger log = LoggerFactory.getLogger(McpExecutionGate.class);

    /**
     * 工具调用单门禁执行结果封装。
     *
     * @param protocolError 是否为 JSON-RPC 协议级错误（如未知或已禁用工具）
     * @param errorCode     协议错误码（仅当 {@code protocolError=true} 时有效）
     * @param errorMessage  协议错误描述
     * @param callResult    工具级执行结果（当 {@code protocolError=false} 时非空）
     */
    public record ToolExecutionOutcome(
            boolean protocolError,
            int errorCode,
            String errorMessage,
            McpToolCallResult callResult
    ) {
        public static ToolExecutionOutcome protocolError(int code, String message) {
            return new ToolExecutionOutcome(true, code, message, null);
        }

        public static ToolExecutionOutcome result(McpToolCallResult callResult) {
            return new ToolExecutionOutcome(false, 0, null,
                    callResult != null ? callResult : McpToolCallResult.error("Tool returned null result"));
        }
    }

    /**
     * 资源读取单门禁执行结果封装。
     *
     * @param protocolError 是否为 JSON-RPC 协议级错误（如未知 URI）
     * @param errorCode     协议错误码
     * @param errorMessage  协议错误描述
     * @param content       经过脱敏与长度护栏处理后的资源内容
     */
    public record ResourceReadOutcome(
            boolean protocolError,
            int errorCode,
            String errorMessage,
            McpResourceContent content
    ) {
        public static ResourceReadOutcome protocolError(int code, String message) {
            return new ResourceReadOutcome(true, code, message, null);
        }

        public static ResourceReadOutcome success(McpResourceContent content) {
            return new ResourceReadOutcome(false, 0, null, content);
        }
    }

    /**
     * 单个在途工具调用的运行时登记元数据（支持定向取消、会话清理、策略降级强杀与可观测性）。
     */
    private record InFlightCall(
            String callKey,
            String sessionId,
            String rpcId,
            String toolName,
            McpToolKind toolKind,
            McpCancellationToken cancellationToken,
            long startedAtMs
    ) {
    }

    private final McpCapabilityRegistry registry;
    private final McpSecurityGateway securityGateway;
    private final Map<String, InFlightCall> inFlightCalls = new ConcurrentHashMap<>();
    private final AtomicInteger inFlightCount = new AtomicInteger(0);

    /**
     * 通过 Guice 注入能力注册表与安全网关构造单门禁执行器。
     *
     * @param registry        MCP 能力注册表
     * @param securityGateway MCP 安全网关
     */
    @Inject
    public McpExecutionGate(McpCapabilityRegistry registry, McpSecurityGateway securityGateway) {
        this.registry = registry;
        this.securityGateway = securityGateway;
        if (this.securityGateway != null) {
            this.securityGateway.addPolicyDowngradeListener(this::cancelCallsExceedingPolicy);
        }
    }

    /**
     * 兼容构造器（供无容器轻量化测试直接构建）。
     *
     * @param registry MCP 能力注册表
     */
    public McpExecutionGate(McpCapabilityRegistry registry) {
        this(registry, null);
    }

    /**
     * 获取当前正在执行的在途工具调用数量。
     */
    public int getInFlightCount() {
        return inFlightCount.get();
    }

    /**
     * 根据会话 ID 与 JSON-RPC 请求 ID 取消正在执行的单个在途调用（响应 {@code notifications/cancelled}）。
     *
     * @param sessionId 会话 ID（可为空）
     * @param rpcId     JSON-RPC 请求 ID 字符串
     * @param reason    取消原因
     * @return 命中并触发取消的调用数量
     */
    public int cancelRequest(String sessionId, String rpcId, String reason) {
        if (rpcId == null || rpcId.isBlank()) {
            return 0;
        }
        String targetRpcId = rpcId.trim();
        String targetSession = (sessionId != null && !sessionId.isBlank()) ? sessionId.trim() : null;
        int count = 0;
        for (InFlightCall call : inFlightCalls.values()) {
            if (targetRpcId.equals(call.rpcId())
                    && (targetSession == null || targetSession.equals(call.sessionId()))) {
                if (call.cancellationToken().cancel(reason != null ? reason : "Cancelled by client")) {
                    count++;
                }
            }
        }
        return count;
    }

    /**
     * 取消归属于指定 MCP 会话的全部在途调用（如客户端发送 {@code DELETE /mcp} 关闭会话）。
     */
    public int cancelSessionCalls(String sessionId, String reason) {
        if (sessionId == null || sessionId.isBlank()) {
            return 0;
        }
        String targetSession = sessionId.trim();
        int count = 0;
        for (InFlightCall call : inFlightCalls.values()) {
            if (targetSession.equals(call.sessionId())) {
                if (call.cancellationToken().cancel(reason != null ? reason : "Session closed")) {
                    count++;
                }
            }
        }
        return count;
    }

    /**
     * 取消全部在途调用（用于服务端优雅停机）。
     */
    public int cancelAllInFlight(String reason) {
        int count = 0;
        for (InFlightCall call : inFlightCalls.values()) {
            if (call.cancellationToken().cancel(reason != null ? reason : "MCP server shutting down")) {
                count++;
            }
        }
        return count;
    }

    /**
     * 当安全策略降级（例如 {@code AUTO_APPROVE -> READ_ONLY}）时，立即取消不再符合新策略的在途非只读调用。
     */
    public int cancelCallsExceedingPolicy(McpSecurityPolicy newPolicy) {
        if (newPolicy == null) {
            return 0;
        }
        int count = 0;
        for (InFlightCall call : inFlightCalls.values()) {
            if (call.toolKind() != McpToolKind.READ) {
                if (call.cancellationToken().cancel("Cancelled due to MCP security policy downgrade to " + newPolicy.name())) {
                    count++;
                }
            }
        }
        return count;
    }

    /**
     * 通过单门禁执行指定 MCP 工具。
     *
     * @param toolName  工具名称
     * @param arguments 请求参数（可为 null，自动归一为空对象）
     * @param context   执行上下文
     * @return 单门禁执行结果
     */
    public ToolExecutionOutcome executeTool(String toolName, JsonObject arguments, McpExecutionContext context) {
        if (toolName == null || toolName.isBlank()) {
            return ToolExecutionOutcome.protocolError(JsonRpcMessage.ERR_INVALID_PARAMS, "Missing tool 'name'");
        }

        // 1. 从不可变启用快照查找工具：未注册或 isEnabled()==false 均按 MCP 规范返回 -32602
        McpCapabilityRegistry.ToolCatalogSnapshot catalog = registry.snapshotEnabledTools();
        McpToolHandler handler = catalog.allowedHandlers().get(toolName);
        if (handler == null) {
            return ToolExecutionOutcome.protocolError(
                    JsonRpcMessage.ERR_INVALID_PARAMS, "Unknown or disabled tool: " + toolName);
        }

        // 2. 全局策略前置守卫（Fail-Closed）：防止工具实现遗漏策略校验
        McpSecurityPolicy globalPolicy = resolveGlobalPolicy(context);
        McpToolKind kind = handler.getToolKind() != null ? handler.getToolKind() : McpToolKind.EXEC;
        if (globalPolicy == McpSecurityPolicy.READ_ONLY && isBlockedInReadOnlyMode(kind)) {
            String reason = "Blocked by MCP READ_ONLY policy: tool [" + toolName
                    + "] (" + kind.name() + ") is not permitted in READ_ONLY mode.";
            if (securityGateway != null) {
                securityGateway.recordAudit(toolName, "Gate", "[READ_ONLY_GATE] " + toolName, "BLOCKED", 0L);
            }
            return ToolExecutionOutcome.result(McpToolCallResult.error(reason));
        }

        JsonObject safeArgs = arguments != null ? arguments : new JsonObject();
        McpExecutionContext safeContext = context != null ? context : new McpExecutionContext("mcp-client");
        McpCancellationToken cancelToken = safeContext.getCancellationToken();
        if (cancelToken.isCancelled()) {
            return ToolExecutionOutcome.result(
                    McpToolCallResult.error("Tool call cancelled before execution: " + cancelToken.getCancelReason()));
        }

        // 3. 登记在途调用并绑定线程隔离域（支持 notifications/cancelled、会话关闭、策略降级强杀与故障隔离）
        String callKey = UUID.randomUUID().toString();
        InFlightCall inFlight = new InFlightCall(
                callKey,
                safeContext.getSessionId(),
                safeContext.getRpcId(),
                toolName,
                kind,
                cancelToken,
                System.currentTimeMillis()
        );
        inFlightCalls.put(callKey, inFlight);
        inFlightCount.incrementAndGet();
        McpSecurityGateway.RequestScope previousScope =
                McpSecurityGateway.pushRequestScope(safeContext.getSessionId(), cancelToken);

        long start = System.currentTimeMillis();
        try {
            McpToolCallResult result = handler.execute(safeArgs, safeContext);
            if (cancelToken.isCancelled() && (result == null || !result.isError())) {
                return ToolExecutionOutcome.result(
                        McpToolCallResult.error("Tool execution cancelled: " + cancelToken.getCancelReason()));
            }
            return ToolExecutionOutcome.result(result);
        } catch (Throwable t) {
            long elapsed = System.currentTimeMillis() - start;
            log.error("MCP 单门禁捕获工具 [{}] 未处理异常: {}", toolName, t.getMessage(), t);
            if (securityGateway != null) {
                securityGateway.recordAudit(toolName, "Gate",
                        "[FAULT_ISOLATION] " + t.getClass().getSimpleName() + ": " + t.getMessage(),
                        "ERROR", elapsed);
            }
            return ToolExecutionOutcome.result(
                    McpToolCallResult.error("Tool execution failed (" + t.getClass().getSimpleName() + "): "
                            + (t.getMessage() != null ? t.getMessage() : "unexpected error")));
        } finally {
            McpSecurityGateway.popRequestScope(previousScope);
            inFlightCalls.remove(callKey);
            inFlightCount.decrementAndGet();
        }
    }

    /**
     * 通过单门禁读取指定 MCP Resource，并对文本内容强制施加凭据脱敏与安全截断。
     *
     * @param uri     资源 URI
     * @param context 执行上下文
     * @return 单门禁资源读取结果
     */
    public ResourceReadOutcome readResource(String uri, McpExecutionContext context) {
        if (uri == null || uri.isBlank()) {
            return ResourceReadOutcome.protocolError(JsonRpcMessage.ERR_INVALID_PARAMS, "Missing resource 'uri'");
        }
        McpResourceProvider provider = registry.findResourceProvider(uri);
        if (provider == null) {
            return ResourceReadOutcome.protocolError(JsonRpcMessage.ERR_INVALID_PARAMS, "Resource not found: " + uri);
        }

        McpExecutionContext safeContext = context != null ? context : new McpExecutionContext("mcp-client");
        try {
            McpResourceContent raw = provider.readResource(uri, safeContext);
            if (raw == null) {
                return ResourceReadOutcome.protocolError(JsonRpcMessage.ERR_INTERNAL_ERROR, "Resource returned null: " + uri);
            }
            String safeText = sanitizeResourceText(raw.text());
            return ResourceReadOutcome.success(new McpResourceContent(raw.uri(), raw.mimeType(), safeText));
        } catch (Throwable t) {
            log.error("MCP 单门禁读取资源 [{}] 异常: {}", uri, t.getMessage(), t);
            return ResourceReadOutcome.protocolError(
                    JsonRpcMessage.ERR_INTERNAL_ERROR, "Failed to read resource: " + t.getMessage());
        }
    }

    private String sanitizeResourceText(String rawText) {
        if (rawText == null || rawText.isEmpty()) {
            return rawText == null ? "" : rawText;
        }
        if (securityGateway != null) {
            return securityGateway.truncateOutput(rawText);
        }
        return McpSecretRedactor.redact(rawText);
    }

    private McpSecurityPolicy resolveGlobalPolicy(McpExecutionContext context) {
        if (securityGateway != null) {
            return securityGateway.resolveEffectivePolicy(null);
        }
        if (context != null && context.getMcpConfig() != null) {
            return McpSecurityPolicy.fromString(context.getMcpConfig().getSecurityPolicy());
        }
        return McpSecurityPolicy.GUARDED;
    }

    private static boolean isBlockedInReadOnlyMode(McpToolKind kind) {
        return kind == McpToolKind.PTY_INPUT
                || kind == McpToolKind.SESSION_MUTATE
                || kind == McpToolKind.LOCAL_WRITE;
    }
}
