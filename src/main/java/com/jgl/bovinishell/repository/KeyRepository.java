package com.jgl.bovinishell.repository;

import com.jgl.bovinishell.config.KeyConfig;

import java.util.List;

/**
 * SSH 密钥凭据仓储接口。
 */
public interface KeyRepository {

    /**
     * 获取所有导入/生成的密钥配置列表。
     */
    List<KeyConfig> findAll();

    /**
     * 全量持久化保存密钥配置列表。
     *
     * @param keys 密钥列表
     */
    void saveAll(List<KeyConfig> keys);

    /**
     * 添加单个密钥配置。
     *
     * @param key 密钥配置
     */
    void addKey(KeyConfig key);

    /**
     * 移除指定的密钥配置。
     *
     * @param key 密钥配置
     */
    void removeKey(KeyConfig key);
}
