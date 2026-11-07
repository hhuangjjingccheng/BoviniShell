package com.jgl.bovinishell.mcp.core;

import com.google.gson.JsonObject;
import com.jgl.bovinishell.mcp.protocol.McpPromptSchema;

/**
 * MCP 预设运维提示词模板提供者 SPI 接口。
 */
public interface McpPromptProvider {

    /**
     * 获取提示词模板的元数据定义。
     *
     * @return McpPromptSchema 实例
     */
    McpPromptSchema getSchema();

    /**
     * 根据客户端传入的参数动态组装提示词消息结构。
     *
     * @param arguments 模板参数对象
     * @param context   执行上下文
     * @return 符合 MCP `prompts/get` 规范的 JsonObject
     */
    JsonObject buildPromptResult(JsonObject arguments, McpExecutionContext context);
}
