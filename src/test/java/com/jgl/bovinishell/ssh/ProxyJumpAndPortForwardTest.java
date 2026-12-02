package com.jgl.bovinishell.ssh;

import com.formdev.flatlaf.themes.FlatMacDarkLaf;
import com.jgl.bovinishell.config.PortForwardRule;
import com.jgl.bovinishell.config.PortForwardRule.ForwardType;
import com.jgl.bovinishell.config.SessionConfig;
import com.jgl.bovinishell.exception.ServerException;
import com.jgl.bovinishell.model.domain.ValidationResult;
import com.jgl.bovinishell.ui.dialog.NewSessionDialog;
import com.jgl.bovinishell.ui.dialog.PortForwardDialog;
import org.apache.sshd.client.keyverifier.AcceptAllServerKeyVerifier;
import org.apache.sshd.client.keyverifier.ServerKeyVerifier;
import org.apache.sshd.common.util.net.SshdSocketAddress;
import org.apache.sshd.server.Environment;
import org.apache.sshd.server.ExitCallback;
import org.apache.sshd.server.SshServer;
import org.apache.sshd.server.channel.ChannelSession;
import org.apache.sshd.server.command.Command;
import org.apache.sshd.server.forward.AcceptAllForwardingFilter;
import org.apache.sshd.server.keyprovider.SimpleGeneratorHostKeyProvider;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Assumptions;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.awt.GraphicsEnvironment;
import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.io.OutputStream;
import java.net.InetSocketAddress;
import java.net.ServerSocket;
import java.net.Socket;
import java.nio.charset.StandardCharsets;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * 跳板机 (ProxyJump) 与 SSH 端口转发隧道 (-L / -R / -D) 单元测试。
 *
 * @author BoviniShell
 */
class ProxyJumpAndPortForwardTest {

    @TempDir
    Path tempDir;

    private SshServer jumpServer;
    private SshServer targetServer;
    private ServerSocket echoServerSocket;
    private ExecutorService echoExecutor;
    private ServerKeyVerifier previousServerKeyVerifier;

    @BeforeAll
    static void setUpLaf() {
        try {
            FlatMacDarkLaf.setup();
        } catch (Throwable ignored) {
        }
    }

    @BeforeEach
    void setUpServers() throws IOException {
        // 隔离全局 SshClient 的 known_hosts 文件至 @TempDir，避免污染本机 ~/.ssh/known_hosts 及临时端口复用触发模态弹窗挂起
        previousServerKeyVerifier = SshClientManager.getClient().getServerKeyVerifier();
        SshClientManager.getClient().setServerKeyVerifier(
                new BoviniServerKeyVerifier(AcceptAllServerKeyVerifier.INSTANCE, false, tempDir.resolve("test-known-hosts"))
        );

        jumpServer = createEmbeddedSshServer("jump-host-key.ser", "jumpuser", "jumppass");
        targetServer = createEmbeddedSshServer("target-host-key.ser", "targetuser", "targetpass");

        echoServerSocket = new ServerSocket();
        echoServerSocket.bind(new InetSocketAddress("127.0.0.1", 0));
        echoExecutor = Executors.newCachedThreadPool();
        echoExecutor.submit(() -> {
            while (!echoServerSocket.isClosed()) {
                try {
                    Socket client = echoServerSocket.accept();
                    echoExecutor.submit(() -> handleEchoClient(client));
                } catch (IOException ignored) {
                    break;
                }
            }
        });
    }

    @AfterEach
    void tearDownServers() {
        if (previousServerKeyVerifier != null) {
            try {
                SshClientManager.getClient().setServerKeyVerifier(previousServerKeyVerifier);
            } catch (Throwable ignored) {
            }
            previousServerKeyVerifier = null;
        }
        if (echoServerSocket != null) {
            try {
                echoServerSocket.close();
            } catch (IOException ignored) {
            }
        }
        if (echoExecutor != null) {
            echoExecutor.shutdownNow();
        }
        if (targetServer != null) {
            try {
                targetServer.stop(true);
            } catch (IOException ignored) {
            }
        }
        if (jumpServer != null) {
            try {
                jumpServer.stop(true);
            } catch (IOException ignored) {
            }
        }
    }

    /**
     * 创建内嵌式测试 SSH 服务端（支持密码认证、端口转发与交互式 Shell）。
     */
    private SshServer createEmbeddedSshServer(String keyFileName, String expectedUser, String expectedPass) throws IOException {
        SshServer server = SshServer.setUpDefaultServer();
        server.setHost("127.0.0.1");
        server.setPort(0);
        server.setKeyPairProvider(new SimpleGeneratorHostKeyProvider(tempDir.resolve(keyFileName)));
        server.setPasswordAuthenticator((username, password, session) ->
                expectedUser.equals(username) && expectedPass.equals(password));
        server.setForwardingFilter(AcceptAllForwardingFilter.INSTANCE);
        server.setShellFactory(channel -> new NoOpShellCommand());
        server.start();
        return server;
    }

    /**
     * 处理回显 Socket 请求，验证隧道数据连通性。
     */
    private void handleEchoClient(Socket client) {
        try (Socket s = client;
             BufferedReader reader = new BufferedReader(new InputStreamReader(s.getInputStream(), StandardCharsets.UTF_8));
             OutputStream out = s.getOutputStream()) {
            String line = reader.readLine();
            if (line != null) {
                String reply = "ECHO:" + line + "\n";
                out.write(reply.getBytes(StandardCharsets.UTF_8));
                out.flush();
            }
        } catch (IOException ignored) {
        }
    }

    /**
     * 查找可用的临时空闲本地端口。
     */
    private int findFreeLocalPort() throws IOException {
        try (ServerSocket socket = new ServerSocket(0)) {
            return socket.getLocalPort();
        }
    }

    @Test
    @DisplayName("验证 PortForwardRule 与 SessionConfig 的跳板机及端口转发规则校验与深拷贝")
    void testSessionConfigAndPortForwardRuleValidationAndCopy() {
        PortForwardRule localRule = new PortForwardRule(
                "MySQL 隧道", ForwardType.LOCAL, "127.0.0.1", 13306, "10.0.0.10", 3306, true);
        assertTrue(localRule.validate().isValid(), "合法的 -L 本地转发规则应校验通过");
        assertTrue(localRule.toSummaryString().contains("-L"), "摘要信息应包含 -L 标识");

        PortForwardRule dynamicRule = new PortForwardRule(
                "SOCKS5 代理", ForwardType.DYNAMIC, "127.0.0.1", 11080, "", 0, false);
        assertTrue(dynamicRule.validate().isValid(), "合法的 -D 动态代理规则无需目标主机也应校验通过");
        assertTrue(dynamicRule.toSummaryString().contains("-D"), "摘要信息应包含 -D 标识");

        PortForwardRule invalidRule = new PortForwardRule(
                "非法规则", ForwardType.REMOTE, "0.0.0.0", 70000, "", -1, true);
        assertFalse(invalidRule.validate().isValid(), "越界端口与空目标主机的 -R 规则应校验失败");

        SessionConfig config = new SessionConfig();
        config.setId("session-target");
        config.setName("内网应用服");
        config.setHost("10.0.0.20");
        config.setPort(22);
        config.setUsername("root");
        config.setJumpSessionId("session-target");

        ValidationResult selfJumpResult = config.validate();
        assertFalse(selfJumpResult.isValid(), "跳板机指向自身会话 ID 时必须拦截报错");

        config.setJumpSessionId("session-bastion");
        config.setPortForwardRules(List.of(localRule, dynamicRule));
        assertTrue(config.validate().isValid(), "合法跳板机与端口转发规则配置应通过校验");
        assertTrue(config.hasJumpHost(), "hasJumpHost() 应返回 true");

        SessionConfig copied = config.copy();
        assertEquals("session-bastion", copied.getJumpSessionId());
        assertEquals(2, copied.getPortForwardRules().size());
        assertEquals("MySQL 隧道", copied.getPortForwardRules().get(0).getName());

        // 修改拷贝后的规则不应影响原配置
        copied.getPortForwardRules().get(0).setBindPort(23306);
        assertEquals(13306, config.getPortForwardRules().get(0).getBindPort(), "端口转发规则列表必须为深拷贝");
    }

    @Test
    @DisplayName("端到端验证通过 ProxyJump 跳板机连接内网目标机并建立 -L 与 -D 端口转发隧道")
    void testEndToEndProxyJumpAndPortForwarding() throws Exception {
        SessionConfig jumpConfig = new SessionConfig();
        jumpConfig.setId("bastion-01");
        jumpConfig.setName("跳板机");
        jumpConfig.setHost("127.0.0.1");
        jumpConfig.setPort(jumpServer.getPort());
        jumpConfig.setUsername("jumpuser");
        jumpConfig.setPassword("jumppass");

        int localForwardPort = findFreeLocalPort();
        int dynamicSocksPort = findFreeLocalPort();
        int echoPort = echoServerSocket.getLocalPort();

        PortForwardRule autoLocalRule = new PortForwardRule(
                "Echo本地隧道", ForwardType.LOCAL, "127.0.0.1", localForwardPort, "127.0.0.1", echoPort, true);
        PortForwardRule manualDynamicRule = new PortForwardRule(
                "动态SOCKS5", ForwardType.DYNAMIC, "127.0.0.1", dynamicSocksPort, "", 0, false);

        SessionConfig targetConfig = new SessionConfig();
        targetConfig.setId("internal-01");
        targetConfig.setName("内网目标机");
        targetConfig.setHost("127.0.0.1");
        targetConfig.setPort(targetServer.getPort());
        targetConfig.setUsername("targetuser");
        targetConfig.setPassword("targetpass");
        targetConfig.setJumpSessionId(jumpConfig.getId());
        targetConfig.setPortForwardRules(List.of(autoLocalRule, manualDynamicRule));

        SshService sshService = new SshService();
        sshService.setSessionResolver(id -> jumpConfig.getId().equals(id) ? jumpConfig : null);

        try {
            sshService.connect(targetConfig);
            assertTrue(sshService.isConnected(), "应成功通过跳板机连接到内网目标服务器");
            assertNotNull(sshService.getJumpSshService(), "应持有底层跳板机 SshService 实例");
            assertTrue(sshService.getJumpSshService().isConnected(), "底层跳板机连接应处于活跃状态");

            // 1. 验证随会话自动启动的 -L 本地端口转发隧道真实转发 TCP 流量
            assertTrue(sshService.isPortForwardingActive(autoLocalRule.getId()), "autoStart=true 的 -L 规则应自动启动");
            SshService.ActivePortForward activeLocal = sshService.getActivePortForward(autoLocalRule.getId());
            assertNotNull(activeLocal);
            SshdSocketAddress boundLocalAddr = activeLocal.getBoundAddress();
            assertEquals(localForwardPort, boundLocalAddr.getPort());

            try (Socket tunnelClient = new Socket("127.0.0.1", boundLocalAddr.getPort());
                 OutputStream out = tunnelClient.getOutputStream();
                 BufferedReader reader = new BufferedReader(new InputStreamReader(tunnelClient.getInputStream(), StandardCharsets.UTF_8))) {
                tunnelClient.setSoTimeout(5000);
                out.write("BOVINISHELL_PROXYJUMP_OK\n".getBytes(StandardCharsets.UTF_8));
                out.flush();
                String echoed = reader.readLine();
                assertEquals("ECHO:BOVINISHELL_PROXYJUMP_OK", echoed, "通过跳板机目标会话建立的 -L 隧道应正常收发数据");
            }

            // 2. 验证运行期动态开启与停止 -D (SOCKS5) 动态转发隧道
            assertFalse(sshService.isPortForwardingActive(manualDynamicRule.getId()), "autoStart=false 的规则初始不应启动");
            SshdSocketAddress boundDynamicAddr = sshService.startPortForwarding(manualDynamicRule);
            assertNotNull(boundDynamicAddr);
            assertEquals(dynamicSocksPort, boundDynamicAddr.getPort());
            assertTrue(sshService.isPortForwardingActive(manualDynamicRule.getId()), "手动启动后 -D 规则应处于运行中状态");

            sshService.stopPortForwarding(manualDynamicRule.getId());
            assertFalse(sshService.isPortForwardingActive(manualDynamicRule.getId()), "手动停止后 -D 规则应处于已停止状态");
        } finally {
            sshService.disconnect();
        }

        assertFalse(sshService.isConnected(), "断开连接后目标会话应关闭");
        assertTrue(sshService.getActivePortForwards().isEmpty(), "断开连接后所有端口转发隧道应自动清理");
    }

    @Test
    @DisplayName("验证多级跳板机环形依赖检测")
    void testProxyJumpCycleDetection() {
        SessionConfig hopA = new SessionConfig();
        hopA.setId("hop-a");
        hopA.setName("跳板A");
        hopA.setHost("127.0.0.1");
        hopA.setPort(jumpServer.getPort());
        hopA.setUsername("jumpuser");
        hopA.setPassword("jumppass");
        hopA.setJumpSessionId("hop-b");

        SessionConfig hopB = new SessionConfig();
        hopB.setId("hop-b");
        hopB.setName("跳板B");
        hopB.setHost("127.0.0.1");
        hopB.setPort(targetServer.getPort());
        hopB.setUsername("targetuser");
        hopB.setPassword("targetpass");
        hopB.setJumpSessionId("hop-a");

        Map<String, SessionConfig> map = new HashMap<>();
        map.put(hopA.getId(), hopA);
        map.put(hopB.getId(), hopB);

        SshService sshService = new SshService();
        sshService.setSessionResolver(map::get);

        assertThrows(ServerException.class, () -> sshService.connect(hopA), "存在环形跳板机链路时必须抛出 ServerException 拒绝连接");
        sshService.disconnect();
    }

    @Test
    @DisplayName("验证新建会话对话框跳板机与端口转发组件及端口转发管理弹窗初始化")
    void testNewSessionDialogAndPortForwardDialogComponents() {
        Assumptions.assumeFalse(GraphicsEnvironment.isHeadless());

        NewSessionDialog dialog = new NewSessionDialog();
        assertNotNull(dialog.getJumpHostSelectBtn(), "新建会话弹窗应包含跳板机下拉选择器");
        assertNotNull(dialog.getPortForwardBtn(), "新建会话弹窗应包含端口转发配置按钮");

        List<PortForwardRule> initialRules = new ArrayList<>();
        initialRules.add(new PortForwardRule(
                "Redis 转发", ForwardType.LOCAL, "127.0.0.1", 16379, "127.0.0.1", 6379, true));

        PortForwardDialog pfDialog = new PortForwardDialog(dialog, initialRules, null, null);
        assertNotNull(pfDialog.getRootPane(), "端口转发配置弹窗应正常构建");
        pfDialog.dispose();
        dialog.dispose();
    }

    /**
     * 用于内嵌测试 SSH 服务器的轻量级空壳 Shell 实现。
     */
    private static class NoOpShellCommand implements Command {
        private ExitCallback exitCallback;

        @Override
        public void setInputStream(InputStream in) {
        }

        @Override
        public void setOutputStream(OutputStream out) {
        }

        @Override
        public void setErrorStream(OutputStream err) {
        }

        @Override
        public void setExitCallback(ExitCallback callback) {
            this.exitCallback = callback;
        }

        @Override
        public void start(ChannelSession channel, Environment env) {
        }

        @Override
        public void destroy(ChannelSession channel) {
            if (exitCallback != null) {
                exitCallback.onExit(0);
            }
        }
    }
}
