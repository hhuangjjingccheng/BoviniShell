package com.jgl.bovinishell.utils;

import java.io.File;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import com.jgl.bovinishell.Launcher;
import javafx.application.Platform;

/**
 * 应用程序工具类，提供应用程序级别的通用功能，如重启等。
 */
public class AppUtils {
    
    private static final Logger log = LoggerFactory.getLogger(AppUtils.class);
    
    /**
     * 重启当前 JavaFX 应用程序。
     * 支持开发环境 (java -jar / maven) 和 jpackage 原生打包环境 (macOS .app / Windows .exe)。
     */
    public static void restartApplication() {
        try {
            List<String> commandList = new ArrayList<>();
            String osName = System.getProperty("os.name").toLowerCase();
            
            // 获取当前进程的可执行文件路径 (Java 9+)
            Optional<String> cmdOpt = ProcessHandle.current().info().command();
            String command = cmdOpt.orElse("");
            
            if (command.isEmpty() || command.endsWith("java") || command.endsWith("java.exe")) {
                // 开发环境：依赖 java 命令启动
                String javaHome = System.getProperty("java.home");
                String javaBin = javaHome + File.separator + "bin" + File.separator + "java";
                
                commandList.add(javaBin);
                
                String classPath = System.getProperty("java.class.path");
                if (classPath != null && !classPath.isEmpty()) {
                    commandList.add("-cp");
                    commandList.add(classPath);
                }
                
                String sunCmd = System.getProperty("sun.java.command");
                if (sunCmd != null && !sunCmd.isEmpty()) {
                    String[] commandParts = sunCmd.split(" ");
                    if (commandParts[0].endsWith(".jar")) {
                        commandList.add("-jar");
                    }
                    for (String part : commandParts) {
                        commandList.add(part);
                    }
                } else {
                    commandList.add(Launcher.class.getName());
                }
            } else {
                // jpackage 原生打包环境
                if (osName.contains("mac") && command.contains(".app/Contents/MacOS/")) {
                    // macOS 建议使用 open -n 启动整个 .app 目录
                    String appPath = command.substring(0, command.indexOf(".app") + 4);
                    commandList.add("open");
                    commandList.add("-n");
                    commandList.add(appPath);
                } else {
                    // Windows / Linux 原生二进制 (如 BoviniShell.exe)
                    commandList.add(command);
                }
            }
            
            ProcessBuilder builder = new ProcessBuilder(commandList);
            // 故意不调用 inheritIO()，避免新进程的 IO 绑定在当前进程上导致死锁或异常
            builder.start();
            
            Platform.exit();
            System.exit(0);
        } catch (Exception e) {
            log.error("Application restart failed", e);
            Platform.exit();
            System.exit(0);
        }
    }
}
