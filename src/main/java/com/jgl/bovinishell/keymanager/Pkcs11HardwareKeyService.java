package com.jgl.bovinishell.keymanager;

import com.jgl.bovinishell.config.AppConstants;
import com.jgl.bovinishell.exception.ErrorCode;
import com.jgl.bovinishell.exception.ProgramException;
import com.jgl.bovinishell.exception.ServerException;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.security.Key;
import java.security.KeyPair;
import java.security.KeyStore;
import java.security.PrivateKey;
import java.security.Provider;
import java.security.Security;
import java.security.cert.Certificate;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Enumeration;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

/**
 * PKCS#11 硬件安全密钥服务 (Pkcs11HardwareKeyService)。
 * <p>
 * 基于 JDK 原生 {@code SunPKCS11} 提供者（模块 {@code jdk.crypto.cryptoki}），零第三方依赖对接
 * YubiKey PIV、国密 USBKey、OpenSC 智能卡等硬件安全令牌：
 * <ul>
 *   <li><b>私钥永不出卡</b>：私钥对象仅为令牌内部句柄，签名运算在硬件芯片内完成，私钥材料永不进入 JVM 堆；</li>
 *   <li><b>驱动自动发现</b>：自动扫描 macOS / Linux / Windows 常见 OpenSC、YKCS11 驱动库安装路径；</li>
 *   <li><b>统一 URI 引用</b>：以 {@code pkcs11://<驱动库路径>?slot=<槽位>#<别名>} 形式写入会话私钥路径字段，
 *       与传统文件私钥配置完全兼容。</li>
 * </ul>
 */
public final class Pkcs11HardwareKeyService {
    private static final Logger log = LoggerFactory.getLogger(Pkcs11HardwareKeyService.class);

    private static final String SUN_PKCS11_PROVIDER = "SunPKCS11";
    private static final String KEYSTORE_TYPE = "PKCS11";

    /**
     * 已配置的 PKCS#11 提供者缓存（键：驱动库路径 + 槽位），避免重复加载原生驱动库。
     */
    private static final Map<String, Provider> PROVIDER_CACHE = new ConcurrentHashMap<>();

    /**
     * 解析后的 PKCS#11 密钥引用 URI。
     *
     * @param libraryPath PKCS#11 驱动库绝对路径
     * @param slot        令牌槽位索引（slotListIndex）
     * @param alias       密钥别名（为空表示加载令牌内全部密钥）
     */
    public record Pkcs11Uri(String libraryPath, int slot, String alias) {
    }

    /**
     * 从硬件令牌加载的单把密钥条目。
     *
     * @param alias   令牌内密钥别名
     * @param keyPair 公钥 + 不可导出私钥句柄
     */
    public record HardwareKeyEntry(String alias, KeyPair keyPair) {
    }

    private Pkcs11HardwareKeyService() {
    }

    /**
     * 判断给定私钥路径是否为 PKCS#11 硬件密钥 URI。
     *
     * @param path 私钥路径或 URI
     * @return 是 PKCS#11 URI 返回 true
     */
    public static boolean isPkcs11Uri(String path) {
        return path != null && path.trim().toLowerCase(Locale.ROOT).startsWith(AppConstants.PKCS11_URI_PREFIX);
    }

    /**
     * 解析 {@code pkcs11://<libraryPath>?slot=<slot>#<alias>} 格式 URI。
     *
     * @param uri URI 字符串
     * @return 解析结果
     */
    public static Pkcs11Uri parsePkcs11Uri(String uri) {
        if (!isPkcs11Uri(uri)) {
            throw new ProgramException(ErrorCode.PROGRAM_INVALID_PARAMETER, "非法的 PKCS#11 URI: " + uri);
        }
        String body = uri.trim().substring(AppConstants.PKCS11_URI_PREFIX.length());
        String alias = "";
        int hashIdx = body.lastIndexOf('#');
        if (hashIdx >= 0) {
            alias = body.substring(hashIdx + 1).trim();
            body = body.substring(0, hashIdx);
        }
        int slot = 0;
        int queryIdx = body.lastIndexOf('?');
        if (queryIdx >= 0) {
            String query = body.substring(queryIdx + 1);
            body = body.substring(0, queryIdx);
            for (String pair : query.split("&")) {
                int eq = pair.indexOf('=');
                if (eq > 0 && "slot".equalsIgnoreCase(pair.substring(0, eq).trim())) {
                    try {
                        slot = Math.max(0, Integer.parseInt(pair.substring(eq + 1).trim()));
                    } catch (NumberFormatException e) {
                        throw new ProgramException(ErrorCode.PROGRAM_INVALID_PARAMETER, "PKCS#11 URI 槽位参数非法: " + pair, e);
                    }
                }
            }
        }
        String libraryPath = body.trim();
        if (libraryPath.isEmpty()) {
            throw new ProgramException(ErrorCode.PROGRAM_INVALID_PARAMETER, "PKCS#11 URI 缺少驱动库路径: " + uri);
        }
        return new Pkcs11Uri(libraryPath, slot, alias);
    }

    /**
     * 构建标准 PKCS#11 密钥引用 URI。
     *
     * @param libraryPath 驱动库路径
     * @param slot        槽位索引
     * @param alias       密钥别名（可为空）
     * @return URI 字符串
     */
    public static String buildPkcs11Uri(String libraryPath, int slot, String alias) {
        if (libraryPath == null || libraryPath.isBlank()) {
            throw new ProgramException(ErrorCode.PROGRAM_INVALID_PARAMETER, "PKCS#11 驱动库路径不能为空");
        }
        StringBuilder sb = new StringBuilder(AppConstants.PKCS11_URI_PREFIX)
                .append(libraryPath.trim())
                .append("?slot=").append(Math.max(0, slot));
        if (alias != null && !alias.isBlank()) {
            sb.append('#').append(alias.trim());
        }
        return sb.toString();
    }

    /**
     * 获取当前操作系统下常见 PKCS#11 驱动库候选安装路径。
     *
     * @param osName 操作系统名称
     * @return 候选路径列表（按优先级排序）
     */
    public static List<Path> defaultCandidateLibraries(String osName) {
        String os = osName != null ? osName.toLowerCase(Locale.ROOT) : "";
        List<String> raw;
        if (os.contains("mac")) {
            raw = List.of(
                    "/opt/homebrew/lib/libykcs11.dylib",
                    "/usr/local/lib/libykcs11.dylib",
                    "/Library/OpenSC/lib/opensc-pkcs11.so",
                    "/Library/OpenSC/lib/opensc-pkcs11.dylib",
                    "/opt/homebrew/lib/opensc-pkcs11.so",
                    "/usr/local/lib/opensc-pkcs11.so"
            );
        } else if (os.contains("win")) {
            raw = List.of(
                    "C:\\Program Files\\Yubico\\Yubico PIV Tool\\bin\\libykcs11.dll",
                    "C:\\Program Files\\OpenSC Project\\OpenSC\\pkcs11\\opensc-pkcs11.dll",
                    "C:\\Windows\\System32\\opensc-pkcs11.dll"
            );
        } else {
            raw = List.of(
                    "/usr/lib/x86_64-linux-gnu/libykcs11.so",
                    "/usr/lib/x86_64-linux-gnu/opensc-pkcs11.so",
                    "/usr/lib/aarch64-linux-gnu/opensc-pkcs11.so",
                    "/usr/lib64/opensc-pkcs11.so",
                    "/usr/lib/opensc-pkcs11.so",
                    "/usr/lib64/libykcs11.so"
            );
        }
        List<Path> result = new ArrayList<>(raw.size());
        for (String p : raw) {
            result.add(Paths.get(p));
        }
        return result;
    }

    /**
     * 在候选路径中筛选当前机器上真实存在且可读的 PKCS#11 驱动库。
     *
     * @param candidates 候选路径
     * @return 实际可用的驱动库路径
     */
    public static List<Path> discoverLibraries(List<Path> candidates) {
        if (candidates == null || candidates.isEmpty()) {
            return Collections.emptyList();
        }
        List<Path> found = new ArrayList<>();
        for (Path p : candidates) {
            if (p != null && Files.isRegularFile(p) && Files.isReadable(p)) {
                found.add(p);
            }
        }
        return found;
    }

    /**
     * 自动发现当前操作系统上可用的 PKCS#11 驱动库。
     *
     * @return 可用驱动库路径列表
     */
    public static List<Path> discoverLibraries() {
        return discoverLibraries(defaultCandidateLibraries(System.getProperty("os.name", "")));
    }

    /**
     * 生成 SunPKCS11 内联配置文本（纯函数，便于单元测试）。
     * <p>
     * SunPKCS11 配置解析器会将双引号内的反斜杠视为转义符，因此统一将 Windows 路径分隔符转换为正斜杠。
     *
     * @param libraryPath 驱动库路径
     * @param slot        槽位索引
     * @return 内联配置文本
     */
    public static String buildSunPkcs11Config(String libraryPath, int slot) {
        if (libraryPath == null || libraryPath.isBlank()) {
            throw new ProgramException(ErrorCode.PROGRAM_INVALID_PARAMETER, "PKCS#11 驱动库路径不能为空");
        }
        String normalized = libraryPath.trim().replace('\\', '/');
        String safeName = "BoviniHsm" + Integer.toHexString((normalized + "#" + slot).hashCode());
        return "name = " + safeName + "\n"
                + "library = \"" + normalized + "\"\n"
                + "slotListIndex = " + Math.max(0, slot) + "\n";
    }

    /**
     * 从硬件令牌中加载 SSH 可用密钥对（公钥 + 不可导出私钥句柄）。
     *
     * @param uri PKCS#11 URI 解析结果
     * @param pin 令牌 PIN 码（调用方负责在使用后清零）
     * @return 密钥条目列表
     */
    public static List<HardwareKeyEntry> loadHardwareKeys(Pkcs11Uri uri, char[] pin) {
        if (uri == null) {
            throw new ProgramException(ErrorCode.PROGRAM_INVALID_PARAMETER, "PKCS#11 URI 不能为空");
        }
        if (!Files.isRegularFile(Paths.get(uri.libraryPath()))) {
            throw new ServerException(ErrorCode.SERVER_SSH_AUTH_FAILED,
                    "PKCS#11 驱动库不存在: " + uri.libraryPath());
        }
        Provider provider = obtainProvider(uri.libraryPath(), uri.slot());
        try {
            KeyStore keyStore = KeyStore.getInstance(KEYSTORE_TYPE, provider);
            keyStore.load(null, pin);
            List<HardwareKeyEntry> entries = new ArrayList<>();
            Enumeration<String> aliases = keyStore.aliases();
            while (aliases.hasMoreElements()) {
                String alias = aliases.nextElement();
                if (uri.alias() != null && !uri.alias().isBlank() && !uri.alias().equals(alias)) {
                    continue;
                }
                if (!keyStore.isKeyEntry(alias)) {
                    continue;
                }
                Key key = keyStore.getKey(alias, null);
                Certificate cert = keyStore.getCertificate(alias);
                if (key instanceof PrivateKey privateKey && cert != null && cert.getPublicKey() != null) {
                    entries.add(new HardwareKeyEntry(alias, new KeyPair(cert.getPublicKey(), privateKey)));
                } else {
                    log.debug("跳过缺少证书公钥的 PKCS#11 密钥条目: {}", alias);
                }
            }
            log.info("已从 PKCS#11 令牌加载 {} 把硬件隔离密钥 (library={}, slot={})",
                    entries.size(), uri.libraryPath(), uri.slot());
            return entries;
        } catch (ServerException e) {
            throw e;
        } catch (Exception e) {
            throw new ServerException(ErrorCode.SERVER_SSH_AUTH_FAILED,
                    "读取 PKCS#11 硬件安全令牌失败（请检查令牌是否插入及 PIN 是否正确）: " + e.getMessage(), e);
        }
    }

    /**
     * 根据 URI 字符串直接加载硬件密钥对列表（供 SSH 鉴权链路调用）。
     *
     * @param uriText PKCS#11 URI
     * @param pin     PIN 码
     * @return 密钥对列表
     */
    public static List<KeyPair> loadKeyPairs(String uriText, char[] pin) {
        List<HardwareKeyEntry> entries = loadHardwareKeys(parsePkcs11Uri(uriText), pin);
        List<KeyPair> pairs = new ArrayList<>(entries.size());
        for (HardwareKeyEntry entry : entries) {
            pairs.add(entry.keyPair());
        }
        return pairs;
    }

    private static Provider obtainProvider(String libraryPath, int slot) {
        String cacheKey = libraryPath + "#" + slot;
        return PROVIDER_CACHE.computeIfAbsent(cacheKey, k -> {
            Provider base = Security.getProvider(SUN_PKCS11_PROVIDER);
            if (base == null) {
                throw new ServerException(ErrorCode.SERVER_SSH_AUTH_FAILED,
                        "当前 Java 运行时缺少 jdk.crypto.cryptoki 模块，无法启用 SunPKCS11 硬件密钥支持");
            }
            try {
                Provider configured = base.configure("--" + buildSunPkcs11Config(libraryPath, slot));
                // 注册至全局安全提供者链，使 Apache SSHD 的签名运算能通过 JCA 延迟选择自动路由到硬件令牌
                if (Security.getProvider(configured.getName()) == null) {
                    Security.addProvider(configured);
                }
                return configured;
            } catch (Exception e) {
                throw new ServerException(ErrorCode.SERVER_SSH_AUTH_FAILED,
                        "加载 PKCS#11 驱动库失败: " + libraryPath + " (" + e.getMessage() + ")", e);
            }
        });
    }
}
