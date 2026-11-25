package com.jgl.bovinishell.core.monitor;

import com.jgl.bovinishell.core.monitor.ServerInspectionSnapshot.*;
import com.jgl.bovinishell.ssh.SshService;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.io.IOException;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * 资深运维服务器深度巡检采集与解析引擎 (ServerInspectionCollector)。
 * <p>
 * 架构设计：
 * <ul>
 *   <li><b>单次往返合并探针</b>：仅开启一个只读 SSH Exec 通道执行无侵入 Shell 采集脚本，单次 RTT 完成全量 6 大维度信息获取；</li>
 *   <li><b>零外部依赖</b>：纯 POSIX + Linux {@code /proc} + 常见标准命令（自动优雅降级：{@code ss -> netstat}、{@code docker -> podman/nerdctl}）；</li>
 *   <li><b>高容错结构化解析</b>：任意单个分节采集失败或权限受限时互不影响，其余分节完整呈现。</li>
 * </ul>
 */
public final class ServerInspectionCollector {
    private static final Logger log = LoggerFactory.getLogger(ServerInspectionCollector.class);
    private static final DateTimeFormatter TS_FMT = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss");

    private static final Set<String> VIRTUAL_FS_TYPES = Set.of(
            "tmpfs", "devtmpfs", "overlay", "squashfs", "proc", "sysfs",
            "cgroup", "cgroup2", "devpts", "mqueue", "hugetlbfs", "debugfs",
            "tracefs", "fusectl", "configfs", "pstore", "autofs", "ramfs", "nsfs"
    );

    private static final Pattern CPU_PCT_PATTERN = Pattern.compile(
            "([0-9]+(?:\\.[0-9]+)?)\\s*%?\\s*(us|sy|ni|id|wa|hi|si|st)", Pattern.CASE_INSENSITIVE);
    private static final Pattern SS_PROC_PATTERN = Pattern.compile("users:\\(\\(\"([^\"]+)\",pid=(\\d+)");
    private static final Pattern LSBLK_PAIR_PATTERN = Pattern.compile("([A-Z0-9_]+)=\"([^\"]*)\"");

    /**
     * 单次合并只读巡检探针脚本（自动兼容 Ubuntu / Debian / CentOS / Rocky / Alma / Alpine）。
     */
    public static final String INSPECTION_SCRIPT =
            "export LC_ALL=C LANG=C; " +
            "echo '===SEC_HOST==='; " +
            "echo \"HOSTNAME=$(hostname 2>/dev/null)\"; " +
            "echo \"OS=$(grep -i '^PRETTY_NAME=' /etc/os-release 2>/dev/null | head -n1 | cut -d= -f2- | tr -d '\"' || uname -o 2>/dev/null)\"; " +
            "echo \"KERNEL=$(uname -r 2>/dev/null)\"; " +
            "echo \"ARCH=$(uname -m 2>/dev/null)\"; " +
            "echo \"VIRT=$(systemd-detect-virt 2>/dev/null || (grep -qi docker /proc/1/cgroup 2>/dev/null && echo docker) || echo bare-metal)\"; " +
            "echo \"UPTIME=$(uptime -p 2>/dev/null || uptime 2>/dev/null)\"; " +
            "echo \"BOOT=$(uptime -s 2>/dev/null || who -b 2>/dev/null | awk '{print $3,$4}')\"; " +
            "echo \"TZ=$(timedatectl 2>/dev/null | awk -F': ' '/Time zone/{print $2; exit}' || date +%Z%z)\"; " +
            "echo \"NTP=$(timedatectl 2>/dev/null | awk -F': ' '/synchronized|NTP service/{printf \"%s \", $2}' || echo unknown)\"; " +
            "echo \"USER=$(whoami 2>/dev/null)\"; " +
            "echo \"WHO=$(who 2>/dev/null | awk '{print $1\"@\"$2}' | paste -sd ', ' -)\"; " +
            "echo '===SEC_CPU==='; " +
            "echo \"MODEL=$(grep -m1 'model name' /proc/cpuinfo 2>/dev/null | cut -d: -f2- | sed 's/^ *//')\"; " +
            "echo \"SOCKETS=$(grep 'physical id' /proc/cpuinfo 2>/dev/null | sort -u | wc -l)\"; " +
            "echo \"CORES=$(grep -m1 'cpu cores' /proc/cpuinfo 2>/dev/null | cut -d: -f2- | tr -d ' ')\"; " +
            "echo \"LOGICAL=$(nproc 2>/dev/null || grep -c '^processor' /proc/cpuinfo 2>/dev/null)\"; " +
            "echo \"MHZ=$(grep -m1 'cpu MHz' /proc/cpuinfo 2>/dev/null | cut -d: -f2- | tr -d ' ')\"; " +
            "echo \"LOAD=$(cat /proc/loadavg 2>/dev/null)\"; " +
            "echo \"TOPCPU=$(top -bn1 2>/dev/null | grep -i 'Cpu(s)' | head -n1)\"; " +
            "echo '===SEC_MEM==='; " +
            "cat /proc/meminfo 2>/dev/null | grep -E '^(MemTotal|MemFree|MemAvailable|Buffers|Cached|Slab|SwapTotal|SwapFree):'; " +
            "echo '===SEC_PROC_STAT==='; " +
            "ps -eo stat= 2>/dev/null | awk '{t++; s=substr($1,1,1); if(s==\"R\") r++; else if(s==\"Z\") z++; else if(s==\"D\") d++} END{print t+0, r+0, z+0, d+0}'; " +
            "echo '===SEC_TOP_CPU==='; " +
            "ps -eo pid=,ppid=,user:16=,stat=,pcpu=,pmem=,rss=,vsz=,etime=,args= --sort=-pcpu 2>/dev/null | head -n 15; " +
            "echo '===SEC_TOP_MEM==='; " +
            "ps -eo pid=,ppid=,user:16=,stat=,pcpu=,pmem=,rss=,vsz=,etime=,args= --sort=-pmem 2>/dev/null | head -n 15; " +
            "echo '===SEC_ABNORMAL_PROC==='; " +
            "ps -eo pid=,ppid=,user:16=,stat=,pcpu=,pmem=,rss=,vsz=,etime=,args= 2>/dev/null | awk '$4 ~ /^[ZD]/ {print}' | head -n 20; " +
            "echo '===SEC_DF_SPACE==='; " +
            "df -PTh 2>/dev/null | tail -n +2; " +
            "echo '===SEC_DF_INODE==='; " +
            "df -Pi 2>/dev/null | tail -n +2; " +
            "echo '===SEC_LSBLK==='; " +
            "lsblk -d -n -P -o NAME,TYPE,SIZE,FSTYPE,MOUNTPOINT,ROTA,MODEL 2>/dev/null | head -n 20; " +
            "echo '===SEC_DISKSTATS==='; " +
            "awk '$3 ~ /^(sd[a-z]+|vd[a-z]+|xvd[a-z]+|nvme[0-9]+n[0-9]+)$/ {print $3, $4, $8, $6, $10, $12}' /proc/diskstats 2>/dev/null; " +
            "echo '===SEC_NET_IF==='; " +
            "ip -o addr show 2>/dev/null || ifconfig -a 2>/dev/null; " +
            "echo '===SEC_NET_LINK==='; " +
            "ip -o link show 2>/dev/null; " +
            "echo '===SEC_NET_DEV==='; " +
            "cat /proc/net/dev 2>/dev/null | tail -n +3; " +
            "echo '===SEC_ROUTE_DNS==='; " +
            "echo \"ROUTE=$(ip route show default 2>/dev/null | head -n1)\"; " +
            "grep '^nameserver' /etc/resolv.conf 2>/dev/null | awk '{print \"DNS=\"$2}'; " +
            "echo '===SEC_TCP_STATE==='; " +
            "ss -tan 2>/dev/null | awk 'NR>1 {c[$1]++} END{for (k in c) print k, c[k]}'; " +
            "echo '===SEC_LISTEN_PORTS==='; " +
            "ss -tulnp 2>/dev/null | tail -n +2 | head -n 80; " +
            "echo '===SEC_SVC_FAILED==='; " +
            "systemctl list-units --state=failed --no-legend --no-pager 2>/dev/null | head -n 30; " +
            "echo '===SEC_SVC_ACTIVE==='; " +
            "systemctl list-units --type=service --state=running --no-legend --no-pager 2>/dev/null | head -n 40; " +
            "echo '===SEC_CONTAINERS==='; " +
            "if command -v docker >/dev/null 2>&1; then docker ps -a --format 'docker|{{.ID}}|{{.Names}}|{{.Image}}|{{.Status}}|{{.Ports}}' 2>/dev/null | head -n 30; " +
            "elif command -v podman >/dev/null 2>&1; then podman ps -a --format 'podman|{{.ID}}|{{.Names}}|{{.Image}}|{{.Status}}|{{.Ports}}' 2>/dev/null | head -n 30; fi; " +
            "echo '===SEC_JVM==='; " +
            "if command -v jps >/dev/null 2>&1; then jps -lv 2>/dev/null | grep -v ' Jps ' | head -n 20; fi; " +
            "echo '===SEC_GPU==='; " +
            "if command -v nvidia-smi >/dev/null 2>&1; then nvidia-smi --query-gpu=index,name,utilization.gpu,memory.used,memory.total,temperature.gpu,power.draw --format=csv,noheader,nounits 2>/dev/null; fi; " +
            "echo '===SEC_CRON==='; " +
            "crontab -l 2>/dev/null | grep -v '^#' | grep -v '^$' | head -n 15; " +
            "echo '===SEC_KERNEL==='; " +
            "echo \"FILE_NR=$(cat /proc/sys/fs/file-nr 2>/dev/null)\"; " +
            "echo \"ULIMIT_N=$(ulimit -n 2>/dev/null)\"; " +
            "echo \"ULIMIT_U=$(ulimit -u 2>/dev/null)\"; " +
            "echo \"SOMAXCONN=$(cat /proc/sys/net/core/somaxconn 2>/dev/null)\"; " +
            "echo \"SWAPPINESS=$(cat /proc/sys/vm/swappiness 2>/dev/null)\"; " +
            "echo \"PORT_RANGE=$(cat /proc/sys/net/ipv4/ip_local_port_range 2>/dev/null)\"; " +
            "echo \"TW_REUSE=$(cat /proc/sys/net/ipv4/tcp_tw_reuse 2>/dev/null)\"; " +
            "echo \"OVERCOMMIT=$(cat /proc/sys/vm/overcommit_memory 2>/dev/null)\"; " +
            "echo \"SELINUX=$(getenforce 2>/dev/null || echo Disabled)\"; " +
            "echo \"FIREWALL=$(if command -v ufw >/dev/null 2>&1; then ufw status 2>/dev/null | head -n1; elif command -v firewall-cmd >/dev/null 2>&1; then firewall-cmd --state 2>/dev/null; else echo N/A; fi)\"; " +
            "echo \"SSH_FAIL=$(grep -ci 'Failed password' /var/log/auth.log /var/log/secure 2>/dev/null | awk -F: '{s+=$NF} END{print s+0}')\"; " +
            "echo '===SEC_OOM==='; " +
            "(dmesg -T 2>/dev/null || dmesg 2>/dev/null) | grep -iE 'killed process|out of memory|oom-killer' | tail -n 15; " +
            "echo '===SEC_DMESG_ERR==='; " +
            "(dmesg -T --level=err,crit,alert,emerg 2>/dev/null || dmesg 2>/dev/null | grep -iE 'error|fail|panic|i/o error') | tail -n 15; " +
            "echo '===SEC_LAST_LOGIN==='; " +
            "last -n 8 -w 2>/dev/null | grep -v '^$' | grep -v '^wtmp' | head -n 8";

    private ServerInspectionCollector() {
    }

    /**
     * 通过活动的 SSH 会话执行单次合并探针并解析为结构化深度巡检快照。
     */
    public static ServerInspectionSnapshot collect(String hostIp, SshService sshService) throws IOException {
        if (sshService == null || !sshService.isConnected()) {
            throw new IOException("当前无活跃的 SSH 会话连接");
        }
        long start = System.currentTimeMillis();
        String output = sshService.executeRemoteCommand(INSPECTION_SCRIPT);
        long elapsed = System.currentTimeMillis() - start;
        ServerInspectionSnapshot snapshot = parse(hostIp, output != null ? output : "");
        snapshot.setCollectDurationMs(elapsed);
        return snapshot;
    }

    /**
     * 将原始探针输出解析为强类型 {@link ServerInspectionSnapshot}（纯函数，便于单元测试）。
     */
    public static ServerInspectionSnapshot parse(String hostIp, String rawOutput) {
        ServerInspectionSnapshot snap = new ServerInspectionSnapshot();
        snap.setHostIp(hostIp);
        snap.setCollectedAt(LocalDateTime.now().format(TS_FMT));
        if (rawOutput == null || rawOutput.isBlank()) {
            snap.evaluateHealthAlerts();
            return snap;
        }

        Map<String, StringBuilder> sections = splitSections(rawOutput);

        parseHostSection(getSection(sections, "===SEC_HOST==="), snap);
        parseCpuSection(getSection(sections, "===SEC_CPU==="), snap);
        parseMemSection(getSection(sections, "===SEC_MEM==="), snap);
        parseProcStatSection(getSection(sections, "===SEC_PROC_STAT==="), snap);
        parseProcessList(getSection(sections, "===SEC_TOP_CPU==="), snap.getTopCpuProcesses());
        parseProcessList(getSection(sections, "===SEC_TOP_MEM==="), snap.getTopMemProcesses());
        parseProcessList(getSection(sections, "===SEC_ABNORMAL_PROC==="), snap.getAbnormalProcesses());
        parseDiskSection(getSection(sections, "===SEC_DF_SPACE==="), getSection(sections, "===SEC_DF_INODE==="), snap);
        parseLsblkSection(getSection(sections, "===SEC_LSBLK==="), snap);
        parseDiskStatsSection(getSection(sections, "===SEC_DISKSTATS==="), snap);
        parseNetworkSection(
                getSection(sections, "===SEC_NET_IF==="),
                getSection(sections, "===SEC_NET_LINK==="),
                getSection(sections, "===SEC_NET_DEV==="),
                snap
        );
        parseRouteAndDns(getSection(sections, "===SEC_ROUTE_DNS==="), snap);
        parseTcpStates(getSection(sections, "===SEC_TCP_STATE==="), snap);
        parseListeningPorts(getSection(sections, "===SEC_LISTEN_PORTS==="), snap);
        parseSystemdServices(getSection(sections, "===SEC_SVC_FAILED==="), snap.getFailedServices());
        parseSystemdServices(getSection(sections, "===SEC_SVC_ACTIVE==="), snap.getActiveServices());
        parseContainers(getSection(sections, "===SEC_CONTAINERS==="), snap);
        parseJvmProcesses(getSection(sections, "===SEC_JVM==="), snap);
        parseGpus(getSection(sections, "===SEC_GPU==="), snap);
        snap.setCronSummary(getSection(sections, "===SEC_CRON===").trim());
        parseKernelSection(getSection(sections, "===SEC_KERNEL==="), snap);
        parseLineList(getSection(sections, "===SEC_OOM==="), snap.getOomEvents());
        parseLineList(getSection(sections, "===SEC_DMESG_ERR==="), snap.getKernelErrors());
        parseLineList(getSection(sections, "===SEC_LAST_LOGIN==="), snap.getRecentLogins());

        snap.evaluateHealthAlerts();
        return snap;
    }

    private static Map<String, StringBuilder> splitSections(String raw) {
        Map<String, StringBuilder> map = new HashMap<>();
        String current = null;
        for (String line : raw.split("\\r?\\n")) {
            String trimmed = line.trim();
            if (trimmed.startsWith("===SEC_") && trimmed.endsWith("===")) {
                current = trimmed;
                map.put(current, new StringBuilder());
            } else if (current != null) {
                StringBuilder sb = map.get(current);
                if (!sb.isEmpty()) {
                    sb.append('\n');
                }
                sb.append(line);
            }
        }
        return map;
    }

    private static String getSection(Map<String, StringBuilder> map, String key) {
        StringBuilder sb = map.get(key);
        return sb != null ? sb.toString() : "";
    }

    private static Map<String, String> parseKvLines(String text) {
        Map<String, String> kv = new HashMap<>();
        for (String line : text.split("\\r?\\n")) {
            int eq = line.indexOf('=');
            if (eq > 0) {
                kv.put(line.substring(0, eq).trim(), line.substring(eq + 1).trim());
            }
        }
        return kv;
    }

    private static void parseHostSection(String text, ServerInspectionSnapshot snap) {
        Map<String, String> kv = parseKvLines(text);
        snap.setHostname(kv.get("HOSTNAME"));
        snap.setOsPrettyName(kv.get("OS"));
        snap.setKernelVersion(kv.get("KERNEL"));
        snap.setArchitecture(kv.get("ARCH"));
        String virt = kv.getOrDefault("VIRT", "");
        snap.setVirtualization("none".equalsIgnoreCase(virt) ? "物理机 / Bare Metal" : virt);
        snap.setUptimePretty(kv.get("UPTIME"));
        snap.setBootTime(kv.get("BOOT"));
        snap.setTimezone(kv.get("TZ"));
        snap.setNtpStatus(kv.get("NTP"));
        snap.setCurrentUser(kv.get("USER"));
        snap.setLoggedInUsers(kv.get("WHO"));
    }

    private static void parseCpuSection(String text, ServerInspectionSnapshot snap) {
        Map<String, String> kv = parseKvLines(text);
        snap.setCpuModel(kv.get("MODEL"));
        int sockets = Math.max(1, parseIntSafe(kv.get("SOCKETS"), 1));
        int logical = parseIntSafe(kv.get("LOGICAL"), 0);
        int coresPerSocket = parseIntSafe(kv.get("CORES"), 0);
        snap.setPhysicalSockets(sockets);
        snap.setLogicalCores(logical);
        snap.setPhysicalCores(coresPerSocket > 0 ? coresPerSocket * sockets : logical);
        String mhz = kv.getOrDefault("MHZ", "");
        if (!mhz.isBlank()) {
            double v = parseDoubleSafe(mhz, 0);
            snap.setCpuMhz(v > 0 ? String.format(Locale.ROOT, "%.0f MHz", v) : mhz);
        }

        String loadLine = kv.getOrDefault("LOAD", "");
        if (!loadLine.isBlank()) {
            String[] p = loadLine.trim().split("\\s+");
            if (p.length >= 3) {
                snap.setLoad1(parseDoubleSafe(p[0], 0));
                snap.setLoad5(parseDoubleSafe(p[1], 0));
                snap.setLoad15(parseDoubleSafe(p[2], 0));
            }
        }

        String topCpu = kv.getOrDefault("TOPCPU", "");
        if (!topCpu.isBlank()) {
            Matcher m = CPU_PCT_PATTERN.matcher(topCpu);
            while (m.find()) {
                double val = parseDoubleSafe(m.group(1), 0);
                String tag = m.group(2).toLowerCase(Locale.ROOT);
                switch (tag) {
                    case "us" -> snap.setCpuUserPct(val);
                    case "sy" -> snap.setCpuSysPct(val);
                    case "wa" -> snap.setCpuIowaitPct(val);
                    case "id" -> snap.setCpuIdlePct(val);
                    case "st" -> snap.setCpuStealPct(val);
                    default -> {}
                }
            }
            snap.setCpuUsedPct(Math.max(0.0, Math.min(100.0, 100.0 - snap.getCpuIdlePct())));
        }
    }

    private static void parseMemSection(String text, ServerInspectionSnapshot snap) {
        Map<String, Long> kb = new HashMap<>();
        for (String line : text.split("\\r?\\n")) {
            int colon = line.indexOf(':');
            if (colon > 0) {
                String k = line.substring(0, colon).trim();
                String rest = line.substring(colon + 1).trim();
                String[] parts = rest.split("\\s+");
                if (parts.length > 0) {
                    kb.put(k, parseLongSafe(parts[0], 0L));
                }
            }
        }
        long memTotal = kb.getOrDefault("MemTotal", 0L) / 1024L;
        long memFree = kb.getOrDefault("MemFree", 0L) / 1024L;
        long memBuffers = kb.getOrDefault("Buffers", 0L) / 1024L;
        long memCached = kb.getOrDefault("Cached", 0L) / 1024L;
        long memSlab = kb.getOrDefault("Slab", 0L) / 1024L;
        long memAvail = kb.containsKey("MemAvailable")
                ? kb.get("MemAvailable") / 1024L
                : (memFree + memBuffers + memCached);
        long memUsed = Math.max(0L, memTotal - memAvail);

        snap.setMemTotalMb(memTotal);
        snap.setMemAvailableMb(memAvail);
        snap.setMemUsedMb(memUsed);
        snap.setMemBuffersMb(memBuffers);
        snap.setMemCachedMb(memCached);
        snap.setMemSlabMb(memSlab);
        snap.setMemUsedPct(memTotal > 0 ? (memUsed * 100.0 / memTotal) : 0.0);

        long swapTotal = kb.getOrDefault("SwapTotal", 0L) / 1024L;
        long swapFree = kb.getOrDefault("SwapFree", 0L) / 1024L;
        long swapUsed = Math.max(0L, swapTotal - swapFree);
        snap.setSwapTotalMb(swapTotal);
        snap.setSwapFreeMb(swapFree);
        snap.setSwapUsedMb(swapUsed);
        snap.setSwapUsedPct(swapTotal > 0 ? (swapUsed * 100.0 / swapTotal) : 0.0);
    }

    private static void parseProcStatSection(String text, ServerInspectionSnapshot snap) {
        String trimmed = text.trim();
        if (trimmed.isEmpty()) return;
        String[] p = trimmed.split("\\s+");
        if (p.length >= 4) {
            snap.setTotalProcesses(parseIntSafe(p[0], 0));
            snap.setRunningProcesses(parseIntSafe(p[1], 0));
            snap.setZombieProcesses(parseIntSafe(p[2], 0));
            snap.setUninterruptibleProcesses(parseIntSafe(p[3], 0));
        }
    }

    private static void parseProcessList(String text, java.util.List<ProcessEntry> target) {
        if (text.isBlank()) return;
        for (String line : text.split("\\r?\\n")) {
            String trimmed = line.trim();
            if (trimmed.isEmpty()) continue;
            String[] p = trimmed.split("\\s+", 10);
            if (p.length < 10) continue;
            int pid = parseIntSafe(p[0], -1);
            if (pid < 0) continue;
            int ppid = parseIntSafe(p[1], 0);
            String user = p[2];
            String state = p[3];
            double cpu = parseDoubleSafe(p[4], 0);
            double mem = parseDoubleSafe(p[5], 0);
            double rssMb = parseLongSafe(p[6], 0L) / 1024.0;
            double vszMb = parseLongSafe(p[7], 0L) / 1024.0;
            String etime = p[8];
            String cmd = p[9];
            target.add(new ProcessEntry(pid, ppid, user, state, cpu, mem, rssMb, vszMb, etime, cmd));
        }
    }

    private static void parseDiskSection(String spaceText, String inodeText, ServerInspectionSnapshot snap) {
        Map<String, String[]> inodeByMount = new HashMap<>();
        for (String line : inodeText.split("\\r?\\n")) {
            String t = line.trim();
            if (t.isEmpty()) continue;
            String[] p = t.split("\\s+");
            if (p.length >= 6) {
                String mount = p[5];
                inodeByMount.put(mount, new String[]{p[1], p[2], p[3], p[4]});
            }
        }

        for (String line : spaceText.split("\\r?\\n")) {
            String t = line.trim();
            if (t.isEmpty()) continue;
            String[] p = t.split("\\s+");
            if (p.length < 7) continue;
            String fs = p[0];
            String type = p[1];
            String size = p[2];
            String used = p[3];
            String avail = p[4];
            int usePct = parsePct(p[5]);
            String mount = p[6];
            String[] ino = inodeByMount.get(mount);
            String iTotal = ino != null ? ino[0] : "—";
            String iUsed = ino != null ? ino[1] : "—";
            String iAvail = ino != null ? ino[2] : "—";
            int iPct = ino != null ? parsePct(ino[3]) : 0;
            boolean isVirtual = VIRTUAL_FS_TYPES.contains(type.toLowerCase(Locale.ROOT))
                    || mount.startsWith("/var/lib/docker/overlay")
                    || mount.startsWith("/snap/");
            snap.getDiskUsages().add(new DiskUsageEntry(
                    fs, type, size, used, avail, usePct, mount, iTotal, iUsed, iAvail, iPct, isVirtual));
        }
    }

    private static void parseLsblkSection(String text, ServerInspectionSnapshot snap) {
        for (String line : text.split("\\r?\\n")) {
            String t = line.trim();
            if (t.isEmpty()) continue;

            String name;
            String type;
            String size;
            String fsType;
            String mount;
            String rota;
            String model;

            if (t.contains("NAME=\"")) {
                Map<String, String> kv = new HashMap<>();
                Matcher m = LSBLK_PAIR_PATTERN.matcher(t);
                while (m.find()) {
                    kv.put(m.group(1), m.group(2).trim());
                }
                name = kv.getOrDefault("NAME", "");
                type = kv.getOrDefault("TYPE", "");
                size = kv.getOrDefault("SIZE", "");
                fsType = kv.getOrDefault("FSTYPE", "");
                mount = kv.getOrDefault("MOUNTPOINT", "");
                rota = kv.getOrDefault("ROTA", "");
                model = kv.getOrDefault("MODEL", "");
            } else {
                String[] p = t.split("\\s+", 7);
                if (p.length < 3) continue;
                name = p[0];
                type = p[1];
                size = p[2];
                fsType = p.length > 3 ? p[3] : "";
                mount = p.length > 4 ? p[4] : "";
                rota = p.length > 5 ? p[5] : "";
                model = p.length > 6 ? p[6] : "";
            }
            if (name.isEmpty() || name.startsWith("loop") || name.startsWith("ram")) continue;
            String media = "0".equals(rota) ? "SSD / NVMe" : ("1".equals(rota) ? "HDD" : "—");
            snap.getBlockDevices().add(new BlockDeviceEntry(name, type, size, fsType, mount, model, media));
        }
    }

    private static void parseDiskStatsSection(String text, ServerInspectionSnapshot snap) {
        for (String line : text.split("\\r?\\n")) {
            String t = line.trim();
            if (t.isEmpty()) continue;
            String[] p = t.split("\\s+");
            if (p.length < 6) continue;
            String dev = p[0];
            long reads = parseLongSafe(p[1], 0L);
            long writes = parseLongSafe(p[2], 0L);
            double readMb = parseLongSafe(p[3], 0L) * 512.0 / (1024.0 * 1024.0);
            double writeMb = parseLongSafe(p[4], 0L) * 512.0 / (1024.0 * 1024.0);
            long inflight = parseLongSafe(p[5], 0L);
            snap.getDiskIos().add(new DiskIoEntry(dev, reads, writes, readMb, writeMb, inflight));
        }
    }

    private static void parseNetworkSection(String addrText, String linkText, String devText, ServerInspectionSnapshot snap) {
        Map<String, String> stateMap = new LinkedHashMap<>();
        Map<String, String> mtuMap = new HashMap<>();
        Map<String, String> macMap = new HashMap<>();
        Map<String, String> ipv4Map = new HashMap<>();
        Map<String, String> ipv6Map = new HashMap<>();

        for (String line : linkText.split("\\r?\\n")) {
            String t = line.trim();
            if (t.isEmpty()) continue;
            String[] p = t.split("\\s+");
            if (p.length < 3) continue;
            String name = p[1].replace(":", "").split("@")[0];
            String state = extractTokenAfter(t, "state ");
            String mtu = extractTokenAfter(t, "mtu ");
            String mac = extractTokenAfter(t, "link/ether ");
            stateMap.put(name, state.isEmpty() ? "UNKNOWN" : state);
            mtuMap.put(name, mtu.isEmpty() ? "—" : mtu);
            macMap.put(name, mac.isEmpty() ? "—" : mac);
        }

        for (String line : addrText.split("\\r?\\n")) {
            String t = line.trim();
            if (t.isEmpty()) continue;
            String[] p = t.split("\\s+");
            if (p.length >= 4 && ("inet".equals(p[2]) || "inet6".equals(p[2]))) {
                String name = p[1].replace(":", "").split("@")[0];
                stateMap.putIfAbsent(name, "UP");
                if ("inet".equals(p[2])) {
                    ipv4Map.merge(name, p[3], (a, b) -> a + ", " + b);
                } else {
                    ipv6Map.merge(name, p[3], (a, b) -> a + ", " + b);
                }
            }
        }

        Map<String, long[]> trafficMap = new HashMap<>();
        for (String line : devText.split("\\r?\\n")) {
            int colon = line.indexOf(':');
            if (colon <= 0) continue;
            String name = line.substring(0, colon).trim();
            String[] p = line.substring(colon + 1).trim().split("\\s+");
            if (p.length >= 12) {
                long rxBytes = parseLongSafe(p[0], 0L);
                long rxErr = parseLongSafe(p[2], 0L);
                long rxDrop = parseLongSafe(p[3], 0L);
                long txBytes = parseLongSafe(p[8], 0L);
                long txErr = parseLongSafe(p[10], 0L);
                long txDrop = parseLongSafe(p[11], 0L);
                trafficMap.put(name, new long[]{rxBytes, txBytes, rxErr, txErr, rxDrop, txDrop});
                stateMap.putIfAbsent(name, "UP");
            }
        }

        Set<String> allIfs = new HashSet<>(stateMap.keySet());
        for (String name : stateMap.keySet()) {
            long[] tr = trafficMap.getOrDefault(name, new long[6]);
            snap.getNetworkInterfaces().add(new NetworkInterfaceEntry(
                    name,
                    stateMap.getOrDefault(name, "—"),
                    mtuMap.getOrDefault(name, "—"),
                    macMap.getOrDefault(name, "—"),
                    ipv4Map.getOrDefault(name, "—"),
                    ipv6Map.getOrDefault(name, "—"),
                    tr[0] / (1024.0 * 1024.0),
                    tr[1] / (1024.0 * 1024.0),
                    tr[2], tr[3], tr[4], tr[5]
            ));
        }
        allIfs.clear();
    }

    private static void parseRouteAndDns(String text, ServerInspectionSnapshot snap) {
        for (String line : text.split("\\r?\\n")) {
            if (line.startsWith("ROUTE=")) {
                snap.setDefaultRoute(line.substring(6).trim());
            } else if (line.startsWith("DNS=")) {
                String dns = line.substring(4).trim();
                if (!dns.isBlank()) {
                    snap.getDnsServers().add(dns);
                }
            }
        }
    }

    private static void parseTcpStates(String text, ServerInspectionSnapshot snap) {
        int est = 0, tw = 0, cw = 0, listen = 0, syn = 0, fw1 = 0, fw2 = 0, other = 0, total = 0;
        for (String line : text.split("\\r?\\n")) {
            String t = line.trim();
            if (t.isEmpty()) continue;
            String[] p = t.split("\\s+");
            if (p.length < 2) continue;
            int cnt = parseIntSafe(p[1], 0);
            total += cnt;
            switch (p[0].toUpperCase(Locale.ROOT)) {
                case "ESTAB", "ESTABLISHED" -> est += cnt;
                case "TIME-WAIT", "TIME_WAIT" -> tw += cnt;
                case "CLOSE-WAIT", "CLOSE_WAIT" -> cw += cnt;
                case "LISTEN" -> listen += cnt;
                case "SYN-RECV", "SYN_RECV" -> syn += cnt;
                case "FIN-WAIT-1", "FIN_WAIT1" -> fw1 += cnt;
                case "FIN-WAIT-2", "FIN_WAIT2" -> fw2 += cnt;
                default -> other += cnt;
            }
        }
        snap.setTcpStates(new TcpStateSummary(est, tw, cw, listen, syn, fw1, fw2, other, total));
    }

    private static void parseListeningPorts(String text, ServerInspectionSnapshot snap) {
        for (String line : text.split("\\r?\\n")) {
            String t = line.trim();
            if (t.isEmpty()) continue;
            String[] p = t.split("\\s+");
            if (p.length < 5) continue;
            String proto = p[0];
            String state = p[1];
            String local = p[4];
            String addr = local;
            String port = "";
            int lastColon = local.lastIndexOf(':');
            if (lastColon >= 0) {
                addr = local.substring(0, lastColon);
                port = local.substring(lastColon + 1);
            }
            String proc = "—";
            String pid = "—";
            Matcher m = SS_PROC_PATTERN.matcher(t);
            if (m.find()) {
                proc = m.group(1);
                pid = m.group(2);
            }
            snap.getListeningPorts().add(new ListeningPortEntry(proto, addr, port, state, pid, proc));
        }
    }

    private static void parseSystemdServices(String text, java.util.List<SystemdServiceEntry> target) {
        for (String line : text.split("\\r?\\n")) {
            String t = line.trim();
            if (t.isEmpty()) continue;
            // systemctl failed 前缀可能带有 "● "
            if (t.startsWith("●") || t.startsWith("*")) {
                t = t.substring(1).trim();
            }
            String[] p = t.split("\\s+", 5);
            if (p.length < 4) continue;
            target.add(new SystemdServiceEntry(p[0], p[1], p[2], p[3], p.length > 4 ? p[4] : ""));
        }
    }

    private static void parseContainers(String text, ServerInspectionSnapshot snap) {
        for (String line : text.split("\\r?\\n")) {
            String t = line.trim();
            if (t.isEmpty()) continue;
            String[] p = t.split("\\|", 6);
            if (p.length < 5) continue;
            snap.getContainers().add(new ContainerEntry(
                    p[0], p[1], p[2], p[3], p[4], p.length > 5 ? p[5] : ""));
        }
    }

    private static void parseJvmProcesses(String text, ServerInspectionSnapshot snap) {
        for (String line : text.split("\\r?\\n")) {
            String t = line.trim();
            if (t.isEmpty()) continue;
            String[] p = t.split("\\s+", 3);
            if (p.length < 2) continue;
            snap.getJvmProcesses().add(new JvmProcessEntry(p[0], p[1], p.length > 2 ? p[2] : ""));
        }
    }

    private static void parseGpus(String text, ServerInspectionSnapshot snap) {
        for (String line : text.split("\\r?\\n")) {
            String t = line.trim();
            if (t.isEmpty()) continue;
            String[] p = t.split(",");
            if (p.length < 7) continue;
            snap.getGpus().add(new GpuEntry(
                    p[0].trim(),
                    p[1].trim(),
                    parseIntSafe(p[2].trim(), 0),
                    parseDoubleSafe(p[3].trim(), 0),
                    parseDoubleSafe(p[4].trim(), 0),
                    parseIntSafe(p[5].trim(), 0),
                    p[6].trim() + " W"
            ));
        }
    }

    private static void parseKernelSection(String text, ServerInspectionSnapshot snap) {
        Map<String, String> kv = parseKvLines(text);
        String fileNr = kv.getOrDefault("FILE_NR", "");
        if (!fileNr.isBlank()) {
            String[] p = fileNr.trim().split("\\s+");
            if (p.length >= 3) {
                snap.setOpenFileHandles(parseLongSafe(p[0], 0L));
                snap.setMaxFileHandles(parseLongSafe(p[2], 0L));
            }
        }
        snap.setUlimitNofile(kv.get("ULIMIT_N"));
        snap.setUlimitNproc(kv.get("ULIMIT_U"));
        snap.setSomaxconn(kv.get("SOMAXCONN"));
        snap.setSwappiness(kv.get("SWAPPINESS"));
        snap.setIpLocalPortRange(kv.get("PORT_RANGE"));
        snap.setTcpTwReuse(kv.get("TW_REUSE"));
        snap.setOvercommitMemory(kv.get("OVERCOMMIT"));
        snap.setSelinuxStatus(kv.get("SELINUX"));
        snap.setFirewallStatus(kv.get("FIREWALL"));
        snap.setSshFailedLoginCount(parseIntSafe(kv.get("SSH_FAIL"), 0));
    }

    private static void parseLineList(String text, java.util.List<String> target) {
        for (String line : text.split("\\r?\\n")) {
            String t = line.trim();
            if (!t.isEmpty()) {
                target.add(t);
            }
        }
    }

    private static String extractTokenAfter(String src, String marker) {
        int idx = src.indexOf(marker);
        if (idx < 0) return "";
        String sub = src.substring(idx + marker.length()).trim();
        int sp = sub.indexOf(' ');
        return sp > 0 ? sub.substring(0, sp) : sub;
    }

    private static int parsePct(String raw) {
        if (raw == null) return 0;
        String clean = raw.replace("%", "").trim();
        return parseIntSafe(clean, 0);
    }

    private static int parseIntSafe(String s, int def) {
        if (s == null || s.isBlank()) return def;
        try {
            return Integer.parseInt(s.trim());
        } catch (NumberFormatException e) {
            return def;
        }
    }

    private static long parseLongSafe(String s, long def) {
        if (s == null || s.isBlank()) return def;
        try {
            return Long.parseLong(s.trim());
        } catch (NumberFormatException e) {
            return def;
        }
    }

    private static double parseDoubleSafe(String s, double def) {
        if (s == null || s.isBlank()) return def;
        try {
            return Double.parseDouble(s.trim());
        } catch (NumberFormatException e) {
            return def;
        }
    }
}
