package com.jgl.bovinishell.core.event;

/**
 * 触发显示资源管理器视图事件的核心类
 */
public class ShowExplorerViewEvent {
    
    /**
     * 定义需要显示的视图类型枚举
     */
    public enum ViewType {
        /**
         * 会话视图
         */
        SESSIONS,
        
        /**
         * SFTP 视图
         */
        SFTP
    }

    private final ViewType viewType;

    /**
     * 构造一个新的显示资源管理器视图事件对象
     *
     * @param viewType 视图类型枚举值
     */
    public ShowExplorerViewEvent(ViewType viewType) {
        this.viewType = viewType;
    }

    /**
     * 获取事件关联的视图类型
     *
     * @return 视图类型枚举值
     */
    public ViewType getViewType() {
        return viewType;
    }
}
