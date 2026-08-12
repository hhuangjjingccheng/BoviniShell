package com.jgl.bovinishell.core.event;

import com.jgl.bovinishell.ssh.SshService;

/**
 * 打开系统详细信息事件。
 * 用于触发显示特定主机的系统详细信息面板。
 */
public class OpenDetailedSystemInfoEvent {
    /**
     * 目标主机的IP地址
     */
    private final String ip;
    
    /**
     * 用于获取系统信息的SSH服务
     */
    private final SshService sshService;

    /**
     * 构造一个新的打开系统详细信息事件。
     *
     * @param ip         目标主机的IP地址
     * @param sshService 用于执行远端命令的SSH服务实例
     */
    public OpenDetailedSystemInfoEvent(String ip, SshService sshService) {
        this.ip = ip;
        this.sshService = sshService;
    }

    /**
     * 获取目标主机的IP地址。
     *
     * @return 目标主机的IP地址
     */
    public String getIp() {
        return ip;
    }

    /**
     * 获取关联的SSH服务实例。
     *
     * @return SSH服务实例
     */
    public SshService getSshService() {
        return sshService;
    }
}
