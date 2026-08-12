package com.jgl.bovinishell.core.event;

import com.jgl.bovinishell.config.SessionConfig;
import com.jgl.bovinishell.ssh.SshService;

/**
 * SSH 会话状态变更事件。
 * 当 SSH 连接建立或断开时发布。
 */
public class SshSessionStatusEvent {
    
    /**
     * 会话状态枚举。
     */
    public enum Status {
        CONNECTED, DISCONNECTED
    }

    private final SessionConfig config;
    private final Status status;
    private final SshService sshService;

    /**
     * 构造 SSH 会话状态变更事件。
     *
     * @param config     会话配置
     * @param status     新的会话状态
     * @param sshService 关联的 SSH 服务实例
     */
    public SshSessionStatusEvent(SessionConfig config, Status status, SshService sshService) {
        this.config = config;
        this.status = status;
        this.sshService = sshService;
    }

    /**
     * 获取发生状态变更的会话配置。
     *
     * @return 会话配置实例
     */
    public SessionConfig getConfig() {
        return config;
    }

    /**
     * 获取会话的最新状态。
     *
     * @return 会话状态枚举值
     */
    public Status getStatus() {
        return status;
    }

    /**
     * 获取关联的 SSH 服务实例。
     *
     * @return SSH 服务实例
     */
    public SshService getSshService() {
        return sshService;
    }
}
