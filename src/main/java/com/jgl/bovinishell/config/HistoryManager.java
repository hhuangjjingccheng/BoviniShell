package com.jgl.bovinishell.config;

import com.google.gson.reflect.TypeToken;
import com.jgl.bovinishell.core.AppExecutors;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.concurrent.CopyOnWriteArrayList;

/**
 * 终端命令历史管理器 (HistoryManager)。
 * <p>
 * 负责终端命令历史记录的内存缓存、持久化加载与存储、去重与容量控制。
 * 数据存储于本地 ~/.bovinishell/history.json 文件中。
 */
public final class HistoryManager {
    private static final Logger log = LoggerFactory.getLogger(HistoryManager.class);
    private static final String HISTORY_FILE = "history.json";
    private static final int MAX_HISTORY_SIZE = 500;

    private static final List<String> HISTORY_LIST = new CopyOnWriteArrayList<>();
    private static final Object SAVE_LOCK = new Object();
    private static volatile boolean loaded = false;

    static {
        loadHistory();
    }

    private HistoryManager() {
    }

    /**
     * 从本地存储加载历史记录。
     */
    public static synchronized void loadHistory() {
        if (loaded) {
            return;
        }
        try {
            List<String> list = LocalDataManager.loadData(
                    HISTORY_FILE,
                    null,
                    new TypeToken<List<String>>() {},
                    ArrayList::new
            );
            HISTORY_LIST.clear();
            if (list != null) {
                for (String cmd : list) {
                    if (cmd != null && !cmd.trim().isEmpty() && !HISTORY_LIST.contains(cmd.trim())) {
                        HISTORY_LIST.add(cmd.trim());
                    }
                }
            }
            loaded = true;
            log.info("Loaded {} command history records from {}", HISTORY_LIST.size(), HISTORY_FILE);
        } catch (Exception e) {
            log.warn("Failed to load command history from {}", HISTORY_FILE, e);
            loaded = true;
        }
    }

    /**
     * 添加一条命令到历史记录中。
     * <p>
     * 自动去除首尾空白、过滤空串、若已存在则移至最顶部（index 0），并限制最大记录数。
     *
     * @param command 待添加的命令文本
     */
    public static void addCommand(String command) {
        if (command == null) {
            return;
        }
        String trimmed = command.trim();
        if (trimmed.isEmpty()) {
            return;
        }

        synchronized (SAVE_LOCK) {
            // 避免重复：若存在则先移除旧项，再插入到最前面
            HISTORY_LIST.remove(trimmed);
            HISTORY_LIST.add(0, trimmed);

            // 超出容量上限则移除最旧项
            while (HISTORY_LIST.size() > MAX_HISTORY_SIZE) {
                HISTORY_LIST.remove(HISTORY_LIST.size() - 1);
            }
        }

        saveHistoryAsync();
    }

    /**
     * 获取当前所有历史命令列表（只读不可变副本，按时间从新到旧排序）。
     */
    public static List<String> getHistory() {
        return Collections.unmodifiableList(new ArrayList<>(HISTORY_LIST));
    }

    /**
     * 从历史记录中移除某条指定命令。
     */
    public static void removeCommand(String command) {
        if (command == null || command.trim().isEmpty()) {
            return;
        }
        String trimmed = command.trim();
        synchronized (SAVE_LOCK) {
            boolean removed = HISTORY_LIST.remove(trimmed);
            if (removed) {
                saveHistoryAsync();
            }
        }
    }

    /**
     * 清空所有历史命令记录并持久化到本地。
     */
    public static void clearHistory() {
        synchronized (SAVE_LOCK) {
            HISTORY_LIST.clear();
        }
        saveHistoryAsync();
    }

    /**
     * 异步保存当前历史列表到磁盘。
     */
    private static void saveHistoryAsync() {
        AppExecutors.io().execute(() -> {
            try {
                List<String> snapshot;
                synchronized (SAVE_LOCK) {
                    snapshot = new ArrayList<>(HISTORY_LIST);
                }
                LocalDataManager.saveData(HISTORY_FILE, snapshot);
            } catch (Exception e) {
                log.warn("Failed to persist command history to {}", HISTORY_FILE, e);
            }
        });
    }
}
