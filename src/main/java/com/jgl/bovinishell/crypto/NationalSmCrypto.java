package com.jgl.bovinishell.crypto;

import com.jgl.bovinishell.exception.ErrorCode;
import com.jgl.bovinishell.exception.ProgramException;
import org.bouncycastle.crypto.digests.SM3Digest;
import org.bouncycastle.crypto.engines.SM2Engine;
import org.bouncycastle.crypto.generators.PKCS5S2ParametersGenerator;
import org.bouncycastle.crypto.params.ECDomainParameters;
import org.bouncycastle.crypto.params.ECPrivateKeyParameters;
import org.bouncycastle.crypto.params.ECPublicKeyParameters;
import org.bouncycastle.crypto.params.KeyParameter;
import org.bouncycastle.crypto.params.ParametersWithRandom;
import org.bouncycastle.jcajce.provider.asymmetric.ec.BCECPrivateKey;
import org.bouncycastle.jcajce.provider.asymmetric.ec.BCECPublicKey;
import org.bouncycastle.jce.provider.BouncyCastleProvider;
import org.bouncycastle.jce.spec.ECParameterSpec;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import javax.crypto.Cipher;
import javax.crypto.spec.GCMParameterSpec;
import javax.crypto.spec.SecretKeySpec;
import java.nio.charset.StandardCharsets;
import java.security.KeyPair;
import java.security.KeyPairGenerator;
import java.security.PrivateKey;
import java.security.PublicKey;
import java.security.SecureRandom;
import java.security.Security;
import java.security.Signature;
import java.security.spec.ECGenParameterSpec;
import java.util.Arrays;
import java.util.HexFormat;

/**
 * 国家商用密码算法套件（商密 SM2 / SM3 / SM4-GCM）。
 * <p>
 * 基于工程自带的 BouncyCastle 1.86 原生底层引擎实现，零新增第三方 Maven 依赖：
 * <ul>
 *   <li><b>SM3 密码杂凑</b>：256 位强抗碰撞散列算法，作为数字签名与密钥派生的核心哈希引擎；</li>
 *   <li><b>PBKDF2-HMAC-SM3</b>：符合信创密评标准的密钥派生函数，防彩虹表暴力破解；</li>
 *   <li><b>SM4-128-GCM 认证加密</b>：128 位分组密码配合伽罗瓦计数器模式，提供带 128 位 Tag 的机密性与完整性保障；</li>
 *   <li><b>SM2 椭圆曲线公钥密码</b>：基于 sm2p256v1 曲线，提供高强度非对称签名/验签及公钥加密能力。</li>
 * </ul>
 */
public final class NationalSmCrypto {
    private static final Logger log = LoggerFactory.getLogger(NationalSmCrypto.class);

    public static final String PROVIDER_NAME = BouncyCastleProvider.PROVIDER_NAME;
    public static final String SM2_CURVE_NAME = "sm2p256v1";
    public static final String KDF_LABEL_SM3 = "PBKDF2-HMAC-SM3";
    public static final String CIPHER_LABEL_SM4 = "SM4-128-GCM";
    public static final String CIPHER_TRANSFORMATION_SM4_GCM = "SM4/GCM/NoPadding";
    public static final String SIGNATURE_ALGORITHM_SM2 = "SM3withSM2";

    public static final int SM4_KEY_BITS = 128;
    public static final int SM4_KEY_BYTES = 16;
    public static final int SM4_GCM_IV_BYTES = 12;
    public static final int SM4_GCM_TAG_BITS = 128;

    private static final SecureRandom SECURE_RANDOM = new SecureRandom();

    static {
        ensureBouncyCastleProvider();
    }

    private NationalSmCrypto() {
    }

    /**
     * 确保 BouncyCastle 安全提供者已正确注册至全局 JCA 链。
     */
    public static void ensureBouncyCastleProvider() {
        if (Security.getProvider(PROVIDER_NAME) == null) {
            Security.addProvider(new BouncyCastleProvider());
        }
    }

    /**
     * 计算输入字节的 SM3 散列摘要（256 位）。
     *
     * @param data 输入数据
     * @return 32 字节 SM3 摘要
     */
    public static byte[] sm3(byte[] data) {
        if (data == null) {
            throw new ProgramException(ErrorCode.PROGRAM_INVALID_PARAMETER, "SM3 待散列数据不能为空");
        }
        SM3Digest digest = new SM3Digest();
        digest.update(data, 0, data.length);
        byte[] hash = new byte[digest.getDigestSize()];
        digest.doFinal(hash, 0);
        return hash;
    }

    /**
     * 计算输入字节的十六进制小写 SM3 散列摘要。
     *
     * @param data 输入数据
     * @return 64 字符十六进制摘要
     */
    public static String sm3Hex(byte[] data) {
        return HexFormat.of().formatHex(sm3(data));
    }

    /**
     * 基于 PBKDF2-HMAC-SM3 密钥派生算法，从主密码与盐值派生 128 位 SM4 对称密钥。
     *
     * @param password   主密码字符数组
     * @param salt       随机盐值字节（建议不少于 16 字节）
     * @param iterations 迭代次数（建议不少于 10,000 次）
     * @return 16 字节（128 位）SM4 密钥字节
     */
    public static byte[] deriveSm4Key(char[] password, byte[] salt, int iterations) {
        if (password == null || password.length == 0) {
            throw new ProgramException(ErrorCode.PROGRAM_INVALID_PARAMETER, "派生主密码不能为空");
        }
        if (salt == null || salt.length == 0) {
            throw new ProgramException(ErrorCode.PROGRAM_INVALID_PARAMETER, "派生盐值不能为空");
        }
        int effectiveIterations = Math.max(1000, iterations);
        byte[] passwordBytes = new String(password).getBytes(StandardCharsets.UTF_8);
        try {
            PKCS5S2ParametersGenerator generator = new PKCS5S2ParametersGenerator(new SM3Digest());
            generator.init(passwordBytes, salt, effectiveIterations);
            KeyParameter keyParam = (KeyParameter) generator.generateDerivedParameters(SM4_KEY_BITS);
            return keyParam.getKey();
        } finally {
            // 清理临时密码字节
            Arrays.fill(passwordBytes, (byte) 0);
        }
    }

    /**
     * 使用 SM4-GCM 进行带关联数据（AAD）的认证加密。
     *
     * @param key       16 字节 SM4 密钥
     * @param iv        12 字节初始化向量
     * @param aad       附加认证数据（可为 null）
     * @param plaintext 明文字节
     * @return 密文与 128 位认证标签（Tag）连接体
     */
    public static byte[] sm4GcmEncrypt(byte[] key, byte[] iv, byte[] aad, byte[] plaintext) {
        if (key == null || key.length != SM4_KEY_BYTES) {
            throw new ProgramException(ErrorCode.PROGRAM_INVALID_PARAMETER, "SM4 密钥长度必须为 16 字节");
        }
        if (iv == null || iv.length != SM4_GCM_IV_BYTES) {
            throw new ProgramException(ErrorCode.PROGRAM_INVALID_PARAMETER, "SM4-GCM IV 长度必须为 12 字节");
        }
        if (plaintext == null) {
            throw new ProgramException(ErrorCode.PROGRAM_INVALID_PARAMETER, "明文数据不能为空");
        }
        try {
            ensureBouncyCastleProvider();
            Cipher cipher = Cipher.getInstance(CIPHER_TRANSFORMATION_SM4_GCM, PROVIDER_NAME);
            SecretKeySpec keySpec = new SecretKeySpec(key, "SM4");
            GCMParameterSpec gcmSpec = new GCMParameterSpec(SM4_GCM_TAG_BITS, iv);
            cipher.init(Cipher.ENCRYPT_MODE, keySpec, gcmSpec);
            if (aad != null && aad.length > 0) {
                cipher.updateAAD(aad);
            }
            return cipher.doFinal(plaintext);
        } catch (Exception e) {
            throw new ProgramException(ErrorCode.PROGRAM_STATE_ERROR, "SM4-GCM 加密失败: " + e.getMessage(), e);
        }
    }

    /**
     * 使用 SM4-GCM 进行认证解密与防篡改验证。
     *
     * @param key        16 字节 SM4 密钥
     * @param iv         12 字节初始化向量
     * @param aad        附加认证数据（必须与加密时严格一致）
     * @param ciphertext 密文与认证标签连接体
     * @return 解密后的原始明文字节
     */
    public static byte[] sm4GcmDecrypt(byte[] key, byte[] iv, byte[] aad, byte[] ciphertext) {
        if (key == null || key.length != SM4_KEY_BYTES) {
            throw new ProgramException(ErrorCode.PROGRAM_INVALID_PARAMETER, "SM4 密钥长度必须为 16 字节");
        }
        if (iv == null || iv.length != SM4_GCM_IV_BYTES) {
            throw new ProgramException(ErrorCode.PROGRAM_INVALID_PARAMETER, "SM4-GCM IV 长度必须为 12 字节");
        }
        if (ciphertext == null || ciphertext.length <= 16) {
            throw new ProgramException(ErrorCode.PROGRAM_INVALID_PARAMETER, "待解密 SM4-GCM 密文数据非法");
        }
        try {
            ensureBouncyCastleProvider();
            Cipher cipher = Cipher.getInstance(CIPHER_TRANSFORMATION_SM4_GCM, PROVIDER_NAME);
            SecretKeySpec keySpec = new SecretKeySpec(key, "SM4");
            GCMParameterSpec gcmSpec = new GCMParameterSpec(SM4_GCM_TAG_BITS, iv);
            cipher.init(Cipher.DECRYPT_MODE, keySpec, gcmSpec);
            if (aad != null && aad.length > 0) {
                cipher.updateAAD(aad);
            }
            return cipher.doFinal(ciphertext);
        } catch (Exception e) {
            throw new ProgramException(ErrorCode.PROGRAM_STATE_ERROR, "SM4-GCM 解密或完整性校验失败: " + e.getMessage(), e);
        }
    }

    /**
     * 生成符合国密标准的 SM2 椭圆曲线密钥对（曲线：sm2p256v1）。
     *
     * @return SM2 密钥对
     */
    public static KeyPair generateSm2KeyPair() {
        try {
            ensureBouncyCastleProvider();
            KeyPairGenerator generator = KeyPairGenerator.getInstance("EC", PROVIDER_NAME);
            generator.initialize(new ECGenParameterSpec(SM2_CURVE_NAME), SECURE_RANDOM);
            return generator.generateKeyPair();
        } catch (Exception e) {
            throw new ProgramException(ErrorCode.PROGRAM_STATE_ERROR, "生成国密 SM2 密钥对失败: " + e.getMessage(), e);
        }
    }

    /**
     * 使用 SM2 私钥对数据计算 SM3withSM2 数字签名。
     *
     * @param privateKey SM2 私钥
     * @param data       待签名原文字节
     * @return 数字签名 DER 编码字节
     */
    public static byte[] sm2Sign(PrivateKey privateKey, byte[] data) {
        if (privateKey == null || data == null) {
            throw new ProgramException(ErrorCode.PROGRAM_INVALID_PARAMETER, "签名私钥与数据均不能为空");
        }
        try {
            ensureBouncyCastleProvider();
            Signature signature = Signature.getInstance(SIGNATURE_ALGORITHM_SM2, PROVIDER_NAME);
            signature.initSign(privateKey, SECURE_RANDOM);
            signature.update(data);
            return signature.sign();
        } catch (Exception e) {
            throw new ProgramException(ErrorCode.PROGRAM_STATE_ERROR, "SM2 签名计算失败: " + e.getMessage(), e);
        }
    }

    /**
     * 使用 SM2 公钥对数据进行 SM3withSM2 验签。
     *
     * @param publicKey     SM2 公钥
     * @param data          原始数据字节
     * @param signatureData 签名 DER 编码字节
     * @return 验签通过返回 true，伪造或篡改返回 false
     */
    public static boolean sm2Verify(PublicKey publicKey, byte[] data, byte[] signatureData) {
        if (publicKey == null || data == null || signatureData == null) {
            return false;
        }
        try {
            ensureBouncyCastleProvider();
            Signature signature = Signature.getInstance(SIGNATURE_ALGORITHM_SM2, PROVIDER_NAME);
            signature.initVerify(publicKey);
            signature.update(data);
            return signature.verify(signatureData);
        } catch (Exception e) {
            log.debug("SM2 签名校验异常: {}", e.getMessage());
            return false;
        }
    }

    /**
     * 使用 SM2 公钥加密数据（采用 C1C3C2 标准排列格式）。
     *
     * @param publicKey SM2 公钥
     * @param plaintext 明文字节
     * @return 密文字节
     */
    public static byte[] sm2Encrypt(PublicKey publicKey, byte[] plaintext) {
        if (!(publicKey instanceof BCECPublicKey bcecPublicKey)) {
            throw new ProgramException(ErrorCode.PROGRAM_INVALID_PARAMETER, "公钥必须为 BouncyCastle SM2 公钥实例");
        }
        if (plaintext == null) {
            throw new ProgramException(ErrorCode.PROGRAM_INVALID_PARAMETER, "待加密明文不能为空");
        }
        try {
            ECParameterSpec spec = bcecPublicKey.getParameters();
            ECDomainParameters domainParams = new ECDomainParameters(spec.getCurve(), spec.getG(), spec.getN(), spec.getH());
            ECPublicKeyParameters pubKeyParams = new ECPublicKeyParameters(bcecPublicKey.getQ(), domainParams);

            SM2Engine engine = new SM2Engine(SM2Engine.Mode.C1C3C2);
            engine.init(true, new ParametersWithRandom(pubKeyParams, SECURE_RANDOM));
            return engine.processBlock(plaintext, 0, plaintext.length);
        } catch (Exception e) {
            throw new ProgramException(ErrorCode.PROGRAM_STATE_ERROR, "SM2 公钥加密失败: " + e.getMessage(), e);
        }
    }

    /**
     * 使用 SM2 私钥解密数据（C1C3C2 标准排列格式）。
     *
     * @param privateKey SM2 私钥
     * @param ciphertext 密文字节
     * @return 解密后的原始明文字节
     */
    public static byte[] sm2Decrypt(PrivateKey privateKey, byte[] ciphertext) {
        if (!(privateKey instanceof BCECPrivateKey bcecPrivateKey)) {
            throw new ProgramException(ErrorCode.PROGRAM_INVALID_PARAMETER, "私钥必须为 BouncyCastle SM2 私钥实例");
        }
        if (ciphertext == null || ciphertext.length == 0) {
            throw new ProgramException(ErrorCode.PROGRAM_INVALID_PARAMETER, "待解密密文不能为空");
        }
        try {
            ECParameterSpec spec = bcecPrivateKey.getParameters();
            ECDomainParameters domainParams = new ECDomainParameters(spec.getCurve(), spec.getG(), spec.getN(), spec.getH());
            ECPrivateKeyParameters privKeyParams = new ECPrivateKeyParameters(bcecPrivateKey.getD(), domainParams);

            SM2Engine engine = new SM2Engine(SM2Engine.Mode.C1C3C2);
            engine.init(false, privKeyParams);
            return engine.processBlock(ciphertext, 0, ciphertext.length);
        } catch (Exception e) {
            throw new ProgramException(ErrorCode.PROGRAM_STATE_ERROR, "SM2 私钥解密失败: " + e.getMessage(), e);
        }
    }
}
