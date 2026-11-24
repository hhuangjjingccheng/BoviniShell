package com.jgl.bovinishell.connection;

import com.jgl.bovinishell.config.SessionConfig;
import com.jgl.bovinishell.connection.impl.SshConnection;
import com.jgl.bovinishell.container.ContainerDiscoveryService;
import com.jgl.bovinishell.core.EventBusManager;
import com.jgl.bovinishell.core.event.CommandExecutedEvent;
import com.jgl.bovinishell.ssh.SftpServiceImpl;
import com.jgl.bovinishell.ssh.SshService;
import com.jgl.bovinishell.ssh.SshTtyConnector;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.lang.reflect.Method;
import java.util.List;
import java.util.concurrent.atomic.AtomicReference;

import static org.junit.jupiter.api.Assertions.*;

@DisplayName("容器发现模型、SSH/SFTP 内存边界与 TTY 命令截获测试")
public class ContainerAndConnectionBoundsTest {

    @Test
    @DisplayName("验证 ContainerDiscoveryService 实体模型格式化输出")
    void testContainerDiscoveryRecords() {
        ContainerDiscoveryService.DockerContainerInfo docker =
                new ContainerDiscoveryService.DockerContainerInfo("a1b2c3d4", "nginx-web", "nginx:1.25", "Up 3 hours");
        assertTrue(docker.toString().contains("nginx-web"));
        assertTrue(docker.toString().contains("a1b2c3d4"));

        ContainerDiscoveryService.K8sPodInfo pod =
                new ContainerDiscoveryService.K8sPodInfo("api-pod-0", "prod", "Running", List.of("app", "sidecar"));
        assertTrue(pod.toString().contains("api-pod-0"));
        assertTrue(pod.toString().contains("Running"));
        assertEquals(2, pod.containers().size());
    }

    @Test
    @DisplayName("验证 SshTtyConnector 命令截获逻辑与超长输入 8192 字符有界防 OOM 保护")
    void testSshTtyConnectorCommandInterceptAndBounds() throws Exception {
        SessionConfig cfg = new SessionConfig();
        cfg.setHost("127.0.0.1");
        SshService sshService = new SshService();
        SshTtyConnector connector = new SshTtyConnector(cfg, sshService);

        Method intercept = SshTtyConnector.class.getDeclaredMethod("interceptCommand", String.class);
        intercept.setAccessible(true);

        AtomicReference<String> capturedCmd = new AtomicReference<>();
        EventBusManager.Subscription sub = EventBusManager.subscribe(
                CommandExecutedEvent.class, e -> capturedCmd.set(e.getCommand()), EventBusManager.ThreadMode.BACKGROUND);
        try {
            // 1. 常规命令 + Backspace 修正 + 回车
            intercept.invoke(connector, "ls -lx\b\bla\n");
            assertEquals("ls -la", capturedCmd.get());

            // 2. Ctrl+U 清行后重新输入
            capturedCmd.set(null);
            intercept.invoke(connector, "rm -rf /\u0015pwd\r");
            assertEquals("pwd", capturedCmd.get());

            // 3. 超长单行粘贴 (20,000 字符) 应被安全截断在 8192 字符以内，杜绝无界扩容
            capturedCmd.set(null);
            intercept.invoke(connector, "x".repeat(20_000) + "\n");
            assertNotNull(capturedCmd.get());
            assertTrue(capturedCmd.get().length() <= 8192,
                    "commandBuf 必须受限于 8192 字符，实际长度: " + capturedCmd.get().length());
        } finally {
            sub.unsubscribe();
            connector.close();
        }
    }

    @Test
    @DisplayName("验证 SshConnection 状态机初始状态与安全常量边界")
    void testSshConnectionInitialStateAndLimits() {
        SessionConfig cfg = new SessionConfig();
        cfg.setName("conn-test");
        cfg.setHost("127.0.0.1");
        cfg.setPort(22);
        SshService sshService = new SshService();
        SshTtyConnector connector = new SshTtyConnector(cfg, sshService);
        SshConnection conn = new SshConnection(cfg, sshService, connector);
        assertNotNull(conn.getId());
        assertFalse(conn.isConnected());
        assertEquals(4 * 1024 * 1024, SshService.MAX_REMOTE_EXEC_OUTPUT_BYTES);
        assertEquals(10L * 1024 * 1024, SftpServiceImpl.MAX_READ_TEXT_FILE_BYTES);
        conn.disconnect();
    }
}
