package com.jgl.bovinishell.keymanager;

import org.apache.sshd.common.util.security.SecurityUtils;
import org.bouncycastle.jce.provider.BouncyCastleProvider;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.File;
import java.io.FileInputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.KeyPair;
import java.security.Security;

import static org.junit.jupiter.api.Assertions.*;

/**
 * 验证 KeyManagerService 基于 BouncyCastle 与 Apache SSHD 的 Ed25519 和 RSA 密钥生成与解析测试
 */
class KeyManagerServiceTest {

    @TempDir
    Path tempDir;

    @Test
    @DisplayName("验证 BouncyCastleProvider 成功注册且 SSHD EdDSA 能力就绪")
    void testEnsureEdDSASupportRegistersBouncyCastle() {
        KeyManagerService.ensureEdDSASupport();
        assertNotNull(Security.getProvider(BouncyCastleProvider.PROVIDER_NAME), "BouncyCastle Provider 应成功注册");
        assertTrue(SecurityUtils.isEDDSACurveSupported(), "Apache SSHD 应识别并支持 EDDSA 曲线");
    }

    @Test
    @DisplayName("验证生成 Ed25519 密钥并可被 Apache SSHD 原生重新加载解析")
    void testGenerateAndLoadEd25519Key() throws Exception {
        KeyManagerService.ensureEdDSASupport();

        // 临时生成到临时目录
        File privFile = tempDir.resolve("test_id_ed25519").toFile();
        File pubFile = tempDir.resolve("test_id_ed25519.pub").toFile();

        java.lang.reflect.Method generateMethod = KeyManagerService.class.getDeclaredMethod(
                "writePrivateKey", KeyPair.class, File.class);
        generateMethod.setAccessible(true);
        java.lang.reflect.Method writePubMethod = KeyManagerService.class.getDeclaredMethod(
                "writePublicKey", KeyPair.class, String.class, File.class);
        writePubMethod.setAccessible(true);

        java.security.KeyPairGenerator kpg = java.security.KeyPairGenerator.getInstance(
                "Ed25519", BouncyCastleProvider.PROVIDER_NAME);
        KeyPair kp = kpg.generateKeyPair();
        generateMethod.invoke(null, kp, privFile);
        writePubMethod.invoke(null, kp, "tester@bovinishell", pubFile);

        assertTrue(privFile.exists());
        assertTrue(pubFile.exists());

        String privContent = Files.readString(privFile.toPath());
        assertTrue(privContent.startsWith("-----BEGIN OPENSSH PRIVATE KEY-----"),
                "私钥应为 OpenSSH 格式私钥");

        String pubContent = Files.readString(pubFile.toPath());
        assertTrue(pubContent.startsWith("ssh-ed25519 "), "公钥应为 ssh-ed25519 格式");
        assertTrue(pubContent.contains("tester@bovinishell"), "公钥应包含注释信息");

        // 验证 Apache SSHD 可以无异常重新解析并加载该私钥
        try (FileInputStream fis = new FileInputStream(privFile)) {
            Iterable<KeyPair> loaded = SecurityUtils.loadKeyPairIdentities(null, null, fis, null);
            assertNotNull(loaded);
            KeyPair loadedKp = loaded.iterator().next();
            assertNotNull(loadedKp);
            assertNotNull(loadedKp.getPrivate());
            assertNotNull(loadedKp.getPublic());
        }
    }
}
