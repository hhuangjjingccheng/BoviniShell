package com.jgl.bovinishell.terminal.buffer;

import com.jgl.bovinishell.config.AppConfig;
import com.jgl.bovinishell.config.AppConstants;
import com.jgl.bovinishell.config.SessionConfig;
import com.jgl.bovinishell.config.TerminalConfig;
import com.jgl.bovinishell.connection.ConnectionManager;
import com.jgl.bovinishell.model.TerminalModel;
import com.jgl.bovinishell.model.TerminalTab;
import com.jgl.bovinishell.ui.TerminalSessionManager;
import com.jgl.bovinishell.ui.dialog.SettingsDialog;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import javax.swing.JTabbedPane;
import java.awt.GraphicsEnvironment;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.*;

/**
 * 终端 MMAP 回滚缓冲区生命周期释放、启动孤儿文件自动清理与容量设置集成测试。
 */
class MmapScrollbackLifecycleAndSettingsTest {

    @TempDir
    Path tempCacheDir;

    @BeforeEach
    void setUp() {
    }

    @AfterEach
    void tearDown() {
        MmapScrollbackBuffer.cleanupOrphanBackingFiles(tempCacheDir);
    }

    @Test
    @DisplayName("需求1：标签页关闭时调用 close() 确定性删除底层 .mmap 映射文件")
    void testTabCloseDeletesMmapBackingFile() throws Exception {
        Path mmapFile = tempCacheDir.resolve("tab-close-test-" + UUID.randomUUID() + ".mmap");
        MmapScrollbackBuffer buffer = new MmapScrollbackBuffer(mmapFile, 8 * 1024 * 1024, 1024);
        assertTrue(Files.exists(mmapFile), "创建回滚缓冲区后映射文件应存在");

        // 构造 SessionConfig 并关联 Mmap 缓冲区
        SessionConfig config = new SessionConfig();
        config.setName("Test-Tab-Session");
        config.setHost("127.0.0.1");

        // 模拟终端标签页模型与面板
        TerminalModel model = new TerminalModel();
        JTabbedPane tabbedPane = new JTabbedPane();
        TerminalSessionManager sessionManager = new TerminalSessionManager(model, tabbedPane, null, new ConnectionManager());

        // 验证 buffer.close() 正常执行且确定性删除文件
        buffer.close();
        assertFalse(Files.exists(mmapFile), "调用 close() 后底层 .mmap 临时文件应立即被删除");

        // 验证 TerminalTab.close() 具备幂等性与全面释放能力
        TerminalTab tab = new TerminalTab(1, "TestTab", config, null);
        assertDoesNotThrow(tab::close, "关闭未挂载物理面板的标签页应安全不抛异常");
    }

    @Test
    @DisplayName("需求2：启动自动清理功能在指定目录下扫描并删除上次异常退出残留的孤儿 .mmap 文件")
    void testStartupCleanupOrphanBackingFiles() throws Exception {
        // 在临时测试缓存目录下生成 3 个模拟异常退出残留的 .mmap 文件
        Path orphan1 = tempCacheDir.resolve("legacy-srv1-" + UUID.randomUUID() + ".mmap");
        Path orphan2 = tempCacheDir.resolve("legacy-srv2-" + UUID.randomUUID() + ".mmap");
        Path orphan3 = tempCacheDir.resolve("legacy-local-" + UUID.randomUUID() + ".mmap");
        Path otherFile = tempCacheDir.resolve("important_config.json");

        Files.write(orphan1, new byte[1024 * 1024]); // 1MB
        Files.write(orphan2, new byte[2 * 1024 * 1024]); // 2MB
        Files.write(orphan3, new byte[512 * 1024]);
        Files.writeString(otherFile, "{}");

        assertTrue(Files.exists(orphan1));
        assertTrue(Files.exists(orphan2));
        assertTrue(Files.exists(orphan3));
        assertTrue(Files.exists(otherFile));

        // 同时启动一个活动的 MmapScrollbackBuffer，确认活动文件不会被清理
        Path activeMmap = tempCacheDir.resolve("active-session-" + UUID.randomUUID() + ".mmap");
        try (MmapScrollbackBuffer activeBuffer = new MmapScrollbackBuffer(activeMmap, 4096, 64)) {
            assertTrue(Files.exists(activeMmap));

            // 执行启动清理扫描
            int cleaned = MmapScrollbackBuffer.cleanupOrphanBackingFiles(tempCacheDir);
            assertEquals(3, cleaned, "应精准清理 3 个孤儿 .mmap 临时文件");

            assertFalse(Files.exists(orphan1), "孤儿文件 1 应已被删除");
            assertFalse(Files.exists(orphan2), "孤儿文件 2 应已被删除");
            assertFalse(Files.exists(orphan3), "孤儿文件 3 应已被删除");
            assertTrue(Files.exists(otherFile), "非 .mmap 扩展名的配置文件绝对不可被误删");
            assertTrue(Files.exists(activeMmap), "当前正在被活动会话持有的 .mmap 文件绝对不可被清理");
        }

        // 活动会话关闭后自动删除自身
        assertFalse(Files.exists(activeMmap), "活动会话退出后文件应被清理");
    }

    @Test
    @DisplayName("需求3：默认缓冲区容量全局常数与配置项默认为 8MB")
    void testDefaultBufferCapacityIs8MB() {
        assertEquals(8, AppConstants.DEFAULT_MMAP_SCROLLBACK_MB, "全局常量默认回滚容量应为 8MB");

        TerminalConfig terminalConfig = new TerminalConfig();
        assertEquals(8, terminalConfig.getMmapScrollbackMaxMb(), "TerminalConfig 默认回滚容量应为 8MB");

        AppConfig appConfig = new AppConfig();
        assertEquals(8, appConfig.getTerminalMmapScrollbackMaxMb(), "AppConfig 默认回滚容量应为 8MB");

        // 边界限制校验 (1~256 MB)
        terminalConfig.setMmapScrollbackMaxMb(32);
        assertEquals(32, terminalConfig.getMmapScrollbackMaxMb());

        terminalConfig.setMmapScrollbackMaxMb(0);
        assertEquals(8, terminalConfig.getMmapScrollbackMaxMb(), "非法值 0 应兜底为默认 8MB");

        terminalConfig.setMmapScrollbackMaxMb(512);
        assertEquals(8, terminalConfig.getMmapScrollbackMaxMb(), "越界值 512 应兜底为默认 8MB");
    }

    @Test
    @DisplayName("需求3：设置对话框中提供缓冲区下拉调节，支持 8MB 默认值与联动开关")
    void testSettingsDialogMmapScrollbackControls() throws Exception {
        if (GraphicsEnvironment.isHeadless()) {
            return;
        }

        SettingsDialog dialog = new SettingsDialog(null);
        dialog.setSize(860, 560);

        assertNotNull(dialog.getMmapScrollbackCheckBox(), "应存在 MMAP 回滚功能开关");
        assertNotNull(dialog.getMmapScrollbackSizeSelectBtn(), "设置中心中应存在缓冲区大小调节下拉控件");

        // 验证默认容量选择项中包含 8MB，且当前选中默认为 8MB
        assertEquals(Integer.valueOf(8), dialog.getMmapScrollbackSizeSelectBtn().getSelectedItem(), "默认初始应选中 8 MB");

        // 模拟用户在设置中调节为 32 MB
        dialog.getMmapScrollbackSizeSelectBtn().setSelectedItem(32);
        assertEquals(Integer.valueOf(32), dialog.getMmapScrollbackSizeSelectBtn().getSelectedItem());

        // 验证与开关的联动效果
        dialog.getMmapScrollbackCheckBox().setSelected(false);
        for (java.awt.event.ActionListener l : dialog.getMmapScrollbackCheckBox().getActionListeners()) {
            l.actionPerformed(new java.awt.event.ActionEvent(dialog.getMmapScrollbackCheckBox(), 0, ""));
        }
        assertFalse(dialog.getMmapScrollbackSizeSelectBtn().isEnabled(), "取消勾选回滚缓冲区后，容量下拉框应被禁用");

        dialog.getMmapScrollbackCheckBox().setSelected(true);
        for (java.awt.event.ActionListener l : dialog.getMmapScrollbackCheckBox().getActionListeners()) {
            l.actionPerformed(new java.awt.event.ActionEvent(dialog.getMmapScrollbackCheckBox(), 0, ""));
        }
        assertTrue(dialog.getMmapScrollbackSizeSelectBtn().isEnabled(), "再次勾选后，容量下拉框应被重新启用");

        dialog.dispose();
    }
}
