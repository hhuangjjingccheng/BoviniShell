package com.jgl.bovinishell.ui.dialog;

import com.jgl.bovinishell.config.I18nKeys;
import com.jgl.bovinishell.config.KeyConfig;
import com.jgl.bovinishell.utils.I18nUtils;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import javax.swing.*;
import java.awt.*;
import java.io.File;
import java.io.IOException;
import java.nio.file.Files;
import java.util.ArrayList;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

/**
 * SSH 密钥可视化编辑弹窗 (KeyEditDialog) 初始化与交互行为单元测试。
 */
public class KeyEditDialogTest {

    @Test
    @DisplayName("测试 KeyEditDialog 界面组件初始化与属性绑定")
    void testKeyEditDialogInit() {
        if (GraphicsEnvironment.isHeadless()) {
            return;
        }

        KeyConfig key = new KeyConfig("my-prod-key", "/Users/test/.ssh/id_ed25519");
        KeyEditDialog dialog = new KeyEditDialog(null, key, 1, 5, 0);

        assertNotNull(dialog);
        assertEquals(I18nUtils.getString(I18nKeys.KEYMANAGER_EDIT_TITLE), dialog.getTitle());

        // 验证文本框内容正确初始化
        List<JTextField> fields = findComponents(dialog.getContentPane(), JTextField.class);
        assertTrue(fields.stream().anyMatch(f -> "my-prod-key".equals(f.getText())), "必须包含密钥别名输入框");
        assertTrue(fields.stream().anyMatch(f -> "/Users/test/.ssh/id_ed25519".equals(f.getText())), "必须包含私钥路径输入框");

        // 验证滚动面板透明度
        List<JScrollPane> scrollPanes = findComponents(dialog.getContentPane(), JScrollPane.class);
        assertFalse(scrollPanes.isEmpty(), "必须包含公钥预览滚动面板");
        for (JScrollPane sp : scrollPanes) {
            assertFalse(sp.isOpaque(), "JScrollPane 必须为非不透明以支持壁纸透出");
            assertFalse(sp.getViewport().isOpaque(), "JViewport 必须为非不透明以支持壁纸透出");
        }

        dialog.dispose();
    }

    @Test
    @DisplayName("测试 KeyEditDialog 对同名公钥文件的自动加载与预览")
    void testPublicKeyFilePreview() throws Exception {
        if (GraphicsEnvironment.isHeadless()) {
            return;
        }

        // 创建临时私钥与公钥文件
        File tempPriv = File.createTempFile("mock_key_", "");
        File tempPub = new File(tempPriv.getAbsolutePath() + ".pub");
        String mockPubContent = "ssh-ed25519 AAAAC3NzaC1lZDI1NTE5AAAAIExampleFingerprint test@bovinishell";
        Files.writeString(tempPub.toPath(), mockPubContent);

        try {
            KeyConfig key = new KeyConfig("mock-key", tempPriv.getAbsolutePath());
            KeyEditDialog dialog = new KeyEditDialog(null, key, 1, 1, 1);

            List<JTextArea> textAreas = findComponents(dialog.getContentPane(), JTextArea.class);
            assertFalse(textAreas.isEmpty(), "必须包含公钥预览文本区域");
            JTextArea previewArea = textAreas.get(0);
            String previewText = awaitPreviewText(previewArea);
            assertTrue(previewText.contains("ssh-ed25519"), "公钥预览区必须正确呈现 .pub 文件内容 (实际=" + previewText + ")");

            dialog.dispose();
        } finally {
            tempPriv.delete();
            tempPub.delete();
        }
    }

    /**
     * 公钥预览由 IO 线程异步加载后经 EDT 回写，测试需轮询等待而不是同步断言。
     */
    private static String awaitPreviewText(JTextArea previewArea) throws Exception {
        long deadline = System.currentTimeMillis() + 5_000;
        String text = previewArea.getText();
        while (!text.contains("ssh-ed25519") && System.currentTimeMillis() < deadline) {
            Thread.sleep(20);
            // 清空 EDT 事件队列，确保异步回写任务已执行
            SwingUtilities.invokeAndWait(() -> {});
            text = previewArea.getText();
        }
        return text;
    }

    @SuppressWarnings("unchecked")
    private static <T extends Component> List<T> findComponents(Container container, Class<T> clazz) {
        List<T> result = new ArrayList<>();
        if (container == null) return result;
        for (Component c : container.getComponents()) {
            if (clazz.isInstance(c)) {
                result.add((T) c);
            }
            if (c instanceof Container sub) {
                result.addAll(findComponents(sub, clazz));
            }
        }
        return result;
    }
}
