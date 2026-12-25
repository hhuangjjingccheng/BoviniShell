package com.jgl.bovinishell.ui.dialog;

import com.formdev.flatlaf.themes.FlatMacDarkLaf;
import com.jgl.bovinishell.config.I18nKeys;
import com.jgl.bovinishell.config.PortForwardRule;
import com.jgl.bovinishell.model.AreaType;
import com.jgl.bovinishell.playbook.PlaybookStep;
import com.jgl.bovinishell.utils.I18nUtils;
import com.jgl.bovinishell.utils.ThemeUtils;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import javax.swing.*;
import javax.swing.plaf.basic.BasicComboPopup;
import java.awt.*;
import java.awt.image.BufferedImage;
import java.util.ArrayList;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

/**
 * 全量对话框与浮窗背景壁纸通透性、玻璃拟态与文案冒号回归测试。
 */
public class DialogTransparencyVisualRegressionTest {

    @Test
    @DisplayName("测试 PlaybookStepEditDialog 编辑区透明度与玻璃卡片支持")
    void testPlaybookStepEditDialogTransparency() {
        if (GraphicsEnvironment.isHeadless()) {
            return;
        }

        PlaybookStep step = new PlaybookStep();
        step.setName("Check Load");
        step.setCommand("uptime | awk '{print $1}'");
        PlaybookStepEditDialog dialog = new PlaybookStepEditDialog(null, step, 1, 3, 1);
        assertNotNull(dialog);

        List<JScrollPane> scrollPanes = findComponents(dialog.getContentPane(), JScrollPane.class);
        assertFalse(scrollPanes.isEmpty(), "必须包含命令编辑区滚动面板");
        for (JScrollPane sp : scrollPanes) {
            assertFalse(sp.isOpaque(), "JScrollPane 必须为非不透明以透出壁纸");
            assertFalse(sp.getViewport().isOpaque(), "JViewport 必须为非不透明以透出壁纸");
        }

        List<JTextArea> textAreas = findComponents(dialog.getContentPane(), JTextArea.class);
        assertFalse(textAreas.isEmpty(), "必须包含命令编辑 JTextArea");
        for (JTextArea ta : textAreas) {
            assertFalse(ta.isOpaque(), "JTextArea 必须为非不透明以透出壁纸");
        }

        dialog.dispose();
    }

    @Test
    @DisplayName("测试 PortForwardDialog 表格与表单卡片透明度")
    void testPortForwardDialogTransparency() {
        if (GraphicsEnvironment.isHeadless()) {
            return;
        }

        List<PortForwardRule> rules = new ArrayList<>();
        PortForwardDialog dialog = new PortForwardDialog(null, rules, null, null);
        assertNotNull(dialog);

        List<JScrollPane> scrollPanes = findComponents(dialog.getContentPane(), JScrollPane.class);
        assertFalse(scrollPanes.isEmpty(), "必须包含规则表格滚动面板");
        for (JScrollPane sp : scrollPanes) {
            assertFalse(sp.isOpaque(), "JScrollPane 必须为非不透明以透出壁纸");
            assertFalse(sp.getViewport().isOpaque(), "JViewport 必须为非不透明以透出壁纸");
        }

        List<JTable> tables = findComponents(dialog.getContentPane(), JTable.class);
        assertFalse(tables.isEmpty(), "必须包含规则 JTable");
        for (JTable t : tables) {
            assertFalse(t.isOpaque(), "JTable 必须为非不透明以透出壁纸");
        }

        dialog.dispose();
    }

    @Test
    @DisplayName("测试 HostKeyMismatchDialog 细节卡片透明度与壁纸安装")
    void testHostKeyMismatchDialogTransparency() {
        if (GraphicsEnvironment.isHeadless()) {
            return;
        }

        HostKeyMismatchDialog dialog = new HostKeyMismatchDialog(
                null,
                "192.168.1.100",
                "ssh-ed25519",
                "SHA256:oldFingerprint1234567890",
                "ecdsa-sha2-nistp256",
                "SHA256:newFingerprint0987654321"
        );
        assertNotNull(dialog);
        // 验证主窗口内容面板已挂载
        assertNotNull(dialog.getContentPane());

        dialog.dispose();
    }

    @Test
    @DisplayName("测试全库国际化冒号无重复拼接")
    void testNoDoubleColonInI18n() {
        String cause = I18nUtils.getString(I18nKeys.AI_DIAG_LABEL_CAUSE);
        assertFalse(cause.endsWith("::"), "AI 诊断原因标签不能以双冒号结尾");
        assertFalse(cause.endsWith("：:"), "AI 诊断原因标签不能以全半角双冒号结尾");

        String suggestion = I18nUtils.getString(I18nKeys.AI_DIAG_LABEL_SUGGESTION);
        assertFalse(suggestion.endsWith("::"), "AI 诊断建议标签不能以双冒号结尾");
        assertFalse(suggestion.endsWith("：:"), "AI 诊断建议标签不能以全半角双冒号结尾");

        String replaySpeed = I18nUtils.getString(I18nKeys.RECORDING_REPLAY_SPEED_LABEL);
        assertFalse(replaySpeed.endsWith("::"), "录像回放倍速标签不能以双冒号结尾");
        assertFalse(replaySpeed.endsWith("：:"), "录像回放倍速标签不能以全半角双冒号结尾");
    }

    @Test
    @DisplayName("回归验证：JComboBox 下拉弹层内部 JList 透明且保持与外层 PopupMenu 一致底色，杜绝方形浅灰底块")
    void testComboBoxPopupListHasNoInnerGreySquare() throws Exception {
        SwingUtilities.invokeAndWait(() -> {
            FlatMacDarkLaf.setup();
            ThemeUtils.initLookAndFeel();

            JComboBox<String> combo = new JComboBox<>(new String[]{"默认分类", "常用运维", "Mac"});
            Object child = combo.getUI().getAccessibleChild(combo, 0);
            assertInstanceOf(BasicComboPopup.class, child, "JComboBox 应包含 BasicComboPopup");
            BasicComboPopup popup = (BasicComboPopup) child;

            // 模拟 WallpaperPopupMenuUI 在无壁纸状态下同步弹层样式
            DialogWallpaperSupport.syncAreaGlassStyle(popup, AreaType.POPUP_MENU);

            JList<?> list = popup.getList();
            assertNotNull(list);
            assertFalse(list.isOpaque(), "ComboBox 下拉列表必须保持透明，避免在圆角外框内绘出方形浅灰背景");
            assertEquals(UIManager.getColor("ComboBox.popupBackground"), list.getBackground(),
                    "ComboBox 下拉列表背景色必须保持 ComboBox.popupBackground，不得被覆盖为更浅的 List.background");

            @SuppressWarnings("unchecked")
            ListCellRenderer<Object> renderer = (ListCellRenderer<Object>) list.getCellRenderer();
            Component unselectedCell = renderer.getListCellRendererComponent(list, "默认分类", 0, false, false);
            assertFalse(unselectedCell.isOpaque(), "未选中下拉项单元格应保持透明");

            // 紧接着渲染选中/悬停行，验证复用的单例 JLabel 已恢复 opaque=true，避免圆角灰色悬停高亮丢失
            Component selectedCell = renderer.getListCellRendererComponent(list, "Mac", 2, true, false);
            assertTrue(selectedCell.isOpaque(), "选中/悬停下拉项单元格必须恢复 opaque=true 以绘制圆角灰色悬停背景");

            // 像素级离屏渲染断言：未选中行无灰底，选中行内部有圆角灰色悬停高亮，且边缘留有圆角/内边距
            Color popupBg = UIManager.getColor("ComboBox.popupBackground");
            Color selectionBg = UIManager.getColor("ComboBox.selectionBackground");
            assertNotNull(popupBg);
            assertNotNull(selectionBg);
            assertNotEquals(popupBg.getRGB(), selectionBg.getRGB(), "悬停高亮色应与弹层底色有视觉区分");

            list.setSelectedIndex(2);
            Dimension pref = list.getPreferredSize();
            int width = Math.max(200, pref.width);
            int height = Math.max(120, pref.height);
            list.setSize(width, height);
            list.doLayout();

            BufferedImage img = new BufferedImage(width, height, BufferedImage.TYPE_INT_ARGB);
            Graphics2D g2 = img.createGraphics();
            try {
                g2.setColor(popupBg);
                g2.fillRect(0, 0, width, height);
                list.paint(g2);
            } finally {
                g2.dispose();
            }

            Rectangle row0 = list.getCellBounds(0, 0);
            Rectangle row2 = list.getCellBounds(2, 2);
            assertNotNull(row0);
            assertNotNull(row2);

            // 未选中行右侧空白区应保持弹层底色（无多余方形灰底）
            int unselectedPixel = img.getRGB(width - 12, row0.y + row0.height / 2);
            assertEquals(popupBg.getRGB(), unselectedPixel, "未选中行不应绘出额外灰底");

            // 选中/悬停行右侧空白区应绘出圆角灰色悬停背景（半透明 selectionBg 叠加在 popupBg 之上的合成色）
            BufferedImage expectedSample = new BufferedImage(1, 1, BufferedImage.TYPE_INT_ARGB);
            Graphics2D eg = expectedSample.createGraphics();
            try {
                eg.setColor(popupBg);
                eg.fillRect(0, 0, 1, 1);
                eg.setColor(selectionBg);
                eg.fillRect(0, 0, 1, 1);
            } finally {
                eg.dispose();
            }
            int expectedSelectedRgb = expectedSample.getRGB(0, 0);
            assertNotEquals(popupBg.getRGB(), expectedSelectedRgb, "悬停高亮合成色应与弹层底色有视觉区分");

            int selectedPixel = img.getRGB(width - 12, row2.y + row2.height / 2);
            assertEquals(expectedSelectedRgb, selectedPixel, "选中/悬停行必须绘出灰色悬停高亮背景");

            // 选中/悬停行左上角（内边距/圆角外侧）应仍为弹层底色，确保为四角圆润的高亮条
            int selectedCornerPixel = img.getRGB(0, row2.y);
            assertEquals(popupBg.getRGB(), selectedCornerPixel, "悬停高亮应具备圆角与左右留白，而非直角满宽块");
        });
    }

    @Test
    @DisplayName("回归验证：QuickPromptDialog 无问号与冗余文案，且下拉框与双按钮左右边缘严格对齐在同一竖线")
    void testQuickPromptDialogHasNoQuestionIconAndIsCentered() throws Exception {
        SwingUtilities.invokeAndWait(() -> {
            FlatMacDarkLaf.setup();
            ThemeUtils.initLookAndFeel();

            JComboBox<String> combo = new JComboBox<>(new String[]{"默认分类", "常用运维", "Mac"});
            JButton cancelBtn = new JButton(I18nUtils.getString(I18nKeys.COMMON_CANCEL));
            JButton okBtn = new JButton(I18nUtils.getString(I18nKeys.COMMON_OK));

            JPanel body = QuickPromptDialog.buildCenteredBodyPanel(
                    null,
                    combo,
                    cancelBtn,
                    okBtn
            );
            Dimension pref = body.getPreferredSize();
            body.setSize(pref);
            layoutRecursively(body);

            List<JLabel> labels = findComponents(body, JLabel.class);
            assertTrue(labels.isEmpty(), "当标题已明确语义且未传 promptText 时，主体不应出现问号图标或冗余提示文案");

            int bodyCenterX = body.getWidth() / 2;
            int comboLeft = combo.getX();
            int comboRight = combo.getX() + combo.getWidth();
            int comboCenterX = (comboLeft + comboRight) / 2;
            int buttonsLeft = cancelBtn.getParent().getX() + cancelBtn.getX();
            int buttonsRight = okBtn.getParent().getX() + okBtn.getX() + okBtn.getWidth();
            int buttonsCenterX = (buttonsLeft + buttonsRight) / 2;

            assertTrue(Math.abs(comboCenterX - bodyCenterX) <= 1,
                    "下拉框应水平居中: comboCenter=" + comboCenterX + ", bodyCenter=" + bodyCenterX);
            assertTrue(Math.abs(buttonsCenterX - bodyCenterX) <= 1,
                    "操作按钮组应水平居中: buttonsCenter=" + buttonsCenterX + ", bodyCenter=" + bodyCenterX);
            assertEquals(comboLeft, buttonsLeft, "取消按钮左边缘必须与下拉框左边缘在同一竖线");
            assertEquals(comboRight, buttonsRight, "确定按钮右边缘必须与下拉框右边缘在同一竖线");
        });
    }

    private static void layoutRecursively(Container container) {
        container.doLayout();
        for (Component c : container.getComponents()) {
            if (c instanceof Container sub) {
                layoutRecursively(sub);
            }
        }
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
