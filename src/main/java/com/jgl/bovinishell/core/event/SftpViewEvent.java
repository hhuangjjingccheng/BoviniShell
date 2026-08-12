package com.jgl.bovinishell.core.event;

/**
 * SFTP 视图显示状态改变事件
 */
public class SftpViewEvent {
    private final boolean show;

    /**
     * 构造 SFTP 视图事件
     *
     * @param show 是否显示 SFTP 视图，true 为显示，false 为隐藏
     */
    public SftpViewEvent(boolean show) {
        this.show = show;
    }

    /**
     * 判断是否显示视图
     *
     * @return 如果显示则返回 true，否则返回 false
     */
    public boolean isShow() {
        return show;
    }
}
