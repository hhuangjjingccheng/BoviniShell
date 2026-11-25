package com.jgl.bovinishell.utils;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

class PasswordCryptoTest {

    @Test
    void testEncryptAndDecrypt() {
        String original = "Root@123456_Special!#$";
        String encrypted = PasswordCrypto.encrypt(original);

        assertNotNull(encrypted);
        assertTrue(PasswordCrypto.isEncrypted(encrypted));
        assertTrue(encrypted.startsWith("ENC("));
        assertTrue(encrypted.endsWith(")"));
        assertNotEquals(original, encrypted);

        String decrypted = PasswordCrypto.decrypt(encrypted);
        assertEquals(original, decrypted);
    }

    @Test
    void testRandomIvProducesDifferentCiphertext() {
        String password = "SamePassword123";
        String enc1 = PasswordCrypto.encrypt(password);
        String enc2 = PasswordCrypto.encrypt(password);

        assertNotEquals(enc1, enc2, "Different encryption calls must produce different ciphertexts via random IV");
        assertEquals(password, PasswordCrypto.decrypt(enc1));
        assertEquals(password, PasswordCrypto.decrypt(enc2));
    }

    @Test
    void testIdempotentEncryption() {
        String plain = "my-password";
        String enc = PasswordCrypto.encrypt(plain);
        String doubleEnc = PasswordCrypto.encrypt(enc);

        assertEquals(enc, doubleEnc, "Encrypting already encrypted text must be idempotent");
        assertEquals(plain, PasswordCrypto.decrypt(doubleEnc));
    }

    @Test
    void testNonEncryptedPasswordThrowsException() {
        String nonEncrypted = "unencrypted_plain_password";
        assertFalse(PasswordCrypto.isEncrypted(nonEncrypted));
        assertThrows(IllegalArgumentException.class, () -> PasswordCrypto.decrypt(nonEncrypted));
    }

    @Test
    void testNullAndEmptyHandling() {
        assertNull(PasswordCrypto.encrypt(null));
        assertNull(PasswordCrypto.decrypt(null));

        assertEquals("", PasswordCrypto.encrypt(""));
        assertEquals("", PasswordCrypto.decrypt(""));

        assertFalse(PasswordCrypto.isEncrypted(null));
        assertFalse(PasswordCrypto.isEncrypted(""));
        assertFalse(PasswordCrypto.isEncrypted("ENC()"));
    }

    @Test
    void testUnicodeAndSpecialChars() {
        String unicodePassword = "密码@#￥%……&*（）——+【】{}、|~`";
        String enc = PasswordCrypto.encrypt(unicodePassword);
        assertEquals(unicodePassword, PasswordCrypto.decrypt(enc));
    }

    @Test
    void testCorruptedCiphertextThrowsException() {
        String corrupted = "ENC(not-valid-base64!)";
        assertThrows(RuntimeException.class, () -> PasswordCrypto.decrypt(corrupted));
    }

    @Test
    void testLegacyCiphertextBackwardCompatibilityAndUpgrade() {
        String plain = "LegacySecret@2026_Strict#Testing!";
        String legacyEnc = PasswordCrypto.encryptWithLegacyKey(plain);

        assertNotNull(legacyEnc);
        assertTrue(PasswordCrypto.isEncrypted(legacyEnc));
        assertTrue(PasswordCrypto.isLegacyCipherText(legacyEnc), "Must be identified as legacy ciphertext");

        // Two-tier fallback decryption check
        String decrypted = PasswordCrypto.decrypt(legacyEnc);
        assertEquals(plain, decrypted, "Legacy ciphertext must be successfully decrypted via fallback key");

        // Primary key encryption check
        String primaryEnc = PasswordCrypto.encrypt(plain);
        assertFalse(PasswordCrypto.isLegacyCipherText(primaryEnc), "Primary ciphertext must not be identified as legacy");
        assertEquals(plain, PasswordCrypto.decrypt(primaryEnc));

        // Upgrade simulation check
        String upgraded = PasswordCrypto.encrypt(PasswordCrypto.decrypt(legacyEnc));
        assertFalse(PasswordCrypto.isLegacyCipherText(upgraded), "Upgraded ciphertext must use primary dynamic key");
        assertEquals(plain, PasswordCrypto.decrypt(upgraded));
    }

    @Test
    void testTryDecryptHandlesValidLegacyAndForeignTagMismatchQuietly() {
        String plain = "TrialSecret#2026";
        String primaryEnc = PasswordCrypto.encrypt(plain);
        String legacyEnc = PasswordCrypto.encryptWithLegacyKey(plain);

        assertEquals(java.util.Optional.of(plain), PasswordCrypto.tryDecrypt(primaryEnc));
        assertEquals(java.util.Optional.of(plain), PasswordCrypto.tryDecrypt(legacyEnc));
        assertEquals(java.util.Optional.empty(), PasswordCrypto.tryDecrypt("not-encrypted"));

        // 构造一个合法长度但认证标签（GCM Tag）不匹配的跨机密文，验证静默返回 Optional.empty() 不抛异常
        byte[] fakePayload = new byte[12 + 16 + 16];
        java.util.Arrays.fill(fakePayload, (byte) 0x5A);
        String foreignTagMismatch = "ENC(" + java.util.Base64.getEncoder().encodeToString(fakePayload) + ")";
        assertEquals(java.util.Optional.empty(), PasswordCrypto.tryDecrypt(foreignTagMismatch));
    }
}
