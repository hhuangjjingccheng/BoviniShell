package com.jgl.bovinishell.ssh;

import com.formdev.flatlaf.FlatClientProperties;
import com.jgl.bovinishell.config.I18nKeys;
import com.jgl.bovinishell.config.SessionConfig;
import com.jgl.bovinishell.exception.ServerException;
import com.jgl.bovinishell.infrastructure.storage.JsonFileDataStorageService;
import com.jgl.bovinishell.keymanager.KeyManagerService;
import com.jgl.bovinishell.repository.impl.JsonSessionRepository;
import com.jgl.bovinishell.utils.I18nUtils;
import com.jgl.bovinishell.utils.PasswordCrypto;
import org.apache.sshd.common.config.keys.writer.openssh.OpenSSHKeyEncryptionContext;
import org.apache.sshd.common.config.keys.writer.openssh.OpenSSHKeyPairResourceWriter;
import org.bouncycastle.jce.provider.BouncyCastleProvider;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import javax.swing.JButton;
import javax.swing.JPanel;
import javax.swing.JPasswordField;
import javax.swing.JTextField;
import java.io.OutputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.KeyPair;
import java.security.KeyPairGenerator;
import java.util.List;
import java.util.concurrent.atomic.AtomicInteger;

import static org.junit.jupiter.api.Assertions.*;

/**
 * SSH 加密私钥口令（Passphrase）端到端单元测试。
 * <p>
 * 覆盖真实 bcrypt 加密 OpenSSH Ed25519 私钥加解密、会话口令落盘加密、交互式口令提示与精准错误诊断。
 */
class SshPrivateKeyPassphraseTest {

    @AfterEach
    void tearDown() {
        SshService.setTestPassphrasePrompter(null);
    }

    @Test
    @DisplayName("1. 加密 OpenSSH Ed25519 私钥使用正确口令成功解密，错误或缺失口令给出明确诊断")
    void encryptedEd25519KeyUnlockAndErrorDiagnostics(@TempDir Path tempDir) throws Exception {
        KeyManagerService.ensureEdDSASupport();
        KeyPairGenerator kpg = KeyPairGenerator.getInstance("Ed25519", BouncyCastleProvider.PROVIDER_NAME);
        KeyPair expected = kpg.generateKeyPair();

        Path encryptedKeyPath = tempDir.resolve("id_ed25519_gcp");
        OpenSSHKeyEncryptionContext encCtx = new OpenSSHKeyEncryptionContext();
        encCtx.setCipherName("AES");
        encCtx.setCipherMode("CTR");
        encCtx.setCipherType("256");
        encCtx.setPassword("MySuperSecret#Pass2026");

        try (OutputStream out = Files.newOutputStream(encryptedKeyPath)) {
            OpenSSHKeyPairResourceWriter.INSTANCE.writePrivateKey(expected, "gcp-vm", encCtx, out);
        }

        // 1) 配置正确口令 -> 成功加载出匹配的 Ed25519 KeyPair
        List<KeyPair> loaded = SshService.loadPrivateKeyPairs(null, encryptedKeyPath, "MySuperSecret#Pass2026");
        assertEquals(1, loaded.size());
        assertEquals(expected.getPublic(), loaded.getFirst().getPublic(), "解密出的公钥应与原始 Ed25519 公钥一致");

        // 2) 未配置口令但交互回调提供正确口令 -> 成功解锁
        AtomicInteger promptCalls = new AtomicInteger();
        SshService.setTestPassphrasePrompter(path -> {
            promptCalls.incrementAndGet();
            assertEquals(encryptedKeyPath, path);
            return "MySuperSecret#Pass2026";
        });
        List<KeyPair> loadedInteractive = SshService.loadPrivateKeyPairs(null, encryptedKeyPath, null);
        assertEquals(1, loadedInteractive.size());
        assertEquals(1, promptCalls.get(), "未保存口令时应触发一次交互式口令提示");
        assertEquals(expected.getPublic(), loadedInteractive.getFirst().getPublic());

        // 3) 交互取消 / 无口令 -> 抛出明确缺少口令异常
        SshService.setTestPassphrasePrompter(path -> null);
        ServerException missingEx = assertThrows(ServerException.class,
                () -> SshService.loadPrivateKeyPairs(null, encryptedKeyPath, ""));
        assertEquals(I18nUtils.getString(I18nKeys.SSH_PASSPHRASE_ERR_MISSING), missingEx.getMessage());

        // 4) 错误口令 -> 抛出明确口令错误异常
        SshService.setTestPassphrasePrompter(null);
        ServerException wrongEx = assertThrows(ServerException.class,
                () -> SshService.loadPrivateKeyPairs(null, encryptedKeyPath, "wrong-passphrase"));
        assertEquals(I18nUtils.getString(I18nKeys.SSH_PASSPHRASE_ERR_INVALID), wrongEx.getMessage());
    }

    @Test
    @DisplayName("2. 无口令 OpenSSH Ed25519 私钥直接加载，绝不触发口令弹窗")
    void unencryptedEd25519KeyLoadsWithoutPrompt(@TempDir Path tempDir) throws Exception {
        KeyManagerService.ensureEdDSASupport();
        KeyPairGenerator kpg = KeyPairGenerator.getInstance("Ed25519", BouncyCastleProvider.PROVIDER_NAME);
        KeyPair expected = kpg.generateKeyPair();

        Path plainKeyPath = tempDir.resolve("id_ed25519_plain");
        try (OutputStream out = Files.newOutputStream(plainKeyPath)) {
            OpenSSHKeyPairResourceWriter.INSTANCE.writePrivateKey(expected, "plain", null, out);
        }

        AtomicInteger promptCalls = new AtomicInteger();
        SshService.setTestPassphrasePrompter(path -> {
            promptCalls.incrementAndGet();
            return "should-not-be-called";
        });

        List<KeyPair> loaded = SshService.loadPrivateKeyPairs(null, plainKeyPath, null);
        assertEquals(1, loaded.size());
        assertEquals(expected.getPublic(), loaded.getFirst().getPublic());
        assertEquals(0, promptCalls.get(), "无口令私钥不得触发交互式口令询问");
    }

    @Test
    @DisplayName("3. 缺失私钥文件与 ~ 主目录路径展开处理正确")
    void missingKeyAndTildePathExpansion(@TempDir Path tempDir) {
        Path missing = tempDir.resolve("does_not_exist_key");
        ServerException ex = assertThrows(ServerException.class,
                () -> SshService.loadPrivateKeyPairs(null, missing, null));
        assertTrue(ex.getMessage().contains(missing.toString()));

        Path expanded = SshService.resolvePrivateKeyPath("~/.ssh/id_ed25519_gcp");
        assertTrue(expanded.toString().startsWith(System.getProperty("user.home")));
        assertTrue(expanded.toString().endsWith("id_ed25519_gcp"));
    }

    @Test
    @DisplayName("4. SessionConfig 私钥口令通过 JsonSessionRepository 落盘自动 AES-GCM 加密与读取透明解密")
    void privateKeyPassphraseEncryptedAtRestAndRoundTripped(@TempDir Path tempDir) throws Exception {
        JsonFileDataStorageService storage = new JsonFileDataStorageService(tempDir.toString());
        JsonSessionRepository repo = new JsonSessionRepository(storage, tempDir.toString());

        SessionConfig cfg = new SessionConfig();
        cfg.setName("GCP-VM");
        cfg.setProtocol(SessionConfig.PROTOCOL_SSH);
        cfg.setHost("127.0.0.1");
        cfg.setPort(22);
        cfg.setUsername("gcp-vm");
        cfg.setPrivateKeyPath("/Users/test/.ssh/id_ed25519_gcp");
        cfg.setPrivateKeyPassphrase("TopSecretPassphrase!99");

        // copy() / applyFrom() 保持完整传递
        assertEquals("TopSecretPassphrase!99", cfg.copy().getPrivateKeyPassphrase());
        SessionConfig applied = new SessionConfig();
        applied.applyFrom(cfg);
        assertEquals("TopSecretPassphrase!99", applied.getPrivateKeyPassphrase());

        repo.save(cfg);

        // 校验落盘 JSON 绝不含明文口令且使用 ENC(...) 加密
        String rawJson = Files.readString(tempDir.resolve("sessions.json"), StandardCharsets.UTF_8);
        assertFalse(rawJson.contains("TopSecretPassphrase!99"), "磁盘 sessions.json 严禁出现明文私钥口令");
        assertTrue(rawJson.contains("ENC("), "磁盘 sessions.json 应使用 ENC(...) 密文存储私钥口令");

        // 重新读取后透明还原为明文
        List<SessionConfig> loaded = repo.findAll();
        assertEquals(1, loaded.size());
        assertEquals("TopSecretPassphrase!99", loaded.getFirst().getPrivateKeyPassphrase());

        // 直接持密文的 SessionConfig 调用 getPrivateKeyPassphrase() 也能安全透明解密
        SessionConfig directCipherCfg = new SessionConfig();
        directCipherCfg.setRawPrivateKeyPassphrase(PasswordCrypto.encrypt("DirectCipherPass"));
        assertEquals("DirectCipherPass", directCipherCfg.getPrivateKeyPassphrase());
    }

    @Test
    @DisplayName("5. 私钥口令弹窗输入框高度与标准单行输入框严格一致，不被父容器纵向拉高变形")
    void passphrasePromptInputHeightMatchesStandardFieldAndHasEyeToggle() {
        JPasswordField pwdField = new JPasswordField(24);
        JPanel panel = SshService.createPassphrasePromptPanel("id_ed25519_gcp", pwdField);

        int expectedHeight = Math.max(28, new JTextField().getPreferredSize().height);
        assertEquals(expectedHeight, pwdField.getPreferredSize().height,
                "口令弹窗输入框首选高度应与编辑会话标准输入框一致");
        assertEquals(expectedHeight, pwdField.getMaximumSize().height,
                "口令弹窗输入框最大高度应锁定单行高度");

        // 模拟 JOptionPane 将面板纵向拉高至 200px，输入框高度仍必须维持单行高度
        panel.setSize(400, 200);
        panel.doLayout();
        assertEquals(expectedHeight, pwdField.getHeight(),
                "即便父容器被拉高，私钥口令输入框也绝不可被纵向拉伸变形");

        Object trailing = pwdField.getClientProperty(FlatClientProperties.TEXT_FIELD_TRAILING_COMPONENT);
        assertTrue(trailing instanceof JButton, "私钥口令弹窗输入框应挂载明文/掩码眼睛切换按钮");
        JButton eyeBtn = (JButton) trailing;
        char defaultEcho = pwdField.getEchoChar();
        assertNotEquals((char) 0, defaultEcho);
        eyeBtn.doClick();
        assertEquals((char) 0, pwdField.getEchoChar(), "点击眼睛图标后应显示明文");
        eyeBtn.doClick();
        assertEquals(defaultEcho, pwdField.getEchoChar(), "再次点击眼睛图标后应恢复掩码");
    }
}
