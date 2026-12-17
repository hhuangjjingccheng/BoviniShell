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
    private final String sessionId;
    private final String rpcId;
    private final McpConfig mcpConfig;
    private final McpCancellationToken cancellationToken;
    private final McpProgressSink progressSink;

    /**
     * 构造默认 MCP 执行上下文。
     *
     * @param clientId 调用方客户端标识
     */
    public McpExecutionContext(String clientId) {
        this(clientId, null, null, resolveMcpConfig(), new McpCancellationToken());
    }

    /**
     * 指定客户端标识与 MCP 配置快照构造上下文。
     *
     * @param clientId  调用方客户端标识
     * @param mcpConfig MCP 配置实例
     */
    public McpExecutionContext(String clientId, McpConfig mcpConfig) {
        this(clientId, null, null, mcpConfig, new McpCancellationToken());
    }

    /**
     * 完整构造包含会话隔离 ID、RPC 请求 ID 与取消令牌的执行上下文。
     *
     * @param clientId          调用方客户端标识
     * @param sessionId         Streamable HTTP 会话 ID（可为空）
     * @param rpcId             JSON-RPC 请求 ID 字符串（可为空）
     * @param mcpConfig         MCP 配置实例
     * @param cancellationToken 协作式取消令牌
     */
    public McpExecutionContext(String clientId,
                               String sessionId,
                               String rpcId,
                               McpConfig mcpConfig,
                               McpCancellationToken cancellationToken) {
        this(clientId, sessionId, rpcId, mcpConfig, cancellationToken, McpProgressSink.NOOP);
    }

    public McpExecutionContext(String clientId,
                               String sessionId,
                               String rpcId,
                               McpConfig mcpConfig,
                               McpCancellationToken cancellationToken,
                               McpProgressSink progressSink) {
        this.clientId = clientId != null ? clientId : "mcp-client";
        this.sessionId = (sessionId != null && !sessionId.isBlank()) ? sessionId.trim() : null;
        this.rpcId = (rpcId != null && !rpcId.isBlank()) ? rpcId.trim() : null;
        this.mcpConfig = mcpConfig != null ? mcpConfig : new McpConfig();
        this.cancellationToken = cancellationToken != null ? cancellationToken : new McpCancellationToken();
        this.progressSink = progressSink != null ? progressSink : McpProgressSink.NOOP;
    }

    /**
     * 基于当前上下文派生携带指定 RPC ID 与新取消令牌的子上下文。
     */
    public McpExecutionContext withRequest(String requestRpcId, McpCancellationToken token) {
        return new McpExecutionContext(clientId, sessionId, requestRpcId, mcpConfig, token, progressSink);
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
     * 获取当前请求所属的 MCP HTTP 会话 ID（用于输出缓存、作业与审计轮次隔离）。
     *
     * @return 会话 ID，未绑定会话时返回 null
     */
    public String getSessionId() {
        return sessionId;
    }

    /**
     * 获取当前 JSON-RPC 请求 ID 字符串。
     *
     * @return RPC ID，无 ID 时返回 null
     */
    public String getRpcId() {
        return rpcId;
    }

    /**
     * 获取当前生效的 MCP 配置快照。
     *
     * @return McpConfig 实例
     */
    public McpConfig getMcpConfig() {
        return mcpConfig;
    }

    /**
     * 获取本次调用的协作式取消令牌。
     *
     * @return McpCancellationToken 实例（永不为 null）
     */
    public McpCancellationToken getCancellationToken() {
        return cancellationToken;
    }

    /**
     * 获取本次调用的进度上报接收器（未开启 SSE 进度流时返回 {@link McpProgressSink#NOOP}）。
     */
    public McpProgressSink getProgressSink() {
        return progressSink;
    }
}
