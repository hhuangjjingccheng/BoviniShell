package com.jgl.bovinishell.ui;

import com.google.inject.AbstractModule;
import com.google.inject.Guice;
import com.google.inject.Injector;
import com.google.inject.name.Names;
import com.jgl.bovinishell.core.AppContext;
import com.jgl.bovinishell.core.EventBusManager;
import com.jgl.bovinishell.infrastructure.storage.DataStorageService;
import com.jgl.bovinishell.infrastructure.storage.JsonFileDataStorageService;
import com.jgl.bovinishell.model.NotificationItem;
import com.jgl.bovinishell.repository.NotificationRepository;
import com.jgl.bovinishell.repository.impl.JsonNotificationRepository;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import com.jgl.bovinishell.utils.ThemeUtils;

import javax.swing.*;
import javax.swing.text.DefaultCaret;
import java.awt.*;
import java.nio.file.Path;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

public class NotificationPanelTest {

    @TempDir
    static Path tempDir;

    @BeforeAll
    static void initAll() {
        if (!GraphicsEnvironment.isHeadless()) {
            ThemeUtils.initLookAndFeel();
        }
    }

    @BeforeEach
    void setUp() {
        String testDataDir = tempDir.toAbsolutePath().toString();
        Injector testInjector = Guice.createInjector(new AbstractModule() {
            @Override
            protected void configure() {
                bindConstant().annotatedWith(Names.named("app.data.dir")).to(testDataDir);
                bind(DataStorageService.class).to(JsonFileDataStorageService.class).asEagerSingleton();
                bind(com.jgl.bovinishell.repository.ConfigRepository.class).to(com.jgl.bovinishell.repository.impl.JsonConfigRepository.class).asEagerSingleton();
                bind(EventBusManager.class).asEagerSingleton();
                bind(NotificationRepository.class).to(JsonNotificationRepository.class).asEagerSingleton();
            }
        });
        AppContext.setInjectorForTesting(testInjector);
    }

    @AfterEach
    void tearDown() {
        AppContext.shutdown();
    }

    @Test
    void testCardLayoutAndSizing() {
        org.junit.jupiter.api.Assumptions.assumeFalse(GraphicsEnvironment.isHeadless(),
                "Headless CI environment cannot instantiate top-level JFrame");
        JFrame frame = new JFrame();
        // 去除窗口装饰：Windows 下带装饰 Frame 左右各占 7px 系统边框，会导致面板实际宽度小于 setFrameBounds 的宽度
        frame.setUndecorated(true);
        NotificationPanel panel = new NotificationPanel();
        panel.addNotification(new NotificationItem("日志发送", "日志发送成功！感谢您的反馈。", "2026/9/8 10:34", null, null, NotificationItem.NotificationType.INFO));
        panel.addNotification(new NotificationItem("SSH 连接成功", "已成功建立与 root@192.168.20.230 的安全终端连接", "2026/9/8 15:53", null, null, NotificationItem.NotificationType.SUCCESS));
        frame.getContentPane().add(panel);
        frame.addNotify();
        frame.setBounds(0, 0, 260, 600);
        frame.validate();

        System.out.println("=== DUMPING NOTIFICATION PANEL (260px) ===");
        dump(panel, 0);
        assertNotNull(panel);

        // 验证通知数据项时间格式
        assertEquals("2026/9/8 15:53", panel.getItems().get(0).getTime());

        // 验证卡片内文本区域宽度已优化
        JScrollPane scroll = (JScrollPane) panel.getComponent(1);
        JPanel listPanel = (JPanel) scroll.getViewport().getView();
        JPanel firstCard = (JPanel) listPanel.getComponent(0);
        
        BorderLayout cardLayout = (BorderLayout) firstCard.getLayout();
        // card 的 EAST 不再放置 timeLbl，避免竖向挤压正文区域
        assertNull(cardLayout.getLayoutComponent(BorderLayout.EAST), "Card EAST should be null so subtitle gets full width");

        JPanel content = (JPanel) cardLayout.getLayoutComponent(BorderLayout.CENTER);
        Component subArea = content.getComponent(2); // 0=titleRow, 1=filler, 2=subArea
        JPanel titleRow = (JPanel) content.getComponent(0);
        Component timeLbl = ((BorderLayout) titleRow.getLayout()).getLayoutComponent(BorderLayout.EAST);

        int timeRight = timeLbl.getX() + timeLbl.getWidth();
        int subRight = subArea.getX() + subArea.getWidth();
        System.out.println("=== COMPONENT ALIGNMENT DEBUG ===");
        System.out.println("TitleRow bounds: " + titleRow.getBounds());
        System.out.println("TimeLbl bounds: " + timeLbl.getBounds() + ", right edge = " + timeRight);
        System.out.println("SubArea bounds: " + subArea.getBounds() + ", right edge = " + subRight);
        JTextArea ta = (JTextArea) subArea;
        System.out.println("SubArea insets: " + ta.getInsets() + ", margin: " + ta.getMargin() + ", border: " + ta.getBorder());

        // 验证通知正文右边缘与时间的右边缘完美对齐
        assertEquals(content.getWidth(), timeRight, "Time label right edge must align to content right edge");
        assertEquals(content.getWidth(), subRight, "SubArea right edge must align to content right edge (matching timeLbl right edge)");
        assertEquals(new Insets(0, 0, 0, 0), ta.getInsets(), "SubArea must have 0 insets to allow text to extend right up to the edge");
        assertEquals(new Insets(0, 0, 0, 0), ta.getMargin(), "SubArea must have 0 margin");

        // 渲染测试快照
        java.awt.image.BufferedImage img = new java.awt.image.BufferedImage(260, 200, java.awt.image.BufferedImage.TYPE_INT_ARGB);
        Graphics2D g2 = img.createGraphics();
        panel.paint(g2);
        g2.dispose();

        // 验证拉伸至 300px 时，subtitle 文本区域随之自适应拉伸且保持右对齐
        // 由于采用了 Overlay 悬浮滚动条布局，即使出现滚动条也不会挤压卡片宽度
        frame.setBounds(0, 0, 300, 600);
        frame.validate();
        int expectedContentW = 300 - 20 - 20 - 24;
        assertEquals(expectedContentW, content.getWidth(), "Content width should expand at 300px panel width without being shrunk by scrollbar");
        assertEquals(content.getWidth(), subArea.getWidth(), "Subtitle text area should match content width at 300px panel width");
    }

    @Test
    void testOverlayScrollBarLayout() {
        org.junit.jupiter.api.Assumptions.assumeFalse(GraphicsEnvironment.isHeadless(),
                "Headless CI environment cannot instantiate top-level JFrame");
        JFrame frame = new JFrame();
        frame.setUndecorated(true);
        NotificationPanel panel = new NotificationPanel();
        // 添加 10 条通知以撑满高度并触发垂直滚动条
        for (int i = 0; i < 10; i++) {
            panel.addNotification(new NotificationItem(
                    "SSH 连接成功",
                    "已成功建立与 root@192.168.20.230 的安全终端连接",
                    "2026/9/8 16:26",
                    null, null,
                    NotificationItem.NotificationType.SUCCESS
            ));
        }
        frame.getContentPane().add(panel);
        frame.addNotify();
        frame.setBounds(0, 0, 260, 500);
        frame.validate();

        JScrollPane scroll = (JScrollPane) panel.getComponent(1);
        JScrollBar vsb = scroll.getVerticalScrollBar();
        JPanel listPanel = (JPanel) scroll.getViewport().getView();
        JPanel firstCard = (JPanel) listPanel.getComponent(0);

        // 1. 验证垂直滚动条已触发并显示
        org.junit.jupiter.api.Assertions.assertTrue(vsb.isVisible(), "Vertical scrollbar should be visible when content overflows");

        // 2. 验证视口未被滚动条挤压，视口宽度始终等于容器宽度 (260px)
        assertEquals(260, scroll.getViewport().getWidth(), "Viewport should take full width without shrinking");

        // 3. 验证卡片宽度保持为 240px (260 - 左右边距各10px)
        assertEquals(240, firstCard.getWidth(), "Card width must remain 240px even when scrollbar is visible");

        // 4. 验证正文区域宽度保持为 196px (240 - 20内边距 - 24图标区)
        JPanel content = (JPanel) ((BorderLayout) firstCard.getLayout()).getLayoutComponent(BorderLayout.CENTER);
        assertEquals(196, content.getWidth(), "Content width must remain 196px");

        // 5. 验证滚动条位置悬浮在右侧 10px 间隙内 (x >= 240, 不与 0~240 的卡片冲突)
        org.junit.jupiter.api.Assertions.assertTrue(vsb.getX() >= 240, "Scrollbar should be positioned within the 10px right margin");

        // 6. 验证长连接文本的高度对应 2 行（而不是被挤压成 3 行）
        JTextArea subArea = (JTextArea) content.getComponent(2);
        System.out.println("SubArea bounds: " + subArea.getBounds() + ", prefSize: " + subArea.getPreferredSize() + ", font: " + subArea.getFont());
        FontMetrics fm = subArea.getFontMetrics(subArea.getFont());
        System.out.println("Font lineHeight: " + fm.getHeight());
        int estimatedLines = (int) Math.round((double) subArea.getPreferredSize().height / fm.getHeight());
        System.out.println("Estimated wrapped lines: " + estimatedLines);
        org.junit.jupiter.api.Assertions.assertTrue(estimatedLines <= 2, "Subtitle text should wrap in 2 lines, not 3");
        frame.dispose();
    }

    @Test
    void testEmptyStateRendering() {
        org.junit.jupiter.api.Assumptions.assumeFalse(GraphicsEnvironment.isHeadless(),
                "Headless CI environment cannot instantiate top-level JFrame");
        NotificationRepository repo = AppContext.getService(NotificationRepository.class);
        if (repo != null) {
            repo.clearAll();
        }
        JFrame frame = new JFrame();
        NotificationPanel panel = new NotificationPanel();
        frame.getContentPane().add(panel);
        frame.addNotify();
        frame.setBounds(0, 0, 240, 320);
        frame.validate();

        assertEquals(0, panel.getItems().size(), "当 notifications.json 为空时，通知列表应严格为 0 条，不展示任何硬编码演示通知");

        java.awt.image.BufferedImage img = new java.awt.image.BufferedImage(240, 320, java.awt.image.BufferedImage.TYPE_INT_ARGB);
        Graphics2D g2 = img.createGraphics();
        panel.paint(g2);
        g2.dispose();
    }

    @Test
    void testNotificationContentIsSelectableAndCopyable() throws Exception {
        SwingUtilities.invokeAndWait(() -> {
            NotificationPanel panel = new NotificationPanel();
            NotificationItem item = new NotificationItem(
                    "Git 推送失败",
                    "Git Commit 失败: On branch main",
                    "2026/12/25 16:07",
                    null, null,
                    NotificationItem.NotificationType.ERROR
            );
            panel.addNotification(item);

            JScrollPane scroll = (JScrollPane) panel.getComponent(1);
            JPanel listPanel = (JPanel) scroll.getViewport().getView();
            JPanel card = (JPanel) listPanel.getComponent(0);
            JPanel content = (JPanel) ((BorderLayout) card.getLayout()).getLayoutComponent(BorderLayout.CENTER);
            JPanel titleRow = (JPanel) content.getComponent(0);
            JTextArea titleArea = (JTextArea) ((BorderLayout) titleRow.getLayout()).getLayoutComponent(BorderLayout.CENTER);
            JTextArea subArea = (JTextArea) content.getComponent(2);

            for (JTextArea area : new JTextArea[]{titleArea, subArea}) {
                assertFalse(area.isEditable(), "通知文本必须保持只读");
                assertTrue(area.isFocusable(), "通知文本必须可聚焦以支持划词选中与 Cmd+C / Ctrl+C 复制");
                assertNotNull(area.getComponentPopupMenu(), "通知文本应挂载右键复制/全选菜单");
                assertTrue(area.getComponentPopupMenu().getComponentCount() >= 2, "右键菜单应包含复制与全选操作");
                if (area.getCaret() instanceof DefaultCaret caret) {
                    assertEquals(DefaultCaret.NEVER_UPDATE, caret.getUpdatePolicy(),
                            "只读通知文本应关闭自动滚底策略，避免长内容导致列表跳转");
                }
            }

            subArea.select(0, 10);
            assertEquals("Git Commit", subArea.getSelectedText(), "通知正文应支持精确划词选中");
            assertEquals("Git 推送失败\nGit Commit 失败: On branch main",
                    NotificationPanel.formatNotificationCopyText(item));
        });
    }

    private void dump(Component c, int indent) {
        String pad = "  ".repeat(indent);
        System.out.printf("%s%s bounds=%s pref=%s\n", pad, c.getClass().getSimpleName(), c.getBounds(), c.getPreferredSize());
        if (c instanceof Container) {
            for (Component child : ((Container) c).getComponents()) {
                dump(child, indent + 1);
            }
        }
    }
}
