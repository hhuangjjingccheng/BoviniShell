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
            File out = new File("/Users/hhuangjjingccheng/.gemini/antigravity/brain/1c0209dd-5ffd-4c0c-87be-546a57326f7b/session_replay_dialog_visual.png");
            ImageIO.write(img, "png", out);
        } catch (Exception ignored) {
        }

        dialog.dispose();
    }
}
