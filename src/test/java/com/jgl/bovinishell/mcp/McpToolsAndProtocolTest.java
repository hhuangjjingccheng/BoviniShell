package com.jgl.bovinishell.mcp;

import com.google.gson.JsonObject;
import com.jgl.bovinishell.config.AppConfig;
import com.jgl.bovinishell.config.McpConfig;
import com.jgl.bovinishell.config.SessionConfig;
import com.jgl.bovinishell.infrastructure.storage.JsonFileDataStorageService;
import com.jgl.bovinishell.mcp.core.McpCapabilityRegistry;
import com.jgl.bovinishell.mcp.core.McpExecutionContext;
import com.jgl.bovinishell.mcp.core.McpPromptProvider;
import com.jgl.bovinishell.mcp.core.McpResourceProvider;
import com.jgl.bovinishell.mcp.core.McpSessionBridge;
import com.jgl.bovinishell.mcp.core.McpToolHandler;
import com.jgl.bovinishell.mcp.prompts.ServerDiagnosePromptProvider;
import com.jgl.bovinishell.mcp.prompts.TerminalErrorExplainPromptProvider;
import com.jgl.bovinishell.mcp.protocol.JsonRpcMessage;
import com.jgl.bovinishell.mcp.protocol.McpPromptSchema;
import com.jgl.bovinishell.mcp.protocol.McpResourceSchema;
import com.jgl.bovinishell.mcp.protocol.McpToolSchema;
import com.jgl.bovinishell.mcp.resources.BoviniWorkspaceResourceProvider;
import com.jgl.bovinishell.mcp.security.McpSecurityGateway;
import com.jgl.bovinishell.mcp.tools.GitDiffTool;
import com.jgl.bovinishell.mcp.tools.GitStatusTool;
import com.jgl.bovinishell.mcp.tools.OpenRemoteEditorTool;
import com.jgl.bovinishell.mcp.tools.RagSaveRunbookTool;
import com.jgl.bovinishell.mcp.tools.RagSearchTool;
import com.jgl.bovinishell.mcp.tools.ServerMetricsTool;
import com.jgl.bovinishell.mcp.tools.SessionConnectTool;
import com.jgl.bovinishell.mcp.tools.SessionListTool;
import com.jgl.bovinishell.mcp.tools.SftpFileTool;
import com.jgl.bovinishell.mcp.tools.SshBackgroundExecTool;
import com.jgl.bovinishell.mcp.tools.TerminalReadScreenTool;
import com.jgl.bovinishell.mcp.tools.TerminalSendCommandTool;
import com.jgl.bovinishell.pipeline.impl.DefaultCommandPipeline;
import com.jgl.bovinishell.rag.index.HybridRagQueryEngine;
import com.jgl.bovinishell.repository.impl.JsonCommandRepository;
import com.jgl.bovinishell.repository.impl.JsonConfigRepository;
import com.jgl.bovinishell.repository.impl.JsonScriptRepository;
import com.jgl.bovinishell.repository.impl.JsonSessionRepository;
import com.jgl.bovinishell.sync.git.GitEnvironmentService;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.util.List;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.*;

@DisplayName("MCP 协议模型、10大工具 Schema 与执行边界、Prompt/Resource 提供者全覆盖测试")
public class McpToolsAndProtocolTest {

    @TempDir
    Path tempDir;

    @Test
    @DisplayName("验证 MCP 10 大工具、2 大 Prompt 与 Workspace Resource 提供者的完整契约与注册")
    void testAllMcpToolsPromptsAndResourcesContract() {
        String base = tempDir.toAbsolutePath().toString();
        JsonFileDataStorageService storage = new JsonFileDataStorageService(base);
        JsonConfigRepository configRepo = new JsonConfigRepository(storage);
        JsonSessionRepository sessionRepo = new JsonSessionRepository(storage, base);
        JsonCommandRepository cmdRepo = new JsonCommandRepository(storage, base);
        JsonScriptRepository scriptRepo = new JsonScriptRepository(cmdRepo);

        SessionConfig s1 = new SessionConfig();
        s1.setId("sess-mcp-1");
        s1.setName("app-node-1");
        s1.setHost("10.1.1.10");
        s1.setPort(22);
        s1.setUsername("ops");
        s1.setPassword("Secret#123");
        sessionRepo.saveAll(List.of(s1));

        McpSessionBridge bridge = new McpSessionBridge();
        McpSecurityGateway gateway = new McpSecurityGateway(new DefaultCommandPipeline(Set.of()), configRepo);
        GitEnvironmentService gitService = new GitEnvironmentService();
        try (HybridRagQueryEngine ragEngine = new HybridRagQueryEngine(tempDir)) {
            List<McpToolHandler> tools = List.of(
                    new SessionListTool(bridge, sessionRepo, gateway),
                    new SessionConnectTool(bridge, sessionRepo, gateway),
                    new TerminalReadScreenTool(bridge, gateway),
                    new TerminalSendCommandTool(bridge, gateway),
                    new SshBackgroundExecTool(bridge, gateway),
                    new SftpFileTool(bridge, gateway),
                    new ServerMetricsTool(bridge, gateway),
                    new OpenRemoteEditorTool(bridge, gateway),
                    new GitStatusTool(gitService, gateway, configRepo),
                    new GitDiffTool(gitService, gateway, configRepo),
                    new RagSearchTool(ragEngine, gateway),
                    new RagSaveRunbookTool(ragEngine, gateway)
            );

            List<McpPromptProvider> prompts = List.of(
                    new ServerDiagnosePromptProvider(bridge),
                    new TerminalErrorExplainPromptProvider(bridge)
            );

            McpResourceProvider resourceProvider = new BoviniWorkspaceResourceProvider(bridge, scriptRepo, cmdRepo, ragEngine);

            McpCapabilityRegistry registry = new McpCapabilityRegistry(
                    Set.copyOf(tools), Set.of(resourceProvider), Set.copyOf(prompts));

            assertEquals(12, registry.listTools().size(), "应注册全部 12 个 MCP 工具");
            assertEquals(2, registry.listPrompts().size(), "应注册全部 2 个 MCP Prompt");
            assertEquals(5, registry.listResources().size(), "应暴露全部 5 项工作区与知识库 Resource");

            for (McpToolSchema schema : registry.listTools()) {
                assertNotNull(schema.name());
                assertFalse(schema.name().isBlank());
                assertNotNull(schema.description());
                assertNotNull(schema.toJson());
            }

            for (McpPromptSchema ps : registry.listPrompts()) {
                assertNotNull(ps.name());
                assertNotNull(ps.toJson());
            }

            for (McpResourceSchema rs : registry.listResources()) {
                assertNotNull(rs.uri());
                assertNotNull(rs.toJson());
            }

            // 执行 SessionListTool 验证返回结果包含测试会话
            McpExecutionContext ctx = new McpExecutionContext("junit-client", new McpConfig());
            assertEquals("junit-client", ctx.getClientId());
            McpToolSchema.McpToolCallResult listRes = tools.get(0).execute(new JsonObject(), ctx);
            assertFalse(listRes.isError());
            assertTrue(listRes.text().contains("app-node-1"));

            // 验证 RagSearchTool 查询返回内置种子知识切片
            JsonObject ragArgs = new JsonObject();
            ragArgs.addProperty("query", "TIME_WAIT 端口耗尽");
            McpToolSchema.McpToolCallResult ragRes = tools.get(10).execute(ragArgs, ctx);
            assertFalse(ragRes.isError());
            assertTrue(ragRes.text().contains("TIME_WAIT"));

            // 验证 TerminalReadScreenTool / SshBackgroundExecTool 在缺少会话参数时优雅返回错误而非抛 NPE
            McpToolSchema.McpToolCallResult readMissing = tools.get(2).execute(new JsonObject(), ctx);
            assertTrue(readMissing.isError());

            // 验证 Prompt 渲染
            assertNotNull(prompts.get(0).buildPromptResult(new JsonObject(), ctx));
            JsonObject errArgs = new JsonObject();
            errArgs.addProperty("error_text", "Permission denied");
            assertNotNull(prompts.get(1).buildPromptResult(errArgs, ctx));

            // 验证 Resource 读取（含新增 bovini://knowledge/runbooks）
            String firstUri = registry.listResources().get(0).uri();
            McpResourceSchema.McpResourceContent content = resourceProvider.readResource(firstUri, ctx);
            assertNotNull(content);
            assertNotNull(content.text());
            McpResourceSchema.McpResourceContent kbContent = resourceProvider.readResource(
                    BoviniWorkspaceResourceProvider.URI_KNOWLEDGE_RUNBOOKS, ctx);
            assertTrue(kbContent.text().contains("sre-linux-tcp-and-fd-runbook.md"));

            // 验证 JsonRpcMessage 协议构建
            assertNotNull(JsonRpcMessage.createError(null, JsonRpcMessage.ERR_INVALID_REQUEST, "bad"));
            assertNotNull(new AppConfig());
        }
    }
}
