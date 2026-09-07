package com.jgl.bovinishell.transfer;

import com.jgl.bovinishell.ssh.SftpBrowserWidget;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.io.File;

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
}
