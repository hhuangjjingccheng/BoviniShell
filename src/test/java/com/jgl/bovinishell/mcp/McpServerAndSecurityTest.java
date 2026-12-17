package com.jgl.bovinishell.mcp;

import com.formdev.flatlaf.FlatClientProperties;
import com.formdev.flatlaf.themes.FlatMacDarkLaf;
import com.google.gson.JsonArray;
import com.google.gson.JsonObject;
import com.google.inject.Guice;
import com.google.inject.Injector;
import com.google.inject.name.Names;
import com.google.inject.util.Modules;
import com.jgl.bovinishell.config.AppConfig;
import com.jgl.bovinishell.repository.ConfigRepository;
import com.jgl.bovinishell.config.AppConstants;
import com.jgl.bovinishell.config.I18nKeys;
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
import com.jgl.bovinishell.ui.dialog.McpUsageGuideDialog;
import com.jgl.bovinishell.ui.dialog.SettingsDialog;
import com.jgl.bovinishell.utils.I18nUtils;
import com.jgl.bovinishell.utils.ThemeUtils;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import javax.imageio.ImageIO;
import javax.swing.JButton;
import javax.swing.JComponent;
import javax.swing.JPanel;
import javax.swing.JScrollPane;
import javax.swing.JTree;
import javax.swing.SwingUtilities;
import javax.swing.border.CompoundBorder;
import javax.swing.tree.DefaultMutableTreeNode;
import java.awt.BorderLayout;
import java.awt.Component;
import java.awt.Container;
import java.awt.Graphics2D;
import java.awt.GraphicsEnvironment;
import java.awt.Insets;
import java.awt.LayoutManager;
import java.awt.Point;
import java.awt.RenderingHints;
import java.awt.image.BufferedImage;
import java.io.File;
import java.io.InputStream;
import java.net.InetAddress;
import java.net.ServerSocket;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.file.Path;
import java.util.Enumeration;
import java.util.List;
import java.util.Set;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicReference;
import java.util.stream.Collectors;

import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.junit.jupiter.api.Assertions.fail;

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
        backupConfig = AppContext.getService(ConfigRepository.class).loadConfig();
        Injector injector = Guice.createInjector(
                Modules.override(new AppModule()).with(binder ->
                        binder.bindConstant().annotatedWith(Names.named("app.data.dir")).to(tempDir.toString()))
        );
        AppContext.setInjectorForTesting(injector);
    }

    @AfterEach
    void tearDown() {
        try {
            if (backupConfig != null) {
                AppContext.getService(ConfigRepository.class).saveConfig(backupConfig);
            }
        } catch (Throwable ignored) {
        }
        try {
            EmbeddedMcpHttpServer server = AppContext.getService(EmbeddedMcpHttpServer.class);
            if (server != null && server.isRunning()) {
                server.stop();
            }
        } catch (Throwable ignored) {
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
        assertEquals(CommandRiskClassifier.RiskLevel.READ_ONLY,
                CommandRiskClassifier.classify("docker volume ls"));
        assertEquals(CommandRiskClassifier.RiskLevel.READ_ONLY,
                CommandRiskClassifier.classify("sort /tmp/file"));

        // 状态变更或潜在危险写命令
        assertEquals(CommandRiskClassifier.RiskLevel.MUTATING,
                CommandRiskClassifier.classify("rm -rf /tmp/test_dir"));
        assertEquals(CommandRiskClassifier.RiskLevel.MUTATING,
                CommandRiskClassifier.classify("true & rm -rf /"));
        assertEquals(CommandRiskClassifier.RiskLevel.MUTATING,
                CommandRiskClassifier.classify("docker volume rm myvol"));
        assertEquals(CommandRiskClassifier.RiskLevel.MUTATING,
                CommandRiskClassifier.classify("sort -o /tmp/file /tmp/file"));
        assertEquals(CommandRiskClassifier.RiskLevel.MUTATING,
                CommandRiskClassifier.classify("cat <(echo secret)"));
        assertEquals(CommandRiskClassifier.RiskLevel.MUTATING,
                CommandRiskClassifier.classify("nc -lvp 4444"));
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
        session.setName("Dev-Server");
        session.setHost("10.0.0.12");

        AppConfig cfg = AppContext.getService(ConfigRepository.class).loadConfig();

        // (A) 毁灭性高危命令在任何模式下（包括 AUTO_APPROVE）均被 DangerousCommandFilter 强制拦截
        cfg.getMcp().setSecurityPolicy(McpSecurityPolicy.AUTO_APPROVE.name());
        AppContext.getService(ConfigRepository.class).saveConfig(cfg);

        McpSecurityGateway.GatewayCheckResult destructiveRes =
                gateway.evaluateCommand("bovini_ssh_exec", "rm -rf /", session);
        assertEquals(McpApprovalDecision.REJECT, destructiveRes.decision(), "rm -rf / 必须被无条件拦截");
        assertNotNull(destructiveRes.rejectReason());

        // (B) READ_ONLY 模式：只读放行，变更拦截
        cfg.getMcp().setSecurityPolicy(McpSecurityPolicy.READ_ONLY.name());
        AppContext.getService(ConfigRepository.class).saveConfig(cfg);

        McpSecurityGateway.GatewayCheckResult roRead =
                gateway.evaluateCommand("bovini_ssh_exec", "uptime && free -m", session);
        assertEquals(McpApprovalDecision.ALLOW, roRead.decision(), "READ_ONLY 模式下只读命令应自动放行");

        McpSecurityGateway.GatewayCheckResult roMutate =
                gateway.evaluateCommand("bovini_ssh_exec", "mkdir /tmp/new_folder", session);
        assertEquals(McpApprovalDecision.REJECT, roMutate.decision(), "READ_ONLY 模式下写命令应被拒绝");

        // (C) GUARDED 模式：只读自动放行，变更触发自定义审批回调（支持 ALLOW / DRAFT_ONLY / REJECT）
        cfg.getMcp().setSecurityPolicy(McpSecurityPolicy.GUARDED.name());
        AppContext.getService(ConfigRepository.class).saveConfig(cfg);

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
        AppContext.getService(ConfigRepository.class).saveConfig(cfg);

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

        // 验证 13 个核心、Git、Local RAG 与 QuickPing 工具全部完成 Guice Multibinder 注册
        Set<String> toolNames = registry.listTools().stream()
                .map(s -> s.name())
                .collect(Collectors.toSet());
        assertEquals(24, toolNames.size(), "应注册全部 24 个核心、Git、Local RAG、QuickPing、输出分页、后台作业、Playbook、隧道与终端交互 MCP 工具");
        assertTrue(toolNames.containsAll(Set.of(
                "bovini_list_sessions",
                "bovini_open_session",
                "bovini_ssh_exec",
                "bovini_ssh_exec_many",
                "bovini_terminal_send",
                "bovini_terminal_send_keys",
                "bovini_terminal_wait",
                "bovini_terminal_read",
                "bovini_get_metrics",
                "bovini_sftp_operation",
                "bovini_open_remote_editor",
                "bovini_git_status",
                "bovini_git_diff",
                "bovini_rag_search",
                "bovini_rag_save_runbook",
                "bovini_lan_ping_scan",
                "bovini_output_read",
                "bovini_job_start",
                "bovini_job_poll",
                "bovini_job_stop",
                "bovini_playbook_list",
                "bovini_playbook_run",
                "bovini_tunnel_list",
                "bovini_tunnel_manage"
        )));

        // 1. 测试 initialize 握手
        String initRespRaw = dispatcher.handleRawJson(
                "{\"jsonrpc\":\"2.0\",\"id\":1,\"method\":\"initialize\",\"params\":{}}", "test-client");
        JsonObject initResp = JsonRpcMessage.gson().fromJson(initRespRaw, JsonObject.class);
        assertEquals("2.0", initResp.get("jsonrpc").getAsString());
        assertTrue(initResp.has("result"));
        assertEquals(AppConstants.MCP_PROTOCOL_VERSION,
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
        assertEquals(5, resources.size(), "应暴露 5 类工作区只读资源（含私有 Runbook 知识库）");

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
        AppConfig cfg = AppContext.getService(ConfigRepository.class).loadConfig();
        McpConfig mcpCfg = cfg.getMcp();
        String token = "bs_mcp_test_secret_token_2026";
        mcpCfg.setAuthToken(token);
        mcpCfg.setEnabled(true);
        AppContext.getService(ConfigRepository.class).saveConfig(cfg);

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
            assertEquals(24, toolsArray.size());

            JsonObject callResult = client.callTool("bovini_list_sessions", new JsonObject()).get(5, TimeUnit.SECONDS);
            assertFalse(callResult.getAsJsonObject("result").get("isError").getAsBoolean());
        }

        // 3. 验证一键生成客户端配置 JSON 仅包含端口与纯 Bearer 鉴权头（严禁在 URL 中拼接 ?token=）
        String clientJson = EmbeddedMcpHttpServer.buildClientConfigJson(boundPort, token);
        assertTrue(clientJson.contains("\"bovinishell\""));
        assertTrue(clientJson.contains("Bearer " + token));
        assertFalse(clientJson.contains("?token="), "客户端配置 URL 不得包含明文 ?token= 查询参数");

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

        Point mcpBadgeCenter = SwingUtilities.convertPoint(
                monitorPanel.getStatusBadgeLabel(),
                monitorPanel.getStatusBadgeLabel().getWidth() / 2,
                monitorPanel.getStatusBadgeLabel().getHeight() / 2,
                monitorPanel);
        assertTrue(mcpBadgeCenter.y > 30,
                "状态标签应位于标题区域 (30px) 下方另起一行");
        assertEquals("MCP 服务", I18nUtils.getString(I18nKeys.MCP_TITLE),
                "MCP 服务主标题应为'MCP 服务'");
        assertEquals(1997, AppConstants.DEFAULT_MCP_PORT,
                "MCP 默认端口应为 1997");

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

    @Test
    @DisplayName("6. [演进维度1] 验证端口占用冲突诊断、优雅异常捕获与 McpMonitorPanel 状态徽章诊断展示")
    void testPortConflictDiagnosis() throws Exception {
        EmbeddedMcpHttpServer server = AppContext.getService(EmbeddedMcpHttpServer.class);
        assertNotNull(server);

        // 1. 预先在 127.0.0.1 绑定并占用一个测试端口
        int testPort;
        try (ServerSocket blocker = new ServerSocket(0, 50, InetAddress.getByName(AppConstants.DEFAULT_MCP_HOST))) {
            testPort = blocker.getLocalPort();
            // 尝试启动 MCP 服务监听该已被占用的端口
            try {
                server.start(testPort);
                fail("应抛出端口占用异常");
            } catch (Exception expected) {
                assertFalse(server.isRunning());
            }
            assertNotNull(server.getLastErrorMessage(), "端口冲突时应记录诊断错误信息");
            assertTrue(server.getLastErrorMessage().contains(String.valueOf(testPort)),
                    "诊断信息应包含冲突端口号");
            assertEquals(testPort, server.getFailedPort());

            // 2. 验证 McpMonitorPanel 正确显示 ⚠ 端口已占用 警示
            McpMonitorPanel panel = new McpMonitorPanel();
            panel.refreshServerStatus();
            String badgeText = panel.getStatusBadgeLabel().getText();
            assertTrue(badgeText.contains("⚠") && badgeText.contains(String.valueOf(testPort)),
                    "面板状态徽标应显示警告图标与占用端口号: " + badgeText);
            assertNotNull(panel.getStatusBadgeLabel().getToolTipText());
        }

        // 3. 端口释放后重新启动，确认状态与诊断信息复原
        server.start(0);
        assertTrue(server.isRunning());
        assertEquals(null, server.getLastErrorMessage());
        server.stop();
        assertFalse(server.isRunning());
    }

    @Test
    @DisplayName("7. [演进维度2] 验证 SSE 长连接保活心跳机制 (Keep-Alive Ping 帧推送与失效流自动回收)")
    void testSseKeepAliveHeartbeat() throws Exception {
        EmbeddedMcpHttpServer server = AppContext.getService(EmbeddedMcpHttpServer.class);
        assertNotNull(server);
        server.start(0);
        int port = server.getActivePort();

        AppConfig cfg = AppContext.getService(ConfigRepository.class).loadConfig();
        String token = (cfg != null && cfg.getMcp() != null) ? cfg.getMcp().getAuthToken() : "";

        HttpClient client = HttpClient.newHttpClient();
        HttpRequest sseReq = HttpRequest.newBuilder()
                .uri(URI.create("http://127.0.0.1:" + port + "/sse"))
                .header("Authorization", "Bearer " + token)
                .GET()
                .build();

        // 开启后台异步读取 SSE 流
        CompletableFuture<HttpResponse<InputStream>> futureResp = client.sendAsync(
                sseReq, HttpResponse.BodyHandlers.ofInputStream());
        HttpResponse<InputStream> resp = futureResp.get(5, TimeUnit.SECONDS);
        assertEquals(200, resp.statusCode());

        // 验证 server 记录了该活动 SSE 流
        assertFalse(server.getActiveSseStreams().isEmpty(), "服务器应注册活动的 SSE 客户端流");

        // 触发一次保活心跳推送
        server.sendSseHeartbeatToAll();

        // 关闭客户端流模拟对端断开
        resp.body().close();

        // 再次触发心跳推送，应探测并清理断开的失效连接
        server.sendSseHeartbeatToAll();

        server.stop();
        assertTrue(server.getActiveSseStreams().isEmpty(), "服务停止后应清空所有流");
    }

    @Test
    @DisplayName("8. [演进维度3] 验证会话级标签化环境安全隔离 (生产环境禁止无感自动放行与 [PROD] 标识)")
    void testProductionEnvironmentGuardrails() {
        McpSecurityGateway gateway = AppContext.getService(McpSecurityGateway.class);
        assertNotNull(gateway);

        // 1. 测试 4 种生产环境识别维度
        SessionConfig prodByEnv = new SessionConfig();
        prodByEnv.setName("Service-A");
        prodByEnv.setEnvironment("PROD");
        assertTrue(gateway.isProductionEnvironment(prodByEnv), "environment=PROD 应识别为生产环境");

        SessionConfig prodByTag = new SessionConfig();
        prodByTag.setName("Service-B");
        prodByTag.setTags(List.of("prod", "k8s"));
        assertTrue(gateway.isProductionEnvironment(prodByTag), "tag 包含 prod 应识别为生产环境");

        SessionConfig prodByFolder = new SessionConfig();
        prodByFolder.setName("Service-C");
        prodByFolder.setFolderName("生产环境");
        assertTrue(gateway.isProductionEnvironment(prodByFolder), "folderName 包含 生产环境 应识别为生产环境");

        SessionConfig prodByName = new SessionConfig();
        prodByName.setName("生产服务器-01");
        assertTrue(gateway.isProductionEnvironment(prodByName), "name 包含 生产 应识别为生产环境");

        SessionConfig devSession = new SessionConfig();
        devSession.setName("Dev-Local");
        devSession.setFolderName("default");
        assertFalse(gateway.isProductionEnvironment(devSession), "普通开发会话不应被识别为生产环境");

        // 2. 将全局策略设置为 AUTO_APPROVE
        AppConfig cfg = AppContext.getService(ConfigRepository.class).loadConfig();
        cfg.getMcp().setSecurityPolicy(McpSecurityPolicy.AUTO_APPROVE.name());
        AppContext.getService(ConfigRepository.class).saveConfig(cfg);

        // (A) 对生产环境执行纯只读命令（如 df -h）仍然允许安全探测
        McpSecurityGateway.GatewayCheckResult readRes =
                gateway.evaluateCommand("bovini_ssh_exec", "df -h", prodByEnv);
        assertEquals(McpApprovalDecision.ALLOW, readRes.decision(), "生产环境下纯只读命令应允许探测");

        // (B) 对生产环境执行状态变更命令，即使全局是 AUTO_APPROVE 也被强制降级为 GUARDED
        gateway.setCustomApprovalCallback((sessionLabel, toolName, actionDetail) -> {
            assertTrue(sessionLabel.contains("生产环境"), "审批提示应标注【生产环境】警示: " + sessionLabel);
            return McpApprovalDecision.REJECT;
        });
        McpSecurityGateway.GatewayCheckResult rejectRes =
                gateway.evaluateCommand("bovini_ssh_exec", "mkdir -p /tmp/prod_hack", prodByEnv);
        assertEquals(McpApprovalDecision.REJECT, rejectRes.decision(), "生产环境下非只读命令在审批拒绝时应拦截");
        assertTrue(rejectRes.rejectReason().contains("Production Guard"), "拦截原因应包含生产防护说明");

        // (C) 用户人工授权允许时方可放行
        gateway.setCustomApprovalCallback((sessionLabel, toolName, actionDetail) -> McpApprovalDecision.ALLOW);
        McpSecurityGateway.GatewayCheckResult allowRes =
                gateway.evaluateCommand("bovini_ssh_exec", "mkdir -p /tmp/prod_approved", prodByEnv);
        assertEquals(McpApprovalDecision.ALLOW, allowRes.decision(), "生产环境下人工授权后应放行");

        // (D) 生产环境 SFTP 文件写操作保护验证
        gateway.setCustomApprovalCallback((sessionLabel, toolName, actionDetail) -> McpApprovalDecision.REJECT);
        McpSecurityGateway.GatewayCheckResult fileReject =
                gateway.evaluateMutatingFileAction("bovini_sftp_operation", "WRITE /etc/nginx/nginx.conf", prodByFolder);
        assertEquals(McpApprovalDecision.REJECT, fileReject.decision(), "生产环境写文件应强制人工审批");
    }

    @Test
    @DisplayName("9. [演进维度4] 验证 Git 专属 MCP 工具链 (bovini_git_status 与 bovini_git_diff) 协议路由与执行")
    void testGitMcpToolsExecution() throws Exception {
        McpCapabilityRegistry registry = AppContext.getService(McpCapabilityRegistry.class);
        McpJsonRpcDispatcher dispatcher = AppContext.getService(McpJsonRpcDispatcher.class);
        assertNotNull(registry);
        assertNotNull(dispatcher);

        // 1. 验证工具定义正确发布
        assertNotNull(registry.getTool("bovini_git_status"), "应注册 bovini_git_status");
        assertNotNull(registry.getTool("bovini_git_diff"), "应注册 bovini_git_diff");

        // 2. 调用 bovini_git_status 查询当前项目 Git 状态
        JsonObject statusParams = new JsonObject();
        statusParams.addProperty("name", "bovini_git_status");
        JsonObject statusArgs = new JsonObject();
        statusArgs.addProperty("repoPath", new File(".").getAbsolutePath());
        statusParams.add("arguments", statusArgs);

        JsonObject statusReq = new JsonObject();
        statusReq.addProperty("jsonrpc", "2.0");
        statusReq.addProperty("id", 101);
        statusReq.addProperty("method", "tools/call");
        statusReq.add("params", statusParams);

        String statusRespRaw = dispatcher.handleRawJson(statusReq.toString(), "test-client");
        assertNotNull(statusRespRaw);
        JsonObject statusResp = JsonRpcMessage.gson().fromJson(statusRespRaw, JsonObject.class);
        assertTrue(statusResp.has("result"), "tools/call 应成功返回结果: " + statusRespRaw);
        JsonObject statusResult = statusResp.getAsJsonObject("result");
        assertFalse(statusResult.get("isError").getAsBoolean());
        String textContent = statusResult.getAsJsonArray("content").get(0).getAsJsonObject().get("text").getAsString();
        JsonObject statusData = JsonRpcMessage.gson().fromJson(textContent, JsonObject.class);
        assertTrue(statusData.has("currentBranch"), "状态数据应包含当前分支");
        assertTrue(statusData.has("isClean"), "状态数据应包含 isClean 标记");
        assertTrue(statusData.has("totalChangedFiles"), "状态数据应包含变更文件计数");

        // 3. 调用 bovini_git_diff 查询当前工作区差异
        JsonObject diffParams = new JsonObject();
        diffParams.addProperty("name", "bovini_git_diff");
        JsonObject diffArgs = new JsonObject();
        diffArgs.addProperty("repoPath", new File(".").getAbsolutePath());
        diffParams.add("arguments", diffArgs);

        JsonObject diffReq = new JsonObject();
        diffReq.addProperty("jsonrpc", "2.0");
        diffReq.addProperty("id", 102);
        diffReq.addProperty("method", "tools/call");
        diffReq.add("params", diffParams);

        String diffRespRaw = dispatcher.handleRawJson(diffReq.toString(), "test-client");
        assertNotNull(diffRespRaw);
        JsonObject diffResp = JsonRpcMessage.gson().fromJson(diffRespRaw, JsonObject.class);
        assertTrue(diffResp.has("result"), "tools/call bovini_git_diff 应成功返回: " + diffRespRaw);
        JsonObject diffResult = diffResp.getAsJsonObject("result");
        assertFalse(diffResult.get("isError").getAsBoolean());
        String diffText = diffResult.getAsJsonArray("content").get(0).getAsJsonObject().get("text").getAsString();
        JsonObject diffData = JsonRpcMessage.gson().fromJson(diffText, JsonObject.class);
        assertTrue(diffData.has("linesAdded"), "diff 数据应包含新增行计数");
        assertTrue(diffData.has("linesDeleted"), "diff 数据应包含删除行计数");
        assertTrue(diffData.has("diff"), "diff 数据应包含 unified diff 文本");
    }

    @Test
    @DisplayName("10. 验证 MCP 监控面板顶部对称「使用说明」按钮与使用说明弹窗内容完整性")
    void testMcpUsageGuideButtonAndDialogContent() {
        McpMonitorPanel panel = new McpMonitorPanel();
        panel.setSize(340, 620);
        layoutRecursively(panel);

        JButton guideBtn = panel.getGuideBtn();
        JButton clearBtn = panel.getClearBtn();
        assertNotNull(guideBtn, "MCP 监控面板顶部标题栏右侧应存在「使用说明」按钮");
        assertNotNull(clearBtn, "MCP 监控面板应存在「清空日志」按钮");
        assertEquals(I18nUtils.getString(I18nKeys.MCP_GUIDE_BTN), guideBtn.getText());
        assertTrue(guideBtn.getActionListeners().length > 0, "「使用说明」按钮必须绑定点击事件");
        assertTrue(guideBtn.getParent() instanceof JPanel, "按钮应挂载在居中包装容器内");
        Container topHeader = guideBtn.getParent().getParent();
        assertTrue(topHeader instanceof JPanel, "包装容器应挂载在顶部标题栏内");
        LayoutManager headerLayout = topHeader.getLayout();
        assertTrue(headerLayout instanceof BorderLayout, "顶部标题栏应使用 BorderLayout 布局");
        assertEquals(BorderLayout.EAST,
                ((BorderLayout) headerLayout).getConstraints(guideBtn.getParent()),
                "「使用说明」按钮必须位于顶部标题栏最右侧（BorderLayout.EAST），与左侧 MCP 服务标题对称");
        assertEquals(clearBtn.getHeight(), guideBtn.getHeight(),
                "「使用说明」按钮高度必须与「清空日志」完全一致，确保鼠标悬停效果完全对齐");
        // 校验 topHeader 边框上下对称留白（1px 顶部高光 + 1px 底部分割线）且「使用说明」在净内容区严格垂直居中
        Insets headerInsets = ((JComponent) topHeader).getInsets();
        assertEquals(1, headerInsets.top, "顶栏边框顶部应预留 1px 与卡片顶部高光对齐");
        assertEquals(1, headerInsets.bottom, "顶栏边框底部应保留 1px 分割线");
        int guideTopInHeader = guideBtn.getParent().getY() + guideBtn.getY();
        int guideTopGapFromInnerEdge = guideTopInHeader - headerInsets.top;
        int guideBottomGapToDivider = (topHeader.getHeight() - headerInsets.bottom) - (guideTopInHeader + guideBtn.getHeight());
        assertEquals(guideTopGapFromInnerEdge, guideBottomGapToDivider,
                "「使用说明」按钮距顶部卡片内边与底部分割线的留白必须相等，确保视觉严格居中");
        assertEquals(clearBtn.getClientProperty("JButton.buttonType"),
                guideBtn.getClientProperty("JButton.buttonType"),
                "「使用说明」与「清空日志」应共享一致的 toolBarButton 类型");
        assertEquals(clearBtn.getClientProperty(FlatClientProperties.STYLE),
                guideBtn.getClientProperty(FlatClientProperties.STYLE),
                "「使用说明」与「清空日志」应共享一致的圆角与内边距样式");

        // 校验中英文说明内容与全部核心模板/能力速查完整覆盖
        for (boolean eng : new boolean[]{false, true}) {
            assertFalse(McpUsageGuideDialog.buildAgentsMdRule(eng).isBlank());
            assertFalse(McpUsageGuideDialog.buildUniversalTemplate(eng).isBlank());
            assertEquals(8, McpUsageGuideDialog.getScenarioTemplates(eng).size(),
                    "应包含 8 个实战场景提问模板");
            assertEquals(12, McpUsageGuideDialog.getCapabilityRows(eng).size(),
                    "能力速查表应覆盖 12 类已注册 MCP 能力（24 工具 + 5 资源 + 4 模板 + 2 提示词）");
            String fullMd = McpUsageGuideDialog.buildFullGuideMarkdown(eng);
            assertTrue(fullMd.contains("bovini_ssh_exec")
                    && fullMd.contains("bovini_ssh_exec_many")
                    && fullMd.contains("bovini_output_read")
                    && fullMd.contains("bovini_job_start")
                    && fullMd.contains("bovini_job_poll")
                    && fullMd.contains("bovini_job_stop")
                    && fullMd.contains("bovini_sftp_operation")
                    && fullMd.contains("bovini_playbook_list")
                    && fullMd.contains("bovini_playbook_run")
                    && fullMd.contains("bovini_tunnel_list")
                    && fullMd.contains("bovini_tunnel_manage")
                    && fullMd.contains("bovini_terminal_send")
                    && fullMd.contains("bovini_terminal_send_keys")
                    && fullMd.contains("bovini_terminal_wait")
                    && fullMd.contains("bovini://sessions/active")
                    && fullMd.contains("runbooks/{name}")
                    && fullMd.contains("diagnose_active_server")
                    && fullMd.contains("2025-06-18"),
                    "完整 Markdown 指南必须覆盖全部 Phase 1-4 新增工具、资源模板与协议说明");
        }

        if (GraphicsEnvironment.isHeadless()) {
            // Headless CI 环境下调用弹窗不应抛出 HeadlessException
            assertDoesNotThrow(panel::showUsageGuideDialog);
        } else {
            McpUsageGuideDialog dialog = new McpUsageGuideDialog(null);
            try {
                assertEquals(3, dialog.getTabbedPane().getTabCount(), "使用说明弹窗应包含 3 个结构化选项卡");
                for (int i = 0; i < 3; i++) {
                    assertNotNull(dialog.getTabbedPane().getTabComponentAt(i),
                            "每个选项卡均应安装圆角胶囊切换组件以直观区分选中/未选中状态");
                    JComponent tabContent = (JComponent) dialog.getTabbedPane().getComponentAt(i);
                    assertTrue(tabContent.getInsets().top >= 1,
                            "第 " + (i + 1) + " 个选项卡内容区顶部必须保留 1px 全宽分割线");
                }
                dialog.getTabbedPane().setSelectedIndex(1);
                assertEquals(1, dialog.getTabbedPane().getSelectedIndex(), "切换至第 2 个选项卡应正常生效");
                dialog.getTabbedPane().setSelectedIndex(0);
                layoutRecursively(dialog);
                Component firstTabChip = dialog.getTabbedPane().getTabComponentAt(0);
                JScrollPane firstScroll = (JScrollPane) dialog.getTabbedPane().getComponentAt(0);
                JComponent firstContent = (JComponent) firstScroll.getViewport().getView();
                Insets contentInsets = firstContent.getInsets();
                assertEquals(contentInsets.left, contentInsets.right,
                        "卡片内容区左右外扩留白必须完全对称");
                assertEquals(22, contentInsets.left,
                        "卡片左侧应与首张选项卡选中框（22px 网格）精准齐平");
                assertEquals(firstScroll.getWidth(), firstScroll.getViewport().getWidth(),
                        "滚动视口应铺满弹窗全宽，由贴边悬浮滚动条承载滚动而不挤压卡片");
                assertNotNull(firstTabChip);
                assertNotNull(dialog.getCapabilitiesTable(), "能力速查表应已初始化");
                assertTrue(dialog.getCapabilitiesTable().getShowHorizontalLines(), "能力速查表应显示行分割线");
                assertTrue(dialog.getCapabilitiesTable().getShowVerticalLines(), "能力速查表应显示列分割线");
                assertFalse(dialog.getCapabilitiesTable().isOpaque(), "能力速查表应透明以承载圆角选区与圆角裁切框");
                assertNotNull(dialog.getCapabilitiesScrollPane().getBorder(), "能力速查表外框应设置圆角描边");
                dialog.getTabbedPane().setSelectedIndex(2);
                layoutRecursively(dialog);
                assertNotNull(dialog.getCapabilitiesScrollPane().getCorner(JScrollPane.UPPER_RIGHT_CORNER),
                        "滚动条独立占道时右上角应安装 fillRect 对齐的表头衔接角块");
                assertEquals(dialog.getCapabilitiesScrollPane().getViewport().getWidth(),
                        dialog.getCapabilitiesScrollPane().getColumnHeader().getWidth(),
                        "表头宽度应与数据视口严格齐平，滚动条位于右侧独立轨道避免贯穿行分割线");
                JComponent lastHeaderComp = (JComponent) dialog.getCapabilitiesTable()
                        .getTableHeader().getDefaultRenderer().getTableCellRendererComponent(
                                dialog.getCapabilitiesTable(), "核心用途", false, false, -1, 2);
                assertEquals(8, lastHeaderComp.getInsets().right,
                        "表头最后一列不应绘制右侧多余列分割线（仅保留 8px 内边距）");
                dialog.getTabbedPane().setSelectedIndex(0);
                assertNotNull(dialog.getCopyAllBtn());
                assertNotNull(dialog.getCloseBtn());
                assertNull(dialog.getRootPane().getDefaultButton(),
                        "关闭按钮样式应与设置弹窗保持一致，不应设为蓝色默认按钮");
                assertNull(
                        dialog.getCloseBtn().getClientProperty("JButton.buttonType"),
                        "关闭按钮不应标记 JButton.buttonType=default，避免被渲染为蓝色按钮");
                assertEquals("borderWidth: 1; default.borderWidth: 1; arc: 8; margin: 2,14,2,14;",
                        dialog.getCloseBtn().getClientProperty(FlatClientProperties.STYLE),
                        "关闭按钮应采用与 SettingsDialog 一致的圆角与边框样式");
                Container bottomBar = dialog.getCloseBtn().getParent().getParent();
                assertTrue(bottomBar instanceof JComponent, "底部操作栏应存在");
                assertTrue(((JComponent) bottomBar).getBorder() instanceof CompoundBorder,
                        "底部操作栏应包含与 SettingsDialog 一致的顶部分割线复合边框");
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
