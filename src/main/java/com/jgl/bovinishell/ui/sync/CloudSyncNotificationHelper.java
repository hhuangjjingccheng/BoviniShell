package com.jgl.bovinishell.ui.sync;

import com.jgl.bovinishell.core.EventBusManager;
import com.jgl.bovinishell.core.event.NewNotificationEvent;
import com.jgl.bovinishell.model.NotificationItem;

import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;

/**
 * 云端同步与 Git 远端操作通知派发工具 (CloudSyncNotificationHelper)。
 * <p>
 * 将拉取（Pull/Fetch）、推送（Push）、智能同步及仓库元数据拉取的成功/失败结果统一同步至右侧「通知」面板
 * 与右侧导航栏对称提示圆点（成功亮绿，失败亮红且不额外弹出 Java 异常堆栈模态框）。
 */
public final class CloudSyncNotificationHelper {

    private static final DateTimeFormatter TIME_FMT = DateTimeFormatter.ofPattern("yyyy/M/d HH:mm");

    private CloudSyncNotificationHelper() {
    }

    /**
     * 派发成功通知到右侧通知中心（正常通知，右侧铃铛右上角点亮绿色圆点）。
     */
    public static void postSuccess(String title, String subtitle) {
        post(title, subtitle, NotificationItem.NotificationType.SUCCESS, false);
    }

    /**
     * 派发失败通知到右侧通知中心（错误通知，右侧铃铛右上角点亮红色圆点，且抑制冗余的 ExceptionDialog 堆栈框）。
     */
    public static void postError(String title, String subtitle) {
        post(title, subtitle, NotificationItem.NotificationType.ERROR, true);
    }

    private static void post(String title, String subtitle,
                             NotificationItem.NotificationType type,
                             boolean suppressExceptionDialog) {
        if (title == null || title.isBlank()) {
            return;
        }
        String cleanSubtitle = (subtitle != null && !subtitle.isBlank()) ? subtitle.trim() : null;
        NotificationItem item = new NotificationItem(
                title.trim(),
                cleanSubtitle,
                LocalDateTime.now().format(TIME_FMT),
                null,
                null,
                type
        ).withSuppressExceptionDialog(suppressExceptionDialog);
        EventBusManager.post(new NewNotificationEvent(item));
    }
}
