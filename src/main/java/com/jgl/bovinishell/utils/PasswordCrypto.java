package com.jgl.bovinishell.utils;

import com.jgl.bovinishell.config.AppConstants;
import com.jgl.bovinishell.crypto.NationalSmCrypto;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import javax.crypto.Cipher;
import javax.crypto.SecretKey;
import javax.crypto.SecretKeyFactory;
import javax.crypto.spec.GCMParameterSpec;
import javax.crypto.spec.PBEKeySpec;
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
import java.util.concurrent.locks.ReentrantLock;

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

    private static final int PBKDF2_ITERATIONS = 210_000;
    private static final byte[] SHARED_DOMAIN_SALT =
            "BoviniShell:CrossDeviceCredentialVault:Salt:v1".getBytes(StandardCharsets.UTF_8);
    private static volatile SecretKey sharedPassphraseAesKey;
    private static volatile byte[] sharedPassphraseSm4Key;

    static {
        try {
            // 1. 历史兼容旧版密钥（仅用于读取旧版 ENC(...) 密文的回退解密，不再用于新数据加密）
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

            String envPassphrase = System.getenv("BOVINI_SYNC_PASSPHRASE");
            if (envPassphrase != null && !envPassphrase.isBlank()) {
                configureSharedPassphrase(envPassphrase);
            }
        } catch (Exception e) {
            throw new ExceptionInInitializerError("Failed to initialize PasswordCrypto key: " + e.getMessage());
        }
    }

    private PasswordCrypto() {
    }

    private static final ReentrantLock SHARED_PASSPHRASE_LOCK = new ReentrantLock();

    /**
     * 配置跨设备共享凭据保护口令（通过 PBKDF2-HMAC-SHA256 / PBKDF2-HMAC-SM3 210,000 次迭代派生密钥）。
     * <p>
     * 配置后，新加密凭据优先使用该口令派生密钥，从而使多台设备在 Git 仓库同步模式下可无损互解凭据而不依赖静态种子；
     * 传入 null 或空白字符串则清除跨机共享口令，回退至本机 {@code .master.key} 隔离密钥。
     */
    public static void configureSharedPassphrase(String passphrase) {
        if (passphrase == null || passphrase.isBlank()) {
            SHARED_PASSPHRASE_LOCK.lock();
            try {
                sharedPassphraseAesKey = null;
                sharedPassphraseSm4Key = null;
            } finally {
                SHARED_PASSPHRASE_LOCK.unlock();
            }
            return;
        }
        char[] chars = passphrase.trim().toCharArray();
        SecretKey derivedAes;
        byte[] derivedSm4;
        try {
            PBEKeySpec spec = new PBEKeySpec(chars, SHARED_DOMAIN_SALT, PBKDF2_ITERATIONS, 256);
            try {
                SecretKeyFactory skf = SecretKeyFactory.getInstance("PBKDF2WithHmacSHA256");
                byte[] aesBytes = skf.generateSecret(spec).getEncoded();
                derivedAes = new SecretKeySpec(aesBytes, ALGORITHM);
                Arrays.fill(aesBytes, (byte) 0);
            } finally {
                spec.clearPassword();
            }
            derivedSm4 = NationalSmCrypto.deriveSm4Key(
                    chars, SHARED_DOMAIN_SALT, PBKDF2_ITERATIONS);
        } catch (Exception e) {
            log.error("派生跨机共享凭据保护密钥失败: {}", e.getMessage(), e);
            throw new IllegalStateException("Failed to derive shared passphrase key", e);
        } finally {
            Arrays.fill(chars, '\0');
        }
        SHARED_PASSPHRASE_LOCK.lock();
        try {
            sharedPassphraseAesKey = derivedAes;
            sharedPassphraseSm4Key = derivedSm4;
        } finally {
            SHARED_PASSPHRASE_LOCK.unlock();
        }
    }

    public static boolean hasSharedPassphrase() {
        return sharedPassphraseAesKey != null;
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
        SecretKey activeKey = sharedPassphraseAesKey != null ? sharedPassphraseAesKey : PRIMARY_SECRET_KEY;
        if (isEncrypted(plainText)) {
            if (isLegacyCipherText(plainText)) {
                String raw = decrypt(plainText);
                return encryptWithKey(raw, activeKey);
            }
            return plainText;
        }
        return encryptWithKey(plainText, activeKey);
    }

    /**
     * 强制使用本机隔离主密钥 ({@code .master.key}) 加密明文字符串（专用于不同步至远端的本机 {@code app_config.json} 敏感字段）。
     */
    public static String encryptMachineLocal(String plainText) {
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
        byte[] activeSm4 = sharedPassphraseSm4Key != null ? sharedPassphraseSm4Key : PRIMARY_SM4_KEY;
        if (isEncrypted(plainText)) {
            if (isLegacyCipherText(plainText)) {
                String raw = decrypt(plainText);
                return encryptSm4WithKey(raw, activeSm4);
            }
            return plainText;
        }
        return encryptSm4WithKey(plainText, activeSm4);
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
            byte[] plainBytes = decryptPayloadMultiTier(decoded, isSm4);
            return new String(plainBytes, StandardCharsets.UTF_8);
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
            byte[] plainBytes = decryptPayloadMultiTier(decoded, isSm4);
            return Optional.of(new String(plainBytes, StandardCharsets.UTF_8));
        } catch (Exception e) {
            log.trace("Silent password trial decryption failed: {}", e.getMessage());
            return Optional.empty();
        }
    }

    private static byte[] decryptPayloadMultiTier(byte[] decoded, boolean isSm4) throws Exception {
        Exception lastEx = null;
        if (isSm4) {
            byte[] shared = sharedPassphraseSm4Key;
            if (shared != null) {
                try {
                    return decryptSm4Bytes(decoded, shared);
                } catch (Exception ex) {
                    lastEx = ex;
                }
            }
            try {
                return decryptSm4Bytes(decoded, PRIMARY_SM4_KEY);
            } catch (Exception ex) {
                lastEx = ex;
            }
            try {
                return decryptSm4Bytes(decoded, LEGACY_SM4_KEY);
            } catch (Exception ex) {
                throw lastEx != null ? lastEx : ex;
            }
        } else {
            SecretKey shared = sharedPassphraseAesKey;
            if (shared != null) {
                try {
                    return decryptAesBytes(decoded, shared);
                } catch (Exception ex) {
                    lastEx = ex;
                }
            }
            try {
                return decryptAesBytes(decoded, PRIMARY_SECRET_KEY);
            } catch (Exception ex) {
                lastEx = ex;
            }
            try {
                return decryptAesBytes(decoded, LEGACY_SECRET_KEY);
            } catch (Exception ex) {
                throw lastEx != null ? lastEx : ex;
            }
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
        if (isSm4) {
            return decryptSm4Bytes(decoded, usePrimaryKey ? PRIMARY_SM4_KEY : LEGACY_SM4_KEY);
        }
        return decryptAesBytes(decoded, usePrimaryKey ? PRIMARY_SECRET_KEY : LEGACY_SECRET_KEY);
    }

    private static byte[] decryptSm4Bytes(byte[] decoded, byte[] key) throws Exception {
        ByteBuffer buffer = ByteBuffer.wrap(decoded);
        byte[] iv = new byte[GCM_IV_LENGTH];
        buffer.get(iv);
        byte[] encryptedBytes = new byte[buffer.remaining()];
        buffer.get(encryptedBytes);
        return NationalSmCrypto.sm4GcmDecrypt(key, iv, null, encryptedBytes);
    }

    private static byte[] decryptAesBytes(byte[] decoded, SecretKey key) throws Exception {
        ByteBuffer buffer = ByteBuffer.wrap(decoded);
        byte[] iv = new byte[GCM_IV_LENGTH];
        buffer.get(iv);
        byte[] encryptedBytes = new byte[buffer.remaining()];
        buffer.get(encryptedBytes);
        Cipher cipher = Cipher.getInstance(TRANSFORMATION);
        GCMParameterSpec spec = new GCMParameterSpec(GCM_TAG_LENGTH, iv);
        cipher.init(Cipher.DECRYPT_MODE, key, spec);
        return cipher.doFinal(encryptedBytes);
    }
}
