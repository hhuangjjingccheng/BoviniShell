package com.jgl.bovinishell.ssh;

import com.formdev.flatlaf.FlatClientProperties;
import com.google.inject.Inject;
import com.jgl.bovinishell.config.AppConfig;
import com.jgl.bovinishell.config.AppConstants;
import com.jgl.bovinishell.config.AppIcons;
import com.jgl.bovinishell.config.I18nKeys;
import com.jgl.bovinishell.config.PortForwardRule;
import com.jgl.bovinishell.config.SessionConfig;
import com.jgl.bovinishell.core.AppContext;
import com.jgl.bovinishell.core.AppExecutors;
import com.jgl.bovinishell.core.EventBusManager;
import com.jgl.bovinishell.core.event.NewNotificationEvent;
import com.jgl.bovinishell.core.event.SshSessionStatusEvent;
import com.jgl.bovinishell.exception.ErrorCode;
import com.jgl.bovinishell.exception.ServerException;
import com.jgl.bovinishell.keymanager.KeyManagerService;
import com.jgl.bovinishell.keymanager.Pkcs11HardwareKeyService;
import com.jgl.bovinishell.model.NotificationItem;
import com.jgl.bovinishell.repository.ConfigRepository;
import com.jgl.bovinishell.repository.SessionRepository;
import com.jgl.bovinishell.utils.I18nUtils;
import com.jgl.bovinishell.utils.ThemeUtils;
import org.apache.sshd.client.SshClient;
import org.apache.sshd.client.channel.ChannelExec;
import org.apache.sshd.client.channel.ClientChannelEvent;
import org.apache.sshd.client.session.ClientSession;
import org.apache.sshd.client.session.forward.ExplicitPortForwardingTracker;
import org.apache.sshd.common.NamedResource;
import org.apache.sshd.common.SshConstants;
import org.apache.sshd.common.config.keys.FilePasswordProvider;
import org.apache.sshd.common.session.Session;
import org.apache.sshd.common.session.SessionContext;
import org.apache.sshd.common.session.SessionHeartbeatController;
import org.apache.sshd.common.session.SessionListener;
import org.apache.sshd.common.util.buffer.Buffer;
import org.apache.sshd.common.util.net.SshdSocketAddress;
import org.apache.sshd.common.util.security.SecurityUtils;
import org.apache.sshd.core.CoreModuleProperties;
import org.apache.sshd.sftp.client.SftpClient;
import org.apache.sshd.sftp.client.SftpClientFactory;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import javax.security.auth.login.FailedLoginException;
import javax.swing.JButton;
import javax.swing.JLabel;
import javax.swing.JOptionPane;
import javax.swing.JPanel;
import javax.swing.JPasswordField;
import javax.swing.JTextField;
import javax.swing.SwingUtilities;
import javax.swing.UIManager;
import javax.swing.event.AncestorEvent;
import javax.swing.event.AncestorListener;
import java.awt.Cursor;
import java.awt.Dimension;
import java.awt.GraphicsEnvironment;
import java.awt.GridBagConstraints;
import java.awt.GridBagLayout;
import java.awt.Insets;
import java.awt.KeyboardFocusManager;
import java.awt.Window;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.SocketTimeoutException;
import java.nio.ByteBuffer;
import java.nio.charset.CharacterCodingException;
import java.nio.charset.Charset;
import java.nio.charset.CharsetDecoder;
import java.nio.charset.CodingErrorAction;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.security.KeyPair;
import java.time.Duration;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.EnumSet;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicReference;
import java.util.concurrent.locks.ReentrantLock;
import java.util.function.BooleanSupplier;
import java.util.function.Consumer;
import java.util.function.Function;

/**
 * 核心 SSH 服务类。
 * <p>
 * 基于 Apache MINA SSHD 库，负责与目标服务器建立 ClientSession 连接、
 * 凭证认证、跳板机（ProxyJump）多级链式穿透、SSH 端口转发隧道（-L/-R/-D）管理
 * 以及 SFTP 与 PTY 终端通道调度。
 * 底层网络线程池由全局共享的 {@link SshClientManager} 统一调度。
 */
public class SshService {
    private static final Logger log = LoggerFactory.getLogger(SshService.class);
    private static final String LIVENESS_REQUEST_NAME = "keepalive@openssh.com";
    private static final long LIVENESS_PROBE_TIMEOUT_MS = 2_000;
    private static final int MAX_JUMP_DEPTH = 5;
    private static final DateTimeFormatter NOTIFICATION_TIME_FMT = DateTimeFormatter.ofPattern("yyyy/M/d HH:mm");

    /**
     * 运行时已激活的端口转发隧道信息
     */
    public static class ActivePortForward {
        private final PortForwardRule rule;
        private final SshdSocketAddress boundAddress;

        public ActivePortForward(PortForwardRule rule, SshdSocketAddress boundAddress) {
            this.rule = rule;
            this.boundAddress = boundAddress;
        }

        public PortForwardRule getRule() {
            return rule;
        }

        public SshdSocketAddress getBoundAddress() {
            return boundAddress;
        }
    }

    /**
     * 与目标服务器建立的会话连接上下文
     */
    private ClientSession session;
    private volatile boolean manualDisconnect = false;
    private SshService jumpSshService;
    private ExplicitPortForwardingTracker jumpForwardTracker;
    private final Map<String, ActivePortForward> activePortForwards = new ConcurrentHashMap<>();
    private final ReentrantLock portForwardLock = new ReentrantLock();
    private Function<String, SessionConfig> sessionResolver;
    private static volatile Function<Path, String> testPassphrasePrompter;

    /**
     * 注入单元测试专用私钥口令交互回调（测试结束后需置回 {@code null}）。
     */
    public static void setTestPassphrasePrompter(Function<Path, String> prompter) {
        testPassphrasePrompter = prompter;
    }
    private final ConfigRepository configRepository;
    private final SessionRepository sessionRepository;

    @Inject
    public SshService(ConfigRepository configRepository, SessionRepository sessionRepository) {
        this.configRepository = configRepository;
        this.sessionRepository = sessionRepository;
    }

    public SshService() {
        this(null, null);
    }

    /**
     * 注入自定义会话解析器（用于跳板机 ID 解析及单元测试解耦）
     */
    public void setSessionResolver(Function<String, SessionConfig> sessionResolver) {
        this.sessionResolver = sessionResolver;
    }

    /**
     * 根据传入的配置信息尝试连接并认证服务器（自动处理跳板机隧道与随会话自启的端口转发规则）。
     *
     * @param config 包含连接目标及凭证的会话配置
     * @return 如果连接且认证成功则返回 true，否则返回 false
     */
    public boolean connect(SessionConfig config) throws ServerException {
        return connect(config, new HashSet<>());
    }

    /**
     * 内部支持多级跳板机防环检测的连接实现
     */
    protected boolean connect(SessionConfig config, Set<String> visitedSessionIds) throws ServerException {
        this.manualDisconnect = false;
        cleanupJumpAndForwardsSync();

        SshClient client = SshClientManager.getClient();
        AppConfig appConfig = null;
        try {
            ConfigRepository repo = configRepository != null ? configRepository : AppContext.getService(ConfigRepository.class);
            if (repo != null) {
                appConfig = repo.loadConfig();
            }
        } catch (Throwable t) {
            log.trace("获取 ConfigRepository 异常: {}", t.getMessage());
        }
        if (appConfig == null) {
            appConfig = new AppConfig();
        }
        int timeoutSec = appConfig.getSshTimeoutSeconds();
        int keepAliveSec = appConfig.getSshKeepAliveInterval();
        int idleTimeoutMin = appConfig.getSshIdleTimeoutMinutes();
        Duration timeout = Duration.ofSeconds(timeoutSec > 0 ? timeoutSec : 15);
        Duration keepAlive = Duration.ofSeconds(keepAliveSec > 0 ? keepAliveSec : 30);
        Duration idleTimeout = idleTimeoutMin > 0 ? Duration.ofMinutes(idleTimeoutMin) : Duration.ZERO;

        String connectHost = config.getHost();
        int connectPort = config.getEffectivePort();

        try {
            // 零步：若配置了跳板机 (ProxyJump)，先递归建立前置跳板机连接并开启本地临时转发隧道
            if (config.hasJumpHost()) {
                String jumpId = config.getJumpSessionId();
                if (config.getId() != null && !config.getId().isBlank()) {
                    visitedSessionIds.add(config.getId());
                }
                if (visitedSessionIds.contains(jumpId) || visitedSessionIds.size() > MAX_JUMP_DEPTH) {
                    throw new ServerException(ErrorCode.SERVER_SSH_CONNECT_FAILED,
                            "检测到跳板机 (ProxyJump) 循环引用或链路深度超过上限 (" + MAX_JUMP_DEPTH + ")");
                }
                visitedSessionIds.add(jumpId);

                SessionConfig jumpConfig = resolveSessionById(jumpId);
                if (jumpConfig == null) {
                    throw new ServerException(ErrorCode.SERVER_SSH_CONNECT_FAILED,
                            "未找到跳板机会话配置 (ID: " + jumpId + ")");
                }

                jumpSshService = new SshService();
                jumpSshService.setSessionResolver(this.sessionResolver);
                jumpSshService.connect(jumpConfig, visitedSessionIds);

                ClientSession jumpClientSession = jumpSshService.getSession();
                if (jumpClientSession == null || !jumpClientSession.isOpen()) {
                    throw new ServerException(ErrorCode.SERVER_SSH_CONNECT_FAILED,
                            "跳板机连接未处于活动状态: " + jumpConfig.getDisplayName());
                }

                jumpForwardTracker = jumpClientSession.createLocalPortForwardingTracker(
                        new SshdSocketAddress("127.0.0.1", 0),
                        new SshdSocketAddress(config.getHost(), config.getEffectivePort())
                );
                SshdSocketAddress boundAddr = jumpForwardTracker.getBoundAddress();
                connectHost = boundAddr.getHostName();
                connectPort = boundAddr.getPort();
                log.info("Established ProxyJump tunnel via [{}] ({}:{}) -> local {}:{} -> target {}:{}",
                        jumpConfig.getDisplayName(), jumpConfig.getHost(), jumpConfig.getEffectivePort(),
                        connectHost, connectPort, config.getHost(), config.getEffectivePort());
            }

            // 第一步：建立 TCP/SSH 通道连接（直连或通过跳板机本地隧道）
            try {
                // 必须在 client.connect() 创建 ClientSessionImpl 与 ClientConnectionService 之前写入全局属性，
                // 否则 ClientConnectionService 构造函数会直接把 HEARTBEAT_INTERVAL 冻结为 0 并沿用 10 分钟默认空闲超时。
                SshClientManager.applyConnectionProperties(client, keepAlive, idleTimeout);
                session = client.connect(config.getUsername(), connectHost, connectPort)
                        .verify(timeout)
                        .getSession();
                configureSessionHeartbeatAndIdleTimeout(session, keepAlive, idleTimeout);
            } catch (Exception e) {
                if (isHostKeyMismatch(e)) {
                    log.error("SSH 主机公钥校验失败: {}:{}", config.getHost(), config.getPort(), e);
                    throw new ServerException(ErrorCode.SERVER_SSH_HOST_KEY_MISMATCH,
                            "SSH 主机公钥校验失败：远程主机公钥与本地 known_hosts 记录不匹配（疑似服务器重置、公钥变更或用户取消信任）。", e);
                }
                log.error("{}{}:{}", I18nUtils.getString(I18nKeys.SSH_ERR_NETWORK), config.getHost(), config.getPort(), e);
                throw new ServerException(ErrorCode.SERVER_SSH_CONNECT_FAILED, e);
            }

            // 第二步：根据配置选择鉴权方式
            if (Pkcs11HardwareKeyService.isPkcs11Uri(config.getPrivateKeyPath())) {
                // PKCS#11 硬件安全密钥：私钥句柄永不出卡，签名运算在令牌芯片内完成，会话密码字段复用为令牌 PIN
                char[] pin = config.getPassword() != null ? config.getPassword().toCharArray() : new char[0];
                try {
                    List<KeyPair> hardwareKeys = Pkcs11HardwareKeyService.loadKeyPairs(config.getPrivateKeyPath(), pin);
                    if (hardwareKeys.isEmpty()) {
                        throw new ServerException(ErrorCode.SERVER_SSH_AUTH_FAILED,
                                "PKCS#11 令牌中未找到可用于 SSH 鉴权的密钥: " + config.getPrivateKeyPath());
                    }
                    for (KeyPair kp : hardwareKeys) {
                        session.addPublicKeyIdentity(kp);
                    }
                } finally {
                    Arrays.fill(pin, '\0');
                }
            } else if (config.getPrivateKeyPath() != null && !config.getPrivateKeyPath().isBlank()) {
                try {
                    List<KeyPair> keyPairs = loadPrivateKeyPairs(
                            session,
                            resolvePrivateKeyPath(config.getPrivateKeyPath()),
                            config.getPrivateKeyPassphrase()
                    );
                    for (KeyPair kp : keyPairs) {
                        session.addPublicKeyIdentity(kp);
                    }
                } catch (ServerException e) {
                    closeSessionSilently(session);
                    throw e;
                } catch (Exception e) {
                    closeSessionSilently(session);
                    log.error("{}{}", I18nUtils.getString(I18nKeys.SSH_ERR_KEY), config.getPrivateKeyPath(), e);
                    throw new ServerException(ErrorCode.SERVER_SSH_AUTH_FAILED,
                            I18nUtils.getString(I18nKeys.SSH_ERR_KEY), e);
                }
            } else if (config.getPassword() != null && !config.getPassword().isEmpty()) {
                session.addPasswordIdentity(config.getPassword());
            }

            // 第三步：向服务器发起认证请求并等待结果
            try {
                Duration authTimeout = Duration.ofSeconds(Math.max(timeoutSec > 0 ? timeoutSec : 15, 20));
                session.auth().verify(authTimeout);
            } catch (Exception e) {
                closeSessionSilently(session);
                if (isHostKeyMismatch(e)) {
                    log.error("SSH 主机公钥校验失败: {}:{}", config.getHost(), config.getPort(), e);
                    throw new ServerException(ErrorCode.SERVER_SSH_HOST_KEY_MISMATCH,
                            "SSH 主机公钥校验失败：远程主机公钥与本地 known_hosts 记录不匹配（疑似服务器重置、公钥变更或用户取消信任）。", e);
                }
                if (isTimeoutException(e)) {
                    log.error("SSH 认证握手超时: {}:{}", config.getHost(), config.getPort(), e);
                    throw new ServerException(ErrorCode.SERVER_TIMEOUT,
                            "SSH 认证握手超时，远程主机未在规定时间内响应，请检查网络链路或重试。", e);
                }
                if (e.getMessage() != null && (e.getMessage().contains("Session is being closed") || e.getMessage().contains("closed"))) {
                    log.error("远程服务器主动断开连接: {}:{}", config.getHost(), config.getPort(), e);
                    throw new ServerException(ErrorCode.SERVER_SSH_CONNECT_FAILED, "远程服务器主动断开连接，可能触发了服务器安全防护（如 fail2ban/云安全中心/MaxStartups）或 SSH 服务异常。", e);
                }
                log.error(I18nUtils.getString(I18nKeys.SSH_ERR_AUTH));
                throw new ServerException(ErrorCode.SERVER_SSH_AUTH_FAILED, e);
            }

            // 第四步：自动启动随会话配置的端口转发规则 (-L / -R / -D)
            startAutoPortForwardings(config);

            final SessionConfig currentConfig = config;
            session.addSessionListener(new SessionListener() {
                @Override
                public void sessionClosed(Session s) {
                    cleanupJumpAndForwardsAsync();
                    if (!manualDisconnect) {
                        EventBusManager.post(new SshSessionStatusEvent(currentConfig, SshSessionStatusEvent.Status.DISCONNECTED, SshService.this));
                        String target = currentConfig != null ? (currentConfig.getName() != null ? currentConfig.getName() : currentConfig.getHost()) : "SSH";
                        NotificationItem item = new NotificationItem(
                                I18nUtils.getString(I18nKeys.NOTIFICATION_SSH_DISCONNECTED),
                                I18nUtils.getString(I18nKeys.NOTIFICATION_SSH_DISCONNECTED_SUBTITLE, target),
                                LocalDateTime.now().format(NOTIFICATION_TIME_FMT),
                                null, null,
                                NotificationItem.NotificationType.WARNING
                        );
                        EventBusManager.post(new NewNotificationEvent(item));
                    }
                }

                @Override
                public void sessionException(Session s, Throwable t) {
                    EventBusManager.post(new SshSessionStatusEvent(currentConfig, SshSessionStatusEvent.Status.DISCONNECTED, SshService.this));
                }
            });

            EventBusManager.post(new SshSessionStatusEvent(config, SshSessionStatusEvent.Status.CONNECTED, this));
            return true;
        } catch (ServerException e) {
            cleanupJumpAndForwardsSync();
            throw e;
        } catch (Exception e) {
            cleanupJumpAndForwardsSync();
            log.error("{}{}", I18nUtils.getString(I18nKeys.SSH_ERR_UNKNOWN), e.getMessage(), e);
            throw new ServerException(ErrorCode.SERVER_SSH_CONNECT_FAILED, e);
        }
    }

    /**
     * 解析私钥文件路径（支持 {@code ~} 主目录展开与首尾空白清理）。
     */
    public static Path resolvePrivateKeyPath(String rawPath) {
        if (rawPath == null || rawPath.isBlank()) {
            throw new ServerException(ErrorCode.SERVER_SSH_AUTH_FAILED,
                    I18nUtils.getString(I18nKeys.SSH_ERR_KEY));
        }
        String trimmed = rawPath.trim();
        if (trimmed.equals("~") || trimmed.startsWith("~/") || trimmed.startsWith("~\\")) {
            String home = System.getProperty("user.home", "");
            if (!home.isBlank()) {
                trimmed = home + trimmed.substring(1);
            }
        }
        return Paths.get(trimmed);
    }

    /**
     * 加载并按需解密 SSH 私钥文件（全面支持无口令 / 加密 OpenSSH Ed25519、ECDSA、RSA 及传统 PEM / PKCS#8）。
     * <p>
     * 解密优先级：
     * <ol>
     *   <li>若私钥未加密，直接读取不触发口令回调；</li>
     *   <li>若私钥受口令保护且会话配置了 {@code configuredPassphrase}，优先使用已配置口令解密；</li>
     *   <li>若会话未填写口令，在交互式桌面环境下弹出安全口令输入框请求用户临时输入；</li>
     *   <li>针对文件缺失、未提供口令、口令错误三类场景分别抛出明确的业务诊断文案。</li>
     * </ol>
     */
    public static List<KeyPair> loadPrivateKeyPairs(
            SessionContext sessionContext,
            Path keyPath,
            String configuredPassphrase
    ) {
        if (keyPath == null || !Files.isRegularFile(keyPath)) {
            String display = keyPath != null ? keyPath.toString() : "";
            log.error("SSH 私钥文件不存在: {}", display);
            throw new ServerException(ErrorCode.SERVER_SSH_AUTH_FAILED,
                    I18nUtils.getString(I18nKeys.SSH_ERR_KEY_NOT_FOUND, display));
        }

        KeyManagerService.ensureEdDSASupport();

        AtomicBoolean passphraseRequested = new AtomicBoolean(false);
        AtomicBoolean passphraseProvided = new AtomicBoolean(false);
        AtomicBoolean decodeFailed = new AtomicBoolean(false);

        FilePasswordProvider passwordProvider = new FilePasswordProvider() {
            @Override
            public String getPassword(SessionContext ctx, NamedResource resourceKey, int retryIndex) {
                passphraseRequested.set(true);
                if (retryIndex > 0) {
                    return null;
                }
                if (configuredPassphrase != null && !configuredPassphrase.isEmpty()) {
                    passphraseProvided.set(true);
                    return configuredPassphrase;
                }
                String prompted = promptPassphrase(keyPath);
                if (prompted != null && !prompted.isEmpty()) {
                    passphraseProvided.set(true);
                    return prompted;
                }
                return null;
            }

            @Override
            public ResourceDecodeResult handleDecodeAttemptResult(
                    SessionContext ctx,
                    NamedResource resourceKey,
                    int retryIndex,
                    String password,
                    Exception reason
            ) {
                if (reason != null) {
                    decodeFailed.set(true);
                    return ResourceDecodeResult.TERMINATE;
                }
                return ResourceDecodeResult.IGNORE;
            }
        };

        try (InputStream in = Files.newInputStream(keyPath)) {
            Iterable<KeyPair> loaded = SecurityUtils.loadKeyPairIdentities(
                    sessionContext,
                    NamedResource.ofName(keyPath.toString()),
                    in,
                    passwordProvider
            );
            List<KeyPair> result = new ArrayList<>();
            if (loaded != null) {
                for (KeyPair kp : loaded) {
                    if (kp != null) {
                        result.add(kp);
                    }
                }
            }
            if (result.isEmpty()) {
                if (passphraseRequested.get() && !passphraseProvided.get()) {
                    throw new ServerException(ErrorCode.SERVER_SSH_AUTH_FAILED,
                            I18nUtils.getString(I18nKeys.SSH_PASSPHRASE_ERR_MISSING));
                }
                if (decodeFailed.get() || passphraseRequested.get()) {
                    throw new ServerException(ErrorCode.SERVER_SSH_AUTH_FAILED,
                            I18nUtils.getString(I18nKeys.SSH_PASSPHRASE_ERR_INVALID));
                }
                throw new ServerException(ErrorCode.SERVER_SSH_AUTH_FAILED,
                        I18nUtils.getString(I18nKeys.SSH_ERR_KEY));
            }
            return result;
        } catch (ServerException e) {
            throw e;
        } catch (Exception e) {
            log.warn("加载/解密 SSH 私钥失败 [{}]: {}", keyPath, e.getMessage());
            if (passphraseRequested.get() && !passphraseProvided.get()) {
                throw new ServerException(ErrorCode.SERVER_SSH_AUTH_FAILED,
                        I18nUtils.getString(I18nKeys.SSH_PASSPHRASE_ERR_MISSING), e);
            }
            if (decodeFailed.get() || passphraseRequested.get() || e instanceof FailedLoginException) {
                throw new ServerException(ErrorCode.SERVER_SSH_AUTH_FAILED,
                        I18nUtils.getString(I18nKeys.SSH_PASSPHRASE_ERR_INVALID), e);
            }
            throw new ServerException(ErrorCode.SERVER_SSH_AUTH_FAILED,
                    I18nUtils.getString(I18nKeys.SSH_ERR_KEY), e);
        }
    }

    /**
     * 构建与「编辑会话」输入框等高的私钥口令提示面板（含内置明文/掩码眼睛切换按钮），
     * 使用 {@link GridBagLayout} 锁定单行高度，避免被 {@link JOptionPane} 纵向拉高变形。
     */
    public static JPanel createPassphrasePromptPanel(String keyFileName, JPasswordField pwdField) {
        return createPasswordPromptPanel(
                I18nUtils.getString(I18nKeys.SSH_PASSPHRASE_PROMPT_MESSAGE, keyFileName),
                pwdField
        );
    }

    /**
     * 通用单行密码/口令输入提示面板工厂（用于私钥口令与 PKCS#11 硬件密钥 PIN 弹窗）。
     */
    public static JPanel createPasswordPromptPanel(String promptMessage, JPasswordField pwdField) {
        int inputHeight = Math.max(28, new JTextField().getPreferredSize().height);
        Dimension fieldSize = new Dimension(320, inputHeight);
        pwdField.setPreferredSize(fieldSize);
        pwdField.setMinimumSize(new Dimension(220, inputHeight));
        pwdField.setMaximumSize(new Dimension(Integer.MAX_VALUE, inputHeight));

        char defaultEcho = pwdField.getEchoChar() != (char) 0 ? pwdField.getEchoChar() : '\u2022';
        JButton revealBtn = new JButton(AppIcons.EYE_CLOSE.get(
                AppIcons.SIZE_SMALL, UIManager.getColor("Label.disabledForeground")));
        revealBtn.putClientProperty("JButton.buttonType", "toolBarButton");
        revealBtn.putClientProperty(FlatClientProperties.STYLE, "toolbar.margin: 0,4,0,4; toolbar.spacingInsets: 2,2,2,7; arc: 4;");
        revealBtn.setFocusable(false);
        revealBtn.setCursor(Cursor.getPredefinedCursor(Cursor.HAND_CURSOR));
        revealBtn.setToolTipText(I18nUtils.getString(I18nKeys.INDEX_DIALOG_PASSWORD_SHOW));
        revealBtn.addActionListener(e -> {
            boolean hidden = pwdField.getEchoChar() != (char) 0;
            if (hidden) {
                pwdField.setEchoChar((char) 0);
                revealBtn.setIcon(AppIcons.EYE.get(AppIcons.SIZE_SMALL, ThemeUtils.getInfoColor()));
                revealBtn.setToolTipText(I18nUtils.getString(I18nKeys.INDEX_DIALOG_PASSWORD_HIDE));
            } else {
                pwdField.setEchoChar(defaultEcho);
                revealBtn.setIcon(AppIcons.EYE_CLOSE.get(
                        AppIcons.SIZE_SMALL, UIManager.getColor("Label.disabledForeground")));
                revealBtn.setToolTipText(I18nUtils.getString(I18nKeys.INDEX_DIALOG_PASSWORD_SHOW));
            }
        });
        pwdField.putClientProperty(FlatClientProperties.TEXT_FIELD_TRAILING_COMPONENT, revealBtn);

        JPanel panel = new JPanel(new GridBagLayout());
        panel.setOpaque(false);

        JLabel msgLabel = new JLabel(promptMessage);
        GridBagConstraints gbcLabel = new GridBagConstraints();
        gbcLabel.gridx = 0;
        gbcLabel.gridy = 0;
        gbcLabel.weightx = 1.0;
        gbcLabel.weighty = 0.0;
        gbcLabel.fill = GridBagConstraints.HORIZONTAL;
        gbcLabel.anchor = GridBagConstraints.WEST;
        gbcLabel.insets = new Insets(0, 0, 8, 0);
        panel.add(msgLabel, gbcLabel);

        GridBagConstraints gbcField = new GridBagConstraints();
        gbcField.gridx = 0;
        gbcField.gridy = 1;
        gbcField.weightx = 1.0;
        gbcField.weighty = 0.0;
        gbcField.fill = GridBagConstraints.HORIZONTAL;
        gbcField.anchor = GridBagConstraints.WEST;
        panel.add(pwdField, gbcField);

        return panel;
    }

    private static String promptPassphrase(Path keyPath) {
        Function<Path, String> hook = testPassphrasePrompter;
        if (hook != null) {
            return hook.apply(keyPath);
        }
        if (GraphicsEnvironment.isHeadless() || AppConstants.isUnitTestEnvironment()) {
            return null;
        }
        String keyFileName = keyPath.getFileName() != null ? keyPath.getFileName().toString() : keyPath.toString();
        AtomicReference<String> entered = new AtomicReference<>();
        Runnable showDialogTask = () -> {
            JPasswordField pwdField = new JPasswordField(24);
            pwdField.addAncestorListener(new AncestorListener() {
                @Override
                public void ancestorAdded(AncestorEvent event) {
                    SwingUtilities.invokeLater(pwdField::requestFocusInWindow);
                }

                @Override
                public void ancestorRemoved(AncestorEvent event) {
                    // 无需处理
                }

                @Override
                public void ancestorMoved(AncestorEvent event) {
                    // 无需处理
                }
            });
            JPanel panel = createPassphrasePromptPanel(keyFileName, pwdField);

            Window activeWindow = KeyboardFocusManager.getCurrentKeyboardFocusManager().getActiveWindow();
            int opt = JOptionPane.showConfirmDialog(
                    activeWindow,
                    panel,
                    I18nUtils.getString(I18nKeys.SSH_PASSPHRASE_PROMPT_TITLE),
                    JOptionPane.OK_CANCEL_OPTION,
                    JOptionPane.PLAIN_MESSAGE
            );
            if (opt == JOptionPane.OK_OPTION) {
                char[] chars = pwdField.getPassword();
                try {
                    if (chars != null && chars.length > 0) {
                        entered.set(new String(chars));
                    }
                } finally {
                    if (chars != null) {
                        Arrays.fill(chars, '\0');
                    }
                }
            }
        };

        try {
            if (SwingUtilities.isEventDispatchThread()) {
                showDialogTask.run();
            } else {
                SwingUtilities.invokeAndWait(showDialogTask);
            }
        } catch (Exception e) {
            log.warn("弹出私钥口令输入框异常: {}", e.getMessage());
        }
        return entered.get();
    }

    /**
     * 在已建立的 {@link ClientSession} 上固化会话级空闲超时与保活策略：
     * <ul>
     *   <li>{@code idleTimeout == 0}（禁用客户端空闲强踢）：显式设置 {@code IDLE_TIMEOUT=0}，
     *       依赖前置已装配到 {@code SshClient} 的双向 {@code keepalive@openssh.com} 心跳，
     *       并关闭会话级 {@code IGNORE} 心跳避免重复发包；</li>
     *   <li>{@code idleTimeout > 0}（启用自定义客户端空闲断开）：将 {@code IDLE_TIMEOUT} 固化到会话上，
     *       并启用会话级 {@code SSH_MSG_IGNORE} 单向保活（维持 NAT/防火墙活性，且不重置 SSHD 空闲计时器）。</li>
     * </ul>
     */
    static void configureSessionHeartbeatAndIdleTimeout(ClientSession session, Duration keepAlive, Duration idleTimeout) {
        if (session == null) {
            return;
        }
        Duration effectiveKeepAlive = (keepAlive != null && !keepAlive.isNegative() && !keepAlive.isZero())
                ? keepAlive : Duration.ofSeconds(30);
        Duration effectiveIdleTimeout = (idleTimeout != null && !idleTimeout.isNegative())
                ? idleTimeout : Duration.ZERO;

        CoreModuleProperties.IDLE_TIMEOUT.set(session, effectiveIdleTimeout);
        CoreModuleProperties.NIO2_READ_TIMEOUT.set(session, Duration.ZERO);
        if (effectiveIdleTimeout.isZero()) {
            session.setSessionHeartbeat(SessionHeartbeatController.HeartbeatType.NONE, Duration.ZERO);
        } else {
            session.setSessionHeartbeat(SessionHeartbeatController.HeartbeatType.IGNORE, effectiveKeepAlive);
        }
    }

    /**
     * 解析指定 ID 对应的会话配置
     */
    private SessionConfig resolveSessionById(String sessionId) {
        if (sessionId == null || sessionId.isBlank()) {
            return null;
        }
        if (sessionResolver != null) {
            SessionConfig resolved = sessionResolver.apply(sessionId);
            if (resolved != null) {
                return resolved;
            }
        }
        try {
            SessionRepository repo = sessionRepository != null ? sessionRepository : AppContext.getService(SessionRepository.class);
            if (repo != null) {
                Optional<SessionConfig> opt = repo.findById(sessionId);
                if (opt.isPresent()) {
                    return opt.get();
                }
            }
        } catch (Exception e) {
            log.debug("从 SessionRepository 读取会话配置失败: {}", e.getMessage());
        }
        return null;
    }

    /**
     * 启动会话配置中勾选了自动启动的所有端口转发规则
     */
    private void startAutoPortForwardings(SessionConfig config) {
        if (config == null || config.getPortForwardRules().isEmpty()) {
            return;
        }
        for (PortForwardRule rule : config.getPortForwardRules()) {
            if (rule != null && rule.isAutoStart()) {
                try {
                    startPortForwarding(rule);
                } catch (Exception e) {
                    log.warn("Failed to auto-start port forwarding rule [{}] ({}): {}",
                            rule.getName(), rule.toSummaryString(), e.getMessage());
                }
            }
        }
    }

    /**
     * 启动指定的 SSH 端口转发隧道（支持 -L 本地转发、-R 远程转发、-D 动态 SOCKS5 代理）
     *
     * @param rule 端口转发规则
     * @return 实际绑定生效的套接字地址
     * @throws IOException 当会话未连接或端口绑定失败时抛出
     */
    public SshdSocketAddress startPortForwarding(PortForwardRule rule) throws IOException {
        if (rule == null) {
            throw new IllegalArgumentException("PortForwardRule cannot be null");
        }
        portForwardLock.lock();
        try {
            ClientSession currentSession = this.session;
            if (currentSession == null || !currentSession.isOpen()) {
                throw new IOException("SSH Session is not active.");
            }
            // 若同一规则已处于运行态，先停止旧隧道
            if (activePortForwards.containsKey(rule.getId())) {
                stopPortForwardingInternal(rule.getId());
            }

            SshdSocketAddress bound;
            PortForwardRule.ForwardType type = rule.getEffectiveType();
            if (type == PortForwardRule.ForwardType.REMOTE) {
                SshdSocketAddress remoteBind = new SshdSocketAddress(rule.getEffectiveBindHost(), rule.getBindPort());
                SshdSocketAddress localTarget = new SshdSocketAddress(rule.getEffectiveTargetHost(), rule.getTargetPort());
                bound = currentSession.startRemotePortForwarding(remoteBind, localTarget);
            } else if (type == PortForwardRule.ForwardType.DYNAMIC) {
                SshdSocketAddress localBind = new SshdSocketAddress(rule.getEffectiveBindHost(), rule.getBindPort());
                bound = currentSession.startDynamicPortForwarding(localBind);
            } else {
                SshdSocketAddress localBind = new SshdSocketAddress(rule.getEffectiveBindHost(), rule.getBindPort());
                SshdSocketAddress remoteTarget = new SshdSocketAddress(rule.getEffectiveTargetHost(), rule.getTargetPort());
                bound = currentSession.startLocalPortForwarding(localBind, remoteTarget);
            }

            activePortForwards.put(rule.getId(), new ActivePortForward(rule.copy(), bound));
            log.info("Started SSH port forwarding [{}]: {} (bound: {})", rule.getName(), rule.toSummaryString(), bound);
            return bound;
        } finally {
            portForwardLock.unlock();
        }
    }

    /**
     * 停止指定规则 ID 的 SSH 端口转发隧道
     *
     * @param ruleId 规则唯一 ID
     */
    public void stopPortForwarding(String ruleId) throws IOException {
        if (ruleId == null) {
            return;
        }
        portForwardLock.lock();
        try {
            stopPortForwardingInternal(ruleId);
        } finally {
            portForwardLock.unlock();
        }
    }

    private void stopPortForwardingInternal(String ruleId) throws IOException {
        ActivePortForward active = activePortForwards.remove(ruleId);
        if (active == null) {
            return;
        }
        ClientSession currentSession = this.session;
        if (currentSession != null && currentSession.isOpen() && active.getBoundAddress() != null) {
            PortForwardRule.ForwardType type = active.getRule().getEffectiveType();
            if (type == PortForwardRule.ForwardType.REMOTE) {
                currentSession.stopRemotePortForwarding(active.getBoundAddress());
            } else if (type == PortForwardRule.ForwardType.DYNAMIC) {
                currentSession.stopDynamicPortForwarding(active.getBoundAddress());
            } else {
                currentSession.stopLocalPortForwarding(active.getBoundAddress());
            }
        }
        log.info("Stopped SSH port forwarding [{}]: {}", active.getRule().getName(), active.getRule().toSummaryString());
    }

    /**
     * 停止当前会话下所有已激活的端口转发隧道
     */
    public void stopAllPortForwardings() {
        portForwardLock.lock();
        try {
            List<String> ids = new ArrayList<>(activePortForwards.keySet());
            for (String id : ids) {
                try {
                    stopPortForwardingInternal(id);
                } catch (Exception e) {
                    log.debug("Ignored error stopping port forwarding {}: {}", id, e.getMessage());
                }
            }
            activePortForwards.clear();
        } finally {
            portForwardLock.unlock();
        }
    }

    /**
     * 判断指定规则 ID 的端口转发隧道是否正在运行
     */
    public boolean isPortForwardingActive(String ruleId) {
        return ruleId != null && activePortForwards.containsKey(ruleId) && isConnected();
    }

    /**
     * 获取指定规则 ID 的活动端口转发详情
     */
    public ActivePortForward getActivePortForward(String ruleId) {
        return ruleId != null ? activePortForwards.get(ruleId) : null;
    }

    /**
     * 获取当前所有已激活的端口转发隧道列表
     */
    public List<ActivePortForward> getActivePortForwards() {
        return new ArrayList<>(activePortForwards.values());
    }

    /**
     * 获取底层前置跳板机服务实例（若无跳板机则返回 null）
     */
    public SshService getJumpSshService() {
        return jumpSshService;
    }

    /**
     * 获取底层跳板机端口转发追踪器（若无跳板机则返回 null）
     */
    public ExplicitPortForwardingTracker getJumpForwardTracker() {
        return jumpForwardTracker;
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
        cleanupJumpAndForwardsAsync();
    }

    /**
     * 利用当前的 SSH 会话创建一个绑定的 SFTP 客户端，用于文件传输和文件树浏览。
     */
    public SftpClient createSftpClient() throws IOException {
        return SftpClientFactory.instance().createSftpClient(session);
    }

    /**
     * 非交互 SSH Exec 通道的 POSIX UTF-8 Locale 自动探测兜底前缀。
     * <p>
     * 仅当远端非登录 Shell 的 {@code LANG}/{@code LC_ALL} 未设置或退化为 {@code C}/{@code POSIX} 时，
     * 按顺序探测远端实际已安装的 UTF-8 Locale（避免触发 {@code setlocale} 警告），并清理临时变量保证前置退出码恒为 0，
     * 从根源避免达梦安装包（{@code DMInstall.bin}）等内嵌 JRE/CLI 工具在 US-ASCII 环境下输出 {@code \uFFFD} 乱码。
     */
    private static final String UTF8_LOCALE_PROLOGUE =
            "if [ -z \"${LC_ALL:-}\" ] && { [ -z \"${LANG:-}\" ] || [ \"${LANG:-}\" = \"C\" ] || [ \"${LANG:-}\" = \"POSIX\" ]; }; then "
                    + "for _bovini_loc in zh_CN.UTF-8 zh_CN.utf8 en_US.UTF-8 en_US.utf8 C.UTF-8 C.utf8; do "
                    + "if locale -a 2>/dev/null | grep -Fxq \"$_bovini_loc\"; then export LANG=\"$_bovini_loc\" LC_CTYPE=\"$_bovini_loc\"; break; fi; "
                    + "done; unset _bovini_loc; fi\n";

    private static final Charset GB18030_CHARSET = Charset.forName("GB18030");
    private static final int DEFAULT_SYNC_EXEC_TIMEOUT_SECONDS = 300;

    /**
     * 为非交互 SSH Exec 命令注入无害的 POSIX UTF-8 Locale 兜底探针。
     */
    public static String prepareUtf8ExecCommand(String command) {
        if (command == null || command.isBlank()) {
            return command != null ? command : "";
        }
        String trimmedLeft = command.stripLeading();
        if (trimmedLeft.startsWith("#!")) {
            return command;
        }
        return UTF8_LOCALE_PROLOGUE + command;
    }

    /**
     * 智能解码远端命令返回的原始字节流：
     * 优先执行严格 UTF-8 解码；若检测到非法 UTF-8 字节序列（如远端输出 GBK / GB18030 中文），
     * 自动回退至 GB18030 解码，杜绝中文输出变为 {@code \uFFFD} 乱码。
     */
    public static String decodeRemoteOutput(byte[] rawBytes) {
        if (rawBytes == null || rawBytes.length == 0) {
            return "";
        }
        // 1. 快速路径：严格 UTF-8 校验解码
        try {
            CharsetDecoder utf8Strict = StandardCharsets.UTF_8.newDecoder()
                    .onMalformedInput(CodingErrorAction.REPORT)
                    .onUnmappableCharacter(CodingErrorAction.REPORT);
            return utf8Strict.decode(ByteBuffer.wrap(rawBytes)).toString();
        } catch (CharacterCodingException ignored) {
        }

        // 2. 自动回退：严格 GB18030（完整超集，兼容 GBK 与 GB2312）
        try {
            CharsetDecoder gbStrict = GB18030_CHARSET.newDecoder()
                    .onMalformedInput(CodingErrorAction.REPORT)
                    .onUnmappableCharacter(CodingErrorAction.REPORT);
            return gbStrict.decode(ByteBuffer.wrap(rawBytes)).toString();
        } catch (CharacterCodingException ignored) {
        }

        // 3. 混合或边界截断兜底：比较宽容解码后的替代字符数量，取乱码更少者
        String utf8Lenient = new String(rawBytes, StandardCharsets.UTF_8);
        String gbLenient = new String(rawBytes, GB18030_CHARSET);
        return countReplacementChars(gbLenient) < countReplacementChars(utf8Lenient)
                ? gbLenient
                : utf8Lenient;
    }

    private static int countReplacementChars(String s) {
        int count = 0;
        for (int i = 0; i < s.length(); i++) {
            if (s.charAt(i) == '\uFFFD') {
                count++;
            }
        }
        return count;
    }

    /**
     * 同步执行一条远程 Bash 命令，并返回执行结果字符串。
     * <p>
     * 通过非交互 {@code ChannelExec} 自动注入 UTF-8 Locale 兜底探针，并对输出字节流执行
     * UTF-8 / GB18030 自适应解码与 4 MB 内存安全限流。
     *
     * @param command 要执行的命令
     * @return 远端执行的输出字符串
     * @throws IOException 如果网络异常或命令执行失败
     */
    public String executeRemoteCommand(String command) throws IOException {
        if (session == null || session.isClosed()) {
            throw new IOException("SSH Session is not active.");
        }
        String effectiveCmd = prepareUtf8ExecCommand(command);
        try (ChannelExec channel = session.createExecChannel(effectiveCmd)) {
            BoundedOutputStream out = new BoundedOutputStream(MAX_REMOTE_EXEC_OUTPUT_BYTES);
            BoundedOutputStream err = new BoundedOutputStream(MAX_REMOTE_EXEC_OUTPUT_BYTES);
            channel.setOut(out);
            channel.setErr(err);
            channel.open().verify(10, TimeUnit.SECONDS);
            Set<ClientChannelEvent> events = channel.waitFor(
                    EnumSet.of(ClientChannelEvent.CLOSED),
                    TimeUnit.SECONDS.toMillis(DEFAULT_SYNC_EXEC_TIMEOUT_SECONDS)
            );
            if (events.contains(ClientChannelEvent.TIMEOUT)) {
                throw new IOException("Remote command execution timed out (" + DEFAULT_SYNC_EXEC_TIMEOUT_SECONDS + "s)");
            }
            String outText = out.toDecodedString();
            if (out.isTruncated()) {
                outText = outText + "\n... [output truncated: exceeded " + (MAX_REMOTE_EXEC_OUTPUT_BYTES / (1024 * 1024)) + " MB safety limit]";
            }
            String errText = err.toDecodedString();
            if (!errText.isBlank()) {
                if (outText.isBlank()) {
                    throw new IOException(errText.trim());
                }
                return outText + (outText.endsWith("\n") ? "" : "\n") + errText;
            }
            return outText;
        }
    }

    /**
     * 单次远端命令执行允许缓存在内存中的最大输出字节数（4 MB），超出部分自动丢弃并附加截断提示，
     * 防止远端命令产生海量输出在超时前击穿 JVM 堆内存。
     */
    public static final int MAX_REMOTE_EXEC_OUTPUT_BYTES = 4 * 1024 * 1024;

    /**
     * 可取消 SSH 后台命令执行结果（分离 stdout/stderr、保留真实退出码并标识超时/取消/截断状态）。
     *
     * @param exitCode  远端进程退出码（超时或取消时为 -1）
     * @param stdout    标准输出内容
     * @param stderr    标准错误内容
     * @param timedOut  是否因达到超时上限被主动强杀关闭通道
     * @param cancelled 是否因外部取消令牌被主动关闭通道
     * @param truncated stdout 或 stderr 是否触发 4 MB 内存安全上限截断
     */
    public record CancellableExecResult(
            int exitCode,
            String stdout,
            String stderr,
            boolean timedOut,
            boolean cancelled,
            boolean truncated
    ) {
    }

    /**
     * 在独立 SSH {@code exec} 通道中执行命令，支持超时即刻强制关闭通道、协作取消、分离采集 stdout/stderr 与返回真实退出码。
     *
     * @param command          要执行的远端命令
     * @param timeoutSeconds   超时秒数（有效范围 1~300）
     * @param isCancelled      可选的取消状态查询器
     * @param onCancelRegister 可选的取消回调注册器（触发时立即关闭底层 ChannelExec 释放远端与本地资源）
     * @return 结构化执行结果
     * @throws IOException 当 SSH 会话未连接或通道打开失败时抛出
     */
    public CancellableExecResult executeRemoteCommandCancellable(String command,
                                                                 int timeoutSeconds,
                                                                 BooleanSupplier isCancelled,
                                                                 Consumer<Runnable> onCancelRegister) throws IOException {
        if (session == null || !session.isOpen()) {
            throw new IOException("SSH Session is not active.");
        }
        if (isCancelled != null && isCancelled.getAsBoolean()) {
            return new CancellableExecResult(-1, "", "", false, true, false);
        }
        int effectiveTimeout = Math.clamp(timeoutSeconds > 0 ? timeoutSeconds : 30, 1, 300);
        String effectiveCmd = prepareUtf8ExecCommand(command);
        try (ChannelExec channel = session.createExecChannel(effectiveCmd)) {
            BoundedOutputStream out = new BoundedOutputStream(MAX_REMOTE_EXEC_OUTPUT_BYTES);
            BoundedOutputStream err = new BoundedOutputStream(MAX_REMOTE_EXEC_OUTPUT_BYTES);
            channel.setOut(out);
            channel.setErr(err);
            if (onCancelRegister != null) {
                onCancelRegister.accept(() -> channel.close(true));
            }
            if (isCancelled != null && isCancelled.getAsBoolean()) {
                channel.close(true);
                return new CancellableExecResult(-1, "", "", false, true, false);
            }
            channel.open().verify(Math.min(10, effectiveTimeout), TimeUnit.SECONDS);
            Set<ClientChannelEvent> events = channel.waitFor(
                    EnumSet.of(ClientChannelEvent.CLOSED),
                    TimeUnit.SECONDS.toMillis(effectiveTimeout)
            );
            boolean cancelled = isCancelled != null && isCancelled.getAsBoolean();
            boolean timedOut = !cancelled && events.contains(ClientChannelEvent.TIMEOUT);
            if (timedOut || cancelled) {
                channel.close(true);
            }
            Integer exitStatus = channel.getExitStatus();
            int exitCode = (timedOut || cancelled) ? -1 : (exitStatus != null ? exitStatus : 0);
            String outText = out.toDecodedString();
            String errText = err.toDecodedString();
            boolean truncated = out.isTruncated() || err.isTruncated();
            return new CancellableExecResult(exitCode, outText, errText, timedOut, cancelled, truncated);
        }
    }

    /**
     * 在独立 SSH {@code exec} 通道中流式执行长耗时或持续追踪命令（如构建编译、{@code tail -f}、{@code kubectl logs -f}），
     * 每收到输出分片即回调 {@code onOutputChunk}，支持通过取消回调即时关闭远端通道。
     *
     * @param command          要执行的远端命令
     * @param onOutputChunk    实时输出分片回调（合并 stdout 与 stderr）
     * @param isCancelled      取消状态查询器
     * @param onCancelRegister 取消清理回调注册器
     * @return 进程最终退出码（被主动取消时返回 -1）
     * @throws IOException 当 SSH 会话未连接或通道打开失败时抛出
     */
    public int executeRemoteCommandStreaming(String command,
                                             Consumer<String> onOutputChunk,
                                             BooleanSupplier isCancelled,
                                             Consumer<Runnable> onCancelRegister) throws IOException {
        if (session == null || !session.isOpen()) {
            throw new IOException("SSH Session is not active.");
        }
        if (isCancelled != null && isCancelled.getAsBoolean()) {
            return -1;
        }
        String effectiveCmd = prepareUtf8ExecCommand(command);
        try (ChannelExec channel = session.createExecChannel(effectiveCmd)) {
            OutputStream streamSink = new OutputStream() {
                @Override
                public void write(int b) {
                    if (onOutputChunk != null) {
                        onOutputChunk.accept(new String(new byte[]{(byte) b}, StandardCharsets.UTF_8));
                    }
                }

                @Override
                public void write(byte[] b, int off, int len) {
                    if (onOutputChunk != null && b != null && len > 0) {
                        onOutputChunk.accept(new String(b, off, len, StandardCharsets.UTF_8));
                    }
                }
            };
            channel.setOut(streamSink);
            channel.setErr(streamSink);
            if (onCancelRegister != null) {
                onCancelRegister.accept(() -> channel.close(true));
            }
            if (isCancelled != null && isCancelled.getAsBoolean()) {
                channel.close(true);
                return -1;
            }
            channel.open().verify(10, TimeUnit.SECONDS);
            channel.waitFor(EnumSet.of(ClientChannelEvent.CLOSED), 0L);
            if (isCancelled != null && isCancelled.getAsBoolean()) {
                return -1;
            }
            Integer exitStatus = channel.getExitStatus();
            return exitStatus != null ? exitStatus : 0;
        }
    }

    /**
     * 远程执行一条 Bash 命令，并同时获取输出与退出码。
     *
     * @param command        要执行的命令
     * @param timeoutSeconds 超时限制（秒）
     * @return 远端执行的输出与退出状态码
     * @throws IOException 如果网络异常或会话已断开
     */
    public RemoteExecResult executeRemoteCommandWithExitCode(String command, int timeoutSeconds) throws IOException {
        if (session == null || !session.isOpen()) {
            throw new IOException("SSH Session is not active.");
        }
        int effectiveTimeout = timeoutSeconds > 0 ? timeoutSeconds : 60;
        String effectiveCmd = prepareUtf8ExecCommand(command);
        try (ChannelExec channel = session.createExecChannel(effectiveCmd)) {
            BoundedOutputStream out = new BoundedOutputStream(MAX_REMOTE_EXEC_OUTPUT_BYTES);
            channel.setOut(out);
            channel.setErr(out);
            channel.open().verify(Math.min(10, effectiveTimeout), TimeUnit.SECONDS);
            Set<ClientChannelEvent> events = channel.waitFor(
                    EnumSet.of(ClientChannelEvent.CLOSED),
                    TimeUnit.SECONDS.toMillis(effectiveTimeout)
            );
            if (events.contains(ClientChannelEvent.TIMEOUT)) {
                return new RemoteExecResult(-1, "执行超时 (" + effectiveTimeout + "s)");
            }
            Integer exitStatus = channel.getExitStatus();
            int exitCode = (exitStatus != null) ? exitStatus : 0;
            String text = out.toDecodedString().trim();
            if (out.isTruncated()) {
                text = text + "\n... [output truncated: exceeded " + (MAX_REMOTE_EXEC_OUTPUT_BYTES / (1024 * 1024)) + " MB safety limit]";
            }
            return new RemoteExecResult(exitCode, text);
        }
    }

    /**
     * 内存有界输出流：达到上限后静默丢弃后续字节以保持通道不阻塞，同时杜绝无限扩容导致 OOM。
     */
    private static final class BoundedOutputStream extends OutputStream {
        private final ByteArrayOutputStream delegate = new ByteArrayOutputStream(4096);
        private final ReentrantLock lock = new ReentrantLock();
        private final int maxBytes;
        private boolean truncated = false;

        BoundedOutputStream(int maxBytes) {
            this.maxBytes = maxBytes;
        }

        @Override
        public void write(int b) {
            lock.lock();
            try {
                if (delegate.size() < maxBytes) {
                    delegate.write(b);
                } else {
                    truncated = true;
                }
            } finally {
                lock.unlock();
            }
        }

        @Override
        public void write(byte[] b, int off, int len) {
            if (b == null || len <= 0) {
                return;
            }
            lock.lock();
            try {
                int remaining = maxBytes - delegate.size();
                if (remaining <= 0) {
                    truncated = true;
                    return;
                }
                int toWrite = Math.min(len, remaining);
                delegate.write(b, off, toWrite);
                if (toWrite < len) {
                    truncated = true;
                }
            } finally {
                lock.unlock();
            }
        }

        boolean isTruncated() {
            lock.lock();
            try {
                return truncated;
            } finally {
                lock.unlock();
            }
        }

        String toDecodedString() {
            lock.lock();
            try {
                return decodeRemoteOutput(delegate.toByteArray());
            } finally {
                lock.unlock();
            }
        }
    }

    /**
     * 远程执行结果封装结构体
     */
    public record RemoteExecResult(int exitCode, String output) {
    }

    private void cleanupJumpAndForwardsSync() {
        activePortForwards.clear();
        ClientSession s = this.session;
        this.session = null;
        if (s != null) {
            try {
                s.close(true);
            } catch (Exception e) {
                log.debug("关闭 ClientSession 异常: {}", e.getMessage());
            }
        }
        ExplicitPortForwardingTracker tracker = this.jumpForwardTracker;
        this.jumpForwardTracker = null;
        if (tracker != null) {
            try {
                tracker.close();
            } catch (Exception e) {
                log.debug("关闭 jumpForwardTracker 异常: {}", e.getMessage());
            }
        }
        SshService jump = this.jumpSshService;
        this.jumpSshService = null;
        if (jump != null) {
            try {
                jump.disconnect();
            } catch (Exception e) {
                log.debug("关闭 jumpSshService 异常: {}", e.getMessage());
            }
        }
    }

    private void cleanupJumpAndForwardsAsync() {
        activePortForwards.clear();
        ExplicitPortForwardingTracker tracker = this.jumpForwardTracker;
        this.jumpForwardTracker = null;
        SshService jump = this.jumpSshService;
        this.jumpSshService = null;
        if (tracker == null && jump == null) {
            return;
        }
        Runnable task = () -> {
            if (tracker != null) {
                try {
                    tracker.close();
                } catch (Exception e) {
                    log.debug("异步关闭 jumpForwardTracker 异常: {}", e.getMessage());
                }
            }
            if (jump != null) {
                try {
                    jump.disconnect();
                } catch (Exception e) {
                    log.debug("异步关闭 jumpSshService 异常: {}", e.getMessage());
                }
            }
        };
        if (AppExecutors.isShuttingDown()) {
            task.run();
        } else {
            try {
                AppExecutors.sshVirtualExecutor().execute(task);
            } catch (RuntimeException e) {
                log.debug("调度异步跳板机清理异常，降级同步执行: {}", e.getMessage());
                task.run();
            }
        }
    }

    /**
     * 安全断开当前会话连接并释放关联的通道资源（异步非阻塞执行，保障 UI 线程流畅响应）。
     */
    public void disconnect() {
        manualDisconnect = true;
        activePortForwards.clear();
        ClientSession currentSession = this.session;
        this.session = null;
        ExplicitPortForwardingTracker tracker = this.jumpForwardTracker;
        this.jumpForwardTracker = null;
        SshService jump = this.jumpSshService;
        this.jumpSshService = null;

        Runnable closeTask = () -> {
            if (currentSession != null && !currentSession.isClosed()) {
                try {
                    currentSession.close(true);
                } catch (Exception e) {
                    log.error("Failed to close SSH session: {}", e.getMessage(), e);
                }
            }
            if (tracker != null) {
                try {
                    tracker.close();
                } catch (Exception e) {
                    log.debug("关闭 jumpForwardTracker 异常: {}", e.getMessage());
                }
            }
            if (jump != null) {
                try {
                    jump.disconnect();
                } catch (Exception e) {
                    log.debug("关闭 jumpSshService 异常: {}", e.getMessage());
                }
            }
        };

        if (AppExecutors.isShuttingDown()) {
            closeTask.run();
        } else {
            try {
                AppExecutors.sshVirtualExecutor().execute(closeTask);
            } catch (RuntimeException ex) {
                log.debug("调度关闭 SSH 会话异常，降级同步执行: {}", ex.getMessage());
                closeTask.run();
            }
        }
    }

    /**
     * 判断异常原因链中是否包含 SSH 主机公钥校验不通过或指纹不匹配错误。
     */
    private boolean isHostKeyMismatch(Throwable t) {
        Throwable curr = t;
        while (curr != null) {
            String msg = curr.getMessage();
            if (msg != null && (
                    msg.contains("Server key did not validate") ||
                    msg.contains("HOST_KEY_NOT_VERIFIABLE") ||
                    msg.contains("Host key verification failed") ||
                    msg.contains("mismatched keys")
            )) {
                return true;
            }
            curr = curr.getCause();
        }
        return false;
    }

    /**
     * 判断异常原因链中是否属于超时异常（区分「网络/认证握手超时」与「凭据错误」）。
     */
    public static boolean isTimeoutException(Throwable t) {
        Throwable curr = t;
        while (curr != null) {
            if (curr instanceof TimeoutException || curr instanceof SocketTimeoutException) {
                return true;
            }
            String msg = curr.getMessage();
            if (msg != null) {
                String lower = msg.toLowerCase(Locale.ROOT);
                if (lower.contains("timed out") || lower.contains("within specified timeout")) {
                    return true;
                }
            }
            curr = curr.getCause();
        }
        return false;
    }

    private static void closeSessionSilently(ClientSession target) {
        if (target == null || target.isClosed()) {
            return;
        }
        try {
            target.close(true);
        } catch (Throwable ignored) {
        }
    }
}
