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

public class KeyManagerService {
    
    private static final String SSH_DIR = System.getProperty("user.home") + File.separator + ".ssh";

    public static List<File> listPrivateKeys() {
        File dir = new File(SSH_DIR);
        if (!dir.exists()) {
            dir.mkdirs();
            return new ArrayList<>();
        }

        try (Stream<Path> stream = Files.list(dir.toPath())) {
            return stream
                    .map(Path::toFile)
                    .filter(File::isFile)
                    .filter(f -> !f.getName().endsWith(".pub"))
                    .filter(f -> !f.getName().equals("known_hosts"))
                    .filter(f -> !f.getName().equals("config"))
                    .filter(f -> !f.getName().equals("authorized_keys"))
                    .collect(Collectors.toList());
        } catch (Exception e) {
            e.printStackTrace();
            return new ArrayList<>();
        }
    }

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
