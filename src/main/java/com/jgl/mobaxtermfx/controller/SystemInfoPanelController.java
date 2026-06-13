package com.jgl.mobaxtermfx.controller;

import com.jgl.mobaxtermfx.ssh.SshService;
import javafx.application.Platform;
import javafx.beans.property.SimpleStringProperty;
import javafx.collections.FXCollections;
import javafx.collections.ObservableList;
import javafx.fxml.FXML;
import javafx.scene.control.*;
import javafx.scene.input.Clipboard;
import javafx.scene.input.ClipboardContent;
import javafx.scene.shape.Circle;

import java.util.concurrent.Executors;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.TimeUnit;
import java.util.Arrays;

/**
 * 1、界面集成：在最右侧边栏增加了电脑图标（systemInfoBtn），并在 main-layout 和 MainController 内部集成了折叠和展示系统监控面板的逻辑，
 * 点击图标即可平滑滑出面板。
 * 2、布局编写：创建了 system-info-panel.fxml 并深度还原了您给出的截图效果（包括 IP、同步小绿点、运行时间、CPU/内存/Swap 进度条和状态标签、
 * 网络监控以及最占资源的十大进程表格）。
 * 3、SSH 与后台轮询机制：在 SshService 底层增加了一个通过当前 SSH 通道直接发包执行 Shell 命令的方法。
 * 然后我在 SystemInfoPanelController 中开启了一个后台定时线程，在监控面板展示时，每隔 3 秒会向服务器发送一段 高集成的超长单行命令，
 * 把 uptime, /proc/loadavg, free -m, ps aux, rx_bytes, tx_bytes 全都抓取下来并计算好增量（比如带宽速率和真实的 CPU 占用等），
 * 最后呈现在 UI 上。
 * 4、自定义样式：在 styles.css 中加入了对应的色彩规则（比如橙色内存进度条、红色交换空间进度条），让它看上去和 FinalShell 一致。
 */
public class SystemInfoPanelController {

    @FXML private Circle syncStatusDot;
    @FXML private Label ipLabel;
    @FXML private Label uptimeLabel;
    @FXML private Label loadLabel;
    
    @FXML private ProgressBar cpuProgress;
    @FXML private Label cpuPercentLabel;
    
    @FXML private ProgressBar memProgress;
    @FXML private Label memPercentLabel;
    @FXML private Label memUsageLabel;
    
    @FXML private ProgressBar swapProgress;
    @FXML private Label swapPercentLabel;
    @FXML private Label swapUsageLabel;

    @FXML private TableView<ProcessInfo> processTable;
    @FXML private TableColumn<ProcessInfo, String> memCol;
    @FXML private TableColumn<ProcessInfo, String> cpuCol;
    @FXML private TableColumn<ProcessInfo, String> cmdCol;

    @FXML private Label uploadSpeedLabel;
    @FXML private Label downloadSpeedLabel;
    @FXML private Label pingLabel;

    private SshService currentSshService;
    private ScheduledExecutorService scheduler;
    private String currentIp;
    
    // For calculating network speed
    private long lastRxBytes = -1;
    private long lastTxBytes = -1;
    private long lastNetTime = -1;

    public void init() {
        memCol.setCellValueFactory(data -> new SimpleStringProperty(data.getValue().getMem()));
        cpuCol.setCellValueFactory(data -> new SimpleStringProperty(data.getValue().getCpu()));
        cmdCol.setCellValueFactory(data -> new SimpleStringProperty(data.getValue().getCmd()));

        // Make table constrained to avoid horizontal scrollbar if possible
        processTable.setColumnResizePolicy(TableView.CONSTRAINED_RESIZE_POLICY);
    }

    public void startMonitoring(SshService sshService, String ip) {
        stopMonitoring();
        this.currentSshService = sshService;
        this.currentIp = ip;
        
        Platform.runLater(() -> {
            ipLabel.setText(ip != null ? ip : "-");
            syncStatusDot.setFill(javafx.scene.paint.Color.GREEN);
        });

        lastRxBytes = -1;
        lastTxBytes = -1;
        lastNetTime = -1;

        scheduler = Executors.newSingleThreadScheduledExecutor(r -> {
            Thread t = new Thread(r, "SystemInfo-Monitor");
            t.setDaemon(true);
            return t;
        });

        // Run every 3 seconds
        scheduler.scheduleAtFixedRate(this::fetchSystemInfo, 0, 3, TimeUnit.SECONDS);
    }

    public void stopMonitoring() {
        if (scheduler != null && !scheduler.isShutdown()) {
            scheduler.shutdownNow();
            scheduler = null;
        }
        Platform.runLater(() -> syncStatusDot.setFill(javafx.scene.paint.Color.GRAY));
    }

    @FXML
    private void copyIp() {
        if (currentIp != null) {
            Clipboard clipboard = Clipboard.getSystemClipboard();
            ClipboardContent content = new ClipboardContent();
            content.putString(currentIp);
            clipboard.setContent(content);
        }
    }

    private void fetchSystemInfo() {
        if (currentSshService == null) return;
        try {
            // A combined script to fetch: Uptime, Load, free (mem/swap), cpu usage, top processes, network
            String script = 
                "cat /proc/uptime; echo '---'; " +
                "cat /proc/loadavg; echo '---'; " +
                "free -m; echo '---'; " +
                "grep 'cpu ' /proc/stat; echo '---'; " +
                "ps aux --sort=-%mem | awk 'NR<=10 {print $4, $3, $11}' | tail -n +2; echo '---'; " +
                "cat /sys/class/net/*/statistics/rx_bytes | awk '{s+=$1} END {print s}'; " +
                "cat /sys/class/net/*/statistics/tx_bytes | awk '{s+=$1} END {print s}'";

            String result = currentSshService.executeRemoteCommand(script);
            parseAndUpdateUI(result);
        } catch (Exception e) {
            System.err.println("Failed to fetch system info: " + e.getMessage());
            Platform.runLater(() -> syncStatusDot.setFill(javafx.scene.paint.Color.RED));
        }
    }

    private void parseAndUpdateUI(String rawOutput) {
        String[] parts = rawOutput.split("---");
        if (parts.length < 6) return;

        Platform.runLater(() -> {
            try {
                // 1. Uptime (e.g. 12345.67 23456.78)
                String[] uptimeTokens = parts[0].trim().split("\\s+");
                if (uptimeTokens.length > 0) {
                    double uptimeSec = Double.parseDouble(uptimeTokens[0]);
                    uptimeLabel.setText(formatUptime(uptimeSec));
                }

                // 2. Load
                String[] loadTokens = parts[1].trim().split("\\s+");
                if (loadTokens.length >= 3) {
                    loadLabel.setText(loadTokens[0] + " " + loadTokens[1] + " " + loadTokens[2]);
                }

                // 3. Free (Mem/Swap)
                String[] freeLines = parts[2].trim().split("\\n");
                for (String line : freeLines) {
                    String[] tokens = line.trim().split("\\s+");
                    if (tokens.length >= 3) {
                        if (tokens[0].startsWith("Mem")) {
                            long total = Long.parseLong(tokens[1]);
                            long used = Long.parseLong(tokens[2]);
                            updateProgress(memProgress, memPercentLabel, memUsageLabel, used, total);
                        } else if (tokens[0].startsWith("Swap")) {
                            long total = Long.parseLong(tokens[1]);
                            long used = Long.parseLong(tokens[2]);
                            updateProgress(swapProgress, swapPercentLabel, swapUsageLabel, used, total);
                        }
                    }
                }

                // 4. CPU stat
                // cpu  user nice system idle iowait irq softirq steal guest guest_nice
                String[] cpuTokens = parts[3].trim().split("\\s+");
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
                    long virtualAll = 0; // ignore guest for simplicity
                    long total = user + nice + systemAll + idleAll + virtualAll;
                    long used = total - idleAll;

                    // calculate delta
                    if (lastCpuTotal > 0) {
                        long totalDiff = total - lastCpuTotal;
                        long usedDiff = used - lastCpuUsed;
                        if (totalDiff > 0) {
                            double pct = (double) usedDiff / totalDiff;
                            cpuProgress.setProgress(pct);
                            cpuPercentLabel.setText(String.format("%.1f%%", pct * 100));
                        }
                    }
                    lastCpuTotal = total;
                    lastCpuUsed = used;
                }

                // 5. Processes
                String[] psLines = parts[4].trim().split("\\n");
                ObservableList<ProcessInfo> psList = FXCollections.observableArrayList();
                for (String line : psLines) {
                    if (line.trim().isEmpty()) continue;
                    String[] tokens = line.trim().split("\\s+", 3);
                    if (tokens.length == 3) {
                        psList.add(new ProcessInfo(tokens[0] + "%", tokens[1] + "%", tokens[2]));
                    }
                }
                processTable.setItems(psList);

                // 6. Network
                String[] netLines = parts[5].trim().split("\\n");
                if (netLines.length >= 2) {
                    long rxBytes = Long.parseLong(netLines[0].trim());
                    long txBytes = Long.parseLong(netLines[1].trim());
                    long now = System.currentTimeMillis();

                    if (lastRxBytes >= 0 && lastNetTime > 0) {
                        double seconds = (now - lastNetTime) / 1000.0;
                        long rxSpeed = (long) ((rxBytes - lastRxBytes) / seconds);
                        long txSpeed = (long) ((txBytes - lastTxBytes) / seconds);
                        downloadSpeedLabel.setText(formatSize(rxSpeed) + "/s");
                        uploadSpeedLabel.setText(formatSize(txSpeed) + "/s");
                    }

                    lastRxBytes = rxBytes;
                    lastTxBytes = txBytes;
                    lastNetTime = now;
                }

                syncStatusDot.setFill(javafx.scene.paint.Color.GREEN);
            } catch (Exception e) {
                System.err.println("Parse error: " + e.getMessage());
            }
        });
    }

    private long lastCpuTotal = -1;
    private long lastCpuUsed = -1;

    private String formatUptime(double uptimeSec) {
        long sec = (long) uptimeSec;
        long days = sec / 86400;
        long hours = (sec % 86400) / 3600;
        long mins = ((sec % 86400) % 3600) / 60;
        if (days > 0) return days + "天 " + hours + "小时";
        if (hours > 0) return hours + "小时 " + mins + "分钟";
        return mins + "分钟";
    }

    private void updateProgress(ProgressBar bar, Label pctLabel, Label usageLabel, long used, long total) {
        if (total == 0) {
            bar.setProgress(0);
            pctLabel.setText("0%");
            usageLabel.setText("0/0");
            return;
        }
        double pct = (double) used / total;
        bar.setProgress(pct);
        pctLabel.setText(String.format("%.1f%%", pct * 100));
        
        // Convert MB to appropriate format
        usageLabel.setText(formatSizeMB(used) + " / " + formatSizeMB(total));
    }

    private String formatSizeMB(long mb) {
        if (mb < 1024) return mb + " MB";
        return String.format("%.1f GB", mb / 1024.0);
    }
    
    private String formatSize(long bytes) {
        if (bytes < 1024) return bytes + " B";
        int z = (63 - Long.numberOfLeadingZeros(bytes)) / 10;
        return String.format("%.1f %sB", (double)bytes / (1L << (z * 10)), " KMGTPE".charAt(z));
    }

    public static class ProcessInfo {
        private final String mem;
        private final String cpu;
        private final String cmd;

        public ProcessInfo(String mem, String cpu, String cmd) {
            this.mem = mem;
            this.cpu = cpu;
            this.cmd = cmd;
        }

        public String getMem() { return mem; }
        public String getCpu() { return cpu; }
        public String getCmd() { return cmd; }
    }
}
