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

import javax.swing.SwingUtilities;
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

@DisplayName("MCP 单次提问多步聚合、mcp.json 持久化恢复与双击跳转全部执行日志测试")
class McpAuditPersistenceAndJumpTest {

    @TempDir
    Path tempDir;

    @AfterEach
    void tearDown() {
        AppContext.shutdown();
    }

    private static Clock mutableClock(AtomicReference<Instant> ref, ZoneId zone) {
        return new Clock() {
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
                return ref.get();
            }
        };
    }

    @Test
    @DisplayName("验证单次提问连续多步 MCP 调用聚合为 1 条 mcp.json 记录，超时或封存后开启新记录，重启后完整恢复")
    void testTurnAggregationAndPersistenceAcrossRestarts() throws Exception {
        Path appDataDir = tempDir.resolve("appdata");
        Path logDir = tempDir.resolve("logs/mcp");
        ZoneId zone = ZoneId.of("Asia/Shanghai");
        AtomicReference<Instant> nowRef = new AtomicReference<>(Instant.parse("2026-11-27T12:08:28Z")); // 20:08:28 +08
        Clock clock = mutableClock(nowRef, zone);

        JsonFileDataStorageService storage1 = new JsonFileDataStorageService(appDataDir.toAbsolutePath().toString());
        JsonConfigRepository configRepo1 = new JsonConfigRepository(storage1);
        McpAuditRepository auditRepo1 = new JsonMcpAuditRepository(storage1);
        McpOperationFileLogger fileLogger = new McpOperationFileLogger(logDir, clock);
        McpSecurityGateway gateway1 = new McpSecurityGateway(
                new DefaultCommandPipeline(Set.of()), configRepo1, auditRepo1, fileLogger);

        McpToolHandler listTool = new McpToolHandler() {
            @Override
            public McpToolSchema getSchema() {
                return new McpToolSchema("bovini_list_sessions", "List sessions", new JsonObject());
            }

            @Override
            public McpToolCallResult execute(JsonObject arguments, McpExecutionContext context) {
                gateway1.recordAudit("bovini_list_sessions", "Workspace", "List open tabs", "ALLOWED", 5L);
                return McpToolCallResult.success("tabs=[个人Demo]");
            }
        };
        McpToolHandler execTool = new McpToolHandler() {
            @Override
            public McpToolSchema getSchema() {
                return new McpToolSchema("bovini_ssh_exec", "SSH exec", new JsonObject());
            }

            @Override
            public McpToolCallResult execute(JsonObject arguments, McpExecutionContext context) {
                String cmd = arguments.get("command").getAsString();
                boolean fail = arguments.has("fail") && arguments.get("fail").getAsBoolean();
                gateway1.recordAudit("bovini_ssh_exec", "个人Demo", cmd, fail ? "ERROR" : "ALLOWED", fail ? 77L : 86L);
                return fail ? McpToolCallResult.error("syntax error") : McpToolCallResult.success("executed: " + cmd);
            }
        };

        McpCapabilityRegistry registry = new McpCapabilityRegistry(Set.of(listTool, execTool), Set.of(), Set.of());
        McpJsonRpcDispatcher dispatcher = new McpJsonRpcDispatcher(registry, fileLogger);

        // === 问题 1：模拟 Codex 连续 3 步工具调用（间隔 15s、40s，均在 120s 窗口内） ===
        dispatcher.handleRawJson(
                "{\"jsonrpc\":\"2.0\",\"id\":1,\"method\":\"tools/call\",\"params\":{\"name\":\"bovini_list_sessions\",\"arguments\":{}}}",
                "http-client");

        nowRef.set(nowRef.get().plusSeconds(15));
        dispatcher.handleRawJson(
                "{\"jsonrpc\":\"2.0\",\"id\":2,\"method\":\"tools/call\",\"params\":{\"name\":\"bovini_ssh_exec\",\"arguments\":{\"command\":\"nginx -t\",\"fail\":true}}}",
                "http-client");

        nowRef.set(nowRef.get().plusSeconds(40));
        dispatcher.handleRawJson(
                "{\"jsonrpc\":\"2.0\",\"id\":3,\"method\":\"tools/call\",\"params\":{\"name\":\"bovini_ssh_exec\",\"arguments\":{\"command\":\"nginx -s reload\"}}}",
                "http-client");

        assertEquals(1, gateway1.getAuditHistory().size(), "同一提问内的 3 次工具调用必须聚合为 1 条记录");
        McpAuditRecord q1 = gateway1.getAuditHistory().get(0);
        assertEquals(3, q1.stepCount(), "聚合记录应完整保存 3 个子步骤");
        assertEquals("个人Demo", q1.sessionTarget(), "聚合目标应优先保留真实主机名而非 Workspace");
        assertEquals("ALLOWED", q1.status(), "前序异常后最终步骤恢复成功，聚合状态应为 ALLOWED");
        assertEquals(5L + 77L + 86L, q1.durationMs(), "总耗时应为全部子步骤累计耗时");
        assertTrue(q1.summary().contains("含 1 步异常"), "摘要应提示包含异常步骤");
        assertTrue(q1.summary().contains("nginx -s reload"), "摘要应展示最新一步操作");
        assertNotNull(q1.turnId());

        // === 问题 2：3 分钟后（超过 120s 窗口）的新问题，应开启第 2 条独立记录 ===
        nowRef.set(nowRef.get().plusSeconds(180));
        dispatcher.handleRawJson(
                "{\"jsonrpc\":\"2.0\",\"id\":4,\"method\":\"tools/call\",\"params\":{\"name\":\"bovini_ssh_exec\",\"arguments\":{\"command\":\"curl -I https://www.jgongling.top\"}}}",
                "http-client");
        assertEquals(2, gateway1.getAuditHistory().size(), "超过静默窗口后的新提问应生成第 2 条独立记录");

        // === 问题 3：显式封存会话 (DELETE /mcp) 后仅隔 2 秒的新提问，也必须开启第 3 条记录 ===
        gateway1.sealCurrentTurn();
        nowRef.set(nowRef.get().plusSeconds(2));
        dispatcher.handleRawJson(
                "{\"jsonrpc\":\"2.0\",\"id\":5,\"method\":\"tools/call\",\"params\":{\"name\":\"bovini_ssh_exec\",\"arguments\":{\"command\":\"uptime\"}}}",
                "http-client");
        assertEquals(3, gateway1.getAuditHistory().size(), "封存会话后的新提问应立即生成第 3 条记录");

        // 验证 mcp.json 存在且包含 3 条聚合记录
        Path mcpJsonFile = appDataDir.resolve(AppConstants.MCP_AUDIT_FILENAME);
        assertTrue(Files.isRegularFile(mcpJsonFile), "必须生成持久化文件 mcp.json");

        // 模拟关闭并重启应用：新建 Storage / Repository / Gateway 实例
        JsonFileDataStorageService storage2 = new JsonFileDataStorageService(appDataDir.toAbsolutePath().toString());
        McpSecurityGateway restartedGateway = new McpSecurityGateway(
                new DefaultCommandPipeline(Set.of()),
                new JsonConfigRepository(storage2),
                new JsonMcpAuditRepository(storage2),
                fileLogger);

        List<McpAuditRecord> restored = restartedGateway.getAuditHistory();
        assertEquals(3, restored.size(), "重启后应完整恢复 3 条提问级审计记录");
        McpAuditRecord restoredQ1 = restored.get(2);
        assertEquals(3, restoredQ1.stepCount(), "重启恢复后的问题 1 应保留全部 3 个子步骤与 traceId");
        assertEquals(q1.turnId(), restoredQ1.turnId());

        // 验证清空操作同步清空 mcp.json
        restartedGateway.clearAuditHistory();
        assertTrue(restartedGateway.getAuditHistory().isEmpty());
        JsonFileDataStorageService storage3 = new JsonFileDataStorageService(appDataDir.toAbsolutePath().toString());
        McpSecurityGateway afterClear = new McpSecurityGateway(
                new DefaultCommandPipeline(Set.of()),
                new JsonConfigRepository(storage3),
                new JsonMcpAuditRepository(storage3),
                fileLogger);
        assertTrue(afterClear.getAuditHistory().isEmpty(), "清空后重启不应再出现已清空记录");
    }

    @Test
    @DisplayName("验证面板实时原地合并卡片，且双击聚合记录可跳转并高亮本次提问的全部执行日志区间")
    void testMonitorPanelLiveMergeAndDoubleClickJumpsToAllTurnLogs() throws Exception {
        Path appDataDir = tempDir.resolve("ui-appdata");
        Path logDir = tempDir.resolve("ui-logs/mcp");
        ZoneId zone = ZoneId.of("Asia/Shanghai");
        AtomicReference<Instant> nowRef = new AtomicReference<>(Instant.parse("2026-11-27T12:10:00Z"));
        McpOperationFileLogger customLogger = new McpOperationFileLogger(logDir, mutableClock(nowRef, zone));

        Injector injector = Guice.createInjector(
                Modules.override(new AppModule()).with(binder -> {
                    binder.bindConstant().annotatedWith(Names.named("app.data.dir")).to(appDataDir.toString());
                    binder.bind(McpOperationFileLogger.class).toInstance(customLogger);
                })
        );
        AppContext.setInjectorForTesting(injector);

        McpSecurityGateway gateway = AppContext.getService(McpSecurityGateway.class);
        McpMonitorPanel panel = new McpMonitorPanel();
        assertEquals(0, panel.getRecords().size());

        McpToolHandler demoTool = new McpToolHandler() {
            @Override
            public McpToolSchema getSchema() {
                return new McpToolSchema("bovini_ssh_exec", "SSH exec", new JsonObject());
            }

            @Override
            public McpToolCallResult execute(JsonObject arguments, McpExecutionContext context) {
                String cmd = arguments.get("command").getAsString();
                gateway.recordAudit("bovini_ssh_exec", "个人Demo", cmd, "ALLOWED", 20L);
                return McpToolCallResult.success("RESULT_OF_" + cmd);
            }
        };
        McpCapabilityRegistry registry = new McpCapabilityRegistry(Set.of(demoTool), Set.of(), Set.of());
        McpJsonRpcDispatcher dispatcher = new McpJsonRpcDispatcher(registry, customLogger);

        // 问题 A：连续 3 步工具调用
        dispatcher.handleRawJson(
                "{\"jsonrpc\":\"2.0\",\"id\":101,\"method\":\"tools/call\",\"params\":{\"name\":\"bovini_ssh_exec\",\"arguments\":{\"command\":\"step1_check_nginx\"}}}",
                "http-client");
        nowRef.set(nowRef.get().plusSeconds(10));
        dispatcher.handleRawJson(
                "{\"jsonrpc\":\"2.0\",\"id\":102,\"method\":\"tools/call\",\"params\":{\"name\":\"bovini_ssh_exec\",\"arguments\":{\"command\":\"step2_edit_conf\"}}}",
                "http-client");
        nowRef.set(nowRef.get().plusSeconds(20));
        dispatcher.handleRawJson(
                "{\"jsonrpc\":\"2.0\",\"id\":103,\"method\":\"tools/call\",\"params\":{\"name\":\"bovini_ssh_exec\",\"arguments\":{\"command\":\"step3_reload_nginx\"}}}",
                "http-client");

        // 刷新 EDT，确认面板原地聚合为 1 张卡片而非 3 张
        SwingUtilities.invokeAndWait(() -> {});
        assertEquals(1, panel.getRecords().size(), "实时面板中同一提问的 3 次调用必须原地更新为 1 张卡片");
        assertEquals(3, panel.getRecords().get(0).stepCount());

        // 问题 B：3 分钟后独立提问，确保跳转问题 A 时不会混入问题 B 的日志
        nowRef.set(nowRef.get().plusSeconds(180));
        dispatcher.handleRawJson(
                "{\"jsonrpc\":\"2.0\",\"id\":201,\"method\":\"tools/call\",\"params\":{\"name\":\"bovini_ssh_exec\",\"arguments\":{\"command\":\"questionB_unrelated_cmd\"}}}",
                "http-client");
        SwingUtilities.invokeAndWait(() -> {});
        assertEquals(2, panel.getRecords().size(), "新提问后实时面板应展示 2 张卡片（问题 B 在最上，问题 A 在下）");

        McpAuditRecord questionARecord = panel.getRecords().get(1);
        assertEquals(3, questionARecord.stepCount());

        Path dailyLog = customLogger.resolveDailyLogFile(LocalDate.of(2026, 11, 27));
        assertTrue(Files.isRegularFile(dailyLog));
        String logContent = Files.readString(dailyLog, StandardCharsets.UTF_8);

        // 验证双击问题 A 对应的卡片（或通过 openAuditLogForRecord）投递包含完整起止区间的 OpenLocalFileEvent
        AtomicReference<OpenLocalFileEvent> capturedEvent = new AtomicReference<>();
        EventBusManager.subscribeWeak(this, OpenLocalFileEvent.class, capturedEvent::set);

        SwingUtilities.invokeAndWait(() -> assertTrue(panel.openAuditLogForRecord(questionARecord)));
        SwingUtilities.invokeAndWait(() -> {});

        OpenLocalFileEvent event = capturedEvent.get();
        assertNotNull(event, "双击记录必须投递 OpenLocalFileEvent");
        assertEquals(dailyLog.toFile().getAbsolutePath(), event.getLocalFile().getAbsolutePath());
        assertEquals(3, event.getStepCount());
        assertTrue(event.getEndTargetLine() > event.getTargetLine(), "多步聚合记录必须定位到覆盖全部执行日志的行区间");

        // 在内置编辑器中打开并跳转，验证选中高亮覆盖问题 A 的全部 3 步日志且不含问题 B
        SftpFileEditorPanel editor = new SftpFileEditorPanel(event.getLocalFile(), null);
        boolean navigated = editor.navigateToRange(
                event.getTargetLine(),
                event.getEndTargetLine(),
                event.getSearchMarker(),
                event.getEndSearchMarker(),
                event.getStepCount()
        );
        assertTrue(navigated, "编辑器必须成功定位高亮整轮执行日志");
        String selectedText = editor.getTextArea().getSelectedText();
        assertNotNull(selectedText, "本次提问的全部执行日志应被高亮选中");
        assertTrue(selectedText.contains("step1_check_nginx") && selectedText.contains("RESULT_OF_step1_check_nginx"),
                "高亮区间必须包含第 1 步完整输入输出");
        assertTrue(selectedText.contains("step2_edit_conf") && selectedText.contains("RESULT_OF_step2_edit_conf"),
                "高亮区间必须包含第 2 步完整输入输出");
        assertTrue(selectedText.contains("step3_reload_nginx") && selectedText.contains("RESULT_OF_step3_reload_nginx"),
                "高亮区间必须包含第 3 步完整输入输出");
        assertFalse(selectedText.contains("questionB_unrelated_cmd"),
                "高亮区间不得越界包含后续其他问题的执行日志");
        assertEquals(editor.getTextArea().getSelectionStart(), editor.getTextArea().getCaretPosition(),
                "光标应停留在首条执行日志顶部，便于从头阅读全部步骤");

        // 顺带验证鼠标双击 UI 卡片子组件也能触发跳转
        capturedEvent.set(null);
        Component cardChild = findFirstClickableCardChild(panel);
        assertNotNull(cardChild);
        MouseEvent doubleClick = new MouseEvent(
                cardChild, MouseEvent.MOUSE_CLICKED, System.currentTimeMillis(),
                0, 10, 10, 2, false, MouseEvent.BUTTON1);
        SwingUtilities.invokeAndWait(() -> {
            for (var listener : cardChild.getMouseListeners()) {
                listener.mouseClicked(doubleClick);
            }
        });
        SwingUtilities.invokeAndWait(() -> {});
        assertNotNull(capturedEvent.get(), "直接双击卡片文本区域也必须触发日志跳转");

        // 顺带验证无 turnId/traceId 的旧记录兼容降级定位
        McpAuditRecord legacyRecord = new McpAuditRecord(
                "20:10:00", "bovini_ssh_exec", "个人Demo", "step1_check_nginx", "ALLOWED", 20L,
                "2026-11-27", dailyLog.toAbsolutePath().toString(), null);
        McpOperationFileLogger.LogEntryLocation legacyLoc = McpOperationFileLogger.locateAuditEntry(logContent, legacyRecord);
        assertNotNull(legacyLoc);
        assertTrue(legacyLoc.endOneBasedLine() >= legacyLoc.oneBasedLine());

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
