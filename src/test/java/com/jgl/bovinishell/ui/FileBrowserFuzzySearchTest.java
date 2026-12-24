package com.jgl.bovinishell.ui;

import com.formdev.flatlaf.themes.FlatMacDarkLaf;
import com.jgl.bovinishell.ssh.SftpBrowserWidget;
import com.jgl.bovinishell.ssh.SftpFileItem;
import com.jgl.bovinishell.ssh.SftpService;
import com.jgl.bovinishell.ssh.SshService;
import com.jgl.bovinishell.ui.components.FileNameFuzzySearchSupport;
import com.jgl.bovinishell.utils.ThemeUtils;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import javax.swing.JTable;
import javax.swing.SwingUtilities;
import javax.swing.table.JTableHeader;
import java.awt.Rectangle;
import java.awt.event.MouseEvent;
import java.lang.reflect.Proxy;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.atomic.AtomicReference;
import java.util.function.BooleanSupplier;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * SFTP 双栏文件浏览器（本机 + 远程）「名称」表头双击原位模糊搜索专项测试。
 */
class FileBrowserFuzzySearchTest {

    @BeforeAll
    static void setUpLaf() {
        try {
            FlatMacDarkLaf.setup();
            ThemeUtils.initLookAndFeel();
        } catch (Throwable ignored) {
        }
    }

    @Test
    @DisplayName("1. 验证模糊匹配引擎：精确 > 点文件前缀 > 子串 > 子序列模糊 > 多词 AND 与 HTML 高亮")
    void testFuzzyMatcherScoringAndHighlighting() {
        // 点文件前缀 & 子串
        assertTrue(FileNameFuzzySearchSupport.match(".codex", "cod").matched());
        assertTrue(FileNameFuzzySearchSupport.match(".codebuddy", "cod").matched());
        assertTrue(FileNameFuzzySearchSupport.match(".antigravity", "agv").matched());
        assertTrue(FileNameFuzzySearchSupport.match("docker-compose.yml", "dkc").matched());
        assertTrue(FileNameFuzzySearchSupport.match("nginx.conf", "ng conf").matched());
        assertTrue(FileNameFuzzySearchSupport.match("运维脚本_2026.sh", "运维 sh").matched());
        assertFalse(FileNameFuzzySearchSupport.match("nginx.log", "ng conf").matched());
        assertFalse(FileNameFuzzySearchSupport.match(".docker", "xyz").matched());

        // 相关性排序：精确/前缀 优先于 子序列模糊
        List<String> candidates = List.of("..", "my_codex_backup", ".antigravity", ".codex", "codex", ".codebuddy");
        List<String> ranked = FileNameFuzzySearchSupport.filterAndRank(
                candidates,
                s -> s,
                s -> s.startsWith("."),
                ".."::equals,
                "codex"
        );
        assertEquals(List.of("codex", ".codex", "my_codex_backup"), ranked,
                "精确匹配与点文件前缀应排在中间子串之前，且搜索时自动隐藏 '..'");

        // HTML 字符安全转义与高亮标签
        String html = FileNameFuzzySearchSupport.formatHighlightedText("a<b&c>.conf", "conf", false);
        assertTrue(html.startsWith("<html>") && html.contains("&lt;b&amp;c&gt;") && html.contains("<span"));
        assertEquals("plain.txt", FileNameFuzzySearchSupport.formatHighlightedText("plain.txt", "", false));
    }

    @Test
    @DisplayName("2. 验证本机文件浏览器双击「名称」表头唤醒原位搜索、实时过滤与切换目录自动清空")
    void testLocalBrowserHeaderDoubleClickFuzzySearch(@TempDir Path tempDir) throws Exception {
        Files.createDirectories(tempDir.resolve(".antigravity"));
        Files.createDirectories(tempDir.resolve(".codebuddy"));
        Files.createDirectories(tempDir.resolve(".codex"));
        Files.createDirectories(tempDir.resolve("sub_folder"));
        Files.writeString(tempDir.resolve("docker-compose.yml"), "version: '3'");
        Files.writeString(tempDir.resolve("nginx.conf"), "server {}");
        Files.writeString(tempDir.resolve("sub_folder").resolve("inner.txt"), "ok");

        AtomicReference<LocalFileBrowserWidget> widgetRef = new AtomicReference<>();
        SwingUtilities.invokeAndWait(() -> {
            LocalFileBrowserWidget w = new LocalFileBrowserWidget();
            w.setSize(640, 420);
            w.doLayout();
            w.loadDirectory(tempDir.toFile());
            widgetRef.set(w);
        });

        LocalFileBrowserWidget widget = widgetRef.get();
        waitUntil(() -> {
            JTable t = widget.getFileTable();
            if (t.getRowCount() < 7) {
                return false;
            }
            for (int r = 0; r < t.getRowCount(); r++) {
                if ("docker-compose.yml".equals(t.getValueAt(r, 0))) {
                    return true;
                }
            }
            return false;
        }, 3000);

        SwingUtilities.invokeAndWait(() -> {
            JTable table = widget.getFileTable();
            JTableHeader header = table.getTableHeader();
            header.setSize(640, 24);
            header.doLayout();

            FileNameFuzzySearchSupport.InlineHeaderSearchController ctrl = widget.getNameSearchController();
            assertNotNull(ctrl, "本机文件浏览器必须安装名称列模糊搜索控制器");
            assertFalse(ctrl.isEditing());

            // 双击列 1（大小）不应唤醒搜索
            Rectangle col1Rect = header.getHeaderRect(1);
            MouseEvent clickCol1 = new MouseEvent(header, MouseEvent.MOUSE_CLICKED, System.currentTimeMillis(),
                    0, col1Rect.x + 10, col1Rect.y + 10, 2, false, MouseEvent.BUTTON1);
            header.dispatchEvent(clickCol1);
            assertFalse(ctrl.isEditing(), "双击非名称列（如大小列）不应唤醒名称搜索");

            // 双击列 0（名称）应立即在原位唤醒搜索输入框，且表头高度保持 24px 不漂移
            Rectangle col0Rect = header.getHeaderRect(0);
            MouseEvent clickCol0 = new MouseEvent(header, MouseEvent.MOUSE_CLICKED, System.currentTimeMillis(),
                    0, col0Rect.x + 12, col0Rect.y + 10, 2, false, MouseEvent.BUTTON1);
            header.dispatchEvent(clickCol0);
            assertTrue(ctrl.isEditing(), "双击「名称」表头必须唤醒原位模糊搜索");
            assertTrue(ctrl.getSearchOverlay().isVisible(), "原位搜索输入框应立即可见");
            assertEquals(24, header.getPreferredSize().height, "唤醒原位搜索后表头高度必须严格保持 24px");

            // 输入关键词 "cod" 实时过滤（同等点文件前缀命中时更短的 .codex 排在 .codebuddy 之前）
            ctrl.getSearchField().setText("cod");
            assertEquals(2, table.getRowCount(), "输入 'cod' 应命中 .codex 与 .codebuddy");
            assertEquals(".codex", table.getValueAt(0, 0));
            assertEquals(".codebuddy", table.getValueAt(1, 0));

            // 模糊子序列 "agv" 命中 .antigravity
            ctrl.getSearchField().setText("agv");
            assertEquals(1, table.getRowCount(), "子序列 'agv' 应模糊命中 .antigravity");
            assertEquals(".antigravity", table.getValueAt(0, 0));

            // 模糊子序列 "dkc" 命中 docker-compose.yml
            ctrl.getSearchField().setText("dkc");
            assertEquals(1, table.getRowCount(), "子序列 'dkc' 应模糊命中 docker-compose.yml");
            assertEquals("docker-compose.yml", table.getValueAt(0, 0));

            // 清空并关闭，恢复含 ".." 的全量列表
            ctrl.clearAndClose(false);
            assertFalse(ctrl.isFilterActive());
            assertFalse(ctrl.getSearchOverlay().isVisible());
            assertEquals("..", table.getValueAt(0, 0), "清空搜索后 '..' 应恢复至首行");
            assertTrue(table.getRowCount() >= 7);

            // 带着过滤条件切换子目录时应自动清空旧关键词
            ctrl.setQuery("cod");
            assertEquals(2, table.getRowCount());
            widget.loadDirectory(tempDir.resolve("sub_folder").toFile());
        });

        // 注意：切换目录前旧过滤结果恰好也是 2 行（.codex / .codebuddy），且 clearSilentlyOnDirectoryChange 同步清除了过滤标记，
        // 因此必须同时等待异步目录加载完成（首行恢复为 ".."），避免在后台 IO 尚未回调 EDT 前误读旧表格数据导致偶发抖动。
        waitUntil(() -> !widget.getNameSearchController().isFilterActive()
                && widget.getFileTable().getRowCount() == 2
                && "..".equals(widget.getFileTable().getValueAt(0, 0)), 3000);
        SwingUtilities.invokeAndWait(() -> {
            assertFalse(widget.getNameSearchController().isFilterActive(), "切换目录后应自动清空旧的模糊搜索条件");
            assertEquals("..", widget.getFileTable().getValueAt(0, 0));
            assertEquals("inner.txt", widget.getFileTable().getValueAt(1, 0));
        });
    }

    @Test
    @DisplayName("3. 验证远程 SFTP 文件浏览器双击「名称」表头原位模糊搜索与 getFileItem 映射一致性")
    void testRemoteSftpBrowserHeaderDoubleClickFuzzySearch() throws Exception {
        SshService ssh = new SshService() {
            @Override
            public boolean isConnected() {
                return true;
            }
        };

        List<SftpFileItem> remoteItems = List.of(
                sftpItem("..", true, 0L, 0L),
                sftpItem("config", true, 0L, 1000L),
                sftpItem("docker-compose.yml", false, 512L, 2000L),
                sftpItem("nginx.conf", false, 1024L, 3000L)
        );
        SftpService sftp = (SftpService) Proxy.newProxyInstance(
                SftpService.class.getClassLoader(),
                new Class<?>[]{SftpService.class},
                (proxy, method, args) -> switch (method.getName()) {
                    case "canonicalPath" -> {
                        String p = String.valueOf(args[0]);
                        yield CompletableFuture.completedFuture(".".equals(p) ? "/srv/app" : p);
                    }
                    case "listDir" -> CompletableFuture.completedFuture(remoteItems);
                    default -> null;
                }
        );

        AtomicReference<SftpBrowserWidget> widgetRef = new AtomicReference<>();
        SwingUtilities.invokeAndWait(() -> {
            SftpBrowserWidget w = new SftpBrowserWidget(ssh, null, sftp);
            w.setSize(640, 420);
            w.doLayout();
            widgetRef.set(w);
        });

        SftpBrowserWidget widget = widgetRef.get();
        waitUntil(() -> widget.getFileTable().getRowCount() == 4, 3000);

        SwingUtilities.invokeAndWait(() -> {
            JTable table = widget.getFileTable();
            JTableHeader header = table.getTableHeader();
            header.setSize(640, 24);
            header.doLayout();

            FileNameFuzzySearchSupport.InlineHeaderSearchController ctrl = widget.getNameSearchController();
            assertNotNull(ctrl);

            Rectangle col0Rect = header.getHeaderRect(0);
            header.dispatchEvent(new MouseEvent(header, MouseEvent.MOUSE_CLICKED, System.currentTimeMillis(),
                    0, col0Rect.x + 10, col0Rect.y + 10, 2, false, MouseEvent.BUTTON1));
            assertTrue(ctrl.isEditing(), "远程 SFTP 面板双击「名称」表头也应唤醒原位搜索");

            ctrl.getSearchField().setText("dkc");
            assertEquals(1, table.getRowCount());
            assertEquals("docker-compose.yml", table.getValueAt(0, 0));
            assertNotNull(widget.getFileItem(0));
            assertEquals("docker-compose.yml", widget.getFileItem(0).getFilename(),
                    "过滤后的 getFileItem(0) 必须与可见行 100% 对应");

            ctrl.clearAndClose(false);
            assertEquals(4, table.getRowCount());
            assertEquals("..", table.getValueAt(0, 0));
        });
    }

    private static SftpFileItem sftpItem(String name, boolean dir, long size, long modTime) {
        SftpFileItem item = new SftpFileItem();
        item.setFilename(name);
        item.setDirectory(dir);
        item.setSize(size);
        item.setModifyTimeMillis(modTime);
        item.setPermissions(dir ? 0755 : 0644);
        item.setOwner("root");
        item.setGroup("root");
        return item;
    }

    private static void waitUntil(BooleanSupplier condition, long timeoutMs) throws Exception {
        long deadline = System.currentTimeMillis() + timeoutMs;
        while (System.currentTimeMillis() < deadline) {
            boolean[] ok = {false};
            SwingUtilities.invokeAndWait(() -> ok[0] = condition.getAsBoolean());
            if (ok[0]) {
                return;
            }
            Thread.sleep(30);
        }
        assertTrue(condition.getAsBoolean(), "等待异步目录加载超时");
    }
}
