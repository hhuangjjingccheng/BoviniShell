package com.jgl.bovinishell.ui;

import com.formdev.flatlaf.FlatClientProperties;
import com.jgl.bovinishell.ui.components.DropdownSelectButton;
import com.jgl.bovinishell.ui.sync.GitLogPanel;
import com.jgl.bovinishell.utils.ThemeUtils;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import javax.swing.*;
import java.awt.*;
import java.awt.image.BufferedImage;
import java.lang.reflect.Field;

import static org.junit.jupiter.api.Assertions.*;

/**
 * 下拉选择按钮组件 (DropdownSelectButton) 与 Git Log 过滤栏下拉按钮四角无白点瑕疵渲染测试。
 * <p>
 * 验证：
 * 1. DropdownSelectButton 始终保持非不透明 (setOpaque(false))，杜绝 Swing 填充矩形底色遮盖抗锯齿圆角。
 * 2. FlatLaf STYLE 样式显式注入 focusWidth: 0; innerFocusWidth: 0;，杜绝 MacDarkLaf 外围焦点光晕与四角白点。
 * 3. GitLogPanel 中三个过滤下拉按钮 (branchFilterBtn, userFilterBtn, dateFilterBtn) 在默认及玻璃模式下四角平滑无白点。
 */
public class DropdownCornerRenderingTest {

    @BeforeAll
    public static void setUp() {
        ThemeUtils.initLookAndFeel();
    }

    @Test
    @DisplayName("验证 DropdownSelectButton 全生命周期保持 setOpaque(false) 且 focusWidth 为 0")
    public void testDropdownSelectButtonNonOpaqueAndZeroFocusWidth() throws Exception {
        SwingUtilities.invokeAndWait(() -> {
            DropdownSelectButton<String> btn = new DropdownSelectButton<>(s -> "Item: " + s);
            btn.addItem("All");

            // 1. 默认状态 (applyInputFieldStyle)
            assertFalse(btn.isOpaque(), "默认输入框风格下 DropdownSelectButton 必须为非不透明 (setOpaque(false))");
            Object styleObj = btn.getClientProperty(FlatClientProperties.STYLE);
            assertNotNull(styleObj, "FlatLaf STYLE 属性不应为空");
            String style = styleObj.toString();
            assertTrue(style.contains("focusWidth: 0"), "默认风格中必须显式设置 focusWidth: 0 消除焦点环外框白点");
            assertTrue(style.contains("innerFocusWidth: 0"), "默认风格中必须显式设置 innerFocusWidth: 0");

            // 2. 玻璃风格 (applyGlassStyle(true))
            btn.applyGlassStyle(true);
            assertFalse(btn.isOpaque(), "玻璃风格下 DropdownSelectButton 必须为非不透明 (setOpaque(false))");
            styleObj = btn.getClientProperty(FlatClientProperties.STYLE);
            assertNotNull(styleObj);
            style = styleObj.toString();
            assertTrue(style.contains("focusWidth: 0"), "玻璃风格中必须显式设置 focusWidth: 0");
            assertTrue(style.contains("innerFocusWidth: 0"), "玻璃风格中必须显式设置 innerFocusWidth: 0");

            // 3. 还原非玻璃风格 (applyGlassStyle(false))
            btn.applyGlassStyle(false);
            assertFalse(btn.isOpaque(), "切回实心风格后 DropdownSelectButton 必须保持非不透明 (setOpaque(false))");
            styleObj = btn.getClientProperty(FlatClientProperties.STYLE);
            assertNotNull(styleObj);
            style = styleObj.toString();
            assertTrue(style.contains("focusWidth: 0"), "切回实心风格后必须保留 focusWidth: 0");
            assertTrue(style.contains("innerFocusWidth: 0"), "切回实心风格后必须保留 innerFocusWidth: 0");
        });
    }

    @Test
    @DisplayName("验证 GitLogPanel 顶栏三个下拉按钮非不透明且样式同步")
    public void testGitLogPanelDropdownButtonsTransparency() throws Exception {
        SwingUtilities.invokeAndWait(() -> {
            try {
                GitLogPanel panel = new GitLogPanel();
                panel.setSize(1000, 400);

                Field fBranch = GitLogPanel.class.getDeclaredField("branchFilterBtn");
                Field fUser = GitLogPanel.class.getDeclaredField("userFilterBtn");
                Field fDate = GitLogPanel.class.getDeclaredField("dateFilterBtn");
                fBranch.setAccessible(true);
                fUser.setAccessible(true);
                fDate.setAccessible(true);

                DropdownSelectButton<?> branchBtn = (DropdownSelectButton<?>) fBranch.get(panel);
                DropdownSelectButton<?> userBtn = (DropdownSelectButton<?>) fUser.get(panel);
                DropdownSelectButton<?> dateBtn = (DropdownSelectButton<?>) fDate.get(panel);

                assertNotNull(branchBtn, "branchFilterBtn 不应为 null");
                assertNotNull(userBtn, "userFilterBtn 不应为 null");
                assertNotNull(dateBtn, "dateFilterBtn 不应为 null");

                assertFalse(branchBtn.isOpaque(), "branchFilterBtn 必须为非不透明");
                assertFalse(userBtn.isOpaque(), "userFilterBtn 必须为非不透明");
                assertFalse(dateBtn.isOpaque(), "dateFilterBtn 必须为非不透明");

                for (DropdownSelectButton<?> btn : new DropdownSelectButton<?>[]{branchBtn, userBtn, dateBtn}) {
                    String style = String.valueOf(btn.getClientProperty(FlatClientProperties.STYLE));
                    assertTrue(style.contains("focusWidth: 0"), "GitLog 下拉按钮样式必须包含 focusWidth: 0");
                    assertTrue(style.contains("innerFocusWidth: 0"), "GitLog 下拉按钮样式必须包含 innerFocusWidth: 0");
                }
            } catch (Exception e) {
                fail("GitLogPanel 下拉框测试反射异常: " + e.getMessage());
            }
        });
    }

    @Test
    @DisplayName("验证离屏绘制时下拉按钮四角平滑无白色杂点 (像素级灰度 < 65)")
    public void testRenderCleanCornersWithoutWhiteArtifacts() throws Exception {
        SwingUtilities.invokeAndWait(() -> {
            JPanel container = new JPanel(new FlowLayout(FlowLayout.LEFT, 10, 10));
            Color bg = new Color(30, 30, 30);
            container.setBackground(bg);

            DropdownSelectButton<String> btn = new DropdownSelectButton<>(s -> "Branch: " + s);
            btn.addItem("All");
            container.add(btn);

            container.setSize(200, 60);
            container.doLayout();
            btn.doLayout();

            BufferedImage img = new BufferedImage(200, 60, BufferedImage.TYPE_INT_ARGB);
            Graphics2D g2 = img.createGraphics();
            container.paint(g2);
            g2.dispose();

            Rectangle bounds = btn.getBounds();
            int x0 = bounds.x;
            int y0 = bounds.y;
            int x1 = bounds.x + bounds.width - 1;
            int y1 = bounds.y + bounds.height - 1;

            // 检查 4 个顶角的像素值，严禁出现 >= 100 的亮白点杂色
            int[] cornerPixels = {
                    img.getRGB(x0, y0),
                    img.getRGB(x1, y0),
                    img.getRGB(x0, y1),
                    img.getRGB(x1, y1)
            };

            for (int i = 0; i < cornerPixels.length; i++) {
                int rgb = cornerPixels[i];
                int r = (rgb >> 16) & 0xff;
                int g = (rgb >> 8) & 0xff;
                int b = rgb & 0xff;

                // 顶角处必须保持与底层容器底色一致或圆角边缘抗锯齿微过渡 (RGB 应接近 30，绝不能大于 70)
                assertTrue(r < 70 && g < 70 && b < 70,
                        String.format("角点 %d 像素偏亮 (RGB=[%d, %d, %d])，存在白点瑕疵！", i, r, g, b));
            }
        });
    }
}
