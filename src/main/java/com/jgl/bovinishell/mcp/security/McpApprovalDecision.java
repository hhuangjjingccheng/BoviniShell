package com.jgl.bovinishell.mcp.security;

/**
 * MCP 写操作/非只读命令的人工审批决策结果枚举。
 */
public enum McpApprovalDecision {
    /**
     * 允许立即执行本次操作。
     */
    ALLOW,

    /**
     * 允许本次执行，并在当前会话的临时租约窗口（默认 15 分钟）内自动放行同一最小作用域的同类操作。
     */
    ALLOW_SESSION_LEASE,

    /**
     * 仅将命令填入当前终端草稿区（不自动按回车执行），交由人类复核后手动执行。
     */
    DRAFT_ONLY,

    /**
     * 拒绝并拦截本次 AI 操作请求。
     */
    REJECT
}
