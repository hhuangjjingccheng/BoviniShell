package com.jgl.bovinishell.mcp.security;

import java.util.Set;
import java.util.regex.Pattern;

/**
 * Shell 命令安全风险静态分类器。
 * <p>
 * 负责将 AI 请求执行的命令划分为只读探测 (READ_ONLY) 或状态变更 (MUTATING)，
 * 自动识别复合命令分隔符、子 Shell 注入及输出重定向符号。
 */
public final class CommandRiskClassifier {
    /**
     * 命令风险等级枚举。
     */
    public enum RiskLevel {
        /**
         * 纯只读探测命令（无副作用，可安全自动放行）
         */
        READ_ONLY,
        /**
         * 状态变更或潜在写操作命令（需根据安全策略审批或拦截）
         */
        MUTATING
    }

    /**
     * 允许无感放行的纯只读基礎命令白名单
     */
    private static final Set<String> READ_ONLY_COMMANDS = Set.of(
            "ls", "ll", "la", "pwd", "whoami", "id", "groups", "hostname", "uname", "uptime",
            "date", "cal", "df", "du", "free", "vmstat", "iostat", "mpstat", "sar", "lscpu",
            "lsmem", "lsblk", "lspci", "lsusb", "lsof", "ps", "pgrep", "pidof", "pstree",
            "cat", "head", "tail", "less", "more", "wc", "nl", "file", "stat", "md5sum",
            "sha1sum", "sha256sum", "grep", "egrep", "fgrep", "rg", "sort", "uniq", "cut",
            "tr", "column", "which", "whereis", "type", "realpath", "readlink", "dirname",
            "basename", "env", "printenv", "locale", "ulimit", "history", "last", "w", "who",
            "dmesg", "journalctl", "netstat", "ss", "ip", "ifconfig", "route", "arp", "ping",
            "traceroute", "tracepath", "dig", "nslookup", "host", "echo", "printf", "true", "false"
    );

    /**
     * 检测文件写入重定向（排除安全的 2>/dev/null、>/dev/null、>&2 等标准流重定向）
     */
    private static final Pattern SAFE_DEV_NULL_REDIRECT = Pattern.compile("[12]?>>?\\s*/dev/null|[12]?>&[12]");
    private static final Pattern OUTPUT_REDIRECT_PATTERN = Pattern.compile("(?<![0-9>&])>>?\\s*[^&\\s]");

    /**
     * 检测命令替换子 Shell 与进程替换（$(...)、反引号 `...`、<(...)、>(...)）
     */
    private static final Pattern SUBSHELL_PATTERN = Pattern.compile("\\$\\([^)]*\\)|`[^`]*`|<\\([^)]*\\)|>\\([^)]*\\)");

    private CommandRiskClassifier() {
    }

    /**
     * 评估整条 Shell 命令行的风险等级。
     *
     * @param rawCommand 待执行的原始命令字符串
     * @return 评估出的 RiskLevel（READ_ONLY 或 MUTATING）
     */
    public static RiskLevel classify(String rawCommand) {
        if (rawCommand == null || rawCommand.isBlank()) {
            return RiskLevel.READ_ONLY;
        }
        String trimmed = rawCommand.trim();

        // 1. 含有命令替换子 Shell 或进程替换时一律视为需审批状态变更命令
        if (SUBSHELL_PATTERN.matcher(trimmed).find()) {
            return RiskLevel.MUTATING;
        }

        // 2. 剔除安全的 /dev/null 重定向后，若仍存在文件写入重定向 (>, >>) 则视为写操作
        String withoutDevNull = SAFE_DEV_NULL_REDIRECT.matcher(trimmed).replaceAll("");
        if (OUTPUT_REDIRECT_PATTERN.matcher(withoutDevNull).find()) {
            return RiskLevel.MUTATING;
        }

        // 3. 按复合命令连接符 (;, &&, &, ||, |, 换行) 拆分所有子命令逐段校验
        String[] segments = withoutDevNull.split("\\s*(?:;|&&?|\\|\\||\\||\\r?\\n)\\s*");
        for (String seg : segments) {
            if (!isSegmentReadOnly(seg.trim())) {
                return RiskLevel.MUTATING;
            }
        }
        return RiskLevel.READ_ONLY;
    }

    /**
     * 校验单个管道段或子命令是否属于纯只读操作。
     */
    private static boolean isSegmentReadOnly(String segment) {
        if (segment.isEmpty()) {
            return true;
        }
        String[] tokens = segment.split("\\s+");
        int idx = 0;
        // 跳过前导环境变量赋值（如 LC_ALL=C LANG=C）
        while (idx < tokens.length && tokens[idx].contains("=") && !tokens[idx].startsWith("-")) {
            idx++;
        }
        if (idx >= tokens.length) {
            return true;
        }

        String cmd = tokens[idx];
        // 拦截 sudo / su / nohup / xargs / eval / exec / sh / bash 等包装执行器
        if ("sudo".equals(cmd) || "su".equals(cmd) || "eval".equals(cmd)
                || "exec".equals(cmd) || "xargs".equals(cmd) || "nohup".equals(cmd)) {
            return false;
        }

        // 针对特定复合工具的子命令白名单判定
        if ("systemctl".equals(cmd)) {
            return idx + 1 < tokens.length && Set.of("status", "is-active", "is-enabled", "list-units", "list-unit-files", "show")
                    .contains(tokens[idx + 1]);
        }
        if ("service".equals(cmd)) {
            return idx + 2 < tokens.length && "status".equals(tokens[idx + 2]);
        }
        if ("docker".equals(cmd) || "podman".equals(cmd)) {
            if (idx + 1 >= tokens.length) {
                return false;
            }
            String sub = tokens[idx + 1];
            if (Set.of("ps", "images", "logs", "inspect", "stats", "top", "version", "info").contains(sub)) {
                return true;
            }
            if (("network".equals(sub) || "volume".equals(sub)) && idx + 2 < tokens.length) {
                return Set.of("ls", "list", "inspect").contains(tokens[idx + 2]);
            }
            return false;
        }
        if ("sort".equals(cmd)) {
            for (int i = idx + 1; i < tokens.length; i++) {
                if ("-o".equals(tokens[i]) || tokens[i].startsWith("--output")) {
                    return false;
                }
            }
            return true;
        }
        if ("kubectl".equals(cmd)) {
            return idx + 1 < tokens.length && Set.of("get", "describe", "logs", "top", "version", "cluster-info", "api-resources", "explain")
                    .contains(tokens[idx + 1]);
        }
        if ("git".equals(cmd)) {
            int subIdx = idx + 1;
            while (subIdx < tokens.length && tokens[subIdx].startsWith("-")) {
                if ("-C".equals(tokens[subIdx]) || "-c".equals(tokens[subIdx])) {
                    subIdx += 2;
                } else {
                    subIdx++;
                }
            }
            return subIdx < tokens.length && Set.of("status", "log", "diff", "show", "branch", "tag", "remote", "rev-parse")
                    .contains(tokens[subIdx]);
        }
        if ("find".equals(cmd)) {
            // find 命令若带有 -delete / -exec / -execdir / -ok 则视为修改操作
            for (int i = idx + 1; i < tokens.length; i++) {
                String arg = tokens[i];
                if ("-delete".equals(arg) || "-exec".equals(arg) || "-execdir".equals(arg) || "-ok".equals(arg)) {
                    return false;
                }
            }
            return true;
        }
        if ("sed".equals(cmd)) {
            // sed 若包含 -i 原地修改参数则视为写操作
            for (int i = idx + 1; i < tokens.length; i++) {
                if (tokens[i].startsWith("-i") || "--in-place".equals(tokens[i])) {
                    return false;
                }
            }
            return true;
        }
        if ("top".equals(cmd)) {
            // top 必须携带 -b 批处理模式才允许非阻塞只读执行
            for (int i = idx + 1; i < tokens.length; i++) {
                if (tokens[i].startsWith("-b")) {
                    return true;
                }
            }
            return false;
        }

        return READ_ONLY_COMMANDS.contains(cmd);
    }
}
