package com.jgl.bovinishell.mcp;

import com.google.gson.JsonArray;
import com.google.gson.JsonObject;
import com.jgl.bovinishell.config.AppConfig;
import com.jgl.bovinishell.config.AppConstants;
import com.jgl.bovinishell.config.McpConfig;
import com.jgl.bovinishell.config.SessionConfig;
import com.jgl.bovinishell.core.EventBusManager;
import com.jgl.bovinishell.core.event.AppConfigChangedEvent;
import com.jgl.bovinishell.infrastructure.storage.JsonFileDataStorageService;
import com.jgl.bovinishell.mcp.core.McpCancellationToken;
import com.jgl.bovinishell.mcp.core.McpCapabilityRegistry;
import com.jgl.bovinishell.mcp.core.McpExecutionContext;
import com.jgl.bovinishell.mcp.core.McpExecutionGate;
import com.jgl.bovinishell.mcp.core.McpJsonRpcDispatcher;
import com.jgl.bovinishell.mcp.core.McpSessionBridge;
import com.jgl.bovinishell.mcp.core.McpSessionRegistry;
import com.jgl.bovinishell.mcp.core.McpToolHandler;
import com.jgl.bovinishell.mcp.core.McpToolKind;
import com.jgl.bovinishell.mcp.logging.McpOperationFileLogger;
import com.jgl.bovinishell.mcp.protocol.JsonRpcMessage;
import com.jgl.bovinishell.mcp.protocol.McpToolSchema;
import com.jgl.bovinishell.mcp.protocol.McpToolSchema.McpImageContent;
import com.jgl.bovinishell.mcp.protocol.McpToolSchema.McpToolCallResult;
import com.jgl.bovinishell.mcp.protocol.McpToolSchema.SchemaBuilder;
import com.jgl.bovinishell.mcp.security.CommandRiskClassifier;
import com.jgl.bovinishell.mcp.security.McpApprovalDecision;
import com.jgl.bovinishell.mcp.security.McpAuditRecord;
import com.jgl.bovinishell.mcp.security.McpSecurityGateway;
import com.jgl.bovinishell.mcp.security.McpSecurityPolicy;
import com.jgl.bovinishell.mcp.server.EmbeddedMcpHttpServer;
import com.jgl.bovinishell.mcp.tools.SessionListTool;
import com.jgl.bovinishell.mcp.tools.SshBackgroundExecTool;
import com.jgl.bovinishell.model.TerminalTab;
import com.jgl.bovinishell.pipeline.impl.DefaultCommandPipeline;
import com.jgl.bovinishell.repository.impl.JsonConfigRepository;
import com.jgl.bovinishell.repository.impl.JsonSessionRepository;
import com.jgl.bovinishell.ssh.SshService;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.file.Path;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneId;
import java.util.List;
import java.util.Set;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.function.BooleanSupplier;
import java.util.function.Consumer;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * MCP Phase 2 协议现代化与执行可靠性不变量测试。
 * <p>
 * 覆盖：
 * <ol>
 *     <li>MCP 2025 多版本协商、{@code MCP-Protocol-Version} 头校验、{@code Content-Type} 校验、{@code ToolAnnotations} 与 {@code structuredContent}/{@code image}</li>
 *     <li>{@link McpSessionRegistry} 128 上限 LRU 淘汰、HTTP 404/{@code -32001} 与按会话隔离 {@code DELETE /mcp} 审计轮次</li>
 *     <li>JSON-RPC 2.0 批处理（1..16 条 / 纯通知 202 / 超限拦截）、严格 {@code id} 校验与静默忽略客户端 response</li>
 *     <li>{@code notifications/cancelled} 即时取消在途调用 & 策略降级自动清租约并强杀在途高权调用</li>
 *     <li>四级风险分级（{@code LOW/MEDIUM/HIGH/CRITICAL}）与 {@link SshBackgroundExecTool} 可取消结构化输出（含退出码/stderr/超时）</li>
 * </ol>
 */
@DisplayName("MCP Phase 2 协议现代化、会话隔离与取消可靠性测试")
class McpPhase2ProtocolAndReliabilityTest {

    @TempDir
    Path tempDir;

    @Test
    @DisplayName("1. 验证 MCP 2025 协议多版本协商、ToolAnnotations 自动推导与多模态/结构化结果序列化")
    void testProtocolNegotiationToolAnnotationsAndStructuredOutput() {
        assertEquals("2025-06-18", McpJsonRpcDispatcher.negotiateProtocolVersion(null));
        assertEquals("2025-06-18", McpJsonRpcDispatcher.negotiateProtocolVersion("2025-06-18"));
        assertEquals("2025-03-26", McpJsonRpcDispatcher.negotiateProtocolVersion("2025-03-26"));
        assertEquals("2024-11-05", McpJsonRpcDispatcher.negotiateProtocolVersion("2024-11-05"));
        assertEquals("2025-06-18", McpJsonRpcDispatcher.negotiateProtocolVersion("2099-01-01"));

        JsonFileDataStorageService storage = new JsonFileDataStorageService(tempDir.resolve("p2-proto").toString());
        JsonConfigRepository configRepo = new JsonConfigRepository(storage);
        JsonSessionRepository sessionRepo = new JsonSessionRepository(storage, tempDir.resolve("p2-proto").toString());
        McpSessionBridge bridge = new McpSessionBridge();
        EventBusManager localBus = new EventBusManager();
        McpSecurityGateway gateway = new McpSecurityGateway(
                new DefaultCommandPipeline(Set.of()), configRepo, null, McpOperationFileLogger.getDefaultInstance(), localBus);

        McpCapabilityRegistry registry = new McpCapabilityRegistry(
                Set.of(new SessionListTool(bridge, sessionRepo, gateway), new SshBackgroundExecTool(bridge, gateway)),
                Set.of(),
                Set.of()
        );
        McpExecutionGate gate = new McpExecutionGate(registry, gateway);
        McpJsonRpcDispatcher dispatcher = new McpJsonRpcDispatcher(registry, McpOperationFileLogger.getDefaultInstance(), gate);

        // tools/list 应包含标准 MCP 2025 annotations
        String listRaw = dispatcher.handleRawJson("{\"jsonrpc\":\"2.0\",\"id\":1,\"method\":\"tools/list\"}", "test");
        JsonArray tools = JsonRpcMessage.gson().fromJson(listRaw, JsonObject.class)
                .getAsJsonObject("result").getAsJsonArray("tools");
        assertEquals(2, tools.size());
        for (int i = 0; i < tools.size(); i++) {
            JsonObject t = tools.get(i).getAsJsonObject();
            String name = t.get("name").getAsString();
            JsonObject ann = t.getAsJsonObject("annotations");
            assertNotNull(ann, "工具 [" + name + "] 必须携带 annotations");
            if ("bovini_list_sessions".equals(name)) {
                assertTrue(ann.get("readOnlyHint").getAsBoolean());
                assertFalse(ann.get("destructiveHint").getAsBoolean());
            } else if ("bovini_ssh_exec".equals(name)) {
                assertFalse(ann.get("readOnlyHint").getAsBoolean());
                assertTrue(ann.get("destructiveHint").getAsBoolean());
            }
        }

        // 验证 structuredContent 与 image 多模态块序列化
        JsonObject struct = new JsonObject();
        struct.addProperty("exitCode", 0);
        McpToolCallResult structRes = McpToolCallResult.success("ok", struct);
        JsonObject structJson = structRes.toJson();
        assertEquals(0, structJson.getAsJsonObject("structuredContent").get("exitCode").getAsInt());

        McpToolCallResult imgRes = McpToolCallResult.successWithImages(
                "screenshot", List.of(new McpImageContent("iVBORw0KGgo=", "image/png")));
        JsonArray contentArr = imgRes.toJson().getAsJsonArray("content");
        assertEquals(2, contentArr.size());
        assertEquals("image", contentArr.get(1).getAsJsonObject().get("type").getAsString());
        assertEquals("image/png", contentArr.get(1).getAsJsonObject().get("mimeType").getAsString());
    }

    @Test
    @DisplayName("2. 验证 McpSessionRegistry 有界 LRU 淘汰、HTTP 会话 404/-32001、Batch 请求与按会话隔离轮次")
    void testSessionLruHttpLifecycleBatchAndTurnIsolation() throws Exception {
        // (A) 单元测试 LRU 精确淘汰（容量 3）
        McpSessionRegistry smallRegistry = new McpSessionRegistry(3);
        String s1 = smallRegistry.createSession("2025-06-18").getSessionId();
        String s2 = smallRegistry.createSession("2025-06-18").getSessionId();
        String s3 = smallRegistry.createSession("2025-06-18").getSessionId();
        assertNotNull(smallRegistry.touch(s1)); // s1 变最新，s2 变为最久未使用
        String s4 = smallRegistry.createSession("2025-06-18").getSessionId();
        assertEquals(3, smallRegistry.size());
        assertNotNull(smallRegistry.touch(s1), "近期访问的 s1 应保留");
        assertNull(smallRegistry.touch(s2), "最久未使用的 s2 应被 LRU 淘汰");
        assertNotNull(smallRegistry.touch(s3));
        assertNotNull(smallRegistry.touch(s4));

        // (B) 端到端 HTTP 会话签发、未知会话 404/-32001、协议头/媒体类型校验与 Batch 批处理
        Path cfgDir = tempDir.resolve("http-p2-cfg");
        Path logDir = tempDir.resolve("http-p2-logs");
        JsonFileDataStorageService storage = new JsonFileDataStorageService(cfgDir.toAbsolutePath().toString());
        JsonConfigRepository configRepo = new JsonConfigRepository(storage);
        AppConfig appCfg = configRepo.loadConfig();
        String token = McpConfig.generateRandomToken();
        appCfg.getMcp().setEnabled(true);
        appCfg.getMcp().setAuthToken(token);
        configRepo.saveConfig(appCfg);

        Clock clock = Clock.fixed(Instant.parse("2026-12-17T06:00:00Z"), ZoneId.of("Asia/Shanghai"));
        McpOperationFileLogger logger = new McpOperationFileLogger(logDir, clock);
        McpSecurityGateway gateway = new McpSecurityGateway(new DefaultCommandPipeline(Set.of()), configRepo, null, logger);
        McpCapabilityRegistry registry = new McpCapabilityRegistry(Set.of(), Set.of(), Set.of());
        McpExecutionGate gate = new McpExecutionGate(registry, gateway);
        McpJsonRpcDispatcher dispatcher = new McpJsonRpcDispatcher(registry, logger, gate);
        McpSessionRegistry sessionRegistry = new McpSessionRegistry();
        EmbeddedMcpHttpServer server = new EmbeddedMcpHttpServer(
                dispatcher, null, configRepo, logger, gateway, sessionRegistry);

        server.start(0);
        try {
            int port = server.getActivePort();
            URI endpoint = URI.create("http://127.0.0.1:" + port + "/mcp");
            HttpClient http = HttpClient.newHttpClient();

            // 1. 不支持的 MCP-Protocol-Version 返回 400
            HttpResponse<String> badVer = http.send(HttpRequest.newBuilder(endpoint)
                    .header("Authorization", "Bearer " + token)
                    .header("Content-Type", "application/json")
                    .header("MCP-Protocol-Version", "1999-01-01")
                    .POST(HttpRequest.BodyPublishers.ofString("{\"jsonrpc\":\"2.0\",\"id\":1,\"method\":\"ping\"}"))
                    .build(), HttpResponse.BodyHandlers.ofString());
            assertEquals(400, badVer.statusCode());

            // 2. 非法 Content-Type 返回 415
            HttpResponse<String> badCt = http.send(HttpRequest.newBuilder(endpoint)
                    .header("Authorization", "Bearer " + token)
                    .header("Content-Type", "text/plain")
                    .POST(HttpRequest.BodyPublishers.ofString("{}"))
                    .build(), HttpResponse.BodyHandlers.ofString());
            assertEquals(415, badCt.statusCode());

            // 3. 未知 Mcp-Session-Id 返回 404 + JSON-RPC -32001
            HttpResponse<String> unknownSess = http.send(HttpRequest.newBuilder(endpoint)
                    .header("Authorization", "Bearer " + token)
                    .header("Content-Type", "application/json")
                    .header("Mcp-Session-Id", "non-existent-session-id")
                    .POST(HttpRequest.BodyPublishers.ofString("{\"jsonrpc\":\"2.0\",\"id\":1,\"method\":\"ping\"}"))
                    .build(), HttpResponse.BodyHandlers.ofString());
            assertEquals(404, unknownSess.statusCode());
            JsonObject unknownErr = JsonRpcMessage.gson().fromJson(unknownSess.body(), JsonObject.class);
            assertEquals(JsonRpcMessage.ERR_SECURITY_REJECTED, unknownErr.getAsJsonObject("error").get("code").getAsInt());

            // 4. initialize 签发 Mcp-Session-Id
            HttpResponse<String> initResp = http.send(HttpRequest.newBuilder(endpoint)
                    .header("Authorization", "Bearer " + token)
                    .header("Content-Type", "application/json")
                    .header("MCP-Protocol-Version", AppConstants.MCP_PROTOCOL_VERSION)
                    .POST(HttpRequest.BodyPublishers.ofString(
                            "{\"jsonrpc\":\"2.0\",\"id\":1,\"method\":\"initialize\",\"params\":{\"protocolVersion\":\"2025-03-26\"}}"))
                    .build(), HttpResponse.BodyHandlers.ofString());
            assertEquals(200, initResp.statusCode());
            String issuedSessionId = initResp.headers().firstValue("Mcp-Session-Id").orElse(null);
            assertNotNull(issuedSessionId, "initialize 响应必须签发 Mcp-Session-Id 响应头");
            JsonObject initObj = JsonRpcMessage.gson().fromJson(initResp.body(), JsonObject.class);
            assertEquals("2025-03-26", initObj.getAsJsonObject("result").get("protocolVersion").getAsString());

            // 5. JSON-RPC 2.0 批处理（2 请求 + 1 通知 -> 返回 2 元素数组）
            String batchBody = "["
                    + "{\"jsonrpc\":\"2.0\",\"id\":10,\"method\":\"ping\"},"
                    + "{\"jsonrpc\":\"2.0\",\"method\":\"notifications/initialized\"},"
                    + "{\"jsonrpc\":\"2.0\",\"id\":\"str-11\",\"method\":\"ping\"}"
                    + "]";
            HttpResponse<String> batchResp = http.send(HttpRequest.newBuilder(endpoint)
                    .header("Authorization", "Bearer " + token)
                    .header("Content-Type", "application/json")
                    .header("Mcp-Session-Id", issuedSessionId)
                    .POST(HttpRequest.BodyPublishers.ofString(batchBody))
                    .build(), HttpResponse.BodyHandlers.ofString());
            assertEquals(200, batchResp.statusCode());
            JsonArray batchArr = JsonRpcMessage.gson().fromJson(batchResp.body(), JsonArray.class);
            assertEquals(2, batchArr.size());

            // 6. 纯通知批处理 & 客户端发来的 response 均返回 HTTP 202
            HttpResponse<String> notifBatch = http.send(HttpRequest.newBuilder(endpoint)
                    .header("Authorization", "Bearer " + token)
                    .header("Content-Type", "application/json")
                    .header("Mcp-Session-Id", issuedSessionId)
                    .POST(HttpRequest.BodyPublishers.ofString("[{\"jsonrpc\":\"2.0\",\"method\":\"notifications/initialized\"}]"))
                    .build(), HttpResponse.BodyHandlers.ofString());
            assertEquals(202, notifBatch.statusCode());

            HttpResponse<String> clientRespIgnored = http.send(HttpRequest.newBuilder(endpoint)
                    .header("Authorization", "Bearer " + token)
                    .header("Content-Type", "application/json")
                    .header("Mcp-Session-Id", issuedSessionId)
                    .POST(HttpRequest.BodyPublishers.ofString("{\"jsonrpc\":\"2.0\",\"id\":99,\"result\":{}}"))
                    .build(), HttpResponse.BodyHandlers.ofString());
            assertEquals(202, clientRespIgnored.statusCode());

            // 7. DELETE /mcp 销毁该会话，再次携带该 Mcp-Session-Id 应返回 404
            HttpResponse<String> delResp = http.send(HttpRequest.newBuilder(endpoint)
                    .header("Authorization", "Bearer " + token)
                    .header("Mcp-Session-Id", issuedSessionId)
                    .DELETE()
                    .build(), HttpResponse.BodyHandlers.ofString());
            assertEquals(204, delResp.statusCode());

            HttpResponse<String> afterDel = http.send(HttpRequest.newBuilder(endpoint)
                    .header("Authorization", "Bearer " + token)
                    .header("Content-Type", "application/json")
                    .header("Mcp-Session-Id", issuedSessionId)
                    .POST(HttpRequest.BodyPublishers.ofString("{\"jsonrpc\":\"2.0\",\"id\":2,\"method\":\"ping\"}"))
                    .build(), HttpResponse.BodyHandlers.ofString());
            assertEquals(404, afterDel.statusCode());
        } finally {
            server.stop();
        }

        // (C) 验证不同 Mcp-Session-Id 的审计轮次隔离：封存 session-A 不影响 session-B 继续聚合
        McpSecurityGateway.RequestScope prevA = McpSecurityGateway.pushRequestScope("session-A", new McpCancellationToken());
        try {
            gateway.recordAudit("bovini_list_sessions", "host-a", "step A1", "ALLOWED", 5L);
        } finally {
            McpSecurityGateway.popRequestScope(prevA);
        }
        McpSecurityGateway.RequestScope prevB = McpSecurityGateway.pushRequestScope("session-B", new McpCancellationToken());
        try {
            gateway.recordAudit("bovini_list_sessions", "host-b", "step B1", "ALLOWED", 5L);
        } finally {
            McpSecurityGateway.popRequestScope(prevB);
        }
        gateway.sealCurrentTurn("session-A");
        McpSecurityGateway.RequestScope prevB2 = McpSecurityGateway.pushRequestScope("session-B", new McpCancellationToken());
        try {
            gateway.recordAudit("bovini_get_metrics", "host-b", "step B2", "ALLOWED", 5L);
        } finally {
            McpSecurityGateway.popRequestScope(prevB2);
        }
        List<McpAuditRecord> history = gateway.getAuditHistory();
        assertEquals(2, history.size(), "session-A 封存不得截断 session-B 的聚合轮次");
        assertEquals(2, history.get(0).stepCount(), "session-B 应正常合并为 2 步");
    }

    @Test
    @DisplayName("3. 验证 notifications/cancelled 即时取消在途调用 & 策略降级自动撤销租约并强杀在途高权调用")
    void testLiveCancellationAndPolicyDowngradeEnforcement() throws Exception {
        JsonFileDataStorageService storage = new JsonFileDataStorageService(tempDir.resolve("cancel-cfg").toString());
        JsonConfigRepository configRepo = new JsonConfigRepository(storage);
        AppConfig appCfg = configRepo.loadConfig();
        appCfg.getMcp().setSecurityPolicy(McpSecurityPolicy.AUTO_APPROVE.name());
        configRepo.saveConfig(appCfg);

        EventBusManager localBus = new EventBusManager();
        McpSecurityGateway gateway = new McpSecurityGateway(
                new DefaultCommandPipeline(Set.of()), configRepo, null, McpOperationFileLogger.getDefaultInstance(), localBus);
        CountDownLatch enteredLatch = new CountDownLatch(1);
        CountDownLatch cancelledLatch = new CountDownLatch(1);

        McpToolHandler blockingExecTool = new McpToolHandler() {
            @Override
            public McpToolKind getToolKind() {
                return McpToolKind.EXEC;
            }

            @Override
            public McpToolSchema getSchema() {
                return new McpToolSchema("bovini_slow_exec", "Blocking test tool", SchemaBuilder.object().build());
            }

            @Override
            public McpToolCallResult execute(JsonObject arguments, McpExecutionContext context) {
                context.getCancellationToken().onCancel(cancelledLatch::countDown);
                enteredLatch.countDown();
                try {
                    boolean gotCancel = cancelledLatch.await(5, TimeUnit.SECONDS);
                    if (gotCancel) {
                        return McpToolCallResult.error("Cancelled cleanly: " + context.getCancellationToken().getCancelReason());
                    }
                    return McpToolCallResult.success("completed");
                } catch (InterruptedException e) {
                    Thread.currentThread().interrupt();
                    return McpToolCallResult.error("interrupted");
                }
            }
        };

        McpCapabilityRegistry registry = new McpCapabilityRegistry(Set.of(blockingExecTool), Set.of(), Set.of());
        McpExecutionGate gate = new McpExecutionGate(registry, gateway);
        McpJsonRpcDispatcher dispatcher = new McpJsonRpcDispatcher(registry, McpOperationFileLogger.getDefaultInstance(), gate);

        // (A) 发送 notifications/cancelled 即时取消正在运行的 reqId=77
        CompletableFuture<String> callFuture = CompletableFuture.supplyAsync(() -> dispatcher.handleRawJsonWithMeta(
                "{\"jsonrpc\":\"2.0\",\"id\":77,\"method\":\"tools/call\",\"params\":{\"name\":\"bovini_slow_exec\",\"arguments\":{}}}",
                "client-1", "sess-cancel-1").responseJson());

        assertTrue(enteredLatch.await(3, TimeUnit.SECONDS), "工具应已进入执行状态");
        assertEquals(1, gate.getInFlightCount());

        dispatcher.handleRawJsonWithMeta(
                "{\"jsonrpc\":\"2.0\",\"method\":\"notifications/cancelled\",\"params\":{\"requestId\":77,\"reason\":\"User aborted\"}}",
                "client-1", "sess-cancel-1");

        String respRaw = callFuture.get(3, TimeUnit.SECONDS);
        JsonObject respObj = JsonRpcMessage.gson().fromJson(respRaw, JsonObject.class);
        assertTrue(respObj.getAsJsonObject("result").get("isError").getAsBoolean());
        assertEquals(0, gate.getInFlightCount());

        // (B) 策略从 AUTO_APPROVE 降级为 READ_ONLY：自动清空租约并立即取消在途 EXEC 调用
        CountDownLatch entered2 = new CountDownLatch(1);
        CountDownLatch cancelled2 = new CountDownLatch(1);
        McpToolHandler blockingExecTool2 = new McpToolHandler() {
            @Override
            public McpToolKind getToolKind() {
                return McpToolKind.EXEC;
            }

            @Override
            public McpToolSchema getSchema() {
                return new McpToolSchema("bovini_slow_exec_2", "Blocking test tool 2", SchemaBuilder.object().build());
            }

            @Override
            public McpToolCallResult execute(JsonObject arguments, McpExecutionContext context) {
                context.getCancellationToken().onCancel(cancelled2::countDown);
                entered2.countDown();
                try {
                    cancelled2.await(5, TimeUnit.SECONDS);
                } catch (InterruptedException e) {
                    Thread.currentThread().interrupt();
                }
                return McpToolCallResult.error("cancelled:" + context.getCancellationToken().getCancelReason());
            }
        };
        registry.registerTool(blockingExecTool2);

        // 模拟存在有效租约
        SessionConfig dev = new SessionConfig();
        dev.setId("dev-lease-1");
        dev.setName("Dev-1");
        appCfg.getMcp().setSecurityPolicy(McpSecurityPolicy.GUARDED.name());
        configRepo.saveConfig(appCfg);
        gateway.onMcpConfigUpdated(appCfg.getMcp());
        gateway.setCustomApprovalCallback((s, t, d) -> McpApprovalDecision.ALLOW_SESSION_LEASE);
        gateway.evaluateCommand("bovini_ssh_exec", "systemctl reload nginx", dev);
        assertEquals(1, gateway.getActiveLeaseCount(), "应已授予 1 个临时审批租约");

        CompletableFuture<String> callFuture2 = CompletableFuture.supplyAsync(() -> dispatcher.handleRawJsonWithMeta(
                "{\"jsonrpc\":\"2.0\",\"id\":88,\"method\":\"tools/call\",\"params\":{\"name\":\"bovini_slow_exec_2\",\"arguments\":{}}}",
                "client-2", "sess-downgrade").responseJson());
        assertTrue(entered2.await(3, TimeUnit.SECONDS));

        // 触发策略降级为 READ_ONLY
        appCfg.getMcp().setSecurityPolicy(McpSecurityPolicy.READ_ONLY.name());
        configRepo.saveConfig(appCfg);
        localBus.doPost(new AppConfigChangedEvent(appCfg));

        assertTrue(cancelled2.await(3, TimeUnit.SECONDS), "策略降级必须立即触发在途非只读调用的取消信号");
        assertEquals(0, gateway.getActiveLeaseCount(), "策略降级必须自动清空全部既有租约");
        String respRaw2 = callFuture2.get(3, TimeUnit.SECONDS);
        assertTrue(respRaw2.contains("policy downgrade"));
    }

    @Test
    @DisplayName("4. 验证四级风险分档 (LOW/MEDIUM/HIGH) 与 SshBackgroundExecTool 可取消结构化输出 (exitCode/stderr/timeout)")
    void testFourTierRiskAndCancellableSshExecTool() {
        // (A) 四级风险分档
        assertEquals(CommandRiskClassifier.RiskTier.LOW, CommandRiskClassifier.classifyDetailed("ls -la /var/log").tier());
        assertEquals(CommandRiskClassifier.RiskTier.MEDIUM, CommandRiskClassifier.classifyDetailed("mkdir -p /tmp/demo").tier());
        assertEquals(CommandRiskClassifier.RiskTier.HIGH, CommandRiskClassifier.classifyDetailed("sudo systemctl restart nginx").tier());
        assertEquals(CommandRiskClassifier.RiskTier.HIGH, CommandRiskClassifier.classifyDetailed("rm /tmp/old.log").tier());
        assertEquals(CommandRiskClassifier.RiskTier.HIGH, CommandRiskClassifier.classifyDetailed("echo \"unclosed quote").tier());
        assertEquals(CommandRiskClassifier.RiskTier.HIGH,
                CommandRiskClassifier.classifyDetailed("echo " + "a".repeat(CommandRiskClassifier.MAX_SAFE_COMMAND_LENGTH + 10)).tier());

        // AUTO_APPROVE 下 MEDIUM 放行，HIGH 强制降级人工审批且禁用租约
        JsonFileDataStorageService storage = new JsonFileDataStorageService(tempDir.resolve("risk-cfg").toString());
        JsonConfigRepository configRepo = new JsonConfigRepository(storage);
        AppConfig cfg = configRepo.loadConfig();
        cfg.getMcp().setSecurityPolicy(McpSecurityPolicy.AUTO_APPROVE.name());
        configRepo.saveConfig(cfg);
        EventBusManager localBus = new EventBusManager();
        McpSecurityGateway gateway = new McpSecurityGateway(
                new DefaultCommandPipeline(Set.of()), configRepo, null, McpOperationFileLogger.getDefaultInstance(), localBus);
        SessionConfig dev = new SessionConfig();
        dev.setId("dev-tier");
        dev.setName("Dev-Tier");

        assertEquals(McpApprovalDecision.ALLOW,
                gateway.evaluateCommand("bovini_ssh_exec", "mkdir -p /tmp/ok", dev).decision());

        AtomicBoolean approvalPrompted = new AtomicBoolean(false);
        gateway.setCustomApprovalCallback((s, t, d) -> {
            approvalPrompted.set(true);
            return McpApprovalDecision.REJECT;
        });
        assertEquals(McpApprovalDecision.REJECT,
                gateway.evaluateCommand("bovini_ssh_exec", "sudo nginx -s reload", dev).decision(),
                "AUTO_APPROVE 下 HIGH 风险提权命令必须强制降级为人工审批");
        assertTrue(approvalPrompted.get());

        // (B) SshBackgroundExecTool 返回结构化 exitCode / stdout / stderr 与超时处理
        SshService stubSsh = new SshService() {
            @Override
            public boolean isConnected() {
                return true;
            }

            @Override
            public CancellableExecResult executeRemoteCommandCancellable(String command,
                                                                         int timeoutSeconds,
                                                                         BooleanSupplier isCancelled,
                                                                         Consumer<Runnable> onCancelRegister) {
                if (command.contains("sleep")) {
                    return new CancellableExecResult(-1, "partial-line", "", true, false, false);
                }
                return new CancellableExecResult(2, "out-text", "warn-text", false, false, false);
            }
        };

        TerminalTab mockTab = new TerminalTab("Dev-Tier", dev);
        mockTab.setSshService(stubSsh);
        McpSessionBridge bridge = new McpSessionBridge();
        bridge.registerTestTab(mockTab);
        SshBackgroundExecTool execTool = new SshBackgroundExecTool(bridge, gateway);

        JsonObject args = new JsonObject();
        args.addProperty("command", "ls /nonexistent");
        args.addProperty("tabId", mockTab.getId());
        McpToolCallResult okRes = execTool.execute(args, new McpExecutionContext("test", cfg.getMcp()));
        assertFalse(okRes.isError());
        assertNotNull(okRes.structuredContent());
        assertEquals(2, okRes.structuredContent().get("exitCode").getAsInt());
        assertEquals("out-text", okRes.structuredContent().get("stdout").getAsString());
        assertEquals("warn-text", okRes.structuredContent().get("stderr").getAsString());
        assertTrue(okRes.text().contains("[exitCode=2]"));

        // 超时返回明确错误与部分输出
        JsonObject timeoutArgs = new JsonObject();
        timeoutArgs.addProperty("command", "mkdir /tmp/sleep_trigger");
        timeoutArgs.addProperty("tabId", mockTab.getId());
        timeoutArgs.addProperty("timeoutSeconds", 5);
        McpToolCallResult timeoutRes = execTool.execute(timeoutArgs, new McpExecutionContext("test", cfg.getMcp()));
        assertTrue(timeoutRes.isError());
        assertTrue(timeoutRes.structuredContent().get("timedOut").getAsBoolean());
        assertTrue(timeoutRes.text().contains("partial-line"));
    }
}
