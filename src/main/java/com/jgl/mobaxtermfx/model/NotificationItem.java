package com.jgl.mobaxtermfx.model;

/**
 * 表示一条系统通知的数据模型。
 */
public class NotificationItem {
    
    public enum NotificationType {
        INFO, ERROR, WARNING
    }

    private String title;
    private String subtitle;
    private String time;
    private String actionText;
    private Runnable action;
    private NotificationType type;

    public NotificationItem(String title, String time, NotificationType type) {
        this.title = title;
        this.time = time;
        this.type = type;
    }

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
     * @return 标题字符串
     */
    public String getTitle() { return title; }
    public String getSubtitle() { return subtitle; }
    public String getTime() { return time; }
    public String getActionText() { return actionText; }
    public Runnable getAction() { return action; }
    public NotificationType getType() { return type; }

    public void setSubtitle(String subtitle) { this.subtitle = subtitle; }
    public void setActionText(String actionText) { this.actionText = actionText; }
    public void setAction(Runnable action) { this.action = action; }
}
