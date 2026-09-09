package com.jgl.bovinishell.core;

import com.google.inject.AbstractModule;
import com.google.inject.multibindings.Multibinder;
import com.google.inject.name.Names;
import com.jgl.bovinishell.config.AppConstants;
import com.jgl.bovinishell.connection.ConnectionManager;
import com.jgl.bovinishell.connection.ConnectionProvider;
import com.jgl.bovinishell.connection.impl.LocalConnectionProvider;
import com.jgl.bovinishell.connection.impl.SshConnectionProvider;
import com.jgl.bovinishell.infrastructure.storage.DataStorageService;
import com.jgl.bovinishell.infrastructure.storage.JsonFileDataStorageService;
import com.jgl.bovinishell.repository.*;
import com.jgl.bovinishell.repository.impl.*;
import com.jgl.bovinishell.ssh.SftpService;
import com.jgl.bovinishell.ssh.SftpServiceImpl;
import com.jgl.bovinishell.ssh.SshService;

/**
 * Guice 依赖注入模块配置。
 */
public class AppModule extends AbstractModule {
    @Override
    protected void configure() {
        // 常量绑定
        bindConstant().annotatedWith(Names.named("app.data.dir")).to(AppConstants.APP_DATA_DIR);

        // 基础设施层：事件总线与存储服务
        bind(EventBusManager.class).asEagerSingleton();
        bind(DataStorageService.class).to(JsonFileDataStorageService.class).asEagerSingleton();

        // 仓储层接口绑定
        bind(ConfigRepository.class).to(JsonConfigRepository.class).asEagerSingleton();
        bind(SessionRepository.class).to(JsonSessionRepository.class).asEagerSingleton();
        bind(ScriptRepository.class).to(JsonScriptRepository.class).asEagerSingleton();
        bind(HistoryRepository.class).to(JsonHistoryRepository.class).asEagerSingleton();
        bind(KeyRepository.class).to(JsonKeyRepository.class).asEagerSingleton();
        bind(NotificationRepository.class).to(JsonNotificationRepository.class).asEagerSingleton();
        bind(CommandRepository.class).to(JsonCommandRepository.class).asEagerSingleton();
        bind(ProjectRepository.class).to(JsonProjectRepository.class).asEagerSingleton();

        // 连接引擎策略多重绑定 (Strategy SPI)
        Multibinder<ConnectionProvider> providerBinder = Multibinder.newSetBinder(binder(), ConnectionProvider.class);
        providerBinder.addBinding().to(SshConnectionProvider.class);
        providerBinder.addBinding().to(LocalConnectionProvider.class);
        bind(ConnectionManager.class).asEagerSingleton();

        // 领域服务绑定
        bind(com.jgl.bovinishell.service.SessionHierarchyService.class)
                .to(com.jgl.bovinishell.service.impl.SessionHierarchyServiceImpl.class)
                .asEagerSingleton();
        bind(com.jgl.bovinishell.service.ConfigImportExportService.class)
                .to(com.jgl.bovinishell.service.impl.ConfigImportExportServiceImpl.class)
                .asEagerSingleton();

        // 命令执行责任链管道与过滤器 (Pipeline / Chain of Responsibility)
        Multibinder<com.jgl.bovinishell.pipeline.CommandFilter> filterBinder =
                Multibinder.newSetBinder(binder(), com.jgl.bovinishell.pipeline.CommandFilter.class);
        filterBinder.addBinding().to(com.jgl.bovinishell.pipeline.filter.VariableInterpolationFilter.class);
        filterBinder.addBinding().to(com.jgl.bovinishell.pipeline.filter.DangerousCommandFilter.class);
        filterBinder.addBinding().to(com.jgl.bovinishell.pipeline.filter.HistoryAuditFilter.class);
        bind(com.jgl.bovinishell.pipeline.CommandPipeline.class)
                .to(com.jgl.bovinishell.pipeline.impl.DefaultCommandPipeline.class)
                .asEagerSingleton();

        // 网络与 SSH 单例服务
        bind(SshService.class).asEagerSingleton();
        bind(SftpService.class).to(SftpServiceImpl.class).asEagerSingleton();
    }
}
