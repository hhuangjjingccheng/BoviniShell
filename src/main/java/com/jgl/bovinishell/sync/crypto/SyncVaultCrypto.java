package com.jgl.bovinishell.sync.crypto;

import com.jgl.bovinishell.config.AppConstants;
import com.jgl.bovinishell.config.I18nKeys;
import com.jgl.bovinishell.crypto.NationalSmCrypto;
import com.jgl.bovinishell.exception.ErrorCode;
import com.jgl.bovinishell.exception.ServerException;
import com.jgl.bovinishell.sync.model.SyncVaultEnvelope;
import com.jgl.bovinishell.utils.I18nUtils;

import javax.crypto.AEADBadTagException;
import javax.crypto.Cipher;
import javax.crypto.SecretKey;
import javax.crypto.SecretKeyFactory;
import javax.crypto.spec.GCMParameterSpec;
import javax.crypto.spec.PBEKeySpec;
import javax.crypto.spec.SecretKeySpec;
import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.SecureRandom;
import java.time.Instant;
import java.util.Base64;
import java.util.HexFormat;
import java.util.zip.GZIPInputStream;
import java.util.zip.GZIPOutputStream;

/**
 * 无服务器云同步零知识端到端加解密引擎 (SyncVaultCrypto)。
 * <p>
 * 安全机制：
 * <ul>
 *   <li>密钥派生：采用 {@code PBKDF2WithHmacSHA256} 配合每次随机生成的 16 字节盐值派生 256 位密钥；</li>
 *   <li>体积优化：明文 JSON 先经 {@code GZIP} 无损压缩，大幅降低云端传输带宽与 Gist 体积占用；</li>
 *   <li>认证加密：采用 {@code AES/GCM/NoPadding}（12 字节随机 IV + 128 位认证标签），并将信封协议版本、修订号及内容摘要绑定为 AAD（附加认证数据），防止头部篡改与重放攻击。</li>
 * </ul>
 */
public final class SyncVaultCrypto {
    private static final String KDF_ALGORITHM = "PBKDF2WithHmacSHA256";
    private static final String KDF_LABEL = "PBKDF2-HMAC-SHA256";
    private static final String CIPHER_ALGORITHM = "AES";
    private static final String CIPHER_TRANSFORMATION = "AES/GCM/NoPadding";
    private static final String CIPHER_LABEL = "AES-256-GCM";

    private static final int KEY_LENGTH_BITS = 256;
    private static final int SALT_LENGTH_BYTES = 16;
    private static final int GCM_IV_LENGTH_BYTES = 12;
    private static final int GCM_TAG_LENGTH_BITS = 128;
    private static final int MIN_KDF_ITERATIONS = 10_000;
    private static final int MAX_KDF_ITERATIONS = 2_000_000;
    private static final int GZIP_BUFFER_SIZE = 8192;

    private static final SecureRandom SECURE_RANDOM = new SecureRandom();

    private SyncVaultCrypto() {
    }

    /**
     * 使用默认迭代次数封装并加密明文快照 JSON。
     *
     * @param plainJson       序列化后的明文快照 JSON
     * @param canonicalSha256 跨平台规范化内容 SHA-256 摘要（若为空则对 plainJson 计算）
     * @param masterPassword  用户同步主密码
     * @param revision        目标云端递增修订号
     * @param deviceName      当前推送设备名称
     * @return 封装完成的端到端加密信封实体
     */
    public static SyncVaultEnvelope seal(String plainJson, String canonicalSha256,
                                         char[] masterPassword, long revision, String deviceName) {
        return seal(plainJson, canonicalSha256, masterPassword, revision, deviceName,
                AppConstants.CLOUD_SYNC_KDF_ITERATIONS, AppConstants.CIPHER_SUITE_AES_256_GCM);
    }

    /**
     * 使用指定 PBKDF2 迭代次数封装并加密明文快照 JSON（默认使用国际标准 AES-256-GCM）。
     */
    public static SyncVaultEnvelope seal(String plainJson, String canonicalSha256,
                                         char[] masterPassword, long revision,
                                         String deviceName, int kdfIterations) {
        return seal(plainJson, canonicalSha256, masterPassword, revision, deviceName,
                kdfIterations, AppConstants.CIPHER_SUITE_AES_256_GCM);
    }

    /**
     * 使用指定加密套件与 KDF 迭代次数封装并加密明文快照 JSON。
     *
     * @param plainJson       序列化后的明文快照 JSON
     * @param canonicalSha256 跨平台规范化内容摘要
     * @param masterPassword  用户同步主密码
     * @param revision        目标云端递增修订号
     * @param deviceName      当前推送设备名称
     * @param kdfIterations   KDF 迭代次数
     * @param cipherSuite     加密套件（AES_256_GCM 或 GM_SM4_GCM）
     * @return 封装完成的端到端加密信封实体
     */
    public static SyncVaultEnvelope seal(String plainJson, String canonicalSha256,
                                         char[] masterPassword, long revision,
                                         String deviceName, int kdfIterations, String cipherSuite) {
        if (plainJson == null || plainJson.isBlank()) {
            throw new ServerException(ErrorCode.SERVER_CLOUD_SYNC_ERROR, "待加密的同步快照内容不能为空");
        }
        if (masterPassword == null || masterPassword.length == 0) {
            throw new ServerException(ErrorCode.SERVER_CLOUD_SYNC_ERROR,
                    I18nUtils.getString(I18nKeys.CLOUD_SYNC_ERR_MASTER_PASSWORD_EMPTY));
        }
        int effectiveIterations = Math.max(MIN_KDF_ITERATIONS, Math.min(MAX_KDF_ITERATIONS, kdfIterations));
        long effectiveRevision = Math.max(1L, revision);
        boolean isSm4 = AppConstants.CIPHER_SUITE_GM_SM4_GCM.equalsIgnoreCase(cipherSuite);

        try {
            String effectiveSha = (canonicalSha256 != null && !canonicalSha256.isBlank())
                    ? canonicalSha256.trim()
                    : sha256Hex(plainJson.getBytes(StandardCharsets.UTF_8));

            byte[] compressed = gzipCompress(plainJson.getBytes(StandardCharsets.UTF_8));

            byte[] salt = new byte[SALT_LENGTH_BYTES];
            SECURE_RANDOM.nextBytes(salt);

            byte[] iv = new byte[GCM_IV_LENGTH_BYTES];
            SECURE_RANDOM.nextBytes(iv);

            byte[] aad = buildAadBytes(SyncVaultEnvelope.CURRENT_SCHEMA_VERSION, effectiveRevision, effectiveSha);
            byte[] cipherBytes;
            String kdfLabel;
            String cipherLabel;

            if (isSm4) {
                byte[] sm4Key = NationalSmCrypto.deriveSm4Key(masterPassword, salt, effectiveIterations);
                cipherBytes = NationalSmCrypto.sm4GcmEncrypt(sm4Key, iv, aad, compressed);
                kdfLabel = NationalSmCrypto.KDF_LABEL_SM3;
                cipherLabel = NationalSmCrypto.CIPHER_LABEL_SM4;
            } else {
                SecretKey secretKey = deriveAesKey(masterPassword, salt, effectiveIterations);
                Cipher cipher = Cipher.getInstance(CIPHER_TRANSFORMATION);
                GCMParameterSpec gcmSpec = new GCMParameterSpec(GCM_TAG_LENGTH_BITS, iv);
                cipher.init(Cipher.ENCRYPT_MODE, secretKey, gcmSpec);
                cipher.updateAAD(aad);
                cipherBytes = cipher.doFinal(compressed);
                kdfLabel = KDF_LABEL;
                cipherLabel = CIPHER_LABEL;
            }

            SyncVaultEnvelope envelope = new SyncVaultEnvelope();
            envelope.setSchemaVersion(SyncVaultEnvelope.CURRENT_SCHEMA_VERSION);
            envelope.setAppVersion(AppConstants.APP_VERSION);
            envelope.setRevision(effectiveRevision);
            envelope.setUpdatedAt(Instant.now().toString());
            envelope.setDeviceName(deviceName != null && !deviceName.isBlank() ? deviceName.trim() : "Unknown-Device");
            envelope.setPlainSha256(effectiveSha);
            envelope.setKdf(kdfLabel);
            envelope.setKdfIterations(effectiveIterations);
            envelope.setKdfSalt(Base64.getEncoder().encodeToString(salt));
            envelope.setCipher(cipherLabel);
            envelope.setIv(Base64.getEncoder().encodeToString(iv));
            envelope.setPayload(Base64.getEncoder().encodeToString(cipherBytes));
            return envelope;
        } catch (ServerException e) {
            throw e;
        } catch (Exception e) {
            throw new ServerException(ErrorCode.SERVER_CLOUD_SYNC_ERROR, "加密云同步保险箱失败: " + e.getMessage(), e);
        }
    }

    /**
     * 校验并解密远端加密信封，还原内部明文快照 JSON。
     *
     * @param envelope       远端加密信封实体
     * @param masterPassword 用户同步主密码
     * @return 解密并解压后的明文快照 JSON 字符串
     */
    public static String open(SyncVaultEnvelope envelope, char[] masterPassword) {
        if (envelope == null || envelope.getPayload() == null || envelope.getPayload().isBlank()) {
            throw new ServerException(ErrorCode.SERVER_CLOUD_SYNC_ERROR,
                    I18nUtils.getString(I18nKeys.CLOUD_SYNC_ERR_WRONG_MASTER_PASSWORD));
        }
        if (masterPassword == null || masterPassword.length == 0) {
            throw new ServerException(ErrorCode.SERVER_CLOUD_SYNC_ERROR,
                    I18nUtils.getString(I18nKeys.CLOUD_SYNC_ERR_MASTER_PASSWORD_EMPTY));
        }
        int iterations = envelope.getKdfIterations();
        if (iterations < MIN_KDF_ITERATIONS || iterations > MAX_KDF_ITERATIONS) {
            throw new ServerException(ErrorCode.SERVER_CLOUD_SYNC_ERROR,
                    I18nUtils.getString(I18nKeys.CLOUD_SYNC_ERR_WRONG_MASTER_PASSWORD));
        }
        if (envelope.getKdfSalt() == null || envelope.getIv() == null || envelope.getPlainSha256() == null) {
            throw new ServerException(ErrorCode.SERVER_CLOUD_SYNC_ERROR,
                    I18nUtils.getString(I18nKeys.CLOUD_SYNC_ERR_WRONG_MASTER_PASSWORD));
        }

        try {
            byte[] salt = Base64.getDecoder().decode(envelope.getKdfSalt().trim());
            byte[] iv = Base64.getDecoder().decode(envelope.getIv().trim());
            byte[] cipherBytes = Base64.getDecoder().decode(envelope.getPayload().trim());

            if (salt.length < 8 || iv.length != GCM_IV_LENGTH_BYTES || cipherBytes.length <= 16) {
                throw new ServerException(ErrorCode.SERVER_CLOUD_SYNC_ERROR,
                        I18nUtils.getString(I18nKeys.CLOUD_SYNC_ERR_WRONG_MASTER_PASSWORD));
            }

            byte[] aad = buildAadBytes(envelope.getSchemaVersion(), envelope.getRevision(), envelope.getPlainSha256().trim());
            byte[] compressed;

            String cipher = envelope.getCipher();
            boolean isSm4 = cipher != null && cipher.toUpperCase().contains("SM4");

            if (isSm4) {
                byte[] sm4Key = NationalSmCrypto.deriveSm4Key(masterPassword, salt, iterations);
                compressed = NationalSmCrypto.sm4GcmDecrypt(sm4Key, iv, aad, cipherBytes);
            } else {
                SecretKey secretKey = deriveAesKey(masterPassword, salt, iterations);
                Cipher aesCipher = Cipher.getInstance(CIPHER_TRANSFORMATION);
                GCMParameterSpec gcmSpec = new GCMParameterSpec(GCM_TAG_LENGTH_BITS, iv);
                aesCipher.init(Cipher.DECRYPT_MODE, secretKey, gcmSpec);
                aesCipher.updateAAD(aad);
                compressed = aesCipher.doFinal(cipherBytes);
            }

            byte[] plainBytes = gzipDecompress(compressed);
            return new String(plainBytes, StandardCharsets.UTF_8);
        } catch (AEADBadTagException e) {
            throw new ServerException(ErrorCode.SERVER_CLOUD_SYNC_ERROR,
                    I18nUtils.getString(I18nKeys.CLOUD_SYNC_ERR_WRONG_MASTER_PASSWORD), e);
        } catch (ServerException e) {
            throw e;
        } catch (Exception e) {
            throw new ServerException(ErrorCode.SERVER_CLOUD_SYNC_ERROR,
                    I18nUtils.getString(I18nKeys.CLOUD_SYNC_ERR_WRONG_MASTER_PASSWORD), e);
        }
    }

    /**
     * 计算给定字节数组的十六进制 SHA-256 摘要。
     *
     * @param bytes 输入字节数组
     * @return 小写十六进制 SHA-256 字符串
     */
    public static String sha256Hex(byte[] bytes) {
        try {
            MessageDigest md = MessageDigest.getInstance("SHA-256");
            byte[] digest = md.digest(bytes != null ? bytes : new byte[0]);
            return HexFormat.of().formatHex(digest);
        } catch (Exception e) {
            throw new IllegalStateException("SHA-256 算法不可用", e);
        }
    }

    private static SecretKey deriveAesKey(char[] password, byte[] salt, int iterations) throws Exception {
        PBEKeySpec spec = new PBEKeySpec(password, salt, iterations, KEY_LENGTH_BITS);
        try {
            SecretKeyFactory factory = SecretKeyFactory.getInstance(KDF_ALGORITHM);
            byte[] encoded = factory.generateSecret(spec).getEncoded();
            return new SecretKeySpec(encoded, CIPHER_ALGORITHM);
        } finally {
            spec.clearPassword();
        }
    }

    private static byte[] buildAadBytes(int schemaVersion, long revision, String plainSha256) {
        String canonical = "v=" + schemaVersion + "|rev=" + revision + "|sha=" + plainSha256;
        return canonical.getBytes(StandardCharsets.UTF_8);
    }

    private static byte[] gzipCompress(byte[] raw) throws Exception {
        ByteArrayOutputStream baos = new ByteArrayOutputStream(Math.max(256, raw.length / 2));
        try (GZIPOutputStream gzos = new GZIPOutputStream(baos)) {
            gzos.write(raw);
            gzos.finish();
        }
        return baos.toByteArray();
    }

    private static byte[] gzipDecompress(byte[] compressed) throws Exception {
        ByteArrayOutputStream baos = new ByteArrayOutputStream(Math.min(compressed.length * 3, 65536));
        byte[] buffer = new byte[GZIP_BUFFER_SIZE];
        int totalRead = 0;
        try (GZIPInputStream gzis = new GZIPInputStream(new ByteArrayInputStream(compressed))) {
            int n;
            while ((n = gzis.read(buffer)) != -1) {
                totalRead += n;
                if (totalRead > AppConstants.CLOUD_SYNC_MAX_UNCOMPRESSED_BYTES) {
                    throw new ServerException(ErrorCode.SERVER_CLOUD_SYNC_ERROR, "云端同步快照解压体积超出安全上限");
                }
                baos.write(buffer, 0, n);
            }
        }
        return baos.toByteArray();
    }
}
