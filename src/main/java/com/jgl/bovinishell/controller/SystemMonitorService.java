package com.jgl.bovinishell.controller;

import com.jgl.bovinishell.ssh.SshService;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.io.BufferedReader;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.Executors;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.TimeUnit;
import java.util.function.Consumer;
import java.util.stream.Collectors;

/**
 * 负责系统信息的采集和解析业务。
 * 包含后台轮询逻辑及状态维持（CPU利用率增量、带宽测速等）。
 */
public class SystemMonitorService {

    private static final Logger log = LoggerFactory.getLogger(SystemMonitorService.class);

    private static String systemInfoScript = "";

    static {
        try (InputStream is = SystemMonitorService.class.getResourceAsStream("/scripts/fetch_system_info.sh")) {
            if (is != null) {
                try (BufferedReader reader = new BufferedReader(new InputStreamReader(is, StandardCharsets.UTF_8))) {
                    systemInfoScript = reader.lines().collect(Collectors.joining("\n"));
                }
            } else {
                log.error("Could not find script: /scripts/fetch_system_info.sh");
            }
        } catch (Exception e) {
            log.error("Error loading system info script: " + e.getMessage());
        }
    }

    private ScheduledExecutorService scheduler;
    private SshService currentSshService;
    
    private Consumer<SystemMonitorData> onDataParsed;
    private Consumer<Exception> onError;

    // 状态记录
    private long lastCpuTotal = -1;
    private long lastCpuUsed = -1;

    private long lastRxBytes = -1;
    private long lastTxBytes = -1;
    private long lastNetTime = -1;

    public void startMonitoring(SshService sshService, Consumer<SystemMonitorData> onDataParsed, Consumer<Exception> onError) {
        stopMonitoring();
        this.currentSshService = sshService;
        this.onDataParsed = onDataParsed;
        this.onError = onError;

        if (sshService == null) return;

        lastRxBytes = -1;
        lastTxBytes = -1;
        lastNetTime = -1;
        lastCpuTotal = -1;
        lastCpuUsed = -1;

        scheduler = Executors.newSingleThreadScheduledExecutor(r -> {
            Thread t = new Thread(r, "SystemInfo-Monitor");
            t.setDaemon(true);
            return t;
        });

        // 每 3 秒运行一次
        scheduler.scheduleAtFixedRate(this::fetchSystemInfo, 0, 3, TimeUnit.SECONDS);
    }

    public void stopMonitoring() {
        if (scheduler != null && !scheduler.isShutdown()) {
            scheduler.shutdown();
            scheduler = null;
        }
    }

    public void fetchSystemInfo() {
        if (currentSshService == null || systemInfoScript.isEmpty()) return;
        try {
            String result = currentSshService.executeRemoteCommand(systemInfoScript);
            SystemMonitorData data = parse(result);
            if (data != null && onDataParsed != null) {
                onDataParsed.accept(data);
            }
        } catch (Exception e) {
            if (onError != null) {
                onError.accept(e);
            }
        }
    }

    private SystemMonitorData parse(String rawOutput) {
        String[] parts = rawOutput.split("---", -1);
        if (parts.length < 8) return null;

        SystemMonitorData data = new SystemMonitorData();

        try {
            // 0. 操作系统
            String osName = parts[0].trim();
            if (!osName.isEmpty()) {
                data.setOsName(osName);
            }

            // 1. 运行时间
            String[] uptimeTokens = parts[1].trim().split("\\s+");
            if (uptimeTokens.length > 0) {
                try {
                    data.setUptimeSec(Double.parseDouble(uptimeTokens[0]));
                } catch (NumberFormatException ignored) {}
            }

            // 2. 负载
            String[] loadTokens = parts[2].trim().split("\\s+");
            if (loadTokens.length >= 3) {
                data.setLoad(loadTokens[0] + " " + loadTokens[1] + " " + loadTokens[2]);
            }

            // 3. 空闲情况 (Mem/Swap)
            String[] freeLines = parts[3].trim().split("\\n");
            for (String line : freeLines) {
                String[] tokens = line.trim().split("\\s+");
                if (tokens.length >= 3) {
                    if (tokens[0].startsWith("Mem")) {
                        data.setMemTotal(Long.parseLong(tokens[1]));
                        data.setMemUsed(Long.parseLong(tokens[2]));
                    } else if (tokens[0].startsWith("Swap")) {
                        data.setSwapTotal(Long.parseLong(tokens[1]));
                        data.setSwapUsed(Long.parseLong(tokens[2]));
                    }
                }
            }

            // 4. CPU 状态
            String[] cpuTokens = parts[4].trim().split("\\s+");
            if (cpuTokens.length >= 8) {
                long user = Long.parseLong(cpuTokens[1]);
                long nice = Long.parseLong(cpuTokens[2]);
                long system = Long.parseLong(cpuTokens[3]);
                long idle = Long.parseLong(cpuTokens[4]);
                long iowait = Long.parseLong(cpuTokens[5]);
                long irq = Long.parseLong(cpuTokens[6]);
                long softirq = Long.parseLong(cpuTokens[7]);

                long idleAll = idle + iowait;
                long systemAll = system + irq + softirq;
                long virtualAll = 0; 
                long total = user + nice + systemAll + idleAll + virtualAll;
                long used = total - idleAll;

                if (lastCpuTotal > 0) {
                    long totalDiff = total - lastCpuTotal;
                    long usedDiff = used - lastCpuUsed;
                    if (totalDiff > 0) {
                        data.setCpuPct((double) usedDiff / totalDiff);
                    }
                }
                lastCpuTotal = total;
                lastCpuUsed = used;
            }

            // 5. 磁盘状态 (/)
            String[] diskTokens = parts[5].trim().split("\\s+");
            if (diskTokens.length >= 2) {
                try {
                    data.setDiskTotal(Long.parseLong(diskTokens[0]));
                    data.setDiskUsed(Long.parseLong(diskTokens[1]));
                } catch (NumberFormatException ignored) {}
            }

            // 6. 进程
            String[] psLines = parts[6].trim().split("\\n");
            List<SystemInfoPanelController.ProcessInfo> psList = new ArrayList<>();
            for (String line : psLines) {
                if (line.trim().isEmpty()) continue;
                String[] tokens = line.trim().split("\\s+", 5);
                if (tokens.length >= 5) {
                    psList.add(new SystemInfoPanelController.ProcessInfo(tokens[0], tokens[1], tokens[2] + "%", tokens[3] + "%", tokens[4]));
                }
            }
            data.setProcesses(psList);

            // 7. 网络
            String[] netLines = parts[7].trim().split("\\n");
            if (netLines.length >= 2) {
                try {
                    long rxBytes = Long.parseLong(netLines[0].trim());
                    long txBytes = Long.parseLong(netLines[1].trim());
                    long now = System.currentTimeMillis();

                    if (lastRxBytes >= 0 && lastNetTime > 0) {
                        double seconds = (now - lastNetTime) / 1000.0;
                        long rxSpeed = (long) ((rxBytes - lastRxBytes) / seconds);
                        long txSpeed = (long) ((txBytes - lastTxBytes) / seconds);
                        data.setRxSpeed(rxSpeed);
                        data.setTxSpeed(txSpeed);
                    }

                    lastRxBytes = rxBytes;
                    lastTxBytes = txBytes;
                    lastNetTime = now;
                } catch (NumberFormatException ignored) {}
            }
            
            return data;
        } catch (Exception e) {
            log.error("Parse error in service: " + e.getMessage());
            return null;
        }
    }
}
