package com.jgl.bovinishell.config;

import com.jgl.bovinishell.model.domain.ValidationResult;

import java.util.Objects;
import java.util.UUID;

/**
 * SSH 端口转发隧道规则配置模型。
 * <p>
 * 支持三类标准 SSH 端口转发模式：
 * <ul>
 *   <li>{@link ForwardType#LOCAL} (-L)：本地端口转发，监听本机端口并将流量通过 SSH 隧道转发至远端目标主机与端口</li>
 *   <li>{@link ForwardType#REMOTE} (-R)：远程端口转发，在远端 SSH 服务器监听端口并将流量转发回本机可达的目标主机与端口</li>
 *   <li>{@link ForwardType#DYNAMIC} (-D)：动态端口转发，在本机启动 SOCKS4/SOCKS5 代理服务器，通过 SSH 隧道动态路由流量</li>
 * </ul>
 */
public class PortForwardRule {

    /**
     * 端口转发类型枚举
     */
    public enum ForwardType {
        /** 本地端口转发 (-L) */
        LOCAL,
        /** 远程端口转发 (-R) */
        REMOTE,
        /** 动态 SOCKS 代理转发 (-D) */
        DYNAMIC
    }

    private String id = UUID.randomUUID().toString();
    private String name = "";
    private ForwardType type = ForwardType.LOCAL;
    private String bindHost = "127.0.0.1";
    private int bindPort = 8080;
    private String targetHost = "127.0.0.1";
    private int targetPort = 80;
    private boolean autoStart = true;

    public PortForwardRule() {
    }

    public PortForwardRule(String name, ForwardType type, String bindHost, int bindPort,
                           String targetHost, int targetPort, boolean autoStart) {
        this.id = UUID.randomUUID().toString();
        this.name = name != null ? name : "";
        this.type = type != null ? type : ForwardType.LOCAL;
        this.bindHost = (bindHost != null && !bindHost.isBlank()) ? bindHost.trim() : "127.0.0.1";
        this.bindPort = bindPort;
        this.targetHost = (targetHost != null && !targetHost.isBlank()) ? targetHost.trim() : "127.0.0.1";
        this.targetPort = targetPort;
        this.autoStart = autoStart;
    }

    /**
     * 创建当前端口转发规则的深拷贝副本
     */
    public PortForwardRule copy() {
        PortForwardRule copy = new PortForwardRule();
        copy.id = this.id;
        copy.name = this.name;
        copy.type = this.type != null ? this.type : ForwardType.LOCAL;
        copy.bindHost = this.bindHost;
        copy.bindPort = this.bindPort;
        copy.targetHost = this.targetHost;
        copy.targetPort = this.targetPort;
        copy.autoStart = this.autoStart;
        return copy;
    }

    /**
     * 校验当前端口转发规则的合法性
     */
    public ValidationResult validate() {
        ValidationResult result = ValidationResult.valid();
        if (bindPort < 0 || bindPort > 65535) {
            result.addError("端口转发监听端口必须在 0 ~ 65535 之间");
        }
        ForwardType effectiveType = getEffectiveType();
        if (effectiveType == ForwardType.LOCAL || effectiveType == ForwardType.REMOTE) {
            if (targetHost == null || targetHost.isBlank()) {
                result.addError("端口转发目标主机不能为空");
            }
            if (targetPort <= 0 || targetPort > 65535) {
                result.addError("端口转发目标端口必须在 1 ~ 65535 之间");
            }
        }
        return result;
    }

    /**
     * 获取有效的转发类型（防空兜底为 LOCAL）
     */
    public ForwardType getEffectiveType() {
        return type != null ? type : ForwardType.LOCAL;
    }

    /**
     * 获取有效的监听绑定地址（防空兜底为 127.0.0.1）
     */
    public String getEffectiveBindHost() {
        return (bindHost != null && !bindHost.isBlank()) ? bindHost.trim() : "127.0.0.1";
    }

    /**
     * 获取有效的目标主机地址（防空兜底为 127.0.0.1）
     */
    public String getEffectiveTargetHost() {
        return (targetHost != null && !targetHost.isBlank()) ? targetHost.trim() : "127.0.0.1";
    }

    /**
     * 生成简明可读的隧道描述摘要
     */
    public String toSummaryString() {
        ForwardType effectiveType = getEffectiveType();
        String bind = getEffectiveBindHost() + ":" + bindPort;
        if (effectiveType == ForwardType.DYNAMIC) {
            return "-D " + bind + " (SOCKS5)";
        }
        String prefix = effectiveType == ForwardType.REMOTE ? "-R " : "-L ";
        return prefix + bind + " -> " + getEffectiveTargetHost() + ":" + targetPort;
    }

    public String getId() {
        if (id == null || id.isBlank()) {
            id = UUID.randomUUID().toString();
        }
        return id;
    }

    public void setId(String id) {
        this.id = (id != null && !id.isBlank()) ? id : UUID.randomUUID().toString();
    }

    public String getName() {
        return name != null ? name : "";
    }

    public void setName(String name) {
        this.name = name != null ? name : "";
    }

    public ForwardType getType() {
        return getEffectiveType();
    }

    public void setType(ForwardType type) {
        this.type = type != null ? type : ForwardType.LOCAL;
    }

    public String getBindHost() {
        return getEffectiveBindHost();
    }

    public void setBindHost(String bindHost) {
        this.bindHost = (bindHost != null && !bindHost.isBlank()) ? bindHost.trim() : "127.0.0.1";
    }

    public int getBindPort() {
        return bindPort;
    }

    public void setBindPort(int bindPort) {
        this.bindPort = bindPort;
    }

    public String getTargetHost() {
        return getEffectiveTargetHost();
    }

    public void setTargetHost(String targetHost) {
        this.targetHost = (targetHost != null && !targetHost.isBlank()) ? targetHost.trim() : "127.0.0.1";
    }

    public int getTargetPort() {
        return targetPort;
    }

    public void setTargetPort(int targetPort) {
        this.targetPort = targetPort;
    }

    public boolean isAutoStart() {
        return autoStart;
    }

    public void setAutoStart(boolean autoStart) {
        this.autoStart = autoStart;
    }

    @Override
    public boolean equals(Object o) {
        if (this == o) return true;
        if (!(o instanceof PortForwardRule that)) return false;
        return Objects.equals(getId(), that.getId());
    }

    @Override
    public int hashCode() {
        return Objects.hash(getId());
    }
}
