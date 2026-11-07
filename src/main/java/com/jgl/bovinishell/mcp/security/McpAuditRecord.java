package com.jgl.bovinishell.mcp.security;

/**
 * MCP 工具调用的单条实时审计记录实体。
 *
 * @param timestamp     触发时间字符串（如 HH:mm:ss）
 * @param toolName      调用的 MCP 工具名称
 * @param sessionTarget 目标服务器或终端会话标识
 * @param summary       执行命令或文件路径摘要
 * @param status        执行状态（ALLOWED / DRAFT / BLOCKED / ERROR）
 * @param durationMs    执行耗时（毫秒）
 */
public record McpAuditRecord(
        String timestamp,
        String toolName,
        String sessionTarget,
        String summary,
        String status,
        long durationMs
) {
}
