package com.jgl.mobaxtermfx.model;

/**
 * 表示一条系统通知的数据模型。
 */
public class NotificationItem {
    
    public enum NotificationType {
        INFO, ERROR, WARNING
    }

    /** title 属性 */
    private String title;
    /** subtitle 属性 */
    private String subtitle;
    /** time 属性 */
    private String time;
    /** actionText 属性 */
    private String actionText;
    /** action 属性 */
    private Runnable action;
    /** type 属性 */
    private NotificationType type;

    /**
     * NotificationItem 方法
     */
    public NotificationItem(String title, String time, NotificationType type) {
        this.title = title;
        this.time = time;
        this.type = type;
    }

    /**
     * NotificationItem 方法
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
     * @return 标题字符串
     */
    public String getTitle() { return title; }
    /**
     * getSubtitle 方法
     */
    public String getSubtitle() { return subtitle; }
    /**
     * getTime 方法
     */
    public String getTime() { return time; }
    /**
     * getActionText 方法
     */
    public String getActionText() { return actionText; }
    /**
     * getAction 方法
     */
    public Runnable getAction() { return action; }
    /**
     * getType 方法
     */
    public NotificationType getType() { return type; }

    public void setSubtitle(String subtitle) { this.subtitle = subtitle; }
    public void setActionText(String actionText) { this.actionText = actionText; }
    public void setAction(Runnable action) { this.action = action; }
}
