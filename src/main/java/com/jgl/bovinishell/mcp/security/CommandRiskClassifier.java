package com.jgl.bovinishell.mcp.security;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.regex.Pattern;

/**
 * Shell 命令安全风险静态分类器（增强抗绕过版本）。
 * <p>
 * 负责将 AI 请求执行的命令划分为只读探测 ({@link RiskLevel#READ_ONLY}) 或状态变更 ({@link RiskLevel#MUTATING})：
 * <ul>
 *     <li>引号感知的复合命令切分与子 Shell / 进程替换检测（支持嵌套 {@code $(...)}）</li>
 *     <li>命令名规范化（剥离路径前缀、反斜杠转义与引号，拦截 {@code /usr/bin/sudo}、{@code \sudo}、{@code command} 等包装器）</li>
 *     <li>针对 {@code env}、{@code ip}、{@code ifconfig}、{@code route}、{@code arp}、{@code history}、{@code ulimit}、
 *     {@code git}、{@code sed}、{@code find}、{@code sort} 等易被滥用命令的精细子命令/参数白名单判定</li>
 *     <li>提供永不退出流式追踪命令检测（如 {@code tail -f}、{@code docker logs -f}）及临时授权租约作用域提取</li>
 * </ul>
 */
public final class CommandRiskClassifier {
    /**
     * 命令风险等级枚举（向后兼容二档接口）。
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
     * 精细四级风险分档枚举（对标企业级堡垒机分层管控）。
     */
    public enum RiskTier {
        /** 纯只读探测 */
        LOW,
        /** 常规状态变更（如 mkdir / touch / systemctl reload） */
        MEDIUM,
        /** 高风险操作（提权 sudo/su、解释器包装、删除/改权/防火墙、超长 >8KiB 或引号未闭合解析异常） */
        HIGH,
        /** 毁灭性指令（由 DangerousCommandFilter 无条件阻断） */
        CRITICAL
    }

    /**
     * 详细风险评估结果。
     *
     * @param tier   四级风险档位
     * @param level  兼容二档风险等级
     * @param reason 触发升级为高风险时的原因说明（低/中风险可为空）
     */
    public record RiskAssessment(RiskTier tier, RiskLevel level, String reason) {
    }

    /**
     * 静态风险分析允许的最大安全命令长度（8 KiB），超出即 Fail-Closed 升为 HIGH。
     */
    public static final int MAX_SAFE_COMMAND_LENGTH = 8 * 1024;

    /**
     * 属于高风险（HIGH）的破坏邻近/系统管理主命令集合（即使在 AUTO_APPROVE 下也应降级人工审批）。
     */
    private static final Set<String> HIGH_RISK_COMMANDS = Set.of(
            "rm", "unlink", "shred", "wipefs", "mkfs", "dd", "fdisk", "parted", "gdisk",
            "chmod", "chown", "chgrp", "chattr",
            "iptables", "ip6tables", "nft", "ufw", "firewall-cmd",
            "useradd", "userdel", "usermod", "groupadd", "groupdel", "passwd", "chpasswd", "visudo",
            "mount", "umount", "kill", "pkill", "killall",
            "reboot", "shutdown", "poweroff", "halt", "init", "crontab"
    );

    /**
     * 无子命令副作用的纯只读基础命令白名单。
     * 注意：{@code env}、{@code ip}、{@code ifconfig}、{@code route}、{@code arp}、{@code history}、{@code ulimit}
     * 均具有潜在执行或修改参数，已移出无条件白名单并改由精细参数校验函数处理。
     */
    private static final Set<String> READ_ONLY_COMMANDS = Set.of(
            "ls", "ll", "la", "pwd", "whoami", "id", "groups", "hostname", "uname", "uptime",
            "date", "cal", "df", "du", "free", "vmstat", "iostat", "mpstat", "sar", "lscpu",
            "lsmem", "lsblk", "lspci", "lsusb", "lsof", "ps", "pgrep", "pidof", "pstree",
            "cat", "head", "tail", "less", "more", "wc", "nl", "file", "stat", "md5sum",
            "sha1sum", "sha256sum", "grep", "egrep", "fgrep", "rg", "uniq", "cut",
            "tr", "column", "which", "whereis", "type", "realpath", "readlink", "dirname",
            "basename", "printenv", "locale", "last", "w", "who",
            "dmesg", "journalctl", "netstat", "ss", "ping",
            "traceroute", "tracepath", "dig", "nslookup", "host", "echo", "printf", "true", "false"
    );

    /**
     * 明确禁止作为只读放行的包装执行器与脚本解释器。
     */
    private static final Set<String> EXECUTION_WRAPPERS = Set.of(
            "sudo", "su", "eval", "exec", "xargs", "nohup", "command", "builtin", "timeout", "watch",
            "sh", "bash", "zsh", "dash", "fish", "ksh", "csh", "tcsh",
            "python", "python2", "python3", "perl", "ruby", "node", "php", "lua", "awk", "gawk", "mawk"
    );

    /**
     * 检测文件写入重定向（排除安全的 2>/dev/null、>/dev/null、>&2 等标准流重定向）
     */
    private static final Pattern SAFE_DEV_NULL_REDIRECT = Pattern.compile("[12]?>>?\\s*/dev/null|[12]?>&[12]");
    private static final Pattern OUTPUT_REDIRECT_PATTERN = Pattern.compile("(?<![0-9>&])>>?\\s*[^&\\s]");

    /**
     * GNU sed 中可写文件或执行任意 Shell 命令的危险指令（如 {@code 1e ...}、{@code s/.../.../e}、{@code w /tmp/a}）
     */
    private static final Pattern SED_DANGEROUS_EXPR = Pattern.compile(
            "(?:^|[;\\s])(?:\\d*(?:,\\d*)?\\s*[ewEW](?:\\s|$)|s[^a-zA-Z0-9\\s].*?[a-zA-Z0-9]*[ewEW](?:\\s|;|$))"
    );

    private CommandRiskClassifier() {
    }

    /**
     * 评估整条 Shell 命令行的详细四级风险分档（{@link RiskTier}）与升级原因。
     *
     * @param rawCommand 待执行的原始命令字符串
     * @return 详细风险评估结果
     */
    public static RiskAssessment classifyDetailed(String rawCommand) {
        if (rawCommand == null || rawCommand.isBlank()) {
            return new RiskAssessment(RiskTier.LOW, RiskLevel.READ_ONLY, null);
        }
        String trimmed = rawCommand.trim();

        // 1. 超长命令（> 8 KiB）难以可靠静态判定，Fail-Closed 升为 HIGH
        if (trimmed.length() > MAX_SAFE_COMMAND_LENGTH) {
            return new RiskAssessment(RiskTier.HIGH, RiskLevel.MUTATING,
                    "Command length (" + trimmed.length() + " chars) exceeds 8 KiB static analysis ceiling");
        }

        // 2. 引号未闭合属于词法解析异常，Fail-Closed 升为 HIGH
        if (hasUnbalancedQuotes(trimmed)) {
            return new RiskAssessment(RiskTier.HIGH, RiskLevel.MUTATING,
                    "Unbalanced shell quotes detected; fail-closed to HIGH risk");
        }

        // 3. 兼容二档只读检查：若全部子句均通过严格白名单则判为 LOW
        RiskLevel baseLevel = classify(trimmed);
        if (baseLevel == RiskLevel.READ_ONLY) {
            return new RiskAssessment(RiskTier.LOW, RiskLevel.READ_ONLY, null);
        }

        // 4. 进一步识别是否命中提权、解释器包装、深层子 Shell 嵌套或高危系统变更命令 -> HIGH
        if (containsSubshellOrProcessSubstitution(trimmed)) {
            return new RiskAssessment(RiskTier.HIGH, RiskLevel.MUTATING,
                    "Command substitution or process substitution requires elevated review");
        }

        String withoutDevNull = SAFE_DEV_NULL_REDIRECT.matcher(trimmed).replaceAll("");
        List<String> segments = splitCommandSegments(withoutDevNull);
        for (String seg : segments) {
            List<String> tokens = tokenizeShellWords(seg.trim());
            int idx = skipEnvAssignments(tokens);
            if (idx >= tokens.size()) {
                continue;
            }
            String cmd = normalizeCommandName(tokens.get(idx));
            if (EXECUTION_WRAPPERS.contains(cmd)) {
                return new RiskAssessment(RiskTier.HIGH, RiskLevel.MUTATING,
                        "Elevated wrapper or script interpreter [" + cmd + "] requires manual approval");
            }
            if (HIGH_RISK_COMMANDS.contains(cmd)) {
                return new RiskAssessment(RiskTier.HIGH, RiskLevel.MUTATING,
                        "High-impact system/file command [" + cmd + "] requires manual approval");
            }
            if ("systemctl".equals(cmd) && idx + 1 < tokens.size()) {
                String sub = tokens.get(idx + 1).toLowerCase(Locale.ROOT);
                if ("stop".equals(sub) || "disable".equals(sub) || "mask".equals(sub)) {
                    return new RiskAssessment(RiskTier.HIGH, RiskLevel.MUTATING,
                            "Service stop/disable command [systemctl " + sub + "] requires manual approval");
                }
            }
        }

        return new RiskAssessment(RiskTier.MEDIUM, RiskLevel.MUTATING, null);
    }

    private static boolean hasUnbalancedQuotes(String cmd) {
        boolean inSingle = false;
        boolean inDouble = false;
        for (int i = 0; i < cmd.length(); i++) {
            char c = cmd.charAt(i);
            if (c == '\\' && !inSingle && i + 1 < cmd.length()) {
                i++;
                continue;
            }
            if (c == '\'' && !inDouble) {
                inSingle = !inSingle;
            } else if (c == '"' && !inSingle) {
                inDouble = !inDouble;
            }
        }
        return inSingle || inDouble;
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

        // 1. 含有命令替换子 Shell（支持嵌套 $(...)）、反引号或进程替换时一律视为需审批状态变更命令
        if (containsSubshellOrProcessSubstitution(trimmed)) {
            return RiskLevel.MUTATING;
        }

        // 2. 剔除引号外安全的 /dev/null 重定向后，若仍存在引号外文件写入重定向 (>, >>) 则视为写操作
        String withoutDevNull = SAFE_DEV_NULL_REDIRECT.matcher(trimmed).replaceAll("");
        if (containsUnquotedOutputRedirect(withoutDevNull)) {
            return RiskLevel.MUTATING;
        }

        // 3. 按引号外的复合命令连接符 (;, &&, &, ||, |, 换行) 拆分所有子命令逐段校验
        List<String> segments = splitCommandSegments(withoutDevNull);
        for (String seg : segments) {
            if (!isSegmentReadOnly(seg.trim())) {
                return RiskLevel.MUTATING;
            }
        }
        return RiskLevel.READ_ONLY;
    }

    /**
     * 判断命令是否属于永不退出的流式阻塞追踪命令（如 {@code tail -f}、{@code docker logs -f}、{@code kubectl logs -f}）。
     * 用于在后台非交互 {@code bovini_ssh_exec} 通道中提前拦截，避免命令挂死至超时。
     */
    public static boolean isBlockingFollowCommand(String rawCommand) {
        if (rawCommand == null || rawCommand.isBlank()) {
            return false;
        }
        List<String> segments = splitCommandSegments(rawCommand.trim());
        for (String seg : segments) {
            List<String> tokens = tokenizeShellWords(seg.trim());
            int idx = skipEnvAssignments(tokens);
            if (idx >= tokens.size()) {
                continue;
            }
            String cmd = normalizeCommandName(tokens.get(idx));
            if ("tail".equals(cmd)) {
                for (int i = idx + 1; i < tokens.size(); i++) {
                    String arg = tokens.get(i);
                    if ("-f".equals(arg) || "-F".equals(arg) || "--follow".equals(arg)
                            || (arg.startsWith("-") && !arg.startsWith("--") && (arg.indexOf('f') > 0 || arg.indexOf('F') > 0))) {
                        return true;
                    }
                }
            } else if ("journalctl".equals(cmd)) {
                for (int i = idx + 1; i < tokens.size(); i++) {
                    String arg = tokens.get(i);
                    if ("-f".equals(arg) || "--follow".equals(arg)) {
                        return true;
                    }
                }
            } else if (("docker".equals(cmd) || "podman".equals(cmd) || "kubectl".equals(cmd))
                    && idx + 1 < tokens.size() && "logs".equals(tokens.get(idx + 1))) {
                for (int i = idx + 2; i < tokens.size(); i++) {
                    String arg = tokens.get(i);
                    if ("-f".equals(arg) || "--follow".equals(arg) || "--follow=true".equals(arg)) {
                        return true;
                    }
                }
            }
        }
        return false;
    }

    /**
     * 为临时会话授权租约生成最小权限作用域 Key（按首个主命令 + 子命令归一化，避免过度放大授权范围）。
     * 例如：{@code systemctl reload nginx} -> {@code cmd:systemctl:reload}，{@code docker restart api} -> {@code cmd:docker:restart}。
     */
    public static String extractApprovalScopeKey(String rawCommand) {
        if (rawCommand == null || rawCommand.isBlank()) {
            return "cmd:empty";
        }
        List<String> segments = splitCommandSegments(rawCommand.trim());
        StringBuilder sb = new StringBuilder("cmd");
        for (String seg : segments) {
            List<String> tokens = tokenizeShellWords(seg.trim());
            int idx = skipEnvAssignments(tokens);
            if (idx >= tokens.size()) {
                continue;
            }
            String cmd = normalizeCommandName(tokens.get(idx));
            sb.append(':').append(cmd);
            // 对复合 CLI 工具附带子命令，限制租约仅对同一动作生效（如允许 reload 不代表允许 stop）
            if (Set.of("systemctl", "service", "docker", "podman", "kubectl", "git", "nginx", "supervisorctl", "pm2", "helm")
                    .contains(cmd) && idx + 1 < tokens.size()) {
                String next = tokens.get(idx + 1);
                if (!next.startsWith("-") || "-s".equals(next) || "-t".equals(next)) {
                    sb.append('/').append(next.toLowerCase(Locale.ROOT));
                    if ("-s".equals(next) && idx + 2 < tokens.size()) {
                        sb.append('/').append(tokens.get(idx + 2).toLowerCase(Locale.ROOT));
                    }
                }
            }
        }
        return sb.toString();
    }

    /**
     * 校验单个管道段或子命令是否属于纯只读操作。
     */
    private static boolean isSegmentReadOnly(String segment) {
        if (segment.isEmpty()) {
            return true;
        }
        List<String> tokens = tokenizeShellWords(segment);
        int idx = skipEnvAssignments(tokens);
        if (idx >= tokens.size()) {
            return true;
        }

        String rawCmd = tokens.get(idx);
        String cmd = normalizeCommandName(rawCmd);
        if (cmd.isEmpty() || EXECUTION_WRAPPERS.contains(cmd)) {
            return false;
        }

        // env 仅在不执行任何外部命令时为只读（杜绝 `env rm -rf ...` / `env bash` 逃逸）
        if ("env".equals(cmd)) {
            for (int i = idx + 1; i < tokens.size(); i++) {
                String arg = tokens.get(i);
                if (!"-0".equals(arg) && !"--null".equals(arg)) {
                    return false;
                }
            }
            return true;
        }

        // ip 命令仅放行查询子命令（拦截 ip link set down / ip route del / ip addr flush 等断网指令）
        if ("ip".equals(cmd)) {
            return isIpCommandReadOnly(tokens, idx);
        }

        // ifconfig 仅放行无参、-a 或单网卡查询（拦截 up/down/mtu/地址修改）
        if ("ifconfig".equals(cmd)) {
            return isIfconfigReadOnly(tokens, idx);
        }

        // route 仅放行查询参数（拦截 add / del / flush）
        if ("route".equals(cmd)) {
            for (int i = idx + 1; i < tokens.size(); i++) {
                String arg = tokens.get(i).toLowerCase(Locale.ROOT);
                if (!arg.startsWith("-")) {
                    return false;
                }
            }
            return true;
        }

        // arp 仅放行查询参数（拦截 -d 删除 / -s 静态绑定 / -f 批量导入）
        if ("arp".equals(cmd)) {
            for (int i = idx + 1; i < tokens.size(); i++) {
                String arg = tokens.get(i);
                if ("-d".equals(arg) || "-s".equals(arg) || "-f".equals(arg) || arg.startsWith("-d") || arg.startsWith("-s")) {
                    return false;
                }
            }
            return true;
        }

        // history 拦截清痕与写盘参数 (-c / -d / -w / -a / -r)
        if ("history".equals(cmd)) {
            for (int i = idx + 1; i < tokens.size(); i++) {
                String arg = tokens.get(i);
                if (arg.startsWith("-")) {
                    return false;
                }
            }
            return true;
        }

        // ulimit 仅放行只读查看 (-a 或单查询开关，拦截设置数值/unlimited)
        if ("ulimit".equals(cmd)) {
            for (int i = idx + 1; i < tokens.size(); i++) {
                String arg = tokens.get(i);
                if (!arg.startsWith("-")) {
                    return false;
                }
            }
            return true;
        }

        // systemctl 子命令白名单
        if ("systemctl".equals(cmd)) {
            int subIdx = skipLeadingFlags(tokens, idx + 1);
            return subIdx < tokens.size() && Set.of("status", "is-active", "is-enabled", "list-units", "list-unit-files", "show", "cat")
                    .contains(tokens.get(subIdx));
        }

        if ("service".equals(cmd)) {
            return idx + 2 < tokens.size() && "status".equals(tokens.get(idx + 2));
        }

        if ("docker".equals(cmd) || "podman".equals(cmd)) {
            int subIdx = skipLeadingFlags(tokens, idx + 1);
            if (subIdx >= tokens.size()) {
                return false;
            }
            String sub = tokens.get(subIdx);
            if (Set.of("ps", "images", "logs", "inspect", "stats", "top", "version", "info", "port", "diff").contains(sub)) {
                return true;
            }
            if (("network".equals(sub) || "volume".equals(sub) || "image".equals(sub) || "container".equals(sub))
                    && subIdx + 1 < tokens.size()) {
                return Set.of("ls", "list", "inspect").contains(tokens.get(subIdx + 1));
            }
            if ("compose".equals(sub) && subIdx + 1 < tokens.size()) {
                return Set.of("ps", "logs", "images", "config", "top", "version", "ls").contains(tokens.get(subIdx + 1));
            }
            return false;
        }

        if ("sort".equals(cmd)) {
            for (int i = idx + 1; i < tokens.size(); i++) {
                String arg = tokens.get(i);
                if ("-o".equals(arg) || arg.startsWith("-o") || arg.startsWith("--output")) {
                    return false;
                }
            }
            return true;
        }

        if ("kubectl".equals(cmd)) {
            int subIdx = skipKubectlGlobalFlags(tokens, idx + 1);
            return subIdx < tokens.size() && Set.of("get", "describe", "logs", "top", "version", "cluster-info", "api-resources", "explain")
                    .contains(tokens.get(subIdx));
        }

        if ("git".equals(cmd)) {
            return isGitCommandReadOnly(tokens, idx);
        }

        if ("find".equals(cmd)) {
            for (int i = idx + 1; i < tokens.size(); i++) {
                String arg = tokens.get(i);
                if ("-delete".equals(arg) || "-exec".equals(arg) || "-execdir".equals(arg)
                        || "-ok".equals(arg) || "-okdir".equals(arg)
                        || "-fprint".equals(arg) || "-fprint0".equals(arg)
                        || "-fprintf".equals(arg) || "-fls".equals(arg)) {
                    return false;
                }
            }
            return true;
        }

        if ("sed".equals(cmd)) {
            for (int i = idx + 1; i < tokens.size(); i++) {
                String arg = tokens.get(i);
                if (arg.startsWith("-i") || "--in-place".equals(arg) || arg.startsWith("--in-place=")) {
                    return false;
                }
                if (SED_DANGEROUS_EXPR.matcher(arg).find()) {
                    return false;
                }
            }
            return true;
        }

        if ("top".equals(cmd)) {
            for (int i = idx + 1; i < tokens.size(); i++) {
                if (tokens.get(i).startsWith("-b")) {
                    return true;
                }
            }
            return false;
        }

        return READ_ONLY_COMMANDS.contains(cmd);
    }

    private static boolean isIpCommandReadOnly(List<String> tokens, int idx) {
        int i = idx + 1;
        while (i < tokens.size() && tokens.get(i).startsWith("-")) {
            i++;
        }
        if (i >= tokens.size()) {
            return true;
        }
        String obj = tokens.get(i).toLowerCase(Locale.ROOT);
        if (!Set.of("a", "addr", "address", "l", "link", "r", "route", "n", "neigh", "neighbour", "rule", "netns").contains(obj)) {
            return false;
        }
        if (i + 1 >= tokens.size()) {
            return true; // 如 `ip a`, `ip addr`, `ip route` 默认均为 show
        }
        String action = tokens.get(i + 1).toLowerCase(Locale.ROOT);
        return Set.of("show", "list", "ls", "lst", "get", "s").contains(action);
    }

    private static boolean isIfconfigReadOnly(List<String> tokens, int idx) {
        int positionalCount = 0;
        for (int i = idx + 1; i < tokens.size(); i++) {
            String arg = tokens.get(i);
            if ("-a".equals(arg) || "-s".equals(arg) || "-v".equals(arg)) {
                continue;
            }
            if (arg.startsWith("-")) {
                return false;
            }
            positionalCount++;
            if (positionalCount > 1) {
                // `ifconfig eth0 down` / `ifconfig eth0 10.0.0.1` 等存在第二个位置参数即视为修改操作
                return false;
            }
        }
        return true;
    }

    private static boolean isGitCommandReadOnly(List<String> tokens, int idx) {
        int subIdx = idx + 1;
        while (subIdx < tokens.size() && tokens.get(subIdx).startsWith("-")) {
            String flag = tokens.get(subIdx);
            if ("-C".equals(flag) || "-c".equals(flag) || "--git-dir".equals(flag) || "--work-tree".equals(flag)) {
                subIdx += 2;
            } else {
                subIdx++;
            }
        }
        if (subIdx >= tokens.size()) {
            return false;
        }
        String sub = tokens.get(subIdx);
        if (Set.of("status", "log", "diff", "show", "rev-parse", "describe", "shortlog", "blame").contains(sub)) {
            return true;
        }
        if ("branch".equals(sub)) {
            for (int i = subIdx + 1; i < tokens.size(); i++) {
                String arg = tokens.get(i);
                if (arg.startsWith("-")) {
                    if (Set.of("-d", "-D", "-m", "-M", "-c", "-C", "-f", "--delete", "--move", "--copy", "--force", "--set-upstream-to", "--unset-upstream")
                            .contains(arg)) {
                        return false;
                    }
                } else if (!arg.startsWith("*") && i > subIdx && !Set.of("--list", "--contains", "--merged", "--no-merged").contains(tokens.get(i - 1))) {
                    // `git branch new-branch` 会创建分支，视为写操作
                    return false;
                }
            }
            return true;
        }
        if ("tag".equals(sub)) {
            for (int i = subIdx + 1; i < tokens.size(); i++) {
                String arg = tokens.get(i);
                if (Set.of("-d", "-a", "-s", "-u", "-f", "-m", "--delete", "--annotate", "--sign", "--force").contains(arg)) {
                    return false;
                }
                if (!arg.startsWith("-") && !Set.of("-l", "--list", "--contains").contains(tokens.get(i - 1))) {
                    return false;
                }
            }
            return true;
        }
        if ("remote".equals(sub)) {
            if (subIdx + 1 >= tokens.size()) {
                return true;
            }
            String next = tokens.get(subIdx + 1);
            return "-v".equals(next) || "--verbose".equals(next) || "show".equals(next) || "get-url".equals(next);
        }
        return false;
    }

    private static int skipEnvAssignments(List<String> tokens) {
        int idx = 0;
        while (idx < tokens.size()) {
            String tok = tokens.get(idx);
            if (tok.contains("=") && !tok.startsWith("-") && !tok.startsWith("=")) {
                idx++;
            } else {
                break;
            }
        }
        return idx;
    }

    private static int skipLeadingFlags(List<String> tokens, int start) {
        int i = start;
        while (i < tokens.size() && tokens.get(i).startsWith("-")) {
            i++;
        }
        return i;
    }

    private static int skipKubectlGlobalFlags(List<String> tokens, int start) {
        int i = start;
        while (i < tokens.size() && tokens.get(i).startsWith("-")) {
            String flag = tokens.get(i);
            if (Set.of("-n", "--namespace", "--context", "--kubeconfig", "-s", "--server").contains(flag)) {
                i += 2;
            } else {
                i++;
            }
        }
        return i;
    }

    /**
     * 规范化命令名称：剥离引号、反斜杠转义（如 {@code \sudo}）及绝对路径前缀（如 {@code /usr/bin/cat} -> {@code cat}）。
     */
    private static String normalizeCommandName(String token) {
        if (token == null || token.isBlank()) {
            return "";
        }
        String s = token.trim();
        while (s.startsWith("\\")) {
            s = s.substring(1);
        }
        if ((s.startsWith("\"") && s.endsWith("\"")) || (s.startsWith("'") && s.endsWith("'"))) {
            if (s.length() >= 2) {
                s = s.substring(1, s.length() - 1);
            }
        }
        int slash = s.lastIndexOf('/');
        if (slash >= 0 && slash < s.length() - 1) {
            s = s.substring(slash + 1);
        }
        return s.toLowerCase(Locale.ROOT);
    }

    /**
     * 检测引号外的子 Shell 替换 {@code $(...)}（支持多层嵌套）、反引号 {@code `...`} 与进程替换 {@code <(...)} / {@code >(...)}。
     */
    private static boolean containsSubshellOrProcessSubstitution(String cmd) {
        boolean inSingle = false;
        boolean inDouble = false;
        for (int i = 0; i < cmd.length(); i++) {
            char c = cmd.charAt(i);
            if (c == '\\' && !inSingle && i + 1 < cmd.length()) {
                i++;
                continue;
            }
            if (c == '\'' && !inDouble) {
                inSingle = !inSingle;
                continue;
            }
            if (c == '"' && !inSingle) {
                inDouble = !inDouble;
                continue;
            }
            if (!inSingle) {
                if (c == '`') {
                    return true;
                }
                if (c == '$' && i + 1 < cmd.length() && cmd.charAt(i + 1) == '(') {
                    return true;
                }
                if (!inDouble && (c == '<' || c == '>') && i + 1 < cmd.length() && cmd.charAt(i + 1) == '(') {
                    return true;
                }
            }
        }
        return false;
    }

    /**
     * 仅在引号外部检测输出重定向符号 {@code >} / {@code >>}，避免误伤引号内的字面量文本。
     */
    private static boolean containsUnquotedOutputRedirect(String cmd) {
        StringBuilder unquoted = new StringBuilder(cmd.length());
        boolean inSingle = false;
        boolean inDouble = false;
        for (int i = 0; i < cmd.length(); i++) {
            char c = cmd.charAt(i);
            if (c == '\\' && !inSingle && i + 1 < cmd.length()) {
                unquoted.append(' ');
                i++;
                continue;
            }
            if (c == '\'' && !inDouble) {
                inSingle = !inSingle;
                unquoted.append(' ');
                continue;
            }
            if (c == '"' && !inSingle) {
                inDouble = !inDouble;
                unquoted.append(' ');
                continue;
            }
            unquoted.append((inSingle || inDouble) ? ' ' : c);
        }
        return OUTPUT_REDIRECT_PATTERN.matcher(unquoted.toString()).find();
    }

    /**
     * 引号感知的复合命令分段切分（支持 {@code ;}、{@code &&}、{@code &}、{@code ||}、{@code |} 与换行符）。
     */
    private static List<String> splitCommandSegments(String cmd) {
        List<String> segments = new ArrayList<>();
        StringBuilder cur = new StringBuilder();
        boolean inSingle = false;
        boolean inDouble = false;
        for (int i = 0; i < cmd.length(); i++) {
            char c = cmd.charAt(i);
            if (c == '\\' && !inSingle && i + 1 < cmd.length()) {
                cur.append(c).append(cmd.charAt(++i));
                continue;
            }
            if (c == '\'' && !inDouble) {
                inSingle = !inSingle;
                cur.append(c);
                continue;
            }
            if (c == '"' && !inSingle) {
                inDouble = !inDouble;
                cur.append(c);
                continue;
            }
            if (!inSingle && !inDouble) {
                if (c == ';' || c == '\n' || c == '\r') {
                    segments.add(cur.toString());
                    cur.setLength(0);
                    continue;
                }
                if (c == '&' || c == '|') {
                    if (i + 1 < cmd.length() && cmd.charAt(i + 1) == c) {
                        i++;
                    }
                    segments.add(cur.toString());
                    cur.setLength(0);
                    continue;
                }
            }
            cur.append(c);
        }
        if (!cur.isEmpty()) {
            segments.add(cur.toString());
        }
        return segments;
    }

    /**
     * 引号感知的轻量级 Shell 词法分词器。
     */
    private static List<String> tokenizeShellWords(String segment) {
        List<String> tokens = new ArrayList<>();
        StringBuilder cur = new StringBuilder();
        boolean inSingle = false;
        boolean inDouble = false;
        for (int i = 0; i < segment.length(); i++) {
            char c = segment.charAt(i);
            if (c == '\'' && !inDouble) {
                inSingle = !inSingle;
                continue;
            }
            if (c == '"' && !inSingle) {
                inDouble = !inDouble;
                continue;
            }
            if (!inSingle && !inDouble && Character.isWhitespace(c)) {
                if (!cur.isEmpty()) {
                    tokens.add(cur.toString());
                    cur.setLength(0);
                }
                continue;
            }
            cur.append(c);
        }
        if (!cur.isEmpty()) {
            tokens.add(cur.toString());
        }
        return tokens;
    }
}
