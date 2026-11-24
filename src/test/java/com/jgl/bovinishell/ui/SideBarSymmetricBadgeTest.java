package com.jgl.bovinishell.ui;

import com.jgl.bovinishell.core.EventBusManager;
import com.jgl.bovinishell.core.event.NewNotificationEvent;
import com.jgl.bovinishell.core.event.ToggleToolWindowEvent;
import com.jgl.bovinishell.model.NotificationItem;
import com.jgl.bovinishell.sync.model.SyncStatus;
import com.jgl.bovinishell.utils.ThemeUtils;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import javax.swing.SwingUtilities;
import java.awt.Color;
import java.awt.Graphics2D;
import java.awt.Rectangle;
import java.awt.image.BufferedImage;

import static org.junit.jupiter.api.Assertions.*;

@DisplayName("左右侧边栏云端同步与通知图标对称圆点角标测试")
public class SideBarSymmetricBadgeTest {

    @Test
    @DisplayName("左侧云端同步圆点（左上角）与右侧通知圆点（右上角）应保持严格像素级左右对称")
    void testLeftAndRightBadgeBoundsAreMirrorSymmetric() throws Exception {
        SwingUtilities.invokeAndWait(() -> {
            FarLeftBarPanel leftBar = new FarLeftBarPanel();
            FarRightBarPanel rightBar = new FarRightBarPanel();

            leftBar.getCloudSyncIcon().setSize(32, 32);
            rightBar.getNotificationIcon().setSize(32, 32);

            Rectangle leftBounds = leftBar.getSyncBadgeBounds();
            Rectangle rightBounds = rightBar.getNotificationBadgeBounds();

            // 尺寸与垂直坐标完全一致
            assertEquals(SideBarBadgePainter.BADGE_DIAMETER, leftBounds.width);
            assertEquals(SideBarBadgePainter.BADGE_DIAMETER, leftBounds.height);
            assertEquals(leftBounds.width, rightBounds.width);
            assertEquals(leftBounds.height, rightBounds.height);
            assertEquals(leftBounds.y, rightBounds.y, "左右两侧圆点必须处于完全相同的垂直高度");

            // 左上角与右上角水平镜像对称
            int leftMargin = leftBounds.x;
            int rightMargin = 32 - (rightBounds.x + rightBounds.width);
            assertEquals(leftMargin, rightMargin, "左右圆点距离各自外边缘的水平距离必须完全对称");
            assertTrue(leftBounds.x < 16 && leftBounds.y < 16, "云端同步圆点应位于图标左上角");
            assertTrue(rightBounds.x >= 16 && rightBounds.y < 16, "通知圆点应位于图标右上角");
        });
    }

    @Test
    @DisplayName("右侧通知圆点支持正常通知变绿、错误通知变红、错误优先及点击打开后清除")
    void testNotificationBadgeColorLifecycleAndErrorPriority() throws Exception {
        SwingUtilities.invokeAndWait(() -> {
            FarRightBarPanel rightBar = new FarRightBarPanel();
            assertNull(rightBar.getNotificationBadgeColor(), "初始无未读通知时不应点亮圆点");

            // 1. 收到正常通知 -> 点亮绿色
            NotificationItem infoItem = new NotificationItem("连接成功", "已连接到服务器", "2026/11/24 21:50",
                    null, null, NotificationItem.NotificationType.INFO);
            rightBar.onNotificationReceived(infoItem);
            assertEquals(ThemeUtils.getSuccessColor(), rightBar.getNotificationBadgeColor(),
                    "正常通知应在右上角点亮绿色圆点");

            // 2. 收到错误通知 -> 升级为红色
            NotificationItem errorItem = new NotificationItem("连接失败", "认证被拒绝", "2026/11/24 21:51",
                    null, null, NotificationItem.NotificationType.ERROR);
            rightBar.onNotificationReceived(errorItem);
            assertEquals(ThemeUtils.getDangerColor(), rightBar.getNotificationBadgeColor(),
                    "错误通知应在右上角点亮红色圆点");

            // 3. 未读状态下再收到正常通知 -> 保持红色（不覆盖错误提示）
            NotificationItem successItem = new NotificationItem("同步完成", "云端同步已完成", "2026/11/24 21:52",
                    null, null, NotificationItem.NotificationType.SUCCESS);
            rightBar.onNotificationReceived(successItem);
            assertEquals(ThemeUtils.getDangerColor(), rightBar.getNotificationBadgeColor(),
                    "存在未读错误通知时，后续正常通知不应降级覆盖红色提示");

            // 4. 点击打开通知面板 -> 清除圆点
            rightBar.clearNotificationBadge();
            assertNull(rightBar.getNotificationBadgeColor(), "查看通知后应清除右上角未读圆点");

            // 5. 清除后再收到正常通知 -> 重新点亮绿色
            rightBar.onNotificationReceived(successItem);
            assertEquals(ThemeUtils.getSuccessColor(), rightBar.getNotificationBadgeColor(),
                    "清除未读后再次收到正常通知应恢复为绿色圆点");
        });
    }

    @Test
    @DisplayName("EventBus 派发 NewNotificationEvent 与 ToggleToolWindowEvent 应实时联动右侧通知圆点")
    void testEventBusDrivesRightNotificationBadge() throws Exception {
        FarRightBarPanel[] holder = new FarRightBarPanel[1];
        SwingUtilities.invokeAndWait(() -> holder[0] = new FarRightBarPanel());

        EventBusManager.post(new NewNotificationEvent(new NotificationItem(
                "错误告警", "磁盘空间不足", "2026/11/24 21:55",
                null, null, NotificationItem.NotificationType.ERROR
        )));
        SwingUtilities.invokeAndWait(() -> assertEquals(ThemeUtils.getDangerColor(), holder[0].getNotificationBadgeColor()));

        EventBusManager.post(new ToggleToolWindowEvent("Notification"));
        SwingUtilities.invokeAndWait(() -> assertNull(holder[0].getNotificationBadgeColor()));
    }

    @Test
    @DisplayName("离屏渲染验证左侧云端同步左上角绿点与右侧通知右上角绿/红点实际绘制像素准确")
    void testOffscreenBadgePixelRendering() throws Exception {
        SwingUtilities.invokeAndWait(() -> {
            FarLeftBarPanel leftBar = new FarLeftBarPanel();
            FarRightBarPanel rightBar = new FarRightBarPanel();

            leftBar.updateCloudSyncIndicator(SyncStatus.UP_TO_DATE, "Up to date");
            rightBar.onNotificationReceived(new NotificationItem(
                    "连接失败", "超时", "2026/11/24 21:55",
                    null, null, NotificationItem.NotificationType.ERROR));

            leftBar.getCloudSyncIcon().setSize(32, 32);
            rightBar.getNotificationIcon().setSize(32, 32);

            BufferedImage leftImg = new BufferedImage(32, 32, BufferedImage.TYPE_INT_ARGB);
            Graphics2D lg = leftImg.createGraphics();
            leftBar.getCloudSyncIcon().paint(lg);
            lg.dispose();

            BufferedImage rightImg = new BufferedImage(32, 32, BufferedImage.TYPE_INT_ARGB);
            Graphics2D rg = rightImg.createGraphics();
            rightBar.getNotificationIcon().paint(rg);
            rg.dispose();

            Rectangle lb = leftBar.getSyncBadgeBounds();
            Rectangle rb = rightBar.getNotificationBadgeBounds();

            Color leftPixel = new Color(leftImg.getRGB(lb.x + lb.width / 2, lb.y + lb.height / 2), true);
            Color rightPixel = new Color(rightImg.getRGB(rb.x + rb.width / 2, rb.y + rb.height / 2), true);

            assertTrue(leftPixel.getGreen() > leftPixel.getRed() && leftPixel.getGreen() > 150,
                    "左侧云端同步图标左上角应绘制亮绿色圆点, actual=" + leftPixel);
            assertTrue(rightPixel.getRed() > rightPixel.getGreen() && rightPixel.getRed() > 180,
                    "右侧通知图标右上角在错误通知时应绘制亮红色圆点, actual=" + rightPixel);
        });
    }
}
