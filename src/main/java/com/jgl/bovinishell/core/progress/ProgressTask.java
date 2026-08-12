package com.jgl.bovinishell.core.progress;

import javafx.application.Platform;
import javafx.beans.property.*;
import javafx.collections.FXCollections;
import javafx.collections.ObservableList;

import java.util.UUID;
import java.util.concurrent.atomic.AtomicBoolean;

/**
 * 进度任务类，用于表示和追踪一个后台操作的进度状态。
 */
public class ProgressTask {
    private final String taskId;
    private final StringProperty title = new SimpleStringProperty();
    private final LongProperty totalBytes = new SimpleLongProperty(0);
    private final LongProperty currentBytes = new SimpleLongProperty(0);
    private final DoubleProperty progress = new SimpleDoubleProperty(0.0);
    private final ObjectProperty<TaskStatus> status = new SimpleObjectProperty<>(TaskStatus.RUNNING);
    
    private final AtomicBoolean cancelled = new AtomicBoolean(false);
    private Runnable onCancelAction;
    
    private final ObservableList<ProgressTask> subTasks = FXCollections.observableArrayList();
    private ProgressTask parentTask;

    /**
     * 任务状态枚举。
     */
    public enum TaskStatus {
        RUNNING, DONE, FAILED, CANCELLED
    }

    /**
     * 构造一个新的进度任务。
     *
     * @param title      任务标题
     * @param totalBytes 任务总字节数（如果未知可传 -1）
     */
    public ProgressTask(String title, long totalBytes) {
        this.taskId = UUID.randomUUID().toString();
        this.title.set(title);
        this.totalBytes.set(totalBytes);
    }

    /**
     * 获取任务的唯一标识 ID。
     *
     * @return 任务 ID 字符串
     */
    public String getTaskId() { return taskId; }
    
    /**
     * 获取当前任务的子任务列表。
     *
     * @return 子任务列表
     */
    public ObservableList<ProgressTask> getSubTasks() { return subTasks; }

    /**
     * 设置当前任务的父任务。
     *
     * @param parent 父任务
     */
    public void setParentTask(ProgressTask parent) { this.parentTask = parent; }

    /**
     * 获取当前任务的父任务。
     *
     * @return 父任务
     */
    public ProgressTask getParentTask() { return parentTask; }
    
    public String getTitle() { return title.get(); }
    public StringProperty titleProperty() { return title; }

    public long getCurrentBytes() { return currentBytes.get(); }
    public LongProperty currentBytesProperty() { return currentBytes; }

    public long getTotalBytes() { return totalBytes.get(); }
    public LongProperty totalBytesProperty() { return totalBytes; }

    public double getProgress() { return progress.get(); }
    public DoubleProperty progressProperty() { return progress; }

    public TaskStatus getStatus() { return status.get(); }
    public ObjectProperty<TaskStatus> statusProperty() { return status; }
    
    /**
     * 检查任务是否已被取消。
     *
     * @return 如果任务被取消则返回 true，否则返回 false
     */
    public boolean isCancelled() {
        return cancelled.get();
    }

    /**
     * 更新当前任务的进度。
     *
     * @param bytesRead 已经读取的字节数
     */
    public void updateProgress(long bytesRead) {
        Platform.runLater(() -> {
            currentBytes.set(bytesRead);
            if (totalBytes.get() > 0) {
                double p = (double) bytesRead / totalBytes.get();
                progress.set(Math.min(1.0, Math.max(0.0, p)));
            } else {
                progress.set(-1.0);
            }
        });
    }
    
    /**
     * 增加当前任务的进度，并同步更新父任务的进度。
     *
     * @param bytesAdded 新增的字节数
     */
    public void addProgress(long bytesAdded) {
        Platform.runLater(() -> {
            long newCurrent = currentBytes.get() + bytesAdded;
            currentBytes.set(newCurrent);
            long total = totalBytes.get();
            if (total > 0) {
                double p = (double) newCurrent / total;
                progress.set(Math.min(1.0, Math.max(0.0, p)));
            } else {
                progress.set(-1.0);
            }
        });
        // 向上冒泡进度更新
        if (parentTask != null) {
            parentTask.addProgress(bytesAdded);
        }
    }

    /**
     * 增加当前任务的总字节数，并同步更新父任务的总字节数。
     *
     * @param bytesAdded 新增的总字节数
     */
    public void addTotalBytes(long bytesAdded) {
        if (bytesAdded <= 0) return;
        Platform.runLater(() -> {
            long newTotal = totalBytes.get() + bytesAdded;
            totalBytes.set(newTotal);
            if (newTotal > 0) {
                double p = (double) currentBytes.get() / newTotal;
                progress.set(Math.min(1.0, Math.max(0.0, p)));
            }
        });
        // 向上冒泡总字节数更新
        if (parentTask != null) {
            parentTask.addTotalBytes(bytesAdded);
        }
    }

    /**
     * 将任务标记为完成状态。
     */
    public void complete() {
        Platform.runLater(() -> {
            progress.set(1.0);
            status.set(TaskStatus.DONE);
        });
    }

    /**
     * 将任务标记为失败状态。
     */
    public void fail() {
        Platform.runLater(() -> {
            status.set(TaskStatus.FAILED);
        });
    }

    /**
     * 设置取消任务时的回调动作。
     *
     * @param onCancelAction 取消时执行的 Runnable 动作
     */
    public void setOnCancel(Runnable onCancelAction) {
        this.onCancelAction = onCancelAction;
    }

    /**
     * 取消当前任务。
     */
    public void cancel() {
        if (cancelled.compareAndSet(false, true)) {
            Platform.runLater(() -> status.set(TaskStatus.CANCELLED));
            if (onCancelAction != null) {
                onCancelAction.run();
            }
        }
    }
}
