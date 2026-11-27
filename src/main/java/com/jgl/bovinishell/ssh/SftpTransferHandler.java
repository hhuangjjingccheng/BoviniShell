package com.jgl.bovinishell.ssh;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import javax.swing.JComponent;
import javax.swing.JTable;
import javax.swing.TransferHandler;
import java.awt.Point;
import java.awt.datatransfer.DataFlavor;
import java.awt.datatransfer.Transferable;
import java.io.File;
import java.io.IOException;
import java.net.URI;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

/**
 * SFTP 拖拽传输处理器 (SftpTransferHandler)。
 * <p>
 * 统一实现：
 * 1. 拖入上传：从操作系统 (Finder / Explorer / 桌面) 拖拽文件或文件夹到表格/面板，支持上传到当前目录或悬停的目标文件夹；
 * 2. 拖出下载：从 SFTP 表格中选中文件或文件夹向外拖出，自动调度 JDK 21 虚拟线程下载至默认下载目录；
 * 3. 内部移动：在 SFTP 表格内将文件/文件夹拖拽至另一子文件夹行，执行远程重命名/移动。
 */
public class SftpTransferHandler extends TransferHandler {
    private static final Logger log = LoggerFactory.getLogger(SftpTransferHandler.class);

    private final SftpBrowserWidget widget;
    private final JTable fileTable;

    public SftpTransferHandler(SftpBrowserWidget widget, JTable fileTable) {
        this.widget = widget;
        this.fileTable = fileTable;
    }

    @Override
    public int getSourceActions(JComponent c) {
        if (c == fileTable) {
            return COPY_OR_MOVE;
        }
        return NONE;
    }

    @Override
    protected Transferable createTransferable(JComponent c) {
        if (c != fileTable) {
            return null;
        }
        int[] selectedRows = fileTable.getSelectedRows();
        if (selectedRows == null || selectedRows.length == 0) {
            return null;
        }

        List<SftpFileItem> items = new ArrayList<>();
        List<File> localFiles = new ArrayList<>();
        File downloadDir = SftpBrowserWidget.getDefaultDownloadDir();

        for (int row : selectedRows) {
            int modelRow = fileTable.convertRowIndexToModel(row);
            SftpFileItem item = widget.getFileItem(modelRow);
            if (item != null && !".".equals(item.getFilename()) && !"..".equals(item.getFilename())) {
                items.add(item);
                File localFile = new File(downloadDir, item.getFilename());
                ensureLocalPlaceholderFile(localFile, item.isDirectory());
                localFiles.add(localFile);
            }
        }

        if (items.isEmpty()) {
            return null;
        }

        // 立即触发后台虚拟线程下载，将远程内容平滑流式写入默认桌面下载目录
        widget.downloadFilesTo(items, downloadDir);

        return new SftpTransferable(widget.getCurrentPath(), items, localFiles);
    }

    @Override
    public boolean canImport(TransferSupport support) {
        if (!support.isDrop()) {
            return false;
        }
        boolean supported = support.isDataFlavorSupported(SftpTransferable.SFTP_ITEMS_FLAVOR)
                || support.isDataFlavorSupported(DataFlavor.javaFileListFlavor)
                || support.isDataFlavorSupported(DataFlavor.stringFlavor);
        if (!supported) {
            return false;
        }
        support.setShowDropLocation(true);
        return true;
    }

    @Override
    public boolean importData(TransferSupport support) {
        if (!canImport(support)) {
            return false;
        }
        Transferable t = support.getTransferable();

        // 1. 内部拖拽移动 (SFTP 内部文件拖入子文件夹)
        if (t.isDataFlavorSupported(SftpTransferable.SFTP_ITEMS_FLAVOR)) {
            try {
                SftpTransferable.SftpTransferData data = (SftpTransferable.SftpTransferData) t.getTransferData(SftpTransferable.SFTP_ITEMS_FLAVOR);
                return handleInternalMove(support, data);
            } catch (Exception e) {
                log.error("Failed to process internal SFTP move", e);
                return false;
            }
        }

        // 2. 外部操作系统拖拽文件/文件夹上传
        List<File> files = null;
        try {
            if (t.isDataFlavorSupported(DataFlavor.javaFileListFlavor)) {
                Object data = t.getTransferData(DataFlavor.javaFileListFlavor);
                if (data instanceof List<?> rawList) {
                    files = rawList.stream()
                            .filter(File.class::isInstance)
                            .map(File.class::cast)
                            .toList();
                }
            } else if (t.isDataFlavorSupported(DataFlavor.stringFlavor)) {
                files = parseFilesFromString((String) t.getTransferData(DataFlavor.stringFlavor));
            }
        } catch (Exception e) {
            log.error("Failed to extract files from drop event", e);
            return false;
        }

        if (files == null || files.isEmpty()) {
            return false;
        }

        String targetDirPath = widget.getCurrentPath();
        if (support.getComponent() == fileTable && support.getDropLocation() != null) {
            Point p = support.getDropLocation().getDropPoint();
            int row = fileTable.rowAtPoint(p);
            if (row >= 0 && row < fileTable.getRowCount()) {
                int modelRow = fileTable.convertRowIndexToModel(row);
                SftpFileItem item = widget.getFileItem(modelRow);
                if (item != null && item.isDirectory() && !".".equals(item.getFilename()) && !"..".equals(item.getFilename())) {
                    targetDirPath = widget.resolveRemotePath(widget.getCurrentPath(), item.getFilename());
                }
            }
        }

        widget.uploadFiles(files, targetDirPath);
        return true;
    }

    private boolean handleInternalMove(TransferSupport support, SftpTransferable.SftpTransferData data) {
        if (data == null || data.getItems().isEmpty() || support.getComponent() != fileTable) {
            return false;
        }
        if (support.getDropLocation() == null) {
            return false;
        }
        Point p = support.getDropLocation().getDropPoint();
        int row = fileTable.rowAtPoint(p);
        if (row < 0 || row >= fileTable.getRowCount()) {
            return false;
        }
        int modelRow = fileTable.convertRowIndexToModel(row);
        SftpFileItem targetFolder = widget.getFileItem(modelRow);
        if (targetFolder == null || !targetFolder.isDirectory() || ".".equals(targetFolder.getFilename()) || "..".equals(targetFolder.getFilename())) {
            return false;
        }

        String targetDirPath = widget.resolveRemotePath(widget.getCurrentPath(), targetFolder.getFilename());
        for (SftpFileItem item : data.getItems()) {
            if (item.getFilename().equals(targetFolder.getFilename())) {
                continue;
            }
            String oldPath = widget.resolveRemotePath(data.getSourceRemoteDir(), item.getFilename());
            String newPath = widget.resolveRemotePath(targetDirPath, item.getFilename());
            if (!oldPath.equals(newPath)) {
                widget.moveRemoteItem(oldPath, newPath);
            }
        }
        return true;
    }

    private void ensureLocalPlaceholderFile(File file, boolean isDirectory) {
        try {
            if (!file.exists()) {
                if (isDirectory) {
                    file.mkdirs();
                } else {
                    File parent = file.getParentFile();
                    if (parent != null) {
                        parent.mkdirs();
                    }
                    file.createNewFile();
                }
            }
        } catch (IOException e) {
            log.warn("Could not create local placeholder file for DnD: {}", file, e);
        }
    }

    private List<File> parseFilesFromString(String data) {
        if (data == null || data.trim().isEmpty()) {
            return Collections.emptyList();
        }
        List<File> list = new ArrayList<>();
        String[] lines = data.split("\\r?\\n");
        for (String line : lines) {
            line = line.trim();
            if (line.isEmpty()) continue;
            try {
                if (line.startsWith("file://")) {
                    list.add(new File(new URI(line)));
                } else if (line.startsWith("/")) {
                    list.add(new File(line));
                }
            } catch (Exception e) {
                log.trace("解析拖拽文件 URI 异常 [{}]: {}", line, e.getMessage());
            }
        }
        return list;
    }
}
