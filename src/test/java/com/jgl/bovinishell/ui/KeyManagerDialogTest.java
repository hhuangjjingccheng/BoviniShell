package com.jgl.bovinishell.ui;

import com.formdev.flatlaf.FlatClientProperties;
import com.formdev.flatlaf.themes.FlatMacDarkLaf;
import com.jgl.bovinishell.config.I18nKeys;
import com.jgl.bovinishell.ui.dialog.KeyManagerDialog;
import com.jgl.bovinishell.utils.I18nUtils;
import com.jgl.bovinishell.utils.MacWindowUtils;
import com.jgl.bovinishell.utils.ThemeUtils;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import javax.imageio.ImageIO;
import javax.swing.*;
import java.awt.*;
import java.awt.image.BufferedImage;
import java.io.File;

import static org.junit.jupiter.api.Assertions.*;

public class KeyManagerDialogTest {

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
    @DisplayName("验证 SSH 密钥管理对话框以新建会话为标准的视觉重构与样式规范")
    void testKeyManagerDialogStylingAndComponents() throws Exception {
        org.junit.jupiter.api.Assumptions.assumeFalse(GraphicsEnvironment.isHeadless());
        KeyManagerDialog dialog = new KeyManagerDialog();
        dialog.setSize(660, 500);

        // 1. 验证 macOS / 顶层窗口无缝沉浸与透明标题栏设置
        JRootPane rootPane = dialog.getRootPane();
        assertNotNull(rootPane);
        if (MacWindowUtils.isMac()) {
            assertEquals(Boolean.TRUE, rootPane.getClientProperty("apple.awt.fullWindowContent"));
            assertEquals(Boolean.TRUE, rootPane.getClientProperty("apple.awt.transparentTitleBar"));
            assertEquals(Boolean.FALSE, rootPane.getClientProperty("apple.awt.windowTitleVisible"));
        }
        assertEquals(Boolean.FALSE, rootPane.getClientProperty(FlatClientProperties.TITLE_BAR_SHOW_TITLE));
        assertEquals(UIManager.getColor("Panel.background"), dialog.getContentPane().getBackground(), "对话框主体底色应与新建会话保持一致的深度暗色 (#1E1E1E)");

        // 2. 验证顶部标题栏区域
        JPanel titleBarPanel = dialog.getTitleBarPanel();
        assertNotNull(titleBarPanel, "应当存在自定义标题栏面板");
        assertFalse(titleBarPanel.isOpaque(), "标题栏面板应透明以与暗色背景融合");

        JLabel titleLabel = dialog.getTitleLabel();
        assertNotNull(titleLabel, "应当存在标题标签");
        assertEquals(I18nUtils.getString(I18nKeys.KEYMANAGER_TITLE), titleLabel.getText());

        JLabel titleIconLabel = dialog.getTitleIconLabel();
        assertNotNull(titleIconLabel);
        assertNotNull(titleIconLabel.getIcon(), "标题栏应当展示密钥图标");

        JLabel countBadgeLabel = dialog.getCountBadgeLabel();
        assertNotNull(countBadgeLabel);

        // 3. 验证顶栏右侧集成搜索框样式
        JTextField searchField = dialog.getSearchField();
        assertNotNull(searchField, "应当存在搜索框");
        assertEquals(Boolean.TRUE, searchField.getClientProperty(FlatClientProperties.TEXT_FIELD_SHOW_CLEAR_BUTTON));
        assertNotNull(searchField.getClientProperty(FlatClientProperties.STYLE));
        assertTrue(searchField.getClientProperty(FlatClientProperties.STYLE).toString().contains("arc: " + ThemeUtils.getCardArc()),
                "搜索框圆角弧度应与外侧卡片弧度 ThemeUtils.getCardArc() 一致");

        // 4. 验证底栏 5 个操作按钮全部应用 toolBarButton 风格且鼠标手型
        JButton importBtn = dialog.getImportBtn();
        JButton generateBtn = dialog.getGenerateBtn();
        JButton copyPubBtn = dialog.getCopyPubBtn();
        JButton removeBtn = dialog.getRemoveBtn();
        JButton closeBtn = dialog.getCloseBtn();

        assertNotNull(importBtn);
        assertNotNull(generateBtn);
        assertNotNull(copyPubBtn);
        assertNotNull(removeBtn);
        assertNotNull(closeBtn);

        assertEquals("toolBarButton", importBtn.getClientProperty("JButton.buttonType"), "导入私钥按钮应为 toolBarButton");
        assertEquals("toolBarButton", generateBtn.getClientProperty("JButton.buttonType"), "生成新密钥按钮应为 toolBarButton");
        assertEquals("toolBarButton", copyPubBtn.getClientProperty("JButton.buttonType"), "复制公钥按钮应为 toolBarButton");
        assertEquals("toolBarButton", removeBtn.getClientProperty("JButton.buttonType"), "移除按钮应为 toolBarButton");
        assertEquals("toolBarButton", closeBtn.getClientProperty("JButton.buttonType"), "关闭按钮应为 toolBarButton");

        assertEquals(Cursor.HAND_CURSOR, importBtn.getCursor().getType());
        assertEquals(Cursor.HAND_CURSOR, generateBtn.getCursor().getType());
        assertEquals(Cursor.HAND_CURSOR, copyPubBtn.getCursor().getType());
        assertEquals(Cursor.HAND_CURSOR, removeBtn.getCursor().getType());
        assertEquals(Cursor.HAND_CURSOR, closeBtn.getCursor().getType());

        // 5. 验证内容区 JTable 与 JTextArea 正常实例化
        assertNotNull(dialog.getKeyTable());
        assertNotNull(dialog.getPublicKeyArea());

        // 6. 执行布局与渲染并输出快照验证
        Container contentPane = dialog.getContentPane();
        contentPane.setSize(660, 500);
        layoutRecursively(contentPane);

        BufferedImage img = new BufferedImage(660, 500, BufferedImage.TYPE_INT_ARGB);
        Graphics2D g2 = img.createGraphics();
        g2.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
        g2.setRenderingHint(RenderingHints.KEY_TEXT_ANTIALIASING, RenderingHints.VALUE_TEXT_ANTIALIAS_ON);
        contentPane.paint(g2);
        g2.dispose();

        File outFile = new File("target/key_manager_dialog_snapshot.png");
        outFile.getParentFile().mkdirs();
        ImageIO.write(img, "png", outFile);
        assertTrue(outFile.exists() && outFile.length() > 0);
        dialog.dispose();
    }
}
