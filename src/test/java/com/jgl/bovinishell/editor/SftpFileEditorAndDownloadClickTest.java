package com.jgl.bovinishell.editor;

import com.formdev.flatlaf.themes.FlatMacDarkLaf;
import com.google.inject.AbstractModule;
import com.google.inject.Guice;
import com.google.inject.Injector;
import com.google.inject.name.Names;
import com.jgl.bovinishell.config.SessionConfig;
import com.jgl.bovinishell.core.AppContext;
import com.jgl.bovinishell.core.EventBusManager;
import com.jgl.bovinishell.core.event.CloudSyncStateEvent;
import com.jgl.bovinishell.core.event.OpenRemoteFileEvent;
import com.jgl.bovinishell.core.transfer.TransferTask;
import com.jgl.bovinishell.model.TerminalModel;
import com.jgl.bovinishell.model.TerminalTab;
import com.jgl.bovinishell.ssh.SftpBrowserWidget;
import com.jgl.bovinishell.sync.git.GitEnvironmentService;
import com.jgl.bovinishell.sync.model.SyncStatus;
import com.jgl.bovinishell.ui.TerminalAreaController;
import com.jgl.bovinishell.ui.TerminalSessionManager;
import com.jgl.bovinishell.ui.editor.GutterChangeChunk;
import com.jgl.bovinishell.ui.editor.SftpFileEditorPanel;
import com.jgl.bovinishell.ui.transfer.TransferTaskRowPanel;
import com.jgl.bovinishell.utils.FileUtils;
import com.jgl.bovinishell.utils.ThemeUtils;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import javax.swing.*;
import java.awt.*;
import java.awt.event.MouseEvent;
import java.awt.event.MouseListener;
import java.io.File;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.function.BooleanSupplier;

import static org.junit.jupiter.api.Assertions.*;

public class SftpFileEditorAndDownloadClickTest {

    @BeforeAll
    static void initLaf() {
        try {
            FlatMacDarkLaf.setup();
            ThemeUtils.initLookAndFeel();
        } catch (Exception ignored) {
        }
    }

    @Test
    @DisplayName("验证 isConfigFile 能够准确识别各类常用配置文件和脚本文件")
    void testIsConfigFile() {
        // 典型配置文件
        assertTrue(SftpBrowserWidget.isConfigFile("redis.conf"), "redis.conf 应被识别为配置文件");
        assertTrue(SftpBrowserWidget.isConfigFile("nginx.conf"), "nginx.conf 应被识别为配置文件");
        assertTrue(SftpBrowserWidget.isConfigFile("my.cnf"), "my.cnf 应被识别为配置文件");
        assertTrue(SftpBrowserWidget.isConfigFile("application.properties"), ".properties 应被识别为配置文件");
        assertTrue(SftpBrowserWidget.isConfigFile("config.yaml"), ".yaml 应被识别为配置文件");
        assertTrue(SftpBrowserWidget.isConfigFile("settings.yml"), ".yml 应被识别为配置文件");
        assertTrue(SftpBrowserWidget.isConfigFile("package.json"), ".json 应被识别为配置文件");
        assertTrue(SftpBrowserWidget.isConfigFile("pom.xml"), ".xml 应被识别为配置文件");
        assertTrue(SftpBrowserWidget.isConfigFile("config.toml"), ".toml 应被识别为配置文件");
        assertTrue(SftpBrowserWidget.isConfigFile("app.ini"), ".ini 应被识别为配置文件");
        assertTrue(SftpBrowserWidget.isConfigFile(".env"), ".env 应被识别为配置文件");
        assertTrue(SftpBrowserWidget.isConfigFile("deploy.sh"), ".sh 应被识别为脚本文件");
        assertTrue(SftpBrowserWidget.isConfigFile("schema.sql"), ".sql 应被识别为脚本文件");
        assertTrue(SftpBrowserWidget.isConfigFile("Dockerfile"), "Dockerfile 应被识别为配置文件");
        assertTrue(SftpBrowserWidget.isConfigFile("Makefile"), "Makefile 应被识别为配置文件");
        assertTrue(SftpBrowserWidget.isConfigFile("hosts"), "hosts 应被识别为配置文件");

        // 二进制/多媒体文件不属于配置文件
        assertFalse(SftpBrowserWidget.isConfigFile("photo.png"), "png 不应被识别为配置文件");
        assertFalse(SftpBrowserWidget.isConfigFile("archive.tar.gz"), "tar.gz 不应被识别为配置文件");
        assertFalse(SftpBrowserWidget.isConfigFile("app.zip"), "zip 不应被识别为配置文件");
        assertFalse(SftpBrowserWidget.isConfigFile("binary.bin"), "bin 不应被识别为配置文件");
        assertFalse(SftpBrowserWidget.isConfigFile(null), "null 应返回 false");
        assertFalse(SftpBrowserWidget.isConfigFile(""), "空文件名应返回 false");
    }

    @Test
    @DisplayName("验证双击打开SFTP远程文件时，在当前会话右侧插入同级文件编辑标签")
    void testPeerFileTabCreationNextToActiveSession() throws Exception {
        if (GraphicsEnvironment.isHeadless()) {
            return;
        }

        TerminalModel model = new TerminalModel();
        JTabbedPane tabbedPane = new JTabbedPane();
        TerminalSessionManager sessionManager = new TerminalSessionManager(model, tabbedPane, null);

        SessionConfig config = new SessionConfig();
        config.setHost("192.168.20.230");
        config.setName("192.168.20.230");

        // 创建第一个终端标签 192.168.20.230
        TerminalTab sshTab = new TerminalTab("192.168.20.230", config);
        sessionManager.insertTabToUI("default", sshTab, 0);

        assertEquals(1, tabbedPane.getTabCount());
        assertEquals("192.168.20.230", tabbedPane.getTitleAt(0));

        // 模拟 SFTP 双击 redis.conf 派发 OpenRemoteFileEvent
        OpenRemoteFileEvent event = new OpenRemoteFileEvent(
                null,
                config,
                "/etc/redis/redis.conf",
                "redis.conf",
                4096
        );

        sessionManager.onOpenRemoteFile(event);

        // 等待 EDT 执行
        SwingUtilities.invokeAndWait(() -> {});

        // 验证标签页增至 2 个
        assertEquals(2, tabbedPane.getTabCount(), "应成功插入新标签页");

        // 验证插入在 index 1（即当前 192.168.20.230 的右侧）
        TerminalTab fileTab = model.getFolderTabsMap().get("default").get(1);
        assertNotNull(fileTab, "新文件标签应位于当前标签右侧");
        assertTrue(fileTab.isFileTab(), "标签页应标记为 isFileTab = true");
        assertEquals("/etc/redis/redis.conf", fileTab.getRemoteFilePath());
        assertEquals("192.168.20.230-redis.conf", fileTab.getTitle(), "标签标题应为 [服务器名称/IP]-[文件名]");
        assertEquals("192.168.20.230-redis.conf", tabbedPane.getTitleAt(1));

        // 验证当前选中的就是新插入的文件标签
        assertEquals(1, tabbedPane.getSelectedIndex(), "新建标签页应自动处于激活选中状态");

        // 再次打开同一个文件，验证直接复用激活而不是重复创建
        sessionManager.onOpenRemoteFile(event);
        SwingUtilities.invokeAndWait(() -> {});
        assertEquals(2, tabbedPane.getTabCount(), "再次打开相同文件不应产生重复标签");
        assertEquals(1, tabbedPane.getSelectedIndex(), "已存在的文件标签应直接被选中激活");
    }

    @Test
    @DisplayName("验证首次双击SFTP文件立即呈现编辑器面板，且旧终端面板立刻隐藏不出现遮挡")
    void testFirstDoubleClickImmediatelyDisplaysFileEditorAndHidesTerminal() throws Exception {
        if (GraphicsEnvironment.isHeadless()) {
            return;
        }

        TerminalAreaController controller = new TerminalAreaController(null);
        TerminalSessionManager sessionManager = controller.getSessionManager();
        JTabbedPane tabbedPane = controller.getTerminalTabbedPane();

        SessionConfig config = new SessionConfig();
        config.setHost("192.168.20.230");
        config.setName("192.168.20.230");

        // 1. 创建第一个终端标签 192.168.20.230
        JPanel mockTerminalPanel = new JPanel();
        TerminalTab sshTab = new TerminalTab("192.168.20.230", config, mockTerminalPanel, false);
        sessionManager.insertTabToUI("default", sshTab, 0);

        assertEquals(1, tabbedPane.getTabCount());
        assertTrue(mockTerminalPanel.isVisible(), "当前选中的终端面板必须可见");

        // 2. 模拟首次双击远程文件打开编辑标签
        OpenRemoteFileEvent event = new OpenRemoteFileEvent(
                null,
                config,
                "/etc/redis/redis.conf",
                "redis.conf",
                4096
        );
        sessionManager.onOpenRemoteFile(event);
        SwingUtilities.invokeAndWait(() -> {});

        assertEquals(2, tabbedPane.getTabCount(), "标签总数应为 2");
        assertEquals(1, tabbedPane.getSelectedIndex(), "文件标签必须立刻处于选中状态");

        Component tab0Comp = tabbedPane.getComponentAt(0);
        Component tab1Comp = tabbedPane.getComponentAt(1);

        // 3. 验证首次双击打开后：原终端面板必须不可见，文件编辑器必须可见
        assertFalse(tab0Comp.isVisible(), "首次双击后，前一个终端面板必须立即隐藏 (visible=false)");
        assertTrue(tab1Comp.isVisible(), "首次双击后，文件编辑器面板必须立即显示 (visible=true)");

        // 4. 模拟 tabs count 变更回调 applyCurrentLayout 后的状态
        controller.onTabsCountChanged();
        SwingUtilities.invokeAndWait(() -> {});

        assertFalse(tab0Comp.isVisible(), "applyCurrentLayout 后非当前选中的终端面板依然保持隐藏");
        assertTrue(tab1Comp.isVisible(), "applyCurrentLayout 后当前选中的编辑器面板依然保持可见");

        // 5. 切换回终端标签，验证终端可见，编辑器隐藏
        tabbedPane.setSelectedIndex(0);
        SwingUtilities.invokeAndWait(() -> {});
        assertTrue(tab0Comp.isVisible(), "切换回终端标签后，终端面板必须可见");
        assertFalse(tab1Comp.isVisible(), "切换回终端标签后，编辑器面板必须隐藏");

        // 6. 再次切回编辑器标签，验证编辑器可见，终端隐藏
        tabbedPane.setSelectedIndex(1);
        SwingUtilities.invokeAndWait(() -> {});
        assertFalse(tab0Comp.isVisible(), "切回编辑器标签后，终端面板必须隐藏");
        assertTrue(tab1Comp.isVisible(), "切回编辑器标签后，编辑器面板必须可见");
    }

    @Test
    @DisplayName("验证文件类型标签不污染终端编号 1, 2, 3...")
    void testReindexTabsSkipsFileTabs() {
        TerminalModel model = new TerminalModel();
        TerminalSessionManager sessionManager = new TerminalSessionManager(model, new JTabbedPane(), null);

        SessionConfig config = new SessionConfig();
        config.setName("WebCluster");

        TerminalTab tab1 = new TerminalTab("WebCluster", config);
        TerminalTab fileTab = new TerminalTab("WebCluster-redis.conf", config, new JPanel(), true);
        TerminalTab tab2 = new TerminalTab("WebCluster", config);

        model.getFolderTabsMap().put("default", new java.util.ArrayList<>(List.of(tab1, fileTab, tab2)));

        sessionManager.reindexTabs("default");

        assertEquals(1, tab1.getSessionIndex(), "第一个终端会话序号应为 1");
        assertEquals(0, fileTab.getSessionIndex(), "文件标签序号应为 0（不占用会话编号）");
        assertEquals(2, tab2.getSessionIndex(), "第二个终端会话序号应连续为 2");
    }

    @Test
    @DisplayName("验证 TransferTaskRowPanel 点击支持打开本地文件及文件夹")
    void testTransferTaskRowPanelClickOpensLocal() throws Exception {
        if (GraphicsEnvironment.isHeadless()) {
            return;
        }

        // 创建临时测试文件
        File tempFile = File.createTempFile("test-download-", ".conf");
        tempFile.deleteOnExit();
        Files.writeString(tempFile.toPath(), "port 6379\n");

        TransferTask task = new TransferTask(
                tempFile.getName(),
                TransferTask.Type.DOWNLOAD,
                tempFile.getAbsolutePath(),
                "/remote/" + tempFile.getName(),
                100,
                false
        );
        task.setStatus(TransferTask.Status.COMPLETED);

        TransferTaskRowPanel rowPanel = new TransferTaskRowPanel(task);

        // 验证光标为手型光标
        assertEquals(Cursor.HAND_CURSOR, rowPanel.getCursor().getType(), "下载记录行应为手型光标");
        assertTrue(rowPanel.getToolTipText().contains(tempFile.getAbsolutePath()), "提示文本中应包含本地路径");

        // 测试双击或单击
        boolean hasMouseListener = false;
        for (MouseListener l : rowPanel.getMouseListeners()) {
            hasMouseListener = true;
            // 模拟左键单击
            MouseEvent clickEvent = new MouseEvent(
                    rowPanel,
                    MouseEvent.MOUSE_CLICKED,
                    System.currentTimeMillis(),
                    0,
                    10, 10,
                    1,
                    false,
                    MouseEvent.BUTTON1
            );
            l.mouseClicked(clickEvent);
            break;
        }
        assertTrue(hasMouseListener, "TransferTaskRowPanel 应安装 MouseListener 处理点击");

        // 验证文件夹任务
        File tempDir = Files.createTempDirectory("test-download-dir").toFile();
        tempDir.deleteOnExit();

        TransferTask dirTask = new TransferTask(
                tempDir.getName(),
                TransferTask.Type.DOWNLOAD,
                tempDir.getAbsolutePath(),
                "/remote/" + tempDir.getName(),
                1024,
                true
        );
        dirTask.setStatus(TransferTask.Status.COMPLETED);

        TransferTaskRowPanel dirRowPanel = new TransferTaskRowPanel(dirTask);
        assertEquals(Cursor.HAND_CURSOR, dirRowPanel.getCursor().getType(), "下载目录记录行应为手型光标");
        assertTrue(dirRowPanel.getToolTipText().contains(tempDir.getAbsolutePath()));
    }

    @Test
    @DisplayName("验证 FileUtils.openFileOrDirectory 安全处理不存在的文件")
    void testFileUtilsSafeHandling() {
        // 不存在的文件不应崩溃
        File notExist = new File("/path/to/non_existent_bovini_file.txt");
        assertDoesNotThrow(() -> FileUtils.openFileOrDirectory(null, notExist));
        assertDoesNotThrow(() -> FileUtils.revealInFileManager(null, notExist));
        assertDoesNotThrow(() -> FileUtils.openFileOrDirectory(null, null));
    }

    @Test
    @DisplayName("验证文件编辑标签下方不显示命令输入底栏，切换回终端标签时恢复显示")
    void testBottomBarHiddenForFileTabAndVisibleForTerminalTab() throws Exception {
        if (GraphicsEnvironment.isHeadless()) {
            return;
        }

        TerminalAreaController controller = new TerminalAreaController(null);
        TerminalSessionManager sessionManager = controller.getSessionManager();
        JTabbedPane tabbedPane = controller.getTerminalTabbedPane();

        SessionConfig config = new SessionConfig();
        config.setHost("192.168.20.230");
        config.setName("192.168.20.230");

        // 1. 创建第一个终端标签
        JPanel mockTerminalPanel = new JPanel();
        TerminalTab sshTab = new TerminalTab("192.168.20.230", config, mockTerminalPanel, false);
        sessionManager.insertTabToUI("default", sshTab, 0);

        // 验证初始状态终端标签选中，底栏可见
        assertTrue(controller.getTerminalBottomBar().isVisible(), "终端标签处于激活状态时，底部命令输入栏必须可见");

        // 2. 双击打开远程配置文件
        OpenRemoteFileEvent event = new OpenRemoteFileEvent(
                null,
                config,
                "/etc/redis/redis.conf",
                "redis.conf",
                4096
        );
        sessionManager.onOpenRemoteFile(event);
        SwingUtilities.invokeAndWait(() -> {});

        // 验证文件标签处于激活状态时，底栏必须被隐藏
        assertEquals(1, tabbedPane.getSelectedIndex(), "文件编辑标签应被选中");
        assertFalse(controller.getTerminalBottomBar().isVisible(), "文件编辑标签处于激活状态时，底部命令输入栏必须隐藏");

        // 3. 切换回终端标签，底栏应恢复可见
        tabbedPane.setSelectedIndex(0);
        SwingUtilities.invokeAndWait(() -> {});
        assertTrue(controller.getTerminalBottomBar().isVisible(), "切换回终端标签后，底部命令输入栏必须恢复显示");

        // 4. 切回文件编辑标签，底栏应再次隐藏
        tabbedPane.setSelectedIndex(1);
        SwingUtilities.invokeAndWait(() -> {});
        assertFalse(controller.getTerminalBottomBar().isVisible(), "再次切回文件编辑标签后，底部命令输入栏必须保持隐藏");
    }

    @Test
    @DisplayName("验证 SftpFileEditorPanel 脏状态追踪、无修改直接关闭及 Command+S / Ctrl+S 快捷键注册")
    void testSftpFileEditorDirtyTrackingAndShortcuts() throws Exception {
        if (GraphicsEnvironment.isHeadless()) {
            return;
        }

        SessionConfig config = new SessionConfig();
        config.setName("192.168.20.230");

        SftpFileEditorPanel editor = new SftpFileEditorPanel(null, config, "/etc/redis/redis.conf", "redis.conf", 1024);

        // 初始未修改，confirmClose 应直接返回 true 允许关闭，不弹窗
        assertFalse(editor.isDirty(), "初始加载状态下 dirty 应为 false");
        assertTrue(editor.confirmClose(), "未修改时 confirmClose() 应直接返回 true");

        // 监听 dirty 状态变化
        boolean[] dirtyChanged = new boolean[]{false};
        editor.setOnDirtyStateChanged(d -> dirtyChanged[0] = d);

        editor.setDirty(true);
        assertTrue(editor.isDirty(), "setDirty(true) 后 isDirty 应为 true");
        assertTrue(dirtyChanged[0], "修改状态监听器应被触发并接收到 true");

        editor.setDirty(false);
        assertFalse(editor.isDirty(), "setDirty(false) 后 isDirty 应恢复为 false");
        assertFalse(dirtyChanged[0], "修改状态监听器应被触发并接收到 false");

        // 验证快捷键绑定 (Command+S 以及 Ctrl+S)
        JTextArea textArea = editor.getTextArea();
        assertNotNull(textArea, "编辑器 JTextArea 必须不为空");

        KeyStroke metaS = KeyStroke.getKeyStroke(java.awt.event.KeyEvent.VK_S, java.awt.event.InputEvent.META_DOWN_MASK);
        KeyStroke ctrlS = KeyStroke.getKeyStroke(java.awt.event.KeyEvent.VK_S, java.awt.event.InputEvent.CTRL_DOWN_MASK);

        // 验证 textArea 焦点快捷键
        assertEquals("saveAction", textArea.getInputMap(JComponent.WHEN_FOCUSED).get(metaS), "textArea 必须绑定 Command+S 保存动作");
        assertEquals("saveAction", textArea.getInputMap(JComponent.WHEN_FOCUSED).get(ctrlS), "textArea 必须绑定 Ctrl+S 保存动作");

        // 验证 panel 全局窗口快捷键
        assertEquals("saveAction", editor.getInputMap(JComponent.WHEN_ANCESTOR_OF_FOCUSED_COMPONENT).get(metaS), "祖先组件必须绑定 Command+S");
        assertEquals("saveAction", editor.getInputMap(JComponent.WHEN_IN_FOCUSED_WINDOW).get(metaS), "焦点窗口必须绑定 Command+S");
        assertNotNull(editor.getActionMap().get("saveAction"), "必须存在已注册的 saveAction");
    }

    @Test
    @DisplayName("验证远端文件编辑器右上角保留上传/刷新/查找，本地配置文件编辑器仅保留快速查找")
    void testHeaderToolbarButtonsRemoteVsLocal() throws Exception {
        java.lang.reflect.Field saveBtnField = SftpFileEditorPanel.class.getDeclaredField("saveBtn");
        java.lang.reflect.Field reloadBtnField = SftpFileEditorPanel.class.getDeclaredField("reloadBtn");
        java.lang.reflect.Field findBtnField = SftpFileEditorPanel.class.getDeclaredField("findBtn");
        saveBtnField.setAccessible(true);
        reloadBtnField.setAccessible(true);
        findBtnField.setAccessible(true);

        // 1. 远端文件模式：保留上传、刷新、快速查找 3 个按钮
        SessionConfig config = new SessionConfig();
        config.setName("47.116.42.175");
        SftpFileEditorPanel remoteEditor = new SftpFileEditorPanel(null, config, "/usr/local/nginx/install.sh", "install.sh", 512);
        try {
            JButton saveBtn = (JButton) saveBtnField.get(remoteEditor);
            JButton reloadBtn = (JButton) reloadBtnField.get(remoteEditor);
            JButton findBtn = (JButton) findBtnField.get(remoteEditor);
            assertTrue(saveBtn.isVisible() && saveBtn.getParent() != null, "远端模式应显示上传保存按钮");
            assertTrue(reloadBtn.isVisible() && reloadBtn.getParent() != null, "远端模式应显示刷新重载按钮");
            assertTrue(findBtn.isVisible() && findBtn.getParent() != null, "远端模式应显示快速查找按钮");
            assertEquals(3, findBtn.getParent().getComponentCount(), "远端模式右上角工具栏应包含 3 个按钮");
        } finally {
            remoteEditor.dispose();
        }

        // 2. 本地配置文件模式：右上角仅保留快速查找 1 个按钮
        java.nio.file.Path tempCfg = java.nio.file.Files.createTempFile("app_config", ".json");
        java.nio.file.Files.writeString(tempCfg, "{\"enabled\": true}");
        SftpFileEditorPanel localEditor = new SftpFileEditorPanel(tempCfg.toFile(), null);
        try {
            JButton saveBtn = (JButton) saveBtnField.get(localEditor);
            JButton reloadBtn = (JButton) reloadBtnField.get(localEditor);
            JButton findBtn = (JButton) findBtnField.get(localEditor);
            assertFalse(saveBtn.isVisible(), "本地模式应隐藏上传保存按钮");
            assertNull(saveBtn.getParent(), "本地模式不应将上传保存按钮添加到右上角工具栏");
            assertFalse(reloadBtn.isVisible(), "本地模式应隐藏刷新重载按钮");
            assertNull(reloadBtn.getParent(), "本地模式不应将刷新重载按钮添加到右上角工具栏");
            assertTrue(findBtn.isVisible() && findBtn.getParent() != null, "本地模式应保留快速查找按钮");
            assertEquals(1, findBtn.getParent().getComponentCount(), "本地模式右上角工具栏应仅包含快速查找 1 个按钮");
        } finally {
            localEditor.dispose();
            java.nio.file.Files.deleteIfExists(tempCfg);
        }
    }

    @Test
    @DisplayName("回归验证：关闭 SFTP 远程文件编辑标签页不会断开宿主终端的共享 SSH 连接")
    void testClosingRemoteFileTabDoesNotDisconnectSharedSshService() {
        java.util.concurrent.atomic.AtomicInteger disconnectCount = new java.util.concurrent.atomic.AtomicInteger(0);
        com.jgl.bovinishell.ssh.SshService mockSsh = new com.jgl.bovinishell.ssh.SshService() {
            @Override
            public boolean isConnected() {
                return disconnectCount.get() == 0;
            }

            @Override
            public void disconnect() {
                disconnectCount.incrementAndGet();
            }
        };

        SessionConfig config = new SessionConfig();
        config.setName("47.116.42.175");
        SftpFileEditorPanel editorPanel = new SftpFileEditorPanel(mockSsh, config, "/usr/local/nginx/install.sh", "install.sh", 512);
        com.jgl.bovinishell.model.TerminalTab fileTab = new com.jgl.bovinishell.model.TerminalTab(
                "47.116.42.175-install.sh", config, editorPanel, true);
        fileTab.setSshService(mockSsh);

        // 1. 关闭远程文件编辑标签页：不得断开共享 SSH 连接
        fileTab.close();
        assertEquals(0, disconnectCount.get(), "关闭 SFTP 文件编辑标签页时绝不应调用共享 SshService.disconnect()");
        assertTrue(mockSsh.isConnected(), "宿主 SSH 会话应继续保持在线连接");

        // 2. 验证重连后可通过 rebindSshService 切换到新的 SshService 句柄
        com.jgl.bovinishell.ssh.SshService newSsh = new com.jgl.bovinishell.ssh.SshService();
        editorPanel.rebindSshService(newSsh);
        assertSame(newSsh, editorPanel.getSshService(), "原地重连后编辑器应绑定至最新的 SshService 实例");

        // 3. 关闭真正的终端会话标签页：应当正常断开 SSH 连接
        com.jgl.bovinishell.model.TerminalTab terminalTab = new com.jgl.bovinishell.model.TerminalTab(
                1, "47.116.42.175", config, null);
        terminalTab.setSshService(mockSsh);
        terminalTab.close();
        assertEquals(1, disconnectCount.get(), "关闭普通 SSH 终端标签页时应正常调用 disconnect()");
    }

    @Test
    @DisplayName("回归验证：提交 Git 变更或外部回滚后，已打开的本地文件编辑器自动刷新 Git HEAD 基准、清空 Gutter Diff 并同步最新磁盘内容")
    void testOpenLocalFileEditorAutoRefreshesAfterGitCommitAndDiskUpdate(@TempDir Path tempDir) throws Exception {
        GitEnvironmentService gitService = new GitEnvironmentService();
        String gitPath = gitService.detectGitExecutable(null);
        if (gitPath.isBlank()) {
            return;
        }

        Injector testInjector = Guice.createInjector(new AbstractModule() {
            @Override
            protected void configure() {
                bindConstant().annotatedWith(Names.named("app.data.dir")).to(tempDir.toString());
                bind(EventBusManager.class).asEagerSingleton();
                bind(GitEnvironmentService.class).toInstance(gitService);
            }
        });
        AppContext.setInjectorForTesting(testInjector);

        SftpFileEditorPanel editor = null;
        try {
            File repoDir = tempDir.resolve("editor-sync-repo").toFile();
            gitService.ensureRepository(gitPath, repoDir, null, "main");

            Path targetFile = repoDir.toPath().resolve("command_management.json");
            String v1 = "[\n  {\n    \"commandText\": \"clear\"\n  }\n]";
            Files.writeString(targetFile, v1, StandardCharsets.UTF_8);
            gitService.commitSelectedFiles(gitPath, repoDir, List.of("command_management.json"),
                    "init", "Tester", "tester@example.com", false);

            // 修改工作区文件并打开编辑器：此时应出现 Gutter Diff 蓝色修改条
            String v2 = "[\n  {\n    \"commandText\": \"#清除\\nclear\"\n  }\n]";
            Files.writeString(targetFile, v2, StandardCharsets.UTF_8);

            SftpFileEditorPanel[] holder = new SftpFileEditorPanel[1];
            SwingUtilities.invokeAndWait(() -> holder[0] = new SftpFileEditorPanel(targetFile.toFile(), null));
            editor = holder[0];

            SftpFileEditorPanel finalEditor = editor;
            waitUntil(() -> !getGutterChunks(finalEditor).isEmpty(), 3000);
            assertEquals(v1, editor.getBaseContent(), "提交前基准内容应为旧 HEAD (v1)");
            assertFalse(getGutterChunks(editor).isEmpty(), "提交前应显示修改差异条");

            // 执行 Commit 并广播 CloudSyncStateEvent（与左侧 Commit 面板行为一致）
            gitService.commitSelectedFiles(gitPath, repoDir, List.of("command_management.json"),
                    "update cmd", "Tester", "tester@example.com", false);
            EventBusManager.post(new CloudSyncStateEvent(SyncStatus.UP_TO_DATE, 2L, "提交成功：update..."));

            // 断言：已打开的文件编辑器自动刷新 baseContent 为新 HEAD (v2) 且清空 Gutter Diff 差异条
            waitUntil(() -> v2.equals(finalEditor.getBaseContent()) && getGutterChunks(finalEditor).isEmpty(), 3000);
            assertEquals(v2, editor.getBaseContent(), "提交后基准内容必须同步刷新为最新 HEAD (v2)");
            assertTrue(getGutterChunks(editor).isEmpty(), "提交后 Gutter Diff 蓝色差异条必须自动清空");

            // 外部磁盘回滚/更新（例如 Rollback / Pull）并广播事件：未脏编辑器应自动热刷新最新内容
            String v3 = "[\n  {\n    \"commandText\": \"reset\"\n  }\n]";
            Files.writeString(targetFile, v3, StandardCharsets.UTF_8);
            EventBusManager.post(new CloudSyncStateEvent(SyncStatus.IDLE, 2L, "Rollback"));

            waitUntil(() -> v3.equals(getEditorText(finalEditor)), 3000);
            assertEquals(v3, getEditorText(editor), "外部磁盘更新后，无未保存修改的已打开编辑器应自动同步最新内容");
        } finally {
            if (editor != null) {
                SftpFileEditorPanel toDispose = editor;
                SwingUtilities.invokeAndWait(toDispose::dispose);
            }
            AppContext.shutdown();
        }
    }

    private static List<GutterChangeChunk> getGutterChunks(SftpFileEditorPanel editor) {
        if (editor == null || editor.getGutter() == null) {
            return List.of();
        }
        return editor.getGutter().getChangeChunks();
    }

    private static String getEditorText(SftpFileEditorPanel editor) {
        String[] result = new String[]{""};
        try {
            SwingUtilities.invokeAndWait(() -> {
                for (Component c : findAllComponents(editor)) {
                    if (c instanceof JTextArea ta) {
                        result[0] = ta.getText();
                        break;
                    }
                }
            });
        } catch (Exception ignored) {
        }
        return result[0];
    }

    private static List<Component> findAllComponents(Container root) {
        List<Component> all = new ArrayList<>();
        for (Component c : root.getComponents()) {
            all.add(c);
            if (c instanceof Container sub) {
                all.addAll(findAllComponents(sub));
            }
        }
        return all;
    }

    private static void waitUntil(BooleanSupplier condition, long timeoutMs) throws InterruptedException {
        long deadline = System.currentTimeMillis() + timeoutMs;
        while (System.currentTimeMillis() < deadline) {
            if (condition.getAsBoolean()) {
                return;
            }
            Thread.sleep(30);
        }
    }
}
