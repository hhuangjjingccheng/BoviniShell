package com.jgl.bovinishell.mcp.tools;

import com.google.gson.JsonObject;
import com.google.inject.Inject;
import com.google.inject.Singleton;
import com.jgl.bovinishell.mcp.core.McpExecutionContext;
import com.jgl.bovinishell.mcp.core.McpToolHandler;
import com.jgl.bovinishell.mcp.core.McpToolKind;
import com.jgl.bovinishell.mcp.protocol.JsonRpcMessage;
import com.jgl.bovinishell.mcp.protocol.McpToolSchema;
import com.jgl.bovinishell.mcp.protocol.McpToolSchema.McpToolCallResult;
import com.jgl.bovinishell.mcp.protocol.McpToolSchema.SchemaBuilder;
import com.jgl.bovinishell.mcp.security.McpApprovalDecision;
import com.jgl.bovinishell.mcp.security.McpSecretRedactor;
import com.jgl.bovinishell.mcp.security.McpSecurityGateway;
import com.jgl.bovinishell.mcp.security.McpSecurityGateway.GatewayCheckResult;
import com.jgl.bovinishell.rag.index.HybridRagQueryEngine;
import com.jgl.bovinishell.ui.dialog.McpApprovalDialog;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.io.File;

/**
 * MCP 工具：将排障经验与标准修复 SOP 沉淀保存至本地私有运维 Runbook 知识库 (`bovini_rag_save_runbook`)。
 * <p>
 * 严格受四档 {@link McpSecurityGateway} 审批策略保护（支持 Unified Diff 可视化审批与自动凭据脱敏）。
 */
@Singleton
public class RagSaveRunbookTool implements McpToolHandler {
    public static final String TOOL_NAME = "bovini_rag_save_runbook";

    private final HybridRagQueryEngine ragEngine;
    private final McpSecurityGateway securityGateway;

    @Inject
    public RagSaveRunbookTool(HybridRagQueryEngine ragEngine, McpSecurityGateway securityGateway) {
        this.ragEngine = ragEngine;
        this.securityGateway = securityGateway;
    }

    @Override
    public McpToolKind getToolKind() {
        return McpToolKind.LOCAL_WRITE;
    }

    @Override
    public McpToolSchema getSchema() {
        return new McpToolSchema(
                TOOL_NAME,
                "Save or update a structured Markdown troubleshooting Runbook in BoviniShell's local private knowledge base and immediately refresh the hybrid RAG index.",
                SchemaBuilder.object()
                        .addString("title", "Concise Runbook title (e.g. 'Nginx 502 Bad Gateway Upstream Timeout SOP')", true)
                        .addString("content", "Markdown body containing root cause analysis and bash remediation commands", true)
                        .addString("tags", "Optional comma-separated tags (e.g. 'nginx,gateway,prod')", false)
                        .build()
        );
    }

    @Override
    public McpToolCallResult execute(JsonObject arguments, McpExecutionContext context) {
        long start = System.currentTimeMillis();
        String title = arguments != null && arguments.has("title") && !arguments.get("title").isJsonNull()
                ? arguments.get("title").getAsString().strip()
                : "";
        String content = arguments != null && arguments.has("content") && !arguments.get("content").isJsonNull()
                ? arguments.get("content").getAsString().strip()
                : "";
        if (title.isEmpty() || content.isEmpty()) {
            return McpToolCallResult.error("Parameters 'title' and 'content' are required.");
        }

        List<String> tags = new ArrayList<>();
        if (arguments.has("tags") && !arguments.get("tags").isJsonNull()) {
            for (String t : arguments.get("tags").getAsString().split("[,，\\s]+")) {
                if (!t.isBlank()) {
                    tags.add(t.strip());
                }
            }
        }

        String redactedPreview = McpSecretRedactor.redact(content);
        Path targetDir = ragEngine.getRunbooksDir();
        String targetPathHint = targetDir.resolve(title + ".md").toString();
        String existingContent = null;
        try {
            for (File f : ragEngine.listRunbookFiles()) {
                if (f.getName().equalsIgnoreCase(title + ".md")) {
                    existingContent = Files.readString(f.toPath(), StandardCharsets.UTF_8);
                    targetPathHint = f.getAbsolutePath();
                    break;
                }
            }
        } catch (Exception ignored) {
            // 新建文档无既有内容
        }

        String diffPreview = McpApprovalDialog.buildUnifiedDiff(existingContent, redactedPreview, 80);
        GatewayCheckResult check = securityGateway.evaluateMutatingFileAction(
                TOOL_NAME, "SAVE RUNBOOK: " + title, targetPathHint, diffPreview, null);
        if (check.decision() != McpApprovalDecision.ALLOW) {
            return McpToolCallResult.error(check.rejectReason());
        }

        try {
            Path saved = ragEngine.saveRunbook(title, redactedPreview, tags);
            JsonObject res = new JsonObject();
            res.addProperty("savedPath", saved.toAbsolutePath().toString());
            res.addProperty("totalIndexedChunks", ragEngine.getIndexedChunkCount());
            long elapsed = System.currentTimeMillis() - start;
            securityGateway.recordAudit(TOOL_NAME, "local-rag", "SAVE RUNBOOK: " + title, "ALLOWED", elapsed);
            return McpToolCallResult.success(JsonRpcMessage.gson().toJson(res));
        } catch (Exception ex) {
            long elapsed = System.currentTimeMillis() - start;
            securityGateway.recordAudit(TOOL_NAME, "local-rag", "SAVE RUNBOOK: " + title, "ERROR", elapsed);
            return McpToolCallResult.error("Failed to save runbook: " + ex.getMessage());
        }
    }
}
