package com.jgl.bovinishell.repository;

import com.jgl.bovinishell.model.CommandCategory;
import com.jgl.bovinishell.model.CommandItem;

import java.util.List;
import java.util.Optional;

/**
 * 命令分类与快速指令仓储接口。
 * <p>
 * 负责底层 command_management.json 的加载与持久化，向领域及 UI 层提供统一的分类与命令管理抽象。
 */
public interface CommandRepository {

    /**
     * 加载全部命令分类列表（包含其下所有命令）。
     *
     * @return 分类列表
     */
    List<CommandCategory> findAll();

    /**
     * 全量持久化保存命令分类列表。
     *
     * @param categories 分类列表
     */
    void saveAll(List<CommandCategory> categories);

    /**
     * 获取全部去重后的分类名称列表。
     *
     * @return 分类名称列表
     */
    List<String> getCategoryNames();

    /**
     * 根据分类名称查询分类实体。
     *
     * @param categoryName 分类名称
     * @return 分类实体（若存在）
     */
    Optional<CommandCategory> findCategoryByName(String categoryName);

    /**
     * 根据分类名称获取该分类下的命令列表。
     *
     * @param categoryName 分类名称
     * @return 命令列表
     */
    List<CommandItem> findCommandsByCategory(String categoryName);

    /**
     * 添加或更新指定分类下的命令项。
     *
     * @param categoryName 分类名称
     * @param commandItem  命令项
     */
    void saveOrUpdateCommand(String categoryName, CommandItem commandItem);

    /**
     * 从指定分类中删除指定名称的命令。
     *
     * @param categoryName 分类名称
     * @param commandName  命令名称
     */
    void deleteCommand(String categoryName, String commandName);

    /**
     * 添加新分类。
     *
     * @param categoryName 分类名称
     */
    void addCategory(String categoryName);

    /**
     * 重命名分类。
     *
     * @param oldName 旧分类名称
     * @param newName 新分类名称
     */
    void renameCategory(String oldName, String newName);

    /**
     * 删除指定分类（及其下所有命令）。
     *
     * @param categoryName 分类名称
     */
    void deleteCategory(String categoryName);
}
