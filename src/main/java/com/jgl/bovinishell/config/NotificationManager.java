package com.jgl.bovinishell.config;

import com.google.gson.reflect.TypeToken;
import com.jgl.bovinishell.core.EventBusManager;
import com.jgl.bovinishell.core.event.NewNotificationEvent;
import com.jgl.bovinishell.model.NotificationItem;

import java.io.File;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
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
                "/json/notifications.json",
                new TypeToken<List<NotificationItem>>() {},
                ArrayList::new
        );
        if (loaded != null) {
            notifications.addAll(loaded);
        }
    }

    /**
     * 获取所有通知。
     *
     * @return 通知列表
     */
    public static List<NotificationItem> getNotifications() {
        return notifications;
    }

    /**
     * 新增一条通知并持久化。
     *
     * @param item 通知项对象
     */
    public static void addNotification(NotificationItem item) {
        // 新通知在最上面
        notifications.add(0, item);
        // 限制最多保存 100 条通知，防止文件过大
        if (notifications.size() > 100) {
            notifications.remove(notifications.size() - 1);
        }
        save();
        EventBusManager.post(new NewNotificationEvent(item));
    }

    /**
     * 新增一条普通信息通知。
     *
     * @param title    通知标题
     * @param subtitle 通知副标题或内容
     */
    public static void addInfo(String title, String subtitle) {
        String time = LocalDateTime.now().format(DateTimeFormatter.ofPattern("HH:mm:ss"));
        addNotification(new NotificationItem(title, subtitle, time, null, null, NotificationItem.NotificationType.INFO));
    }

    /**
     * 新增一条错误信息通知。
     *
     * @param title    通知标题
     * @param subtitle 通知副标题或内容
     */
    public static void addError(String title, String subtitle) {
        String time = LocalDateTime.now().format(DateTimeFormatter.ofPattern("HH:mm:ss"));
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
