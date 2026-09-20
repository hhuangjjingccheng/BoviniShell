package com.jgl.bovinishell.transfer;

import com.jgl.bovinishell.ssh.BatchDeleteListener;
import com.jgl.bovinishell.ssh.BatchDeleteResult;
import com.jgl.bovinishell.ssh.SftpBrowserWidget;
import com.jgl.bovinishell.ssh.SftpServiceImpl;
import com.jgl.bovinishell.ssh.SshService;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.lang.reflect.Method;
import java.util.Arrays;
import java.util.List;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ExecutionException;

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
}
