package com.jgl.bovinishell.mcp.tools;

import com.google.gson.JsonArray;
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
import com.jgl.bovinishell.mcp.security.McpSecurityGateway;
import com.jgl.bovinishell.playbook.Playbook;
import com.jgl.bovinishell.playbook.PlaybookRepository;
import com.jgl.bovinishell.playbook.PlaybookStep;

import java.util.List;
import java.util.Map;

/**
 * MCP 只读工具：列出 BoviniShell 本地已保存的运维自动化剧本 ({@code bovini_playbook_list})。
 */
@Singleton
public class PlaybookListTool implements McpToolHandler {
    public static final String TOOL_NAME = "bovini_playbook_list";

    private final PlaybookRepository playbookRepository;
    private final McpSecurityGateway securityGateway;

    @Inject
    public PlaybookListTool(PlaybookRepository playbookRepository, McpSecurityGateway securityGateway) {
        this.playbookRepository = playbookRepository;
        this.securityGateway = securityGateway;
    }

    @Override
    public McpToolKind getToolKind() {
        return McpToolKind.READ;
    }

    @Override
    public boolean isEnabled() {
        return securityGateway == null || securityGateway.getCurrentMcpConfig().isBatchAndPlaybookToolEnabled();
    }

    @Override
    public McpToolSchema getSchema() {
        return new McpToolSchema(
                TOOL_NAME,
                "List saved SRE automation Playbooks in BoviniShell including their variables, failure policy, and ordered steps.",
                SchemaBuilder.object()
                        .addString("keyword", "Optional case-insensitive filter on playbook name or description", false)
                        .build()
        );
    }

    @Override
    public McpToolCallResult execute(JsonObject arguments, McpExecutionContext context) {
        long start = System.currentTimeMillis();
        String keyword = arguments.has("keyword") && !arguments.get("keyword").isJsonNull()
                ? arguments.get("keyword").getAsString().trim().toLowerCase()
                : "";

        JsonArray playbooksArr = new JsonArray();
        List<Playbook> all = playbookRepository != null ? playbookRepository.getAll() : List.of();
        if (all != null) {
            for (Playbook pb : all) {
                if (pb == null) {
                    continue;
                }
                if (!keyword.isEmpty()
                        && !pb.getName().toLowerCase().contains(keyword)
                        && !pb.getDescription().toLowerCase().contains(keyword)) {
                    continue;
                }
                JsonObject pbObj = new JsonObject();
                pbObj.addProperty("id", pb.getId());
                pbObj.addProperty("name", pb.getName());
                pbObj.addProperty("description", pb.getDescription());
                pbObj.addProperty("failurePolicy", pb.getFailurePolicy());

                JsonObject varsObj = new JsonObject();
                for (Map.Entry<String, String> entry : pb.getVariables().entrySet()) {
                    varsObj.addProperty(entry.getKey(), entry.getValue() != null ? entry.getValue() : "");
                }
                pbObj.add("variables", varsObj);

                JsonArray stepsArr = new JsonArray();
                for (PlaybookStep step : pb.getSteps()) {
                    JsonObject sObj = new JsonObject();
                    sObj.addProperty("name", step.getName());
                    sObj.addProperty("command", step.getCommand());
                    if (!step.getExpectedRegex().isBlank()) {
                        sObj.addProperty("expectedRegex", step.getExpectedRegex());
                    }
                    sObj.addProperty("timeoutSeconds", step.getTimeoutSeconds());
                    sObj.addProperty("ignoreFailure", step.isIgnoreFailure());
                    stepsArr.add(sObj);
                }
                pbObj.add("steps", stepsArr);
                playbooksArr.add(pbObj);
            }
        }

        JsonObject root = new JsonObject();
        root.addProperty("count", playbooksArr.size());
        root.add("playbooks", playbooksArr);
        long elapsed = System.currentTimeMillis() - start;
        if (securityGateway != null) {
            securityGateway.recordAudit(TOOL_NAME, "Playbooks", "Listed " + playbooksArr.size() + " playbooks", "ALLOWED", elapsed);
        }
        return McpToolCallResult.success(JsonRpcMessage.gson().toJson(root), root);
    }
}
