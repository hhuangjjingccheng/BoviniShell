package com.jgl.bovinishell.mcp.tools;

import com.google.gson.JsonObject;
import com.google.inject.Inject;
import com.google.inject.Singleton;
import com.jgl.bovinishell.mcp.core.McpExecutionContext;
import com.jgl.bovinishell.mcp.core.McpToolHandler;
import com.jgl.bovinishell.mcp.core.McpToolKind;
import com.jgl.bovinishell.mcp.protocol.McpToolSchema;
import com.jgl.bovinishell.mcp.protocol.McpToolSchema.McpToolCallResult;
import com.jgl.bovinishell.mcp.protocol.McpToolSchema.SchemaBuilder;
import com.jgl.bovinishell.mcp.security.McpSecurityGateway;
import com.jgl.bovinishell.mcp.store.McpOutputStore;
import com.jgl.bovinishell.mcp.store.McpOutputStore.ReadPageResult;

/**
 * MCP 只读工具：分页读取、查看尾部行或正则检索被截断保留的长输出 ({@code bovini_output_read})。
 */
@Singleton
public class OutputReadTool implements McpToolHandler {
    public static final String TOOL_NAME = "bovini_output_read";

    private final McpOutputStore outputStore;
    private final McpSecurityGateway securityGateway;

    @Inject
    public OutputReadTool(McpOutputStore outputStore, McpSecurityGateway securityGateway) {
        this.outputStore = outputStore;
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
                "Paginate, inspect tail lines, or regex-filter full redacted output retained in McpOutputStore when a previous tool output was truncated.",
                SchemaBuilder.object()
                        .addString("outputId", "The outputId returned in a previous truncated tool response", true)
                        .addInteger("offset", "Character offset to start reading from (default: 0)", false)
                        .addInteger("limit", "Maximum characters to return (1-65536, default: 8192)", false)
                        .addInteger("tailLines", "Optional: return only the last N lines of the retained output (1-2000)", false)
                        .addString("grep", "Optional: regex pattern to filter matching lines with line numbers server-side", false)
                        .build()
        );
    }

    @Override
    public McpToolCallResult execute(JsonObject arguments, McpExecutionContext context) {
        long start = System.currentTimeMillis();
        String outputId = arguments.has("outputId") && !arguments.get("outputId").isJsonNull()
                ? arguments.get("outputId").getAsString().trim()
                : "";
        int offset = arguments.has("offset") && !arguments.get("offset").isJsonNull()
                ? arguments.get("offset").getAsInt()
                : 0;
        int limit = arguments.has("limit") && !arguments.get("limit").isJsonNull()
                ? arguments.get("limit").getAsInt()
                : McpOutputStore.DEFAULT_READ_LIMIT;
        Integer tailLines = arguments.has("tailLines") && !arguments.get("tailLines").isJsonNull()
                ? arguments.get("tailLines").getAsInt()
                : null;
        String grep = arguments.has("grep") && !arguments.get("grep").isJsonNull()
                ? arguments.get("grep").getAsString()
                : null;

        String ownerSession = context != null ? context.getSessionId() : null;
        ReadPageResult page = outputStore.read(ownerSession, outputId, offset, limit, tailLines, grep);
        long elapsed = System.currentTimeMillis() - start;

        if (!page.found()) {
            if (securityGateway != null) {
                securityGateway.recordAudit(TOOL_NAME, "OutputStore", "READ " + outputId + " (" + page.errorMessage() + ")", "ERROR", elapsed);
            }
            return McpToolCallResult.error(page.errorMessage());
        }

        JsonObject structured = new JsonObject();
        structured.addProperty("outputId", page.outputId());
        structured.addProperty("sourceTool", page.sourceTool());
        structured.addProperty("targetSession", page.targetSession());
        structured.addProperty("offset", page.offset());
        structured.addProperty("returnedChars", page.returnedChars());
        structured.addProperty("totalChars", page.totalChars());
        structured.addProperty("hasMore", page.hasMore());
        if (page.matchedLines() > 0) {
            structured.addProperty("matchedLines", page.matchedLines());
        }
        structured.addProperty("content", page.content());

        if (securityGateway != null) {
            securityGateway.recordAudit(TOOL_NAME, page.targetSession(),
                    "READ " + outputId + " [" + page.offset() + "+" + page.returnedChars() + "/" + page.totalChars() + "]",
                    "ALLOWED", elapsed);
        }

        StringBuilder text = new StringBuilder();
        text.append(page.content());
        if (page.hasMore()) {
            text.append("\n...[Showing chars ").append(page.offset())
                    .append("..").append(page.offset() + page.returnedChars())
                    .append(" of ").append(page.totalChars())
                    .append("; next offset=").append(page.offset() + page.returnedChars()).append("]...");
        }
        return McpToolCallResult.success(text.toString(), structured);
    }
}
