package com.jgl.bovinishell.terminal.buffer;

import com.jgl.bovinishell.config.AppConstants;
import com.jgl.bovinishell.exception.ErrorCode;
import com.jgl.bovinishell.exception.ProgramException;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.io.BufferedWriter;
import java.io.IOException;
import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.nio.ByteBuffer;
import java.nio.MappedByteBuffer;
import java.nio.channels.FileChannel;
import java.nio.charset.StandardCharsets;
import java.nio.file.DirectoryStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.nio.file.StandardOpenOption;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.locks.ReentrantReadWriteLock;
import java.util.regex.Pattern;

/**
 * 基于堆外直接内存索引与内存映射文件（MMAP）的终端超大规模环形回滚缓冲区。
 * <p>
 * 架构设计要点：
 * <ul>
 *   <li><b>零 JVM 堆内存滞留</b>：历史输出正文通过 {@link MappedByteBuffer} 直接写入页缓存映射文件，
 *       行偏移索引采用 {@link ByteBuffer#allocateDirect(int)} 堆外直接内存环形表（每行仅 12 字节：8B 逻辑偏移 + 4B 字节长度），
 *       即使持续输出数百万行 `tail -f` 日志，JVM Old Gen 占用亦恒定趋近于零；</li>
 *   <li><b>环形覆盖一致性保证</b>：当字节写入游标追上最旧未驱逐行时，自动推进头部行游标，彻底杜绝半行 UTF-8 脏字节乱码；</li>
 *   <li><b>流式 ANSI 净化与全文检索</b>：自动剥离 CSI/OSC 控制序列，支持大小写敏感/不敏感的快速全文检索及一键导出全量日志；</li>
 *   <li><b>确定性反映射回收</b>：关闭会话时主动触发底层 Cleaner 解除文件映射并清理临时归档文件，兼容 Windows 文件句柄锁机制。</li>
 * </ul>
 */
public class MmapScrollbackBuffer implements AutoCloseable {
    private static final Logger log = LoggerFactory.getLogger(MmapScrollbackBuffer.class);

    private static final Set<MmapScrollbackBuffer> ACTIVE_BUFFERS = ConcurrentHashMap.newKeySet();

    static {
        Runtime.getRuntime().addShutdownHook(new Thread(() -> {
            for (MmapScrollbackBuffer buffer : ACTIVE_BUFFERS) {
                try {
                    buffer.close();
                } catch (Throwable ignored) {
                }
            }
        }, "bovini-mmap-scrollback-cleanup"));
    }

    private static final int INDEX_ENTRY_BYTES = 12;
    private static final int MIN_CAPACITY_BYTES = 4096;
    private static final int DEFAULT_MAX_LINES = 200_000;
    private static final int MAX_PENDING_LINE_CHARS = 16_384;
    private static final int BATCH_READ_SIZE = 256;

    private static final Pattern ANSI_ESCAPE_PATTERN = Pattern.compile(
            "\\u001B\\[[0-?]*[ -/]*[@-~]|\\u001B\\][^\\u0007\\u001B]*(?:\\u0007|\\u001B\\\\)|\\u001B[@-Z\\\\-_]"
    );

    /**
     * 堆外回滚缓冲区全文检索命中条目。
     *
     * @param lineSequence 单调递增的逻辑行号（从 1 开始）
     * @param lineText     命中的完整行文本
     * @param matchColumn  匹配子串在该行中的起始字符索引
     */
    public record SearchHit(long lineSequence, String lineText, int matchColumn) {
    }

    private final Path backingFile;
    private final int capacityBytes;
    private final int maxLines;
    private final FileChannel fileChannel;
    private final MappedByteBuffer dataRing;
    private final ByteBuffer lineIndexRing;
    private final ReentrantReadWriteLock rwLock = new ReentrantReadWriteLock();
    private final StringBuilder pendingLine = new StringBuilder(256);

    private long totalBytesWritten = 0L;
    private long headLineSeq = 0L;
    private long tailLineSeq = 0L;
    private volatile boolean closed = false;

    /**
     * 使用默认缓存目录与指定容量（MB）创建堆外环形回滚缓冲区。
     *
     * @param sessionTag 会话标识前缀
     * @param capacityMb 映射文件容量上限（MB）
     * @return 初始化完成的环形回滚缓冲区实例
     */
    public static MmapScrollbackBuffer createDefault(String sessionTag, int capacityMb) {
        int clampedMb = Math.clamp(capacityMb, 1, 256);
        Path cacheDir = AppConstants.isUnitTestEnvironment()
                ? Paths.get(System.getProperty("java.io.tmpdir"), "bovinishell-test-scrollback")
                : Paths.get(AppConstants.SCROLLBACK_CACHE_DIR);
        try {
            Files.createDirectories(cacheDir);
        } catch (IOException e) {
            throw new ProgramException(ErrorCode.PROGRAM_FILE_IO_ERROR, "无法创建堆外回滚缓存目录: " + cacheDir, e);
        }
        String safeTag = (sessionTag != null && !sessionTag.isBlank())
                ? sessionTag.replaceAll("[^a-zA-Z0-9._-]", "_")
                : "session";
        Path file = cacheDir.resolve(safeTag + "-" + UUID.randomUUID() + ".mmap");
        return new MmapScrollbackBuffer(file, clampedMb * 1024 * 1024, DEFAULT_MAX_LINES);
    }

    /**
     * 使用指定底层文件、字节容量与最大索引行数构造环形回滚缓冲区。
     *
     * @param backingFile   底层映射文件路径
     * @param capacityBytes 环形数据区总字节容量
     * @param maxLines      环形行索引表最大可容纳行数
     */
    public MmapScrollbackBuffer(Path backingFile, int capacityBytes, int maxLines) {
        if (backingFile == null) {
            throw new ProgramException(ErrorCode.PROGRAM_INVALID_PARAMETER, "映射文件路径不能为空");
        }
        this.backingFile = backingFile;
        this.capacityBytes = Math.max(MIN_CAPACITY_BYTES, capacityBytes);
        this.maxLines = Math.max(64, maxLines);
        try {
            Path parent = backingFile.getParent();
            if (parent != null) {
                Files.createDirectories(parent);
            }
            this.fileChannel = FileChannel.open(
                    backingFile,
                    StandardOpenOption.CREATE,
                    StandardOpenOption.READ,
                    StandardOpenOption.WRITE,
                    StandardOpenOption.TRUNCATE_EXISTING
            );
            this.dataRing = fileChannel.map(FileChannel.MapMode.READ_WRITE, 0L, this.capacityBytes);
            this.lineIndexRing = ByteBuffer.allocateDirect(this.maxLines * INDEX_ENTRY_BYTES);
            try {
                backingFile.toFile().deleteOnExit();
            } catch (Throwable ignored) {
            }
            ACTIVE_BUFFERS.add(this);
        } catch (IOException e) {
            throw new ProgramException(ErrorCode.PROGRAM_FILE_IO_ERROR, "初始化 MMAP 终端回滚缓冲区失败: " + backingFile, e);
        }
    }

    /**
     * 流式追加终端原始字符块，自动识别换行符并剥离 ANSI 控制序列后归档至堆外映射区。
     *
     * @param chars  字符数组
     * @param offset 起始偏移
     * @param length 有效长度
     */
    public void appendTextChunk(char[] chars, int offset, int length) {
        if (chars == null || length <= 0 || closed) {
            return;
        }
        int end = Math.min(chars.length, offset + length);
        rwLock.writeLock().lock();
        try {
            if (closed) {
                return;
            }
            for (int i = Math.max(0, offset); i < end; i++) {
                char ch = chars[i];
                if (ch == '\r') {
                    // 若紧随 \n 则归并处理；单独 \r 视为行内回车刷新，忽略控制符本身
                    continue;
                }
                if (ch == '\n') {
                    commitPendingLineLocked();
                } else {
                    pendingLine.append(ch);
                    if (pendingLine.length() >= MAX_PENDING_LINE_CHARS) {
                        commitPendingLineLocked();
                    }
                }
            }
        } finally {
            rwLock.writeLock().unlock();
        }
    }

    /**
     * 直接向堆外环形缓冲区追加单行文本。
     *
     * @param line 单行文本内容
     */
    public void appendLine(String line) {
        if (line == null || closed) {
            return;
        }
        rwLock.writeLock().lock();
        try {
            if (closed) {
                return;
            }
            writeCleanLineLocked(stripAnsi(line));
        } finally {
            rwLock.writeLock().unlock();
        }
    }

    /**
     * 将尚未遇到换行符的尾部残余字符立即刷入环形缓冲区。
     */
    public void flushPendingLine() {
        rwLock.writeLock().lock();
        try {
            if (!closed && !pendingLine.isEmpty()) {
                commitPendingLineLocked();
            }
        } finally {
            rwLock.writeLock().unlock();
        }
    }

    /**
     * 获取当前环形缓冲区中有效保留的可读取总行数。
     *
     * @return 当前有效行数
     */
    public int getLineCount() {
        rwLock.readLock().lock();
        try {
            return closed ? 0 : (int) (tailLineSeq - headLineSeq);
        } finally {
            rwLock.readLock().unlock();
        }
    }

    /**
     * 获取自会话创建以来累计写入的总字节数。
     *
     * @return 累计写入字节数
     */
    public long getTotalBytesWritten() {
        rwLock.readLock().lock();
        try {
            return totalBytesWritten;
        } finally {
            rwLock.readLock().unlock();
        }
    }

    /**
     * 获取底层映射文件容量上限（字节）。
     *
     * @return 容量字节数
     */
    public int getCapacityBytes() {
        return capacityBytes;
    }

    /**
     * 获取底层映射文件路径。
     *
     * @return 映射文件路径
     */
    public Path getBackingFile() {
        return backingFile;
    }

    /**
     * 判断缓冲区是否已关闭并解除映射。
     *
     * @return 已关闭返回 true
     */
    public boolean isClosed() {
        return closed;
    }

    /**
     * 按时间先后顺序读取最近 {@code maxCount} 行历史输出。
     *
     * @param maxCount 期望读取的最大行数
     * @return 最近历史文本行列表
     */
    public List<String> readRecentLines(int maxCount) {
        if (maxCount <= 0 || closed) {
            return Collections.emptyList();
        }
        rwLock.readLock().lock();
        try {
            if (closed || tailLineSeq <= headLineSeq) {
                return Collections.emptyList();
            }
            long startSeq = Math.max(headLineSeq, tailLineSeq - maxCount);
            List<String> result = new ArrayList<>((int) (tailLineSeq - startSeq));
            for (long seq = startSeq; seq < tailLineSeq; seq++) {
                result.add(readLineBySequenceLocked(seq));
            }
            return result;
        } finally {
            rwLock.readLock().unlock();
        }
    }

    /**
     * 在堆外环形回滚缓冲区中执行全文关键词检索。
     *
     * @param keyword   搜索关键词
     * @param matchCase 是否区分大小写
     * @param maxHits   最大返回命中条数上限
     * @return 命中结果列表
     */
    public List<SearchHit> search(String keyword, boolean matchCase, int maxHits) {
        if (keyword == null || keyword.isEmpty() || maxHits <= 0 || closed) {
            return Collections.emptyList();
        }
        String needle = matchCase ? keyword : keyword.toLowerCase(Locale.ROOT);

        // [P0-CONC-02] 采用分批微锁快照机制，严禁在全文检索中全程独占读锁导致 TTY 写入线程死等
        List<SearchHit> hits = new ArrayList<>();
        long currentSeq;

        rwLock.readLock().lock();
        try {
            if (closed || tailLineSeq <= headLineSeq) {
                return Collections.emptyList();
            }
            currentSeq = headLineSeq;
        } finally {
            rwLock.readLock().unlock();
        }

        while (hits.size() < maxHits && !closed) {
            record LineEntry(long seq, String text) {}
            List<LineEntry> batch = new ArrayList<>(BATCH_READ_SIZE);
            rwLock.readLock().lock();
            try {
                if (closed || currentSeq >= tailLineSeq) {
                    break;
                }
                if (currentSeq < headLineSeq) {
                    currentSeq = headLineSeq;
                }
                int limit = (int) Math.min(BATCH_READ_SIZE, tailLineSeq - currentSeq);
                for (int i = 0; i < limit; i++) {
                    batch.add(new LineEntry(currentSeq, readLineBySequenceLocked(currentSeq)));
                    currentSeq++;
                }
            } finally {
                rwLock.readLock().unlock();
            }

            if (batch.isEmpty()) {
                break;
            }

            // 在无锁环境下执行 CPU 密集型的字符串比较与大小写归一化
            for (LineEntry entry : batch) {
                String line = entry.text();
                String haystack = matchCase ? line : line.toLowerCase(Locale.ROOT);
                int idx = haystack.indexOf(needle);
                if (idx >= 0) {
                    hits.add(new SearchHit(entry.seq() + 1L, line, idx));
                    if (hits.size() >= maxHits) {
                        break;
                    }
                }
            }
        }
        return hits;
    }

    /**
     * 将当前堆外环形缓冲区内的全部有效历史行流式导出至目标 UTF-8 文本文件。
     *
     * @param targetFile 导出目标文件路径
     * @return 实际导出的总行数
     */
    public int exportToFile(Path targetFile) {
        if (targetFile == null) {
            throw new ProgramException(ErrorCode.PROGRAM_INVALID_PARAMETER, "导出目标文件路径不能为空");
        }
        flushPendingLine();
        if (closed) {
            return 0;
        }

        Path parent = targetFile.getParent();
        if (parent != null) {
            try {
                Files.createDirectories(parent);
            } catch (IOException e) {
                throw new ProgramException(ErrorCode.PROGRAM_FILE_IO_ERROR, "无法创建导出目标目录: " + parent, e);
            }
        }

        int exported = 0;
        long currentSeq;
        long targetEndSeq;

        // [P0-CONC-02] 消除持有读锁期间执行磁盘写入 IO 的竞争隐患，采用分批微锁读取 + 无锁磁盘写入管道
        rwLock.readLock().lock();
        try {
            if (closed || tailLineSeq <= headLineSeq) {
                return 0;
            }
            currentSeq = headLineSeq;
            targetEndSeq = tailLineSeq;
        } finally {
            rwLock.readLock().unlock();
        }

        try (BufferedWriter writer = Files.newBufferedWriter(
                targetFile,
                StandardCharsets.UTF_8,
                StandardOpenOption.CREATE,
                StandardOpenOption.TRUNCATE_EXISTING,
                StandardOpenOption.WRITE)) {

            while (currentSeq < targetEndSeq && !closed) {
                List<String> batch = new ArrayList<>(BATCH_READ_SIZE);
                rwLock.readLock().lock();
                try {
                    if (closed) {
                        break;
                    }
                    if (currentSeq < headLineSeq) {
                        currentSeq = headLineSeq;
                    }
                    int limit = (int) Math.min(BATCH_READ_SIZE, targetEndSeq - currentSeq);
                    for (int i = 0; i < limit; i++) {
                        batch.add(readLineBySequenceLocked(currentSeq));
                        currentSeq++;
                    }
                } finally {
                    rwLock.readLock().unlock();
                }

                if (batch.isEmpty()) {
                    break;
                }

                // 磁盘写入与换行操作完全在读锁外部执行，TTY 写入流畅无阻
                for (String line : batch) {
                    writer.write(line);
                    writer.newLine();
                    exported++;
                }
            }
            writer.flush();
            return exported;
        } catch (IOException e) {
            throw new ProgramException(ErrorCode.PROGRAM_FILE_IO_ERROR, "导出终端堆外回滚日志失败: " + targetFile, e);
        }
    }

    private void commitPendingLineLocked() {
        String raw = pendingLine.toString();
        pendingLine.setLength(0);
        writeCleanLineLocked(stripAnsi(raw));
    }

    private void writeCleanLineLocked(String cleanLine) {
        byte[] utf8 = cleanLine.getBytes(StandardCharsets.UTF_8);
        int writeLen = Math.min(utf8.length, capacityBytes);

        long newLogicalEnd = totalBytesWritten + writeLen;
        // 1. 驱逐数据区即将被环形新写入覆盖的最旧行，确保留存行 UTF-8 字节 100% 完整
        while (headLineSeq < tailLineSeq) {
            long oldestOffset = getLineLogicalOffsetLocked(headLineSeq);
            if (newLogicalEnd - oldestOffset > capacityBytes) {
                headLineSeq++;
            } else {
                break;
            }
        }
        // 2. 驱逐超出最大索引槽位数的最旧行
        if (tailLineSeq - headLineSeq >= maxLines) {
            headLineSeq = tailLineSeq - maxLines + 1;
        }

        // 3. 写入环形 MappedByteBuffer（处理跨尾部边界回绕）
        long logicalStart = totalBytesWritten;
        if (writeLen > 0) {
            int physPos = (int) (logicalStart % capacityBytes);
            int firstPart = Math.min(writeLen, capacityBytes - physPos);
            dataRing.put(physPos, utf8, 0, firstPart);
            if (writeLen > firstPart) {
                dataRing.put(0, utf8, firstPart, writeLen - firstPart);
            }
        }
        totalBytesWritten = newLogicalEnd;

        // 4. 记录堆外行索引槽位
        int slotOffset = (int) (tailLineSeq % maxLines) * INDEX_ENTRY_BYTES;
        lineIndexRing.putLong(slotOffset, logicalStart);
        lineIndexRing.putInt(slotOffset + 8, writeLen);
        tailLineSeq++;
    }

    private long getLineLogicalOffsetLocked(long seq) {
        int slotOffset = (int) (seq % maxLines) * INDEX_ENTRY_BYTES;
        return lineIndexRing.getLong(slotOffset);
    }

    private String readLineBySequenceLocked(long seq) {
        int slotOffset = (int) (seq % maxLines) * INDEX_ENTRY_BYTES;
        long logicalStart = lineIndexRing.getLong(slotOffset);
        int byteLen = lineIndexRing.getInt(slotOffset + 8);
        if (byteLen <= 0) {
            return "";
        }
        byte[] buf = new byte[byteLen];
        int physPos = (int) (logicalStart % capacityBytes);
        int firstPart = Math.min(byteLen, capacityBytes - physPos);
        dataRing.get(physPos, buf, 0, firstPart);
        if (byteLen > firstPart) {
            dataRing.get(0, buf, firstPart, byteLen - firstPart);
        }
        return new String(buf, StandardCharsets.UTF_8);
    }

    /**
     * 剥离终端文本中的 ANSI CSI / OSC 控制转义序列。
     *
     * @param text 原始字符串
     * @return 纯净可读文本
     */
    public static String stripAnsi(String text) {
        if (text == null || text.isEmpty()) {
            return "";
        }
        if (text.indexOf('\u001B') < 0) {
            return text;
        }
        return ANSI_ESCAPE_PATTERN.matcher(text).replaceAll("");
    }

    @Override
    public void close() {
        if (closed) {
            return;
        }
        rwLock.writeLock().lock();
        try {
            if (closed) {
                return;
            }
            closed = true;
            ACTIVE_BUFFERS.remove(this);
            pendingLine.setLength(0);
            DirectBufferCleaner.clean(dataRing);
            DirectBufferCleaner.clean(lineIndexRing);
            try {
                fileChannel.close();
            } catch (IOException e) {
                log.debug("关闭 MMAP 回滚通道异常: {}", e.getMessage());
            }
            boolean deleted = false;
            try {
                deleted = Files.deleteIfExists(backingFile);
            } catch (IOException e) {
                log.debug("首次尝试删除 MMAP 回滚文件失败: {}", e.getMessage());
            }
            if (!deleted && Files.exists(backingFile)) {
                System.gc();
                try {
                    deleted = Files.deleteIfExists(backingFile);
                } catch (IOException e) {
                    log.debug("重试删除 MMAP 回滚文件失败: {}", e.getMessage());
                }
            }
            if (!deleted && Files.exists(backingFile)) {
                backingFile.toFile().deleteOnExit();
            }
        } finally {
            rwLock.writeLock().unlock();
        }
    }

    /**
     * 扫描终端回滚缓存目录并自动清理上次非正常退出残留的 .mmap 临时文件。
     *
     * @return 成功清理的文件数量
     */
    public static int cleanupOrphanBackingFiles() {
        Path cacheDir = AppConstants.isUnitTestEnvironment()
                ? Paths.get(System.getProperty("java.io.tmpdir"), "bovinishell-test-scrollback")
                : Paths.get(AppConstants.SCROLLBACK_CACHE_DIR);
        return cleanupOrphanBackingFiles(cacheDir);
    }

    /**
     * 扫描指定回滚缓存目录并自动清理历史残留的 .mmap 临时文件。
     *
     * @param cacheDir 回滚缓存目录路径
     * @return 成功清理的文件数量
     */
    public static int cleanupOrphanBackingFiles(Path cacheDir) {
        if (cacheDir == null || !Files.exists(cacheDir) || !Files.isDirectory(cacheDir)) {
            return 0;
        }
        int cleanedCount = 0;
        long totalBytesFreed = 0L;
        try (DirectoryStream<Path> stream = Files.newDirectoryStream(cacheDir, "*.mmap")) {
            for (Path file : stream) {
                try {
                    // 若当前正在被本进程活动会话占用的映射文件，安全跳过
                    boolean isActive = false;
                    for (MmapScrollbackBuffer active : ACTIVE_BUFFERS) {
                        if (file.equals(active.getBackingFile())) {
                            isActive = true;
                            break;
                        }
                    }
                    if (isActive) {
                        continue;
                    }

                    long size = Files.size(file);
                    if (Files.deleteIfExists(file)) {
                        cleanedCount++;
                        totalBytesFreed += size;
                    }
                } catch (Exception ex) {
                    log.debug("清理孤儿 MMAP 缓存文件失败: {} - {}", file, ex.getMessage());
                }
            }
        } catch (Exception e) {
            log.warn("扫描终端回滚缓存目录失败: {}", e.getMessage());
        }
        if (cleanedCount > 0) {
            log.info("启动自动清理完成：成功删除 {} 个历史残留 MMAP 缓存文件，释放磁盘空间 {} MB",
                    cleanedCount, String.format(Locale.ROOT, "%.2f", totalBytesFreed / (1024.0 * 1024.0)));
        }
        return cleanedCount;
    }

    /**
     * 独立执行清理任务的入口方法。
     *
     * @param args 命令行参数
     */
    public static void main(String[] args) {
        int cleaned = cleanupOrphanBackingFiles();
        System.out.println("Cleaned " + cleaned + " orphan mmap buffer files.");
    }
}
