package com.jgl.bovinishell.repository.impl;

import com.google.gson.reflect.TypeToken;
import com.google.inject.Inject;
import com.google.inject.Singleton;
import com.jgl.bovinishell.core.AppExecutors;
import com.jgl.bovinishell.infrastructure.storage.DataStorageService;
import com.jgl.bovinishell.repository.HistoryRepository;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.concurrent.CopyOnWriteArrayList;

/**
 * 基于 JSON 文件与内存缓存的命令历史仓储实现。
 */
@Singleton
public class JsonHistoryRepository implements HistoryRepository {
    private static final Logger log = LoggerFactory.getLogger(JsonHistoryRepository.class);
    private static final String HISTORY_FILE = "history.json";
    private static final int MAX_HISTORY_SIZE = 500;

    private final DataStorageService storageService;
    private final List<String> historyList = new CopyOnWriteArrayList<>();
    private final Object saveLock = new Object();
    private volatile boolean loaded = false;

    @Inject
    public JsonHistoryRepository(DataStorageService storageService) {
        this.storageService = storageService;
        ensureLoaded();
    }

    private synchronized void ensureLoaded() {
        if (loaded) {
            return;
        }
        try {
            List<String> list = storageService.loadData(
                    HISTORY_FILE,
                    null,
                    new TypeToken<List<String>>() {},
                    ArrayList::new
            );
            historyList.clear();
            if (list != null) {
                for (String cmd : list) {
                    if (cmd != null && !cmd.trim().isEmpty() && !historyList.contains(cmd.trim())) {
                        historyList.add(cmd.trim());
                    }
                }
            }
            loaded = true;
            log.info("Loaded {} command history records from {}", historyList.size(), HISTORY_FILE);
        } catch (Exception e) {
            log.warn("Failed to load command history from {}", HISTORY_FILE, e);
            loaded = true;
        }
    }

    @Override
    public List<String> loadHistory() {
        ensureLoaded();
        return Collections.unmodifiableList(new ArrayList<>(historyList));
    }

    @Override
    public void addHistory(String command) {
        if (command == null) {
            return;
        }
        String trimmed = command.trim();
        if (trimmed.isEmpty()) {
            return;
        }

        ensureLoaded();
        synchronized (saveLock) {
            historyList.remove(trimmed);
            historyList.add(0, trimmed);
            while (historyList.size() > MAX_HISTORY_SIZE) {
                historyList.remove(historyList.size() - 1);
            }
        }
        saveHistoryAsync();
    }

    @Override
    public void removeHistory(String command) {
        if (command == null || command.trim().isEmpty()) {
            return;
        }
        String trimmed = command.trim();
        ensureLoaded();
        synchronized (saveLock) {
            boolean removed = historyList.remove(trimmed);
            if (removed) {
                saveHistoryAsync();
            }
        }
    }

    @Override
    public void clearHistory() {
        ensureLoaded();
        synchronized (saveLock) {
            historyList.clear();
        }
        saveHistoryAsync();
    }

    @Override
    public void saveHistory() {
        ensureLoaded();
        List<String> snapshot;
        synchronized (saveLock) {
            snapshot = new ArrayList<>(historyList);
        }
        storageService.saveData(HISTORY_FILE, snapshot);
    }

    private void saveHistoryAsync() {
        AppExecutors.io().execute(() -> {
            try {
                saveHistory();
            } catch (Exception e) {
                log.warn("Failed to asynchronously persist command history", e);
            }
        });
    }
}
