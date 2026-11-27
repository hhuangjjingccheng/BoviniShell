package com.jgl.bovinishell.utils;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import javax.swing.*;
import java.awt.*;
import java.awt.image.BufferedImage;

import static org.junit.jupiter.api.Assertions.*;

/**
 * 现代悬浮微透水晶玻璃 Toast 气泡测试用例。
 */
public class ToastUtilsTest {

    private JFrame testFrame;

    @BeforeEach
    public void setUp() throws Exception {
        if (GraphicsEnvironment.isHeadless()) {
            testFrame = null;
            return;
        }
        SwingUtilities.invokeAndWait(() -> {
            testFrame = new JFrame("ToastTestFrame");
            testFrame.setSize(400, 300);
            testFrame.setVisible(true);
        });
    }

    @AfterEach
    public void tearDown() throws Exception {
        if (testFrame != null) {
            SwingUtilities.invokeAndWait(() -> {
                testFrame.dispose();
                testFrame = null;
            });
        }
    }

    @Test
    public void testToastStylesAndArc() {
        // 1. 验证圆角弧度对齐图二微圆角规范 (arc: 8)
        assertEquals(8, ToastUtils.getToastArc(), "Toast 圆角应为 8px 微圆角");

        // 2. 验证暗色模式下的半透明微透色彩令牌 (方案 A 水晶玻璃)
        Color darkBg = ToastUtils.getToastBackground(true);
        assertTrue(darkBg.getAlpha() < 180, "暗色底色应具备高透通透性，alpha 应低于 180");
        assertEquals(115, darkBg.getAlpha());

        Color darkSurface = ToastUtils.getToastGlassSurface(true);
        assertEquals(26, darkSurface.getAlpha(), "暗色表面光泽应为图二同款 #FFFFFF1A (alpha = 26)");

        Color darkBorder = ToastUtils.getToastBorder(true);
        assertEquals(46, darkBorder.getAlpha(), "暗色边框描边应为图二同款 #FFFFFF2E (alpha = 46)");

        Color darkText = ToastUtils.getToastTextColor(true);
        assertNotNull(darkText);
        assertTrue(darkText.getRed() > 200 && darkText.getGreen() > 200 && darkText.getBlue() > 200, "暗色前景色应为高亮晶莹浅白");

        // 3. 验证浅色模式下的半透明微透色彩令牌
        Color lightBg = ToastUtils.getToastBackground(false);
        assertTrue(lightBg.getAlpha() < 200, "浅色底色应为微透半透明，alpha 应低于 200");
        Color lightBorder = ToastUtils.getToastBorder(false);
        assertEquals(38, lightBorder.getAlpha(), "浅色边框应为图二同款 #00000026 (alpha = 38)");
    }

    @Test
    public void testPaintToastBackground() {
        BufferedImage image = new BufferedImage(160, 36, BufferedImage.TYPE_INT_ARGB);
        Graphics2D g2 = image.createGraphics();
        try {
            assertDoesNotThrow(() -> {
                ToastUtils.paintToastBackground(g2, 160, 36, 8, true);
            }, "绘制暗色半透气泡背景应正常完成无异常");

            assertDoesNotThrow(() -> {
                ToastUtils.paintToastBackground(g2, 160, 36, 8, false);
            }, "绘制浅色半透气泡背景应正常完成无异常");
        } finally {
            g2.dispose();
        }
    }

    @Test
    public void testShowToastAndTypes() throws Exception {
        org.junit.jupiter.api.Assumptions.assumeFalse(GraphicsEnvironment.isHeadless(),
                "Headless CI environment cannot instantiate top-level JFrame");
        SwingUtilities.invokeAndWait(() -> {
            ToastUtils.showToast(testFrame, "当前没有处于活动状态的终端会话");
        });

        // 等待 invokeLater 执行完毕
        SwingUtilities.invokeAndWait(() -> {
            JLayeredPane layeredPane = testFrame.getLayeredPane();
            JPanel toastPanel = null;
            for (Component c : layeredPane.getComponentsInLayer(JLayeredPane.POPUP_LAYER)) {
                if (c instanceof JPanel && "ToastBubble".equals(c.getName())) {
                    toastPanel = (JPanel) c;
                    break;
                }
            }
            assertNotNull(toastPanel, "layeredPane 中应成功注入 ToastBubble 气泡面板");
            assertFalse(toastPanel.isOpaque(), "Toast 面板必须是透明以呈现微透背景");

            // 检查内容与文字
            JLabel textLabel = null;
            for (Component sub : toastPanel.getComponents()) {
                if (sub instanceof JLabel l && "当前没有处于活动状态的终端会话".equals(l.getText())) {
                    textLabel = l;
                    break;
                }
            }
            assertNotNull(textLabel, "应包含正确的提示文本");
        });

        // 测试成功提示 (自动解析前缀)
        SwingUtilities.invokeAndWait(() -> {
            ToastUtils.showSuccess(testFrame, "会话配置已保存");
        });

        SwingUtilities.invokeAndWait(() -> {
            JLayeredPane layeredPane = testFrame.getLayeredPane();
            JPanel toastPanel = null;
            for (Component c : layeredPane.getComponentsInLayer(JLayeredPane.POPUP_LAYER)) {
                if (c instanceof JPanel && "ToastBubble".equals(c.getName())) {
                    toastPanel = (JPanel) c;
                    break;
                }
            }
            assertNotNull(toastPanel, "应成功切换为新的 ToastBubble");
            JLabel textLabel = null;
            JLabel iconLabel = null;
            for (Component sub : toastPanel.getComponents()) {
                if (sub instanceof JLabel l) {
                    if ("会话配置已保存".equals(l.getText())) {
                        textLabel = l;
                    } else if ("✓".equals(l.getText())) {
                        iconLabel = l;
                    }
                }
            }
            assertNotNull(textLabel, "文本应自动剥离前缀并保持整洁");
            assertNotNull(iconLabel, "应显示精致的成功状态标记");
        });
    }
}
