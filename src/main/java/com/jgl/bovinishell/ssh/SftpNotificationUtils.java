package com.jgl.bovinishell.ssh;

import com.jgl.bovinishell.core.EventBusManager;
import com.jgl.bovinishell.core.event.NewNotificationEvent;
import com.jgl.bovinishell.core.transfer.TransferTask;
import com.jgl.bovinishell.model.NotificationItem;

import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;

/**
 * SFTP 动作与通知中心联动工具类 (SftpNotificationUtils)
 * <p>
 * 将 SFTP 生命周期中的文件操作（上传、下载、重命名、移动、删除、新建、权限修改等）
 * 全量规范化构建为 NotificationItem 并发布至应用事件总线。
 */
public final class SftpNotificationUtils {
    private static final DateTimeFormatter TIME_FMT = DateTimeFormatter.ofPattern("yyyy/M/d HH:mm");

    private SftpNotificationUtils() {
    }

    private static void postNotification(String title, String subtitle, NotificationItem.NotificationType type) {
        NotificationItem item = new NotificationItem(
                title,
                subtitle,
                LocalDateTime.now().format(TIME_FMT),
                null,
                null,
                type
        );
        EventBusManager.post(new NewNotificationEvent(item));
    }

    public static void notifyUploadSuccess(TransferTask task) {
        if (task == null) return;
        String title = task.isDirectory() ? "SFTP 文件夹上传完成" : "SFTP 文件上传完成";
        String subtitle = String.format("成功上传 %s (%s) 到远程目录 %s",
                task.getFileName(), task.getFormattedTotalSize(), task.getRemotePath());
        postNotification(title, subtitle, NotificationItem.NotificationType.INFO);
    }

    public static void notifyUploadFailed(TransferTask task) {
        if (task == null) return;
        String title = task.isDirectory() ? "SFTP 文件夹上传失败" : "SFTP 文件上传失败";
        String err = task.getErrorMessage() == null || task.getErrorMessage().isEmpty()
                ? "未知错误" : task.getErrorMessage();
        String subtitle = String.format("上传 %s 失败: %s", task.getFileName(), err);
        postNotification(title, subtitle, NotificationItem.NotificationType.ERROR);
    }

    public static void notifyDownloadSuccess(TransferTask task) {
        if (task == null) return;
        String title = task.isDirectory() ? "SFTP 文件夹下载完成" : "SFTP 文件下载完成";
        String subtitle = String.format("成功下载 %s (%s) 到本地目录 %s",
                task.getFileName(), task.getFormattedTotalSize(), task.getLocalPath());
        postNotification(title, subtitle, NotificationItem.NotificationType.INFO);
    }

    public static void notifyDownloadFailed(TransferTask task) {
        if (task == null) return;
        String title = task.isDirectory() ? "SFTP 文件夹下载失败" : "SFTP 文件下载失败";
        String err = task.getErrorMessage() == null || task.getErrorMessage().isEmpty()
                ? "未知错误" : task.getErrorMessage();
        String subtitle = String.format("下载 %s 失败: %s", task.getFileName(), err);
        postNotification(title, subtitle, NotificationItem.NotificationType.ERROR);
    }

    public static void notifyRenameSuccess(String oldName, String newName) {
        postNotification("SFTP 重命名成功",
                String.format("已将 \"%s\" 重命名为 \"%s\"", oldName, newName),
                NotificationItem.NotificationType.INFO);
    }

    public static void notifyRenameFailed(String oldName, String newName, String error) {
        String err = error == null || error.isEmpty() ? "未知错误" : error;
        postNotification("SFTP 重命名失败",
                String.format("重命名 \"%s\" 为 \"%s\" 失败: %s", oldName, newName, err),
                NotificationItem.NotificationType.ERROR);
    }

    public static void notifyMoveSuccess(String itemName, String targetDir) {
        postNotification("SFTP 移动成功",
                String.format("已将 \"%s\" 移动至 \"%s\"", itemName, targetDir),
                NotificationItem.NotificationType.INFO);
    }

    public static void notifyMoveFailed(String itemName, String error) {
        String err = error == null || error.isEmpty() ? "未知错误" : error;
        postNotification("SFTP 移动失败",
                String.format("移动 \"%s\" 失败: %s", itemName, err),
                NotificationItem.NotificationType.ERROR);
    }

    public static void notifyDeleteSuccess(List<String> names) {
        if (names == null || names.isEmpty()) return;
        String summary = names.size() == 1
                ? "\"" + names.get(0) + "\""
                : names.size() + " 个项目 (" + String.join(", ", names) + ")";
        postNotification("SFTP 删除成功",
                String.format("已成功删除 %s", summary),
                NotificationItem.NotificationType.INFO);
    }

    public static void notifyDeleteFailed(List<String> names, String error) {
        String err = error == null || error.isEmpty() ? "未知错误" : error;
        String summary = (names != null && !names.isEmpty()) ? String.join(", ", names) : "选中项";
        postNotification("SFTP 删除失败",
                String.format("删除项目 [%s] 失败: %s", summary, err),
                NotificationItem.NotificationType.ERROR);
    }

    public static void notifyDeleteBatch(BatchDeleteResult result) {
        if (result == null || result.getTotalCount() == 0) return;

        if (result.isAllSuccess()) {
            notifyDeleteSuccess(result.getSucceededPaths());
        } else if (result.isAllFailed()) {
            if (!result.getFailedPaths().isEmpty()) {
                String firstError = result.getFailedPaths().values().stream().findFirst().orElse("操作失败");
                notifyDeleteFailed(new ArrayList<>(result.getFailedPaths().keySet()), firstError);
            } else if (result.getProtectedCount() > 0) {
                notifyDeleteFailed(new ArrayList<>(result.getProtectedPaths()), "系统保护路径禁止删除");
            } else {
                notifyDeleteFailed(List.of(), "操作失败");
            }
        } else {
            List<String> success = result.getSucceededPaths();
            Map<String, String> failed = result.getFailedPaths();
            int failedCount = failed.size() + result.getProtectedCount();
            String subtitle = String.format("已成功删除 %d 项，%d 项失败", success.size(), failedCount);
            if (!failed.isEmpty()) {
                Map.Entry<String, String> firstFail = failed.entrySet().iterator().next();
                subtitle += String.format(" (如 %s: %s)", firstFail.getKey(), firstFail.getValue());
            } else if (result.getProtectedCount() > 0) {
                subtitle += " (系统保护路径已被跳过)";
            }
            postNotification("SFTP 部分删除完成", subtitle, NotificationItem.NotificationType.WARNING);
        }
    }

    public static void notifyCreateFolderSuccess(String folderName, String parentDir) {
        postNotification("SFTP 新建文件夹成功",
                String.format("在目录 \"%s\" 下成功创建文件夹 \"%s\"", parentDir, folderName),
                NotificationItem.NotificationType.INFO);
    }

    public static void notifyCreateFolderFailed(String folderName, String error) {
        String err = error == null || error.isEmpty() ? "未知错误" : error;
        postNotification("SFTP 新建文件夹失败",
                String.format("创建文件夹 \"%s\" 失败: %s", folderName, err),
                NotificationItem.NotificationType.ERROR);
    }

    public static void notifyCreateFileSuccess(String fileName, String parentDir) {
        postNotification("SFTP 新建文件成功",
                String.format("在目录 \"%s\" 下成功创建文件 \"%s\"", parentDir, fileName),
                NotificationItem.NotificationType.INFO);
    }

    public static void notifyCreateFileFailed(String fileName, String error) {
        String err = error == null || error.isEmpty() ? "未知错误" : error;
        postNotification("SFTP 新建文件失败",
                String.format("创建文件 \"%s\" 失败: %s", fileName, err),
                NotificationItem.NotificationType.ERROR);
    }

    public static void notifyChmodSuccess(String itemName, String permString) {
        postNotification("SFTP 权限修改成功",
                String.format("已将 \"%s\" 的权限修改为 %s", itemName, permString),
                NotificationItem.NotificationType.INFO);
    }

    public static void notifyChmodFailed(String itemName, String error) {
        String err = error == null || error.isEmpty() ? "未知错误" : error;
        postNotification("SFTP 权限修改失败",
                String.format("修改 \"%s\" 权限失败: %s", itemName, err),
                NotificationItem.NotificationType.ERROR);
    }

    public static void notifyChmodBatch(BatchChmodResult result, List<String> itemNames, String permString) {
        if (result == null || result.totalCount() == 0) {
            return;
        }
        List<String> safeNames = itemNames != null ? itemNames : List.of();
        if (result.isAllSuccess()) {
            if (safeNames.size() == 1) {
                notifyChmodSuccess(safeNames.get(0), permString);
                return;
            }
            String summary = result.successCount() + " 个项目 (" + String.join(", ", safeNames) + ")";
            postNotification("SFTP 批量权限修改成功",
                    String.format("已将 %s 的权限修改为 %s", summary, permString),
                    NotificationItem.NotificationType.INFO);
        } else if (result.isAllFailed()) {
            String firstError = result.failedPaths().values().stream().findFirst().orElse("操作失败");
            if (safeNames.size() == 1) {
                notifyChmodFailed(safeNames.get(0), firstError);
                return;
            }
            String summary = !safeNames.isEmpty() ? String.join(", ", safeNames) : "选中项";
            postNotification("SFTP 批量权限修改失败",
                    String.format("修改 [%s] 权限失败: %s", summary, firstError),
                    NotificationItem.NotificationType.ERROR);
        } else {
            Map.Entry<String, String> firstFail = result.failedPaths().entrySet().iterator().next();
            String subtitle = String.format("已成功修改 %d 项权限为 %s，%d 项失败 (如 %s: %s)",
                    result.successCount(), permString, result.failureCount(),
                    firstFail.getKey(), firstFail.getValue());
            postNotification("SFTP 部分权限修改完成", subtitle, NotificationItem.NotificationType.WARNING);
        }
    }
}
