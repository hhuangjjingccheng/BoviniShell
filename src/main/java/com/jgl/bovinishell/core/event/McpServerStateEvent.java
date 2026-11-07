package com.jgl.bovinishell.core.event;

/**
 * MCP 本地嵌入式服务器运行状态变更事件。
 * <p>
 * 当嵌入式 MCP Server 启动、停止或切换监听端口时广播，用于同步设置页与右侧监控栏状态指示灯。
 */
public class McpServerStateEvent {
    private final boolean running;
    private final int port;

    /**
     * 构造 MCP 服务状态变更事件。
     *
     * @param running 当前是否正在运行
     * @param port    当前监听端口
     */
    public McpServerStateEvent(boolean running, int port) {
        this.running = running;
        this.port = port;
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
     * 获取当前绑定监听端口。
     *
     * @return 监听端口号
     */
    public int getPort() {
        return port;
    }
}
