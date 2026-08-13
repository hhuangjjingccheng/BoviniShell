package com.jgl.bovinishell.core.progress;

import java.util.function.Consumer;

/**
 * 进度任务抽象类，用于跟踪长时间运行操作的进度。
 */
public abstract class ProgressTask {
    private final String description;
    private final long totalSize;
    private long completedSize = 0;
    private double progress = 0.0; // 0.0 到 1.0
    private String statusMessage = "";
    private boolean cancelled = false;
    private boolean completed = false;
    private Consumer<ProgressTask> onProgressListener;
    private Consumer<ProgressTask> onCompleteListener;
    private Consumer<ProgressTask> onCancelListener;

    public ProgressTask(String description) {
        this(description, -1);
    }

    public ProgressTask(String description, long totalSize) {
        this.description = description;
        this.totalSize = totalSize;
    }

    public String getDescription() {
        return description;
    }

    public long getTotalSize() {
        return totalSize;
    }

    public long getCompletedSize() {
        return completedSize;
    }

    public void setCompletedSize(long completedSize) {
        this.completedSize = completedSize;
        if (totalSize > 0) {
            this.progress = Math.max(0.0, Math.min(1.0, (double) completedSize / totalSize));
        }
        if (onProgressListener != null) {
            onProgressListener.accept(this);
        }
    }

    public double getProgress() {
        return progress;
    }

    public void setProgress(double progress) {
        this.progress = Math.max(0.0, Math.min(1.0, progress));
        if (onProgressListener != null) {
            onProgressListener.accept(this);
        }
    }

    public String getStatusMessage() {
        return statusMessage;
    }

    public void setStatusMessage(String statusMessage) {
        this.statusMessage = statusMessage;
        if (onProgressListener != null) {
            onProgressListener.accept(this);
        }
    }

    public boolean isCancelled() {
        return cancelled;
    }

    public void cancel() {
        this.cancelled = true;
        if (onCancelListener != null) {
            onCancelListener.accept(this);
        }
    }

    public boolean isCompleted() {
        return completed;
    }

    public void complete() {
        this.completed = true;
        this.progress = 1.0;
        if (onCompleteListener != null) {
            onCompleteListener.accept(this);
        }
    }

    public void setOnProgressListener(Consumer<ProgressTask> listener) {
        this.onProgressListener = listener;
    }

    public void setOnCompleteListener(Consumer<ProgressTask> listener) {
        this.onCompleteListener = listener;
    }

    public void setOnCancelListener(Consumer<ProgressTask> listener) {
        this.onCancelListener = listener;
    }

    /**
     * 执行任务的抽象方法，子类必须实现
     */
    public abstract void execute() throws Exception;
}