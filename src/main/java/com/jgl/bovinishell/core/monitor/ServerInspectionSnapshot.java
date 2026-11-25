package com.jgl.bovinishell.core.monitor;

import com.google.gson.GsonBuilder;

import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Locale;

/**
 * 资深运维服务器深度巡检快照实体 (ServerInspectionSnapshot)。
 * <p>
 * 汇总单次只读 SSH 采集的 6 大生产排障维度数据：
 * <ol>
 *   <li>主机硬件、系统基线、CPU 细分占比（us/sy/wa/id/st）、内存/Swap 构成与进程状态统计；</li>
 *   <li>Top CPU / Top 内存 / 异常状态（Zombie、D 不可中断）进程清单；</li>
 *   <li>物理块设备（SSD/HDD）、文件系统与 Inode 水位、磁盘 I/O 吞吐；</li>
 *   <li>全网卡流量与丢包错误、路由 DNS、TCP 状态机分布与监听端口进程映射；</li>
 *   <li>Systemd 失败/活跃服务、Docker/Containerd 容器、JVM 进程、GPU 与定时任务；</li>
 *   <li>文件句柄水位、核心内核 sysctl 参数、防火墙/SELinux、OOM Killer 与内核错误日志。</li>
 * </ol>
 */
public class ServerInspectionSnapshot {

    public enum AlertSeverity {
        CRITICAL, WARNING, INFO
    }

    public record HealthAlert(
            AlertSeverity severity,
            String category,
            String title,
            String detail,
            String suggestedCommand
    ) {
    }

    public record ProcessEntry(
            int pid,
            int ppid,
            String user,
            String state,
            double cpuPct,
            double memPct,
            double rssMb,
            double vszMb,
            String elapsed,
            String command
    ) {
    }

    public record DiskUsageEntry(
            String filesystem,
            String fsType,
            String size,
            String used,
            String avail,
            int usePct,
            String mountPoint,
            String inodesTotal,
            String inodesUsed,
            String inodesAvail,
            int inodeUsePct,
            boolean virtualFs
    ) {
    }

    public record BlockDeviceEntry(
            String name,
            String type,
            String size,
            String fsType,
            String mountPoint,
            String model,
            String mediaType
    ) {
    }

    public record DiskIoEntry(
            String device,
            long readsCompleted,
            long writesCompleted,
            double readMb,
            double writeMb,
            long ioInProgress
    ) {
    }

    public record NetworkInterfaceEntry(
            String name,
            String state,
            String mtu,
            String mac,
            String ipv4,
            String ipv6,
            double rxMb,
            double txMb,
            long rxErrors,
            long txErrors,
            long rxDropped,
            long txDropped
    ) {
    }

    public record TcpStateSummary(
            int established,
            int timeWait,
            int closeWait,
            int listen,
            int synRecv,
            int finWait1,
            int finWait2,
            int other,
            int total
    ) {
        public static TcpStateSummary empty() {
            return new TcpStateSummary(0, 0, 0, 0, 0, 0, 0, 0, 0);
        }
    }

    public record ListeningPortEntry(
            String protocol,
            String localAddress,
            String port,
            String state,
            String pid,
            String processName
    ) {
    }

    public record SystemdServiceEntry(
            String unit,
            String loadState,
            String activeState,
            String subState,
            String description
    ) {
    }

    public record ContainerEntry(
            String runtime,
            String id,
            String name,
            String image,
            String status,
            String ports
    ) {
    }

    public record JvmProcessEntry(
            String pid,
            String mainClass,
            String args
    ) {
    }

    public record GpuEntry(
            String index,
            String name,
            int utilPct,
            double memUsedMb,
            double memTotalMb,
            int tempC,
            String powerDraw
    ) {
    }

    // 采集元信息
    private String hostIp = "";
    private String collectedAt = LocalDateTime.now().format(DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss"));
    private long collectDurationMs = 0L;

    // 1. 主机与硬件基线
    private String hostname = "—";
    private String osPrettyName = "—";
    private String kernelVersion = "—";
    private String architecture = "—";
    private String virtualization = "—";
    private String uptimePretty = "—";
    private String bootTime = "—";
    private String timezone = "—";
    private String ntpStatus = "—";
    private String currentUser = "—";
    private String loggedInUsers = "—";

    private String cpuModel = "—";
    private int physicalSockets = 0;
    private int physicalCores = 0;
    private int logicalCores = 0;
    private String cpuMhz = "—";
    private double load1 = 0.0;
    private double load5 = 0.0;
    private double load15 = 0.0;

    private double cpuUserPct = 0.0;
    private double cpuSysPct = 0.0;
    private double cpuIowaitPct = 0.0;
    private double cpuIdlePct = 100.0;
    private double cpuStealPct = 0.0;
    private double cpuUsedPct = 0.0;

    private long memTotalMb = 0L;
    private long memUsedMb = 0L;
    private long memAvailableMb = 0L;
    private long memBuffersMb = 0L;
    private long memCachedMb = 0L;
    private long memSlabMb = 0L;
    private double memUsedPct = 0.0;

    private long swapTotalMb = 0L;
    private long swapUsedMb = 0L;
    private long swapFreeMb = 0L;
    private double swapUsedPct = 0.0;

    private int totalProcesses = 0;
    private int runningProcesses = 0;
    private int zombieProcesses = 0;
    private int uninterruptibleProcesses = 0;

    // 2. 进程榜单
    private final List<ProcessEntry> topCpuProcesses = new ArrayList<>();
    private final List<ProcessEntry> topMemProcesses = new ArrayList<>();
    private final List<ProcessEntry> abnormalProcesses = new ArrayList<>();

    // 3. 存储与 I/O
    private final List<DiskUsageEntry> diskUsages = new ArrayList<>();
    private final List<BlockDeviceEntry> blockDevices = new ArrayList<>();
    private final List<DiskIoEntry> diskIos = new ArrayList<>();

    // 4. 网络与 Socket
    private final List<NetworkInterfaceEntry> networkInterfaces = new ArrayList<>();
    private TcpStateSummary tcpStates = TcpStateSummary.empty();
    private final List<ListeningPortEntry> listeningPorts = new ArrayList<>();
    private String defaultRoute = "—";
    private final List<String> dnsServers = new ArrayList<>();

    // 5. 服务、容器与运行时
    private final List<SystemdServiceEntry> failedServices = new ArrayList<>();
    private final List<SystemdServiceEntry> activeServices = new ArrayList<>();
    private final List<ContainerEntry> containers = new ArrayList<>();
    private final List<JvmProcessEntry> jvmProcesses = new ArrayList<>();
    private final List<GpuEntry> gpus = new ArrayList<>();
    private String cronSummary = "";

    // 6. 内核、句柄与安全巡检
    private long openFileHandles = 0L;
    private long maxFileHandles = 0L;
    private String ulimitNofile = "—";
    private String ulimitNproc = "—";
    private String somaxconn = "—";
    private String swappiness = "—";
    private String ipLocalPortRange = "—";
    private String tcpTwReuse = "—";
    private String overcommitMemory = "—";
    private String selinuxStatus = "—";
    private String firewallStatus = "—";
    private int sshFailedLoginCount = 0;
    private final List<String> oomEvents = new ArrayList<>();
    private final List<String> kernelErrors = new ArrayList<>();
    private final List<String> recentLogins = new ArrayList<>();

    // 7. 自动健康诊断告警
    private final List<HealthAlert> healthAlerts = new ArrayList<>();

    /**
     * 基于所有采集到的指标自动执行资深运维基线健康诊断，产出分层告警与排障建议命令。
     */
    public void evaluateHealthAlerts() {
        healthAlerts.clear();

        if (logicalCores > 0 && load1 > logicalCores * 1.5) {
            healthAlerts.add(new HealthAlert(
                    load1 > logicalCores * 2.5 ? AlertSeverity.CRITICAL : AlertSeverity.WARNING,
                    "CPU / 负载",
                    String.format(Locale.ROOT, "1 分钟负载过高 (%.2f / %d 核)", load1, logicalCores),
                    String.format(Locale.ROOT, "当前 Load1=%.2f, Load5=%.2f, Load15=%.2f，超过逻辑核数 1.5 倍", load1, load5, load15),
                    "vmstat 1 5"
            ));
        }
        if (cpuIowaitPct >= 20.0) {
            healthAlerts.add(new HealthAlert(
                    cpuIowaitPct >= 40.0 ? AlertSeverity.CRITICAL : AlertSeverity.WARNING,
                    "CPU / I/O",
                    String.format(Locale.ROOT, "CPU I/O Wait 偏高 (%.1f%%)", cpuIowaitPct),
                    "大量 CPU 时间处于磁盘/存储等待，建议排查高读写进程与磁盘队列延迟",
                    "iostat -xz 1 3 2>/dev/null || iotop -bo -n 3 2>/dev/null || vmstat 1 5"
            ));
        }
        if (cpuStealPct >= 10.0) {
            healthAlerts.add(new HealthAlert(
                    AlertSeverity.WARNING,
                    "虚拟化 / CPU",
                    String.format(Locale.ROOT, "检测到云主机 CPU Steal (%.1f%%)", cpuStealPct),
                    "宿主机存在 CPU 争抢超售，可能引起业务响应抖动",
                    "mpstat -P ALL 1 3 2>/dev/null || top -bn1 | head -n 10"
            ));
        }
        if (memTotalMb > 0 && memUsedPct >= 88.0) {
            healthAlerts.add(new HealthAlert(
                    memUsedPct >= 95.0 ? AlertSeverity.CRITICAL : AlertSeverity.WARNING,
                    "内存",
                    String.format(Locale.ROOT, "物理内存使用率告警 (%.1f%%)", memUsedPct),
                    String.format(Locale.ROOT, "可用内存仅剩 %d MB / 总计 %d MB", memAvailableMb, memTotalMb),
                    "ps aux --sort=-%mem | head -n 20"
            ));
        }
        if (swapTotalMb > 0 && swapUsedPct >= 85.0) {
            healthAlerts.add(new HealthAlert(
                    swapUsedPct >= 95.0 ? AlertSeverity.CRITICAL : AlertSeverity.WARNING,
                    "Swap",
                    String.format(Locale.ROOT, "Swap 交换分区耗尽风险 (%.1f%%)", swapUsedPct),
                    String.format(Locale.ROOT, "已用 %d MB / 总计 %d MB，持续换页将严重拖慢服务响应", swapUsedMb, swapTotalMb),
                    "for f in /proc/[0-9]*/status; do awk '/VmSwap|Name/{printf $2 \" \"}END{print \"\"}' \"$f\" 2>/dev/null; done | sort -k2 -nr | head -n 15"
            ));
        }
        if (zombieProcesses > 0) {
            healthAlerts.add(new HealthAlert(
                    zombieProcesses >= 10 ? AlertSeverity.CRITICAL : AlertSeverity.WARNING,
                    "进程",
                    "存在 " + zombieProcesses + " 个僵尸进程 (Z)",
                    "父进程未正确回收已退出子进程，可能造成 PID 资源泄漏",
                    "ps -eo pid,ppid,stat,user,comm | awk '$3 ~ /Z/'"
            ));
        }
        if (uninterruptibleProcesses >= 3) {
            healthAlerts.add(new HealthAlert(
                    AlertSeverity.WARNING,
                    "进程",
                    "存在 " + uninterruptibleProcesses + " 个不可中断睡眠进程 (D 状态)",
                    "通常由磁盘 I/O 挂死、NFS 断连或内核锁竞争引起",
                    "ps -eo pid,stat,wchan:32,comm | awk '$2 ~ /D/'"
            ));
        }
        for (DiskUsageEntry d : diskUsages) {
            if (d.virtualFs()) {
                continue;
            }
            if (d.usePct() >= 85) {
                healthAlerts.add(new HealthAlert(
                        d.usePct() >= 95 ? AlertSeverity.CRITICAL : AlertSeverity.WARNING,
                        "存储空间",
                        String.format(Locale.ROOT, "挂载点 %s 空间使用率达 %d%%", d.mountPoint(), d.usePct()),
                        String.format(Locale.ROOT, "设备 %s（已用 %s / 总计 %s，可用 %s）", d.filesystem(), d.used(), d.size(), d.avail()),
                        "du -shx " + quoteMount(d.mountPoint()) + "/* 2>/dev/null | sort -hr | head -n 20"
                ));
            }
            if (d.inodeUsePct() >= 85) {
                healthAlerts.add(new HealthAlert(
                        d.inodeUsePct() >= 95 ? AlertSeverity.CRITICAL : AlertSeverity.WARNING,
                        "Inode 耗尽",
                        String.format(Locale.ROOT, "挂载点 %s Inode 使用率达 %d%%", d.mountPoint(), d.inodeUsePct()),
                        String.format(Locale.ROOT, "已用 Inode %s / %s，小文件堆积会导致「磁盘未满但无法写入」", d.inodesUsed(), d.inodesTotal()),
                        "find " + quoteMount(d.mountPoint()) + " -xdev -printf '%h\\n' 2>/dev/null | sort | uniq -c | sort -nr | head -n 15"
                ));
            }
        }
        if (tcpStates.closeWait() >= 50) {
            healthAlerts.add(new HealthAlert(
                    AlertSeverity.WARNING,
                    "网络 / Socket",
                    "CLOSE_WAIT 连接数偏高 (" + tcpStates.closeWait() + ")",
                    "大量 CLOSE_WAIT 通常意味着应用程序收到对端关闭后未及时关闭 Socket（连接泄漏）",
                    "ss -tnp state close-wait | head -n 30"
            ));
        }
        if (tcpStates.timeWait() >= 2000) {
            healthAlerts.add(new HealthAlert(
                    AlertSeverity.WARNING,
                    "网络 / Socket",
                    "TIME_WAIT 连接数偏高 (" + tcpStates.timeWait() + ")",
                    "短连接并发过高，可能触发本地临时端口耗尽",
                    "ss -s && sysctl net.ipv4.ip_local_port_range net.ipv4.tcp_tw_reuse"
            ));
        }
        if (!failedServices.isEmpty()) {
            String firstUnit = failedServices.getFirst().unit();
            healthAlerts.add(new HealthAlert(
                    AlertSeverity.CRITICAL,
                    "Systemd 服务",
                    "检测到 " + failedServices.size() + " 个失败的系统服务",
                    "异常服务包括: " + failedServices.stream().limit(3).map(SystemdServiceEntry::unit).reduce((a, b) -> a + ", " + b).orElse(""),
                    "journalctl -u " + firstUnit + " -n 80 --no-pager"
            ));
        }
        if (!oomEvents.isEmpty()) {
            healthAlerts.add(new HealthAlert(
                    AlertSeverity.CRITICAL,
                    "内核 / OOM",
                    "检测到 " + oomEvents.size() + " 条 OOM Killer 击杀记录",
                    oomEvents.getFirst(),
                    "dmesg -T 2>/dev/null | grep -iE 'killed process|out of memory|oom' | tail -n 30"
            ));
        }
        if (maxFileHandles > 0 && (openFileHandles * 100.0 / maxFileHandles) >= 80.0) {
            healthAlerts.add(new HealthAlert(
                    AlertSeverity.WARNING,
                    "内核句柄",
                    String.format(Locale.ROOT, "系统打开文件句柄水位偏高 (%d / %d)", openFileHandles, maxFileHandles),
                    "接近系统级 fs.file-max 上限，可能引发 Too many open files 故障",
                    "lsof -n 2>/dev/null | awk '{print $1}' | sort | uniq -c | sort -nr | head -n 15"
            ));
        }
    }

    private static String quoteMount(String mountPoint) {
        if (mountPoint == null || mountPoint.isBlank() || "/".equals(mountPoint.trim())) {
            return "";
        }
        return "'" + mountPoint.trim().replace("'", "'\\''") + "'";
    }

    /**
     * 导出结构化 Markdown 巡检报告（可直接粘贴至飞书、钉钉、Jira、故障复盘文档）。
     */
    public String toMarkdownReport() {
        StringBuilder sb = new StringBuilder();
        sb.append("# 服务器深度巡检报告 — ").append(hostname).append(" (").append(hostIp).append(")\n\n");
        sb.append("- **采集时间**: ").append(collectedAt).append(" (耗时 ").append(collectDurationMs).append(" ms)\n");
        sb.append("- **操作系统**: ").append(osPrettyName).append(" | **内核**: ").append(kernelVersion).append(" (").append(architecture).append(")\n");
        sb.append("- **虚拟化**: ").append(virtualization).append(" | **运行时长**: ").append(uptimePretty).append(" | **开机时间**: ").append(bootTime).append("\n");
        sb.append("- **CPU**: ").append(cpuModel).append(" (").append(physicalCores).append(" 物理核 / ").append(logicalCores).append(" 逻辑核)\n");
        sb.append(String.format(Locale.ROOT, "- **CPU 细分**: 总使用 %.1f%% (us %.1f%% / sy %.1f%% / wa %.1f%% / st %.1f%% / id %.1f%%)\n",
                cpuUsedPct, cpuUserPct, cpuSysPct, cpuIowaitPct, cpuStealPct, cpuIdlePct));
        sb.append(String.format(Locale.ROOT, "- **系统负载**: %.2f, %.2f, %.2f\n", load1, load5, load15));
        sb.append(String.format(Locale.ROOT, "- **物理内存**: %d / %d MB (%.1f%%，可用 %d MB，Buffers %d MB，Cached %d MB，Slab %d MB)\n",
                memUsedMb, memTotalMb, memUsedPct, memAvailableMb, memBuffersMb, memCachedMb, memSlabMb));
        sb.append(String.format(Locale.ROOT, "- **Swap 分区**: %d / %d MB (%.1f%%)\n", swapUsedMb, swapTotalMb, swapUsedPct));
        sb.append(String.format(Locale.ROOT, "- **进程概况**: 总计 %d（运行中 %d，僵尸 %d，D 状态 %d）\n\n",
                totalProcesses, runningProcesses, zombieProcesses, uninterruptibleProcesses));

        if (!healthAlerts.isEmpty()) {
            sb.append("## 健康告警诊断 (").append(healthAlerts.size()).append(")\n\n");
            for (HealthAlert a : healthAlerts) {
                sb.append("- **[").append(a.severity()).append("] [").append(a.category()).append("]** ")
                        .append(a.title()).append(" — ").append(a.detail());
                if (a.suggestedCommand() != null && !a.suggestedCommand().isBlank()) {
                    sb.append("\n  - 建议排查命令: `").append(a.suggestedCommand()).append("`");
                }
                sb.append("\n");
            }
            sb.append("\n");
        } else {
            sb.append("## 健康告警诊断\n\n- 当前未检测到高危基线异常。\n\n");
        }

        if (!diskUsages.isEmpty()) {
            sb.append("## 存储与 Inode 水位\n\n");
            sb.append("| 挂载点 | 文件系统 | 类型 | 容量 | 已用 | 可用 | 空间% | Inode% |\n");
            sb.append("| :--- | :--- | :--- | ---: | ---: | ---: | ---: | ---: |\n");
            for (DiskUsageEntry d : diskUsages) {
                if (d.virtualFs()) continue;
                sb.append("| ").append(d.mountPoint()).append(" | ").append(d.filesystem()).append(" | ")
                        .append(d.fsType()).append(" | ").append(d.size()).append(" | ").append(d.used()).append(" | ")
                        .append(d.avail()).append(" | ").append(d.usePct()).append("% | ").append(d.inodeUsePct()).append("% |\n");
            }
            sb.append("\n");
        }

        sb.append("## 网络与 TCP 状态分布\n\n");
        sb.append(String.format(Locale.ROOT, "- **TCP 状态**: ESTABLISHED=%d, TIME_WAIT=%d, CLOSE_WAIT=%d, LISTEN=%d, SYN_RECV=%d, Total=%d\n",
                tcpStates.established(), tcpStates.timeWait(), tcpStates.closeWait(), tcpStates.listen(), tcpStates.synRecv(), tcpStates.total()));
        sb.append("- **默认路由**: `").append(defaultRoute).append("`\n");
        sb.append("- **DNS**: ").append(dnsServers.isEmpty() ? "—" : String.join(", ", dnsServers)).append("\n\n");

        if (!listeningPorts.isEmpty()) {
            sb.append("### 监听端口 (").append(listeningPorts.size()).append(")\n\n");
            sb.append("| 协议 | 监听地址 | 端口 | PID | 进程 |\n");
            sb.append("| :--- | :--- | ---: | ---: | :--- |\n");
            for (ListeningPortEntry p : listeningPorts) {
                sb.append("| ").append(p.protocol()).append(" | ").append(p.localAddress()).append(" | ")
                        .append(p.port()).append(" | ").append(p.pid()).append(" | ").append(p.processName()).append(" |\n");
            }
            sb.append("\n");
        }

        if (!topCpuProcesses.isEmpty()) {
            sb.append("## Top CPU 进程\n\n");
            sb.append("| PID | 用户 | 状态 | CPU% | MEM% | RSS(MB) | 命令 |\n");
            sb.append("| ---: | :--- | :---: | ---: | ---: | ---: | :--- |\n");
            for (ProcessEntry p : topCpuProcesses) {
                sb.append(String.format(Locale.ROOT, "| %d | %s | %s | %.1f | %.1f | %.1f | `%s` |\n",
                        p.pid(), p.user(), p.state(), p.cpuPct(), p.memPct(), p.rssMb(),
                        p.command().replace("|", "\\|")));
            }
            sb.append("\n");
        }

        if (!failedServices.isEmpty()) {
            sb.append("## 失败的系统服务 (").append(failedServices.size()).append(")\n\n");
            for (SystemdServiceEntry s : failedServices) {
                sb.append("- `").append(s.unit()).append("` (").append(s.activeState()).append("/").append(s.subState()).append("): ").append(s.description()).append("\n");
            }
            sb.append("\n");
        }

        sb.append("## 内核与安全基线\n\n");
        sb.append("- **文件句柄**: ").append(openFileHandles).append(" / ").append(maxFileHandles)
                .append(" | `ulimit -n`=").append(ulimitNofile).append(" | `ulimit -u`=").append(ulimitNproc).append("\n");
        sb.append("- **核心参数**: `somaxconn`=").append(somaxconn).append(", `swappiness`=").append(swappiness)
                .append(", `ip_local_port_range`=").append(ipLocalPortRange).append(", `tcp_tw_reuse`=").append(tcpTwReuse).append("\n");
        sb.append("- **安全防护**: SELinux=").append(selinuxStatus).append(" | 防火墙=").append(firewallStatus)
                .append(" | 近期 SSH 认证失败=").append(sshFailedLoginCount).append("\n");
        return sb.toString();
    }

    public String toJsonReport() {
        return new GsonBuilder().setPrettyPrinting().disableHtmlEscaping().create().toJson(this);
    }

    // ==================== Getters & Setters ====================

    public String getHostIp() { return hostIp; }
    public void setHostIp(String hostIp) { this.hostIp = hostIp != null ? hostIp : ""; }
    public String getCollectedAt() { return collectedAt; }
    public void setCollectedAt(String collectedAt) { this.collectedAt = collectedAt; }
    public long getCollectDurationMs() { return collectDurationMs; }
    public void setCollectDurationMs(long collectDurationMs) { this.collectDurationMs = collectDurationMs; }

    public String getHostname() { return hostname; }
    public void setHostname(String hostname) { this.hostname = nonEmptyOrDash(hostname); }
    public String getOsPrettyName() { return osPrettyName; }
    public void setOsPrettyName(String osPrettyName) { this.osPrettyName = nonEmptyOrDash(osPrettyName); }
    public String getKernelVersion() { return kernelVersion; }
    public void setKernelVersion(String kernelVersion) { this.kernelVersion = nonEmptyOrDash(kernelVersion); }
    public String getArchitecture() { return architecture; }
    public void setArchitecture(String architecture) { this.architecture = nonEmptyOrDash(architecture); }
    public String getVirtualization() { return virtualization; }
    public void setVirtualization(String virtualization) { this.virtualization = nonEmptyOrDash(virtualization); }
    public String getUptimePretty() { return uptimePretty; }
    public void setUptimePretty(String uptimePretty) { this.uptimePretty = nonEmptyOrDash(uptimePretty); }
    public String getBootTime() { return bootTime; }
    public void setBootTime(String bootTime) { this.bootTime = nonEmptyOrDash(bootTime); }
    public String getTimezone() { return timezone; }
    public void setTimezone(String timezone) { this.timezone = nonEmptyOrDash(timezone); }
    public String getNtpStatus() { return ntpStatus; }
    public void setNtpStatus(String ntpStatus) { this.ntpStatus = nonEmptyOrDash(ntpStatus); }
    public String getCurrentUser() { return currentUser; }
    public void setCurrentUser(String currentUser) { this.currentUser = nonEmptyOrDash(currentUser); }
    public String getLoggedInUsers() { return loggedInUsers; }
    public void setLoggedInUsers(String loggedInUsers) { this.loggedInUsers = nonEmptyOrDash(loggedInUsers); }

    public String getCpuModel() { return cpuModel; }
    public void setCpuModel(String cpuModel) { this.cpuModel = nonEmptyOrDash(cpuModel); }
    public int getPhysicalSockets() { return physicalSockets; }
    public void setPhysicalSockets(int physicalSockets) { this.physicalSockets = physicalSockets; }
    public int getPhysicalCores() { return physicalCores; }
    public void setPhysicalCores(int physicalCores) { this.physicalCores = physicalCores; }
    public int getLogicalCores() { return logicalCores; }
    public void setLogicalCores(int logicalCores) { this.logicalCores = logicalCores; }
    public String getCpuMhz() { return cpuMhz; }
    public void setCpuMhz(String cpuMhz) { this.cpuMhz = nonEmptyOrDash(cpuMhz); }
    public double getLoad1() { return load1; }
    public void setLoad1(double load1) { this.load1 = load1; }
    public double getLoad5() { return load5; }
    public void setLoad5(double load5) { this.load5 = load5; }
    public double getLoad15() { return load15; }
    public void setLoad15(double load15) { this.load15 = load15; }

    public double getCpuUserPct() { return cpuUserPct; }
    public void setCpuUserPct(double cpuUserPct) { this.cpuUserPct = cpuUserPct; }
    public double getCpuSysPct() { return cpuSysPct; }
    public void setCpuSysPct(double cpuSysPct) { this.cpuSysPct = cpuSysPct; }
    public double getCpuIowaitPct() { return cpuIowaitPct; }
    public void setCpuIowaitPct(double cpuIowaitPct) { this.cpuIowaitPct = cpuIowaitPct; }
    public double getCpuIdlePct() { return cpuIdlePct; }
    public void setCpuIdlePct(double cpuIdlePct) { this.cpuIdlePct = cpuIdlePct; }
    public double getCpuStealPct() { return cpuStealPct; }
    public void setCpuStealPct(double cpuStealPct) { this.cpuStealPct = cpuStealPct; }
    public double getCpuUsedPct() { return cpuUsedPct; }
    public void setCpuUsedPct(double cpuUsedPct) { this.cpuUsedPct = cpuUsedPct; }

    public long getMemTotalMb() { return memTotalMb; }
    public void setMemTotalMb(long memTotalMb) { this.memTotalMb = memTotalMb; }
    public long getMemUsedMb() { return memUsedMb; }
    public void setMemUsedMb(long memUsedMb) { this.memUsedMb = memUsedMb; }
    public long getMemAvailableMb() { return memAvailableMb; }
    public void setMemAvailableMb(long memAvailableMb) { this.memAvailableMb = memAvailableMb; }
    public long getMemBuffersMb() { return memBuffersMb; }
    public void setMemBuffersMb(long memBuffersMb) { this.memBuffersMb = memBuffersMb; }
    public long getMemCachedMb() { return memCachedMb; }
    public void setMemCachedMb(long memCachedMb) { this.memCachedMb = memCachedMb; }
    public long getMemSlabMb() { return memSlabMb; }
    public void setMemSlabMb(long memSlabMb) { this.memSlabMb = memSlabMb; }
    public double getMemUsedPct() { return memUsedPct; }
    public void setMemUsedPct(double memUsedPct) { this.memUsedPct = memUsedPct; }

    public long getSwapTotalMb() { return swapTotalMb; }
    public void setSwapTotalMb(long swapTotalMb) { this.swapTotalMb = swapTotalMb; }
    public long getSwapUsedMb() { return swapUsedMb; }
    public void setSwapUsedMb(long swapUsedMb) { this.swapUsedMb = swapUsedMb; }
    public long getSwapFreeMb() { return swapFreeMb; }
    public void setSwapFreeMb(long swapFreeMb) { this.swapFreeMb = swapFreeMb; }
    public double getSwapUsedPct() { return swapUsedPct; }
    public void setSwapUsedPct(double swapUsedPct) { this.swapUsedPct = swapUsedPct; }

    public int getTotalProcesses() { return totalProcesses; }
    public void setTotalProcesses(int totalProcesses) { this.totalProcesses = totalProcesses; }
    public int getRunningProcesses() { return runningProcesses; }
    public void setRunningProcesses(int runningProcesses) { this.runningProcesses = runningProcesses; }
    public int getZombieProcesses() { return zombieProcesses; }
    public void setZombieProcesses(int zombieProcesses) { this.zombieProcesses = zombieProcesses; }
    public int getUninterruptibleProcesses() { return uninterruptibleProcesses; }
    public void setUninterruptibleProcesses(int uninterruptibleProcesses) { this.uninterruptibleProcesses = uninterruptibleProcesses; }

    public List<ProcessEntry> getTopCpuProcesses() { return topCpuProcesses; }
    public List<ProcessEntry> getTopMemProcesses() { return topMemProcesses; }
    public List<ProcessEntry> getAbnormalProcesses() { return abnormalProcesses; }

    public List<DiskUsageEntry> getDiskUsages() { return diskUsages; }
    public List<BlockDeviceEntry> getBlockDevices() { return blockDevices; }
    public List<DiskIoEntry> getDiskIos() { return diskIos; }

    public List<NetworkInterfaceEntry> getNetworkInterfaces() { return networkInterfaces; }
    public TcpStateSummary getTcpStates() { return tcpStates; }
    public void setTcpStates(TcpStateSummary tcpStates) { this.tcpStates = tcpStates != null ? tcpStates : TcpStateSummary.empty(); }
    public List<ListeningPortEntry> getListeningPorts() { return listeningPorts; }
    public String getDefaultRoute() { return defaultRoute; }
    public void setDefaultRoute(String defaultRoute) { this.defaultRoute = nonEmptyOrDash(defaultRoute); }
    public List<String> getDnsServers() { return dnsServers; }

    public List<SystemdServiceEntry> getFailedServices() { return failedServices; }
    public List<SystemdServiceEntry> getActiveServices() { return activeServices; }
    public List<ContainerEntry> getContainers() { return containers; }
    public List<JvmProcessEntry> getJvmProcesses() { return jvmProcesses; }
    public List<GpuEntry> getGpus() { return gpus; }
    public String getCronSummary() { return cronSummary; }
    public void setCronSummary(String cronSummary) { this.cronSummary = cronSummary != null ? cronSummary : ""; }

    public long getOpenFileHandles() { return openFileHandles; }
    public void setOpenFileHandles(long openFileHandles) { this.openFileHandles = openFileHandles; }
    public long getMaxFileHandles() { return maxFileHandles; }
    public void setMaxFileHandles(long maxFileHandles) { this.maxFileHandles = maxFileHandles; }
    public String getUlimitNofile() { return ulimitNofile; }
    public void setUlimitNofile(String ulimitNofile) { this.ulimitNofile = nonEmptyOrDash(ulimitNofile); }
    public String getUlimitNproc() { return ulimitNproc; }
    public void setUlimitNproc(String ulimitNproc) { this.ulimitNproc = nonEmptyOrDash(ulimitNproc); }
    public String getSomaxconn() { return somaxconn; }
    public void setSomaxconn(String somaxconn) { this.somaxconn = nonEmptyOrDash(somaxconn); }
    public String getSwappiness() { return swappiness; }
    public void setSwappiness(String swappiness) { this.swappiness = nonEmptyOrDash(swappiness); }
    public String getIpLocalPortRange() { return ipLocalPortRange; }
    public void setIpLocalPortRange(String ipLocalPortRange) { this.ipLocalPortRange = nonEmptyOrDash(ipLocalPortRange); }
    public String getTcpTwReuse() { return tcpTwReuse; }
    public void setTcpTwReuse(String tcpTwReuse) { this.tcpTwReuse = nonEmptyOrDash(tcpTwReuse); }
    public String getOvercommitMemory() { return overcommitMemory; }
    public void setOvercommitMemory(String overcommitMemory) { this.overcommitMemory = nonEmptyOrDash(overcommitMemory); }
    public String getSelinuxStatus() { return selinuxStatus; }
    public void setSelinuxStatus(String selinuxStatus) { this.selinuxStatus = nonEmptyOrDash(selinuxStatus); }
    public String getFirewallStatus() { return firewallStatus; }
    public void setFirewallStatus(String firewallStatus) { this.firewallStatus = nonEmptyOrDash(firewallStatus); }
    public int getSshFailedLoginCount() { return sshFailedLoginCount; }
    public void setSshFailedLoginCount(int sshFailedLoginCount) { this.sshFailedLoginCount = Math.max(0, sshFailedLoginCount); }
    public List<String> getOomEvents() { return oomEvents; }
    public List<String> getKernelErrors() { return kernelErrors; }
    public List<String> getRecentLogins() { return recentLogins; }
    public List<HealthAlert> getHealthAlerts() { return Collections.unmodifiableList(healthAlerts); }

    private static String nonEmptyOrDash(String s) {
        return (s != null && !s.isBlank()) ? s.trim() : "—";
    }
}
