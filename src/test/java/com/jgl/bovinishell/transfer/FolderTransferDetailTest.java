package com.jgl.bovinishell.transfer;

import com.jgl.bovinishell.core.transfer.TransferTask;
import com.jgl.bovinishell.ui.StatusBarPanel;
import com.jgl.bovinishell.ui.transfer.TransferTaskRowPanel;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.File;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

public class FolderTransferDetailTest {

    @Test
    @DisplayName("测试 TransferSubItem 数据模型与状态更新")
    void testTransferSubItemModel() {
        TransferTask.TransferSubItem dirItem = new TransferTask.TransferSubItem("docs", "docs", true, 0);
        assertTrue(dirItem.isDirectory());
        assertEquals("-", dirItem.getFormattedSize());
        assertFalse(dirItem.isCompleted());
        dirItem.setCompleted(true);
        assertTrue(dirItem.isCompleted());

        TransferTask.TransferSubItem fileItem = new TransferTask.TransferSubItem("readme.md", "docs/readme.md", false, 2048);
        assertFalse(fileItem.isDirectory());
        assertEquals("2.0 KB", fileItem.getFormattedSize());
        assertEquals(0, fileItem.getTransferredBytes());
        fileItem.setTransferredBytes(1024);
        assertEquals(1024, fileItem.getTransferredBytes());
        fileItem.setCompleted(true);
        assertTrue(fileItem.isCompleted());
        assertEquals(2048, fileItem.getTransferredBytes());
    }

    @Test
    @DisplayName("测试 TransferTask 递归发现本地目录子项列表 (ensureSubItemsDiscovered)")
    void testEnsureSubItemsDiscovered(@TempDir Path tempDir) throws IOException {
        Path rootDir = Files.createDirectory(tempDir.resolve("myProject"));
        Path subDir1 = Files.createDirectory(rootDir.resolve("src"));
        Path subDir2 = Files.createDirectory(rootDir.resolve("docs"));
        Files.writeString(subDir1.resolve("Main.java"), "public class Main {}");
        Files.writeString(subDir2.resolve("manual.txt"), "Documentation content");
        Files.writeString(rootDir.resolve("README.md"), "# Project Info");

        TransferTask task = new TransferTask(
                "myProject",
                TransferTask.Type.UPLOAD,
                rootDir.toFile().getAbsolutePath(),
                "/remote/myProject",
                1000,
                true
        );

        assertEquals(0, task.getSubItemCount());

        task.ensureSubItemsDiscovered();

        List<TransferTask.TransferSubItem> subItems = task.getSubItems();
        assertTrue(subItems.size() >= 5, "应至少扫描出 2 个子目录和 3 个文件");

        boolean foundMain = subItems.stream().anyMatch(i -> "Main.java".equals(i.getName()) && !i.isDirectory());
        boolean foundSrc = subItems.stream().anyMatch(i -> "src".equals(i.getName()) && i.isDirectory());
        boolean foundReadme = subItems.stream().anyMatch(i -> "README.md".equals(i.getName()) && !i.isDirectory());

        assertTrue(foundMain, "应扫描到 Main.java 文件");
        assertTrue(foundSrc, "应扫描到 src 目录");
        assertTrue(foundReadme, "应扫描到 README.md 文件");
    }

    @Test
    @DisplayName("测试 StatusBarPanel 右边距对齐更新逻辑")
    void testStatusBarPanelRightAlignment() {
        StatusBarPanel statusBar = new StatusBarPanel(null);
        assertNotNull(statusBar.getTransferStatusBarWidget());
        statusBar.updateRightAlignment();
    }

    @Test
    @DisplayName("测试 TransferTaskRowPanel 针对文件夹的折叠展开状态切换")
    void testTransferTaskRowPanelFolderToggle(@TempDir Path tempDir) throws IOException {
        Path rootDir = Files.createDirectory(tempDir.resolve("bundle"));
        Files.writeString(rootDir.resolve("fileA.txt"), "hello");

        TransferTask task = new TransferTask(
                "bundle",
                TransferTask.Type.DOWNLOAD,
                rootDir.toFile().getAbsolutePath(),
                "/var/bundle",
                500,
                true
        );

        TransferTaskRowPanel row = new TransferTaskRowPanel(task);
        assertEquals(TransferTaskRowPanel.ROW_HEIGHT, row.getPreferredSize().height);

        row.toggleExpanded();
        assertTrue(row.getPreferredSize().height > TransferTaskRowPanel.ROW_HEIGHT,
                "展开后 preferredHeight 应大于默认行高 54px");

        row.toggleExpanded();
        assertEquals(TransferTaskRowPanel.ROW_HEIGHT, row.getPreferredSize().height,
                "收起后 preferredHeight 应恢复为默认行高 54px");
    }
}
