package com.jgl.bovinishell.config;

import java.util.UUID;

/**
 * SSH 会话配置实体类。
 * 用于存储用户填写的 SSH 连接信息（主机、端口、用户名、密码等）。
 * 对于旧配置或新增字段的兼容性，Gson 默认天生支持忽略未知字段。
 */

public class SessionConfig {
    /**
     * 唯一标识符
     */
    private String id;
    /**
     * 会话名称，用于在左侧树形列表中显示
     */
    private String name;
    /**
     * 目标服务器的 IP 地址或域名
     */
    private String host;
    /**
     * SSH 连接端口，默认为全局常量设定的 22
     */
    private int port = AppConstants.DEFAULT_SSH_PORT;
    /**
     * 登录用户名
     */
    private String username;
    /**
     * 登录密码
     */
    private String password;
    /**
     * 私钥文件路径（如为空则使用密码登录）
     */
    private String privateKeyPath;
    /**
     * 会话所属的文件夹名称，默认值为 AppConstants.DEFAULT_FOLDER
     */
    private String folderName = AppConstants.DEFAULT_FOLDER;

    /**
     * 无参构造函数（Jackson 反序列化时必须有此构造函数）。
     * 在创建新对象时自动生成随机 UUID 作为 ID。
     */
    public SessionConfig() {
        this.id = UUID.randomUUID().toString();
    }
    // --- 下方为所有字段的 Getters 和 Setters ---

    /**
     * 获取 Id 的值。
     */
    public String getId() {
        return id;
    }

    public void setId(String id) {
        this.id = id;
    }

    /**
     * 获取 Name 的值。
     */
    public String getName() {
        return name;
    }

    public void setName(String name) {
        this.name = name;
    }

    /**
     * 获取 Host 的值。
     */
    public String getHost() {
        return host;
    }

    public void setHost(String host) {
        this.host = host;
    }

    /**
     * 获取 Port 的值。
     */
    public int getPort() {
        return port;
    }

    public void setPort(int port) {
        this.port = port;
    }

    /**
     * 获取 Username 的值。
     */
    public String getUsername() {
        return username;
    }

    public void setUsername(String username) {
        this.username = username;
    }

    /**
     * 获取 Password 的值。
     */
    public String getPassword() {
        return password;
    }

    public void setPassword(String password) {
        this.password = password;
    }

    /**
     * 获取 PrivateKeyPath 的值。
     */
    public String getPrivateKeyPath() {
        return privateKeyPath;
    }

    public void setPrivateKeyPath(String privateKeyPath) {
        this.privateKeyPath = privateKeyPath;
    }

    /**
     * 获取 FolderName 的值。
     */
    public String getFolderName() {
        return folderName;
    }

    public void setFolderName(String folderName) {
        this.folderName = folderName;
    }

    /**
     * 重写 toString 方法。
     * JavaFX 的 TreeView 或 ListView 等组件默认会调用对象的 toString() 方法来显示文本。
     * 我们在这里指定：如果有名称则显示名称，没有则回退显示主机 IP。
     */
    @Override
    public String toString() {
        return name != null && !name.isEmpty() ? name : host;
    }
}
