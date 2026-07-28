package com.jgl.bovinishell.controller;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import com.jgl.bovinishell.core.event.SessionSwitchedEvent;
import com.jgl.bovinishell.core.EventBusManager;


import com.jgl.bovinishell.config.AppConstants;
import com.jgl.bovinishell.ssh.SshService;
import com.jgl.bovinishell.utils.I18nUtils;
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
import com.jgl.bovinishell.config.I18nKeys;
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
    private SystemMonitorService monitorService = new SystemMonitorService();
    /**
     * 表示 scheduler 的字段。
     */
    
    /**
     * 表示 currentIp 的字段。
     */
    private String currentIp;
    
    // 用于计算网络速度
    /**
     * 表示 lastRxBytes 的字段。
     */
    
    /**
     * 表示 lastTxBytes 的字段。
     */
    
    /**
     * 表示 lastNetTime 的字段。
     */
    

    /**
     * 表示 BUNDLE 的字段。
     */
    
    



    private boolean isVisible = false;

    /**
     * 初始化系统信息面板，设置进程表格的列工厂及右键菜单等初始状态。
     */
    @FXML
    public void openDetailedTab() {
        if (currentSshService != null && currentIp != null) {
            EventBusManager.post(new com.jgl.bovinishell.core.event.OpenDetailedSystemInfoEvent(currentIp, currentSshService));
        }
    }

    public void init() {
        EventBusManager.subscribe(SessionSwitchedEvent.class, this::onSessionSwitched);
        EventBusManager.subscribe(com.jgl.bovinishell.core.event.SshSessionStatusEvent.class, this::onSshSessionStatusChanged);
        pidCol.setCellValueFactory(data -> new SimpleStringProperty(data.getValue().getPid()));
        userCol.setCellValueFactory(data -> new SimpleStringProperty(data.getValue().getUser()));
        memCol.setCellValueFactory(data -> new SimpleStringProperty(data.getValue().getMem()));
        cpuCol.setCellValueFactory(data -> new SimpleStringProperty(data.getValue().getCpu()));
        cpuCol.setCellFactory(createPercentageColorCellFactory());
        cmdCol.setCellValueFactory(data -> new SimpleStringProperty(data.getValue().getCmd()));

        // 移除限制，允许水平滚动
        processTable.setColumnResizePolicy(TableView.UNCONSTRAINED_RESIZE_POLICY);

        // 动态绑定 cmdCol 宽度，使其填满剩余空间，但最小为250，这样就能消除右侧的空白列，同时在窗口变窄时允许水平滚动
        cmdCol.prefWidthProperty().bind(
            javafx.beans.binding.Bindings.max(250.0, 
                processTable.widthProperty()
                    .subtract(pidCol.widthProperty())
                    .subtract(userCol.widthProperty())
                    .subtract(memCol.widthProperty())
                    .subtract(cpuCol.widthProperty())
                    .subtract(2) // 减去边框等细微偏差
            )
        );

        // 添加右键菜单：结束进程
        ContextMenu contextMenu = new ContextMenu();
        MenuItem killItem = new MenuItem(I18nUtils.getString(I18nKeys.SYSINFO_MENU_KILL_PROCESS));
        killItem.setOnAction(e -> {
            ProcessInfo selected = processTable.getSelectionModel().getSelectedItem();
            if (selected != null && currentSshService != null) {
                // 弹出二次确认框
                Alert alert = new Alert(Alert.AlertType.CONFIRMATION);
                com.jgl.bovinishell.utils.ThemeUtils.applyCurrentTheme(alert);
                alert.setTitle(I18nUtils.getString(I18nKeys.SYSINFO_ALERT_KILL_TITLE));
                alert.setHeaderText(I18nUtils.getString(I18nKeys.SYSINFO_ALERT_KILL_HEADER));
                alert.setContentText(I18nUtils.getString(I18nKeys.SYSINFO_ALERT_KILL_CONTENT_PID) + " " + selected.getPid() + "\n" +
                                     I18nUtils.getString(I18nKeys.SYSINFO_ALERT_KILL_CONTENT_CMD) + " " + selected.getCmd());
                
                alert.showAndWait().ifPresent(response -> {
                    if (response == ButtonType.OK) {
                        try {
                            currentSshService.executeRemoteCommand("kill -9 " + selected.getPid());
                            // 立即刷新一下面板
                            monitorService.fetchSystemInfo();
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
     * 通用的带颜色预警的百分比列单元格工厂。
     */
    private javafx.util.Callback<TableColumn<ProcessInfo, String>, TableCell<ProcessInfo, String>> createPercentageColorCellFactory() {
        return column -> new TableCell<ProcessInfo, String>() {
            @Override
            protected void updateItem(String item, boolean empty) {
                super.updateItem(item, empty);
                getStyleClass().removeAll("cell-green", "cell-red");
                if (empty || item == null) {
                    setText(null);
                } else {
                    setText(item);
                    try {
                        double pct = Double.parseDouble(item.replace("%", ""));
                        if (pct >= 60.0) {
                            getStyleClass().add("cell-red");
                        } else {
                            getStyleClass().add("cell-green");
                        }
                    } catch (NumberFormatException e) {
                        // ignore
                    }
                }
            }
        };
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
                syncStatusDot.setFill(Color.web(AppConstants.COLOR_SUCCESS));
            } else {
                syncStatusDot.setFill(Color.GRAY);
            }
        });

        if (sshService == null) return;

        monitorService.startMonitoring(sshService, this::updateUI, this::handleError);
    }

    /**
     * 停止监控轮询，清理执行器资源并恢复 UI 状态（红点断开）。
     */
        public void stopMonitoring() {
        monitorService.stopMonitoring();
        Platform.runLater(() -> syncStatusDot.setFill(Color.GRAY));
    }

    private com.jgl.bovinishell.ssh.SshService getActiveSshService() {
        MainController main = MainController.getInstance();
        if (main != null && main.getTerminalAreaController() != null) {
            javafx.scene.control.TabPane terminalTabPane = main.getTerminalAreaController().getTerminalTabPane();
            if (terminalTabPane != null) {
                javafx.scene.control.Tab selectedTab = terminalTabPane.getSelectionModel().getSelectedItem();
                com.jgl.bovinishell.ssh.JediTerminalWidget widget = com.jgl.bovinishell.controller.TerminalAreaController.getJediTerminalWidget(selectedTab);
                if (widget != null) {
                    return widget.getSshService();
                }
            }
        }
        return null;
    }

    private String getActiveIp() {
        MainController main = MainController.getInstance();
        if (main != null && main.getTerminalAreaController() != null) {
            javafx.scene.control.TabPane terminalTabPane = main.getTerminalAreaController().getTerminalTabPane();
            if (terminalTabPane != null) {
                javafx.scene.control.Tab selectedTab = terminalTabPane.getSelectionModel().getSelectedItem();
                com.jgl.bovinishell.ssh.JediTerminalWidget widget = com.jgl.bovinishell.controller.TerminalAreaController.getJediTerminalWidget(selectedTab);
                if (widget != null) {
                    return widget.getSessionConfig().getHost();
                }
            }
        }
        return null;
    }

    public void onShow() {
        isVisible = true;
        SessionSwitchedEvent lastEvent = SessionSwitchedEvent.getLastEvent();
        if (lastEvent != null && lastEvent.getSshService() != null) {
            this.currentSshService = lastEvent.getSshService();
            this.currentIp = lastEvent.getIp();
        } else {
            this.currentSshService = getActiveSshService();
            this.currentIp = getActiveIp();
        }
        
        startMonitoring(currentSshService, currentIp);
    }

    public void onHide() {
        isVisible = false;
        stopMonitoring();
    }

    public void onSessionSwitched(SessionSwitchedEvent event) {
        this.currentSshService = event.getSshService();
        this.currentIp = event.getIp();
        
        if (this.currentSshService == null) {
            this.currentSshService = getActiveSshService();
            this.currentIp = getActiveIp();
        }

        if (this.currentSshService == null) {
            // 最后一个 Tab 已关闭，停止监控并清除所有状态数据
            stopMonitoring();
            clearUI();
        } else if (isVisible) {
            startMonitoring(currentSshService, currentIp);
        }
    }

    public void onSshSessionStatusChanged(com.jgl.bovinishell.core.event.SshSessionStatusEvent event) {
        if (event.getStatus() == com.jgl.bovinishell.core.event.SshSessionStatusEvent.Status.CONNECTED) {
            if (this.currentSshService == null || (this.currentIp != null && this.currentIp.equals(event.getConfig().getHost()))) {
                this.currentSshService = event.getSshService();
                this.currentIp = event.getConfig().getHost();
                if (isVisible) {
                    startMonitoring(currentSshService, currentIp);
                }
            }
        } else if (event.getStatus() == com.jgl.bovinishell.core.event.SshSessionStatusEvent.Status.DISCONNECTED) {
            if (this.currentSshService == event.getSshService()) {
                stopMonitoring();
                clearUI();
            }
        }
    }

    /**
     * 清除面板上所有运行时数据，恢复初始占位状态。
     * 当最后一个 SSH 会话关闭时调用。
     */
    private void clearUI() {
        Platform.runLater(() -> {
            try {
                ipLabel.setText("-");
                syncStatusDot.setFill(javafx.scene.paint.Color.GRAY);
                osLabel.setText("-");
                uptimeLabel.setText("-");
                loadLabel.setText("-");

                // CPU
                cpuProgress.setProgress(0);
                cpuPercentLabel.setText("0%");

                // 内存
                memProgress.setProgress(0);
                memPercentLabel.setText("0%");
                memUsageLabel.setText("0 / 0");

                // 交换
                swapProgress.setProgress(0);
                swapPercentLabel.setText("0%");
                swapUsageLabel.setText("0 / 0");

                // 磁盘
                diskProgress.setProgress(0);
                diskPercentLabel.setText("0%");
                diskUsageLabel.setText("0 / 0");

                // 进程表
                processTable.getItems().clear();

                // 网络速度
                uploadSpeedLabel.setText("0 B/s");
                downloadSpeedLabel.setText("0 B/s");
                if (pingLabel != null) pingLabel.setText("-");
            } catch (Exception e) {
                log.error("Error clearing UI: " + e.getMessage());
            }
        });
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

    
    private void updateUI(SystemMonitorData data) {
        Platform.runLater(() -> {
            try {
                if (data.getOsName() != null) osLabel.setText(data.getOsName());
                if (data.getUptimeSec() > 0) uptimeLabel.setText(formatUptime(data.getUptimeSec()));
                if (data.getLoad() != null) loadLabel.setText(data.getLoad());
                
                updateProgress(memProgress, memPercentLabel, memUsageLabel, data.getMemUsed(), data.getMemTotal(), true);
                updateProgress(swapProgress, swapPercentLabel, swapUsageLabel, data.getSwapUsed(), data.getSwapTotal(), true);
                updateProgress(diskProgress, diskPercentLabel, diskUsageLabel, data.getDiskUsed(), data.getDiskTotal(), false);
                
                if (data.getCpuPct() >= 0) {
                    updateProgressOnly(cpuProgress, cpuPercentLabel, data.getCpuPct());
                }
                
                if (data.getProcesses() != null) {
                    ProcessInfo selected = processTable.getSelectionModel().getSelectedItem();
                    String selectedPid = selected != null ? selected.getPid() : null;

                    processTable.setItems(FXCollections.observableArrayList(data.getProcesses()));

                    if (selectedPid != null) {
                        for (ProcessInfo p : processTable.getItems()) {
                            if (selectedPid.equals(p.getPid())) {
                                processTable.getSelectionModel().select(p);
                                break;
                            }
                        }
                    }
                }
                
                downloadSpeedLabel.setText(formatSize(data.getRxSpeed()) + "/s");
                uploadSpeedLabel.setText(formatSize(data.getTxSpeed()) + "/s");
                
                syncStatusDot.setFill(Color.web(AppConstants.COLOR_SUCCESS));
            } catch (Exception e) {
                log.error("Error updating UI: " + e.getMessage());
            }
        });
    }

    private void handleError(Exception e) {
        log.error("Failed to fetch system info: " + e.getMessage());
        Platform.runLater(() -> syncStatusDot.setFill(Color.RED));
    }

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
        pctLabel.setText(formatNumber(pct * 100) + "%");
        applyProgressColor(bar, pct);
    }

    /**
     * 执行 updateProgress 相关的操作逻辑。*/
    private void updateProgress(ProgressBar bar, Label pctLabel, Label usageLabel, long used, long total, boolean isMB) {
        if (total == 0) {
            updateProgressOnly(bar, pctLabel, 0);
            usageLabel.setText("0 / 0");
            return;
        }
        double pct = (double) used / total;
        updateProgressOnly(bar, pctLabel, pct);
        
        if (isMB) {
            if (total < 1024) {
                usageLabel.setText(used + " MB / " + total + " MB");
            } else {
                usageLabel.setText(formatNumber(used / 1024.0) + " GB / " + formatNumber(total / 1024.0) + " GB");
            }
        } else {
            if (total < 1024) {
                usageLabel.setText(used + " B / " + total + " B");
            } else {
                int z = (63 - Long.numberOfLeadingZeros(total)) / 10;
                double divisor = (double) (1L << (z * 10));
                String unit = " KMGTPE".charAt(z) + "B";
                usageLabel.setText(formatNumber(used / divisor) + " " + unit + " / " + formatNumber(total / divisor) + " " + unit);
            }
        }
    }

    /**
     * 执行 applyProgressColor 相关的操作逻辑。*/
    private void applyProgressColor(ProgressBar bar, double pct) {
        bar.getStyleClass().removeAll("progress-green", "progress-yellow", "progress-red");
        if (pct >= 0.60) {
            bar.getStyleClass().add("progress-red");
        } else {
            bar.getStyleClass().add("progress-green");
        }
    }

    /**
     * 执行 formatSizeMB 相关的操作逻辑。*/
    private String formatSizeMB(long mb) {
        if (mb < 1024) return mb + " MB";
        return formatNumber(mb / 1024.0) + " GB";
    }
    
    /**
     * 执行 formatSize 相关的操作逻辑。*/
    private String formatSize(long bytes) {
        if (bytes < 1024) return bytes + " B";
        int z = (63 - Long.numberOfLeadingZeros(bytes)) / 10;
        return formatNumber((double)bytes / (1L << (z * 10))) + " " + " KMGTPE".charAt(z) + "B";
    }

    private String formatNumber(double value) {
        double rounded = roundHalfUp(value, 1);
        if (rounded == (long) rounded) {
            return String.valueOf((long) rounded);
        }
        return String.format("%.1f", rounded);
    }

    private double roundHalfUp(double value, int places) {
        if (places < 0) throw new IllegalArgumentException();
        java.math.BigDecimal bd = java.math.BigDecimal.valueOf(value);
        bd = bd.setScale(places, java.math.RoundingMode.HALF_UP);
        return bd.doubleValue();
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
