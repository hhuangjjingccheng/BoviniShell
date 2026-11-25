package com.jgl.bovinishell.model;

/**
 * 表示一条系统通知的数据模型。
 */

public class NotificationItem {
    /**
     * 表示 title 的字段。
     */
    private String title;
    /**
     * 表示 subtitle 的字段。
     */
    private String subtitle;
    /**
     * 表示 time 的字段。
     */
    private String time;
    /**
     * 表示 actionText 的字段。
     */
    private String actionText;
    /**
     * 表示 action 的字段。
     */
    private transient Runnable action;
    /**
     * 表示 type 的字段。
     */
    private NotificationType type;
    /**
     * 若为 true，则该 ERROR 通知仅在右侧通知中心与导航栏红点中展示，不额外弹出全局 ExceptionDialog 堆栈框。
     */
    private transient boolean suppressExceptionDialog;
    public NotificationItem() {
        // Default constructor for Gson
    }

    /**
     * 构造一个新的 NotificationItem 实例。
     */
    public NotificationItem(String title, String time, NotificationType type) {
        this.title = title;
        this.time = time;
        this.type = type;
    }

    /**
     * 构造一个新的 NotificationItem 实例。
     */
    public NotificationItem(String title, String subtitle, String time, String actionText, Runnable action, NotificationType type) {
        this.title = title;
        this.subtitle = subtitle;
        this.time = time;
        this.actionText = actionText;
        this.action = action;
        this.type = type;
    }

    /**
     * 获取通知的标题。
     *
     * @return 标题字符串
     */
    public String getTitle() {
        return title;
    }

    public void setTitle(String title) {
        this.title = title;
    }

    /**
     * 获取 Subtitle 的值。
     */
    public String getSubtitle() {
        return subtitle;
    }

    public void setSubtitle(String subtitle) {
        this.subtitle = subtitle;
    }

    /**
     * 获取 Time 的值。
     */
    public String getTime() {
        return time;
    }

    public void setTime(String time) {
        this.time = time;
    }

    /**
     * 获取 ActionText 的值。
     */
    public String getActionText() {
        return actionText;
    }

    public void setActionText(String actionText) {
        this.actionText = actionText;
    }

    /**
     * 获取 Action 的值。
     */
    public Runnable getAction() {
        return action;
    }

    public void setAction(Runnable action) {
        this.action = action;
    }

    /**
     * 获取 Type 的值。
     */
    public NotificationType getType() {
        return type;
    }

    public void setType(NotificationType type) {
        this.type = type;
    }

    public boolean isSuppressExceptionDialog() {
        return suppressExceptionDialog;
    }

    public void setSuppressExceptionDialog(boolean suppressExceptionDialog) {
        this.suppressExceptionDialog = suppressExceptionDialog;
    }

    public NotificationItem withSuppressExceptionDialog(boolean suppressExceptionDialog) {
        this.suppressExceptionDialog = suppressExceptionDialog;
        return this;
    }

    public enum NotificationType {
        INFO, ERROR, WARNING, SUCCESS
    }
}
