package com.jgl.bovinishell.remotedesktop;

import com.jgl.bovinishell.config.SessionConfig;
import com.jgl.bovinishell.core.AppContext;
import com.jgl.bovinishell.exception.ErrorCode;
import com.jgl.bovinishell.exception.ServerException;
import com.jgl.bovinishell.repository.SessionRepository;
import com.jgl.bovinishell.ssh.SshService;
import org.apache.sshd.client.session.ClientSession;
import org.apache.sshd.client.session.forward.ExplicitPortForwardingTracker;
import org.apache.sshd.common.util.net.SshdSocketAddress;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.util.List;
import java.util.Objects;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.function.Function;

/**
 * 远程桌面（VNC / RDP）前置 SSH 跳板隧道端点解析器。
 * <p>
 * 当目标 {@link SessionConfig} 配置了 {@code jumpSessionId} 时，自动复用项目原生多级 SSH 跳板能力建立
 * {@code 127.0.0.1:0 -> remoteHost:remotePort} 本地临时加密转发隧道，并在会话标签页关闭时确定性销毁隧道与底层 SSH 会话。
 */
public class SshTunnelEndpointResolver {

    private static final Logger log = LoggerFactory.getLogger(SshTunnelEndpointResolver.class);

    private final Function<String, SessionConfig> sessionLookup;

    public SshTunnelEndpointResolver() {
        this(null);
    }

    public SshTunnelEndpointResolver(Function<String, SessionConfig> sessionLookup) {
        this.sessionLookup = sessionLookup;
    }

    /**
     * 解析目标远程桌面会话的实际可连主机与端口（直连或本地 SSH 隧道回环端点）。
     */
    public ResolvedEndpoint resolve(SessionConfig targetConfig) throws ServerException {
        if (targetConfig == null || targetConfig.getHost() == null || targetConfig.getHost().isBlank()) {
            throw new ServerException(ErrorCode.SERVER_REMOTE_DESKTOP_ERROR, "Remote desktop host cannot be empty");
        }
        String targetHost = targetConfig.getHost().trim();
        int targetPort = targetConfig.getEffectivePort();

        if (!targetConfig.hasJumpHost()) {
            return new ResolvedEndpoint(targetHost, targetPort, targetHost, targetPort, false, null, null, null);
        }

        String jumpId = targetConfig.getJumpSessionId().trim();
        SessionConfig jumpConfig = findSessionById(jumpId);
        if (jumpConfig == null) {
            throw new ServerException(ErrorCode.SERVER_REMOTE_DESKTOP_ERROR,
                    "Jump host session not found for ID: " + jumpId);
        }

        SshService tunnelSsh = new SshService();
        if (sessionLookup != null) {
            tunnelSsh.setSessionResolver(sessionLookup);
        }
        ExplicitPortForwardingTracker tracker = null;
        try {
            tunnelSsh.connect(jumpConfig);
            ClientSession clientSession = tunnelSsh.getSession();
            if (clientSession == null || !clientSession.isOpen()) {
                throw new ServerException(ErrorCode.SERVER_REMOTE_DESKTOP_ERROR,
                        "SSH jump host session is not open: " + jumpConfig.getDisplayName());
            }
            tracker = clientSession.createLocalPortForwardingTracker(
                    new SshdSocketAddress("127.0.0.1", 0),
                    new SshdSocketAddress(targetHost, targetPort)
            );
            SshdSocketAddress bound = tracker.getBoundAddress();
            String localHost = bound.getHostName();
            int localPort = bound.getPort();
            log.info("Opened SSH tunnel for {} [{}] via jump [{}]: {}:{} -> {}:{}",
                    targetConfig.getProtocol(), targetConfig.getDisplayName(), jumpConfig.getDisplayName(),
                    localHost, localPort, targetHost, targetPort);
            return new ResolvedEndpoint(
                    localHost,
                    localPort,
                    targetHost,
                    targetPort,
                    true,
                    jumpConfig.getDisplayName(),
                    tunnelSsh,
                    tracker
            );
        } catch (ServerException se) {
            closeQuietly(tracker, tunnelSsh);
            throw se;
        } catch (Exception ex) {
            closeQuietly(tracker, tunnelSsh);
            throw new ServerException(ErrorCode.SERVER_REMOTE_DESKTOP_ERROR,
                    "Failed to open SSH jump tunnel for remote desktop: " + ex.getMessage(), ex);
        }
    }

    private SessionConfig findSessionById(String sessionId) {
        if (sessionLookup != null) {
            SessionConfig found = sessionLookup.apply(sessionId);
            if (found != null) {
                return found;
            }
        }
        try {
            SessionRepository repo = AppContext.getService(SessionRepository.class);
            if (repo != null) {
                List<SessionConfig> all = repo.findAll();
                if (all != null) {
                    for (SessionConfig cfg : all) {
                        if (cfg != null && Objects.equals(sessionId, cfg.getId())) {
                            return cfg;
                        }
                    }
                }
            }
        } catch (Exception ex) {
            log.debug("SessionRepository lookup skipped: {}", ex.getMessage());
        }
        return null;
    }

    private static void closeQuietly(ExplicitPortForwardingTracker tracker, SshService ssh) {
        if (tracker != null) {
            try {
                tracker.close();
            } catch (Exception ex) {
                log.debug("Closing port forward tracker failed: {}", ex.getMessage());
            }
        }
        if (ssh != null) {
            try {
                ssh.disconnect();
            } catch (Exception ex) {
                log.debug("Disconnecting jump SSH service failed: {}", ex.getMessage());
            }
        }
    }

    /**
     * 已解析的远程桌面连接端点句柄（支持 {@link AutoCloseable} 确定性回收跳板隧道）。
     */
    public static final class ResolvedEndpoint implements AutoCloseable {
        private final String connectHost;
        private final int connectPort;
        private final String remoteHost;
        private final int remotePort;
        private final boolean tunneled;
        private final String jumpDisplayName;
        private final SshService tunnelSshService;
        private final ExplicitPortForwardingTracker tracker;
        private final AtomicBoolean closed = new AtomicBoolean(false);

        public ResolvedEndpoint(
                String connectHost,
                int connectPort,
                String remoteHost,
                int remotePort,
                boolean tunneled,
                String jumpDisplayName,
                SshService tunnelSshService,
                ExplicitPortForwardingTracker tracker
        ) {
            this.connectHost = connectHost;
            this.connectPort = connectPort;
            this.remoteHost = remoteHost;
            this.remotePort = remotePort;
            this.tunneled = tunneled;
            this.jumpDisplayName = jumpDisplayName;
            this.tunnelSshService = tunnelSshService;
            this.tracker = tracker;
        }

        public String getConnectHost() {
            return connectHost;
        }

        public int getConnectPort() {
            return connectPort;
        }

        public String getRemoteHost() {
            return remoteHost;
        }

        public int getRemotePort() {
            return remotePort;
        }

        public boolean isTunneled() {
            return tunneled;
        }

        public String getJumpDisplayName() {
            return jumpDisplayName;
        }

        public SshService getTunnelSshService() {
            return tunnelSshService;
        }

        public boolean isClosed() {
            return closed.get();
        }

        public String describeSummary() {
            if (tunneled) {
                return connectHost + ":" + connectPort + " -> " + remoteHost + ":" + remotePort
                        + (jumpDisplayName != null ? " (via " + jumpDisplayName + ")" : "");
            }
            return remoteHost + ":" + remotePort;
        }

        @Override
        public void close() {
            if (closed.compareAndSet(false, true)) {
                closeQuietly(tracker, tunnelSshService);
            }
        }
    }
}
