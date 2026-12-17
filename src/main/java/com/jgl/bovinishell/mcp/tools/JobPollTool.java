package com.jgl.bovinishell.mcp.tools;

import com.google.gson.JsonObject;
import com.google.inject.Inject;
import com.google.inject.Singleton;
import com.jgl.bovinishell.mcp.core.McpExecutionContext;
import com.jgl.bovinishell.mcp.core.McpToolHandler;
import com.jgl.bovinishell.mcp.core.McpToolKind;
import com.jgl.bovinishell.mcp.job.McpBackgroundJobManager;
import com.jgl.bovinishell.mcp.job.McpBackgroundJobManager.JobPollResult;
import com.jgl.bovinishell.mcp.protocol.McpToolSchema;
import com.jgl.bovinishell.mcp.protocol.McpToolSchema.McpToolCallResult;
import com.jgl.bovinishell.mcp.protocol.McpToolSchema.SchemaBuilder;
import com.jgl.bovinishell.mcp.security.McpSecurityGateway;

/**
 * MCP 只读工具：增量轮询后台异步作业的新输出与运行状态 ({@code bovini_job_poll})。
 */
@Singleton
public class JobPollTool implements McpToolHandler {
    public static final String TOOL_NAME = "bovini_job_poll";

    private final McpBackgroundJobManager jobManager;
    private final McpSecurityGateway securityGateway;

    @Inject
    public JobPollTool(McpBackgroundJobManager jobManager, McpSecurityGateway securityGateway) {
        this.jobManager = jobManager;
        this.securityGateway = securityGateway;
    }

    @Override
    public McpToolKind getToolKind() {
        return McpToolKind.READ;
    }

    @Override
    public boolean isEnabled() {
        return securityGateway == null || securityGateway.getCurrentMcpConfig().isBackgroundJobsToolEnabled();
    }

    @Override
    public McpToolSchema getSchema() {
        return new McpToolSchema(
                TOOL_NAME,
                "Poll incremental redacted output and execution status of a background job started via bovini_job_start.",
                SchemaBuilder.object()
                        .addString("jobId", "The jobId returned by bovini_job_start", true)
                        .addInteger("waitSeconds", "Optional short long-poll wait in seconds if no new output yet (0-15, default: 2)", false)
                        .addInteger("maxChars", "Maximum new output characters to return in this poll (256-65536, default: 16384)", false)
                        .build()
        );
    }

    @Override
    public McpToolCallResult execute(JsonObject arguments, McpExecutionContext context) {
        long start = System.currentTimeMillis();
        String jobId = arguments.has("jobId") && !arguments.get("jobId").isJsonNull()
                ? arguments.get("jobId").getAsString().trim()
                : "";
        int waitSec = arguments.has("waitSeconds") && !arguments.get("waitSeconds").isJsonNull()
                ? arguments.get("waitSeconds").getAsInt()
                : 2;
        int maxChars = arguments.has("maxChars") && !arguments.get("maxChars").isJsonNull()
                ? arguments.get("maxChars").getAsInt()
                : 16384;

        String ownerSession = context != null ? context.getSessionId() : null;
        JobPollResult poll = jobManager.pollJob(ownerSession, jobId, waitSec, maxChars);
        long elapsed = System.currentTimeMillis() - start;

        if (!poll.found()) {
            if (securityGateway != null) {
                securityGateway.recordAudit(TOOL_NAME, "JobManager", "POLL " + jobId + " (" + poll.errorMessage() + ")", "ERROR", elapsed);
            }
            return McpToolCallResult.error(poll.errorMessage());
        }

        JsonObject structured = new JsonObject();
        structured.addProperty("jobId", poll.jobId());
        structured.addProperty("status", poll.status().name());
        if (poll.exitCode() != null) {
            structured.addProperty("exitCode", poll.exitCode());
        }
        structured.addProperty("cursor", poll.cursor());
        structured.addProperty("totalChars", poll.totalChars());
        structured.addProperty("bufferTruncated", poll.bufferTruncated());
        structured.addProperty("elapsedMs", poll.elapsedMs());
        structured.addProperty("output", poll.newOutput());

        if (securityGateway != null) {
            securityGateway.recordAudit(TOOL_NAME, poll.targetSession(),
                    "POLL " + poll.jobId() + " [" + poll.status() + ", +" + poll.newOutput().length() + " chars]",
                    "ALLOWED", elapsed);
        }

        StringBuilder sb = new StringBuilder();
        sb.append("[jobId=").append(poll.jobId())
                .append(" status=").append(poll.status().name());
        if (poll.exitCode() != null) {
            sb.append(" exitCode=").append(poll.exitCode());
        }
        sb.append(" elapsedMs=").append(poll.elapsedMs()).append("]\n");
        if (!poll.newOutput().isEmpty()) {
            sb.append(poll.newOutput());
        } else {
            sb.append("(No new output since last poll)");
        }
        return McpToolCallResult.success(sb.toString(), structured);
    }
}
