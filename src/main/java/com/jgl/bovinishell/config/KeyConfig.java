package com.jgl.bovinishell.config;

import com.google.gson.annotations.SerializedName;
import javafx.beans.property.BooleanProperty;
import javafx.beans.property.SimpleBooleanProperty;

import java.io.File;

/**
 * 密钥配置类，用于存储 SSH 密钥信息（包含密钥名称 keyName、本地密钥路径 keyPath 与私钥字符内容 key）。
 */
public class KeyConfig {

    @SerializedName(value = "keyName", alternate = {"name", "ip"})
    private String keyName;

    @SerializedName(value = "keyPath", alternate = {"path", "privateKeyPath"})
    private String keyPath;

    @SerializedName(value = "key", alternate = {"content", "privateKeyContent"})
    private String key;

    public KeyConfig() {}

    public KeyConfig(String keyName, String key) {
        this.keyName = keyName;
        this.key = key;
    }

    public KeyConfig(String keyName, String keyPath, String key) {
        this.keyName = keyName;
        this.keyPath = keyPath;
        this.key = key;
    }

    public String getKeyName() {
        return keyName != null ? keyName : "";
    }

    public void setKeyName(String keyName) {
        this.keyName = keyName;
    }

    public String getKeyPath() {
        if (keyPath != null && !keyPath.trim().isEmpty()) {
            return keyPath;
        }
        // 如果 keyPath 为空但 key 本身为有效的本地文件路径，回退作为 keyPath 显示
        if (key != null && (key.startsWith("/") || key.startsWith("C:\\") || key.endsWith(".pem") || key.endsWith(".pub"))) {
            return key;
        }
        return "";
    }

    public void setKeyPath(String keyPath) {
        this.keyPath = keyPath;
    }

    public String getKey() {
        return key != null ? key : "";
    }

    public void setKey(String key) {
        this.key = key;
    }

    // 常用辅助 Getter / Setter
    public String getName() {
        return getKeyName();
    }

    public void setName(String name) {
        this.keyName = name;
    }

    public String getIp() {
        return getKeyName();
    }

    public void setIp(String ip) {
        this.keyName = ip;
    }

    public String getPath() {
        return getKeyPath();
    }

    public void setPath(String path) {
        this.keyPath = path;
    }

    @Override
    public String toString() {
        return getKeyName();
    }

    private transient BooleanProperty selectedProperty;

    public BooleanProperty selectedProperty() {
        if (selectedProperty == null) {
            selectedProperty = new SimpleBooleanProperty(false);
        }
        return selectedProperty;
    }
}
