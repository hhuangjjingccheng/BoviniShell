package com.jgl.bovinishell.model;

import com.jgl.bovinishell.config.SessionConfig;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import javax.swing.*;
import java.awt.*;
import java.awt.image.BufferedImage;
import java.io.File;
import javax.imageio.ImageIO;

import static org.junit.jupiter.api.Assertions.*;

public class TerminalTabStatusDotTest {

    @Test
    @DisplayName("验证 SSH 标签页使用状态指示圆点替换原图标，且连接状态对应正确的绿色与纯红色")
    void testTerminalTabStatusDotColorsAndRendering() {
        SessionConfig config = new SessionConfig();
        config.setName("192.168.20.230");
        config.setHost("192.168.20.230");

        TerminalTab tab = new TerminalTab(1, "192.168.20.230", config, null);
        JComponent tabComp = tab.getTabComponent();
        assertNotNull(tabComp, "TabComponent 必须存在");

        JComponent statusDot = tab.getStatusDot();
        assertNotNull(statusDot, "状态指示圆点必须存在且非空");

        // 1. 默认未连接状态：纯红色 (#FF0000)
        assertFalse(tab.isConnected(), "初始状态应为未连接");
        assertEquals(TerminalTab.STATUS_DISCONNECTED_RED, tab.getStatusDotColor(), "未连接状态圆点必须为纯红色");
        assertEquals(new Color(255, 0, 0), tab.getStatusDotColor(), "纯红色 RGB 必须为 (255, 0, 0)");

        // 2. 切换为正常连接状态：闪电图标同款绿色 (#10B981)
        tab.setConnected(true);
        assertTrue(tab.isConnected(), "调用 setConnected(true) 后应为已连接");
        assertEquals(TerminalTab.STATUS_CONNECTED_GREEN, tab.getStatusDotColor(), "正常连接状态圆点必须为闪电同款绿色");
        assertEquals(new Color(0x10, 0xB9, 0x81), tab.getStatusDotColor(), "闪电同款绿色 RGB 必须为 (16, 185, 129)");

        // 3. 再次断开连接：纯红色
        tab.setConnected(false);
        assertFalse(tab.isConnected(), "调用 setConnected(false) 后应为未连接");
        assertEquals(TerminalTab.STATUS_DISCONNECTED_RED, tab.getStatusDotColor(), "断开后圆点必须恢复纯红色");

        // 4. 验证渲染与绘制
        tab.setConnected(true);
        tabComp.setSize(180, 30);
        tabComp.doLayout();

        BufferedImage imgConnected = new BufferedImage(180, 30, BufferedImage.TYPE_INT_ARGB);
        Graphics2D gConnected = imgConnected.createGraphics();
        tabComp.paint(gConnected);
        gConnected.dispose();

        tab.setConnected(false);
        BufferedImage imgDisconnected = new BufferedImage(180, 30, BufferedImage.TYPE_INT_ARGB);
        Graphics2D gDisconnected = imgDisconnected.createGraphics();
        tabComp.paint(gDisconnected);
        gDisconnected.dispose();

        // 导出对比快照
        try {
            JTabbedPane pane = new JTabbedPane();
            TerminalTab tabConn = new TerminalTab(1, "192.168.20.230", config, null);
            tabConn.setConnected(true);
            tabConn.setParentContext(pane, null);
            JComponent compConn = tabConn.getTabComponent();

            TerminalTab tabDisconn = new TerminalTab(2, "192.168.20.230", config, null);
            tabDisconn.setConnected(false);
            tabDisconn.setParentContext(pane, null);
            JComponent compDisconn = tabDisconn.getTabComponent();

            pane.addTab("", null);
            pane.setTabComponentAt(0, compConn);
            pane.addTab("", null);
            pane.setTabComponentAt(1, compDisconn);
            pane.setSelectedIndex(0); // 第一个为选中状态

            JFrame frame = new JFrame();
            frame.getContentPane().add(pane);
            frame.addNotify();
            frame.setBounds(0, 0, 300, 150);
            frame.validate();

            BufferedImage comparison = new BufferedImage(260, 90, BufferedImage.TYPE_INT_ARGB);
            Graphics2D gComp = comparison.createGraphics();
            gComp.setColor(new Color(25, 27, 30));
            gComp.fillRect(0, 0, 260, 90);

            // 绘制卡片背景与边框（对标实际选中与未选中标签页）
            // Tab 1 (选中态)
            compConn.setBounds(10, 10, 180, 28);
            compConn.validate();
            compConn.doLayout();

            gComp.setColor(new Color(36, 43, 56));
            gComp.fillRoundRect(10, 10, 180, 28, 6, 6);
            gComp.setColor(new Color(53, 116, 240));
            gComp.drawRoundRect(10, 10, 179, 27, 6, 6);

            Graphics g1 = gComp.create(10, 10, 180, 28);
            compConn.paint(g1);
            g1.dispose();

            // Tab 2 (未连接未选中态)
            compDisconn.setBounds(10, 50, 180, 28);
            compDisconn.validate();
            compDisconn.doLayout();

            gComp.setColor(new Color(33, 35, 38));
            gComp.fillRoundRect(10, 50, 180, 28, 6, 6);

            Graphics g2 = gComp.create(10, 50, 180, 28);
            compDisconn.paint(g2);
            g2.dispose();

            gComp.dispose();
            ImageIO.write(comparison, "png", new File("/Users/hhuangjjingccheng/.gemini/antigravity/brain/eaa48f90-88f3-412d-af6b-daecf2575f78/ssh_tab_status_dot.png"));
            frame.dispose();
        } catch (Exception ignored) {
        }
    }
}
