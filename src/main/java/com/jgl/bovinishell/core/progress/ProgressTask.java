package com.jgl.bovinishell.core.progress;

import javafx.application.Platform;
import javafx.beans.property.*;

import java.util.UUID;
import java.util.concurrent.atomic.AtomicBoolean;

public class ProgressTask {
    private final String taskId;
    private final StringProperty title = new SimpleStringProperty();
    private final LongProperty totalBytes = new SimpleLongProperty(0);
    private final LongProperty currentBytes = new SimpleLongProperty(0);
    private final DoubleProperty progress = new SimpleDoubleProperty(0.0);
    private final ObjectProperty<TaskStatus> status = new SimpleObjectProperty<>(TaskStatus.RUNNING);
    
    private final AtomicBoolean cancelled = new AtomicBoolean(false);
    private Runnable onCancelAction;
    
    private final javafx.collections.ObservableList<ProgressTask> subTasks = javafx.collections.FXCollections.observableArrayList();
    private ProgressTask parentTask;

    public enum TaskStatus {
        RUNNING, DONE, FAILED, CANCELLED
    }

    public ProgressTask(String title, long totalBytes) {
        this.taskId = UUID.randomUUID().toString();
        this.title.set(title);
        this.totalBytes.set(totalBytes);
    }

    public String getTaskId() { return taskId; }
    
    public javafx.collections.ObservableList<ProgressTask> getSubTasks() { return subTasks; }
    public void setParentTask(ProgressTask parent) { this.parentTask = parent; }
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
    
    public boolean isCancelled() {
        return cancelled.get();
    }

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
        if (parentTask != null) {
            parentTask.addProgress(bytesAdded);
        }
    }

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
        if (parentTask != null) {
            parentTask.addTotalBytes(bytesAdded);
        }
    }

    public void complete() {
        Platform.runLater(() -> {
            progress.set(1.0);
            status.set(TaskStatus.DONE);
        });
    }

    public void fail() {
        Platform.runLater(() -> {
            status.set(TaskStatus.FAILED);
        });
    }

    public void setOnCancel(Runnable onCancelAction) {
        this.onCancelAction = onCancelAction;
    }

    public void cancel() {
        if (cancelled.compareAndSet(false, true)) {
            Platform.runLater(() -> status.set(TaskStatus.CANCELLED));
            if (onCancelAction != null) {
                onCancelAction.run();
            }
        }
    }
}
