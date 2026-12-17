package com.jgl.bovinishell.netscan.model;

/**
 * 局域网主机 Ping 扫描状态枚举。
 */
public enum HostScanState {
    /**
     * 待扫描
     */
    PENDING,
    /**
     * 正在探测中
     */
    SCANNING,
    /**
     * 在线可达
     */
    ONLINE,
    /**
     * 离线或超时
     */
    OFFLINE
}
