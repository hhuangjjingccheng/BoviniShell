package com.jgl.bovinishell.mcp.core;

import com.jgl.bovinishell.mcp.protocol.McpResourceSchema;
import com.jgl.bovinishell.mcp.protocol.McpResourceSchema.McpResourceContent;
import com.jgl.bovinishell.mcp.protocol.McpResourceSchema.McpResourceTemplateSchema;

import java.util.List;

/**
 * MCP 上下文资源提供者 SPI 接口。
 * <p>
 * 负责向 AI 客户端暴露可枚举与可按 URI 读取的结构化系统上下文（如活动会话、终端屏幕、脚本库等）。
 */
public interface McpResourceProvider {

    /**
     * 列出当前提供者支持的所有 MCP 资源元数据。
     *
     * @return 资源定义列表
     */
    List<McpResourceSchema> listResources();

    /**
     * 列出当前提供者支持的 MCP 参数化资源模板（供 {@code resources/templates/list} 返回）。
     *
     * @return 参数化资源模板列表（默认为空）
     */
    default List<McpResourceTemplateSchema> listResourceTemplates() {
        return List.of();
    }

    /**
     * 判断当前提供者是否支持读取指定 URI 的资源。
     *
     * @param uri 目标资源 URI
     * @return 若支持返回 true，否则返回 false
     */
    boolean supports(String uri);

    /**
     * 读取指定 URI 的资源内容。
     *
     * @param uri     目标资源 URI
     * @param context 执行上下文
     * @return 资源内容封装
     */
    McpResourceContent readResource(String uri, McpExecutionContext context);
}
