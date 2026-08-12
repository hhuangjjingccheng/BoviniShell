package com.jgl.bovinishell.config;


import java.util.UUID;

/**
 * SSH 会话配置实体类。
 * 
 * 用于存储用户填写的 SSH 连接信息（主机、端口、用户名、密码等）。
 * 对于旧配置或新增字段的兼容性，Gson 默认天生支持忽略未知字段。
 */
public class SessionConfig {
    /** 唯一标识符 */
    private String id;
    
    /** 会话名称，用于在左侧树形列表中显示 */
    private String name;
    
    /** 目标服务器的 IP 地址或域名 */
    private String host;
    
    /** SSH 连接端口，默认为全局常量设定的 22 */
    private int port = AppConstants.DEFAULT_SSH_PORT;
    
    /** 登录用户名 */
    private String username;
    
    /** 登录密码 */
    private String password;
    
    /** 关联的密钥配置名称（对应 key_management.json 中的 keyName） */
    private String keyName;
    
    /** 会话所属的文件夹名称，默认值为 AppConstants.DEFAULT_FOLDER */
    private String folderName = AppConstants.DEFAULT_FOLDER;

    /**
     * 无参构造函数（Jackson 反序列化时必须有此构造函数）。
     * 在创建新对象时自动生成随机 UUID 作为 ID。
     */
    public SessionConfig() {
        this.id = UUID.randomUUID().toString();
    }

    // --- 下方为所有字段的 Getter 和 Setter ---

    /**
     * 获取 ID 的值。
     * 
     * @return 唯一标识符字符串
     */
    public String getId() { return id; }

    /**
     * 设置 ID 的值。
     * 
     * @param id 唯一标识符字符串
     */
    public void setId(String id) { this.id = id; }

    /**
     * 获取会话名称的值。
     * 
     * @return 会话名称字符串
     */
    public String getName() { return name; }

    /**
     * 设置会话名称的值。
     * 
     * @param name 会话名称字符串
     */
    public void setName(String name) { this.name = name; }

    /**
     * 获取主机的值。
     * 
     * @return 目标服务器的 IP 地址或域名字符串
     */
    public String getHost() { return host; }

    /**
     * 设置主机的值。
     * 
     * @param host 目标服务器的 IP 地址或域名字符串
     */
    public void setHost(String host) { this.host = host; }

    /**
     * 获取端口的值。
     * 
     * @return SSH 连接端口整型
     */
    public int getPort() { return port; }

    /**
     * 设置端口的值。
     * 
     * @param port SSH 连接端口整型
     */
    public void setPort(int port) { this.port = port; }

    /**
     * 获取用户名的值。
     * 
     * @return 登录用户名字符串
     */
    public String getUsername() { return username; }

    /**
     * 设置用户名的值。
     * 
     * @param username 登录用户名字符串
     */
    public void setUsername(String username) { this.username = username; }

    /**
     * 获取密码的值。
     * 
     * @return 登录密码字符串
     */
    public String getPassword() { return password; }

    /**
     * 设置密码的值。
     * 
     * @param password 登录密码字符串
     */
    public void setPassword(String password) { this.password = password; }

    /**
     * 获取密钥配置名称的值。
     * 
     * @return 关联的密钥配置名称字符串
     */
    public String getKeyName() { return keyName; }

    /**
     * 设置密钥配置名称的值。
     * 
     * @param keyName 关联的密钥配置名称字符串
     */
    public void setKeyName(String keyName) { this.keyName = keyName; }

    /**
     * 获取文件夹名称的值。
     * 
     * @return 会话所属的文件夹名称字符串
     */
    public String getFolderName() { return folderName; }

    /**
     * 设置文件夹名称的值。
     * 
     * @param folderName 会话所属的文件夹名称字符串
     */
    public void setFolderName(String folderName) { this.folderName = folderName; }

    /**
     * 重写 toString 方法。
     * JavaFX 的 TreeView 或 ListView 等组件默认会调用对象的 toString() 方法来显示文本。
     * 我们在这里指定：如果有名称则显示名称，没有则回退显示主机 IP。
     * 
     * @return 用于显示的字符串（名称或主机 IP）
     */
    @Override
    public String toString() {
        return name != null && !name.isEmpty() ? name : host;
    }
}
