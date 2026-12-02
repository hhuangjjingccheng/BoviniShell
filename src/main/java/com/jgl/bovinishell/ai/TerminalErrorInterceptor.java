package com.jgl.bovinishell.ai;

import com.jgl.bovinishell.config.AppConstants;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.locks.ReentrantLock;
import java.util.function.Consumer;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * 终端输出流异常主动感知与实时故障特征拦截器。
 * <p>
 * 采用轻量零依赖方案，基于滑窗缓冲与高性能正则引擎清洗 ANSI 终端控制序列，
 * 实时精准匹配 12 类典型 SRE 生产故障（如 OOM、端口占用、权限阻断、K8s 容器崩溃等），
 * 并实施分类防抖节流（Cooldown Throttle），将命中结果推送至注册的监听器。
 */
public class TerminalErrorInterceptor {
    private static final Logger log = LoggerFactory.getLogger(TerminalErrorInterceptor.class);

    /**
     * ANSI 控制字符及色彩样式转义序列清洗正则
     */
    private static final Pattern ANSI_PATTERN = Pattern.compile(
            "\\x1B(?:[@-Z\\\\-_]|\\[[0-?]*[ -/]*[@-~])"
    );

    /**
     * 内部错误模式匹配规则定义
     */
    private static class Rule {
        final String category;
        final String title;
        final Pattern pattern;
        final String rootCauseZh;
        final String rootCauseEn;
        final FixCommandGenerator fixGenerator;

        Rule(String category, String title, String regex, String rootCauseZh, String rootCauseEn, FixCommandGenerator fixGenerator) {
            this.category = category;
            this.title = title;
            this.pattern = Pattern.compile(regex, Pattern.CASE_INSENSITIVE | Pattern.MULTILINE);
            this.rootCauseZh = rootCauseZh;
            this.rootCauseEn = rootCauseEn;
            this.fixGenerator = fixGenerator;
        }
    }

    @FunctionalInterface
    public interface FixCommandGenerator {
        String generate(Matcher matcher, String matchedLine);
    }

    private static final List<Rule> RULES = new ArrayList<>();

    static {
        // 1. Java 内存溢出 (OOM)
        RULES.add(new Rule(
                "JAVA_OOM",
                "Java 虚拟机内存溢出 (OutOfMemoryError)",
                "java\\.lang\\.OutOfMemoryError:\\s*(?:Java heap space|Metaspace|GC overhead limit exceeded|Direct buffer memory|unable to create native thread)",
                "JVM 堆内存、元空间或系统原生线程达到上限耗尽，导致进程无法继续分配对象。",
                "JVM Heap, Metaspace, or native threads exhausted, causing OutOfMemoryError.",
                (m, line) -> "jcmd $(pgrep -f java | head -n 1) GC.heap_info 2>/dev/null || ps aux --sort=-%mem | head -n 10"
        ));

        // 2. 端口占用冲突
        RULES.add(new Rule(
                "PORT_IN_USE",
                "网络监听端口被占用冲突 (Address In Use)",
                "(?:Address already in use|bind:\\s*address already in use|listen tcp.*bind:\\s*address already in use|Port\\s+(\\d+)\\s+is already in use)",
                "目标网络端口已被其他正在运行的进程绑定监听，当前服务绑定失败。",
                "The target port is already bound by another running process.",
                (m, line) -> {
                    String port = null;
                    for (int i = 1; i <= m.groupCount(); i++) {
                        if (m.group(i) != null && !m.group(i).isBlank()) {
                            port = m.group(i).trim();
                            break;
                        }
                    }
                    if (port == null || port.isEmpty()) {
                        Matcher portMatcher = Pattern.compile("(?::|port\\s+)(\\d{2,5})", Pattern.CASE_INSENSITIVE).matcher(line);
                        if (portMatcher.find()) {
                            port = portMatcher.group(1);
                        }
                    }
                    if (port != null && !port.isBlank()) {
                        return "lsof -nP -iTCP:" + port + " -sTCP:LISTEN || ss -tulpn | grep :" + port;
                    }
                    return "lsof -i -P -n | grep LISTEN || ss -tulpn";
                }
        ));

        // 3. 权限不足 / 拒绝访问
        RULES.add(new Rule(
                "PERMISSION_DENIED",
                "文件或系统调用权限不足 (Permission Denied)",
                "(?:permission denied|Operation not permitted|Access denied|无法访问：权限不足)",
                "当前执行用户缺乏对目标文件、套接字或系统资源的读、写或可执行权限。",
                "Current user lacks required permissions on target file, socket, or resource.",
                (m, line) -> "ls -ld . && id || sudo chmod -R u+rw ."
        ));

        // 4. 命令未找到
        RULES.add(new Rule(
                "COMMAND_NOT_FOUND",
                "找不到系统或自定义可执行命令 (Command Not Found)",
                "(?:bash|zsh|sh):\\s*(?:command not found|未找到命令):?\\s*([a-zA-Z0-9_.-]+)",
                "执行的命令行程序未安装或未加入环境变量 $PATH 检索目录中。",
                "The command is not installed or not in the system $PATH environment variable.",
                (m, line) -> {
                    String cmd = m.groupCount() >= 1 && m.group(1) != null ? m.group(1).trim() : "";
                    if (!cmd.isEmpty()) {
                        return "echo $PATH && which " + cmd + " 2>/dev/null || which brew && brew info " + cmd + " || apt-cache search " + cmd;
                    }
                    return "echo $PATH";
                }
        ));

        // 5. 磁盘或卷空间已耗尽
        RULES.add(new Rule(
                "DISK_FULL",
                "磁盘设备空间或 Inode 节点已耗尽 (No Space Left)",
                "(?:No space left on device|设备上没有空间|Disk quota exceeded|write error: No space left)",
                "目标文件系统分区存储容量已达到 100% 满额或磁盘 Inode 索引节点全部耗尽。",
                "Filesystem partition or inode table is completely full.",
                (m, line) -> "df -hT && df -i && du -ahx / 2>/dev/null | sort -rh | head -n 15"
        ));

        // 6. 网络连接被拒绝
        RULES.add(new Rule(
                "CONNECTION_REFUSED",
                "TCP 网络对端连接被拒绝 (Connection Refused)",
                "(?:Connection refused|connect:\\s*connection refused|对端连接被拒绝|ECONNREFUSED)",
                "目标主机活跃在线，但在指定的端口上没有运行对应服务，或者防火墙显式回复了 RST 报文。",
                "Target host is reachable, but no service is listening on the destination port.",
                (m, line) -> "nc -zv -w 3 127.0.0.1 80 2>/dev/null || iptables -L -n -v | head -n 20"
        ));

        // 7. Kubernetes Pod 循环崩溃 (CrashLoopBackOff)
        RULES.add(new Rule(
                "K8S_CRASH_LOOP",
                "K8s Pod 容器循环崩溃重启 (CrashLoopBackOff)",
                "(?:CrashLoopBackOff|Back-off \\d+s restarting failed container)",
                "Kubernetes Pod 内部主进程在启动后立即异常退出，Kubelet 按退避算法反复重试拉起。",
                "Kubernetes pod container exited with failure repeatedly, causing kubelet back-off restart.",
                (m, line) -> "kubectl describe pod $(kubectl get pods --field-selector=status.phase!=Running -o jsonpath='{.items[0].metadata.name}' 2>/dev/null) 2>/dev/null || kubectl get pods"
        ));

        // 8. Kubernetes 镜像拉取失败 (ImagePullBackOff)
        RULES.add(new Rule(
                "K8S_IMAGE_PULL_BACKOFF",
                "K8s 镜像拉取阻断失败 (ImagePullBackOff)",
                "(?:ImagePullBackOff|ErrImagePull|failed to pull and unpack image)",
                "容器镜像仓库凭据无效、私有仓库认证超时或镜像标签 (tag) 在 Registry 中不存在。",
                "Container registry credentials failed, network timeout, or image tag does not exist.",
                (m, line) -> "kubectl get events --sort-by='.metadata.creationTimestamp' | tail -n 15"
        ));

        // 9. 段错误核心转储 (Segmentation Fault)
        RULES.add(new Rule(
                "SEGMENTATION_FAULT",
                "底层指针越界与段错误 (Segmentation Fault)",
                "(?:Segmentation fault(?:\\s*\\(core dumped\\))?|SIGSEGV|段错误)",
                "程序试图访问未经授权的受保护内存地址或空指针解引用，操作系统内核触发 SIGSEGV 强制终止进程。",
                "Memory access violation or null pointer dereference, terminated by kernel SIGSEGV.",
                (m, line) -> "dmesg -T | grep -i segfault | tail -n 10 || ulimit -c unlimited"
        ));

        // 10. SSH 主机验证变更警报
        RULES.add(new Rule(
                "SSH_HOST_KEY_MISMATCH",
                "SSH 远端主机指纹变更冲突 (Host Key Mismatch)",
                "(?:WARNING: REMOTE HOST IDENTIFICATION HAS CHANGED|Host key verification failed|Offending key in\\s+([^:]+):(\\d+))",
                "远端主机重新安装了系统或更换了 SSH 密钥对，与本地 ~/.ssh/known_hosts 中记录的历史指纹不匹配。",
                "Remote host identification has changed, mismatched with ~/.ssh/known_hosts.",
                (m, line) -> {
                    if (m.groupCount() >= 2 && m.group(1) != null && m.group(2) != null) {
                        return "sed -i '' '" + m.group(2) + "d' " + m.group(1);
                    }
                    return "ssh-keygen -R <hostname>";
                }
        ));

        // 11. Git 合并冲突
        RULES.add(new Rule(
                "GIT_MERGE_CONFLICT",
                "Git 分支代码合并冲突阻断 (Merge Conflict)",
                "(?:CONFLICT \\(content\\): Merge conflict in|Automatic merge failed; fix conflicts and then commit the result)",
                "多个分支在相同文件的相同代码段落进行了非兼容修改，Git 无法自动合并，需手动介入处理。",
                "Git encountered conflicting edits in branch merge that require manual resolution.",
                (m, line) -> "git status --short | grep -E '^(UU|AA|DD)' && git diff"
        ));

        // 12. 脚本/代码语法错误
        RULES.add(new Rule(
                "SYNTAX_ERROR",
                "命令或脚本语法解析异常 (Syntax Error)",
                "(?:syntax error near unexpected token|SyntaxError:\\s*invalid syntax|Parse error: syntax error)",
                "脚本解释器遇到未闭合的括号、引号或非法的语法关键字结构。",
                "Script interpreter encountered an invalid token, unclosed quote, or syntax flaw.",
                (m, line) -> "bash -n <script.sh> 2>/dev/null || python3 -m py_compile <script.py>"
        ));

        // 13. 嵌入式板卡 / Linux 串口 Kernel Panic 崩溃
        RULES.add(new Rule(
                "KERNEL_PANIC",
                "内核致命恐慌崩溃 (Kernel Panic)",
                "Kernel panic\\s*-\\s*not syncing:\\s*(.+)",
                "操作系统或嵌入式板卡发生不可恢复内核异常（如根文件系统挂载失败、驱动空指针或 Watchdog 超时）。",
                "Unrecoverable Linux/Embedded Kernel Panic (root VFS mount failure, driver fault, or watchdog timeout).",
                (m, line) -> "dmesg -T | tail -n 50"
        ));

        // 14. 网络交换机端口物理协议震荡 / 环路告警 (Cisco IOS / Huawei VRP)
        RULES.add(new Rule(
                "SWITCH_PORT_FAULT",
                "网络交换机端口链路震荡或异常关闭 (Switch Interface Fault)",
                "(?:%LINEPROTO-5-UPDOWN:.*changed state to down|%PM-4-ERR_DISABLE:|%IFNET/\\d+/LINK_STATE:.*DOWN)",
                "交换机接口物理光模块失锁、BPDU 防环保护（err-disable）或对端设备掉电导致链路中断。",
                "Switch port link down or err-disabled due to transceiver loss, BPDU guard loop, or peer power loss.",
                (m, line) -> "show interfaces status err-disabled"
        ));
    }

    private final StringBuilder slidingBuffer = new StringBuilder(4096);
    private final Map<String, Long> categoryLastTriggerTime = new ConcurrentHashMap<>();
    private final ReentrantLock interceptorLock = new ReentrantLock();
    private final long cooldownMs;
    private Consumer<TerminalErrorMatch> errorListener;

    /**
     * 创建终端错误拦截器实例，采用默认防抖间隔。
     */
    public TerminalErrorInterceptor() {
        this(AppConstants.DEFAULT_AI_DIAGNOSTIC_COOLDOWN_MS);
    }

    /**
     * 创建终端错误拦截器实例。
     *
     * @param cooldownMs 相同错误类别的防抖冷却周期（毫秒）
     */
    public TerminalErrorInterceptor(long cooldownMs) {
        this.cooldownMs = cooldownMs > 0 ? cooldownMs : AppConstants.DEFAULT_AI_DIAGNOSTIC_COOLDOWN_MS;
    }

    /**
     * 注册错误感知监听器。
     *
     * @param listener 命中错误时的回调
     */
    public void setErrorListener(Consumer<TerminalErrorMatch> listener) {
        this.errorListener = listener;
    }

    /**
     * 清空当前滑动缓冲区与冷却时间状态。
     */
    public void reset() {
        interceptorLock.lock();
        try {
            slidingBuffer.setLength(0);
            categoryLastTriggerTime.clear();
        } finally {
            interceptorLock.unlock();
        }
    }

    /**
     * 将从终端底层管道读取到的字符切片喂入拦截器进行滑窗分析。
     *
     * @param buf    字符数组
     * @param offset 偏移量
     * @param length 长度
     */
    public void feedChunk(char[] buf, int offset, int length) {
        if (buf == null || length <= 0) {
            return;
        }
        feedText(new String(buf, offset, length));
    }

    /**
     * 喂入字符串文本。
     *
     * @param text 文本
     */
    public void feedText(String text) {
        if (text == null || text.isEmpty()) {
            return;
        }

        String chunkToProcess = null;
        interceptorLock.lock();
        try {
            slidingBuffer.append(text);

            // 限制滑动缓冲区最大长度为 8KB，避免长时间会话内存膨胀
            if (slidingBuffer.length() > 8192) {
                slidingBuffer.delete(0, slidingBuffer.length() - 4096);
            }

            // 仅当包含换行符时触发逐行清洗与规则匹配
            int lastNewline = slidingBuffer.lastIndexOf("\n");
            if (lastNewline < 0) {
                lastNewline = slidingBuffer.lastIndexOf("\r");
            }

            if (lastNewline >= 0) {
                chunkToProcess = slidingBuffer.substring(0, lastNewline + 1);
                slidingBuffer.delete(0, lastNewline + 1);
            }
        } finally {
            interceptorLock.unlock();
        }

        if (chunkToProcess != null) {
            processLines(chunkToProcess);
        }
    }

    /**
     * 逐行清洗 ANSI 控制码并匹配预设规则
     *
     * @param chunk 待处理文本块
     */
    private void processLines(String chunk) {
        String[] lines = chunk.split("[\\r\\n]+");
        long now = System.currentTimeMillis();

        for (String rawLine : lines) {
            if (rawLine == null || rawLine.isBlank()) {
                continue;
            }
            // 清洗 ANSI Escape 序列
            String cleanLine = ANSI_PATTERN.matcher(rawLine).replaceAll("").trim();
            if (cleanLine.length() < 5) {
                continue;
            }

            for (Rule rule : RULES) {
                Long lastTrigger = categoryLastTriggerTime.get(rule.category);
                if (lastTrigger != null && (now - lastTrigger) < cooldownMs) {
                    continue; // 处于防抖冷却期
                }

                Matcher matcher = rule.pattern.matcher(cleanLine);
                if (matcher.find()) {
                    categoryLastTriggerTime.put(rule.category, now);
                    String suggestedCmd = rule.fixGenerator.generate(matcher, cleanLine);
                    TerminalErrorMatch match = new TerminalErrorMatch(
                            rule.category,
                            rule.title,
                            cleanLine,
                            rule.rootCauseZh,
                            rule.rootCauseEn,
                            suggestedCmd
                    );
                    log.info("终端错误流命中规则 [{}]: {}", rule.category, cleanLine);
                    dispatchMatch(match);
                    break; // 单行优先匹配最高置信度规则
                }
            }
        }
    }

    private void dispatchMatch(TerminalErrorMatch match) {
        Consumer<TerminalErrorMatch> listener = this.errorListener;
        if (listener != null) {
            try {
                listener.accept(match);
            } catch (Exception e) {
                log.warn("终端错误感知回调分发失败: {}", e.getMessage());
            }
        }
    }
}
