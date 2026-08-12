package com.jgl.bovinishell.core.progress;

import javafx.application.Platform;
import javafx.collections.FXCollections;
import javafx.collections.ObservableList;

import java.util.concurrent.Executors;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.TimeUnit;

/**
 * 进度管理器，负责管理和维护系统中的后台任务进度。
 */
public class ProgressManager {
    private static final ProgressManager INSTANCE = new ProgressManager();
    private final ObservableList<ProgressTask> activeTasks = FXCollections.observableArrayList();
    private final ScheduledExecutorService cleanupExecutor = Executors.newSingleThreadScheduledExecutor();

    private ProgressManager() {
    }

    /**
     * 获取进度管理器单例实例。
     *
     * @return 进度管理器的全局单例
     */
    public static ProgressManager getInstance() {
        return INSTANCE;
    }

    /**
     * 获取所有当前活动的任务列表。
     *
     * @return 包含当前活动任务的 ObservableList
     */
    public ObservableList<ProgressTask> getActiveTasks() {
        return activeTasks;
    }

    /**
     * 注册一个新的进度任务并监听其状态以自动清理。
     *
     * @param task 要注册的进度任务
     */
    public void registerTask(ProgressTask task) {
        Platform.runLater(() -> activeTasks.add(0, task));
        
        // 监听状态变化，以便在任务完成、失败或取消后延迟自动移除
        task.statusProperty().addListener((obs, oldStatus, newStatus) -> {
            if (newStatus == ProgressTask.TaskStatus.DONE || 
                newStatus == ProgressTask.TaskStatus.FAILED || 
                newStatus == ProgressTask.TaskStatus.CANCELLED) {
                // 安排在 1 秒后移除任务，以便用户能短暂查看最终状态然后隐藏
                cleanupExecutor.schedule(() -> {
                    Platform.runLater(() -> activeTasks.remove(task));
                }, 1, TimeUnit.SECONDS);
            }
        });
    }
}
