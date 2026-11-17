package com.jgl.bovinishell.ssh;

import com.google.inject.AbstractModule;
import com.google.inject.Guice;
import com.google.inject.Injector;
import com.jgl.bovinishell.config.AppConfig;
import com.jgl.bovinishell.core.AppContext;
import com.jgl.bovinishell.exception.ErrorCode;
import com.jgl.bovinishell.exception.ServerException;
import com.jgl.bovinishell.repository.ConfigRepository;
import com.jgl.bovinishell.ui.dialog.settings.TerminalConnectionSettingsPanel;
import org.apache.sshd.client.config.hosts.KnownHostEntry;
import org.apache.sshd.client.keyverifier.AcceptAllServerKeyVerifier;
import org.apache.sshd.client.keyverifier.ServerKeyVerifier;
import org.apache.sshd.client.session.ClientSession;
import org.apache.sshd.common.SshException;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.lang.reflect.Method;
import java.net.InetSocketAddress;
import java.net.SocketAddress;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.KeyPair;
import java.security.KeyPairGenerator;
import java.security.PublicKey;
import java.util.concurrent.atomic.AtomicReference;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * SSH 主机公钥校验器 (BoviniServerKeyVerifier) 与安全策略单元测试。
 */
class BoviniServerKeyVerifierTest {

    @TempDir
    Path tempDir;

    private Path knownHostsFile;
    private PublicKey keyA;
    private PublicKey keyB;

    @BeforeEach
    void setUp() throws Exception {
        knownHostsFile = tempDir.resolve("known_hosts");
        Files.writeString(knownHostsFile, "");

        KeyPairGenerator kpg = KeyPairGenerator.getInstance("RSA");
        kpg.initialize(2048);
        KeyPair kpA = kpg.generateKeyPair();
        KeyPair kpB = kpg.generateKeyPair();
        keyA = kpA.getPublic();
        keyB = kpB.getPublic();
    }

    @AfterEach
    void tearDown() {
        BoviniServerKeyVerifier.setTestPromptHandler(null);
        AppContext.shutdown();
    }

    private void mockConfigPolicy(String policy) {
        ConfigRepository mockRepo = new ConfigRepository() {
            private final AppConfig config = new AppConfig();
            {
                config.setSshHostKeyPolicy(policy);
            }
            @Override
            public AppConfig loadConfig() {
                return config;
            }
            @Override
            public void saveConfig(AppConfig c) {
            }
        };
        Injector testInjector = Guice.createInjector(new AbstractModule() {
            @Override
            protected void configure() {
                bind(ConfigRepository.class).toInstance(mockRepo);
            }
        });
        AppContext.setInjectorForTesting(testInjector);
    }

    @Test
    @DisplayName("测试在 OFF 策略下完全跳过公钥校验")
    void testPolicyOffSkipsVerification() {
        mockConfigPolicy(BoviniServerKeyVerifier.POLICY_OFF);

        BoviniServerKeyVerifier verifier = new BoviniServerKeyVerifier(
                AcceptAllServerKeyVerifier.INSTANCE, false, knownHostsFile);

        SocketAddress addr = new InetSocketAddress("47.99.33.228", 22);
        boolean verified = verifier.verifyServerKey(null, addr, keyA);
        assertTrue(verified, "OFF 模式下应跳过主机公钥校验并直接返回 true");
    }

    @Test
    @DisplayName("测试在 AUTO_ACCEPT 策略下自动接受并更新变更的主机公钥")
    void testPolicyAutoAcceptModifiedKey() throws Exception {
        mockConfigPolicy(BoviniServerKeyVerifier.POLICY_AUTO_ACCEPT);

        BoviniServerKeyVerifier verifier = new BoviniServerKeyVerifier(
                AcceptAllServerKeyVerifier.INSTANCE, false, knownHostsFile);

        SocketAddress addr = new InetSocketAddress("47.99.33.228", 22);
        KnownHostEntry entry = new KnownHostEntry();
        entry.setConfigLine("47.99.33.228 ssh-rsa AAAAB3NzaC1yc2EAAAADAQABAAABAQ...");

        boolean accepted = verifier.acceptModifiedServerKey(null, addr, entry, keyA, keyB);
        assertTrue(accepted, "AUTO_ACCEPT 模式下应自动允许接受新公钥");
    }

    @Test
    @DisplayName("测试在 STRICT 策略下直接拒绝变更的主机公钥")
    void testPolicyStrictRejectsModifiedKey() throws Exception {
        mockConfigPolicy(BoviniServerKeyVerifier.POLICY_STRICT);

        BoviniServerKeyVerifier verifier = new BoviniServerKeyVerifier(
                AcceptAllServerKeyVerifier.INSTANCE, false, knownHostsFile);

        SocketAddress addr = new InetSocketAddress("47.99.33.228", 22);
        KnownHostEntry entry = new KnownHostEntry();
        entry.setConfigLine("47.99.33.228 ssh-rsa AAAAB3NzaC1yc2E...");

        boolean accepted = verifier.acceptModifiedServerKey(null, addr, entry, keyA, keyB);
        assertFalse(accepted, "STRICT 模式下必须直接拒绝不匹配的主机公钥");
    }

    @Test
    @DisplayName("测试在 PROMPT 策略下用户确认信任新公钥")
    void testPolicyPromptUserAccepts() throws Exception {
        mockConfigPolicy(BoviniServerKeyVerifier.POLICY_PROMPT);
        AtomicReference<String> promptedHost = new AtomicReference<>();
        BoviniServerKeyVerifier.setTestPromptHandler((host, expType, expFp, actType, actFp) -> {
            promptedHost.set(host);
            return true;
        });

        BoviniServerKeyVerifier verifier = new BoviniServerKeyVerifier(
                AcceptAllServerKeyVerifier.INSTANCE, false, knownHostsFile);

        SocketAddress addr = new InetSocketAddress("47.99.33.228", 22);
        KnownHostEntry entry = new KnownHostEntry();
        entry.setConfigLine("47.99.33.228 ssh-rsa AAAAB3NzaC1yc2E...");

        boolean accepted = verifier.acceptModifiedServerKey(null, addr, entry, keyA, keyB);
        assertTrue(accepted, "用户点击信任并更新时应返回 true");
        assertEquals("47.99.33.228:22", promptedHost.get());
    }

    @Test
    @DisplayName("测试在 PROMPT 策略下用户拒绝信任新公钥")
    void testPolicyPromptUserRejects() throws Exception {
        mockConfigPolicy(BoviniServerKeyVerifier.POLICY_PROMPT);
        BoviniServerKeyVerifier.setTestPromptHandler((host, expType, expFp, actType, actFp) -> false);

        BoviniServerKeyVerifier verifier = new BoviniServerKeyVerifier(
                AcceptAllServerKeyVerifier.INSTANCE, false, knownHostsFile);

        SocketAddress addr = new InetSocketAddress("47.99.33.228", 22);
        KnownHostEntry entry = new KnownHostEntry();
        entry.setConfigLine("47.99.33.228 ssh-rsa AAAAB3NzaC1yc2E...");

        boolean accepted = verifier.acceptModifiedServerKey(null, addr, entry, keyA, keyB);
        assertFalse(accepted, "用户点击取消连接时应返回 false");
    }

    @Test
    @DisplayName("测试 SshService 正确区分 Server key did not validate 并抛出 SERVER_SSH_HOST_KEY_MISMATCH")
    void testSshServiceHostKeyMismatchExceptionClassification() throws Exception {
        SshService service = new SshService();
        Method isMismatchMethod = SshService.class.getDeclaredMethod("isHostKeyMismatch", Throwable.class);
        isMismatchMethod.setAccessible(true);

        // 模拟嵌套的 SSHD 公钥不匹配异常
        SshException causeException = new SshException("Server key did not validate");
        Exception wrapped = new Exception("Handshake failed", causeException);

        boolean isMismatch = (boolean) isMismatchMethod.invoke(service, wrapped);
        assertTrue(isMismatch, "应准确识别 Server key did not validate 异常");

        // 模拟其他无关异常
        Exception other = new Exception("Connection refused");
        boolean notMismatch = (boolean) isMismatchMethod.invoke(service, other);
        assertFalse(notMismatch, "其他无关异常不应被误判为主机公钥校验失败");
    }

    @Test
    @DisplayName("测试 TerminalConnectionSettingsPanel 正确保存与回显主机公钥策略")
    void testSettingsPanelBindsHostKeyPolicy() {
        AppConfig config = new AppConfig();
        config.setSshHostKeyPolicy(BoviniServerKeyVerifier.POLICY_AUTO_ACCEPT);

        TerminalConnectionSettingsPanel panel = new TerminalConnectionSettingsPanel();
        panel.loadFromConfig(config);

        AppConfig targetConfig = new AppConfig();
        panel.applyToConfig(targetConfig);

        assertEquals(BoviniServerKeyVerifier.POLICY_AUTO_ACCEPT, targetConfig.getSshHostKeyPolicy(),
                "SettingsPanel 应正确双向绑定 sshHostKeyPolicy");
    }
}
