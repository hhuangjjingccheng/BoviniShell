package com.jgl.bovinishell.core.transfer;

import com.jgl.bovinishell.core.AppExecutors;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import javax.swing.SwingUtilities;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Semaphore;
import java.util.concurrent.locks.ReentrantLock;

/**
 * 全局文件传输调度管理器 (TransferManager)
 * <p>
 * 核心特性：
 * 1. 纯 JDK 21 虚拟线程技术执行网络 IO 与文件流传输；
 * 2. 队列容量严格限制为最多 10 个任务（超出自动淘汰最早的已完成任务）；
 * 3. 信号量限制并发通道数（默认 4 个并发），排队任务平滑过渡；
 * 4. 实时计算全局总进行指标，支撑底栏与展开浮窗联动。
 */
public class TransferManager {
    private static final Logger log = LoggerFactory.getLogger(TransferManager.class);
    private static final TransferManager INSTANCE = new TransferManager();
    public static final int MAX_TASKS = 10;
    private static final int DEFAULT_MAX_CONCURRENT_CHANNELS = 4;

    private final List<TransferTask> taskList = new CopyOnWriteArrayList<>();
    private final ReentrantLock taskListLock = new ReentrantLock();
    private final List<TransferListener> listeners = new CopyOnWriteArrayList<>();
    private final Semaphore channelSemaphore = new Semaphore(DEFAULT_MAX_CONCURRENT_CHANNELS, true);

    private TransferManager() {
    }

    public static TransferManager getInstance() {
        return INSTANCE;
    }

    /**
     * 注册并提交一个传输任务到 JDK 21 虚拟线程池
     *
     * @param task       传输任务
     * @param runnableIO 具体的网络 IO 逻辑闭包
     */
    public void submitTask(TransferTask task, TransferRunnable runnableIO) {
        taskListLock.lock();
        try {
            // 严格控制最多只展示/保留 10 个任务
            if (taskList.size() >= MAX_TASKS) {
                // 优先寻找并移除最早的一个已结束任务
                int removeIdx = -1;
                for (int i = taskList.size() - 1; i >= 0; i--) {
                    if (taskList.get(i).isDone()) {
                        removeIdx = i;
                        break;
                    }
                }
                if (removeIdx >= 0) {
                    TransferTask removed = taskList.remove(removeIdx);
                    notifyTaskRemoved(removed);
                } else {
                    // 若全部都在运行中，淘汰最底部的条目以保证至多 10 条
                    TransferTask removed = taskList.remove(taskList.size() - 1);
                    notifyTaskRemoved(removed);
                }
            }
            // 新任务置顶插入
            taskList.add(0, task);
        } finally {
            taskListLock.unlock();
        }

        notifyTaskAdded(task);
        notifyOverallProgressChanged();

        // 使用 JDK 21 虚拟线程执行 IO 任务
        ExecutorService vtExecutor = AppExecutors.virtualExecutor();
        vtExecutor.submit(() -> {
            task.setVirtualThread(Thread.currentThread());
            boolean acquired = false;
            try {
                // 等待并发信号量配额
                channelSemaphore.acquire();
                acquired = true;

                if (task.isCancelRequested()) {
                    task.cancel();
                    notifyTaskUpdated(task);
                    return;
                }

                task.start();
                notifyTaskUpdated(task);
                notifyOverallProgressChanged();

                // 执行具体 SFTP 流读写
                runnableIO.run(task);

                if (!task.isCancelRequested()) {
                    if (task.getStatus() == TransferTask.Status.RUNNING) {
                        task.complete();
                    }
                    if (task.getStatus() == TransferTask.Status.COMPLETED) {
                        if (task.getType() == TransferTask.Type.UPLOAD) {
                            com.jgl.bovinishell.ssh.SftpNotificationUtils.notifyUploadSuccess(task);
                        } else {
                            com.jgl.bovinishell.ssh.SftpNotificationUtils.notifyDownloadSuccess(task);
                        }
                    } else if (task.getStatus() == TransferTask.Status.FAILED) {
                        if (task.getType() == TransferTask.Type.UPLOAD) {
                            com.jgl.bovinishell.ssh.SftpNotificationUtils.notifyUploadFailed(task);
                        } else {
                            com.jgl.bovinishell.ssh.SftpNotificationUtils.notifyDownloadFailed(task);
                        }
                    }
                }
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
                if (task.isCancelRequested()) {
                    task.cancel();
                } else {
                    task.fail("Transfer interrupted");
                    if (task.getType() == TransferTask.Type.UPLOAD) {
                        com.jgl.bovinishell.ssh.SftpNotificationUtils.notifyUploadFailed(task);
                    } else {
                        com.jgl.bovinishell.ssh.SftpNotificationUtils.notifyDownloadFailed(task);
                    }
                }
            } catch (Exception e) {
                log.error("Transfer failed for task: {}", task.getFileName(), e);
                task.fail(e.getMessage() != null ? e.getMessage() : e.getClass().getSimpleName());
                if (task.getType() == TransferTask.Type.UPLOAD) {
                    com.jgl.bovinishell.ssh.SftpNotificationUtils.notifyUploadFailed(task);
                } else {
                    com.jgl.bovinishell.ssh.SftpNotificationUtils.notifyDownloadFailed(task);
                }
            } finally {
                if (acquired) {
                    channelSemaphore.release();
                }
                notifyTaskUpdated(task);
                notifyOverallProgressChanged();
            }
        });
    }

    /**
     * 汇报任务进度更新
     */
    public void reportTaskProgress(TransferTask task) {
        notifyTaskUpdated(task);
        notifyOverallProgressChanged();
    }

    /**
     * 取消指定任务
     */
    public void cancelTask(TransferTask task) {
        if (task != null && !task.isDone()) {
            task.cancel();
            notifyTaskUpdated(task);
            notifyOverallProgressChanged();
        }
    }

    /**
     * 清空所有已完成/已失败/已取消的任务
     */
    public void clearCompleted() {
        clearCompleted(null);
    }

    /**
     * 清空指定类型（上传或下载）所有已完成/已失败/已取消的任务
     *
     * @param type 任务类型，若为 null 则清空所有
     */
    public void clearCompleted(TransferTask.Type type) {
        taskListLock.lock();
        try {
            List<TransferTask> toRemove = new ArrayList<>();
            for (TransferTask t : taskList) {
                if (t.isDone() && (type == null || t.getType() == type)) {
                    toRemove.add(t);
                }
            }
            for (TransferTask t : toRemove) {
                taskList.remove(t);
                notifyTaskRemoved(t);
            }
        } finally {
            taskListLock.unlock();
        }
        notifyOverallProgressChanged();
    }

    /**
     * 取消所有正在排队或正在运行的任务
     */
    public void cancelAll() {
        for (TransferTask task : taskList) {
            if (!task.isDone()) {
                task.cancel();
                notifyTaskUpdated(task);
            }
        }
        notifyOverallProgressChanged();
    }

    /**
     * 获取所有当前展示的任务列表（只读不可变副本，最多 10 个）
     */
    public List<TransferTask> getTasks() {
        return Collections.unmodifiableList(new ArrayList<>(taskList));
    }

    /**
     * 获取当前任务总数
     */
    public int getTaskCount() {
        return taskList.size();
    }

    /**
     * 计算全局总体进度
     */
    public OverallProgress calculateOverallProgress() {
        int runningCount = 0;
        int completedCount = 0;
        int failedCount = 0;
        int totalCount = taskList.size();
        long totalBytes = 0;
        long transferredBytes = 0;
        int activeUploadCount = 0;
        int activeDownloadCount = 0;
        int completedUploadCount = 0;
        int completedDownloadCount = 0;

        for (TransferTask t : taskList) {
            if (t.getStatus() == TransferTask.Status.RUNNING || t.getStatus() == TransferTask.Status.WAITING) {
                runningCount++;
                if (t.getType() == TransferTask.Type.UPLOAD) {
                    activeUploadCount++;
                } else {
                    activeDownloadCount++;
                }
                totalBytes += Math.max(0, t.getTotalBytes());
                transferredBytes += Math.max(0, t.getTransferredBytes());
            } else if (t.getStatus() == TransferTask.Status.COMPLETED) {
                completedCount++;
                if (t.getType() == TransferTask.Type.UPLOAD) {
                    completedUploadCount++;
                } else {
                    completedDownloadCount++;
                }
            } else if (t.getStatus() == TransferTask.Status.FAILED || t.getStatus() == TransferTask.Status.CANCELLED) {
                failedCount++;
            }
        }

        int percent = 0;
        if (runningCount > 0) {
            if (totalBytes > 0) {
                percent = (int) Math.clamp((transferredBytes * 100) / totalBytes, 0, 100);
            } else {
                // 如果文件大小均未知，以平均进度计算
                double sumProgress = 0;
                for (TransferTask t : taskList) {
                    if (t.getStatus() == TransferTask.Status.RUNNING || t.getStatus() == TransferTask.Status.WAITING) {
                        sumProgress += t.getProgress();
                    }
                }
                percent = (int) Math.round((sumProgress / runningCount) * 100);
            }
        } else if (totalCount > 0 && completedCount == totalCount) {
            percent = 100;
        }

        boolean hasActive = runningCount > 0;
        return new OverallProgress(percent, runningCount, completedCount, failedCount, totalCount, hasActive,
                activeUploadCount, activeDownloadCount, completedUploadCount, completedDownloadCount);
    }

    public void addListener(TransferListener listener) {
        listeners.add(listener);
    }

    public void removeListener(TransferListener listener) {
        listeners.remove(listener);
    }

    private void notifyTaskAdded(TransferTask task) {
        for (TransferListener l : listeners) {
            SwingUtilities.invokeLater(() -> l.onTaskAdded(task));
        }
    }

    private void notifyTaskUpdated(TransferTask task) {
        for (TransferListener l : listeners) {
            SwingUtilities.invokeLater(() -> l.onTaskUpdated(task));
        }
    }

    private void notifyTaskRemoved(TransferTask task) {
        for (TransferListener l : listeners) {
            SwingUtilities.invokeLater(() -> l.onTaskRemoved(task));
        }
    }

    private void notifyOverallProgressChanged() {
        OverallProgress overall = calculateOverallProgress();
        for (TransferListener l : listeners) {
            SwingUtilities.invokeLater(() -> l.onOverallProgressChanged(overall));
        }
    }

    @FunctionalInterface
    public interface TransferRunnable {
        void run(TransferTask task) throws Exception;
    }

    public interface TransferListener {
        default void onTaskAdded(TransferTask task) {}
        default void onTaskUpdated(TransferTask task) {}
        default void onTaskRemoved(TransferTask task) {}
        default void onOverallProgressChanged(OverallProgress progress) {}
    }

    public static class OverallProgress {
        private final int percent;
        private final int runningCount;
        private final int completedCount;
        private final int failedCount;
        private final int totalCount;
        private final boolean hasActive;
        private final int activeUploadCount;
        private final int activeDownloadCount;
        private final int completedUploadCount;
        private final int completedDownloadCount;

        public OverallProgress(int percent, int runningCount, int completedCount, int failedCount, int totalCount, boolean hasActive) {
            this(percent, runningCount, completedCount, failedCount, totalCount, hasActive, 0, 0, 0, 0);
        }

        public OverallProgress(int percent, int runningCount, int completedCount, int failedCount, int totalCount, boolean hasActive,
                               int activeUploadCount, int activeDownloadCount, int completedUploadCount, int completedDownloadCount) {
            this.percent = percent;
            this.runningCount = runningCount;
            this.completedCount = completedCount;
            this.failedCount = failedCount;
            this.totalCount = totalCount;
            this.hasActive = hasActive;
            this.activeUploadCount = activeUploadCount;
            this.activeDownloadCount = activeDownloadCount;
            this.completedUploadCount = completedUploadCount;
            this.completedDownloadCount = completedDownloadCount;
        }

        public boolean isUpload() {
            if (hasActive) {
                return activeUploadCount >= activeDownloadCount;
            }
            return completedUploadCount >= completedDownloadCount;
        }

        public int getActiveUploadCount() {
            return activeUploadCount;
        }

        public int getActiveDownloadCount() {
            return activeDownloadCount;
        }

        public int getCompletedUploadCount() {
            return completedUploadCount;
        }

        public int getCompletedDownloadCount() {
            return completedDownloadCount;
        }

        public int getPercent() {
            return percent;
        }

        public int getRunningCount() {
            return runningCount;
        }

        public int getCompletedCount() {
            return completedCount;
        }

        public int getFailedCount() {
            return failedCount;
        }

        public int getTotalCount() {
            return totalCount;
        }

        public boolean hasActive() {
            return hasActive;
        }
    }
}
