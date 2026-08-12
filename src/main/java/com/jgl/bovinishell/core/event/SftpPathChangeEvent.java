package com.jgl.bovinishell.core.event;

import com.jgl.bovinishell.ssh.SftpBrowserWidget;

/**
 * SFTP 路径变更事件，在 SFTP 浏览器中的路径发生改变时触发
 */
public class SftpPathChangeEvent {
    private final String path;
    private final SftpBrowserWidget widget;

    /**
     * 构造 SFTP 路径变更事件
     *
     * @param path   变更后的新路径
     * @param widget 触发此事件的 SFTP 浏览器组件实例
     */
    public SftpPathChangeEvent(String path, SftpBrowserWidget widget) {
        this.path = path;
        this.widget = widget;
    }

    /**
     * 获取变更后的路径
     *
     * @return 路径字符串
     */
    public String getPath() {
        return path;
    }

    /**
     * 获取触发事件的 SFTP 浏览器组件
     *
     * @return SFTP 浏览器组件实例
     */
    public SftpBrowserWidget getWidget() {
        return widget;
    }
}
