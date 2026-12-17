package com.jgl.bovinishell.mcp.core;

import com.google.inject.Singleton;

import java.security.SecureRandom;
import java.util.Base64;
import java.util.HashMap;
import java.util.Map;
import java.util.concurrent.atomic.AtomicLong;
import java.util.concurrent.locks.ReentrantLock;

/**
 * MCP Streamable HTTP 有界会话注册表 ({@code McpSessionRegistry})。
 * <p>
 * 遵循以下架构契约：
 * <ul>
 *     <li>仅在 {@code initialize} 握手签发 24 字节高熵 base64url 随机 {@code Mcp-Session-Id}</li>
 *     <li>会话表容量上限 {@value #MAX_SESSIONS}，满时按 LRU（最久未使用序号）淘汰，无空闲超时（防止静默客户端遇 404 永久失效）</li>
 *     <li>会话不是鉴权凭据（每个请求仍须通过 Bearer 鉴权），而是审计轮次、截断输出缓存与后台作业的隔离归属域</li>
 *     <li>全程使用 {@link ReentrantLock} 保护临界区，严禁 {@code synchronized} 防止虚拟线程钉死</li>
 * </ul>
 */
@Singleton
public class McpSessionRegistry {
    /**
     * 最大同时保留的活跃 MCP HTTP 会话数
     */
    public static final int MAX_SESSIONS = 128;

    /**
     * 单个 MCP HTTP 会话元数据。
     */
    public static final class McpSession {
        private final String sessionId;
        private final String protocolVersion;
        private final long createdAtMs;
        private volatile long lastAccessSeq;
        private volatile boolean initialized;

        McpSession(String sessionId, String protocolVersion, long createdAtMs, long initialSeq) {
            this.sessionId = sessionId;
            this.protocolVersion = protocolVersion;
            this.createdAtMs = createdAtMs;
            this.lastAccessSeq = initialSeq;
        }

        public String getSessionId() {
            return sessionId;
        }

        public String getProtocolVersion() {
            return protocolVersion;
        }

        public long getCreatedAtMs() {
            return createdAtMs;
        }

        public long getLastAccessSeq() {
            return lastAccessSeq;
        }

        void setLastAccessSeq(long seq) {
            this.lastAccessSeq = seq;
        }

        public boolean isInitialized() {
            return initialized;
        }

        public void markInitialized() {
            this.initialized = true;
        }
    }

    private final SecureRandom secureRandom = new SecureRandom();
    private final ReentrantLock lock = new ReentrantLock();
    private final Map<String, McpSession> sessions = new HashMap<>();
    private final AtomicLong accessSeqGen = new AtomicLong(0);
    private final int maxSessions;

    public McpSessionRegistry() {
        this(MAX_SESSIONS);
    }

    /**
     * 指定最大会话容量构造注册表（便于单元测试精确验证 LRU 淘汰边界）。
     *
     * @param maxSessions 最大会话容量（最小为 1）
     */
    public McpSessionRegistry(int maxSessions) {
        this.maxSessions = Math.max(1, maxSessions);
    }

    /**
     * 创建并注册一个新的 MCP 会话；当容量已满时淘汰最久未使用的会话。
     *
     * @param protocolVersion 协商后的 MCP 协议版本
     * @return 新建会话实例
     */
    public McpSession createSession(String protocolVersion) {
        String id = generateSessionId();
        long now = System.currentTimeMillis();
        long seq = accessSeqGen.incrementAndGet();
        McpSession session = new McpSession(id, protocolVersion, now, seq);

        lock.lock();
        try {
            if (sessions.size() >= maxSessions) {
                evictLeastRecentlyUsedLocked();
            }
            sessions.put(id, session);
            return session;
        } finally {
            lock.unlock();
        }
    }

    /**
     * 查找并刷新指定会话的最近访问序号（LRU）。
     *
     * @param sessionId 客户端携带的 {@code Mcp-Session-Id}
     * @return 匹配的会话对象，不存在或已淘汰则返回 null
     */
    public McpSession touch(String sessionId) {
        if (sessionId == null || sessionId.isBlank()) {
            return null;
        }
        lock.lock();
        try {
            McpSession session = sessions.get(sessionId.trim());
            if (session != null) {
                session.setLastAccessSeq(accessSeqGen.incrementAndGet());
            }
            return session;
        } finally {
            lock.unlock();
        }
    }

    /**
     * 删除指定会话（例如客户端发起 {@code DELETE /mcp}）。
     *
     * @param sessionId 目标会话 ID
     * @return 若会话存在并被移除返回 true
     */
    public boolean remove(String sessionId) {
        if (sessionId == null || sessionId.isBlank()) {
            return false;
        }
        lock.lock();
        try {
            return sessions.remove(sessionId.trim()) != null;
        } finally {
            lock.unlock();
        }
    }

    /**
     * 获取当前活跃会话总数。
     */
    public int size() {
        lock.lock();
        try {
            return sessions.size();
        } finally {
            lock.unlock();
        }
    }

    /**
     * 清空所有会话（用于服务停止或测试重置）。
     */
    public void clear() {
        lock.lock();
        try {
            sessions.clear();
        } finally {
            lock.unlock();
        }
    }

    private void evictLeastRecentlyUsedLocked() {
        String oldestKey = null;
        long oldestSeq = Long.MAX_VALUE;
        for (Map.Entry<String, McpSession> entry : sessions.entrySet()) {
            long seq = entry.getValue().getLastAccessSeq();
            if (seq < oldestSeq) {
                oldestSeq = seq;
                oldestKey = entry.getKey();
            }
        }
        if (oldestKey != null) {
            sessions.remove(oldestKey);
        }
    }

    private String generateSessionId() {
        byte[] bytes = new byte[24];
        secureRandom.nextBytes(bytes);
        return Base64.getUrlEncoder().withoutPadding().encodeToString(bytes);
    }
}
