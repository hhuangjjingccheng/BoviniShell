package com.jgl.bovinishell.netscan.model;

/**
 * 本机网络接口探测候选网段模型。
 *
 * @param prefix        IPv4 前三段前缀（如 {@code 192.168.1}）
 * @param localIp       本机在该网段的 IPv4 地址
 * @param interfaceName 网卡系统名（如 {@code en0}, {@code eth0}）
 * @param displayName   网卡展示名称
 * @param score         多维度启发式评分（越高越优先）
 * @param defaultRoute  是否命中默认出网路由接口
 */
public record SubnetCandidate(
        String prefix,
        String localIp,
        String interfaceName,
        String displayName,
        int score,
        boolean defaultRoute
) {
}
