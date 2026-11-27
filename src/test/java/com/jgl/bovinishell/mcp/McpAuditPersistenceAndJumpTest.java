package com.jgl.bovinishell.mcp;

import com.google.gson.JsonObject;
import com.google.inject.Guice;
import com.google.inject.Injector;
import com.google.inject.name.Names;
import com.google.inject.util.Modules;
import com.jgl.bovinishell.config.AppConstants;
import com.jgl.bovinishell.core.AppContext;
import com.jgl.bovinishell.core.AppModule;
import com.jgl.bovinishell.core.EventBusManager;
import com.jgl.bovinishell.core.event.OpenLocalFileEvent;
import com.jgl.bovinishell.infrastructure.storage.JsonFileDataStorageService;
import com.jgl.bovinishell.mcp.core.McpCapabilityRegistry;
import com.jgl.bovinishell.mcp.core.McpExecutionContext;
import com.jgl.bovinishell.mcp.core.McpJsonRpcDispatcher;
import com.jgl.bovinishell.mcp.core.McpToolHandler;
import com.jgl.bovinishell.mcp.logging.McpOperationFileLogger;
import com.jgl.bovinishell.mcp.protocol.McpToolSchema;
import com.jgl.bovinishell.mcp.protocol.McpToolSchema.McpToolCallResult;
import com.jgl.bovinishell.mcp.security.McpAuditRecord;
import com.jgl.bovinishell.mcp.security.McpSecurityGateway;
import com.jgl.bovinishell.pipeline.impl.DefaultCommandPipeline;
import com.jgl.bovinishell.repository.McpAuditRepository;
import com.jgl.bovinishell.repository.impl.JsonConfigRepository;
import com.jgl.bovinishell.repository.impl.JsonMcpAuditRepository;
import com.jgl.bovinishell.ui.McpMonitorPanel;
import com.jgl.bovinishell.ui.editor.SftpFileEditorPanel;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.awt.Component;
import java.awt.Container;
import java.awt.event.MouseEvent;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.List;
import java.util.Set;
import java.util.concurrent.atomic.AtomicReference;

import static org.junit.jupiter.api.Assertions.*;

@DisplayName("MCP 调用记录 mcp.json 持久化、重启恢复与双击跳转精确日志定位测试")
class McpAuditPersistenceAndJumpTest {

    @TempDir
    Path tempDir;

    @AfterEach
    void tearDown() {
        AppContext.shutdown();
    }

    @Test
    @DisplayName("验证 MCP 调用记录持久化至 mcp.json，关闭重启后完整恢复，且支持清空同步落盘")
    void testMcpAuditPersistenceAcrossRestarts() throws Exception {
        Path appDataDir = tempDir.resolve("appdata");
        Path logDir = tempDir.resolve("logs/mcp");
        Clock fixedClock = Clock.fixed(Instant.parse("2026-11-27T08:52:04Z"), ZoneId.of("Asia/Shanghai"));

        JsonFileDataStorageService storage1 = new JsonFileDataStorageService(appDataDir.toAbsolutePath().toString());
        JsonConfigRepository configRepo1 = new JsonConfigRepository(storage1);
        McpAuditRepository auditRepo1 = new JsonMcpAuditRepository(storage1);
        McpOperationFileLogger fileLogger = new McpOperationFileLogger(logDir, fixedClock);
        McpSecurityGateway gateway1 = new McpSecurityGateway(
                new DefaultCommandPipeline(Set.of()), configRepo1, auditRepo1, fileLogger);

        McpToolHandler demoTool = new McpToolHandler() {
            @Override
            public McpToolSchema getSchema() {
                return new McpToolSchema("bovini_demo_tool", "Demo tool", new JsonObject());
            }

            @Override
            public McpToolCallResult execute(JsonObject arguments, McpExecutionContext context) {
                String cmd = arguments.get("cmd").getAsString();
                gateway1.recordAudit("bovini_demo_tool", "个人Demo", cmd, "ALLOWED", 15L);
                return McpToolCallResult.success("executed: " + cmd);
            }
        };

        McpCapabilityRegistry registry = new McpCapabilityRegistry(Set.of(demoTool), Set.of(), Set.of());
        McpJsonRpcDispatcher dispatcher = new McpJsonRpcDispatcher(registry, fileLogger);

        // 连续两次在同一秒内调用同一工具，验证 traceId 唯一性与持久化
        dispatcher.handleRawJson(
                "{\"jsonrpc\":\"2.0\",\"id\":1,\"method\":\"tools/call\",\"params\":{\"name\":\"bovini_demo_tool\",\"arguments\":{\"cmd\":\"echo first_call\"}}}",
                "http-client");
        dispatcher.handleRawJson(
                "{\"jsonrpc\":\"2.0\",\"id\":2,\"method\":\"tools/call\",\"params\":{\"name\":\"bovini_demo_tool\",\"arguments\":{\"cmd\":\"echo second_call\"}}}",
                "http-client");

        Path mcpJsonFile = appDataDir.resolve(AppConstants.MCP_AUDIT_FILENAME);
        assertTrue(Files.isRegularFile(mcpJsonFile), "必须生成持久化文件 mcp.json");
        String jsonText = Files.readString(mcpJsonFile, StandardCharsets.UTF_8);
        assertTrue(jsonText.contains("bovini_demo_tool"));
        assertTrue(jsonText.contains("echo first_call"));
        assertTrue(jsonText.contains("echo second_call"));
        assertTrue(jsonText.contains("2026-11-27"));

        // 模拟应用关闭并重新启动：构造全新的 Storage / Repository / Gateway 实例
        JsonFileDataStorageService storage2 = new JsonFileDataStorageService(appDataDir.toAbsolutePath().toString());
        JsonConfigRepository configRepo2 = new JsonConfigRepository(storage2);
        McpAuditRepository auditRepo2 = new JsonMcpAuditRepository(storage2);
        McpSecurityGateway restartedGateway = new McpSecurityGateway(
                new DefaultCommandPipeline(Set.of()), configRepo2, auditRepo2, fileLogger);

        List<McpAuditRecord> restored = restartedGateway.getAuditHistory();
        assertEquals(2, restored.size(), "重启后必须完整恢复全部 2 条 MCP 调用记录");
        // 按时间倒序，最新调用在索引 0
        McpAuditRecord secondRecord = restored.get(0);
        McpAuditRecord firstRecord = restored.get(1);
        assertEquals("echo second_call", secondRecord.summary());
        assertEquals("echo first_call", firstRecord.summary());
        assertEquals("2026-11-27", firstRecord.logDate());
        assertNotNull(firstRecord.traceId());
        assertNotNull(secondRecord.traceId());
        assertNotEquals(firstRecord.traceId(), secondRecord.traceId(), "同秒内两次调用必须拥有不同的 traceId");

        // 验证清空操作同步清空 mcp.json，再次重启后仍为空
        restartedGateway.clearAuditHistory();
        assertTrue(restartedGateway.getAuditHistory().isEmpty());

        JsonFileDataStorageService storage3 = new JsonFileDataStorageService(appDataDir.toAbsolutePath().toString());
        McpSecurityGateway afterClearGateway = new McpSecurityGateway(
                new DefaultCommandPipeline(Set.of()), new JsonConfigRepository(storage3),
                new JsonMcpAuditRepository(storage3), fileLogger);
        assertTrue(afterClearGateway.getAuditHistory().isEmpty(), "清空后重启不应再出现已清空记录");
    }

    @Test
    @DisplayName("验证双击审计记录卡片可精准打开当天日志文件并在编辑器中定位高亮到具体日志行")
    void testDoubleClickAuditRecordJumpsToExactLogLocation() throws Exception {
        Path appDataDir = tempDir.resolve("ui-appdata");
        Path logDir = tempDir.resolve("ui-logs/mcp");
        Clock fixedClock = Clock.fixed(Instant.parse("2026-11-27T08:52:04Z"), ZoneId.of("Asia/Shanghai"));
        McpOperationFileLogger customLogger = new McpOperationFileLogger(logDir, fixedClock);

        Injector injector = Guice.createInjector(
                Modules.override(new AppModule()).with(binder -> {
                    binder.bindConstant().annotatedWith(Names.named("app.data.dir")).to(appDataDir.toString());
                    binder.bind(McpOperationFileLogger.class).toInstance(customLogger);
                })
        );
        AppContext.setInjectorForTesting(injector);

        McpSecurityGateway gateway = AppContext.getService(McpSecurityGateway.class);
        McpToolHandler demoTool = new McpToolHandler() {
            @Override
            public McpToolSchema getSchema() {
                return new McpToolSchema("bovini_ssh_exec", "SSH exec", new JsonObject());
            }

            @Override
            public McpToolCallResult execute(JsonObject arguments, McpExecutionContext context) {
                String cmd = arguments.get("command").getAsString();
                gateway.recordAudit("bovini_ssh_exec", "个人Demo", cmd, "ALLOWED", 20L);
                return McpToolCallResult.success("OK: " + cmd);
            }
        };
        McpCapabilityRegistry registry = new McpCapabilityRegistry(Set.of(demoTool), Set.of(), Set.of());
        McpJsonRpcDispatcher dispatcher = new McpJsonRpcDispatcher(registry, customLogger);

        dispatcher.handleRawJson(
                "{\"jsonrpc\":\"2.0\",\"id\":101,\"method\":\"tools/call\",\"params\":{\"name\":\"bovini_ssh_exec\",\"arguments\":{\"command\":\"ls -la /etc/nginx\"}}}",
                "http-client");
        dispatcher.handleRawJson(
                "{\"jsonrpc\":\"2.0\",\"id\":102,\"method\":\"tools/call\",\"params\":{\"name\":\"bovini_ssh_exec\",\"arguments\":{\"command\":\"systemctl status nginx\"}}}",
                "http-client");

        Path dailyLog = customLogger.resolveDailyLogFile(LocalDate.of(2026, 11, 27));
        assertTrue(Files.isRegularFile(dailyLog), "当天 MCP 日志文件必须存在");
        String logContent = Files.readString(dailyLog, StandardCharsets.UTF_8);

        List<McpAuditRecord> history = gateway.getAuditHistory();
        assertEquals(2, history.size());
        McpAuditRecord secondRecord = history.get(0); // systemctl status nginx
        McpAuditRecord firstRecord = history.get(1);  // ls -la /etc/nginx

        // 1. 验证精确行号定位可区分同秒同工具的两次不同调用
        McpOperationFileLogger.LogEntryLocation loc1 = McpOperationFileLogger.locateAuditEntry(logContent, firstRecord);
        McpOperationFileLogger.LogEntryLocation loc2 = McpOperationFileLogger.locateAuditEntry(logContent, secondRecord);
        assertNotNull(loc1);
        assertNotNull(loc2);
        assertTrue(loc2.oneBasedLine() > loc1.oneBasedLine(), "第二次调用的日志行号应位于第一次调用之后");

        // 2. 验证旧格式无 traceId 记录的降级定位能力
        McpAuditRecord legacyRecord = new McpAuditRecord(
                "16:52:04", "bovini_ssh_exec", "个人Demo", "ls -la /etc/nginx", "ALLOWED", 20L,
                "2026-11-27", dailyLog.toAbsolutePath().toString(), null);
        McpOperationFileLogger.LogEntryLocation legacyLoc = McpOperationFileLogger.locateAuditEntry(logContent, legacyRecord);
        assertNotNull(legacyLoc, "无 traceId 的旧记录也必须能降级定位到目标日志行");
        assertTrue(legacyLoc.oneBasedLine() >= 1);

        // 3. 验证 McpMonitorPanel 双击卡片 -> 投递 OpenLocalFileEvent -> SftpFileEditorPanel 精准定位并高亮
        McpMonitorPanel panel = new McpMonitorPanel();
        assertEquals(2, panel.getRecords().size(), "McpMonitorPanel 初始化应从持久化仓储加载全部记录");

        AtomicReference<OpenLocalFileEvent> capturedEvent = new AtomicReference<>();
        EventBusManager.subscribeWeak(this, OpenLocalFileEvent.class, capturedEvent::set);

        // 模拟直接双击第一张卡片（对应 secondRecord）的子组件或调用 openAuditLogForRecord
        Component cardChild = findFirstClickableCardChild(panel);
        assertNotNull(cardChild, "应渲染出可点击的审计记录卡片");
        MouseEvent doubleClick = new MouseEvent(
                cardChild, MouseEvent.MOUSE_CLICKED, System.currentTimeMillis(),
                0, 10, 10, 2, false, MouseEvent.BUTTON1);
        javax.swing.SwingUtilities.invokeAndWait(() -> {
            for (var listener : cardChild.getMouseListeners()) {
                listener.mouseClicked(doubleClick);
            }
        });
        javax.swing.SwingUtilities.invokeAndWait(() -> {
        });

        OpenLocalFileEvent event = capturedEvent.get();
        assertNotNull(event, "双击审计记录卡片必须投递 OpenLocalFileEvent");
        assertEquals(dailyLog.toFile().getAbsolutePath(), event.getLocalFile().getAbsolutePath());
        assertEquals(loc2.oneBasedLine(), event.getTargetLine());
        assertEquals("traceId=" + secondRecord.traceId(), event.getSearchMarker());

        // 4. 在内置 SftpFileEditorPanel 中打开该日志文件并定位，验证选中文本与光标行号精准命中
        SftpFileEditorPanel editor = new SftpFileEditorPanel(event.getLocalFile(), null);
        boolean navigated = editor.navigateToPosition(event.getTargetLine(), event.getSearchMarker());
        assertTrue(navigated, "编辑器必须成功定位到目标日志行");
        String selectedLine = editor.getTextArea().getSelectedText();
        assertNotNull(selectedLine, "目标日志行应被选中高亮");
        assertTrue(selectedLine.contains("traceId=" + secondRecord.traceId()),
                "选中高亮行必须精确包含目标记录的 traceId");
        int actualLine = editor.getTextArea().getLineOfOffset(editor.getTextArea().getSelectionStart()) + 1;
        assertEquals(loc2.oneBasedLine(), actualLine, "编辑器光标行号必须与日志定位行号完全一致");
        editor.dispose();
    }

    private Component findFirstClickableCardChild(Container root) {
        for (Component c : root.getComponents()) {
            if (c instanceof javax.swing.JTextArea && c.getMouseListeners().length > 0) {
                return c;
            }
            if (c instanceof Container sub) {
                Component found = findFirstClickableCardChild(sub);
                if (found != null) {
                    return found;
                }
            }
        }
        return null;
    }
}
