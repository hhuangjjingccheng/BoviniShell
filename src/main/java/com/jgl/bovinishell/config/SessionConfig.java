package com.jgl.bovinishell.config;

import com.google.gson.TypeAdapter;
import com.google.gson.annotations.JsonAdapter;
import com.google.gson.stream.JsonReader;
import com.google.gson.stream.JsonToken;
import com.google.gson.stream.JsonWriter;
import com.jgl.bovinishell.model.domain.ValidationResult;
import com.jgl.bovinishell.utils.PasswordCrypto;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.io.IOException;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

/**
 * SSH 会话配置实体类。
 * 用于存储用户填写的 SSH 连接信息（主机、端口、用户名、密码等）。
 * 对于旧配置或新增字段的兼容性，Gson 默认天生支持忽略未知字段。
 */

public class SessionConfig {
    private static final Logger log = LoggerFactory.getLogger(SessionConfig.class);
    /**
     * 唯一标识符
     */
    private String id;
    /**
     * 会话名称，用于在左侧树形列表中显示
     */
    private String name;
    /**
     * 目标服务器的 IP 地址或域名（支持明文与 ENC(...) 密文存储）
     */
    private String host;
    /**
     * SSH 连接端口，默认为全局常量设定的 22。
     * 支持纯数值 (22) 或密文字符串 (ENC(...)) 透明序列化与反序列化。
     */
    @JsonAdapter(SessionPortTypeAdapter.class)
    private String port = String.valueOf(AppConstants.DEFAULT_SSH_PORT);
    /**
     * 登录用户名（支持明文与 ENC(...) 密文存储）
     */
    private String username;
    /**
     * 登录密码（支持明文与 ENC(...) 密文存储）
     */
    private String password;
    /**
     * 私钥文件路径（如为空则使用密码登录）
     */
    private String privateKeyPath;
    /**
     * 私钥解锁口令（Passphrase，可选；支持明文与 ENC(...) 密文存储，落盘自动加密）
     */
    private String privateKeyPassphrase;
    public static final String PROTOCOL_LOCAL = "LOCAL";
    public static final String PROTOCOL_SSH = "SSH";
    public static final String PROTOCOL_DOCKER = "DOCKER";
    public static final String PROTOCOL_K8S = "K8S";
    public static final String PROTOCOL_SERIAL = "SERIAL";
    public static final String PROTOCOL_VNC = "VNC";
    public static final String PROTOCOL_RDP = "RDP";

    /**
     * 会话所属的文件夹名称，默认值为 AppConstants.DEFAULT_FOLDER
     */
    private String folderName = AppConstants.DEFAULT_FOLDER;
    /**
     * 终端协议类型（如 SSH, LOCAL, DOCKER, K8S 等，为空时根据 host 自动判定）
     */
    private String protocol;
    /**
     * 初始工作目录（可选，本地终端或远程终端默认目录）
     */
    private String workingDirectory;
    /**
     * 容器直连目标容器名称或哈希 ID (Docker / K8s Container)
     */
    private String containerId = "";
    /**
     * Kubernetes 命名空间（默认 default）
     */
    private String k8sNamespace = "default";
    /**
     * Kubernetes 目标 Pod 名称
     */
    private String k8sPodName = "";
    /**
     * 容器交互式 Shell 路径（如 /bin/sh、/bin/bash 等）
     */
    private String containerShell = AppConstants.DEFAULT_CONTAINER_SHELL;
    /**
     * 跳板机（ProxyJump / 堡垒机）关联的会话配置 ID，为空或空白时表示直连
     */
    private String jumpSessionId;
    /**
     * 关联的 SSH 端口转发隧道规则列表（支持 -L 本地转发、-R 远程转发、-D 动态 SOCKS5 代理）
     */
    private List<PortForwardRule> portForwardRules = new ArrayList<>();
    /**
     * 会话所属环境标识（如 PROD / STAGING / DEV / TEST / LOCAL，或自定义标签）
     */
    private String environment = "";
    /**
     * 会话自定义标签列表（例如 ["prod", "db", "k8s"]）
     */
    private List<String> tags = new ArrayList<>();
    /**
     * 可选的会话级 MCP 安全策略覆盖（为空表示跟随全局策略；可设为 READ_ONLY / DRAFT_ONLY / GUARDED / AUTO_APPROVE）
     */
    private String mcpSecurityPolicy = "";

    // ==================== Serial / COM 串口调试配置字段 ====================
    private String serialPortName = "";
    private int serialBaudRate = AppConstants.DEFAULT_SERIAL_BAUD_RATE;
    private int serialDataBits = AppConstants.DEFAULT_SERIAL_DATA_BITS;
    private String serialStopBits = "1";
    private String serialParity = "NONE";
    private String serialFlowControl = "NONE";
    private boolean serialDtr = true;
    private boolean serialRts = true;
    private boolean serialLocalEcho = false;
    private String serialLineEnding = "CR";
    private int serialInterCharDelayMs = 0;
    private int serialInterLineDelayMs = 0;

    // ==================== VNC / RDP 远程图形桌面配置字段 ====================
    private int remoteDesktopColorDepth = 24;
    private boolean remoteDesktopScaleFit = true;
    private boolean remoteDesktopViewOnly = false;
    private boolean remoteDesktopClipboardSync = true;
    private String rdpDomain = "";
    private String rdpResolution = "1600x1080";
    private String companionSshSessionId = "";
    private int companionSshPort = 22;
    private boolean rdpSharedDriveEnabled = true;
    private String rdpSharedDrivePath = "";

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
     * 获取 Host 的值（自动解密 ENC 密文）。
     */
    public String getHost() {
        if (host != null && PasswordCrypto.isEncrypted(host)) {
            return PasswordCrypto.tryDecrypt(host).orElse(host);
        }
        return host;
    }

    public String getRawHost() {
        return host;
    }

    public void setHost(String host) {
        this.host = host;
    }

    public void setRawHost(String host) {
        this.host = host;
    }

    /**
     * 获取 Port 的值（自动解密 ENC 密文为整数）。
     */
    public int getPort() {
        if (port == null || port.isBlank()) {
            return AppConstants.DEFAULT_SSH_PORT;
        }
        if (PasswordCrypto.isEncrypted(port)) {
            return PasswordCrypto.tryDecrypt(port)
                    .map(v -> {
                        try {
                            return Integer.parseInt(v.trim());
                        } catch (NumberFormatException ignored) {
                            return AppConstants.DEFAULT_SSH_PORT;
                        }
                    })
                    .orElse(AppConstants.DEFAULT_SSH_PORT);
        }
        try {
            return Integer.parseInt(port.trim());
        } catch (Exception e) {
            return AppConstants.DEFAULT_SSH_PORT;
        }
    }

    public void setPort(int port) {
        this.port = String.valueOf(port);
    }

    public String getRawPort() {
        return port;
    }

    public void setRawPort(String port) {
        this.port = port;
    }

    /**
     * 获取 Username 的值（自动解密 ENC 密文）。
     */
    public String getUsername() {
        if (username != null && PasswordCrypto.isEncrypted(username)) {
            return PasswordCrypto.tryDecrypt(username).orElse(username);
        }
        return username;
    }

    public String getRawUsername() {
        return username;
    }

    public void setUsername(String username) {
        this.username = username;
    }

    public void setRawUsername(String username) {
        this.username = username;
    }

    /**
     * 获取 Password 的值。
     */
    public String getPassword() {
        return password;
    }

    public String getRawPassword() {
        return password;
    }

    public void setPassword(String password) {
        this.password = password;
    }

    public void setRawPassword(String password) {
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
     * 获取私钥保护口令（若仍为 ENC 密文则自动尝试透明解密）。
     */
    public String getPrivateKeyPassphrase() {
        if (privateKeyPassphrase != null && PasswordCrypto.isEncrypted(privateKeyPassphrase)) {
            return PasswordCrypto.tryDecrypt(privateKeyPassphrase).orElse(privateKeyPassphrase);
        }
        return privateKeyPassphrase;
    }

    public String getRawPrivateKeyPassphrase() {
        return privateKeyPassphrase;
    }

    public void setPrivateKeyPassphrase(String privateKeyPassphrase) {
        this.privateKeyPassphrase = privateKeyPassphrase;
    }

    public void setRawPrivateKeyPassphrase(String privateKeyPassphrase) {
        this.privateKeyPassphrase = privateKeyPassphrase;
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

    public String getContainerId() {
        return containerId != null ? containerId : "";
    }

    public void setContainerId(String containerId) {
        this.containerId = containerId != null ? containerId.trim() : "";
    }

    public String getK8sNamespace() {
        return (k8sNamespace != null && !k8sNamespace.isBlank()) ? k8sNamespace.trim() : "default";
    }

    public void setK8sNamespace(String k8sNamespace) {
        this.k8sNamespace = (k8sNamespace != null && !k8sNamespace.isBlank()) ? k8sNamespace.trim() : "default";
    }

    public String getK8sPodName() {
        return k8sPodName != null ? k8sPodName : "";
    }

    public void setK8sPodName(String k8sPodName) {
        this.k8sPodName = k8sPodName != null ? k8sPodName.trim() : "";
    }

    public String getContainerShell() {
        return (containerShell != null && !containerShell.isBlank()) ? containerShell.trim() : AppConstants.DEFAULT_CONTAINER_SHELL;
    }

    public void setContainerShell(String containerShell) {
        this.containerShell = (containerShell != null && !containerShell.isBlank()) ? containerShell.trim() : AppConstants.DEFAULT_CONTAINER_SHELL;
    }

    public boolean isDocker() {
        return PROTOCOL_DOCKER.equalsIgnoreCase(protocol);
    }

    public boolean isK8s() {
        return PROTOCOL_K8S.equalsIgnoreCase(protocol);
    }

    public boolean isContainer() {
        return isDocker() || isK8s();
    }

    public boolean isSerial() {
        return PROTOCOL_SERIAL.equalsIgnoreCase(protocol);
    }

    public boolean isVnc() {
        return PROTOCOL_VNC.equalsIgnoreCase(protocol);
    }

    public boolean isRdp() {
        return PROTOCOL_RDP.equalsIgnoreCase(protocol);
    }

    public boolean isRemoteDesktop() {
        return isVnc() || isRdp();
    }

    public String getSerialPortName() {
        if (serialPortName != null && !serialPortName.isBlank()) {
            return serialPortName.trim();
        }
        return host != null ? getHost().trim() : "";
    }

    public void setSerialPortName(String serialPortName) {
        this.serialPortName = serialPortName != null ? serialPortName.trim() : "";
    }

    public int getSerialBaudRate() {
        return serialBaudRate > 0 ? serialBaudRate : AppConstants.DEFAULT_SERIAL_BAUD_RATE;
    }

    public void setSerialBaudRate(int serialBaudRate) {
        this.serialBaudRate = serialBaudRate > 0 ? serialBaudRate : AppConstants.DEFAULT_SERIAL_BAUD_RATE;
    }

    public int getSerialDataBits() {
        return Math.clamp(serialDataBits > 0 ? serialDataBits : AppConstants.DEFAULT_SERIAL_DATA_BITS, 5, 8);
    }

    public void setSerialDataBits(int serialDataBits) {
        this.serialDataBits = Math.clamp(serialDataBits, 5, 8);
    }

    public String getSerialStopBits() {
        return (serialStopBits != null && !serialStopBits.isBlank()) ? serialStopBits.trim() : "1";
    }

    public void setSerialStopBits(String serialStopBits) {
        this.serialStopBits = (serialStopBits != null && !serialStopBits.isBlank()) ? serialStopBits.trim() : "1";
    }

    public String getSerialParity() {
        return (serialParity != null && !serialParity.isBlank()) ? serialParity.trim().toUpperCase() : "NONE";
    }

    public void setSerialParity(String serialParity) {
        this.serialParity = (serialParity != null && !serialParity.isBlank()) ? serialParity.trim().toUpperCase() : "NONE";
    }

    public String getSerialFlowControl() {
        return (serialFlowControl != null && !serialFlowControl.isBlank()) ? serialFlowControl.trim().toUpperCase() : "NONE";
    }

    public void setSerialFlowControl(String serialFlowControl) {
        this.serialFlowControl = (serialFlowControl != null && !serialFlowControl.isBlank()) ? serialFlowControl.trim().toUpperCase() : "NONE";
    }

    public boolean isSerialDtr() {
        return serialDtr;
    }

    public void setSerialDtr(boolean serialDtr) {
        this.serialDtr = serialDtr;
    }

    public boolean isSerialRts() {
        return serialRts;
    }

    public void setSerialRts(boolean serialRts) {
        this.serialRts = serialRts;
    }

    public boolean isSerialLocalEcho() {
        return serialLocalEcho;
    }

    public void setSerialLocalEcho(boolean serialLocalEcho) {
        this.serialLocalEcho = serialLocalEcho;
    }

    public String getSerialLineEnding() {
        return (serialLineEnding != null && !serialLineEnding.isBlank()) ? serialLineEnding.trim().toUpperCase() : "CR";
    }

    public void setSerialLineEnding(String serialLineEnding) {
        this.serialLineEnding = (serialLineEnding != null && !serialLineEnding.isBlank()) ? serialLineEnding.trim().toUpperCase() : "CR";
    }

    public int getSerialInterCharDelayMs() {
        return Math.clamp(serialInterCharDelayMs, 0, 1000);
    }

    public void setSerialInterCharDelayMs(int serialInterCharDelayMs) {
        this.serialInterCharDelayMs = Math.clamp(serialInterCharDelayMs, 0, 1000);
    }

    public int getSerialInterLineDelayMs() {
        return Math.clamp(serialInterLineDelayMs, 0, 5000);
    }

    public void setSerialInterLineDelayMs(int serialInterLineDelayMs) {
        this.serialInterLineDelayMs = Math.clamp(serialInterLineDelayMs, 0, 5000);
    }

    public int getRemoteDesktopColorDepth() {
        return (remoteDesktopColorDepth == 8 || remoteDesktopColorDepth == 16 || remoteDesktopColorDepth == 24)
                ? remoteDesktopColorDepth : 24;
    }

    public void setRemoteDesktopColorDepth(int remoteDesktopColorDepth) {
        this.remoteDesktopColorDepth = (remoteDesktopColorDepth == 8 || remoteDesktopColorDepth == 16)
                ? remoteDesktopColorDepth : 24;
    }

    public boolean isRemoteDesktopScaleFit() {
        return remoteDesktopScaleFit;
    }

    public void setRemoteDesktopScaleFit(boolean remoteDesktopScaleFit) {
        this.remoteDesktopScaleFit = remoteDesktopScaleFit;
    }

    public boolean isRemoteDesktopViewOnly() {
        return remoteDesktopViewOnly;
    }

    public void setRemoteDesktopViewOnly(boolean remoteDesktopViewOnly) {
        this.remoteDesktopViewOnly = remoteDesktopViewOnly;
    }

    public boolean isRemoteDesktopClipboardSync() {
        return remoteDesktopClipboardSync;
    }

    public void setRemoteDesktopClipboardSync(boolean remoteDesktopClipboardSync) {
        this.remoteDesktopClipboardSync = remoteDesktopClipboardSync;
    }

    public String getRdpDomain() {
        return rdpDomain != null ? rdpDomain.trim() : "";
    }

    public void setRdpDomain(String rdpDomain) {
        this.rdpDomain = rdpDomain != null ? rdpDomain.trim() : "";
    }

    public String getRdpResolution() {
        return (rdpResolution != null && !rdpResolution.isBlank()) ? rdpResolution.trim() : "1600x1080";
    }

    public void setRdpResolution(String rdpResolution) {
        this.rdpResolution = (rdpResolution != null && !rdpResolution.isBlank()) ? rdpResolution.trim() : "1600x1080";
    }

    /**
     * 获取 VNC/RDP 会话可选绑定的伴生 SSH 会话 ID（为空时自动按当前主机与凭据推导 SSH 22 端口）。
     */
    public String getCompanionSshSessionId() {
        return companionSshSessionId != null ? companionSshSessionId.trim() : "";
    }

    public void setCompanionSshSessionId(String companionSshSessionId) {
        this.companionSshSessionId = companionSshSessionId != null ? companionSshSessionId.trim() : "";
    }

    public boolean hasCompanionSshSession() {
        return !getCompanionSshSessionId().isEmpty();
    }

    /**
     * 获取 VNC/RDP 伴生 SFTP 自动探测使用的 SSH 端口（默认 22，范围 1~65535）。
     */
    public int getCompanionSshPort() {
        return (companionSshPort >= 1 && companionSshPort <= 65535) ? companionSshPort : 22;
    }

    public void setCompanionSshPort(int companionSshPort) {
        this.companionSshPort = (companionSshPort >= 1 && companionSshPort <= 65535) ? companionSshPort : 22;
    }

    /**
     * 是否在原生 RDP 会话中自动挂载本地共享驱动器（RDPDR {@code /drive:BoviniShare,<path>}），
     * 即使目标 Windows 未开启 OpenSSH 也可实现零依赖文件/文件夹/压缩包双向互传。
     */
    public boolean isRdpSharedDriveEnabled() {
        return rdpSharedDriveEnabled;
    }

    public void setRdpSharedDriveEnabled(boolean rdpSharedDriveEnabled) {
        this.rdpSharedDriveEnabled = rdpSharedDriveEnabled;
    }

    /**
     * 获取 RDP 共享盘自定义本地目录（为空时自动使用 {@code ~/Desktop/BoviniShellShare}）。
     */
    public String getRdpSharedDrivePath() {
        return rdpSharedDrivePath != null ? rdpSharedDrivePath.trim() : "";
    }

    public void setRdpSharedDrivePath(String rdpSharedDrivePath) {
        this.rdpSharedDrivePath = rdpSharedDrivePath != null ? rdpSharedDrivePath.trim() : "";
    }

    /**
     * 获取跳板机（ProxyJump）会话 ID
     */
    public String getJumpSessionId() {
        return jumpSessionId;
    }

    /**
     * 设置跳板机（ProxyJump）会话 ID
     */
    public void setJumpSessionId(String jumpSessionId) {
        this.jumpSessionId = (jumpSessionId != null && !jumpSessionId.isBlank()) ? jumpSessionId.trim() : null;
    }

    /**
     * 判断当前会话是否配置了跳板机
     */
    public boolean hasJumpHost() {
        return jumpSessionId != null && !jumpSessionId.isBlank();
    }

    /**
     * 获取端口转发隧道规则列表（确保非空）
     */
    public List<PortForwardRule> getPortForwardRules() {
        if (portForwardRules == null) {
            portForwardRules = new ArrayList<>();
        }
        return portForwardRules;
    }

    /**
     * 设置端口转发隧道规则列表（执行深拷贝防御）
     */
    public void setPortForwardRules(List<PortForwardRule> rules) {
        this.portForwardRules = new ArrayList<>();
        if (rules != null) {
            for (PortForwardRule r : rules) {
                if (r != null) {
                    this.portForwardRules.add(r.copy());
                }
            }
        }
    }

    /**
     * 获取会话所属环境标识（如 PROD / STAGING / DEV / TEST）。
     */
    public String getEnvironment() {
        return environment != null ? environment : "";
    }

    /**
     * 设置会话所属环境标识。
     */
    public void setEnvironment(String environment) {
        this.environment = (environment != null && !environment.isBlank()) ? environment.trim() : "";
    }

    /**
     * 获取会话标签列表（确保非 null）。
     */
    public List<String> getTags() {
        if (tags == null) {
            tags = new ArrayList<>();
        }
        return tags;
    }

    /**
     * 设置会话标签列表。
     */
    public void setTags(List<String> tags) {
        this.tags = new ArrayList<>();
        if (tags != null) {
            for (String t : tags) {
                if (t != null && !t.isBlank()) {
                    this.tags.add(t.trim());
                }
            }
        }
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
        if (isSerial()) {
            String sp = getSerialPortName();
            if (!sp.isEmpty()) {
                return sp + " @" + getSerialBaudRate();
            }
        }
        if (host != null && !host.trim().isEmpty()) {
            return getHost().trim();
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
     * 获取有效端口号（按协议缺省回退至 22 / 5900 / 3389 端口）
     */
    public int getEffectivePort() {
        int p = getPort();
        if (p > 0 && p <= 65535) {
            return p;
        }
        if (isVnc()) {
            return AppConstants.DEFAULT_VNC_PORT;
        }
        if (isRdp()) {
            return AppConstants.DEFAULT_RDP_PORT;
        }
        return AppConstants.DEFAULT_SSH_PORT;
    }

    /**
     * 执行领域模型自检与合法性校验
     */
    public ValidationResult validate() {
        ValidationResult result = new ValidationResult();
        if (isSsh() || isRemoteDesktop()) {
            if (host == null || host.trim().isEmpty()) {
                result.addError("Host address cannot be empty");
            }
            int p = getPort();
            if (p <= 0 || p > 65535) {
                result.addError("Port must be between 1 and 65535");
            }
            if (id != null && !id.isBlank() && id.equals(jumpSessionId)) {
                result.addError("Jump host cannot reference the session itself");
            }
            if (isSsh() && portForwardRules != null) {
                for (PortForwardRule rule : portForwardRules) {
                    if (rule != null) {
                        ValidationResult ruleValidation = rule.validate();
                        for (String err : ruleValidation.getErrors()) {
                            result.addError(err);
                        }
                    }
                }
            }
        } else if (isSerial()) {
            if (getSerialPortName().isEmpty()) {
                result.addError("Serial port device path cannot be empty");
            }
            if (getSerialBaudRate() <= 0) {
                result.addError("Baud rate must be positive");
            }
        } else if (isDocker()) {
            if (containerId == null || containerId.isBlank()) {
                result.addError("Container ID/Name cannot be empty for Docker session");
            }
        } else if (isK8s()) {
            if (k8sPodName == null || k8sPodName.isBlank()) {
                result.addError("Pod Name cannot be empty for Kubernetes session");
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
        clone.privateKeyPassphrase = this.privateKeyPassphrase;
        clone.folderName = this.folderName;
        clone.protocol = this.protocol;
        clone.workingDirectory = this.workingDirectory;
        clone.jumpSessionId = this.jumpSessionId;
        clone.containerId = this.containerId;
        clone.k8sNamespace = this.k8sNamespace;
        clone.k8sPodName = this.k8sPodName;
        clone.containerShell = this.containerShell;
        clone.setPortForwardRules(this.portForwardRules);
        clone.environment = this.environment;
        clone.setTags(this.tags);
        clone.mcpSecurityPolicy = this.mcpSecurityPolicy;
        clone.serialPortName = this.serialPortName;
        clone.serialBaudRate = this.serialBaudRate;
        clone.serialDataBits = this.serialDataBits;
        clone.serialStopBits = this.serialStopBits;
        clone.serialParity = this.serialParity;
        clone.serialFlowControl = this.serialFlowControl;
        clone.serialDtr = this.serialDtr;
        clone.serialRts = this.serialRts;
        clone.serialLocalEcho = this.serialLocalEcho;
        clone.serialLineEnding = this.serialLineEnding;
        clone.serialInterCharDelayMs = this.serialInterCharDelayMs;
        clone.serialInterLineDelayMs = this.serialInterLineDelayMs;
        clone.remoteDesktopColorDepth = this.remoteDesktopColorDepth;
        clone.remoteDesktopScaleFit = this.remoteDesktopScaleFit;
        clone.remoteDesktopViewOnly = this.remoteDesktopViewOnly;
        clone.remoteDesktopClipboardSync = this.remoteDesktopClipboardSync;
        clone.rdpDomain = this.rdpDomain;
        clone.rdpResolution = this.rdpResolution;
        clone.companionSshSessionId = this.companionSshSessionId;
        clone.companionSshPort = this.companionSshPort;
        clone.rdpSharedDriveEnabled = this.rdpSharedDriveEnabled;
        clone.rdpSharedDrivePath = this.rdpSharedDrivePath;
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
        this.privateKeyPassphrase = source.privateKeyPassphrase;
        this.folderName = source.folderName;
        this.protocol = source.protocol;
        this.workingDirectory = source.workingDirectory;
        this.jumpSessionId = source.jumpSessionId;
        this.containerId = source.containerId;
        this.k8sNamespace = source.k8sNamespace;
        this.k8sPodName = source.k8sPodName;
        this.containerShell = source.containerShell;
        this.setPortForwardRules(source.portForwardRules);
        this.environment = source.environment;
        this.setTags(source.tags);
        this.mcpSecurityPolicy = source.mcpSecurityPolicy;
        this.serialPortName = source.serialPortName;
        this.serialBaudRate = source.serialBaudRate;
        this.serialDataBits = source.serialDataBits;
        this.serialStopBits = source.serialStopBits;
        this.serialParity = source.serialParity;
        this.serialFlowControl = source.serialFlowControl;
        this.serialDtr = source.serialDtr;
        this.serialRts = source.serialRts;
        this.serialLocalEcho = source.serialLocalEcho;
        this.serialLineEnding = source.serialLineEnding;
        this.serialInterCharDelayMs = source.serialInterCharDelayMs;
        this.serialInterLineDelayMs = source.serialInterLineDelayMs;
        this.remoteDesktopColorDepth = source.remoteDesktopColorDepth;
        this.remoteDesktopScaleFit = source.remoteDesktopScaleFit;
        this.remoteDesktopViewOnly = source.remoteDesktopViewOnly;
        this.remoteDesktopClipboardSync = source.remoteDesktopClipboardSync;
        this.rdpDomain = source.rdpDomain;
        this.rdpResolution = source.rdpResolution;
        this.companionSshSessionId = source.companionSshSessionId;
        this.companionSshPort = source.companionSshPort;
        this.rdpSharedDriveEnabled = source.rdpSharedDriveEnabled;
        this.rdpSharedDrivePath = source.rdpSharedDrivePath;
    }

    /**
     * 获取会话级 MCP 安全策略覆盖值（为空表示继承全局 MCP 安全策略）。
     */
    public String getMcpSecurityPolicy() {
        return mcpSecurityPolicy != null ? mcpSecurityPolicy.trim() : "";
    }

    /**
     * 设置会话级 MCP 安全策略覆盖值（READ_ONLY / DRAFT_ONLY / GUARDED / AUTO_APPROVE，空字符串表示继承全局）。
     */
    public void setMcpSecurityPolicy(String mcpSecurityPolicy) {
        this.mcpSecurityPolicy = mcpSecurityPolicy != null ? mcpSecurityPolicy.trim().toUpperCase() : "";
    }

    /**
     * 生成用于日志或状态展示的安全脱敏连接摘要
     */
    public String getMaskedSummary() {
        if (isLocal()) {
            return getDisplayName() + " [LOCAL]";
        }
        if (isSerial()) {
            return getDisplayName() + " [SERIAL: " + getSerialPortName() + " @" + getSerialBaudRate() + "]";
        }
        if (isDocker()) {
            return getDisplayName() + " [DOCKER: " + (containerId.isEmpty() ? "unspecified" : containerId) + "]";
        }
        if (isK8s()) {
            return getDisplayName() + " [K8S: " + k8sNamespace + "/" + (k8sPodName.isEmpty() ? "unspecified" : k8sPodName) + "]";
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

    /**
     * 针对 port 字段的 Gson 自定义类型适配器。
     * 保证在明文时写出原生 JSON 数值（如 22），在加密时写出 ENC(...) 密文字符串；
     * 读取时同时兼容纯数值与密文字符串。
     */
    public static class SessionPortTypeAdapter extends TypeAdapter<String> {
        @Override
        public void write(JsonWriter out, String value) throws IOException {
            if (value == null || value.isBlank()) {
                out.value(AppConstants.DEFAULT_SSH_PORT);
                return;
            }
            if (PasswordCrypto.isEncrypted(value)) {
                out.value(value);
            } else {
                try {
                    out.value(Integer.parseInt(value.trim()));
                } catch (Exception e) {
                    out.value(value);
                }
            }
        }

        @Override
        public String read(JsonReader in) throws IOException {
            JsonToken token = in.peek();
            if (token == JsonToken.NUMBER) {
                return String.valueOf(in.nextInt());
            } else if (token == JsonToken.STRING) {
                return in.nextString();
            } else if (token == JsonToken.NULL) {
                in.nextNull();
                return String.valueOf(AppConstants.DEFAULT_SSH_PORT);
            } else {
                in.skipValue();
                return String.valueOf(AppConstants.DEFAULT_SSH_PORT);
            }
        }
    }
}
