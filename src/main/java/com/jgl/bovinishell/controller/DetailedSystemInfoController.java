package com.jgl.bovinishell.controller;

import com.jgl.bovinishell.ssh.SshService;
import com.jgl.bovinishell.utils.I18nUtils;
import javafx.application.Platform;
import javafx.beans.property.SimpleStringProperty;
import javafx.collections.FXCollections;
import javafx.collections.ObservableList;
import javafx.fxml.FXML;
import javafx.fxml.FXMLLoader;
import javafx.scene.Node;
import javafx.scene.control.Label;
import javafx.scene.control.ScrollPane;
import javafx.scene.layout.GridPane;
import javafx.scene.layout.VBox;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.io.IOException;
import java.util.concurrent.Executors;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.TimeUnit;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.HashMap;
import java.util.Map;

/**
 * 详细系统信息控制器类 (Detailed System Info Controller)。
 * <p>
 * 负责通过 SSH 连接到远程服务器，定期获取系统的详细信息（操作系统、CPU、内存、网络、磁盘），
 * 并动态更新到 JavaFX 的界面组件上。
 */
public class DetailedSystemInfoController {

    private static final Logger log = LoggerFactory.getLogger(DetailedSystemInfoController.class);


    private final String ip;
    private final SshService sshService;
    private final Node view;
    private ScheduledExecutorService scheduler;

    @FXML private Label osLabel;
    @FXML private Label kernelLabel;
    @FXML private Label kernelVerLabel;
    @FXML private Label archLabel;
    @FXML private Label hostnameLabel;

    @FXML private Label cpuNameLabel;
    @FXML private Label cpuCoresLabel;
    @FXML private Label cpuFreqLabel;
    @FXML private Label cpuCacheLabel;
    @FXML private Label cpuBogoLabel;

    @FXML private Label cpuUser;
    @FXML private Label cpuSys;
    @FXML private Label cpuNice;
    @FXML private Label cpuIdle;
    @FXML private Label cpuIo;
    @FXML private Label cpuIrq;
    @FXML private Label cpuSoft;
    @FXML private Label cpuSteal;

    @FXML private Label memTotal;
    @FXML private Label memUsed;
    @FXML private Label memPercent;
    @FXML private Label memFree;
    @FXML private Label swapTotal;
    @FXML private Label swapUsed;
    @FXML private Label swapPercent;
    @FXML private Label swapFree;

    @FXML private VBox netContainer;
    @FXML private VBox diskContainer;

    @FXML private ScrollPane osScroll;
    @FXML private GridPane osGrid;
    @FXML private ScrollPane cpuParamScroll;
    @FXML private GridPane cpuParamGrid;
    @FXML private ScrollPane cpuUsageScroll;
    @FXML private GridPane cpuUsageGrid;
    @FXML private ScrollPane memScroll;
    @FXML private GridPane memGrid;
    @FXML private ScrollPane netScroll;
    @FXML private ScrollPane diskScroll;

    private Map<String, Long[]> lastNetStats = new HashMap<>();
    private long[] lastCpuStats = null;
    private long lastFetchTime = 0;

    /**
     * 构造一个新的详细系统信息控制器。
     * 加载 FXML 布局并绑定 UI 组件，同时启动定期监控。
     *
     * @param ip 服务器的 IP 地址
     * @param sshService 用于执行远程命令的 SSH 服务实例
     * @throws IOException 如果加载 FXML 布局失败
     */
    public DetailedSystemInfoController(String ip, SshService sshService) throws IOException {
        this.ip = ip;
        this.sshService = sshService;

        FXMLLoader loader = new FXMLLoader(getClass().getResource("/fxml/detailed-system-info.fxml"));
        loader.setController(this);
        loader.setResources(I18nUtils.getBundle());
        this.view = loader.load();

        Platform.runLater(() -> {
            osScroll.minHeightProperty().bind(osGrid.heightProperty().add(16));
            cpuParamScroll.minHeightProperty().bind(cpuParamGrid.heightProperty().add(16));
            cpuUsageScroll.minHeightProperty().bind(cpuUsageGrid.heightProperty().add(16));
            memScroll.minHeightProperty().bind(memGrid.heightProperty().add(16));
            netScroll.minHeightProperty().bind(netContainer.heightProperty().add(16));
            diskScroll.minHeightProperty().bind(diskContainer.heightProperty().add(16));

            osScroll.vvalueProperty().addListener((obs, oldVal, newVal) -> osScroll.setVvalue(0));
            cpuParamScroll.vvalueProperty().addListener((obs, oldVal, newVal) -> cpuParamScroll.setVvalue(0));
            cpuUsageScroll.vvalueProperty().addListener((obs, oldVal, newVal) -> cpuUsageScroll.setVvalue(0));
            memScroll.vvalueProperty().addListener((obs, oldVal, newVal) -> memScroll.setVvalue(0));
            netScroll.vvalueProperty().addListener((obs, oldVal, newVal) -> netScroll.setVvalue(0));
            diskScroll.vvalueProperty().addListener((obs, oldVal, newVal) -> diskScroll.setVvalue(0));
        });

        startMonitoring();
    }

    /**
     * 获取当前控制器的根视图节点。
     *
     * @return 包含系统信息的根节点 (Node)
     */
    public Node getView() {
        return view;
    }

    /**
     * 启动系统状态监控。
     * 启动一个单线程的定时任务，每隔 3 秒执行一次数据拉取。
     */
    public void startMonitoring() {
        scheduler = Executors.newSingleThreadScheduledExecutor();
        scheduler.scheduleAtFixedRate(this::fetchData, 0, 3, TimeUnit.SECONDS);
    }

    /**
     * 停止系统状态监控，并关闭定时任务。
     */
    public void stop() {
        if (scheduler != null && !scheduler.isShutdown()) {
            scheduler.shutdownNow();
        }
    }

    /**
     * 通过 SSH 执行远程命令以抓取系统状态数据，并调用解析方法更新界面。
     */
    private void fetchData() {
        if (sshService == null || sshService.getSession() == null || sshService.getSession().isClosed()) return;

        // 构建聚合命令，一次性获取所有所需信息，减少 SSH 调用开销
        String cmd = "export LC_ALL=C; echo '---OS---'; cat /etc/os-release 2>/dev/null | grep PRETTY_NAME || cat /etc/centos-release 2>/dev/null || cat /etc/redhat-release 2>/dev/null; " +
                "echo '---SYS---'; uname -s; uname -r; uname -m; hostname; " +
                "echo '---CPU---'; cat /proc/cpuinfo | grep -E '^(model name|cpu MHz|cache size|bogomips)' | head -n 4; nproc; " +
                "echo '---STAT---'; cat /proc/stat | grep '^cpu '; " +
                "echo '---FREE---'; free -m; " +
                "echo '---NET---'; cat /proc/net/dev; " +
                "echo '---DISK---'; df -h";
        
        try {
            String output = sshService.executeRemoteCommand(cmd);
            if (output != null) {
                parseAndUpdate(output);
            }
        } catch (Exception e) {
            log.error("Failed to fetch detailed system info", e);
        }
    }

    private void parseAndUpdate(String output) {
        String[] sections = output.split("---[A-Z]+---");
        long currentTime = System.currentTimeMillis();
        long t = lastFetchTime > 0 ? (currentTime - lastFetchTime) / 1000 : 1;
        final long timeDiff = t <= 0 ? 1 : t;
        this.lastFetchTime = currentTime;

        Platform.runLater(() -> {
            try {
                if (output.contains("---OS---")) {
                    String osSec = extractSection(output, "---OS---", "---SYS---").trim();
                    if (osSec.contains("PRETTY_NAME=")) {
                        osLabel.setText(osSec.split("=")[1].replace("\"", ""));
                    } else {
                        osLabel.setText(osSec.split("\n")[0]);
                    }
                }

                if (output.contains("---SYS---")) {
                    String[] sysLines = extractSection(output, "---SYS---", "---CPU---").trim().split("\n");
                    if (sysLines.length >= 4) {
                        kernelLabel.setText(sysLines[0]);
                        kernelVerLabel.setText(sysLines[1]);
                        archLabel.setText(sysLines[2]);
                        hostnameLabel.setText(sysLines[3]);
                    }
                }

                if (output.contains("---CPU---")) {
                    String[] cpuLines = extractSection(output, "---CPU---", "---STAT---").trim().split("\n");
                    String name = "-", freq = "-", cache = "-", bogo = "-", cores = "1";
                    for (String line : cpuLines) {
                        if (line.startsWith("model name")) name = line.split(":")[1].trim();
                        else if (line.startsWith("cpu MHz")) freq = line.split(":")[1].trim() + " MHz";
                        else if (line.startsWith("cache size")) cache = line.split(":")[1].trim();
                        else if (line.startsWith("bogomips")) bogo = line.split(":")[1].trim();
                        else if (line.matches("\\d+")) cores = line;
                    }
                    cpuNameLabel.setText(name);
                    cpuCoresLabel.setText(cores);
                    cpuFreqLabel.setText(freq);
                    cpuCacheLabel.setText(cache);
                    cpuBogoLabel.setText(bogo);
                }

                if (output.contains("---STAT---")) {
                    String statLine = extractSection(output, "---STAT---", "---FREE---").trim();
                    String[] parts = statLine.split("\\s+");
                    if (parts.length >= 9) {
                        long user = Long.parseLong(parts[1]);
                        long nice = Long.parseLong(parts[2]);
                        long sys = Long.parseLong(parts[3]);
                        long idle = Long.parseLong(parts[4]);
                        long io = Long.parseLong(parts[5]);
                        long irq = Long.parseLong(parts[6]);
                        long soft = Long.parseLong(parts[7]);
                        long steal = Long.parseLong(parts[8]);

                        if (lastCpuStats != null) {
                            long dUser = user - lastCpuStats[0];
                            long dNice = nice - lastCpuStats[1];
                            long dSys = sys - lastCpuStats[2];
                            long dIdle = idle - lastCpuStats[3];
                            long dIo = io - lastCpuStats[4];
                            long dIrq = irq - lastCpuStats[5];
                            long dSoft = soft - lastCpuStats[6];
                            long dSteal = steal - lastCpuStats[7];
                            
                            long total = dUser + dNice + dSys + dIdle + dIo + dIrq + dSoft + dSteal;
                            if (total > 0) {
                                cpuUser.setText(String.format("%.1f%%", dUser * 100.0 / total));
                                cpuSys.setText(String.format("%.1f%%", dSys * 100.0 / total));
                                cpuNice.setText(String.format("%.1f%%", dNice * 100.0 / total));
                                cpuIdle.setText(String.format("%.1f%%", dIdle * 100.0 / total));
                                cpuIo.setText(String.format("%.1f%%", dIo * 100.0 / total));
                                cpuIrq.setText(String.format("%.1f%%", dIrq * 100.0 / total));
                                cpuSoft.setText(String.format("%.1f%%", dSoft * 100.0 / total));
                                cpuSteal.setText(String.format("%.1f%%", dSteal * 100.0 / total));
                            }
                        } else {
                            cpuUser.setText("...");
                        }
                        lastCpuStats = new long[]{user, nice, sys, idle, io, irq, soft, steal};
                    }
                }

                if (output.contains("---FREE---")) {
                    String[] freeLines = extractSection(output, "---FREE---", "---NET---").trim().split("\n");
                    for (String line : freeLines) {
                        if (line.startsWith("Mem:")) {
                            String[] p = line.split("\\s+");
                            if (p.length >= 4) {
                                double total = Double.parseDouble(p[1]);
                                double used = Double.parseDouble(p[2]);
                                double free = Double.parseDouble(p[p.length - 1]); // Available or free
                                memTotal.setText(formatMb(total));
                                memUsed.setText(formatMb(used));
                                memFree.setText(formatMb(free));
                                memPercent.setText(String.format("%.1f%%", (used / total) * 100));
                            }
                        } else if (line.startsWith("Swap:")) {
                            String[] p = line.split("\\s+");
                            if (p.length >= 4) {
                                double total = Double.parseDouble(p[1]);
                                double used = Double.parseDouble(p[2]);
                                double free = Double.parseDouble(p[3]);
                                swapTotal.setText(formatMb(total));
                                swapUsed.setText(formatMb(used));
                                swapFree.setText(formatMb(free));
                                if (total > 0) swapPercent.setText(String.format("%.1f%%", (used / total) * 100));
                                else swapPercent.setText("0%");
                            }
                        }
                    }
                }

                if (output.contains("---NET---")) {
                    String[] netLines = extractSection(output, "---NET---", "---DISK---").trim().split("\n");
                    netContainer.getChildren().clear();

                    GridPane header = new GridPane();
                    header.setHgap(30); header.setVgap(8);
                    header.add(createGrayLabel("名称", 120), 0, 0);
                    header.add(createGrayLabel("发送总量", 100), 1, 0);
                    header.add(createGrayLabel("接收总量", 100), 2, 0);
                    header.add(createGrayLabel("实时发送", 100), 3, 0);
                    header.add(createGrayLabel("实时接收", 100), 4, 0);
                    netContainer.getChildren().add(header);
                    
                    for (int i = 2; i < netLines.length; i++) {
                        String line = netLines[i].trim();
                        String[] p = line.split("[:\\s]+");
                        if (p.length >= 9) {
                            String name = p[0];
                            long rx = Long.parseLong(p[1]);
                            long tx = Long.parseLong(p[9]);
                            
                            String rxSpeed = "0 B/s";
                            String txSpeed = "0 B/s";
                            
                            if (lastNetStats.containsKey(name)) {
                                long oldRx = lastNetStats.get(name)[0];
                                long oldTx = lastNetStats.get(name)[1];
                                rxSpeed = formatBytes((rx - oldRx) / timeDiff) + "/s";
                                txSpeed = formatBytes((tx - oldTx) / timeDiff) + "/s";
                            }
                            lastNetStats.put(name, new Long[]{rx, tx});
                            
                            GridPane row = new GridPane();
                            row.setHgap(30); row.setVgap(8);
                            row.add(createWhiteLabel(name, 120), 0, 0);
                            row.add(createWhiteLabel(formatBytes(tx), 100), 1, 0);
                            row.add(createWhiteLabel(formatBytes(rx), 100), 2, 0);
                            row.add(createWhiteLabel(txSpeed, 100), 3, 0);
                            row.add(createWhiteLabel(rxSpeed, 100), 4, 0);
                            netContainer.getChildren().add(row);
                        }
                    }
                }

                if (output.contains("---DISK---")) {
                    String[] diskLines = extractSection(output, "---DISK---", "END_OF_STRING").trim().split("\n");
                    diskContainer.getChildren().clear();

                    GridPane header = new GridPane();
                    header.setHgap(20); header.setVgap(8);
                    header.add(createGrayLabel("文件系统", 150), 0, 0);
                    header.add(createGrayLabel("名称", 120), 1, 0);
                    header.add(createGrayLabel("总大小", 80), 2, 0);
                    header.add(createGrayLabel("已用", 80), 3, 0);
                    header.add(createGrayLabel("可用", 80), 4, 0);
                    header.add(createGrayLabel("使用率", 80), 5, 0);
                    header.add(createGrayLabel("挂载点", 150), 6, 0);
                    diskContainer.getChildren().add(header);

                    for (int i = 1; i < diskLines.length; i++) {
                        String line = diskLines[i].trim();
                        String[] p = line.split("\\s+");
                        if (p.length >= 6) {
                            String fs = p[0];
                            String name = p[0].substring(p[0].lastIndexOf("/") + 1);
                            String size = p[1];
                            String used = p[2];
                            String avail = p[3];
                            String usePercent = p[4];
                            String mount = p[5];
                            
                            GridPane row = new GridPane();
                            row.setHgap(20); row.setVgap(8);
                            row.add(createWhiteLabel(fs, 150), 0, 0);
                            row.add(createWhiteLabel(name, 120), 1, 0);
                            row.add(createWhiteLabel(size, 80), 2, 0);
                            row.add(createWhiteLabel(used, 80), 3, 0);
                            row.add(createWhiteLabel(avail, 80), 4, 0);
                            
                            Label pctLbl = createWhiteLabel(usePercent, 80);
                            try {
                                int pct = Integer.parseInt(usePercent.replace("%", ""));
                                if (pct > 80) pctLbl.setStyle("-fx-text-fill: #ff6b6b; -fx-font-weight: bold;");
                                else if (pct > 60) pctLbl.setStyle("-fx-text-fill: #feca57; -fx-font-weight: bold;");
                            } catch (Exception ignored) {}
                            row.add(pctLbl, 5, 0);
                            
                            row.add(createWhiteLabel(mount, 150), 6, 0);
                            diskContainer.getChildren().add(row);
                        }
                    }
                }
            } catch (Exception e) {
                log.error("Failed to parse detailed system info", e);
            }
        });
    }

    private String extractSection(String output, String start, String end) {
        int s = output.indexOf(start);
        if (s == -1) return "";
        s += start.length();
        if (end.equals("END_OF_STRING")) return output.substring(s);
        int e = output.indexOf(end, s);
        if (e == -1) return output.substring(s);
        return output.substring(s, e);
    }

    private String formatMb(double mb) {
        if (mb > 1024) return String.format("%.1f GB", mb / 1024);
        return String.format("%.0f MB", mb);
    }

    private String formatBytes(long bytes) {
        if (bytes < 1024) return bytes + " B";
        int exp = (int) (Math.log(bytes) / Math.log(1024));
        String pre = "KMGTPE".charAt(exp - 1) + "";
        return String.format("%.1f %sB", bytes / Math.pow(1024, exp), pre);
    }

    private Label createGrayLabel(String text, double width) {
        Label lbl = new Label(text);
        lbl.setStyle("-fx-text-fill: gray;");
        lbl.setPrefWidth(width);
        return lbl;
    }

    private Label createWhiteLabel(String text, double width) {
        Label lbl = new Label(text);
        lbl.setStyle("-fx-text-fill: #ffffff;");
        lbl.setPrefWidth(width);
        return lbl;
    }

    public static class CpuInfo {
        public String name, cores, freq, cache, bogo;
        public CpuInfo(String name, String cores, String freq, String cache, String bogo) {
            this.name = name; this.cores = cores; this.freq = freq; this.cache = cache; this.bogo = bogo;
        }
    }

    public static class NetInfo {
        public String name, tx, rx, txSpeed, rxSpeed;
        public NetInfo(String name, String tx, String rx, String txSpeed, String rxSpeed) {
            this.name = name; this.tx = tx; this.rx = rx; this.txSpeed = txSpeed; this.rxSpeed = rxSpeed;
        }
    }

    public static class DiskInfo {
        public String fs, name, size, used, usePercent, avail, mount;
        public DiskInfo(String fs, String name, String size, String used, String usePercent, String avail, String mount) {
            this.fs = fs; this.name = name; this.size = size; this.used = used; this.usePercent = usePercent; this.avail = avail; this.mount = mount;
        }
    }
}
