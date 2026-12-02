package com.jgl.bovinishell.rag.ingest;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.stream.Stream;

/**
 * 默认内置生产 SRE 运维排障 Runbook 种子释放器 (DefaultRunbookSeeder)。
 * <p>
 * 当用户首次启用 Local RAG 且 {@code runbooks/} 目录为空时，原子化释放 3 篇高频生产排障手册模板，
 * 确保开箱即可体验自然语言与报错码混合语义检索。
 */
public final class DefaultRunbookSeeder {
    private static final Logger log = LoggerFactory.getLogger(DefaultRunbookSeeder.class);

    private DefaultRunbookSeeder() {
    }

    public static void seedIfEmpty(Path runbooksDir) {
        if (runbooksDir == null) {
            return;
        }
        try {
            Files.createDirectories(runbooksDir);
            try (Stream<Path> stream = Files.list(runbooksDir)) {
                boolean hasMarkdown = stream.anyMatch(p -> {
                    String fn = p.getFileName().toString().toLowerCase();
                    return fn.endsWith(".md") || fn.endsWith(".txt");
                });
                if (hasMarkdown) {
                    return;
                }
            }

            writeSeedAtomically(runbooksDir.resolve("sre-linux-tcp-and-fd-runbook.md"), """
                    # Linux 网络连接堆积 (TIME_WAIT / CLOSE_WAIT) 与文件句柄耗尽排障手册
                    Tags: linux, network, tcp, time_wait, close_wait, emfile, sysctl

                    ## 1. TIME_WAIT 连接飙升与本地端口耗尽 (Cannot assign requested address)
                    当高并发网关或反向代理短连接激增导致 `TIME_WAIT` 突破数万并报 `Cannot assign requested address` 时，优先核查临时端口范围与复用开关：
                    ```bash
                    ss -s && sysctl net.ipv4.ip_local_port_range net.ipv4.tcp_tw_reuse net.core.somaxconn
                    ```
                    推荐生产内核调优基线（写入 `/etc/sysctl.d/99-bovini-net.conf`）：
                    ```bash
                    sudo sysctl -w net.ipv4.ip_local_port_range="10240 65535" net.ipv4.tcp_tw_reuse=1
                    ```

                    ## 2. Too many open files (EMFILE) 文件描述符耗尽
                    当应用日志出现 `Too many open files` 时，分别检查操作系统全局句柄上限与目标进程 `Max open files` 限制：
                    ```bash
                    cat /proc/sys/fs/file-nr && ls -l /proc/$(pgrep -f java | head -n 1)/fd | wc -l
                    ```
                    """);

            writeSeedAtomically(runbooksDir.resolve("sre-jvm-oom-and-cpu-runbook.md"), """
                    # JVM 内存溢出 (OutOfMemoryError) 与 CPU 100% 线上应急 SOP
                    Tags: jvm, java, oom, gc, jstack, cpu

                    ## 1. Java Heap Space / GC Overhead 内存泄漏止血与采样
                    保留现场前切勿直接 `kill -9`，先统计存活对象直方图再评估滚动重启：
                    ```bash
                    jcmd $(pgrep -f java | head -n 1) GC.class_histogram | head -n 30
                    ```

                    ## 2. Java 进程 CPU 飙高定位热点线程栈
                    定位占用 CPU 最高的轻量级线程 TID 并转换为 16 进制检索 `jstack`：
                    ```bash
                    ps -mp $(pgrep -f java | head -n 1) -o THREAD,tid,time | sort -k2 -rn | head -n 10
                    ```
                    """);

            writeSeedAtomically(runbooksDir.resolve("sre-k8s-and-switch-console-runbook.md"), """
                    # Kubernetes Pod CrashLoopBackOff 与交换机 Console 排障手册
                    Tags: k8s, kubernetes, crashloopbackoff, switch, cisco, huawei, serial

                    ## 1. Pod CrashLoopBackOff / OOMKilled 退出码归因
                    优先读取前一个崩溃实例 (`--previous`) 的标准错误输出与 `ExitCode`（`137` 代表内存超限被 Cgroup OOMKill）：
                    ```bash
                    kubectl logs --previous --tail=100 <pod-name> -n default
                    ```

                    ## 2. 华为 VRP / 思科 IOS 交换机端口光衰与防环 err-disable 恢复
                    通过 BoviniShell 串口 (`9600 8N1`) 连接 Console 口排查物理光模块收发光功率及 BPDU 保护锁死状态：
                    ```bash
                    display interface brief | include DOWN
                    ```
                    """);
        } catch (Exception e) {
            log.debug("Seeding default runbooks skipped: {}", e.getMessage());
        }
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
