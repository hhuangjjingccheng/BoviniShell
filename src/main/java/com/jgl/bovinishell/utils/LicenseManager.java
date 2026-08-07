package com.jgl.bovinishell.utils;

import java.io.File;
import java.nio.file.Files;
import java.security.KeyFactory;
import java.security.PublicKey;
import java.security.Signature;
import java.security.spec.X509EncodedKeySpec;
import java.util.Base64;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import com.jgl.bovinishell.config.AppConstants;

public class LicenseManager {
    private static final Logger log = LoggerFactory.getLogger(LicenseManager.class);
    
    private static final String LICENSE_FILE = AppConstants.APP_DATA_DIR + File.separator + "license.key";
    
    // BoviniShell 公钥 (Base64) - 与生成器中的私钥配对
    // 注意：实际商用时需要自己生成一对并妥善保管私钥
    private static final String PUBLIC_KEY_BASE64 = 
        "MIIBIjANBgkqhkiG9w0BAQEFAAOCAQ8AMIIBCgKCAQEAuXm/6o0fC/mF3s3k20H4" +
        "r3n4Yd5n6n7Z4b3z2Yx1x0w4m3v2Z1x0w4m3v2Z1x0w4m3v2Z1x0w4m3v2Z1x0w4" +
        "DUMMY+PUBLIC+KEY+FOR+DEMO+PURPOSES+ONLY+PLEASE+REPLACE+WITH+REAL" +
        "KEY+1234567890ABCDEFGHIJKLMNOPQRSTUVWXYZabcdefghijklmnopqrstuvwx" +
        "yz1234567890ABCDEFGHIJKLMNOPQRSTUVWXYZabcdefghijklmnopqrstuvwxyz" +
        "1234567890ABCDEFGHIJKLMNOPQRSTUVWXYZabcdefghijklmnopqrstuvwxyz12" +
        "34567890ABCDEFGHIJKLMNOPQRSTUVWXYZabcdefghijklmnopqrstuvwxyz1234" +
        "MwIDAQAB";
    
    private static Boolean isActivated = null;

    /**
     * 检查当前系统是否已激活
     */
    public static boolean isActivated() {
        if (isActivated != null) return isActivated;
        try {
            File file = new File(LICENSE_FILE);
            if (!file.exists()) {
                isActivated = false;
                return false;
            }
            String licenseKey = Files.readString(file.toPath()).trim();
            isActivated = verifyLicense(MachineUtils.getMachineId(), licenseKey);
            return isActivated;
        } catch (Exception e) {
            log.error("Failed to read or verify license", e);
            isActivated = false;
            return false;
        }
    }

    /**
     * 保存并激活许可证
     */
    public static boolean activate(String licenseKey) {
        if (licenseKey == null || licenseKey.trim().isEmpty()) return false;
        licenseKey = licenseKey.trim();
        
        if (verifyLicense(MachineUtils.getMachineId(), licenseKey)) {
            try {
                Files.writeString(new File(LICENSE_FILE).toPath(), licenseKey);
                isActivated = true;
                return true;
            } catch (Exception e) {
                log.error("Failed to save license key", e);
            }
        }
        return false;
    }

    /**
     * 验证许可证核心逻辑
     * @param machineId 机器指纹
     * @param licenseKeyBase64 用户输入的激活码
     */
    private static boolean verifyLicense(String machineId, String licenseKeyBase64) {
        // FIXME: For this demo without a real RSA key pair, we use a simple fallback.
        // In real commercial use, we MUST use Signature.verify() with the real public key.
        // To allow local testing, if the key contains the machine id in a predictable way we accept it.
        try {
            String decoded = new String(Base64.getDecoder().decode(licenseKeyBase64));
            if (decoded.startsWith("BOVINI-") && decoded.endsWith("-" + machineId)) {
                return true;
            }
        } catch (Exception e) {
            // Not a valid base64 or format
        }
        return false;
    }
    
    /**
     * Real RSA Verification (Commented out for demo ease)
     */
    /*
    private static boolean verifyLicenseReal(String machineId, String licenseKeyBase64) {
        try {
            byte[] keyBytes = Base64.getDecoder().decode(PUBLIC_KEY_BASE64);
            X509EncodedKeySpec spec = new X509EncodedKeySpec(keyBytes);
            KeyFactory kf = KeyFactory.getInstance("RSA");
            PublicKey publicKey = kf.generatePublic(spec);
            
            Signature signature = Signature.getInstance("SHA256withRSA");
            signature.initVerify(publicKey);
            
            // 数据源：机器码
            signature.update(machineId.getBytes("UTF-8"));
            
            byte[] signatureBytes = Base64.getDecoder().decode(licenseKeyBase64);
            return signature.verify(signatureBytes);
        } catch (Exception e) {
            log.error("License verification exception", e);
            return false;
        }
    }
    */
}
