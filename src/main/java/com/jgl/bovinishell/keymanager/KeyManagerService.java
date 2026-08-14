package com.jgl.bovinishell.keymanager;

import org.apache.sshd.common.config.keys.PublicKeyEntry;
import org.apache.sshd.common.config.keys.writer.openssh.OpenSSHKeyPairResourceWriter;
import org.apache.sshd.common.config.keys.writer.openssh.OpenSSHKeyEncryptionContext;
import org.apache.sshd.common.util.security.SecurityUtils;

import net.i2p.crypto.eddsa.EdDSASecurityProvider;
import net.i2p.crypto.eddsa.spec.EdDSANamedCurveTable;
import net.i2p.crypto.eddsa.spec.EdDSAParameterSpec;

import java.io.File;
import java.io.FileOutputStream;
import java.nio.file.Files;
import java.security.KeyPair;
import java.security.KeyPairGenerator;
import java.security.Security;
import com.jgl.bovinishell.config.AppConstants;

/**
 * 密钥管理核心服务类。
 * <p>
 * 负责底层的 SSH 密钥对（RSA / Ed25519）生成、文件落盘以及读取公钥等操作。
 * <p>
 * 私钥以 OpenSSH 私钥格式（{@code -----BEGIN OPENSSH PRIVATE KEY-----}）落盘，由 Apache SSHD 原生加载。
 * 算法提供方：RSA 由 JDK 21 内置 SunRsaSign 提供；Ed25519 由 {@code net.i2p.crypto:eddsa}
 * （Apache SSHD 的 EdDSA 支撑库）提供 —— SSHD 不使用 JDK 内置的 Ed25519 引擎。不再依赖笨重的 BouncyCastle。
 */

public class KeyManagerService {

    /**
     * 确保 Apache SSHD 的 Ed25519（EdDSA）能力可用。
     * <p>
     * SSHD 的 {@code SecurityUtils.register()} 为 private 且不提供静态注册块，仅在首次调用
     * {@link SecurityUtils#isEDDSACurveSupported()} 等 public 方法时懒触发。若在任何 sshd 密钥
     * （写入或加载）之前未完成注册，Ed25519 解码器为 null，导致私钥无法解析 / 主机密钥无法校验。
     * 因此必须在应用启动及 Ed25519 密钥生成前显式触发一次。
     * <p>
     * 同时把 {@link EdDSASecurityProvider} 注册进 JCE（幂等），供 Ed25519 密钥生成使用。
     * 该方法可安全重复调用。
     */
    public static void ensureEdDSASupport() {
        if (Security.getProvider(EdDSASecurityProvider.PROVIDER_NAME) == null) {
            Security.addProvider(new EdDSASecurityProvider());
        }
        // 触发 sshd 内部懒注册（EdDSA 解码器），必须在任何 sshd 密钥操作之前执行
        SecurityUtils.isEDDSACurveSupported();
    }

    /**
     * 用户根目录下的 .ssh 文件夹路径，作为默认的密钥生成落地目录
     */
    private static final String SSH_DIR = AppConstants.SSH_CONFIG_DIR;

    /**
     * 生成 Ed25519 类型的 SSH 密钥对。
     * Ed25519 具有体积小、安全性高、生成速度快的优点，是当前推荐的 SSH 登录密钥类型。
     * <p>
     * 注意：Apache SSHD 的 Ed25519（EdDSA）能力由 {@code net.i2p.crypto:eddsa} 支撑，
     * <b>不使用</b> JDK 21 内置的 Ed25519 引擎（SSHD 不会调用 JCE 的 EdDSA Provider）。
     * 因此必须用 eddsa Provider 生成密钥，否则 sshd 的 {@code OpenSSHKeyPairResourceWriter}
     * 在写入时会因类型转换失败而抛 {@code ClassCastException}。RSA 仍由 JDK 内置 SunRsaSign 提供。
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
        // 必须经由 eddsa Provider 生成，且需在 sshd 加载/写入前完成 EdDSA 注册
        ensureEdDSASupport();
        KeyPairGenerator kpg = KeyPairGenerator.getInstance("EdDSA", EdDSASecurityProvider.PROVIDER_NAME);
        kpg.initialize((EdDSAParameterSpec) EdDSANamedCurveTable.getByName("Ed25519"));
        KeyPair kp = kpg.generateKeyPair();
        writePrivateKey(kp, privFile);
        writePublicKey(kp, comment, pubFile);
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
