package com.jgl.bovinishell.mcp.tools;

import com.google.gson.JsonArray;
import com.google.gson.JsonObject;
import com.google.inject.Inject;
import com.google.inject.Singleton;
import com.jgl.bovinishell.config.AppConstants;
import com.jgl.bovinishell.mcp.core.McpExecutionContext;
import com.jgl.bovinishell.mcp.core.McpToolHandler;
import com.jgl.bovinishell.mcp.core.McpToolKind;
import com.jgl.bovinishell.mcp.protocol.JsonRpcMessage;
import com.jgl.bovinishell.mcp.protocol.McpToolSchema;
import com.jgl.bovinishell.mcp.protocol.McpToolSchema.McpToolCallResult;
import com.jgl.bovinishell.mcp.protocol.McpToolSchema.SchemaBuilder;
import com.jgl.bovinishell.mcp.security.McpSecurityGateway;
import com.jgl.bovinishell.rag.index.HybridRagQueryEngine;
import com.jgl.bovinishell.rag.model.KnowledgeChunk;
import com.jgl.bovinishell.rag.model.RagSearchHit;
import com.jgl.bovinishell.rag.model.RagSourceType;

import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;

/**
 * MCP 工具：基于本地堆外混合向量索引与 BM25F 检索私有运维 Runbook 与历史排障日志 (`bovini_rag_search`)。
 */
@Singleton
public class RagSearchTool implements McpToolHandler {
    public static final String TOOL_NAME = "bovini_rag_search";

    private final HybridRagQueryEngine ragEngine;
    private final McpSecurityGateway securityGateway;

    @Inject
    public RagSearchTool(HybridRagQueryEngine ragEngine, McpSecurityGateway securityGateway) {
        this.ragEngine = ragEngine;
        this.securityGateway = securityGateway;
    }

    @Override
    public McpToolKind getToolKind() {
        return McpToolKind.READ;
    }

    @Override
    public McpToolSchema getSchema() {
        return new McpToolSchema(
                TOOL_NAME,
                "Search private SRE Runbooks, automation Playbooks, historical troubleshooting cases, and saved scripts using BoviniShell's local hybrid (BM25 + off-heap vector) RAG engine.",
                SchemaBuilder.object()
                        .addString("query", "Natural language troubleshooting question or exact terminal error snippet", true)
                        .addString("tags", "Optional comma-separated host or service tags for context boosting (e.g. 'redis,prod')", false)
                        .addInteger("topK", "Maximum number of knowledge chunks to return (1-15, default 5)", false)
                        .build()
        );
    }

    @Override
    public McpToolCallResult execute(JsonObject arguments, McpExecutionContext context) {
        long start = System.currentTimeMillis();
        String query = arguments != null && arguments.has("query") && !arguments.get("query").isJsonNull()
                ? arguments.get("query").getAsString().strip()
                : "";
        if (query.isEmpty()) {
            return McpToolCallResult.error("Parameter 'query' is required.");
        }
        int topK = arguments.has("topK") && arguments.get("topK").isJsonPrimitive()
                ? Math.clamp(arguments.get("topK").getAsInt(), 1, 15)
                : AppConstants.DEFAULT_RAG_TOP_K;

        Set<String> tags = new LinkedHashSet<>();
        if (arguments.has("tags") && !arguments.get("tags").isJsonNull()) {
            for (String part : arguments.get("tags").getAsString().split("[,，\\s]+")) {
                if (!part.isBlank()) {
                    tags.add(part.strip().toLowerCase(Locale.ROOT));
                }
            }
        }

        List<RagSearchHit> hits = ragEngine.search(query, tags, topK);
        JsonObject root = new JsonObject();
        root.addProperty("query", query);
        root.addProperty("totalIndexedChunks", ragEngine.getIndexedChunkCount());
        root.addProperty("hitCount", hits.size());

        JsonArray items = new JsonArray();
        for (RagSearchHit hit : hits) {
            KnowledgeChunk c = hit.chunk();
            JsonObject obj = new JsonObject();
            obj.addProperty("title", c.title());
            obj.addProperty("headingPath", c.headingPath());
            obj.addProperty("sourceType", c.sourceType().name());
            obj.addProperty("sourcePath", c.sourcePath());
            if (c.sourceType() == RagSourceType.PLAYBOOK && !c.sourcePath().isBlank()) {
                obj.addProperty("playbookId", c.sourcePath());
            }
            obj.addProperty("startLine", c.startLine());
            obj.addProperty("endLine", c.endLine());
            obj.addProperty("score", Math.round(hit.finalScore() * 10000.0) / 10000.0);
            obj.addProperty("suggestedCommand", c.suggestedCommand());
            obj.addProperty("content", securityGateway.truncateOutput(c.content()));
            items.add(obj);
        }
        root.add("hits", items);

        long elapsed = System.currentTimeMillis() - start;
        securityGateway.recordAudit(TOOL_NAME, "local-rag", "SEARCH: " + query, "ALLOWED", elapsed);
        return McpToolCallResult.success(JsonRpcMessage.gson().toJson(root));
    }
}
