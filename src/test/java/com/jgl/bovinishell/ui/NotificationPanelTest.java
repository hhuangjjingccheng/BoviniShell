package com.jgl.bovinishell.ui;

import com.jgl.bovinishell.model.NotificationItem;
import org.junit.jupiter.api.Test;

import javax.swing.*;
import java.awt.*;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;

public class NotificationPanelTest {

    @Test
    void testCardLayoutAndSizing() {
        JFrame frame = new JFrame();
        NotificationPanel panel = new NotificationPanel();
        frame.getContentPane().add(panel);
        frame.addNotify();
        frame.setBounds(0, 0, 210, 600);
        frame.validate();

        System.out.println("=== DUMPING NOTIFICATION PANEL (210px) ===");
        dump(panel, 0);
        assertNotNull(panel);

        // 验证卡片内文本区域宽度已优化，占满可用空间（210 - 20列表边距 - 20卡片边距 - 24图标与间距 = 146px）
        JScrollPane scroll = (JScrollPane) panel.getComponent(1);
        JPanel listPanel = (JPanel) scroll.getViewport().getView();
        JPanel firstCard = (JPanel) listPanel.getComponent(0);
        
        BorderLayout cardLayout = (BorderLayout) firstCard.getLayout();
        // card 的 EAST 不再放置 timeLbl，避免竖向挤压正文区域
        assertNull(cardLayout.getLayoutComponent(BorderLayout.EAST), "Card EAST should be null so subtitle gets full width");

        JPanel content = (JPanel) cardLayout.getLayoutComponent(BorderLayout.CENTER);
        assertEquals(146, content.getWidth(), "Content width should be 146px at 210px panel width");

        // 验证 subtitle 宽度等于 content 宽度 146px，而不是之前的 106px
        Component subArea = content.getComponent(2); // 0=titleRow, 1=filler, 2=subArea
        assertEquals(146, subArea.getWidth(), "Subtitle text area should occupy full content width (146px)");

        // 验证拉伸至 300px 时，subtitle 文本区域随之自适应拉伸
        frame.setBounds(0, 0, 300, 600);
        frame.validate();
        assertEquals(236, content.getWidth(), "Content width should expand to 236px at 300px panel width");
        assertEquals(236, subArea.getWidth(), "Subtitle text area should expand to 236px at 300px panel width");

        // 渲染生成当前通知面板的实际渲染快照
        frame.setBounds(0, 0, 240, 320);
        frame.validate();
        java.awt.image.BufferedImage img = new java.awt.image.BufferedImage(240, 320, java.awt.image.BufferedImage.TYPE_INT_ARGB);
        Graphics2D g2 = img.createGraphics();
        panel.paint(g2);
        g2.dispose();
        try {
            javax.imageio.ImageIO.write(img, "png", new java.io.File("/Users/hhuangjjingccheng/.gemini/antigravity/brain/eaa48f90-88f3-412d-af6b-daecf2575f78/notification_optimized.png"));
        } catch (Exception ignored) {
        }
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
