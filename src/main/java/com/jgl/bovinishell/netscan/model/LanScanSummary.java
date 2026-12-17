package com.jgl.bovinishell.netscan.model;

/**
 * 扫描统计指标快照。
 *
 * @param total     总主机数
 * @param online    在线主机数
 * @param offline   离线主机数
 * @param scanning  探测中主机数
 * @param pending   待扫描主机数
 * @param avgRttMs  在线主机平均延迟（毫秒）
 * @param elapsedMs 扫描总耗时（毫秒）
 */
public record LanScanSummary(
        int total,
        int online,
        int offline,
        int scanning,
        int pending,
        double avgRttMs,
        long elapsedMs
) {
}
