package com.jgl.bovinishell.rag.index;

import com.jgl.bovinishell.config.AppConstants;
import com.jgl.bovinishell.terminal.buffer.DirectBufferCleaner;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.io.File;
import java.io.IOException;
import java.nio.ByteOrder;
import java.nio.MappedByteBuffer;
import java.nio.channels.FileChannel;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardOpenOption;
import java.util.concurrent.locks.ReentrantReadWriteLock;

/**
 * 堆外内存映射 Int8 标量量化向量存储引擎 (MmapQuantizedVectorStore)。
 * <p>
 * 面向 {@code -Xmx512m} 低内存约束设计：
 * <ul>
 *   <li>每条 512 维向量采用 SQ8 标量量化压缩为 {@code 12B Header (activeFlag + min + scale) + 512B int8 = 524B}；</li>
 *   <li>底层数据全量驻留于 {@link MappedByteBuffer} 操作系统页缓存，实现零 JVM OldGen 堆占用；</li>
 *   <li>扩容与关闭时强制调用 {@link DirectBufferCleaner#clean(java.nio.ByteBuffer)} 立即解除文件映射，兼容 Windows {@code @TempDir} 即时清理。</li>
 * </ul>
 */
public class MmapQuantizedVectorStore implements AutoCloseable {
    private static final Logger log = LoggerFactory.getLogger(MmapQuantizedVectorStore.class);
    private static final int FILE_HEADER_BYTES = 16;
    private static final int MAGIC = 0x42565247; // "BVRG"
    private static final int VERSION = 1;
    private static final int INITIAL_CAPACITY_SLOTS = 256;

    private final Path backingFile;
    private final int dim;
    private final int slotBytes;
    private final ReentrantReadWriteLock rwLock = new ReentrantReadWriteLock();

    private FileChannel channel;
    private MappedByteBuffer mappedBuffer;
    private int capacitySlots;
    private int sizeSlots;
    private boolean closed = false;

    public MmapQuantizedVectorStore(Path backingFile) throws IOException {
        this(backingFile, AppConstants.DEFAULT_RAG_VECTOR_DIM);
    }

    public MmapQuantizedVectorStore(Path backingFile, int dim) throws IOException {
        this.backingFile = backingFile;
        this.dim = dim > 0 ? dim : AppConstants.DEFAULT_RAG_VECTOR_DIM;
        this.slotBytes = 12 + this.dim;
        openOrInitialize(INITIAL_CAPACITY_SLOTS);
    }

    private void openOrInitialize(int minSlots) throws IOException {
        Path parent = backingFile.getParent();
        if (parent != null && !Files.exists(parent)) {
            Files.createDirectories(parent);
        }
        this.channel = FileChannel.open(
                backingFile,
                StandardOpenOption.CREATE,
                StandardOpenOption.READ,
                StandardOpenOption.WRITE
        );
        long existingLen = channel.size();
        int targetSlots = Math.max(INITIAL_CAPACITY_SLOTS, minSlots);
        long requiredBytes = FILE_HEADER_BYTES + (long) targetSlots * slotBytes;
        if (existingLen >= FILE_HEADER_BYTES + slotBytes) {
            int computedSlots = (int) ((existingLen - FILE_HEADER_BYTES) / slotBytes);
            targetSlots = Math.max(targetSlots, computedSlots);
            requiredBytes = FILE_HEADER_BYTES + (long) targetSlots * slotBytes;
        }
        this.mappedBuffer = channel.map(FileChannel.MapMode.READ_WRITE, 0, requiredBytes);
        this.mappedBuffer.order(ByteOrder.LITTLE_ENDIAN);
        this.capacitySlots = targetSlots;

        int magic = mappedBuffer.getInt(0);
        int ver = mappedBuffer.getInt(4);
        int storedDim = mappedBuffer.getInt(8);
        int storedSize = mappedBuffer.getInt(12);
        if (magic == MAGIC && ver == VERSION && storedDim == this.dim && storedSize >= 0 && storedSize <= capacitySlots) {
            this.sizeSlots = storedSize;
        } else {
            writeHeader(0);
            this.sizeSlots = 0;
        }
    }

    private void writeHeader(int currentSize) {
        mappedBuffer.putInt(0, MAGIC);
        mappedBuffer.putInt(4, VERSION);
        mappedBuffer.putInt(8, dim);
        mappedBuffer.putInt(12, currentSize);
    }

    private void ensureCapacityUnderWriteLock(int neededSlots) throws IOException {
        if (neededSlots <= capacitySlots) {
            return;
        }
        int newCap = Math.max(neededSlots, capacitySlots * 2);
        long newBytes = FILE_HEADER_BYTES + (long) newCap * slotBytes;
        if (mappedBuffer != null) {
            mappedBuffer.force();
            DirectBufferCleaner.clean(mappedBuffer);
            mappedBuffer = null;
        }
        this.mappedBuffer = channel.map(FileChannel.MapMode.READ_WRITE, 0, newBytes);
        this.mappedBuffer.order(ByteOrder.LITTLE_ENDIAN);
        this.capacitySlots = newCap;
        writeHeader(this.sizeSlots);
    }

    /**
     * 清空重置全部槽位（用于增量重建索引）。
     */
    public void reset() {
        rwLock.writeLock().lock();
        try {
            if (closed || mappedBuffer == null) {
                return;
            }
            this.sizeSlots = 0;
            writeHeader(0);
        } finally {
            rwLock.writeLock().unlock();
        }
    }

    /**
     * 追加一条浮点向量并自动执行 SQ8 标量量化写入堆外映射区。
     *
     * @param vector 原始浮点向量
     * @return 分配的槽位下标 slotIndex
     */
    public int appendVector(float[] vector) throws IOException {
        rwLock.writeLock().lock();
        try {
            if (closed) {
                throw new IOException("MmapQuantizedVectorStore is already closed");
            }
            int slot = sizeSlots;
            ensureCapacityUnderWriteLock(slot + 1);
            writeSlot(slot, vector);
            sizeSlots = slot + 1;
            mappedBuffer.putInt(12, sizeSlots);
            return slot;
        } finally {
            rwLock.writeLock().unlock();
        }
    }

    private void writeSlot(int slot, float[] vector) {
        int baseOffset = FILE_HEADER_BYTES + slot * slotBytes;
        if (vector == null || vector.length == 0) {
            mappedBuffer.putInt(baseOffset, 0);
            return;
        }
        float minVal = Float.MAX_VALUE;
        float maxVal = -Float.MAX_VALUE;
        int limit = Math.min(dim, vector.length);
        for (int i = 0; i < limit; i++) {
            float v = vector[i];
            if (v < minVal) minVal = v;
            if (v > maxVal) maxVal = v;
        }
        if (limit < dim) {
            minVal = Math.min(minVal, 0f);
            maxVal = Math.max(maxVal, 0f);
        }
        float range = maxVal - minVal;
        float scale = range > 1e-9f ? (range / 255.0f) : 0.0f;
        float invScale = range > 1e-9f ? (255.0f / range) : 0.0f;

        mappedBuffer.putInt(baseOffset, 1); // active flag = 1
        mappedBuffer.putFloat(baseOffset + 4, minVal);
        mappedBuffer.putFloat(baseOffset + 8, scale);

        int dataOffset = baseOffset + 12;
        for (int i = 0; i < dim; i++) {
            float v = i < vector.length ? vector[i] : 0.0f;
            int q = scale > 0.0f ? Math.clamp(Math.round((v - minVal) * invScale), 0, 255) : 0;
            mappedBuffer.put(dataOffset + i, (byte) (q - 128));
        }
    }

    /**
     * 计算查询向量（L2 归一化）与全部有效堆外量化槽位的余弦相似度数组。
     */
    public float[] scoreAllCosine(float[] queryVector) {
        rwLock.readLock().lock();
        try {
            if (closed || mappedBuffer == null || sizeSlots == 0 || queryVector == null) {
                return new float[0];
            }
            float[] scores = new float[sizeSlots];
            double qNormSq = 0.0;
            int qLen = Math.min(dim, queryVector.length);
            for (int i = 0; i < qLen; i++) {
                qNormSq += (double) queryVector[i] * queryVector[i];
            }
            if (qNormSq < 1e-12) {
                return scores;
            }
            double qNorm = Math.sqrt(qNormSq);

            for (int slot = 0; slot < sizeSlots; slot++) {
                int baseOffset = FILE_HEADER_BYTES + slot * slotBytes;
                int active = mappedBuffer.getInt(baseOffset);
                if (active != 1) {
                    continue;
                }
                float minVal = mappedBuffer.getFloat(baseOffset + 4);
                float scale = mappedBuffer.getFloat(baseOffset + 8);
                int dataOffset = baseOffset + 12;

                double dot = 0.0;
                double dNormSq = 0.0;
                for (int i = 0; i < qLen; i++) {
                    int restoredQ = mappedBuffer.get(dataOffset + i) + 128;
                    float dv = minVal + restoredQ * scale;
                    dot += (double) queryVector[i] * dv;
                    dNormSq += (double) dv * dv;
                }
                if (dNormSq > 1e-12) {
                    scores[slot] = (float) (dot / (qNorm * Math.sqrt(dNormSq)));
                }
            }
            return scores;
        } finally {
            rwLock.readLock().unlock();
        }
    }

    public int size() {
        rwLock.readLock().lock();
        try {
            return sizeSlots;
        } finally {
            rwLock.readLock().unlock();
        }
    }

    public File getBackingFile() {
        return backingFile.toFile();
    }

    @Override
    public void close() {
        rwLock.writeLock().lock();
        try {
            if (closed) {
                return;
            }
            closed = true;
            if (mappedBuffer != null) {
                try {
                    mappedBuffer.force();
                } catch (Exception e) {
                    log.trace("Ignored force error on vectors.mmap: {}", e.getMessage());
                }
                DirectBufferCleaner.clean(mappedBuffer);
                mappedBuffer = null;
            }
            if (channel != null) {
                try {
                    channel.close();
                } catch (IOException e) {
                    log.debug("Ignored channel close error on vectors.mmap: {}", e.getMessage());
                }
                channel = null;
            }
        } finally {
            rwLock.writeLock().unlock();
        }
    }
}
