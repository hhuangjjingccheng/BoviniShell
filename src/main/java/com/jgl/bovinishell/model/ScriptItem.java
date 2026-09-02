package com.jgl.bovinishell.model;

import java.util.Objects;
import java.util.UUID;

/**
 * Shell 脚本条目数据模型 (ScriptItem)。
 * <p>
 * 用于在命令编辑器中管理和持久化存储用户自定义的 Shell 脚本与常用指令片段。
 */
public class ScriptItem {
    private String id;
    private String name;
    private String category;
    private String content;
    private long createTimeMillis;
    private long updateTimeMillis;

    public ScriptItem() {
        this.id = UUID.randomUUID().toString();
        this.category = com.jgl.bovinishell.config.AppConstants.DEFAULT_SCRIPT_CATEGORY;
        long now = System.currentTimeMillis();
        this.createTimeMillis = now;
        this.updateTimeMillis = now;
    }

    public ScriptItem(String name, String category, String content) {
        this.id = UUID.randomUUID().toString();
        this.name = name;
        this.category = category != null && !category.trim().isEmpty() ? category.trim() : com.jgl.bovinishell.config.AppConstants.DEFAULT_SCRIPT_CATEGORY;
        this.content = content != null ? content : "";
        long now = System.currentTimeMillis();
        this.createTimeMillis = now;
        this.updateTimeMillis = now;
    }

    public String getId() {
        return id;
    }

    public void setId(String id) {
        this.id = id;
    }

    public String getName() {
        return name;
    }

    public void setName(String name) {
        this.name = name;
    }

    public String getCategory() {
        return category;
    }

    public void setCategory(String category) {
        this.category = category != null && !category.trim().isEmpty() ? category.trim() : com.jgl.bovinishell.config.AppConstants.DEFAULT_SCRIPT_CATEGORY;
    }

    public String getContent() {
        return content;
    }

    public void setContent(String content) {
        this.content = content;
    }

    public long getCreateTimeMillis() {
        return createTimeMillis;
    }

    public void setCreateTimeMillis(long createTimeMillis) {
        this.createTimeMillis = createTimeMillis;
    }

    public long getUpdateTimeMillis() {
        return updateTimeMillis;
    }

    public void setUpdateTimeMillis(long updateTimeMillis) {
        this.updateTimeMillis = updateTimeMillis;
    }

    @Override
    public boolean equals(Object o) {
        if (this == o) return true;
        if (o == null || getClass() != o.getClass()) return false;
        ScriptItem that = (ScriptItem) o;
        return Objects.equals(id, that.id);
    }

    @Override
    public int hashCode() {
        return Objects.hash(id);
    }

    @Override
    public String toString() {
        return name != null ? name : "";
    }
}
