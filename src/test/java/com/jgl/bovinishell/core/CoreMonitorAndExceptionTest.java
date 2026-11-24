package com.jgl.bovinishell.core;

import com.jgl.bovinishell.config.SessionConfig;
import com.jgl.bovinishell.core.event.ClearStatusBarEvent;
import com.jgl.bovinishell.core.event.CloseSessionTerminalsEvent;
import com.jgl.bovinishell.core.event.CloudSyncStateEvent;
import com.jgl.bovinishell.core.event.EditSessionEvent;
import com.jgl.bovinishell.core.event.LocalDataSavedEvent;
import com.jgl.bovinishell.core.event.McpServerStateEvent;
import com.jgl.bovinishell.core.event.MountSftpEvent;
import com.jgl.bovinishell.core.event.OpenDetailedSystemInfoEvent;
import com.jgl.bovinishell.core.event.OpenNewSessionDialogEvent;
import com.jgl.bovinishell.core.event.SessionSwitchedEvent;
import com.jgl.bovinishell.core.event.ShowExplorerViewEvent;
import com.jgl.bovinishell.core.event.SshSessionStatusEvent;
import com.jgl.bovinishell.core.monitor.DiskMountInfo;
import com.jgl.bovinishell.core.monitor.SystemMetrics;
import com.jgl.bovinishell.core.monitor.SystemMonitorTask;
import com.jgl.bovinishell.exception.BaseException;
import com.jgl.bovinishell.exception.ErrorCode;
import com.jgl.bovinishell.exception.ExceptionCategory;
import com.jgl.bovinishell.exception.OtherException;
import com.jgl.bovinishell.exception.ProgramException;
import com.jgl.bovinishell.exception.ServerException;
import com.jgl.bovinishell.sync.model.SyncStatus;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.lang.reflect.Method;
import java.util.List;
import java.util.concurrent.atomic.AtomicReference;

import static org.junit.jupiter.api.Assertions.*;

@DisplayName("核心监控解析、异常体系与领域事件全覆盖单元测试")
public class CoreMonitorAndExceptionTest {

    @Test
    @DisplayName("验证 SystemMonitorTask 对标准 Linux 指标输出的完整解析能力")
    void testSystemMonitorTaskMetricsParsing() throws Exception {
        String sampleOutput = """
                ===SYS===
                Ubuntu 22.04.5 LTS
                ===UP===
                up 36 days, 19 hours, 12 minutes
                ===LOAD===
                0.25 0.42 0.38 1/245 12345
                ===MEM===
                              total        used        free      shared  buff/cache   available
                Mem:           8192        4096        1024         128        3072        3800
                Swap:          2048         512        1536
                ===DISK===
                Filesystem      Size  Used Avail Use% Mounted on
                /dev/vda1        40G   12G   28G  30% /
                /dev/vdb1       100G   45G   55G  45% /data
                tmpfs           4.0G     0  4.0G   0% /dev/shm
                ===NET===
                1048576 2097152
                ===CPU===
                %Cpu(s): 12.5 us,  3.5 sy,  0.0 ni, 82.0 id,  1.0 wa,  0.0 hi,  1.0 si,  0.0 st
                """;

        SystemMonitorTask task = new SystemMonitorTask(null, null);
        SystemMetrics metrics = new SystemMetrics();
        Method parseMethod = SystemMonitorTask.class.getDeclaredMethod("parseMetrics", String.class, SystemMetrics.class);
        parseMethod.setAccessible(true);
        parseMethod.invoke(task, sampleOutput, metrics);

        assertEquals("Ubuntu 22.04.5 LTS", metrics.getSystemInfo());
        assertFalse(metrics.getUptime().isBlank(), "运行时间应被正确解析");
        assertTrue(metrics.getLoad().startsWith("0.25"), "系统负载应包含 1 分钟负载");
        assertEquals(18, metrics.getCpuUsage(), "CPU 使用率应等于 round(100 - 82.0) = 18");
        assertTrue(metrics.getMemUsage() > 0 && metrics.getMemUsage() <= 100);
        assertEquals(25, metrics.getSwapUsage(), "Swap 使用率 512/2048 应为 25%");
        assertEquals(30, metrics.getDiskUsage(), "根分区使用率应为 30%");
        assertNotNull(metrics.getDiskMounts());
        assertTrue(metrics.getDiskMounts().size() >= 2, "应解析出至少 2 个真实磁盘挂载点");
    }

    @Test
    @DisplayName("验证 SystemMetrics 与 DiskMountInfo 实体构造与属性访问")
    void testSystemMetricsAndDiskMountInfo() {
        DiskMountInfo mount = new DiskMountInfo("/dev/nvme0n1p1", "/", "500G", "120G", "380G", 24);
        assertEquals("/dev/nvme0n1p1", mount.getFilesystem());
        assertEquals("/", mount.getMountPoint());
        assertEquals("500G", mount.getTotalSize());
        assertEquals("120G", mount.getUsedSize());
        assertEquals("380G", mount.getAvailSize());
        assertEquals(24, mount.getUsePercent());

        SystemMetrics m = new SystemMetrics("Debian 12", "5d 2h", "0.10 0.20 0.30", 15,
                50, "4G / 8G", 10, "200M / 2G", 40, "20G / 50G", 1024L, 2048L);
        m.setDiskMounts(List.of(mount));
        assertEquals("Debian 12", m.getSystemInfo());
        assertEquals(1024L, m.getNetRxSpeed());
        assertEquals(2048L, m.getNetTxSpeed());
        assertEquals(1, m.getDiskMounts().size());
    }

    @Test
    @DisplayName("验证异常层次体系 BaseException / ProgramException / ServerException / OtherException")
    void testExceptionHierarchyAndCategories() {
        ProgramException progEx = new ProgramException(ErrorCode.PROGRAM_CONFIG_LOAD_ERROR, "config err");
        assertEquals(ExceptionCategory.PROGRAM, progEx.getCategory());
        assertEquals(ErrorCode.PROGRAM_CONFIG_LOAD_ERROR, progEx.getErrorCode());
        assertTrue(progEx.getMessage().contains("config err"));

        ServerException srvEx = new ServerException(ErrorCode.SERVER_SSH_CONNECT_FAILED, "ssh timeout", new RuntimeException("io"));
        assertEquals(ExceptionCategory.SERVER, srvEx.getCategory());
        assertNotNull(srvEx.getCause());

        OtherException otherEx = new OtherException(ErrorCode.OTHER_UNCAUGHT_RUNTIME_ERROR, "oom err");
        assertEquals(ExceptionCategory.OTHER, otherEx.getCategory());
        assertInstanceOf(BaseException.class, otherEx);
    }

    @Test
    @DisplayName("验证全部核心领域事件对象构造、Getter 及 EventBus 派发闭环")
    void testCoreDomainEventsAndBusDispatch() {
        SessionConfig cfg = new SessionConfig();
        cfg.setName("prod-01");
        cfg.setHost("10.0.0.1");

        assertNotNull(new ClearStatusBarEvent());
        assertEquals("prod-01", new CloseSessionTerminalsEvent("prod-01").getSessionName());

        CloudSyncStateEvent syncEvt = new CloudSyncStateEvent(SyncStatus.UP_TO_DATE, 5L, "synced");
        assertEquals(SyncStatus.UP_TO_DATE, syncEvt.getStatus());
        assertEquals(5L, syncEvt.getRevision());
        assertEquals("synced", syncEvt.getDetailMessage());

        assertSame(cfg, new EditSessionEvent(cfg).getSessionConfig());
        assertEquals("sessions.json", new LocalDataSavedEvent("sessions.json").getFileName());

        McpServerStateEvent mcpEvt = new McpServerStateEvent(true, 1997, "");
        assertTrue(mcpEvt.isRunning());
        assertEquals(1997, mcpEvt.getPort());

        assertNull(new MountSftpEvent(null).getSshService());
        assertEquals("10.0.0.1", new OpenDetailedSystemInfoEvent("10.0.0.1", null).getIp());
        assertNotNull(new OpenNewSessionDialogEvent());
        assertEquals("10.0.0.1", new SessionSwitchedEvent(null, "10.0.0.1").getIp());
        assertEquals(ShowExplorerViewEvent.ViewType.SESSIONS,
                new ShowExplorerViewEvent(ShowExplorerViewEvent.ViewType.SESSIONS).getViewType());

        SshSessionStatusEvent statusEvt = new SshSessionStatusEvent(cfg, SshSessionStatusEvent.Status.CONNECTED, null);
        assertEquals(SshSessionStatusEvent.Status.CONNECTED, statusEvt.getStatus());
        assertSame(cfg, statusEvt.getConfig());

        AtomicReference<LocalDataSavedEvent> received = new AtomicReference<>();
        EventBusManager.Subscription sub = EventBusManager.subscribe(
                LocalDataSavedEvent.class, received::set, EventBusManager.ThreadMode.BACKGROUND);
        try {
            EventBusManager.post(new LocalDataSavedEvent("playbooks.json"));
            assertNotNull(received.get());
            assertEquals("playbooks.json", received.get().getFileName());
        } finally {
            sub.unsubscribe();
        }
    }
}
