package com.jgl.bovinishell.remotedesktop;

import com.jgl.bovinishell.config.SessionConfig;
import com.jgl.bovinishell.core.AppContext;
import com.jgl.bovinishell.repository.SessionRepository;
import com.jgl.bovinishell.ssh.SshService;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.util.List;
import java.util.Objects;
import java.util.function.Function;
import java.util.function.Supplier;

/**
 * 远程桌面（RDP / VNC）伴生 SFTP 通道连接器 (CompanionSftpConnector)。
 * <p>
 * 负责为直连或经跳板机穿透的 RDP / VNC 目标主机建立独立的原型 {@link SshService} 伴生通道（严禁单例复用），
 * 以驱动底部双栏 SFTP 管理器与远程桌面面板的拖拽上传/下载能力。
 */
public class CompanionSftpConnector {

    private static final Logger log = LoggerFactory.getLogger(CompanionSftpConnector.class);

    /**
     * 伴生 SFTP 建连结果载体。
     *
     * @param sshService         已连接的原型 SSH 服务（失败时为 null）
     * @param effectiveSshConfig 实际使用的 SSH 配置（已脱敏展示用途）
     * @param connected          是否建连成功
     * @param failureReason      失败原因（成功时为 null）
     */
    public record CompanionSftpResult(
            SshService sshService,
            SessionConfig effectiveSshConfig,
            boolean connected,
            String failureReason
    ) {
        public static CompanionSftpResult success(SshService sshService, SessionConfig effectiveConfig) {
            return new CompanionSftpResult(sshService, effectiveConfig, true, null);
        }

        public static CompanionSftpResult failure(SessionConfig attemptedConfig, String reason) {
            return new CompanionSftpResult(null, attemptedConfig, false, reason);
        }
    }

    private final Function<String, SessionConfig> sessionLookup;
    private final Supplier<SshService> sshServiceFactory;

    public CompanionSftpConnector() {
        this(null, SshService::new);
    }

    public CompanionSftpConnector(Function<String, SessionConfig> sessionLookup,
                                  Supplier<SshService> sshServiceFactory) {
        this.sessionLookup = sessionLookup;
        this.sshServiceFactory = sshServiceFactory != null ? sshServiceFactory : SshService::new;
    }

    /**
     * 为指定 RDP/VNC 会话推导最终用于建立伴生 SFTP 的 SSH 配置：
     * <ol>
     *   <li>若用户显式绑定了已有 SSH 会话（{@code companionSshSessionId}），优先克隆该 SSH 会话配置；</li>
     *   <li>否则基于当前 RDP/VNC 的目标主机、伴生 SSH 端口（默认 22）、用户名、密码与跳板机链构造目标主机直达 SSH 配置。</li>
     * </ol>
     */
    public SessionConfig resolveCompanionSshConfig(SessionConfig desktopConfig) {
        if (desktopConfig == null) {
            return null;
        }
        if (desktopConfig.hasCompanionSshSession()) {
            SessionConfig linked = findSessionById(desktopConfig.getCompanionSshSessionId());
            if (linked != null && linked.isSsh()) {
                return linked.copy();
            }
            log.debug("Linked companion SSH session [{}] not found or not SSH, falling back to derived config",
                    desktopConfig.getCompanionSshSessionId());
        }

        String host = desktopConfig.getHost() != null ? desktopConfig.getHost().trim() : "";
        if (host.isEmpty()) {
            return null;
        }
        SessionConfig derived = new SessionConfig();
        derived.setProtocol(SessionConfig.PROTOCOL_SSH);
        derived.setName(desktopConfig.getDisplayName() + " (SFTP)");
        derived.setHost(host);
        derived.setPort(desktopConfig.getCompanionSshPort());
        derived.setUsername(desktopConfig.getUsername());
        derived.setPassword(desktopConfig.getPassword());
        if (desktopConfig.hasJumpHost()) {
            derived.setJumpSessionId(desktopConfig.getJumpSessionId());
        }
        return derived;
    }

    /**
     * 尝试同步建立伴生 SFTP 通道（调用方必须在虚拟线程中执行，严禁在 Swing EDT 调用）。
     */
    public CompanionSftpResult connect(SessionConfig desktopConfig) {
        SessionConfig sshCfg = resolveCompanionSshConfig(desktopConfig);
        if (sshCfg == null) {
            return CompanionSftpResult.failure(null, "Missing target host for companion SFTP");
        }
        if (sshCfg.getUsername() == null || sshCfg.getUsername().isBlank()) {
            return CompanionSftpResult.failure(sshCfg, "Missing SSH username for companion SFTP");
        }

        SshService sshService = sshServiceFactory.get();
        if (sessionLookup != null) {
            sshService.setSessionResolver(sessionLookup);
        }
        try {
            sshService.connect(sshCfg);
            if (!sshService.isConnected()) {
                closeQuietly(sshService);
                return CompanionSftpResult.failure(sshCfg, "Companion SSH session closed immediately");
            }
            log.info("Established companion SFTP channel for {} [{}] -> {}:{}",
                    desktopConfig.getProtocol(), desktopConfig.getDisplayName(),
                    sshCfg.getHost(), sshCfg.getPort());
            return CompanionSftpResult.success(sshService, sshCfg);
        } catch (Exception ex) {
            closeQuietly(sshService);
            String reason = ex.getMessage() != null ? ex.getMessage() : ex.getClass().getSimpleName();
            log.info("Companion SFTP unavailable for {} [{}] ({}:{}): {}",
                    desktopConfig.getProtocol(), desktopConfig.getDisplayName(),
                    sshCfg.getHost(), sshCfg.getPort(), reason);
            return CompanionSftpResult.failure(sshCfg, reason);
        }
    }

    private SessionConfig findSessionById(String sessionId) {
        if (sessionId == null || sessionId.isBlank()) {
            return null;
        }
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
        } catch (Throwable t) {
            log.debug("Lookup companion SSH session skipped: {}", t.getMessage());
        }
        return null;
    }

    private static void closeQuietly(SshService ssh) {
        if (ssh == null) {
            return;
        }
        try {
            ssh.disconnect();
        } catch (Exception ignored) {
            log.debug("Closing failed companion SshService: {}", ignored.getMessage());
        }
    }
}
