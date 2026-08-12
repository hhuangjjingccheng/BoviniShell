package com.jgl.bovinishell.ssh;

import com.jgl.bovinishell.config.I18nKeys;
import com.jgl.bovinishell.ui.dialog.PermissionDialog;
import com.jgl.bovinishell.utils.I18nUtils;
import javafx.application.Platform;
import javafx.scene.control.*;
import javafx.stage.DirectoryChooser;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.io.File;
import java.util.ArrayList;
import java.util.List;
import com.jgl.bovinishell.utils.ThemeUtils;
import com.jgl.bovinishell.core.progress.ProgressManager;
import com.jgl.bovinishell.core.progress.ProgressTask;
import java.util.stream.Collectors;
import com.jgl.bovinishell.config.NotificationManager;

/**
 * 提取自 SftpBrowserWidget，专门负责右键菜单的事件绑定与核心业务逻辑转发。
 * 包含新建、重命名、权限修改、下载与删除等基于 SFTP 的底层操作处理。
 */
public class SftpContextMenuHandler {
    private static final Logger log = LoggerFactory.getLogger(SftpContextMenuHandler.class);
    
    private final SftpBrowserWidget widget;
    
    /**
     * 构造一个新的 SftpContextMenuHandler 实例。
     * @param widget 关联的 SftpBrowserWidget 实例
     */
    public SftpContextMenuHandler(SftpBrowserWidget widget) {
        this.widget = widget;
    }

    /**
     * 绑定所有的上下文菜单事件。
     * @param contextMenu    右键菜单对象
     * @param fileTable      显示文件的表格视图
     * @param newFolderItem  新建文件夹菜单项
     * @param newFileItem    新建文件菜单项
     * @param menuSeparator  菜单分隔线
     * @param downloadItem   下载菜单项
     * @param editItem       编辑菜单项
     * @param renameItem     重命名菜单项
     * @param deleteItem     删除菜单项
     * @param permissionItem 修改权限菜单项
     */
    public void bindContextMenuEvents(ContextMenu contextMenu, TableView<SftpFileItem> fileTable,
                                      MenuItem newFolderItem, MenuItem newFileItem, SeparatorMenuItem menuSeparator,
                                      MenuItem downloadItem, MenuItem editItem, MenuItem renameItem,
                                      MenuItem deleteItem, MenuItem permissionItem) {
                                          
        // 动态控制右键菜单项的可见性：根据是否选中了具体的行、选中行是否是文件夹来进行动态过滤
        contextMenu.setOnShowing(e -> {
            SftpFileItem selected = fileTable.getSelectionModel().getSelectedItem();
            boolean hasSelection = selected != null;
            
            // 空白处右键：仅展示纯功能性选项
            newFolderItem.setVisible(!hasSelection);
            newFileItem.setVisible(!hasSelection);
            
            // 实体文件/文件夹右键：展示具有针对性的操作项
            downloadItem.setVisible(hasSelection);
            editItem.setVisible(hasSelection && !selected.isDirectory());
            renameItem.setVisible(hasSelection);
            deleteItem.setVisible(hasSelection);
            permissionItem.setVisible(hasSelection);
            
            menuSeparator.setVisible(hasSelection);
        });

        // 新建文件夹操作
        newFolderItem.setOnAction(e -> {
            TextInputDialog dialog = new TextInputDialog();
            ThemeUtils.applyCurrentTheme(dialog);
            dialog.setTitle(I18nUtils.getString(I18nKeys.SFTP_MENU_NEW_FOLDER));
            dialog.setHeaderText(null);
            dialog.setContentText(I18nUtils.getString(I18nKeys.SFTP_DIALOG_NEW_FOLDER));
            dialog.showAndWait().ifPresent(widget::createFolder);
        });

        // 新建文件操作
        newFileItem.setOnAction(e -> {
            TextInputDialog dialog = new TextInputDialog();
            ThemeUtils.applyCurrentTheme(dialog);
            dialog.setTitle(I18nUtils.getString(I18nKeys.SFTP_MENU_NEW_FILE));
            dialog.setHeaderText(null);
            dialog.setContentText(I18nUtils.getString(I18nKeys.SFTP_DIALOG_NEW_FILE));
            dialog.showAndWait().ifPresent(widget::createFile);
        });

        // 下载文件/文件夹操作
        downloadItem.setOnAction(e -> {
            SftpService sftpService = widget.getSftpService();
            if (sftpService == null) return;
            List<SftpFileItem> selectedItems = new ArrayList<>(fileTable.getSelectionModel().getSelectedItems());
            if (!selectedItems.isEmpty()) {
                DirectoryChooser chooser = new DirectoryChooser();
                chooser.setTitle(I18nUtils.getString(I18nKeys.SFTP_DIALOG_SAVE_DIR));
                File dir = chooser.showDialog(widget.getScene().getWindow());
                if (dir != null) {
                    ProgressManager progressManager = ProgressManager.getInstance();
                    long totalSize = selectedItems.stream().mapToLong(SftpFileItem::getSize).sum();
                    ProgressTask task = new ProgressTask(I18nUtils.getString(I18nKeys.SFTP_MENU_DOWNLOAD) + "...", totalSize);
                    progressManager.registerTask(task);
                    
                    sftpService.downloadFiles(selectedItems, widget.getCurrentPath(), dir, task).thenRun(() -> {
                        Platform.runLater(() -> {
                            task.complete();
                            String names = selectedItems.stream().map(SftpFileItem::getFilename).collect(Collectors.joining(", "));
                            log.info(I18nUtils.getString(I18nKeys.SFTP_MSG_DOWNLOAD_SUCCESS_PREFIX) + dir.getAbsolutePath());
                            NotificationManager.addInfo("Download Success", "Downloaded: " + names + " to " + dir.getName());
                        });
                    }).exceptionally(ex -> {
                        Platform.runLater(() -> {
                            task.fail();
                            log.error(I18nUtils.getString(I18nKeys.SFTP_MSG_DOWNLOAD_FAIL_PREFIX) + ex.getMessage());
                            NotificationManager.addError("Download Failed", ex.getMessage());
                        });
                        return null;
                    });
                }
            }
        });

        // 编辑文件操作（调起上层注册的 Callback）
        editItem.setOnAction(e -> {
            SftpFileItem selected = fileTable.getSelectionModel().getSelectedItem();
            if (selected != null && !selected.isDirectory()) {
                widget.requestEdit(selected);
            }
        });

        // 重命名操作
        renameItem.setOnAction(e -> {
            SftpFileItem selected = fileTable.getSelectionModel().getSelectedItem();
            if (selected != null) {
                // 回显当前的文件名以方便局部修改
                TextInputDialog dialog = new TextInputDialog(selected.getFilename());
                ThemeUtils.applyCurrentTheme(dialog);
                dialog.setTitle(I18nUtils.getString(I18nKeys.SFTP_MENU_RENAME));
                dialog.setHeaderText(null);
                dialog.setContentText(I18nUtils.getString(I18nKeys.SFTP_DIALOG_RENAME));
                dialog.showAndWait().ifPresent(newName -> widget.renameFile(selected.getFilename(), newName));
            }
        });

        // 删除操作
        deleteItem.setOnAction(e -> {
            SftpFileItem selected = fileTable.getSelectionModel().getSelectedItem();
            if (selected != null) {
                String filename = selected.getFilename();
                boolean isDir = selected.isDirectory();
                String currentPath = widget.getCurrentPath();
                String tempPath = currentPath + (currentPath.endsWith("/") ? "" : "/") + filename;
                if (currentPath.equals("/")) {
                    tempPath = "/" + filename;
                }
                final String targetPath = tempPath;
                String cmd = isDir ? ("rm -rf \"" + targetPath + "\"") : ("rm \"" + targetPath + "\"");
                
                Alert confirm = new Alert(Alert.AlertType.CONFIRMATION);
                ThemeUtils.applyCurrentTheme(confirm);
                confirm.setTitle(I18nUtils.getString(I18nKeys.SFTP_DIALOG_DELETE_TITLE));
                confirm.setHeaderText(I18nUtils.getString(I18nKeys.SFTP_DIALOG_DELETE_HEADER));
                confirm.setContentText(String.format(I18nUtils.getString(I18nKeys.SFTP_DIALOG_DELETE_CONTENT), cmd));
                
                confirm.showAndWait().ifPresent(response -> {
                    if (response == ButtonType.OK) {
                        SftpService sftpService = widget.getSftpService();
                        if (sftpService != null) {
                            sftpService.delete(targetPath).thenRun(() -> {
                                Platform.runLater(() -> {
                                    widget.refresh();
                                    NotificationManager.addInfo("Delete Success", "Deleted: " + filename);
                                });
                            }).exceptionally(ex -> {
                                Platform.runLater(() -> {
                                    log.error("Delete failed: " + ex.getMessage());
                                    NotificationManager.addError("Delete Failed", ex.getMessage());
                                });
                                return null;
                            });
                        }
                    }
                });
            }
        });

        // 修改权限操作
        permissionItem.setOnAction(e -> {
            SftpFileItem selected = fileTable.getSelectionModel().getSelectedItem();
            if (selected != null) {
                int perms = selected.getPermissions() & 0777;
                boolean isDir = selected.isDirectory();
                
                PermissionDialog dialog = new PermissionDialog(
                        widget.getScene().getWindow(), selected.getFilename(), perms, isDir);
                        
                dialog.showAndWait().ifPresent(result -> {
                    widget.changePermissions(selected.getFilename(), result, isDir);
                });
            }
        });
    }
}
