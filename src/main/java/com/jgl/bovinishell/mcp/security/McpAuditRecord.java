package com.jgl.bovinishell.mcp.security;

/**
 * MCP 工具调用的单条实时与持久化审计记录实体（持久化至 {@code mcp.json}）。
 *
 * @param timestamp     触发时间字符串（如 HH:mm:ss）
 * @param toolName      调用的 MCP 工具名称
 * @param sessionTarget 目标服务器或终端会话标识
 * @param summary       执行命令或文件路径摘要
 * @param status        执行状态（ALLOWED / DRAFT / BLOCKED / ERROR）
 * @param durationMs    执行耗时（毫秒）
 * @param logDate       触发日期（ISO 格式 yyyy-MM-dd，用于定位当天 MCP 日志文件）
 * @param logFilePath   关联的按天 MCP 日志文件绝对路径（可选，优先跳转）
 * @param traceId       本次 MCP 调用的唯一追踪标识（用于精确跳转定位至日志行）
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
        String traceId
) {
    /**
     * 兼容构造器：未显式提供日志日期/路径/追踪 ID 时默认置空。
     */
    public McpAuditRecord(String timestamp,
                          String toolName,
                          String sessionTarget,
                          String summary,
                          String status,
                          long durationMs) {
        this(timestamp, toolName, sessionTarget, summary, status, durationMs, null, null, null);
    }
}
