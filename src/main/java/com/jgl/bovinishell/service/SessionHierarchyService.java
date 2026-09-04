package com.jgl.bovinishell.service;

import com.jgl.bovinishell.config.SessionConfig;
import com.jgl.bovinishell.model.domain.ValidationResult;
import com.jgl.bovinishell.model.domain.tree.FolderNode;

import java.util.List;

/**
 * 会话层级与分组领域服务接口。
 * <p>
 * 统一管理会话组合树构建、分类维护、级联重命名与删除迁移。
 */
public interface SessionHierarchyService {

    /**
     * 构建完整的会话组合对象树
     */
    FolderNode buildRootTree();

    /**
     * 获取所有可用分类/文件夹名称列表
     */
    List<String> getFolderNames();

    /**
     * 新增分类
     */
    void addFolder(String folderName);

    /**
     * 重命名分类，并自动级联更新归属于该分类的所有会话配置并持久化
     *
     * @param oldName 旧分类名称
     * @param newName 新分类名称
     */
    void renameFolder(String oldName, String newName);

    /**
     * 删除分类，并将其下的所有会话平滑迁移至回退分类
     *
     * @param folderName     要删除的分类名称
     * @param fallbackFolder 迁移目标分类（若为空则回退至默认分类）
     */
    void deleteFolder(String folderName, String fallbackFolder);

    /**
     * 一键深拷贝克隆指定会话
     *
     * @param sessionId 原会话 ID
     * @param newName   新会话名称
     * @return 新生成的克隆会话配置
     */
    SessionConfig duplicateSession(String sessionId, String newName);

    /**
     * 移动会话到指定分类
     *
     * @param sessionId    会话 ID
     * @param targetFolder 目标分类名称
     */
    void moveSession(String sessionId, String targetFolder);

    /**
     * 校验会话配置合法性
     */
    ValidationResult validateSession(SessionConfig session);
}
