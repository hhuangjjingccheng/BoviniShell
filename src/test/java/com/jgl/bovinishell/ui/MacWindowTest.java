package com.jgl.bovinishell.ui;

import com.jgl.bovinishell.model.AreaType;
import com.jgl.bovinishell.utils.MacWindowUtils;
import org.junit.jupiter.api.Test;

import javax.swing.*;
import java.awt.*;
import java.awt.event.MouseEvent;
import java.awt.image.BufferedImage;

import static org.junit.jupiter.api.Assertions.*;

public class MacWindowTest {

    @Test
    void testMainQueueZoom() throws Exception {
        assertDoesNotThrow(() -> MacWindowUtils.toggleNativeZoom(null));

        if (!MacWindowUtils.isMac() || GraphicsEnvironment.isHeadless()) return;
        SwingUtilities.invokeAndWait(() -> {
            JFrame frame = new JFrame("TestZoomWindow");
            frame.setSize(400, 300);
            frame.setVisible(true);

            assertDoesNotThrow(() -> MacWindowUtils.toggleNativeZoom(frame));

            frame.dispose();
        });
    }

    @Test
    void testTopBarPanelPaintAndDoubleClick() throws Exception {
        SwingUtilities.invokeAndWait(() -> {
            TopBarPanel topBarPanel = new TopBarPanel();
            topBarPanel.setSize(800, 42);

            // 验证 paintComponent 清空与重绘无异常
            BufferedImage buffer = new BufferedImage(800, 42, BufferedImage.TYPE_INT_ARGB);
            Graphics2D g2 = buffer.createGraphics();
            try {
                assertDoesNotThrow(() -> topBarPanel.paint(g2));
            } finally {
                g2.dispose();
            }

            // 验证 centerBox 双击事件分发无异常
            MouseEvent doubleClick = new MouseEvent(
                    topBarPanel,
                    MouseEvent.MOUSE_CLICKED,
                    System.currentTimeMillis(),
                    0,
                    400,
                    20,
                    2,
                    false,
                    MouseEvent.BUTTON1
            );
            assertDoesNotThrow(() -> {
                for (var listener : topBarPanel.getMouseListeners()) {
                    listener.mouseClicked(doubleClick);
                }
            });
        });
    }

    @Test
    void testAreaWallpaperRendererDynamicResize() {
        AreaWallpaperRenderer renderer = AreaWallpaperRenderer.forArea(AreaType.EXPLORER);
        BufferedImage buffer1 = new BufferedImage(300, 200, BufferedImage.TYPE_INT_ARGB);
        Graphics2D g1 = buffer1.createGraphics();
        try {
            assertDoesNotThrow(() -> renderer.paintWallpaper(g1, 300, 200, 0, true));
        } finally {
            g1.dispose();
        }

        // 连续尺寸变化模拟 live resizing
        BufferedImage buffer2 = new BufferedImage(500, 400, BufferedImage.TYPE_INT_ARGB);
        Graphics2D g2 = buffer2.createGraphics();
        try {
            assertDoesNotThrow(() -> renderer.paintWallpaper(g2, 500, 400, 0, true));
        } finally {
            g2.dispose();
        }
    }
}
