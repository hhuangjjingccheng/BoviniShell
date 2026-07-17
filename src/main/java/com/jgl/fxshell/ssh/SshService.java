package com.jgl.fxshell.ssh;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import org.apache.sshd.sftp.client.SftpClientFactory;
import org.apache.sshd.sftp.client.SftpClient;
// Removed AcceptAllServerKeyVerifier import
import org.apache.sshd.common.keyprovider.FileKeyPairProvider;


import com.jgl.fxshell.config.SessionConfig;
import com.jgl.fxshell.exception.AppException;
import com.jgl.fxshell.exception.ErrorCode;
import com.jgl.fxshell.utils.I18nUtils;
import org.apache.sshd.client.SshClient;
import org.apache.sshd.client.session.ClientSession;

import java.io.IOException;
import java.nio.file.Paths;
import com.jgl.fxshell.config.I18nKeys;
import java.time.Duration;
import com.jgl.fxshell.core.EventBusManager;
import com.jgl.fxshell.core.event.SshSessionStatusEvent;

/**
 * 核心 SSH 服务类。
 * 
 * 封装了 Apache MINA SSHD 库，负责底层与目标服务器的网络连接、
 * 密钥校验、密码认证以及 SFTP 和 PTY 终端通道的创建。
 */
public class SshService {
    private static final Logger log = LoggerFactory.getLogger(SshService.class);

    /** 底层 SSH 引擎实例 */
    private final SshClient client;
    /** 与目标服务器建立的会话连接上下文 */
    private ClientSession session;
    
    private volatile boolean manualDisconnect = false;

    /**
     * 构造函数，初始化并启动基础 SSH 客户端引擎。
     */
    public SshService() {
        client = SshClient.setUpDefaultClient();
        // 设置服务器密钥校验器：自动接受所有未知的服务器指纹（模拟终端中输入 yes 的行为）
        // 这里使用 lambda 表达式直接返回 true，代替 AcceptAllServerKeyVerifier.INSTANCE，
        // 以消除其自带的 WARN 级别 "presented unverified EC key" 烦人日志。
        client.setServerKeyVerifier((clientSession, remoteAddress, serverKey) -> true);
        // 禁用默认的密钥提供者（不读取 ~/.ssh/id_rsa 等本地密钥，避免不选择密钥登录时报错）
        client.setKeyIdentityProvider(org.apache.sshd.common.keyprovider.KeyIdentityProvider.EMPTY_KEYS_PROVIDER);
        // 禁用默认的 HostConfig 解析（不读取 ~/.ssh/config）
        client.setHostConfigEntryResolver(org.apache.sshd.client.config.hosts.HostConfigEntryResolver.EMPTY);
        client.start();
    }

    /**
     * 根据传入的配置信息尝试连接并认证服务器。
     * 
     * @param config 包含连接目标及凭证的会话配置
     * @return 如果连接且认证成功则返回 true，否则返回 false
     */
    public boolean connect(SessionConfig config) throws AppException {
        try {
            // 设置心跳以感知网络断开 (每5秒发一次)
            org.apache.sshd.core.CoreModuleProperties.HEARTBEAT_INTERVAL.set(client, Duration.ofSeconds(5));
            // 设置心跳回复超时时间为10秒，如果在超时时间内没有收到响应，则认为连接已断开
            org.apache.sshd.core.CoreModuleProperties.HEARTBEAT_REPLY_WAIT.set(client, Duration.ofSeconds(10));

            // 第一步：建立 TCP/SSH 通道连接（超时时间15秒）
            try {
                session = client.connect(config.getUsername(), config.getHost(), config.getPort())
                            .verify(Duration.ofSeconds(15))
                            .getSession();
            } catch (Exception e) {
                log.error(I18nUtils.getString(I18nKeys.SSH_ERR_NETWORK) + config.getHost() + ":" + config.getPort());
                throw new AppException(ErrorCode.SSH_CONNECTION_FAILED, e);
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
                    throw new AppException(ErrorCode.SSH_AUTH_FAILED, e);
                }
            } else if (config.getPassword() != null && !config.getPassword().isEmpty()) {
                // 如果没有私钥且密码不为空，使用密码认证凭证
                session.addPasswordIdentity(config.getPassword());
            }
            
            // 第三步：向服务器发起认证请求并等待结果（超时时间15秒）
            try {
                session.auth().verify(Duration.ofSeconds(15));
            } catch (Exception e) {
                log.error(I18nUtils.getString(I18nKeys.SSH_ERR_AUTH));
                throw new AppException(ErrorCode.SSH_AUTH_FAILED, e);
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
        } catch (AppException e) {
            throw e;
        } catch (Exception e) {
            log.error(I18nUtils.getString(I18nKeys.SSH_ERR_UNKNOWN) + e.getMessage());
            throw new AppException(ErrorCode.UNKNOWN_ERROR, e);
        }
    }

    /**
     * 获取当前处于活动状态的客户端会话实例。
     */
    public ClientSession getSession() {
        return session;
    }

    /**
     * 利用当前的 SSH 会话创建一个绑定的 SFTP 客户端，用于文件传输和文件树浏览。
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
            try {
                client.close();
            } catch (IOException e) {
                log.error("Failed to close client: " + e.getMessage());
            }
        }
    }
}
