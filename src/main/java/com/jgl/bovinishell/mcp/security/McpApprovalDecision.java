package com.jgl.bovinishell.mcp.security;

/**
 * MCP 写操作/非只读命令的人工审批决策结果枚举。
 */
public enum McpApprovalDecision {
    /**
     * 允许立即执行该操作。
     */
    ALLOW,

    /**
     * 仅将命令填入当前终端草稿区（不自动按回车执行），交由人类复核后手动执行。
     */
    DRAFT_ONLY,

    /**
     * 拒绝并拦截本次 AI 操作请求。
     */
    REJECT
}
