package com.jgl.bovinishell.netscan;

import com.google.inject.Singleton;
import com.jgl.bovinishell.netscan.model.SubnetCandidate;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.net.DatagramSocket;
import java.net.Inet4Address;
import java.net.InetAddress;
import java.net.NetworkInterface;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.Enumeration;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;

/**
 * 跨平台本机 IPv4 网段智能探测服务 (SubnetDiscoveryService)。
 * <p>
 * 100% 纯 Java 零发包实现：通过 {@code DatagramSocket.connect("8.8.8.8", 53)} 查询操作系统内核路由表定位主出网源 IP，
 * 再遍历 {@link NetworkInterface} 按默认路由命中、RFC1918 私网段与物理/虚拟网卡特征进行多维度评分。
 */
@Singleton
public class SubnetDiscoveryService {
    private static final Logger log = LoggerFactory.getLogger(SubnetDiscoveryService.class);

    private static final List<String> VIRTUAL_HINTS = List.of(
            "docker", "veth", "br-", "virbr", "vmnet", "vmware", "vbox", "hyper-v",
            "vethernet", "utun", "awdl", "llw", "tun", "tap", "tailscale", "zerotier",
            "wireguard", "wg", "loopback", "wsl"
    );
    private static final List<String> PHYSICAL_HINTS = List.of(
            "en0", "en1", "eth", "wlan", "wi-fi", "wifi", "ethernet", "lan", "enp", "wlp"
    );

    /**
     * 探测本机最优局域网候选网段。
     */
    public Optional<SubnetCandidate> discoverBestSubnet() {
        List<SubnetCandidate> candidates = discoverAllSubnets();
        return candidates.isEmpty() ? Optional.empty() : Optional.of(candidates.get(0));
    }

    /**
     * 枚举并按评分降序返回所有可用的本机 IPv4 候选网段（同一前缀去重取最高分）。
     */
    public List<SubnetCandidate> discoverAllSubnets() {
        String defaultOutboundIp = resolveDefaultOutboundIpv4();
        Map<String, SubnetCandidate> byPrefix = new LinkedHashMap<>();

        try {
            Enumeration<NetworkInterface> interfaces = NetworkInterface.getNetworkInterfaces();
            while (interfaces != null && interfaces.hasMoreElements()) {
                NetworkInterface nif = interfaces.nextElement();
                if (!isUsableInterface(nif)) {
                    continue;
                }
                Enumeration<InetAddress> addresses = nif.getInetAddresses();
                while (addresses.hasMoreElements()) {
                    InetAddress addr = addresses.nextElement();
                    if (!(addr instanceof Inet4Address ipv4)) {
                        continue;
                    }
                    if (!isUsableIpv4(ipv4)) {
                        continue;
                    }
                    String ip = ipv4.getHostAddress();
                    String prefix = extractPrefix(ip);
                    if (prefix == null) {
                        continue;
                    }
                    boolean isDefaultRoute = ip.equals(defaultOutboundIp);
                    int score = scoreCandidate(ip, nif.getName(), nif.getDisplayName(), isDefaultRoute, nif.isVirtual());
                    SubnetCandidate candidate = new SubnetCandidate(
                            prefix,
                            ip,
                            nif.getName() != null ? nif.getName() : "",
                            nif.getDisplayName() != null ? nif.getDisplayName() : "",
                            score,
                            isDefaultRoute
                    );
                    SubnetCandidate existing = byPrefix.get(prefix);
                    if (existing == null || candidate.score() > existing.score()) {
                        byPrefix.put(prefix, candidate);
                    }
                }
            }
        } catch (Exception e) {
            log.debug("枚举本机网卡网段失败: {}", e.getMessage());
        }

        List<SubnetCandidate> sorted = new ArrayList<>(byPrefix.values());
        sorted.sort(Comparator.comparingInt(SubnetCandidate::score).reversed()
                .thenComparing(SubnetCandidate::prefix));
        return List.copyOf(sorted);
    }

    /**
     * 通过 UDP connect 仅查内核路由表获取主出网本地 IPv4（不会产生实际网络发包）。
     */
    private String resolveDefaultOutboundIpv4() {
        try (DatagramSocket socket = new DatagramSocket()) {
            socket.connect(InetAddress.getByName("8.8.8.8"), 53);
            InetAddress local = socket.getLocalAddress();
            if (local instanceof Inet4Address ipv4 && isUsableIpv4(ipv4)) {
                return ipv4.getHostAddress();
            }
        } catch (Exception e) {
            log.trace("查询默认出网路由 IP 失败（离线或无默认网关）: {}", e.getMessage());
        }
        return null;
    }

    private static boolean isUsableInterface(NetworkInterface nif) {
        try {
            return nif != null && nif.isUp() && !nif.isLoopback() && !nif.isPointToPoint();
        } catch (Exception e) {
            return false;
        }
    }

    private static boolean isUsableIpv4(Inet4Address ipv4) {
        return !ipv4.isLoopbackAddress()
                && !ipv4.isLinkLocalAddress()
                && !ipv4.isMulticastAddress()
                && !ipv4.isAnyLocalAddress();
    }

    /**
     * 对候选网卡与 IPv4 执行多维度启发式评分。
     */
    static int scoreCandidate(String ip, String ifName, String displayName, boolean defaultRoute, boolean isVirtual) {
        int score = 0;
        if (defaultRoute) {
            score += 100;
        }
        if (isRfc1918Private(ip)) {
            score += 30;
        }
        String combined = ((ifName != null ? ifName : "") + " " + (displayName != null ? displayName : ""))
                .toLowerCase(Locale.ROOT);
        if (isVirtual || containsAny(combined, VIRTUAL_HINTS)) {
            score -= 25;
        } else if (containsAny(combined, PHYSICAL_HINTS)) {
            score += 15;
        }
        return score;
    }

    static boolean isRfc1918Private(String ip) {
        byte[] b = LanScanConfigValidator.parseIpv4Bytes(ip);
        if (b == null) {
            return false;
        }
        int a = b[0] & 0xFF;
        int second = b[1] & 0xFF;
        return a == 10
                || (a == 192 && second == 168)
                || (a == 172 && second >= 16 && second <= 31);
    }

    static String extractPrefix(String ipv4) {
        if (ipv4 == null) {
            return null;
        }
        int lastDot = ipv4.lastIndexOf('.');
        if (lastDot <= 0) {
            return null;
        }
        return LanScanConfigValidator.normalizePrefix(ipv4.substring(0, lastDot));
    }

    private static boolean containsAny(String text, List<String> keywords) {
        for (String kw : keywords) {
            if (text.contains(kw)) {
                return true;
            }
        }
        return false;
    }
}
