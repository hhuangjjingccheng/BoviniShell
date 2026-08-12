package com.jgl.bovinishell.utils;

import java.io.File;
import java.nio.file.Files;
import java.security.KeyFactory;
import java.security.PublicKey;
import java.security.spec.X509EncodedKeySpec;
import java.util.Base64;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import com.jgl.bovinishell.config.AppConstants;
import io.jsonwebtoken.Claims;
import io.jsonwebtoken.Jws;
import io.jsonwebtoken.Jwts;
import io.jsonwebtoken.ExpiredJwtException;

/**
 * 许可证管理工具类，用于管理系统的激活状态及许可证验证。
 */
public class LicenseManager {
    private static final Logger log = LoggerFactory.getLogger(LicenseManager.class);
    
    private static final String LICENSE_FILE = AppConstants.APP_DATA_DIR + File.separator + "license.key";
    
    // BoviniShell 公钥 (Base64) - 与 eum-project 中的私钥配对
    private static final String PUBLIC_KEY_BASE64 = 
        "MIIBIjANBgkqhkiG9w0BAQEFAAOCAQ8AMIIBCgKCAQEAilMm45VpFasTXphDstNmDe7CvuWy" +
        "WmkNOpXhNdNXhxIQrvmrzQ++QO5x46vea/yNHthlKqI3B9gwZyUP2wPqu5A5/4v4tQQyEVoH" +
        "e8UVH8TDC0aM7epbhdQqjyH4sa7alEoHOv3V0GR3V/2SWdNqWVifesVg636uxIc64DwQ3tyO" +
        "I04TjFDUxWd8OQYP8DAjrQwJzs/B9ftnV/bG1rVt/Zr68R5OoLpEIMfcSPXrTOhKlLACmx1b" +
        "x+Z5CUha/tekxbua/trOgs8n3Hu3vvPMjoXa7g6dq4AN0cN1Rwte0h9C2G37o1kXu/bSE3i/" +
        "j9MJDc8F0r9Nw93YG7/9YlsCTwIDAQAB";
    
    private static Boolean isActivated = null;
    private static PublicKey rsaPublicKey = null;

    /**
     * 获取 RSA 公钥对象
     * 
     * @return RSA 公钥对象
     * @throws Exception 如果公钥解析或生成失败
     */
    private static PublicKey getPublicKey() throws Exception {
        if (rsaPublicKey == null) {
            byte[] keyBytes = Base64.getDecoder().decode(PUBLIC_KEY_BASE64);
            X509EncodedKeySpec spec = new X509EncodedKeySpec(keyBytes);
            KeyFactory kf = KeyFactory.getInstance("RSA");
            rsaPublicKey = kf.generatePublic(spec);
        }
        return rsaPublicKey;
    }

    /**
     * 检查当前系统是否已激活
     * 
     * @return 如果系统已激活则返回 true，否则返回 false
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
     * 
     * @param licenseKey 用户输入的激活码
     * @return 如果激活成功则返回 true，否则返回 false
     */
    public static boolean activate(String licenseKey) {
        if (licenseKey == null || licenseKey.trim().isEmpty()) return false;
        licenseKey = licenseKey.trim();
        
        if (verifyLicense(MachineUtils.getMachineId(), licenseKey)) {
            try {
                // 确保父目录存在
                File file = new File(LICENSE_FILE);
                if (file.getParentFile() != null && !file.getParentFile().exists()) {
                    file.getParentFile().mkdirs();
                }
                Files.writeString(file.toPath(), licenseKey);
                isActivated = true;
                return true;
            } catch (Exception e) {
                log.error("Failed to save license key", e);
            }
        }
        return false;
    }

    /**
     * 验证许可证核心逻辑 (基于 JWT 和 RSA 公钥)
     * 
     * @param machineId 机器指纹
     * @param licenseKey 用户输入的激活码
     * @return 如果验证通过则返回 true，否则返回 false
     */
    private static boolean verifyLicense(String machineId, String licenseKey) {
        try {
            // 解析并验证 JWT 签名，如果篡改、格式错误或过期，会直接抛出异常
            Jws<Claims> jws = Jwts.parserBuilder()
                    .setSigningKey(getPublicKey())
                    .build()
                    .parseClaimsJws(licenseKey);
            
            Claims claims = jws.getBody();
            String licensedMachineId = claims.get("machineId", String.class);
            
            // 比对机器码是否与当前本机匹配
            if (machineId != null && machineId.equals(licensedMachineId)) {
                return true;
            } else {
                log.warn("License key machineId mismatch. Expected: {}, Got: {}", machineId, licensedMachineId);
                return false;
            }
        } catch (ExpiredJwtException e) {
            log.error("License has expired!");
            return false;
        } catch (Exception e) {
            log.error("License verification failed: {}", e.getMessage());
            return false;
        }
    }
}
