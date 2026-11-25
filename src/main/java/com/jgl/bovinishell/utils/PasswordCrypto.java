package com.jgl.bovinishell.utils;

import com.jgl.bovinishell.config.AppConstants;
import com.jgl.bovinishell.crypto.NationalSmCrypto;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import javax.crypto.Cipher;
import javax.crypto.SecretKey;
import javax.crypto.spec.GCMParameterSpec;
import javax.crypto.spec.SecretKeySpec;
import java.io.File;
import java.nio.ByteBuffer;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.nio.file.attribute.PosixFilePermission;
import java.security.MessageDigest;
import java.security.SecureRandom;
import java.util.Arrays;
import java.util.Base64;
import java.util.EnumSet;
import java.util.Optional;
import java.util.Set;

/**
 * 会话凭据（密码）加解密工具类。
 * <p>
 * 特性：
 * 1. 采用 AES-256-GCM / SM4-128-GCM 算法，每次加密生成独立的随机 IV，杜绝重放与彩虹表攻击；
 * 2. 密文格式统一包装为 {@code ENC(Base64(IV + CipherText + Tag))} 或 {@code ENC_SM4(...)}，保持 JSON 结构 100% 兼容；
 * 3. 本机隔离动态主密钥：优先从本机用户受保护目录 ({@code APP_DATA_DIR/.master.key}, 0600 权限) 加载或生成 256-bit 随机主密钥，杜绝源码硬编码密钥泄露风险；
 * 4. 自适应两级回退解密（Two-Tier Fallback Decryption）：解密时优先使用本机动态主密钥，若遇历史版本或跨机导出的旧密文则自动无缝回退至兼容密钥解密，并在下次保存时静默升级为新密文。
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
    private static final String MASTER_KEY_FILE_NAME = ".master.key";
    private static final int MASTER_KEY_BYTES = 32;

    private static final SecureRandom SECURE_RANDOM = new SecureRandom();
    private static final SecretKey PRIMARY_SECRET_KEY;
    private static final byte[] PRIMARY_SM4_KEY;
    private static final SecretKey LEGACY_SECRET_KEY;
    private static final byte[] LEGACY_SM4_KEY;

    static {
        try {
            // 1. 历史兼容旧版密钥（仅用于读取旧版 ENC(...) 密文的二级回退解密，不再用于新数据加密）
            String legacySeed = "BoviniShell:SecuredCredentialSecret:2026";
            MessageDigest sha256 = MessageDigest.getInstance("SHA-256");
            byte[] legacyAesBytes = sha256.digest(legacySeed.getBytes(StandardCharsets.UTF_8));
            LEGACY_SECRET_KEY = new SecretKeySpec(legacyAesBytes, ALGORITHM);

            byte[] legacySm3Hash = NationalSmCrypto.sm3("BoviniShell:SecuredCredentialSecret:SM4:2026".getBytes(StandardCharsets.UTF_8));
            LEGACY_SM4_KEY = Arrays.copyOf(legacySm3Hash, 16);

            // 2. 本机动态隔离主密钥（存储于用户目录 .master.key，严禁进入 Git 版本库）
            byte[] machineSeed = loadOrCreateMachineMasterSeed();
            MessageDigest primarySha256 = MessageDigest.getInstance("SHA-256");
            primarySha256.update(machineSeed);
            primarySha256.update(":BoviniShell:Primary:AES256".getBytes(StandardCharsets.UTF_8));
            PRIMARY_SECRET_KEY = new SecretKeySpec(primarySha256.digest(), ALGORITHM);

            byte[] sm4Input = new byte[machineSeed.length + 24];
            System.arraycopy(machineSeed, 0, sm4Input, 0, machineSeed.length);
            byte[] sm4Domain = ":BoviniShell:Primary:SM4".getBytes(StandardCharsets.UTF_8);
            System.arraycopy(sm4Domain, 0, sm4Input, machineSeed.length, sm4Domain.length);
            PRIMARY_SM4_KEY = Arrays.copyOf(NationalSmCrypto.sm3(sm4Input), 16);
            Arrays.fill(sm4Input, (byte) 0);
            Arrays.fill(machineSeed, (byte) 0);
        } catch (Exception e) {
            throw new ExceptionInInitializerError("Failed to initialize PasswordCrypto key: " + e.getMessage());
        }
    }

    private PasswordCrypto() {
    }

    private static byte[] loadOrCreateMachineMasterSeed() {
        try {
            File dir = new File(AppConstants.APP_DATA_DIR);
            if (!dir.exists()) {
                dir.mkdirs();
            }
            Path keyPath = new File(dir, MASTER_KEY_FILE_NAME).toPath();
            if (Files.isRegularFile(keyPath)) {
                String encoded = Files.readString(keyPath, StandardCharsets.UTF_8).trim();
                if (!encoded.isEmpty()) {
                    byte[] decoded = Base64.getDecoder().decode(encoded);
                    if (decoded.length >= MASTER_KEY_BYTES) {
                        enforceOwnerOnlyPermissions(keyPath);
                        return decoded;
                    }
                }
            }

            byte[] newKey = new byte[MASTER_KEY_BYTES];
            SECURE_RANDOM.nextBytes(newKey);
            String base64Key = Base64.getEncoder().encodeToString(newKey);

            Path tmpPath = new File(dir, MASTER_KEY_FILE_NAME + ".tmp").toPath();
            Files.writeString(tmpPath, base64Key, StandardCharsets.UTF_8);
            enforceOwnerOnlyPermissions(tmpPath);
            try {
                Files.move(tmpPath, keyPath, StandardCopyOption.REPLACE_EXISTING, StandardCopyOption.ATOMIC_MOVE);
            } catch (Exception moveEx) {
                Files.move(tmpPath, keyPath, StandardCopyOption.REPLACE_EXISTING);
            }
            enforceOwnerOnlyPermissions(keyPath);
            return newKey;
        } catch (Exception e) {
            log.warn("Unable to persist machine master key file, using ephemeral fallback seed: {}", e.getMessage());
            byte[] fallback = new byte[MASTER_KEY_BYTES];
            SECURE_RANDOM.nextBytes(fallback);
            return fallback;
        }
    }

    private static void enforceOwnerOnlyPermissions(Path path) {
        try {
            Set<PosixFilePermission> perms = EnumSet.of(PosixFilePermission.OWNER_READ, PosixFilePermission.OWNER_WRITE);
            Files.setPosixFilePermissions(path, perms);
        } catch (UnsupportedOperationException ignored) {
            File file = path.toFile();
            file.setReadable(false, false);
            file.setReadable(true, true);
            file.setWritable(false, false);
            file.setWritable(true, true);
        } catch (Exception e) {
            log.debug("设置密钥文件权限异常: {}", e.getMessage());
        }
    }

    /**
     * 判断字符串是否为 ENC(...) 或 ENC_SM4(...) 密文格式。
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
     * 判断给定密文是否仍由旧版静态兼容密钥加密（用于平滑升级检测）。
     */
    public static boolean isLegacyCipherText(String cipherText) {
        if (!isEncrypted(cipherText)) {
            return false;
        }
        String trimmed = cipherText.trim();
        boolean isSm4 = trimmed.startsWith(PREFIX_SM4);
        try {
            byte[] decoded = extractPayloadBytes(trimmed, isSm4);
            decryptPayload(decoded, isSm4, true);
            return false; // 主密钥可正常解密，说明已是新密钥密文
        } catch (Exception primaryEx) {
            try {
                byte[] decoded = extractPayloadBytes(trimmed, isSm4);
                decryptPayload(decoded, isSm4, false);
                return true; // 主密钥无法解密但旧密钥可解密，说明是旧版静态密文
            } catch (Exception legacyEx) {
                return false;
            }
        }
    }

    /**
     * 加密明文字符串（国际标准 AES-256-GCM，使用本机隔离动态主密钥）。
     * 若为 null 或空字符串则原样返回；若已经是新主密钥密文则直接返回；若为旧版静态密文则自动升级为新主密钥密文。
     */
    public static String encrypt(String plainText) {
        if (plainText == null || plainText.isEmpty()) {
            return plainText;
        }
        if (isEncrypted(plainText)) {
            if (isLegacyCipherText(plainText)) {
                String raw = decrypt(plainText);
                return encryptWithKey(raw, PRIMARY_SECRET_KEY);
            }
            return plainText;
        }
        return encryptWithKey(plainText, PRIMARY_SECRET_KEY);
    }

    /**
     * 仅供兼容性单元测试模拟生成旧版静态种子密文。
     */
    public static String encryptWithLegacyKey(String plainText) {
        if (plainText == null || plainText.isEmpty() || isEncrypted(plainText)) {
            return plainText;
        }
        return encryptWithKey(plainText, LEGACY_SECRET_KEY);
    }

    private static String encryptWithKey(String plainText, SecretKey key) {
        try {
            byte[] iv = new byte[GCM_IV_LENGTH];
            SECURE_RANDOM.nextBytes(iv);

            Cipher cipher = Cipher.getInstance(TRANSFORMATION);
            GCMParameterSpec spec = new GCMParameterSpec(GCM_TAG_LENGTH, iv);
            cipher.init(Cipher.ENCRYPT_MODE, key, spec);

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
     * 加密明文字符串（国家商用密码标准 SM4-128-GCM，使用本机隔离动态主密钥）。
     * 若为 null 或空字符串则原样返回；若已经是新主密钥密文则直接返回；若为旧版静态密文则自动升级为新主密钥密文。
     *
     * @param plainText 明文字符串
     * @return ENC_SM4(...) 格式密文字符串
     */
    public static String encryptSm4(String plainText) {
        if (plainText == null || plainText.isEmpty()) {
            return plainText;
        }
        if (isEncrypted(plainText)) {
            if (isLegacyCipherText(plainText)) {
                String raw = decrypt(plainText);
                return encryptSm4WithKey(raw, PRIMARY_SM4_KEY);
            }
            return plainText;
        }
        return encryptSm4WithKey(plainText, PRIMARY_SM4_KEY);
    }

    private static String encryptSm4WithKey(String plainText, byte[] sm4Key) {
        try {
            byte[] iv = new byte[GCM_IV_LENGTH];
            SECURE_RANDOM.nextBytes(iv);

            byte[] cipherBytes = NationalSmCrypto.sm4GcmEncrypt(
                    sm4Key, iv, null, plainText.getBytes(StandardCharsets.UTF_8));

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
     * 解密密文字符串（自适应两级回退解密）。
     * <p>
     * 1. 优先尝试使用本机隔离动态主密钥 (PRIMARY_SECRET_KEY / PRIMARY_SM4_KEY) 解密；
     * 2. 若鉴权标签不匹配（说明为旧版静态密文或跨机导出的兼容密文），自动无缝回退至 LEGACY 密钥解密。
     */
    public static String decrypt(String cipherText) {
        if (cipherText == null || cipherText.isEmpty()) {
            return cipherText;
        }
        String trimmed = cipherText.trim();
        if (!isEncrypted(trimmed)) {
            throw new IllegalArgumentException("Invalid encrypted password format (expected ENC(...) or ENC_SM4(...))");
        }

        try {
            boolean isSm4 = trimmed.startsWith(PREFIX_SM4);
            byte[] decoded = extractPayloadBytes(trimmed, isSm4);

            try {
                byte[] plainBytes = decryptPayload(decoded, isSm4, true);
                return new String(plainBytes, StandardCharsets.UTF_8);
            } catch (Exception primaryEx) {
                byte[] plainBytes = decryptPayload(decoded, isSm4, false);
                return new String(plainBytes, StandardCharsets.UTF_8);
            }
        } catch (IllegalArgumentException e) {
            throw e;
        } catch (Exception e) {
            log.debug("Password decryption failed for payload: {}", e.getMessage());
            throw new IllegalStateException("Failed to decrypt password: " + e.getMessage(), e);
        }
    }

    /**
     * 静默尝试解密密文字符串（用于跨机/历史提交试探性解密、缓存密文比对及容错读取）。
     * <p>
     * 当密文由其他机器的 {@code .master.key} 加密导致 GCM {@code Tag mismatch} 时，
     * 返回 {@link Optional#empty()} 且仅记录 TRACE 日志，避免在日志中刷屏打印大量无上下文的 ERROR。
     *
     * @param cipherText ENC(...) 或 ENC_SM4(...) 格式密文
     * @return 解密成功返回明文，失败或格式不符返回 {@link Optional#empty()}
     */
    public static Optional<String> tryDecrypt(String cipherText) {
        if (cipherText == null || cipherText.isEmpty()) {
            return Optional.ofNullable(cipherText);
        }
        String trimmed = cipherText.trim();
        if (!isEncrypted(trimmed)) {
            return Optional.empty();
        }
        try {
            boolean isSm4 = trimmed.startsWith(PREFIX_SM4);
            byte[] decoded = extractPayloadBytes(trimmed, isSm4);
            try {
                byte[] plainBytes = decryptPayload(decoded, isSm4, true);
                return Optional.of(new String(plainBytes, StandardCharsets.UTF_8));
            } catch (Exception primaryEx) {
                byte[] plainBytes = decryptPayload(decoded, isSm4, false);
                return Optional.of(new String(plainBytes, StandardCharsets.UTF_8));
            }
        } catch (Exception e) {
            log.trace("Silent password trial decryption failed: {}", e.getMessage());
            return Optional.empty();
        }
    }

    private static byte[] extractPayloadBytes(String trimmed, boolean isSm4) {
        String prefix = isSm4 ? PREFIX_SM4 : PREFIX;
        String payload = trimmed.substring(prefix.length(), trimmed.length() - SUFFIX.length()).trim();
        byte[] decoded = Base64.getDecoder().decode(payload);
        if (decoded.length <= GCM_IV_LENGTH) {
            throw new IllegalArgumentException("Encrypted payload is corrupted (too short)");
        }
        return decoded;
    }

    private static byte[] decryptPayload(byte[] decoded, boolean isSm4, boolean usePrimaryKey) throws Exception {
        ByteBuffer buffer = ByteBuffer.wrap(decoded);
        byte[] iv = new byte[GCM_IV_LENGTH];
        buffer.get(iv);

        byte[] encryptedBytes = new byte[buffer.remaining()];
        buffer.get(encryptedBytes);

        if (isSm4) {
            byte[] key = usePrimaryKey ? PRIMARY_SM4_KEY : LEGACY_SM4_KEY;
            return NationalSmCrypto.sm4GcmDecrypt(key, iv, null, encryptedBytes);
        } else {
            SecretKey key = usePrimaryKey ? PRIMARY_SECRET_KEY : LEGACY_SECRET_KEY;
            Cipher cipher = Cipher.getInstance(TRANSFORMATION);
            GCMParameterSpec spec = new GCMParameterSpec(GCM_TAG_LENGTH, iv);
            cipher.init(Cipher.DECRYPT_MODE, key, spec);
            return cipher.doFinal(encryptedBytes);
        }
    }
}
