package com.jgl.bovinishell.core.event;

import com.jgl.bovinishell.ssh.SshService;

/**
 * 会话切换事件。
 * 当用户在终端区域切换不同的 SSH 会话时发布。
 */
public class SessionSwitchedEvent {
    private final SshService sshService;
    private final String ip;

    private static SessionSwitchedEvent lastEvent;

    /**
     * 构造会话切换事件。
     *
     * @param sshService SSH 服务实例
     * @param ip         会话对应的 IP 地址
     */
    public SessionSwitchedEvent(SshService sshService, String ip) {
        this.sshService = sshService;
        this.ip = ip;
        // 记录最近一次的会话切换事件
        lastEvent = this;
    }

    /**
     * 获取最近一次的会话切换事件。
     *
     * @return 最近的 SessionSwitchedEvent 实例
     */
    public static SessionSwitchedEvent getLastEvent() {
        return lastEvent;
    }

    /**
     * 获取当前会话的 SSH 服务实例。
     *
     * @return SSH 服务实例
     */
    public SshService getSshService() {
        return sshService;
    }

    /**
     * 获取当前会话的 IP 地址。
     *
     * @return IP 地址字符串
     */
    public String getIp() {
        return ip;
    }
}
