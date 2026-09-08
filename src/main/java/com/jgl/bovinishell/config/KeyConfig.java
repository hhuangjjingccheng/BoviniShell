package com.jgl.bovinishell.config;

import java.beans.PropertyChangeListener;
import java.beans.PropertyChangeSupport;
import java.util.Objects;

/**
 * 密钥配置类，用于存储 SSH 私钥的信息。
 */

public class KeyConfig {
    private transient final PropertyChangeSupport pcs = new PropertyChangeSupport(this);
    /**
     * 密钥别名/名称，用于在列表中展示和标识
     */
    private String name;
    /**
     * 密钥在本地磁盘上的绝对路径
     */
    private String path;
    /**
     * 是否被选中（UI 状态，非持久化字段）
     */
    private transient boolean selected = false;

    /**
     * 构造一个新的 KeyConfig 实例。
     */
    public KeyConfig() {
    }

    /**
     * 构造一个新的 KeyConfig 实例。
     */
    public KeyConfig(String name, String path) {
        this.name = name;
        this.path = path;
    }

    /**
     * 获取 Name 的值。
     */
    public String getName() {
        return name;
    }

    /**
     * 设置 Name 的值。
     */
    public void setName(String name) {
        String old = this.name;
        this.name = name;
        pcs.firePropertyChange("name", old, name);
    }

    /**
     * 获取 Path 的值。
     */
    public String getPath() {
        return path;
    }

    /**
     * 设置 Path 的值。
     */
    public void setPath(String path) {
        String old = this.path;
        this.path = path;
        pcs.firePropertyChange("path", old, path);
    }

    public boolean isSelected() {
        return selected;
    }

    public void setSelected(boolean selected) {
        boolean old = this.selected;
        this.selected = selected;
        pcs.firePropertyChange("selected", old, selected);
    }

    public void addPropertyChangeListener(PropertyChangeListener listener) {
        pcs.addPropertyChangeListener(listener);
    }

    public void removePropertyChangeListener(PropertyChangeListener listener) {
        pcs.removePropertyChangeListener(listener);
    }

    @Override
    public boolean equals(Object o) {
        if (this == o) return true;
        if (o == null || getClass() != o.getClass()) return false;
        KeyConfig keyConfig = (KeyConfig) o;
        return Objects.equals(name, keyConfig.name) && Objects.equals(path, keyConfig.path);
    }

    @Override
    public int hashCode() {
        return Objects.hash(name, path);
    }

    @Override
    public String toString() {
        return name;
    }
}

