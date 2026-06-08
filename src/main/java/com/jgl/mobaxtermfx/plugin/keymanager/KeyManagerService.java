package com.jgl.mobaxtermfx.plugin.keymanager;

import org.apache.sshd.common.config.keys.PublicKeyEntry;
import org.apache.sshd.common.config.keys.writer.openssh.OpenSSHKeyPairResourceWriter;
import org.bouncycastle.openssl.jcajce.JcaPEMWriter;

import java.io.File;
import java.io.FileOutputStream;
import java.io.FileWriter;
import java.io.StringWriter;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.security.KeyPair;
import java.security.KeyPairGenerator;
import java.security.Security;
import java.util.ArrayList;
import java.util.List;
import java.util.stream.Collectors;
import java.util.stream.Stream;
import java.util.stream.Stream;

/**
 * 密钥管理核心服务类。
 * 负责底层的 SSH 密钥对（RSA/Ed25519）生成、文件落盘以及读取公钥等操作。
 */
public class KeyManagerService {
    
    /** 用户根目录下的 .ssh 文件夹路径，作为默认的密钥生成落地目录 */
    private static final String SSH_DIR = System.getProperty("user.home") + File.separator + ".ssh";

    /**
     * 生成 Ed25519 类型的 SSH 密钥对。
     * Ed25519 具有体积小、安全性高、生成速度快的优点，是当前推荐的 SSH 登录密钥类型。
     * 
     * @param comment  公钥的注释信息（如 user@machine）
     * @param filename 密钥文件的名称（如 id_ed25519）
     * @throws Exception 如果文件已存在或生成过程中遇到安全异常
     */
    public static void generateEd25519Key(String comment, String filename) throws Exception {
        if (Security.getProvider("BC") == null) {
            Security.addProvider(new org.bouncycastle.jce.provider.BouncyCastleProvider());
        }
        
        File sshDir = new File(SSH_DIR);
        if (!sshDir.exists()) sshDir.mkdirs();

        File privFile = new File(sshDir, filename);
        File pubFile = new File(sshDir, filename + ".pub");

        if (privFile.exists() || pubFile.exists()) {
            throw new Exception("Key file already exists!");
        }

        KeyPairGenerator kpg = KeyPairGenerator.getInstance("Ed25519", "BC");
        KeyPair kp = kpg.generateKeyPair();

        // Write Private Key in OpenSSH format (if OpenSSHKeyPairResourceWriter exists)
        // Or standard PEM using BouncyCastle
        try (JcaPEMWriter pemWriter = new JcaPEMWriter(new FileWriter(privFile))) {
            pemWriter.writeObject(kp.getPrivate());
        }
        
        // Ensure private key permissions (simulated here, Java NIO handles this better)
        privFile.setReadable(false, false);
        privFile.setReadable(true, true);
        privFile.setWritable(false, false);
        privFile.setWritable(true, true);

        // Write Public Key in OpenSSH format
        String pubKeyLine = PublicKeyEntry.toString(kp.getPublic());
        if (comment != null && !comment.isEmpty()) {
            pubKeyLine += " " + comment;
        }
        Files.writeString(pubFile.toPath(), pubKeyLine);
    }
    /**
     * 生成 RSA 类型的 SSH 密钥对（默认 2048 位）。
     * 针对部分老旧服务器的兼容性支持。
     * 
     * @param comment  公钥的注释信息（如 user@machine）
     * @param filename 密钥文件的名称（如 id_rsa）
     * @throws Exception 如果文件已存在或生成过程中遇到安全异常
     */
    public static void generateRSAKey(String comment, String filename) throws Exception {
        if (Security.getProvider("BC") == null) {
            Security.addProvider(new org.bouncycastle.jce.provider.BouncyCastleProvider());
        }
        
        File sshDir = new File(SSH_DIR);
        if (!sshDir.exists()) sshDir.mkdirs();

        File privFile = new File(sshDir, filename);
        File pubFile = new File(sshDir, filename + ".pub");

        if (privFile.exists() || pubFile.exists()) {
            throw new Exception("Key file already exists!");
        }

        KeyPairGenerator kpg = KeyPairGenerator.getInstance("RSA", "BC");
        kpg.initialize(2048);
        KeyPair kp = kpg.generateKeyPair();

        try (JcaPEMWriter pemWriter = new JcaPEMWriter(new FileWriter(privFile))) {
            pemWriter.writeObject(kp.getPrivate());
        }
        
        privFile.setReadable(false, false);
        privFile.setReadable(true, true);
        privFile.setWritable(false, false);
        privFile.setWritable(true, true);

        String pubKeyLine = PublicKeyEntry.toString(kp.getPublic());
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
