package com.jgl.bovinishell.transfer;

import com.jgl.bovinishell.config.SessionConfig;
import com.jgl.bovinishell.core.EventBusManager;
import com.jgl.bovinishell.core.event.NewNotificationEvent;
import com.jgl.bovinishell.model.NotificationItem;
import com.jgl.bovinishell.ssh.BatchDeleteListener;
import com.jgl.bovinishell.ssh.BatchDeleteResult;
import com.jgl.bovinishell.ssh.BoviniServerKeyVerifier;
import com.jgl.bovinishell.ssh.SftpBrowserWidget;
import com.jgl.bovinishell.ssh.SftpNotificationUtils;
import com.jgl.bovinishell.ssh.SftpServiceImpl;
import com.jgl.bovinishell.ssh.SshClientManager;
import com.jgl.bovinishell.ssh.SshService;
import com.jgl.bovinishell.ui.LocalFileBrowserWidget;
import org.apache.sshd.client.keyverifier.AcceptAllServerKeyVerifier;
import org.apache.sshd.client.keyverifier.ServerKeyVerifier;
import org.apache.sshd.common.file.virtualfs.VirtualFileSystemFactory;
import org.apache.sshd.server.SshServer;
import org.apache.sshd.server.keyprovider.SimpleGeneratorHostKeyProvider;
import org.apache.sshd.sftp.server.SftpSubsystemFactory;
import org.junit.jupiter.api.Assumptions;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.File;
import java.io.IOException;
import java.lang.reflect.Method;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.atomic.AtomicInteger;

import static org.junit.jupiter.api.Assertions.*;

public class SftpDeleteLogicTest {

    @Test
    @DisplayName("测试 SFTP 删除在无有效 SSH 会话时安全抛出异常，而非未捕获静默失败")
    void testDeleteFailsGracefullyWithoutSession() {
        SshService dummySshService = new SshService();
        SftpServiceImpl sftpService = new SftpServiceImpl(dummySshService);

        CompletableFuture<Void> future = sftpService.delete("/usr/local/cesi.yml");
        ExecutionException ex = assertThrows(ExecutionException.class, future::get);
        assertTrue(ex.getCause() instanceof RuntimeException);
        assertTrue(ex.getCause().getMessage().contains("SSH session is not active")
                || (ex.getCause().getCause() != null && ex.getCause().getCause().getMessage().contains("SSH session is not active")));
    }

    @Test
    @DisplayName("验证路径规范化拼接逻辑，防止根目录出现双斜杠 //cesi.yml")
    void testResolveRemotePath() throws Exception {
        Method method = SftpBrowserWidget.class.getDeclaredMethod("resolveRemotePath", String.class, String.class);
        method.setAccessible(true);

        SftpBrowserWidget widget = new SftpBrowserWidget(new SshService());

        assertEquals("cesi.yml", method.invoke(widget, ".", "cesi.yml"));
        assertEquals("cesi.yml", method.invoke(widget, "", "cesi.yml"));
        assertEquals("/cesi.yml", method.invoke(widget, "/", "cesi.yml"));
        assertEquals("/usr/local/cesi.yml", method.invoke(widget, "/usr/local", "cesi.yml"));
        assertEquals("/usr/local/cesi.yml", method.invoke(widget, "/usr/local/", "cesi.yml"));
    }

    @Test
    @DisplayName("验证系统关键保护路径阻断逻辑，防止误删除根目录或核心系统目录")
    void testProtectedSystemPaths() {
        // 系统关键目录应被阻断
        assertTrue(SftpServiceImpl.isProtectedSystemPath("/"));
        assertTrue(SftpServiceImpl.isProtectedSystemPath("/bin"));
        assertTrue(SftpServiceImpl.isProtectedSystemPath("/boot"));
        assertTrue(SftpServiceImpl.isProtectedSystemPath("/dev"));
        assertTrue(SftpServiceImpl.isProtectedSystemPath("/etc"));
        assertTrue(SftpServiceImpl.isProtectedSystemPath("/etc/"));
        assertTrue(SftpServiceImpl.isProtectedSystemPath("/usr"));
        assertTrue(SftpServiceImpl.isProtectedSystemPath("/usr/"));
        assertTrue(SftpServiceImpl.isProtectedSystemPath("/var"));
        assertTrue(SftpServiceImpl.isProtectedSystemPath("."));
        assertTrue(SftpServiceImpl.isProtectedSystemPath(".."));
        assertTrue(SftpServiceImpl.isProtectedSystemPath(""));
        assertTrue(SftpServiceImpl.isProtectedSystemPath(null));

        // 常规业务与用户文件不应被阻断
        assertFalse(SftpServiceImpl.isProtectedSystemPath("/usr/local/myproject"));
        assertFalse(SftpServiceImpl.isProtectedSystemPath("/home/deploy/app.jar"));
        assertFalse(SftpServiceImpl.isProtectedSystemPath("/var/log/app.log"));
        assertFalse(SftpServiceImpl.isProtectedSystemPath("/tmp/demo.txt"));

        // 调用单文件删除保护路径时，抛出 IllegalArgumentException
        SshService dummySshService = new SshService();
        SftpServiceImpl sftpService = new SftpServiceImpl(dummySshService);
        CompletableFuture<Void> rootDelete = sftpService.delete("/");
        ExecutionException ex = assertThrows(ExecutionException.class, rootDelete::get);
        assertTrue(ex.getCause() instanceof IllegalArgumentException);
        assertTrue(ex.getCause().getMessage().contains("Cannot delete protected system path"));
    }

    @Test
    @DisplayName("验证 BatchDeleteResult 状态契约与统计逻辑")
    void testBatchDeleteResultContracts() {
        BatchDeleteResult result = new BatchDeleteResult();
        assertEquals(0, result.getTotalCount());
        assertEquals(0, result.getSuccessCount());
        assertEquals(0, result.getFailureCount());
        assertEquals(0, result.getProtectedCount());
        assertFalse(result.isAllSuccess());

        // 模拟全量成功
        result.addSuccess("/home/deploy/a.txt");
        result.addSuccess("/home/deploy/b.txt");
        assertEquals(2, result.getTotalCount());
        assertEquals(2, result.getSuccessCount());
        assertTrue(result.isAllSuccess());
        assertFalse(result.isPartialSuccess());
        assertFalse(result.isAllFailed());

        // 模拟部分失败与保护路径
        result.addFailure("/home/deploy/c.txt", "Permission denied");
        result.addProtected("/etc");
        assertEquals(4, result.getTotalCount());
        assertEquals(2, result.getSuccessCount());
        assertEquals(1, result.getFailureCount());
        assertEquals(1, result.getProtectedCount());
        assertFalse(result.isAllSuccess());
        assertTrue(result.isPartialSuccess());
        assertFalse(result.isAllFailed());

        // 验证全量失败
        BatchDeleteResult failedResult = new BatchDeleteResult();
        failedResult.addFailure("/root/secret.key", "Access denied");
        assertEquals(1, failedResult.getTotalCount());
        assertTrue(failedResult.isAllFailed());
        assertFalse(failedResult.isAllSuccess());
        assertFalse(failedResult.isPartialSuccess());
    }

    @Test
    @DisplayName("测试 deleteBatch 批量删除在通道不可用时的优雅容错与批次汇聚")
    void testDeleteBatchFailsGracefullyWithoutSession() throws Exception {
        SshService dummySshService = new SshService();
        SftpServiceImpl sftpService = new SftpServiceImpl(dummySshService);

        List<String> paths = Arrays.asList(
                "/home/deploy/test1.txt",
                "/home/deploy/test2.txt"
        );

        CompletableFuture<BatchDeleteResult> future = sftpService.deleteBatch(paths);
        BatchDeleteResult result = future.get();

        assertNotNull(result);
        assertEquals(2, result.getTotalCount());
        assertEquals(0, result.getSuccessCount());
        assertEquals(2, result.getFailureCount());
        assertTrue(result.isAllFailed());
        assertTrue(result.getFailedPaths().containsKey("/home/deploy/test1.txt"));
        assertTrue(result.getFailedPaths().containsKey("/home/deploy/test2.txt"));
    }

    @Test
    @DisplayName("测试 deleteBatch 监听器与系统保护路径阻断")
    void testDeleteBatchListenerAndProtectedPaths() throws Exception {
        SshService dummySshService = new SshService();
        SftpServiceImpl sftpService = new SftpServiceImpl(dummySshService);

        List<String> paths = Arrays.asList(
                "/etc",
                "/bin",
                "/home/deploy/app.jar"
        );

        BatchDeleteResult result = sftpService.deleteBatch(paths, new BatchDeleteListener() {
            @Override
            public void onProgress(int current, int total, String currentItem) {
                assertTrue(current >= 1 && current <= total);
            }
        }).get();

        assertNotNull(result);
        // /etc 和 /bin 应被保护阻断，/home/deploy/app.jar 因无 session 失败
        assertTrue(result.getProtectedPaths().contains("/etc"));
        assertTrue(result.getProtectedPaths().contains("/bin"));
        assertEquals(2, result.getProtectedCount());
        assertEquals(1, result.getFailureCount());
    }

    @Test
    @DisplayName("验证路径规范化、逃逸保护拦截与祖先-后代路径裁剪逻辑")
    void testNormalizeRemotePathAndPruneRedundantPaths() {
        assertEquals("/", SftpServiceImpl.normalizeRemotePath("/"));
        assertEquals("/", SftpServiceImpl.normalizeRemotePath("///"));
        assertEquals("/etc", SftpServiceImpl.normalizeRemotePath("//etc//"));
        assertEquals("/etc", SftpServiceImpl.normalizeRemotePath("/tmp/../etc"));
        assertEquals("/usr/local/my dir", SftpServiceImpl.normalizeRemotePath("/usr/local/my dir/"));

        // 路径逃逸与扩展保护目录应被阻断
        assertTrue(SftpServiceImpl.isProtectedSystemPath("/tmp/../etc"));
        assertTrue(SftpServiceImpl.isProtectedSystemPath("//etc/./"));
        assertTrue(SftpServiceImpl.isProtectedSystemPath("/sbin"));
        assertTrue(SftpServiceImpl.isProtectedSystemPath("/lib32"));
        assertTrue(SftpServiceImpl.isProtectedSystemPath("/libx32"));

        // 祖先目录覆盖后代项时应裁剪冗余子项，但不得误裁剪同前缀兄弟目录（如 /tmp/dir 与 /tmp/dir2）
        List<String> planned = SftpServiceImpl.pruneRedundantDeletePaths(Arrays.asList(
                "/tmp/dir",
                "/tmp/dir/sub/file.txt",
                "/tmp/dir/",
                "/tmp/dir2",
                "/tmp/dir2/keep_me_until_dir2.txt",
                "/tmp/standalone.log"
        ));
        assertEquals(Arrays.asList("/tmp/dir", "/tmp/dir2", "/tmp/standalone.log"), planned);
    }

    @Test
    @DisplayName("端到端验证混合多选目录、深层目录、只读项、符号链接及保护路径的真实 SFTP 批量删除")
    void testEndToEndMixedDirAndFileBatchDelete(@TempDir Path tempDir) throws Exception {
        Path sftpRoot = Files.createDirectories(tempDir.resolve("sftp_root"));
        Path workspace = Files.createDirectories(sftpRoot.resolve("workspace"));

        // 1. 构建复杂非空目录（含子目录、隐藏文件、空格文件名）
        Path dirA = Files.createDirectories(workspace.resolve("dirA"));
        Path sub2 = Files.createDirectories(dirA.resolve("sub1").resolve("sub2"));
        Files.writeString(sub2.resolve("leaf.txt"), "leaf", StandardCharsets.UTF_8);
        Files.writeString(dirA.resolve(".hidden_file"), "hidden", StandardCharsets.UTF_8);
        Files.writeString(dirA.resolve("file with spaces.txt"), "spaces", StandardCharsets.UTF_8);

        // 2. 构建 25 层深嵌套目录（验证迭代后序删除无句柄耗尽与栈溢出）
        Path deepRoot = Files.createDirectories(workspace.resolve("deep"));
        Path cursor = deepRoot;
        for (int i = 1; i <= 25; i++) {
            cursor = Files.createDirectories(cursor.resolve("level_" + i));
        }
        Files.writeString(cursor.resolve("bottom.txt"), "deep", StandardCharsets.UTF_8);

        // 3. 构建只读目录与只读文件（模拟 .git/objects 或 pkg/mod）
        Path readonlyDir = Files.createDirectories(workspace.resolve("readonly_dir"));
        Path readonlyFile = Files.writeString(readonlyDir.resolve("locked.txt"), "locked", StandardCharsets.UTF_8);
        readonlyFile.toFile().setWritable(false, false);
        readonlyDir.toFile().setWritable(false, false);

        // 4. 构建外部保留目录及指向该目录的符号链接 + 失效符号链接
        //    Windows 默认不具备符号链接创建特权（需管理员权限或开发者模式），不支持时按能力降级为纯目录/文件批量删除
        boolean symlinksSupported = canCreateSymbolicLinks(tempDir);
        Path externalKeep = Files.createDirectories(sftpRoot.resolve("external_keep"));
        Path externalImportant = Files.writeString(externalKeep.resolve("important.txt"), "do-not-delete", StandardCharsets.UTF_8);
        Path linkToExternal = null;
        Path brokenLink = null;
        if (symlinksSupported) {
            linkToExternal = Files.createSymbolicLink(workspace.resolve("link_to_external"), externalKeep);
            Files.createSymbolicLink(dirA.resolve("inner_link_to_external"), externalKeep);
            brokenLink = Files.createSymbolicLink(workspace.resolve("broken_link"), sftpRoot.resolve("nonexistent_target_xyz"));
        }

        // 5. 构建普通文件
        Path file1 = Files.writeString(workspace.resolve("f1.txt"), "one", StandardCharsets.UTF_8);
        Path file2 = Files.writeString(workspace.resolve("f2.log"), "two", StandardCharsets.UTF_8);

        // 隔离全局 SshClient 的 known_hosts 文件至 @TempDir，避免污染本机 ~/.ssh/known_hosts 及临时端口复用触发模态弹窗挂起超时
        ServerKeyVerifier previousVerifier = SshClientManager.getClient().getServerKeyVerifier();
        SshClientManager.getClient().setServerKeyVerifier(
                new BoviniServerKeyVerifier(AcceptAllServerKeyVerifier.INSTANCE, false, tempDir.resolve("sftp-test-known-hosts"))
        );

        SshServer server = SshServer.setUpDefaultServer();
        server.setHost("127.0.0.1");
        server.setPort(0);
        server.setKeyPairProvider(new SimpleGeneratorHostKeyProvider(tempDir.resolve("sftp-test-hostkey.ser")));
        server.setPasswordAuthenticator((u, p, s) -> "sftpuser".equals(u) && "sftppass".equals(p));
        server.setSubsystemFactories(Collections.singletonList(new SftpSubsystemFactory()));
        server.setFileSystemFactory(new VirtualFileSystemFactory(sftpRoot));

        SshService sshService = new SshService();
        try {
            server.start();
            SessionConfig cfg = new SessionConfig();
            cfg.setHost("127.0.0.1");
            cfg.setPort(server.getPort());
            cfg.setUsername("sftpuser");
            cfg.setPassword("sftppass");
            sshService.connect(cfg);

            SftpServiceImpl sftpService = new SftpServiceImpl(sshService);
            AtomicInteger progressCalls = new AtomicInteger(0);

            List<String> batchTargets = new ArrayList<>(Arrays.asList(
                    "/workspace/dirA",
                    "/workspace/dirA/sub1/sub2/leaf.txt", // 重叠子路径，应自动裁剪
                    "/workspace/deep",
                    "/workspace/readonly_dir",
                    "/workspace/f1.txt",
                    "/workspace/f2.log",
                    "/etc" // 系统保护路径，应拦截而不影响其他项删除
            ));
            if (symlinksSupported) {
                batchTargets.add("/workspace/link_to_external");
                batchTargets.add("/workspace/broken_link");
            }

            BatchDeleteResult result = sftpService.deleteBatch(batchTargets, new BatchDeleteListener() {
                @Override
                public void onProgress(int current, int total, String currentItem) {
                    progressCalls.incrementAndGet();
                    assertTrue(current >= 1 && current <= total);
                }
            }).get();

            assertNotNull(result);
            assertEquals(0, result.getFailureCount(), "不应出现任何失败项，实际失败: " + result.getFailedPaths());
            assertEquals(1, result.getProtectedCount(), "/etc 应被识别为受保护路径");
            int expectedSuccessCount = symlinksSupported ? 7 : 5;
            assertEquals(expectedSuccessCount, result.getSuccessCount(), "去重裁剪后 " + expectedSuccessCount + " 个有效目标应全部删除成功");
            assertTrue(progressCalls.get() >= expectedSuccessCount + 1);

            // 验证所有目标均已彻底删除
            assertFalse(Files.exists(dirA));
            assertFalse(Files.exists(deepRoot));
            assertFalse(Files.exists(readonlyDir));
            assertFalse(Files.exists(file1));
            assertFalse(Files.exists(file2));
            if (symlinksSupported) {
                assertFalse(Files.exists(linkToExternal, java.nio.file.LinkOption.NOFOLLOW_LINKS));
                assertFalse(Files.exists(brokenLink, java.nio.file.LinkOption.NOFOLLOW_LINKS));

                // 关键安全验证：符号链接指向的外部目录与文件必须 100% 完好无损
                assertTrue(Files.exists(externalKeep), "删除指向外部目录的符号链接绝不能删除外部目标目录");
                assertTrue(Files.exists(externalImportant), "外部目标目录内的文件必须完好保留");
            }
        } finally {
            // 恢复只读目录权限以便 JUnit @TempDir 清理
            if (Files.exists(readonlyDir)) {
                readonlyDir.toFile().setWritable(true, false);
            }
            if (Files.exists(readonlyFile)) {
                readonlyFile.toFile().setWritable(true, false);
            }
            sshService.disconnect();
            server.stop(true);
            if (previousVerifier != null) {
                SshClientManager.getClient().setServerKeyVerifier(previousVerifier);
            }
        }
    }

    @Test
    @DisplayName("验证本地批量删除支持混合目录与文件、只读项清理且绝不追踪符号链接删除目标目录")
    void testLocalBatchDeleteSafety(@TempDir Path tempDir) throws Exception {
        Assumptions.assumeTrue(canCreateSymbolicLinks(tempDir),
                "当前系统不具备符号链接创建能力（Windows 需管理员权限或开发者模式），跳过符号链接删除安全用例");

        Path externalDir = Files.createDirectories(tempDir.resolve("external_dir"));
        Path externalFile = Files.writeString(externalDir.resolve("keep.txt"), "keep", StandardCharsets.UTF_8);

        Path workDir = Files.createDirectories(tempDir.resolve("work"));
        Path folder = Files.createDirectories(workDir.resolve("folder"));
        Path nestedFile = Files.writeString(folder.resolve("nested.txt"), "nested", StandardCharsets.UTF_8);
        nestedFile.toFile().setWritable(false, false);
        Path regularFile = Files.writeString(workDir.resolve("plain.txt"), "plain", StandardCharsets.UTF_8);
        Path symlink = Files.createSymbolicLink(workDir.resolve("sym_to_external"), externalDir);

        BatchDeleteResult result = LocalFileBrowserWidget.deleteLocalBatch(Arrays.asList(
                folder.toFile(),
                nestedFile.toFile(), // 重叠子项应自动裁剪
                regularFile.toFile(),
                symlink.toFile()
        ));

        assertTrue(result.isAllSuccess(), "本地批量删除应全部成功: " + result.getFailedPaths());
        assertEquals(3, result.getSuccessCount());
        assertFalse(Files.exists(folder));
        assertFalse(Files.exists(regularFile));
        assertFalse(Files.exists(symlink, java.nio.file.LinkOption.NOFOLLOW_LINKS));
        assertTrue(Files.exists(externalFile), "本地删除符号链接绝不能删除其指向的外部目录内容");
    }

    @Test
    @DisplayName("验证全量为受保护系统路径时通知明确提示受保护原因而非未知错误")
    void testNotifyDeleteBatchProtectedOnlyShowsClearReason() {
        List<NotificationItem> received = new CopyOnWriteArrayList<>();
        Object owner = new Object();
        EventBusManager.subscribeWeak(owner, NewNotificationEvent.class,
                e -> received.add(e.getItem()), EventBusManager.ThreadMode.BACKGROUND);

        BatchDeleteResult protectedOnly = new BatchDeleteResult();
        protectedOnly.addProtected("/etc");
        protectedOnly.addProtected("/bin");

        SftpNotificationUtils.notifyDeleteBatch(protectedOnly);

        assertEquals(1, received.size());
        NotificationItem item = received.get(0);
        assertEquals("SFTP 删除失败", item.getTitle());
        assertTrue(item.getSubtitle().contains("/etc"), "通知应列出被拦截的保护路径");
        assertTrue(item.getSubtitle().contains("系统保护路径禁止删除"), "通知应给出清晰的受保护原因");
        assertNotNull(owner);
    }

    /**
     * 探测当前系统与临时目录是否具备创建符号链接的能力（Windows 默认需管理员权限或开启开发者模式）。
     */
    private static boolean canCreateSymbolicLinks(Path dir) {
        Path probeLink = dir.resolve("symlink-capability-probe");
        try {
            Files.createSymbolicLink(probeLink, dir);
            return true;
        } catch (UnsupportedOperationException | IOException | SecurityException e) {
            return false;
        } finally {
            try {
                Files.deleteIfExists(probeLink);
            } catch (IOException ignored) {
                // 探针清理失败不影响能力判定结果，交由 @TempDir 统一清理
            }
        }
    }
}
