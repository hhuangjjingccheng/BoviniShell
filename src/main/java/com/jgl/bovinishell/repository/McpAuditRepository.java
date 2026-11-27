package com.jgl.bovinishell.repository;

import com.jgl.bovinishell.mcp.security.McpAuditRecord;

import java.util.List;

/**
 * MCP 工具调用审计记录仓储接口（持久化至 {@code mcp.json}）。
 */
public interface McpAuditRepository {

    /**
     * 获取所有持久化的 MCP 调用审计记录（按时间倒序，最新在最前）。
     *
     * @return 审计记录列表副本
     */
    List<McpAuditRecord> findAll();

    /**
     * 全量保存并持久化 MCP 审计记录列表。
     *
     * @param records 审计记录集合
     */
    void saveAll(List<McpAuditRecord> records);

    /**
     * 追加一条新的 MCP 调用审计记录并立即持久化至 {@code mcp.json}。
     *
     * @param record 新审计记录
     */
    void add(McpAuditRecord record);

    /**
     * 按 {@code turnId} 原地更新（若已存在）或置顶新增一条问答级 MCP 审计记录并立即持久化至 {@code mcp.json}。
     *
     * @param record 新增或聚合更新后的审计记录
     */
    void upsertByTurnId(McpAuditRecord record);

    /**
     * 清空全部 MCP 调用审计记录并同步清空 {@code mcp.json}。
     */
    void clearAll();
}
