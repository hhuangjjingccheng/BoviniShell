package com.jgl.bovinishell.model.domain.tree;

import com.jgl.bovinishell.config.SessionConfig;

import java.util.Objects;

/**
 * 终端会话叶子节点 (Composite Pattern - Leaf)。
 * <p>
 * 封装具体的 SessionConfig 领域实体，挂载于 FolderNode 下。
 */
public class SessionLeafNode implements SessionNode {
    private final SessionConfig config;
    private FolderNode parent;

    public SessionLeafNode(SessionConfig config) {
        this.config = Objects.requireNonNull(config, "SessionConfig cannot be null");
    }

    @Override
    public String getId() {
        return config.getId();
    }

    @Override
    public String getName() {
        return config.getDisplayName();
    }

    @Override
    public FolderNode getParent() {
        return parent;
    }

    @Override
    public void setParent(FolderNode parent) {
        this.parent = parent;
        if (parent != null) {
            this.config.setFolderName(parent.getName());
        }
    }

    @Override
    public boolean isFolder() {
        return false;
    }

    public SessionConfig getConfig() {
        return config;
    }

    @Override
    public String toString() {
        return config.getDisplayName();
    }
}
