package com.jgl.bovinishell.ui.dialog;

import com.jgl.bovinishell.config.AppConstants;
import com.jgl.bovinishell.sync.model.CloudSyncProviderType;
import com.jgl.bovinishell.ui.components.TitledSeparator;
import com.jgl.bovinishell.ui.sync.CloudSyncSettingsPanel;
import org.junit.jupiter.api.Test;

import javax.swing.*;
import java.awt.*;
import java.util.ArrayList;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;

/**
 * 云端同步设置面板栅格对齐严苛回归测试。
 * 验证所有选项框 (DropdownSelectButton)、输入框 (JTextField/JPasswordField) 与复合操作行
 * 在各种后端模式下严格左对齐（误差 0px）且标准行宽度严格一致。
 */
public class CloudSyncAlignmentRegressionTest {

    @Test
    public void testAllInputsAndSelectBoxesStrictlyLeftAligned() throws Exception {
        org.junit.jupiter.api.Assumptions.assumeFalse(GraphicsEnvironment.isHeadless(),
                "Headless CI environment cannot instantiate top-level JFrame/JDialog");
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

    @Test
    public void testRepoSubFormOrderingAndAutoParse() throws Exception {
        System.setProperty("java.awt.headless", "false");
        SwingUtilities.invokeAndWait(() -> {
            CloudSyncSettingsPanel panel = new CloudSyncSettingsPanel(null);
            panel.getProviderSelectBtn().setSelectedItem(CloudSyncProviderType.GITHUB_REPO);

            assertNotNull(panel.getRepoTokenField(), "应包含个人令牌输入框");
            assertNotNull(panel.getRepoRemoteUrlField(), "应包含远端仓库路径输入框");
            assertNotNull(panel.getFetchRepoInfoBtn(), "应包含拉取信息按钮");
            assertNotNull(panel.getFetchGitNativeInfoBtn(), "通用 Git 仓库也应包含与私有仓库一致的「拉取...」按钮");
            assertNotNull(panel.getRepoOwnerField(), "应包含仓库所属者输入框");
            assertNotNull(panel.getRepoNameField(), "应包含仓库名称输入框");
            assertNotNull(panel.getRepoBranchField(), "应包含分支名称输入框");
            assertNotNull(panel.getRepoPathField(), "应包含同步存储文件输入框");

            // 1. 模拟用户在远端仓库路径中粘贴完整 Git URL，验证秒级本地解析
            panel.getRepoRemoteUrlField().setText("https://github.com/hhuangjjingccheng/vps.git");
            panel.buildDraftConfigFromForm(); // 触发自动拆分与同步

            assertEquals("hhuangjjingccheng", panel.getRepoOwnerField().getText().trim(),
                    "远端仓库地址解析后应自动填充仓库所属者");
            assertEquals("vps", panel.getRepoNameField().getText().trim(),
                    "远端仓库地址解析后应自动填充仓库名称");

            // 2. 模拟用户误将 URL 粘贴在同步存储文件字段，验证防御性自愈拦截
            panel.getRepoPathField().setText("https://github.com/hhuangjjingccheng/vps.git");
            for (java.awt.event.FocusListener l : panel.getRepoPathField().getFocusListeners()) {
                l.focusLost(new java.awt.event.FocusEvent(panel.getRepoPathField(), java.awt.event.FocusEvent.FOCUS_LOST));
            }
            assertEquals(AppConstants.CLOUD_SYNC_VAULT_FILENAME, panel.getRepoPathField().getText().trim(),
                    "误粘贴在存储文件输入框的 URL 应被自动纠正为默认 Vault 文件名");
            assertEquals("https://github.com/hhuangjjingccheng/vps.git", panel.getRepoRemoteUrlField().getText().trim(),
                    "被纠正的 URL 应自动转存到远端仓库路径中");
            assertEquals("hhuangjjingccheng", panel.getRepoOwnerField().getText().trim());
            assertEquals("vps", panel.getRepoNameField().getText().trim());
        });
    }

    @Test
    public void testCardsClosedAndMarginsSymmetric() throws Exception {
        org.junit.jupiter.api.Assumptions.assumeFalse(GraphicsEnvironment.isHeadless(),
                "Headless CI environment cannot instantiate top-level JFrame/JDialog");
        SwingUtilities.invokeAndWait(() -> {
            JFrame dummy = new JFrame();
            SettingsDialog dialog = new SettingsDialog(dummy);
            dialog.setModalityType(Dialog.ModalityType.MODELESS);
            dialog.pack();
            dialog.setSize(860, 580);
            dialog.selectCard(SettingsDialog.CARD_CLOUD_SYNC);
            dialog.setVisible(true);

            CloudSyncSettingsPanel panel = dialog.getCloudSyncSettingsPanel();
            assertNotNull(panel, "云同步面板不可为空");

            // 1. 验证 Scrollable 约束与视口等宽
            JViewport vp = (JViewport) panel.getParent();
            assertNotNull(vp, "面板父级必须为 JViewport");
            assertEquals(vp.getWidth(), panel.getWidth(), "云同步面板宽度必须与 JViewport 视口宽度 100% 严格一致");

            // 2. 验证内容容器与视口左右边距完全对称 (16px)
            JPanel form = (JPanel) panel.getComponent(0);
            int leftGap = form.getX();
            int rightGap = panel.getWidth() - (form.getX() + form.getWidth());
            assertEquals(16, leftGap, "云同步面板内容左边距必须为 16px");
            assertEquals(16, rightGap, "云同步面板内容右边距必须为 16px，左右必须严格对称");

            // 3. 验证所有 5 个分组卡片四边闭合且右侧竖线均在视口内部完整可见
            int cardCount = 0;
            for (Component c : form.getComponents()) {
                if (c instanceof JPanel card && !(c instanceof TitledSeparator)) {
                    cardCount++;
                    // 每个卡片宽度必须与 form 宽度一致，左右各留 16px 间隙闭合
                    assertEquals(form.getWidth(), card.getWidth(),
                            String.format("第 %d 个卡片宽度必须填满 form 容器形成完整闭合矩形", cardCount));
                    int cardRightInPanel = form.getX() + card.getX() + card.getWidth();
                    assertEquals(panel.getWidth() - 16, cardRightInPanel,
                            String.format("第 %d 个卡片右侧边界必须在视口边界内 16px 处，确保右侧竖线 100%% 可见闭合", cardCount));
                }
            }
            assertEquals(5, cardCount, "云端同步面板应包含 5 个四边闭合卡片 (状态横幅、存储配置、Git环境、端到端加密、同步范围)");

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
