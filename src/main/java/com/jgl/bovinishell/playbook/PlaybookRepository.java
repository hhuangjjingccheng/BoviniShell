package com.jgl.bovinishell.playbook;

import java.util.List;
import java.util.Optional;

/**
 * 运维剧本持久化仓储接口。
 */
public interface PlaybookRepository {

    /**
     * 获取全部存储的剧本列表。
     *
     * @return 剧本列表
     */
    List<Playbook> getAll();

    /**
     * 按 ID 检索剧本。
     *
     * @param id 剧本唯一标识
     * @return 剧本 Optional 包装
     */
    Optional<Playbook> getById(String id);

    /**
     * 保存或更新剧本。
     *
     * @param playbook 剧本实体
     */
    void save(Playbook playbook);

    /**
     * 按 ID 删除剧本。
     *
     * @param id 剧本唯一标识
     * @return 若删除成功返回 true
     */
    boolean delete(String id);

    /**
     * 从磁盘重新加载剧本数据（供云同步/Git 拉取完成后实时刷新内存缓存）。
     */
    default void reload() {
    }
}
