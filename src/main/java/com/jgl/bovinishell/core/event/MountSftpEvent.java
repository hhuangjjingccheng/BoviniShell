package com.jgl.bovinishell.core.event;

import com.jgl.bovinishell.ssh.SftpBrowserWidget;

/**
 * 事件：挂载 SFTP 浏览器组件。
 */
public class MountSftpEvent {
    private static volatile SftpBrowserWidget latestWidget;
    private final SftpBrowserWidget sftpBrowserWidget;

    /**
     * 构造一个新的 MountSftpEvent。
     *
     * @param sftpBrowserWidget SFTP 浏览器组件实例
     */
    public MountSftpEvent(SftpBrowserWidget sftpBrowserWidget) {
        this.sftpBrowserWidget = sftpBrowserWidget;
        // 记录最新挂载的 SFTP 浏览器组件
        latestWidget = sftpBrowserWidget;
    }

    /**
     * 获取当前事件关联的 SFTP 浏览器组件。
     *
     * @return SFTP 浏览器组件实例
     */
    public SftpBrowserWidget getSftpBrowserWidget() {
        return sftpBrowserWidget;
    }

    /**
     * 获取最新挂载的 SFTP 浏览器组件。
     *
     * @return 最新挂载的 SFTP 浏览器组件实例
     */
    public static SftpBrowserWidget getLatestWidget() {
        return latestWidget;
    }
}
