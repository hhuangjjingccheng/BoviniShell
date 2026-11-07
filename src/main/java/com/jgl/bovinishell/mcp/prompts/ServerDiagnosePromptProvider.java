package com.jgl.bovinishell.mcp.prompts;

import com.google.gson.JsonObject;
import com.google.inject.Inject;
import com.google.inject.Singleton;
import com.jgl.bovinishell.mcp.core.McpExecutionContext;
import com.jgl.bovinishell.mcp.core.McpPromptProvider;
import com.jgl.bovinishell.mcp.core.McpSessionBridge;
import com.jgl.bovinishell.mcp.protocol.McpPromptSchema;
import com.jgl.bovinishell.mcp.protocol.McpPromptSchema.PromptArgument;
import com.jgl.bovinishell.model.TerminalTab;

import java.util.List;

/**
 * MCP 预设提示词模板：针对当前活动服务器执行健康巡检与性能瓶颈诊断 (`diagnose_active_server`)。
 */
@Singleton
public class ServerDiagnosePromptProvider implements McpPromptProvider {
    private static final String PROMPT_NAME = "diagnose_active_server";

    private final McpSessionBridge sessionBridge;

    /**
     * 构造服务器诊断提示词提供者。
     *
     * @param sessionBridge 会话桥接器
     */
    @Inject
    public ServerDiagnosePromptProvider(McpSessionBridge sessionBridge) {
        this.sessionBridge = sessionBridge;
    }

    @Override
    public McpPromptSchema getSchema() {
        return new McpPromptSchema(
                PROMPT_NAME,
                "Generate a comprehensive SRE diagnostic prompt for the active server session in BoviniShell.",
                List.of(
                        new PromptArgument("tabId", "Optional target terminal tabId or session name", false),
                        new PromptArgument("symptom", "Optional description of the observed issue or symptom", false)
                )
        );
    }

    @Override
    public JsonObject buildPromptResult(JsonObject arguments, McpExecutionContext context) {
        String tabId = arguments.has("tabId") && !arguments.get("tabId").isJsonNull()
                ? arguments.get("tabId").getAsString()
                : null;
        String symptom = arguments.has("symptom") && !arguments.get("symptom").isJsonNull()
                ? arguments.get("symptom").getAsString()
                : "General system health check";

        TerminalTab tab = sessionBridge.resolveTab(tabId);
        String targetDesc = tab != null ? tab.getTitle() + " (tabId=" + tab.getId() + ")" : "currently active session";

        String promptText = "Please act as a Senior SRE and diagnose the server session [" + targetDesc + "] in BoviniShell.\n"
                + "Reported Symptom / Focus: " + symptom + "\n\n"
                + "Step 1: Call `bovini_get_metrics` to inspect CPU, Memory, Swap, Load Average, and Disk usage.\n"
                + "Step 2: Call `bovini_terminal_read` to check recent terminal output or errors.\n"
                + "Step 3: Use read-only commands via `bovini_ssh_exec` (such as `ps aux --sort=-%mem | head -n 10`, `dmesg -T | tail -n 20`) if deeper inspection is needed.\n"
                + "Step 4: Summarize root causes and provide actionable remediation commands.";

        return McpPromptSchema.createPromptResult("SRE Server Health Diagnostic Prompt", promptText);
    }
}
