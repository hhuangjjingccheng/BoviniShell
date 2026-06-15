package com.jgl.mobaxtermfx.config;
import javafx.beans.property.BooleanProperty;
import javafx.beans.property.SimpleBooleanProperty;


/**
 * 密钥配置类，用于存储 SSH 私钥的信息。
 */
public class KeyConfig {
    /** 密钥别名/名称，用于在列表中展示和标识 */
    private String name;
    /** 密钥在本地磁盘上的绝对路径 */
    private String path;

    /**
     * 构造一个新的 KeyConfig 实例。*/
    public KeyConfig() {}

    /**
     * 构造一个新的 KeyConfig 实例。*/
    public KeyConfig(String name, String path) {
        this.name = name;
        this.path = path;
    }

    /**
     * 获取 Name 的值。*/
    public String getName() {
        return name;
    }

    /**
     * 设置 Name 的值。*/
    public void setName(String name) {
        this.name = name;
    }

    /**
     * 获取 Path 的值。*/
    public String getPath() {
        return path;
    }

    /**
     * 设置 Path 的值。*/
    public void setPath(String path) {
        this.path = path;
    }

    @Override
    public String toString() {
        return name;
    }

    @com.fasterxml.jackson.annotation.JsonIgnore
    /**
     * 表示 selectedProperty 的字段。
     */
    private transient BooleanProperty selectedProperty;

    @com.fasterxml.jackson.annotation.JsonIgnore
    /**
     * 获取表示该项是否被选中的布尔属性。
     * @return 选中状态属性
     */
    public BooleanProperty selectedProperty() {
        if (selectedProperty == null) {
            selectedProperty = new SimpleBooleanProperty(false);
        }
        return selectedProperty;
    }
}
