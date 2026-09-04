package com.jgl.bovinishell.config;

import com.jgl.bovinishell.core.AppContext;
import com.jgl.bovinishell.repository.HistoryRepository;

import java.util.List;

/**
 * 终端命令历史管理器 (兼容门面)。
 * <p>
 * @deprecated 建议通过依赖注入直接使用 {@link HistoryRepository}，保留静态方法以确保历史代码向下兼容。
 */
@Deprecated
public final class HistoryManager {

    private static HistoryRepository getRepository() {
        return AppContext.getService(HistoryRepository.class);
    }

    private HistoryManager() {
    }

    /**
     * 从本地存储加载历史记录。
     */
    public static void loadHistory() {
        getRepository().loadHistory();
    }

    /**
     * 添加一条命令到历史记录中。
     *
     * @param command 待添加的命令文本
     */
    public static void addCommand(String command) {
        getRepository().addHistory(command);
    }

    /**
     * 从历史记录中移除指定命令。
     *
     * @param command 待移除的命令文本
     */
    public static void removeCommand(String command) {
        getRepository().removeHistory(command);
    }

    /**
     * 获取当前所有历史命令列表。
     */
    public static List<String> getHistory() {
        return getRepository().loadHistory();
    }

    /**
     * 清空所有历史命令记录。
     */
    public static void clearHistory() {
        getRepository().clearHistory();
    }
}
