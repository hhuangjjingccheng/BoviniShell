package com.jgl.bovinishell.mcp.core;

import com.google.gson.JsonObject;
import com.jgl.bovinishell.mcp.protocol.McpToolSchema;
import com.jgl.bovinishell.mcp.protocol.McpToolSchema.McpToolCallResult;

/**
 * MCP 工具处理器 SPI 接口。
 * <p>
 * 所有内置或扩展的运维工具均实现此接口，并通过 Guice Multibinder 自动注入到 {@link McpCapabilityRegistry}。
 */
public interface McpToolHandler {

    /**
     * 获取当前工具的名称、描述与 JSON Schema 定义。
     *
     * @return McpToolSchema 元数据定义
     */
    McpToolSchema getSchema();

    /**
     * 获取当前工具的粗粒度副作用与安全分类（默认 {@link McpToolKind#EXEC}，遵循 Fail-Closed 原则）。
     *
     * @return 工具分类枚举
     */
    default McpToolKind getToolKind() {
        return McpToolKind.EXEC;
    }

    /**
     * 判断当前工具是否在运行配置中启用（关闭后不会出现在 {@code tools/list} 列表且调用将被安全拒绝）。
     *
     * @return 默认返回 true
     */
    default boolean isEnabled() {
        return true;
    }

    /**
     * 执行工具逻辑并返回标准 MCP 结果。
     *
     * @param arguments 客户端传入的 JSON 参数对象（保证非 null）
     * @param context   当前调用上下文
     * @return 工具执行结果封装
     */
    McpToolCallResult execute(JsonObject arguments, McpExecutionContext context);
}
