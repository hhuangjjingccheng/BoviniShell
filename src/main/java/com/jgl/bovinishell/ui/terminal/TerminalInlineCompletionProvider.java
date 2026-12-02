package com.jgl.bovinishell.ui.terminal;

import com.jgl.bovinishell.config.I18nKeys;
import com.jgl.bovinishell.core.AppContext;
import com.jgl.bovinishell.model.CommandCategory;
import com.jgl.bovinishell.model.CommandItem;
import com.jgl.bovinishell.repository.CommandRepository;
import com.jgl.bovinishell.repository.HistoryRepository;
import com.jgl.bovinishell.utils.I18nUtils;

import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;

/**
 * 终端内联自动补全数据提供与候选排序引擎（对标 WindTerm / Warp 的光标跟随智能补全）。
 * <p>
 * 聚合三层补全数据源：
 * <ol>
 *     <li>用户真实执行过的历史命令（{@link HistoryRepository}）</li>
 *     <li>用户保存的快捷指令库（{@link CommandRepository}）</li>
 *     <li>内置高频 Linux / Docker / Kubernetes / Systemd / Git / 网络运维命令词典</li>
 * </ol>
 *
 * @author BoviniShell
 */
public final class TerminalInlineCompletionProvider {

    /**
     * 补全候选项来源类型。
     */
    public enum CandidateSource {
        HISTORY,
        SAVED_COMMAND,
        BUILTIN;

        /**
         * 获取当前语言环境下的简短来源标签文本。
         */
        public String getBadgeText() {
            return switch (this) {
                case HISTORY -> I18nUtils.getString(I18nKeys.TERMINAL_AUTOCOMPLETE_SOURCE_HISTORY);
                case SAVED_COMMAND -> I18nUtils.getString(I18nKeys.TERMINAL_AUTOCOMPLETE_SOURCE_SAVED);
                case BUILTIN -> I18nUtils.getString(I18nKeys.TERMINAL_AUTOCOMPLETE_SOURCE_BUILTIN);
            };
        }
    }

    /**
     * 单个补全候选项实体。
     */
    public static final class CompletionCandidate {
        private final String command;
        private final String description;
        private final CandidateSource source;
        private final int matchStart;
        private final int matchLength;

        public CompletionCandidate(String command, String description, CandidateSource source, int matchStart, int matchLength) {
            this.command = command;
            this.description = description != null ? description : "";
            this.source = source != null ? source : CandidateSource.BUILTIN;
            this.matchStart = Math.max(0, matchStart);
            this.matchLength = Math.max(0, matchLength);
        }

        public String getCommand() {
            return command;
        }

        public String getDescription() {
            return description;
        }

        public CandidateSource getSource() {
            return source;
        }

        public int getMatchStart() {
            return matchStart;
        }

        public int getMatchLength() {
            return matchLength;
        }
    }

    private record BuiltinEntry(String command, String description) {
    }

    /**
     * 内置高频 Linux / 容器 / 网络 / 运维命令与常用参数词典。
     */
    private static final List<BuiltinEntry> BUILTIN_DICTIONARY = List.of(
            new BuiltinEntry("ls -la", "列出全部文件详情"),
            new BuiltinEntry("ll -h", "人性化显示文件大小"),
            new BuiltinEntry("cd ..", "返回上级目录"),
            new BuiltinEntry("pwd", "显示当前工作目录"),
            new BuiltinEntry("tail -f ", "实时追踪文件末尾输出"),
            new BuiltinEntry("tail -n 100 -f ", "查看末尾 100 行并持续追踪"),
            new BuiltinEntry("grep -rn ", "递归搜索文本并显示行号"),
            new BuiltinEntry("grep -iE ", "忽略大小写扩展正则匹配"),
            new BuiltinEntry("find . -name ", "按文件名查找当前目录"),
            new BuiltinEntry("find / -type f -size +100M", "查找大于 100MB 的大文件"),
            new BuiltinEntry("ps -ef | grep ", "按名称过滤活动进程"),
            new BuiltinEntry("ps aux --sort=-%mem | head -n 15", "按内存占用排序前 15 进程"),
            new BuiltinEntry("ps aux --sort=-%cpu | head -n 15", "按 CPU 占用排序前 15 进程"),
            new BuiltinEntry("top -c", "实时监控进程与完整命令行"),
            new BuiltinEntry("htop", "交互式系统资源监控"),
            new BuiltinEntry("df -h", "查看磁盘分区使用率"),
            new BuiltinEntry("du -sh *", "统计当前目录各子项大小"),
            new BuiltinEntry("free -h", "查看系统内存与 Swap 使用情况"),
            new BuiltinEntry("uptime", "查看系统运行时间与平均负载"),
            new BuiltinEntry("uname -a", "查看内核与系统架构信息"),
            new BuiltinEntry("ss -tunlp", "查看所有监听中的 TCP/UDP 端口"),
            new BuiltinEntry("netstat -tunlp", "查看网络端口监听与所属进程"),
            new BuiltinEntry("lsof -i :", "按端口号查询占用进程"),
            new BuiltinEntry("curl -I ", "仅请求 HTTP 响应头"),
            new BuiltinEntry("curl -sSL ", "静默请求并跟随重定向"),
            new BuiltinEntry("ping -c 4 ", "发送 4 个 ICMP 探测包"),
            new BuiltinEntry("systemctl status ", "查看 systemd 服务运行状态"),
            new BuiltinEntry("systemctl restart ", "重启 systemd 服务"),
            new BuiltinEntry("systemctl enable --now ", "设置开机自启并立即启动"),
            new BuiltinEntry("systemctl daemon-reload", "重载 systemd 单元配置"),
            new BuiltinEntry("journalctl -xeu ", "查看指定服务的系统日志"),
            new BuiltinEntry("journalctl -f -n 100", "实时跟随最新系统日志"),
            new BuiltinEntry("docker ps -a", "列出所有容器含已停止"),
            new BuiltinEntry("docker logs -f --tail 100 ", "实时查看容器末尾日志"),
            new BuiltinEntry("docker exec -it ", "进入容器交互式终端"),
            new BuiltinEntry("docker stats --no-stream", "查看容器实时资源占用快照"),
            new BuiltinEntry("docker images", "列出本地 Docker 镜像"),
            new BuiltinEntry("docker compose up -d", "后台启动 Compose 服务栈"),
            new BuiltinEntry("docker compose ps", "查看 Compose 服务状态"),
            new BuiltinEntry("docker compose logs -f", "实时追踪 Compose 日志"),
            new BuiltinEntry("kubectl get pods -A", "查看所有命名空间 Pod 状态"),
            new BuiltinEntry("kubectl get svc -A", "查看所有命名空间 Service"),
            new BuiltinEntry("kubectl logs -f ", "实时查看 Pod 容器日志"),
            new BuiltinEntry("kubectl describe pod ", "查看 Pod 详情与事件"),
            new BuiltinEntry("kubectl exec -it ", "在 Pod 容器内执行交互命令"),
            new BuiltinEntry("tar -zxvf ", "解压 .tar.gz 归档包"),
            new BuiltinEntry("tar -zcvf ", "打包压缩为 .tar.gz"),
            new BuiltinEntry("chmod +x ", "赋予脚本可执行权限"),
            new BuiltinEntry("chmod 600 ", "设置密钥文件严格仅所有者读写"),
            new BuiltinEntry("chown -R ", "递归修改文件所属用户与组"),
            new BuiltinEntry("scp -r ", "通过 SSH 递归拷贝目录"),
            new BuiltinEntry("rsync -avzP ", "增量压缩同步并显示进度"),
            new BuiltinEntry("git status", "查看工作区变更状态"),
            new BuiltinEntry("git log --oneline -n 10", "查看最近 10 条精简提交记录"),
            new BuiltinEntry("git pull --rebase", "变基拉取最新远程分支"),
            new BuiltinEntry("git diff", "查看未暂存代码差异"),
            new BuiltinEntry("vim ", "使用 Vim 编辑文件"),
            new BuiltinEntry("cat ", "输出文件全部内容"),
            new BuiltinEntry("less +F ", "分页浏览并实时跟随文件"),
            new BuiltinEntry("sudo su -", "切换至 root 用户环境"),
            new BuiltinEntry("history | grep ", "搜索 Shell 历史命令记录"),
            new BuiltinEntry("show running-config", "Cisco IOS 查看当前运行配置"),
            new BuiltinEntry("show ip interface brief", "Cisco IOS 查看接口 IP 与链路状态摘要"),
            new BuiltinEntry("show version", "Cisco IOS 查看设备型号与固件版本"),
            new BuiltinEntry("configure terminal", "Cisco IOS 进入全局配置模式"),
            new BuiltinEntry("display current-configuration", "Huawei VRP / H3C 查看当前生效配置"),
            new BuiltinEntry("display interface brief", "Huawei VRP / H3C 查看端口物理与协议状态"),
            new BuiltinEntry("display ip routing-table", "Huawei VRP / H3C 查看全局路由表"),
            new BuiltinEntry("system-view", "Huawei VRP / H3C 进入系统配置视图")
    );

    private static volatile List<String> customHistoryOverride = null;
    private static volatile List<CommandItem> customSavedCommandsOverride = null;

    private TerminalInlineCompletionProvider() {
    }

    /**
     * 供单元测试注入自定义历史命令列表（传入 null 恢复默认仓储读取）。
     */
    public static void setCustomHistoryOverrideForTesting(List<String> historyOverride) {
        customHistoryOverride = historyOverride;
    }

    /**
     * 供单元测试注入自定义快捷指令列表（传入 null 恢复默认仓储读取）。
     */
    public static void setCustomSavedCommandsOverrideForTesting(List<CommandItem> savedOverride) {
        customSavedCommandsOverride = savedOverride;
    }

    /**
     * 根据当前终端已键入的前缀字符串生成排序后的补全候选列表。
     *
     * @param rawInput   当前用户在命令行键入的文本
     * @param maxResults 最大返回条数（建议 5~8 条）
     * @return 排序且去重后的补全候选项列表
     */
    public static List<CompletionCandidate> suggest(String rawInput, int maxResults) {
        if (rawInput == null || maxResults <= 0) {
            return List.of();
        }
        String query = rawInput.stripLeading();
        if (query.isEmpty() || query.length() > 120) {
            return List.of();
        }
        String lowerQuery = query.toLowerCase(Locale.ROOT);

        List<CompletionCandidate> prefixMatches = new ArrayList<>();
        List<CompletionCandidate> containsMatches = new ArrayList<>();
        Set<String> seenCommands = new LinkedHashSet<>();

        // 1. 历史命令源（最新录入的排在后面，逆序遍历优先呈现最近使用的命令）
        List<String> historyList = loadHistoryCommands();
        for (int i = historyList.size() - 1; i >= 0; i--) {
            String cmd = historyList.get(i);
            if (cmd == null) {
                continue;
            }
            String trimmed = cmd.trim();
            if (trimmed.isEmpty() || trimmed.equals(query) || !seenCommands.add(trimmed)) {
                continue;
            }
            String lowerCmd = trimmed.toLowerCase(Locale.ROOT);
            if (lowerCmd.startsWith(lowerQuery)) {
                prefixMatches.add(new CompletionCandidate(trimmed, "", CandidateSource.HISTORY, 0, query.length()));
            } else {
                int idx = lowerCmd.indexOf(lowerQuery);
                if (idx > 0 && query.length() >= 2) {
                    containsMatches.add(new CompletionCandidate(trimmed, "", CandidateSource.HISTORY, idx, query.length()));
                }
            }
        }

        // 2. 快捷指令仓储源
        List<CommandItem> savedCommands = loadSavedCommands();
        for (CommandItem item : savedCommands) {
            if (item == null || item.getCommandText() == null) {
                continue;
            }
            // 仅对单行快捷指令提供内联补全
            String content = item.getCommandText().trim();
            if (content.isEmpty() || content.contains("\n") || content.equals(query) || !seenCommands.add(content)) {
                continue;
            }
            String desc = item.getName() != null ? item.getName().trim() : "";
            String lowerCmd = content.toLowerCase(Locale.ROOT);
            if (lowerCmd.startsWith(lowerQuery)) {
                prefixMatches.add(new CompletionCandidate(content, desc, CandidateSource.SAVED_COMMAND, 0, query.length()));
            } else {
                int idx = lowerCmd.indexOf(lowerQuery);
                if (idx > 0 && query.length() >= 2) {
                    containsMatches.add(new CompletionCandidate(content, desc, CandidateSource.SAVED_COMMAND, idx, query.length()));
                }
            }
        }

        // 3. 内置高频运维命令词典
        for (BuiltinEntry entry : BUILTIN_DICTIONARY) {
            String cmd = entry.command();
            String trimmedCompare = cmd.trim();
            if (cmd.equals(query) || trimmedCompare.equals(query) || !seenCommands.add(cmd)) {
                continue;
            }
            String lowerCmd = cmd.toLowerCase(Locale.ROOT);
            if (lowerCmd.startsWith(lowerQuery)) {
                prefixMatches.add(new CompletionCandidate(cmd, entry.description(), CandidateSource.BUILTIN, 0, query.length()));
            } else {
                int idx = lowerCmd.indexOf(lowerQuery);
                if (idx > 0 && query.length() >= 2) {
                    containsMatches.add(new CompletionCandidate(cmd, entry.description(), CandidateSource.BUILTIN, idx, query.length()));
                }
            }
        }

        List<CompletionCandidate> result = new ArrayList<>(Math.min(maxResults, prefixMatches.size() + containsMatches.size()));
        for (CompletionCandidate c : prefixMatches) {
            if (result.size() >= maxResults) {
                return result;
            }
            result.add(c);
        }
        for (CompletionCandidate c : containsMatches) {
            if (result.size() >= maxResults) {
                return result;
            }
            result.add(c);
        }
        return result;
    }

    /**
     * 计算当用户采纳某个补全候选项时，应当向底层 TTY 发送的字符序列。
     * <p>
     * 若候选项以当前已输入文本精确开头，则仅发送剩余后缀部分；
     * 若为大小写不同或子串命中，则先发送退格符清除已输入前缀再发送完整命令。
     *
     * @param currentInput 当前已键入的前缀
     * @param candidate    采纳的补全候选项
     * @return 应写入 TTY 的字符串
     */
    public static String computeCompletionWriteString(String currentInput, CompletionCandidate candidate) {
        if (candidate == null || candidate.getCommand() == null) {
            return "";
        }
        String target = candidate.getCommand();
        if (currentInput == null || currentInput.isEmpty()) {
            return target;
        }
        String query = currentInput.stripLeading();
        if (target.startsWith(query)) {
            return target.substring(query.length());
        }
        // 使用 DEL (0x7F) 与终端 Backspace 键保持一致，逐字符清除已键入前缀后写入完整命令
        return "\u007f".repeat(query.length()) + target;
    }

    private static List<String> loadHistoryCommands() {
        List<String> override = customHistoryOverride;
        if (override != null) {
            return override;
        }
        try {
            HistoryRepository repo = AppContext.getService(HistoryRepository.class);
            List<String> loaded = repo != null ? repo.loadHistory() : null;
            return loaded != null ? loaded : List.of();
        } catch (Exception ignored) {
            return List.of();
        }
    }

    private static List<CommandItem> loadSavedCommands() {
        List<CommandItem> override = customSavedCommandsOverride;
        if (override != null) {
            return override;
        }
        try {
            CommandRepository repo = AppContext.getService(CommandRepository.class);
            List<CommandCategory> categories = repo != null ? repo.findAll() : null;
            if (categories == null || categories.isEmpty()) {
                return List.of();
            }
            List<CommandItem> items = new ArrayList<>();
            for (CommandCategory cat : categories) {
                if (cat != null && cat.getCommands() != null) {
                    items.addAll(cat.getCommands());
                }
            }
            return items;
        } catch (Exception ignored) {
            return List.of();
        }
    }
}
