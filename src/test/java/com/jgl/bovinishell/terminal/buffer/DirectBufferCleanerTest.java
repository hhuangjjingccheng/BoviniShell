package com.jgl.bovinishell.terminal.buffer;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.IOException;
import java.nio.ByteBuffer;
import java.nio.MappedByteBuffer;
import java.nio.channels.FileChannel;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardOpenOption;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class DirectBufferCleanerTest {

    @Test
    void testCleanDirectByteBuffer() {
        ByteBuffer directBuffer = ByteBuffer.allocateDirect(1024);
        assertTrue(directBuffer.isDirect());
        boolean cleaned = DirectBufferCleaner.clean(directBuffer);
        // 如果底层运行时开放了 invokeCleaner，则应当成功释放
        if (DirectBufferCleaner.isSupported()) {
            assertTrue(cleaned, "应当成功释放直接内存缓冲区");
        }
    }

    @Test
    void testCleanHeapByteBuffer() {
        ByteBuffer heapBuffer = ByteBuffer.allocate(1024);
        assertFalse(heapBuffer.isDirect());
        boolean cleaned = DirectBufferCleaner.clean(heapBuffer);
        assertFalse(cleaned, "非直接堆缓冲区不应调用底层 Cleaner");
    }

    @Test
    void testCleanNullBuffer() {
        assertFalse(DirectBufferCleaner.clean(null), "空缓冲区应当安全返回 false");
    }

    @Test
    void testCleanMappedByteBufferAndReleaseFileLock(@TempDir Path tempDir) throws IOException {
        Path tempFile = tempDir.resolve("mmap-test.bin");
        Files.write(tempFile, new byte[4096]);

        MappedByteBuffer mappedBuffer;
        try (FileChannel channel = FileChannel.open(tempFile, StandardOpenOption.READ, StandardOpenOption.WRITE)) {
            mappedBuffer = channel.map(FileChannel.MapMode.READ_WRITE, 0, 4096);
            mappedBuffer.put(0, (byte) 0x42);
        }

        assertTrue(mappedBuffer.isDirect());
        boolean cleaned = DirectBufferCleaner.clean(mappedBuffer);
        if (DirectBufferCleaner.isSupported()) {
            assertTrue(cleaned);
        }

        // 显式反映射后，文件在全平台上均应可被立即安全删除
        boolean deleted = Files.deleteIfExists(tempFile);
        assertTrue(deleted, "显式解除映射后文件应可立即删除");
    }
}
