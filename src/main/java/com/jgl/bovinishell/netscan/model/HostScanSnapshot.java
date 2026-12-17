package com.jgl.bovinishell.netscan.model;

import java.util.List;

/**
 * 单个 IP 槽位的完整只读快照（用于导出 CSV/JSON、MCP 返回及详情展示）。
 *
 * @param ip                 完整 IPv4 地址
 * @param hostNumber         主机号（1–255）
 * @param state              扫描状态
 * @param rttMs              往返延迟毫秒数（在线 >= 0，否则 -1）
 * @param macAddress         ARP 表解析到的 MAC 地址（无则为空字符串）
 * @param openPorts          探测到的开放 TCP 端口集合
 * @param matchedSessionId   匹配的已保存会话 ID（未纳管为空字符串）
 * @param matchedSessionName 匹配的已保存会话名称（未纳管为空字符串）
 */
public record HostScanSnapshot(
        String ip,
        int hostNumber,
        HostScanState state,
        int rttMs,
        String macAddress,
        List<Integer> openPorts,
        String matchedSessionId,
        String matchedSessionName
) {
    public HostScanSnapshot {
        macAddress = macAddress == null ? "" : macAddress;
        openPorts = openPorts == null ? List.of() : List.copyOf(openPorts);
        matchedSessionId = matchedSessionId == null ? "" : matchedSessionId;
        matchedSessionName = matchedSessionName == null ? "" : matchedSessionName;
    }

    public boolean isManagedSession() {
        return !matchedSessionName.isBlank();
    }
}
