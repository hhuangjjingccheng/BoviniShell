package com.jgl.bovinishell.ui.dialog.settings;

import com.jgl.bovinishell.model.AreaType;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.File;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;

import static org.junit.jupiter.api.Assertions.*;

public class ThemePackageImporterTest {

    @Test
    public void testMatchAreaTypeStandardChineseNames() {
        assertEquals(AreaType.EXPLORER, ThemePackageImporter.matchAreaType("赛博朋克2077-主体-左.jpg"));
        assertEquals(AreaType.TERMINAL, ThemePackageImporter.matchAreaType("赛博朋克2077-主体-中.jpg"));
        assertEquals(AreaType.SYSTEM_INFO, ThemePackageImporter.matchAreaType("赛博朋克2077-主体-右.jpg"));
        assertEquals(AreaType.SFTP, ThemePackageImporter.matchAreaType("赛博朋克2077-主体-下.jpg"));

        assertEquals(AreaType.DIALOG, ThemePackageImporter.matchAreaType("赛博朋克2077-弹框-窗.jpg"));
        assertEquals(AreaType.POPUP_MENU, ThemePackageImporter.matchAreaType("赛博朋克2077-弹框-菜.jpg"));
        assertEquals(AreaType.FLOATING_POPOVER, ThemePackageImporter.matchAreaType("赛博朋克2077-弹框-浮.jpg"));
    }

    @Test
    public void testMatchAreaTypeWithSpacesAndSeparators() {
        // 用户截图中的空格风格命名
        assertEquals(AreaType.EXPLORER, ThemePackageImporter.matchAreaType("赛博朋克 2077-主体-左.jpg"));
        assertEquals(AreaType.TERMINAL, ThemePackageImporter.matchAreaType("赛博朋克 2077-主体-中.jpg"));
        assertEquals(AreaType.SYSTEM_INFO, ThemePackageImporter.matchAreaType("赛博朋克 2077-主体-右.jpg"));
        assertEquals(AreaType.SFTP, ThemePackageImporter.matchAreaType("赛博朋克 2077-主体-下.jpg"));

        assertEquals(AreaType.DIALOG, ThemePackageImporter.matchAreaType("赛博朋克 2077-弹框-窗.jpg"));
        assertEquals(AreaType.POPUP_MENU, ThemePackageImporter.matchAreaType("赛博朋克 2077-弹框-菜.jpg"));
        assertEquals(AreaType.FLOATING_POPOVER, ThemePackageImporter.matchAreaType("赛博朋克 2077-弹框-浮.jpg"));

        // 下划线风格
        assertEquals(AreaType.EXPLORER, ThemePackageImporter.matchAreaType("eva_主体_左.png"));
        assertEquals(AreaType.TERMINAL, ThemePackageImporter.matchAreaType("eva_主体_中.png"));
        assertEquals(AreaType.SYSTEM_INFO, ThemePackageImporter.matchAreaType("eva_主体_右.png"));
        assertEquals(AreaType.SFTP, ThemePackageImporter.matchAreaType("eva_主体_下.png"));
        assertEquals(AreaType.DIALOG, ThemePackageImporter.matchAreaType("eva_弹窗_窗.png"));
        assertEquals(AreaType.POPUP_MENU, ThemePackageImporter.matchAreaType("eva_弹窗_菜.png"));
        assertEquals(AreaType.FLOATING_POPOVER, ThemePackageImporter.matchAreaType("eva_弹窗_浮.png"));
    }

    @Test
    public void testNonStandardNamingReturnsNull() {
        // 不符合「主题名称-主体-左/中/右/下」「主题名称-弹框-窗/菜/浮」标准的文件应返回 null
        assertNull(ThemePackageImporter.matchAreaType("cyberpunk-main-left.png"));
        assertNull(ThemePackageImporter.matchAreaType("dialog-window.png"));
        assertNull(ThemePackageImporter.matchAreaType("random_wallpaper.jpg"));
        assertNull(ThemePackageImporter.matchAreaType("赛博朋克-背景.png"));
    }

    @Test
    public void testParseDirectoryWithRealOrMockFiles(@TempDir Path tempDir) throws IOException {
        // 创建一组测试图片
        Files.createFile(tempDir.resolve("赛博朋克2077-主体-左.jpg"));
        Files.createFile(tempDir.resolve("赛博朋克2077-主体-中.jpg"));
        Files.createFile(tempDir.resolve("赛博朋克2077-主体-右.jpg"));
        Files.createFile(tempDir.resolve("赛博朋克2077-主体-下.jpg"));
        Files.createFile(tempDir.resolve("赛博朋克2077-弹框-窗.jpg"));
        Files.createFile(tempDir.resolve("赛博朋克2077-弹框-菜.jpg"));
        Files.createFile(tempDir.resolve("赛博朋克2077-弹框-浮.jpg"));

        // 加入干扰文件（隐藏文件、文本文件）
        Files.createFile(tempDir.resolve(".DS_Store"));
        Files.createFile(tempDir.resolve("readme.txt"));
        Files.createFile(tempDir.resolve("other_unmatched.jpg"));

        ThemePackageImporter.ThemePackageMatchResult result = ThemePackageImporter.parseDirectory(tempDir.toFile());

        assertTrue(result.hasMatches());
        assertEquals(7, result.getMatchCount());
        assertTrue(result.isComplete());
        assertEquals(0, result.getMissingAreas().size());
        assertEquals(1, result.getUnmatchedImages().size());
        assertEquals("other_unmatched.jpg", result.getUnmatchedImages().get(0).getName());

        assertEquals("赛博朋克2077-主体-左.jpg", result.getMatchedFiles().get(AreaType.EXPLORER).getName());
        assertEquals("赛博朋克2077-主体-中.jpg", result.getMatchedFiles().get(AreaType.TERMINAL).getName());
        assertEquals("赛博朋克2077-主体-右.jpg", result.getMatchedFiles().get(AreaType.SYSTEM_INFO).getName());
        assertEquals("赛博朋克2077-主体-下.jpg", result.getMatchedFiles().get(AreaType.SFTP).getName());
        assertEquals("赛博朋克2077-弹框-窗.jpg", result.getMatchedFiles().get(AreaType.DIALOG).getName());
        assertEquals("赛博朋克2077-弹框-菜.jpg", result.getMatchedFiles().get(AreaType.POPUP_MENU).getName());
        assertEquals("赛博朋克2077-弹框-浮.jpg", result.getMatchedFiles().get(AreaType.FLOATING_POPOVER).getName());

        String summary = result.buildSummaryMessage();
        assertNotNull(summary);
        assertTrue(summary.contains("7/7"));
        assertTrue(summary.contains("主体-左"));
        assertTrue(summary.contains("弹框-窗"));
    }

    @Test
    public void testStrictValidationFailureWhenMissingImages(@TempDir Path tempDir) throws IOException {
        // 只创建 6 张图片，缺失「弹框-菜」
        Files.createFile(tempDir.resolve("赛博朋克2077-主体-左.jpg"));
        Files.createFile(tempDir.resolve("赛博朋克2077-主体-中.jpg"));
        Files.createFile(tempDir.resolve("赛博朋克2077-主体-右.jpg"));
        Files.createFile(tempDir.resolve("赛博朋克2077-主体-下.jpg"));
        Files.createFile(tempDir.resolve("赛博朋克2077-弹框-窗.jpg"));
        Files.createFile(tempDir.resolve("赛博朋克2077-弹框-浮.jpg"));

        ThemePackageImporter.ThemePackageMatchResult result = ThemePackageImporter.parseDirectory(tempDir.toFile());

        assertFalse(result.isStrictValid(), "缺少任何一张图片时 strictValid 必须为 false");
        assertEquals(6, result.getMatchCount());
        assertEquals(1, result.getMissingAreas().size());
        assertEquals(AreaType.POPUP_MENU, result.getMissingAreas().get(0));

        String failureMsg = result.buildValidationFailureMessage();
        assertNotNull(failureMsg);
        assertTrue(failureMsg.contains("主题包校验未通过"));
        assertTrue(failureMsg.contains("已识别 6/7"));
        assertTrue(failureMsg.contains("缺失：弹框-菜 (右键与菜单)"));
        assertTrue(failureMsg.contains("主题名称-弹框-菜.jpg"));
    }

    @Test
    public void testParseActualUserFolderIfPresent() {
        File actualDir = new File("/Users/hhuangjjingccheng/Desktop/赛博朋克2077");
        if (actualDir.exists() && actualDir.isDirectory()) {
            ThemePackageImporter.ThemePackageMatchResult result = ThemePackageImporter.parseDirectory(actualDir);
            System.out.println("=== 实际用户目录解析结果 ===");
            System.out.println(result.buildSummaryMessage());
            assertTrue(result.hasMatches());
            assertEquals(7, result.getMatchCount());
            assertTrue(result.isComplete());
            assertTrue(result.isStrictValid(), "用户桌面真实主题包必须 100% 通过严格校验");
        }
    }
}
