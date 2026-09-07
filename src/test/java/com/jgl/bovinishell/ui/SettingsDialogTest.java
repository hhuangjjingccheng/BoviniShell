package com.jgl.bovinishell.ui;

import com.formdev.flatlaf.FlatClientProperties;
import com.formdev.flatlaf.themes.FlatMacDarkLaf;
import com.jgl.bovinishell.ui.dialog.SettingsDialog;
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

public class SettingsDialogTest {

    @BeforeAll
    static void setUp() {
        try {
            FlatMacDarkLaf.setup();
        } catch (Exception ignored) {
        }
    }

    @Test
    @DisplayName("验证 SettingsDialog 顶层样式、顶部标题栏与左侧侧边栏深色统合")
    void testSettingsDialogDarkModeAndLayout() throws Exception {
        if (GraphicsEnvironment.isHeadless()) {
            return;
        }

        SettingsDialog dialog = new SettingsDialog(null);
        dialog.setSize(860, 560);

        JRootPane rootPane = dialog.getRootPane();
        assertNotNull(rootPane);

        // 1. 验证 macOS 原生全窗口内容与透明标题栏集成
        if (MacWindowUtils.isMac()) {
            assertEquals(Boolean.TRUE, rootPane.getClientProperty("apple.awt.fullWindowContent"),
                    "macOS 下应启用 fullWindowContent");
            assertEquals(Boolean.TRUE, rootPane.getClientProperty("apple.awt.transparentTitleBar"),
                    "macOS 下应启用 transparentTitleBar");
            assertEquals(Boolean.FALSE, rootPane.getClientProperty("apple.awt.windowTitleVisible"),
                    "macOS 下应隐藏原生窗口标题");
        }

        // 2. 验证 FlatLaf 标题栏与主体深色 100% 融合
        assertEquals(dialog.getContentPane().getBackground(),
                rootPane.getClientProperty(FlatClientProperties.TITLE_BAR_BACKGROUND),
                "标题栏背景色应与主体区域背景色一致");
        assertEquals(Boolean.FALSE, rootPane.getClientProperty(FlatClientProperties.TITLE_BAR_SHOW_TITLE),
                "应隐藏 FlatLaf 原生居中标题以采用左对齐自定义标题");

        // 3. 验证自定义顶部标题栏 titleBarPanel 及底部分割灰线
        JPanel titleBarPanel = dialog.getTitleBarPanel();
        assertNotNull(titleBarPanel, "应当存在自定义顶部标题栏");
        assertFalse(titleBarPanel.isOpaque(), "顶部标题栏应为透明以呈现主体纯深色背景");
        assertEquals(34, titleBarPanel.getPreferredSize().height, "顶部标题栏基准高度应为 34px");
        assertNotNull(titleBarPanel.getBorder(), "顶部标题栏应包含底部分割线边框");
        assertTrue(titleBarPanel.getBorder() instanceof javax.swing.border.CompoundBorder,
                "顶部标题栏边框应为包含分割线和内边距的 CompoundBorder");

        JLabel titleLabel = dialog.getTitleLabel();
        assertNotNull(titleLabel, "标题栏应包含标题标签");
        assertTrue(titleLabel.getFont().isBold(), "标题文本应为粗体");

        // 4. 验证左侧侧边栏改为主体区域深色
        JPanel leftSidebarPanel = dialog.getLeftSidebarPanel();
        assertNotNull(leftSidebarPanel, "应当存在左侧侧边栏");
        assertEquals(dialog.getContentPane().getBackground(), leftSidebarPanel.getBackground(),
                "左侧侧边栏背景色应与主体区域深色一致");

        // 5. 执行布局与渲染并输出快照验证
        Container contentPane = dialog.getContentPane();
        contentPane.setSize(860, 560);
        layoutRecursively(contentPane);

        BufferedImage img = new BufferedImage(860, 560, BufferedImage.TYPE_INT_ARGB);
        Graphics2D g2 = img.createGraphics();
        g2.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
        g2.setRenderingHint(RenderingHints.KEY_TEXT_ANTIALIASING, RenderingHints.VALUE_TEXT_ANTIALIAS_ON);
        contentPane.paint(g2);
        g2.dispose();

        File outFile = new File("target/settings_dialog_snapshot.png");
        outFile.getParentFile().mkdirs();
        ImageIO.write(img, "png", outFile);
        assertTrue(outFile.exists() && outFile.length() > 0, "应成功生成 SettingsDialog 渲染快照");
        dialog.dispose();
    }

    private static void layoutRecursively(Container c) {
        c.doLayout();
        for (Component child : c.getComponents()) {
            if (child instanceof Container cc) {
                layoutRecursively(cc);
            }
        }
    }
}
