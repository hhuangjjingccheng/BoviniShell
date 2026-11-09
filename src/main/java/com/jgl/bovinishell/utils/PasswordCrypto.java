package com.jgl.bovinishell.utils;

import com.jgl.bovinishell.crypto.NationalSmCrypto;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import javax.crypto.Cipher;
import javax.crypto.SecretKey;
import javax.crypto.spec.GCMParameterSpec;
import javax.crypto.spec.SecretKeySpec;
import java.nio.ByteBuffer;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.SecureRandom;
import java.util.Arrays;
import java.util.Base64;

/**
 * 会话凭据（密码）加解密工具类。
 * <p>
 * 特性：
 * 1. 采用 AES-256-GCM 算法，每次加密生成独立的随机 IV，杜绝重放与彩虹表攻击；
 * 2. 密文格式统一包装为 {@code ENC(Base64(IV + CipherText + Tag))}；
 * 3. 严格校验：解密时仅支持标准 ENC(...) 密文格式，非密文拒绝解密；
 * 4. 采用应用级确定性主盐派生密钥，确保跨设备导入导出的配置可无缝解密恢复。
 */
public final class PasswordCrypto {
    private static final Logger log = LoggerFactory.getLogger(PasswordCrypto.class);

    public static final String PREFIX = "ENC(";
    public static final String PREFIX_SM4 = "ENC_SM4(";
    public static final String SUFFIX = ")";

    private static final String ALGORITHM = "AES";
    private static final String TRANSFORMATION = "AES/GCM/NoPadding";
    private static final int GCM_TAG_LENGTH = 128;
    private static final int GCM_IV_LENGTH = 12;

    private static final SecureRandom SECURE_RANDOM = new SecureRandom();
    private static final SecretKey SECRET_KEY;
    private static final byte[] SM4_SECRET_KEY;

    static {
        try {
            // 应用级确定性主盐（保证跨机器导入导出一致性与高强度混淆）
            String seed = "BoviniShell:SecuredCredentialSecret:2026";
            MessageDigest digest = MessageDigest.getInstance("SHA-256");
            byte[] keyBytes = digest.digest(seed.getBytes(StandardCharsets.UTF_8));
            SECRET_KEY = new SecretKeySpec(keyBytes, ALGORITHM);

            byte[] sm3Hash = NationalSmCrypto.sm3("BoviniShell:SecuredCredentialSecret:SM4:2026".getBytes(StandardCharsets.UTF_8));
            SM4_SECRET_KEY = Arrays.copyOf(sm3Hash, 16);
        } catch (Exception e) {
            throw new ExceptionInInitializerError("Failed to initialize PasswordCrypto key: " + e.getMessage());
        }
    }

    private PasswordCrypto() {
    }

    /**
     * 判断字符串是否为 ENC(...) 密文格式。
     */
    public static boolean isEncrypted(String text) {
        if (text == null) {
            return false;
        }
        String trimmed = text.trim();
        return (trimmed.startsWith(PREFIX) && trimmed.endsWith(SUFFIX) && trimmed.length() > PREFIX.length() + SUFFIX.length())
                || (trimmed.startsWith(PREFIX_SM4) && trimmed.endsWith(SUFFIX) && trimmed.length() > PREFIX_SM4.length() + SUFFIX.length());
    }

    /**
     * 加密明文字符串（国际标准 AES-256-GCM）。
     * 若为 null 或空字符串则原样返回；若已经是密文格式则直接返回（防重复加密）。
     */
    public static String encrypt(String plainText) {
        if (plainText == null || plainText.isEmpty()) {
            return plainText;
        }
        if (isEncrypted(plainText)) {
            return plainText;
        }

        try {
            byte[] iv = new byte[GCM_IV_LENGTH];
            SECURE_RANDOM.nextBytes(iv);

            Cipher cipher = Cipher.getInstance(TRANSFORMATION);
            GCMParameterSpec spec = new GCMParameterSpec(GCM_TAG_LENGTH, iv);
            cipher.init(Cipher.ENCRYPT_MODE, SECRET_KEY, spec);

            byte[] cipherBytes = cipher.doFinal(plainText.getBytes(StandardCharsets.UTF_8));

            ByteBuffer buffer = ByteBuffer.allocate(iv.length + cipherBytes.length);
            buffer.put(iv);
            buffer.put(cipherBytes);

            String base64 = Base64.getEncoder().encodeToString(buffer.array());
            return PREFIX + base64 + SUFFIX;
        } catch (Exception e) {
            log.error("Password encryption failed: {}", e.getMessage());
            throw new IllegalStateException("Failed to encrypt password: " + e.getMessage(), e);
        }
    }

    /**
     * 加密明文字符串（国家商用密码标准 SM4-128-GCM）。
     * 若为 null 或空字符串则原样返回；若已经是密文格式则直接返回。
     *
     * @param plainText 明文字符串
     * @return ENC_SM4(...) 格式密文字符串
     */
    public static String encryptSm4(String plainText) {
        if (plainText == null || plainText.isEmpty()) {
            return plainText;
        }
        if (isEncrypted(plainText)) {
            return plainText;
        }

        try {
            byte[] iv = new byte[GCM_IV_LENGTH];
            SECURE_RANDOM.nextBytes(iv);

            byte[] cipherBytes = NationalSmCrypto.sm4GcmEncrypt(
                    SM4_SECRET_KEY, iv, null, plainText.getBytes(StandardCharsets.UTF_8));

            ByteBuffer buffer = ByteBuffer.allocate(iv.length + cipherBytes.length);
            buffer.put(iv);
            buffer.put(cipherBytes);

            String base64 = Base64.getEncoder().encodeToString(buffer.array());
            return PREFIX_SM4 + base64 + SUFFIX;
        } catch (Exception e) {
            log.error("SM4 password encryption failed: {}", e.getMessage());
            throw new IllegalStateException("Failed to encrypt password with SM4: " + e.getMessage(), e);
        }
    }

    /**
     * 解密密文字符串。
     * 支持自适应解密国际标准 ENC(...) 与国密标准 ENC_SM4(...) 密文。
     * 若为空或空字符串则原样返回；若非合法密文格式则抛出异常。
     */
    public static String decrypt(String cipherText) {
        if (cipherText == null || cipherText.isEmpty()) {
            return cipherText;
        }
        String trimmed = cipherText.trim();
        if (!isEncrypted(trimmed)) {
            throw new IllegalArgumentException("Invalid encrypted password format: " + cipherText);
        }

        try {
            boolean isSm4 = trimmed.startsWith(PREFIX_SM4);
            String prefix = isSm4 ? PREFIX_SM4 : PREFIX;
            String payload = trimmed.substring(prefix.length(), trimmed.length() - SUFFIX.length()).trim();
            byte[] decoded = Base64.getDecoder().decode(payload);

            if (decoded.length <= GCM_IV_LENGTH) {
                throw new IllegalArgumentException("Encrypted payload is corrupted (too short)");
            }

            ByteBuffer buffer = ByteBuffer.wrap(decoded);
            byte[] iv = new byte[GCM_IV_LENGTH];
            buffer.get(iv);

            byte[] encryptedBytes = new byte[buffer.remaining()];
            buffer.get(encryptedBytes);

            byte[] plainBytes;
            if (isSm4) {
                plainBytes = NationalSmCrypto.sm4GcmDecrypt(SM4_SECRET_KEY, iv, null, encryptedBytes);
            } else {
                Cipher cipher = Cipher.getInstance(TRANSFORMATION);
                GCMParameterSpec spec = new GCMParameterSpec(GCM_TAG_LENGTH, iv);
                cipher.init(Cipher.DECRYPT_MODE, SECRET_KEY, spec);
                plainBytes = cipher.doFinal(encryptedBytes);
            }
            return new String(plainBytes, StandardCharsets.UTF_8);
        } catch (IllegalArgumentException e) {
            throw e;
        } catch (Exception e) {
            log.error("Password decryption failed for payload: {}", e.getMessage());
            throw new IllegalStateException("Failed to decrypt password: " + e.getMessage(), e);
        }
    }
}
