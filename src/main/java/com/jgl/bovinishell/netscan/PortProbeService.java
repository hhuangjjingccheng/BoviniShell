package com.jgl.bovinishell.netscan;

import com.google.inject.Singleton;
import com.jgl.bovinishell.core.AppExecutors;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.net.InetSocketAddress;
import java.net.Socket;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.TimeUnit;

/**
 * 基于 JDK 21 虚拟线程的轻量级常见运维 TCP 端口并发快扫服务 (PortProbeService)。
 */
@Singleton
public class PortProbeService {
    private static final Logger log = LoggerFactory.getLogger(PortProbeService.class);

    /**
     * 并发探测目标主机的指定 TCP 端口列表，返回按端口号升序排列的开放端口集合。
     *
     * @param ipv4      目标 IPv4 地址
     * @param ports     待探测端口列表
     * @param timeoutMs 单端口连接超时毫秒数（自动钳制在 50–3000 ms）
     * @return 升序排列的开放端口列表
     */
    public List<Integer> probePorts(String ipv4, List<Integer> ports, int timeoutMs) {
        if (ipv4 == null || ipv4.isBlank() || ports == null || ports.isEmpty()) {
            return List.of();
        }
        int safeTimeout = Math.clamp(timeoutMs, 50, 3000);
        List<CompletableFuture<Integer>> futures = new ArrayList<>(ports.size());
        for (Integer portObj : ports) {
            if (portObj == null || portObj < 1 || portObj > 65535) {
                continue;
            }
            int port = portObj;
            futures.add(CompletableFuture.supplyAsync(
                    () -> isPortOpen(ipv4, port, safeTimeout) ? port : null,
                    AppExecutors.virtualIo()
            ));
        }
        List<Integer> openPorts = new ArrayList<>();
        for (CompletableFuture<Integer> future : futures) {
            try {
                Integer openPort = future.get(safeTimeout + 250L, TimeUnit.MILLISECONDS);
                if (openPort != null) {
                    openPorts.add(openPort);
                }
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
                break;
            } catch (Exception e) {
                log.trace("探测主机 {} 端口任务超时或失败: {}", ipv4, e.getMessage());
            }
        }
        Collections.sort(openPorts);
        return List.copyOf(openPorts);
    }

    /**
     * 探测单个 TCP 端口是否开放。
     */
    public boolean isPortOpen(String ipv4, int port, int timeoutMs) {
        try (Socket socket = new Socket()) {
            socket.connect(new InetSocketAddress(ipv4, port), Math.clamp(timeoutMs, 50, 3000));
            return true;
        } catch (Exception e) {
            return false;
        }
    }

    /**
     * 将常见运维端口号格式化为简短协议标签（如 {@code 22(SSH)}）。
     */
    public static String formatPortBadge(int port) {
        return switch (port) {
            case 22 -> "22(SSH)";
            case 23 -> "23(Telnet)";
            case 80 -> "80(HTTP)";
            case 443 -> "443(HTTPS)";
            case 3306 -> "3306(MySQL)";
            case 3389 -> "3389(RDP)";
            case 5432 -> "5432(PG)";
            case 5900 -> "5900(VNC)";
            case 6379 -> "6379(Redis)";
            case 8080 -> "8080(HTTP)";
            default -> String.valueOf(port);
        };
    }
}
