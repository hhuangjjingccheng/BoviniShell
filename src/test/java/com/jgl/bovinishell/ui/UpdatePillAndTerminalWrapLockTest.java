package com.jgl.bovinishell.ui;

import com.jediterm.core.util.CellPosition;
import com.jediterm.core.util.TermSize;
import com.jediterm.terminal.TtyConnector;
import com.jediterm.terminal.model.CharBuffer;
import com.jediterm.terminal.model.TerminalTextBuffer;
import com.jediterm.terminal.ui.TerminalPanel;
import com.jgl.bovinishell.config.AppIcons;
import com.jgl.bovinishell.config.I18nKeys;
import com.jgl.bovinishell.core.EventBusManager;
import com.jgl.bovinishell.core.event.TerminalWrapModeChangedEvent;
import com.jgl.bovinishell.core.event.UpdateAvailableEvent;
import com.jgl.bovinishell.updater.ReleaseInfo;
import com.jgl.bovinishell.utils.I18nUtils;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import javax.swing.JButton;
import javax.swing.JScrollBar;
import javax.swing.SwingUtilities;
import java.awt.Color;
import java.awt.Component;
import java.awt.Container;
import java.awt.Dimension;
import java.awt.Graphics2D;
import java.awt.image.BufferedImage;
import java.io.IOException;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;

import static org.junit.jupiter.api.Assertions.*;

/**
 * 顶栏「Update BoviniShell」更新胶囊按钮与右侧底部终端换行锁（🔓/🔒）+ 横向滚动条综合测试。
 */
class UpdatePillAndTerminalWrapLockTest {

    @AfterEach
    void tearDown() {
        SwingTerminalPanel.setGlobalNoWrapLocked(false);
    }

    @Test
    @DisplayName("1. 顶栏 Update BoviniShell 按钮默认隐藏，收到 UpdateAvailableEvent 后自动展示并支持紧凑模式与离屏绘制")
    void topBarUpdatePillReactsToUpdateAvailableEvent() throws Exception {
        TopBarPanel topBar = new TopBarPanel();
        JButton updateBtn = topBar.getUpdateAppBtn();
        assertNotNull(updateBtn, "TopBarPanel 应包含 Update BoviniShell 更新按钮");
        assertEquals("Update BoviniShell", updateBtn.getText());
        assertFalse(updateBtn.isVisible(), "未检测到更新时 Update BoviniShell 按钮应默认隐藏");

        ReleaseInfo mockRelease = new ReleaseInfo(
                "v9.9.9", "9.9.9", "v9.9.9", "Release notes",
                "https://github.com/hhuangjjingccheng/BoviniShell/releases/tag/v9.9.9",
                "2026-12-24T00:00:00Z", "BoviniShell-9.9.9-fat.jar",
                "https://example.com/BoviniShell-9.9.9-fat.jar", "", 1024L, ""
        );
        EventBusManager.post(new UpdateAvailableEvent(mockRelease, true));
        flushEdt();

        assertTrue(updateBtn.isVisible(), "检测到新版本后顶栏应显示 Update BoviniShell 按钮");
        assertTrue(updateBtn.getToolTipText().contains("9.9.9"), "Tooltip 应提示新版本号");

        // 验证常规模式与紧凑模式高度及离屏绘制无异常
        assertEquals(26, updateBtn.getPreferredSize().height);
        topBar.applyCompactMode(true);
        assertEquals(22, updateBtn.getPreferredSize().height);
        topBar.applyCompactMode(false);

        Dimension pref = updateBtn.getPreferredSize();
        updateBtn.setSize(pref);
        BufferedImage img = new BufferedImage(pref.width, pref.height, BufferedImage.TYPE_INT_ARGB);
        Graphics2D g2 = img.createGraphics();
        try {
            assertDoesNotThrow(() -> updateBtn.paint(g2));
        } finally {
            g2.dispose();
        }

        // 收到已是最新事件后自动隐藏
        EventBusManager.post(new UpdateAvailableEvent(mockRelease, false));
        flushEdt();
        assertFalse(updateBtn.isVisible(), "无可用更新时应重新隐藏 Update BoviniShell 按钮");
    }

    @Test
    @DisplayName("2. 底栏右下角锁图标与上传/下载同水平线、同 20x20(14px) 尺寸，支持开锁/关锁切换与全局状态联动")
    void statusBarWrapLockToggleMatchesTransferIconsAndSvg() throws Exception {
        assertNotNull(AppIcons.LOCK.get(AppIcons.SIZE_SMALL), "lock.svg 矢量图标应可正常加载");
        assertNotNull(AppIcons.UNLOCK.get(AppIcons.SIZE_SMALL), "unlock.svg 矢量图标应可正常加载");

        StatusBarPanel statusBar = new StatusBarPanel(null);
        statusBar.setSize(1000, 24);
        statusBar.doLayout();

        StatusBarPanel.WrapLockToggleButton lockBtn = statusBar.getTerminalWrapLockBtn();
        assertNotNull(lockBtn, "底栏右侧应挂载终端换行锁定按钮");
        assertFalse(lockBtn.isLocked(), "默认应为开锁状态（自动换行开启）");
        assertEquals(I18nUtils.getString(I18nKeys.TERMINAL_WRAP_LOCK_TOOLTIP_UNLOCKED), lockBtn.getToolTipText());

        // 与上传/下载按钮保持完全一致的 20x20 尺寸、14px 图标大小与同一水平线 (y=0, h=20)
        assertEquals(20, lockBtn.getWidth(), "锁按钮宽度应与上传/下载按钮一致为 20px");
        assertEquals(20, lockBtn.getHeight(), "锁按钮高度应与上传/下载按钮一致为 20px");
        assertEquals(AppIcons.SIZE_SMALL, lockBtn.getIcon().getIconWidth(), "锁图标宽度应与上传/下载图标一致为 14px");
        assertEquals(AppIcons.SIZE_SMALL, lockBtn.getIcon().getIconHeight(), "锁图标高度应与上传/下载图标一致为 14px");
        assertEquals(statusBar.getRightBox().getY(), lockBtn.getY(), "锁图标 Y 坐标应与上传/下载所在 rightBox 严格处于同一水平线");
        assertEquals(statusBar.getRightBox().getHeight(), lockBtn.getHeight(), "锁图标高度应与上传/下载所在 rightBox 严格一致");
        assertTrue(lockBtn.getX() >= statusBar.calculateCardRightX(), "锁图标应位于下载图标右侧的底栏最右列，不挤压卡片右边界对齐");

        // 点击切换为关锁状态
        lockBtn.doClick();
        flushEdt();
        assertTrue(statusBar.isTerminalNoWrapLocked());
        assertTrue(lockBtn.isLocked());
        assertTrue(SwingTerminalPanel.isGlobalNoWrapLocked());
        assertEquals(I18nUtils.getString(I18nKeys.TERMINAL_WRAP_LOCK_TOOLTIP_LOCKED), lockBtn.getToolTipText());

        // 离屏绘制开锁与关锁态均不抛异常
        BufferedImage img = new BufferedImage(20, 20, BufferedImage.TYPE_INT_ARGB);
        Graphics2D g2 = img.createGraphics();
        try {
            assertDoesNotThrow(() -> lockBtn.paint(g2));
            lockBtn.doClick();
            flushEdt();
            assertFalse(lockBtn.isLocked());
            assertFalse(SwingTerminalPanel.isGlobalNoWrapLocked());
            assertDoesNotThrow(() -> lockBtn.paint(g2));
        } finally {
            g2.dispose();
        }
    }

    @Test
    @DisplayName("3. 终端在开锁态自动换行、关锁态扩展列宽禁止换行并启用底部横向滚动条左右滑动")
    void terminalNoWrapModeExpandsColumnsAndScrollsHorizontally() throws Exception {
        TtyConnector dummyConnector = new TtyConnector() {
            @Override
            public void close() {
            }

            @Override
            public String getName() {
                return "dummy";
            }

            @Override
            public int read(char[] buf, int offset, int length) throws IOException {
                try {
                    Thread.sleep(60_000);
                } catch (InterruptedException e) {
                    Thread.currentThread().interrupt();
                }
                return -1;
            }

            @Override
            public void write(byte[] bytes) {
            }

            @Override
            public boolean isConnected() {
                return true;
            }

            @Override
            public void write(String string) {
            }

            @Override
            public int waitFor() {
                return 0;
            }

            @Override
            public boolean ready() {
                return false;
            }
        };

        SwingTerminalPanel termPanel = new SwingTerminalPanel(null, null, dummyConnector);
        try {
            termPanel.setSize(400, 260);
            layoutRecursively(termPanel);
            TerminalPanel inner = termPanel.getTerminalPanel();
            assertNotNull(inner);

            JScrollBar hBar = termPanel.getHorizontalScrollBar();
            assertNotNull(hBar, "SwingTerminalPanel 底部应包含横向滚动条");
            assertEquals(JScrollBar.HORIZONTAL, hBar.getOrientation());

            // 1. 开锁态：不显示横向滚动条，列宽随视口宽度自适应
            assertFalse(termPanel.isNoWrapLocked());
            assertFalse(hBar.isVisible());
            assertEquals(0, inner.getX(), "开锁态内部 TerminalPanel X 偏移应为 0");
            TermSize unlockedSize = inner.getTerminalSizeFromComponent();
            assertNotNull(unlockedSize);
            assertTrue(unlockedSize.getColumns() < SwingTerminalPanel.NO_WRAP_VIRTUAL_COLUMNS,
                    "开锁态列宽应贴合视口宽度以实现自动换行: cols=" + unlockedSize.getColumns());

            // 2. 广播关锁事件：显示横向滚动条，终端列宽扩展至 NO_WRAP_VIRTUAL_COLUMNS (512)
            EventBusManager.post(new TerminalWrapModeChangedEvent(true));
            flushEdt();
            layoutRecursively(termPanel);

            assertTrue(termPanel.isNoWrapLocked());
            assertTrue(hBar.isVisible(), "关锁态底部横向滚动条必须显示");
            TermSize lockedSize = inner.getTerminalSizeFromComponent();
            assertNotNull(lockedSize);
            assertEquals(SwingTerminalPanel.NO_WRAP_VIRTUAL_COLUMNS, lockedSize.getColumns(),
                    "关锁态应扩展虚拟列宽防止字符自动换行");

            // 写入一条 220 列超长日志（从第 0 列起始的单一文本段）到缓冲区并同步横向滚动条范围
            TerminalTextBuffer buffer = inner.getTerminalTextBuffer();
            String longLine = "M".repeat(220);
            buffer.lock();
            try {
                buffer.resize(new TermSize(SwingTerminalPanel.NO_WRAP_VIRTUAL_COLUMNS, 24),
                        new CellPosition(1, 1), null);
                buffer.writeString(0, 1, new CharBuffer(longLine));
            } finally {
                buffer.unlock();
            }
            termPanel.syncHorizontalScrollBarRange();
            assertTrue(hBar.getMaximum() > hBar.getVisibleAmount(),
                    "存在超长行时横向滚动条最大值应大于视口宽度，支持左右滑动");

            // 向右滚动 180px（远超 4px 基础 inset），验证左侧区域依然完整渲染文字而不被 JediTerm xCoord<0 丢弃
            termPanel.scrollHorizontallyBy(180);
            assertEquals(180, termPanel.getHorizontalScrollOffsetPx(), "向右滑动后横向像素偏移应精确为 180px");
            assertEquals(-180, inner.getX(), "水平视口应将 TerminalPanel 向左平移 180px");

            BufferedImage rendered = new BufferedImage(400, 260, BufferedImage.TYPE_INT_ARGB);
            Graphics2D rg = rendered.createGraphics();
            try {
                rg.setColor(Color.BLACK);
                rg.fillRect(0, 0, 400, 260);
                termPanel.paint(rg);
            } finally {
                rg.dispose();
            }
            int bgRgb = rendered.getRGB(10, 200);
            int leftHalfInkPixels = 0;
            for (int y = 0; y < 40; y++) {
                for (int x = 8; x < 160; x++) {
                    if (rendered.getRGB(x, y) != bgRgb) {
                        leftHalfInkPixels++;
                    }
                }
            }
            assertTrue(leftHalfInkPixels > 40,
                    "向右滚动 180px 后，视口左半区域 [8, 160) 必须完整渲染从第 0 列开始的文本，禁止大面积空白截断: inkPixels=" + leftHalfInkPixels);

            // 3. 切回开锁态：重置偏移、隐藏横向滚动条并恢复按视口自动换行
            EventBusManager.post(new TerminalWrapModeChangedEvent(false));
            flushEdt();
            layoutRecursively(termPanel);
            assertFalse(termPanel.isNoWrapLocked());
            assertFalse(hBar.isVisible());
            assertEquals(0, termPanel.getHorizontalScrollOffsetPx());
            assertEquals(0, inner.getX(), "切回开锁态后 TerminalPanel X 坐标应归零");
            assertEquals(220, SwingTerminalPanel.measureDisplayColumns(longLine + "   "));
            assertEquals(4, SwingTerminalPanel.measureDisplayColumns("中文"));
        } finally {
            termPanel.close();
        }
    }

    private static void layoutRecursively(Container container) {
        container.doLayout();
        for (Component child : container.getComponents()) {
            if (child instanceof Container sub) {
                layoutRecursively(sub);
            }
        }
    }

    private static void flushEdt() throws Exception {
        CountDownLatch latch = new CountDownLatch(1);
        SwingUtilities.invokeLater(latch::countDown);
        assertTrue(latch.await(5, TimeUnit.SECONDS));
    }
}
