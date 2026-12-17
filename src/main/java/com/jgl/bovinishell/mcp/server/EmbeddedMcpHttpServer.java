package com.jgl.bovinishell.mcp.server;

import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.google.inject.Inject;
import com.google.inject.Singleton;
import com.jgl.bovinishell.config.AppConfig;
import com.jgl.bovinishell.config.AppConstants;
import com.jgl.bovinishell.config.I18nKeys;
import com.jgl.bovinishell.config.McpConfig;
import com.jgl.bovinishell.core.AppContext;
import com.jgl.bovinishell.core.AppExecutors;
import com.jgl.bovinishell.core.EventBusManager;
import com.jgl.bovinishell.core.event.AppConfigChangedEvent;
import com.jgl.bovinishell.core.event.McpServerStateEvent;
import com.jgl.bovinishell.exception.ErrorCode;
import com.jgl.bovinishell.exception.ServerException;
import com.jgl.bovinishell.mcp.core.McpJsonRpcDispatcher;
import com.jgl.bovinishell.mcp.core.McpProgressSink;
import com.jgl.bovinishell.mcp.core.McpSessionRegistry;
import com.jgl.bovinishell.mcp.job.McpBackgroundJobManager;
import com.jgl.bovinishell.mcp.logging.McpOperationFileLogger;
import com.jgl.bovinishell.mcp.protocol.JsonRpcMessage;
import com.jgl.bovinishell.mcp.security.McpSecurityGateway;
import com.jgl.bovinishell.mcp.store.McpOutputStore;
import com.jgl.bovinishell.repository.ConfigRepository;
import com.sun.net.httpserver.HttpExchange;
import com.sun.net.httpserver.HttpServer;
import com.jgl.bovinishell.utils.I18nUtils;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.BindException;
import java.net.InetSocketAddress;
import java.net.URI;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.Collections;
import java.util.HashMap;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.Executors;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.locks.ReentrantLock;

/**
 * 本地嵌入式 MCP HTTP/SSE 服务器 (`EmbeddedMcpHttpServer`)。
 * <p>
 * 基于 JDK 21 原生 {@link HttpServer} 与虚拟线程执行器构建，严格仅绑定本地回环地址 `127.0.0.1`，
 * 同时兼容 MCP 最新的 **Streamable HTTP (`POST /mcp`)** 与经典 **HTTP+SSE (`GET /sse` + `POST /message`)** 传输协议。
 */
@Singleton
public class EmbeddedMcpHttpServer {
    private static final Logger log = LoggerFactory.getLogger(EmbeddedMcpHttpServer.class);

    private static final class SseStreamHolder {
        final OutputStream outputStream;
        final ReentrantLock writeLock = new ReentrantLock();

        SseStreamHolder(OutputStream outputStream) {
            this.outputStream = outputStream;
        }
    }

    private final McpJsonRpcDispatcher dispatcher;
    private final ConfigRepository configRepository;
    private final McpOperationFileLogger operationLogger;
    private final McpSecurityGateway securityGateway;
    private final McpSessionRegistry sessionRegistry;
    private final McpOutputStore outputStore;
    private final McpBackgroundJobManager jobManager;
    private final Map<String, SseStreamHolder> activeSseStreams = new ConcurrentHashMap<>();
    private final ReentrantLock lifecycleLock = new ReentrantLock();

    private HttpServer httpServer;
    private volatile boolean running = false;
    private volatile int activePort = AppConstants.DEFAULT_MCP_PORT;
    private volatile String lastErrorMessage = null;
    private volatile int failedPort = 0;

    private ScheduledExecutorService heartbeatExecutor;
    private static final int SSE_HEARTBEAT_INTERVAL_SECONDS = 15;
    private static final int MAX_SSE_STREAMS = 64;
    private static final byte[] SSE_PING_FRAME = ": ping\n\n".getBytes(StandardCharsets.UTF_8);

    /**
     * 构造嵌入式 MCP HTTP 服务器并订阅全局配置热更新事件。
     *
     * @param dispatcher       JSON-RPC 核心路由调度器
     * @param eventBusManager  全局事件总线管理器
     * @param configRepository 配置仓储
     * @param operationLogger  MCP 按天全量文件日志记录器
     * @param securityGateway  MCP 安全网关
     * @param sessionRegistry  Streamable HTTP 有界会话注册表
     */
    @Inject
    public EmbeddedMcpHttpServer(McpJsonRpcDispatcher dispatcher,
                                 EventBusManager eventBusManager,
                                 ConfigRepository configRepository,
                                 McpOperationFileLogger operationLogger,
                                 McpSecurityGateway securityGateway,
                                 McpSessionRegistry sessionRegistry,
                                 McpOutputStore outputStore,
                                 McpBackgroundJobManager jobManager) {
        this.dispatcher = dispatcher;
        this.configRepository = configRepository;
        this.operationLogger = operationLogger != null ? operationLogger : McpOperationFileLogger.getDefaultInstance();
        this.securityGateway = securityGateway;
        this.sessionRegistry = sessionRegistry != null ? sessionRegistry : new McpSessionRegistry();
        this.outputStore = outputStore;
        this.jobManager = jobManager;
        if (eventBusManager != null) {
            eventBusManager.doSubscribe(AppConfigChangedEvent.class, event -> {
                if (event != null && event.getConfig() != null && event.getConfig().getMcp() != null) {
                    syncWithConfig(event.getConfig().getMcp());
                }
            }, EventBusManager.ThreadMode.MAIN);
        }
    }

    public EmbeddedMcpHttpServer(McpJsonRpcDispatcher dispatcher,
                                 EventBusManager eventBusManager,
                                 ConfigRepository configRepository,
                                 McpOperationFileLogger operationLogger,
                                 McpSecurityGateway securityGateway,
                                 McpSessionRegistry sessionRegistry) {
        this(dispatcher, eventBusManager, configRepository, operationLogger, securityGateway, sessionRegistry, null, null);
    }

    public EmbeddedMcpHttpServer(McpJsonRpcDispatcher dispatcher,
                                 EventBusManager eventBusManager,
                                 ConfigRepository configRepository,
                                 McpOperationFileLogger operationLogger,
                                 McpSecurityGateway securityGateway) {
        this(dispatcher, eventBusManager, configRepository, operationLogger, securityGateway, new McpSessionRegistry());
    }

    public EmbeddedMcpHttpServer(McpJsonRpcDispatcher dispatcher,
                                 EventBusManager eventBusManager,
                                 ConfigRepository configRepository,
                                 McpOperationFileLogger operationLogger) {
        this(dispatcher, eventBusManager, configRepository, operationLogger, null);
    }

    public EmbeddedMcpHttpServer(McpJsonRpcDispatcher dispatcher,
                                 EventBusManager eventBusManager,
                                 ConfigRepository configRepository) {
        this(dispatcher, eventBusManager, configRepository, McpOperationFileLogger.getDefaultInstance());
    }

    public EmbeddedMcpHttpServer(McpJsonRpcDispatcher dispatcher, EventBusManager eventBusManager) {
        this(dispatcher, eventBusManager, null, McpOperationFileLogger.getDefaultInstance());
    }

    /**
     * 根据持久化的 {@link McpConfig} 状态同步启动、重启或停止服务。
     *
     * @param config MCP 配置对象
     */
    public void syncWithConfig(McpConfig config) {
        if (config == null) {
            return;
        }
        lifecycleLock.lock();
        try {
            if (config.isEnabled()) {
                int targetPort = config.getPort();
                if (!running) {
                    try {
                        startInternal(targetPort);
                    } catch (ServerException e) {
                        log.error("启动嵌入式 MCP Server 失败 (端口 {}): {}", targetPort, e.getMessage());
                    }
                } else if (activePort != targetPort) {
                    stopInternal();
                    try {
                        startInternal(targetPort);
                    } catch (ServerException e) {
                        log.error("切换端口重启嵌入式 MCP Server 失败 (端口 {}): {}", targetPort, e.getMessage());
                    }
                }
            } else if (running) {
                stopInternal();
            }
        } finally {
            lifecycleLock.unlock();
        }
    }

    /**
     * 在指定本地回环端口启动嵌入式 MCP Server（传入 0 表示由操作系统分配随机空闲端口，便于单元测试）。
     *
     * @param port 监听端口（1024~65535，或 0 用于测试）
     * @throws ServerException 当端口占用或绑定失败时抛出
     */
    public void start(int port) throws ServerException {
        lifecycleLock.lock();
        try {
            startInternal(port);
        } finally {
            lifecycleLock.unlock();
        }
    }

    private void startInternal(int port) throws ServerException {
        if (running) {
            stopInternal();
        }
        try {
            InetSocketAddress bindAddr = new InetSocketAddress(AppConstants.DEFAULT_MCP_HOST, port);
            httpServer = HttpServer.create(bindAddr, 0);
            httpServer.setExecutor(AppExecutors.virtualExecutor());

            httpServer.createContext("/mcp", this::handleStreamableHttp);
            httpServer.createContext("/sse", this::handleSseConnect);
            httpServer.createContext("/message", this::handleSseMessage);
            httpServer.createContext("/health", this::handleHealth);

            httpServer.start();
            this.activePort = httpServer.getAddress().getPort();
            this.running = true;
            this.lastErrorMessage = null;
            this.failedPort = 0;
            startKeepAliveHeartbeat();
            String endpoint = "http://" + AppConstants.DEFAULT_MCP_HOST + ":" + activePort + "/mcp";
            log.info("Embedded MCP Server started on {}", endpoint);
            operationLogger.logTransportEvent("SERVER_START", "local", "START", endpoint, "OK",
                    "requestedPort=" + port, "listening=" + endpoint);
            EventBusManager.post(new McpServerStateEvent(true, activePort));
        } catch (IOException e) {
            this.running = false;
            this.failedPort = port;
            boolean isBindConflict = e instanceof BindException
                    || (e.getMessage() != null && (e.getMessage().contains("Address already in use") || e.getMessage().contains("already in use")));
            if (isBindConflict) {
                this.lastErrorMessage = I18nUtils.getString(I18nKeys.MCP_STATUS_PORT_OCCUPIED, String.valueOf(port));
            } else {
                this.lastErrorMessage = e.getMessage() != null ? e.getMessage() : "Failed to start MCP server";
            }
            operationLogger.logTransportEvent("SERVER_START", "local", "START",
                    "http://" + AppConstants.DEFAULT_MCP_HOST + ":" + port + "/mcp", "ERROR",
                    "requestedPort=" + port, this.lastErrorMessage);
            EventBusManager.post(new McpServerStateEvent(false, port, this.lastErrorMessage));
            throw new ServerException(ErrorCode.SERVER_MCP_SERVICE_ERROR,
                    "Failed to bind MCP Server on 127.0.0.1:" + port + " - " + e.getMessage(), e);
        }
    }

    /**
     * 安全停止嵌入式 MCP Server 并释放所有活动的 SSE 流与套接字资源。
     */
    public void stop() {
        lifecycleLock.lock();
        try {
            stopInternal();
        } finally {
            lifecycleLock.unlock();
        }
    }

    private void stopInternal() {
        stopKeepAliveHeartbeat();
        if (dispatcher != null && dispatcher.getExecutionGate() != null) {
            int cancelled = dispatcher.getExecutionGate().cancelAllInFlight("MCP server shutting down");
            if (cancelled > 0) {
                log.info("停机前已取消 {} 个在途 MCP 工具调用", cancelled);
            }
        }
        if (jobManager != null) {
            jobManager.stopAllJobs("MCP server shutting down");
        }
        if (outputStore != null) {
            outputStore.clear();
        }
        sessionRegistry.clear();
        for (SseStreamHolder holder : activeSseStreams.values()) {
            holder.writeLock.lock();
            try {
                holder.outputStream.close();
            } catch (IOException e) {
                log.debug("关闭活动 SSE 输出流异常: {}", e.getMessage());
            } finally {
                holder.writeLock.unlock();
            }
        }
        activeSseStreams.clear();
        if (httpServer != null) {
            try {
                httpServer.stop(1);
            } catch (Exception e) {
                log.warn("停止嵌入式 MCP Server 异常: {}", e.getMessage());
            } finally {
                httpServer = null;
            }
        }
        boolean wasRunning = this.running;
        this.running = false;
        this.lastErrorMessage = null;
        this.failedPort = 0;
        if (wasRunning) {
            log.info("Embedded MCP Server stopped.");
            operationLogger.logTransportEvent("SERVER_STOP", "local", "STOP",
                    "http://" + AppConstants.DEFAULT_MCP_HOST + ":" + activePort + "/mcp", "OK",
                    "activePort=" + activePort, "stopped");
            EventBusManager.post(new McpServerStateEvent(false, activePort));
        }
    }

    private void startKeepAliveHeartbeat() {
        stopKeepAliveHeartbeat();
        heartbeatExecutor = Executors.newSingleThreadScheduledExecutor(r -> {
            Thread t = new Thread(r, "mcp-sse-heartbeat");
            t.setDaemon(true);
            return t;
        });
        heartbeatExecutor.scheduleWithFixedDelay(this::sendSseHeartbeatToAll,
                SSE_HEARTBEAT_INTERVAL_SECONDS, SSE_HEARTBEAT_INTERVAL_SECONDS, TimeUnit.SECONDS);
    }

    private void stopKeepAliveHeartbeat() {
        if (heartbeatExecutor != null) {
            heartbeatExecutor.shutdownNow();
            heartbeatExecutor = null;
        }
    }

    /**
     * 向所有活动的 SSE 客户端连接批量推送 keepalive 注释帧。
     * <p>
     * 遵循 W3C SSE 规范中以冒号开头的注释行不触发客户端 message 事件的定义，
     * 同时有效探测并回收对端已断开的失效 Socket。
     */
    public void sendSseHeartbeatToAll() {
        if (!running || activeSseStreams.isEmpty()) {
            return;
        }
        for (Map.Entry<String, SseStreamHolder> entry : activeSseStreams.entrySet()) {
            String sessionId = entry.getKey();
            SseStreamHolder holder = entry.getValue();
            holder.writeLock.lock();
            try {
                holder.outputStream.write(SSE_PING_FRAME);
                holder.outputStream.flush();
            } catch (IOException e) {
                log.debug("SSE 心跳保活探测到死连接，清理 session: {}", sessionId);
                activeSseStreams.remove(sessionId);
                try {
                    holder.outputStream.close();
                } catch (IOException ex) {
                    log.trace("关闭死 SSE 连接输出流异常: {}", ex.getMessage());
                }
            } finally {
                holder.writeLock.unlock();
            }
        }
    }

    /**
     * 获取最近一次启动失败的诊断提示信息。
     *
     * @return 错误提示信息，若正常则返回 null
     */
    public String getLastErrorMessage() {
        return lastErrorMessage;
    }

    /**
     * 获取最近一次尝试绑定失败的端口号。
     *
     * @return 端口号
     */
    public int getFailedPort() {
        return failedPort;
    }

    /**
     * 获取当前活动的 SSE 客户端流映射快照（用于测试与状态检查）。
     *
     * @return 活动流只读映射
     */
    public Map<String, OutputStream> getActiveSseStreams() {
        Map<String, OutputStream> streams = new HashMap<>();
        activeSseStreams.forEach((k, v) -> {
            if (v != null && v.outputStream != null) {
                streams.put(k, v.outputStream);
            }
        });
        return Collections.unmodifiableMap(streams);
    }

    /**
     * 获取当前绑定的 Streamable HTTP 会话注册表（用于状态监控与测试断言）。
     */
    public McpSessionRegistry getSessionRegistry() {
        return sessionRegistry;
    }

    /**
     * 判断当前 MCP Server 是否正在运行。
     *
     * @return 若处于运行态返回 true，否则返回 false
     */
    public boolean isRunning() {
        return running;
    }

    /**
     * 获取当前实际绑定的本地监听端口号。
     *
     * @return 监听端口号
     */
    public int getActivePort() {
        return activePort;
    }

    /**
     * 支持一键复制生成的外部 AI 客户端配置格式。
     */
    public enum McpClientConfigFormat {
        CURSOR_JSON,
        CODEX_TOML,
        CLAUDE_CODE_CLI
    }

    /**
     * 按目标 AI 客户端格式生成标准纯 {@code Authorization: Bearer} 接入配置。
     *
     * @param format 客户端配置格式
     * @param port   本地监听端口
     * @param token  Bearer 鉴权令牌
     * @return 可直接复制粘贴的配置文本或命令行
     */
    public static String buildClientConfig(McpClientConfigFormat format, int port, String token) {
        McpClientConfigFormat effective = format != null ? format : McpClientConfigFormat.CURSOR_JSON;
        return switch (effective) {
            case CURSOR_JSON -> buildClientConfigJson(port, token);
            case CODEX_TOML -> buildCodexTomlConfig(port, token);
            case CLAUDE_CODE_CLI -> buildClaudeCodeCliCommand(port, token);
        };
    }

    /**
     * 生成供 Claude Desktop、Cursor、Windsurf、Antigravity 等外部 AI 客户端一键粘贴的标准接入配置 JSON。
     * <p>
     * 仅通过 {@code Authorization: Bearer} 请求头传递凭据，严禁在 URL 查询参数中拼接明文令牌。
     *
     * @param port  本地监听端口
     * @param token Bearer 鉴权令牌
     * @return 格式化后的 JSON 配置字符串
     */
    public static String buildClientConfigJson(int port, String token) {
        String safeToken = (token != null && !token.isBlank()) ? token.trim() : "";
        String url = "http://" + AppConstants.DEFAULT_MCP_HOST + ":" + port + "/mcp";
        return "{\n"
                + "  \"mcpServers\": {\n"
                + "    \"bovinishell\": {\n"
                + "      \"type\": \"http\",\n"
                + "      \"url\": \"" + url + "\",\n"
                + "      \"headers\": {\n"
                + "        \"Authorization\": \"Bearer " + safeToken + "\"\n"
                + "      }\n"
                + "    }\n"
                + "  }\n"
                + "}";
    }

    /**
     * 生成 Codex CLI ({@code ~/.codex/config.toml}) 标准 Streamable HTTP + Bearer 鉴权配置片段。
     */
    public static String buildCodexTomlConfig(int port, String token) {
        String safeToken = (token != null && !token.isBlank()) ? token.trim() : "";
        String url = "http://" + AppConstants.DEFAULT_MCP_HOST + ":" + port + "/mcp";
        return "[mcp_servers.bovinishell]\n"
                + "url = \"" + url + "\"\n"
                + "http_headers = { Authorization = \"Bearer " + safeToken + "\" }\n";
    }

    /**
     * 生成 Claude Code CLI 一键注册命令（使用纯 {@code Authorization: Bearer} 标头）。
     */
    public static String buildClaudeCodeCliCommand(int port, String token) {
        String safeToken = (token != null && !token.isBlank()) ? token.trim() : "";
        String url = "http://" + AppConstants.DEFAULT_MCP_HOST + ":" + port + "/mcp";
        return "claude mcp add --transport http bovinishell " + url
                + " --header \"Authorization: Bearer " + safeToken + "\"";
    }

    private void handleStreamableHttp(HttpExchange exchange) throws IOException {
        String loopbackFailure = verifyLoopbackHeaders(exchange);
        if (loopbackFailure != null) {
            sendForbidden(exchange, loopbackFailure);
            return;
        }
        applyCorsHeaders(exchange);
        String method = exchange.getRequestMethod();
        if ("OPTIONS".equalsIgnoreCase(method)) {
            exchange.sendResponseHeaders(204, -1);
            exchange.close();
            return;
        }
        String authFailure = verifyBearerAuthReason(exchange);
        if (authFailure != null) {
            sendUnauthorized(exchange, authFailure);
            return;
        }

        // 校验 MCP-Protocol-Version 请求头（若客户端显式声明，则必须在支持版本集内）
        String protoHeader = exchange.getRequestHeaders().getFirst("MCP-Protocol-Version");
        if (protoHeader != null && !protoHeader.isBlank()
                && !AppConstants.MCP_SUPPORTED_PROTOCOL_VERSIONS.contains(protoHeader.trim())) {
            String errJson = JsonRpcMessage.gson().toJson(
                    JsonRpcMessage.createError(null, JsonRpcMessage.ERR_INVALID_REQUEST,
                            "Unsupported MCP-Protocol-Version: " + protoHeader.trim()));
            operationLogger.logTransportEvent("HTTP_REQUEST", resolveRemoteClient(exchange), method,
                    resolveSanitizedTarget(exchange), "BAD_REQUEST", "MCP-Protocol-Version=" + protoHeader.trim(), errJson);
            sendJson(exchange, 400, errJson);
            return;
        }

        String headerSessionId = exchange.getRequestHeaders().getFirst("Mcp-Session-Id");
        String cleanSessionId = (headerSessionId != null && !headerSessionId.isBlank()) ? headerSessionId.trim() : null;

        if ("DELETE".equalsIgnoreCase(method)) {
            if (cleanSessionId != null && !sessionRegistry.remove(cleanSessionId)) {
                String errJson = JsonRpcMessage.gson().toJson(
                        JsonRpcMessage.createError(null, JsonRpcMessage.ERR_SECURITY_REJECTED,
                                "Unknown or expired MCP session: " + cleanSessionId));
                operationLogger.logTransportEvent("HTTP_REQUEST", resolveRemoteClient(exchange), "DELETE",
                        resolveSanitizedTarget(exchange), "SESSION_NOT_FOUND", "sessionId=" + cleanSessionId, errJson);
                sendJson(exchange, 404, errJson);
                return;
            }
            if (cleanSessionId != null && dispatcher != null && dispatcher.getExecutionGate() != null) {
                dispatcher.getExecutionGate().cancelSessionCalls(cleanSessionId, "MCP session closed by client");
            }
            if (cleanSessionId != null && jobManager != null) {
                jobManager.stopSessionJobs(cleanSessionId, "MCP session closed by client");
            }
            if (cleanSessionId != null && outputStore != null) {
                outputStore.removeByOwner(cleanSessionId);
            }
            try {
                McpSecurityGateway gateway = securityGateway != null
                        ? securityGateway
                        : AppContext.getService(McpSecurityGateway.class);
                if (gateway != null) {
                    gateway.sealCurrentTurn(cleanSessionId);
                }
            } catch (Throwable t) {
                log.trace("关闭 MCP 会话封存审计轮次异常: {}", t.getMessage());
            }
            operationLogger.logTransportEvent("HTTP_REQUEST", resolveRemoteClient(exchange), "DELETE",
                    resolveSanitizedTarget(exchange), "OK",
                    cleanSessionId != null ? "close-session:" + cleanSessionId : "close-session",
                    "HTTP 204 No Content");
            exchange.sendResponseHeaders(204, -1);
            exchange.close();
            return;
        }
        if (!"POST".equalsIgnoreCase(method)) {
            String errJson = JsonRpcMessage.gson().toJson(
                    JsonRpcMessage.createError(null, JsonRpcMessage.ERR_INVALID_REQUEST, "Method Not Allowed"));
            operationLogger.logTransportEvent("HTTP_REQUEST", resolveRemoteClient(exchange), method,
                    resolveSanitizedTarget(exchange), "METHOD_NOT_ALLOWED", "method=" + method, errJson);
            sendJson(exchange, 405, errJson);
            return;
        }

        String contentType = exchange.getRequestHeaders().getFirst("Content-Type");
        if (contentType != null && !contentType.isBlank()
                && !contentType.toLowerCase(Locale.ROOT).contains("application/json")) {
            String errJson = JsonRpcMessage.gson().toJson(
                    JsonRpcMessage.createError(null, JsonRpcMessage.ERR_INVALID_REQUEST,
                            "Unsupported Content-Type: expected application/json"));
            operationLogger.logTransportEvent("HTTP_REQUEST", resolveRemoteClient(exchange), method,
                    resolveSanitizedTarget(exchange), "UNSUPPORTED_MEDIA_TYPE", "contentType=" + contentType, errJson);
            sendJson(exchange, 415, errJson);
            return;
        }

        // 若携带 Mcp-Session-Id，则必须在有界会话表中命中；未知会话按 MCP 规范返回 404 + JSON-RPC -32001
        if (cleanSessionId != null && sessionRegistry.touch(cleanSessionId) == null) {
            String errJson = JsonRpcMessage.gson().toJson(
                    JsonRpcMessage.createError(null, JsonRpcMessage.ERR_SECURITY_REJECTED,
                            "Unknown or expired MCP session: " + cleanSessionId));
            operationLogger.logTransportEvent("HTTP_REQUEST", resolveRemoteClient(exchange), method,
                    resolveSanitizedTarget(exchange), "SESSION_NOT_FOUND", "sessionId=" + cleanSessionId, errJson);
            sendJson(exchange, 404, errJson);
            return;
        }

        String requestBody = readBoundedRequestBody(exchange);
        if (requestBody == null) {
            String errJson = JsonRpcMessage.gson().toJson(
                    JsonRpcMessage.createError(null, JsonRpcMessage.ERR_INVALID_REQUEST, "Request body exceeds 4 MB limit"));
            operationLogger.logTransportEvent("HTTP_REQUEST", resolveRemoteClient(exchange), method,
                    resolveSanitizedTarget(exchange), "PAYLOAD_TOO_LARGE",
                    "requestBodyBytes>" + MAX_REQUEST_BODY_BYTES, errJson);
            sendJson(exchange, 413, errJson);
            return;
        }
        String clientId = resolveRpcClientLabel(exchange);
        String acceptHeader = exchange.getRequestHeaders().getFirst("Accept");
        JsonElement progressToken = (acceptHeader != null && acceptHeader.toLowerCase(Locale.ROOT).contains("text/event-stream"))
                ? extractProgressTokenIfToolsCall(requestBody)
                : null;
        if (progressToken != null) {
            handleStreamedToolCallWithProgress(exchange, requestBody, clientId, cleanSessionId, progressToken);
            return;
        }
        McpJsonRpcDispatcher.DispatchOutcome outcome = dispatcher.handleRawJsonWithMeta(requestBody, clientId, cleanSessionId);
        if (outcome.initializedHandshake() && cleanSessionId == null) {
            McpSessionRegistry.McpSession created = sessionRegistry.createSession(outcome.negotiatedProtocolVersion());
            exchange.getResponseHeaders().set("Mcp-Session-Id", created.getSessionId());
        }
        if (outcome.responseJson() == null) {
            exchange.sendResponseHeaders(202, -1);
            exchange.close();
            return;
        }
        sendJson(exchange, 200, outcome.responseJson());
    }

    private void handleStreamedToolCallWithProgress(HttpExchange exchange,
                                                    String requestBody,
                                                    String clientId,
                                                    String cleanSessionId,
                                                    JsonElement progressToken) throws IOException {
        exchange.getResponseHeaders().set("Content-Type", "text/event-stream; charset=utf-8");
        exchange.getResponseHeaders().set("Cache-Control", "no-cache");
        exchange.sendResponseHeaders(200, 0);

        ReentrantLock streamLock = new ReentrantLock();
        try (OutputStream os = exchange.getResponseBody()) {
            McpJsonRpcDispatcher.DispatchOutcome outcome;
            try (McpProgressSink.CoalescingSseProgressSink sink =
                         new McpProgressSink.CoalescingSseProgressSink(os, progressToken, streamLock)) {
                outcome = dispatcher.handleRawJsonWithMeta(requestBody, clientId, cleanSessionId, sink);
            }
            if (outcome.responseJson() != null) {
                String finalFrame = "event: message\ndata: " + outcome.responseJson() + "\n\n";
                streamLock.lock();
                try {
                    os.write(finalFrame.getBytes(StandardCharsets.UTF_8));
                    os.flush();
                } finally {
                    streamLock.unlock();
                }
            }
        }
    }

    private static JsonElement extractProgressTokenIfToolsCall(String requestBody) {
        if (requestBody == null || !requestBody.contains("progressToken")) {
            return null;
        }
        try {
            JsonElement parsed = JsonParser.parseString(requestBody);
            if (!parsed.isJsonObject()) {
                return null;
            }
            JsonObject req = parsed.getAsJsonObject();
            String method = req.has("method") && !req.get("method").isJsonNull()
                    ? req.get("method").getAsString()
                    : null;
            if (!"tools/call".equals(method)) {
                return null;
            }
            if (!req.has("params") || !req.get("params").isJsonObject()) {
                return null;
            }
            JsonObject params = req.getAsJsonObject("params");
            if (!params.has("_meta") || !params.get("_meta").isJsonObject()) {
                return null;
            }
            JsonObject meta = params.getAsJsonObject("_meta");
            if (meta.has("progressToken") && !meta.get("progressToken").isJsonNull()) {
                return meta.get("progressToken");
            }
        } catch (Exception e) {
            log.trace("解析 MCP progressToken 跳过: {}", e.getMessage());
            return null;
        }
        return null;
    }

    private static final int MAX_REQUEST_BODY_BYTES = 4 * 1024 * 1024;

    private static String readBoundedRequestBody(HttpExchange exchange) throws IOException {
        try (InputStream is = exchange.getRequestBody()) {
            ByteArrayOutputStream baos = new ByteArrayOutputStream(4096);
            byte[] buf = new byte[8192];
            int total = 0;
            int n;
            while ((n = is.read(buf)) != -1) {
                total += n;
                if (total > MAX_REQUEST_BODY_BYTES) {
                    return null;
                }
                baos.write(buf, 0, n);
            }
            return baos.toString(StandardCharsets.UTF_8);
        }
    }

    private void handleSseConnect(HttpExchange exchange) throws IOException {
        String loopbackFailure = verifyLoopbackHeaders(exchange);
        if (loopbackFailure != null) {
            sendForbidden(exchange, loopbackFailure);
            return;
        }
        applyCorsHeaders(exchange);
        String authFailure = verifyBearerAuthReason(exchange);
        if (authFailure != null) {
            sendUnauthorized(exchange, authFailure);
            return;
        }
        if (activeSseStreams.size() >= MAX_SSE_STREAMS) {
            String errJson = JsonRpcMessage.gson().toJson(
                    JsonRpcMessage.createError(null, JsonRpcMessage.ERR_INTERNAL_ERROR,
                            "Maximum active SSE connections reached (" + MAX_SSE_STREAMS + ")"));
            sendJson(exchange, 503, errJson);
            return;
        }
        String sessionId = UUID.randomUUID().toString();
        String endpointUri = "/message?sessionId=" + sessionId;

        exchange.getResponseHeaders().set("Content-Type", "text/event-stream; charset=utf-8");
        exchange.getResponseHeaders().set("Cache-Control", "no-cache");
        exchange.getResponseHeaders().set("Connection", "keep-alive");
        exchange.sendResponseHeaders(200, 0);

        OutputStream os = exchange.getResponseBody();
        SseStreamHolder streamHolder = new SseStreamHolder(os);
        activeSseStreams.put(sessionId, streamHolder);
        streamHolder.writeLock.lock();
        try {
            String initEvent = "event: endpoint\ndata: " + endpointUri + "\n\n";
            os.write(initEvent.getBytes(StandardCharsets.UTF_8));
            os.flush();
            operationLogger.logTransportEvent("SSE_CONNECT", resolveRemoteClient(exchange), "GET",
                    resolveSanitizedTarget(exchange), "OK",
                    "sessionId=" + sessionId,
                    McpOperationFileLogger.sanitizeRequestPath(initEvent.trim()));
        } catch (IOException e) {
            activeSseStreams.remove(sessionId);
            log.debug("初始化 SSE 会话流失败: {}", e.getMessage());
            operationLogger.logTransportEvent("SSE_CONNECT", resolveRemoteClient(exchange), "GET",
                    resolveSanitizedTarget(exchange), "ERROR",
                    "sessionId=" + sessionId,
                    e.getMessage() != null ? e.getMessage() : e.getClass().getSimpleName());
        } finally {
            streamHolder.writeLock.unlock();
        }
    }

    private void handleSseMessage(HttpExchange exchange) throws IOException {
        String loopbackFailure = verifyLoopbackHeaders(exchange);
        if (loopbackFailure != null) {
            sendForbidden(exchange, loopbackFailure);
            return;
        }
        applyCorsHeaders(exchange);
        if ("OPTIONS".equalsIgnoreCase(exchange.getRequestMethod())) {
            exchange.sendResponseHeaders(204, -1);
            exchange.close();
            return;
        }
        String authFailure = verifyBearerAuthReason(exchange);
        if (authFailure != null) {
            sendUnauthorized(exchange, authFailure);
            return;
        }
        String sessionId = extractQueryParam(exchange.getRequestURI(), "sessionId");
        String requestBody = readBoundedRequestBody(exchange);
        if (requestBody == null) {
            String errJson = JsonRpcMessage.gson().toJson(
                    JsonRpcMessage.createError(null, JsonRpcMessage.ERR_INVALID_REQUEST, "Request body exceeds 4 MB limit"));
            operationLogger.logTransportEvent("SSE_MESSAGE", resolveRemoteClient(exchange), exchange.getRequestMethod(),
                    resolveSanitizedTarget(exchange), "PAYLOAD_TOO_LARGE",
                    "sessionId=" + sessionId + ", requestBodyBytes>" + MAX_REQUEST_BODY_BYTES, errJson);
            sendJson(exchange, 413, errJson);
            return;
        }
        String responseJson = dispatcher.handleRawJson(requestBody, sessionId != null ? sessionId : "sse-client");

        if (responseJson != null && sessionId != null) {
            SseStreamHolder holder = activeSseStreams.get(sessionId);
            if (holder != null) {
                holder.writeLock.lock();
                try {
                    String sseFrame = "event: message\ndata: " + responseJson + "\n\n";
                    holder.outputStream.write(sseFrame.getBytes(StandardCharsets.UTF_8));
                    holder.outputStream.flush();
                } catch (IOException e) {
                    activeSseStreams.remove(sessionId);
                    log.debug("向 SSE 客户端推送响应异常: {}", e.getMessage());
                } finally {
                    holder.writeLock.unlock();
                }
            }
        }
        if (responseJson == null) {
            exchange.sendResponseHeaders(202, -1);
            exchange.close();
        } else {
            sendJson(exchange, 200, responseJson);
        }
    }

    private void handleHealth(HttpExchange exchange) throws IOException {
        String loopbackFailure = verifyLoopbackHeaders(exchange);
        if (loopbackFailure != null) {
            sendForbidden(exchange, loopbackFailure);
            return;
        }
        JsonObject health = new JsonObject();
        health.addProperty("status", running ? "UP" : "DOWN");
        health.addProperty("server", "BoviniShell-MCP-Server");
        health.addProperty("port", activePort);
        sendJson(exchange, 200, JsonRpcMessage.gson().toJson(health));
    }

    /**
     * 先于鉴权执行本地回环安全边界校验（DNS Rebinding 与跨站 Origin 防护，Fail-Closed）。
     *
     * @param exchange HTTP 请求上下文
     * @return 校验通过返回 null，否则返回拒绝原因标识
     */
    private String verifyLoopbackHeaders(HttpExchange exchange) {
        // 1. 防御 DNS Rebinding：Host 标头必须存在且指向本地回环地址（支持 IPv6 [::1]:port）
        String host = exchange.getRequestHeaders().getFirst("Host");
        if (host == null || host.isBlank()) {
            log.warn("拒绝缺失 Host 标头的 MCP 请求");
            return "missing_host";
        }
        if (!isLoopbackHostHeader(host)) {
            log.warn("拒绝非法 Host (疑似 DNS Rebinding 攻击): {}", host);
            return "invalid_host";
        }

        // 2. 防御跨站/沙箱页面访问：若携带 Origin 标头则必须严格为本地回环 Origin（严禁放行 Origin: null）
        String origin = exchange.getRequestHeaders().getFirst("Origin");
        if (origin != null && !isAllowedOrigin(origin)) {
            log.warn("拒绝非受信 Origin 跨域请求: {}", origin);
            return "disallowed_origin";
        }
        return null;
    }

    private String verifyBearerAuthReason(HttpExchange exchange) {
        String expectedToken = null;
        try {
            AppConfig cfg = null;
            if (configRepository != null) {
                cfg = configRepository.loadConfig();
            } else {
                ConfigRepository repo = AppContext.getService(ConfigRepository.class);
                if (repo != null) {
                    cfg = repo.loadConfig();
                }
            }
            if (cfg != null && cfg.getMcp() != null) {
                expectedToken = cfg.getMcp().getAuthToken();
            }
        } catch (Exception e) {
            log.debug("读取 MCP 鉴权配置异常: {}", e.getMessage());
        }
        if (expectedToken == null || expectedToken.isBlank()) {
            return "server_token_unconfigured";
        }

        boolean providedBearer = false;

        // 仅允许通过 Authorization: Bearer <token> 传递凭据（SHA-256 等长常量时间比对防时序攻击）
        String authHeader = exchange.getRequestHeaders().getFirst("Authorization");
        if (authHeader != null && !authHeader.isBlank()) {
            providedBearer = true;
            String trimmed = authHeader.trim();
            if (trimmed.regionMatches(true, 0, "Bearer ", 0, 7)) {
                String bearer = trimmed.substring(7).trim();
                if (!bearer.isEmpty() && constantTimeTokenEquals(expectedToken, bearer)) {
                    return null;
                }
            }
        }

        if (providedBearer) {
            return "invalid_token";
        }

        // URL Query ?token= 已彻底废弃，显式拒绝并记录明确原因（日志层仍会脱敏 URL 参数）
        if (extractQueryParam(exchange.getRequestURI(), "token") != null) {
            return "query_token_unsupported";
        }

        String reqPath = exchange.getRequestURI() != null && exchange.getRequestURI().getPath() != null
                ? exchange.getRequestURI().getPath()
                : "";
        if (reqPath.contains("/.well-known/")) {
            return "oauth_discovery_probe";
        }
        return "missing_token";
    }

    /**
     * 先对双方令牌计算 SHA-256 固定长度摘要再做常量时间比对，同时隐藏令牌内容与长度侧信道。
     *
     * @param expected 预期令牌
     * @param provided 客户端提供的令牌
     * @return 匹配返回 true，否则返回 false
     */
    public static boolean constantTimeTokenEquals(String expected, String provided) {
        if (expected == null || provided == null || expected.isEmpty() || provided.isEmpty()) {
            return false;
        }
        try {
            MessageDigest sha256 = MessageDigest.getInstance("SHA-256");
            byte[] expectedHash = sha256.digest(expected.getBytes(StandardCharsets.UTF_8));
            byte[] providedHash = sha256.digest(provided.getBytes(StandardCharsets.UTF_8));
            return MessageDigest.isEqual(expectedHash, providedHash);
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException("SHA-256 algorithm unavailable in JVM", e);
        }
    }

    /**
     * 校验 HTTP {@code Host} 请求头是否为合法本地回环地址（支持可选端口与 IPv6 {@code [::1]:port}）。
     *
     * @param hostHeader Host 请求头原文
     * @return 若为合法回环主机返回 true
     */
    public static boolean isLoopbackHostHeader(String hostHeader) {
        if (hostHeader == null || hostHeader.isBlank()) {
            return false;
        }
        String trimmed = hostHeader.trim().toLowerCase(Locale.ROOT);
        String hostPart;
        if (trimmed.startsWith("[")) {
            int closing = trimmed.indexOf(']');
            if (closing <= 1) {
                return false;
            }
            hostPart = trimmed.substring(1, closing);
            String remainder = trimmed.substring(closing + 1);
            if (!remainder.isEmpty()) {
                if (!remainder.startsWith(":") || !isValidPortString(remainder.substring(1))) {
                    return false;
                }
            }
        } else {
            int colon = trimmed.indexOf(':');
            if (colon >= 0) {
                if (trimmed.indexOf(':', colon + 1) >= 0) {
                    return false;
                }
                hostPart = trimmed.substring(0, colon);
                if (!isValidPortString(trimmed.substring(colon + 1))) {
                    return false;
                }
            } else {
                hostPart = trimmed;
            }
        }
        return isLoopbackHostName(hostPart);
    }

    private static boolean isValidPortString(String portText) {
        if (portText == null || portText.isEmpty() || portText.length() > 5) {
            return false;
        }
        for (int i = 0; i < portText.length(); i++) {
            if (!Character.isDigit(portText.charAt(i))) {
                return false;
            }
        }
        int port = Integer.parseInt(portText);
        return port >= 1 && port <= 65535;
    }

    private static boolean isLoopbackHostName(String hostName) {
        return "localhost".equals(hostName)
                || "127.0.0.1".equals(hostName)
                || "::1".equals(hostName);
    }

    /**
     * 严格校验浏览器 {@code Origin} 请求头仅允许本地回环来源（严禁放行 {@code Origin: null}）。
     *
     * @param origin Origin 请求头原文
     * @return 若为合法本地回环 Origin 返回 true
     */
    public static boolean isAllowedOrigin(String origin) {
        if (origin == null || origin.isBlank() || "null".equalsIgnoreCase(origin.trim())) {
            return false;
        }
        try {
            URI uri = URI.create(origin.trim());
            String scheme = uri.getScheme();
            if (!"http".equalsIgnoreCase(scheme) && !"https".equalsIgnoreCase(scheme)) {
                return false;
            }
            if (uri.getRawUserInfo() != null) {
                return false;
            }
            if (uri.getRawPath() != null && !uri.getRawPath().isEmpty()) {
                return false;
            }
            if (uri.getRawQuery() != null || uri.getRawFragment() != null) {
                return false;
            }
            String rawHost = uri.getHost();
            if (rawHost == null || rawHost.isBlank()) {
                return false;
            }
            String normalizedHost = rawHost.toLowerCase(Locale.ROOT);
            if (normalizedHost.startsWith("[") && normalizedHost.endsWith("]")) {
                normalizedHost = normalizedHost.substring(1, normalizedHost.length() - 1);
            }
            return isLoopbackHostName(normalizedHost);
        } catch (IllegalArgumentException e) {
            return false;
        }
    }

    private String extractQueryParam(URI uri, String key) {
        if (uri == null || uri.getRawQuery() == null || key == null) {
            return null;
        }
        String[] pairs = uri.getRawQuery().split("&");
        for (String pair : pairs) {
            int eq = pair.indexOf('=');
            if (eq > 0) {
                String k = pair.substring(0, eq);
                String v = pair.substring(eq + 1);
                if (key.equals(k)) {
                    return v;
                }
            }
        }
        return null;
    }

    private void applyCorsHeaders(HttpExchange exchange) {
        String origin = exchange.getRequestHeaders().getFirst("Origin");
        if (origin != null && isAllowedOrigin(origin)) {
            exchange.getResponseHeaders().set("Access-Control-Allow-Origin", origin);
            exchange.getResponseHeaders().set("Access-Control-Allow-Methods", "GET, POST, DELETE, OPTIONS");
            exchange.getResponseHeaders().set("Access-Control-Allow-Headers", "Content-Type, Authorization, Accept, Mcp-Session-Id, MCP-Protocol-Version");
        }
    }

    private void sendForbidden(HttpExchange exchange, String reason) throws IOException {
        String errJson = JsonRpcMessage.gson().toJson(
                JsonRpcMessage.createError(null, JsonRpcMessage.ERR_SECURITY_REJECTED, "Forbidden: disallowed Host or Origin (" + reason + ")"));
        String origin = exchange.getRequestHeaders().getFirst("Origin");
        String host = exchange.getRequestHeaders().getFirst("Host");
        String inputMeta = "reason=" + (reason != null ? reason : "forbidden")
                + (host != null ? ", host=" + host : "")
                + (origin != null ? ", origin=" + origin : "");
        operationLogger.logTransportEvent("HTTP_AUTH", resolveRemoteClient(exchange), exchange.getRequestMethod(),
                resolveSanitizedTarget(exchange), "FORBIDDEN", inputMeta, errJson);
        sendJson(exchange, 403, errJson);
    }

    private void sendUnauthorized(HttpExchange exchange, String reason) throws IOException {
        String errJson = JsonRpcMessage.gson().toJson(
                JsonRpcMessage.createError(null, JsonRpcMessage.ERR_SECURITY_REJECTED, "Unauthorized: invalid or missing MCP Bearer token"));
        String origin = exchange.getRequestHeaders().getFirst("Origin");
        String host = exchange.getRequestHeaders().getFirst("Host");
        String inputMeta = "reason=" + (reason != null ? reason : "unauthorized")
                + (host != null ? ", host=" + host : "")
                + (origin != null ? ", origin=" + origin : "");
        operationLogger.logTransportEvent("HTTP_AUTH", resolveRemoteClient(exchange), exchange.getRequestMethod(),
                resolveSanitizedTarget(exchange), "UNAUTHORIZED", inputMeta, errJson);
        sendJson(exchange, 401, errJson);
    }

    private static String resolveRemoteClient(HttpExchange exchange) {
        if (exchange == null || exchange.getRemoteAddress() == null) {
            return "http-client";
        }
        InetSocketAddress addr = exchange.getRemoteAddress();
        String host = addr.getAddress() != null ? addr.getAddress().getHostAddress() : addr.getHostString();
        return host + ":" + addr.getPort();
    }

    private static String resolveRpcClientLabel(HttpExchange exchange) {
        if (exchange == null) {
            return "http-client";
        }
        String mcpSessionId = exchange.getRequestHeaders().getFirst("Mcp-Session-Id");
        if (mcpSessionId != null && !mcpSessionId.isBlank()) {
            return mcpSessionId.trim();
        }
        String remote = resolveRemoteClient(exchange);
        String ua = exchange.getRequestHeaders().getFirst("User-Agent");
        if (ua != null && !ua.isBlank()) {
            String token = ua.trim().split("\\s+")[0];
            if (token.length() > 28) {
                token = token.substring(0, 28);
            }
            if (!token.isBlank()) {
                return token + "@" + remote;
            }
        }
        return remote;
    }

    private static String resolveSanitizedTarget(HttpExchange exchange) {
        if (exchange == null || exchange.getRequestURI() == null) {
            return "/";
        }
        return McpOperationFileLogger.sanitizeRequestPath(exchange.getRequestURI().toString());
    }

    private void sendJson(HttpExchange exchange, int statusCode, String jsonBody) throws IOException {
        byte[] bytes = (jsonBody != null ? jsonBody : "{}").getBytes(StandardCharsets.UTF_8);
        exchange.getResponseHeaders().set("Content-Type", "application/json; charset=utf-8");
        exchange.sendResponseHeaders(statusCode, bytes.length);
        try (OutputStream os = exchange.getResponseBody()) {
            os.write(bytes);
        }
    }
}
