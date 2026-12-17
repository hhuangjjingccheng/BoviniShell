package com.jgl.bovinishell.netscan.engine;

/**
 * 跨平台 ICMP Ping 引擎 SPI 抽象。
 * <p>
 * 通过该 SPI 实现 Windows 原生 {@code IPHLPAPI.DLL}、macOS/Linux 非特权 {@code SOCK_DGRAM} ICMP、
 * 系统 {@code ping} 兜底以及无头单元测试 {@code MockPingEngine} 的完全解耦。
 */
public interface PingEngine {

    /**
     * 获取当前底层探测引擎名称标识（用于日志、状态栏与 MCP 响应元信息）。
     */
    String getName();

    /**
     * 当前运行环境是否支持此引擎。
     */
    boolean isAvailable();

    /**
     * 为单个工作线程打开可复用的探测句柄。
     */
    PingWorkerHandle openWorkerHandle();
}
