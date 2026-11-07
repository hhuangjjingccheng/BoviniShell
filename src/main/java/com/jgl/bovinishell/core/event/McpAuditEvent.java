package com.jgl.bovinishell.core.event;

import com.jgl.bovinishell.mcp.security.McpAuditRecord;

/**
 * MCP 工具调用审计日志新增事件。
 * <p>
 * 当 AI 客户端通过 MCP 调用任何工具完成或被安全护栏拦截时派发，驱动 UI 审计面板实时刷新。
 */
public class McpAuditEvent {
    private final McpAuditRecord record;

    /**
     * 构造 MCP 审计事件。
     *
     * @param record 审计记录实体
     */
    public McpAuditEvent(McpAuditRecord record) {
        this.record = record;
    }

    /**
     * 获取本次调用的审计记录。
     *
     * @return 审计记录实体
     */
    public McpAuditRecord getRecord() {
        return record;
    }
}
