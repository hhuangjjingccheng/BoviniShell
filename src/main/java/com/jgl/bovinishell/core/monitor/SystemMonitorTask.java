package com.jgl.bovinishell.core.monitor;

import com.jgl.bovinishell.ssh.SshService;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import javax.swing.*;
import java.io.IOException;
import java.io.InterruptedIOException;
import java.util.HashMap;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * 远程服务器系统性能监控采集任务。
 * <p>
 * 定期通过 SSH 执行标准化轻量采集指令，并解析为结构化的 SystemMetrics 实体对象。
 */
public class SystemMonitorTask implements Runnable {
    public static final String MONITOR_SCRIPT =
            "export LC_ALL=C LANG=C; " +
                    "echo \"===SYS===\"; (cat /etc/os-release 2>/dev/null | grep -i PRETTY_NAME | head -n1 | cut -d= -f2 | tr -d '\"') || uname -snm; " +
                    "echo \"===UP===\"; uptime -p 2>/dev/null || uptime; " +
                    "echo \"===LOAD===\"; cat /proc/loadavg 2>/dev/null; " +
                    "echo \"===MEM===\"; free -m 2>/dev/null; " +
                    "echo \"===DISK===\"; df -h 2>/dev/null; " +
                    "echo \"===NET===\"; cat /proc/net/dev 2>/dev/null | awk '/:/ && !/lo:/ {rx+=$2; tx+=$10} END {print rx, tx}'; " +
                    "echo \"===CPU===\"; top -bn1 2>/dev/null | grep -i \"Cpu(s)\"";

    private static final Logger log = LoggerFactory.getLogger(SystemMonitorTask.class);
    private static final Pattern CPU_IDLE_PATTERN = Pattern.compile("([0-9]+(?:\\.[0-9]+)?)\\s*%?\\s*id", Pattern.CASE_INSENSITIVE);

    private final SshService sshService;
    private final MonitorCallback callback;
    private long lastRxBytes = -1;
    private long lastTxBytes = -1;
    private long lastTimestamp = -1;

    public SystemMonitorTask(SshService sshService, MonitorCallback callback) {
        this.sshService = sshService;
        this.callback = callback;
    }

    /**
     * 同步采集并解析远端服务器的系统性能指标（供 MCP 工具及后台诊断直接调用，不经由 EDT 线程）。
     *
     * @param sshService 活动的 SSH 服务实例
     * @return 解析后的 SystemMetrics 实体
     * @throws IOException 当远程命令执行失败时抛出
     */
    public static SystemMetrics collectSynchronously(SshService sshService) throws IOException {
        SystemMetrics metrics = new SystemMetrics();
        if (sshService == null || !sshService.isConnected()) {
            return metrics;
        }
        String output = sshService.executeRemoteCommand(MONITOR_SCRIPT);
        if (output != null && !output.trim().isEmpty()) {
            new SystemMonitorTask(sshService, null).parseMetrics(output, metrics);
        }
        return metrics;
    }

    @Override
    public void run() {
        if (sshService == null || Thread.currentThread().isInterrupted()) {
            return;
        }
        SystemMetrics metrics = new SystemMetrics();
        boolean cancelled = false;
        try {
            String output = sshService.executeRemoteCommand(MONITOR_SCRIPT);
            if (output != null && !output.trim().isEmpty()) {
                parseMetrics(output, metrics);
            }
        } catch (IOException e) {
            if (Thread.currentThread().isInterrupted()
                    || e instanceof InterruptedIOException
                    || (e.getMessage() != null && e.getMessage().contains("Interrupted"))) {
                cancelled = true;
                Thread.currentThread().interrupt();
                log.debug("远程系统监控采集因会话切换或任务取消而中断: {}", e.getMessage());
            } else {
                log.warn("执行远程系统监控指令时发生 IO 异常: {}", e.getMessage());
            }
        } catch (Exception e) {
            if (Thread.currentThread().isInterrupted()) {
                cancelled = true;
                Thread.currentThread().interrupt();
            } else {
                log.warn("系统性能监控采集解析异常: {}", e.getMessage(), e);
            }
        } finally {
            if (!cancelled && !Thread.currentThread().isInterrupted() && callback != null) {
                SwingUtilities.invokeLater(() -> callback.onMetricsUpdated(metrics));
            }
        }
    }

    private void parseMetrics(String output, SystemMetrics metrics) {
        Map<String, StringBuilder> sections = new HashMap<>();
        String currentSection = null;
        String[] lines = output.split("\\r?\\n");
        for (String line : lines) {
            String trimmed = line.trim();
            if (trimmed.startsWith("===") && trimmed.endsWith("===")) {
                currentSection = trimmed;
                sections.put(currentSection, new StringBuilder());
            } else if (currentSection != null) {
                StringBuilder sb = sections.get(currentSection);
                if (sb.length() > 0) {
                    sb.append("\n");
                }
                sb.append(line);
            }
        }

        // 1. 系统名称
        try {
            String sysStr = getSectionString(sections, "===SYS===");
            if (!sysStr.isEmpty()) {
                metrics.setSystemInfo(sysStr.trim());
            }
        } catch (Exception e) {
            log.debug("解析系统信息异常", e);
        }

        // 2. 运行时间
        try {
            String upStr = getSectionString(sections, "===UP===");
            if (!upStr.isEmpty()) {
                metrics.setUptime(formatUptime(upStr));
            }
        } catch (Exception e) {
            log.debug("解析运行时间异常", e);
        }

        // 3. 系统负载
        try {
            String loadStr = getSectionString(sections, "===LOAD===");
            if (!loadStr.isEmpty()) {
                String[] parts = loadStr.trim().split("\\s+");
                if (parts.length >= 3) {
                    metrics.setLoad(parts[0] + " " + parts[1] + " " + parts[2]);
                } else {
                    metrics.setLoad(loadStr.trim());
                }
            }
        } catch (Exception e) {
            log.debug("解析系统负载异常", e);
        }

        // 4. 内存与交换分区
        try {
            String memStr = getSectionString(sections, "===MEM===");
            if (!memStr.isEmpty()) {
                parseMemSection(memStr, metrics);
            }
        } catch (Exception e) {
            log.debug("解析内存信息异常", e);
        }

        // 5. 磁盘分区与挂载点
        try {
            String diskStr = getSectionString(sections, "===DISK===");
            if (!diskStr.isEmpty()) {
                parseDiskSection(diskStr, metrics);
            }
        } catch (Exception e) {
            log.debug("解析磁盘挂载信息异常", e);
        }

        // 6. 网络吞吐速率
        try {
            String netStr = getSectionString(sections, "===NET===");
            if (!netStr.isEmpty()) {
                parseNetSection(netStr, metrics);
            }
        } catch (Exception e) {
            log.debug("解析网络速率异常", e);
        }

        // 7. CPU 利用率
        try {
            String cpuStr = getSectionString(sections, "===CPU===");
            if (!cpuStr.isEmpty()) {
                parseCpuSection(cpuStr, metrics);
            }
        } catch (Exception e) {
            log.debug("解析 CPU 利用率异常", e);
        }
    }

    private String formatUptime(String raw) {
        if (raw == null || raw.trim().isEmpty()) return "—";
        String s = raw.trim();
        if (s.startsWith("up ")) {
            s = s.substring(3).trim();
        }
        s = s.replaceAll("weeks?", "w")
                .replaceAll("days?", "d")
                .replaceAll("hours?", "h")
                .replaceAll("minutes?", "m")
                .replaceAll("mins?", "m")
                .replaceAll("seconds?", "s")
                .replaceAll("secs?", "s")
                .replaceAll(",", "")
                .replaceAll("\\s+", " ")
                .trim();
        return s.isEmpty() ? "—" : s;
    }

    private String getSectionString(Map<String, StringBuilder> sections, String marker) {
        StringBuilder sb = sections.get(marker);
        return sb != null ? sb.toString() : "";
    }

    private void parseMemSection(String memStr, SystemMetrics metrics) {
        String[] lines = memStr.split("\\r?\\n");
        for (String line : lines) {
            String trimmed = line.trim();
            if (trimmed.toLowerCase().startsWith("mem:")) {
                String[] parts = trimmed.split("\\s+");
                if (parts.length >= 3) {
                    long total = parseLongOrDefault(parts[1], 0L);
                    long used = parseLongOrDefault(parts[2], 0L);
                    if (total > 0) {
                        int usage = (int) Math.round((double) used / total * 100.0);
                        metrics.setMemUsage(Math.clamp(usage, 0, 100));
                        metrics.setMemDetail(formatBytesMb(used) + " / " + formatBytesMb(total));
                    }
                }
            } else if (trimmed.toLowerCase().startsWith("swap:")) {
                String[] parts = trimmed.split("\\s+");
                if (parts.length >= 3) {
                    long total = parseLongOrDefault(parts[1], 0L);
                    long used = parseLongOrDefault(parts[2], 0L);
                    if (total > 0) {
                        int usage = (int) Math.round((double) used / total * 100.0);
                        metrics.setSwapUsage(Math.clamp(usage, 0, 100));
                        metrics.setSwapDetail(formatBytesMb(used) + " / " + formatBytesMb(total));
                    } else {
                        metrics.setSwapUsage(0);
                        metrics.setSwapDetail("0 MB / 0 MB");
                    }
                }
            }
        }
    }

    private String formatBytesMb(long mb) {
        if (mb >= 1024) {
            double gb = mb / 1024.0;
            if (gb == (long) gb) {
                return String.format("%d GB", (long) gb);
            } else {
                return String.format("%.1f GB", gb);
            }
        }
        return mb + " MB";
    }

    private void parseDiskSection(String diskStr, SystemMetrics metrics) {
        String[] lines = diskStr.split("\\r?\\n");
        metrics.getDiskMounts().clear();
        DiskMountInfo rootDisk = null;
        for (String line : lines) {
            String trimmed = line.trim();
            if (trimmed.isEmpty()
                    || trimmed.toLowerCase().startsWith("filesystem")
                    || trimmed.startsWith("文件系统")
                    || trimmed.startsWith("Filesystem")) {
                continue;
            }
            String[] tokens = trimmed.split("\\s+");
            if (tokens.length >= 6) {
                String percentStr = tokens[4].replace("%", "").trim();
                // 校验第 5 列是否为纯数字百分比，过滤非数据行或表头
                int percent;
                try {
                    percent = Integer.parseInt(percentStr);
                } catch (NumberFormatException e) {
                    continue;
                }

                String fs = tokens[0];
                String size = tokens[1];
                String used = tokens[2];
                String avail = tokens[3];
                String mount = tokens[5];

                DiskMountInfo mountInfo = new DiskMountInfo(fs, mount, size, used, avail, percent);
                metrics.getDiskMounts().add(mountInfo);

                if ("/".equals(mount) || rootDisk == null) {
                    rootDisk = mountInfo;
                }
            }
        }

        if (rootDisk != null) {
            metrics.setDiskUsage(rootDisk.getUsePercent());
            metrics.setDiskDetail(rootDisk.getUsedSize() + " / " + rootDisk.getTotalSize());
        }
    }

    private void parseNetSection(String netStr, SystemMetrics metrics) {
        String[] parts = netStr.trim().split("\\s+");
        if (parts.length >= 2) {
            long currentRx = parseLongOrDefault(parts[0], -1L);
            long currentTx = parseLongOrDefault(parts[1], -1L);
            if (currentRx >= 0 && currentTx >= 0) {
                long currentTime = System.currentTimeMillis();
                if (lastTimestamp > 0 && currentTime > lastTimestamp && lastRxBytes >= 0 && lastTxBytes >= 0) {
                    double elapsedSeconds = (currentTime - lastTimestamp) / 1000.0;
                    if (elapsedSeconds > 0) {
                        long rxDiff = currentRx - lastRxBytes;
                        long txDiff = currentTx - lastTxBytes;
                        metrics.setNetRxSpeed(rxDiff > 0 ? (long) (rxDiff / elapsedSeconds) : 0L);
                        metrics.setNetTxSpeed(txDiff > 0 ? (long) (txDiff / elapsedSeconds) : 0L);
                    }
                }
                lastRxBytes = currentRx;
                lastTxBytes = currentTx;
                lastTimestamp = currentTime;
            }
        }
    }

    private void parseCpuSection(String cpuStr, SystemMetrics metrics) {
        Matcher matcher = CPU_IDLE_PATTERN.matcher(cpuStr);
        if (matcher.find()) {
            try {
                double idle = Double.parseDouble(matcher.group(1));
                int cpuUsage = (int) Math.round(100.0 - idle);
                metrics.setCpuUsage(Math.clamp(cpuUsage, 0, 100));
            } catch (NumberFormatException e) {
                metrics.setCpuUsage(0);
            }
        }
    }

    private int parseIntOrDefault(String val, int defaultVal) {
        try {
            return Integer.parseInt(val);
        } catch (Exception e) {
            return defaultVal;
        }
    }

    private long parseLongOrDefault(String val, long defaultVal) {
        try {
            return Long.parseLong(val);
        } catch (Exception e) {
            return defaultVal;
        }
    }

    @FunctionalInterface
    public interface MonitorCallback {
        void onMetricsUpdated(SystemMetrics metrics);
    }
}
