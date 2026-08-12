package com.jgl.bovinishell.ssh;

import com.jgl.bovinishell.config.I18nKeys;
import com.jgl.bovinishell.config.NotificationManager;
import com.jgl.bovinishell.core.progress.ProgressManager;
import com.jgl.bovinishell.core.progress.ProgressTask;
import com.jgl.bovinishell.utils.I18nUtils;
import javafx.application.Platform;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.io.File;
import java.util.List;
import java.util.stream.Collectors;

/**
 * 负责 SFTP 文件上传下载传输的管理，包括拖拽上传等逻辑。
 */
public class SftpTransferManager {

    private static final Logger log = LoggerFactory.getLogger(SftpTransferManager.class);
    
    private final SftpBrowserWidget widget;

    /**
     * 构造函数，初始化 SFTP 传输管理器。
     *
     * @param widget SFTP 浏览器 UI 挂件实例
     */
    public SftpTransferManager(SftpBrowserWidget widget) {
        this.widget = widget;
    }

    /**
     * 处理外部传入的一组文件（通常是拖拽或文件选择器选中的），并调用底层上传逻辑。
     * @param selectedFiles 要上传的本地文件列表
     */
    public void handleUpload(List<File> selectedFiles) {
        if (selectedFiles == null || selectedFiles.isEmpty()) return;
        SftpService sftpService = widget.getSftpService();
        if (sftpService == null) return;
        
        ProgressManager progressManager = ProgressManager.getInstance();
        long totalSize = 0;
        for (File file : selectedFiles) {
            if (file.isDirectory()) {
                totalSize += calculateLocalFolderSize(file);
            } else {
                totalSize += file.length();
            }
        }
        ProgressTask task = new ProgressTask(I18nUtils.getString(I18nKeys.SFTP_UPLOAD_FILE) + "...", totalSize);
        progressManager.registerTask(task);
        
        sftpService.uploadFiles(selectedFiles, widget.getCurrentPath(), task).thenRun(() -> {
            Platform.runLater(() -> {
                task.complete();
                String names = selectedFiles.stream().map(File::getName).collect(Collectors.joining(", "));
                NotificationManager.addInfo("Upload Success", "Uploaded: " + names);
                widget.refresh();
            });
        }).exceptionally(e -> {
            Platform.runLater(() -> {
                task.fail();
                log.error(I18nUtils.getString(I18nKeys.SFTP_MSG_UPLOAD_FAILED) + e.getMessage());
                NotificationManager.addError("Upload Failed", e.getMessage());
            });
            return null;
        });
    }

    /**
     * 递归计算本地文件夹包含的所有文件大小总和。
     *
     * @param directory 要计算大小的本地目录
     * @return 目录及其所有子文件大小的总和（字节数）
     */
    private long calculateLocalFolderSize(File directory) {
        long length = 0;
        File[] files = directory.listFiles();
        if (files != null) {
            for (File file : files) {
                if (file.isFile()) {
                    length += file.length();
                } else {
                    length += calculateLocalFolderSize(file);
                }
            }
        }
        return length;
    }
}
