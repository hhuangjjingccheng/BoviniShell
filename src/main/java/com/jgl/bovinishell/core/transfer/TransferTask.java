package com.jgl.bovinishell.core.transfer;

import java.io.File;
import java.util.Collections;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.atomic.AtomicLong;

/**
 * 文件传输任务领域模型 (TransferTask)
 * <p>
 * 支持 JDK 21 虚拟线程调度、精准字节级进度追踪、动态传输速率计算与即时取消控制。
 */
public class TransferTask {

    public enum Type {
        UPLOAD,
        DOWNLOAD
    }

    public enum Status {
        WAITING,
        RUNNING,
        COMPLETED,
        FAILED,
        CANCELLED
    }

    private final String id;
    private final String fileName;
    private final Type type;
    private final String localPath;
    private final String remotePath;
    private final boolean directory;
    private final List<TransferSubItem> subItems = new CopyOnWriteArrayList<>();
    private long totalBytes;
    private final AtomicLong transferredBytes = new AtomicLong(0L);
    private volatile double progress = 0.0; // 0.0 ~ 1.0
    private volatile Status status = Status.WAITING;
    private volatile String statusMessage = "";
    private volatile String errorMessage = "";
    private volatile double speedBytesPerSec = 0.0;
    private volatile boolean cancelRequested = false;
    private volatile Thread virtualThread;

    private final long createTime;
    private volatile long startTime = 0;
    private volatile long finishTime = 0;
    private volatile long lastCalcTime = 0;
    private volatile long lastCalcBytes = 0;

    public TransferTask(String fileName, Type type, String localPath, String remotePath, long totalBytes, boolean directory) {
        this.id = UUID.randomUUID().toString();
        this.fileName = fileName;
        this.type = type;
        this.localPath = localPath;
        this.remotePath = remotePath;
        this.totalBytes = totalBytes;
        this.directory = directory;
        this.createTime = System.currentTimeMillis();
    }

    public String getId() {
        return id;
    }

    public String getFileName() {
        return fileName;
    }

    public Type getType() {
        return type;
    }

    public String getLocalPath() {
        return localPath;
    }

    public String getRemotePath() {
        return remotePath;
    }

    public boolean isDirectory() {
        return directory;
    }

    public long getTotalBytes() {
        return totalBytes;
    }

    public void setTotalBytes(long totalBytes) {
        this.totalBytes = totalBytes;
    }

    public long getTransferredBytes() {
        return transferredBytes.get();
    }

    public double getProgress() {
        return progress;
    }

    public Status getStatus() {
        return status;
    }

    public void setStatus(Status status) {
        this.status = status;
    }

    public String getStatusMessage() {
        return statusMessage;
    }

    public void setStatusMessage(String statusMessage) {
        this.statusMessage = statusMessage;
    }

    public String getErrorMessage() {
        return errorMessage;
    }

    public double getSpeedBytesPerSec() {
        return speedBytesPerSec;
    }

    public boolean isCancelRequested() {
        return cancelRequested;
    }

    public void setVirtualThread(Thread thread) {
        this.virtualThread = thread;
    }

    public long getCreateTime() {
        return createTime;
    }

    public long getStartTime() {
        return startTime;
    }

    public long getFinishTime() {
        return finishTime;
    }

    /**
     * 标记任务启动
     */
    public void start() {
        this.status = Status.RUNNING;
        this.startTime = System.currentTimeMillis();
        this.lastCalcTime = this.startTime;
        this.lastCalcBytes = 0;
    }

    /**
     * 增量累计已传输字节并计算瞬时速率
     */
    public void addTransferredBytes(long deltaBytes) {
        long current = this.transferredBytes.addAndGet(deltaBytes);
        long now = System.currentTimeMillis();
        long timeDiff = now - lastCalcTime;
        if (timeDiff >= 400) { // 每 400ms 平滑刷新一次传输速度
            long bytesDiff = current - lastCalcBytes;
            this.speedBytesPerSec = (bytesDiff * 1000.0) / timeDiff;
            this.lastCalcTime = now;
            this.lastCalcBytes = current;
        }

        if (totalBytes > 0) {
            this.progress = Math.clamp((double) current / totalBytes, 0.0, 1.0);
        }
    }

    /**
     * 直接更新当前已传输绝对字节
     */
    public void updateProgress(long currentTransferred, long total) {
        this.transferredBytes.set(currentTransferred);
        if (total > 0) {
            this.totalBytes = total;
            this.progress = Math.clamp((double) currentTransferred / total, 0.0, 1.0);
        }
    }

    /**
     * 标记任务顺利完成
     */
    public void complete() {
        this.status = Status.COMPLETED;
        this.progress = 1.0;
        this.speedBytesPerSec = 0;
        this.finishTime = System.currentTimeMillis();
    }

    /**
     * 标记任务发生异常中断
     */
    public void fail(String error) {
        this.status = Status.FAILED;
        this.errorMessage = error != null ? error : "Unknown error";
        this.speedBytesPerSec = 0;
        this.finishTime = System.currentTimeMillis();
    }

    /**
     * 请求取消任务
     */
    public void cancel() {
        this.cancelRequested = true;
        this.status = Status.CANCELLED;
        this.speedBytesPerSec = 0;
        this.finishTime = System.currentTimeMillis();
        if (virtualThread != null && virtualThread.isAlive()) {
            virtualThread.interrupt();
        }
    }

    public boolean isDone() {
        return status == Status.COMPLETED || status == Status.FAILED || status == Status.CANCELLED;
    }

    public boolean isRunning() {
        return status == Status.RUNNING;
    }

    /**
     * 格式化文件尺寸输出
     */
    public static String formatSize(long size) {
        if (size <= 0) return "0 B";
        if (size < 1024) return size + " B";
        if (size < 1024 * 1024) return String.format("%.1f KB", size / 1024.0);
        if (size < 1024 * 1024 * 1024) return String.format("%.1f MB", size / (1024.0 * 1024));
        return String.format("%.2f GB", size / (1024.0 * 1024 * 1024));
    }

    /**
     * 格式化速率输出
     */
    public String getFormattedSpeed() {
        if (speedBytesPerSec <= 0 || !isRunning()) return "0 B/s";
        return formatSize((long) speedBytesPerSec) + "/s";
    }

    public String getFormattedTotalSize() {
        return formatSize(totalBytes);
    }

    public String getFormattedTransferredSize() {
        return formatSize(transferredBytes.get());
    }

    public int getPercent() {
        return (int) Math.round(progress * 100);
    }

    public void addSubItem(TransferSubItem item) {
        if (item != null) {
            subItems.add(item);
        }
    }

    public List<TransferSubItem> getSubItems() {
        return Collections.unmodifiableList(subItems);
    }

    public int getSubItemCount() {
        return subItems.size();
    }

    /**
     * 若当前任务为目录且子项尚未填充，自动扫描本地目录以补充完整的子项清单。
     */
    public void ensureSubItemsDiscovered() {
        if (!directory) return;
        if (!subItems.isEmpty()) return;
        if (localPath == null || localPath.isEmpty()) return;

        File localDir = new File(localPath);
        if (localDir.exists() && localDir.isDirectory()) {
            scanLocalDirRecursive(localDir, localDir.getAbsolutePath());
        }
    }

    private void scanLocalDirRecursive(File dir, String rootAbsPath) {
        File[] files = dir.listFiles();
        if (files == null) return;
        for (File f : files) {
            String relPath = f.getAbsolutePath().substring(rootAbsPath.length());
            if (relPath.startsWith(File.separator) || relPath.startsWith("/")) {
                relPath = relPath.substring(1);
            }
            TransferSubItem subItem = new TransferSubItem(
                    f.getName(),
                    relPath,
                    f.isDirectory(),
                    f.isDirectory() ? 0 : f.length()
            );
            if (isDone()) {
                subItem.setCompleted(status == Status.COMPLETED);
                subItem.setFailed(status == Status.FAILED);
            }
            subItems.add(subItem);
            if (f.isDirectory()) {
                scanLocalDirRecursive(f, rootAbsPath);
            }
        }
    }

    /**
     * 传输子项目模型 (TransferSubItem)
     * <p>
     * 专用于文件夹传输任务内部的子文件夹与子文件层级追踪。
     */
    public static class TransferSubItem {
        private final String name;
        private final String relativePath;
        private final boolean directory;
        private final long size;
        private volatile long transferredBytes;
        private volatile boolean completed;
        private volatile boolean failed;
        private volatile String errorMessage;

        public TransferSubItem(String name, String relativePath, boolean directory, long size) {
            this.name = name;
            this.relativePath = relativePath;
            this.directory = directory;
            this.size = size;
            this.transferredBytes = 0;
            this.completed = false;
            this.failed = false;
            this.errorMessage = "";
        }

        public String getName() {
            return name;
        }

        public String getRelativePath() {
            return relativePath;
        }

        public boolean isDirectory() {
            return directory;
        }

        public long getSize() {
            return size;
        }

        public String getFormattedSize() {
            if (directory) return "-";
            return TransferTask.formatSize(size);
        }

        public long getTransferredBytes() {
            return transferredBytes;
        }

        public void setTransferredBytes(long transferredBytes) {
            this.transferredBytes = transferredBytes;
        }

        public boolean isCompleted() {
            return completed;
        }

        public void setCompleted(boolean completed) {
            this.completed = completed;
            if (completed) {
                this.transferredBytes = size;
            }
        }

        public boolean isFailed() {
            return failed;
        }

        public void setFailed(boolean failed) {
            this.failed = failed;
        }

        public String getErrorMessage() {
            return errorMessage;
        }

        public void setErrorMessage(String errorMessage) {
            this.errorMessage = errorMessage;
        }
    }
}
