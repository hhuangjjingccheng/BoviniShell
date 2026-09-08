package com.jgl.bovinishell.config;

import com.jgl.bovinishell.core.AppContext;
import com.jgl.bovinishell.repository.ProjectRepository;

import java.util.List;

/**
 * 项目与分类管理器 (兼容门面)。
 * <p>
 * @deprecated 建议通过依赖注入直接使用 {@link ProjectRepository}，保留静态方法以确保代码向下兼容。
 */
@Deprecated
public final class ProjectManager {

    private static ProjectRepository getRepository() {
        return AppContext.getService(ProjectRepository.class);
    }

    private ProjectManager() {
    }

    /**
     * 获取所有项目/分类列表。
     */
    public static List<String> getProjects() {
        return getRepository().findAll();
    }

    /**
     * 保存所有项目/分类列表。
     */
    public static void saveProjects(List<String> projects) {
        getRepository().saveAll(projects);
    }

    /**
     * 添加新的项目/分类。
     */
    public static void addProject(String projectName) {
        getRepository().addProject(projectName);
    }

    /**
     * 重命名项目/分类。
     */
    public static void renameProject(String oldName, String newName) {
        getRepository().renameProject(oldName, newName);
    }

    /**
     * 删除项目/分类。
     */
    public static void deleteProject(String projectName, String fallbackProject) {
        getRepository().deleteProject(projectName, fallbackProject);
    }

    /**
     * 判断项目/分类是否存在。
     */
    public static boolean exists(String projectName) {
        return getRepository().exists(projectName);
    }
}
