package com.jgl.bovinishell.ui;

import com.formdev.flatlaf.FlatClientProperties;
import com.formdev.flatlaf.themes.FlatMacDarkLaf;
import com.jgl.bovinishell.config.I18nKeys;
import com.jgl.bovinishell.ui.components.DropdownSelectButton;
import com.jgl.bovinishell.ui.dialog.NewSessionDialog;
import com.jgl.bovinishell.utils.I18nUtils;
import com.jgl.bovinishell.utils.MacWindowUtils;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import javax.imageio.ImageIO;
import javax.swing.*;
import java.awt.*;
import java.awt.image.BufferedImage;
import java.io.File;

import static org.junit.jupiter.api.Assertions.*;

public class NewSessionDialogTest {

    @BeforeAll
    static void setUp() {
        try {
            FlatMacDarkLaf.setup();
        } catch (Throwable ignored) {
        }
    }

    private void layoutRecursively(Container container) {
        container.doLayout();
        for (Component child : container.getComponents()) {
            if (child instanceof Container) {
                layoutRecursively((Container) child);
            }
        }
    }

    @Test
    @DisplayName("验证新建会话对话框各项视觉重构与功能设计")
    void testNewSessionDialogStylingAndComponents() throws Exception {
        org.junit.jupiter.api.Assumptions.assumeFalse(GraphicsEnvironment.isHeadless());
        NewSessionDialog dialog = new NewSessionDialog();
        dialog.setSize(480, 410);

        // 1. 验证 macOS / 顶层窗口无缝沉浸与透明标题栏设置
        JRootPane rootPane = dialog.getRootPane();
        assertNotNull(rootPane);
        if (MacWindowUtils.isMac()) {
            assertEquals(Boolean.TRUE, rootPane.getClientProperty("apple.awt.fullWindowContent"));
            assertEquals(Boolean.TRUE, rootPane.getClientProperty("apple.awt.transparentTitleBar"));
            assertEquals(Boolean.FALSE, rootPane.getClientProperty("apple.awt.windowTitleVisible"));
        }
        assertEquals(Boolean.FALSE, rootPane.getClientProperty(FlatClientProperties.TITLE_BAR_SHOW_TITLE));

        // 2. 验证标题标签为左对齐
        assertNotNull(dialog.getTitleLabel(), "应当存在自定义标题标签");
        assertEquals(dialog.getTitle(), dialog.getTitleLabel().getText());
        assertEquals(SwingConstants.LEFT, dialog.getTitleLabel().getHorizontalAlignment());

        // 3. 验证测试连接按钮存在且位于底部左侧对称位置
        JButton testBtn = dialog.getTestBtn();
        assertNotNull(testBtn, "应当存在测试连接按钮");
        assertEquals(I18nUtils.getString(I18nKeys.INDEX_DIALOG_BTN_TEST), testBtn.getText());
        assertEquals("toolBarButton", testBtn.getClientProperty("JButton.buttonType"), "测试连接按钮应为 toolBarButton 风格，无实心灰底");

        // 4. 验证取消与保存按钮对齐设置按钮样式：取消为标准实体圆角按钮，保存为主操作 default 高亮按键
        JButton cancelBtn = dialog.getCancelBtn();
        JButton saveBtn = dialog.getSaveBtn();
        assertNotNull(cancelBtn);
        assertNotNull(saveBtn);
        assertNull(cancelBtn.getClientProperty("JButton.buttonType"), "取消按钮应为标准实体圆角按键风格");
        assertEquals("default", saveBtn.getClientProperty("JButton.buttonType"), "保存按钮应为 default 主要按键风格");

        // 5. 验证浏览按钮也为 toolBarButton 风格
        JButton browseBtn = dialog.getBrowseBtn();
        assertNotNull(browseBtn);
        assertEquals("toolBarButton", browseBtn.getClientProperty("JButton.buttonType"), "浏览按钮应为 toolBarButton 风格");

        // 6. 验证下拉框组件已应用输入框质感样式 (消除实心灰底按钮外观，兼容标准底色或微透水晶玻璃风)
        DropdownSelectButton<String> folderBtn = dialog.getFolderSelectBtn();
        DropdownSelectButton<String> authTypeBtn = dialog.getAuthTypeSelectBtn();
        assertNotNull(folderBtn);
        assertNotNull(authTypeBtn);
        assertNotNull(folderBtn.getClientProperty(FlatClientProperties.STYLE), "分类下拉框应设置输入框样式");
        String folderStyle = folderBtn.getClientProperty(FlatClientProperties.STYLE).toString();
        assertTrue(folderStyle.contains("$TextField.background") || folderStyle.contains("arc: 6"),
                "分类下拉框应采用 TextField.background 或微透水晶玻璃样式");
        String authStyle = authTypeBtn.getClientProperty(FlatClientProperties.STYLE).toString();
        assertTrue(authStyle.contains("$TextField.background") || authStyle.contains("arc: 6"),
                "认证方式下拉框应采用 TextField.background 或微透水晶玻璃样式");

        // 7. 执行布局与渲染并输出快照验证
        Container contentPane = dialog.getContentPane();
        contentPane.setSize(480, 410);
        layoutRecursively(contentPane);

        for (Component c : contentPane.getComponents()) {
            System.out.println("CP Child: " + c.getClass().getSimpleName() + " bounds=" + c.getBounds());
            if (c instanceof Container) {
                for (Component sub : ((Container)c).getComponents()) {
                    System.out.println("  Sub: " + sub.getClass().getSimpleName() + " bounds=" + sub.getBounds() + (sub instanceof JLabel ? " text=" + ((JLabel)sub).getText() : ""));
                }
            }
        }

        BufferedImage img = new BufferedImage(480, 410, BufferedImage.TYPE_INT_ARGB);
        Graphics2D g2 = img.createGraphics();
        g2.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
        g2.setRenderingHint(RenderingHints.KEY_TEXT_ANTIALIASING, RenderingHints.VALUE_TEXT_ANTIALIAS_ON);
        contentPane.paint(g2);
        g2.dispose();

        File out = File.createTempFile("new_session_dialog_snapshot", ".png");
        out.deleteOnExit();
        ImageIO.write(img, "png", out);
        assertTrue(out.exists() && out.length() > 0, "应生成新对话框渲染快照");
    }

    @Test
    @DisplayName("验证下拉选择组件应用输入框质感样式（无灰底，边框/圆角/背景与文本框一致）")
    void testDropdownInputFieldStyleDefaults() {
        DropdownSelectButton<String> btn = new DropdownSelectButton<>(new String[]{"default", "prod"});
        assertNotNull(btn.getClientProperty(FlatClientProperties.STYLE));
        String style = btn.getClientProperty(FlatClientProperties.STYLE).toString();
        assertTrue(style.contains("background: $TextField.background"), "应继承输入框背景色");
        assertTrue(style.contains("borderColor: $Component.borderColor"), "应使用标准输入框边框颜色");
        assertTrue(style.contains("borderWidth: 1"), "边框宽度应为 1");
        assertTrue(style.contains("arc: 6"), "圆角弧度应为 6");
    }
}
