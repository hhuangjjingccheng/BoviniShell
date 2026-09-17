package com.jgl.bovinishell.utils;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.awt.*;
import java.io.File;

/**
 * 跨平台本地文件系统操作工具类。
 * <p>
 * 支持调用系统关联应用打开本地文件/目录，以及在访达 (macOS) / 资源管理器 (Windows) 中高亮定位文件。
 */
public final class FileUtils {
    private static final Logger log = LoggerFactory.getLogger(FileUtils.class);

    private FileUtils() {}

    /**
     * 打开本地文件或文件夹（优先使用系统默认关联程序或文件管理器打开）
     *
     * @param parent 提示 Toast 挂载组件
     * @param file   目标文件或目录
     */
    public static void openFileOrDirectory(Component parent, File file) {
        if (file == null) {
            ToastUtils.showToast(parent, "文件路径为空");
            return;
        }
        if (!file.exists()) {
            ToastUtils.showToast(parent, "本地文件或文件夹不存在: " + file.getName());
            return;
        }
        try {
            if (Desktop.isDesktopSupported() && Desktop.getDesktop().isSupported(Desktop.Action.OPEN)) {
                Desktop.getDesktop().open(file);
                return;
            }
        } catch (Exception ex) {
            log.warn("Desktop.open failed: {}, falling back to system command", ex.getMessage());
        }

        try {
            String os = System.getProperty("os.name", "").toLowerCase();
            if (os.contains("mac")) {
                new ProcessBuilder("open", file.getAbsolutePath()).start();
            } else if (os.contains("win")) {
                new ProcessBuilder("explorer.exe", file.getAbsolutePath()).start();
            } else {
                new ProcessBuilder("xdg-open", file.getAbsolutePath()).start();
            }
        } catch (Exception e) {
            log.error("Failed to open file via system command: {}", file.getAbsolutePath(), e);
            ToastUtils.showToast(parent, "打开文件失败: " + e.getMessage());
        }
    }

    /**
     * 在文件管理器（访达/资源管理器）中高亮定位显示该文件或文件夹
     *
     * @param parent 提示 Toast 挂载组件
     * @param file   目标文件或目录
     */
    public static void revealInFileManager(Component parent, File file) {
        if (file == null) {
            ToastUtils.showToast(parent, "文件路径为空");
            return;
        }
        if (!file.exists()) {
            ToastUtils.showToast(parent, "本地文件或文件夹不存在: " + file.getName());
            return;
        }
        try {
            String os = System.getProperty("os.name", "").toLowerCase();
            if (os.contains("mac")) {
                new ProcessBuilder("open", "-R", file.getAbsolutePath()).start();
                return;
            } else if (os.contains("win")) {
                new ProcessBuilder("explorer.exe", "/select,", file.getAbsolutePath()).start();
                return;
            }
        } catch (Exception e) {
            log.warn("Reveal in file manager failed: {}, falling back to open parent", e.getMessage());
        }

        // Fallback: 打开其所在目录
        File parentDir = file.isDirectory() ? file : file.getParentFile();
        if (parentDir != null && parentDir.exists()) {
            openFileOrDirectory(parent, parentDir);
        } else {
            openFileOrDirectory(parent, file);
        }
    }
}
