package com.jgl.bovinishell.mcp.store;

import com.google.inject.Singleton;

import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.Iterator;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.UUID;
import java.util.concurrent.locks.ReentrantLock;
import java.util.regex.Pattern;
import java.util.regex.PatternSyntaxException;

/**
 * MCP 截断输出有界保留存储 ({@code McpOutputStore})。
 * <p>
 * 解决命令/文件输出超过 {@code maxOutputChars} 被截断后大模型无法获取后半段报错的痛点：
 * <ul>
 *     <li>单份最大 {@value #MAX_ENTRY_BYTES} 字节（4 MiB），全局总预算 {@value #MAX_TOTAL_BYTES} 字节（16 MiB），TTL 10 分钟</li>
 *     <li>严格按 {@code Mcp-Session-Id}（Owner）隔离，禁止跨客户端会话越权读取</li>
 *     <li>支持字符区间分页（{@code offset}/{@code limit}）、末尾行读取（{@code tailLines}）及服务端正则过滤（{@code grep}）</li>
 *     <li>全程使用 {@link ReentrantLock} 保护共享状态，杜绝虚拟线程钉死</li>
 * </ul>
 */
@Singleton
public class McpOutputStore {
    public static final int MAX_ENTRY_BYTES = 4 * 1024 * 1024;
    public static final int MAX_TOTAL_BYTES = 16 * 1024 * 1024;
    public static final long DEFAULT_TTL_MS = 10 * 60 * 1000L;
    public static final int DEFAULT_READ_LIMIT = 8192;
    public static final int MAX_READ_LIMIT = 65536;
    public static final String DEFAULT_OWNER = "__stateless__";

    /**
     * 存入输出后的元信息摘要。
     */
    public record StoredOutputMeta(
            String outputId,
            int totalChars,
            int totalBytes,
            long expiresAtMs,
            boolean entryCapped
    ) {
    }

    /**
     * 分页或过滤读取结果。
     */
    public record ReadPageResult(
            boolean found,
            String errorMessage,
            String outputId,
            String sourceTool,
            String targetSession,
            String content,
            int offset,
            int returnedChars,
            int totalChars,
            boolean hasMore,
            int matchedLines
    ) {
        public static ReadPageResult error(String message) {
            return new ReadPageResult(false, message, null, null, null, "", 0, 0, 0, false, 0);
        }
    }

    private static final class StoredEntry {
        final String outputId;
        final String ownerKey;
        final String sourceTool;
        final String targetSession;
        final String content;
        final int byteSize;
        final long expiresAtMs;

        StoredEntry(String outputId, String ownerKey, String sourceTool, String targetSession,
                    String content, int byteSize, long expiresAtMs) {
            this.outputId = outputId;
            this.ownerKey = ownerKey;
            this.sourceTool = sourceTool;
            this.targetSession = targetSession;
            this.content = content;
            this.byteSize = byteSize;
            this.expiresAtMs = expiresAtMs;
        }
    }

    private final ReentrantLock lock = new ReentrantLock();
    private final Map<String, StoredEntry> entries = new HashMap<>();
    private final int maxEntryBytes;
    private final int maxTotalBytes;
    private final long ttlMs;
    private int currentTotalBytes = 0;

    public McpOutputStore() {
        this(MAX_ENTRY_BYTES, MAX_TOTAL_BYTES, DEFAULT_TTL_MS);
    }

    /**
     * 可定制配额构造器（便于单元测试精准验证容量淘汰与 TTL 过期）。
     */
    public McpOutputStore(int maxEntryBytes, int maxTotalBytes, long ttlMs) {
        this.maxEntryBytes = Math.max(1024, maxEntryBytes);
        this.maxTotalBytes = Math.max(this.maxEntryBytes, maxTotalBytes);
        this.ttlMs = Math.max(1000L, ttlMs);
    }

    /**
     * 将已脱敏的长输出存入有界缓存并返回唯一 {@code outputId}。
     *
     * @param ownerSessionId 归属的 MCP 会话 ID（为空时归属默认无状态域）
     * @param sourceTool     产生该输出的工具名
     * @param targetSession  目标主机/会话展示名
     * @param redactedText   已脱敏的完整输出文本
     * @return 存储元数据
     */
    public StoredOutputMeta put(String ownerSessionId, String sourceTool, String targetSession, String redactedText) {
        String ownerKey = normalizeOwner(ownerSessionId);
        String text = redactedText != null ? redactedText : "";
        boolean capped = false;
        byte[] rawBytes = text.getBytes(StandardCharsets.UTF_8);
        if (rawBytes.length > maxEntryBytes) {
            text = truncateToMaxUtf8Bytes(text, maxEntryBytes);
            rawBytes = text.getBytes(StandardCharsets.UTF_8);
            capped = true;
        }
        int sizeBytes = rawBytes.length;
        long now = System.currentTimeMillis();
        long expiresAt = now + ttlMs;
        String id = "out_" + UUID.randomUUID().toString().replace("-", "").substring(0, 12);

        StoredEntry entry = new StoredEntry(
                id,
                ownerKey,
                sourceTool != null ? sourceTool : "unknown",
                targetSession != null ? targetSession : "local",
                text,
                sizeBytes,
                expiresAt
        );

        lock.lock();
        try {
            evictExpiredLocked(now);
            while (currentTotalBytes + sizeBytes > maxTotalBytes && !entries.isEmpty()) {
                evictEarliestExpiringLocked();
            }
            entries.put(id, entry);
            currentTotalBytes += sizeBytes;
        } finally {
            lock.unlock();
        }
        return new StoredOutputMeta(id, text.length(), sizeBytes, expiresAt, capped);
    }

    /**
     * 按归属会话校验并分页/末尾行/正则过滤读取保留的输出内容。
     */
    public ReadPageResult read(String ownerSessionId,
                               String outputId,
                               int offset,
                               int limit,
                               Integer tailLines,
                               String grepPattern) {
        if (outputId == null || outputId.isBlank()) {
            return ReadPageResult.error("Parameter 'outputId' is required.");
        }
        String ownerKey = normalizeOwner(ownerSessionId);
        long now = System.currentTimeMillis();
        StoredEntry entry;
        lock.lock();
        try {
            evictExpiredLocked(now);
            entry = entries.get(outputId.trim());
        } finally {
            lock.unlock();
        }
        if (entry == null) {
            return ReadPageResult.error("Output not found or expired: " + outputId);
        }
        if (!Objects.equals(entry.ownerKey, ownerKey)) {
            return ReadPageResult.error("Access denied: output [" + outputId + "] does not belong to the current MCP session.");
        }

        int safeLimit = Math.clamp(limit > 0 ? limit : DEFAULT_READ_LIMIT, 1, MAX_READ_LIMIT);
        String full = entry.content;

        // 1. 服务端正则过滤模式（大幅节省大模型上下文 Token）
        if (grepPattern != null && !grepPattern.isBlank()) {
            if (grepPattern.length() > 256) {
                return ReadPageResult.error("Parameter 'grep' pattern exceeds 256-char safety limit.");
            }
            Pattern compiled;
            try {
                compiled = Pattern.compile(grepPattern);
            } catch (PatternSyntaxException e) {
                return ReadPageResult.error("Invalid 'grep' regex pattern: " + e.getMessage());
            }
            String[] lines = full.split("\\r?\\n", -1);
            StringBuilder matched = new StringBuilder();
            int matchCount = 0;
            for (int i = 0; i < lines.length; i++) {
                if (compiled.matcher(lines[i]).find()) {
                    matchCount++;
                    String formattedLine = (i + 1) + ": " + lines[i] + "\n";
                    if (matched.length() + formattedLine.length() <= safeLimit) {
                        matched.append(formattedLine);
                    }
                }
            }
            String resultText = matched.toString();
            boolean hasMore = matchCount > 0 && resultText.length() >= safeLimit - 32;
            return new ReadPageResult(true, null, entry.outputId, entry.sourceTool, entry.targetSession,
                    resultText, 0, resultText.length(), full.length(), hasMore, matchCount);
        }

        // 2. 末尾 N 行快速查看模式（排查日志尾部报错）
        if (tailLines != null && tailLines > 0) {
            int maxLines = Math.clamp(tailLines, 1, 2000);
            String[] lines = full.split("\\r?\\n", -1);
            int startLine = Math.max(0, lines.length - maxLines);
            List<String> slice = new ArrayList<>(lines.length - startLine);
            for (int i = startLine; i < lines.length; i++) {
                slice.add(lines[i]);
            }
            String joined = String.join("\n", slice);
            if (joined.length() > safeLimit) {
                joined = joined.substring(joined.length() - safeLimit);
            }
            int effectiveOffset = Math.max(0, full.length() - joined.length());
            return new ReadPageResult(true, null, entry.outputId, entry.sourceTool, entry.targetSession,
                    joined, effectiveOffset, joined.length(), full.length(), false, slice.size());
        }

        // 3. 标准字符偏移分页模式
        int safeOffset = Math.clamp(offset, 0, full.length());
        int end = Math.min(full.length(), safeOffset + safeLimit);
        String chunk = full.substring(safeOffset, end);
        boolean hasMore = end < full.length();
        return new ReadPageResult(true, null, entry.outputId, entry.sourceTool, entry.targetSession,
                chunk, safeOffset, chunk.length(), full.length(), hasMore, 0);
    }

    /**
     * 清理指定 MCP 会话拥有的全部保留输出（在 {@code DELETE /mcp} 时调用）。
     */
    public int removeByOwner(String ownerSessionId) {
        String ownerKey = normalizeOwner(ownerSessionId);
        int removed = 0;
        lock.lock();
        try {
            Iterator<Map.Entry<String, StoredEntry>> it = entries.entrySet().iterator();
            while (it.hasNext()) {
                StoredEntry e = it.next().getValue();
                if (Objects.equals(e.ownerKey, ownerKey)) {
                    currentTotalBytes = Math.max(0, currentTotalBytes - e.byteSize);
                    it.remove();
                    removed++;
                }
            }
        } finally {
            lock.unlock();
        }
        return removed;
    }

    /**
     * 清空全部保留输出（用于服务停机或单测重置）。
     */
    public void clear() {
        lock.lock();
        try {
            entries.clear();
            currentTotalBytes = 0;
        } finally {
            lock.unlock();
        }
    }

    /**
     * 获取当前缓存条目数。
     */
    public int size() {
        lock.lock();
        try {
            evictExpiredLocked(System.currentTimeMillis());
            return entries.size();
        } finally {
            lock.unlock();
        }
    }

    /**
     * 获取当前缓存占用字节数。
     */
    public int getTotalBytes() {
        lock.lock();
        try {
            evictExpiredLocked(System.currentTimeMillis());
            return currentTotalBytes;
        } finally {
            lock.unlock();
        }
    }

    private void evictExpiredLocked(long now) {
        Iterator<Map.Entry<String, StoredEntry>> it = entries.entrySet().iterator();
        while (it.hasNext()) {
            StoredEntry e = it.next().getValue();
            if (e.expiresAtMs <= now) {
                currentTotalBytes = Math.max(0, currentTotalBytes - e.byteSize);
                it.remove();
            }
        }
    }

    private void evictEarliestExpiringLocked() {
        String victimKey = null;
        long earliestExpiry = Long.MAX_VALUE;
        for (Map.Entry<String, StoredEntry> entry : entries.entrySet()) {
            if (entry.getValue().expiresAtMs < earliestExpiry) {
                earliestExpiry = entry.getValue().expiresAtMs;
                victimKey = entry.getKey();
            }
        }
        if (victimKey != null) {
            StoredEntry removed = entries.remove(victimKey);
            if (removed != null) {
                currentTotalBytes = Math.max(0, currentTotalBytes - removed.byteSize);
            }
        }
    }

    private static String normalizeOwner(String ownerSessionId) {
        return (ownerSessionId != null && !ownerSessionId.isBlank()) ? ownerSessionId.trim() : DEFAULT_OWNER;
    }

    private static String truncateToMaxUtf8Bytes(String text, int maxBytes) {
        byte[] bytes = text.getBytes(StandardCharsets.UTF_8);
        if (bytes.length <= maxBytes) {
            return text;
        }
        int end = maxBytes;
        while (end > 0 && (bytes[end] & 0xC0) == 0x80) {
            end--;
        }
        return new String(bytes, 0, end, StandardCharsets.UTF_8);
    }
}
