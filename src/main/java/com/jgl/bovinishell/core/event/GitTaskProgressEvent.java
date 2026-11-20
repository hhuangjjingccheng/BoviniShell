package com.jgl.bovinishell.core.event;

/**
 * Git 后台任务执行与进度状态事件 (GitTaskProgressEvent)。
 * <p>
 * 用于在 Git 分支更新、远程拉取 (Pull / Update)、推送 (Push)、拉取远程分支等后台操作开始、进行和完成时，
 * 实时驱动底部状态栏展示类似 IntelliJ IDEA 的动态任务提示、圆角微型进度条与中止取消按钮 (⏹)。
 */
public class GitTaskProgressEvent {
    private final boolean active;
    private final String taskTitle;
    private final int percent; // -1 表示不确定进度（动画滑动），0~100 表示确定百分比
    private final Runnable cancelAction;

    public GitTaskProgressEvent(boolean active, String taskTitle, int percent, Runnable cancelAction) {
        this.active = active;
        this.taskTitle = (taskTitle != null && !taskTitle.isBlank()) ? taskTitle : "Updating branches...";
        this.percent = percent;
        this.cancelAction = cancelAction;
    }

    /**
     * 开启新任务（默认不确定进度动画）
     */
    public static GitTaskProgressEvent start(String taskTitle, Runnable cancelAction) {
        return new GitTaskProgressEvent(true, taskTitle, -1, cancelAction);
    }

    /**
     * 开启新任务（具备初始确定百分比）
     */
    public static GitTaskProgressEvent start(String taskTitle, int percent, Runnable cancelAction) {
        return new GitTaskProgressEvent(true, taskTitle, percent, cancelAction);
    }

    /**
     * 更新当前任务进度百分比
     */
    public static GitTaskProgressEvent update(int percent) {
        return new GitTaskProgressEvent(true, null, percent, null);
    }

    /**
     * 结束当前任务并隐藏底部状态指示组件
     */
    public static GitTaskProgressEvent finish() {
        return new GitTaskProgressEvent(false, "", -1, null);
    }

    public boolean isActive() {
        return active;
    }

    public String getTaskTitle() {
        return taskTitle;
    }

    public int getPercent() {
        return percent;
    }

    public Runnable getCancelAction() {
        return cancelAction;
    }
}
