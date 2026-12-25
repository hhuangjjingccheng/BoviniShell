package com.jgl.bovinishell.sync.git;

import com.google.inject.Singleton;
import com.jgl.bovinishell.config.AppConfig;
import com.jgl.bovinishell.config.AppConstants;
import com.jgl.bovinishell.config.CloudSyncConfig;
import com.jgl.bovinishell.config.I18nKeys;
import com.jgl.bovinishell.core.AppContext;
import com.jgl.bovinishell.core.AppExecutors;
import com.jgl.bovinishell.exception.ErrorCode;
import com.jgl.bovinishell.exception.ServerException;
import com.jgl.bovinishell.repository.ConfigRepository;
import com.jgl.bovinishell.sync.model.CloudSyncProviderType;
import com.jgl.bovinishell.utils.I18nUtils;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.io.BufferedReader;
import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Base64;
import java.util.Comparator;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.TimeUnit;
import java.util.function.Consumer;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.Stream;
import java.lang.ref.WeakReference;

/**
 * 本机 Git 环境检测与原生 CLI 指令编排服务。
 * <p>
 * 参考 IntelliJ IDEA 的版本控制架构（Version Control -> Git）：
 * 1. 自动扫描操作系统环境变量 PATH 与常见候选安装路径，精准探测本地已安装的 Git 可执行程序；
 * 2. 提供类似 IDEA「Test」测试按钮的高性能版本校验与诊断能力；
 * 3. 自动解析本地全局 Git 配置（{@code user.name} 与 {@code user.email}）；
 * 4. 支持在零依赖、轻量级前提下，驱动本地原生 Git 命令行执行 init、pull --rebase、add、commit 及 push。
 */
@Singleton
public class GitEnvironmentService {
    private static final Logger log = LoggerFactory.getLogger(GitEnvironmentService.class);
    private static final Pattern GIT_VERSION_PATTERN = Pattern.compile("git version\\s+([\\w.-]+)");
    private static final String HTTPS_SCHEME = "https://";
    private static final String HTTP_SCHEME = "http" + "://";

    private static final boolean IS_WINDOWS = System.getProperty("os.name", "").toLowerCase(Locale.ROOT).contains("win");
    private static final boolean IS_MAC = System.getProperty("os.name", "").toLowerCase(Locale.ROOT).contains("mac");

    /**
     * Git 环境检测与健康状态快照记录。
     *
     * @param available      本地 Git 是否可用
     * @param version        解析出的 Git 版本字符串（如 2.54.0）
     * @param fullVersion    完整版本输出（如 git version 2.54.0 (Apple Git-157)）
     * @param executablePath Git 可执行文件绝对路径
     * @param userName       全局配置提交者姓名
     * @param userEmail      全局配置提交者邮箱
     * @param errorMessage   错误或不可用提示
     */
    public record GitTestResult(
            boolean available,
            String version,
            String fullVersion,
            String executablePath,
            String userName,
            String userEmail,
            String errorMessage
    ) {
        public String getFormattedSummary() {
            if (!available) {
                return errorMessage != null && !errorMessage.isBlank()
                        ? errorMessage : I18nUtils.getString(I18nKeys.CLOUD_SYNC_GIT_STATUS_NOT_FOUND);
            }
            return I18nUtils.getMessage(I18nKeys.CLOUD_SYNC_GIT_STATUS_DETECTED,
                    version != null && !version.isBlank() ? version : "ready", executablePath);
        }

        public String getAuthorIdentity() {
            String name = userName != null ? userName.trim() : "";
            String email = userEmail != null ? userEmail.trim() : "";
            if (name.isEmpty()) return email;
            return email.isEmpty() ? name : name + " <" + email + ">";
        }
    }

    /**
     * Git 子进程执行结果封装。
     */
    public record GitExecResult(int exitCode, String stdout, String stderr) {
        public boolean isSuccess() {
            return exitCode == 0;
        }

        public String getMergedOutput() {
            String out = stdout != null ? stdout.trim() : "";
            String err = stderr != null ? stderr.trim() : "";
            if (out.isEmpty()) return err;
            if (err.isEmpty()) return out;
            return out + "\n" + err;
        }
    }

    /**
     * Git 工作区或提交中的文件变更状态枚举（对标 IntelliJ IDEA VCS 文件状态色彩规范）。
     */
    public enum GitChangeStatus {
        MODIFIED("M"),
        ADDED("A"),
        DELETED("D"),
        RENAMED("R"),
        UNTRACKED("?");

        private final String code;

        GitChangeStatus(String code) {
            this.code = code;
        }

        public String getCode() {
            return code;
        }

        public String getDisplayName() {
            return name();
        }
    }

    /**
     * 单个文件的 Git 变更记录（含行数增删统计）。
     */
    public record GitFileChange(
            String path,
            GitChangeStatus status,
            int addedLines,
            int deletedLines
    ) {
        public String relativePath() {
            return path != null ? path : "";
        }

        public String getFileName() {
            if (path == null) return "";
            int idx = Math.max(path.lastIndexOf('/'), path.lastIndexOf('\\'));
            return idx >= 0 ? path.substring(idx + 1) : path;
        }
    }

    /**
     * Git 提交历史记录模型（对应 IDEA Git Log 表的一行）。
     */
    public record GitCommitRecord(
            String hash,
            String shortHash,
            List<String> parentHashes,
            String authorName,
            String authorEmail,
            String dateIso,
            String formattedDate,
            String subject,
            String body,
            List<String> refs
    ) {
    }

    /**
     * Git 仓库分支与标签拓扑快照（对应 IDEA Git Log 左侧分支树）。
     */
    public record GitBranchInfo(
            String currentBranch,
            List<String> localBranches,
            List<String> remoteBranches,
            List<String> tags
    ) {
    }

    /**
     * Git 命令行执行审计日志条目（对应 IDEA Git Console 标签页）。
     */
    public record GitCommandLogEntry(
            long timestampMs,
            String commandLine,
            int exitCode,
            String output,
            long durationMs
    ) {
    }

    private static final int MAX_COMMAND_LOGS = 200;
    private static final int MAX_COMMAND_LOG_OUTPUT_CHARS = 16 * 1024;
    private static final int MAX_GIT_EXEC_OUTPUT_CHARS = 8 * 1024 * 1024;
    private static final long MAX_WORKING_TREE_READ_BYTES = 8L * 1024 * 1024;
    private static final List<GitCommandLogEntry> COMMAND_LOGS = new CopyOnWriteArrayList<>();
    private static final List<WeakCommandLogListener> WEAK_COMMAND_LOG_LISTENERS = new CopyOnWriteArrayList<>();

    private record WeakCommandLogListener(WeakReference<Object> ownerRef, Runnable delegate) {
        boolean isDead() {
            return ownerRef.get() == null;
        }
    }

    private static String truncateForCommandLog(String output) {
        if (output == null || output.length() <= MAX_COMMAND_LOG_OUTPUT_CHARS) {
            return output;
        }
        return output.substring(0, MAX_COMMAND_LOG_OUTPUT_CHARS) + "\n... [truncated for log buffer]";
    }

    public static List<GitCommandLogEntry> getCommandLogs() {
        return List.copyOf(COMMAND_LOGS);
    }

    public static void clearCommandLogs() {
        COMMAND_LOGS.clear();
        notifyCommandLogListeners();
    }

    public static void recordExplicitCommandLog(List<String> args, int exitCode, String output, long durationMs) {
        if (args == null || args.isEmpty()) {
            return;
        }
        appendCommandLogEntry(args, exitCode, output, durationMs);
    }

    public static void addWeakCommandLogListener(Object owner, Runnable listener) {
        if (owner != null && listener != null) {
            WEAK_COMMAND_LOG_LISTENERS.removeIf(WeakCommandLogListener::isDead);
            WEAK_COMMAND_LOG_LISTENERS.add(new WeakCommandLogListener(new WeakReference<>(owner), listener));
        }
    }

    private static void recordCommandLog(List<String> args, int exitCode, String output, long durationMs) {
        if (args == null || args.isEmpty() || isNoisyReadCommand(args)) {
            return;
        }
        appendCommandLogEntry(args, exitCode, output, durationMs);
    }

    private static void appendCommandLogEntry(List<String> args, int exitCode, String output, long durationMs) {
        String cmdStr = "git " + String.join(" ", args);
        COMMAND_LOGS.add(new GitCommandLogEntry(System.currentTimeMillis(), cmdStr, exitCode, truncateForCommandLog(output), durationMs));
        while (COMMAND_LOGS.size() > MAX_COMMAND_LOGS) {
            COMMAND_LOGS.removeFirst();
        }
        notifyCommandLogListeners();
    }

    private static boolean isNoisyReadCommand(List<String> args) {
        if (args == null || args.isEmpty()) {
            return false;
        }
        String first = args.getFirst();
        // 避免高频后台只读查询刷屏 Console，仅记录用户可感知的仓库操作与探活命令
        return "rev-parse".equals(first)
                || "show-ref".equals(first)
                || "symbolic-ref".equals(first)
                || "for-each-ref".equals(first)
                || ("config".equals(first) && args.contains("--get"))
                || "--version".equals(first);
    }

    private static void notifyCommandLogListeners() {
        boolean hasDead = false;
        for (WeakCommandLogListener wl : WEAK_COMMAND_LOG_LISTENERS) {
            if (wl.isDead()) {
                hasDead = true;
                continue;
            }
            try {
                wl.delegate().run();
            } catch (Exception e) {
                log.trace("弱引用命令日志监听器执行异常: {}", e.getMessage());
            }
        }
        if (hasDead) {
            WEAK_COMMAND_LOG_LISTENERS.removeIf(WeakCommandLogListener::isDead);
        }
    }

    /**
     * 判断指定路径是否为来自其他操作系统的标准默认 Git 安装路径（例如 Windows 端误读了 macOS/Linux 默认配置 {@code /usr/bin/git}）。
     * <p>
     * 仅匹配跨平台已知标准默认路径，不会放行人为输入的非法伪路径（如 {@code /path/does/not/exist/git-fake-binary}），
     * 既能在跨平台配置迁移或首次安装时自动自愈，又保留显式错误路径的严格诊断能力。
     */
    public static boolean isCrossPlatformDefaultGitPath(String rawPath) {
        if (rawPath == null || rawPath.isBlank()) {
            return false;
        }
        String normalized = rawPath.trim().replace('\\', '/');
        if (IS_WINDOWS) {
            return "/usr/bin/git".equals(normalized)
                    || "/usr/local/bin/git".equals(normalized)
                    || "/opt/homebrew/bin/git".equals(normalized)
                    || "/opt/local/bin/git".equals(normalized)
                    || "/snap/bin/git".equals(normalized)
                    || "/Library/Developer/CommandLineTools/usr/bin/git".equals(normalized)
                    || "/Applications/Xcode.app/Contents/Developer/usr/bin/git".equals(normalized);
        }
        String lower = normalized.toLowerCase(Locale.ROOT);
        return lower.endsWith("/git.exe")
                && (lower.startsWith("c:/program files/git/")
                || lower.startsWith("c:/program files (x86)/git/")
                || lower.contains("/programs/git/")
                || lower.contains("/chocolatey/bin/"));
    }

    /**
     * 自动探测或校验本地 Git 可执行文件路径。
     *
     * @param customPath 用户自定义路径（可为空）
     * @return 确定的 Git 可执行文件绝对路径；若未探测到则返回空字符串
     */
    public String detectGitExecutable(String customPath) {
        if (customPath != null && !customPath.isBlank()) {
            String trimmed = customPath.trim();
            File customFile = new File(trimmed);
            if (customFile.exists() && customFile.canExecute()) {
                return customFile.getAbsolutePath();
            }
            if (!isCrossPlatformDefaultGitPath(trimmed)) {
                return ""; // 若用户显式指定了路径但不可执行，则不静默回退到系统路径，方便提示诊断
            }
            log.info("检测到跨平台默认 Git 路径 [{}] 在当前系统不存在，自动回退探测本机 Git 环境", trimmed);
        }

        // 1. 尝试从 PATH 中通过 which / where 命令解析
        String pathFromEnv = probeGitFromPathCommand();
        if (pathFromEnv != null && !pathFromEnv.isBlank()) {
            return pathFromEnv;
        }

        // 2. 依次扫描跨平台常见安装路径
        List<String> candidates = getPlatformCandidatePaths();
        for (String candidate : candidates) {
            File f = new File(candidate);
            if (f.exists() && f.canExecute()) {
                return f.getAbsolutePath();
            }
        }
        return "";
    }

    /**
     * 对指定的或自动探测的 Git 环境执行全面探活（对应 IDEA 的「Test」按钮）。
     *
     * @param customPath 用户配置的路径（可为空，为空时自动探测）
     * @return GitTestResult 环境检测实体
     */
    public GitTestResult testGit(String customPath) {
        String execPath = detectGitExecutable(customPath);
        if (execPath.isEmpty()) {
            return new GitTestResult(false, "", "", "", "", "",
                    I18nUtils.getString(I18nKeys.CLOUD_SYNC_GIT_STATUS_NOT_FOUND));
        }

        GitExecResult verRes = execGit(execPath, null, List.of("--version"), 4);
        if (!verRes.isSuccess()) {
            return new GitTestResult(false, "", "", execPath, "", "",
                    "Git 进程启动失败 (Exit code " + verRes.exitCode() + "): " + verRes.getMergedOutput());
        }

        String rawVer = verRes.stdout().trim();
        Matcher m = GIT_VERSION_PATTERN.matcher(rawVer);
        String parsedVer = m.find() ? m.group(1) : rawVer;

        // 异步/顺序提取本地 Git 全局配置 user.name 与 user.email
        GitExecResult nameRes = execGit(execPath, null, List.of("config", "--get", "user.name"), 5);
        GitExecResult emailRes = execGit(execPath, null, List.of("config", "--get", "user.email"), 5);

        String userName = nameRes.isSuccess() ? nameRes.stdout().trim() : "";
        String userEmail = emailRes.isSuccess() ? emailRes.stdout().trim() : "";

        return new GitTestResult(true, parsedVer, rawVer, execPath, userName, userEmail, null);
    }

    /**
     * 异步对指定 Git 进行健康检测。
     */
    public CompletableFuture<GitTestResult> testGitAsync(String customPath) {
        return CompletableFuture.supplyAsync(() -> testGit(customPath), AppExecutors.virtualExecutor());
    }

    /**
     * 执行底层 Git 命令行子进程。
     * <p>
     * 针对云端自动化与后台交互场景，注入 {@code GIT_TERMINAL_PROMPT=0} 防止进程在控制台请求凭据时永久挂起。
     *
     * @param gitPath        Git 可执行路径
     * @param workingDir     工作区目录（可为空）
     * @param args           参数列表
     * @param timeoutSeconds 超时秒数
     * @return GitExecResult 执行结果
     */
    public GitExecResult execGit(String gitPath, File workingDir, List<String> args, int timeoutSeconds) {
        return execGit(gitPath, workingDir, args, timeoutSeconds, null);
    }

    public GitExecResult execGit(String gitPath, File workingDir, List<String> args, int timeoutSeconds, Consumer<Process> processConsumer) {
        if (gitPath == null || gitPath.isBlank()) {
            return new GitExecResult(-1, "", "Git executable path is empty");
        }

        List<String> command = new ArrayList<>();
        command.add(gitPath.trim());
        boolean isSubcommand = args != null && !args.isEmpty() && !args.getFirst().startsWith("-");
        if (isSubcommand) {
            // 全平台（macOS / Linux / Windows）强制 Git 禁用八进制中文/Unicode 路径转义并输出 UTF-8 日志，
            // 避免中文文件名（如 runbooks/linux-服务器基准健康巡检.md）被转义为 \346\234\215... 导致 git add/commit 失败
            command.add("-c");
            command.add("core.quotepath=false");
            command.add("-c");
            command.add("i18n.logOutputEncoding=utf-8");
        }
        if (isSubcommand && AppConstants.isUnitTestEnvironment()) {
            // 单元测试沙箱隔离：禁用 Windows Git Credential Manager、fsmonitor 守护进程与后台 auto-gc，
            // 防止派生子进程或守护进程残留持有临时测试仓库目录句柄（导致 Windows 下 @TempDir 删除失败）
            command.add("-c");
            command.add("credential.helper=");
            command.add("-c");
            command.add("core.fsmonitor=false");
            command.add("-c");
            command.add("gc.auto=0");
        }
        injectHttpsTokenHeaderIfApplicable(args, command);
        if (args != null) {
            command.addAll(args);
        }

        ProcessBuilder pb = new ProcessBuilder(command);
        if (workingDir != null && workingDir.isDirectory()) {
            pb.directory(workingDir);
        }
        // 关键环境变量：禁止终端与 Windows Git Credential Manager 交互式弹窗，避免无头/后台环境卡死
        pb.environment().put("GIT_TERMINAL_PROMPT", "0");
        pb.environment().put("GCM_INTERACTIVE", "never");
        pb.environment().put("GIT_CREDENTIAL_MANAGER_INTERACTIVE", "never");
        pb.environment().put("LC_ALL", "en_US.UTF-8");

        long startNs = System.nanoTime();
        Process process = null;
        try {
            process = pb.start();
            if (processConsumer != null) {
                try {
                    processConsumer.accept(process);
                } catch (Exception ex) {
                    log.debug("Process consumer exception: {}", ex.getMessage());
                }
            }
            StringBuilder stdoutBuf = new StringBuilder();
            StringBuilder stderrBuf = new StringBuilder();

            Thread outThread = startBoundedStreamReader(process.getInputStream(), stdoutBuf, "stdout");
            Thread errThread = startBoundedStreamReader(process.getErrorStream(), stderrBuf, "stderr");

            int effectiveTimeout = timeoutSeconds > 0 ? timeoutSeconds : AppConstants.CLOUD_SYNC_GIT_TIMEOUT_SECONDS;
            boolean finished = process.waitFor(effectiveTimeout, TimeUnit.SECONDS);
            if (!finished) {
                terminateProcessTree(process);
                outThread.join(500);
                errThread.join(500);
                long elapsedMs = (System.nanoTime() - startNs) / 1_000_000L;
                recordCommandLog(args, -1, "Timed out after " + effectiveTimeout + "s", elapsedMs);
                return new GitExecResult(-1, stdoutBuf.toString(), "Git execution timed out after " + effectiveTimeout + "s");
            }

            outThread.join(1000);
            errThread.join(1000);

            GitExecResult res = new GitExecResult(process.exitValue(), stdoutBuf.toString().trim(), stderrBuf.toString().trim());
            long elapsedMs = (System.nanoTime() - startNs) / 1_000_000L;
            recordCommandLog(args, res.exitCode(), res.getMergedOutput(), elapsedMs);
            return res;
        } catch (Exception e) {
            if (process != null && process.isAlive()) {
                terminateProcessTree(process);
            }
            log.error("Failed to execute git command {}: {}", command, e.getMessage());
            return new GitExecResult(-1, "", e.getMessage());
        }
    }

    private static void terminateProcessTree(Process process) {
        if (process == null) {
            return;
        }
        try {
            List<ProcessHandle> descendants = process.descendants().toList();
            for (ProcessHandle child : descendants) {
                try {
                    child.destroyForcibly();
                } catch (Throwable ignored) {
                }
            }
            process.destroyForcibly();
            process.waitFor(2, TimeUnit.SECONDS);
            for (ProcessHandle child : descendants) {
                try {
                    child.onExit().get(1, TimeUnit.SECONDS);
                } catch (Throwable ignored) {
                }
            }
        } catch (Throwable ignored) {
            try {
                process.destroyForcibly();
            } catch (Throwable ignoreAgain) {
            }
        }
    }

    private static Thread startBoundedStreamReader(InputStream stream, StringBuilder target, String streamName) {
        return Thread.ofVirtual().start(() -> {
            try (BufferedReader reader = new BufferedReader(new InputStreamReader(stream, StandardCharsets.UTF_8))) {
                String line;
                boolean truncated = false;
                while ((line = reader.readLine()) != null) {
                    if (!truncated) {
                        if (target.length() + line.length() + 1 <= MAX_GIT_EXEC_OUTPUT_CHARS) {
                            target.append(line).append('\n');
                        } else {
                            target.append("... [git ").append(streamName).append(" truncated: exceeded 8 MB safety limit]\n");
                            truncated = true;
                        }
                    }
                }
            } catch (Exception e) {
                log.debug("读取 Git 进程 {} 流结束或异常: {}", streamName, e.getMessage());
            }
        });
    }

    private static boolean isHttpOrHttpsUrl(String url) {
        return url != null && (url.startsWith(HTTPS_SCHEME) || url.startsWith(HTTP_SCHEME));
    }

    /**
     * 若当前执行的 Git 命令为远程网络通信指令（fetch / pull / push / ls-remote），且云同步配置中提供了针对 HTTPS 私有仓库的
     * Personal Access Token，则在内存中通过 {@code -c http.extraHeader} 透明注入 HTTP Basic 鉴权头，
     * 既确保私有仓库 fetch/pull/push 零配置免密畅通，又杜绝将明文 Token 写入 {@code .git/config} 或审计日志。
     */
    private static void injectHttpsTokenHeaderIfApplicable(List<String> args, List<String> commandOut) {
        if (args == null || args.isEmpty()) {
            return;
        }
        String subCmd = args.getFirst();
        boolean isRemoteNetCmd = "fetch".equals(subCmd) || "pull".equals(subCmd)
                || "push".equals(subCmd) || "ls-remote".equals(subCmd);
        if (!isRemoteNetCmd) {
            return;
        }
        try {
            ConfigRepository repo = AppContext.getService(ConfigRepository.class);
            AppConfig appCfg = repo != null ? repo.loadConfig() : null;
            CloudSyncConfig syncCfg = appCfg != null ? appCfg.getCloudSync() : null;
            if (syncCfg == null) {
                return;
            }
            String token = syncCfg.getAccessTokenPlain();
            if (token == null || token.isBlank()) {
                return;
            }
            String remoteUrl = syncCfg.getEffectiveGitRemoteUrl();
            for (String arg : args) {
                if (isHttpOrHttpsUrl(arg)) {
                    remoteUrl = arg;
                    break;
                }
            }
            if (!isHttpOrHttpsUrl(remoteUrl)) {
                return;
            }
            int protoIdx = remoteUrl.indexOf("://");
            int slashIdx = remoteUrl.indexOf('/', protoIdx + 3);
            String authority = slashIdx > 0 ? remoteUrl.substring(protoIdx + 3, slashIdx) : remoteUrl.substring(protoIdx + 3);
            if (authority.contains("@")) {
                return; // URL 已内联包含认证凭据
            }
            String lowerAuthority = authority.toLowerCase(Locale.ROOT);
            boolean isGitee = lowerAuthority.contains("gitee.com");
            boolean isGitLab = lowerAuthority.contains("gitlab")
                    || syncCfg.getProviderTypeEnum() == CloudSyncProviderType.GITLAB_REPO;
            String user = isGitee
                    ? (!syncCfg.getRepoOwner().isBlank() ? syncCfg.getRepoOwner().trim() : "oauth2")
                    : (isGitLab ? "oauth2" : "x-access-token");
            String basicToken = Base64.getEncoder().encodeToString((user + ":" + token.trim()).getBytes(StandardCharsets.UTF_8));
            commandOut.add("-c");
            commandOut.add("http.extraHeader=Authorization: Basic " + basicToken);
        } catch (Throwable ignored) {
        }
    }

    /**
     * 在 Git Console 控制台显式执行 Git 命令，并确保无遗漏完整记入控制台输出历史。
     */
    public GitExecResult execConsoleGit(String gitPath, File repoDir, List<String> args, int timeoutSeconds) {
        if (args != null && args.size() == 2
                && ("checkout".equalsIgnoreCase(args.getFirst()) || "switch".equalsIgnoreCase(args.getFirst()))
                && !args.get(1).startsWith("-")) {
            return checkoutBranch(gitPath, repoDir, args.get(1), false);
        }
        long startNs = System.nanoTime();
        GitExecResult res = execGit(gitPath, repoDir, args, timeoutSeconds);
        long elapsedMs = (System.nanoTime() - startNs) / 1_000_000L;
        if (isNoisyReadCommand(args)) {
            recordExplicitCommandLog(args, res.exitCode(), res.getMergedOutput(), elapsedMs);
        }
        return res;
    }

    // ==================== 高级 Git 仓库操作工作流 ====================

    /**
     * 校验远程仓库连通性（利用 {@code git ls-remote} 轻量探活，不下载实际大文件）。
     *
     * @param gitPath   Git 可执行路径
     * @param remoteUrl 远程仓库地址（支持 SSH 与 HTTPS）
     */
    public void testRemoteConnection(String gitPath, String remoteUrl) {
        if (remoteUrl == null || remoteUrl.isBlank()) {
            return;
        }
        GitExecResult res = execGit(gitPath, null, List.of("ls-remote", "--heads", remoteUrl.trim()), 10);
        if (!res.isSuccess()) {
            throw new ServerException(ErrorCode.SERVER_CLOUD_SYNC_ERROR,
                    I18nUtils.getMessage(I18nKeys.CLOUD_SYNC_ERR_GIT_REMOTE_FAILED, res.getMergedOutput()));
        }
    }

    /**
     * 通过原生 {@code git ls-remote --symref <remoteUrl> HEAD} 探测远程仓库连通性与默认分支名称。
     * 无需 Personal Access Token，天然复用本机 SSH 密钥与 Git 凭据助手；若远端尚无 HEAD symref，
     * 则回退读取 {@code --heads} 中的首个分支或默认分支名 {@code main}。
     */
    public String detectRemoteDefaultBranch(String gitPath, String remoteUrl) {
        if (remoteUrl == null || remoteUrl.isBlank()) {
            throw new ServerException(ErrorCode.SERVER_CLOUD_SYNC_ERROR, "请先填写仓库远端地址");
        }
        String cleanUrl = remoteUrl.trim();
        GitExecResult symRes = execGit(gitPath, null, List.of("ls-remote", "--symref", cleanUrl, "HEAD"), 12);
        if (!symRes.isSuccess()) {
            throw new ServerException(ErrorCode.SERVER_CLOUD_SYNC_ERROR,
                    I18nUtils.getMessage(I18nKeys.CLOUD_SYNC_ERR_GIT_REMOTE_FAILED, symRes.getMergedOutput()));
        }
        String out = symRes.stdout();
        if (out != null && !out.isBlank()) {
            for (String line : out.split("\r?\n")) {
                String trimmed = line.trim();
                if (trimmed.startsWith("ref: refs/heads/") && trimmed.endsWith("HEAD")) {
                    int tabIdx = trimmed.indexOf('\t');
                    int spIdx = tabIdx > 0 ? tabIdx : trimmed.lastIndexOf(' ');
                    if (spIdx > "ref: refs/heads/".length()) {
                        String branch = trimmed.substring("ref: refs/heads/".length(), spIdx).trim();
                        if (!branch.isBlank()) {
                            return branch;
                        }
                    }
                }
            }
        }
        GitExecResult headsRes = execGit(gitPath, null, List.of("ls-remote", "--heads", cleanUrl), 12);
        if (headsRes.isSuccess() && headsRes.stdout() != null && !headsRes.stdout().isBlank()) {
            for (String line : headsRes.stdout().split("\r?\n")) {
                int idx = line.indexOf("refs/heads/");
                if (idx >= 0) {
                    String b = line.substring(idx + "refs/heads/".length()).trim();
                    if (!b.isBlank()) {
                        return b;
                    }
                }
            }
        }
        return AppConstants.DEFAULT_CLOUD_SYNC_BRANCH;
    }

    /**
     * 确保本地 Git 检出目录已正确初始化并绑定 Remote Origin。
     *
     * @param gitPath   Git 可执行文件路径
     * @param repoDir   本地仓库目录
     * @param remoteUrl 远程仓库 URL（可为空）
     * @param branch    主分支名称（如 main）
     */
    public void ensureRepository(String gitPath, File repoDir, String remoteUrl, String branch) {
        if (!repoDir.exists() && !repoDir.mkdirs()) {
            log.warn("无法创建本地 Git 仓库目录: {}", repoDir.getAbsolutePath());
        }
        // 1. 自动检测并迁移旧版本中遗留在子目录的 git-vault（将 git-vault/.git 移至应用根目录，并清除多余的冗余文件）
        migrateAndCleanObsoleteGitVault(repoDir);
        // 2. 确保工作区根目录具备完善的 .gitignore 规则，绝对排除本机主密钥、活跃会话、日志与临时文件
        ensureGitIgnore(repoDir);

        File gitDir = new File(repoDir, ".git");
        String effectiveBranch = (branch != null && !branch.isBlank()) ? branch.trim() : "main";

        if (!gitDir.isDirectory()) {
            GitExecResult initRes = execGit(gitPath, repoDir, List.of("init", "-b", effectiveBranch), 5);
            if (!initRes.isSuccess()) {
                execGit(gitPath, repoDir, List.of("init"), 5);
                execGit(gitPath, repoDir, List.of("checkout", "-B", effectiveBranch), 5);
            }
        } else if (!hasAnyCommits(gitPath, repoDir)) {
            // 若仓库已初始化但仍处于无任何提交的 unborn 状态，确保 HEAD 符号引用对齐到当前配置的分支名（如 main）
            GitExecResult symRes = execGit(gitPath, repoDir, List.of("symbolic-ref", "HEAD", "refs/heads/" + effectiveBranch), 3);
            if (!symRes.isSuccess()) {
                execGit(gitPath, repoDir, List.of("checkout", "-B", effectiveBranch), 5);
            }
        }

        sanitizeTrackedSensitiveFiles(gitPath, repoDir);

        if (remoteUrl != null && !remoteUrl.isBlank()) {
            String cleanRemote = remoteUrl.trim();
            GitExecResult remotes = execGit(gitPath, repoDir, List.of("remote"), 3);
            if (remotes.stdout().contains("origin")) {
                execGit(gitPath, repoDir, List.of("remote", "set-url", "origin", cleanRemote), 3);
            } else {
                execGit(gitPath, repoDir, List.of("remote", "add", "origin", cleanRemote), 3);
            }
        }
    }

    /**
     * 自动检测并迁移旧版本中遗留在子目录的 git-vault。
     * 若 git-vault/.git 存在而根目录 .git 尚不存在，将 .git 向上移动至应用根目录；
     * 随后安全递归清理 git-vault 子目录，彻底消灭双份 JSON 文件的冗余。
     */
    public void migrateAndCleanObsoleteGitVault(File repoDir) {
        if (repoDir == null || !repoDir.isDirectory()) {
            return;
        }
        File obsoleteVault = new File(repoDir, "git-vault");
        if (!obsoleteVault.isDirectory()) {
            return;
        }
        File obsoleteGit = new File(obsoleteVault, ".git");
        File targetGit = new File(repoDir, ".git");
        if (obsoleteGit.isDirectory() && !targetGit.exists()) {
            try {
                Files.move(obsoleteGit.toPath(), targetGit.toPath(), StandardCopyOption.ATOMIC_MOVE);
                log.info("成功将旧版 git-vault/.git 迁移至应用根目录: {}", targetGit.getAbsolutePath());
            } catch (Exception ex) {
                try {
                    Files.move(obsoleteGit.toPath(), targetGit.toPath(), StandardCopyOption.REPLACE_EXISTING);
                    log.info("成功将旧版 git-vault/.git 替换迁移至应用根目录: {}", targetGit.getAbsolutePath());
                } catch (Exception e2) {
                    log.warn("迁移旧版 git-vault/.git 至应用根目录异常: {}", e2.getMessage());
                }
            }
        }
        deleteRecursivelySilently(obsoleteVault);
    }

    /**
     * 当云端同步未启用或未配置时，若发现本地数据目录中存在之前因启动误初始化的空仓库（无任何提交记录且未配置任何远程仓库），
     * 安全清理该 .git 目录与自动生成的 .gitignore 模板，保持数据目录纯净无污染。
     *
     * @param gitPath Git 执行路径（可为空）
     * @param repoDir 本地仓库目录
     * @param syncCfg 云端同步配置
     */
    public void cleanupUnconfiguredEmptyRepo(String gitPath, File repoDir, CloudSyncConfig syncCfg) {
        if (repoDir == null || !repoDir.isDirectory()) {
            return;
        }
        if (syncCfg != null && syncCfg.isConfigured()) {
            return;
        }
        // 清理可能遗留的旧版空子目录 git-vault
        File obsoleteVault = new File(repoDir, "git-vault");
        if (obsoleteVault.isDirectory()) {
            deleteRecursivelySilently(obsoleteVault);
        }

        File gitDir = new File(repoDir, ".git");
        if (!gitDir.isDirectory()) {
            return;
        }
        try {
            // 安全防线 1：若存在可执行 git，检查是否有任何提交记录
            if (gitPath != null && !gitPath.isBlank()) {
                if (hasAnyCommits(gitPath, repoDir)) {
                    return; // 存在提交历史，绝不清理
                }
                // 安全防线 2：检查是否已配置 remote URL
                GitExecResult remoteRes = execGit(gitPath, repoDir, List.of("remote"), 3);
                if (remoteRes.isSuccess() && !remoteRes.stdout().trim().isBlank()) {
                    return; // 存在远程仓库配置，绝不清理
                }
            } else {
                File headsDir = new File(gitDir, "refs/heads");
                if (headsDir.isDirectory()) {
                    String[] heads = headsDir.list();
                    if (heads != null && heads.length > 0) {
                        return; // 存在本地分支引用，绝不清理
                    }
                }
            }
            // 确认为未配置且无提交的空白误创仓库，递归删除 .git
            deleteRecursivelySilently(gitDir);
            log.info("未配置云端同步，已安全清理启动时误初始化的空 .git 目录: {}", gitDir.getAbsolutePath());

            // 对应清理标准 .gitignore（仅当它包含标准规则时清理，不误删用户自定义的 .gitignore）
            File gitignoreFile = new File(repoDir, ".gitignore");
            if (gitignoreFile.isFile()) {
                String content = Files.readString(gitignoreFile.toPath(), StandardCharsets.UTF_8);
                if (content.contains(".master.key") && content.contains("active_sessions.json")) {
                    Files.deleteIfExists(gitignoreFile.toPath());
                    log.info("已安全清理自动生成的 .gitignore 模板: {}", gitignoreFile.getAbsolutePath());
                }
            }
        } catch (Exception e) {
            log.debug("清理未配置的空 .git 目录异常: {}", e.getMessage());
        }
    }

    /**
     * 确保工作区根目录具备完善的 .gitignore 规则，
     * 绝对排除本机独立主密钥 (.master.key)、解密落盘私钥目录 (synced-keys/、*.pem、*.key)、
     * 本机应用配置与同步游标 (app_config.json)、活跃终端会话 (active_sessions.json)、
     * 通知历史、备份 ZIP、壁纸/主题缓存、日志与临时文件。
     */
    public void ensureGitIgnore(File repoDir) {
        if (repoDir == null || !repoDir.isDirectory()) {
            return;
        }
        File gitignoreFile = new File(repoDir, ".gitignore");
        if (!isBoviniShellDataDir(repoDir) && !gitignoreFile.exists()) {
            return;
        }
        List<String> requiredRules = List.of(
                ".master.key",
                "synced-keys/",
                "*.pem",
                "*.key",
                "app_config.json",
                "active_sessions.json",
                "notifications.json",
                "sync-backups/",
                "logs/",
                "updates/",
                "recordings/",
                "scrollback-cache/",
                "rag/",
                "*.mmap",
                "wallpapers/",
                "themes/",
                "*.tmp",
                ".*.tmp",
                "*.backup.*",
                ".DS_Store",
                "Thumbs.db",
                "git-vault/"
        );
        try {
            if (!gitignoreFile.exists()) {
                StringBuilder sb = new StringBuilder("# BoviniShell Machine-Specific Sensitive & Runtime Files\n");
                for (String rule : requiredRules) {
                    sb.append(rule).append('\n');
                }
                Files.writeString(gitignoreFile.toPath(), sb.toString(), StandardCharsets.UTF_8);
            } else {
                String existing = Files.readString(gitignoreFile.toPath(), StandardCharsets.UTF_8);
                Set<String> existingLines = new HashSet<>();
                for (String line : existing.split("\r?\n")) {
                    existingLines.add(line.trim());
                }
                StringBuilder toAppend = new StringBuilder();
                for (String rule : requiredRules) {
                    if (!existingLines.contains(rule)) {
                        toAppend.append(rule).append('\n');
                    }
                }
                if (!toAppend.isEmpty()) {
                    String prefix = existing.isBlank() ? "" : (existing.stripTrailing() + "\n");
                    Files.writeString(gitignoreFile.toPath(), prefix + toAppend, StandardCharsets.UTF_8);
                }
            }
        } catch (Exception e) {
            log.debug("创建或更新 .gitignore 文件异常: {}", e.getMessage());
        }
    }

    /**
     * 判断指定目录是否为 BoviniShell 的应用数据根目录或包含其核心配置文件。
     */
    public static boolean isBoviniShellDataDir(File repoDir) {
        if (repoDir == null) return false;
        String path = repoDir.getAbsolutePath().replace('\\', '/');
        String appData = AppConstants.APP_DATA_DIR.replace('\\', '/');
        if (path.equalsIgnoreCase(appData) || path.endsWith("/BoviniShell") || path.endsWith("/.bovinishell")) {
            return true;
        }
        return new File(repoDir, ".master.key").exists()
                || new File(repoDir, "app_config.json").exists()
                || new File(repoDir, "active_sessions.json").exists()
                || new File(repoDir, "sync-backups").isDirectory();
    }

    /**
     * 安全防御：若 .master.key 意外进入了暂存区或版本控制，自动执行 git rm --cached 移出跟踪（保留本地磁盘文件）。
     */
    public void sanitizeTrackedSensitiveFiles(String gitPath, File repoDir) {
        if (gitPath == null || gitPath.isBlank() || repoDir == null || !new File(repoDir, ".git").isDirectory()) {
            return;
        }
        try {
            GitExecResult res = execGit(gitPath, repoDir, List.of("ls-files", ".master.key"), 3);
            if (res.isSuccess() && res.stdout().contains(".master.key")) {
                execGit(gitPath, repoDir, List.of("rm", "--cached", "-f", ".master.key"), 3);
                log.info("已自动将 .master.key 从 Git 跟踪列表中移出（保留本地文件）");
            }
        } catch (Exception ignored) {
        }
    }

    private static void deleteRecursivelySilently(File file) {
        if (file == null || !file.exists()) {
            return;
        }
        try (Stream<Path> walk = Files.walk(file.toPath())) {
            walk.sorted(Comparator.reverseOrder()).forEach(path -> {
                try {
                    Files.deleteIfExists(path);
                } catch (Exception ignored) {
                }
            });
        } catch (Exception ignored) {
        }
    }

    /**
     * 从远程拉取并变基合并。
     * 自动附加 --autostash 参数以应对工作区存在未提交/未暂存修改的场景，并在变基后自动恢复，
     * 彻底解决 IDEA Update Project 时报 cannot pull with rebase: You have unstaged changes 的问题。
     */
    public GitExecResult pullRebase(String gitPath, File repoDir, String branch) {
        return pullRebase(gitPath, repoDir, branch, null);
    }

    public GitExecResult pullRebase(String gitPath, File repoDir, String branch, Consumer<Process> processConsumer) {
        String effectiveBranch = (branch != null && !branch.isBlank()) ? branch.trim() : "main";

        // 1. 若本地仓库刚初始化尚无任何本地提交（unborn HEAD），且工作区已有未跟踪配置文件：
        //    直接 git pull --rebase 会因「The following untracked working tree files would be overwritten by merge」失败。
        //    改用无损策略：先 git fetch，再通过 update-ref + reset --mixed 将 HEAD 对齐到 origin/<branch>，
        //    完整保留磁盘上所有本地配置文件，零数据丢失且立即建立完整提交历史与上游跟踪关系。
        if (!hasAnyCommits(gitPath, repoDir)) {
            GitExecResult fetchRes = execGit(gitPath, repoDir, List.of("fetch", "origin", effectiveBranch), 30, processConsumer);
            if (!fetchRes.isSuccess()) {
                return fetchRes;
            }
            String remoteRef = "origin/" + effectiveBranch;
            if (hasRemoteBranchRef(gitPath, repoDir, remoteRef)) {
                return attachUnbornBranchToRemotePreservingWorkingTree(gitPath, repoDir, effectiveBranch, remoteRef);
            }
            return fetchRes;
        }

        // 确保仓库至少具备兜底提交者身份，避免全新环境无全局 git config 时 --autostash / stash 报 Author identity unknown
        ensureFallbackGitIdentity(gitPath, repoDir);

        GitExecResult res = execGit(gitPath, repoDir, List.of("pull", "--rebase", "--autostash", "origin", effectiveBranch), 30, processConsumer);
        if (!res.isSuccess() && (res.getMergedOutput().contains("unknown option `autostash'")
                || res.getMergedOutput().contains("unrecognized option"))) {
            res = execGit(gitPath, repoDir, List.of("pull", "--rebase", "origin", effectiveBranch), 30, processConsumer);
        }

        // 2. 若已有本地提交，但远端新增了本地磁盘上恰好存在的未跟踪文件（--autostash 不包含 untracked 文件）：
        //    安全暂存（含未跟踪文件）后重试 pull --rebase，随后恢复工作区文件。
        if (!res.isSuccess() && res.getMergedOutput().contains("untracked working tree files would be overwritten")) {
            log.info("检测到本地存在与远端同名的未跟踪文件，自动使用 git stash -u 临时保护后重试 pull --rebase...");
            GitExecResult stashRes = execGit(gitPath, repoDir,
                    List.of("stash", "push", "-u", "-m", "bovinishell-pull-untracked-backup"), 15);
            if (stashRes.isSuccess() && !stashRes.stdout().contains("No local changes to save")) {
                try {
                    res = execGit(gitPath, repoDir, List.of("pull", "--rebase", "origin", effectiveBranch), 30, processConsumer);
                } finally {
                    GitExecResult popRes = execGit(gitPath, repoDir, List.of("stash", "pop"), 15);
                    if (!popRes.isSuccess()) {
                        log.warn("恢复暂存的未跟踪文件时产生冲突（文件已保留在工作区与 stash 中供手动审阅）: {}",
                                popRes.getMergedOutput());
                    }
                }
            }
        }
        return res;
    }

    private void ensureFallbackGitIdentity(String gitPath, File repoDir) {
        if (repoDir == null || !repoDir.isDirectory()) {
            return;
        }
        GitExecResult nameRes = execGit(gitPath, repoDir, List.of("config", "user.name"), 3);
        if (!nameRes.isSuccess() || nameRes.stdout().isBlank()) {
            execGit(gitPath, repoDir, List.of("config", "user.name", "BoviniShell"), 3);
        }
        GitExecResult emailRes = execGit(gitPath, repoDir, List.of("config", "user.email"), 3);
        if (!emailRes.isSuccess() || emailRes.stdout().isBlank()) {
            execGit(gitPath, repoDir, List.of("config", "user.email", "bovinishell@local"), 3);
        }
    }

    private static boolean hasInvalidRemoteBranchArgs(String gitPath, File repoDir, String remoteBranch) {
        return gitPath == null || gitPath.isBlank() || repoDir == null || remoteBranch == null || remoteBranch.isBlank();
    }

    private static String normalizeBranchName(String branch) {
        return (branch != null && !branch.isBlank()) ? branch.trim() : "main";
    }

    /**
     * 无损对齐尚未产生本地提交的 unborn 分支到远端跟踪分支：
     * 使用 {@code symbolic-ref + update-ref + reset --mixed} 建立分支与上游跟踪关系，
     * 同时 100% 保留本地磁盘上的工作区文件，绝不覆盖用户现有配置。
     */
    public GitExecResult attachUnbornBranchToRemotePreservingWorkingTree(
            String gitPath, File repoDir, String localBranch, String remoteBranch) {
        if (hasInvalidRemoteBranchArgs(gitPath, repoDir, remoteBranch)) {
            return new GitExecResult(-1, "", "Invalid arguments");
        }
        String cleanLocal = normalizeBranchName(localBranch);
        String cleanRemote = remoteBranch.trim();
        String remoteFullRef = cleanRemote.startsWith("refs/") ? cleanRemote : "refs/remotes/" + cleanRemote;

        GitExecResult symRes = execGit(gitPath, repoDir, List.of("symbolic-ref", "HEAD", "refs/heads/" + cleanLocal), 5);
        if (!symRes.isSuccess()) {
            return symRes;
        }
        GitExecResult updRes = execGit(gitPath, repoDir, List.of("update-ref", "refs/heads/" + cleanLocal, remoteFullRef), 5);
        if (!updRes.isSuccess()) {
            return updRes;
        }
        GitExecResult resetRes = execGit(gitPath, repoDir, List.of("reset", "--mixed", "HEAD"), 10);
        if (!resetRes.isSuccess()) {
            return resetRes;
        }
        execGit(gitPath, repoDir, List.of("branch", "--set-upstream-to=" + cleanRemote, cleanLocal), 5);
        return new GitExecResult(0, "Aligned local branch " + cleanLocal + " to " + cleanRemote + " (working tree preserved)", "");
    }

    /**
     * 若拉取后因本地临时状态导致 bovinishell-vault.json 产生冲突，自动采用远端检出版本并清理残留 autostash。
     */
    public void resolveVaultFileConflictIfNeeded(String gitPath, File repoDir) {
        if (gitPath == null || repoDir == null) return;
        GitExecResult res = execGit(gitPath, repoDir, List.of("status", "--porcelain", "--", "bovinishell-vault.json"), 3);
        if (res.isSuccess() && (res.stdout().contains("UD") || res.stdout().contains("UU") || res.stdout().contains("DU"))) {
            execGit(gitPath, repoDir, List.of("checkout", "HEAD", "--", "bovinishell-vault.json"), 5);
            execGit(gitPath, repoDir, List.of("stash", "drop"), 3);
        }
    }

    private static List<String> buildCommitArgs(String commitMessage, String defaultMessage,
                                                String authorName, String authorEmail, boolean amend) {
        String effName = (authorName != null && !authorName.isBlank()) ? authorName.trim() : "BoviniShell";
        String effEmail = (authorEmail != null && !authorEmail.isBlank()) ? authorEmail.trim() : "sync@bovinishell.local";
        List<String> commitArgs = new ArrayList<>();
        commitArgs.add("-c");
        commitArgs.add("user.name=" + effName);
        commitArgs.add("-c");
        commitArgs.add("user.email=" + effEmail);
        commitArgs.add("commit");
        if (amend) {
            commitArgs.add("--amend");
        }
        commitArgs.add("-m");
        commitArgs.add(commitMessage != null && !commitMessage.isBlank() ? commitMessage.trim() : defaultMessage);
        commitArgs.add("--author=" + effName + " <" + effEmail + ">");
        return commitArgs;
    }

    /**
     * 暂存指定文件并生成 Git Commit。
     *
     * @param gitPath       Git 可执行文件路径
     * @param repoDir       本地仓库目录
     * @param filename      待提交的文件名（如 bovinishell-vault.json）
     * @param commitMessage 提交信息
     * @param authorName    可选自定义提交者姓名
     * @param authorEmail   可选自定义提交者邮箱
     * @return 最新的 Commit SHA
     */
    public String addAndCommit(String gitPath, File repoDir, String filename, String commitMessage,
                               String authorName, String authorEmail) {
        execGit(gitPath, repoDir, List.of("add", filename), 5);

        // 检查是否有 staged 变动
        GitExecResult diffRes = execGit(gitPath, repoDir, List.of("diff", "--cached", "--quiet"), 3);
        if (diffRes.exitCode() != 0) {
            List<String> commitArgs = buildCommitArgs(
                    commitMessage, "chore(sync): update BoviniShell vault", authorName, authorEmail, false);
            GitExecResult cRes = execGit(gitPath, repoDir, commitArgs, 5);
            if (!cRes.isSuccess()) {
                log.warn("Git commit finished with non-zero exit code: {}", cRes.getMergedOutput());
            }
        }

        return getLastCommitSha(gitPath, repoDir, filename);
    }

    /**
     * 将本地 Git 工作区内的全部变更文件一键暂存并生成基线提交（专供无服务器云同步完成后的本地 Git 镜像同步）。
     *
     * @param gitPath       Git 可执行文件路径
     * @param repoDir       本地仓库目录
     * @param commitMessage 提交说明
     * @param authorName    可选作者名
     * @param authorEmail   可选作者邮箱
     */
    public void commitAllWorkingTreeChanges(String gitPath, File repoDir, String commitMessage,
                                            String authorName, String authorEmail) {
        if (gitPath == null || gitPath.isBlank() || repoDir == null || !new File(repoDir, ".git").exists()) {
            return;
        }
        execGit(gitPath, repoDir, List.of("add", "-A"), 6);
        GitExecResult diffRes = execGit(gitPath, repoDir, List.of("diff", "--cached", "--quiet"), 3);
        if (diffRes.exitCode() != 0) {
            List<String> commitArgs = buildCommitArgs(
                    commitMessage, "chore(sync): synchronize BoviniShell workspace", authorName, authorEmail, false);
            GitExecResult cRes = execGit(gitPath, repoDir, commitArgs, 6);
            if (!cRes.isSuccess()) {
                log.debug("Local workspace baseline commit result: {}", cRes.getMergedOutput());
            }
        }
    }

    /**
     * 将本地提交推送到远程 Origin。
     */
    public GitExecResult push(String gitPath, File repoDir, String branch) {
        return push(gitPath, repoDir, branch, null);
    }

    public GitExecResult push(String gitPath, File repoDir, String branch, Consumer<Process> processConsumer) {
        String effectiveBranch = (branch != null && !branch.isBlank()) ? branch.trim() : "main";
        GitExecResult res = execGit(gitPath, repoDir, List.of("push", "-u", "origin", effectiveBranch), 15, processConsumer);
        if (!res.isSuccess()) {
            res = execGit(gitPath, repoDir, List.of("push", "origin", effectiveBranch), 15, processConsumer);
        }
        return res;
    }

    /**
     * 查询指定文件或仓库当前的最新 Commit SHA。
     */
    public String getLastCommitSha(String gitPath, File repoDir, String filename) {
        if (filename != null && !filename.isBlank()) {
            GitExecResult logRes = execGit(gitPath, repoDir, List.of("log", "-1", "--format=%H", "--", filename), 4);
            if (logRes.isSuccess() && !logRes.stdout().isBlank()) {
                return logRes.stdout().trim();
            }
        }
        GitExecResult revRes = execGit(gitPath, repoDir, List.of("rev-parse", "HEAD"), 4);
        if (revRes.isSuccess() && !revRes.stdout().isBlank()) {
            return revRes.stdout().trim();
        }
        return "";
    }

    /**
     * 检查本地 Git 仓库是否存在任何提交（包括 HEAD、本地分支或远程分支提交）。
     * 用于区分「全新空仓库尚未提交」与「已有提交但本地 HEAD 尚未对齐远程」的场景。
     */
    public boolean hasAnyCommits(String gitPath, File repoDir) {
        if (gitPath == null || gitPath.isBlank() || repoDir == null || !new File(repoDir, ".git").exists()) {
            return false;
        }
        // 1. 优先校验当前 HEAD
        GitExecResult headRes = execGit(gitPath, repoDir, List.of("rev-parse", "--verify", "HEAD"), 3);
        if (headRes.isSuccess() && !headRes.stdout().isBlank()) {
            return true;
        }
        // 2. 若 HEAD 尚未产生 commit（如拉取了远程分支但本地处于 unborn 状态），检查是否存在本地或远程分支 commit
        GitExecResult refsRes = execGit(gitPath, repoDir, List.of("rev-parse", "--branches", "--remotes"), 3);
        return refsRes.isSuccess() && !refsRes.stdout().isBlank();
    }

    /**
     * 检查指定的本地分支引用（{@code refs/heads/<branchName>}）是否已真实落盘（区分已提交分支与 unborn 悬空分支）。
     */
    public boolean hasLocalBranchRef(String gitPath, File repoDir, String branchName) {
        if (gitPath == null || gitPath.isBlank() || repoDir == null || branchName == null || branchName.isBlank()) {
            return false;
        }
        if (!new File(repoDir, ".git").exists()) {
            return false;
        }
        GitExecResult res = execGit(gitPath, repoDir,
                List.of("show-ref", "--verify", "--quiet", "refs/heads/" + branchName.trim()), 3);
        return res.isSuccess();
    }

    /**
     * 检查指定的远程跟踪分支引用（{@code refs/remotes/<remoteBranchRef>}）是否已存在。
     */
    public boolean hasRemoteBranchRef(String gitPath, File repoDir, String remoteBranchRef) {
        if (gitPath == null || gitPath.isBlank() || repoDir == null || remoteBranchRef == null || remoteBranchRef.isBlank()) {
            return false;
        }
        if (!new File(repoDir, ".git").exists()) {
            return false;
        }
        String clean = remoteBranchRef.trim();
        String fullRef = clean.startsWith("refs/remotes/") ? clean : ("refs/remotes/" + clean);
        GitExecResult res = execGit(gitPath, repoDir, List.of("show-ref", "--verify", "--quiet", fullRef), 3);
        return res.isSuccess();
    }

    /**
     * 获取最近一次提交的完整提交信息（用于勾选 Amend 时自动回填）。
     */
    public String getLastCommitMessage(String gitPath, File repoDir) {
        if (repoDir == null || !new File(repoDir, ".git").exists()) {
            return "";
        }
        GitExecResult res = execGit(gitPath, repoDir, List.of("log", "-1", "--format=%B"), 4);
        return res.isSuccess() ? res.stdout().trim() : "";
    }

    /**
     * 扫描本地 Git 工作区所有未提交变更文件列表及每个文件的增删行数（对应 IDEA Commit 面板的 Changes 树）。
     */
    public List<GitFileChange> getWorkingTreeChanges(String gitPath, File repoDir) {
        if (gitPath == null || gitPath.isBlank() || repoDir == null || !new File(repoDir, ".git").exists()) {
            return List.of();
        }
        GitExecResult statusRes = execGit(gitPath, repoDir, List.of("status", "--porcelain", "-uall"), 6);
        if (!statusRes.isSuccess() || statusRes.stdout().isBlank()) {
            return List.of();
        }

        // 解析行数统计 (numstat)
        Map<String, int[]> lineStats = new LinkedHashMap<>();
        boolean hasHead = !getLastCommitSha(gitPath, repoDir, null).isBlank();
        GitExecResult numStatRes = hasHead
                ? execGit(gitPath, repoDir, List.of("diff", "HEAD", "--numstat"), 5)
                : execGit(gitPath, repoDir, List.of("diff", "--numstat"), 5);
        if (numStatRes.isSuccess() && !numStatRes.stdout().isBlank()) {
            parseNumStatInto(numStatRes.stdout(), lineStats);
        }
        if (!hasHead) {
            GitExecResult cachedStatRes = execGit(gitPath, repoDir, List.of("diff", "--cached", "--numstat"), 5);
            if (cachedStatRes.isSuccess() && !cachedStatRes.stdout().isBlank()) {
                parseNumStatInto(cachedStatRes.stdout(), lineStats);
            }
        }

        List<GitFileChange> changes = new ArrayList<>();
        String[] lines = statusRes.stdout().split("\r?\n");
        for (String rawLine : lines) {
            if (rawLine == null || rawLine.length() < 3) {
                continue;
            }
            // git status --porcelain 每行前两字符为 XY 状态，第 3 字符为空格，后续为路径
            // 注意 execGit 对整体 stdout 调用了 trim()，若首行第一个字符原本是空格可能会被裁切
            String codePart;
            String pathPart;
            if (rawLine.length() >= 4 && rawLine.charAt(2) == ' ') {
                codePart = rawLine.substring(0, 2);
                pathPart = rawLine.substring(3).trim();
            } else {
                int sp = rawLine.indexOf(' ');
                if (sp <= 0) continue;
                codePart = rawLine.substring(0, sp);
                pathPart = rawLine.substring(sp + 1).trim();
            }

            if (pathPart.contains(" -> ")) {
                pathPart = pathPart.substring(pathPart.indexOf(" -> ") + 4).trim();
            }
            pathPart = unescapeGitQuotedPath(pathPart);
            if (pathPart.startsWith(".vault.tmp")) {
                continue;
            }

            GitChangeStatus status;
            if (codePart.contains("?")) {
                status = GitChangeStatus.UNTRACKED;
            } else if (codePart.contains("A")) {
                status = GitChangeStatus.ADDED;
            } else if (codePart.contains("D")) {
                status = GitChangeStatus.DELETED;
            } else if (codePart.contains("R")) {
                status = GitChangeStatus.RENAMED;
            } else {
                status = GitChangeStatus.MODIFIED;
            }

            int[] stats = lineStats.get(pathPart);
            int added = stats != null ? stats[0] : 0;
            int deleted = stats != null ? stats[1] : 0;
            if (stats == null && (status == GitChangeStatus.UNTRACKED || status == GitChangeStatus.ADDED)) {
                File f = new File(repoDir, pathPart);
                if (f.isFile()) {
                    try (var fileLines = Files.lines(f.toPath(), StandardCharsets.UTF_8)) {
                        added = (int) fileLines.count();
                    } catch (Exception e) {
                        log.trace("统计未跟踪文件行数失败 [{}]: {}", pathPart, e.getMessage());
                    }
                }
            }
            changes.add(new GitFileChange(pathPart, status, added, deleted));
        }
        return changes;
    }

    private static void parseNumStatInto(String stdout, Map<String, int[]> map) {
        for (String line : stdout.split("\r?\n")) {
            String[] parts = line.trim().split("\\t+");
            if (parts.length >= 3) {
                int add = parsePositiveInt(parts[0]);
                int del = parsePositiveInt(parts[1]);
                String path = unescapeGitQuotedPath(parts[2].trim());
                map.put(path, new int[]{add, del});
            }
        }
    }

    /**
     * 解码 Git C-style 引号包裹路径（含 UTF-8 八进制转义序列如 {@code \346\234\215} 及 {@code \"}、{@code \\} 等）。
     */
    static String unescapeGitQuotedPath(String rawPath) {
        if (rawPath == null) {
            return "";
        }
        String trimmed = rawPath.trim();
        if (trimmed.length() < 2 || !trimmed.startsWith("\"") || !trimmed.endsWith("\"")) {
            return trimmed;
        }
        String inner = trimmed.substring(1, trimmed.length() - 1);
        ByteArrayOutputStream out = new ByteArrayOutputStream(inner.length());
        int len = inner.length();
        for (int i = 0; i < len; i++) {
            char ch = inner.charAt(i);
            if (ch == '\\' && i + 1 < len) {
                char next = inner.charAt(i + 1);
                if (next >= '0' && next <= '7' && i + 3 < len
                        && inner.charAt(i + 2) >= '0' && inner.charAt(i + 2) <= '7'
                        && inner.charAt(i + 3) >= '0' && inner.charAt(i + 3) <= '7') {
                    int oct = ((next - '0') << 6)
                            | ((inner.charAt(i + 2) - '0') << 3)
                            | (inner.charAt(i + 3) - '0');
                    out.write(oct);
                    i += 3;
                } else {
                    switch (next) {
                        case 'a' -> out.write(0x07);
                        case 'b' -> out.write('\b');
                        case 'f' -> out.write('\f');
                        case 'n' -> out.write('\n');
                        case 'r' -> out.write('\r');
                        case 't' -> out.write('\t');
                        case 'v' -> out.write(0x0B);
                        case '\\' -> out.write('\\');
                        case '"' -> out.write('"');
                        default -> out.writeBytes(String.valueOf(next).getBytes(StandardCharsets.UTF_8));
                    }
                    i++;
                }
            } else {
                out.writeBytes(String.valueOf(ch).getBytes(StandardCharsets.UTF_8));
            }
        }
        return out.toString(StandardCharsets.UTF_8);
    }

    private static int parsePositiveInt(String s) {
        try {
            return Math.max(0, Integer.parseInt(s.trim()));
        } catch (Exception e) {
            return 0;
        }
    }

    /**
     * 按用户在 IDEA Changes 树中勾选的文件列表进行精准暂存并提交（支持 Amend 追加提交）。
     *
     * @param gitPath       Git 可执行文件路径
     * @param repoDir       本地仓库目录
     * @param selectedFiles 勾选的相对文件路径列表
     * @param commitMessage 提交信息
     * @param authorName    提交者姓名
     * @param authorEmail   提交者邮箱
     * @param amend         是否追加修改上一次提交 (--amend)
     * @return 最新生成的 Commit SHA
     */
    public String commitSelectedFiles(String gitPath, File repoDir, List<String> selectedFiles,
                                      String commitMessage, String authorName, String authorEmail, boolean amend) {
        if ((selectedFiles == null || selectedFiles.isEmpty()) && !amend) {
            throw new ServerException(ErrorCode.SERVER_CLOUD_SYNC_ERROR, "请至少勾选一个要提交的变更文件");
        }

        boolean hasHead = !getLastCommitSha(gitPath, repoDir, null).isBlank();
        if (hasHead) {
            execGit(gitPath, repoDir, List.of("reset", "HEAD", "--", "."), 5);
        }

        if (selectedFiles != null && !selectedFiles.isEmpty()) {
            List<String> addArgs = new ArrayList<>();
            addArgs.add("add");
            addArgs.add("-A");
            addArgs.add("--");
            for (String filePath : selectedFiles) {
                if (filePath != null && !filePath.isBlank()) {
                    addArgs.add(unescapeGitQuotedPath(filePath));
                }
            }
            if (addArgs.size() > 3) {
                GitExecResult addRes = execGit(gitPath, repoDir, addArgs, 6);
                if (!addRes.isSuccess()) {
                    throw new ServerException(ErrorCode.SERVER_CLOUD_SYNC_ERROR,
                            "Git 暂存失败: " + addRes.getMergedOutput());
                }
            }
        }

        List<String> commitArgs = buildCommitArgs(
                commitMessage, "chore(sync): update BoviniShell configuration",
                authorName, authorEmail, amend && hasHead);

        GitExecResult cRes = execGit(gitPath, repoDir, commitArgs, 8);
        if (!cRes.isSuccess()) {
            throw new ServerException(ErrorCode.SERVER_CLOUD_SYNC_ERROR,
                    "Git Commit 失败: " + cRes.getMergedOutput());
        }
        return getLastCommitSha(gitPath, repoDir, null);
    }

    /**
     * 回滚（还原）指定工作区文件的未提交修改（对应 IDEA Commit 面板的 Rollback 功能）。
     */
    public void rollbackFiles(String gitPath, File repoDir, List<String> relativePaths) {
        if (relativePaths == null || relativePaths.isEmpty() || repoDir == null) {
            return;
        }
        boolean hasHead = !getLastCommitSha(gitPath, repoDir, null).isBlank();
        for (String path : relativePaths) {
            if (path == null || path.isBlank()) continue;
            if (hasHead) {
                GitExecResult checkHead = execGit(gitPath, repoDir, List.of("cat-file", "-e", "HEAD:" + path), 3);
                if (checkHead.isSuccess()) {
                    execGit(gitPath, repoDir, List.of("checkout", "HEAD", "--", path), 4);
                    continue;
                }
            }
            // 未在 HEAD 中的新增或未跟踪文件：从暂存区移除并删除工作区文件
            execGit(gitPath, repoDir, List.of("rm", "-f", "--cached", "--", path), 3);
            try {
                Files.deleteIfExists(new File(repoDir, path).toPath());
            } catch (Exception e) {
                log.trace("删除工作区文件失败 [{}]: {}", path, e.getMessage());
            }
        }
    }

    /**
     * 读取指定 Git 版本（如 {@code HEAD}、{@code commitHash} 或 {@code commitHash~1}）下的文件内容。
     */
    public String getFileContentAtRevision(String gitPath, File repoDir, String revision, String relativePath) {
        if (gitPath == null || gitPath.isBlank() || repoDir == null || revision == null || relativePath == null) {
            return "";
        }
        String cleanPath = relativePath.replace('\\', '/');
        GitExecResult res = execGit(gitPath, repoDir, List.of("show", revision.trim() + ":" + cleanPath), 5);
        return res.isSuccess() ? res.stdout() : "";
    }

    /**
     * 读取当前本地 Git 工作区磁盘上的文件内容。
     */
    public String getWorkingTreeFileContent(File repoDir, String relativePath) {
        if (repoDir == null || relativePath == null) {
            return "";
        }
        File target = new File(repoDir, relativePath);
        if (!target.isFile() || target.length() > MAX_WORKING_TREE_READ_BYTES) {
            return "";
        }
        try {
            return Files.readString(target.toPath(), StandardCharsets.UTF_8);
        } catch (Exception e) {
            return "";
        }
    }

    /**
     * 查询 Git 提交历史记录（对应 IDEA Git Log 工具窗口中间的提交图谱表）。
     */
    public List<GitCommitRecord> getCommitLog(String gitPath, File repoDir,
                                              String branchFilter, String textFilter,
                                              String authorFilter, String sinceFilter, int maxCount) {
        if (gitPath == null || gitPath.isBlank() || repoDir == null || !new File(repoDir, ".git").exists()) {
            return List.of();
        }
        if (!hasAnyCommits(gitPath, repoDir)) {
            return List.of();
        }

        List<String> args = new ArrayList<>();
        args.add("log");
        if (branchFilter == null || branchFilter.isBlank() || "All".equalsIgnoreCase(branchFilter) || "全部".equals(branchFilter)) {
            args.add("--all");
        } else {
            String targetFilter = branchFilter.trim();
            GitExecResult verifyRes = execGit(gitPath, repoDir, List.of("rev-parse", "--verify", "--quiet", targetFilter), 3);
            if (verifyRes.isSuccess()) {
                args.add(targetFilter);
            } else if (!targetFilter.contains("/") && hasRemoteBranchRef(gitPath, repoDir, "origin/" + targetFilter)) {
                args.add("origin/" + targetFilter);
            } else {
                return List.of();
            }
        }
        args.add("--topo-order");
        args.add("-n");
        args.add(String.valueOf(maxCount > 0 ? maxCount : 200));
        args.add("--date=iso");
        if (textFilter != null && !textFilter.isBlank()) {
            args.add("--grep=" + textFilter.trim());
            args.add("-i");
        }
        if (authorFilter != null && !authorFilter.isBlank()
                && !"All".equalsIgnoreCase(authorFilter) && !"全部".equals(authorFilter)) {
            args.add("--author=" + authorFilter.trim());
        }
        if (sinceFilter != null && !sinceFilter.isBlank()
                && !"All".equalsIgnoreCase(sinceFilter) && !"全部".equals(sinceFilter)) {
            args.add("--since=" + sinceFilter.trim());
        }
        args.add("--format=%H%x1f%h%x1f%P%x1f%an%x1f%ae%x1f%ad%x1f%D%x1f%s%x1f%b%x1e");

        GitExecResult res = execGit(gitPath, repoDir, args, 8);
        if (!res.isSuccess() || res.stdout().isBlank()) {
            return List.of();
        }

        List<GitCommitRecord> commits = new ArrayList<>();
        String[] entries = res.stdout().split("\u001e");
        for (String entry : entries) {
            String trimmed = entry.trim();
            if (trimmed.isEmpty()) continue;
            String[] fields = trimmed.split("\u001f", -1);
            if (fields.length < 8) continue;

            String hash = fields[0].trim();
            String shortHash = fields[1].trim();
            String parentsRaw = fields[2].trim();
            List<String> parents = parentsRaw.isEmpty()
                    ? List.of()
                    : Arrays.asList(parentsRaw.split("\\s+"));
            String authorName = fields[3].trim();
            String authorEmail = fields[4].trim();
            String dateIso = fields[5].trim();
            String formattedDate = formatIdeaCommitDate(dateIso);
            String refsRaw = fields[6].trim();
            List<String> refs = parseRefsList(refsRaw);
            String subject = fields[7].trim();
            String body = fields.length >= 9 ? fields[8].trim() : "";

            // 如果用户输入的是 Commit Hash 前缀且未命中 grep，支持二级过滤
            commits.add(new GitCommitRecord(
                    hash, shortHash, parents, authorName, authorEmail,
                    dateIso, formattedDate, subject, body, refs
            ));
        }
        return commits;
    }

    private static List<String> parseRefsList(String refsRaw) {
        if (refsRaw == null || refsRaw.isBlank()) {
            return List.of();
        }
        List<String> list = new ArrayList<>();
        for (String part : refsRaw.split(",")) {
            String clean = part.trim();
            if (clean.isEmpty()) continue;
            if (clean.startsWith("HEAD -> ")) {
                list.add(clean.substring("HEAD -> ".length()).trim());
            } else if (clean.startsWith("tag: ")) {
                list.add(clean.substring("tag: ".length()).trim());
            } else if (!"HEAD".equals(clean)) {
                list.add(clean);
            }
        }
        return list;
    }

    private static String formatIdeaCommitDate(String isoStr) {
        if (isoStr == null || isoStr.isBlank()) {
            return "";
        }
        try {
            // git --date=iso 格式如 "2026-11-09 15:29:10 +0800"
            DateTimeFormatter gitIsoFmt = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss Z", Locale.ROOT);
            OffsetDateTime odt = OffsetDateTime.parse(isoStr.trim(), gitIsoFmt);
            LocalDate commitDate = odt.toLocalDate();
            LocalDate today = LocalDate.now();
            String timePart = odt.format(DateTimeFormatter.ofPattern("HH:mm"));
            if (commitDate.equals(today)) {
                return "Today " + timePart;
            } else if (commitDate.equals(today.minusDays(1))) {
                return "Yesterday " + timePart;
            }
            return odt.format(DateTimeFormatter.ofPattern("yyyy/M/d HH:mm"));
        } catch (Exception e) {
            return isoStr.length() >= 16 ? isoStr.substring(0, 16) : isoStr;
        }
    }

    /**
     * 查询某次特定 Commit 中包含的变更文件列表及增删行数（对应 IDEA Git Log 右上角文件树）。
     */
    public List<GitFileChange> getCommitChangedFiles(String gitPath, File repoDir, String commitHash) {
        if (gitPath == null || gitPath.isBlank() || repoDir == null || commitHash == null || commitHash.isBlank()) {
            return List.of();
        }
        GitExecResult statusRes = execGit(gitPath, repoDir,
                List.of("show", "--name-status", "--format=", commitHash.trim()), 5);
        GitExecResult numRes = execGit(gitPath, repoDir,
                List.of("show", "--numstat", "--format=", commitHash.trim()), 5);

        Map<String, int[]> lineStats = new LinkedHashMap<>();
        if (numRes.isSuccess() && !numRes.stdout().isBlank()) {
            parseNumStatInto(numRes.stdout(), lineStats);
        }

        List<GitFileChange> files = new ArrayList<>();
        if (statusRes.isSuccess() && !statusRes.stdout().isBlank()) {
            for (String line : statusRes.stdout().split("\r?\n")) {
                String trimmed = line.trim();
                if (trimmed.isEmpty()) continue;
                String[] parts = trimmed.split("\\t+");
                if (parts.length < 2) continue;
                String code = parts[0].trim();
                String path = unescapeGitQuotedPath(parts[parts.length - 1].trim());
                GitChangeStatus status;
                if (code.startsWith("A")) {
                    status = GitChangeStatus.ADDED;
                } else if (code.startsWith("D")) {
                    status = GitChangeStatus.DELETED;
                } else if (code.startsWith("R")) {
                    status = GitChangeStatus.RENAMED;
                } else {
                    status = GitChangeStatus.MODIFIED;
                }
                int[] st = lineStats.get(path);
                files.add(new GitFileChange(path, status, st != null ? st[0] : 0, st != null ? st[1] : 0));
            }
        }
        return files;
    }

    /**
     * 查询仓库的当前分支、本地分支、远程分支与标签列表（对应 IDEA Git Log 左侧分支树）。
     */
    public GitBranchInfo getBranchesAndTags(String gitPath, File repoDir) {
        if (gitPath == null || gitPath.isBlank() || repoDir == null || !new File(repoDir, ".git").exists()) {
            return new GitBranchInfo("main", List.of("main"), List.of(), List.of());
        }
        String currentBranch = "main";
        GitExecResult curRes = execGit(gitPath, repoDir, List.of("branch", "--show-current"), 3);
        if (curRes.isSuccess() && !curRes.stdout().isBlank()) {
            currentBranch = curRes.stdout().trim();
        }

        Set<String> localBranches = new LinkedHashSet<>();
        GitExecResult locRes = execGit(gitPath, repoDir, List.of("for-each-ref", "--format=%(refname:short)", "refs/heads/"), 3);
        if (locRes.isSuccess() && !locRes.stdout().isBlank()) {
            for (String b : locRes.stdout().split("\r?\n")) {
                if (!b.isBlank()) localBranches.add(b.trim());
            }
        }
        if (localBranches.isEmpty()) {
            localBranches.add(currentBranch);
        }

        List<String> remoteBranches = new ArrayList<>();
        GitExecResult remRes = execGit(gitPath, repoDir, List.of("for-each-ref", "--format=%(refname:short)", "refs/remotes/"), 5);
        if (remRes.isSuccess() && !remRes.stdout().isBlank()) {
            for (String b : remRes.stdout().split("\r?\n")) {
                String clean = b.trim();
                if (clean.contains("/") && !clean.endsWith("/HEAD")) {
                    remoteBranches.add(clean);
                }
            }
        }
        if (remoteBranches.isEmpty()) {
            GitExecResult rRes = execGit(gitPath, repoDir, List.of("branch", "-r"), 5);
            if (rRes.isSuccess() && !rRes.stdout().isBlank()) {
                for (String line : rRes.stdout().split("\r?\n")) {
                    String clean = line.trim();
                    if (clean.contains("->")) {
                        clean = clean.substring(0, clean.indexOf("->")).trim();
                    }
                    if (clean.contains("/") && !clean.endsWith("/HEAD")) {
                        remoteBranches.add(clean);
                    }
                }
            }
        }

        List<String> tags = new ArrayList<>();
        GitExecResult tagRes = execGit(gitPath, repoDir, List.of("tag", "-l"), 3);
        if (tagRes.isSuccess() && !tagRes.stdout().isBlank()) {
            for (String t : tagRes.stdout().split("\r?\n")) {
                if (!t.isBlank()) tags.add(t.trim());
            }
        }

        return new GitBranchInfo(currentBranch, new ArrayList<>(localBranches), remoteBranches, tags);
    }

    /**
     * 切换或新建分支。
     * <p>
     * 具备三级容错与自愈能力：
     * <ol>
     *   <li>若本地分支 {@code refs/heads/<branch>} 已存在，直接检出（发生未跟踪文件碰撞时自动使用 {@code -f}）；</li>
     *   <li>若本地分支处于尚未提交的悬空态（unborn branch），但已存在远端同名跟踪分支 {@code origin/<branch>}，自动对齐并建立跟踪关系；</li>
     *   <li>若本地与远端均尚无该分支引用（如刚初始化的空仓库或首次切换至主同步分支 {@code main}），自动降级使用 {@code git checkout -B <branch>}
     *       安全切换分支头指针，彻底消除 {@code error: pathspec 'main' did not match any file(s) known to git} 异常。</li>
     * </ol>
     */
    public GitExecResult checkoutBranch(String gitPath, File repoDir, String branchName, boolean createNew) {
        if (branchName == null || branchName.isBlank()) {
            return new GitExecResult(-1, "", "Branch name is empty");
        }
        String target = branchName.trim();
        if (createNew) {
            if (!hasAnyCommits(gitPath, repoDir)) {
                return execGit(gitPath, repoDir, List.of("checkout", "-B", target), 5);
            }
            GitExecResult createRes = execGit(gitPath, repoDir, List.of("checkout", "-b", target), 5);
            if (!createRes.isSuccess() && createRes.getMergedOutput().contains("already exists")) {
                return execGit(gitPath, repoDir, List.of("checkout", target), 5);
            }
            return createRes;
        }

        // 1. 本地分支引用已真实存在
        if (hasLocalBranchRef(gitPath, repoDir, target)) {
            GitExecResult res = execGit(gitPath, repoDir, List.of("checkout", target), 5);
            if (!res.isSuccess() && res.getMergedOutput().contains("overwritten by checkout")) {
                res = execGit(gitPath, repoDir, List.of("checkout", "-f", target), 5);
            }
            return res;
        }

        // 2. 本地分支尚未落盘，但存在已抓取的远程同名跟踪分支 origin/<target>
        String remoteCandidate = target.contains("/") ? target : ("origin/" + target);
        String localTarget = target.contains("/") ? target.substring(target.indexOf('/') + 1) : target;
        if (hasRemoteBranchRef(gitPath, repoDir, remoteCandidate)) {
            return alignUnbornBranchToRemote(gitPath, repoDir, localTarget, remoteCandidate);
        }

        // 3. 尝试常规检出（支持 Tag 或 Commit SHA 检出）
        GitExecResult res = execGit(gitPath, repoDir, List.of("checkout", target), 5);
        if (!res.isSuccess() && res.getMergedOutput().contains("overwritten by checkout")) {
            res = execGit(gitPath, repoDir, List.of("checkout", "-f", target), 5);
        }

        // 4. 若因仓库处于 unborn 空提交状态或目标分支尚未创建而触发 pathspec not match，自动通过 checkout -B 安全对齐分支引用
        if (!res.isSuccess()) {
            String merged = res.getMergedOutput();
            if (merged.contains("did not match any file(s) known to git")
                    || merged.contains("invalid reference")
                    || !hasAnyCommits(gitPath, repoDir)) {
                GitExecResult resetBranchRes = execGit(gitPath, repoDir, List.of("checkout", "-B", localTarget), 5);
                if (resetBranchRes.isSuccess()) {
                    return resetBranchRes;
                }
            }
        }
        return res;
    }

    /**
     * 将尚未产生本地 commit 的本地空分支（unborn branch）自动对齐并跟踪已拉取的远程分支，
     * 解决本地刚初始化后 HEAD 为空导致无法查看提交历史以及检出冲突报错的问题。
     */
    public GitExecResult alignUnbornBranchToRemote(String gitPath, File repoDir, String localBranch, String remoteBranch) {
        if (hasInvalidRemoteBranchArgs(gitPath, repoDir, remoteBranch)) {
            return new GitExecResult(-1, "", "Invalid arguments");
        }
        String cleanLocal = normalizeBranchName(localBranch);
        String cleanRemote = remoteBranch.trim();
        GitExecResult coRes = execGit(gitPath, repoDir, List.of("checkout", "-f", "-B", cleanLocal, cleanRemote), 10);
        if (coRes.isSuccess()) {
            execGit(gitPath, repoDir, List.of("branch", "-u", cleanRemote), 5);
        }
        return coRes;
    }

    /**
     * 从远程 Origin 抓取最新引用（git fetch）。
     */
    public GitExecResult fetch(String gitPath, File repoDir) {
        return fetch(gitPath, repoDir, null);
    }

    public GitExecResult fetch(String gitPath, File repoDir, Consumer<Process> processConsumer) {
        return execGit(gitPath, repoDir, List.of("fetch", "--all", "--prune"), 15, processConsumer);
    }

    /**
     * 检查本地仓库是否已关联指定的远程名称（如 origin）。
     */
    public boolean hasRemote(String gitPath, File repoDir, String remoteName) {
        if (gitPath == null || gitPath.isBlank() || repoDir == null || !new File(repoDir, ".git").exists()) {
            return false;
        }
        GitExecResult remotes = execGit(gitPath, repoDir, List.of("remote"), 3);
        if (remotes.isSuccess() && !remotes.stdout().isBlank()) {
            for (String r : remotes.stdout().split("\r?\n")) {
                if (r.trim().equals(remoteName)) {
                    return true;
                }
            }
        }
        return false;
    }

    /**
     * 合并指定分支或 Tag 到当前分支。
     */
    public GitExecResult merge(String gitPath, File repoDir, String ref) {
        return execGit(gitPath, repoDir, List.of("merge", ref.trim()), 20);
    }

    /**
     * 变基当前分支到指定分支或目标。
     */
    public GitExecResult rebase(String gitPath, File repoDir, String ref) {
        return execGit(gitPath, repoDir, List.of("rebase", ref.trim()), 25);
    }

    /**
     * 中止当前正在进行的 Git 变基操作（执行 git rebase --abort 并复原工作区，防止仓库死锁）。
     */
    public GitExecResult abortRebase(String gitPath, File repoDir) {
        return execGit(gitPath, repoDir, List.of("rebase", "--abort"), 15);
    }

    /**
     * 检查本地仓库当前是否正处于变基冲突挂起状态。
     */
    public boolean isRebaseInProgress(File repoDir) {
        if (repoDir == null || !repoDir.exists()) {
            return false;
        }
        File gitDir = new File(repoDir, ".git");
        if (gitDir.isFile()) {
            // 处理 git worktree 或 submodule，解析实际 gitdir
            try {
                String line = Files.readString(gitDir.toPath()).trim();
                if (line.startsWith("gitdir:")) {
                    String actualPath = line.substring(7).trim();
                    File candidate = new File(actualPath);
                    gitDir = candidate.isAbsolute() ? candidate : new File(repoDir, actualPath);
                }
            } catch (Exception e) {
                log.trace("解析 worktree gitdir 异常: {}", e.getMessage());
            }
        }
        if (!gitDir.isDirectory()) {
            return false;
        }
        return new File(gitDir, "rebase-merge").exists() || new File(gitDir, "rebase-apply").exists();
    }

    /**
     * 从远程指定分支拉取（支持 rebase 或 merge 模式）。rebase 模式下自动开启 --autostash。
     */
    public GitExecResult pullBranch(String gitPath, File repoDir, String remote, String branch, boolean rebase, Consumer<Process> processConsumer) {
        List<String> args = new ArrayList<>();
        args.add("pull");
        if (rebase) {
            ensureFallbackGitIdentity(gitPath, repoDir);
            args.add("--rebase");
            args.add("--autostash");
        } else {
            args.add("--no-rebase");
        }
        if (remote != null && !remote.isBlank()) {
            args.add(remote.trim());
        }
        if (branch != null && !branch.isBlank()) {
            args.add(branch.trim());
        }
        GitExecResult res = execGit(gitPath, repoDir, args, 30, processConsumer);
        if (!res.isSuccess() && rebase && (res.getMergedOutput().contains("unknown option `autostash'")
                || res.getMergedOutput().contains("unrecognized option"))) {
            args.remove("--autostash");
            res = execGit(gitPath, repoDir, args, 30, processConsumer);
        }
        return res;
    }

    /**
     * 重命名本地分支。
     */
    public GitExecResult renameBranch(String gitPath, File repoDir, String oldName, String newName) {
        return execGit(gitPath, repoDir, List.of("branch", "-m", oldName.trim(), newName.trim()), 5);
    }

    /**
     * 删除本地分支（force = true 时使用 -D 强制删除未合并分支）。
     */
    public GitExecResult deleteBranch(String gitPath, File repoDir, String branchName, boolean force) {
        return execGit(gitPath, repoDir, List.of("branch", force ? "-D" : "-d", branchName.trim()), 5);
    }

    /**
     * 删除远程分支（git push <remote> --delete <branch>）。
     */
    public GitExecResult deleteRemoteBranch(String gitPath, File repoDir, String remoteName, String branchName) {
        return execGit(gitPath, repoDir, List.of("push", remoteName.trim(), "--delete", branchName.trim()), 25);
    }

    /**
     * 删除标签（git tag -d <tag>）。
     */
    public GitExecResult deleteTag(String gitPath, File repoDir, String tagName) {
        return execGit(gitPath, repoDir, List.of("tag", "-d", tagName.trim()), 5);
    }

    /**
     * 推送单个标签到远程。
     */
    public GitExecResult pushTag(String gitPath, File repoDir, String remoteName, String tagName) {
        return execGit(gitPath, repoDir, List.of("push", remoteName.trim(), tagName.trim()), 25);
    }

    /**
     * 创建标签。
     */
    public GitExecResult createTag(String gitPath, File repoDir, String tagName, String targetSha) {
        if (targetSha != null && !targetSha.isBlank()) {
            return execGit(gitPath, repoDir, List.of("tag", tagName.trim(), targetSha.trim()), 5);
        }
        return execGit(gitPath, repoDir, List.of("tag", tagName.trim()), 5);
    }

    /**
     * 重置当前分支 HEAD 指针（soft, mixed, hard）。
     */
    public GitExecResult reset(String gitPath, File repoDir, String mode, String targetSha) {
        return execGit(gitPath, repoDir, List.of("reset", "--" + mode.toLowerCase().trim(), targetSha.trim()), 10);
    }

    /**
     * 回滚指定 Commit（git revert --no-edit <sha>）。
     */
    public GitExecResult revert(String gitPath, File repoDir, String targetSha) {
        return execGit(gitPath, repoDir, List.of("revert", "--no-edit", targetSha.trim()), 15);
    }

    /**
     * 创建并添加 Git Worktree。
     */
    public GitExecResult addWorktree(String gitPath, File repoDir, String worktreePath, String ref) {
        return execGit(gitPath, repoDir, List.of("worktree", "add", worktreePath.trim(), ref.trim()), 15);
    }

    /**
     * 获取指定引用与工作区（或两个引用之间）的差异变更文件清单。
     */
    public List<String> getDiffFileList(String gitPath, File repoDir, String baseRef, String targetRef) {
        List<String> args = new ArrayList<>();
        args.add("diff");
        args.add("--name-only");
        if (targetRef != null && !targetRef.isBlank()) {
            args.add(baseRef.trim() + ".." + targetRef.trim());
        } else {
            args.add(baseRef.trim());
        }
        GitExecResult res = execGit(gitPath, repoDir, args, 10);
        List<String> files = new ArrayList<>();
        if (res.isSuccess() && !res.stdout().isBlank()) {
            for (String line : res.stdout().split("\r?\n")) {
                String trimmed = unescapeGitQuotedPath(line.trim());
                if (!trimmed.isEmpty()) {
                    files.add(trimmed);
                }
            }
        }
        return files;
    }

    // ==================== 跨平台路径扫描支撑 ====================

    private static String probeGitFromPathCommand() {
        try {
            Process p = new ProcessBuilder(IS_WINDOWS ? "where.exe" : "which", "git")
                    .redirectErrorStream(true).start();
            try (BufferedReader r = p.inputReader(StandardCharsets.UTF_8)) {
                String firstLine = r.readLine();
                File f = (firstLine != null && !firstLine.isBlank()) ? new File(firstLine.trim()) : null;
                if (f != null && f.isFile() && f.canExecute()) {
                    return f.getAbsolutePath();
                }
            } finally {
                p.waitFor(1, TimeUnit.SECONDS);
            }
        } catch (Exception e) {
            log.trace("which/where 探测 git 路径异常: {}", e.getMessage());
        }
        return null;
    }

    private static List<String> getPlatformCandidatePaths() {
        List<String> list = new ArrayList<>();
        if (IS_MAC) {
            list.add("/usr/bin/git");
            list.add("/usr/local/bin/git");
            list.add("/opt/homebrew/bin/git");
            list.add("/Library/Developer/CommandLineTools/usr/bin/git");
            list.add("/Applications/Xcode.app/Contents/Developer/usr/bin/git");
        } else if (IS_WINDOWS) {
            list.add("C:\\Program Files\\Git\\cmd\\git.exe");
            list.add("C:\\Program Files\\Git\\bin\\git.exe");
            list.add("C:\\Program Files (x86)\\Git\\cmd\\git.exe");
            list.add("C:\\Program Files (x86)\\Git\\bin\\git.exe");
            String localAppData = System.getenv("LOCALAPPDATA");
            if (localAppData != null) {
                list.add(localAppData + "\\Programs\\Git\\cmd\\git.exe");
                list.add(localAppData + "\\Programs\\Git\\bin\\git.exe");
            }
            String programData = System.getenv("ProgramData");
            if (programData != null) {
                list.add(programData + "\\chocolatey\\bin\\git.exe");
            }
        } else {
            list.add("/usr/bin/git");
            list.add("/usr/local/bin/git");
            list.add("/snap/bin/git");
        }
        return list;
    }

    /**
     * 解析目标 Git 仓库目录：若显式指定了路径则优先使用，否则自动解析当前云同步配置的默认 Git 本地工作区目录。
     *
     * @param explicitPath     调用方显式传入的仓库路径（可为空）
     * @param configRepository 配置仓储（可为空，为空时自动从 AppContext 回退获取）
     * @return 解析出的本地 Git 仓库目录对象
     */
    public File resolveWorkspaceRepoDir(String explicitPath, ConfigRepository configRepository) {
        if (explicitPath != null && !explicitPath.isBlank()) {
            return new File(explicitPath.trim());
        }
        try {
            AppConfig appConfig = configRepository != null ? configRepository.loadConfig() : null;
            if (appConfig == null) {
                ConfigRepository repo = AppContext.getService(ConfigRepository.class);
                if (repo != null) {
                    appConfig = repo.loadConfig();
                }
            }
            CloudSyncConfig syncCfg = appConfig != null ? appConfig.getCloudSync() : null;
            String custom = syncCfg != null ? syncCfg.getGitLocalRepoDir() : "";
            File dir = new File((custom != null && !custom.isBlank()) ? custom : AppConstants.DEFAULT_GIT_LOCAL_REPO_DIR);
            if (dir.exists()) {
                return dir;
            }
        } catch (Throwable t) {
            log.trace("解析默认 Git 仓库目录异常: {}", t.getMessage());
        }
        return new File(".");
    }
}
