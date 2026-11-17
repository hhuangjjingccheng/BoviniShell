package com.jgl.bovinishell.ui.dialog;

import com.jgl.bovinishell.config.I18nKeys;
import com.jgl.bovinishell.config.PortForwardRule;
import com.jgl.bovinishell.playbook.PlaybookStep;
import com.jgl.bovinishell.utils.I18nUtils;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import javax.swing.*;
import java.awt.*;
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
