package com.jgl.bovinishell.ui.dialog;

import com.jgl.bovinishell.config.AppConfig;
import com.jgl.bovinishell.core.EventBusManager;
import com.jgl.bovinishell.core.event.NewNotificationEvent;
import com.jgl.bovinishell.model.NotificationItem;
import com.jgl.bovinishell.sync.model.CloudSyncProviderType;
import com.jgl.bovinishell.ui.FarRightBarPanel;
import com.jgl.bovinishell.ui.sync.CloudSyncNotificationHelper;
import com.jgl.bovinishell.ui.sync.CloudSyncSettingsPanel;
import com.jgl.bovinishell.utils.ThemeUtils;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import javax.swing.JButton;
import javax.swing.JFrame;
import javax.swing.JTree;
import javax.swing.SwingUtilities;
import javax.swing.tree.DefaultMutableTreeNode;
import javax.swing.tree.TreePath;
import java.awt.Component;
import java.awt.Dialog;
import java.lang.reflect.Field;
import java.util.ArrayList;
import java.util.Enumeration;
import java.util.List;
import java.util.concurrent.atomic.AtomicReference;

import static org.junit.jupiter.api.Assertions.*;

@DisplayName("设置切换未应用提示、云同步按钮精简、首次应用冲突触发与拉取通知联动测试")
public class SettingsNavigationAndCloudSyncFlowTest {

    @Test
    @DisplayName("1. 云端同步设置面板状态栏仅保留「测试连接」按钮，Git 操作收敛至 Git Log & Commit")
    void testCloudSyncSettingsPanelOnlyKeepsTestConnectionButton() throws Exception {
        SwingUtilities.invokeAndWait(() -> {
            CloudSyncSettingsPanel panel = new CloudSyncSettingsPanel(null);
            assertNotNull(panel.getStatusActionRow());
            assertNotNull(panel.getTestConnBtn());

            List<JButton> buttons = new ArrayList<>();
            for (Component comp : panel.getStatusActionRow().getComponents()) {
                if (comp instanceof JButton btn) {
                    buttons.add(btn);
                }
            }
            assertEquals(1, buttons.size(), "状态操作栏应仅保留 1 个「测试连接」按钮");
            assertSame(panel.getTestConnBtn(), buttons.get(0));
        });
    }

    @Test
    @DisplayName("2. 首次配置完成或拉取仓库信息成功后点击应用应判定触发智能同步/冲突决策弹窗")
    void testShouldTriggerInitialSyncAfterFirstConfigOrMetadataPull() throws Exception {
        SwingUtilities.invokeAndWait(() -> {
            CloudSyncSettingsPanel panel = new CloudSyncSettingsPanel(null);

            // 初始未配置状态加载
            AppConfig initial = new AppConfig();
            panel.loadFromConfig(initial);

            // 填入有效 GitHub 私有仓库凭据并勾选启用
            AppConfig configured = new AppConfig();
            configured.getCloudSync().setEnabled(true);
            configured.getCloudSync().setProviderTypeEnum(CloudSyncProviderType.GITHUB_REPO);
            configured.getCloudSync().setAccessTokenPlain("ghp_test_token_123456");
            configured.getCloudSync().setRepoOwner("demoUser");
            configured.getCloudSync().setRepoName("demoRepo");
            configured.getCloudSync().setRepoBranch("main");

            assertTrue(panel.shouldTriggerInitialSyncAfterApply(configured),
                    "首次完成有效配置点击应用后应触发智能同步与冲突检测");

            // 模拟已配置状态加载（无变更时不重复触发）
            panel.loadFromConfig(configured);
            assertFalse(panel.shouldTriggerInitialSyncAfterApply(configured),
                    "已配置且未改动远端信息时，普通应用不应重复弹窗");

            // 模拟点击「拉取...」成功获取仓库信息后点击应用 -> 应触发
            panel.markFetchedMetadataForTest(true);
            assertTrue(panel.shouldTriggerInitialSyncAfterApply(configured),
                    "执行「拉取...」成功后点击应用应触发智能同步与冲突决策弹窗");

            // 切换到通用 Git 仓库模式并点击应用 -> 不应自动触发 syncSmart / 生成自动 commit log
            AppConfig nativeGitCfg = new AppConfig();
            nativeGitCfg.getCloudSync().setEnabled(true);
            nativeGitCfg.getCloudSync().setProviderTypeEnum(CloudSyncProviderType.GIT_NATIVE);
            nativeGitCfg.getCloudSync().setGitRemoteUrl("https://github.com/demoUser/demoRepo.git");
            nativeGitCfg.getCloudSync().setRepoBranch("main");
            assertFalse(panel.shouldTriggerInitialSyncAfterApply(nativeGitCfg),
                    "通用 Git 仓库模式下保存配置不应自动触发同步提交，所有 Git 操作由用户在 Commit / Git Log 手动执行");
        });
    }

    @Test
    @DisplayName("3. 拉取/同步成功与失败通知同步至右侧通知中心与右上角红绿圆点，且不弹多余异常堆栈框")
    void testPullNotificationsSyncToRightPanelAndBadge() throws Exception {
        List<NotificationItem> captured = new ArrayList<>();
        Object anchor = new Object();
        EventBusManager.subscribeWeak(anchor, NewNotificationEvent.class, evt -> {
            if (evt != null && evt.getItem() != null) {
                captured.add(evt.getItem());
            }
        });

        FarRightBarPanel[] barHolder = new FarRightBarPanel[1];
        SwingUtilities.invokeAndWait(() -> barHolder[0] = new FarRightBarPanel());

        // 拉取成功 -> 右侧通知栏收到 SUCCESS + 铃铛右上角点亮绿色
        CloudSyncNotificationHelper.postSuccess("拉取仓库信息成功", "demoUser/demoRepo (main)");
        SwingUtilities.invokeAndWait(() -> {
            assertEquals(1, captured.size());
            assertEquals(NotificationItem.NotificationType.SUCCESS, captured.get(0).getType());
            assertEquals(ThemeUtils.getSuccessColor(), barHolder[0].getNotificationBadgeColor());
        });

        // 拉取失败 -> 右侧通知栏收到 ERROR（suppressExceptionDialog=true） + 铃铛右上角点亮红色
        CloudSyncNotificationHelper.postError("Git 拉取失败", "Authentication failed");
        SwingUtilities.invokeAndWait(() -> {
            assertEquals(2, captured.size());
            NotificationItem errItem = captured.get(1);
            assertEquals(NotificationItem.NotificationType.ERROR, errItem.getType());
            assertTrue(errItem.isSuppressExceptionDialog(), "拉取失败通知应抑制冗余 ExceptionDialog 堆栈框");
            assertEquals(ThemeUtils.getDangerColor(), barHolder[0].getNotificationBadgeColor());
        });
        assertNotNull(anchor);
    }

    @Test
    @DisplayName("4. 设置界面切换左侧标题时：未改动直接切换，有改动弹出提示并正确响应取消与放弃更改")
    void testSettingsSectionSwitchUnsavedChangesPrompt() throws Exception {
        CloudSyncSettingsPanel.setAutoSyncOnApplyEnabled(false);
        try {
            SwingUtilities.invokeAndWait(() -> {
                JFrame dummy = new JFrame();
                SettingsDialog dialog = new SettingsDialog(dummy);
                dialog.setModalityType(Dialog.ModalityType.MODELESS);
                try {
                    assertFalse(dialog.hasUnsavedChanges(), "刚打开设置时不应误判存在未应用变更");

                    // 切换到「连接与超时」
                    dialog.selectCard(com.jgl.bovinishell.ui.dialog.settings.TerminalConnectionSettingsPanel.CARD_KEY);
                    assertFalse(dialog.hasUnsavedChanges(), "纯浏览切换设置标题不应触发未保存变更");

                    // 修改默认端口触发未应用改动
                    String origPort = dialog.getTerminalConnectionSettingsPanel().getDefaultPortField().getText();
                    String changedPort = "22".equals(origPort.trim()) ? "2222" : "22";
                    dialog.getTerminalConnectionSettingsPanel().getDefaultPortField().setText(changedPort);
                    assertTrue(dialog.hasUnsavedChanges(), "修改表单内容后应检测到未应用变更");

                    // 反射获取 navTree 模拟用户点击「关于」标题节点
                    JTree navTree = getPrivateField(dialog, "navTree", JTree.class);
                    DefaultMutableTreeNode rootNode = getPrivateField(dialog, "rootNode", DefaultMutableTreeNode.class);
                    TreePath aboutPath = findTreePathByCardKey(rootNode, "card_about");
                    TreePath connPath = findTreePathByCardKey(rootNode, "card_terminal_conn");
                    assertNotNull(aboutPath);
                    assertNotNull(connPath);

                    // 场景 A：用户选择「取消」 -> 停留在原「连接与超时」页面且修改保留
                    AtomicReference<String> promptedSection = new AtomicReference<>();
                    dialog.setUnsavedChangesPromptHandler(title -> {
                        promptedSection.set(title);
                        return SettingsDialog.UnsavedChangesChoice.CANCEL;
                    });
                    navTree.setSelectionPath(aboutPath);
                    assertNotNull(promptedSection.get(), "有改动切换标题时必须触发是否应用的提示");
                    assertEquals(connPath, navTree.getSelectionPath(), "选择取消后应停留在原设置页");
                    assertEquals(changedPort, dialog.getTerminalConnectionSettingsPanel().getDefaultPortField().getText(),
                            "选择取消后用户输入的内容必须保留");

                    // 场景 B：用户选择「放弃更改」 -> 还原修改并顺利切换到目标标题
                    promptedSection.set(null);
                    dialog.setUnsavedChangesPromptHandler(title -> {
                        promptedSection.set(title);
                        return SettingsDialog.UnsavedChangesChoice.DISCARD;
                    });
                    navTree.setSelectionPath(aboutPath);
                    assertNotNull(promptedSection.get(), "再次切换时仍应提示");
                    assertEquals(aboutPath, navTree.getSelectionPath(), "选择放弃更改后应成功切换到目标标题");
                    assertFalse(dialog.hasUnsavedChanges(), "放弃更改并重载配置后脏状态应清零");
                    assertEquals(origPort, dialog.getTerminalConnectionSettingsPanel().getDefaultPortField().getText(),
                            "放弃更改后表单应恢复为已持久化的原值");
                } catch (Exception e) {
                    fail(e);
                } finally {
                    dialog.dispose();
                    dummy.dispose();
                }
            });
        } finally {
            CloudSyncSettingsPanel.setAutoSyncOnApplyEnabled(true);
        }
    }

    @Test
    @DisplayName("5. 冲突决策对话框在长设备名与全模块统计文案下应自动换行且完整展示不裁切")
    void testConflictDialogWrapsLongContentWithoutClipping() throws Exception {
        SwingUtilities.invokeAndWait(() -> {
            java.util.Map<com.jgl.bovinishell.service.ConfigImportExportService.ConfigFileType, Integer> counts =
                    new java.util.LinkedHashMap<>();
            counts.put(com.jgl.bovinishell.service.ConfigImportExportService.ConfigFileType.COMMANDS, 4);
            counts.put(com.jgl.bovinishell.service.ConfigImportExportService.ConfigFileType.KEYS, 1);
            counts.put(com.jgl.bovinishell.service.ConfigImportExportService.ConfigFileType.PROJECTS, 5);
            counts.put(com.jgl.bovinishell.service.ConfigImportExportService.ConfigFileType.SESSIONS, 8);
            counts.put(com.jgl.bovinishell.service.ConfigImportExportService.ConfigFileType.HISTORY, 26);

            com.jgl.bovinishell.sync.model.SyncConflictInfo info = new com.jgl.bovinishell.sync.model.SyncConflictInfo(
                    "dafangjuecichengdeMacBook-Air",
                    "dafangjuecichengdeMacBook-Air",
                    2L,
                    "2026-11-25 08:58:00",
                    counts,
                    counts
            );
            com.jgl.bovinishell.ui.sync.CloudSyncConflictDialog dialog =
                    new com.jgl.bovinishell.ui.sync.CloudSyncConflictDialog(null, info);
            dialog.setModalityType(Dialog.ModalityType.MODELESS);
            try {
                dialog.addNotify();
                dialog.setSize(640, 340);
                dialog.validate();
                dialog.doLayout();
                List<javax.swing.JTextArea> textAreas = new ArrayList<>();
                collectTextAreas(dialog.getContentPane(), textAreas);
                assertEquals(3, textAreas.size(), "冲突弹窗应使用 3 个原生折行 JTextArea（说明 + 本机概览 + 云端概览）");
                for (javax.swing.JTextArea area : textAreas) {
                    assertTrue(area.getLineWrap(), "文本区域必须启用自动换行");
                    assertTrue(area.getWidth() > 0 && area.getWidth() <= dialog.getWidth(),
                            "文本区域宽度必须在对话框可视宽度内: areaWidth=" + area.getWidth() + ", dialogWidth=" + dialog.getWidth());
                    assertTrue(area.getHeight() >= area.getPreferredSize().height,
                            "文本区域高度必须容纳完整折行内容: height=" + area.getHeight() + ", pref=" + area.getPreferredSize().height);
                }
            } finally {
                dialog.dispose();
            }
        });
    }

    private static void collectTextAreas(java.awt.Container container, List<javax.swing.JTextArea> out) {
        for (Component c : container.getComponents()) {
            if (c instanceof javax.swing.JTextArea ta) {
                out.add(ta);
            } else if (c instanceof java.awt.Container child) {
                collectTextAreas(child, out);
            }
        }
    }

    @SuppressWarnings("unchecked")
    private static <T> T getPrivateField(Object target, String name, Class<T> type) throws Exception {
        Field f = target.getClass().getDeclaredField(name);
        f.setAccessible(true);
        return (T) f.get(target);
    }

    private static TreePath findTreePathByCardKey(DefaultMutableTreeNode root, String cardKey) {
        Enumeration<?> en = root.breadthFirstEnumeration();
        while (en.hasMoreElements()) {
            Object next = en.nextElement();
            if (next instanceof DefaultMutableTreeNode node
                    && node.getUserObject() instanceof SettingsDialog.NavNodeUserObject uo
                    && cardKey.equals(uo.getCardKey())) {
                return new TreePath(node.getPath());
            }
        }
        return null;
    }
}
