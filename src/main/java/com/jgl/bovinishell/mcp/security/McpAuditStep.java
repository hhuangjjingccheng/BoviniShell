package com.jgl.bovinishell.mcp.security;

/**
 * 单次 MCP 提问（对话轮次）中的某一步具体工具调用明细。
 *
 * @param timestamp     该步触发时间（HH:mm:ss）
 * @param toolName      调用的 MCP 工具名称
 * @param sessionTarget 目标服务器或终端会话标识
 * @param summary       该步命令或操作摘要
 * @param status        该步执行状态（ALLOWED / DRAFT / BLOCKED / ERROR）
 * @param durationMs    该步执行耗时（毫秒）
 * @param traceId       该步对应的按天日志文件精确追踪 ID
 */
public record McpAuditStep(
        String timestamp,
        String toolName,
        String sessionTarget,
        String summary,
        String status,
        long durationMs,
        String traceId
) {
}
