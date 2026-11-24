package com.jgl.bovinishell;

import com.jgl.bovinishell.config.I18nKeys;
import com.jgl.bovinishell.model.NotificationItem;
import com.jgl.bovinishell.utils.I18nUtils;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

@DisplayName("BoviniShellLauncher 通知弹窗过滤策略测试")
public class BoviniShellLauncherNotificationPolicyTest {

    @Test
    @DisplayName("普通 SSH 断连通知（WARNING 或断连标题）不应触发异常堆栈弹窗，其余 ERROR 通知正常弹窗")
    void testShouldPopupExceptionDialogPolicy() {
        assertFalse(BoviniShellLauncher.shouldPopupExceptionDialog(null));

        NotificationItem warningDisconnect = new NotificationItem(
                I18nUtils.getString(I18nKeys.NOTIFICATION_SSH_DISCONNECTED),
                "与服务器 47.116.42.175 的连接已断开",
                "2026/11/24 18:36",
                null, null,
                NotificationItem.NotificationType.WARNING
        );
        assertFalse(BoviniShellLauncher.shouldPopupExceptionDialog(warningDisconnect),
                "WARNING 级别断连通知不应弹出 ExceptionDialog");

        NotificationItem errorDisconnect = new NotificationItem(
                I18nUtils.getString(I18nKeys.NOTIFICATION_SSH_DISCONNECTED),
                "与服务器 47.116.42.175 的连接已断开",
                "2026/11/24 18:36",
                null, null,
                NotificationItem.NotificationType.ERROR
        );
        assertFalse(BoviniShellLauncher.shouldPopupExceptionDialog(errorDisconnect),
                "即使标为 ERROR，普通 SSH 断连通知也不应弹出堆栈报错框");

        NotificationItem genuineError = new NotificationItem(
                "连接失败",
                "认证被拒绝",
                "2026/11/24 18:36",
                null, null,
                NotificationItem.NotificationType.ERROR
        );
        assertTrue(BoviniShellLauncher.shouldPopupExceptionDialog(genuineError),
                "真正的 ERROR 通知应继续正常弹出异常提示");
    }
}
