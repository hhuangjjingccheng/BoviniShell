package com.jgl.bovinishell.connection.impl;

import com.google.inject.Singleton;
import com.pty4j.PtyProcess;
import com.pty4j.PtyProcessBuilder;
import com.jgl.bovinishell.config.SessionConfig;
import com.jgl.bovinishell.connection.ConnectionProvider;
import com.jgl.bovinishell.connection.TerminalConnection;
import com.jgl.bovinishell.core.AppExecutors;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.io.File;
import java.util.Arrays;
import java.util.HashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.CompletableFuture;

/**
 * 本地 PTY 伪终端策略提供者实现。
 * <p>
 * 基于 JetBrains Pty4J 原生伪终端驱动（Unix /dev/ptmx, Windows ConPTY），
 * 为本地操作系统 Shell 分配真正的交互式 PTY，完整加载用户的登录环境配置与别名插件。
 */
@Singleton
public class LocalConnectionProvider implements ConnectionProvider {
    private static final Logger log = LoggerFactory.getLogger(LocalConnectionProvider.class);
    public static final String PROTOCOL_LOCAL = SessionConfig.PROTOCOL_LOCAL;

    @Override
    public String getProtocol() {
        return PROTOCOL_LOCAL;
    }

    @Override
    public int getPriority() {
        return -100;
    }

    @Override
    public boolean supports(SessionConfig config) {
        if (config == null) return true;
        if (PROTOCOL_LOCAL.equalsIgnoreCase(config.getProtocol())) return true;
        return config.getProtocol() == null && (config.getHost() == null || config.getHost().trim().isEmpty());
    }

    @Override
    public CompletableFuture<TerminalConnection> openConnection(SessionConfig config) {
        CompletableFuture<TerminalConnection> future = new CompletableFuture<>();
        AppExecutors.connection().execute(() -> {
            try {
                String[] command = resolveShellCommand();
                File workingDir = resolveWorkingDirectory(config);
                Map<String, String> env = prepareEnvironment(workingDir);

                log.info("Spawning local PTY shell process: command={}, dir={}", String.join(" ", command), workingDir);

                PtyProcessBuilder builder = new PtyProcessBuilder(command)
                        .setEnvironment(env)
                        .setDirectory(workingDir.getAbsolutePath())
                        .setConsole(false)
                        .setInitialColumns(120)
                        .setInitialRows(40);

                PtyProcess ptyProcess = builder.start();
                LocalProcessConnection connection = new LocalProcessConnection(config, ptyProcess);
                log.info("Local PTY shell process spawned successfully (pid={})", ptyProcess.pid());
                future.complete(connection);
            } catch (Throwable t) {
                log.error("Failed to start local PTY shell process", t);
                future.completeExceptionally(t);
            }
        });
        return future;
    }

    public static String[] resolveShellCommand() {
        String os = System.getProperty("os.name", "").toLowerCase();
        if (os.contains("win")) {
            String sysRoot = System.getenv("SystemRoot");
            if (sysRoot != null && !sysRoot.isBlank()) {
                File ps = new File(sysRoot, "System32\\WindowsPowerShell\\v1.0\\powershell.exe");
                if (ps.isFile() && ps.canExecute()) {
                    return new String[]{ps.getAbsolutePath()};
                }
            }
            String comSpec = System.getenv("COMSPEC");
            if (comSpec != null && !comSpec.isBlank() && new File(comSpec).isFile()) {
                return new String[]{comSpec};
            }
            return new String[]{"powershell.exe"};
        }

        String shell = System.getenv("SHELL");
        if (isExecutableFile(shell)) {
            return buildUnixShellArgs(shell.trim());
        }

        String[] candidates = os.contains("mac")
                ? new String[]{"/bin/zsh", "/bin/bash", "/usr/bin/zsh", "/usr/bin/bash", "/bin/sh"}
                : new String[]{"/bin/bash", "/usr/bin/bash", "/bin/zsh", "/usr/bin/zsh", "/bin/sh"};
        for (String candidate : candidates) {
            if (isExecutableFile(candidate)) {
                return buildUnixShellArgs(candidate);
            }
        }
        return new String[]{"/bin/sh"};
    }

    private static boolean isExecutableFile(String path) {
        if (path == null || path.isBlank()) {
            return false;
        }
        File file = new File(path.trim());
        return file.isFile() && file.canExecute();
    }

    private static String[] buildUnixShellArgs(String shellPath) {
        String name = new File(shellPath).getName().toLowerCase();
        if ("sh".equals(name) || "dash".equals(name)) {
            return new String[]{shellPath};
        }
        return new String[]{shellPath, "-l"};
    }

    private File resolveWorkingDirectory(SessionConfig config) {
        if (config != null && config.getWorkingDirectory() != null && !config.getWorkingDirectory().isBlank()) {
            File dir = new File(config.getWorkingDirectory().trim());
            if (dir.exists() && dir.isDirectory()) {
                return dir;
            }
        }
        File homeDir = new File(System.getProperty("user.home", "/"));
        if (homeDir.exists() && homeDir.isDirectory()) {
            return homeDir;
        }
        File tmpDir = new File(System.getProperty("java.io.tmpdir", "/"));
        return (tmpDir.exists() && tmpDir.isDirectory()) ? tmpDir : new File("/");
    }

    /**
     * 构建纯净且带系统基础路径保底的 PTY 环境变量。
     * <p>
     * 剥离宿主 JVM / IDE 启动器注入的瞬态 Java 路径污染，确保子进程 Login Shell
     * （如 {@code /bin/zsh -l}）拥有与原生 Terminal.app 一致的纯净初始环境，
     * 无论系统是否安装 JDK-V 均可稳定工作。
     */
    public static Map<String, String> prepareEnvironment(File workingDir) {
        return prepareEnvironment(workingDir, System.getenv(), System.getProperty("os.name", ""));
    }

    static Map<String, String> prepareEnvironment(File workingDir, Map<String, String> baseEnv, String osName) {
        Map<String, String> env = new HashMap<>(baseEnv != null ? baseEnv : Map.of());
        env.put("TERM", "xterm-256color");
        env.put("COLORTERM", "truecolor");
        env.put("TERM_PROGRAM", "BoviniShell");
        String defaultHome = workingDir != null ? workingDir.getAbsolutePath() : "/";
        if (!env.containsKey("HOME") || env.get("HOME") == null || env.get("HOME").isBlank()) {
            env.put("HOME", System.getProperty("user.home", defaultHome));
        }
        if (!env.containsKey("LANG") || env.get("LANG") == null || env.get("LANG").isBlank()) {
            env.put("LANG", "zh_CN.UTF-8");
        }

        String os = osName != null ? osName.toLowerCase() : "";
        if (!os.contains("win")) {
            env.remove("JAVA_HOME");
            env.put("PATH", sanitizeUnixPath(env.get("PATH")));
        }
        return env;
    }

    /**
     * 净化 Unix/macOS 的 PATH 环境变量：
     * 1. 剥离父进程（IDE/JVM）注入的瞬态 JDK 路径（交由登录 Shell 的 profile/rc 或 JDK-V 自行挂载）；
     * 2. 确保标准 POSIX 核心路径（/usr/local/bin:/usr/bin:/bin:/usr/sbin:/sbin 等）始终存在且不丢失。
     */
    public static String sanitizeUnixPath(String rawPath) {
        Set<String> cleanSegments = new LinkedHashSet<>();
        if (rawPath != null && !rawPath.isBlank()) {
            for (String seg : rawPath.split(":")) {
                String trimmed = seg.trim();
                if (trimmed.isEmpty()) {
                    continue;
                }
                if (trimmed.contains("/JavaVirtualMachines/")
                        || trimmed.contains("/openjdk")
                        || trimmed.contains(".jdk_current")) {
                    continue;
                }
                cleanSegments.add(trimmed);
            }
        }

        List<String> optionalMacDirs = Arrays.asList(
                "/opt/homebrew/bin",
                "/opt/homebrew/sbin",
                "/System/Cryptexes/App/usr/bin"
        );
        for (String optDir : optionalMacDirs) {
            if (new File(optDir).isDirectory()) {
                cleanSegments.add(optDir);
            }
        }

        List<String> mandatoryPosixDirs = Arrays.asList(
                "/usr/local/bin",
                "/usr/bin",
                "/bin",
                "/usr/sbin",
                "/sbin"
        );
        cleanSegments.addAll(mandatoryPosixDirs);

        return String.join(":", cleanSegments);
    }
}
