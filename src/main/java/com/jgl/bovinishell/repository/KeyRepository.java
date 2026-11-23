package com.jgl.bovinishell.repository;

import com.jgl.bovinishell.config.KeyConfig;

import java.util.List;
import java.util.Optional;

/**
 * SSH 密钥凭据仓储接口。
 */
public interface KeyRepository {

    /**
     * 获取所有导入/生成的密钥配置列表。
     */
    List<KeyConfig> findAll();

    /**
     * 根据密钥别名查找密钥配置。
     *
     * @param name 密钥名称
     * @return 匹配的密钥配置，若不存在则为 empty
     */
    Optional<KeyConfig> findByName(String name);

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

    /**
     * 根据密钥名称或路径移除密钥配置。
     *
     * @param nameOrPath 密钥名称或路径
     */
    void removeKeyByNameOrPath(String nameOrPath);

    /**
     * 清空所有密钥配置。
     */
    void clearAll();

}
