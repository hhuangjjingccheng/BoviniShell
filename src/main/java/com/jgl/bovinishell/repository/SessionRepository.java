package com.jgl.bovinishell.repository;

import com.jgl.bovinishell.config.SessionConfig;

import java.util.List;
import java.util.Optional;

/**
 * 终端会话配置仓储接口。
 */
public interface SessionRepository {

    /**
     * 获取所有保存的会话配置列表。
     */
    List<SessionConfig> findAll();

    /**
     * 全量保存会话配置列表。
     *
     * @param sessions 会话配置列表
     */
    void saveAll(List<SessionConfig> sessions);

    /**
     * 根据会话 ID 查询指定会话配置。
     *
     * @param id 会话 ID
     * @return Optional 包装的会话配置
     */
    Optional<SessionConfig> findById(String id);

    /**
     * 根据会话名称查询会话配置。
     *
     * @param name 会话名称
     * @return Optional 包装的会话配置
     */
    Optional<SessionConfig> findByName(String name);

    /**
     * 新增或更新单个会话配置。
     *
     * @param session 会话配置
     */
    void save(SessionConfig session);

    /**
     * 根据会话 ID 删除会话配置。
     *
     * @param id 会话 ID
     */
    void deleteById(String id);
}
