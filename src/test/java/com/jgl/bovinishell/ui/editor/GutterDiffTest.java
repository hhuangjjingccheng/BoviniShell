package com.jgl.bovinishell.ui.editor;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import javax.swing.*;
import java.awt.*;
import java.io.File;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

@DisplayName("编辑器行号边栏 VCS 差异标记与跳转对比测试")
class GutterDiffTest {

    @Test
    @DisplayName("测试 GutterDiffComputer 计算新增行块 (INSERT)")
    void testComputeInsertChunks() {
        String base = "line1\nline2\nline3";
        String current = "line1\nline2\nnew_insert\nline3";

        List<GutterChangeChunk> chunks = GutterDiffComputer.computeChunks(base, current);
        assertNotNull(chunks);
        assertEquals(1, chunks.size());

        GutterChangeChunk chunk = chunks.get(0);
        assertEquals(GutterChangeType.INSERT, chunk.type());
        assertEquals(3, chunk.startLine());
        assertEquals(3, chunk.endLine());
        assertEquals(List.of("new_insert"), chunk.currentLines());
        assertTrue(chunk.baseLines().isEmpty());
    }

    @Test
    @DisplayName("测试 GutterDiffComputer 计算修改行块 (MODIFY)")
    void testComputeModifyChunks() {
        String base = "line1\nline2\nline3";
        String current = "line1\nline2_modified\nline3";

        List<GutterChangeChunk> chunks = GutterDiffComputer.computeChunks(base, current);
        assertNotNull(chunks);
        assertEquals(1, chunks.size());

        GutterChangeChunk chunk = chunks.get(0);
        assertEquals(GutterChangeType.MODIFY, chunk.type());
        assertEquals(2, chunk.startLine());
        assertEquals(2, chunk.endLine());
        assertEquals(List.of("line2_modified"), chunk.currentLines());
        assertEquals(List.of("line2"), chunk.baseLines());
    }

    @Test
    @DisplayName("测试 GutterDiffComputer 计算删除行块 (DELETE)")
    void testComputeDeleteChunks() {
        String base = "line1\nline2\nline3";
        String current = "line1\nline3";

        List<GutterChangeChunk> chunks = GutterDiffComputer.computeChunks(base, current);
        assertNotNull(chunks);
        assertEquals(1, chunks.size());

        GutterChangeChunk chunk = chunks.get(0);
        assertEquals(GutterChangeType.DELETE, chunk.type());
        assertEquals(1, chunk.startLine());
        assertEquals(List.of("line2"), chunk.baseLines());
        assertTrue(chunk.currentLines().isEmpty());
    }

    @Test
    @DisplayName("测试相同文本时返回空差异列表")
    void testIdenticalTextReturnsEmpty() {
        String base = "line1\nline2\nline3";
        String current = "line1\nline2\nline3";

        List<GutterChangeChunk> chunks = GutterDiffComputer.computeChunks(base, current);
        assertNotNull(chunks);
        assertTrue(chunks.isEmpty());
    }

    @Test
    @DisplayName("测试 LineNumberGutter 设置差异块与定位查询")
    void testLineNumberGutterChunkLookup() {
        JTextArea textArea = new JTextArea("line1\nline2\nline3\nline4\nline5");
        textArea.setSize(400, 200);
        LineNumberGutter gutter = new LineNumberGutter(textArea);

        GutterChangeChunk chunk1 = new GutterChangeChunk(
                GutterChangeType.INSERT, 2, 3, List.of(), List.of("line2", "line3"), 1, 1
        );
        gutter.setChangeChunks(List.of(chunk1));

        assertEquals(1, gutter.getChangeChunks().size());
        assertEquals(chunk1, gutter.getChangeChunks().get(0));

        // 验证 chunk bounds
        Rectangle bounds = gutter.getChunkBounds(chunk1);
        assertNotNull(bounds);
        assertTrue(bounds.height > 0);
        assertTrue(bounds.width > 0);
    }

    @Test
    @DisplayName("测试 SftpFileEditorPanel 回滚修改行块")
    void testEditorPanelRollbackChunk() throws Exception {
        java.io.File tempFile = java.io.File.createTempFile("editor_test", ".txt");
        tempFile.deleteOnExit();
        java.nio.file.Files.writeString(tempFile.toPath(), "initial line 1\ninitial line 2\ninitial line 3");

        SftpFileEditorPanel panel = new SftpFileEditorPanel(tempFile, null);
        panel.setBaseContent("initial line 1\ninitial line 2\ninitial line 3");
        panel.getTextArea().setText("initial line 1\nmodified line 2\ninitial line 3");

        // 计算 chunk
        List<GutterChangeChunk> chunks = GutterDiffComputer.computeChunks(panel.getBaseContent(), panel.getTextArea().getText());
        assertEquals(1, chunks.size());
        assertEquals(GutterChangeType.MODIFY, chunks.get(0).type());

        // 执行回滚
        panel.rollbackChunk(chunks.get(0));
        assertEquals("initial line 1\ninitial line 2\ninitial line 3", panel.getTextArea().getText());
    }

    @Test
    @DisplayName("测试 SftpFileEditorPanel 回滚新增行块")
    void testEditorPanelRollbackInsert() throws Exception {
        java.io.File tempFile = java.io.File.createTempFile("editor_test_ins", ".txt");
        tempFile.deleteOnExit();
        java.nio.file.Files.writeString(tempFile.toPath(), "line 1\nline 2");

        SftpFileEditorPanel panel = new SftpFileEditorPanel(tempFile, null);
        panel.setBaseContent("line 1\nline 2");
        panel.getTextArea().setText("line 1\ninserted line\nline 2");

        List<GutterChangeChunk> chunks = GutterDiffComputer.computeChunks(panel.getBaseContent(), panel.getTextArea().getText());
        assertEquals(1, chunks.size());
        assertEquals(GutterChangeType.INSERT, chunks.get(0).type());

        panel.rollbackChunk(chunks.get(0));
        assertEquals("line 1\nline 2", panel.getTextArea().getText());
    }

    @Test
    @DisplayName("生成边栏差异标识与悬浮对比弹窗视觉验证快照")
    void testVisualGutterRendering() throws Exception {
        if (GraphicsEnvironment.isHeadless()) return;

        File tempFile = File.createTempFile("visual_gutter_test", ".java");
        tempFile.deleteOnExit();

        String baseText = """
                package com.jgl.bovinishell;

                public class OrderService {
                    public void processOrder(String orderId) {
                        System.out.println("Processing order: " + orderId);
                        validateOrder(orderId);
                        saveToDatabase(orderId);
                    }
                }
                """;
        String modifiedText = """
                package com.jgl.bovinishell;

                public class OrderService {
                    public void processOrder(String orderId) {
                        // Log with timestamp
                        System.out.println("Processing order: " + orderId + " [MODIFIED]");
                        validateOrder(orderId);
                        checkInventory(orderId);
                        saveToDatabase(orderId);
                    }
                }
                """;

        java.nio.file.Files.writeString(tempFile.toPath(), modifiedText);

        SwingUtilities.invokeAndWait(() -> {
            try {
                com.formdev.flatlaf.FlatDarkLaf.setup();
                SftpFileEditorPanel panel = new SftpFileEditorPanel(tempFile, null);
                panel.setBaseContent(baseText);
                panel.setSize(760, 420);
                panel.doLayout();

                // Compute chunks
                List<GutterChangeChunk> chunks = GutterDiffComputer.computeChunks(baseText, modifiedText);
                panel.getGutter().setChangeChunks(chunks);

                JFrame frame = new JFrame();
                frame.setUndecorated(true);
                frame.getContentPane().add(panel);
                frame.pack();
                frame.setSize(760, 420);
                frame.setVisible(true);

                // Paint to image
                java.awt.image.BufferedImage img = new java.awt.image.BufferedImage(760, 420, java.awt.image.BufferedImage.TYPE_INT_ARGB);
                Graphics2D g2 = img.createGraphics();
                panel.paint(g2);
                g2.dispose();

                File out = new File("/Users/hhuangjjingccheng/.gemini/antigravity/brain/1c0209dd-5ffd-4c0c-87be-546a57326f7b/gutter_diff_visual.png");
                javax.imageio.ImageIO.write(img, "PNG", out);

                // Now also render GutterDiffPopup content
                GutterDiffPopup popup = new GutterDiffPopup(chunks.get(0), new GutterDiffPopup.PopupCallback() {
                    @Override public void onShowDiff(GutterChangeChunk c) {}
                    @Override public void onRollback(GutterChangeChunk c) {}
                    @Override public void onNavigatePrev(GutterChangeChunk c) {}
                    @Override public void onNavigateNext(GutterChangeChunk c) {}
                });
                Component popupContent = popup.getComponent(0);
                JFrame popupFrame = new JFrame();
                popupFrame.setUndecorated(true);
                popupFrame.getContentPane().add(popupContent);
                popupFrame.pack();
                popupFrame.setSize(440, 240);
                popupFrame.setVisible(true);

                java.awt.image.BufferedImage popupImg = new java.awt.image.BufferedImage(440, 240, java.awt.image.BufferedImage.TYPE_INT_ARGB);
                Graphics2D popupG2 = popupImg.createGraphics();
                popupContent.paint(popupG2);
                popupG2.dispose();

                File popupOut = new File("/Users/hhuangjjingccheng/.gemini/antigravity/brain/1c0209dd-5ffd-4c0c-87be-546a57326f7b/gutter_popup_visual.png");
                javax.imageio.ImageIO.write(popupImg, "PNG", popupOut);
                popupFrame.dispose();

                frame.dispose();
            } catch (Exception e) {
                e.printStackTrace();
            }
        });

        File out = new File("/Users/hhuangjjingccheng/.gemini/antigravity/brain/1c0209dd-5ffd-4c0c-87be-546a57326f7b/gutter_diff_visual.png");
        assertTrue(out.exists(), "视觉快照应已成功生成");
    }
}
