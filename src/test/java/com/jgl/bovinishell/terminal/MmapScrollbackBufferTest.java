package com.jgl.bovinishell.terminal;

import com.jgl.bovinishell.terminal.buffer.MmapScrollbackBuffer;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * 终端堆外直接内存索引与 MMAP 环形文件回滚缓冲区单元测试。
 */
class MmapScrollbackBufferTest {

    @TempDir
    Path tempDir;

    @Test
    void testMassiveWrapAroundPreservesUtf8IntegrityWithoutCorruption() {
        Path mmapFile = tempDir.resolve("ring-wrap.mmap");
        // 使用紧凑 32KB 环形数据区压测 5000 行多字节中文 + Emoji 覆盖回绕
        try (MmapScrollbackBuffer buffer = new MmapScrollbackBuffer(mmapFile, 32 * 1024, 2048)) {
            assertTrue(Files.exists(mmapFile));
            for (int i = 1; i <= 5000; i++) {
                buffer.appendLine("Line-" + i + " [节点巡检] 状态正常 🚀 traceId=tx-" + (100000 + i));
            }

            assertTrue(buffer.getTotalBytesWritten() > 32 * 1024 * 6L, "累计写入量应远超底层环形容量以触发多轮覆盖");
            int retained = buffer.getLineCount();
            assertTrue(retained > 100 && retained < 2048, "有效留存行数应稳定收敛于环形容量上限之内: " + retained);

            List<String> recent = buffer.readRecentLines(10);
            assertEquals(10, recent.size());
            assertEquals("Line-5000 [节点巡检] 状态正常 🚀 traceId=tx-105000", recent.get(9));
            assertEquals("Line-4991 [节点巡检] 状态正常 🚀 traceId=tx-104991", recent.get(0));

            // 验证最旧留存行同样没有任何半截 UTF-8 乱码（U+FFFD）
            List<String> allRetained = buffer.readRecentLines(retained);
            assertEquals(retained, allRetained.size());
            for (String line : allRetained) {
                assertFalse(line.contains("\uFFFD"), "环形覆盖不应产生半截 UTF-8 损坏字符: " + line);
                assertTrue(line.startsWith("Line-"), "每一条留存行都应保持完整行边界: " + line);
            }
        }
        assertFalse(Files.exists(mmapFile), "关闭缓冲区后应当确定性解除映射并清理临时 .mmap 文件");
    }

    @Test
    void testStreamingAnsiStripSearchAndExport() throws Exception {
        Path mmapFile = tempDir.resolve("stream-search.mmap");
        Path exportFile = tempDir.resolve("exported-history.log");

        try (MmapScrollbackBuffer buffer = new MmapScrollbackBuffer(mmapFile, 64 * 1024, 1024)) {
            String rawStream = "\u001B]0;root@prod-k8s\u0007"
                    + "\u001B[32m2026-11-08 12:00:01 INFO\u001B[0m Pod nginx-7c8d started\r\n"
                    + "\u001B[31;1m2026-11-08 12:00:02 ERROR\u001B[0m OutOfMemoryError: Java heap space\r\n"
                    + "2026-11-08 12:00:03 WARN Disk usage at 92%\n"
                    + " trailing-unfinished-prompt$ ";

            char[] chars = rawStream.toCharArray();
            // 分片喂入模拟真实网络流读取
            buffer.appendTextChunk(chars, 0, 35);
            buffer.appendTextChunk(chars, 35, chars.length - 35);

            assertEquals(3, buffer.getLineCount());

            List<MmapScrollbackBuffer.SearchHit> hitsIgnoreCase = buffer.search("outofmemoryerror", false, 10);
            assertEquals(1, hitsIgnoreCase.size());
            assertEquals(2L, hitsIgnoreCase.get(0).lineSequence());
            assertEquals("2026-11-08 12:00:02 ERROR OutOfMemoryError: Java heap space", hitsIgnoreCase.get(0).lineText());

            List<MmapScrollbackBuffer.SearchHit> hitsCaseMismatch = buffer.search("outofmemoryerror", true, 10);
            assertTrue(hitsCaseMismatch.isEmpty());

            int exportedLines = buffer.exportToFile(exportFile);
            assertEquals(4, exportedLines, "导出时应自动刷入尾部尚未换行的提示符行");

            List<String> fileLines = Files.readAllLines(exportFile, StandardCharsets.UTF_8);
            assertEquals(4, fileLines.size());
            assertEquals("2026-11-08 12:00:01 INFO Pod nginx-7c8d started", fileLines.get(0));
            assertEquals(" trailing-unfinished-prompt$ ", fileLines.get(3));
        }
    }

    @Test
    void testConcurrentSearchAndExportUnderHeavyTtyWriting() throws Exception {
        Path mmapFile = tempDir.resolve("concurrent-stress.mmap");
        Path exportFile = tempDir.resolve("concurrent-export.log");

        try (MmapScrollbackBuffer buffer = new MmapScrollbackBuffer(mmapFile, 256 * 1024, 4096)) {
            // 预充 2000 行
            for (int i = 0; i < 2000; i++) {
                buffer.appendLine("Preloaded log line #" + i + " with payload marker");
            }

            java.util.concurrent.atomic.AtomicBoolean running = new java.util.concurrent.atomic.AtomicBoolean(true);
            java.util.concurrent.atomic.AtomicInteger writeCount = new java.util.concurrent.atomic.AtomicInteger(0);

            // 模拟高频 TTY 写入线程
            Thread writerThread = Thread.ofVirtual().start(() -> {
                while (running.get()) {
                    buffer.appendLine("TTY Chunk line " + writeCount.incrementAndGet() + " from incoming SSH stream\n");
                    try {
                        Thread.sleep(1);
                    } catch (InterruptedException e) {
                        break;
                    }
                }
            });

            // 并发执行搜索与导出，验证不会发生死锁或长时间阻塞
            for (int round = 0; round < 5; round++) {
                List<MmapScrollbackBuffer.SearchHit> hits = buffer.search("Preloaded", true, 50);
                assertFalse(hits.isEmpty(), "应能并发命中预留记录");

                int exported = buffer.exportToFile(exportFile);
                assertTrue(exported > 1000, "导出总行数应随并发写入持续有效递增: " + exported);
            }

            running.set(false);
            writerThread.join(2000);
            assertTrue(writeCount.get() > 0, "并发写入线程应当平稳执行完成");
        }
    }
}
