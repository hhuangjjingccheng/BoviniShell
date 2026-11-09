package com.jgl.bovinishell.sync.git;

import com.google.inject.Singleton;
import com.jgl.bovinishell.config.AppConstants;
import com.jgl.bovinishell.config.I18nKeys;
import com.jgl.bovinishell.core.AppExecutors;
import com.jgl.bovinishell.exception.ErrorCode;
import com.jgl.bovinishell.exception.ServerException;
import com.jgl.bovinishell.utils.I18nUtils;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.io.BufferedReader;
import java.io.File;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.TimeUnit;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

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
    private static final Pattern GIT_VERSION_PATTERN = Pattern.compile("git version\\s+([\\d\\w\\.\\-]+)");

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
            if (userName == null || userName.isBlank()) {
                return userEmail != null ? userEmail.trim() : "";
            }
            if (userEmail == null || userEmail.isBlank()) {
                return userName.trim();
            }
            return userName.trim() + " <" + userEmail.trim() + ">";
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
     * 自动探测或校验本地 Git 可执行文件路径。
     *
     * @param customPath 用户自定义路径（可为空）
     * @return 确定的 Git 可执行文件绝对路径；若未探测到则返回空字符串
     */
    public String detectGitExecutable(String customPath) {
        if (customPath != null && !customPath.isBlank()) {
            File customFile = new File(customPath.trim());
            if (customFile.exists() && customFile.canExecute()) {
                return customFile.getAbsolutePath();
            }
            return ""; // 若用户显式指定了路径但不可执行，则不静默回退到系统路径，方便提示诊断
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
        String parsedVer = "";
        Matcher m = GIT_VERSION_PATTERN.matcher(rawVer);
        if (m.find()) {
            parsedVer = m.group(1);
        } else {
            parsedVer = rawVer;
        }

        // 异步/顺序提取本地 Git 全局配置 user.name 与 user.email
        GitExecResult nameRes = execGit(execPath, null, List.of("config", "--get", "user.name"), 2);
        GitExecResult emailRes = execGit(execPath, null, List.of("config", "--get", "user.email"), 2);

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
        if (gitPath == null || gitPath.isBlank()) {
            return new GitExecResult(-1, "", "Git executable path is empty");
        }

        List<String> command = new ArrayList<>();
        command.add(gitPath.trim());
        if (args != null) {
            command.addAll(args);
        }

        ProcessBuilder pb = new ProcessBuilder(command);
        if (workingDir != null && workingDir.isDirectory()) {
            pb.directory(workingDir);
        }
        // 关键环境变量：禁止终端提示输入密码，避免无头环境下卡死
        pb.environment().put("GIT_TERMINAL_PROMPT", "0");
        pb.environment().put("LC_ALL", "en_US.UTF-8");

        try {
            Process process = pb.start();
            StringBuilder stdoutBuf = new StringBuilder();
            StringBuilder stderrBuf = new StringBuilder();

            Thread outThread = Thread.ofVirtual().start(() -> {
                try (BufferedReader reader = new BufferedReader(new InputStreamReader(process.getInputStream(), StandardCharsets.UTF_8))) {
                    String line;
                    while ((line = reader.readLine()) != null) {
                        stdoutBuf.append(line).append('\n');
                    }
                } catch (Exception ignored) {
                }
            });

            Thread errThread = Thread.ofVirtual().start(() -> {
                try (BufferedReader reader = new BufferedReader(new InputStreamReader(process.getErrorStream(), StandardCharsets.UTF_8))) {
                    String line;
                    while ((line = reader.readLine()) != null) {
                        stderrBuf.append(line).append('\n');
                    }
                } catch (Exception ignored) {
                }
            });

            int effectiveTimeout = timeoutSeconds > 0 ? timeoutSeconds : AppConstants.CLOUD_SYNC_GIT_TIMEOUT_SECONDS;
            boolean finished = process.waitFor(effectiveTimeout, TimeUnit.SECONDS);
            if (!finished) {
                process.destroyForcibly();
                return new GitExecResult(-1, stdoutBuf.toString(), "Git execution timed out after " + effectiveTimeout + "s");
            }

            outThread.join(1000);
            errThread.join(1000);

            return new GitExecResult(process.exitValue(), stdoutBuf.toString().trim(), stderrBuf.toString().trim());
        } catch (Exception e) {
            log.error("Failed to execute git command {}: {}", command, e.getMessage());
            return new GitExecResult(-1, "", e.getMessage());
        }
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
     * 确保本地 Git 检出目录已正确初始化并绑定 Remote Origin。
     *
     * @param gitPath   Git 可执行文件路径
     * @param repoDir   本地仓库目录
     * @param remoteUrl 远程仓库 URL（可为空）
     * @param branch    主分支名称（如 main）
     */
    public void ensureRepository(String gitPath, File repoDir, String remoteUrl, String branch) {
        if (!repoDir.exists()) {
            repoDir.mkdirs();
        }
        File gitDir = new File(repoDir, ".git");
        String effectiveBranch = (branch != null && !branch.isBlank()) ? branch.trim() : "main";

        if (!gitDir.isDirectory()) {
            GitExecResult initRes = execGit(gitPath, repoDir, List.of("init", "-b", effectiveBranch), 5);
            if (!initRes.isSuccess()) {
                execGit(gitPath, repoDir, List.of("init"), 5);
                execGit(gitPath, repoDir, List.of("checkout", "-B", effectiveBranch), 5);
            }
        }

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
     * 从远程拉取并变基合并。
     */
    public GitExecResult pullRebase(String gitPath, File repoDir, String branch) {
        String effectiveBranch = (branch != null && !branch.isBlank()) ? branch.trim() : "main";
        return execGit(gitPath, repoDir, List.of("pull", "--rebase", "origin", effectiveBranch), 15);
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
            // 有改动，执行 commit
            List<String> commitArgs = new ArrayList<>();
            commitArgs.add("commit");
            commitArgs.add("-m");
            commitArgs.add(commitMessage != null && !commitMessage.isBlank()
                    ? commitMessage.trim() : "chore(sync): update BoviniShell vault");

            if (authorName != null && !authorName.isBlank() && authorEmail != null && !authorEmail.isBlank()) {
                commitArgs.add("--author=" + authorName.trim() + " <" + authorEmail.trim() + ">");
            }
            GitExecResult cRes = execGit(gitPath, repoDir, commitArgs, 5);
            if (!cRes.isSuccess()) {
                log.warn("Git commit finished with non-zero exit code: {}", cRes.getMergedOutput());
            }
        }

        return getLastCommitSha(gitPath, repoDir, filename);
    }

    /**
     * 将本地提交推送到远程 Origin。
     */
    public GitExecResult push(String gitPath, File repoDir, String branch) {
        String effectiveBranch = (branch != null && !branch.isBlank()) ? branch.trim() : "main";
        GitExecResult res = execGit(gitPath, repoDir, List.of("push", "-u", "origin", effectiveBranch), 15);
        if (!res.isSuccess()) {
            res = execGit(gitPath, repoDir, List.of("push", "origin", effectiveBranch), 15);
        }
        return res;
    }

    /**
     * 查询指定文件或仓库当前的最新 Commit SHA。
     */
    public String getLastCommitSha(String gitPath, File repoDir, String filename) {
        GitExecResult logRes = execGit(gitPath, repoDir, List.of("log", "-1", "--format=%H", "--", filename), 4);
        if (logRes.isSuccess() && !logRes.stdout().isBlank()) {
            return logRes.stdout().trim();
        }
        GitExecResult revRes = execGit(gitPath, repoDir, List.of("rev-parse", "HEAD"), 4);
        if (revRes.isSuccess() && !revRes.stdout().isBlank()) {
            return revRes.stdout().trim();
        }
        return "";
    }

    // ==================== 跨平台路径扫描支撑 ====================

    private static String probeGitFromPathCommand() {
        try {
            String probeCmd = IS_WINDOWS ? "where.exe" : "which";
            Process p = new ProcessBuilder(probeCmd, "git").redirectErrorStream(true).start();
            try (BufferedReader r = new BufferedReader(new InputStreamReader(p.getInputStream(), StandardCharsets.UTF_8))) {
                String line = r.readLine();
                if (line != null && !line.isBlank()) {
                    File f = new File(line.trim());
                    if (f.exists() && f.canExecute()) {
                        return f.getAbsolutePath();
                    }
                }
            }
            p.waitFor(1, TimeUnit.SECONDS);
        } catch (Exception ignored) {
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
}
