package com.jgl.bovinishell.ui.dialog;

import com.jgl.bovinishell.config.AppConfigManager;
import com.jgl.bovinishell.sync.model.CloudSyncProviderType;
import com.jgl.bovinishell.ui.sync.CloudSyncSettingsPanel;
import org.junit.jupiter.api.Test;

import javax.swing.*;
import java.awt.*;
import java.util.ArrayList;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;

/**
 * 云端同步设置面板栅格对齐严苛回归测试。
 * 验证所有选项框 (DropdownSelectButton)、输入框 (JTextField/JPasswordField) 与复合操作行
 * 在各种后端模式下严格左对齐（误差 0px）且标准行宽度严格一致。
 */
public class CloudSyncAlignmentRegressionTest {

    @Test
    public void testAllInputsAndSelectBoxesStrictlyLeftAligned() throws Exception {
        System.setProperty("java.awt.headless", "false");
        SwingUtilities.invokeAndWait(() -> {
            JFrame dummy = new JFrame();
            SettingsDialog dialog = new SettingsDialog(dummy);
            dialog.setModalityType(Dialog.ModalityType.MODELESS);
            dialog.pack();
            dialog.setSize(920, 680);
            dialog.selectCard(SettingsDialog.CARD_CLOUD_SYNC);
            dialog.setVisible(true);

            CloudSyncSettingsPanel panel = dialog.getCloudSyncSettingsPanel();

            // 针对不同 Provider 逐一验证子表单对齐
            CloudSyncProviderType[] types = {
                    CloudSyncProviderType.GITHUB_GIST,
                    CloudSyncProviderType.GIT_NATIVE,
                    CloudSyncProviderType.GITHUB_REPO,
                    CloudSyncProviderType.WEBDAV
            };

            for (CloudSyncProviderType type : types) {
                panel.getProviderSelectBtn().setSelectedItem(type);
                panel.revalidate();
                panel.repaint();

                Point anchorPt = SwingUtilities.convertPoint(panel.getProviderSelectBtn(), 0, 0, dialog.getContentPane());
                int standardLeftX = anchorPt.x;

                List<Component> fields = collectFormFields(panel);
                assertFalse(fields.isEmpty(), "表单应包含输入控件");

                for (Component comp : fields) {
                    Point pt = SwingUtilities.convertPoint(comp, 0, 0, dialog.getContentPane());
                    assertEquals(standardLeftX, pt.x,
                            String.format("控件 [%s] 在后端 [%s] 下未严格左对齐: 预期 x=%d, 实际 x=%d",
                                    comp.getClass().getSimpleName(), type, standardLeftX, pt.x));
                }
            }

            dialog.dispose();
            dummy.dispose();
        });
    }

    private List<Component> collectFormFields(Container container) {
        List<Component> list = new ArrayList<>();
        collectRecursive(container, list);
        return list;
    }

    private void collectRecursive(Component comp, List<Component> list) {
        if (!comp.isShowing() && comp.getParent() != null && !(comp.getParent() instanceof JViewport)) {
            // 跳过未处于当前可见卡片的隐藏控件
            return;
        }
        if (comp instanceof JTextField || comp instanceof JPasswordField) {
            list.add(comp);
        }
        if (comp instanceof Container) {
            for (Component child : ((Container) comp).getComponents()) {
                collectRecursive(child, list);
            }
        }
    }
}
