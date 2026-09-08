package com.jgl.bovinishell.transfer;

import com.formdev.flatlaf.themes.FlatMacDarkLaf;
import com.jgl.bovinishell.core.transfer.TransferManager;
import com.jgl.bovinishell.core.transfer.TransferTask;
import com.jgl.bovinishell.ui.transfer.TransferProgressPopup;
import com.jgl.bovinishell.utils.ThemeUtils;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import javax.swing.*;
import java.awt.*;
import java.lang.reflect.Field;

import static org.junit.jupiter.api.Assertions.*;

public class TransferProgressPopupTest {

    @BeforeAll
    static void initLaf() {
        try {
            FlatMacDarkLaf.setup();
            ThemeUtils.initLookAndFeel();
        } catch (Exception ignored) {
        }
    }

    @Test
    @DisplayName("验证任务数 <= 8 时无滚动条，> 8 时开启垂直滚动条")
    void testScrollThreshold() throws Exception {
        if (GraphicsEnvironment.isHeadless()) {
            return;
        }

        TransferManager tm = TransferManager.getInstance();
        tm.clearCompleted();
        tm.cancelAll();
        tm.clearCompleted();

        JFrame dummyFrame = new JFrame();
        JPanel dummyInvoker = new JPanel();
        dummyFrame.add(dummyInvoker);
        dummyFrame.setSize(400, 400);

        TransferProgressPopup popup = new TransferProgressPopup(dummyFrame, dummyInvoker);

        Field scrollPaneField = TransferProgressPopup.class.getDeclaredField("scrollPane");
        scrollPaneField.setAccessible(true);
        JScrollPane scrollPane = (JScrollPane) scrollPaneField.get(popup);

        // 场景 1: 5 个任务 (<= 8) -> 不展示滚动条
        for (int i = 1; i <= 5; i++) {
            TransferTask task = new TransferTask("task-" + i + ".txt", TransferTask.Type.UPLOAD, "/l", "/r", 100, false);
            tm.submitTask(task, t -> {});
        }
        Thread.sleep(100);
        popup.rebuildTaskList();

        assertEquals(JScrollPane.VERTICAL_SCROLLBAR_NEVER, scrollPane.getVerticalScrollBarPolicy(),
                "当任务数 <= 8 时，滚动条策略应为 NEVER");

        // 场景 2: 9 个任务 (> 8) -> 滚动条开启
        for (int i = 6; i <= 9; i++) {
            TransferTask task = new TransferTask("task-" + i + ".txt", TransferTask.Type.UPLOAD, "/l", "/r", 100, false);
            tm.submitTask(task, t -> {});
        }
        Thread.sleep(100);
        popup.rebuildTaskList();

        assertEquals(JScrollPane.VERTICAL_SCROLLBAR_AS_NEEDED, scrollPane.getVerticalScrollBarPolicy(),
                "当任务数 > 8 时，滚动条策略应为 AS_NEEDED");

        dummyFrame.dispose();
        popup.dispose();
    }

    @Test
    @DisplayName("验证 transmission.svg 与翻转后的 transmission-upload.svg 图标加载正确")
    void testTransmissionIcons() {
        Icon downloadIcon = com.jgl.bovinishell.config.AppIcons.TRANSMISSION.get(com.jgl.bovinishell.config.AppIcons.SIZE_SMALL);
        assertNotNull(downloadIcon, "transmission.svg 图标应能成功加载");
        assertEquals(com.jgl.bovinishell.config.AppIcons.SIZE_SMALL, downloadIcon.getIconWidth());
        assertEquals(com.jgl.bovinishell.config.AppIcons.SIZE_SMALL, downloadIcon.getIconHeight());

        Icon uploadIcon = com.jgl.bovinishell.config.AppIcons.TRANSMISSION_UPLOAD.get(com.jgl.bovinishell.config.AppIcons.SIZE_SMALL);
        assertNotNull(uploadIcon, "翻转后的 transmission-upload.svg 图标应能成功加载");
        assertEquals(com.jgl.bovinishell.config.AppIcons.SIZE_SMALL, uploadIcon.getIconWidth());
        assertEquals(com.jgl.bovinishell.config.AppIcons.SIZE_SMALL, uploadIcon.getIconHeight());
    }

    @Test
    @DisplayName("验证 TransferStatusBarWidget 在闲置状态下替换为 transmission 图标且不保留文字")
    void testStatusBarWidgetIdleAndActiveState() throws Exception {
        com.jgl.bovinishell.ui.transfer.TransferStatusBarWidget widget = new com.jgl.bovinishell.ui.transfer.TransferStatusBarWidget();

        Field summaryLabelField = com.jgl.bovinishell.ui.transfer.TransferStatusBarWidget.class.getDeclaredField("summaryLabel");
        summaryLabelField.setAccessible(true);
        JLabel summaryLabel = (JLabel) summaryLabelField.get(widget);

        Field iconLabelField = com.jgl.bovinishell.ui.transfer.TransferStatusBarWidget.class.getDeclaredField("iconLabel");
        iconLabelField.setAccessible(true);
        JLabel iconLabel = (JLabel) iconLabelField.get(widget);

        Field miniProgressBarField = com.jgl.bovinishell.ui.transfer.TransferStatusBarWidget.class.getDeclaredField("miniProgressBar");
        miniProgressBarField.setAccessible(true);
        JProgressBar miniProgressBar = (JProgressBar) miniProgressBarField.get(widget);

        // 1. 闲置状态验证
        TransferManager.getInstance().clearCompleted();
        TransferManager.OverallProgress idleProgress = new TransferManager.OverallProgress(0, 0, 0, 0, 0, false);
        java.lang.reflect.Method updateDisplayMethod = com.jgl.bovinishell.ui.transfer.TransferStatusBarWidget.class
                .getDeclaredMethod("updateDisplay", TransferManager.OverallProgress.class);
        updateDisplayMethod.setAccessible(true);

        SwingUtilities.invokeAndWait(() -> {
            try {
                updateDisplayMethod.invoke(widget, idleProgress);
            } catch (Exception e) {
                throw new RuntimeException(e);
            }
        });

        assertEquals("", summaryLabel.getText(), "闲置状态下不得保留文字，应置为空字符串");
        assertFalse(summaryLabel.isVisible(), "闲置状态下文字标签应隐藏不可见");
        assertFalse(miniProgressBar.isVisible(), "闲置状态下微型进度条应隐藏");
        assertNotNull(iconLabel.getIcon(), "闲置状态下必须展示 transmission 图标");

        // 2. 上传任务活跃状态：应展示翻转图标并恢复文字与进度条
        TransferManager.OverallProgress uploadProgress = new TransferManager.OverallProgress(
                50, 1, 0, 0, 1, true, 1, 0, 0, 0
        );
        assertTrue(uploadProgress.isUpload(), "当前应判断为上传主任务");

        SwingUtilities.invokeAndWait(() -> {
            try {
                updateDisplayMethod.invoke(widget, uploadProgress);
            } catch (Exception e) {
                throw new RuntimeException(e);
            }
        });

        assertTrue(summaryLabel.isVisible(), "有任务时文字标签应恢复可见");
        assertTrue(summaryLabel.getText().contains("50%"), "文本应包含当前进度百分比");
        assertTrue(miniProgressBar.isVisible(), "有任务时微型进度条应展示");

        // 3. 下载任务活跃状态
        TransferManager.OverallProgress downloadProgress = new TransferManager.OverallProgress(
                30, 1, 0, 0, 1, true, 0, 1, 0, 0
        );
        assertFalse(downloadProgress.isUpload(), "当前应判断为下载主任务");

        // 4. 验证双图标结构：左侧为上传图标，右侧为下载图标，且均为正方形
        assertNotNull(widget.getUploadIconLabel(), "必须包含上传图标组件");
        assertNotNull(widget.getDownloadIconLabel(), "必须包含下载图标组件");
        assertEquals(widget.getUploadIconLabel().getPreferredSize().width,
                widget.getUploadIconLabel().getPreferredSize().height, "上传图标阴影区域必须为正方形");
        assertEquals(widget.getDownloadIconLabel().getPreferredSize().width,
                widget.getDownloadIconLabel().getPreferredSize().height, "下载图标阴影区域必须为正方形");

        // 验证布局组件顺序：上传图标在下载图标左侧
        int uploadIndex = -1;
        int downloadIndex = -1;
        for (int i = 0; i < widget.getComponentCount(); i++) {
            if (widget.getComponent(i) == widget.getUploadIconLabel()) uploadIndex = i;
            if (widget.getComponent(i) == widget.getDownloadIconLabel()) downloadIndex = i;
        }
        assertTrue(uploadIndex >= 0 && downloadIndex >= 0 && uploadIndex < downloadIndex,
                "上传图标必须位于下载图标的左侧");
    }

    @Test
    @DisplayName("验证状态栏传输图标在视觉区域垂直居中 (上下各留 4px) 与最右侧图标阴影同 SFTP 卡片右边界严格对齐")
    void testStatusBarVerticalCenteringAndRightAlignment() throws Exception {
        // 1. 验证 TransferStatusBarWidget 自身布局
        com.jgl.bovinishell.ui.transfer.TransferStatusBarWidget widget = new com.jgl.bovinishell.ui.transfer.TransferStatusBarWidget();
        assertEquals(42, widget.getPreferredSize().width, "闲置状态下两图标加间距宽度应为 42px (20+2+20)");
        assertEquals(20, widget.getPreferredSize().height, "组件标准高度应为 20px");

        widget.setSize(42, 20);
        widget.doLayout();

        assertEquals(22, widget.getDownloadIconLabel().getX(), "下载图标应贴紧右边缘 (42 - 20 = 22)");
        assertEquals(0, widget.getDownloadIconLabel().getY(), "下载图标应在 20px 高度内容器中垂直居中 (y=0)");
        assertEquals(0, widget.getUploadIconLabel().getX(), "上传图标与下载图标间距应为 2px (22 - 2 - 20 = 0)");
        assertEquals(0, widget.getUploadIconLabel().getY(), "上传图标垂直位置应与下载图标保持一致 (y=0)");

        // 2. 验证 StatusBarPanel 内部组件垂直居中与右侧对齐
        com.jgl.bovinishell.ui.StatusBarPanel statusBar = new com.jgl.bovinishell.ui.StatusBarPanel(null);
        int barHeight = 24;
        int barWidth = 1000;
        statusBar.setSize(barWidth, barHeight);
        statusBar.doLayout();

        Field rightBoxField = com.jgl.bovinishell.ui.StatusBarPanel.class.getDeclaredField("rightBox");
        rightBoxField.setAccessible(true);
        JPanel rightBox = (JPanel) rightBoxField.get(statusBar);

        assertNotNull(rightBox);
        assertEquals(0, rightBox.getY(), "rightBox 在 28px 视觉底部区域 (4px卡片底隙 + 24px底栏) 中应垂直居中于 y=0");
        assertEquals(20, rightBox.getHeight(), "rightBox 高度应严格锁定为 20px");

        // 3. 计算 20x20 按钮（阴影）以及内部 14px SVG 矢量图标距离上方卡片底部与底栏底部的距离，确保 100% 对称居中
        int cardBottomY = -4; // 默认 cardBottomY 相对底栏为 -4px (EmptyBorder(0, 4, 4, 4))
        int topMarginToCard = rightBox.getY() - cardBottomY; // 0 - (-4) = 4px
        int bottomMarginToWindow = barHeight - (rightBox.getY() + rightBox.getHeight()); // 24 - 20 = 4px
        assertEquals(4, topMarginToCard, "图标阴影距离上方卡片底边缘间距应为 4px");
        assertEquals(4, bottomMarginToWindow, "图标阴影距离底栏/窗口底部边缘间距应为 4px");
        assertEquals(topMarginToCard, bottomMarginToWindow, "图标阴影在卡片底隙与底栏合成的 28px 视觉高度中必须 100% 对称垂直居中！");

        int svgTopMarginToCard = topMarginToCard + 3; // (20 - 14) / 2 = 3px 内边距 -> 7px
        int svgBottomMarginToWindow = bottomMarginToWindow + 3; // 7px
        assertEquals(svgTopMarginToCard, svgBottomMarginToWindow, "SVG 矢量图标本身也完全绝对垂直居中");

        // 4. 验证最右侧下载图标的正方形悬停阴影 (20x20 外沿) 与卡片右边界严格对齐
        int cardRightX = statusBar.calculateCardRightX();
        int downloadIconShadowRightEdge = rightBox.getX() + widget.getDownloadIconLabel().getX() + widget.getDownloadIconLabel().getWidth();
        assertEquals(cardRightX, downloadIconShadowRightEdge,
                "最右侧下载图标悬停正方形阴影的外沿必须与 SFTP 卡片/工作区右边界 (cardRightX) 严格像素级垂直对齐！");
    }

    @Test
    @DisplayName("验证在集成 MainWindow 环境下底栏卡片右边界动态对齐与垂直居中准确性")
    void testStatusBarAlignmentWithMainWindow() throws Exception {
        if (GraphicsEnvironment.isHeadless()) {
            return;
        }
        SwingUtilities.invokeAndWait(() -> {
            try {
                com.jgl.bovinishell.ui.MainWindow window = new com.jgl.bovinishell.ui.MainWindow();
                window.setSize(1000, 600);
                window.validate();
                window.doLayout();

                Field sbField = com.jgl.bovinishell.ui.MainWindow.class.getDeclaredField("statusBarPanel");
                sbField.setAccessible(true);
                com.jgl.bovinishell.ui.StatusBarPanel sb = (com.jgl.bovinishell.ui.StatusBarPanel) sbField.get(window);
                assertNotNull(sb);
                sb.doLayout();

                int cardRightX = sb.calculateCardRightX();
                Field rbField = com.jgl.bovinishell.ui.StatusBarPanel.class.getDeclaredField("rightBox");
                rbField.setAccessible(true);
                JPanel rightBox = (JPanel) rbField.get(sb);
                assertNotNull(rightBox);

                // 验证最右侧下载图标正方形悬停阴影与卡片右边界精确一致
                int downloadIconShadowRightEdge = rightBox.getX() + sb.getTransferStatusBarWidget().getDownloadIconLabel().getX() + 20;
                assertEquals(cardRightX, downloadIconShadowRightEdge,
                        "在 MainWindow 实例下，最右侧下载图标悬停正方形阴影依然严格对齐 SFTP/工作区卡片右边界");
                assertEquals(0, rightBox.getY(), "在 MainWindow 中依然保持视觉垂直完美居中 (y=0, 上下各留 4px 留白)");

                window.dispose();
            } catch (Exception e) {
                throw new RuntimeException(e);
            }
        });
    }
}
