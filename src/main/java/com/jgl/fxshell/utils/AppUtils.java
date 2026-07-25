package com.jgl.fxshell.utils;

import java.io.File;
import java.util.ArrayList;
import java.util.List;

public class AppUtils {
    
    /**
     * 重启当前 JavaFX 应用程序。
     * 通过获取当前 JVM 的启动参数，开启一个新的进程，然后退出当前进程。
     */
    public static void restartApplication() {
        try {
            String javaHome = System.getProperty("java.home");
            String javaBin = javaHome + File.separator + "bin" + File.separator + "java";
            
            String command = System.getProperty("sun.java.command");
            String classPath = System.getProperty("java.class.path");
            
            List<String> commandList = new ArrayList<>();
            commandList.add(javaBin);
            
            if (classPath != null && !classPath.isEmpty()) {
                commandList.add("-cp");
                commandList.add(classPath);
            }
            
            if (command != null && !command.isEmpty()) {
                String[] commandParts = command.split(" ");
                if (commandParts[0].endsWith(".jar")) {
                    commandList.add("-jar");
                }
                for (String part : commandParts) {
                    commandList.add(part);
                }
            } else {
                commandList.add(com.jgl.fxshell.Launcher.class.getName());
            }
            
            ProcessBuilder builder = new ProcessBuilder(commandList);
            builder.inheritIO();
            builder.start();
            
            javafx.application.Platform.exit();
            System.exit(0);
        } catch (Exception e) {
            e.printStackTrace();
            javafx.application.Platform.exit();
            System.exit(0);
        }
    }
}
