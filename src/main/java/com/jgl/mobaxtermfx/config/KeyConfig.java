package com.jgl.mobaxtermfx.config;

public class KeyConfig {
    /** 密钥别名/名称，用于在列表中展示和标识 */
    private String name;
    /** 密钥在本地磁盘上的绝对路径 */
    private String path;

    public KeyConfig() {}

    public KeyConfig(String name, String path) {
        this.name = name;
        this.path = path;
    }

    public String getName() {
        return name;
    }

    public void setName(String name) {
        this.name = name;
    }

    public String getPath() {
        return path;
    }

    public void setPath(String path) {
        this.path = path;
    }

    @Override
    public String toString() {
        return name;
    }

    @com.fasterxml.jackson.annotation.JsonIgnore
    private transient javafx.beans.property.BooleanProperty selectedProperty;

    @com.fasterxml.jackson.annotation.JsonIgnore
    public javafx.beans.property.BooleanProperty selectedProperty() {
        if (selectedProperty == null) {
            selectedProperty = new javafx.beans.property.SimpleBooleanProperty(false);
        }
        return selectedProperty;
    }
}
