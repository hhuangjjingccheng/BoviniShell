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
 * MCP 预设提示词模板：自动提取当前终端屏幕最近报错输出并请求根因分析与修复建议 (`explain_terminal_error`)。
 */
@Singleton
public class TerminalErrorExplainPromptProvider implements McpPromptProvider {
    private static final String PROMPT_NAME = "explain_terminal_error";

    private final McpSessionBridge sessionBridge;

    /**
     * 构造终端报错分析提示词提供者。
     *
     * @param sessionBridge 会话桥接器
     */
    @Inject
    public TerminalErrorExplainPromptProvider(McpSessionBridge sessionBridge) {
        this.sessionBridge = sessionBridge;
    }

    @Override
    public McpPromptSchema getSchema() {
        return new McpPromptSchema(
                PROMPT_NAME,
                "Extract the last 60 lines from the active BoviniShell terminal screen and ask AI to explain the error and suggest fixes.",
                List.of(
                        new PromptArgument("tabId", "Optional target terminal tabId or session name", false)
                )
        );
    }

    @Override
    public JsonObject buildPromptResult(JsonObject arguments, McpExecutionContext context) {
        String tabId = arguments.has("tabId") && !arguments.get("tabId").isJsonNull()
                ? arguments.get("tabId").getAsString()
                : null;
        TerminalTab tab = sessionBridge.resolveTab(tabId);
        String screenSnippet = tab != null ? sessionBridge.readTerminalScreenLines(tab, 60) : "(No active terminal tab)";
        String sessionTitle = tab != null ? tab.getTitle() : "Unknown";

        String promptText = "Below is the recent terminal output from BoviniShell session [" + sessionTitle + "]:\n\n"
                + "```text\n"
                + screenSnippet + "\n"
                + "```\n\n"
                + "Please analyze the error or command failure shown above, explain the root cause concisely, and provide the exact fix command.";

        return McpPromptSchema.createPromptResult("Terminal Error Root Cause Analysis", promptText);
    }
}
