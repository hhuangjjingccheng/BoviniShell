package com.jgl.bovinishell.mcp.security;

import java.util.List;
import java.util.Locale;
import java.util.regex.Pattern;

/**
 * MCP 敏感文件路径安全守卫。
 * <p>
 * 区分两类高敏路径：
 * <ul>
 *     <li><b>敏感写入路径</b>：系统认证、提权、SSH、定时任务、引导与核心配置路径；即使在 {@code AUTO_APPROVE} 模式下也强制降级为人工审批。</li>
 *     <li><b>敏感读取路径</b>：私钥、影子口令、云凭据、环境变量密钥文件等；防止外部 AI 在只读模式下静默抓取服务器凭据并外发至云端模型。</li>
 * </ul>
 */
public final class McpSensitivePathGuard {

    private static final List<String> SENSITIVE_WRITE_PREFIXES = List.of(
            "/etc/sudoers",
            "/etc/passwd",
            "/etc/shadow",
            "/etc/gshadow",
            "/etc/group",
            "/etc/ssh/",
            "/etc/crontab",
            "/etc/cron.d/",
            "/etc/cron.daily/",
            "/etc/cron.hourly/",
            "/etc/cron.weekly/",
            "/etc/cron.monthly/",
            "/etc/fstab",
            "/etc/hosts",
            "/etc/pam.d/",
            "/etc/systemd/system/",
            "/etc/ld.so",
            "/boot/",
            "/root/.ssh/"
    );

    private static final List<String> SENSITIVE_WRITE_SUFFIXES = List.of(
            "/.ssh/authorized_keys",
            "/.ssh/config",
            "/.bashrc",
            "/.bash_profile",
            "/.zshrc",
            "/.profile"
    );

    private static final List<String> SENSITIVE_READ_EXACT_OR_PREFIX = List.of(
            "/etc/shadow",
            "/etc/gshadow",
            "/etc/sudoers"
    );

    private static final Pattern SENSITIVE_READ_PATH_PATTERN = Pattern.compile(
            "(?i)(?:^|/)(?:"
                    + "id_rsa|id_dsa|id_ecdsa|id_ed25519|"
                    + "\\.env(?:\\.[a-z0-9_.-]+)?|"
                    + "\\.aws/credentials|\\.kube/config|\\.netrc|\\.npmrc|\\.pypirc|\\.pgpass|\\.my\\.cnf|"
                    + "application-(?:prod|production|prd|secret)[a-z0-9_.-]*\\.(?:ya?ml|properties)|"
                    + "(?:secrets?|credentials?)\\.(?:ya?ml|json|toml|properties|env)|"
                    + "[^/]+\\.(?:pem|key|p12|pfx|jks|keystore)"
                    + ")(?:$|\\s)"
    );

    private McpSensitivePathGuard() {
    }

    /**
     * 规范化路径（消除重复斜杠与 {@code ..} 片段，防止简单路径混淆）。
     */
    public static String normalizePath(String rawPath) {
        if (rawPath == null || rawPath.isBlank()) {
            return "";
        }
        String p = rawPath.trim().replace('\\', '/');
        while (p.contains("//")) {
            p = p.replace("//", "/");
        }
        // 剥离两端引号
        if ((p.startsWith("\"") && p.endsWith("\"")) || (p.startsWith("'") && p.endsWith("'"))) {
            if (p.length() >= 2) {
                p = p.substring(1, p.length() - 1);
            }
        }
        return p;
    }

    /**
     * 判断目标路径是否属于高敏系统写入路径。
     *
     * @param path 远程文件或目录路径
     * @return 若命中高敏写入路径则返回命中规则说明，否则返回 {@code null}
     */
    public static String matchSensitiveWritePath(String path) {
        String norm = normalizePath(path);
        if (norm.isEmpty()) {
            return null;
        }
        String lower = norm.toLowerCase(Locale.ROOT);
        for (String prefix : SENSITIVE_WRITE_PREFIXES) {
            if (lower.equals(prefix) || lower.startsWith(prefix)) {
                return "Sensitive system path write (" + prefix + ")";
            }
        }
        for (String suffix : SENSITIVE_WRITE_SUFFIXES) {
            if (lower.endsWith(suffix)) {
                return "Sensitive user auth/shell config write (" + suffix + ")";
            }
        }
        if (lower.contains("/.ssh/") && (lower.endsWith("authorized_keys") || lower.contains("id_"))) {
            return "SSH key/auth directory write";
        }
        return null;
    }

    /**
     * 判断目标路径是否属于高敏凭据/密钥读取路径。
     *
     * @param path 远程文件路径
     * @return 若命中高敏凭据路径则返回命中规则说明，否则返回 {@code null}
     */
    public static String matchSensitiveReadPath(String path) {
        String norm = normalizePath(path);
        if (norm.isEmpty()) {
            return null;
        }
        String lower = norm.toLowerCase(Locale.ROOT);
        // 公钥 (.pub) 允许读取
        if (lower.endsWith(".pub")) {
            return null;
        }
        for (String prefix : SENSITIVE_READ_EXACT_OR_PREFIX) {
            if (lower.equals(prefix) || lower.startsWith(prefix + "/")) {
                return "Sensitive system credential file (" + prefix + ")";
            }
        }
        if (SENSITIVE_READ_PATH_PATTERN.matcher(norm).find()) {
            return "Sensitive secret/key file (" + norm + ")";
        }
        return null;
    }

    /**
     * 扫描 Shell 命令文本中的参数是否尝试读取高敏凭据文件（例如 {@code cat ~/.ssh/id_rsa}、{@code head .env}）。
     *
     * @param command Shell 命令文本
     * @return 若命中敏感凭据读取则返回说明，否则返回 {@code null}
     */
    public static String matchSensitiveReadInCommand(String command) {
        if (command == null || command.isBlank()) {
            return null;
        }
        String[] tokens = command.trim().split("[\\s;|&]+");
        for (String token : tokens) {
            if (token.isEmpty() || token.startsWith("-")) {
                continue;
            }
            String hit = matchSensitiveReadPath(token);
            if (hit != null) {
                return hit;
            }
        }
        return null;
    }
}
