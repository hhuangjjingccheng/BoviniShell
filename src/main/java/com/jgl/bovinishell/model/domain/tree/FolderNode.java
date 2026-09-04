package com.jgl.bovinishell.model.domain.tree;

import com.jgl.bovinishell.config.SessionConfig;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Objects;
import java.util.Optional;

/**
 * 会话分类/文件夹节点 (Composite Pattern - Composite)。
 * <p>
 * 容器节点，支持嵌套子文件夹与子会话叶子节点。
 */
public class FolderNode implements SessionNode {
    private final String id;
    private String name;
    private FolderNode parent;
    private final List<SessionNode> children = new ArrayList<>();

    public FolderNode(String id, String name) {
        this.id = Objects.requireNonNull(id, "Folder ID cannot be null");
        this.name = Objects.requireNonNull(name, "Folder name cannot be null");
    }

    public FolderNode(String name) {
        this(name, name);
    }

    @Override
    public String getId() {
        return id;
    }

    @Override
    public String getName() {
        return name;
    }

    public void setName(String name) {
        this.name = Objects.requireNonNull(name, "Folder name cannot be null");
    }

    @Override
    public FolderNode getParent() {
        return parent;
    }

    @Override
    public void setParent(FolderNode parent) {
        this.parent = parent;
    }

    @Override
    public boolean isFolder() {
        return true;
    }

    public List<SessionNode> getChildren() {
        return Collections.unmodifiableList(children);
    }

    public void addChild(SessionNode child) {
        if (child != null && !children.contains(child)) {
            child.setParent(this);
            children.add(child);
        }
    }

    public boolean removeChild(SessionNode child) {
        if (child != null && children.remove(child)) {
            child.setParent(null);
            return true;
        }
        return false;
    }

    public void removeChildById(String childId) {
        if (childId == null) return;
        children.removeIf(node -> {
            if (childId.equals(node.getId())) {
                node.setParent(null);
                return true;
            }
            return false;
        });
    }

    public Optional<SessionNode> findChildById(String childId) {
        if (childId == null) return Optional.empty();
        for (SessionNode child : children) {
            if (childId.equals(child.getId())) {
                return Optional.of(child);
            }
            if (child instanceof FolderNode subFolder) {
                Optional<SessionNode> found = subFolder.findChildById(childId);
                if (found.isPresent()) {
                    return found;
                }
            }
        }
        return Optional.empty();
    }

    public Optional<SessionNode> findChildByName(String childName) {
        if (childName == null) return Optional.empty();
        for (SessionNode child : children) {
            if (childName.equals(child.getName())) {
                return Optional.of(child);
            }
        }
        return Optional.empty();
    }

    public List<SessionConfig> getAllSessions() {
        List<SessionConfig> result = new ArrayList<>();
        collectSessionsRecursive(this, result);
        return result;
    }

    private static void collectSessionsRecursive(FolderNode folder, List<SessionConfig> sink) {
        for (SessionNode child : folder.getChildren()) {
            if (child instanceof SessionLeafNode leaf) {
                sink.add(leaf.getConfig());
            } else if (child instanceof FolderNode sub) {
                collectSessionsRecursive(sub, sink);
            }
        }
    }

    public int getDirectSessionCount() {
        int count = 0;
        for (SessionNode child : children) {
            if (child.isLeaf()) count++;
        }
        return count;
    }

    public void clear() {
        for (SessionNode child : children) {
            child.setParent(null);
        }
        children.clear();
    }

    @Override
    public String toString() {
        return name;
    }
}
