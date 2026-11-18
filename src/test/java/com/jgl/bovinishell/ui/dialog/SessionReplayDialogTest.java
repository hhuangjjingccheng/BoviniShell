package com.jgl.bovinishell.ui.dialog;

import com.jgl.bovinishell.config.I18nKeys;
import com.jgl.bovinishell.model.AreaType;
import com.jgl.bovinishell.ui.AreaWallpaperRenderer;
import com.jgl.bovinishell.utils.I18nUtils;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import javax.imageio.ImageIO;
import javax.swing.*;
import java.awt.*;
import java.awt.image.BufferedImage;
import java.io.File;

import static org.junit.jupiter.api.Assertions.*;

/**
 * 会话全景录像回放播放器 (SessionReplayDialog) 界面初始化与壁纸通透性测试。
 */
public class SessionReplayDialogTest {

    @Test
    @DisplayName("测试 SessionReplayDialog 界面组件透明度与壁纸通透支持")
    void testSessionReplayDialogInitAndTransparency() {
        if (GraphicsEnvironment.isHeadless()) {
            return;
        }

        SessionReplayDialog dialog = new SessionReplayDialog(null, null);
        assertNotNull(dialog);
        assertEquals(I18nUtils.getString(I18nKeys.RECORDING_REPLAY_TITLE), dialog.getTitle());

        // 查找内部 JScrollPane 与 JTextArea，验证其透明性已开启
        JScrollPane foundScrollPane = null;
        JTextArea foundTextArea = null;

        for (Component c : dialog.getContentPane().getComponents()) {
            if (c instanceof JPanel rootPanel) {
                for (Component child : rootPanel.getComponents()) {
                    if (child instanceof JScrollPane sp) {
                        foundScrollPane = sp;
                        if (sp.getViewport().getView() instanceof JTextArea ta) {
                            foundTextArea = ta;
                        }
                    }
                }
            }
        }

        assertNotNull(foundScrollPane, "必须包含 terminalScrollPane");
        assertNotNull(foundTextArea, "必须包含 terminalDisplayArea");

        // 验证透明度：滚动面板与其视口及文本区均不能使用实心不透明，以确保底图透出
        assertFalse(foundScrollPane.isOpaque(), "terminalScrollPane 必须是非不透明以便透出底层壁纸");
        assertFalse(foundScrollPane.getViewport().isOpaque(), "viewport 必须是非不透明");
        assertFalse(foundTextArea.isOpaque(), "terminalDisplayArea 必须是非不透明");

        dialog.dispose();
    }

    @Test
    @DisplayName("测试 cleanAnsiForDisplay 过滤 ANSI 颜色及控制码")
    void testCleanAnsiForDisplay() {
        String raw = "\u001B[31mError:\u001B[0m connection failed\r\n\u001B[?2004hroot@host:~# ";
        String cleaned = SessionReplayDialog.cleanAnsiForDisplay(raw);
        assertEquals("Error: connection failed\nroot@host:~# ", cleaned);
    }

    @Test
    @DisplayName("测试 0 帧空录像文件在 SessionReplayDialog 中的友好提示与防御")
    void testZeroFrameReplayDialogPrompt() throws Exception {
        if (GraphicsEnvironment.isHeadless()) {
            return;
        }

        File tempCast = File.createTempFile("empty_cast", ".cast");
        tempCast.deleteOnExit();
        java.nio.file.Files.writeString(tempCast.toPath(), "{\"version\":2,\"width\":80,\"height\":24}\n");

        SessionReplayDialog dialog = new SessionReplayDialog(null, tempCast.toPath());
        assertNotNull(dialog);

        // 查找 JTextArea 验证显示 0 帧友好提示
        JTextArea foundTextArea = null;
        for (Component c : dialog.getContentPane().getComponents()) {
            if (c instanceof JPanel rootPanel) {
                for (Component child : rootPanel.getComponents()) {
                    if (child instanceof JScrollPane sp && sp.getViewport().getView() instanceof JTextArea ta) {
                        foundTextArea = ta;
                    }
                }
            }
        }
        assertNotNull(foundTextArea);
        assertEquals(I18nUtils.getString(I18nKeys.RECORDING_REPLAY_NO_FRAMES), foundTextArea.getText());

        dialog.dispose();
    }

    @Test
    @DisplayName("测试 SessionReplayDialog 底部控制栏通栏顶部分割线与布局对齐")
    void testBottomPanelBorderAndSeparator() {
        if (GraphicsEnvironment.isHeadless()) {
            return;
        }

        SessionReplayDialog dialog = new SessionReplayDialog(null, null);
        assertNotNull(dialog);

        JPanel bottomPanel = dialog.getBottomPanel();
        assertNotNull(bottomPanel, "必须包含 bottomPanel 底部控制面板");

        // 验证边框为 CompoundBorder 且外层包含 1px 顶部分割线
        assertNotNull(bottomPanel.getBorder(), "底部控制面板必须配置边框");
        assertTrue(bottomPanel.getBorder() instanceof javax.swing.border.CompoundBorder,
                "底部面板边框应为 CompoundBorder (分割线 + 内边距)");

        javax.swing.border.CompoundBorder compoundBorder = (javax.swing.border.CompoundBorder) bottomPanel.getBorder();
        assertTrue(compoundBorder.getOutsideBorder() instanceof javax.swing.border.MatteBorder,
                "外层边框应为 MatteBorder 水平分割线");

        javax.swing.border.MatteBorder matteBorder = (javax.swing.border.MatteBorder) compoundBorder.getOutsideBorder();
        java.awt.Insets insets = matteBorder.getBorderInsets();
        assertEquals(1, insets.top, "顶部分割线高度必须为 1px");
        assertEquals(0, insets.left, "左侧分割线必须为 0px (通栏横线)");
        assertEquals(0, insets.bottom, "底部边框必须为 0px");
        assertEquals(0, insets.right, "右侧边框必须为 0px");

        // 验证底栏在 getContentPane() 的 SOUTH 位置
        assertEquals(dialog.getContentPane().getLayout() instanceof BorderLayout ? ((BorderLayout) dialog.getContentPane().getLayout()).getLayoutComponent(BorderLayout.SOUTH) : null,
                bottomPanel, "bottomPanel 必须直接位于 getContentPane() 的 SOUTH 区域实现通栏贯穿");

        // 验证进度滑动条位于分割线上方的 rootPanel (BorderLayout.SOUTH) 区域，而不是在分割线下方
        Component centerComp = ((BorderLayout) dialog.getContentPane().getLayout()).getLayoutComponent(BorderLayout.CENTER);
        assertTrue(centerComp instanceof JPanel, "中心区域必须是 rootPanel");
        JPanel rootPanel = (JPanel) centerComp;
        Component sliderComp = ((BorderLayout) rootPanel.getLayout()).getLayoutComponent(BorderLayout.SOUTH);
        assertNotNull(sliderComp, "进度条面板必须位于 rootPanel 的 SOUTH 位置 (分割线上方)");
        assertTrue(sliderComp instanceof JPanel, "进度条面板应为 JPanel");
        boolean containsSlider = false;
        for (Component sc : ((JPanel) sliderComp).getComponents()) {
            if (sc instanceof JSlider) {
                containsSlider = true;
                break;
            }
        }
        assertTrue(containsSlider, "分割线上方面板必须包含 JSlider 进度条");

        // 验证下方控制区域的高度与 Settings 对话框底栏高度严格保持一致 (50px)
        assertEquals(50, bottomPanel.getPreferredSize().height, "底部控制区域高度必须与 Settings 对话框底栏保持一致 (50px)");

        dialog.dispose();
    }

    @Test
    @DisplayName("测试 SessionReplayDialog 渲染离屏快照并验证无异常")
    void testRenderSnapshot() {
        if (GraphicsEnvironment.isHeadless()) {
            return;
        }

        SessionReplayDialog dialog = new SessionReplayDialog(null, null);
        dialog.setSize(880, 620);
        dialog.doLayout();

        BufferedImage img = new BufferedImage(880, 620, BufferedImage.TYPE_INT_ARGB);
        Graphics2D g2 = img.createGraphics();
        try {
            dialog.paint(g2);
        } finally {
            g2.dispose();
        }
        assertNotNull(img);

        // 导出图片到 artifacts 目录供直观验证
        try {
            File out = new File("/Users/hhuangjjingccheng/.gemini/antigravity/brain/18b7f468-fe8c-4970-ac74-e111d297128c/session_replay_dialog_visual.png");
            ImageIO.write(img, "png", out);
        } catch (Exception ignored) {
        }

        dialog.dispose();
    }
}
