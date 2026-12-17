package com.jgl.bovinishell.netscan.engine;

import com.jgl.bovinishell.netscan.model.PingResult;

/**
 * 单个扫描工作线程独占的可复用 ICMP 探测句柄。
 * <p>
 * 对齐原版 QuickPing “1 线程 1 句柄（IcmpCreateFile / DGRAM ICMP Socket）”高性能设计，
 * 避免每探测一个 IP 频繁开关底层系统句柄；调用方必须在 {@code try-finally} 中确保 {@link #close()} 执行。
 */
public interface PingWorkerHandle extends AutoCloseable {

    /**
     * 向目标 IPv4 地址发送单次 ICMP Echo 探测请求。
     *
     * @param ipv4      点分十进制 IPv4 地址
     * @param timeoutMs 超时毫秒数（20–9999）
     * @return 探测结果
     */
    PingResult ping(String ipv4, int timeoutMs);

    @Override
    void close();
}
