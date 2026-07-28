package com.jgl.bovinishell.core;

import com.google.inject.AbstractModule;
import com.jgl.bovinishell.action.ActionManager;
import com.jgl.bovinishell.ui.ToolWindowManager;

/**
 * 用于依赖注入的 Guice 模块。
 */
public class AppModule extends AbstractModule {
    
    @Override
    protected void configure() {
        // 绑定单例
        bind(EventBusManager.class).asEagerSingleton();
        bind(ActionManager.class).asEagerSingleton();
        bind(ToolWindowManager.class).asEagerSingleton();
        
        // 配置和服务
        // 如果 AppConfigManager 从静态重构，可以在此处绑定。
    }
}
