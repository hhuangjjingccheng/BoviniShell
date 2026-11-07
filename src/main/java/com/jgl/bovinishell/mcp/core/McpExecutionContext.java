package com.jgl.bovinishell.mcp.core;

import com.jgl.bovinishell.config.AppConfig;
import com.jgl.bovinishell.config.AppConfigManager;
import com.jgl.bovinishell.config.McpConfig;

/**
 * MCP 工具与资源调用的运行时上下文。
 * <p>
 * 封装本次请求的客户端标识与生效的 {@link McpConfig} 快照参数。
 */
public class McpExecutionContext {
    private final String clientId;
    private final McpConfig mcpConfig;

    /**
     * 构造默认 MCP 执行上下文。
     *
     * @param clientId 调用方客户端标识
     */
    public McpExecutionContext(String clientId) {
        this.clientId = clientId != null ? clientId : "mcp-client";
        AppConfig appConfig = AppConfigManager.loadConfig();
        this.mcpConfig = (appConfig != null && appConfig.getMcp() != null)
                ? appConfig.getMcp()
                : new McpConfig();
    }

    /**
     * 获取调用方客户端标识。
     *
     * @return 客户端标识字符串
     */
    public String getClientId() {
        return clientId;
    }

    /**
     * 获取当前生效的 MCP 配置快照。
     *
     * @return McpConfig 实例
     */
    public McpConfig getMcpConfig() {
        return mcpConfig;
    }
}
