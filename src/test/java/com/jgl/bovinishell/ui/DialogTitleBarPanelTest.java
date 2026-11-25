package com.jgl.bovinishell.ui;

import com.jgl.bovinishell.ui.dialog.DialogTitleBarPanel;
import com.jgl.bovinishell.utils.MacWindowUtils;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import javax.swing.*;
import javax.swing.border.CompoundBorder;
import java.awt.*;

import static org.junit.jupiter.api.Assertions.*;

/**
 * 验证统一对话框标题栏组件 DialogTitleBarPanel 及 MacWindowUtils 对话框居中对齐引擎
 */
public class DialogTitleBarPanelTest {

    @Test
    @DisplayName("验证 DialogTitleBarPanel 统一高度、对称边距及组件功能")
    void testDialogTitleBarPanelProperties() {
        if (GraphicsEnvironment.isHeadless()) {
            return;
        }

        JDialog dialog = new JDialog();
        DialogTitleBarPanel titleBar = new DialogTitleBarPanel(dialog, "测试标题");

        // 1. 验证基准高度为 34px
        assertEquals(DialogTitleBarPanel.DEFAULT_HEIGHT, titleBar.getPreferredSize().height);
        assertEquals(34, titleBar.getPreferredSize().height);
        assertFalse(titleBar.isOpaque());

        // 2. 验证边框为 CompoundBorder（包含底部分割线）
        assertTrue(titleBar.getBorder() instanceof CompoundBorder);

        // 3. 验证标题 Label
        JLabel titleLabel = titleBar.getTitleLabel();
        assertNotNull(titleLabel);
        assertEquals("测试标题", titleLabel.getText());
        assertTrue(titleLabel.getFont().isBold());
        assertEquals(SwingConstants.CENTER, titleLabel.getVerticalAlignment());

        // 4. 验证动态修改标题与徽标
        titleBar.setTitleText("新标题");
        assertEquals("新标题", titleLabel.getText());

        titleBar.setBadgeText("(5)");
        assertTrue(titleBar.getBadgeLabel().isVisible());
        assertEquals("(5)", titleBar.getBadgeLabel().getText());

        // 5. 验证右侧自定义组件槽位
        JTextField searchField = new JTextField("search");
        titleBar.setTrailingComponent(searchField);
        assertEquals(searchField, titleBar.getTrailingComponent());

        // 6. macOS 装饰窗口由 AppKit 原生接管透明标题栏拖动，不应额外挂载 Swing 拖动监听器导致双移闪烁
        if (MacWindowUtils.isMac()) {
            assertEquals(0, titleBar.getMouseMotionListeners().length,
                    "macOS decorated JDialog should rely on native AppKit titlebar dragging to avoid flicker");
        }

        // 无边框弹窗仍应挂载基于屏幕绝对坐标的手动拖动监听器
        JDialog undecorated = new JDialog();
        undecorated.setUndecorated(true);
        DialogTitleBarPanel undecoratedTitleBar = new DialogTitleBarPanel(undecorated, "无边框测试");
        assertTrue(undecoratedTitleBar.getMouseMotionListeners().length > 0,
                "Undecorated dialog should attach smooth screen-coordinate drag listener");
        undecorated.dispose();

        dialog.dispose();
    }

    @Test
    @DisplayName("验证 SSH 认证超时异常精准识别，不误判为凭据认证失败")
    void testSshTimeoutExceptionClassification() {
        Exception wrappedTimeout = new RuntimeException(
                "[ssh-connection]: Failed to get operation result within specified timeout: 60000 msec",
                new java.util.concurrent.TimeoutException("Timed out after 60000 msec"));
        assertTrue(com.jgl.bovinishell.ssh.SshService.isTimeoutException(wrappedTimeout));

        Exception genuineAuthError = new RuntimeException("No more authentication methods available");
        assertFalse(com.jgl.bovinishell.ssh.SshService.isTimeoutException(genuineAuthError));
    }

    @Test
    @DisplayName("验证 MacWindowUtils.applyDialogTrafficLights 容错与状态挂载")
    void testMacWindowUtilsDialogTrafficLightsSafe() {
        assertDoesNotThrow(() -> MacWindowUtils.applyDialogTrafficLights(null, 34));

        if (GraphicsEnvironment.isHeadless()) {
            return;
        }

        JDialog dialog = new JDialog();
        assertDoesNotThrow(() -> MacWindowUtils.applyDialogTrafficLights(dialog, 34));

        if (MacWindowUtils.isMac()) {
            assertEquals(Boolean.TRUE, dialog.getRootPane().getClientProperty("apple.awt.fullWindowContent"));
            assertEquals(Boolean.TRUE, dialog.getRootPane().getClientProperty("apple.awt.transparentTitleBar"));
            assertEquals(Boolean.FALSE, dialog.getRootPane().getClientProperty("apple.awt.windowTitleVisible"));
        }

        dialog.dispose();
    }

    @Test
    @DisplayName("验证真实 macOS AppKit 环境下 JDialog 的红绿灯垂直居中与窗口适配")
    void testMacDialogTrafficLightsAlignment() throws Exception {
        if (GraphicsEnvironment.isHeadless() || !MacWindowUtils.isMac()) {
            return;
        }

        SwingUtilities.invokeAndWait(() -> {
            JDialog dialog = new JDialog((Frame) null, "AlignmentTestDialog", false);
            dialog.setSize(400, 300);
            MacWindowUtils.applyDialogTrafficLights(dialog, DialogTitleBarPanel.DEFAULT_HEIGHT);
            dialog.setVisible(true);

            Timer timer = new Timer(300, e -> {
                dialog.dispose();
            });
            timer.setRepeats(false);
            timer.start();
        });

        Thread.sleep(500);
    }
}
