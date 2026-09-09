package com.jgl.bovinishell.repository;

import java.util.List;

/**
 * 终端历史命令仓储接口。
 */
public interface HistoryRepository {

    /**
     * 读取所有命令历史列表（最新或去重后集合）。
     */
    List<String> loadHistory();

    /**
     * 追加一条执行成功的命令并自动去重与异步持久化。
     *
     * @param command 命令文本
     */
    void addHistory(String command);

    /**
     * 从历史记录中移除指定命令。
     *
     * @param command 命令文本
     */
    void removeHistory(String command);

    /**
     * 清空所有历史命令。
     */
    void clearHistory();

    /**
     * 显式触发持久化刷盘。
     */
    void saveHistory();

    /**
     * 全量保存命令历史列表。
     *
     * @param history 历史命令列表
     */
    void saveAll(List<String> history);
}
