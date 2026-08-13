package com.jgl.bovinishell.core.event;

import com.jgl.bovinishell.model.NotificationItem;

/**
 * 当有新通知产生时触发的事件。
 */
public class NewNotificationEvent {
    private final NotificationItem item;

    public NewNotificationEvent(NotificationItem item) {
        this.item = item;
    }

    public NotificationItem getItem() {
        return item;
    }
}
