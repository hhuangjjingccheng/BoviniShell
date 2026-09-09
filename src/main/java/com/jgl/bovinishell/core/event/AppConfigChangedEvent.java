package com.jgl.bovinishell.core.event;

import com.jgl.bovinishell.config.AppConfig;

/**
 * 全局应用配置变更事件 (AppConfigChangedEvent)
 * <p>
 * 当用户在系统设置对话框中应用或保存修改时触发，供主窗口、工具栏及编辑器即时响应。
 */
public class AppConfigChangedEvent {
    private final AppConfig config;

    public AppConfigChangedEvent(AppConfig config) {
        this.config = config;
    }

    public AppConfig getConfig() {
        return config;
    }
}
