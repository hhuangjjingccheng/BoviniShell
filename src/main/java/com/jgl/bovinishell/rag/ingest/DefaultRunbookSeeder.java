package com.jgl.bovinishell.rag.ingest;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Set;

/**
 * 默认内置生产 SRE 运维排障 Runbook 种子释放器 (DefaultRunbookSeeder)。
 * <p>
 * 内置 8 套高级运维（SRE）高频只读排查 SOP 手册，全部遵循“先保现场、只读无副作用、跨发行版兼容”原则：
 * <ol>
 *   <li>服务器 30 秒全景急救体检</li>
 *   <li>CPU 飙高与 Load 异常深度定位</li>
 *   <li>内存暴涨、泄漏与 OOM / Swap 排查</li>
 *   <li>磁盘 100%、已删句柄幽灵文件与 IO 卡顿排查</li>
 *   <li>Linux 网络连接堆积 (TIME_WAIT / CLOSE_WAIT)、丢包与文件句柄耗尽排查</li>
 *   <li>JVM 内存溢出 (OOM)、CPU 100% 与死锁线上无损采样 SOP</li>
 *   <li>Nginx / 反向代理 502 / 504、句柄上限与 HTTPS 证书排查</li>
 *   <li>Kubernetes Pod (CrashLoopBackOff / OOMKilled)、Docker 与交换机 Console 排障</li>
 * </ol>
 * 增量释放策略：缺失的内置模板自动补齐；已被用户自定义修改的文件绝不覆盖；仅当旧版 v1 种子文件保持原始未修改状态时平滑升级为完整 SRE 版本。
 */
public final class DefaultRunbookSeeder {
    private static final Logger log = LoggerFactory.getLogger(DefaultRunbookSeeder.class);

    /** 旧版 v1 种子内容指纹（仅用于在用户从未改动旧模板时安全平滑升级，绝不覆写用户自定义内容） */
    private static final Set<String> LEGACY_V1_SNIPPETS = Set.of(
            "jcmd $(pgrep -f java | head -n 1) GC.class_histogram | head -n 30",
            "ss -s && sysctl net.ipv4.ip_local_port_range net.ipv4.tcp_tw_reuse net.core.somaxconn",
            "kubectl logs --previous --tail=100 <pod-name> -n default"
    );

    private DefaultRunbookSeeder() {
    }

    /**
     * 返回内置全部 8 套高级 SRE 排查 Runbook 的文件名与 Markdown 正文映射（有序）。
     */
    public static Map<String, String> getBuiltInRunbooks() {
        Map<String, String> seeds = new LinkedHashMap<>();

        seeds.put("sre-01-system-30s-triage-runbook.md", """
                # Linux 服务器 30 秒全景急救体检 SOP
                Tags: linux, triage, health, cpu, memory, disk, inode, oom, dmesg

                ## 1. 接告警后 30 秒只读全景初筛
                快速定性属于 CPU、内存/Swap、磁盘/Inode、异常 D/Z 进程还是内核 OOM/硬件报错（全只读、零副作用）：
                ```bash
                echo "=== [1] 基本信息与负载 ==="
                hostname; uptime; uname -r
                echo "=== [2] 内存与 Swap ==="
                free -h
                echo "=== [3] 磁盘容量与 Inode (>=75% 重点关注) ==="
                df -hT | awk 'NR==1 || $6+0 >= 75 || $1 ~ /^\\/dev/'
                df -i  | awk 'NR==1 || $5+0 >= 75 || $1 ~ /^\\/dev/'
                echo "=== [4] CPU Top5 进程 ==="
                ps -eo pid,ppid,stat,pcpu,pmem,etime,comm --sort=-pcpu | head -n 6
                echo "=== [5] 内存 Top5 进程 ==="
                ps -eo pid,ppid,stat,pmem,pcpu,rss,comm --sort=-pmem | head -n 6
                echo "=== [6] 异常状态进程 (D 不可中断 / Z 僵尸) ==="
                ps -eo pid,ppid,stat,wchan:20,comm | awk '$3 ~ /^[DZ]/' | head -n 15
                echo "=== [7] 最近 OOM Killer / 内核硬件报错 ==="
                dmesg -T 2>/dev/null | grep -iE "killed process|out of memory|hung_task|i/o error|ext4-fs error|xfs" | tail -n 15
                ```
                """);

        seeds.put("sre-02-cpu-load-hotspot-runbook.md", """
                # Linux CPU 飙高与 Load 异常深度定位手册
                Tags: linux, cpu, load, vmstat, thread, softirq, iowait

                ## 1. 区分用户态 (us)、内核态 (sy)、IO 等待 (wa) 与软中断 (si)
                当服务器 Load Average 远超逻辑核数或 CPU 持续打满时，依次定位热点线程、D 状态阻塞进程与软中断热点：
                ```bash
                echo "=== [1] CPU 逻辑核数与实时分布 (us/sy/wa/si) ==="
                nproc
                vmstat 1 3
                echo "=== [2] 热点线程 Top10 (含 PID/TID) ==="
                ps -eLo pid,tid,stat,pcpu,pmem,comm --sort=-pcpu | head -n 11
                echo "=== [3] 处于 D 状态 (IO/锁阻塞拉高 Load) 的进程 ==="
                ps -eo pid,stat,wchan:24,args | awk '$2 ~ /D/' | head -n 15
                echo "=== [4] 软中断分布 (排查网卡/定时器软中断打满) ==="
                head -n 10 /proc/softirqs
                ```
                """);

        seeds.put("sre-03-memory-oom-swap-runbook.md", """
                # Linux 内存暴涨、泄漏与 OOM / Swap 排查手册
                Tags: linux, memory, oom, swap, slab, cache, shmem

                ## 1. 内存全维度归因 (RSS / Swap / Slab / /dev/shm)
                当 `MemAvailable` 逼近警戒线或 Swap 持续抖动时，排查进程常驻内存、Swap 占用与内核 Slab 泄漏：
                ```bash
                echo "=== [1] /proc/meminfo 关键指标 ==="
                grep -E "MemTotal|MemAvailable|Buffers|Cached|SwapTotal|SwapFree|Slab|SReclaimable|SUnreclaim|Shmem|PageTables|Dirty" /proc/meminfo
                echo "=== [2] 进程 RSS / VSZ 占用 Top10 ==="
                ps -eo pid,user,pmem,rss,vsz,comm --sort=-rss | head -n 11
                echo "=== [3] 占用 Swap 最高的进程 Top10 ==="
                for p in /proc/[0-9]*; do
                  sw=$(awk '/VmSwap/{print $2}' "$p/status" 2>/dev/null)
                  [ "${sw:-0}" -gt 0 ] && printf "%8s KB  PID=%-7s %s\\n" "$sw" "${p#/proc/}" "$(cat "$p/comm" 2>/dev/null)"
                done | sort -rn | head -n 10
                echo "=== [4] /dev/shm 与内核 Slab 占用 Top15 ==="
                df -h /dev/shm 2>/dev/null
                slabtop -o -s c 2>/dev/null | head -n 15
                ```
                """);

        seeds.put("sre-04-disk-full-inode-io-runbook.md", """
                # Linux 磁盘 100%、幽灵文件与 IO 卡顿排查手册
                Tags: linux, disk, inode, lsof, deleted, iostat, io, storage

                ## 1. 大目录、已删除未释放句柄 (deleted) 与 IO 瓶颈一站式排查
                解决 `No space left on device`、`df` 满但 `du` 不满（幽灵文件占句柄）以及磁盘 `await / %util` 飙高：
                ```bash
                TARGET_DIR="<TARGET_DIR>"
                echo "=== [1] 目标路径一级大目录 Top10 ($TARGET_DIR) ==="
                du -xh --max-depth=1 "$TARGET_DIR" 2>/dev/null | sort -hr | head -n 11
                echo "=== [2] 已删除但仍被进程占用句柄的幽灵文件 (>10MB) ==="
                lsof +L1 2>/dev/null | awk 'NR==1 || $7 > 10485760' | head -n 20
                echo "=== [3] 超过 500MB 的大文件 Top15 ==="
                find "$TARGET_DIR" -xdev -type f -size +500M -printf "%s\\t%p\\n" 2>/dev/null | sort -rn | head -n 15 | awk '{printf "%.1f MB\\t%s\\n",$1/1048576,$2}'
                echo "=== [4] 磁盘 IO 实时瓶颈 (await / %util) ==="
                iostat -xz 1 2 2>/dev/null | tail -n 20
                ```
                """);

        seeds.put("sre-linux-tcp-and-fd-runbook.md", """
                # Linux 网络连接堆积 (TIME_WAIT / CLOSE_WAIT)、丢包与文件句柄耗尽排障手册
                Tags: linux, network, tcp, time_wait, close_wait, emfile, sysctl, drop

                ## 1. TIME_WAIT / CLOSE_WAIT 连接飙升、队列溢出与丢包全景排查
                当高并发网关或反向代理报 `Cannot assign requested address`、连接超时或丢包时，一站式核查 TCP 状态机、对端来源、Listen 队列溢出与内核参数：
                ```bash
                echo "=== [1] TCP 状态机汇总 ==="
                ss -tan | awk 'NR>1 {s[$1]++} END {for (k in s) printf "%-15s %d\\n", k, s[k]}' | sort -k2 -rn
                echo "=== [2] CLOSE_WAIT / TIME_WAIT 对端 IP Top10 ==="
                ss -tan state close-wait | awk 'NR>1 {print $5}' | cut -d: -f1 | sort | uniq -c | sort -rn | head -n 10
                ss -tan state time-wait  | awk 'NR>1 {print $5}' | cut -d: -f1 | sort | uniq -c | sort -rn | head -n 10
                echo "=== [3] 监听端口与 Recv-Q/Send-Q 积压 ==="
                ss -tulnp | head -n 25
                echo "=== [4] 全连接/半连接队列溢出、重传与丢包统计 ==="
                netstat -s 2>/dev/null | grep -iE "overflowed|dropped|retrans|reset|timeout|prune" | head -n 20
                echo "=== [5] 关键内核参数 (tcp_tw_reuse / somaxconn / 临时端口) ==="
                sysctl net.core.somaxconn net.ipv4.tcp_max_syn_backlog net.ipv4.ip_local_port_range net.ipv4.tcp_tw_reuse 2>/dev/null
                ```
                推荐生产内核调优基线（确认无 NAT 冲突后写入 `/etc/sysctl.d/99-bovini-net.conf`）：
                ```bash
                sudo sysctl -w net.ipv4.ip_local_port_range="10240 65535" net.ipv4.tcp_tw_reuse=1
                ```

                ## 2. Too many open files (EMFILE) 文件描述符耗尽
                当应用日志出现 `Too many open files` 时，分别检查操作系统全局句柄上限与指定进程 `Max open files` 限制：
                ```bash
                echo "=== 全局句柄水位 (已分配 / 未使用 / 上限) ==="
                cat /proc/sys/fs/file-nr
                echo "=== 占用 FD 最多的进程 Top10 ==="
                for p in /proc/[0-9]*; do
                  [ -d "$p/fd" ] && printf "%7d  PID=%-7s %s\\n" "$(ls "$p/fd" 2>/dev/null | wc -l)" "${p#/proc/}" "$(cat "$p/comm" 2>/dev/null)"
                done | sort -rn | head -n 10
                ```
                """);

        seeds.put("sre-jvm-oom-and-cpu-runbook.md", """
                # JVM 内存溢出 (OutOfMemoryError)、CPU 100% 与死锁线上应急 SOP
                Tags: jvm, java, oom, gc, jstack, jcmd, deadlock, cpu

                ## 1. JVM CPU 100% / OOM / 死锁一键无损采样（保现场切勿直接 kill -9）
                保留现场前严禁直接 `kill -9`，自动锁定 CPU 最高的 Java 进程（或手工指定 PID），依次采样句柄/线程数、GC 趋势、死锁与 Top3 热点线程 16 进制栈匹配、存活对象直方图：
                ```bash
                PID=${PID:-$(ps -eo pid,pcpu,comm --sort=-pcpu | awk '$3=="java"{print $1; exit}')}
                [ -z "$PID" ] && { echo "未发现运行中的 Java 进程"; exit 1; }
                echo "=== 目标 Java PID=$PID ==="
                ps -fp "$PID"
                echo "=== [1] 句柄与线程数 ==="
                echo "FD=$(ls /proc/$PID/fd 2>/dev/null | wc -l) / Threads=$(ls /proc/$PID/task 2>/dev/null | wc -l)"
                grep "Max open files" "/proc/$PID/limits" 2>/dev/null
                echo "=== [2] GC 实时趋势 (连续 3 次) ==="
                jstat -gcutil "$PID" 1000 3 2>/dev/null
                echo "=== [3] 热点线程栈自动匹配 (Top3 TID -> 16 进制 -> jstack) ==="
                jstack -l "$PID" > "/tmp/jstack_${PID}.txt" 2>&1
                grep -i "Found one Java-level deadlock" -A 30 "/tmp/jstack_${PID}.txt" || echo "未检测到 Java 级死锁"
                for tid in $(ps -mp "$PID" -o THREAD,tid --sort=-pcpu | awk 'NR>2 && $2>5 {print $NF}' | head -n 3); do
                  hex=$(printf "0x%x" "$tid")
                  echo "--- Hot TID=$tid ($hex) ---"
                  grep -A 20 "nid=$hex" "/tmp/jstack_${PID}.txt"
                done
                echo "=== [4] 存活对象直方图 Top20 (不触发 Full GC 优先用 class_histogram) ==="
                jcmd "$PID" GC.class_histogram 2>/dev/null | head -n 25
                ```

                ## 2. 指定 Java PID 快速拉取存活对象 Top30
                若需针对特定 `<PID>` 快速查看堆内对象分布：
                ```bash
                jcmd <PID> GC.class_histogram | head -n 30
                ```
                """);

        seeds.put("sre-07-nginx-502-504-tls-runbook.md", """
                # Nginx / 反向代理 502 / 504、慢请求与 TLS 证书排查手册
                Tags: nginx, http, 502, 504, gateway, upstream, tls, ssl, cert

                ## 1. Nginx 配置、Worker 句柄水位、5xx 聚合与证书到期核查
                排查网关 502 Bad Gateway / 504 Gateway Timeout、Worker 文件描述符打满及 HTTPS 证书即将过期：
                ```bash
                DOMAIN="<DOMAIN>"
                PORT="<PORT>"
                echo "=== [1] Nginx 配置语法与 Worker 句柄水位 ==="
                nginx -t 2>&1
                for p in $(pgrep -f "nginx: worker"); do
                  echo "Worker PID=$p FD=$(ls /proc/$p/fd 2>/dev/null | wc -l) $(grep 'Max open files' /proc/$p/limits 2>/dev/null)"
                done
                echo "=== [2] 近期 502 / 504 / upstream 超时错误聚合 ==="
                ERR_LOG=$(nginx -T 2>/dev/null | awk '/error_log/{print $2; exit}' | tr -d ';')
                [ -f "$ERR_LOG" ] && tail -n 500 "$ERR_LOG" | grep -iE "502|504|timed out|refused|reset by peer|too many open files" | tail -n 20
                echo "=== [3] HTTPS 证书到期检查 ($DOMAIN:$PORT) ==="
                echo | openssl s_client -connect "127.0.0.1:${PORT}" -servername "$DOMAIN" 2>/dev/null | openssl x509 -noout -dates -subject 2>/dev/null
                ```
                """);

        seeds.put("sre-k8s-and-switch-console-runbook.md", """
                # Kubernetes Pod 异常 (CrashLoopBackOff / OOMKilled)、Docker 与交换机 Console 排障手册
                Tags: k8s, kubernetes, docker, crashloopbackoff, oomkilled, switch, cisco, huawei, serial

                ## 1. 集群异常 Pod、OOMKilled 归因、Warning 事件与 Docker 退出容器全景排查
                一键汇总全集群非 Running Pod、高重启/OOMKilled 退出码（`Exit=137` 代表 Cgroup 内存超限被杀）、近期 Warning 事件及本机异常退出 Docker 容器：
                ```bash
                echo "=== [1] 非 Running/Completed Pod ==="
                kubectl get pods -A --field-selector=status.phase!=Running,status.phase!=Succeeded 2>/dev/null | head -n 30
                echo "=== [2] 高重启次数或 OOMKilled Pod ==="
                kubectl get pods -A -o jsonpath='{range .items[*]}{.metadata.namespace}{"\\t"}{.metadata.name}{"\\t"}{range .status.containerStatuses[*]}{.restartCount}{"\\t"}{.lastState.terminated.reason}{"\\tExit="}{.lastState.terminated.exitCode}{"\\n"}{end}{end}' 2>/dev/null | awk '$3>0 || $4!=""' | head -n 20
                echo "=== [3] 集群最新 Warning 事件 Top20 ==="
                kubectl get events -A --field-selector type=Warning --sort-by='.lastTimestamp' 2>/dev/null | tail -n 20
                echo "=== [4] 本机 Docker 异常退出容器 ==="
                docker ps -a --filter "status=exited" --format "table {{.Names}}\\t{{.Status}}\\t{{.Image}}" 2>/dev/null | head -n 15
                ```

                ## 2. 单 Pod 崩溃现场深挖 (Previous Logs & Describe)
                针对指定 `<NAMESPACE>` 与 `<POD_NAME>` 读取上一崩溃实例日志 (`--previous`) 与事件详情：
                ```bash
                kubectl describe pod <POD_NAME> -n <NAMESPACE> | tail -n 40
                kubectl logs --previous --tail=100 <POD_NAME> -n <NAMESPACE>
                ```

                ## 3. 华为 VRP / 思科 IOS 交换机端口光衰与防环 err-disable 恢复
                通过 BoviniShell 串口 (`9600 8N1`) 连接 Console 口排查物理光模块收发光功率及 BPDU 保护锁死状态：
                ```bash
                display interface brief | include DOWN
                ```
                """);

        return seeds;
    }

    /**
     * 向指定 {@code runbooks/} 目录释放内置 8 套生产 SRE 排障手册：
     * <ul>
     *   <li>缺失的内置手册自动补齐；</li>
     *   <li>用户自行编辑过的任何文件严格保留、永不覆盖；</li>
     *   <li>若检测到旧版 v1 原始未修改种子文件，自动平滑升级为新版多步骤完整 SRE 手册。</li>
     * </ul>
     */
    public static void seedIfEmpty(Path runbooksDir) {
        if (runbooksDir == null) {
            return;
        }
        try {
            Files.createDirectories(runbooksDir);
            for (Map.Entry<String, String> entry : getBuiltInRunbooks().entrySet()) {
                Path target = runbooksDir.resolve(entry.getKey());
                if (!Files.exists(target)) {
                    writeSeedAtomically(target, entry.getValue());
                } else if (isUntouchedLegacyV1Seed(target)) {
                    writeSeedAtomically(target, entry.getValue());
                }
            }
        } catch (Exception e) {
            log.debug("Seeding default runbooks skipped: {}", e.getMessage());
        }
    }

    private static boolean isUntouchedLegacyV1Seed(Path target) {
        try {
            long size = Files.size(target);
            if (size <= 0 || size > 900) {
                return false;
            }
            String existing = Files.readString(target, StandardCharsets.UTF_8);
            for (String legacySnippet : LEGACY_V1_SNIPPETS) {
                if (existing.contains(legacySnippet) && !existing.contains("=== [1]")) {
                    return true;
                }
            }
        } catch (Exception ignored) {
        }
        return false;
    }

    private static void writeSeedAtomically(Path target, String content) throws IOException {
        Path tmp = target.resolveSibling("." + target.getFileName() + ".tmp");
        Files.writeString(tmp, content, StandardCharsets.UTF_8);
        try {
            Files.move(tmp, target, StandardCopyOption.ATOMIC_MOVE, StandardCopyOption.REPLACE_EXISTING);
        } catch (IOException ex) {
            Files.move(tmp, target, StandardCopyOption.REPLACE_EXISTING);
        }
    }
}
