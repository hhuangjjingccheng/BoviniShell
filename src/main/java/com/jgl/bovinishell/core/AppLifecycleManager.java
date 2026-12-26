package com.jgl.bovinishell.core;

import com.jgl.bovinishell.BoviniShellLauncher;
import com.jgl.bovinishell.config.AppConfig;
import com.jgl.bovinishell.repository.ConfigRepository;
import com.jgl.bovinishell.ui.MainWindow;
import com.jgl.bovinishell.updater.AutoUpdateService;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.awt.Window;
import java.io.File;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;

/**
 * 应用程序生命周期管理器。
 * <p>
 * 负责全局会话安全快照持久化、资源安全释放以及跨平台重启 JVM 进程。
 */
public class AppLifecycleManager {
    private static final Logger log = LoggerFactory.getLogger(AppLifecycleManager.class);
    private static volatile boolean exitOnRestart = true;

    public static void setExitOnRestart(boolean exit) {
        exitOnRestart = exit;
    }

    public static boolean isExitOnRestart() {
        return exitOnRestart;
    }

    /**
     * 在应用退出或自更新重启前，保存所有活跃会话快照并优雅关闭全部终端连接与窗口。
     */
    public static void prepareForShutdownAndSaveSnapshots() {
        try {
            for (Window window : Window.getWindows()) {
                if (window instanceof MainWindow mw) {
                    ConfigRepository configRepo = AppContext.getService(ConfigRepository.class);
                    AppConfig config = configRepo != null ? configRepo.loadConfig() : null;
                    if (mw.getTerminalAreaController() != null
                            && mw.getTerminalAreaController().getSessionManager() != null) {
                        if (config != null && config.isRestoreActiveSessions()) {
                            mw.getTerminalAreaController().getSessionManager().saveActiveSessionsSnapshot();
                        } else {
                            mw.getTerminalAreaController().getSessionManager().clearActiveSessionsSnapshot();
                        }
                        mw.getTerminalAreaController().getSessionManager().closeAllTerminals();
                    }
                    mw.dispose();
                }
            }
        } catch (Exception e) {
            log.warn("Error while closing windows and saving snapshots before restart", e);
        }
    }

    /**
     * 平滑重启 BoviniShell 应用程序。
     * <p>
     * 1. 触发活跃会话持久化与终端连接安全关闭；<br>
     * 2. 跨平台探测当前 Java 运行环境与启动源（Jar 包或类路径）；<br>
     * 3. 启动全新 JVM 进程；<br>
     * 4. 退出当前 JVM 进程。
     */
    public static void restartApplication() {
        log.info("Initiating BoviniShell application restart...");

        // 1. 尝试保存活跃会话与清理主窗口
        prepareForShutdownAndSaveSnapshots();

        // 2. 构造重启命令行
        try {
            String javaBin = ProcessHandle.current().info().command().orElse(
                    System.getProperty("java.home") + File.separator + "bin" + File.separator + "java"
            );

            File codeLocation = new File(
                    BoviniShellLauncher.class.getProtectionDomain().getCodeSource().getLocation().toURI()
            );

            Path nativeLauncher = (codeLocation.isFile() && codeLocation.getName().endsWith(".jar"))
                    ? AutoUpdateService.resolveNativeAppLauncher(codeLocation.toPath())
                    : null;

            List<String> command = new ArrayList<>();
            if (nativeLauncher != null) {
                command.add(nativeLauncher.toAbsolutePath().toString());
            } else {
                command.add(javaBin);
                if (AotCacheManager.isJdk25OrHigher()) {
                    command.add("--enable-native-access=ALL-UNNAMED");
                    command.add("--sun-misc-unsafe-memory-access=allow");
                    command.add("-XX:+UseG1GC");
                    command.add("-XX:+UseCompactObjectHeaders");
                    Path aotFile = AotCacheManager.resolveCacheFile();
                    if (Files.isRegularFile(aotFile)) {
                        command.add("-XX:AOTMode=auto");
                        command.add("-XX:AOTCache=" + aotFile.toAbsolutePath());
                    }
                }
                if (codeLocation.isFile() && codeLocation.getName().endsWith(".jar")) {
                    command.add("-jar");
                    command.add(codeLocation.getAbsolutePath());
                } else {
                    command.add("-cp");
                    command.add(System.getProperty("java.class.path"));
                    command.add(BoviniShellLauncher.class.getName());
                }
            }

            if (!exitOnRestart) {
                log.info("exitOnRestart is false (test mode), skipping process launch and System.exit.");
                return;
            }

            log.info("Launching new process: {}", command);
            ProcessBuilder pb = new ProcessBuilder(command);
            pb.inheritIO();
            pb.start();

            // 3. 安全退出当前 JVM
            System.exit(0);
        } catch (Exception ex) {
            log.error("Failed to automatically restart BoviniShell process", ex);
        }
    }
}
