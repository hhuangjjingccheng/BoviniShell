package com.jgl.bovinishell.repository;

import com.jgl.bovinishell.model.ScriptItem;

import java.util.List;

/**
 * 常用 Shell 脚本与指令片段仓储接口。
 */
public interface ScriptRepository {

    /**
     * 获取所有脚本条目列表。若首次加载且无配置，则自动初始化预设脚本。
     */
    List<ScriptItem> findAll();

    /**
     * 全量保存脚本条目列表。
     *
     * @param scripts 脚本列表
     */
    void saveAll(List<ScriptItem> scripts);

    /**
     * 获取当前所有去重后的分类名称列表。
     */
    List<String> getCategories();
}
