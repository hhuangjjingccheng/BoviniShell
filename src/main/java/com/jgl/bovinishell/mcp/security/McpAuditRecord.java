package com.jgl.bovinishell.mcp.security;

import java.util.List;

/**
 * MCP 工具调用的单条实时与持久化审计记录实体（持久化至 {@code mcp.json}）。
 * <p>
 * 支持将 AI 客户端（如 Codex / Claude / Cursor）围绕同一用户问题连续触发的多步 MCP 工具调用
 * 聚合为 1 条问答级审计记录，同时在 {@link #steps()} 中完整保留每一步调用明细与对应 {@code traceId}，
 * 以便双击卡片时一键跳转并高亮此次问题对应的全部执行日志区间。
 *
 * @param timestamp           展示时间字符串（单步为 HH:mm:ss，多步为最近一步时间 HH:mm:ss）
 * @param toolName            展示标题（单步为工具名，多步聚合时为聚合任务标题）
 * @param sessionTarget       目标服务器或终端会话标识（优先保留真实主机/会话名）
 * @param summary             执行命令或聚合步骤摘要
 * @param status              聚合执行状态（ALLOWED / DRAFT / BLOCKED / ERROR）
 * @param durationMs          本次问题累计执行总耗时（毫秒）
 * @param logDate             触发日期（ISO 格式 yyyy-MM-dd，用于定位当天 MCP 日志文件）
 * @param logFilePath         关联的按天 MCP 日志文件绝对路径（可选，优先跳转）
 * @param traceId             首个步骤的追踪标识（兼容单步精确跳转）
 * @param turnId              本次提问聚合轮次的唯一标识（用于日志聚合与卡片原地更新）
 * @param lastActivityEpochMs 本次轮次最近一步完成的 Unix 毫秒时间戳（用于跨重启准确延续时间窗口）
 * @param steps               本次提问包含的全部子步骤明细（按执行时间正序排列）
 */
public record McpAuditRecord(
        String timestamp,
        String toolName,
        String sessionTarget,
        String summary,
        String status,
        long durationMs,
        String logDate,
        String logFilePath,
        String traceId,
        String turnId,
        long lastActivityEpochMs,
        List<McpAuditStep> steps
) {
    public McpAuditRecord {
        steps = (steps == null || steps.isEmpty()) ? List.of() : List.copyOf(steps);
    }

    /**
     * 兼容 6 参构造器（旧单测与设计器预览使用）。
     */
    public McpAuditRecord(String timestamp,
                          String toolName,
                          String sessionTarget,
                          String summary,
                          String status,
                          long durationMs) {
        this(timestamp, toolName, sessionTarget, summary, status, durationMs, null, null, null, null, 0L, List.of());
    }

    /**
     * 兼容 9 参构造器（单步记录使用）。
     */
    public McpAuditRecord(String timestamp,
                          String toolName,
                          String sessionTarget,
                          String summary,
                          String status,
                          long durationMs,
                          String logDate,
                          String logFilePath,
                          String traceId) {
        this(timestamp, toolName, sessionTarget, summary, status, durationMs,
                logDate, logFilePath, traceId, null, 0L, List.of());
    }

    /**
     * 获取当前审计记录包含的实际工具调用步数（老数据无 steps 时视为 1 步）。
     */
    public int stepCount() {
        return (steps != null && !steps.isEmpty()) ? steps.size() : 1;
    }

    /**
     * 获取本次调用起始时间（多步时返回第一步时间）。
     */
    public String startTimestamp() {
        if (steps != null && !steps.isEmpty() && steps.get(0).timestamp() != null && !steps.get(0).timestamp().isBlank()) {
            return steps.get(0).timestamp();
        }
        return timestamp;
    }

    /**
     * 获取本次调用首个步骤的 traceId。
     */
    public String firstTraceId() {
        if (steps != null) {
            for (McpAuditStep step : steps) {
                if (step != null && step.traceId() != null && !step.traceId().isBlank()) {
                    return step.traceId();
                }
            }
        }
        return traceId;
    }

    /**
     * 获取本次调用最后一个步骤的 traceId。
     */
    public String lastTraceId() {
        if (steps != null) {
            for (int i = steps.size() - 1; i >= 0; i--) {
                McpAuditStep step = steps.get(i);
                if (step != null && step.traceId() != null && !step.traceId().isBlank()) {
                    return step.traceId();
                }
            }
        }
        return traceId;
    }
}
