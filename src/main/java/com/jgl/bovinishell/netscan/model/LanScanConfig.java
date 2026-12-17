package com.jgl.bovinishell.netscan.model;

import java.util.List;

/**
 * 局域网快速 Ping 扫描任务不可变配置。
 *
 * @param prefix           IPv4 前三段前缀（如 {@code 192.168.1}）
 * @param startHost        起始主机号（1–255）
 * @param endHost          结束主机号（1–255，且 >= startHost）
 * @param timeoutMs        单次 ICMP 超时时间（20–9999 ms）
 * @param threads          并发扫描线程数（1–128）
 * @param resolveArp       是否对在线主机解析本机 ARP 缓存 MAC 地址
 * @param probeCommonPorts 是否对在线主机自动快扫常见运维端口
 * @param portsToProbe     自定义快扫端口列表（为空时使用默认运维端口集）
 */
public record LanScanConfig(
        String prefix,
        int startHost,
        int endHost,
        int timeoutMs,
        int threads,
        boolean resolveArp,
        boolean probeCommonPorts,
        List<Integer> portsToProbe
) {
    public static final String DEFAULT_PREFIX = "192.168.1";
    public static final int DEFAULT_START_HOST = 1;
    public static final int DEFAULT_END_HOST = 254;
    public static final int DEFAULT_TIMEOUT_MS = 200;
    public static final int DEFAULT_THREADS = 32;
    public static final int MIN_HOST = 1;
    public static final int MAX_HOST = 255;
    public static final int MIN_TIMEOUT_MS = 20;
    public static final int MAX_TIMEOUT_MS = 9999;
    public static final int MIN_THREADS = 1;
    public static final int MAX_THREADS = 128;
    public static final List<Integer> DEFAULT_OPS_PORTS = List.of(22, 80, 443, 3389, 5900);

    public LanScanConfig {
        prefix = prefix == null ? "" : prefix.trim();
        portsToProbe = (portsToProbe == null || portsToProbe.isEmpty())
                ? DEFAULT_OPS_PORTS
                : List.copyOf(portsToProbe);
    }

    /**
     * 构造采用默认常见运维端口集的扫描配置。
     */
    public LanScanConfig(
            String prefix,
            int startHost,
            int endHost,
            int timeoutMs,
            int threads,
            boolean resolveArp,
            boolean probeCommonPorts
    ) {
        this(prefix, startHost, endHost, timeoutMs, threads, resolveArp, probeCommonPorts, DEFAULT_OPS_PORTS);
    }

    /**
     * 返回待扫描主机总数。
     */
    public int hostCount() {
        return Math.max(0, endHost - startHost + 1);
    }

    /**
     * 根据 0-based 偏移索引返回完整 IPv4 地址。
     */
    public String ipAt(int index) {
        return prefix + "." + (startHost + index);
    }

    /**
     * 根据 0-based 偏移索引返回主机号（1–255）。
     */
    public int hostNumberAt(int index) {
        return startHost + index;
    }
}
