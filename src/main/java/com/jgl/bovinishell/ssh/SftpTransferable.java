package com.jgl.bovinishell.ssh;

import java.awt.datatransfer.DataFlavor;
import java.awt.datatransfer.Transferable;
import java.awt.datatransfer.UnsupportedFlavorException;
import java.io.File;
import java.io.Serializable;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

/**
 * SFTP 拖拽传输载体模型 (SftpTransferable)。
 * <p>
 * 同时支持：
 * 1. SFTP 内部条目数据契约 (用于在 SFTP 目录间拖拽移动)；
 * 2. 操作系统文件列表协议 (javaFileListFlavor，用于向桌面/外部资源管理器拖出下载)；
 * 3. 文本路径契约 (stringFlavor，用于拖拽到终端等文本组件)。
 */
public class SftpTransferable implements Transferable, Serializable {
    private static final long serialVersionUID = 1L;

    public static final DataFlavor SFTP_ITEMS_FLAVOR = new DataFlavor(SftpTransferData.class, "SftpTransferData");

    private final SftpTransferData data;
    private final List<File> localFiles;

    public SftpTransferable(String sourceRemoteDir, List<SftpFileItem> items, List<File> localFiles) {
        this.data = new SftpTransferData(sourceRemoteDir, items);
        this.localFiles = localFiles != null ? new ArrayList<>(localFiles) : Collections.emptyList();
    }

    @Override
    public DataFlavor[] getTransferDataFlavors() {
        return new DataFlavor[]{
                SFTP_ITEMS_FLAVOR,
                DataFlavor.javaFileListFlavor,
                DataFlavor.stringFlavor
        };
    }

    @Override
    public boolean isDataFlavorSupported(DataFlavor flavor) {
        return SFTP_ITEMS_FLAVOR.equals(flavor)
                || DataFlavor.javaFileListFlavor.equals(flavor)
                || DataFlavor.stringFlavor.equals(flavor);
    }

    @Override
    public Object getTransferData(DataFlavor flavor) throws UnsupportedFlavorException {
        if (SFTP_ITEMS_FLAVOR.equals(flavor)) {
            return data;
        } else if (DataFlavor.javaFileListFlavor.equals(flavor)) {
            return localFiles;
        } else if (DataFlavor.stringFlavor.equals(flavor)) {
            StringBuilder sb = new StringBuilder();
            for (File f : localFiles) {
                if (!sb.isEmpty()) {
                    sb.append(System.lineSeparator());
                }
                sb.append(f.getAbsolutePath());
            }
            return sb.toString();
        }
        throw new UnsupportedFlavorException(flavor);
    }

    public SftpTransferData getData() {
        return data;
    }

    public List<File> getLocalFiles() {
        return localFiles;
    }

    /**
     * SFTP 内部拖拽传输元数据
     */
    public static class SftpTransferData implements Serializable {
        private static final long serialVersionUID = 1L;

        private final String sourceRemoteDir;
        private final List<SftpFileItem> items;

        public SftpTransferData(String sourceRemoteDir, List<SftpFileItem> items) {
            this.sourceRemoteDir = sourceRemoteDir;
            this.items = items != null ? new ArrayList<>(items) : Collections.emptyList();
        }

        public String getSourceRemoteDir() {
            return sourceRemoteDir;
        }

        public List<SftpFileItem> getItems() {
            return items;
        }
    }
}
