package com.jgl.bovinishell.mcp;

import com.formdev.flatlaf.themes.FlatMacDarkLaf;
import com.google.gson.JsonArray;
import com.google.gson.JsonObject;
import com.google.inject.Guice;
import com.google.inject.Injector;
import com.google.inject.name.Names;
import com.google.inject.util.Modules;
import com.jgl.bovinishell.config.AppConfig;
import com.jgl.bovinishell.config.AppConfigManager;
import com.jgl.bovinishell.config.McpConfig;
import com.jgl.bovinishell.config.SessionConfig;
import com.jgl.bovinishell.core.AppContext;
import com.jgl.bovinishell.core.AppModule;
import com.jgl.bovinishell.core.EventBusManager;
import com.jgl.bovinishell.core.event.McpAuditEvent;
import com.jgl.bovinishell.core.event.ToggleToolWindowEvent;
import com.jgl.bovinishell.mcp.client.McpClientConnection;
import com.jgl.bovinishell.mcp.core.McpCapabilityRegistry;
import com.jgl.bovinishell.mcp.core.McpJsonRpcDispatcher;
import com.jgl.bovinishell.mcp.protocol.JsonRpcMessage;
import com.jgl.bovinishell.mcp.security.CommandRiskClassifier;
import com.jgl.bovinishell.mcp.security.McpApprovalDecision;
import com.jgl.bovinishell.mcp.security.McpAuditRecord;
import com.jgl.bovinishell.mcp.security.McpSecurityGateway;
import com.jgl.bovinishell.mcp.security.McpSecurityPolicy;
import com.jgl.bovinishell.mcp.server.EmbeddedMcpHttpServer;
import com.jgl.bovinishell.ui.FarRightBarPanel;
import com.jgl.bovinishell.ui.McpMonitorPanel;
import com.jgl.bovinishell.ui.NotificationPanel;
import com.jgl.bovinishell.ui.dialog.SettingsDialog;
import com.jgl.bovinishell.utils.ThemeUtils;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import javax.imageio.ImageIO;
import javax.swing.JTree;
import javax.swing.SwingUtilities;
import javax.swing.tree.DefaultMutableTreeNode;
import java.awt.Component;
import java.awt.Container;
import java.awt.Graphics2D;
import java.awt.GraphicsEnvironment;
import java.awt.Point;
import java.awt.RenderingHints;
import java.awt.image.BufferedImage;
import java.io.File;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Enumeration;
import java.util.Set;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicReference;
import java.util.stream.Collectors;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * 方案三：内置双模 MCP 总线、三级安全护栏、JSON-RPC 路由、嵌入式 HTTP/SSE 服务与 UI 集成全量单元测试。
 */
class McpServerAndSecurityTest {

    @TempDir
    Path tempDir;

    private AppConfig backupConfig;

    @BeforeAll
    static void setUpLaf() {
        try {
            FlatMacDarkLaf.setup();
            ThemeUtils.initLookAndFeel();
        } catch (Throwable ignored) {
        }
    }

    @BeforeEach
    void setUp() {
        backupConfig = AppConfigManager.loadConfig();
        Injector injector = Guice.createInjector(
                Modules.override(new AppModule()).with(binder ->
                        binder.bindConstant().annotatedWith(Names.named("app.data.dir")).to(tempDir.toString()))
        );
        AppContext.setInjectorForTesting(injector);
    }

    @AfterEach
    void tearDown() {
        try {
            EmbeddedMcpHttpServer server = AppContext.getService(EmbeddedMcpHttpServer.class);
            if (server != null && server.isRunning()) {
                server.stop();
            }
        } catch (Throwable ignored) {
        }
        if (backupConfig != null) {
            AppConfigManager.saveConfig(backupConfig);
        }
        AppContext.shutdown();
    }

    @Test
    @DisplayName("1. 验证 CommandRiskClassifier 只读与写操作静态风险分类准确性")
    void testCommandRiskClassifier() {
        // 纯只读探测命令
        assertEquals(CommandRiskClassifier.RiskLevel.READ_ONLY,
                CommandRiskClassifier.classify("ls -la /var/log"));
        assertEquals(CommandRiskClassifier.RiskLevel.READ_ONLY,
                CommandRiskClassifier.classify("df -h | grep /dev"));
        assertEquals(CommandRiskClassifier.RiskLevel.READ_ONLY,
                CommandRiskClassifier.classify("ps aux | head -n 15"));
        assertEquals(CommandRiskClassifier.RiskLevel.READ_ONLY,
                CommandRiskClassifier.classify("cat /etc/os-release 2>/dev/null"));
        assertEquals(CommandRiskClassifier.RiskLevel.READ_ONLY,
                CommandRiskClassifier.classify("systemctl status nginx"));
        assertEquals(CommandRiskClassifier.RiskLevel.READ_ONLY,
                CommandRiskClassifier.classify("docker ps --format '{{.Names}}'"));
        assertEquals(CommandRiskClassifier.RiskLevel.READ_ONLY,
                CommandRiskClassifier.classify("git status --short && git log -n 5"));
        assertEquals(CommandRiskClassifier.RiskLevel.READ_ONLY,
                CommandRiskClassifier.classify("find /var/log -name '*.log' -maxdepth 2"));

        // 状态变更或潜在危险写命令
        assertEquals(CommandRiskClassifier.RiskLevel.MUTATING,
                CommandRiskClassifier.classify("rm -rf /tmp/test_dir"));
        assertEquals(CommandRiskClassifier.RiskLevel.MUTATING,
                CommandRiskClassifier.classify("echo 'hello' > /tmp/out.txt"));
        assertEquals(CommandRiskClassifier.RiskLevel.MUTATING,
                CommandRiskClassifier.classify("cat a.txt >> b.txt"));
        assertEquals(CommandRiskClassifier.RiskLevel.MUTATING,
                CommandRiskClassifier.classify("echo $(id)"));
        assertEquals(CommandRiskClassifier.RiskLevel.MUTATING,
                CommandRiskClassifier.classify("sed -i 's/foo/bar/g' config.yaml"));
        assertEquals(CommandRiskClassifier.RiskLevel.MUTATING,
                CommandRiskClassifier.classify("find /tmp -name '*.tmp' -delete"));
        assertEquals(CommandRiskClassifier.RiskLevel.MUTATING,
                CommandRiskClassifier.classify("systemctl restart nginx"));
        assertEquals(CommandRiskClassifier.RiskLevel.MUTATING,
                CommandRiskClassifier.classify("docker stop backend-api"));
        assertEquals(CommandRiskClassifier.RiskLevel.MUTATING,
                CommandRiskClassifier.classify("git push origin main"));
    }

    @Test
    @DisplayName("2. 验证 McpSecurityGateway 三级安全护栏策略 (READ_ONLY / GUARDED / AUTO_APPROVE) 与高危命令强拦截")
    void testMcpSecurityGatewayPolicies() {
        McpSecurityGateway gateway = AppContext.getService(McpSecurityGateway.class);
        assertNotNull(gateway);

        SessionConfig session = new SessionConfig();
        session.setName("Prod-Server");
        session.setHost("10.0.0.12");

        AppConfig cfg = AppConfigManager.loadConfig();

        // (A) 毁灭性高危命令在任何模式下（包括 AUTO_APPROVE）均被 DangerousCommandFilter 强制拦截
        cfg.getMcp().setSecurityPolicy(McpSecurityPolicy.AUTO_APPROVE.name());
        AppConfigManager.saveConfig(cfg);

        McpSecurityGateway.GatewayCheckResult destructiveRes =
                gateway.evaluateCommand("bovini_ssh_exec", "rm -rf /", session);
        assertEquals(McpApprovalDecision.REJECT, destructiveRes.decision(), "rm -rf / 必须被无条件拦截");
        assertNotNull(destructiveRes.rejectReason());

        // (B) READ_ONLY 模式：只读放行，变更拦截
        cfg.getMcp().setSecurityPolicy(McpSecurityPolicy.READ_ONLY.name());
        AppConfigManager.saveConfig(cfg);

        McpSecurityGateway.GatewayCheckResult roRead =
                gateway.evaluateCommand("bovini_ssh_exec", "uptime && free -m", session);
        assertEquals(McpApprovalDecision.ALLOW, roRead.decision(), "READ_ONLY 模式下只读命令应自动放行");

        McpSecurityGateway.GatewayCheckResult roMutate =
                gateway.evaluateCommand("bovini_ssh_exec", "mkdir /tmp/new_folder", session);
        assertEquals(McpApprovalDecision.REJECT, roMutate.decision(), "READ_ONLY 模式下写命令应被拒绝");

        // (C) GUARDED 模式：只读自动放行，变更触发自定义审批回调（支持 ALLOW / DRAFT_ONLY / REJECT）
        cfg.getMcp().setSecurityPolicy(McpSecurityPolicy.GUARDED.name());
        AppConfigManager.saveConfig(cfg);

        gateway.setCustomApprovalCallback((sessionLabel, toolName, actionDetail) -> McpApprovalDecision.DRAFT_ONLY);
        McpSecurityGateway.GatewayCheckResult guardedDraft =
                gateway.evaluateCommand("bovini_terminal_send", "systemctl reload nginx", session);
        assertEquals(McpApprovalDecision.DRAFT_ONLY, guardedDraft.decision(),
                "GUARDED 模式下审批返回 DRAFT_ONLY 时应降级为仅填入草稿");

        gateway.setCustomApprovalCallback((sessionLabel, toolName, actionDetail) -> McpApprovalDecision.ALLOW);
        McpSecurityGateway.GatewayCheckResult guardedAllow =
                gateway.evaluateCommand("bovini_terminal_send", "systemctl reload nginx", session);
        assertEquals(McpApprovalDecision.ALLOW, guardedAllow.decision(),
                "GUARDED 模式下审批返回 ALLOW 时应放行");

        // (D) AUTO_APPROVE 模式：常规变更命令直接放行
        cfg.getMcp().setSecurityPolicy(McpSecurityPolicy.AUTO_APPROVE.name());
        AppConfigManager.saveConfig(cfg);

        McpSecurityGateway.GatewayCheckResult autoMutate =
                gateway.evaluateCommand("bovini_ssh_exec", "mkdir -p /tmp/auto_test", session);
        assertEquals(McpApprovalDecision.ALLOW, autoMutate.decision(),
                "AUTO_APPROVE 模式下常规非高危变更命令应自动放行");
    }

    @Test
    @DisplayName("3. 验证 McpJsonRpcDispatcher 协议路由、8 大核心工具、4 类资源与 2 套提示词模板")
    void testMcpJsonRpcDispatcherAndCapabilities() throws Exception {
        McpCapabilityRegistry registry = AppContext.getService(McpCapabilityRegistry.class);
        McpJsonRpcDispatcher dispatcher = AppContext.getService(McpJsonRpcDispatcher.class);
        assertNotNull(registry);
        assertNotNull(dispatcher);

        // 验证 8 个核心工具全部完成 Guice Multibinder 注册
        Set<String> toolNames = registry.listTools().stream()
                .map(s -> s.name())
                .collect(Collectors.toSet());
        assertEquals(8, toolNames.size(), "应注册全部 8 个核心 MCP 工具");
        assertTrue(toolNames.containsAll(Set.of(
                "bovini_list_sessions",
                "bovini_open_session",
                "bovini_ssh_exec",
                "bovini_terminal_send",
                "bovini_terminal_read",
                "bovini_get_metrics",
                "bovini_sftp_operation",
                "bovini_open_remote_editor"
        )));

        // 1. 测试 initialize 握手
        String initRespRaw = dispatcher.handleRawJson(
                "{\"jsonrpc\":\"2.0\",\"id\":1,\"method\":\"initialize\",\"params\":{}}", "test-client");
        JsonObject initResp = JsonRpcMessage.gson().fromJson(initRespRaw, JsonObject.class);
        assertEquals("2.0", initResp.get("jsonrpc").getAsString());
        assertTrue(initResp.has("result"));
        assertEquals("2024-11-05",
                initResp.getAsJsonObject("result").get("protocolVersion").getAsString());

        // 2. 测试 tools/call -> bovini_list_sessions
        String callListRaw = dispatcher.handleRawJson(
                "{\"jsonrpc\":\"2.0\",\"id\":2,\"method\":\"tools/call\","
                        + "\"params\":{\"name\":\"bovini_list_sessions\",\"arguments\":{\"includeSaved\":true}}}",
                "test-client");
        JsonObject callListResp = JsonRpcMessage.gson().fromJson(callListRaw, JsonObject.class);
        assertFalse(callListResp.getAsJsonObject("result").get("isError").getAsBoolean());

        // 3. 测试 tools/call -> bovini_sftp_operation (验证参数校验与无连接时的安全提示)
        JsonObject sftpReadReq = new JsonObject();
        sftpReadReq.addProperty("jsonrpc", "2.0");
        sftpReadReq.addProperty("id", 3);
        sftpReadReq.addProperty("method", "tools/call");
        JsonObject sftpParams = new JsonObject();
        sftpParams.addProperty("name", "bovini_sftp_operation");
        JsonObject sftpArgs = new JsonObject();
        sftpArgs.addProperty("action", "read");
        sftpArgs.addProperty("remotePath", "/etc/nginx/nginx.conf");
        sftpParams.add("arguments", sftpArgs);
        sftpReadReq.add("params", sftpParams);

        String sftpReadRaw = dispatcher.handleRawJson(JsonRpcMessage.gson().toJson(sftpReadReq), "test-client");
        JsonObject sftpReadResp = JsonRpcMessage.gson().fromJson(sftpReadRaw, JsonObject.class);
        String contentText = sftpReadResp.getAsJsonObject("result")
                .getAsJsonArray("content").get(0).getAsJsonObject().get("text").getAsString();
        assertTrue(contentText.contains("No active terminal session found"));

        // 4. 测试 resources/list 与 resources/read
        String resListRaw = dispatcher.handleRawJson(
                "{\"jsonrpc\":\"2.0\",\"id\":4,\"method\":\"resources/list\",\"params\":{}}", "test-client");
        JsonObject resListResp = JsonRpcMessage.gson().fromJson(resListRaw, JsonObject.class);
        JsonArray resources = resListResp.getAsJsonObject("result").getAsJsonArray("resources");
        assertEquals(4, resources.size(), "应暴露 4 类工作区只读资源");

        String resReadRaw = dispatcher.handleRawJson(
                "{\"jsonrpc\":\"2.0\",\"id\":5,\"method\":\"resources/read\","
                        + "\"params\":{\"uri\":\"bovini://sessions/active\"}}", "test-client");
        JsonObject resReadResp = JsonRpcMessage.gson().fromJson(resReadRaw, JsonObject.class);
        assertTrue(resReadResp.getAsJsonObject("result").has("contents"));

        // 5. 测试 prompts/list 与 prompts/get
        String promptsListRaw = dispatcher.handleRawJson(
                "{\"jsonrpc\":\"2.0\",\"id\":6,\"method\":\"prompts/list\",\"params\":{}}", "test-client");
        JsonObject promptsListResp = JsonRpcMessage.gson().fromJson(promptsListRaw, JsonObject.class);
        JsonArray prompts = promptsListResp.getAsJsonObject("result").getAsJsonArray("prompts");
        assertEquals(2, prompts.size(), "应暴露 2 套内置运维诊断 Prompt 模板");

        String promptGetRaw = dispatcher.handleRawJson(
                "{\"jsonrpc\":\"2.0\",\"id\":7,\"method\":\"prompts/get\","
                        + "\"params\":{\"name\":\"diagnose_active_server\",\"arguments\":{\"tabId\":\"prod-01\"}}}",
                "test-client");
        JsonObject promptGetResp = JsonRpcMessage.gson().fromJson(promptGetRaw, JsonObject.class);
        assertTrue(promptGetResp.getAsJsonObject("result").has("messages"));
    }

    @Test
    @DisplayName("4. 验证 EmbeddedMcpHttpServer 与 McpClientConnection 本地回环端到端通信及 Bearer 鉴权拦截")
    void testEmbeddedMcpHttpServerAndClientEndToEnd() throws Exception {
        AppConfig cfg = AppConfigManager.loadConfig();
        McpConfig mcpCfg = cfg.getMcp();
        String token = "bs_mcp_test_secret_token_2026";
        mcpCfg.setAuthToken(token);
        mcpCfg.setEnabled(true);
        AppConfigManager.saveConfig(cfg);

        EmbeddedMcpHttpServer server = AppContext.getService(EmbeddedMcpHttpServer.class);
        assertNotNull(server);

        // 使用随机空闲端口 0 启动本地 HTTP Server
        server.start(0);
        assertTrue(server.isRunning());
        int boundPort = server.getActivePort();
        assertTrue(boundPort > 0);

        URI mcpUri = URI.create("http://127.0.0.1:" + boundPort + "/mcp");

        // 1. 验证未携带或携带错误 Bearer Token 时返回 401 Unauthorized
        HttpClient rawHttp = HttpClient.newHttpClient();
        HttpRequest unauthReq = HttpRequest.newBuilder()
                .uri(mcpUri)
                .header("Content-Type", "application/json")
                .header("Authorization", "Bearer wrong_token")
                .POST(HttpRequest.BodyPublishers.ofString("{\"jsonrpc\":\"2.0\",\"id\":1,\"method\":\"ping\"}"))
                .build();
        HttpResponse<String> unauthResp = rawHttp.send(unauthReq, HttpResponse.BodyHandlers.ofString());
        assertEquals(401, unauthResp.statusCode(), "错误 Token 必须返回 HTTP 401 拒绝访问");

        // 2. 验证使用 McpClientConnection 携带正确 Token 握手与调用工具
        try (McpClientConnection client = new McpClientConnection(mcpUri, token)) {
            JsonObject initResult = client.initialize().get(5, TimeUnit.SECONDS);
            assertNotNull(initResult);
            assertTrue(initResult.has("result"));

            JsonObject toolsResult = client.listTools().get(5, TimeUnit.SECONDS);
            JsonArray toolsArray = toolsResult.getAsJsonObject("result").getAsJsonArray("tools");
            assertEquals(8, toolsArray.size());

            JsonObject callResult = client.callTool("bovini_list_sessions", new JsonObject()).get(5, TimeUnit.SECONDS);
            assertFalse(callResult.getAsJsonObject("result").get("isError").getAsBoolean());
        }

        // 3. 验证一键生成客户端配置 JSON 包含端口与鉴权头
        String clientJson = EmbeddedMcpHttpServer.buildClientConfigJson(boundPort, token);
        assertTrue(clientJson.contains("\"bovinishell\""));
        assertTrue(clientJson.contains("Bearer " + token));

        server.stop();
        assertFalse(server.isRunning());
    }

    @Test
    @DisplayName("5. 验证 McpMonitorPanel、FarRightBarPanel 与 SettingsDialog MCP 配置卡片 UI 集成")
    void testMcpSwingUiIntegration() throws Exception {
        // 1. 验证 FarRightBarPanel 包含 AI/MCP 导航按钮并派发 ToggleToolWindowEvent("McpMonitor")
        FarRightBarPanel farRightBar = new FarRightBarPanel();
        assertNotNull(farRightBar.getMcpIcon(), "右侧边栏应包含 MCP 服务图标按钮");

        AtomicReference<ToggleToolWindowEvent> capturedToggle = new AtomicReference<>();
        EventBusManager.subscribe(ToggleToolWindowEvent.class, capturedToggle::set, EventBusManager.ThreadMode.BACKGROUND);
        farRightBar.getMcpIcon().doClick();
        assertNotNull(capturedToggle.get());
        assertEquals("McpMonitor", capturedToggle.get().getToolWindowId());

        // 2. 验证 McpMonitorPanel 顶部标题栏与下方状态/配置行布局：即使在运行态显示长文本也绝不遮挡"配置"按钮
        EmbeddedMcpHttpServer server = AppContext.getService(EmbeddedMcpHttpServer.class);
        server.start(0);
        McpMonitorPanel monitorPanel = new McpMonitorPanel();
        NotificationPanel notificationPanel = new NotificationPanel();
        monitorPanel.setSize(260, 420);
        notificationPanel.setSize(260, 420);
        layoutRecursively(monitorPanel);
        layoutRecursively(notificationPanel);

        Point mcpBtnCenter = SwingUtilities.convertPoint(
                monitorPanel.getCopyConfigBtn(),
                monitorPanel.getCopyConfigBtn().getWidth() / 2,
                monitorPanel.getCopyConfigBtn().getHeight() / 2,
                monitorPanel);
        Point mcpBadgeCenter = SwingUtilities.convertPoint(
                monitorPanel.getStatusBadgeLabel(),
                monitorPanel.getStatusBadgeLabel().getWidth() / 2,
                monitorPanel.getStatusBadgeLabel().getHeight() / 2,
                monitorPanel);
        assertEquals(mcpBadgeCenter.y, mcpBtnCenter.y, 1.0,
                "标题下方状态标签与右侧'配置'按钮的垂直中心线必须对齐");
        assertTrue(mcpBadgeCenter.y > 30,
                "状态标签与'配置'按钮应位于标题区域 (30px) 下方另起一行");
        assertTrue(monitorPanel.getStatusBadgeLabel().getX() + monitorPanel.getStatusBadgeLabel().getWidth()
                        < monitorPanel.getCopyConfigBtn().getX(),
                "窄宽度 (260px) 侧边栏运行态下左侧状态标签与右侧'配置'按钮绝不发生重叠");

        // 导出离屏渲染快照以验证视觉效果
        BufferedImage snap = new BufferedImage(260, 420, BufferedImage.TYPE_INT_ARGB);
        Graphics2D g2 = snap.createGraphics();
        g2.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
        g2.setRenderingHint(RenderingHints.KEY_TEXT_ANTIALIASING, RenderingHints.VALUE_TEXT_ANTIALIAS_ON);
        monitorPanel.paint(g2);
        g2.dispose();
        File outSnap = new File("target/mcp_monitor_panel_snapshot.png");
        outSnap.getParentFile().mkdirs();
        ImageIO.write(snap, "png", outSnap);
        server.stop();

        monitorPanel.clearAuditLogs();
        assertEquals(0, monitorPanel.getRecords().size());

        McpAuditRecord sampleRecord = new McpAuditRecord(
                "14:20:00", "bovini_ssh_exec", "Prod-DB", "df -h", "ALLOWED", 18L);
        EventBusManager.post(new McpAuditEvent(sampleRecord));
        SwingUtilities.invokeAndWait(() -> {});
        assertEquals(1, monitorPanel.getRecords().size());
        assertEquals("bovini_ssh_exec", monitorPanel.getRecords().get(0).toolName());

        monitorPanel.clearAuditLogs();
        assertEquals(0, monitorPanel.getRecords().size());

        // 3. 验证 SettingsDialog 中包含 MCP Server 树节点与配置组件（非 Headless 环境下）
        if (!GraphicsEnvironment.isHeadless()) {
            SettingsDialog dialog = new SettingsDialog(null);
            try {
                assertNotNull(dialog.getMcpEnabledCheckBox(), "应包含启用 MCP 服务复选框");
                assertNotNull(dialog.getMcpPortField(), "应包含 MCP 端口输入框");
                assertNotNull(dialog.getMcpAuthTokenField(), "应包含 MCP 鉴权令牌输入框");
                assertNotNull(dialog.getMcpPolicySelectBtn(), "应包含 MCP 安全策略下拉框");
                assertNotNull(dialog.getMcpCopyConfigBtn(), "应包含复制客户端配置按钮");

                JTree navTree = dialog.getNavTree();
                DefaultMutableTreeNode root = (DefaultMutableTreeNode) navTree.getModel().getRoot();
                DefaultMutableTreeNode mcpNode = null;
                Enumeration<?> e = root.depthFirstEnumeration();
                while (e.hasMoreElements()) {
                    DefaultMutableTreeNode node = (DefaultMutableTreeNode) e.nextElement();
                    if (node.getUserObject() instanceof SettingsDialog.NavNodeUserObject uo
                            && "card_mcp_server".equals(uo.getCardKey())) {
                        mcpNode = node;
                        break;
                    }
                }
                assertNotNull(mcpNode, "SettingsDialog 导航树中应包含 card_mcp_server 节点");
            } finally {
                dialog.dispose();
            }
        }
    }

    private static void layoutRecursively(Container c) {
        c.doLayout();
        for (Component child : c.getComponents()) {
            if (child instanceof Container cc) {
                layoutRecursively(cc);
            }
        }
    }
}
