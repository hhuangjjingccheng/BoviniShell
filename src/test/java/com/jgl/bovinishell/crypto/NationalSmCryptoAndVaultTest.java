package com.jgl.bovinishell.crypto;

import com.jgl.bovinishell.config.AppConstants;
import com.jgl.bovinishell.keymanager.KeyManagerService;
import com.jgl.bovinishell.sync.crypto.SyncVaultCrypto;
import com.jgl.bovinishell.sync.model.SyncVaultEnvelope;
import com.jgl.bovinishell.utils.PasswordCrypto;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.File;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.KeyPair;
import java.util.HexFormat;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * 国家商用密码套件（SM2 / SM3 / SM4-GCM）与云同步 / 密码加密双向兼容单元测试。
 */
class NationalSmCryptoAndVaultTest {

    @TempDir
    Path tempDir;

    @Test
    void testSm3StandardVector() {
        // 国家密码管理局 GM/T 0004-2012 标准测试向量：
        // "abc" 的 SM3 哈希值：66c7f0f462eeedd9d1f2d46bdc10e4e24167c4875cf2f7a2297da02b8f4ba8e0
        String text = "abc";
        String expectedHex = "66c7f0f462eeedd9d1f2d46bdc10e4e24167c4875cf2f7a2297da02b8f4ba8e0";
        String actualHex = NationalSmCrypto.sm3Hex(text.getBytes(StandardCharsets.UTF_8));
        assertEquals(expectedHex, actualHex.toLowerCase());
    }

    @Test
    void testSm4GcmEncryptDecryptAndTamperProtection() {
        byte[] key = HexFormat.of().parseHex("0123456789abcdef0123456789abcdef");
        byte[] iv = HexFormat.of().parseHex("000102030405060708090a0b");
        byte[] aad = "BoviniShell:SessionAAD".getBytes(StandardCharsets.UTF_8);
        byte[] plain = "这是一条需要国密 SM4 强加密的运维凭据！".getBytes(StandardCharsets.UTF_8);

        byte[] cipher = NationalSmCrypto.sm4GcmEncrypt(key, iv, aad, plain);
        assertNotNull(cipher);
        assertTrue(cipher.length > plain.length);

        byte[] decrypted = NationalSmCrypto.sm4GcmDecrypt(key, iv, aad, cipher);
        assertArrayEquals(plain, decrypted);

        // 篡改 AAD 数据应触发 GCM 认证标签校验失败
        byte[] tamperedAad = "BoviniShell:FakeAAD".getBytes(StandardCharsets.UTF_8);
        assertThrows(Exception.class, () -> NationalSmCrypto.sm4GcmDecrypt(key, iv, tamperedAad, cipher));

        // 篡改密文正文应被坚决拒绝
        cipher[0] ^= 0x55;
        assertThrows(Exception.class, () -> NationalSmCrypto.sm4GcmDecrypt(key, iv, aad, cipher));
    }

    @Test
    void testSm2SignVerifyAndEncryptionRoundtrip() {
        KeyPair kp = NationalSmCrypto.generateSm2KeyPair();
        assertNotNull(kp);
        assertNotNull(kp.getPublic());
        assertNotNull(kp.getPrivate());

        byte[] data = "Hello SM2 Digital Signature 2026".getBytes(StandardCharsets.UTF_8);
        byte[] signature = NationalSmCrypto.sm2Sign(kp.getPrivate(), data);
        assertNotNull(signature);
        assertTrue(signature.length > 0);

        boolean verified = NationalSmCrypto.sm2Verify(kp.getPublic(), data, signature);
        assertTrue(verified, "SM3withSM2 验签应当成功");

        byte[] tamperedData = "Hello SM2 Digital Signature 2027".getBytes(StandardCharsets.UTF_8);
        assertFalse(NationalSmCrypto.sm2Verify(kp.getPublic(), tamperedData, signature), "篡改数据后验签应当失败");

        // SM2 加解密测试 (C1C3C2)
        byte[] secretPayload = "国产商用密码自主可控".getBytes(StandardCharsets.UTF_8);
        byte[] encrypted = NationalSmCrypto.sm2Encrypt(kp.getPublic(), secretPayload);
        assertNotNull(encrypted);

        byte[] decrypted = NationalSmCrypto.sm2Decrypt(kp.getPrivate(), encrypted);
        assertArrayEquals(secretPayload, decrypted);
    }

    @Test
    void testSyncVaultCryptoDualModeAesAndSm4() {
        String snapshotJson = "{\"sessions\":[{\"name\":\"prod-bj-gateway\",\"host\":\"10.0.0.1\"}]}";
        char[] password = "MasterPassword#2026".toCharArray();

        // 1. 国密 SM4-GCM 封装与解析
        SyncVaultEnvelope sm4Envelope = SyncVaultCrypto.seal(
                snapshotJson, "", password, 10L, "Device-MacBook", 5000, AppConstants.CIPHER_SUITE_GM_SM4_GCM);
        assertEquals(NationalSmCrypto.CIPHER_LABEL_SM4, sm4Envelope.getCipher());
        assertEquals(NationalSmCrypto.KDF_LABEL_SM3, sm4Envelope.getKdf());

        String sm4Decrypted = SyncVaultCrypto.open(sm4Envelope, password);
        assertEquals(snapshotJson, sm4Decrypted);

        // 2. 国际标准 AES-256-GCM 封装与解析
        SyncVaultEnvelope aesEnvelope = SyncVaultCrypto.seal(
                snapshotJson, "", password, 11L, "Device-MacBook", 5000, AppConstants.CIPHER_SUITE_AES_256_GCM);
        assertEquals("AES-256-GCM", aesEnvelope.getCipher());

        String aesDecrypted = SyncVaultCrypto.open(aesEnvelope, password);
        assertEquals(snapshotJson, aesDecrypted);

        // 3. 错误密码拒绝
        char[] wrongPassword = "WrongPassword".toCharArray();
        assertThrows(Exception.class, () -> SyncVaultCrypto.open(sm4Envelope, wrongPassword));
    }

    @Test
    void testPasswordCryptoSm4DualCompatibility() {
        String plain = "RootPassword@654321";

        // 国密 SM4 密码加解密
        String encSm4 = PasswordCrypto.encryptSm4(plain);
        assertTrue(encSm4.startsWith("ENC_SM4("));
        assertTrue(PasswordCrypto.isEncrypted(encSm4));
        assertEquals(plain, PasswordCrypto.decrypt(encSm4));

        // 国际标准 AES 密码加解密
        String encAes = PasswordCrypto.encrypt(plain);
        assertTrue(encAes.startsWith("ENC("));
        assertTrue(PasswordCrypto.isEncrypted(encAes));
        assertEquals(plain, PasswordCrypto.decrypt(encAes));
    }

    @Test
    void testKeyManagerServiceGenerateSm2Key() throws Exception {
        File privFile = tempDir.resolve("id_sm2_test").toFile();
        File pubFile = tempDir.resolve("id_sm2_test.pub").toFile();

        KeyManagerService.generateSM2Key("sm2-test-comment", privFile, pubFile);

        assertTrue(privFile.exists(), "SM2 私钥文件应当成功创建");
        assertTrue(pubFile.exists(), "SM2 公钥文件应当成功创建");

        String privPem = Files.readString(privFile.toPath());
        assertTrue(privPem.contains("-----BEGIN EC PRIVATE KEY-----"));
        assertTrue(privPem.contains("-----END EC PRIVATE KEY-----"));

        String pubPem = Files.readString(pubFile.toPath());
        assertTrue(pubPem.contains("-----BEGIN PUBLIC KEY-----"));
        assertTrue(pubPem.contains("-----END PUBLIC KEY-----"));
    }
}
