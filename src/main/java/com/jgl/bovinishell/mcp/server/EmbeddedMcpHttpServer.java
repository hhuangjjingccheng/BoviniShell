package com.jgl.bovinishell.mcp.server;

import com.google.gson.JsonObject;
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
import com.jgl.bovinishell.mcp.logging.McpOperationFileLogger;
import com.jgl.bovinishell.mcp.protocol.JsonRpcMessage;
import com.jgl.bovinishell.mcp.security.McpSecurityGateway;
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
    private final Map<String, SseStreamHolder> activeSseStreams = new ConcurrentHashMap<>();
    private final ReentrantLock lifecycleLock = new ReentrantLock();

    private HttpServer httpServer;
    private volatile boolean running = false;
    private volatile int activePort = AppConstants.DEFAULT_MCP_PORT;
    private volatile String lastErrorMessage = null;
    private volatile int failedPort = 0;

    private ScheduledExecutorService heartbeatExecutor;
    private static final int SSE_HEARTBEAT_INTERVAL_SECONDS = 15;
    private static final byte[] SSE_PING_FRAME = ": ping\n\n".getBytes(StandardCharsets.UTF_8);

    /**
     * 构造嵌入式 MCP HTTP 服务器并订阅全局配置热更新事件。
     *
     * @param dispatcher       JSON-RPC 核心路由调度器
     * @param eventBusManager  全局事件总线管理器
     * @param configRepository 配置仓储
     * @param operationLogger  MCP 按天全量文件日志记录器
     */
    @Inject
    public EmbeddedMcpHttpServer(McpJsonRpcDispatcher dispatcher,
                                 EventBusManager eventBusManager,
                                 ConfigRepository configRepository,
                                 McpOperationFileLogger operationLogger,
                                 McpSecurityGateway securityGateway) {
        this.dispatcher = dispatcher;
        this.configRepository = configRepository;
        this.operationLogger = operationLogger != null ? operationLogger : McpOperationFileLogger.getDefaultInstance();
        this.securityGateway = securityGateway;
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
                httpServer.stop(0);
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
     * 生成供 Claude Desktop、Cursor、Windsurf、Antigravity 等外部 AI 客户端一键粘贴的标准接入配置 JSON。
     *
     * @param port  本地监听端口
     * @param token Bearer 鉴权令牌
     * @return 格式化后的 JSON 配置字符串
     */
    public static String buildClientConfigJson(int port, String token) {
        String safeToken = (token != null && !token.isBlank()) ? token.trim() : "";
        String url = "http://" + AppConstants.DEFAULT_MCP_HOST + ":" + port + "/mcp?token=" + safeToken;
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

    private void handleStreamableHttp(HttpExchange exchange) throws IOException {
        applyCorsHeaders(exchange);
        String method = exchange.getRequestMethod();
        if ("OPTIONS".equalsIgnoreCase(method)) {
            String origin = exchange.getRequestHeaders().getFirst("Origin");
            if (origin != null && !isAllowedOrigin(origin)) {
                exchange.sendResponseHeaders(403, -1);
            } else {
                exchange.sendResponseHeaders(204, -1);
            }
            exchange.close();
            return;
        }
        String authFailure = verifyAuthReason(exchange);
        if (authFailure != null) {
            sendUnauthorized(exchange, authFailure);
            return;
        }
        if ("DELETE".equalsIgnoreCase(method)) {
            try {
                McpSecurityGateway gateway = securityGateway != null
                        ? securityGateway
                        : AppContext.getService(McpSecurityGateway.class);
                if (gateway != null) {
                    gateway.sealCurrentTurn();
                }
            } catch (Throwable t) {
                log.trace("关闭 MCP 会话封存审计轮次异常: {}", t.getMessage());
            }
            operationLogger.logTransportEvent("HTTP_REQUEST", resolveRemoteClient(exchange), "DELETE",
                    resolveSanitizedTarget(exchange), "OK", "close-session", "HTTP 204 No Content");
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
        String responseJson = dispatcher.handleRawJson(requestBody, clientId);
        if (responseJson == null) {
            exchange.sendResponseHeaders(202, -1);
            exchange.close();
            return;
        }
        sendJson(exchange, 200, responseJson);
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
        applyCorsHeaders(exchange);
        String authFailure = verifyAuthReason(exchange);
        if (authFailure != null) {
            sendUnauthorized(exchange, authFailure);
            return;
        }
        String sessionId = UUID.randomUUID().toString();
        String queryToken = extractQueryParam(exchange.getRequestURI(), "token");
        String endpointUri = "/message?sessionId=" + sessionId
                + (queryToken != null && !queryToken.isEmpty() ? "&token=" + queryToken : "");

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
        applyCorsHeaders(exchange);
        if ("OPTIONS".equalsIgnoreCase(exchange.getRequestMethod())) {
            exchange.sendResponseHeaders(204, -1);
            exchange.close();
            return;
        }
        String authFailure = verifyAuthReason(exchange);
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
        JsonObject health = new JsonObject();
        health.addProperty("status", running ? "UP" : "DOWN");
        health.addProperty("server", "BoviniShell-MCP-Server");
        health.addProperty("port", activePort);
        sendJson(exchange, 200, JsonRpcMessage.gson().toJson(health));
    }

    private String verifyAuthReason(HttpExchange exchange) {
        // 1. 防御外部网页未授权跨站调用 (CORS / Origin 校验)
        String origin = exchange.getRequestHeaders().getFirst("Origin");
        if (origin != null && !isAllowedOrigin(origin)) {
            log.warn("拒绝非受信 Origin 跨域请求: {}", origin);
            return "disallowed_origin";
        }

        // 2. 防御 DNS Rebinding 攻击 (Host 标头校验)
        String host = exchange.getRequestHeaders().getFirst("Host");
        if (host != null) {
            String cleanHost = host.split(":")[0].trim().toLowerCase(Locale.ROOT);
            if (!"localhost".equals(cleanHost) && !"127.0.0.1".equals(cleanHost) && !"[::1]".equals(cleanHost)) {
                log.warn("拒绝非法 Host (疑似 DNS Rebinding 攻击): {}", host);
                return "invalid_host";
            }
        }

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

        byte[] expectedBytes = expectedToken.getBytes(StandardCharsets.UTF_8);
        boolean providedAnyCredential = false;

        // 3. 检查 Authorization: Bearer <token> 请求头 (恒定时间防时序攻击)
        String authHeader = exchange.getRequestHeaders().getFirst("Authorization");
        if (authHeader != null && !authHeader.isBlank()) {
            providedAnyCredential = true;
            String trimmed = authHeader.trim();
            if (trimmed.regionMatches(true, 0, "Bearer ", 0, 7)) {
                String bearer = trimmed.substring(7).trim();
                byte[] bearerBytes = bearer.getBytes(StandardCharsets.UTF_8);
                if (MessageDigest.isEqual(expectedBytes, bearerBytes)) {
                    return null;
                }
            }
        }

        // 4. 兼容 URL Query 参数 ?token=<token>
        String queryToken = extractQueryParam(exchange.getRequestURI(), "token");
        if (queryToken != null) {
            providedAnyCredential = true;
            byte[] queryBytes = queryToken.getBytes(StandardCharsets.UTF_8);
            if (MessageDigest.isEqual(expectedBytes, queryBytes)) {
                return null;
            }
        }

        String reqPath = exchange.getRequestURI() != null && exchange.getRequestURI().getPath() != null
                ? exchange.getRequestURI().getPath()
                : "";
        if (!providedAnyCredential && reqPath.contains("/.well-known/")) {
            return "oauth_discovery_probe";
        }
        return providedAnyCredential ? "invalid_token" : "missing_token";
    }

    private boolean isAllowedOrigin(String origin) {
        if (origin == null || origin.isBlank()) {
            return false;
        }
        String lower = origin.toLowerCase(Locale.ROOT);
        return lower.startsWith("http://localhost:")
                || lower.startsWith("http://127.0.0.1:")
                || lower.startsWith("https://localhost:")
                || lower.startsWith("https://127.0.0.1:")
                || "null".equals(origin);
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
            exchange.getResponseHeaders().set("Access-Control-Allow-Methods", "GET, POST, OPTIONS");
            exchange.getResponseHeaders().set("Access-Control-Allow-Headers", "Content-Type, Authorization, Accept");
        }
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
