package com.jgl.bovinishell.keymanager;

import com.jgl.bovinishell.config.AppConstants;
import com.jgl.bovinishell.crypto.NationalSmCrypto;
import org.apache.sshd.common.config.keys.PublicKeyEntry;
import org.apache.sshd.common.config.keys.writer.openssh.OpenSSHKeyPairResourceWriter;
import org.apache.sshd.common.config.keys.writer.openssh.OpenSSHKeyEncryptionContext;
import org.apache.sshd.common.util.security.SecurityUtils;
import org.bouncycastle.jce.provider.BouncyCastleProvider;

import java.io.File;
import java.io.FileOutputStream;
import java.nio.file.Files;
import java.security.KeyPair;
import java.security.KeyPairGenerator;
import java.security.Security;
import java.util.Base64;
import java.util.concurrent.locks.ReentrantLock;

/**
 * 密钥管理核心服务类。
 * <p>
 * 负责底层的 SSH 密钥对（RSA / Ed25519）生成、文件落盘以及读取公钥等操作。
 * <p>
 * 私钥以 OpenSSH 私钥格式（{@code -----BEGIN OPENSSH PRIVATE KEY-----}）落盘，由 Apache SSHD 原生加载。
 * 算法提供方：RSA 由 JDK 21 内置 SunRsaSign 提供；Ed25519 由工业级安全标准 {@code org.bouncycastle:bcprov-jdk18on} 提供。
 */

public class KeyManagerService {

    private static final ReentrantLock EDDSA_INIT_LOCK = new ReentrantLock();
    private static volatile boolean edDsaReady = false;

    /**
     * 确保 Apache SSHD 的 Ed25519（EdDSA）能力可用。
     * <p>
     * 自动向 JCE 注册 {@link BouncyCastleProvider}（线程安全幂等），并触发 SSHD 内部安全提供者就绪，
     * 保证 OpenSSH 密钥编码器与解码器在读写密钥前初始化完成。
     * 该方法可安全重复调用（就绪后走 volatile 快速路径零锁开销）。
     */
    public static void ensureEdDSASupport() {
        if (edDsaReady && Security.getProvider(BouncyCastleProvider.PROVIDER_NAME) != null) {
            return;
        }
        EDDSA_INIT_LOCK.lock();
        try {
            if (Security.getProvider(BouncyCastleProvider.PROVIDER_NAME) == null) {
                Security.addProvider(new BouncyCastleProvider());
            }
            // 触发 sshd 内部懒注册（BouncyCastle / EdDSA 解码器），必须在任何 sshd 密钥操作之前执行
            SecurityUtils.isEDDSACurveSupported();
            edDsaReady = true;
        } finally {
            EDDSA_INIT_LOCK.unlock();
        }
    }

    /**
     * 用户根目录下的 .ssh 文件夹路径，作为默认的密钥生成落地目录
     */
    private static final String SSH_DIR = AppConstants.SSH_CONFIG_DIR;

    /**
     * 生成 Ed25519 类型的 SSH 密钥对。
     * Ed25519 具有体积小、安全性高、生成速度快的优点，是当前推荐的 SSH 登录密钥类型。
     * <p>
     * 由 BouncyCastle Provider 生成标准的 Ed25519 密钥对，并由 SSHD 的 {@link OpenSSHKeyPairResourceWriter}
     * 序列化为标准的 OpenSSH 私钥格式。
     *
     * @param comment  公钥的注释信息（如 user@machine）
     * @param filename 密钥文件的名称（如 id_ed25519）
     * @throws Exception 如果文件已存在或生成过程中遇到安全异常
     */
    public static void generateEd25519Key(String comment, String filename) throws Exception {
        File sshDir = new File(SSH_DIR);
        if (!sshDir.exists()) sshDir.mkdirs();
        File privFile = new File(sshDir, filename);
        File pubFile = new File(sshDir, filename + ".pub");
        if (privFile.exists() || pubFile.exists()) {
            throw new Exception("Key file already exists!");
        }
        ensureEdDSASupport();
        KeyPairGenerator kpg = KeyPairGenerator.getInstance("Ed25519", BouncyCastleProvider.PROVIDER_NAME);
        KeyPair kp = kpg.generateKeyPair();
        writePrivateKey(kp, privFile);
        writePublicKey(kp, comment, pubFile);
    }

    /**
     * 生成国家商用密码标准 SM2 椭圆曲线公私钥对（曲线：sm2p256v1）。
     *
     * @param comment  注释信息
     * @param filename 密钥文件名（如 id_sm2）
     * @throws Exception 如果文件已存在或生成过程中遇到安全异常
     */
    public static void generateSM2Key(String comment, String filename) throws Exception {
        File sshDir = new File(SSH_DIR);
        if (!sshDir.exists()) sshDir.mkdirs();
        File privFile = new File(sshDir, filename);
        File pubFile = new File(sshDir, filename + ".pub");
        generateSM2Key(comment, privFile, pubFile);
    }

    /**
     * 生成国家商用密码标准 SM2 椭圆曲线公私钥对到指定目标文件。
     *
     * @param comment  注释信息
     * @param privFile 私钥目标文件
     * @param pubFile  公钥目标文件
     * @throws Exception 如果文件已存在或生成过程中遇到安全异常
     */
    public static void generateSM2Key(String comment, File privFile, File pubFile) throws Exception {
        if (privFile.exists() || pubFile.exists()) {
            throw new Exception("Key file already exists!");
        }
        KeyPair kp = NationalSmCrypto.generateSm2KeyPair();
        writeSm2PrivateKeyPem(kp, privFile);
        writeSm2PublicKeyPem(kp, comment, pubFile);
    }

    private static void writeSm2PrivateKeyPem(KeyPair keyPair, File privFile) throws Exception {
        String base64 = Base64.getMimeEncoder(64, new byte[]{'\n'}).encodeToString(keyPair.getPrivate().getEncoded());
        String pem = "-----BEGIN EC PRIVATE KEY-----\n" + base64 + "\n-----END EC PRIVATE KEY-----\n";
        Files.writeString(privFile.toPath(), pem);
        privFile.setReadable(false, false);
        privFile.setReadable(true, true);
        privFile.setWritable(false, false);
        privFile.setWritable(true, true);
    }

    private static void writeSm2PublicKeyPem(KeyPair keyPair, String comment, File pubFile) throws Exception {
        String base64 = Base64.getMimeEncoder(64, new byte[]{'\n'}).encodeToString(keyPair.getPublic().getEncoded());
        StringBuilder sb = new StringBuilder("-----BEGIN PUBLIC KEY-----\n")
                .append(base64)
                .append("\n-----END PUBLIC KEY-----\n");
        if (comment != null && !comment.isBlank()) {
            sb.append("# ").append(comment.trim()).append("\n");
        }
        Files.writeString(pubFile.toPath(), sb.toString());
    }

    /**
     * 生成 RSA 类型的 SSH 密钥对（默认 2048 位）。
     * 针对部分老旧服务器的兼容性支持。
     * 密钥算法由 JDK 21 内置的 SunRsaSign Provider 提供，无需指定第三方 Provider。
     *
     * @param comment  公钥的注释信息（如 user@machine）
     * @param filename 密钥文件的名称（如 id_rsa）
     * @throws Exception 如果文件已存在或生成过程中遇到安全异常
     */
    public static void generateRSAKey(String comment, String filename) throws Exception {
        File sshDir = new File(SSH_DIR);
        if (!sshDir.exists()) sshDir.mkdirs();
        File privFile = new File(sshDir, filename);
        File pubFile = new File(sshDir, filename + ".pub");
        if (privFile.exists() || pubFile.exists()) {
            throw new Exception("Key file already exists!");
        }
        KeyPairGenerator kpg = KeyPairGenerator.getInstance("RSA");
        kpg.initialize(2048);
        KeyPair kp = kpg.generateKeyPair();
        writePrivateKey(kp, privFile);
        writePublicKey(kp, comment, pubFile);
    }

    /**
     * 以 OpenSSH 私钥格式（{@code -----BEGIN OPENSSH PRIVATE KEY-----}）将私钥写入文件。
     * 使用 Apache SSHD 自带的 {@link OpenSSHKeyPairResourceWriter}，Ed25519 / RSA 均可被 SSHD 原生加载，
     * 无需第三方加密库（Ed25519 依赖 {@code net.i2p.crypto:eddsa}）。
     *
     * @param keyPair  待写入的密钥对
     * @param privFile 私钥目标文件
     * @throws Exception 写入失败
     */
    private static void writePrivateKey(KeyPair keyPair, File privFile) throws Exception {
        try (FileOutputStream fos = new FileOutputStream(privFile)) {
            new OpenSSHKeyPairResourceWriter()
                    .writePrivateKey(keyPair, null, (OpenSSHKeyEncryptionContext) null, fos);
        }
        // 限制私钥文件权限为仅当前用户可读写
        privFile.setReadable(false, false);
        privFile.setReadable(true, true);
        privFile.setWritable(false, false);
        privFile.setWritable(true, true);
    }

    /**
     * 以 OpenSSH 公钥格式（{@code ssh-xxx AAAA... comment}）写入公钥文件。
     *
     * @param keyPair  密钥对
     * @param comment  注释信息（可为空）
     * @param pubFile  公钥目标文件
     * @throws Exception 写入失败
     */
    private static void writePublicKey(KeyPair keyPair, String comment, File pubFile) throws Exception {
        String pubKeyLine = PublicKeyEntry.toString(keyPair.getPublic());
        if (comment != null && !comment.isEmpty()) {
            pubKeyLine += " " + comment;
        }
        Files.writeString(pubFile.toPath(), pubKeyLine);
    }

    /**
     * 根据传入的私钥文件，尝试读取其对应的公钥文件（.pub）内容。
     *
     * @param privateKeyFile 用户导入或生成的私钥 File 对象
     * @return 返回公钥的字符串内容；如果找不到，返回提示信息
     */
    public static String getPublicKeyContent(File privateKeyFile) {
        File pubFile = new File(privateKeyFile.getAbsolutePath() + ".pub");
        if (pubFile.exists()) {
            try {
                return Files.readString(pubFile.toPath());
            } catch (Exception e) {
                return "Failed to read public key.";
            }
        }
        return "Public key file not found (*.pub)";
    }
}
