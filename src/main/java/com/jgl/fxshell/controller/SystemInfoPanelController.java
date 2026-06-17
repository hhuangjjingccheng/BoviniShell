package com.jgl.fxshell.controller;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import com.google.common.eventbus.Subscribe;

import com.jgl.fxshell.core.event.SessionSwitchedEvent;
import com.jgl.fxshell.core.EventBusManager;


import com.jgl.fxshell.config.AppConstants;
import com.jgl.fxshell.ssh.SshService;
import com.jgl.fxshell.utils.I18nUtils;
import javafx.application.Platform;
import javafx.beans.property.SimpleStringProperty;
import javafx.collections.FXCollections;
import javafx.collections.ObservableList;
import javafx.fxml.FXML;
import javafx.scene.control.*;
import javafx.scene.input.Clipboard;
import javafx.scene.input.ClipboardContent;
import javafx.scene.paint.Color;
import javafx.scene.shape.Circle;

import java.io.BufferedReader;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.concurrent.Executors;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.TimeUnit;
import com.jgl.fxshell.config.I18nKeys;
import java.util.stream.Collectors;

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
    private static final Logger log = LoggerFactory.getLogger(SystemInfoPanelController.class);


    @FXML private Circle syncStatusDot;
    @FXML private Label ipLabel;
    @FXML private Label osLabel;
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

    @FXML private ProgressBar diskProgress;
    @FXML private Label diskPercentLabel;
    @FXML private Label diskUsageLabel;

    @FXML private TableView<ProcessInfo> processTable;
    @FXML private TableColumn<ProcessInfo, String> pidCol;
    @FXML private TableColumn<ProcessInfo, String> userCol;
    @FXML private TableColumn<ProcessInfo, String> memCol;
    @FXML private TableColumn<ProcessInfo, String> cpuCol;
    @FXML private TableColumn<ProcessInfo, String> cmdCol;

    @FXML private Label uploadSpeedLabel;
    @FXML private Label downloadSpeedLabel;
    @FXML private Label pingLabel;

    /**
     * 表示 currentSshService 的字段。
     */
    private SshService currentSshService;
    /**
     * 表示 scheduler 的字段。
     */
    private ScheduledExecutorService scheduler;
    /**
     * 表示 currentIp 的字段。
     */
    private String currentIp;
    
    // 用于计算网络速度
    /**
     * 表示 lastRxBytes 的字段。
     */
    private long lastRxBytes = -1;
    /**
     * 表示 lastTxBytes 的字段。
     */
    private long lastTxBytes = -1;
    /**
     * 表示 lastNetTime 的字段。
     */
    private long lastNetTime = -1;

    /**
     * 表示 BUNDLE 的字段。
     */
    /**
     * 表示 systemInfoScript 的字段。
     */
    private static String systemInfoScript = "";

    static {
        try (InputStream is = SystemInfoPanelController.class.getResourceAsStream("/scripts/fetch_system_info.sh")) {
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

    private boolean isVisible = false;

    /**
     * 初始化系统信息面板，设置进程表格的列工厂及右键菜单等初始状态。
     */
    public void init() {
        EventBusManager.register(this);
        pidCol.setCellValueFactory(data -> new SimpleStringProperty(data.getValue().getPid()));
        userCol.setCellValueFactory(data -> new SimpleStringProperty(data.getValue().getUser()));
        memCol.setCellValueFactory(data -> new SimpleStringProperty(data.getValue().getMem()));
        cpuCol.setCellValueFactory(data -> new SimpleStringProperty(data.getValue().getCpu()));
        cmdCol.setCellValueFactory(data -> new SimpleStringProperty(data.getValue().getCmd()));

        // 尽可能限制表格宽度，避免出现水平滚动条
        processTable.setColumnResizePolicy(TableView.CONSTRAINED_RESIZE_POLICY);

        // 添加右键菜单：结束进程
        ContextMenu contextMenu = new ContextMenu();
        MenuItem killItem = new MenuItem(I18nUtils.getString(I18nKeys.SYSINFO_MENU_KILL_PROCESS));
        killItem.setOnAction(e -> {
            ProcessInfo selected = processTable.getSelectionModel().getSelectedItem();
            if (selected != null && currentSshService != null) {
                // 弹出二次确认框
                Alert alert = new Alert(Alert.AlertType.CONFIRMATION);
                alert.setTitle(I18nUtils.getString(I18nKeys.SYSINFO_ALERT_KILL_TITLE));
                alert.setHeaderText(I18nUtils.getString(I18nKeys.SYSINFO_ALERT_KILL_HEADER));
                alert.setContentText(I18nUtils.getString(I18nKeys.SYSINFO_ALERT_KILL_CONTENT_PID) + " " + selected.getPid() + "\n" +
                                     I18nUtils.getString(I18nKeys.SYSINFO_ALERT_KILL_CONTENT_CMD) + " " + selected.getCmd());
                
                alert.showAndWait().ifPresent(response -> {
                    if (response == ButtonType.OK) {
                        try {
                            currentSshService.executeRemoteCommand("kill -9 " + selected.getPid());
                            // 立即刷新一下面板
                            fetchSystemInfo();
                        } catch (Exception ex) {
                            log.error("Failed to kill process: " + ex.getMessage());
                        }
                    }
                });
            }
        });
        contextMenu.getItems().add(killItem);
        processTable.setContextMenu(contextMenu);
    }

    /**
     * 启动对远端服务器系统状态的周期性监控轮询。
     * @param sshService 提供 SSH 连接执行命令的服务实例
     * @param ip 当前远端服务器的 IP 地址，用于在面板上显示
     */
    public void startMonitoring(SshService sshService, String ip) {
        stopMonitoring();
        this.currentSshService = sshService;
        this.currentIp = ip;
        
        Platform.runLater(() -> {
            ipLabel.setText(ip != null ? ip : "-");
            if (sshService != null) {
                syncStatusDot.setFill(Color.GREEN);
            } else {
                syncStatusDot.setFill(Color.GRAY);
            }
        });

        if (sshService == null) return;

        lastRxBytes = -1;
        lastTxBytes = -1;
        lastNetTime = -1;

        scheduler = Executors.newSingleThreadScheduledExecutor(r -> {
            Thread t = new Thread(r, "SystemInfo-Monitor");
            t.setDaemon(true);
            return t;
        });

        // 每 3 秒运行一次
        scheduler.scheduleAtFixedRate(this::fetchSystemInfo, 0, 3, TimeUnit.SECONDS);
    }

    /**
     * 停止监控轮询，清理执行器资源并恢复 UI 状态（红点断开）。
     */
    public void stopMonitoring() {
        if (scheduler != null && !scheduler.isShutdown()) {
            scheduler.shutdown(); // Use shutdown() instead of shutdownNow() to prevent interrupting SSH thread
            scheduler = null;
        }
        Platform.runLater(() -> syncStatusDot.setFill(Color.GRAY));
    }

    public void onShow() {
        isVisible = true;
        SessionSwitchedEvent lastEvent = SessionSwitchedEvent.getLastEvent();
        if (lastEvent != null) {
            this.currentSshService = lastEvent.getSshService();
            this.currentIp = lastEvent.getIp();
        }
        startMonitoring(currentSshService, currentIp);
    }

    public void onHide() {
        isVisible = false;
        stopMonitoring();
    }

    @Subscribe
    public void onSessionSwitched(SessionSwitchedEvent event) {
        this.currentSshService = event.getSshService();
        this.currentIp = event.getIp();
        if (isVisible) {
            startMonitoring(currentSshService, currentIp);
        }
    }

    @FXML
    /**
     * 执行 copyIp 相关的操作逻辑。*/
    private void copyIp() {
        if (currentIp != null) {
            Clipboard clipboard = Clipboard.getSystemClipboard();
            ClipboardContent content = new ClipboardContent();
            content.putString(currentIp);
            clipboard.setContent(content);
        }
    }

    /**
     * 执行 fetchSystemInfo 相关的操作逻辑。*/
    private void fetchSystemInfo() {
        if (currentSshService == null || systemInfoScript.isEmpty()) return;
        try {
            // 执行事先从 resources/scripts/fetch_system_info.sh 加载好的组合脚本
            String result = currentSshService.executeRemoteCommand(systemInfoScript);
            parseAndUpdateUI(result);
        } catch (Exception e) {
            log.error("Failed to fetch system info: " + e.getMessage());
            Platform.runLater(() -> syncStatusDot.setFill(Color.RED));
        }
    }

    /**
     * 执行 parseAndUpdateUI 相关的操作逻辑。*/
    private void parseAndUpdateUI(String rawOutput) {
        String[] parts = rawOutput.split("---", -1);
        if (parts.length < 8) return;

        Platform.runLater(() -> {
            try {
                // 0. OS 
                String osName = parts[0].trim();
                if (!osName.isEmpty()) {
                    osLabel.setText(osName);
                }

                // 1. 运行时间
                String[] uptimeTokens = parts[1].trim().split("\\s+");
                if (uptimeTokens.length > 0) {
                    try {
                        double uptimeSec = Double.parseDouble(uptimeTokens[0]);
                        uptimeLabel.setText(formatUptime(uptimeSec));
                    } catch (NumberFormatException ignored) {}
                }

                // 2. 负载
                String[] loadTokens = parts[2].trim().split("\\s+");
                if (loadTokens.length >= 3) {
                    loadLabel.setText(loadTokens[0] + " " + loadTokens[1] + " " + loadTokens[2]);
                }

                // 3. 空闲情况 (Mem/Swap)
                String[] freeLines = parts[3].trim().split("\\n");
                for (String line : freeLines) {
                    String[] tokens = line.trim().split("\\s+");
                    if (tokens.length >= 3) {
                        if (tokens[0].startsWith("Mem")) {
                            long total = Long.parseLong(tokens[1]);
                            long used = Long.parseLong(tokens[2]);
                            updateProgress(memProgress, memPercentLabel, memUsageLabel, used, total, true);
                        } else if (tokens[0].startsWith("Swap")) {
                            long total = Long.parseLong(tokens[1]);
                            long used = Long.parseLong(tokens[2]);
                            updateProgress(swapProgress, swapPercentLabel, swapUsageLabel, used, total, true);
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
                            double pct = (double) usedDiff / totalDiff;
                            updateProgressOnly(cpuProgress, cpuPercentLabel, pct);
                        }
                    }
                    lastCpuTotal = total;
                    lastCpuUsed = used;
                }

                // 5. 磁盘状态 (/)
                String[] diskTokens = parts[5].trim().split("\\s+");
                if (diskTokens.length >= 2) {
                    try {
                        long total = Long.parseLong(diskTokens[0]);
                        long used = Long.parseLong(diskTokens[1]);
                        updateProgress(diskProgress, diskPercentLabel, diskUsageLabel, used, total, false);
                    } catch (NumberFormatException ignored) {}
                }

                // 6. 进程
                String[] psLines = parts[6].trim().split("\\n");
                ObservableList<ProcessInfo> psList = FXCollections.observableArrayList();
                for (String line : psLines) {
                    if (line.trim().isEmpty()) continue;
                    String[] tokens = line.trim().split("\\s+", 5);
                    if (tokens.length >= 5) {
                        psList.add(new ProcessInfo(tokens[0], tokens[1], tokens[2] + "%", tokens[3] + "%", tokens[4]));
                    }
                }
                processTable.setItems(psList);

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
                            downloadSpeedLabel.setText(formatSize(rxSpeed) + "/s");
                            uploadSpeedLabel.setText(formatSize(txSpeed) + "/s");
                        }

                        lastRxBytes = rxBytes;
                        lastTxBytes = txBytes;
                        lastNetTime = now;
                    } catch (NumberFormatException ignored) {}
                }

                syncStatusDot.setFill(Color.GREEN);
            } catch (Exception e) {
                log.error("Parse error: " + e.getMessage());
            }
        });
    }

    /**
     * 表示 lastCpuTotal 的字段。
     */
    private long lastCpuTotal = -1;
    /**
     * 表示 lastCpuUsed 的字段。
     */
    private long lastCpuUsed = -1;

    /**
     * 执行 formatUptime 相关的操作逻辑。*/
    private String formatUptime(double uptimeSec) {
        long sec = (long) uptimeSec;
        long days = sec / 86400;
        long hours = (sec % 86400) / 3600;
        long mins = ((sec % 86400) % 3600) / 60;
        if (days > 0) return days + I18nUtils.getString(I18nKeys.SYSINFO_DAYS) + " " + hours + I18nUtils.getString(I18nKeys.SYSINFO_HOURS);
        if (hours > 0) return hours + I18nUtils.getString(I18nKeys.SYSINFO_HOURS) + " " + mins + I18nUtils.getString(I18nKeys.SYSINFO_MINUTES);
        return mins + I18nUtils.getString(I18nKeys.SYSINFO_MINUTES);
    }

    /**
     * 执行 updateProgressOnly 相关的操作逻辑。*/
    private void updateProgressOnly(ProgressBar bar, Label pctLabel, double pct) {
        bar.setProgress(pct);
        pctLabel.setText(String.format("%.1f%%", pct * 100));
        applyProgressColor(bar, pct);
    }

    /**
     * 执行 updateProgress 相关的操作逻辑。*/
    private void updateProgress(ProgressBar bar, Label pctLabel, Label usageLabel, long used, long total, boolean isMB) {
        if (total == 0) {
            updateProgressOnly(bar, pctLabel, 0);
            usageLabel.setText("0/0");
            return;
        }
        double pct = (double) used / total;
        updateProgressOnly(bar, pctLabel, pct);
        
        if (isMB) {
            usageLabel.setText(formatSizeMB(used) + " / " + formatSizeMB(total));
        } else {
            usageLabel.setText(formatSize(used) + " / " + formatSize(total));
        }
    }

    /**
     * 执行 applyProgressColor 相关的操作逻辑。*/
    private void applyProgressColor(ProgressBar bar, double pct) {
        bar.getStyleClass().removeAll("progress-green", "progress-yellow", "progress-red");
        if (pct >= 0.85) {
            bar.getStyleClass().add("progress-red");
        } else if (pct >= 0.60) {
            bar.getStyleClass().add("progress-yellow");
        } else {
            bar.getStyleClass().add("progress-green");
        }
    }

    /**
     * 执行 formatSizeMB 相关的操作逻辑。*/
    private String formatSizeMB(long mb) {
        if (mb < 1024) return mb + " MB";
        return String.format("%.1f GB", mb / 1024.0);
    }
    
    /**
     * 执行 formatSize 相关的操作逻辑。*/
    private String formatSize(long bytes) {
        if (bytes < 1024) return bytes + " B";
        int z = (63 - Long.numberOfLeadingZeros(bytes)) / 10;
        return String.format("%.1f %sB", (double)bytes / (1L << (z * 10)), " KMGTPE".charAt(z));
    }

    /**
     * ProcessInfo 类
     */
    public static class ProcessInfo {
        /**
         * 表示 pid 的字段。
         */
        private final String pid;
        /**
         * 表示 user 的字段。
         */
        private final String user;
        /**
         * 表示 mem 的字段。
         */
        private final String mem;
        /**
         * 表示 cpu 的字段。
         */
        private final String cpu;
        /**
         * 表示 cmd 的字段。
         */
        private final String cmd;

        /**
         * 构造一个新的 ProcessInfo 实例。*/
        public ProcessInfo(String pid, String user, String mem, String cpu, String cmd) {
            this.pid = pid;
            this.user = user;
            this.mem = mem;
            this.cpu = cpu;
            this.cmd = cmd;
        }

        /**
         * 获取进程的 PID 编号。
         * @return 进程 ID
         */
        public String getPid() { return pid; }
        /**
         * 获取 User 的值。*/
        public String getUser() { return user; }
        /**
         * 获取 Mem 的值。*/
        public String getMem() { return mem; }
        /**
         * 获取 Cpu 的值。*/
        public String getCpu() { return cpu; }
        /**
         * 获取 Cmd 的值。*/
        public String getCmd() { return cmd; }
    }
}
