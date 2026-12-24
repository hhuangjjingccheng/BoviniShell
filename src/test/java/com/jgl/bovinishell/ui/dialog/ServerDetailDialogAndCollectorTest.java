package com.jgl.bovinishell.ui.dialog;

import com.jgl.bovinishell.config.AppConfig;
import com.jgl.bovinishell.config.AppConstants;
import com.jgl.bovinishell.core.monitor.ServerInspectionCollector;
import com.jgl.bovinishell.core.monitor.ServerInspectionSnapshot;
import com.jgl.bovinishell.core.monitor.ServerInspectionSnapshot.*;
import com.jgl.bovinishell.utils.ThemeUtils;
import org.junit.jupiter.api.Assumptions;
import org.junit.jupiter.api.Test;

import javax.imageio.ImageIO;
import javax.swing.*;
import javax.swing.table.DefaultTableModel;
import java.awt.*;
import java.awt.image.BufferedImage;
import java.io.File;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.atomic.AtomicReference;

import static org.junit.jupiter.api.Assertions.*;

/**
 * 资深运维服务器深度巡检采集器 ({@link ServerInspectionCollector})、
 * 健康告警引擎 ({@link ServerInspectionSnapshot#evaluateHealthAlerts()})
 * 以及非模态诊断窗口 ({@link ServerDetailDialog}) 综合回归测试。
 */
class ServerDetailDialogAndCollectorTest {

    private static String sampleFullProbeOutput() {
        return """
                ===SEC_HOST===
                HOSTNAME=prod-api-01
                OS=Ubuntu 22.04.5 LTS
                KERNEL=5.15.0-119-generic
                ARCH=x86_64
                VIRT=kvm
                UPTIME=up 19 weeks, 2 days, 7 hours, 37 minutes
                BOOT=2026-07-12 10:15:00
                TZ=Asia/Shanghai (CST, +0800)
                NTP=yes active
                USER=root
                WHO=root@pts/0, ops@pts/1
                ===SEC_CPU===
                MODEL=Intel(R) Xeon(R) Platinum 8369B CPU @ 2.70GHz
                SOCKETS=1
                CORES=2
                LOGICAL=4
                MHZ=2700.000
                LOAD=6.80 5.40 4.20 3/312 19284
                TOPCPU=%Cpu(s): 42.5 us, 11.2 sy,  0.0 ni, 11.0 id, 22.3 wa,  0.0 hi,  0.5 si, 12.5 st
                ===SEC_MEM===
                MemTotal:        8192000 kB
                MemFree:          204800 kB
                MemAvailable:     819200 kB
                Buffers:          262144 kB
                Cached:          1048576 kB
                Slab:             524288 kB
                SwapTotal:       1048576 kB
                SwapFree:              0 kB
                ===SEC_PROC_STAT===
                245 4 2 3
                ===SEC_TOP_CPU===
                 1042     1 java             Sl   185.4 38.2 3120000 6200000 12-03:10:00 /usr/bin/java -Xmx4g -jar /opt/app/order-service.jar
                  812     1 nginx            S     12.3  1.5  122880  409600 19-01:00:00 nginx: worker process
                ===SEC_TOP_MEM===
                 1042     1 java             Sl   185.4 38.2 3120000 6200000 12-03:10:00 /usr/bin/java -Xmx4g -jar /opt/app/order-service.jar
                  900     1 mysqld           Ssl   22.1 29.5 2416640 4800000 19-01:00:00 /usr/sbin/mysqld
                ===SEC_ABNORMAL_PROC===
                 4410  1042 worker           Z      0.0  0.0       0       0    02:15:00 [worker] <defunct>
                 4411     2 kworker/u8       D      0.2  0.0       0       0    00:03:11 [kworker/u8:2]
                ===SEC_DF_SPACE===
                /dev/vda1      ext4      40G   36G  4.0G  90% /
                tmpfs          tmpfs    805M     0  805M   0% /dev/shm
                overlay        overlay   40G   36G  4.0G  90% /var/lib/docker/overlay2/abc/merged
                /dev/vdb1      xfs      200G  120G   80G  60% /data
                ===SEC_DF_INODE===
                /dev/vda1     2621440 2359296  262144   90% /
                tmpfs          206000       1  205999    1% /dev/shm
                overlay       2621440 2359296  262144   90% /var/lib/docker/overlay2/abc/merged
                /dev/vdb1    10485760  524288 9961472    5% /data
                ===SEC_LSBLK===
                NAME="vda" TYPE="disk" SIZE="40G" FSTYPE="" MOUNTPOINT="" ROTA="0" MODEL="Virtio Block"
                NAME="vdb" TYPE="disk" SIZE="200G" FSTYPE="" MOUNTPOINT="" ROTA="1" MODEL="Seagate HDD"
                ===SEC_DISKSTATS===
                vda 120000 450000 2048000 8192000 3
                vdb 5000 12000 102400 204800 0
                ===SEC_NET_IF===
                1: lo    inet 127.0.0.1/8 scope host lo
                2: eth0    inet 47.116.42.175/24 brd 47.116.42.255 scope global eth0
                2: eth0    inet6 fe80::1/64 scope link
                ===SEC_NET_LINK===
                1: lo: <LOOPBACK,UP,LOWER_UP> mtu 65536 qdisc noqueue state UNKNOWN mode DEFAULT
                2: eth0: <BROADCAST,MULTICAST,UP,LOWER_UP> mtu 1500 qdisc fq_codel state UP mode DEFAULT link/ether 00:16:3e:01:02:03 brd ff:ff:ff:ff:ff:ff
                ===SEC_NET_DEV===
                   lo: 1024000 1000 0 0 0 0 0 0 1024000 1000 0 0 0 0 0 0
                 eth0: 5368709120 9000000 3 12 0 0 0 0 2147483648 6000000 1 4 0 0 0 0
                ===SEC_ROUTE_DNS===
                ROUTE=default via 47.116.42.1 dev eth0 proto static
                DNS=223.5.5.5
                DNS=8.8.8.8
                ===SEC_TCP_STATE===
                ESTAB 420
                TIME-WAIT 6200
                CLOSE-WAIT 135
                LISTEN 12
                SYN-RECV 8
                ===SEC_LISTEN_PORTS===
                tcp LISTEN 0 4096 0.0.0.0:80 0.0.0.0:* users:(("nginx",pid=812,fd=6))
                tcp LISTEN 0 128 127.0.0.1:3306 0.0.0.0:* users:(("mysqld",pid=900,fd=21))
                udp UNCONN 0 0 0.0.0.0:53 0.0.0.0:* users:(("systemd-resolve",pid=412,fd=12))
                ===SEC_SVC_FAILED===
                redis-server.service loaded failed failed Advanced key-value store
                ===SEC_SVC_ACTIVE===
                nginx.service loaded active running A high performance web server
                mysql.service loaded active running MySQL Community Server
                ===SEC_CONTAINERS===
                docker|a1b2c3d4e5f6|api-gateway|nginx:1.25|Up 12 days (healthy)|0.0.0.0:443->443/tcp
                docker|f6e5d4c3b2a1|worker-job|app/worker:2.1|Exited (137) 5 minutes ago|
                ===SEC_JVM===
                1042 /opt/app/order-service.jar -Xmx4g -XX:+UseG1GC
                ===SEC_GPU===
                0, NVIDIA A10, 72, 16384, 24576, 68, 135.4
                ===SEC_CRON===
                */5 * * * * /usr/local/bin/healthcheck.sh
                ===SEC_KERNEL===
                FILE_NR=85000 0 100000
                ULIMIT_N=65535
                ULIMIT_U=31820
                SOMAXCONN=4096
                SWAPPINESS=60
                PORT_RANGE=32768 60999
                TW_REUSE=2
                OVERCOMMIT=0
                SELINUX=Disabled
                FIREWALL=Status: active
                SSH_FAIL=482
                ===SEC_OOM===
                [Wed Nov 25 21:14:02 2026] Out of memory: Killed process 39201 (java) total-vm:8123456kB
                ===SEC_DMESG_ERR===
                [Wed Nov 25 21:14:03 2026] blk_update_request: I/O error, dev vdb, sector 992012
                ===SEC_LAST_LOGIN===
                root     pts/0        192.168.1.10     Wed Nov 25 20:00   still logged in
                """;
    }

    @Test
    void parseFullProbeOutputAndEvaluateAllHealthAlerts() {
        ServerInspectionSnapshot snap = ServerInspectionCollector.parse("47.116.42.175", sampleFullProbeOutput());

        // 1. Host & CPU & Memory
        assertEquals("prod-api-01", snap.getHostname());
        assertEquals("Ubuntu 22.04.5 LTS", snap.getOsPrettyName());
        assertEquals("5.15.0-119-generic", snap.getKernelVersion());
        assertEquals("kvm", snap.getVirtualization());
        assertEquals(4, snap.getLogicalCores());
        assertEquals(6.80, snap.getLoad1(), 0.01);
        assertEquals(42.5, snap.getCpuUserPct(), 0.01);
        assertEquals(22.3, snap.getCpuIowaitPct(), 0.01);
        assertEquals(12.5, snap.getCpuStealPct(), 0.01);
        assertEquals(89.0, snap.getCpuUsedPct(), 0.01);
        assertEquals(8000L, snap.getMemTotalMb());
        assertEquals(90.0, snap.getMemUsedPct(), 0.5);
        assertEquals(100.0, snap.getSwapUsedPct(), 0.1);
        assertEquals(245, snap.getTotalProcesses());
        assertEquals(2, snap.getZombieProcesses());
        assertEquals(3, snap.getUninterruptibleProcesses());

        // 2. Processes
        assertEquals(2, snap.getTopCpuProcesses().size());
        assertEquals(1042, snap.getTopCpuProcesses().get(0).pid());
        assertEquals(2, snap.getAbnormalProcesses().size());

        // 3. Storage & Inode & lsblk & diskstats
        assertEquals(4, snap.getDiskUsages().size());
        DiskUsageEntry rootDisk = snap.getDiskUsages().stream()
                .filter(d -> "/".equals(d.mountPoint()))
                .findFirst().orElseThrow();
        assertFalse(rootDisk.virtualFs());
        assertEquals(90, rootDisk.usePct());
        assertEquals(90, rootDisk.inodeUsePct());
        long virtualCount = snap.getDiskUsages().stream().filter(DiskUsageEntry::virtualFs).count();
        assertEquals(2, virtualCount); // tmpfs + overlay
        assertEquals(2, snap.getBlockDevices().size());
        assertEquals("SSD / NVMe", snap.getBlockDevices().get(0).mediaType());
        assertEquals("HDD", snap.getBlockDevices().get(1).mediaType());
        assertEquals(2, snap.getDiskIos().size());

        // 4. Network & TCP & Ports
        assertTrue(snap.getNetworkInterfaces().stream().anyMatch(n -> "eth0".equals(n.name()) && n.rxDropped() == 12));
        assertTrue(snap.getDefaultRoute().contains("47.116.42.1"));
        assertEquals(List.of("223.5.5.5", "8.8.8.8"), snap.getDnsServers());
        assertEquals(420, snap.getTcpStates().established());
        assertEquals(6200, snap.getTcpStates().timeWait());
        assertEquals(135, snap.getTcpStates().closeWait());
        assertEquals(3, snap.getListeningPorts().size());
        assertEquals("nginx", snap.getListeningPorts().get(0).processName());
        assertEquals("812", snap.getListeningPorts().get(0).pid());

        // 5. Services, Containers, JVM, GPU, Cron
        assertEquals(1, snap.getFailedServices().size());
        assertEquals("redis-server.service", snap.getFailedServices().get(0).unit());
        assertEquals(2, snap.getActiveServices().size());
        assertEquals(2, snap.getContainers().size());
        assertEquals(1, snap.getJvmProcesses().size());
        assertEquals(1, snap.getGpus().size());
        assertTrue(snap.getCronSummary().contains("healthcheck.sh"));

        // 6. Kernel & Security
        assertEquals(85000L, snap.getOpenFileHandles());
        assertEquals(100000L, snap.getMaxFileHandles());
        assertEquals(482, snap.getSshFailedLoginCount());
        assertEquals(1, snap.getOomEvents().size());
        assertEquals(1, snap.getKernelErrors().size());
        assertEquals(1, snap.getRecentLogins().size());

        // 7. Auto Health Alerts verification
        List<HealthAlert> alerts = snap.getHealthAlerts();
        assertFalse(alerts.isEmpty());
        assertTrue(alerts.stream().anyMatch(a -> a.title().contains("1 分钟负载过高")));
        assertTrue(alerts.stream().anyMatch(a -> a.title().contains("CPU I/O Wait 偏高")));
        assertTrue(alerts.stream().anyMatch(a -> a.title().contains("CPU Steal")));
        assertTrue(alerts.stream().anyMatch(a -> a.title().contains("物理内存使用率告警")));
        assertTrue(alerts.stream().anyMatch(a -> a.title().contains("Swap")));
        assertTrue(alerts.stream().anyMatch(a -> a.title().contains("僵尸进程")));
        assertTrue(alerts.stream().anyMatch(a -> a.title().contains("不可中断睡眠进程")));
        assertTrue(alerts.stream().anyMatch(a -> a.title().contains("空间使用率")));
        assertTrue(alerts.stream().anyMatch(a -> a.title().contains("Inode 使用率")));
        assertTrue(alerts.stream().anyMatch(a -> a.title().contains("CLOSE_WAIT")));
        assertTrue(alerts.stream().anyMatch(a -> a.title().contains("TIME_WAIT")));
        assertTrue(alerts.stream().anyMatch(a -> a.title().contains("失败的系统服务")));
        assertTrue(alerts.stream().anyMatch(a -> a.title().contains("OOM Killer")));
        assertTrue(alerts.stream().anyMatch(a -> a.title().contains("打开文件句柄")));
        assertTrue(alerts.stream().allMatch(a -> a.suggestedCommand() != null && !a.suggestedCommand().isBlank()));

        // 8. Export Reports (Markdown & JSON)
        String md = snap.toMarkdownReport();
        assertTrue(md.contains("# 服务器深度巡检报告 — prod-api-01"));
        assertTrue(md.contains("redis-server.service"));
        assertTrue(md.contains("nginx"));

        String json = snap.toJsonReport();
        assertTrue(json.startsWith("{") && json.endsWith("}"));
        assertTrue(json.contains("\"hostname\": \"prod-api-01\""));
        assertTrue(json.contains("Killed process 39201"));
    }

    @Test
    void parseEmptyOutputGracefullyWithoutThrowing() {
        ServerInspectionSnapshot snap = ServerInspectionCollector.parse("10.0.0.1", "");
        assertEquals("10.0.0.1", snap.getHostIp());
        assertTrue(snap.getHealthAlerts().isEmpty());
        assertNotNull(snap.toMarkdownReport());
        assertNotNull(snap.toJsonReport());
    }

    @Test
    void serverDetailDialogRendersAllSixCategoriesAndFiltersVirtualFs() throws Exception {
        Assumptions.assumeFalse(GraphicsEnvironment.isHeadless(), "Requires non-headless AWT environment");

        ServerInspectionSnapshot snap = ServerInspectionCollector.parse("47.116.42.175", sampleFullProbeOutput());
        List<String> dispatchedCommands = new ArrayList<>();
        AtomicReference<ServerDetailDialog> dialogRef = new AtomicReference<>();

        SwingUtilities.invokeAndWait(() -> {
            ServerDetailDialog dialog = new ServerDetailDialog(null, "47.116.42.175", null, dispatchedCommands::add);
            dialogRef.set(dialog);
            dialog.applySnapshot(snap);

            // Verify independent top-level JFrame semantics (never blocks MainWindow or modal dialogs)
            assertInstanceOf(JFrame.class, dialog);
            assertNull(dialog.getOwner(), "ServerDetailDialog must have no parent owner so it can freely move behind/beside MainWindow");
            assertEquals(Dialog.ModalExclusionType.APPLICATION_EXCLUDE, dialog.getModalExclusionType());
            assertFalse(dialog.isAlwaysOnTop(), "Should default to non-pinned independent window");

            assertEquals(6, dialog.getNavList().getModel().getSize());
            assertTrue(dialog.getNavList().getModel().getElementAt(0).contains("告警") ||
                    dialog.getNavList().getModel().getElementAt(0).contains("("));
            assertTrue(dialog.getNavList().getModel().getElementAt(4).contains("1 异常"));

            // Processes, Ports, Failed Services, Containers, JVM all populated
            assertEquals(2, dialog.getProcTable().getRowCount());
            assertEquals(3, dialog.getPortTable().getRowCount());
            assertEquals(1, dialog.getFailedSvcTable().getRowCount());
            assertEquals(2, dialog.getContainerTable().getRowCount());
            assertEquals(1, dialog.getJvmTable().getRowCount());

            // Virtual FS hidden by default (only / and /data shown), unchecking reveals tmpfs + overlay
            assertTrue(dialog.getHideVirtualFsCheckBox().isSelected());
            assertEquals(2, dialog.getDiskTable().getRowCount());
            dialog.getHideVirtualFsCheckBox().doClick();
            assertEquals(4, dialog.getDiskTable().getRowCount());

            // Verify switching across all 6 navigation categories works without error
            for (int i = 0; i < 6; i++) {
                dialog.selectCategory(i);
            }

            // Verify scrollable overview card tracks viewport width (no right-edge clipping)
            dialog.selectCategory(0);
            dialog.setSize(980, 680);
            dialog.validate();
            verifyScrollViewsTrackViewportWidth(dialog.getContentPane());

            // Clean up
            dialog.dispose();
        });

        assertNotNull(dialogRef.get());
        assertSame(snap, dialogRef.get().getLatestSnapshot());
    }

    @Test
    void serverDetailDialogTablesCapVisibleHeightAtTenRowsAndShowAllWhenFewer() throws Exception {
        assertEquals(0, ServerDetailDialog.computeVisibleRows(0));
        assertEquals(2, ServerDetailDialog.computeVisibleRows(2));
        assertEquals(10, ServerDetailDialog.computeVisibleRows(10));
        assertEquals(10, ServerDetailDialog.computeVisibleRows(14));
        assertEquals(10, ServerDetailDialog.computeVisibleRows(40));

        Assumptions.assumeFalse(GraphicsEnvironment.isHeadless(), "Requires non-headless AWT environment");

        ServerInspectionSnapshot snap = ServerInspectionCollector.parse("47.116.42.175", sampleFullProbeOutput());
        // 追加至 15 个监听端口与 25 个运行中服务，验证 >10 默认展示 10 行；容器 2 条与挂载点 2->4 条验证 <=10 展示全部
        snap.getListeningPorts().clear();
        for (int i = 0; i < 15; i++) {
            snap.getListeningPorts().add(new ListeningPortEntry("tcp", "0.0.0.0", String.valueOf(8000 + i), "LISTEN", String.valueOf(1000 + i), "svc-" + i));
        }
        snap.getActiveServices().clear();
        for (int i = 0; i < 25; i++) {
            snap.getActiveServices().add(new SystemdServiceEntry("svc-" + i + ".service", "loaded", "active", "running", "Service " + i));
        }
        snap.getFailedServices().clear();

        SwingUtilities.invokeAndWait(() -> {
            ServerDetailDialog dialog = new ServerDetailDialog(null, "47.116.42.175", null, null);
            try {
                dialog.applySnapshot(snap);

                // >10 条：监听端口 (15条) 与运行中服务 (25条) 均严格按 10 行高度展示
                JTable portTable = dialog.getPortTable();
                JScrollPane portSp = (JScrollPane) SwingUtilities.getAncestorOfClass(JScrollPane.class, portTable);
                assertEquals(headerHeightOf(portTable) + 10 * portTable.getRowHeight() + 2, portSp.getPreferredSize().height,
                        "超过 10 条的监听端口表应默认展示 10 行");

                JTable activeSvcTable = dialog.getActiveSvcTable();
                JScrollPane activeSvcSp = (JScrollPane) SwingUtilities.getAncestorOfClass(JScrollPane.class, activeSvcTable);
                assertEquals(headerHeightOf(activeSvcTable) + 10 * activeSvcTable.getRowHeight() + 2, activeSvcSp.getPreferredSize().height,
                        "超过 10 条的运行中服务表应默认展示 10 行");

                // <=10 条：容器列表 (2条) 精确展示全部 2 行
                JTable containerTable = dialog.getContainerTable();
                JScrollPane containerSp = (JScrollPane) SwingUtilities.getAncestorOfClass(JScrollPane.class, containerTable);
                assertEquals(headerHeightOf(containerTable) + 2 * containerTable.getRowHeight() + 2, containerSp.getPreferredSize().height,
                        "小于等于 10 条的容器表应完整展示全部 2 行");

                // 0 条：失败服务表紧凑展示空态高度
                JTable failedSvcTable = dialog.getFailedSvcTable();
                JScrollPane failedSp = (JScrollPane) SwingUtilities.getAncestorOfClass(JScrollPane.class, failedSvcTable);
                assertTrue(failedSp.getPreferredSize().height < containerSp.getPreferredSize().height,
                        "0 条空表高度应紧凑小于 2 条表高度");

                // 动态切换过滤：磁盘表由 2 行变为 4 行时，高度随之精确增长 2 行
                JTable diskTable = dialog.getDiskTable();
                JScrollPane diskSp = (JScrollPane) SwingUtilities.getAncestorOfClass(JScrollPane.class, diskTable);
                int h2 = diskSp.getPreferredSize().height;
                dialog.getHideVirtualFsCheckBox().doClick();
                int h4 = diskSp.getPreferredSize().height;
                assertEquals(2 * diskTable.getRowHeight(), h4 - h2, "磁盘表从 2 行变为 4 行时应动态增高 2 行");
            } finally {
                dialog.dispose();
            }
        });
    }

    @Test
    void serverDetailDialogHeadersNeverClipAndLogAreasRespectWrappedTenLineRule() throws Exception {
        Assumptions.assumeFalse(GraphicsEnvironment.isHeadless(), "Requires non-headless AWT environment");

        ServerInspectionSnapshot snap = ServerInspectionCollector.parse("47.116.42.175", sampleFullProbeOutput());
        // 1. 2 条长日志（第 1 条在 700px 宽度下会折行成多行）-> 实际展示高度必须覆盖折行后的全部视觉行
        snap.getKernelErrors().clear();
        snap.getKernelErrors().add("[Mon Jul 13 14:40:23 2026] RETBleed: WARNING: Spectre v2 mitigation leaves CPU vulnerable to RETBleed attacks, data leaks possible! " + "extra-detail-".repeat(12));
        snap.getKernelErrors().add("[Mon Jul 13 14:40:31 2026] overlayfs: idmapped layers are currently not supported");

        // 2. 18 条登录审计记录 (>10 行) -> 限制最多展示 10 行高度
        snap.getRecentLogins().clear();
        for (int i = 0; i < 18; i++) {
            snap.getRecentLogins().add("root pts/0 61.177.138.26 Thu Nov 26 16:" + String.format("%02d", i) + " still logged in");
        }

        // 3. 空 OOM 日志 -> 展示 1 行提示文案
        snap.getOomEvents().clear();

        SwingUtilities.invokeAndWait(() -> {
            ServerDetailDialog dialog = new ServerDetailDialog(null, "47.116.42.175", null, null);
            try {
                dialog.applySnapshot(snap);
                dialog.setSize(980, 680);

                // 全量遍历全部 6 个分类页，断言所有 TitledSeparator 均未被父容器垂直压缩遮挡
                for (int i = 0; i < 6; i++) {
                    dialog.selectCategory(i);
                    dialog.doLayout();
                    layoutRecursively(dialog.getContentPane());
                    verifyTitledSeparatorsNotClipped(dialog.getContentPane());
                }

                // 校验折行长日志区域高度：视觉行数大于逻辑行数 2，且完整展示无裁切
                dialog.selectCategory(5);
                layoutRecursively(dialog.getContentPane());
                JTextArea errArea = dialog.getKernelErrLogArea();
                JScrollPane errSp = (JScrollPane) SwingUtilities.getAncestorOfClass(JScrollPane.class, errArea);
                int errVpW = errSp.getViewport().getWidth();
                int errVisualLines = ServerDetailDialog.computeWrappedVisualLineCount(errArea, errVpW);
                assertTrue(errVisualLines > 2, "超长内核日志折行后的视觉行数应大于逻辑行数 2，实际=" + errVisualLines);
                int lineH = errArea.getFontMetrics(errArea.getFont()).getHeight();
                assertTrue(errSp.getPreferredSize().height >= Math.min(errVisualLines, 10) * lineH + errArea.getInsets().top + errArea.getInsets().bottom,
                        "折行日志高度应足以完整容纳全部视觉行");

                // 校验 >10 行日志（18 条）严格封顶 10 行高度
                JTextArea loginArea = dialog.getRecentLoginArea();
                JScrollPane loginSp = (JScrollPane) SwingUtilities.getAncestorOfClass(JScrollPane.class, loginArea);
                int loginLineH = loginArea.getFontMetrics(loginArea.getFont()).getHeight();
                int expectedMaxTenH = 10 * loginLineH + loginArea.getInsets().top + loginArea.getInsets().bottom + 8;
                assertEquals(expectedMaxTenH, loginSp.getPreferredSize().height,
                        "超过 10 行的登录日志应默认封顶展示 10 行");

                // 校验 1 行空提示日志紧凑展示 1 行高度
                JTextArea oomArea = dialog.getOomLogArea();
                JScrollPane oomSp = (JScrollPane) SwingUtilities.getAncestorOfClass(JScrollPane.class, oomArea);
                int oomLineH = oomArea.getFontMetrics(oomArea.getFont()).getHeight();
                int expectedOneLineH = oomLineH + oomArea.getInsets().top + oomArea.getInsets().bottom + 8;
                assertEquals(expectedOneLineH, oomSp.getPreferredSize().height,
                        "仅 1 行提示的 OOM 日志区应紧凑展示 1 行");
            } finally {
                dialog.dispose();
            }
        });
    }

    @Test
    void serverDetailDialogAllTablesAndCardsUseRoundedBordersAndMatchingGridDividers() throws Exception {
        Assumptions.assumeFalse(GraphicsEnvironment.isHeadless(), "Requires non-headless AWT environment");

        ServerInspectionSnapshot snap = ServerInspectionCollector.parse("47.116.42.175", sampleFullProbeOutput());
        SwingUtilities.invokeAndWait(() -> {
            ThemeUtils.initLookAndFeel();
            ServerDetailDialog dialog = new ServerDetailDialog(null, "47.116.42.175", null, null);
            try {
                dialog.applySnapshot(snap);
                dialog.setSize(1060, 700);
                dialog.doLayout();
                layoutRecursively(dialog.getContentPane());

                // 1. 校验全部 11 张诊断表格具备四边圆角灰线外框 + 与表头同色的行列分割线
                JTable[] allTables = {
                        dialog.getProcTable(),
                        dialog.getDiskTable(),
                        dialog.getBlockTable(),
                        dialog.getIoTable(),
                        dialog.getPortTable(),
                        dialog.getNetIfTable(),
                        dialog.getFailedSvcTable(),
                        dialog.getActiveSvcTable(),
                        dialog.getContainerTable(),
                        dialog.getJvmTable(),
                        dialog.getGpuTable()
                };
                Color expectedGrid = ThemeUtils.getTableHeaderSeparatorColor();
                for (JTable table : allTables) {
                    assertNotNull(table);
                    assertTrue(table.getShowHorizontalLines(), "所有服务器深度诊断表格均应启用水平行分割线");
                    assertTrue(table.getShowVerticalLines(), "所有服务器深度诊断表格均应启用垂直列分割线");
                    assertEquals(new Dimension(1, 1), table.getIntercellSpacing(), "表格单元格间距应为 1x1 以容纳行列分割线");
                    assertEquals(expectedGrid, table.getGridColor(), "表格行列分割线颜色必须与表头灰线一致");
                    JScrollPane sp = (JScrollPane) SwingUtilities.getAncestorOfClass(JScrollPane.class, table);
                    assertNotNull(sp, "表格必须包裹在圆角滚动容器内");
                    assertNotNull(sp.getBorder(), "表格滚动容器必须保留四边圆角灰线外框（不可被 ScrollBarUtils 清空）");
                    assertEquals(new Insets(1, 1, 1, 1), sp.getBorder().getBorderInsets(sp),
                            "表格圆角外框应为四边 1px 描边");
                    assertNotNull(sp.getCorner(JScrollPane.UPPER_RIGHT_CORNER), "表格表头右上角必须配置连续底线补角");
                }

                // 2. 校验全部 4 个日志卡片（Crontab / OOM / 内核错误 / 最近登录）保留四边圆角灰线外框
                JTextArea[] allLogAreas = {
                        dialog.getCronArea(),
                        dialog.getOomLogArea(),
                        dialog.getKernelErrLogArea(),
                        dialog.getRecentLoginArea()
                };
                for (JTextArea area : allLogAreas) {
                    JScrollPane sp = (JScrollPane) SwingUtilities.getAncestorOfClass(JScrollPane.class, area);
                    assertNotNull(sp);
                    assertNotNull(sp.getBorder(), "日志卡片必须保留四边圆角灰线外框");
                    assertEquals(new Insets(1, 1, 1, 1), sp.getBorder().getBorderInsets(sp),
                            "日志卡片圆角外框应为四边 1px 描边");
                }

                // 2.5 校验顶栏与进程工具栏下拉选择器的圆角设置（避免直角方框与圆角搜索框割裂）
                assertEquals(ThemeUtils.getComponentArc(), dialog.getAutoRefreshCombo().getCornerArc(),
                        "顶栏自动刷新下拉按钮应使用统一组件圆角");
                assertEquals(ThemeUtils.getCardArc(), dialog.getProcModeSelect().getCornerArc(),
                        "进程页下拉选择器应与相邻搜索框一致使用统一卡片圆角");

                // 3. 导出全部 6 个分类页的离屏渲染图以便视觉验收
                File outDir = new File("target/test-snapshots");
                outDir.mkdirs();
                dialog.addNotify();
                dialog.setSize(1060, 700);
                dialog.validate();
                dialog.getProcTable().setRowSelectionInterval(0, 0);
                for (int i = 0; i < 6; i++) {
                    dialog.selectCategory(i);
                    renderDialogSnapshot(dialog, new File(outDir, "server_diag_page_" + i + ".png"));
                }

                // 4. 导出无告警健康总览页快照（完整呈现 OK 卡片、4 个 KPI 水位卡片与主机硬件基线卡片）
                ServerInspectionSnapshot healthySnap = ServerInspectionCollector.parse("10.0.0.88", "");
                dialog.applySnapshot(healthySnap);
                dialog.selectCategory(0);
                renderDialogSnapshot(dialog, new File(outDir, "server_diag_overview_healthy_dark.png"));

                // 5. 校验带垂直滚动条的表格在 2x Retina HiDPI 下表头底线与滚动条上方补角严格水平对齐（零折线错位）
                dialog.applySnapshot(snap);
                DefaultTableModel procModel = (DefaultTableModel) dialog.getProcTable().getModel();
                for (int r = procModel.getRowCount(); r < 15; r++) {
                    procModel.addRow(new Object[]{2000 + r, 1, "root", "S", 1.2, 0.4, 32.0, "00:10:00", "/usr/bin/worker-" + r});
                }
                dialog.selectCategory(1);
                dialog.validate();
                layoutRecursively(dialog.getContentPane());
                JScrollPane procScroll = (JScrollPane) SwingUtilities.getAncestorOfClass(JScrollPane.class, dialog.getProcTable());
                assertNotNull(procScroll);
                procScroll.setSize(820, 290);
                layoutRecursively(procScroll);
                Component procCorner = procScroll.getCorner(JScrollPane.UPPER_RIGHT_CORNER);
                assertNotNull(procCorner);
                assertTrue(procScroll.getVerticalScrollBar().isVisible(), "超过 10 行时应显示垂直滚动条");
                assertTrue(procCorner.isVisible() && procCorner.getWidth() > 0 && procCorner.getHeight() > 0,
                        "垂直滚动条可见时右上角补角必须可见");
                int scale = 2;
                BufferedImage hiDpiImg = new BufferedImage(
                        procScroll.getWidth() * scale, procScroll.getHeight() * scale, BufferedImage.TYPE_INT_ARGB);
                Graphics2D hg = hiDpiImg.createGraphics();
                try {
                    hg.scale(scale, scale);
                    hg.setColor(ThemeUtils.getCardBackgroundColor());
                    hg.fillRect(0, 0, procScroll.getWidth(), procScroll.getHeight());
                    procScroll.paint(hg);
                } finally {
                    hg.dispose();
                }
                int xHeader = (procCorner.getX() - 10) * scale;
                int xCorner = (procCorner.getX() + Math.max(1, procCorner.getWidth() / 2)) * scale;
                int yHeaderBottom2x = (procCorner.getY() + procCorner.getHeight()) * scale;
                for (int y = yHeaderBottom2x - 4; y <= yHeaderBottom2x + 2; y++) {
                    int rgbHeader = hiDpiImg.getRGB(xHeader, y) & 0xFFFFFF;
                    int rgbCorner = hiDpiImg.getRGB(xCorner, y) & 0xFFFFFF;
                    assertEquals(rgbHeader, rgbCorner,
                            "2x HiDPI 下滚动条上方补角底线必须在 y2x=" + y + " 与表头底线完全齐平（无折线）");
                }

                // 6. 实时热切换至浅色主题并校验全部表格分割线色与圆角边框即时同步
                dialog.applySnapshot(snap);
                AppConfig lightCfg = new AppConfig();
                lightCfg.setTheme(AppConstants.THEME_LIGHT);
                ThemeUtils.switchThemeLive(AppConstants.THEME_LIGHT, lightCfg);
                dialog.refreshTheme();
                Color lightExpectedGrid = ThemeUtils.getTableHeaderSeparatorColor();
                assertNotEquals(expectedGrid, lightExpectedGrid, "浅色主题表格分割线颜色应与深色主题区分");
                for (JTable table : allTables) {
                    assertEquals(lightExpectedGrid, table.getGridColor(),
                            "热切换浅色主题后表格行列分割线颜色必须同步更新");
                }
                dialog.selectCategory(1);
                renderDialogSnapshot(dialog, new File(outDir, "server_diag_page_1_light.png"));
                dialog.selectCategory(3);
                renderDialogSnapshot(dialog, new File(outDir, "server_diag_page_3_light.png"));
            } catch (Exception e) {
                throw new RuntimeException(e);
            } finally {
                AppConfig darkCfg = new AppConfig();
                darkCfg.setTheme(AppConstants.THEME_DARK);
                ThemeUtils.switchThemeLive(AppConstants.THEME_DARK, darkCfg);
                ThemeUtils.resetThemeOverride();
                dialog.dispose();
            }
        });
    }

    /**
     * 表头高度采用表头自身的 preferred 高度（仅在其不可用时回退 26px）。
     * 表头高度随平台字体度量变化（如 Windows 上为 25px），不得按 26px 取下限，否则会与产品的实际布局相差 1px。
     */
    private static int headerHeightOf(JTable table) {
        int headerHeight = table.getTableHeader().getPreferredSize().height;
        return headerHeight > 0 ? headerHeight : 26;
    }

    private static void renderDialogSnapshot(ServerDetailDialog dialog, File outputFile) throws Exception {
        dialog.validate();
        layoutRecursively(dialog.getContentPane());
        Container content = dialog.getContentPane();
        int w = Math.max(content.getWidth(), 1060);
        int h = Math.max(content.getHeight(), 700);
        content.setSize(w, h);
        layoutRecursively(content);
        BufferedImage img = new BufferedImage(w, h, BufferedImage.TYPE_INT_ARGB);
        Graphics2D g2 = img.createGraphics();
        try {
            g2.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
            g2.setRenderingHint(RenderingHints.KEY_TEXT_ANTIALIASING, RenderingHints.VALUE_TEXT_ANTIALIAS_ON);
            g2.setColor(ThemeUtils.getCardBackgroundColor());
            g2.fillRect(0, 0, w, h);
            content.paint(g2);
        } finally {
            g2.dispose();
        }
        ImageIO.write(img, "png", outputFile);
    }

    private static void layoutRecursively(Container c) {
        c.doLayout();
        for (Component child : c.getComponents()) {
            if (child instanceof Container sub) {
                layoutRecursively(sub);
            }
        }
    }

    private static void verifyTitledSeparatorsNotClipped(Container root) {
        for (Component c : root.getComponents()) {
            if (c instanceof com.jgl.bovinishell.ui.components.TitledSeparator sep && sep.isShowing()) {
                int prefH = sep.getPreferredSize().height;
                assertTrue(sep.getHeight() >= prefH,
                        "TitledSeparator [" + sep.getTitle() + "] 高度被压缩导致标题遮挡: actual=" + sep.getHeight() + ", pref=" + prefH);
            } else if (c instanceof com.jgl.bovinishell.ui.components.TitledSeparator sep && sep.getHeight() > 0) {
                int prefH = sep.getPreferredSize().height;
                assertTrue(sep.getHeight() >= prefH,
                        "TitledSeparator [" + sep.getTitle() + "] 高度被压缩导致标题遮挡: actual=" + sep.getHeight() + ", pref=" + prefH);
            }
            if (c instanceof Container child) {
                verifyTitledSeparatorsNotClipped(child);
            }
        }
    }

    private static void verifyScrollViewsTrackViewportWidth(Container root) {
        for (Component c : root.getComponents()) {
            if (c instanceof JScrollPane sp) {
                Component view = sp.getViewport() != null ? sp.getViewport().getView() : null;
                if (view instanceof Scrollable scrollable && !(view instanceof JTable) && !(view instanceof JTextArea)) {
                    assertTrue(scrollable.getScrollableTracksViewportWidth(),
                            "Scrollable content panel must track viewport width to avoid right-edge clipping");
                    int vpW = sp.getViewport().getWidth();
                    if (vpW > 0) {
                        assertTrue(view.getWidth() <= vpW,
                                "Scroll view width (" + view.getWidth() + ") must not exceed viewport width (" + vpW + ")");
                    }
                }
            }
            if (c instanceof Container child) {
                verifyScrollViewsTrackViewportWidth(child);
            }
        }
    }
}
