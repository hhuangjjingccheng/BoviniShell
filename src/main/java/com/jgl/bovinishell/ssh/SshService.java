package com.jgl.bovinishell.ssh;

import com.jgl.bovinishell.config.AppConfig;
import com.jgl.bovinishell.config.AppConfigManager;
import com.jgl.bovinishell.config.I18nKeys;
import com.jgl.bovinishell.config.SessionConfig;
import com.jgl.bovinishell.core.AppExecutors;
import com.jgl.bovinishell.core.EventBusManager;
import com.jgl.bovinishell.core.event.SshSessionStatusEvent;
import com.jgl.bovinishell.exception.ErrorCode;
import com.jgl.bovinishell.exception.ServerException;
import com.jgl.bovinishell.model.NotificationItem;
import com.jgl.bovinishell.utils.I18nUtils;
import org.apache.sshd.client.SshClient;
import org.apache.sshd.client.session.ClientSession;
import org.apache.sshd.common.SshConstants;
import org.apache.sshd.common.keyprovider.FileKeyPairProvider;
import org.apache.sshd.common.util.buffer.Buffer;
import org.apache.sshd.core.CoreModuleProperties;
import org.apache.sshd.sftp.client.SftpClient;
import org.apache.sshd.sftp.client.SftpClientFactory;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.io.IOException;
import java.net.SocketTimeoutException;
import java.nio.file.Paths;
import java.time.Duration;

/**
 * 核心 SSH 服务类。
 * <p>
 * 基于 Apache MINA SSHD 库，负责与目标服务器建立 ClientSession 连接、
 * 凭证认证以及管理 SFTP 与 PTY 终端通道。
 * 底层网络线程池由全局共享的 {@link SshClientManager} 统一调度。
 */
public class SshService {
    private static final Logger log = LoggerFactory.getLogger(SshService.class);
    private static final String LIVENESS_REQUEST_NAME = "keepalive@openssh.com";
    private static final long LIVENESS_PROBE_TIMEOUT_MS = 2_000;

    /**
     * 与目标服务器建立的会话连接上下文
     */
    private ClientSession session;
    private volatile boolean manualDisconnect = false;

    public SshService() {
    }

    /**
     * 根据传入的配置信息尝试连接并认证服务器。
     *
     * @param config 包含连接目标及凭证的会话配置
     * @return 如果连接且认证成功则返回 true，否则返回 false
     */
    public boolean connect(SessionConfig config) throws ServerException {
        this.manualDisconnect = false;
        SshClient client = SshClientManager.getClient();
        AppConfig appConfig = AppConfigManager.loadConfig();
        int timeoutSec = appConfig != null ? appConfig.getSshTimeoutSeconds() : 15;
        int keepAliveSec = appConfig != null ? appConfig.getSshKeepAliveInterval() : 30;
        Duration timeout = Duration.ofSeconds(timeoutSec > 0 ? timeoutSec : 15);
        Duration keepAlive = Duration.ofSeconds(keepAliveSec > 0 ? keepAliveSec : 30);

        try {
            // 第一步：建立 TCP/SSH 通道连接（使用配置的超时时间）
            try {
                session = client.connect(config.getUsername(), config.getHost(), config.getPort())
                        .verify(timeout)
                        .getSession();
                session.setSessionHeartbeat(
                        org.apache.sshd.common.session.SessionHeartbeatController.HeartbeatType.NONE, keepAlive);
                CoreModuleProperties.HEARTBEAT_INTERVAL.set(session, keepAlive);
                CoreModuleProperties.HEARTBEAT_REQUEST.set(session, "keepalive@openssh.com");
                CoreModuleProperties.HEARTBEAT_NO_REPLY_MAX.set(session, 3);
            } catch (Exception e) {
                log.error(I18nUtils.getString(I18nKeys.SSH_ERR_NETWORK) + config.getHost() + ":" + config.getPort());
                throw new ServerException(ErrorCode.SERVER_SSH_CONNECT_FAILED, e);
            }

            // 第二步：根据配置选择鉴权方式
            if (config.getPrivateKeyPath() != null && !config.getPrivateKeyPath().isEmpty()) {
                // 优先使用私钥免密登录
                try {
                    FileKeyPairProvider provider =
                            new FileKeyPairProvider(Paths.get(config.getPrivateKeyPath()));
                    session.setKeyIdentityProvider(provider);
                } catch (Exception e) {
                    log.error(I18nUtils.getString(I18nKeys.SSH_ERR_KEY) + config.getPrivateKeyPath());
                    throw new ServerException(ErrorCode.SERVER_SSH_AUTH_FAILED, e);
                }
            } else if (config.getPassword() != null && !config.getPassword().isEmpty()) {
                // 如果没有私钥且密码不为空，使用密码认证凭证
                session.addPasswordIdentity(config.getPassword());
            }

            // 第三步：向服务器发起认证请求并等待结果（使用配置的超时时间）
            try {
                session.auth().verify(timeout);
            } catch (Exception e) {
                if (e.getMessage() != null && (e.getMessage().contains("Session is being closed") || e.getMessage().contains("closed"))) {
                    log.error("远程服务器主动断开连接: {}:{}", config.getHost(), config.getPort(), e);
                    throw new ServerException(ErrorCode.SERVER_SSH_CONNECT_FAILED, "远程服务器主动断开连接，可能触发了服务器安全防护（如 fail2ban/云安全中心/MaxStartups）或 SSH 服务异常。", e);
                }
                log.error(I18nUtils.getString(I18nKeys.SSH_ERR_AUTH));
                throw new ServerException(ErrorCode.SERVER_SSH_AUTH_FAILED, e);
            }

            final SessionConfig currentConfig = config;
            session.addSessionListener(new org.apache.sshd.common.session.SessionListener() {
                @Override
                public void sessionClosed(org.apache.sshd.common.session.Session s) {
                    if (!manualDisconnect) {
                        EventBusManager.post(new SshSessionStatusEvent(currentConfig, SshSessionStatusEvent.Status.DISCONNECTED, SshService.this));
                        String target = currentConfig != null ? (currentConfig.getName() != null ? currentConfig.getName() : currentConfig.getHost()) : "SSH";
                        NotificationItem item = new NotificationItem(
                                I18nUtils.getString(I18nKeys.NOTIFICATION_SSH_DISCONNECTED),
                                I18nUtils.getString(I18nKeys.NOTIFICATION_SSH_DISCONNECTED_SUBTITLE, target),
                                java.time.LocalDateTime.now().format(java.time.format.DateTimeFormatter.ofPattern("yyyy/M/d HH:mm")),
                                null, null,
                                NotificationItem.NotificationType.ERROR
                        );
                        EventBusManager.post(new com.jgl.bovinishell.core.event.NewNotificationEvent(item));
                    }
                }

                @Override
                public void sessionException(org.apache.sshd.common.session.Session s, Throwable t) {
                    EventBusManager.post(new SshSessionStatusEvent(currentConfig, SshSessionStatusEvent.Status.DISCONNECTED, SshService.this));
                }
            });

            EventBusManager.post(new SshSessionStatusEvent(config, SshSessionStatusEvent.Status.CONNECTED, this));
            return true;
        } catch (ServerException e) {
            throw e;
        } catch (Exception e) {
            log.error(I18nUtils.getString(I18nKeys.SSH_ERR_UNKNOWN) + e.getMessage());
            throw new ServerException(ErrorCode.SERVER_SSH_CONNECT_FAILED, e);
        }
    }

    /**
     * 获取当前处于活动状态的客户端会话实例。
     */
    public ClientSession getSession() {
        return session;
    }

    /**
     * 判断当前会话是否处于连接打开状态。
     */
    public boolean isConnected() {
        return session != null && session.isOpen();
    }

    public boolean probeConnection() {
        ClientSession currentSession = session;
        if (currentSession == null || !currentSession.isOpen()) {
            return false;
        }
        try {
            Buffer request = currentSession.createBuffer(SshConstants.SSH_MSG_GLOBAL_REQUEST);
            request.putString(LIVENESS_REQUEST_NAME);
            request.putBoolean(true);
            currentSession.request(LIVENESS_REQUEST_NAME, request, LIVENESS_PROBE_TIMEOUT_MS);
            return true;
        } catch (SocketTimeoutException e) {
            log.debug("SSH liveness probe timed out for session {}", currentSession);
            return false;
        } catch (IOException | RuntimeException e) {
            log.debug("SSH liveness probe failed for session {}: {}", currentSession, e.getMessage());
            return false;
        }
    }

    public void markUnreachable() {
        manualDisconnect = false;
        ClientSession currentSession = session;
        if (currentSession != null && !currentSession.isClosed()) {
            try {
                currentSession.close(false);
            } finally {
                session = null;
            }
        }
    }

    /**
     * 利用当前的 SSH 会话创建一个绑定的 SFTP 客户端，用于文件传输和文件树浏览。
     */
    public SftpClient createSftpClient() throws IOException {
        return SftpClientFactory.instance().createSftpClient(session);
    }

    /**
     * 同步执行一条远程 Bash 命令，并返回执行结果字符串。
     *
     * @param command 要执行的命令
     * @return 远端执行的输出字符串
     * @throws IOException 如果网络异常或命令执行失败
     */
    public String executeRemoteCommand(String command) throws IOException {
        if (session == null || session.isClosed()) {
            throw new IOException("SSH Session is not active.");
        }
        return session.executeRemoteCommand(command);
    }

    /**
     * 安全断开当前会话连接并释放关联的通道资源（异步非阻塞执行，保障 UI 线程流畅响应）。
     */
    public void disconnect() {
        manualDisconnect = true;
        ClientSession currentSession = this.session;
        this.session = null;
        if (currentSession != null && !currentSession.isClosed()) {
            if (AppExecutors.isShuttingDown()) {
                try {
                    currentSession.close(true);
                } catch (Exception ignored) {
                }
            } else {
                try {
                    AppExecutors.io().execute(() -> {
                        try {
                            currentSession.close(true);
                        } catch (Exception e) {
                            log.error("Failed to close SSH session: {}", e.getMessage(), e);
                        }
                    });
                } catch (RuntimeException ignored) {
                    try {
                        currentSession.close(true);
                    } catch (Exception ignored2) {
                    }
                }
            }
        }
    }
}
