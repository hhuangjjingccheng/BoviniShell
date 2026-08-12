package com.jgl.bovinishell.utils;

import java.io.BufferedReader;
import java.io.InputStreamReader;
import java.security.MessageDigest;
import java.util.Locale;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * 机器特征工具类。
 * 用于获取当前机器的硬件特征码。
 */
public class MachineUtils {
    private static final Logger log = LoggerFactory.getLogger(MachineUtils.class);

    /**
     * 获取机器的唯一硬件特征码。
     * Mac: 使用 UUID (IOPlatformUUID)
     * Windows: 使用主板序列号 (wmic baseboard get serialnumber)
     * Linux: 使用 machine-id
     *
     * @return SHA-256 哈希后的机器唯一特征码前16位
     */
    public static String getMachineId() {
        String os = System.getProperty("os.name").toLowerCase(Locale.ROOT);
        String machineId = "UNKNOWN";
        try {
            if (os.contains("mac")) {
                machineId = executeCommand("ioreg -rd1 -c IOPlatformExpertDevice | grep IOPlatformUUID | awk '{print $3}' | sed 's/\\\"//g'");
            } else if (os.contains("win")) {
                machineId = executeCommand("wmic baseboard get serialnumber").replace("SerialNumber", "").trim();
            } else {
                machineId = executeCommand("cat /etc/machine-id");
            }
        } catch (Exception e) {
            log.error("Failed to read machine id", e);
        }

        if (machineId == null || machineId.trim().isEmpty() || "UNKNOWN".equals(machineId)) {
            machineId = "FALLBACK-" + System.getProperty("user.name") + "-" + Runtime.getRuntime().availableProcessors();
        }

        return sha256Hex(machineId.trim()).substring(0, 16).toUpperCase();
    }

    /**
     * 在系统终端执行命令并返回输出结果。
     *
     * @param command 要执行的命令字符串
     * @return 命令执行后的标准输出字符串
     * @throws Exception 如果执行命令发生错误
     */
    private static String executeCommand(String command) throws Exception {
        ProcessBuilder builder = new ProcessBuilder();
        if (System.getProperty("os.name").toLowerCase().contains("win")) {
            builder.command("cmd.exe", "/c", command);
        } else {
            builder.command("sh", "-c", command);
        }
        Process process = builder.start();
        BufferedReader reader = new BufferedReader(new InputStreamReader(process.getInputStream()));
        StringBuilder output = new StringBuilder();
        String line;
        while ((line = reader.readLine()) != null) {
            output.append(line).append("\n");
        }
        process.waitFor();
        return output.toString();
    }

    /**
     * 对字符串进行 SHA-256 加密并转换为十六进制表示。
     *
     * @param data 要加密的原始字符串
     * @return 加密后的十六进制字符串，如果失败则返回原始字符串
     */
    private static String sha256Hex(String data) {
        try {
            MessageDigest digest = MessageDigest.getInstance("SHA-256");
            byte[] hash = digest.digest(data.getBytes("UTF-8"));
            StringBuilder hexString = new StringBuilder();
            for (byte b : hash) {
                String hex = Integer.toHexString(0xff & b);
                if (hex.length() == 1) hexString.append('0');
                hexString.append(hex);
            }
            return hexString.toString();
        } catch (Exception e) {
            return data;
        }
    }
}
