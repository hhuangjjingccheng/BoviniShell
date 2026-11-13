package com.jgl.bovinishell.core.event;

/**
 * MCP 本地嵌入式服务器运行状态变更事件。
 * <p>
 * 当嵌入式 MCP Server 启动、停止或切换监听端口时广播，用于同步设置页与右侧监控栏状态指示灯。
 */
public class McpServerStateEvent {
    private final boolean running;
    private final int port;
    private final String errorMessage;

    /**
     * 构造 MCP 服务状态变更事件（无异常）。
     *
     * @param running 当前是否正在运行
     * @param port    当前监听端口
     */
    public McpServerStateEvent(boolean running, int port) {
        this(running, port, null);
    }

    /**
     * 构造 MCP 服务状态变更事件（包含错误诊断信息）。
     *
     * @param running      当前是否正在运行
     * @param port         当前监听端口或尝试绑定的失败端口
     * @param errorMessage 失败错误诊断信息（如端口被占用）
     */
    public McpServerStateEvent(boolean running, int port, String errorMessage) {
        this.running = running;
        this.port = port;
        this.errorMessage = errorMessage;
    }

    /**
     * 判断 MCP 服务是否处于运行状态。
     *
     * @return 若运行中返回 true，否则返回 false
     */
    public boolean isRunning() {
        return running;
    }

    /**
     * 获取当前绑定监听端口或尝试绑定的失败端口。
     *
     * @return 监听端口号
     */
    public int getPort() {
        return port;
    }

    /**
     * 获取错误诊断提示信息。
     *
     * @return 错误信息，若正常则返回 null
     */
    public String getErrorMessage() {
        return errorMessage;
    }

    /**
     * 判断是否存在启动或运行异常。
     *
     * @return 若有异常返回 true
     */
    public boolean hasError() {
        return errorMessage != null && !errorMessage.isBlank();
    }
}
