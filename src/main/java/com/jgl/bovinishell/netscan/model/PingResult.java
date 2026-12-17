package com.jgl.bovinishell.netscan.model;

/**
 * 单次 ICMP Ping 探测结果载体。
 *
 * @param online     目标主机是否在线
 * @param rttMs      往返延迟（毫秒，online 为 true 时 >= 0；离线为 -1）
 * @param engineName 实际执行探测的底层引擎名称
 */
public record PingResult(
        boolean online,
        int rttMs,
        String engineName
) {
    public static PingResult online(int rttMs, String engineName) {
        return new PingResult(true, Math.max(0, rttMs), engineName);
    }

    public static PingResult offline(String engineName) {
        return new PingResult(false, -1, engineName);
    }
}
