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

    /**
     * 无参构造函数。
     */
    public KeyConfig() {}

    /**
     * 带有密钥名称和字符内容的构造函数。
     *
     * @param keyName 密钥名称
     * @param key 密钥内容
     */
    public KeyConfig(String keyName, String key) {
        this.keyName = keyName;
        this.key = key;
    }

    /**
     * 带有所有字段的构造函数。
     *
     * @param keyName 密钥名称
     * @param keyPath 密钥文件路径
     * @param key 密钥内容
     */
    public KeyConfig(String keyName, String keyPath, String key) {
        this.keyName = keyName;
        this.keyPath = keyPath;
        this.key = key;
    }

    /**
     * 获取密钥名称。
     *
     * @return 密钥名称字符串，如果为空则返回空字符串
     */
    public String getKeyName() {
        return keyName != null ? keyName : "";
    }

    /**
     * 设置密钥名称。
     *
     * @param keyName 密钥名称
     */
    public void setKeyName(String keyName) {
        this.keyName = keyName;
    }

    /**
     * 获取密钥路径。如果路径为空但内容是有效路径格式，则将内容作为路径返回。
     *
     * @return 密钥路径字符串，如果为空则返回空字符串
     */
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

    /**
     * 设置密钥路径。
     *
     * @param keyPath 密钥文件路径
     */
    public void setKeyPath(String keyPath) {
        this.keyPath = keyPath;
    }

    /**
     * 获取密钥内容。
     *
     * @return 密钥内容字符串，如果为空则返回空字符串
     */
    public String getKey() {
        return key != null ? key : "";
    }

    /**
     * 设置密钥内容。
     *
     * @param key 密钥内容
     */
    public void setKey(String key) {
        this.key = key;
    }

    // 常用的辅助 Getter 和 Setter 方法

    /**
     * 获取密钥名称（辅助方法）。
     *
     * @return 密钥名称字符串
     */
    public String getName() {
        return getKeyName();
    }

    /**
     * 设置密钥名称（辅助方法）。
     *
     * @param name 密钥名称
     */
    public void setName(String name) {
        this.keyName = name;
    }

    /**
     * 获取 IP，实际上获取的是密钥名称。
     *
     * @return 密钥名称字符串
     */
    public String getIp() {
        return getKeyName();
    }

    /**
     * 设置 IP，实际上设置的是密钥名称。
     *
     * @param ip 密钥名称
     */
    public void setIp(String ip) {
        this.keyName = ip;
    }

    /**
     * 获取路径（辅助方法）。
     *
     * @return 密钥路径字符串
     */
    public String getPath() {
        return getKeyPath();
    }

    /**
     * 设置路径（辅助方法）。
     *
     * @param path 密钥文件路径
     */
    public void setPath(String path) {
        this.keyPath = path;
    }

    /**
     * 重写 toString 方法以显示密钥名称。
     *
     * @return 密钥名称字符串
     */
    @Override
    public String toString() {
        return getKeyName();
    }

    private transient BooleanProperty selectedProperty;

    /**
     * 获取用于数据绑定的选中属性。
     *
     * @return 选中状态的布尔属性
     */
    public BooleanProperty selectedProperty() {
        if (selectedProperty == null) {
            selectedProperty = new SimpleBooleanProperty(false);
        }
        return selectedProperty;
    }
}
