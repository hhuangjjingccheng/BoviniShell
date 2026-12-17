package com.jgl.bovinishell.mcp;

import com.google.gson.JsonArray;
import com.google.gson.JsonObject;
import com.jgl.bovinishell.config.AppConfig;
import com.jgl.bovinishell.config.McpConfig;
import com.jgl.bovinishell.config.PortForwardRule;
import com.jgl.bovinishell.config.SessionConfig;
import com.jgl.bovinishell.infrastructure.storage.JsonFileDataStorageService;
import com.jgl.bovinishell.mcp.core.McpCapabilityRegistry;
import com.jgl.bovinishell.mcp.core.McpExecutionContext;
import com.jgl.bovinishell.mcp.core.McpExecutionGate;
import com.jgl.bovinishell.mcp.core.McpJsonRpcDispatcher;
import com.jgl.bovinishell.mcp.core.McpSessionBridge;
import com.jgl.bovinishell.mcp.core.McpSessionBridge.TabResolutionResult;
import com.jgl.bovinishell.mcp.core.McpSessionRegistry;
import com.jgl.bovinishell.mcp.core.McpToolHandler;
import com.jgl.bovinishell.mcp.core.McpToolKind;
import com.jgl.bovinishell.mcp.job.McpBackgroundJobManager;
import com.jgl.bovinishell.mcp.logging.McpOperationFileLogger;
import com.jgl.bovinishell.mcp.protocol.McpToolSchema;
import com.jgl.bovinishell.mcp.protocol.McpToolSchema.McpToolCallResult;
import com.jgl.bovinishell.mcp.protocol.McpToolSchema.SchemaBuilder;
import com.jgl.bovinishell.mcp.security.McpApprovalDecision;
import com.jgl.bovinishell.mcp.security.McpSecurityGateway;
import com.jgl.bovinishell.mcp.security.McpSecurityPolicy;
import com.jgl.bovinishell.mcp.server.EmbeddedMcpHttpServer;
import com.jgl.bovinishell.mcp.server.EmbeddedMcpHttpServer.McpClientConfigFormat;
import com.jgl.bovinishell.mcp.tools.JobPollTool;
import com.jgl.bovinishell.mcp.tools.JobStartTool;
import com.jgl.bovinishell.mcp.tools.JobStopTool;
import com.jgl.bovinishell.mcp.tools.PlaybookListTool;
import com.jgl.bovinishell.mcp.tools.PlaybookRunTool;
import com.jgl.bovinishell.mcp.tools.SshExecManyTool;
import com.jgl.bovinishell.mcp.tools.TerminalSendKeysTool;
import com.jgl.bovinishell.mcp.tools.TerminalWaitTool;
import com.jgl.bovinishell.mcp.tools.TunnelListTool;
import com.jgl.bovinishell.mcp.tools.TunnelManageTool;
import com.jgl.bovinishell.model.TerminalTab;
import com.jgl.bovinishell.pipeline.impl.DefaultCommandPipeline;
import com.jgl.bovinishell.repository.impl.JsonConfigRepository;
import com.jgl.bovinishell.ssh.SshService;
import com.jgl.bovinishell.ui.dialog.settings.McpSettingsPanel;
import org.apache.sshd.common.util.net.SshdSocketAddress;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.nio.file.Path;
import java.time.Clock;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicReference;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * MCP Phase 4 多协议生态扩展、进度流与歧义防护测试。
 * <p>
 * 覆盖：
 * <ol>
 *     <li>{@link McpSessionBridge#resolveTabStrict} 多同名/同 IP 标签歧义 Fail-Closed 防误判</li>
 *     <li>{@link TunnelListTool} & {@link TunnelManageTool}（LOCAL 正常放行、REMOTE/0.0.0.0 强制 HIGH 风险人工审批、stop 清理）</li>
 *     <li>{@link TerminalSendKeysTool} 按键序列编码与发送 & {@link TerminalWaitTool} 正则等待与脱敏</li>
 *     <li>{@code POST /mcp} 携带 {@code Accept: text/event-stream} + {@code _meta.progressToken} 实时推送 {@code notifications/progress} SSE 进度流</li>
 * </ol>
 */
@DisplayName("MCP Phase 4 隧道管理、终端控制键/等待、歧义防护与 SSE 进度流测试")
class McpPhase4EcosystemAndStreamingTest {

    @TempDir
    Path tempDir;

    @Test
    @DisplayName("1. 验证 McpSessionBridge.resolveTabStrict 准确拦截同名/同 IP 多标签歧义并提示候选 tabId")
    void testStrictTabResolutionDetectsAmbiguity() {
        SessionConfig cfg1 = new SessionConfig();
        cfg1.setName("app-node");
        cfg1.setHost("10.0.2.5");
        SessionConfig cfg2 = new SessionConfig();
        cfg2.setName("app-node");
        cfg2.setHost("10.0.2.5");

        TerminalTab tab1 = new TerminalTab("app-node", cfg1);
        TerminalTab tab2 = new TerminalTab("app-node", cfg2);
        McpSessionBridge bridge = new McpSessionBridge();
        bridge.registerTestTab(tab1);
        bridge.registerTestTab(tab2);

        // 名称与 IP 均命中 2 个标签 -> 必须报歧义并给出两个 tabId
        TabResolutionResult byName = bridge.resolveTabStrict("app-node");
        assertFalse(byName.resolved());
        assertTrue(byName.ambiguous());
        assertEquals(2, byName.candidates().size());
        assertTrue(byName.errorMessage().contains(tab1.getId()));
        assertTrue(byName.errorMessage().contains(tab2.getId()));

        // 按精确 tabId 查找则无歧义命中
        TabResolutionResult byId = bridge.resolveTabStrict(tab2.getId());
        assertTrue(byId.resolved());
        assertFalse(byId.ambiguous());
        assertEquals(tab2, byId.tab());
    }

    @Test
    @DisplayName("2. 验证 TunnelListTool & TunnelManageTool（LOCAL 放行、REMOTE/0.0.0.0 强升 HIGH 风险人工确认、stop 停用）")
    void testTunnelListAndManageSecurityGuardrails() {
        JsonFileDataStorageService storage = new JsonFileDataStorageService(tempDir.resolve("tun-cfg").toString());
        JsonConfigRepository configRepo = new JsonConfigRepository(storage);
        AppConfig cfg = configRepo.loadConfig();
        cfg.getMcp().setSecurityPolicy(McpSecurityPolicy.AUTO_APPROVE.name());
        configRepo.saveConfig(cfg);
        McpSecurityGateway gateway = new McpSecurityGateway(new DefaultCommandPipeline(Set.of()), configRepo);

        Map<String, SshService.ActivePortForward> activeMap = new ConcurrentHashMap<>();
        SshService tunnelSsh = new SshService() {
            @Override
            public boolean isConnected() {
                return true;
            }

            @Override
            public SshdSocketAddress startPortForwarding(PortForwardRule rule) {
                SshdSocketAddress bound = new SshdSocketAddress(
                        rule.getEffectiveBindHost(), rule.getBindPort() > 0 ? rule.getBindPort() : 15432);
                activeMap.put(rule.getId(), new ActivePortForward(rule.copy(), bound));
                return bound;
            }

            @Override
            public void stopPortForwarding(String ruleId) {
                activeMap.remove(ruleId);
            }

            @Override
            public List<ActivePortForward> getActivePortForwards() {
                return new ArrayList<>(activeMap.values());
            }
        };

        SessionConfig dev = new SessionConfig();
        dev.setId("dev-tun");
        dev.setName("Dev-DB-Jump");
        TerminalTab tab = new TerminalTab("Dev-DB-Jump", dev);
        tab.setSshService(tunnelSsh);
        McpSessionBridge bridge = new McpSessionBridge();
        bridge.registerTestTab(tab);

        TunnelManageTool manageTool = new TunnelManageTool(bridge, gateway);
        TunnelListTool listTool = new TunnelListTool(bridge, gateway);
        McpExecutionContext ctx = new McpExecutionContext("test", cfg.getMcp());

        // (A) LOCAL 127.0.0.1 隧道在 AUTO_APPROVE 下允许创建
        JsonObject startLocal = new JsonObject();
        startLocal.addProperty("action", "start");
        startLocal.addProperty("type", "LOCAL");
        startLocal.addProperty("bindHost", "127.0.0.1");
        startLocal.addProperty("bindPort", 0);
        startLocal.addProperty("targetHost", "127.0.0.1");
        startLocal.addProperty("targetPort", 5432);
        McpToolCallResult startRes = manageTool.execute(startLocal, ctx);
        assertFalse(startRes.isError());
        String ruleId = startRes.structuredContent().get("ruleId").getAsString();
        assertEquals(15432, startRes.structuredContent().get("bindPort").getAsInt());

        // (B) bovini_tunnel_list 列出已建立的 1 条隧道
        McpToolCallResult listRes = listTool.execute(new JsonObject(), ctx);
        assertFalse(listRes.isError());
        assertEquals(1, listRes.structuredContent().get("count").getAsInt());

        // (C) REMOTE 或 0.0.0.0 绑定即使在 AUTO_APPROVE 下也必须降级触发人工审批
        AtomicInteger highRiskPrompts = new AtomicInteger(0);
        gateway.setCustomApprovalCallback((s, t, d) -> {
            highRiskPrompts.incrementAndGet();
            return McpApprovalDecision.REJECT;
        });
        JsonObject startRemote = new JsonObject();
        startRemote.addProperty("action", "start");
        startRemote.addProperty("type", "REMOTE");
        startRemote.addProperty("bindPort", 9090);
        startRemote.addProperty("targetHost", "127.0.0.1");
        startRemote.addProperty("targetPort", 8080);
        assertTrue(manageTool.execute(startRemote, ctx).isError());

        JsonObject startWildcard = new JsonObject();
        startWildcard.addProperty("action", "start");
        startWildcard.addProperty("type", "LOCAL");
        startWildcard.addProperty("bindHost", "0.0.0.0");
        startWildcard.addProperty("bindPort", 8080);
        startWildcard.addProperty("targetHost", "127.0.0.1");
        startWildcard.addProperty("targetPort", 80);
        assertTrue(manageTool.execute(startWildcard, ctx).isError());
        assertEquals(2, highRiskPrompts.get(), "REMOTE 与 0.0.0.0 绑定均须强制触发人工审批");

        // (D) 停止已有隧道
        JsonObject stopArgs = new JsonObject();
        stopArgs.addProperty("action", "stop");
        stopArgs.addProperty("ruleId", ruleId);
        McpToolCallResult stopRes = manageTool.execute(stopArgs, ctx);
        assertFalse(stopRes.isError());
        assertEquals(0, tunnelSsh.getActivePortForwards().size());
    }

    @Test
    @DisplayName("3. 验证 TerminalSendKeysTool 控制键编码与发送 & TerminalWaitTool 正则匹配与脱敏")
    void testTerminalSendKeysAndWaitTools() {
        assertArrayEquals(new byte[]{0x03, '\r'}, TerminalSendKeysTool.encodeKeys(List.of("CTRL_C", "ENTER")));
        assertArrayEquals("\u001B[A".getBytes(StandardCharsets.US_ASCII), TerminalSendKeysTool.encodeKeys(List.of("UP")));
        assertNull(TerminalSendKeysTool.encodeKeys(List.of("UNKNOWN_KEY")));

        JsonFileDataStorageService storage = new JsonFileDataStorageService(tempDir.resolve("pty-cfg").toString());
        JsonConfigRepository configRepo = new JsonConfigRepository(storage);
        AppConfig cfg = configRepo.loadConfig();
        cfg.getMcp().setSecurityPolicy(McpSecurityPolicy.AUTO_APPROVE.name());
        configRepo.saveConfig(cfg);
        McpSecurityGateway gateway = new McpSecurityGateway(new DefaultCommandPipeline(Set.of()), configRepo);

        AtomicReference<byte[]> writtenBytes = new AtomicReference<>();
        AtomicInteger pollCount = new AtomicInteger(0);
        McpSessionBridge mockBridge = new McpSessionBridge() {
            @Override
            public boolean sendRawBytesToTab(TerminalTab tab, byte[] bytes) {
                writtenBytes.set(bytes);
                return true;
            }

            @Override
            public String readTerminalScreenLines(TerminalTab tab, int maxLines) {
                if (pollCount.incrementAndGet() >= 2) {
                    return "Building...\nBUILD SUCCESS\nAKIAIOSFODNN7EXAMPLE\n$ ";
                }
                return "Building...\n";
            }
        };
        SessionConfig dev = new SessionConfig();
        dev.setName("Local-Dev");
        TerminalTab tab = new TerminalTab("Local-Dev", dev);
        mockBridge.registerTestTab(tab);

        // 发送 CTRL_C + ENTER
        TerminalSendKeysTool sendKeysTool = new TerminalSendKeysTool(mockBridge, gateway);
        JsonObject keyArgs = new JsonObject();
        JsonArray keysArr = new JsonArray();
        keysArr.add("CTRL_C");
        keysArr.add("ENTER");
        keyArgs.add("keys", keysArr);
        McpToolCallResult sendRes = sendKeysTool.execute(keyArgs, new McpExecutionContext("test", cfg.getMcp()));
        assertFalse(sendRes.isError());
        assertArrayEquals(new byte[]{0x03, '\r'}, writtenBytes.get());

        // 等待 BUILD SUCCESS 正则并校验结果脱敏
        TerminalWaitTool waitTool = new TerminalWaitTool(mockBridge, gateway);
        JsonObject waitArgs = new JsonObject();
        waitArgs.addProperty("pattern", "BUILD SUCCESS");
        waitArgs.addProperty("timeoutSeconds", 3);
        McpToolCallResult waitRes = waitTool.execute(waitArgs, new McpExecutionContext("test", cfg.getMcp()));
        assertFalse(waitRes.isError());
        assertTrue(waitRes.structuredContent().get("matched").getAsBoolean());
        assertFalse(waitRes.text().contains("AKIAIOSFODNN7EXAMPLE"));
        assertTrue(waitRes.text().contains("[REDACTED_BY_BOVINISHELL]"));
    }

    @Test
    @DisplayName("4. 验证 POST /mcp 携带 Accept:text/event-stream 与 _meta.progressToken 时实时流式推送 notifications/progress SSE 帧")
    void testStreamableHttpNotificationsProgressSseStream() throws Exception {
        Path cfgDir = tempDir.resolve("prog-cfg");
        Path logDir = tempDir.resolve("prog-logs");
        JsonFileDataStorageService storage = new JsonFileDataStorageService(cfgDir.toAbsolutePath().toString());
        JsonConfigRepository configRepo = new JsonConfigRepository(storage);
        AppConfig appCfg = configRepo.loadConfig();
        String token = McpConfig.generateRandomToken();
        appCfg.getMcp().setEnabled(true);
        appCfg.getMcp().setAuthToken(token);
        configRepo.saveConfig(appCfg);

        McpToolHandler progressTool = new McpToolHandler() {
            @Override
            public McpToolKind getToolKind() {
                return McpToolKind.READ;
            }

            @Override
            public McpToolSchema getSchema() {
                return new McpToolSchema("bovini_progress_demo", "Reports progress steps", SchemaBuilder.object().build());
            }

            @Override
            public McpToolCallResult execute(JsonObject arguments, McpExecutionContext context) {
                context.getProgressSink().report(1, 3.0, "Phase A");
                try {
                    Thread.sleep(40);
                } catch (InterruptedException e) {
                    Thread.currentThread().interrupt();
                }
                context.getProgressSink().report(3, 3.0, "Phase Done");
                return McpToolCallResult.success("progress-complete");
            }
        };

        McpOperationFileLogger logger = new McpOperationFileLogger(logDir, Clock.systemDefaultZone());
        McpSecurityGateway gateway = new McpSecurityGateway(new DefaultCommandPipeline(Set.of()), configRepo, null, logger);
        McpCapabilityRegistry registry = new McpCapabilityRegistry(Set.of(progressTool), Set.of(), Set.of());
        McpExecutionGate gate = new McpExecutionGate(registry, gateway);
        McpJsonRpcDispatcher dispatcher = new McpJsonRpcDispatcher(registry, logger, gate);
        EmbeddedMcpHttpServer server = new EmbeddedMcpHttpServer(
                dispatcher, null, configRepo, logger, gateway, new McpSessionRegistry());

        server.start(0);
        try {
            int port = server.getActivePort();
            String body = "{"
                    + "\"jsonrpc\":\"2.0\",\"id\":42,\"method\":\"tools/call\","
                    + "\"params\":{\"name\":\"bovini_progress_demo\",\"arguments\":{},\"_meta\":{\"progressToken\":\"tok-42\"}}"
                    + "}";
            HttpClient http = HttpClient.newHttpClient();
            HttpResponse<String> resp = http.send(HttpRequest.newBuilder(URI.create("http://127.0.0.1:" + port + "/mcp"))
                    .header("Authorization", "Bearer " + token)
                    .header("Content-Type", "application/json")
                    .header("Accept", "text/event-stream, application/json")
                    .POST(HttpRequest.BodyPublishers.ofString(body))
                    .build(), HttpResponse.BodyHandlers.ofString());

            assertEquals(200, resp.statusCode());
            String contentType = resp.headers().firstValue("Content-Type").orElse("");
            assertTrue(contentType.contains("text/event-stream"), "携带 progressToken 与 Accept SSE 时应返回 text/event-stream");
            String ssePayload = resp.body();
            assertNotNull(ssePayload);
            assertTrue(ssePayload.contains("\"method\":\"notifications/progress\""), "SSE 流必须包含 notifications/progress 事件");
            assertTrue(ssePayload.contains("\"progressToken\":\"tok-42\""));
            assertTrue(ssePayload.contains("progress-complete"), "SSE 末帧必须包含最终 tools/call 执行结果");
        } finally {
            server.stop();
        }
    }

    @Test
    @DisplayName("5. 验证设置中心 McpSettingsPanel 四组布局尺寸、治理参数双向绑定、多格式接入模板与高权限工具域动态开关")
    void testMcpSettingsPanelGovernanceCapabilitiesAndMultiFormatConfig() {
        // 1. 验证多格式客户端接入配置（纯 Bearer 鉴权，零 ?token=）
        String token = "bs_mcp_test_token_123456";
        String cursorJson = EmbeddedMcpHttpServer.buildClientConfig(McpClientConfigFormat.CURSOR_JSON, 1997, token);
        String codexToml = EmbeddedMcpHttpServer.buildClientConfig(McpClientConfigFormat.CODEX_TOML, 1997, token);
        String claudeCli = EmbeddedMcpHttpServer.buildClientConfig(McpClientConfigFormat.CLAUDE_CODE_CLI, 1997, token);
        assertTrue(cursorJson.contains("\"Authorization\": \"Bearer " + token + "\"") && !cursorJson.contains("?token="));
        assertTrue(codexToml.contains("[mcp_servers.bovinishell]") && codexToml.contains("Bearer " + token) && !codexToml.contains("?token="));
        assertTrue(claudeCli.startsWith("claude mcp add --transport http bovinishell ") && claudeCli.contains("Bearer " + token));

        // 2. 验证 McpSettingsPanel 表单控件尺寸遵循 320x30 规范并支持全部治理参数与工具域开关读写与重置
        McpSettingsPanel panel = new McpSettingsPanel(null);
        assertEquals(320, panel.getMcpClientFormatSelectBtn().getPreferredSize().width);
        assertEquals(30, panel.getMcpClientFormatSelectBtn().getPreferredSize().height);
        assertEquals(320, panel.getMcpApprovalTimeoutSelectBtn().getPreferredSize().width);
        assertEquals(30, panel.getMcpApprovalTimeoutSelectBtn().getPreferredSize().height);
        assertEquals(320, panel.getMcpLeaseMinutesSelectBtn().getPreferredSize().width);
        assertEquals(320, panel.getMcpRateLimitSelectBtn().getPreferredSize().width);
        assertEquals(320, panel.getMcpCircuitLimitSelectBtn().getPreferredSize().width);
        assertEquals(320, panel.getMcpProdPatternsField().getPreferredSize().width);
        assertNotNull(panel.getMcpUsageGuideBtn());
        assertNotNull(panel.getMcpSelfCheckBtn());
        assertNotNull(panel.getMcpRuntimeStatusArea());

        AppConfig cfg = new AppConfig();
        McpConfig mcp = cfg.getMcp();
        mcp.setApprovalTimeoutSeconds(45); // 非预设值也应完整保留
        mcp.setApprovalLeaseMinutes(30);
        mcp.setMaxMutationsPerMinute(0);
        mcp.setConsecutiveBlockCircuitLimit(5);
        mcp.setCustomProdPatterns("10.100.,pay-,core-");
        mcp.setBackgroundJobsToolEnabled(false);
        mcp.setBatchAndPlaybookToolEnabled(false);
        mcp.setTunnelManageToolEnabled(false);

        panel.loadFromConfig(cfg);
        AppConfig roundTrip = new AppConfig();
        panel.applyToConfigReadOnly(roundTrip);
        assertEquals(45, roundTrip.getMcp().getApprovalTimeoutSeconds());
        assertEquals(30, roundTrip.getMcp().getApprovalLeaseMinutes());
        assertEquals(0, roundTrip.getMcp().getMaxMutationsPerMinute());
        assertEquals(5, roundTrip.getMcp().getConsecutiveBlockCircuitLimit());
        assertEquals("10.100.,pay-,core-", roundTrip.getMcp().getCustomProdPatterns());
        assertFalse(roundTrip.getMcp().isBackgroundJobsToolEnabled());
        assertFalse(roundTrip.getMcp().isBatchAndPlaybookToolEnabled());
        assertFalse(roundTrip.getMcp().isTunnelManageToolEnabled());

        panel.resetDefaults();
        AppConfig resetCfg = new AppConfig();
        panel.applyToConfigReadOnly(resetCfg);
        assertEquals(60, resetCfg.getMcp().getApprovalTimeoutSeconds());
        assertEquals(15, resetCfg.getMcp().getApprovalLeaseMinutes());
        assertEquals(15, resetCfg.getMcp().getMaxMutationsPerMinute());
        assertEquals(3, resetCfg.getMcp().getConsecutiveBlockCircuitLimit());
        assertEquals("", resetCfg.getMcp().getCustomProdPatterns());
        assertTrue(resetCfg.getMcp().isBackgroundJobsToolEnabled());
        assertTrue(resetCfg.getMcp().isBatchAndPlaybookToolEnabled());
        assertTrue(resetCfg.getMcp().isTunnelManageToolEnabled());

        // 3. 验证三个新工具域开关热生效：关闭后从 tools/list 隐藏且单门禁返回 -32602
        Path toggleDir = tempDir.resolve("tool-domain-toggles");
        JsonConfigRepository repo = new JsonConfigRepository(new JsonFileDataStorageService(toggleDir.toAbsolutePath().toString()));
        AppConfig saved = repo.loadConfig();
        saved.getMcp().setBackgroundJobsToolEnabled(false);
        saved.getMcp().setBatchAndPlaybookToolEnabled(false);
        saved.getMcp().setTunnelManageToolEnabled(false);
        repo.saveConfig(saved);

        McpSecurityGateway gateway = new McpSecurityGateway(new DefaultCommandPipeline(Set.of()), repo, null,
                new McpOperationFileLogger(tempDir.resolve("toggle-logs"), Clock.systemDefaultZone()));
        McpSessionBridge bridge = new McpSessionBridge();
        McpBackgroundJobManager jobManager = new McpBackgroundJobManager(gateway);
        Set<McpToolHandler> gatedTools = Set.of(
                new JobStartTool(bridge, gateway, jobManager),
                new JobPollTool(jobManager, gateway),
                new JobStopTool(jobManager, gateway),
                new SshExecManyTool(bridge, gateway),
                new PlaybookListTool(null, gateway),
                new PlaybookRunTool(null, bridge, gateway),
                new TunnelListTool(bridge, gateway),
                new TunnelManageTool(bridge, gateway)
        );
        McpCapabilityRegistry registry = new McpCapabilityRegistry(gatedTools, Set.of(), Set.of());
        assertTrue(registry.listTools().isEmpty(), "关闭全部三个高权限工具域后 tools/list 应隐藏对应 8 个工具");

        McpExecutionGate gate = new McpExecutionGate(registry, gateway);
        McpExecutionGate.ToolExecutionOutcome callRes = gate.executeTool(
                JobStartTool.TOOL_NAME, new JsonObject(), new McpExecutionContext("test", saved.getMcp()));
        assertTrue(callRes.protocolError());
        assertEquals(-32602, callRes.errorCode());

        // 重新打开后立即恢复可见
        saved.getMcp().setBackgroundJobsToolEnabled(true);
        saved.getMcp().setBatchAndPlaybookToolEnabled(true);
        saved.getMcp().setTunnelManageToolEnabled(true);
        repo.saveConfig(saved);
        assertEquals(8, registry.listTools().size(), "重新开启三个工具域后 8 个工具应立即恢复可发现");
    }
}
