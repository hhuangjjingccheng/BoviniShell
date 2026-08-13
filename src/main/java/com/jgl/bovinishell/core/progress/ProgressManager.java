package com.jgl.bovinishell.core.progress;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ConcurrentMap;

/**
 * 进度管理器，用于管理后台长时间运行任务的进度。
 */
public class ProgressManager {
    private static final Logger log = LoggerFactory.getLogger(ProgressManager.class);
    
    private static final ProgressManager INSTANCE = new ProgressManager();
    
    private final ConcurrentMap<String, ProgressTask> tasks = new ConcurrentHashMap<>();
    private final List<ProgressListener> listeners = new ArrayList<>();

    private ProgressManager() {}

    public static ProgressManager getInstance() {
        return INSTANCE;
    }

    /**
     * 注册进度任务
     */
    public void registerTask(ProgressTask task) {
        tasks.put(task.getDescription(), task);
        notifyTaskAdded(task);
        
        java.util.concurrent.CompletableFuture.runAsync(() -> {
            try {
                task.execute();
            } catch (Exception e) {
                log.error("Task failed: " + task.getDescription(), e);
                task.cancel();
            }
        });
    }

    /**
     * 注销进度任务
     */
    public void unregisterTask(ProgressTask task) {
        tasks.remove(task.getDescription());
        notifyTaskRemoved(task);
    }

    /**
     * 获取所有任务
     */
    public List<ProgressTask> getAllTasks() {
        return new ArrayList<>(tasks.values());
    }

    /**
     * 获取任务
     */
    public ProgressTask getTask(String description) {
        return tasks.get(description);
    }

    /**
     * 添加进度监听器
     */
    public void addListener(ProgressListener listener) {
        listeners.add(listener);
    }

    /**
     * 移除进度监听器
     */
    public void removeListener(ProgressListener listener) {
        listeners.remove(listener);
    }

    private void notifyTaskAdded(ProgressTask task) {
        for (ProgressListener listener : listeners) {
            listener.onTaskAdded(task);
        }
    }

    private void notifyTaskRemoved(ProgressTask task) {
        for (ProgressListener listener : listeners) {
            listener.onTaskRemoved(task);
        }
    }

    /**
     * 进度监听器接口
     */
    public interface ProgressListener {
        void onTaskAdded(ProgressTask task);
        void onTaskRemoved(ProgressTask task);
    }
}