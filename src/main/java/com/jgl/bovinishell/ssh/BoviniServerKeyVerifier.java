package com.jgl.bovinishell.ssh;

import com.jgl.bovinishell.config.AppConfig;
import com.jgl.bovinishell.core.AppContext;
import com.jgl.bovinishell.repository.ConfigRepository;
import com.jgl.bovinishell.ui.dialog.HostKeyMismatchDialog;
import org.apache.sshd.client.config.hosts.KnownHostEntry;
import org.apache.sshd.client.keyverifier.AcceptAllServerKeyVerifier;
import org.apache.sshd.client.keyverifier.DefaultKnownHostsServerKeyVerifier;
import org.apache.sshd.client.keyverifier.ServerKeyVerifier;
import org.apache.sshd.client.session.ClientSession;
import org.apache.sshd.common.config.keys.KeyUtils;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.awt.GraphicsEnvironment;
import java.net.SocketAddress;
import java.nio.file.Path;
import java.security.PublicKey;

/**
 * 工业级 SSH 主机公钥校验器 (BoviniServerKeyVerifier)。
 * <p>
 * 核心特性：
 * <ul>
 *   <li><b>TOFU (Trust On First Use) 机制</b>：首次连接的目标服务器公钥自动记录至本地 {@code ~/.ssh/known_hosts}；</li>
 *   <li><b>多级策略治理</b>：支持 {@code PROMPT}（默认弹窗确认）、{@code AUTO_ACCEPT}（自动接受更新）、
 *       {@code STRICT}（严格阻断）、{@code OFF}（跳过校验）等安全策略；</li>
 *   <li><b>交互式公钥变更处理</b>：在公钥发生变更（可能系统重装或遭遇中间人 MITM）时，智能调起
 *       {@link HostKeyMismatchDialog} 提示新旧指纹，并在用户授权后自动更新持久化 known_hosts 文件；</li>
 *   <li><b>无头与测试环境自适应</b>：在 Headless 模式或单测中安全降级，避免任何 UI 线程挂起或死锁。</li>
 * </ul>
 */
public class BoviniServerKeyVerifier extends DefaultKnownHostsServerKeyVerifier {
    private static final Logger log = LoggerFactory.getLogger(BoviniServerKeyVerifier.class);

    public static final String POLICY_PROMPT = "PROMPT";
    public static final String POLICY_AUTO_ACCEPT = "AUTO_ACCEPT";
    public static final String POLICY_STRICT = "STRICT";
    public static final String POLICY_OFF = "OFF";

    @FunctionalInterface
    public interface MismatchPromptHandler {
        boolean prompt(String host, String expectedType, String expectedFp, String actualType, String actualFp);
    }

    private static volatile MismatchPromptHandler testPromptHandler;

    public static void setTestPromptHandler(MismatchPromptHandler handler) {
        testPromptHandler = handler;
    }

    /**
     * 默认构造器：使用全局标准的 {@code ~/.ssh/known_hosts} 文件与宽松的首次信任委托器。
     */
    public BoviniServerKeyVerifier() {
        super(AcceptAllServerKeyVerifier.INSTANCE, false);
    }

    /**
     * 单元测试与定制路径构造器。
     *
     * @param delegate       未知主机的备用委托校验器
     * @param strict         是否严格校验文件系统权限
     * @param knownHostsFile 自定义 known_hosts 文件路径
     */
    public BoviniServerKeyVerifier(ServerKeyVerifier delegate, boolean strict, Path knownHostsFile) {
        super(delegate, strict, knownHostsFile);
    }

    @Override
    public boolean verifyServerKey(ClientSession clientSession, SocketAddress remoteAddress, PublicKey serverKey) {
        String policy = getEffectivePolicy();
        if (POLICY_OFF.equalsIgnoreCase(policy)) {
            log.debug("当前主机公钥策略为 OFF，已完全跳过公钥校验 (StrictHostKeyChecking=no): {}", remoteAddress);
            return true;
        }
        return super.verifyServerKey(clientSession, remoteAddress, serverKey);
    }

    @Override
    public boolean acceptModifiedServerKey(
            ClientSession clientSession,
            SocketAddress remoteAddress,
            KnownHostEntry entry,
            PublicKey expected,
            PublicKey actual) throws Exception {

        String expectedType = KeyUtils.getKeyType(expected);
        String expectedFingerprint = KeyUtils.getFingerPrint(expected);
        String actualType = KeyUtils.getKeyType(actual);
        String actualFingerprint = KeyUtils.getFingerPrint(actual);

        log.warn("检测到目标主机公钥与本地 known_hosts 记录不匹配 [{}]: entry={}, expected={}-{}, actual={}-{}",
                remoteAddress, entry != null ? entry.getConfigLine() : "null",
                expectedType, expectedFingerprint, actualType, actualFingerprint);

        String policy = getEffectivePolicy();
        if (POLICY_OFF.equalsIgnoreCase(policy) || POLICY_AUTO_ACCEPT.equalsIgnoreCase(policy)) {
            log.info("主机公钥策略为 {}，已自动信任并更新主机公钥: {}", policy, remoteAddress);
            return true;
        }

        if (POLICY_STRICT.equalsIgnoreCase(policy)) {
            log.warn("主机公钥策略为 STRICT，已按严格安全模式直接拒绝变更的主机公钥: {}", remoteAddress);
            return false;
        }

        String hostStr = formatHostAddress(remoteAddress);

        // PROMPT 模式（默认）：优先检查是否有测试注入处理器，用于单测模拟用户点击确认/取消
        if (testPromptHandler != null) {
            return testPromptHandler.prompt(hostStr, expectedType, expectedFingerprint, actualType, actualFingerprint);
        }

        // 若处于无头运行环境或自动化测试模式，禁止弹出阻塞式模态弹窗，直接按安全策略拒绝连接
        if (GraphicsEnvironment.isHeadless() || Boolean.getBoolean("bovinishell.test.mode")) {
            log.warn("当前处于无头 (Headless) 或测试运行环境，无法显示公钥变更确认弹窗，按安全策略拒绝连接: {}", remoteAddress);
            return false;
        }

        boolean accepted = HostKeyMismatchDialog.promptForMismatch(
                hostStr,
                expectedType, expectedFingerprint,
                actualType, actualFingerprint
        );

        if (accepted) {
            log.info("用户已明确授权信任并更新目标主机公钥: host={}, newKey={}-{}",
                    hostStr, actualType, actualFingerprint);
            return true;
        } else {
            log.warn("用户已拒绝信任或取消了目标主机公钥更新: host={}", hostStr);
            return false;
        }
    }

    private String formatHostAddress(SocketAddress remoteAddress) {
        if (remoteAddress == null) {
            return "unknown";
        }
        String s = remoteAddress.toString();
        if (s.startsWith("/")) {
            s = s.substring(1);
        }
        return s;
    }

    /**
     * 读取系统当前生效的主机公钥策略，优先从 {@link ConfigRepository} 加载。
     */
    protected String getEffectivePolicy() {
        try {
            ConfigRepository repo = AppContext.getService(ConfigRepository.class);
            if (repo != null) {
                AppConfig config = repo.loadConfig();
                if (config != null && config.getSshHostKeyPolicy() != null) {
                    return config.getSshHostKeyPolicy();
                }
            }
        } catch (Throwable t) {
            log.trace("读取主机公钥策略异常: {}", t.getMessage());
        }
        return POLICY_PROMPT;
    }
}
