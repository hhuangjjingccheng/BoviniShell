package com.jgl.bovinishell.repository.impl;

import com.google.gson.reflect.TypeToken;
import com.google.inject.Inject;
import com.google.inject.Singleton;
import com.jgl.bovinishell.config.AppConstants;
import com.jgl.bovinishell.infrastructure.storage.DataStorageService;
import com.jgl.bovinishell.mcp.security.McpAuditRecord;
import com.jgl.bovinishell.repository.McpAuditRepository;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.concurrent.locks.ReentrantLock;

/**
 * 基于本地 JSON 文件 ({@code mcp.json}) 的 MCP 工具调用审计记录仓储实现。
 * <p>
 * 持久化路径位于应用数据根目录 ({@code APP_DATA_DIR/mcp.json})，采用原子写盘保证应用关闭重启后完整恢复调用记录；
 * 单元测试环境下由 {@link DataStorageService} 自动隔离至沙箱目录，不污染真机数据。
 */
@Singleton
public class JsonMcpAuditRepository implements McpAuditRepository {
    private static final Logger log = LoggerFactory.getLogger(JsonMcpAuditRepository.class);

    private final DataStorageService storageService;
    private final List<McpAuditRecord> cache = new ArrayList<>();
    private final ReentrantLock ioLock = new ReentrantLock();
    private volatile boolean loaded = false;

    @Inject
    public JsonMcpAuditRepository(DataStorageService storageService) {
        this.storageService = storageService;
    }

    private void ensureLoaded() {
        if (loaded) {
            return;
        }
        ioLock.lock();
        try {
            if (loaded) {
                return;
            }
            List<McpAuditRecord> list = storageService.loadData(
                    AppConstants.MCP_AUDIT_FILENAME,
                    null,
                    new TypeToken<List<McpAuditRecord>>() {},
                    ArrayList::new
            );
            cache.clear();
            if (list != null) {
                for (McpAuditRecord item : list) {
                    if (item != null) {
                        cache.add(item);
                    }
                }
                trimToMaxLocked();
            }
            loaded = true;
            log.info("Loaded {} MCP audit records from {}", cache.size(), AppConstants.MCP_AUDIT_FILENAME);
        } catch (Exception e) {
            log.warn("Failed to load MCP audit records from {}: {}", AppConstants.MCP_AUDIT_FILENAME, e.getMessage());
            loaded = true;
        } finally {
            ioLock.unlock();
        }
    }

    @Override
    public List<McpAuditRecord> findAll() {
        ensureLoaded();
        ioLock.lock();
        try {
            return new ArrayList<>(cache);
        } finally {
            ioLock.unlock();
        }
    }

    @Override
    public void saveAll(List<McpAuditRecord> records) {
        ensureLoaded();
        ioLock.lock();
        try {
            cache.clear();
            if (records != null) {
                for (McpAuditRecord item : records) {
                    if (item != null) {
                        cache.add(item);
                    }
                }
                trimToMaxLocked();
            }
            persistLocked();
        } finally {
            ioLock.unlock();
        }
    }

    @Override
    public void add(McpAuditRecord record) {
        if (record == null) {
            return;
        }
        ensureLoaded();
        ioLock.lock();
        try {
            cache.add(0, record);
            trimToMaxLocked();
            persistLocked();
        } finally {
            ioLock.unlock();
        }
    }

    @Override
    public void upsertByTurnId(McpAuditRecord record) {
        if (record == null) {
            return;
        }
        ensureLoaded();
        ioLock.lock();
        try {
            String turnId = record.turnId();
            if (turnId != null && !turnId.isBlank()) {
                for (int i = 0; i < cache.size(); i++) {
                    McpAuditRecord existing = cache.get(i);
                    if (existing != null && turnId.equals(existing.turnId())) {
                        cache.remove(i);
                        break;
                    }
                }
            }
            cache.add(0, record);
            trimToMaxLocked();
            persistLocked();
        } finally {
            ioLock.unlock();
        }
    }

    @Override
    public void clearAll() {
        ensureLoaded();
        ioLock.lock();
        try {
            cache.clear();
            persistLocked();
        } finally {
            ioLock.unlock();
        }
    }

    private void trimToMaxLocked() {
        while (cache.size() > AppConstants.MCP_AUDIT_LOG_MAX_SIZE) {
            cache.remove(cache.size() - 1);
        }
    }

    private void persistLocked() {
        try {
            storageService.saveData(AppConstants.MCP_AUDIT_FILENAME,
                    cache.isEmpty() ? Collections.emptyList() : new ArrayList<>(cache));
        } catch (Exception e) {
            log.warn("Failed to persist MCP audit records to {}: {}", AppConstants.MCP_AUDIT_FILENAME, e.getMessage());
        }
    }
}
