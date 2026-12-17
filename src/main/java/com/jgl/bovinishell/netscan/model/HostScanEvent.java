package com.jgl.bovinishell.netscan.model;

import java.util.List;

/**
 * 扫描引擎向 UI/监听端推送的增量状态事件（带代际编号防高频启停串扰）。
 *
 * @param generationId 单调递增扫描代际编号
 * @param index        0-based 槽位索引
 * @param hostNumber   主机号（1–255）
 * @param ip           完整 IPv4 地址
 * @param state        当前主机状态
 * @param rttMs        往返延迟毫秒数（离线或未探测为 -1）
 * @param macAddress   解析到的 MAC 地址（可为 null）
 * @param openPorts    探测到的开放 TCP 端口列表（不可变，可为空）
 */
public record HostScanEvent(
        long generationId,
        int index,
        int hostNumber,
        String ip,
        HostScanState state,
        int rttMs,
        String macAddress,
        List<Integer> openPorts
) {
    public HostScanEvent {
        openPorts = openPorts == null ? List.of() : List.copyOf(openPorts);
    }

    public static HostScanEvent stateOnly(long generationId, int index, int hostNumber, String ip, HostScanState state, int rttMs) {
        return new HostScanEvent(generationId, index, hostNumber, ip, state, rttMs, null, List.of());
    }

    public static HostScanEvent enriched(long generationId, int index, int hostNumber, String ip, int rttMs,
                                         String macAddress, List<Integer> openPorts) {
        return new HostScanEvent(generationId, index, hostNumber, ip, HostScanState.ONLINE, rttMs, macAddress, openPorts);
    }
}
