package com.jgl.bovinishell.mcp;

import com.google.gson.JsonObject;
import com.jgl.bovinishell.config.AppConfig;
import com.jgl.bovinishell.config.McpConfig;
import com.jgl.bovinishell.infrastructure.storage.JsonFileDataStorageService;
import com.jgl.bovinishell.mcp.core.McpCapabilityRegistry;
import com.jgl.bovinishell.mcp.core.McpExecutionContext;
import com.jgl.bovinishell.mcp.core.McpExecutionGate;
import com.jgl.bovinishell.mcp.core.McpJsonRpcDispatcher;
import com.jgl.bovinishell.mcp.core.McpResourceProvider;
import com.jgl.bovinishell.mcp.core.McpSessionBridge;
import com.jgl.bovinishell.mcp.core.McpToolHandler;
import com.jgl.bovinishell.mcp.core.McpToolKind;
import com.jgl.bovinishell.mcp.logging.McpOperationFileLogger;
import com.jgl.bovinishell.mcp.protocol.JsonRpcMessage;
import com.jgl.bovinishell.mcp.protocol.McpResourceSchema;
import com.jgl.bovinishell.mcp.protocol.McpResourceSchema.McpResourceContent;
import com.jgl.bovinishell.mcp.protocol.McpToolSchema;
import com.jgl.bovinishell.mcp.protocol.McpToolSchema.McpToolCallResult;
import com.jgl.bovinishell.mcp.protocol.McpToolSchema.SchemaBuilder;
import com.jgl.bovinishell.mcp.security.McpSecurityGateway;
import com.jgl.bovinishell.mcp.security.McpSecurityPolicy;
import com.jgl.bovinishell.mcp.server.EmbeddedMcpHttpServer;
import com.jgl.bovinishell.mcp.tools.GitDiffTool;
import com.jgl.bovinishell.mcp.tools.OpenRemoteEditorTool;
import com.jgl.bovinishell.mcp.tools.SessionConnectTool;
import com.jgl.bovinishell.mcp.tools.SessionListTool;
import com.jgl.bovinishell.mcp.tools.TerminalSendCommandTool;
import com.jgl.bovinishell.pipeline.impl.DefaultCommandPipeline;
import com.jgl.bovinishell.repository.impl.JsonConfigRepository;
import com.jgl.bovinishell.repository.impl.JsonSessionRepository;
import com.jgl.bovinishell.sync.git.GitEnvironmentService;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.BufferedReader;
import java.io.InputStreamReader;
import java.io.OutputStream;
import java.net.Socket;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.List;
import java.util.Set;
import java.util.concurrent.atomic.AtomicBoolean;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * MCP Phase 1 (P0) 安全止血与单门禁收口专项不变量测试。
 * <p>
 * 覆盖：
 * <ol>
 *     <li>Host/Origin Fail-Closed 防护（拒绝 {@code Origin: null}、外部 Origin、缺失 Host、非回环 Host，支持 IPv6 {@code [::1]:port}）</li>
 *     <li>彻底废弃 URL {@code ?token=}、SHA-256 等长常量时间比对与 256-bit 高熵令牌</li>
 *     <li>{@link GitDiffTool} 参数注入防护（阻断 {@code --output=...}、{@code --ext-diff} 与路径穿越）</li>
 *     <li>{@link McpExecutionGate} 单门禁治理（禁用工具 {@code -32602}、{@code READ_ONLY} 阻断非只读工具类、异常故障隔离）</li>
 *     <li>{@code resources/read} 与按天操作日志文件全链路凭据脱敏防线</li>
 * </ol>
 */
@DisplayName("MCP Phase 1 (P0) 安全止血与单门禁不变量测试")
class McpPhase1SingleGateSecurityTest {

    @TempDir
    Path tempDir;

    @Test
    @DisplayName("1. 验证 Host/Origin 严格回环校验、IPv6 解析、SHA-256 常量时间比对与 256-bit 令牌")
    void testLoopbackHeaderValidationAndTokenStrength() {
        // Host 校验：合法回环地址（含 IPv6 带端口）
        assertTrue(EmbeddedMcpHttpServer.isLoopbackHostHeader("127.0.0.1:1997"));
        assertTrue(EmbeddedMcpHttpServer.isLoopbackHostHeader("127.0.0.1"));
        assertTrue(EmbeddedMcpHttpServer.isLoopbackHostHeader("localhost:1997"));
        assertTrue(EmbeddedMcpHttpServer.isLoopbackHostHeader("LOCALHOST"));
        assertTrue(EmbeddedMcpHttpServer.isLoopbackHostHeader("[::1]:1997"));
        assertTrue(EmbeddedMcpHttpServer.isLoopbackHostHeader("[::1]"));

        // Host 校验：非法或 DNS Rebinding 域名必须拒绝
        assertFalse(EmbeddedMcpHttpServer.isLoopbackHostHeader(null));
        assertFalse(EmbeddedMcpHttpServer.isLoopbackHostHeader(""));
        assertFalse(EmbeddedMcpHttpServer.isLoopbackHostHeader("evil.com:1997"));
        assertFalse(EmbeddedMcpHttpServer.isLoopbackHostHeader("127.0.0.1.evil.com:1997"));
        assertFalse(EmbeddedMcpHttpServer.isLoopbackHostHeader("192.168.1.10:1997"));
        assertFalse(EmbeddedMcpHttpServer.isLoopbackHostHeader("[::1]:99999"));
        assertFalse(EmbeddedMcpHttpServer.isLoopbackHostHeader("[::1"));

        // Origin 校验：严禁放行 Origin: null 与外部域名
        assertTrue(EmbeddedMcpHttpServer.isAllowedOrigin("http://localhost:5173"));
        assertTrue(EmbeddedMcpHttpServer.isAllowedOrigin("http://127.0.0.1:1997"));
        assertTrue(EmbeddedMcpHttpServer.isAllowedOrigin("https://[::1]:8443"));
        assertFalse(EmbeddedMcpHttpServer.isAllowedOrigin("null"));
        assertFalse(EmbeddedMcpHttpServer.isAllowedOrigin("NULL"));
        assertFalse(EmbeddedMcpHttpServer.isAllowedOrigin("https://evil.example"));
        assertFalse(EmbeddedMcpHttpServer.isAllowedOrigin("http://localhost.evil.com:1997"));
        assertFalse(EmbeddedMcpHttpServer.isAllowedOrigin("http://user@127.0.0.1:1997"));
        assertFalse(EmbeddedMcpHttpServer.isAllowedOrigin("http://127.0.0.1:1997/path"));
        assertFalse(EmbeddedMcpHttpServer.isAllowedOrigin("javascript://localhost"));

        // 256-bit 随机令牌熵值与纯 Bearer 配置模板
        String token1 = McpConfig.generateRandomToken();
        String token2 = McpConfig.generateRandomToken();
        assertTrue(token1.startsWith("bs_mcp_"));
        assertTrue(token1.length() >= 48, "256-bit base64url 令牌长度应不少于 48 字符");
        assertNotEquals(token1, token2);

        String cfgJson = EmbeddedMcpHttpServer.buildClientConfigJson(1997, token1);
        assertFalse(cfgJson.contains("?token="), "客户端配置 JSON 严禁在 URL 中拼接 ?token=");
        assertTrue(cfgJson.contains("\"url\": \"http://127.0.0.1:1997/mcp\""));
        assertTrue(cfgJson.contains("\"Authorization\": \"Bearer " + token1 + "\""));

        // SHA-256 等长常量时间比对
        assertTrue(EmbeddedMcpHttpServer.constantTimeTokenEquals(token1, token1));
        assertFalse(EmbeddedMcpHttpServer.constantTimeTokenEquals(token1, token2));
        assertFalse(EmbeddedMcpHttpServer.constantTimeTokenEquals(token1, "short"));
        assertFalse(EmbeddedMcpHttpServer.constantTimeTokenEquals(token1, ""));
        assertFalse(EmbeddedMcpHttpServer.constantTimeTokenEquals(token1, null));
    }

    @Test
    @DisplayName("2. 验证嵌入式 HTTP Server 实网拦截 Origin:null、非法 Host、缺失 Host 与已废弃的 ?token= 鉴权")
    void testEmbeddedHttpServerHardeningEndToEnd() throws Exception {
        Path cfgDir = tempDir.resolve("http-cfg");
        Path logDir = tempDir.resolve("http-logs");
        JsonFileDataStorageService storage = new JsonFileDataStorageService(cfgDir.toAbsolutePath().toString());
        JsonConfigRepository configRepo = new JsonConfigRepository(storage);
        AppConfig appCfg = configRepo.loadConfig();
        String validToken = McpConfig.generateRandomToken();
        appCfg.getMcp().setEnabled(true);
        appCfg.getMcp().setAuthToken(validToken);
        configRepo.saveConfig(appCfg);

        Clock fixedClock = Clock.fixed(Instant.parse("2026-12-17T03:00:00Z"), ZoneId.of("Asia/Shanghai"));
        McpOperationFileLogger logger = new McpOperationFileLogger(logDir, fixedClock);
        McpCapabilityRegistry registry = new McpCapabilityRegistry(Set.of(), Set.of(), Set.of());
        McpSecurityGateway gateway = new McpSecurityGateway(new DefaultCommandPipeline(Set.of()), configRepo, null, logger);
        McpExecutionGate gate = new McpExecutionGate(registry, gateway);
        McpJsonRpcDispatcher dispatcher = new McpJsonRpcDispatcher(registry, logger, gate);
        EmbeddedMcpHttpServer server = new EmbeddedMcpHttpServer(dispatcher, null, configRepo, logger, gateway);

        server.start(0);
        try {
            int port = server.getActivePort();
            HttpClient client = HttpClient.newHttpClient();
            String pingBody = "{\"jsonrpc\":\"2.0\",\"id\":1,\"method\":\"ping\"}";

            // (A) 即使 URL 带上完全正确的 ?token=，无 Bearer 头必须返回 401
            HttpRequest queryAuthReq = HttpRequest.newBuilder()
                    .uri(URI.create("http://127.0.0.1:" + port + "/mcp?token=" + validToken))
                    .header("Content-Type", "application/json")
                    .POST(HttpRequest.BodyPublishers.ofString(pingBody))
                    .build();
            HttpResponse<String> queryAuthResp = client.send(queryAuthReq, HttpResponse.BodyHandlers.ofString());
            assertEquals(401, queryAuthResp.statusCode(), "已废弃的 ?token= 必须返回 401 拒绝");

            // (B) Origin: null 必须被 403 拦截（即使带了正确 Bearer Token）
            HttpRequest nullOriginReq = HttpRequest.newBuilder()
                    .uri(URI.create("http://127.0.0.1:" + port + "/mcp"))
                    .header("Origin", "null")
                    .header("Authorization", "Bearer " + validToken)
                    .header("Content-Type", "application/json")
                    .POST(HttpRequest.BodyPublishers.ofString(pingBody))
                    .build();
            HttpResponse<String> nullOriginResp = client.send(nullOriginReq, HttpResponse.BodyHandlers.ofString());
            assertEquals(403, nullOriginResp.statusCode(), "Origin: null 必须返回 403 拒绝");

            // (C) 外部 Origin 预检 OPTIONS 必须返回 403
            HttpRequest evilOptionsReq = HttpRequest.newBuilder()
                    .uri(URI.create("http://127.0.0.1:" + port + "/mcp"))
                    .header("Origin", "https://attacker.evil")
                    .method("OPTIONS", HttpRequest.BodyPublishers.noBody())
                    .build();
            HttpResponse<String> evilOptionsResp = client.send(evilOptionsReq, HttpResponse.BodyHandlers.ofString());
            assertEquals(403, evilOptionsResp.statusCode(), "非法 Origin 预检必须返回 403");

            // (D) 使用原始 Socket 验证非回环 Host (DNS Rebinding) 与缺失 Host (HTTP/1.0) 均返回 403
            assertEquals(403, sendRawHttpStatus(port,
                    "POST /mcp HTTP/1.1\r\nHost: rebind.attacker.com:" + port
                            + "\r\nAuthorization: Bearer " + validToken
                            + "\r\nContent-Length: 2\r\nConnection: close\r\n\r\n{}"));

            assertEquals(403, sendRawHttpStatus(port,
                    "GET /health HTTP/1.0\r\nConnection: close\r\n\r\n"));

            // (E) 合法 Bearer + 合法回环 Host 应返回 200
            HttpRequest validReq = HttpRequest.newBuilder()
                    .uri(URI.create("http://127.0.0.1:" + port + "/mcp"))
                    .header("Authorization", "Bearer " + validToken)
                    .header("Content-Type", "application/json")
                    .POST(HttpRequest.BodyPublishers.ofString(pingBody))
                    .build();
            HttpResponse<String> validResp = client.send(validReq, HttpResponse.BodyHandlers.ofString());
            assertEquals(200, validResp.statusCode());
        } finally {
            server.stop();
        }

        // 验证日志中绝不泄露明文有效令牌
        Path dailyLog = logger.resolveDailyLogFile(LocalDate.of(2026, 12, 17));
        String logText = Files.readString(dailyLog, StandardCharsets.UTF_8);
        assertFalse(logText.contains(validToken), "操作日志严禁出现明文有效 MCP Token");
        assertTrue(logText.contains("reason=query_token_unsupported"));
        assertTrue(logText.contains("reason=disallowed_origin"));
        assertTrue(logText.contains("reason=invalid_host"));
        assertTrue(logText.contains("reason=missing_host"));
    }

    @Test
    @DisplayName("3. 验证 GitDiffTool 严防 --output / --ext-diff 参数注入与路径穿越")
    void testGitDiffToolRejectsOptionInjectionAndPathTraversal() throws Exception {
        assertTrue(GitDiffTool.isSafeGitRevision("HEAD"));
        assertTrue(GitDiffTool.isSafeGitRevision("HEAD~1"));
        assertTrue(GitDiffTool.isSafeGitRevision("main..feature/mcp-hardening"));
        assertTrue(GitDiffTool.isSafeGitRevision("v1.2.3"));
        assertTrue(GitDiffTool.isSafeGitRevision("origin/main@{1}"));

        assertFalse(GitDiffTool.isSafeGitRevision("--output=/tmp/pwned"));
        assertFalse(GitDiffTool.isSafeGitRevision("--ext-diff"));
        assertFalse(GitDiffTool.isSafeGitRevision("--no-index"));
        assertFalse(GitDiffTool.isSafeGitRevision("-p"));
        assertFalse(GitDiffTool.isSafeGitRevision("HEAD --output=/tmp/pwned"));
        assertFalse(GitDiffTool.isSafeGitRevision("HEAD;id"));

        // 创建最小模拟 .git 目录以触发参数校验逻辑（无需真正执行 git diff）
        Path fakeRepo = tempDir.resolve("fake-repo");
        Files.createDirectories(fakeRepo.resolve(".git"));

        JsonFileDataStorageService storage = new JsonFileDataStorageService(tempDir.resolve("git-cfg").toString());
        JsonConfigRepository configRepo = new JsonConfigRepository(storage);
        McpSecurityGateway gateway = new McpSecurityGateway(new DefaultCommandPipeline(Set.of()), configRepo);
        GitDiffTool diffTool = new GitDiffTool(new GitEnvironmentService(), gateway, configRepo);

        JsonObject injectArgs = new JsonObject();
        injectArgs.addProperty("repoPath", fakeRepo.toAbsolutePath().toString());
        injectArgs.addProperty("revision", "--output=/tmp/bovini_pwned.txt");
        McpToolCallResult injectRes = diffTool.execute(injectArgs, new McpExecutionContext("test-agent"));
        assertTrue(injectRes.isError(), "前导 '-' 的 revision 参数必须被阻断");
        assertTrue(injectRes.text().contains("Invalid 'revision' parameter"));

        JsonObject traversalArgs = new JsonObject();
        traversalArgs.addProperty("repoPath", fakeRepo.toAbsolutePath().toString());
        traversalArgs.addProperty("filePath", "../../etc/passwd");
        McpToolCallResult traversalRes = diffTool.execute(traversalArgs, new McpExecutionContext("test-agent"));
        assertTrue(traversalRes.isError(), "包含 '..' 的 filePath 必须被阻断");
        assertTrue(traversalRes.text().contains("Invalid 'filePath' parameter"));
    }

    @Test
    @DisplayName("4. 验证 McpExecutionGate 单门禁：禁用工具返回 -32602、READ_ONLY 阻断非只读工具、异常隔离与资源/日志全链路脱敏")
    void testSingleGateEnforcementResourceRedactionAndLogRedaction() throws Exception {
        Path cfgDir = tempDir.resolve("gate-cfg");
        Path logDir = tempDir.resolve("gate-logs");
        JsonFileDataStorageService storage = new JsonFileDataStorageService(cfgDir.toAbsolutePath().toString());
        JsonConfigRepository configRepo = new JsonConfigRepository(storage);
        JsonSessionRepository sessionRepo = new JsonSessionRepository(storage, cfgDir.toAbsolutePath().toString());
        AppConfig appCfg = configRepo.loadConfig();
        appCfg.getMcp().setSecurityPolicy(McpSecurityPolicy.READ_ONLY.name());
        configRepo.saveConfig(appCfg);

        Clock fixedClock = Clock.fixed(Instant.parse("2026-12-17T04:00:00Z"), ZoneId.of("Asia/Shanghai"));
        McpOperationFileLogger logger = new McpOperationFileLogger(logDir, fixedClock);
        McpSecurityGateway gateway = new McpSecurityGateway(new DefaultCommandPipeline(Set.of()), configRepo, null, logger);
        McpSessionBridge bridge = new McpSessionBridge();

        AtomicBoolean toggleEnabled = new AtomicBoolean(false);
        McpToolHandler toggleTool = new McpToolHandler() {
            @Override
            public McpToolKind getToolKind() {
                return McpToolKind.READ;
            }

            @Override
            public boolean isEnabled() {
                return toggleEnabled.get();
            }

            @Override
            public McpToolSchema getSchema() {
                return new McpToolSchema("bovini_toggle_test", "Toggleable test tool", SchemaBuilder.object().build());
            }

            @Override
            public McpToolCallResult execute(JsonObject arguments, McpExecutionContext context) {
                return McpToolCallResult.success("enabled-ok");
            }
        };

        McpToolHandler crashingTool = new McpToolHandler() {
            @Override
            public McpToolKind getToolKind() {
                return McpToolKind.READ;
            }

            @Override
            public McpToolSchema getSchema() {
                return new McpToolSchema("bovini_crash_test", "Always throws runtime error", SchemaBuilder.object().build());
            }

            @Override
            public McpToolCallResult execute(JsonObject arguments, McpExecutionContext context) {
                throw new IllegalStateException("simulated backend panic");
            }
        };

        String secretPem = "-----BEGIN OPENSSH PRIVATE KEY-----\nSENSITIVE_KEY_BODY_XYZ\n-----END OPENSSH PRIVATE KEY-----";
        String fakeAwsKey = "AKIAIOSFODNN7EXAMPLE";
        String fakeOpenAiKey = "sk-proj-1234567890abcdefghijklmnop";

        McpResourceProvider leakyResourceProvider = new McpResourceProvider() {
            @Override
            public List<McpResourceSchema> listResources() {
                return List.of(new McpResourceSchema("bovini://test/leaky", "Leaky", "Test", "text/plain"));
            }

            @Override
            public boolean supports(String uri) {
                return "bovini://test/leaky".equals(uri);
            }

            @Override
            public McpResourceContent readResource(String uri, McpExecutionContext context) {
                return new McpResourceContent(uri, "text/plain",
                        "key=" + fakeAwsKey + "\nopenai=" + fakeOpenAiKey + "\n" + secretPem);
            }
        };

        McpCapabilityRegistry registry = new McpCapabilityRegistry(
                Set.of(
                        new SessionListTool(bridge, sessionRepo, gateway),
                        new SessionConnectTool(bridge, sessionRepo, gateway),
                        new OpenRemoteEditorTool(bridge, gateway),
                        new TerminalSendCommandTool(bridge, gateway),
                        toggleTool,
                        crashingTool
                ),
                Set.of(leakyResourceProvider),
                Set.of()
        );
        McpExecutionGate gate = new McpExecutionGate(registry, gateway);
        McpJsonRpcDispatcher dispatcher = new McpJsonRpcDispatcher(registry, logger, gate);

        // (A) 禁用工具不出现在 tools/list，直接调用必须返回 -32602（无法绕过 isEnabled）
        assertNull(registry.getTool("bovini_toggle_test"));
        String disabledCallRaw = dispatcher.handleRawJson(
                "{\"jsonrpc\":\"2.0\",\"id\":1,\"method\":\"tools/call\",\"params\":{\"name\":\"bovini_toggle_test\",\"arguments\":{}}}",
                "test-client");
        JsonObject disabledResp = JsonRpcMessage.gson().fromJson(disabledCallRaw, JsonObject.class);
        assertTrue(disabledResp.has("error"));
        assertEquals(JsonRpcMessage.ERR_INVALID_PARAMS, disabledResp.getAsJsonObject("error").get("code").getAsInt());

        // 开启后即可正常调用
        toggleEnabled.set(true);
        assertNotNull(registry.getTool("bovini_toggle_test"));
        String enabledCallRaw = dispatcher.handleRawJson(
                "{\"jsonrpc\":\"2.0\",\"id\":2,\"method\":\"tools/call\",\"params\":{\"name\":\"bovini_toggle_test\",\"arguments\":{}}}",
                "test-client");
        JsonObject enabledResp = JsonRpcMessage.gson().fromJson(enabledCallRaw, JsonObject.class);
        assertFalse(enabledResp.getAsJsonObject("result").get("isError").getAsBoolean());

        // (B) 未知工具统一返回 -32602
        String unknownRaw = dispatcher.handleRawJson(
                "{\"jsonrpc\":\"2.0\",\"id\":3,\"method\":\"tools/call\",\"params\":{\"name\":\"bovini_nonexistent\",\"arguments\":{}}}",
                "test-client");
        JsonObject unknownResp = JsonRpcMessage.gson().fromJson(unknownRaw, JsonObject.class);
        assertEquals(JsonRpcMessage.ERR_INVALID_PARAMS, unknownResp.getAsJsonObject("error").get("code").getAsInt());

        // (C) READ_ONLY 策略下：单门禁阻断 bovini_open_session / bovini_open_remote_editor / bovini_terminal_send，放行 bovini_list_sessions
        for (String blockedTool : List.of("bovini_open_session", "bovini_open_remote_editor", "bovini_terminal_send")) {
            String respRaw = dispatcher.handleRawJson(
                    "{\"jsonrpc\":\"2.0\",\"id\":4,\"method\":\"tools/call\",\"params\":{\"name\":\"" + blockedTool + "\",\"arguments\":{\"sessionName\":\"prod\",\"remotePath\":\"/etc/hosts\",\"command\":\"ls\"}}}",
                    "test-client");
            JsonObject respObj = JsonRpcMessage.gson().fromJson(respRaw, JsonObject.class);
            assertTrue(respObj.getAsJsonObject("result").get("isError").getAsBoolean(),
                    "READ_ONLY 下工具 [" + blockedTool + "] 必须在单门禁层被拦截");
            String text = respObj.getAsJsonObject("result").getAsJsonArray("content").get(0).getAsJsonObject().get("text").getAsString();
            assertTrue(text.contains("READ_ONLY"));
        }

        String allowedReadRaw = dispatcher.handleRawJson(
                "{\"jsonrpc\":\"2.0\",\"id\":5,\"method\":\"tools/call\",\"params\":{\"name\":\"bovini_list_sessions\",\"arguments\":{}}}",
                "test-client");
        JsonObject allowedReadResp = JsonRpcMessage.gson().fromJson(allowedReadRaw, JsonObject.class);
        assertFalse(allowedReadResp.getAsJsonObject("result").get("isError").getAsBoolean());

        // (D) 后端抛出异常时由单门禁隔离为受控 isError=true 工具结果（而非 JSON-RPC 崩溃）
        String crashRaw = dispatcher.handleRawJson(
                "{\"jsonrpc\":\"2.0\",\"id\":6,\"method\":\"tools/call\",\"params\":{\"name\":\"bovini_crash_test\",\"arguments\":{}}}",
                "test-client");
        JsonObject crashResp = JsonRpcMessage.gson().fromJson(crashRaw, JsonObject.class);
        assertTrue(crashResp.has("result"));
        assertTrue(crashResp.getAsJsonObject("result").get("isError").getAsBoolean());

        // (E) resources/read 必须强制脱敏私钥、AWS AK、OpenAI sk- Key，且日志文件也绝不留存明文凭据
        String resReadRaw = dispatcher.handleRawJson(
                "{\"jsonrpc\":\"2.0\",\"id\":7,\"method\":\"resources/read\",\"params\":{\"uri\":\"bovini://test/leaky\"}}",
                "test-client");
        JsonObject resReadResp = JsonRpcMessage.gson().fromJson(resReadRaw, JsonObject.class);
        String redactedText = resReadResp.getAsJsonObject("result")
                .getAsJsonArray("contents").get(0).getAsJsonObject().get("text").getAsString();
        assertFalse(redactedText.contains("SENSITIVE_KEY_BODY_XYZ"));
        assertFalse(redactedText.contains(fakeAwsKey));
        assertFalse(redactedText.contains(fakeOpenAiKey));
        assertTrue(redactedText.contains("[REDACTED_BY_BOVINISHELL]"));

        // 传入包含明文密钥的 RPC 请求，确认按天日志文件自动脱敏
        dispatcher.handleRawJson(
                "{\"jsonrpc\":\"2.0\",\"id\":8,\"method\":\"tools/call\",\"params\":{\"name\":\"bovini_toggle_test\",\"arguments\":{\"DB_PASSWORD\":\"UltraSecret999!\",\"key\":\"" + fakeAwsKey + "\"}}}",
                "test-client");
        Path dailyLog = logger.resolveDailyLogFile(LocalDate.of(2026, 12, 17));
        String logText = Files.readString(dailyLog, StandardCharsets.UTF_8);
        assertFalse(logText.contains("UltraSecret999!"), "操作日志必须脱敏入参明文密码");
        assertFalse(logText.contains(fakeAwsKey), "操作日志必须脱敏入参 AWS AK");
        assertFalse(logText.contains("SENSITIVE_KEY_BODY_XYZ"), "操作日志必须脱敏资源私钥内容");
    }

    private static int sendRawHttpStatus(int port, String rawHttpRequest) throws Exception {
        try (Socket socket = new Socket("127.0.0.1", port)) {
            socket.setSoTimeout(3000);
            OutputStream out = socket.getOutputStream();
            out.write(rawHttpRequest.getBytes(StandardCharsets.US_ASCII));
            out.flush();
            BufferedReader reader = new BufferedReader(new InputStreamReader(socket.getInputStream(), StandardCharsets.US_ASCII));
            String statusLine = reader.readLine();
            assertNotNull(statusLine, "应收到 HTTP 状态行");
            String[] parts = statusLine.split("\\s+");
            assertTrue(parts.length >= 2, "非法 HTTP 状态行: " + statusLine);
            return Integer.parseInt(parts[1]);
        }
    }
}
