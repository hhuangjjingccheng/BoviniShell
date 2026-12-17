package com.jgl.bovinishell.mcp.tools;

import com.google.gson.JsonObject;
import com.google.inject.Inject;
import com.google.inject.Singleton;
import com.jgl.bovinishell.mcp.core.McpExecutionContext;
import com.jgl.bovinishell.mcp.core.McpToolHandler;
import com.jgl.bovinishell.mcp.core.McpToolKind;
import com.jgl.bovinishell.mcp.job.McpBackgroundJobManager;
import com.jgl.bovinishell.mcp.job.McpBackgroundJobManager.JobStopResult;
import com.jgl.bovinishell.mcp.protocol.JsonRpcMessage;
import com.jgl.bovinishell.mcp.protocol.McpToolSchema;
import com.jgl.bovinishell.mcp.protocol.McpToolSchema.McpToolCallResult;
import com.jgl.bovinishell.mcp.protocol.McpToolSchema.SchemaBuilder;
import com.jgl.bovinishell.mcp.security.McpSecurityGateway;

/**
 * MCP 工具：立即停止并释放指定的后台异步作业 ({@code bovini_job_stop})。
 */
@Singleton
public class JobStopTool implements McpToolHandler {
    public static final String TOOL_NAME = "bovini_job_stop";

    private final McpBackgroundJobManager jobManager;
    private final McpSecurityGateway securityGateway;

    @Inject
    public JobStopTool(McpBackgroundJobManager jobManager, McpSecurityGateway securityGateway) {
        this.jobManager = jobManager;
        this.securityGateway = securityGateway;
    }

    @Override
    public McpToolKind getToolKind() {
        return McpToolKind.EXEC;
    }

    @Override
    public boolean isEnabled() {
        return securityGateway == null || securityGateway.getCurrentMcpConfig().isBackgroundJobsToolEnabled();
    }

    @Override
    public McpToolSchema getSchema() {
        return new McpToolSchema(
                TOOL_NAME,
                "Stop a running background job started via bovini_job_start and close its remote SSH exec channel.",
                SchemaBuilder.object()
                        .addString("jobId", "The jobId to stop", true)
                        .build()
        );
    }

    @Override
    public McpToolCallResult execute(JsonObject arguments, McpExecutionContext context) {
        long start = System.currentTimeMillis();
        String jobId = arguments.has("jobId") && !arguments.get("jobId").isJsonNull()
                ? arguments.get("jobId").getAsString().trim()
                : "";
        String ownerSession = context != null ? context.getSessionId() : null;
        JobStopResult stopRes = jobManager.stopJob(ownerSession, jobId, "Stopped by bovini_job_stop");
        long elapsed = System.currentTimeMillis() - start;

        if (!stopRes.stopped()) {
            if (securityGateway != null) {
                securityGateway.recordAudit(TOOL_NAME, "JobManager", "STOP " + jobId + " failed", "ERROR", elapsed);
            }
            return McpToolCallResult.error(stopRes.errorMessage());
        }

        JsonObject structured = new JsonObject();
        structured.addProperty("jobId", stopRes.jobId());
        structured.addProperty("status", stopRes.status().name());
        if (securityGateway != null) {
            securityGateway.recordAudit(TOOL_NAME, "JobManager", "STOPPED " + stopRes.jobId(), "ALLOWED", elapsed);
        }
        return McpToolCallResult.success(JsonRpcMessage.gson().toJson(structured), structured);
    }
}
