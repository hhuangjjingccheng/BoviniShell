package com.jgl.bovinishell.transfer;

import com.jgl.bovinishell.ssh.SftpBrowserWidget;
import com.jgl.bovinishell.ssh.SftpFileItem;
import com.jgl.bovinishell.ssh.SftpService;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.File;
import java.lang.reflect.Proxy;
import java.nio.file.Path;
import java.util.List;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.atomic.AtomicReference;

import static org.junit.jupiter.api.Assertions.*;

public class SftpDownloadPathTest {

    @Test
    @DisplayName("验证默认下载路径严格设定在桌面 BoviniShellDownload 文件夹，且不存在时自动新建")
    void testDefaultDownloadDirectory() {
        File downloadDir = SftpBrowserWidget.getDefaultDownloadDir();

        assertNotNull(downloadDir, "默认下载目录不能为空");
        assertTrue(downloadDir.exists(), "默认下载目录若不存在应自动新建成功");
        assertTrue(downloadDir.isDirectory(), "默认下载路径必须为目录");
        assertEquals("BoviniShellDownload", downloadDir.getName(), "下载文件夹名称必须严格为 BoviniShellDownload");

        File parent = downloadDir.getParentFile();
        assertNotNull(parent, "父级目录不能为空");
        assertTrue("Desktop".equalsIgnoreCase(parent.getName()) || parent.getAbsolutePath().equals(System.getProperty("user.home")),
                "默认下载目录应位于用户 Desktop 或用户主目录下");
    }

    @Test
    @DisplayName("验证桌面目录或 BoviniShellDownload 不存在时能够自动逐级创建")
    void testAutoCreateDesktopDownloadDirectoryWhenMissing(@TempDir Path fakeHome) {
        String originalHome = System.getProperty("user.home");
        try {
            System.setProperty("user.home", fakeHome.toAbsolutePath().toString());
            File expectedDesktop = fakeHome.resolve("Desktop").toFile();
            File expectedDownload = fakeHome.resolve("Desktop").resolve("BoviniShellDownload").toFile();
            assertFalse(expectedDesktop.exists(), "前置条件：临时用户主目录下尚无 Desktop");
            assertFalse(expectedDownload.exists(), "前置条件：尚无 BoviniShellDownload");

            File actual = SftpBrowserWidget.getDefaultDownloadDir();
            assertEquals(expectedDownload.getAbsolutePath(), actual.getAbsolutePath());
            assertTrue(expectedDesktop.isDirectory(), "应自动创建 Desktop 目录");
            assertTrue(actual.isDirectory(), "应自动在桌面创建 BoviniShellDownload 目录");
        } finally {
            System.setProperty("user.home", originalHome);
        }
    }

    @Test
    @DisplayName("验证 SftpBrowserWidget.downloadFiles 与 downloadFilesTo(null) 始终落盘至桌面 BoviniShellDownload")
    void testDownloadFilesUsesDesktopDefaultDir(@TempDir Path fakeHome, @TempDir Path otherLocalDir) {
        String originalHome = System.getProperty("user.home");
        try {
            System.setProperty("user.home", fakeHome.toAbsolutePath().toString());

            AtomicReference<File> capturedDir = new AtomicReference<>();
            SftpService sftpStub = (SftpService) Proxy.newProxyInstance(
                    SftpService.class.getClassLoader(),
                    new Class<?>[]{SftpService.class},
                    (proxy, method, args) -> {
                        if ("downloadFiles".equals(method.getName()) && args != null && args.length >= 3) {
                            capturedDir.set((File) args[2]);
                            return CompletableFuture.completedFuture(null);
                        }
                        if (CompletableFuture.class.isAssignableFrom(method.getReturnType())) {
                            return CompletableFuture.completedFuture(null);
                        }
                        return null;
                    }
            );

            SftpBrowserWidget widget = new SftpBrowserWidget(null, null, sftpStub);
            // 即使外部注入了其他本地目录 supplier，默认下载也必须优先落地至桌面 BoviniShellDownload
            widget.setLocalDirectorySupplier(otherLocalDir::toFile);

            SftpFileItem item = new SftpFileItem();
            item.setFilename("demo.txt");
            item.setDirectory(false);
            item.setSize(128L);
            widget.downloadFiles(List.of(item));

            File expectedDir = fakeHome.resolve("Desktop").resolve("BoviniShellDownload").toFile();
            assertNotNull(capturedDir.get(), "必须触发底层 SFTP 下载");
            assertEquals(expectedDir.getAbsolutePath(), capturedDir.get().getAbsolutePath());
            assertTrue(expectedDir.isDirectory(), "下载目标目录必须已自动创建");

            capturedDir.set(null);
            widget.downloadFilesTo(List.of(item), null).join();
            assertNotNull(capturedDir.get());
            assertEquals(expectedDir.getAbsolutePath(), capturedDir.get().getAbsolutePath());

            widget.dispose();
        } finally {
            System.setProperty("user.home", originalHome);
        }
    }
}
