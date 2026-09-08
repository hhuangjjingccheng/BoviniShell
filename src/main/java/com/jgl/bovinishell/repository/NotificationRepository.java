package com.jgl.bovinishell.repository;

import com.jgl.bovinishell.model.NotificationItem;

import java.util.List;

/**
 * 系统通知仓储接口。
 * <p>
 * 负责系统全局通知的持久化存储、按需加载、动态追加与清除。
 */
public interface NotificationRepository {

    /**
     * 获取所有通知列表（按时间倒序，最新在最前）。
     *
     * @return 通知列表副本
     */
    List<NotificationItem> findAll();

    /**
     * 保存所有通知集合并持久化到本地存储。
     *
     * @param items 通知列表
     */
    void saveAll(List<NotificationItem> items);

    /**
     * 添加一条新通知，并将其持久化到本地存储中。
     *
     * @param item 新通知项
     */
    void add(NotificationItem item);

    /**
     * 清空所有通知并删除 JSON 存储中的全部数据。
     */
    void clearAll();
}
