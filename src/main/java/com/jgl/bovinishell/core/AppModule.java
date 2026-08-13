package com.jgl.bovinishell.core;

import com.google.inject.AbstractModule;
import com.jgl.bovinishell.config.AppConfigManager;
import com.jgl.bovinishell.config.AppConstants;
import com.jgl.bovinishell.ssh.SftpService;
import com.jgl.bovinishell.ssh.SftpServiceImpl;
import com.jgl.bovinishell.ssh.SshService;
import com.jgl.bovinishell.ui.SwingTerminalPanel;

/**
 * Guice 依赖注入模块配置。
 */
public class AppModule extends AbstractModule {
    @Override
    protected void configure() {
        // 绑定单例服务
        bind(AppConfigManager.class).asEagerSingleton();
        bind(SshService.class).asEagerSingleton();
        bind(SftpService.class).to(SftpServiceImpl.class).asEagerSingleton();
        
        // 绑定常量
        bindConstant().annotatedWith(com.google.inject.name.Names.named("app.data.dir")).to(AppConstants.APP_DATA_DIR);
        bindConstant().annotatedWith(com.google.inject.name.Names.named("plugins.dir")).to(AppConstants.PLUGINS_DIR);
    }
}