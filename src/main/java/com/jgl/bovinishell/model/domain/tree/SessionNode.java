package com.jgl.bovinishell.model.domain.tree;

/**
 * 会话树组合节点基类 (Composite Pattern Component)。
 * <p>
 * 为文件夹组合节点 (FolderNode) 与具体会话叶子节点 (SessionLeafNode) 提供统一的树形契约。
 */
public interface SessionNode {

    /**
     * 获取节点唯一标识符
     */
    String getId();

    /**
     * 获取节点显示名称
     */
    String getName();

    /**
     * 获取父节点（根节点父节点为 null）
     */
    FolderNode getParent();

    /**
     * 设置父节点
     */
    void setParent(FolderNode parent);

    /**
     * 判断当前节点是否为文件夹容器节点
     */
    boolean isFolder();

    /**
     * 判断当前节点是否为叶子会话节点
     */
    default boolean isLeaf() {
        return !isFolder();
    }

    /**
     * 计算从根节点到当前节点的完整层级路径，如 "/Default/WebServers/Server1"
     */
    default String getPath() {
        if (getParent() == null) {
            return "/" + getName();
        }
        String parentPath = getParent().getPath();
        if ("/".equals(parentPath)) {
            return "/" + getName();
        }
        return parentPath + "/" + getName();
    }
}
