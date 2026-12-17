package com.jgl.bovinishell.mcp;

import com.google.gson.JsonObject;
import com.jgl.bovinishell.config.AppConfig;
import com.jgl.bovinishell.config.AppConstants;
import com.jgl.bovinishell.config.McpConfig;
import com.jgl.bovinishell.infrastructure.storage.JsonFileDataStorageService;
import com.jgl.bovinishell.mcp.client.McpClientConnection;
import com.jgl.bovinishell.mcp.core.McpCapabilityRegistry;
import com.jgl.bovinishell.mcp.core.McpExecutionContext;
import com.jgl.bovinishell.mcp.core.McpJsonRpcDispatcher;
import com.jgl.bovinishell.mcp.core.McpToolHandler;
import com.jgl.bovinishell.mcp.logging.McpOperationFileLogger;
import com.jgl.bovinishell.mcp.protocol.McpToolSchema;
import com.jgl.bovinishell.mcp.protocol.McpToolSchema.McpToolCallResult;
import com.jgl.bovinishell.mcp.server.EmbeddedMcpHttpServer;
import com.jgl.bovinishell.repository.impl.JsonConfigRepository;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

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
import java.util.Locale;
import java.util.Set;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicReference;

import static org.junit.jupiter.api.Assertions.*;

@DisplayName("MCP 按天全量输入输出操作日志引擎单元测试")
class McpOperationFileLoggerTest {

    @TempDir
    Path tempDir;

    @Test
    @DisplayName("验证真机生产日志路径与单元测试沙箱日志路径规范")
    void testProductionAndSandboxLogPaths() {
        Path prodDir = McpOperationFileLogger.resolveProductionLogDirectory();
        String osName = System.getProperty("os.name", "").toLowerCase(Locale.ROOT);
        if (osName.contains("mac")) {
            String expected = System.getProperty("user.home")
                    + "/Library/Application Support/BoviniShell/logs/mcp";
            assertEquals(Path.of(expected), prodDir,
                    "macOS 生产环境 MCP 日志目录必须位于 ~/Library/Application Support/BoviniShell/logs/mcp");
        } else {
            assertTrue(prodDir.endsWith(Path.of("logs", "mcp")),
                    "非 macOS 生产环境 MCP 日志目录应以 logs/mcp 结尾");
        }

        // 单测环境必须隔离至 target/logs/mcp，严禁污染真机目录
        assertTrue(AppConstants.isUnitTestEnvironment());
        Path testDefaultDir = McpOperationFileLogger.resolveDefaultLogDirectory();
        assertTrue(testDefaultDir.endsWith(Path.of("target", "logs", "mcp")),
                "单元测试环境下默认 MCP 日志目录应隔离在 target/logs/mcp");
    }

    @Test
    @DisplayName("验证按自然日自动切分日志文件 (mcp-yyyy-MM-dd.log) 与自动建目录")
    void testDailyLogFileRotation() throws Exception {
        Path logDir = tempDir.resolve("nested/logs/mcp");
        ZoneId zone = ZoneId.of("Asia/Shanghai");
        AtomicReference<Instant> currentInstant = new AtomicReference<>(
                Instant.parse("2026-11-27T15:30:00Z") // 2026-11-27 23:30:00 +08:00
        );
        Clock mutableClock = new Clock() {
            @Override
            public ZoneId getZone() {
                return zone;
            }

            @Override
            public Clock withZone(ZoneId z) {
                return this;
            }

            @Override
            public Instant instant() {
                return currentInstant.get();
            }
        };

        McpOperationFileLogger logger = new McpOperationFileLogger(logDir, mutableClock);

        logger.logServerRpc("client-1", "tools/call", "bovini_ssh_exec", "1", "OK", 12L,
                "{\"day\":1,\"cmd\":\"uname -a\"}", "{\"out\":\"Linux day1\"}", null);

        // 跨午夜切换至第二天 2026-11-28 00:05:00 +08:00
        currentInstant.set(Instant.parse("2026-11-27T16:05:00Z"));
        logger.logServerRpc("client-1", "tools/call", "bovini_terminal_read", "2", "OK", 5L,
                "{\"day\":2,\"lines\":80}", "{\"out\":\"screen day2\"}", null);

        Path day1File = logDir.resolve("mcp-2026-11-27.log");
        Path day2File = logDir.resolve("mcp-2026-11-28.log");
        assertTrue(Files.isRegularFile(day1File), "应生成第一天日志文件 mcp-2026-11-27.log");
        assertTrue(Files.isRegularFile(day2File), "跨天后应自动切分生成第二天日志文件 mcp-2026-11-28.log");

        String day1Content = Files.readString(day1File, StandardCharsets.UTF_8);
        String day2Content = Files.readString(day2File, StandardCharsets.UTF_8);
        assertTrue(day1Content.contains("bovini_ssh_exec"));
        assertTrue(day1Content.contains("Linux day1"));
        assertFalse(day1Content.contains("screen day2"));

        assertTrue(day2Content.contains("bovini_terminal_read"));
        assertTrue(day2Content.contains("screen day2"));
        assertFalse(day2Content.contains("Linux day1"));
    }

    @Test
    @DisplayName("验证 McpJsonRpcDispatcher 记录完整无截断输入输出、通知、工具错误与语法错误")
    void testDispatcherFullUntruncatedLogging() throws Exception {
        Path logDir = tempDir.resolve("dispatcher-logs");
        Clock fixedClock = Clock.fixed(Instant.parse("2026-11-27T08:00:00Z"), ZoneId.of("Asia/Shanghai"));
        McpOperationFileLogger fileLogger = new McpOperationFileLogger(logDir, fixedClock);

        String largeInputToken = "INPUT_MARKER_" + "A".repeat(2600) + "_END_INPUT";
        String largeOutputToken = "OUTPUT_MARKER_" + "B".repeat(2600) + "_END_OUTPUT";

        McpToolHandler echoTool = new McpToolHandler() {
            @Override
            public McpToolSchema getSchema() {
                return new McpToolSchema("test_large_echo", "Large payload echo test", new JsonObject());
            }

            @Override
            public McpToolCallResult execute(JsonObject arguments, McpExecutionContext context) {
                boolean fail = arguments != null && arguments.has("fail") && arguments.get("fail").getAsBoolean();
                if (fail) {
                    return McpToolCallResult.error("simulated tool failure: " + largeOutputToken);
                }
                return McpToolCallResult.success(largeOutputToken + " | echoed=" + arguments.get("payload").getAsString());
            }
        };

        McpCapabilityRegistry registry = new McpCapabilityRegistry(Set.of(echoTool), Set.of(), Set.of());
        McpJsonRpcDispatcher dispatcher = new McpJsonRpcDispatcher(registry, fileLogger);

        // 1. initialize
        String initResp = dispatcher.handleRawJson(
                "{\"jsonrpc\":\"2.0\",\"id\":1,\"method\":\"initialize\",\"params\":{}}", "unit-client");
        assertNotNull(initResp);

        // 2. notifications/initialized (无返回值通知)
        String notifResp = dispatcher.handleRawJson(
                "{\"jsonrpc\":\"2.0\",\"method\":\"notifications/initialized\"}", "unit-client");
        assertNull(notifResp);

        // 3. 大报文 tools/call（验证完全不截断）
        String largeCallReq = "{\"jsonrpc\":\"2.0\",\"id\":2,\"method\":\"tools/call\","
                + "\"params\":{\"name\":\"test_large_echo\",\"arguments\":{\"payload\":\"" + largeInputToken + "\"}}}";
        String largeCallResp = dispatcher.handleRawJson(largeCallReq, "unit-client");
        assertNotNull(largeCallResp);

        // 4. 工具业务报错 isError=true
        String errCallReq = "{\"jsonrpc\":\"2.0\",\"id\":3,\"method\":\"tools/call\","
                + "\"params\":{\"name\":\"test_large_echo\",\"arguments\":{\"fail\":true}}}";
        dispatcher.handleRawJson(errCallReq, "unit-client");

        // 5. 非法 JSON 语法错误
        String brokenReq = "{broken-json-payload";
        dispatcher.handleRawJson(brokenReq, "unit-client");

        Path dailyFile = fileLogger.resolveDailyLogFile(LocalDate.of(2026, 11, 27));
        assertTrue(Files.isRegularFile(dailyFile));
        String content = Files.readString(dailyFile, StandardCharsets.UTF_8);

        assertTrue(content.contains("method=initialize"), "应记录 initialize 握手");
        assertTrue(content.contains("[NOTIFICATION]") && content.contains("method=notifications/initialized"),
                "应记录无响应通知请求");
        assertTrue(content.contains(largeInputToken), "完整输入报文（>2600 字符）必须原样落盘，不得截断");
        assertTrue(content.contains(largeOutputToken), "完整输出报文（>2600 字符）必须原样落盘，不得截断");
        assertTrue(content.contains("[TOOL_ERROR]"), "工具执行返回 isError=true 应标记为 TOOL_ERROR");
        assertTrue(content.contains("method=parse") && content.contains(brokenReq) && content.contains("Invalid JSON"),
                "非法 JSON 解析失败也必须留存完整原始输入与错误输出");
    }

    @Test
    @DisplayName("验证嵌入式 HTTP Server 与客户端双端操作日志与敏感 Token 脱敏")
    void testHttpServerAndClientEndToEndLoggingAndTokenSanitization() throws Exception {
        Path configDir = tempDir.resolve("cfg");
        Path logDir = tempDir.resolve("e2e-mcp-logs");
        Clock fixedClock = Clock.fixed(Instant.parse("2026-11-27T09:00:00Z"), ZoneId.of("Asia/Shanghai"));
        McpOperationFileLogger fileLogger = new McpOperationFileLogger(logDir, fixedClock);

        JsonFileDataStorageService storage = new JsonFileDataStorageService(configDir.toAbsolutePath().toString());
        JsonConfigRepository configRepo = new JsonConfigRepository(storage);
        AppConfig cfg = configRepo.loadConfig();
        McpConfig mcpCfg = new McpConfig();
        mcpCfg.setEnabled(true);
        mcpCfg.setAuthToken("super-secret-token-xyz");
        cfg.setMcp(mcpCfg);
        configRepo.saveConfig(cfg);

        McpCapabilityRegistry registry = new McpCapabilityRegistry(Set.of(), Set.of(), Set.of());
        McpJsonRpcDispatcher dispatcher = new McpJsonRpcDispatcher(registry, fileLogger);
        EmbeddedMcpHttpServer server = new EmbeddedMcpHttpServer(dispatcher, null, configRepo, fileLogger);
        server.start(0);
        try {
            int port = server.getActivePort();

            // 1. 未授权请求（带已废弃的敏感 query token），应返回 401、记录 query_token_unsupported 且对 URL token 脱敏
            HttpClient rawClient = HttpClient.newHttpClient();
            HttpRequest queryTokenReq = HttpRequest.newBuilder()
                    .uri(URI.create("http://127.0.0.1:" + port + "/mcp?token=wrong-secret-leak"))
                    .POST(HttpRequest.BodyPublishers.ofString("{}"))
                    .build();
            HttpResponse<String> queryTokenResp = rawClient.send(queryTokenReq, HttpResponse.BodyHandlers.ofString());
            assertEquals(401, queryTokenResp.statusCode());

            // 1.2 错误的 Bearer Token 请求，应返回 401 并诊断为 invalid_token
            HttpRequest badBearerReq = HttpRequest.newBuilder()
                    .uri(URI.create("http://127.0.0.1:" + port + "/mcp"))
                    .header("Authorization", "Bearer wrong-bearer-secret")
                    .POST(HttpRequest.BodyPublishers.ofString("{}"))
                    .build();
            HttpResponse<String> badBearerResp = rawClient.send(badBearerReq, HttpResponse.BodyHandlers.ofString());
            assertEquals(401, badBearerResp.statusCode());

            // 1.5 模拟 MCP 客户端自动 OAuth 探测请求 (/.well-known/openid-configuration)，应诊断为 oauth_discovery_probe 且单行紧凑记录
            HttpRequest probeReq = HttpRequest.newBuilder()
                    .uri(URI.create("http://127.0.0.1:" + port + "/mcp/.well-known/openid-configuration"))
                    .GET()
                    .build();
            HttpResponse<String> probeResp = rawClient.send(probeReq, HttpResponse.BodyHandlers.ofString());
            assertEquals(401, probeResp.statusCode());

            // 2. 非法 HTTP 方法 GET /mcp（带正确 Bearer token）应返回 405 并记录 METHOD_NOT_ALLOWED
            HttpRequest badMethodReq = HttpRequest.newBuilder()
                    .uri(URI.create("http://127.0.0.1:" + port + "/mcp"))
                    .header("Authorization", "Bearer super-secret-token-xyz")
                    .GET()
                    .build();
            HttpResponse<String> badMethodResp = rawClient.send(badMethodReq, HttpResponse.BodyHandlers.ofString());
            assertEquals(405, badMethodResp.statusCode());

            // 3. 通过 McpClientConnection 发送合法 initialize 与 tools/list
            try (McpClientConnection client = new McpClientConnection(
                    URI.create("http://127.0.0.1:" + port + "/mcp"),
                    "super-secret-token-xyz",
                    fileLogger)) {
                JsonObject initRes = client.initialize().get(5, TimeUnit.SECONDS);
                assertTrue(initRes.has("result"));
                JsonObject listRes = client.listTools().get(5, TimeUnit.SECONDS);
                assertTrue(listRes.has("result"));
            }
        } finally {
            server.stop();
        }

        Path dailyFile = fileLogger.resolveDailyLogFile(LocalDate.of(2026, 11, 27));
        assertTrue(Files.isRegularFile(dailyFile));
        String content = Files.readString(dailyFile, StandardCharsets.UTF_8);

        assertTrue(content.contains("[SERVER_START]"), "应记录 MCP 服务启动日志");
        assertTrue(content.contains("[SERVER_STOP]"), "应记录 MCP 服务停止日志");
        assertTrue(content.contains("[HTTP_AUTH]") && content.contains("[UNAUTHORIZED]"), "应记录未授权拦截日志");
        assertTrue(content.contains("reason=query_token_unsupported"), "应明确标注已废弃的 URL Query token 拒绝原因");
        assertTrue(content.contains("reason=invalid_token"), "应明确标注错误 Token 的鉴权失败原因");
        assertTrue(content.contains("reason=oauth_discovery_probe"), "应精准识别 OAuth 自动探测请求");
        assertFalse(content.contains("client=/127.0.0.1:"), "客户端地址不得残留前导斜杠");
        assertFalse(content.contains("wrong-secret-leak"), "日志中不得明文泄露 URL token 参数");
        assertTrue(content.contains("token=***"), "URL 中的 token 参数必须脱敏为 token=***");
        assertTrue(content.contains("[METHOD_NOT_ALLOWED]"), "应记录 405 非法方法日志");
        assertTrue(content.contains("[SERVER_RPC]") && content.contains("method=tools/list"), "应记录服务端完整 RPC 日志");
        assertTrue(content.contains("[CLIENT_RPC]") && content.contains("method=initialize"), "应记录客户端完整 RPC 日志");
    }

    @Test
    @DisplayName("验证 SRE 结构化日志格式：多行命令与输出真实换行展开、慢调用标注、主机决策关联与输出边界免疫")
    void testSreHumanReadableLogFormatAndBoundarySafety() throws Exception {
        Path logDir = tempDir.resolve("sre-format-logs");
        Clock fixedClock = Clock.fixed(Instant.parse("2026-12-04T01:22:36.478Z"), ZoneId.of("Asia/Shanghai"));
        McpOperationFileLogger fileLogger = new McpOperationFileLogger(logDir, fixedClock);

        // 模拟输出中包含伪造分隔线和伪造时间戳行，验证 4 空格缩进不会破坏块边界定位
        String multiLineCmd = "echo \"== nslookup public dns ==\"\nnslookup www.aliyun.com 114.114.114.114";
        String multiLineOut = "== nslookup public dns ==\n"
                + "Address: 180.101.51.73\n"
                + "Name:\twww.aliyun.com\n"
                + "================================================================================\n"
                + "[2026-12-04 00:00:00.000] [FAKE_OUTPUT_LINE]";

        McpOperationFileLogger.CorrelationContext prev = McpOperationFileLogger.currentCorrelation();
        McpOperationFileLogger.CorrelationContext ctx = fileLogger.beginCorrelation();
        try {
            ctx.setTurnId("turn-20261204-092230-abcd1234");
            ctx.setSessionTarget("192.168.20.230");
            ctx.setAuditDecision("ALLOWED");
            ctx.setStepNumber(3);

            JsonObject reqObj = new JsonObject();
            reqObj.addProperty("jsonrpc", "2.0");
            reqObj.addProperty("id", 7);
            reqObj.addProperty("method", "tools/call");
            JsonObject params = new JsonObject();
            params.addProperty("name", "bovini_ssh_exec");
            JsonObject args = new JsonObject();
            args.addProperty("command", multiLineCmd);
            args.addProperty("timeoutSeconds", 30);
            params.add("arguments", args);
            reqObj.add("params", params);

            JsonObject respObj = new JsonObject();
            respObj.addProperty("jsonrpc", "2.0");
            respObj.addProperty("id", 7);
            respObj.add("result", McpToolCallResult.success(multiLineOut).toJson());

            fileLogger.logServerRpc("Codex@127.0.0.1:56810", "tools/call", "bovini_ssh_exec", "7",
                    "OK", 3420L, reqObj.toString(), respObj.toString(), null);
        } finally {
            McpOperationFileLogger.endCorrelation(prev);
        }

        // 紧接着写一条紧凑鉴权事件，验证不会粘连到上一条工具日志块中
        fileLogger.logTransportEvent("HTTP_AUTH", "127.0.0.1:56801", "GET",
                "/mcp/.well-known/openid-configuration", "UNAUTHORIZED",
                "reason=oauth_discovery_probe, host=127.0.0.1:1997",
                "{\"jsonrpc\":\"2.0\",\"error\":{\"code\":-32001,\"message\":\"Unauthorized\"}}");

        Path dailyFile = fileLogger.resolveDailyLogFile(LocalDate.of(2026, 12, 4));
        String content = Files.readString(dailyFile, StandardCharsets.UTF_8);

        assertTrue(content.contains("[INFO]  [SERVER_RPC] [OK] [3420ms] [SLOW] method=tools/call target=bovini_ssh_exec host=192.168.20.230"),
                "头行应包含级别、耗时、慢调用标注与目标主机:\n" + content);
        assertTrue(content.contains("step=#3 | decision=ALLOWED | traceId="),
                "元数据行应包含步号、安全决策与 traceId");
        assertTrue(content.contains("  ▸ COMMAND:\n    echo \"== nslookup public dns ==\"\n    nslookup www.aliyun.com 114.114.114.114\n"),
                "多行 Shell 命令应按真实换行缩进展开，不得包含转义 \\n");
        assertTrue(content.contains("  ▸ ARGS: timeoutSeconds=30\n"),
                "除 command 外的附加参数应简洁展示");
        assertTrue(content.contains("  ◂ OUTPUT (5 lines,"),
                "输出区应标注行数与字节体积");
        assertTrue(content.contains("    Address: 180.101.51.73\n    Name:\twww.aliyun.com\n"),
                "多行终端输出应保留真实换行与制表符");
        assertFalse(content.contains("\"jsonrpc\":\"2.0\",\"id\":7,\"result\""),
                "正常工具调用不应再倾倒单行 JSON-RPC 壳体噪声");

        // 验证 findBlockStartLine / findBlockEndLine 能完整包裹含伪造边界文本的输出，同时精准停在下一条 HTTP_AUTH 之前
        String[] lines = content.replace("\r\n", "\n").split("\n", -1);
        int traceLine = -1;
        for (int i = 0; i < lines.length; i++) {
            if (lines[i].contains("turn-20261204-092230-abcd1234")) {
                traceLine = i;
                break;
            }
        }
        assertTrue(traceLine > 0);
        int blockStart = McpOperationFileLogger.findBlockStartLine(lines, traceLine);
        int blockEnd = McpOperationFileLogger.findBlockEndLine(lines, traceLine);
        assertTrue(lines[blockStart].startsWith("[2026-12-04 09:22:36.478]"), "块起始应回溯至顶层头行");
        assertTrue(lines[blockEnd].contains("[FAKE_OUTPUT_LINE]"), "块结束必须完整覆盖缩进输出内的伪造边界行");
        assertFalse(lines[blockEnd].contains("[HTTP_AUTH]"), "块结束不得越界吞入后续紧凑事件行");
    }
}
