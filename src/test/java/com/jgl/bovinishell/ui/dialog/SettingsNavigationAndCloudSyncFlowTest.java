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

            // 验证超长多行错误信息展示在状态徽标时，不会与左侧「启用无服务器云端同步」复选框重叠
            panel.setSize(620, 480);
            try {
                java.lang.reflect.Method refreshMethod = CloudSyncSettingsPanel.class.getDeclaredMethod(
                        "refreshStatusBadge", com.jgl.bovinishell.sync.model.SyncStatus.class, String.class);
                refreshMethod.setAccessible(true);
                refreshMethod.invoke(panel, com.jgl.bovinishell.sync.model.SyncStatus.ERROR,
                        "Git 远程变基同步失败:\nerror: The following untracked working tree files would be overwritten by merge:\n\tsessions.json\nPlease move or remove them before you merge. Aborting");
            } catch (Exception ex) {
                fail(ex);
            }
            panel.doLayout();
            layoutRecursively(panel);

            javax.swing.JCheckBox enableCb = panel.getEnabledCheckBox();
            javax.swing.JLabel badge = panel.getStatusBadgeLabel();
            java.awt.Point cbPt = SwingUtilities.convertPoint(enableCb, 0, 0, panel);
            java.awt.Point badgePt = SwingUtilities.convertPoint(badge, 0, 0, panel);
            assertTrue(badgePt.x >= cbPt.x + enableCb.getWidth(),
                    "长错误文案徽标必须右对齐并截断在剩余宽度内，不得与左侧启用复选框重叠: cbRight="
                            + (cbPt.x + enableCb.getWidth()) + ", badgeX=" + badgePt.x);
            assertNotNull(badge.getToolTipText(), "长错误文案应提供完整悬停 Tooltip");
            assertFalse(badge.getText().contains("\n"), "状态徽标应折叠为单行文本");
        });
    }

    private static void layoutRecursively(java.awt.Container c) {
        c.doLayout();
        for (Component child : c.getComponents()) {
            if (child instanceof java.awt.Container sub) {
                layoutRecursively(sub);
            }
        }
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

            // 切换到通用 Git 仓库模式：未点击「拉取...」直接应用 -> 不应自动触发同步
            panel.markFetchedMetadataForTest(false);
            AppConfig nativeGitCfg = new AppConfig();
            nativeGitCfg.getCloudSync().setEnabled(true);
            nativeGitCfg.getCloudSync().setProviderTypeEnum(CloudSyncProviderType.GIT_NATIVE);
            nativeGitCfg.getCloudSync().setGitRemoteUrl("https://github.com/demoUser/demoRepo.git");
            nativeGitCfg.getCloudSync().setRepoBranch("main");
            assertFalse(panel.shouldTriggerInitialSyncAfterApply(nativeGitCfg),
                    "通用 Git 仓库模式下未点击拉取直接保存配置不应自动触发同步");

            // 在通用 Git 仓库模式下显式点击「拉取...」成功后点击应用 -> 应触发非静默拉取与冲突检测
            panel.markFetchedMetadataForTest(true);
            assertTrue(panel.shouldTriggerInitialSyncAfterApply(nativeGitCfg),
                    "通用 Git 仓库模式下点击「拉取...」成功后点击应用应触发安全拉取与冲突检测");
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
    @DisplayName("3.1 所有方式拉取操作均应广播底部 GitTaskProgressEvent，与 Git Update 状态栏可视化一致")
    void testFetchRepoMetadataAndSyncSmartBroadcastBottomProgressEvent() throws Exception {
        List<com.jgl.bovinishell.core.event.GitTaskProgressEvent> events =
                java.util.Collections.synchronizedList(new ArrayList<>());
        Object anchor = new Object();
        com.jgl.bovinishell.core.EventBusManager testBus = new com.jgl.bovinishell.core.EventBusManager();
        testBus.doSubscribe(com.jgl.bovinishell.core.event.GitTaskProgressEvent.class, events::add,
                com.jgl.bovinishell.core.EventBusManager.ThreadMode.MAIN);

        com.jgl.bovinishell.sync.impl.CloudSyncServiceImpl svc = new com.jgl.bovinishell.sync.impl.CloudSyncServiceImpl(
                new com.jgl.bovinishell.repository.ConfigRepository() {
                    @Override
                    public AppConfig loadConfig() {
                        return new AppConfig();
                    }

                    @Override
                    public void saveConfig(AppConfig config) {
                    }
                },
                null,
                java.util.Set.of(),
                testBus
        );

        // 1. fetchRepoMetadataAsync（所有后端的「拉取...」按钮统一入口）应成对发布 start("Updating branches...") 与 finish()
        com.jgl.bovinishell.config.CloudSyncConfig draft = new com.jgl.bovinishell.config.CloudSyncConfig();
        draft.setProviderTypeEnum(CloudSyncProviderType.GIT_NATIVE);
        try {
            svc.fetchRepoMetadataAsync(draft).join();
        } catch (Exception ignored) {
            // 未注册 Provider 时预期抛异常，但底部进度条仍必须严格成对 start + finish
        }
        SwingUtilities.invokeAndWait(() -> {});

        assertEquals(2, events.size(), "拉取元信息必须成对触发 start 与 finish 进度事件");
        assertTrue(events.get(0).isActive(), "首个事件必须激活底部进度胶囊");
        assertEquals("Updating branches...", events.get(0).getTaskTitle(), "任务标题应与 Git Update 保持一致");
        assertNotNull(events.get(0).getCancelAction(), "底部进度胶囊应支持取消回调");
        assertFalse(events.get(1).isActive(), "结束事件必须关闭底部进度胶囊");

        // 2. syncSmartAsync（首次应用 / 拉取后同步入口）也必须成对发布 start 与 finish
        events.clear();
        svc.syncSmartAsync(info -> com.jgl.bovinishell.sync.model.ConflictResolution.CANCEL, false).join();
        SwingUtilities.invokeAndWait(() -> {});
        assertEquals(2, events.size(), "异步智能同步必须成对触发 start 与 finish 进度事件");
        assertTrue(events.get(0).isActive());
        assertEquals("Updating branches...", events.get(0).getTaskTitle());
        assertFalse(events.get(1).isActive());
        assertNotNull(anchor);
    }

    @Test
    @DisplayName("4. 设置界面切换左侧标题时：未改动直接切换，有改动弹出提示并正确响应取消与放弃更改")
    void testSettingsSectionSwitchUnsavedChangesPrompt() throws Exception {
        org.junit.jupiter.api.Assumptions.assumeFalse(java.awt.GraphicsEnvironment.isHeadless(),
                "Headless CI environment cannot instantiate top-level JFrame/JDialog");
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
        org.junit.jupiter.api.Assumptions.assumeFalse(java.awt.GraphicsEnvironment.isHeadless(),
                "Headless CI environment cannot instantiate top-level JDialog");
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
