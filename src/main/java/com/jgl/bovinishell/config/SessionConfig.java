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
    public static final String PROTOCOL_LOCAL = "LOCAL";
    public static final String PROTOCOL_SSH = "SSH";

    /**
     * 会话所属的文件夹名称，默认值为 AppConstants.DEFAULT_FOLDER
     */
    private String folderName = AppConstants.DEFAULT_FOLDER;
    /**
     * 终端协议类型（如 SSH, LOCAL, SERIAL 等，为空时根据 host 自动判定）
     */
    private String protocol;
    /**
     * 初始工作目录（可选，本地终端或远程终端默认目录）
     */
    private String workingDirectory;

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

    public String getProtocol() {
        return protocol;
    }

    public void setProtocol(String protocol) {
        this.protocol = protocol;
    }

    public String getWorkingDirectory() {
        return workingDirectory;
    }

    public void setWorkingDirectory(String workingDirectory) {
        this.workingDirectory = workingDirectory;
    }

    public static SessionConfig createLocalSession() {
        SessionConfig config = new SessionConfig();
        config.setName("Local Terminal");
        config.setProtocol(PROTOCOL_LOCAL);
        config.setWorkingDirectory(System.getProperty("user.home"));
        return config;
    }

    /**
     * 重写 toString 方法。
     * JavaFX/Swing 树组件默认会调用对象的 toString() 方法来显示文本。
     */
    @Override
    public String toString() {
        return getDisplayName();
    }

    // --- 领域充血化方法 (Rich Domain Model Behaviors) ---

    /**
     * 获取规范的会话展示名称
     */
    public String getDisplayName() {
        if (name != null && !name.trim().isEmpty()) {
            return name.trim();
        }
        if (host != null && !host.trim().isEmpty()) {
            return host.trim();
        }
        return isLocal() ? "Local Terminal" : "Unnamed Session";
    }

    /**
     * 判断是否为本地终端会话
     */
    public boolean isLocal() {
        if (protocol != null && !protocol.isBlank()) {
            return "LOCAL".equalsIgnoreCase(protocol);
        }
        return host == null || host.trim().isEmpty();
    }

    /**
     * 判断是否为 SSH 远程会话
     */
    public boolean isSsh() {
        if (protocol != null && !protocol.isBlank()) {
            return "SSH".equalsIgnoreCase(protocol);
        }
        return host != null && !host.trim().isEmpty();
    }

    /**
     * 获取有效端口号（缺省回退至默认 22 端口）
     */
    public int getEffectivePort() {
        return (port > 0 && port <= 65535) ? port : AppConstants.DEFAULT_SSH_PORT;
    }

    /**
     * 执行领域模型自检与合法性校验
     */
    public com.jgl.bovinishell.model.domain.ValidationResult validate() {
        com.jgl.bovinishell.model.domain.ValidationResult result = new com.jgl.bovinishell.model.domain.ValidationResult();
        if (isSsh()) {
            if (host == null || host.trim().isEmpty()) {
                result.addError("Host address cannot be empty");
            }
            if (port <= 0 || port > 65535) {
                result.addError("Port must be between 1 and 65535");
            }
        }
        return result;
    }

    /**
     * 精确深拷贝（保留原有 ID）
     */
    public SessionConfig copy() {
        SessionConfig clone = new SessionConfig();
        clone.id = this.id;
        clone.name = this.name;
        clone.host = this.host;
        clone.port = this.port;
        clone.username = this.username;
        clone.password = this.password;
        clone.privateKeyPath = this.privateKeyPath;
        clone.folderName = this.folderName;
        clone.protocol = this.protocol;
        clone.workingDirectory = this.workingDirectory;
        return clone;
    }

    /**
     * 派生克隆（生成全新的 UUID，并指定新名称）
     */
    public SessionConfig cloneWithNewName(String newName) {
        SessionConfig clone = copy();
        clone.id = UUID.randomUUID().toString();
        clone.name = newName;
        return clone;
    }

    /**
     * 从另一配置批量同步属性
     */
    public void applyFrom(SessionConfig source) {
        if (source == null) {
            return;
        }
        this.name = source.name;
        this.host = source.host;
        this.port = source.port;
        this.username = source.username;
        this.password = source.password;
        this.privateKeyPath = source.privateKeyPath;
        this.folderName = source.folderName;
        this.protocol = source.protocol;
        this.workingDirectory = source.workingDirectory;
    }

    /**
     * 生成用于日志或状态展示的安全脱敏连接摘要
     */
    public String getMaskedSummary() {
        if (isLocal()) {
            return getDisplayName() + " [LOCAL]";
        }
        StringBuilder sb = new StringBuilder();
        if (username != null && !username.isBlank()) {
            sb.append(username).append("@");
        }
        sb.append(host != null && !host.isBlank() ? host : "unknown");
        sb.append(":").append(getEffectivePort());
        if (protocol != null && !protocol.isBlank()) {
            sb.append(" [").append(protocol.toUpperCase()).append("]");
        } else {
            sb.append(" [SSH]");
        }
        return sb.toString();
    }
}
