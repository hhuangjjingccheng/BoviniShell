package com.jgl.bovinishell.mcp.client;

import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.jgl.bovinishell.config.AppConstants;
import com.jgl.bovinishell.core.AppExecutors;
import com.jgl.bovinishell.mcp.logging.McpOperationFileLogger;
import com.jgl.bovinishell.mcp.protocol.JsonRpcMessage;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.io.BufferedReader;
import java.io.BufferedWriter;
import java.io.IOException;
import java.io.InputStreamReader;
import java.io.OutputStreamWriter;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.List;
import java.util.Map;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicLong;
import java.util.concurrent.locks.ReentrantLock;

/**
 * 方案三双模架构内置的零依赖 MCP 客户端连接器 (`McpClientConnection`)。
 * <p>
 * 支持通过 **HTTP/Streamable HTTP** 或 **Stdio 本地子进程 (`ProcessBuilder`)** 连接任何兼容 MCP 协议的服务端，
 * 既可用于集成自检，也为 Phase 2 挂载外部第三方 MCP Server（如 Kubernetes、数据库、Prometheus）提供底层驱动。
 */
public class McpClientConnection implements AutoCloseable {
    private static final Logger log = LoggerFactory.getLogger(McpClientConnection.class);

    private final AtomicLong idGenerator = new AtomicLong(1);
    private final URI httpEndpoint;
    private final String bearerToken;
    private final HttpClient httpClient;
    private final McpOperationFileLogger operationLogger;
    private final String stdioCommandSummary;
    private volatile String activeSessionId;

    private Process stdioProcess;
    private BufferedWriter stdioWriter;
    private final ReentrantLock stdioWriteLock = new ReentrantLock();
    private final Map<Long, CompletableFuture<JsonObject>> pendingStdioRequests = new ConcurrentHashMap<>();

    /**
     * 构造基于 Streamable HTTP 的 MCP 客户端连接。
     *
     * @param endpointUri 目标 MCP HTTP 端点地址
     * @param bearerToken 可选的 Bearer 鉴权令牌
     */
    public McpClientConnection(URI endpointUri, String bearerToken) {
        this(endpointUri, bearerToken, McpOperationFileLogger.getDefaultInstance());
    }

    public McpClientConnection(URI endpointUri, String bearerToken, McpOperationFileLogger operationLogger) {
        this.httpEndpoint = endpointUri;
        this.bearerToken = bearerToken;
        this.operationLogger = operationLogger != null ? operationLogger : McpOperationFileLogger.getDefaultInstance();
        this.stdioCommandSummary = null;
        this.httpClient = HttpClient.newBuilder()
                .connectTimeout(Duration.ofSeconds(10))
                .executor(AppExecutors.virtualExecutor())
                .build();
    }

    /**
     * 构造并启动基于本地 Stdio 子进程的 MCP 客户端连接。
     *
     * @param command 子进程启动命令行列表（如 `npx -y @modelcontextprotocol/server-filesystem`）
     * @throws IOException 当启动子进程失败时抛出
     */
    public McpClientConnection(List<String> command) throws IOException {
        this(command, McpOperationFileLogger.getDefaultInstance());
    }

    public McpClientConnection(List<String> command, McpOperationFileLogger operationLogger) throws IOException {
        this.httpEndpoint = null;
        this.bearerToken = null;
        this.httpClient = null;
        this.operationLogger = operationLogger != null ? operationLogger : McpOperationFileLogger.getDefaultInstance();
        this.stdioCommandSummary = command != null ? String.join(" ", command) : "stdio";
        ProcessBuilder pb = new ProcessBuilder(command);
        this.stdioProcess = pb.start();
        this.stdioWriter = new BufferedWriter(
                new OutputStreamWriter(stdioProcess.getOutputStream(), StandardCharsets.UTF_8));
        startStdioStderrDrainLoop();
        startStdioReaderLoop();
    }

    /**
     * 发送 MCP `initialize` 协议握手请求。
     *
     * @return 服务端返回的握手结果 JsonObject
     */
    public CompletableFuture<JsonObject> initialize() {
        JsonObject params = new JsonObject();
        params.addProperty("protocolVersion", AppConstants.MCP_PROTOCOL_VERSION);
        JsonObject clientInfo = new JsonObject();
        clientInfo.addProperty("name", "BoviniShell-MCP-Client");
        clientInfo.addProperty("version", AppConstants.APP_VERSION);
        params.add("clientInfo", clientInfo);
        params.add("capabilities", new JsonObject());
        return sendRequest("initialize", params);
    }

    /**
     * 请求服务端列出所有可用工具 (`tools/list`)。
     *
     * @return 包含 tools 数组的响应对象
     */
    public CompletableFuture<JsonObject> listTools() {
        return sendRequest("tools/list", new JsonObject());
    }

    /**
     * 调用服务端指定的 MCP 工具 (`tools/call`)。
     *
     * @param toolName  工具名称
     * @param arguments 工具参数对象
     * @return 工具调用响应对象
     */
    public CompletableFuture<JsonObject> callTool(String toolName, JsonObject arguments) {
        JsonObject params = new JsonObject();
        params.addProperty("name", toolName);
        params.add("arguments", arguments != null ? arguments : new JsonObject());
        return sendRequest("tools/call", params);
    }

    /**
     * 发送通用 JSON-RPC 2.0 请求。
     *
     * @param method 方法名
     * @param params 参数对象
     * @return 异步响应 JsonObject
     */
    public CompletableFuture<JsonObject> sendRequest(String method, JsonObject params) {
        long reqId = idGenerator.getAndIncrement();
        JsonObject req = new JsonObject();
        req.addProperty("jsonrpc", JsonRpcMessage.JSONRPC_VERSION);
        req.addProperty("id", reqId);
        req.addProperty("method", method);
        req.add("params", params != null ? params : new JsonObject());

        if (httpEndpoint != null) {
            return sendHttpRequest(req);
        }
        return sendStdioRequest(reqId, req);
    }

    private CompletableFuture<JsonObject> sendHttpRequest(JsonObject requestJson) {
        long startNanos = System.nanoTime();
        String body = JsonRpcMessage.gson().toJson(requestJson);
        String method = requestJson.has("method") ? requestJson.get("method").getAsString() : "-";
        JsonObject params = requestJson.has("params") && requestJson.get("params").isJsonObject()
                ? requestJson.getAsJsonObject("params")
                : null;
        String target = McpOperationFileLogger.extractTarget(method, params);
        String rpcId = McpOperationFileLogger.stringifyId(requestJson.get("id"));
        String safeEndpoint = McpOperationFileLogger.sanitizeRequestPath(httpEndpoint.toString());

        HttpRequest.Builder builder = HttpRequest.newBuilder()
                .uri(httpEndpoint)
                .timeout(Duration.ofSeconds(AppConstants.DEFAULT_MCP_TIMEOUT_SECONDS))
                .header("Content-Type", "application/json; charset=utf-8")
                .header("MCP-Protocol-Version", AppConstants.MCP_PROTOCOL_VERSION)
                .POST(HttpRequest.BodyPublishers.ofString(body, StandardCharsets.UTF_8));
        String sid = this.activeSessionId;
        if (sid != null && !sid.isBlank()) {
            builder.header("Mcp-Session-Id", sid);
        }
        if (bearerToken != null && !bearerToken.isBlank()) {
            builder.header("Authorization", "Bearer " + bearerToken.trim());
        }
        return httpClient.sendAsync(builder.build(), HttpResponse.BodyHandlers.ofString(StandardCharsets.UTF_8))
                .handle((resp, err) -> {
                    long durationMs = (System.nanoTime() - startNanos) / 1_000_000L;
                    if (err != null) {
                        operationLogger.logClientRpc("http", safeEndpoint, method, target, rpcId,
                                "ERROR", durationMs, body, null, err);
                        throw (err instanceof RuntimeException re) ? re : new RuntimeException(err);
                    }
                    resp.headers().firstValue("Mcp-Session-Id")
                            .filter(v -> !v.isBlank())
                            .ifPresent(v -> this.activeSessionId = v.trim());
                    String rawResp = resp.body();
                    JsonObject respObj = new JsonObject();
                    try {
                        if (rawResp != null && !rawResp.isBlank()) {
                            JsonElement el = JsonParser.parseString(rawResp);
                            if (el.isJsonObject()) {
                                respObj = el.getAsJsonObject();
                            }
                        }
                    } catch (Exception parseEx) {
                        operationLogger.logClientRpc("http", safeEndpoint, method, target, rpcId,
                                "HTTP_" + resp.statusCode(), durationMs, body, rawResp, parseEx);
                        throw parseEx;
                    }
                    String status = resp.statusCode() >= 400
                            ? "HTTP_" + resp.statusCode()
                            : McpOperationFileLogger.resolveResponseStatus(respObj);
                    operationLogger.logClientRpc("http", safeEndpoint, method, target, rpcId,
                            status, durationMs, body, rawResp, null);
                    return respObj;
                });
    }

    private CompletableFuture<JsonObject> sendStdioRequest(long reqId, JsonObject requestJson) {
        long startNanos = System.nanoTime();
        String body = JsonRpcMessage.gson().toJson(requestJson);
        String method = requestJson.has("method") ? requestJson.get("method").getAsString() : "-";
        JsonObject params = requestJson.has("params") && requestJson.get("params").isJsonObject()
                ? requestJson.getAsJsonObject("params")
                : null;
        String target = McpOperationFileLogger.extractTarget(method, params);
        String rpcId = String.valueOf(reqId);

        CompletableFuture<JsonObject> future = new CompletableFuture<JsonObject>()
                .orTimeout(AppConstants.DEFAULT_MCP_TIMEOUT_SECONDS, TimeUnit.SECONDS);
        future.whenComplete((respObj, err) -> {
            pendingStdioRequests.remove(reqId, future);
            long durationMs = (System.nanoTime() - startNanos) / 1_000_000L;
            if (err != null) {
                operationLogger.logClientRpc("stdio", stdioCommandSummary, method, target, rpcId,
                        "ERROR", durationMs, body, null, err);
            } else {
                String rawResp = respObj != null ? JsonRpcMessage.gson().toJson(respObj) : null;
                String status = McpOperationFileLogger.resolveResponseStatus(respObj);
                operationLogger.logClientRpc("stdio", stdioCommandSummary, method, target, rpcId,
                        status, durationMs, body, rawResp, null);
            }
        });

        pendingStdioRequests.put(reqId, future);
        try {
            stdioWriteLock.lock();
            try {
                stdioWriter.write(body);
                stdioWriter.newLine();
                stdioWriter.flush();
            } finally {
                stdioWriteLock.unlock();
            }
        } catch (IOException e) {
            pendingStdioRequests.remove(reqId);
            future.completeExceptionally(e);
        }
        return future;
    }

    private void startStdioStderrDrainLoop() {
        AppExecutors.virtualExecutor().execute(() -> {
            try (BufferedReader errReader = new BufferedReader(
                    new InputStreamReader(stdioProcess.getErrorStream(), StandardCharsets.UTF_8))) {
                String errLine;
                while ((errLine = errReader.readLine()) != null) {
                    if (!errLine.isBlank()) {
                        log.debug("[MCP Stdio stderr] {}", errLine);
                    }
                }
            } catch (IOException e) {
                log.trace("Stdio MCP 子进程 stderr 排空循环结束: {}", e.getMessage());
            }
        });
    }

    private void startStdioReaderLoop() {
        AppExecutors.virtualExecutor().execute(() -> {
            try (BufferedReader reader = new BufferedReader(
                    new InputStreamReader(stdioProcess.getInputStream(), StandardCharsets.UTF_8))) {
                String line;
                while ((line = reader.readLine()) != null) {
                    String trimmed = line.trim();
                    if (!trimmed.startsWith("{")) {
                        continue;
                    }
                    try {
                        JsonObject msg = JsonParser.parseString(trimmed).getAsJsonObject();
                        if (msg.has("id") && !msg.get("id").isJsonNull()) {
                            long id = msg.get("id").getAsLong();
                            CompletableFuture<JsonObject> pending = pendingStdioRequests.remove(id);
                            if (pending != null) {
                                pending.complete(msg);
                            }
                        }
                    } catch (Exception e) {
                        log.debug("解析 Stdio MCP 子进程输出行异常: {}", e.getMessage());
                    }
                }
            } catch (IOException e) {
                log.debug("Stdio MCP 子进程读取循环结束: {}", e.getMessage());
            } finally {
                IOException terminated = new IOException("Stdio MCP subprocess closed stdout or exited");
                for (Map.Entry<Long, CompletableFuture<JsonObject>> entry : pendingStdioRequests.entrySet()) {
                    if (pendingStdioRequests.remove(entry.getKey(), entry.getValue())) {
                        entry.getValue().completeExceptionally(terminated);
                    }
                }
            }
        });
    }

    @Override
    public void close() {
        IOException closedEx = new IOException("McpClientConnection closed");
        for (Map.Entry<Long, CompletableFuture<JsonObject>> entry : pendingStdioRequests.entrySet()) {
            if (pendingStdioRequests.remove(entry.getKey(), entry.getValue())) {
                entry.getValue().completeExceptionally(closedEx);
            }
        }
        pendingStdioRequests.clear();
        if (stdioProcess != null && stdioProcess.isAlive()) {
            stdioProcess.destroy();
            try {
                if (!stdioProcess.waitFor(500, TimeUnit.MILLISECONDS) && stdioProcess.isAlive()) {
                    stdioProcess.destroyForcibly();
                }
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
                stdioProcess.destroyForcibly();
            }
        }
    }
}
