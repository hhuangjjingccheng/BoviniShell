package com.jgl.bovinishell.core.progress;

import javafx.application.Platform;
import javafx.collections.FXCollections;
import javafx.collections.ObservableList;

import java.util.concurrent.Executors;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.TimeUnit;

public class ProgressManager {
    private static final ProgressManager INSTANCE = new ProgressManager();
    private final ObservableList<ProgressTask> activeTasks = FXCollections.observableArrayList();
    private final ScheduledExecutorService cleanupExecutor = Executors.newSingleThreadScheduledExecutor();

    private ProgressManager() {
    }

    public static ProgressManager getInstance() {
        return INSTANCE;
    }

    public ObservableList<ProgressTask> getActiveTasks() {
        return activeTasks;
    }

    public void registerTask(ProgressTask task) {
        Platform.runLater(() -> activeTasks.add(0, task));
        
        // Listen to status changes to auto-remove completed/failed/cancelled tasks after a delay
        task.statusProperty().addListener((obs, oldStatus, newStatus) -> {
            if (newStatus == ProgressTask.TaskStatus.DONE || 
                newStatus == ProgressTask.TaskStatus.FAILED || 
                newStatus == ProgressTask.TaskStatus.CANCELLED) {
                // Schedule removal after 1 second to let the user see the final state briefly then hide
                cleanupExecutor.schedule(() -> {
                    Platform.runLater(() -> activeTasks.remove(task));
                }, 1, TimeUnit.SECONDS);
            }
        });
    }
}
