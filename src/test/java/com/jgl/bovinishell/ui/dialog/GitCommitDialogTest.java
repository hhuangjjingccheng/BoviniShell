package com.jgl.bovinishell.ui.dialog;

import com.jgl.bovinishell.config.CloudSyncConfig;
import com.jgl.bovinishell.sync.model.SyncPlainSnapshot;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.awt.GraphicsEnvironment;

import static org.junit.jupiter.api.Assertions.*;

/**
 * IDEA 风格 Git 提交对话框 (GitCommitDialog) 构造与模型映射单元测试。
 */
public class GitCommitDialogTest {

    @Test
    @DisplayName("测试 GitCommitDialog 界面组件初始化与默认值加载")
    void testGitCommitDialogInit() {
        if (GraphicsEnvironment.isHeadless()) {
            return;
        }

        CloudSyncConfig cfg = new CloudSyncConfig();
        cfg.setGitAuthorName("John Doe");
        cfg.setGitAuthorEmail("john@example.com");
        cfg.setDeviceName("MacBook-Test");
        cfg.setRepoBranch("main");

        SyncPlainSnapshot snapshot = new SyncPlainSnapshot();
        snapshot.setDeviceName("MacBook-Test");

        GitCommitDialog dialog = new GitCommitDialog(null, cfg, snapshot, 5L, true);
        assertNotNull(dialog);
        assertEquals(GitCommitDialog.Action.CANCEL, dialog.getDecision().action());
    }

    @Test
    @DisplayName("测试 Commit Message 模板解析变量替换 ({rev}, {deviceName}, {date})")
    void testCommitMessageTemplateInterpolation() {
        CloudSyncConfig cfg = new CloudSyncConfig();
        cfg.setDeviceName("Node-Alpha");
        cfg.setGitCommitMessageTemplate("chore(sync): [#{rev}] sync from {deviceName}");

        String resolved = cfg.resolveCommitMessage(42L);
        assertEquals("chore(sync): [#42] sync from Node-Alpha", resolved);

        // 测试一次性指定临时提交信息
        cfg.setPendingCommitMessage("fix(vault): manual resolve conflict");
        assertEquals("fix(vault): manual resolve conflict", cfg.resolveCommitMessage(43L));
        // 验证消费后已清空，再次调用恢复使用模板
        assertEquals("chore(sync): [#44] sync from Node-Alpha", cfg.resolveCommitMessage(44L));
    }
}
