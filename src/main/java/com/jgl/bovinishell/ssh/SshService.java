package com.jgl.bovinishell.ssh;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import org.apache.sshd.sftp.client.SftpClientFactory;
import org.apache.sshd.sftp.client.SftpClient;
import org.apache.sshd.common.keyprovider.FileKeyPairProvider;

import com.jgl.bovinishell.config.KeyConfig;
import com.jgl.bovinishell.config.KeyManager;
import com.jgl.bovinishell.config.SessionConfig;
import com.jgl.bovinishell.exception.AppException;
import com.jgl.bovinishell.exception.ServerException;
import com.jgl.bovinishell.exception.ErrorCode;
import com.jgl.bovinishell.utils.I18nUtils;
import org.apache.sshd.client.SshClient;
import org.apache.sshd.client.session.ClientSession;
import org.apache.sshd.common.NamedResource;
import org.apache.sshd.common.util.security.SecurityUtils;

import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Paths;
import java.security.KeyPair;
import java.io.File;
import com.jgl.bovinishell.config.AppConstants;
import com.jgl.bovinishell.config.I18nKeys;
import java.time.Duration;
import com.jgl.bovinishell.core.EventBusManager;
import com.jgl.bovinishell.core.event.SshSessionStatusEvent;

/**
 * 核心 SSH 服务类。
 * 
 * 封装了 Apache MINA SSHD 库，负责底层与目标服务器的网络连接、
 * 密钥校验、密码认证以及 SFTP 和 PTY 终端通道的创建。
 */
public class SshService {
    private static final Logger log = LoggerFactory.getLogger(SshService.class);

    /**
     * 底层 SSH 引擎实例，负责网络层通信。
     */
    private SshClient client;
    /**
     * 与目标服务器建立的会话连接上下文。
     */
    private ClientSession session;
    
    private volatile boolean manualDisconnect = false;

    /**
     * 构造函数，初始化并启动基础 SSH 客户端引擎。
     */
    public SshService() {
        ensureClientStarted();
    }

    private void ensureClientStarted() {
        if (client == null || client.isClosed()) {
            client = SshClient.setUpDefaultClient();
            client.setServerKeyVerifier((clientSession, remoteAddress, serverKey) -> true);
            client.setKeyIdentityProvider(org.apache.sshd.common.keyprovider.KeyIdentityProvider.EMPTY_KEYS_PROVIDER);
            client.setHostConfigEntryResolver(org.apache.sshd.client.config.hosts.HostConfigEntryResolver.EMPTY);
            client.start();
        } else if (!client.isStarted()) {
            client.start();
        }
    }

    /**
     * 根据传入的配置信息尝试连接并认证服务器。
     * 
     * @param config 包含连接目标及凭证的会话配置
     * @return 如果连接且认证成功则返回 true，否则返回 false
     */
    public boolean connect(SessionConfig config) throws ServerException {
        this.manualDisconnect = false;
        ensureClientStarted();
        try {
            // 第一步：建立 TCP/SSH 通道连接（超时时间15秒）
            try {
                session = client.connect(config.getUsername(), config.getHost(), config.getPort())
                            .verify(Duration.ofSeconds(15))
                            .getSession();
                            
                // 设置心跳以感知网络断开 (每5秒发一次)
                session.setSessionHeartbeat(org.apache.sshd.common.session.SessionHeartbeatController.HeartbeatType.IGNORE, Duration.ofSeconds(5));
            } catch (Exception e) {
                log.error(I18nUtils.getString(I18nKeys.SSH_ERR_NETWORK) + config.getHost() + ":" + config.getPort());
                throw new ServerException(ErrorCode.SERVER_SSH_CONNECT_FAILED, e);
            }
            
            // 第二步：根据配置选择鉴权方式
            boolean isPubKeyAuth = config.getKeyName() != null && !config.getKeyName().trim().isEmpty();

            if (isPubKeyAuth) {
                // 通过 keyName 匹配 key_management.json，优先使用 keyPath 校验，不存在时使用 key 字符校验
                try {
                    String targetKeyName = config.getKeyName().trim();
                    KeyConfig matchedKey = KeyManager.loadKeys().stream()
                            .filter(k -> k.getKeyName() != null && k.getKeyName().equalsIgnoreCase(targetKeyName))
                            .findFirst().orElse(null);

                    if (matchedKey == null) {
                        throw new Exception("No matched key configuration found for keyName: " + targetKeyName);
                    }

                    boolean fileProviderSet = false;
                    String keyPath = matchedKey.getKeyPath();
                    String pemContent = matchedKey.getKey();

                    // 1. 优先使用匹配到的 keyPath 文件进行校验
                    if (keyPath != null && !keyPath.trim().isEmpty()) {
                        File keyFile = new File(keyPath.trim());
                        if (keyFile.exists()) {
                            FileKeyPairProvider provider = new FileKeyPairProvider(Paths.get(keyPath.trim()));
                            session.setKeyIdentityProvider(provider);
                            fileProviderSet = true;
                        }
                    }

                    // 2. 如果 keyPath 不可用，使用 key 字符内容进行内存解密校验
                    if (!fileProviderSet) {
                        if (pemContent != null && !pemContent.trim().isEmpty() && pemContent.contains("-----BEGIN ")) {
                            final String finalPem = pemContent.trim();
                            Iterable<KeyPair> keyPairs = SecurityUtils.loadKeyPairIdentities(
                                null,
                                new NamedResource() { public String getName() { return targetKeyName; } },
                                new ByteArrayInputStream(finalPem.getBytes(StandardCharsets.UTF_8)),
                                null
                            );
                            session.setKeyIdentityProvider(sessionContext -> keyPairs);
                        } else {
                            throw new Exception("Key authentication failed for keyName '" + targetKeyName + "': keyPath file does not exist and key content is invalid.");
                        }
                    }
                } catch (Exception e) {
                    log.error(I18nUtils.getString(I18nKeys.SSH_ERR_KEY) + config.getKeyName());
                    throw new ServerException(ErrorCode.SERVER_SSH_AUTH_FAILED, e);
                }
            } else if (config.getPassword() != null && !config.getPassword().isEmpty()) {
                // 如果没有关联公钥且密码不为空，使用密码认证凭证
                session.addPasswordIdentity(config.getPassword());
            }
            
            // 第三步：向服务器发起认证请求并等待结果（超时时间15秒）
            try {
                session.auth().verify(Duration.ofSeconds(15));
            } catch (Exception e) {
                log.error(I18nUtils.getString(I18nKeys.SSH_ERR_AUTH));
                throw new ServerException(ErrorCode.SERVER_SSH_AUTH_FAILED, e);
            }
            
            final SessionConfig currentConfig = config;
            session.addSessionListener(new org.apache.sshd.common.session.SessionListener() {
                @Override
                public void sessionClosed(org.apache.sshd.common.session.Session s) {
                    if (!manualDisconnect) {
                        EventBusManager.post(new SshSessionStatusEvent(currentConfig, SshSessionStatusEvent.Status.DISCONNECTED, SshService.this));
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
     *
     * @return 当前的客户端会话（ClientSession），如果尚未连接可能为 null
     */
    public ClientSession getSession() {
        return session;
    }

    /**
     * 检查当前 SSH 会话是否处于已连接和开放状态。
     *
     * @return 如果已连接且通道开放则返回 true，否则返回 false
     */
    public boolean isConnected() {
        return session != null && session.isOpen();
    }

    /**
     * 利用当前的 SSH 会话创建一个绑定的 SFTP 客户端，用于文件传输和文件树浏览。
     *
     * @return 新建的 SFTP 客户端实例
     * @throws IOException 如果底层会话发生 I/O 错误
     */
    public SftpClient createSftpClient() throws IOException {
        return SftpClientFactory.instance().createSftpClient(session);
    }

    /**
     * 同步执行一条远程 Bash 命令，并返回执行结果字符串。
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
     * 安全断开连接并释放所有底层网络资源。
     * 
     * 注意：在 Windows 上，IOCP 的异步读取回调（ReadTask.failed）是异步触发的。
     * 若 SshClient 的线程池过早关闭，尚未完成的回调会尝试向已 shutdown 的 Executor 提交任务，
     * 从而抛出 IllegalStateException: Executor has been shut down。
     * 因此，必须先关闭 Session，给 IOCP 回调留出时间完成，再关闭 Client。
     */
    public void disconnect() {
        manualDisconnect = true;
        if (session != null && !session.isClosed()) {
            try {
                session.close();
            } catch (IOException e) {
                log.error("Failed to close session: " + e.getMessage());
            }
        }
        if (client != null && !client.isClosed()) {
            // 在单独线程中延迟关闭 SshClient，给 Windows IOCP 回调留出时间完成，
            // 避免 ReadTask.failed() 向已关闭的线程池提交任务。
            final SshClient clientToClose = client;
            client = null;
            Thread closer = new Thread(() -> {
                try {
                    Thread.sleep(AppConstants.SSH_CLIENT_CLOSE_DELAY_MS);
                } catch (InterruptedException ignored) {
                    Thread.currentThread().interrupt();
                }
                try {
                    clientToClose.close();
                } catch (IOException e) {
                    log.error("Failed to close client: " + e.getMessage());
                }
            }, "ssh-client-closer");
            closer.setDaemon(true);
            closer.start();
        }
    }
}
