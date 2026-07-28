package com.jgl.bovinishell.config;

import com.google.gson.reflect.TypeToken;
import com.jgl.bovinishell.core.EventBusManager;
import com.jgl.bovinishell.core.event.NewNotificationEvent;
import com.jgl.bovinishell.model.NotificationItem;

import java.io.File;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.CopyOnWriteArrayList;

/**
 * 通知管理器工具类。
 * 
 * 负责将通知集合持久化保存到本地 JSON 文件中，或者从 JSON 文件中读取。
 */
public class NotificationManager {
    public static final String NOTIFICATIONS_FILE = AppConstants.APP_DATA_DIR + File.separator + "notifications.json";

    private static final List<NotificationItem> notifications = new CopyOnWriteArrayList<>();

    static {
        List<NotificationItem> loaded = LocalDataManager.loadData(
                "notifications.json",
                "/json/default_notifications.json",
                new TypeToken<List<NotificationItem>>() {},
                ArrayList::new
        );
        if (loaded != null) {
            notifications.addAll(loaded);
        }
    }

    /**
     * 获取所有通知。
     */
    public static List<NotificationItem> getNotifications() {
        return notifications;
    }

    /**
     * 新增一条通知并持久化。
     */
    public static void addNotification(NotificationItem item) {
        notifications.add(0, item); // 新通知在最上面
        // 限制最多保存100条通知，防止文件过大
        if (notifications.size() > 100) {
            notifications.remove(notifications.size() - 1);
        }
        save();
        EventBusManager.post(new NewNotificationEvent(item));
    }

    public static void addInfo(String title, String subtitle) {
        String time = java.time.LocalDateTime.now().format(java.time.format.DateTimeFormatter.ofPattern("HH:mm:ss"));
        addNotification(new NotificationItem(title, subtitle, time, null, null, NotificationItem.NotificationType.INFO));
    }

    public static void addError(String title, String subtitle) {
        String time = java.time.LocalDateTime.now().format(java.time.format.DateTimeFormatter.ofPattern("HH:mm:ss"));
        addNotification(new NotificationItem(title, subtitle, time, null, null, NotificationItem.NotificationType.ERROR));
    }

    /**
     * 清空所有通知。
     */
    public static void clearAll() {
        notifications.clear();
        save();
    }

    /**
     * 将当前的通知列表保存到本地 JSON 文件中。
     */
    private static void save() {
        LocalDataManager.saveData("notifications.json", notifications);
    }
}
