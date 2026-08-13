package com.jgl.bovinishell.core.monitor;

import com.jgl.bovinishell.ssh.SshService;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import javax.swing.SwingUtilities;
import java.io.IOException;
import java.util.HashMap;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Task for fetching and parsing system performance metrics from a remote server via SSH.
 */
public class SystemMonitorTask implements Runnable {
    private static final Logger log = LoggerFactory.getLogger(SystemMonitorTask.class);

    public static final String MONITOR_SCRIPT =
            "echo \"===SYS===\"; uname -snm; " +
            "echo \"===UP===\"; uptime -p 2>/dev/null || uptime; " +
            "echo \"===LOAD===\"; cat /proc/loadavg 2>/dev/null; " +
            "echo \"===MEM===\"; free -m 2>/dev/null; " +
            "echo \"===DISK===\"; df -h / 2>/dev/null; " +
            "echo \"===NET===\"; cat /proc/net/dev 2>/dev/null | awk '/:/ && !/lo:/ {rx+=$2; tx+=$10} END {print rx, tx}'; " +
            "echo \"===CPU===\"; top -bn1 2>/dev/null | grep -i \"Cpu(s)\"";

    private static final Pattern CPU_IDLE_PATTERN = Pattern.compile("([0-9]+(?:\\.[0-9]+)?)\\s*%?\\s*id", Pattern.CASE_INSENSITIVE);

    @FunctionalInterface
    public interface MonitorCallback {
        void onMetricsUpdated(SystemMetrics metrics);
    }

    private final SshService sshService;
    private final MonitorCallback callback;

    private long lastRxBytes = -1;
    private long lastTxBytes = -1;
    private long lastTimestamp = -1;

    public SystemMonitorTask(SshService sshService, MonitorCallback callback) {
        this.sshService = sshService;
        this.callback = callback;
    }

    @Override
    public void run() {
        if (sshService == null) {
            return;
        }

        SystemMetrics metrics = new SystemMetrics();
        try {
            String output = sshService.executeRemoteCommand(MONITOR_SCRIPT);
            if (output != null && !output.trim().isEmpty()) {
                parseMetrics(output, metrics);
            }
        } catch (IOException e) {
            log.warn("IOException occurred while executing remote monitor command: {}", e.getMessage());
        } catch (Exception e) {
            log.warn("Unexpected error during system metrics monitoring: {}", e.getMessage(), e);
        } finally {
            if (callback != null) {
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

        // 1. SYS
        try {
            String sysStr = getSectionString(sections, "===SYS===");
            if (!sysStr.isEmpty()) {
                metrics.setSystemInfo(sysStr.trim());
            }
        } catch (Exception e) {
            log.debug("Error parsing SYS section", e);
        }

        // 2. UP
        try {
            String upStr = getSectionString(sections, "===UP===");
            if (!upStr.isEmpty()) {
                metrics.setUptime(upStr.trim());
            }
        } catch (Exception e) {
            log.debug("Error parsing UP section", e);
        }

        // 3. LOAD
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
            log.debug("Error parsing LOAD section", e);
        }

        // 4. MEM
        try {
            String memStr = getSectionString(sections, "===MEM===");
            if (!memStr.isEmpty()) {
                parseMemSection(memStr, metrics);
            }
        } catch (Exception e) {
            log.debug("Error parsing MEM section", e);
        }

        // 5. DISK
        try {
            String diskStr = getSectionString(sections, "===DISK===");
            if (!diskStr.isEmpty()) {
                parseDiskSection(diskStr, metrics);
            }
        } catch (Exception e) {
            log.debug("Error parsing DISK section", e);
        }

        // 6. NET
        try {
            String netStr = getSectionString(sections, "===NET===");
            if (!netStr.isEmpty()) {
                parseNetSection(netStr, metrics);
            }
        } catch (Exception e) {
            log.debug("Error parsing NET section", e);
        }

        // 7. CPU
        try {
            String cpuStr = getSectionString(sections, "===CPU===");
            if (!cpuStr.isEmpty()) {
                parseCpuSection(cpuStr, metrics);
            }
        } catch (Exception e) {
            log.debug("Error parsing CPU section", e);
        }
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
                        metrics.setMemUsage(Math.min(100, Math.max(0, usage)));
                        metrics.setMemDetail(used + "M / " + total + "M");
                    }
                }
            } else if (trimmed.toLowerCase().startsWith("swap:")) {
                String[] parts = trimmed.split("\\s+");
                if (parts.length >= 3) {
                    long total = parseLongOrDefault(parts[1], 0L);
                    long used = parseLongOrDefault(parts[2], 0L);
                    if (total > 0) {
                        int usage = (int) Math.round((double) used / total * 100.0);
                        metrics.setSwapUsage(Math.min(100, Math.max(0, usage)));
                        metrics.setSwapDetail(used + "M / " + total + "M");
                    } else {
                        metrics.setSwapUsage(0);
                        metrics.setSwapDetail("0M / 0M");
                    }
                }
            }
        }
    }

    private void parseDiskSection(String diskStr, SystemMetrics metrics) {
        String[] lines = diskStr.split("\\r?\\n");
        for (String line : lines) {
            String trimmed = line.trim();
            if (trimmed.toLowerCase().startsWith("filesystem") || trimmed.isEmpty()) {
                continue;
            }
            String[] tokens = trimmed.split("\\s+");
            int percentIdx = -1;
            for (int i = 0; i < tokens.length; i++) {
                if (tokens[i].endsWith("%")) {
                    percentIdx = i;
                    break;
                }
            }
            if (percentIdx >= 0) {
                String usageStr = tokens[percentIdx].replace("%", "").trim();
                int usage = parseIntOrDefault(usageStr, 0);
                metrics.setDiskUsage(Math.min(100, Math.max(0, usage)));

                if (percentIdx >= 3) {
                    String size = tokens[percentIdx - 3];
                    String used = tokens[percentIdx - 2];
                    metrics.setDiskDetail(used + " / " + size);
                } else if (tokens.length >= 3) {
                    metrics.setDiskDetail(tokens[2] + " / " + tokens[1]);
                }
                break;
            } else if (tokens.length >= 5) {
                int usage = parseIntOrDefault(tokens[4].replace("%", "").trim(), 0);
                metrics.setDiskUsage(Math.min(100, Math.max(0, usage)));
                metrics.setDiskDetail(tokens[2] + " / " + tokens[1]);
                break;
            }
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
                metrics.setCpuUsage(Math.min(100, Math.max(0, cpuUsage)));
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
}
