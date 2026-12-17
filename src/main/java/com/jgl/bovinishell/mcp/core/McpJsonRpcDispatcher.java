package com.jgl.bovinishell.mcp.core;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.google.gson.JsonPrimitive;
import com.google.inject.Inject;
import com.google.inject.Singleton;
import com.jgl.bovinishell.config.AppConstants;
import com.jgl.bovinishell.mcp.logging.McpOperationFileLogger;
import com.jgl.bovinishell.mcp.protocol.JsonRpcMessage;
import com.jgl.bovinishell.mcp.protocol.McpPromptSchema;
import com.jgl.bovinishell.mcp.protocol.McpResourceSchema;
import com.jgl.bovinishell.mcp.protocol.McpResourceSchema.McpResourceContent;
import com.jgl.bovinishell.mcp.protocol.McpResourceSchema.McpResourceTemplateSchema;
import com.jgl.bovinishell.mcp.protocol.McpToolSchema;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.util.List;

/**
 * MCP JSON-RPC 2.0 核心协议路由与调度器。
 * <p>
 * 负责处理标准 MCP 协议握手 (`initialize`)、心跳 (`ping`)、工具发现与调用 (`tools/list`, `tools/call`)、
 * 资源发现与读取 (`resources/list`, `resources/read`) 以及提示词模板获取 (`prompts/list`, `prompts/get`)。
 */
@Singleton
public class McpJsonRpcDispatcher {
    private static final Logger log = LoggerFactory.getLogger(McpJsonRpcDispatcher.class);

    /**
     * 单次 JSON-RPC 2.0 批处理允许的最大请求条数（有界防放大攻击）。
     */
    public static final int MAX_BATCH_SIZE = 16;

    /**
     * 原始 JSON-RPC 报文分发结果（携带握手元信息供传输层签发 {@code Mcp-Session-Id}）。
     *
     * @param responseJson              序列化后的 JSON 响应字符串（纯通知或被忽略的响应时为 null）
     * @param initializedHandshake      本次请求是否成功完成了 {@code initialize} 握手
     * @param negotiatedProtocolVersion 若为握手响应，协商生效的 MCP 协议版本号
     */
    public record DispatchOutcome(
            String responseJson,
            boolean initializedHandshake,
            String negotiatedProtocolVersion
    ) {
    }

    private final McpCapabilityRegistry registry;
    private final McpOperationFileLogger operationLogger;
    private final McpExecutionGate executionGate;

    /**
     * 通过 Guice 注入能力注册表、单门禁执行总闸与全量文件日志引擎构造协议调度器。
     *
     * @param registry        MCP 能力注册表
     * @param operationLogger MCP 按天全量输入输出文件日志引擎
     * @param executionGate   MCP 单门禁执行总闸
     */
    @Inject
    public McpJsonRpcDispatcher(McpCapabilityRegistry registry,
                                McpOperationFileLogger operationLogger,
                                McpExecutionGate executionGate) {
        this.registry = registry;
        this.operationLogger = operationLogger != null ? operationLogger : McpOperationFileLogger.getDefaultInstance();
        this.executionGate = executionGate != null ? executionGate : new McpExecutionGate(registry);
    }

    /**
     * 兼容构造器：默认挂载基于当前注册表的单门禁执行总闸。
     *
     * @param registry        MCP 能力注册表
     * @param operationLogger MCP 按天全量输入输出文件日志引擎
     */
    public McpJsonRpcDispatcher(McpCapabilityRegistry registry, McpOperationFileLogger operationLogger) {
        this(registry, operationLogger, new McpExecutionGate(registry));
    }

    /**
     * 兼容构造器：默认挂载进程级按天全量文件日志引擎与单门禁执行总闸。
     *
     * @param registry MCP 能力注册表
     */
    public McpJsonRpcDispatcher(McpCapabilityRegistry registry) {
        this(registry, McpOperationFileLogger.getDefaultInstance(), new McpExecutionGate(registry));
    }

    /**
     * 获取当前绑定的单门禁执行总闸（供传输层在会话销毁或停机时取消在途调用）。
     */
    public McpExecutionGate getExecutionGate() {
        return executionGate;
    }

    /**
     * 处理原始 JSON-RPC 字符串报文并返回序列化后的响应字符串。
     * <p>
     * 支持单条对象与 JSON-RPC 2.0 批处理数组（1..{@value #MAX_BATCH_SIZE} 条）；
     * 若输入全部为无需响应的 Notification 或客户端 response，则返回 null。
     *
     * @param rawJson  客户端发送的原始 JSON 字符串
     * @param clientId 客户端标识
     * @return 响应 JSON 字符串，或当无需响应时返回 null
     */
    public String handleRawJson(String rawJson, String clientId) {
        return handleRawJsonWithMeta(rawJson, clientId, null).responseJson();
    }

    /**
     * 处理原始 JSON-RPC 字符串报文（携带会话隔离 ID）并返回响应与握手元信息。
     *
     * @param rawJson   客户端发送的原始 JSON 字符串
     * @param clientId  客户端标识
     * @param sessionId Streamable HTTP 会话 ID（可为空）
     * @return DispatchOutcome 结果对象
     */
    public DispatchOutcome handleRawJsonWithMeta(String rawJson, String clientId, String sessionId) {
        return handleRawJsonWithMeta(rawJson, clientId, sessionId, McpProgressSink.NOOP);
    }

    /**
     * 处理原始 JSON-RPC 字符串报文（携带会话隔离 ID 与进度上报接收器）并返回响应与握手元信息。
     */
    public DispatchOutcome handleRawJsonWithMeta(String rawJson,
                                                 String clientId,
                                                 String sessionId,
                                                 McpProgressSink progressSink) {
        long startNs = System.nanoTime();
        if (rawJson == null || rawJson.isBlank()) {
            String errJson = JsonRpcMessage.gson().toJson(
                    JsonRpcMessage.createError(null, JsonRpcMessage.ERR_PARSE_ERROR, "Empty JSON payload"));
            operationLogger.logServerRpc(clientId, "parse", "-", "-", "ERROR",
                    elapsedMs(startNs), rawJson, errJson, null);
            return new DispatchOutcome(errJson, false, null);
        }
        JsonElement parsed;
        try {
            parsed = JsonParser.parseString(rawJson);
        } catch (Exception e) {
            log.warn("解析 MCP JSON-RPC 报文失败: {}", e.getMessage());
            String errJson = JsonRpcMessage.gson().toJson(
                    JsonRpcMessage.createError(null, JsonRpcMessage.ERR_PARSE_ERROR, "Invalid JSON: " + e.getMessage()));
            operationLogger.logServerRpc(clientId, "parse", "-", "-", "ERROR",
                    elapsedMs(startNs), rawJson, errJson, e);
            return new DispatchOutcome(errJson, false, null);
        }

        if (parsed.isJsonArray()) {
            return handleBatchArray(parsed.getAsJsonArray(), clientId, sessionId, rawJson, startNs);
        }

        if (!parsed.isJsonObject()) {
            String errJson = JsonRpcMessage.gson().toJson(
                    JsonRpcMessage.createError(null, JsonRpcMessage.ERR_INVALID_REQUEST, "JSON-RPC payload must be an object or batch array"));
            operationLogger.logServerRpc(clientId, "parse", "-", "-", "ERROR",
                    elapsedMs(startNs), rawJson, errJson, null);
            return new DispatchOutcome(errJson, false, null);
        }

        JsonObject requestObj = parsed.getAsJsonObject();
        McpExecutionContext baseContext = new McpExecutionContext(
                clientId, sessionId, null, new McpExecutionContext(clientId).getMcpConfig(),
                new McpCancellationToken(), progressSink);
        JsonObject responseObj = dispatchWithAudit(requestObj, baseContext, rawJson);
        if (responseObj == null) {
            return new DispatchOutcome(null, false, null);
        }
        String negotiatedVersion = extractNegotiatedProtocolVersion(requestObj, responseObj);
        return new DispatchOutcome(
                JsonRpcMessage.gson().toJson(responseObj),
                negotiatedVersion != null,
                negotiatedVersion
        );
    }

    private DispatchOutcome handleBatchArray(JsonArray batch,
                                             String clientId,
                                             String sessionId,
                                             String rawJson,
                                             long startNs) {
        if (batch.isEmpty() || batch.size() > MAX_BATCH_SIZE) {
            String errMsg = batch.isEmpty()
                    ? "JSON-RPC batch array must not be empty"
                    : "JSON-RPC batch exceeds maximum size of " + MAX_BATCH_SIZE;
            String errJson = JsonRpcMessage.gson().toJson(
                    JsonRpcMessage.createError(null, JsonRpcMessage.ERR_INVALID_REQUEST, errMsg));
            operationLogger.logServerRpc(clientId, "batch", "-", "-", "ERROR",
                    elapsedMs(startNs), rawJson, errJson, null);
            return new DispatchOutcome(errJson, false, null);
        }

        JsonArray responses = new JsonArray();
        String negotiatedVersion = null;
        for (JsonElement element : batch) {
            if (element == null || !element.isJsonObject()) {
                responses.add(JsonRpcMessage.createError(
                        null, JsonRpcMessage.ERR_INVALID_REQUEST, "Each batch item must be a JSON-RPC object"));
                continue;
            }
            JsonObject reqObj = element.getAsJsonObject();
            String itemRaw = JsonRpcMessage.gson().toJson(reqObj);
            McpExecutionContext itemCtx = new McpExecutionContext(
                    clientId, sessionId, null, new McpExecutionContext(clientId).getMcpConfig(), new McpCancellationToken());
            JsonObject respObj = dispatchWithAudit(reqObj, itemCtx, itemRaw);
            if (respObj != null) {
                responses.add(respObj);
                if (negotiatedVersion == null) {
                    negotiatedVersion = extractNegotiatedProtocolVersion(reqObj, respObj);
                }
            }
        }
        if (responses.isEmpty()) {
            return new DispatchOutcome(null, false, null);
        }
        return new DispatchOutcome(
                JsonRpcMessage.gson().toJson(responses),
                negotiatedVersion != null,
                negotiatedVersion
        );
    }

    private static String extractNegotiatedProtocolVersion(JsonObject requestObj, JsonObject responseObj) {
        if (requestObj == null || responseObj == null || !responseObj.has("result") || !responseObj.get("result").isJsonObject()) {
            return null;
        }
        String method = requestObj.has("method") && !requestObj.get("method").isJsonNull()
                ? requestObj.get("method").getAsString()
                : null;
        if (!"initialize".equals(method)) {
            return null;
        }
        JsonObject result = responseObj.getAsJsonObject("result");
        return result.has("protocolVersion") && !result.get("protocolVersion").isJsonNull()
                ? result.get("protocolVersion").getAsString()
                : AppConstants.MCP_PROTOCOL_VERSION;
    }

    /**
     * 路由并执行单条 JSON-RPC 请求对象。
     *
     * @param request 请求 JsonObject
     * @param context 执行上下文
     * @return 响应 JsonObject（若为单向通知则返回 null）
     */
    public JsonObject dispatch(JsonObject request, McpExecutionContext context) {
        String rawInput = request != null ? JsonRpcMessage.gson().toJson(request) : "null";
        return dispatchWithAudit(request, context, rawInput);
    }

    private JsonObject dispatchWithAudit(JsonObject request, McpExecutionContext context, String rawInput) {
        long startNs = System.nanoTime();
        String clientId = (context != null && context.getClientId() != null) ? context.getClientId() : "unknown";
        McpOperationFileLogger.CorrelationContext previousCorrelation = McpOperationFileLogger.currentCorrelation();
        operationLogger.beginCorrelation();
        try {
            if (request == null) {
                JsonObject errObj = JsonRpcMessage.createError(null, JsonRpcMessage.ERR_INVALID_REQUEST, "Request object is null");
                operationLogger.logServerRpc(clientId, "-", "-", "-", "ERROR",
                        elapsedMs(startNs), rawInput, JsonRpcMessage.gson().toJson(errObj), null);
                return errObj;
            }
            JsonElement id = request.get("id");
            if (id != null && !id.isJsonNull() && !isValidRpcId(id)) {
                JsonObject errObj = JsonRpcMessage.createError(null, JsonRpcMessage.ERR_INVALID_REQUEST,
                        "JSON-RPC 'id' must be a string or number");
                operationLogger.logServerRpc(clientId, "-", "-", "-", "ERROR",
                        elapsedMs(startNs), rawInput, JsonRpcMessage.gson().toJson(errObj), null);
                return errObj;
            }
            String rpcId = McpOperationFileLogger.stringifyId(id);
            String method = request.has("method") && !request.get("method").isJsonNull()
                    ? request.get("method").getAsString()
                    : null;
            if (method == null || method.isBlank()) {
                // 客户端发来的 JSON-RPC response（无 method 且带 result/error）按规范静默忽略
                if (request.has("result") || request.has("error")) {
                    log.debug("忽略客户端发来的 JSON-RPC response (id={})", rpcId);
                    return null;
                }
                JsonObject errObj = JsonRpcMessage.createError(id, JsonRpcMessage.ERR_INVALID_REQUEST, "Missing 'method' field");
                operationLogger.logServerRpc(clientId, "-", "-", rpcId, "ERROR",
                        elapsedMs(startNs), rawInput, JsonRpcMessage.gson().toJson(errObj), null);
                return errObj;
            }

            JsonObject params = (request.has("params") && request.get("params").isJsonObject())
                    ? request.getAsJsonObject("params")
                    : new JsonObject();
            String target = McpOperationFileLogger.extractTarget(method, params);

            // 处理单向通知（如 notifications/initialized 或 notifications/cancelled）
            if (id == null || id.isJsonNull() || method.startsWith("notifications/")) {
                if ("notifications/cancelled".equals(method)) {
                    handleCancelledNotification(params, context);
                } else {
                    log.debug("收到 MCP 客户端通知: {}", method);
                }
                operationLogger.logServerRpc(clientId, method, target, rpcId, "NOTIFICATION",
                        elapsedMs(startNs), rawInput, "<no-response (notification)>", null);
                return null;
            }

            McpExecutionContext requestContext = context != null
                    ? context.withRequest(rpcId, context.getCancellationToken())
                    : new McpExecutionContext(clientId, null, rpcId, new McpExecutionContext(clientId).getMcpConfig(), new McpCancellationToken());

            try {
                JsonObject responseObj = switch (method) {
                    case "initialize" -> handleInitialize(id, params);
                    case "ping" -> JsonRpcMessage.createResult(id, new JsonObject());
                    case "tools/list" -> handleToolsList(id);
                    case "tools/call" -> handleToolsCall(id, params, requestContext);
                    case "resources/list" -> handleResourcesList(id);
                    case "resources/templates/list" -> handleResourceTemplatesList(id);
                    case "resources/read" -> handleResourcesRead(id, params, requestContext);
                    case "prompts/list" -> handlePromptsList(id);
                    case "prompts/get" -> handlePromptsGet(id, params, requestContext);
                    default -> JsonRpcMessage.createError(
                            id, JsonRpcMessage.ERR_METHOD_NOT_FOUND, "Unsupported MCP method: " + method);
                };
                String status = McpOperationFileLogger.resolveResponseStatus(responseObj);
                String fullOutput = responseObj != null ? JsonRpcMessage.gson().toJson(responseObj) : "<no-response>";
                operationLogger.logServerRpc(clientId, method, target, rpcId, status,
                        elapsedMs(startNs), rawInput, fullOutput, null);
                return responseObj;
            } catch (Exception e) {
                log.error("执行 MCP 方法 [{}] 发生异常: {}", method, e.getMessage(), e);
                JsonObject errObj = JsonRpcMessage.createError(
                        id, JsonRpcMessage.ERR_INTERNAL_ERROR, "Internal server error: " + e.getMessage());
                operationLogger.logServerRpc(clientId, method, target, rpcId, "ERROR",
                        elapsedMs(startNs), rawInput, JsonRpcMessage.gson().toJson(errObj), e);
                return errObj;
            }
        } finally {
            McpOperationFileLogger.endCorrelation(previousCorrelation);
        }
    }

    private static long elapsedMs(long startNs) {
        return Math.max(0L, (System.nanoTime() - startNs) / 1_000_000L);
    }

    private void handleCancelledNotification(JsonObject params, McpExecutionContext context) {
        if (params == null || !params.has("requestId") || params.get("requestId").isJsonNull()) {
            return;
        }
        String reqId = McpOperationFileLogger.stringifyId(params.get("requestId"));
        String reason = params.has("reason") && !params.get("reason").isJsonNull()
                ? params.get("reason").getAsString()
                : "Cancelled by client notification";
        String sessionId = context != null ? context.getSessionId() : null;
        int cancelled = executionGate.cancelRequest(sessionId, reqId, reason);
        log.debug("处理 notifications/cancelled (sessionId={}, requestId={}, cancelled={}): {}",
                sessionId, reqId, cancelled, reason);
    }

    private static boolean isValidRpcId(JsonElement id) {
        if (!id.isJsonPrimitive()) {
            return false;
        }
        JsonPrimitive prim = id.getAsJsonPrimitive();
        return prim.isString() || prim.isNumber();
    }

    /**
     * 根据客户端声明的协议版本协商双方共同支持的 MCP 版本（兼容 2025-06-18 / 2025-03-26 / 2024-11-05）。
     */
    public static String negotiateProtocolVersion(String requestedVersion) {
        if (requestedVersion != null && !requestedVersion.isBlank()) {
            String trimmed = requestedVersion.trim();
            if (AppConstants.MCP_SUPPORTED_PROTOCOL_VERSIONS.contains(trimmed)) {
                return trimmed;
            }
        }
        return AppConstants.MCP_PROTOCOL_VERSION;
    }

    private JsonObject handleInitialize(JsonElement id, JsonObject params) {
        String requestedProtocol = params.has("protocolVersion") && !params.get("protocolVersion").isJsonNull()
                ? params.get("protocolVersion").getAsString()
                : null;
        String negotiatedProtocol = negotiateProtocolVersion(requestedProtocol);

        JsonObject result = new JsonObject();
        result.addProperty("protocolVersion", negotiatedProtocol);

        JsonObject capabilities = new JsonObject();
        capabilities.add("tools", new JsonObject());
        capabilities.add("resources", new JsonObject());
        capabilities.add("prompts", new JsonObject());
        result.add("capabilities", capabilities);

        JsonObject serverInfo = new JsonObject();
        serverInfo.addProperty("name", "BoviniShell-MCP-Server");
        serverInfo.addProperty("version", AppConstants.APP_VERSION);
        result.add("serverInfo", serverInfo);

        return JsonRpcMessage.createResult(id, result);
    }

    private JsonObject handleToolsList(JsonElement id) {
        JsonObject result = new JsonObject();
        JsonArray toolsArray = new JsonArray();
        List<McpToolSchema> schemas = registry.listTools();
        for (McpToolSchema schema : schemas) {
            toolsArray.add(schema.toJson());
        }
        result.add("tools", toolsArray);
        return JsonRpcMessage.createResult(id, result);
    }

    private JsonObject handleToolsCall(JsonElement id, JsonObject params, McpExecutionContext context) {
        String toolName = params.has("name") && !params.get("name").isJsonNull()
                ? params.get("name").getAsString()
                : null;
        if (toolName == null || toolName.isBlank()) {
            return JsonRpcMessage.createError(id, JsonRpcMessage.ERR_INVALID_PARAMS, "Missing tool 'name'");
        }
        JsonObject arguments;
        if (params.has("arguments") && !params.get("arguments").isJsonNull()) {
            if (!params.get("arguments").isJsonObject()) {
                return JsonRpcMessage.createError(id, JsonRpcMessage.ERR_INVALID_PARAMS, "Tool 'arguments' must be a JSON object");
            }
            arguments = params.getAsJsonObject("arguments");
        } else {
            arguments = new JsonObject();
        }

        McpExecutionGate.ToolExecutionOutcome outcome = executionGate.executeTool(toolName, arguments, context);
        if (outcome.protocolError()) {
            return JsonRpcMessage.createError(id, outcome.errorCode(), outcome.errorMessage());
        }
        return JsonRpcMessage.createResult(id, outcome.callResult().toJson());
    }

    private JsonObject handleResourcesList(JsonElement id) {
        JsonObject result = new JsonObject();
        JsonArray resourcesArray = new JsonArray();
        List<McpResourceSchema> resources = registry.listResources();
        for (McpResourceSchema res : resources) {
            resourcesArray.add(res.toJson());
        }
        result.add("resources", resourcesArray);
        return JsonRpcMessage.createResult(id, result);
    }

    private JsonObject handleResourceTemplatesList(JsonElement id) {
        JsonObject result = new JsonObject();
        JsonArray templatesArray = new JsonArray();
        List<McpResourceTemplateSchema> templates = registry.listResourceTemplates();
        for (McpResourceTemplateSchema tpl : templates) {
            templatesArray.add(tpl.toJson());
        }
        result.add("resourceTemplates", templatesArray);
        return JsonRpcMessage.createResult(id, result);
    }

    private JsonObject handleResourcesRead(JsonElement id, JsonObject params, McpExecutionContext context) {
        String uri = params.has("uri") && !params.get("uri").isJsonNull()
                ? params.get("uri").getAsString()
                : null;
        McpExecutionGate.ResourceReadOutcome outcome = executionGate.readResource(uri, context);
        if (outcome.protocolError()) {
            return JsonRpcMessage.createError(id, outcome.errorCode(), outcome.errorMessage());
        }
        McpResourceContent content = outcome.content();
        return JsonRpcMessage.createResult(id, content.toReadResultJson());
    }

    private JsonObject handlePromptsList(JsonElement id) {
        JsonObject result = new JsonObject();
        JsonArray promptsArray = new JsonArray();
        List<McpPromptSchema> prompts = registry.listPrompts();
        for (McpPromptSchema prompt : prompts) {
            promptsArray.add(prompt.toJson());
        }
        result.add("prompts", promptsArray);
        return JsonRpcMessage.createResult(id, result);
    }

    private JsonObject handlePromptsGet(JsonElement id, JsonObject params, McpExecutionContext context) {
        String name = params.has("name") && !params.get("name").isJsonNull()
                ? params.get("name").getAsString()
                : null;
        if (name == null || name.isBlank()) {
            return JsonRpcMessage.createError(id, JsonRpcMessage.ERR_INVALID_PARAMS, "Missing prompt 'name'");
        }
        McpPromptProvider provider = registry.getPromptProvider(name);
        if (provider == null) {
            return JsonRpcMessage.createError(id, JsonRpcMessage.ERR_INVALID_PARAMS, "Prompt not found: " + name);
        }
        JsonObject arguments = (params.has("arguments") && params.get("arguments").isJsonObject())
                ? params.getAsJsonObject("arguments")
                : new JsonObject();
        JsonObject promptResult = provider.buildPromptResult(arguments, context);
        return JsonRpcMessage.createResult(id, promptResult);
    }
}
