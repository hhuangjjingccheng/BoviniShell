package com.jgl.bovinishell.ui;

import com.jediterm.terminal.TextStyle;
import com.jediterm.terminal.ui.TerminalPanel;
import com.jediterm.terminal.ui.settings.SettingsProvider;
import com.jgl.bovinishell.ui.components.RoundedCardPanel;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.awt.BorderLayout;
import java.awt.Color;
import java.awt.Graphics2D;
import java.awt.image.BufferedImage;
import java.lang.reflect.Field;
import java.lang.reflect.Method;

import static org.junit.jupiter.api.Assertions.*;

@DisplayName("JediTerm 终端字符单元背景透明度与壁纸通透回归测试")
public class CodexTransparencyTest {

    @Test
    @DisplayName("验证终端在壁纸配置或卡片容器下默认字符背景解析为全透 (Alpha=0)，杜绝字符行实心黑块遮挡壁纸")
    public void testTerminalCellBackgroundResolution() throws Exception {
        SwingTerminalPanel panel = new SwingTerminalPanel();
        try {
            // 将面板挂载入 RoundedCardPanel 容器，模拟真实单会话与平铺终端树（不依赖本机用户配置文件是否开启壁纸）
            RoundedCardPanel cardContainer = new RoundedCardPanel(new BorderLayout());
            cardContainer.add(panel, BorderLayout.CENTER);
            panel.applyTheme();

            Field widgetF = SwingTerminalPanel.class.getDeclaredField("jediTermWidget");
            widgetF.setAccessible(true);
            Object widget = widgetF.get(panel);
            Method getTp = widget.getClass().getMethod("getTerminalPanel");
            TerminalPanel tp = (TerminalPanel) getTp.invoke(widget);

            Field settingsF = SwingTerminalPanel.class.getDeclaredField("terminalSettingsProvider");
            settingsF.setAccessible(true);
            SettingsProvider sp = (SettingsProvider) settingsF.get(panel);

            Method getEffectiveBg = TerminalPanel.class.getDeclaredMethod("getEffectiveBackground", TextStyle.class);
            getEffectiveBg.setAccessible(true);

            // 1. 验证 TerminalPanel.getWindowBackground() 为全透 com.jediterm.core.Color (alpha=0)
            com.jediterm.core.Color winBg = tp.getWindowBackground();
            assertEquals(0, winBg.getAlpha(), "WindowBackground 必须为完全透明 (Alpha=0)");

            // 2. 验证默认 TextStyle.EMPTY 的实际绘制背景色为全透明 (Alpha=0)
            Color emptyBg = (Color) getEffectiveBg.invoke(tp, TextStyle.EMPTY);
            assertNotNull(emptyBg);
            assertEquals(0, emptyBg.getAlpha(), "TextStyle.EMPTY 字符绘制背景必须为全透明 (Alpha=0)");

            // 3. 验证默认 TextStyle 的实际绘制背景色为全透明 (Alpha=0)
            TextStyle defStyle = sp.getDefaultStyle();
            Color defBg = (Color) getEffectiveBg.invoke(tp, defStyle);
            assertNotNull(defBg);
            assertEquals(0, defBg.getAlpha(), "默认样式字符绘制背景必须为全透明 (Alpha=0)");

            // 离屏渲染验证：绘制到底层已填充绿色背景 (0, 180, 0) 的画板上
            BufferedImage canvas = new BufferedImage(600, 400, BufferedImage.TYPE_INT_ARGB);
            Graphics2D g2 = canvas.createGraphics();
            g2.setColor(new Color(0, 180, 0, 255));
            g2.fillRect(0, 0, 600, 400);

            tp.setSize(600, 400);
            tp.paint(g2);
            g2.dispose();

            // 验证整个视口（包括字符行与空白区域）未被实心 #1E1E1E (30,30,30) 覆盖遮挡
            for (int y = 10; y < 200; y += 20) {
                for (int x = 10; x < 500; x += 50) {
                    int rgb = canvas.getRGB(x, y);
                    Color pixel = new Color(rgb, true);
                    assertFalse(pixel.getRed() == 30 && pixel.getGreen() == 30 && pixel.getBlue() == 30,
                            String.format("坐标 (%d, %d) 不应被不透明 #1E1E1E 遮挡", x, y));
                }
            }
        } finally {
            panel.close();
        }
    }

    @Test
    @DisplayName("验证会话连接中占位面板为完全透明 (Alpha=0 且 setOpaque(false))，杜绝点击连接时的黑屏/灰屏闪烁")
    public void testConnectionPlaceholderIsTransparent() throws Exception {
        Method createPlaceholderM = TerminalSessionManager.class.getDeclaredMethod("createPlaceholderPanel");
        createPlaceholderM.setAccessible(true);

        TerminalSessionManager mgr = new TerminalSessionManager(
                new com.jgl.bovinishell.model.TerminalModel(),
                new javax.swing.JTabbedPane(),
                null
        );

        javax.swing.JPanel placeholder = (javax.swing.JPanel) createPlaceholderM.invoke(mgr);
        assertNotNull(placeholder);
        assertFalse(placeholder.isOpaque(), "连接占位面板必须是非不透明 (setOpaque(false))，杜绝覆盖壁纸导致闪烁");
        assertEquals(0, placeholder.getBackground().getAlpha(), "连接占位面板背景色 Alpha 必须为 0 (完全透明)");
    }

    @Test
    @DisplayName("验证 Codex TUI 对话框背景色 (#3A3A3A / 237) 在壁纸模式下被过滤为全透，杜绝实心黑块遮挡壁纸")
    public void testCodexDarkNeutralBackgroundFilteredInWallpaperMode() throws Exception {
        SwingTerminalPanel panel = new SwingTerminalPanel();
        try {
            RoundedCardPanel cardContainer = new RoundedCardPanel(new BorderLayout());
            cardContainer.add(panel, BorderLayout.CENTER);
            panel.applyTheme();

            Field widgetF = SwingTerminalPanel.class.getDeclaredField("jediTermWidget");
            widgetF.setAccessible(true);
            Object widget = widgetF.get(panel);
            Method getTp = widget.getClass().getMethod("getTerminalPanel");
            TerminalPanel tp = (TerminalPanel) getTp.invoke(widget);

            // 获取底层 TerminalTextBuffer 并写入 Codex 样式的测试数据 (带 237 背景色 #3A3A3A)
            Method getBufM = TerminalPanel.class.getDeclaredMethod("getTerminalTextBuffer");
            getBufM.setAccessible(true);
            com.jediterm.terminal.model.TerminalTextBuffer textBuffer =
                    (com.jediterm.terminal.model.TerminalTextBuffer) getBufM.invoke(tp);

            com.jediterm.terminal.TextStyle codexStyle = new com.jediterm.terminal.TextStyle(
                    com.jediterm.terminal.TerminalColor.rgb(255, 255, 255),
                    com.jediterm.terminal.TerminalColor.rgb(58, 58, 58) // Codex 237
            );
            com.jediterm.terminal.model.TerminalLine line = new com.jediterm.terminal.model.TerminalLine();
            line.writeString(0, new com.jediterm.terminal.model.CharBuffer("  Background server has incompatible feature settings"), codexStyle);
            textBuffer.addLine(line);

            // 离屏渲染验证：绘制到底层已填充绿色背景 (0, 180, 0) 的画板上
            BufferedImage canvas = new BufferedImage(600, 300, BufferedImage.TYPE_INT_ARGB);
            Graphics2D g2 = canvas.createGraphics();
            g2.setColor(new Color(0, 180, 0, 255));
            g2.fillRect(0, 0, 600, 300);

            tp.setSize(600, 300);
            tp.paint(g2);
            g2.dispose();

            // 验证文本所在行的背景像素未被实心 #3A3A3A (58, 58, 58) 覆盖遮挡，而是保持绿色背景通透
            boolean foundGreen = false;
            for (int x = 20; x < 400; x += 10) {
                int rgb = canvas.getRGB(x, 10);
                Color pixel = new Color(rgb, true);
                assertFalse(pixel.getRed() == 58 && pixel.getGreen() == 58 && pixel.getBlue() == 58,
                        String.format("坐标 (%d, 10) 不应被 Codex 实心暗色 #3A3A3A 覆盖遮挡", x));
                if (pixel.getGreen() > 150 && pixel.getRed() < 50 && pixel.getBlue() < 50) {
                    foundGreen = true;
                }
            }
            assertTrue(foundGreen, "Codex 对话框所在行底层的绿色画板背景必须保持通透透出");
        } finally {
            panel.close();
        }
    }

    @Test
    @DisplayName("验证 Ubuntu Bash 粘贴高亮 (SGR 7 反色 / Bracketed Paste) 在透明卡片终端下文字清晰可见，不出现实心白条吞字")
    public void testBracketedPasteInverseVideoTextRemainsVisible() throws Exception {
        SwingTerminalPanel panel = new SwingTerminalPanel();
        try {
            RoundedCardPanel cardContainer = new RoundedCardPanel(new BorderLayout());
            cardContainer.add(panel, BorderLayout.CENTER);
            panel.applyTheme();

            Field widgetF = SwingTerminalPanel.class.getDeclaredField("jediTermWidget");
            widgetF.setAccessible(true);
            Object widget = widgetF.get(panel);
            Method getTp = widget.getClass().getMethod("getTerminalPanel");
            TerminalPanel tp = (TerminalPanel) getTp.invoke(widget);

            Method getBufM = TerminalPanel.class.getDeclaredMethod("getTerminalTextBuffer");
            getBufM.setAccessible(true);
            com.jediterm.terminal.model.TerminalTextBuffer textBuffer =
                    (com.jediterm.terminal.model.TerminalTextBuffer) getBufM.invoke(tp);

            // 模拟 Ubuntu 22.04 Bash Bracketed Paste (\e[7m) 使用默认配色叠加 INVERSE 属性
            TextStyle inversePasteStyle = new TextStyle().toBuilder()
                    .setOption(TextStyle.Option.INVERSE, true)
                    .build();
            com.jediterm.terminal.model.TerminalLine line = new com.jediterm.terminal.model.TerminalLine();
            line.writeString(0, new com.jediterm.terminal.model.CharBuffer("sudo apt update && sudo apt install -y tigervnc"), inversePasteStyle);
            textBuffer.addLine(line);

            BufferedImage canvas = new BufferedImage(600, 120, BufferedImage.TYPE_INT_ARGB);
            Graphics2D g2 = canvas.createGraphics();
            g2.setColor(new Color(0x1E, 0x1F, 0x22, 255));
            g2.fillRect(0, 0, 600, 120);

            tp.setSize(600, 120);
            tp.paint(g2);
            g2.dispose();

            // 统计第一行区域内同时存在亮色反色背景像素与深色文字字形像素（证明文字未被 Alpha=0 吞掉）
            int brightBgPixels = 0;
            int darkGlyphPixels = 0;
            for (int y = 2; y < 28; y++) {
                for (int x = 2; x < 360; x++) {
                    Color px = new Color(canvas.getRGB(x, y), true);
                    int lum = (px.getRed() + px.getGreen() + px.getBlue()) / 3;
                    if (lum >= 200) {
                        brightBgPixels++;
                    } else if (lum <= 90 && x > 4 && x < 300 && y > 4 && y < 22) {
                        darkGlyphPixels++;
                    }
                }
            }
            assertTrue(brightBgPixels > 200, "反色高亮背景条应正常绘制 (brightBgPixels=" + brightBgPixels + ")");
            assertTrue(darkGlyphPixels > 60, "反色高亮条内必须绘制出可见的深色文字字形，绝不能呈现全白吞字 (darkGlyphPixels=" + darkGlyphPixels + ")");
        } finally {
            panel.close();
        }
    }
}
