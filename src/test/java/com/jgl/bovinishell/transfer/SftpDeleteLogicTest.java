package com.jgl.bovinishell.transfer;

import com.jgl.bovinishell.ssh.SftpBrowserWidget;
import com.jgl.bovinishell.ssh.SftpServiceImpl;
import com.jgl.bovinishell.ssh.SshService;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.lang.reflect.Method;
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
}
