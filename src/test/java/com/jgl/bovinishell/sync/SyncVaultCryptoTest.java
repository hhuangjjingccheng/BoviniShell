package com.jgl.bovinishell.sync;

import com.jgl.bovinishell.config.CloudSyncConfig;
import com.jgl.bovinishell.exception.ServerException;
import com.jgl.bovinishell.sync.crypto.SyncVaultCrypto;
import com.jgl.bovinishell.sync.model.SyncVaultEnvelope;
import com.jgl.bovinishell.utils.PasswordCrypto;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.nio.charset.StandardCharsets;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * 零知识端到端加密引擎与云同步凭据加密存储单元测试。
 */
public class SyncVaultCryptoTest {

    @Test
    @DisplayName("验证 PBKDF2 + GZIP + AES-256-GCM 端到端加解密闭环与高压缩率")
    void testSealAndOpenRoundTrip() {
        String repeatedPayload = "{\"sessions\":[" + "\"prod-node-01\",".repeat(150) + "\"prod-node-end\"]}";
        String canonicalSha = SyncVaultCrypto.sha256Hex(repeatedPayload.getBytes(StandardCharsets.UTF_8));
        char[] masterPwd = "MyStrong#VaultKey2026!".toCharArray();

        SyncVaultEnvelope envelope = SyncVaultCrypto.seal(
                repeatedPayload, canonicalSha, masterPwd, 7L, "MacBook-Pro", 12_000);

        assertNotNull(envelope);
        assertEquals(7L, envelope.getRevision());
        assertEquals("MacBook-Pro", envelope.getDeviceName());
        assertEquals(canonicalSha, envelope.getPlainSha256());
        assertFalse(envelope.getPayload().contains("prod-node-01"), "密文载荷绝不能泄露任何明文特征");
        assertTrue(envelope.getPayload().length() < repeatedPayload.length(), "GZIP 压缩后密文体积应显著小于重复明文");

        String decrypted = SyncVaultCrypto.open(envelope, "MyStrong#VaultKey2026!".toCharArray());
        assertEquals(repeatedPayload, decrypted);
    }

    @Test
    @DisplayName("验证错误主密码与外层信封 AAD 元数据篡改均被严格拦截")
    void testWrongPasswordAndAadTamperRejected() {
        String plainJson = "{\"sessions\":[{\"name\":\"bastion\",\"host\":\"10.0.0.1\"}]}";
        String sha = SyncVaultCrypto.sha256Hex(plainJson.getBytes(StandardCharsets.UTF_8));

        SyncVaultEnvelope env = SyncVaultCrypto.seal(
                plainJson, sha, "CorrectHorseBatteryStaple".toCharArray(), 3L, "Dev-Mac", 10_000);

        // 1. 错误主密码必须抛出 ServerException
        assertThrows(ServerException.class, () ->
                SyncVaultCrypto.open(env, "CorrectHorsePasswordWrong".toCharArray()));

        // 2. 篡改外层明文修订号（破坏 GCM AAD 绑定）必须被拒绝解密
        env.setRevision(99L);
        assertThrows(ServerException.class, () ->
                SyncVaultCrypto.open(env, "CorrectHorseBatteryStaple".toCharArray()));
    }

    @Test
    @DisplayName("验证 CloudSyncConfig 敏感凭据在持久化字段中全程 AES-GCM 密文存储")
    void testCloudSyncConfigCredentialsEncryptedAtRest() {
        CloudSyncConfig cfg = new CloudSyncConfig();
        cfg.setMasterPasswordPlain("VaultSecret#123");
        cfg.setAccessTokenPlain("ghp_secretPersonalAccessToken999");
        cfg.setWebDavPasswordPlain("nutstore_app_pwd_888");

        assertTrue(PasswordCrypto.isEncrypted(cfg.getEncryptedMasterPassword()), "主密码落盘字段必须为 ENC(...) 密文");
        assertTrue(PasswordCrypto.isEncrypted(cfg.getEncryptedAccessToken()), "Token 落盘字段必须为 ENC(...) 密文");
        assertTrue(PasswordCrypto.isEncrypted(cfg.getEncryptedWebDavPassword()), "WebDAV 密码落盘字段必须为 ENC(...) 密文");

        assertNotEquals("VaultSecret#123", cfg.getEncryptedMasterPassword());
        assertEquals("VaultSecret#123", cfg.getMasterPasswordPlain());
        assertEquals("ghp_secretPersonalAccessToken999", cfg.getAccessTokenPlain());
        assertEquals("nutstore_app_pwd_888", cfg.getWebDavPasswordPlain());
    }
}
