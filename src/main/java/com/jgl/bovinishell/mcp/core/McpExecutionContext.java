package com.jgl.bovinishell.mcp.core;

import com.jgl.bovinishell.config.AppConfig;
import com.jgl.bovinishell.config.McpConfig;
import com.jgl.bovinishell.core.AppContext;
import com.jgl.bovinishell.repository.ConfigRepository;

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
        this(clientId, resolveMcpConfig());
    }

    /**
     * 指定客户端标识与 MCP 配置快照构造上下文。
     *
     * @param clientId  调用方客户端标识
     * @param mcpConfig MCP 配置实例
     */
    public McpExecutionContext(String clientId, McpConfig mcpConfig) {
        this.clientId = clientId != null ? clientId : "mcp-client";
        this.mcpConfig = mcpConfig != null ? mcpConfig : new McpConfig();
    }

    private static McpConfig resolveMcpConfig() {
        try {
            ConfigRepository repo = AppContext.getService(ConfigRepository.class);
            if (repo != null) {
                AppConfig appConfig = repo.loadConfig();
                if (appConfig != null && appConfig.getMcp() != null) {
                    return appConfig.getMcp();
                }
            }
        } catch (Throwable ignored) {
        }
        return new McpConfig();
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
