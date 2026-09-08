package com.jgl.bovinishell.repository;

import java.util.List;

/**
 * 项目与会话分组仓储接口。
 * <p>
 * 对应 project_management.json 持久化文件，负责管理终端会话所归属的各类工程项目/分类名称。
 */
public interface ProjectRepository {

    /**
     * 获取所有项目/分类名称列表。若为空则至少包含默认分类。
     *
     * @return 不可变的项目名称列表
     */
    List<String> findAll();

    /**
     * 全量保存项目/分类名称列表。
     *
     * @param projects 项目名称列表
     */
    void saveAll(List<String> projects);

    /**
     * 添加新的项目/分类名称（自动去重并剔除首尾空格）。
     *
     * @param projectName 项目名称
     */
    void addProject(String projectName);

    /**
     * 重命名指定的项目/分类。
     *
     * @param oldName 旧名称
     * @param newName 新名称
     */
    void renameProject(String oldName, String newName);

    /**
     * 删除指定的项目/分类，并确保保留兜底默认分类。
     *
     * @param projectName 要删除的项目名称
     * @param fallbackProject 兜底备用项目名称（若为 null 则自动使用 default）
     */
    void deleteProject(String projectName, String fallbackProject);

    /**
     * 判断指定的项目/分类是否存在。
     *
     * @param projectName 项目名称
     * @return 是否存在
     */
    boolean exists(String projectName);

    /**
     * 重置或清空所有自定义项目分类并恢复为仅含默认分类。
     */
    void resetToDefault();
}
