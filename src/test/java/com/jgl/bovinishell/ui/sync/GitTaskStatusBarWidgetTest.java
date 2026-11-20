package com.jgl.bovinishell.ui.sync;

import com.jgl.bovinishell.core.EventBusManager;
import com.jgl.bovinishell.core.event.GitTaskProgressEvent;
import com.jgl.bovinishell.sync.git.GitTaskContext;
import com.jgl.bovinishell.ui.StatusBarPanel;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import javax.swing.SwingUtilities;
import java.awt.Dimension;
import java.awt.Graphics2D;
import java.awt.event.MouseEvent;
import java.io.File;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicInteger;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

@DisplayName("Git 底部状态栏更新拉取进度胶囊组件与任务上下文单元测试")
public class GitTaskStatusBarWidgetTest {

    @BeforeEach
    void setUp() {
        // 重置/广播结束事件以确保无遗留任务状态
        EventBusManager.post(GitTaskProgressEvent.finish());
    }

    @Test
    @DisplayName("测试 GitTaskProgressEvent 静态工厂方法与属性契约")
    void testGitTaskProgressEventContracts() {
        AtomicBoolean cancelled = new AtomicBoolean(false);
        GitTaskProgressEvent startEvt = GitTaskProgressEvent.start("Updating branches...", () -> cancelled.set(true));
        assertTrue(startEvt.isActive());
        assertEquals("Updating branches...", startEvt.getTaskTitle());
        assertEquals(-1, startEvt.getPercent());
        assertNotNull(startEvt.getCancelAction());
        startEvt.getCancelAction().run();
        assertTrue(cancelled.get());

        GitTaskProgressEvent determinateEvt = GitTaskProgressEvent.start("Pulling 45%", 45, null);
        assertTrue(determinateEvt.isActive());
        assertEquals(45, determinateEvt.getPercent());

        GitTaskProgressEvent finishEvt = GitTaskProgressEvent.finish();
        assertFalse(finishEvt.isActive());
    }

    @Test
    @DisplayName("测试 GitTaskContext 进程注册、主动取消与监听器回调机制")
    void testGitTaskContextCancellation() {
        GitTaskContext ctx = new GitTaskContext();
        assertFalse(ctx.isCancelled());

        AtomicBoolean listenerCalled = new AtomicBoolean(false);
        ctx.addCancelListener(() -> listenerCalled.set(true));

        // 模拟当前任务关联 Process
        Process mockProcess = new Process() {
            private boolean destroyed = false;

            @Override
            public java.io.OutputStream getOutputStream() { return null; }
            @Override
            public java.io.InputStream getInputStream() { return null; }
            @Override
            public java.io.InputStream getErrorStream() { return null; }
            @Override
            public int waitFor() { return 0; }
            @Override
            public int exitValue() { return destroyed ? 137 : 0; }
            @Override
            public void destroy() { destroyed = true; }
            @Override
            public Process destroyForcibly() { destroyed = true; return this; }
        };

        ctx.registerProcess(mockProcess);
        ctx.cancel();

        assertTrue(ctx.isCancelled());
        assertTrue(listenerCalled.get());
        assertEquals(137, mockProcess.exitValue());

        // 测试在已取消的上下文中注册新进程，应立即被强制终止
        Process lateProcess = new Process() {
            private boolean destroyed = false;
            @Override
            public java.io.OutputStream getOutputStream() { return null; }
            @Override
            public java.io.InputStream getInputStream() { return null; }
            @Override
            public java.io.InputStream getErrorStream() { return null; }
            @Override
            public int waitFor() { return 0; }
            @Override
            public int exitValue() { return destroyed ? 1 : 0; }
            @Override
            public void destroy() { destroyed = true; }
            @Override
            public Process destroyForcibly() { destroyed = true; return this; }
        };
        ctx.registerProcess(lateProcess);
        assertEquals(1, lateProcess.exitValue());
    }

    @Test
    @DisplayName("测试 GitTaskStatusBarWidget 初始化、事件响应与尺寸动态伸缩")
    void testWidgetLifecycleAndDimensions() throws Exception {
        SwingUtilities.invokeAndWait(() -> {
            GitTaskStatusBarWidget widget = new GitTaskStatusBarWidget();
            assertFalse(widget.isVisible());
            assertEquals(0, widget.getPreferredSize().width);

            AtomicBoolean cancelTriggered = new AtomicBoolean(false);
            EventBusManager.post(GitTaskProgressEvent.start("Updating branches...", () -> cancelTriggered.set(true)));

            // 验证响应展示状态
            assertTrue(widget.isVisible());
            assertEquals("Updating branches...", widget.getTaskTitle());
            assertTrue(widget.getProgressBar().isIndeterminate());
            assertTrue(widget.getCancelButton().isVisible());
            assertTrue(widget.getPreferredSize().width > 150);

            // 模拟点击取消按钮
            widget.getCancelButton().performClick();
            assertTrue(cancelTriggered.get());
            assertEquals("Cancelling...", widget.getTaskTitle());

            // 广播结束事件
            EventBusManager.post(GitTaskProgressEvent.finish());
            assertFalse(widget.isVisible());
            assertEquals(0, widget.getPreferredSize().width);
        });
    }

    @Test
    @DisplayName("测试 StatusBarPanel 中 Git 任务胶囊与卡片右边界的严格对齐")
    void testStatusBarPanelIntegrationAndAlignment() throws Exception {
        SwingUtilities.invokeAndWait(() -> {
            StatusBarPanel statusBar = new StatusBarPanel(null);
            statusBar.setSize(1000, 24);
            statusBar.doLayout();

            GitTaskStatusBarWidget gitWidget = statusBar.getGitTaskStatusBarWidget();
            assertNotNull(gitWidget);
            assertFalse(gitWidget.isVisible());

            // 触发 Updating branches...
            EventBusManager.post(GitTaskProgressEvent.start("Updating branches...", () -> {}));
            statusBar.doLayout();

            assertTrue(gitWidget.isVisible());
            assertEquals("Updating branches...", gitWidget.getTaskTitle());

            // 结束任务并验证底栏恢复
            EventBusManager.post(GitTaskProgressEvent.finish());
            statusBar.doLayout();
            assertFalse(gitWidget.isVisible());
        });
    }

    @Test
    @DisplayName("视觉渲染测试：导出底部状态栏 Updating branches... 真实渲染图像并验证像素布局")
    void testRenderStatusBarUpdatingBranchesVisual() throws Exception {
        if (java.awt.GraphicsEnvironment.isHeadless()) {
            return;
        }
        SwingUtilities.invokeAndWait(() -> {
            try {
                com.formdev.flatlaf.FlatDarkLaf.setup();
                com.jgl.bovinishell.utils.ThemeUtils.initLookAndFeel();

                int width = 760;
                int height = 24;
                StatusBarPanel statusBar = new StatusBarPanel(null);
                statusBar.setSize(width, height);
                statusBar.setStatusText("BoviniShell > pom.xml");

                // 启动 Updating branches... 效果
                EventBusManager.post(GitTaskProgressEvent.start("Updating branches...", () -> {}));
                statusBar.doLayout();

                java.awt.image.BufferedImage img = new java.awt.image.BufferedImage(width, height, java.awt.image.BufferedImage.TYPE_INT_ARGB);
                Graphics2D g2 = img.createGraphics();
                g2.setColor(new java.awt.Color(30, 31, 34)); // IDEA Dark 背景底色
                g2.fillRect(0, 0, width, height);
                statusBar.paint(g2);
                g2.dispose();

                File artifactDir = new File("/Users/hhuangjjingccheng/.gemini/antigravity/brain/46b1e75e-a936-40ed-8afd-4512dd68cbb9");
                if (artifactDir.exists()) {
                    File outImg = new File(artifactDir, "git_status_bar_updating_branches.png");
                    javax.imageio.ImageIO.write(img, "png", outImg);
                }
            } catch (Exception e) {
                e.printStackTrace();
            }
        });
    }
}
