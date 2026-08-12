package com.jgl.bovinishell.core.event;

import com.jgl.bovinishell.model.NotificationItem;

/**
 * 当有新通知产生时触发的事件。
 * 核心业务类可通过发布此事件在UI中显示通知消息。
 */
public class NewNotificationEvent {
    /**
     * 通知项详情
     */
    private final NotificationItem item;

    /**
     * 构造一个新的通知事件。
     *
     * @param item 包含通知详情的通知项对象
     */
    public NewNotificationEvent(NotificationItem item) {
        this.item = item;
    }

    /**
     * 获取该事件包含的通知项。
     *
     * @return 通知项对象
     */
    public NotificationItem getItem() {
        return item;
    }
}
