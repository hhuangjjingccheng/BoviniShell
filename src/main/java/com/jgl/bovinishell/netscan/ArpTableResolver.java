package com.jgl.bovinishell.netscan;

import com.google.inject.Singleton;
import com.jgl.bovinishell.netscan.engine.WindowsIcmpJnaBridge;
import com.jgl.bovinishell.utils.WindowsWindowUtils;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.io.BufferedReader;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.Locale;
import java.util.Map;
import java.util.concurrent.TimeUnit;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * 零外部依赖的跨平台本机 ARP 缓存表解析器 (ArpTableResolver)。
 * <p>
 * <ul>
 *   <li>Windows：通过 {@link WindowsIcmpJnaBridge#readArpTable()} 直接调用 {@code IPHLPAPI.GetIpNetTable}；</li>
 *   <li>Linux：优先直接读取 {@code /proc/net/arp}（零子进程开销）；</li>
 *   <li>macOS / 其余 POSIX：执行轻量只读 {@code arp -an} 并解析 IPv4 与 MAC 映射。</li>
 * </ul>
 */
@Singleton
public class ArpTableResolver {
    private static final Logger log = LoggerFactory.getLogger(ArpTableResolver.class);

    private static final Pattern ARP_AN_PATTERN = Pattern.compile(
            "\\((\\d{1,3}(?:\\.\\d{1,3}){3})\\)\\s+at\\s+([0-9a-fA-F]{1,2}(?:[:-][0-9a-fA-F]{1,2}){5})"
    );
    private static final Path LINUX_PROC_ARP = Path.of("/proc/net/arp");

    /**
     * 读取当前系统 ARP 缓存映射（key 为 IPv4，value 为规范化大写冒号 MAC，如 {@code AA:BB:CC:DD:EE:FF}）。
     */
    public Map<String, String> readSystemArpTable() {
        if (WindowsWindowUtils.isWindows()) {
            return WindowsIcmpJnaBridge.readArpTable();
        }
        if (Files.isReadable(LINUX_PROC_ARP)) {
            Map<String, String> procMap = readLinuxProcArp(LINUX_PROC_ARP);
            if (!procMap.isEmpty()) {
                return procMap;
            }
        }
        return readUnixArpCommand();
    }

    static Map<String, String> readLinuxProcArp(Path procArpPath) {
        try {
            String content = Files.readString(procArpPath, StandardCharsets.UTF_8);
            return parseLinuxProcArpContent(content);
        } catch (Exception e) {
            log.debug("读取 /proc/net/arp 失败: {}", e.getMessage());
            return Collections.emptyMap();
        }
    }

    /**
     * 解析 Linux {@code /proc/net/arp} 文本内容。
     */
    static Map<String, String> parseLinuxProcArpContent(String content) {
        if (content == null || content.isBlank()) {
            return Collections.emptyMap();
        }
        Map<String, String> result = new LinkedHashMap<>();
        String[] lines = content.split("\\R");
        for (int i = 1; i < lines.length; i++) {
            String line = lines[i].trim();
            if (line.isEmpty()) {
                continue;
            }
            String[] cols = line.split("\\s+");
            if (cols.length < 4) {
                continue;
            }
            String ip = cols[0];
            String mac = normalizeMac(cols[3]);
            if (LanScanConfigValidator.parseIpv4Bytes(ip) != null && mac != null) {
                result.put(ip, mac);
            }
        }
        return Collections.unmodifiableMap(result);
    }

    /**
     * 解析 macOS / BSD / Linux {@code arp -an} 输出文本。
     */
    static Map<String, String> parseArpAnOutput(String output) {
        if (output == null || output.isBlank()) {
            return Collections.emptyMap();
        }
        Map<String, String> result = new LinkedHashMap<>();
        Matcher matcher = ARP_AN_PATTERN.matcher(output);
        while (matcher.find()) {
            String ip = matcher.group(1);
            String mac = normalizeMac(matcher.group(2));
            if (LanScanConfigValidator.parseIpv4Bytes(ip) != null && mac != null) {
                result.put(ip, mac);
            }
        }
        return Collections.unmodifiableMap(result);
    }

    /**
     * 规范化 MAC 字符串为标准 6 段两位大写冒号格式（如 {@code 0:1a:2b:3c:4d:5e -> 00:1A:2B:3C:4D:5E}），
     * 并过滤全 0 与广播地址 {@code FF:FF:FF:FF:FF:FF}。
     */
    public static String normalizeMac(String rawMac) {
        if (rawMac == null || rawMac.isBlank()) {
            return null;
        }
        String[] parts = rawMac.trim().split("[:-]");
        if (parts.length != 6) {
            return null;
        }
        StringBuilder sb = new StringBuilder(17);
        boolean allZero = true;
        boolean allFF = true;
        for (int i = 0; i < 6; i++) {
            String p = parts[i].trim();
            if (p.isEmpty() || p.length() > 2) {
                return null;
            }
            int v;
            try {
                v = Integer.parseInt(p, 16);
            } catch (NumberFormatException e) {
                return null;
            }
            if (v != 0) {
                allZero = false;
            }
            if (v != 0xFF) {
                allFF = false;
            }
            if (i > 0) {
                sb.append(':');
            }
            sb.append(String.format(Locale.ROOT, "%02X", v));
        }
        if (allZero || allFF) {
            return null;
        }
        return sb.toString();
    }

    private Map<String, String> readUnixArpCommand() {
        Process process = null;
        try {
            ProcessBuilder pb = new ProcessBuilder("arp", "-an");
            pb.redirectErrorStream(true);
            process = pb.start();
            StringBuilder out = new StringBuilder();
            try (BufferedReader reader = new BufferedReader(
                    new InputStreamReader(process.getInputStream(), StandardCharsets.UTF_8))) {
                String line;
                while ((line = reader.readLine()) != null) {
                    out.append(line).append('\n');
                }
            }
            if (!process.waitFor(2, TimeUnit.SECONDS)) {
                process.destroyForcibly();
                return Collections.emptyMap();
            }
            return parseArpAnOutput(out.toString());
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            if (process != null) {
                process.destroyForcibly();
            }
            return Collections.emptyMap();
        } catch (Exception e) {
            log.debug("执行 arp -an 读取本机 ARP 表失败: {}", e.getMessage());
            if (process != null) {
                process.destroyForcibly();
            }
            return Collections.emptyMap();
        }
    }
}
