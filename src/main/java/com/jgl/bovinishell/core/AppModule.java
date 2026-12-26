package com.jgl.bovinishell.core;

import com.google.inject.AbstractModule;
import com.google.inject.Singleton;
import com.google.inject.multibindings.Multibinder;
import com.google.inject.name.Names;
import com.jgl.bovinishell.ai.AiDiagnosticService;
import com.jgl.bovinishell.config.AppConstants;
import com.jgl.bovinishell.connection.ConnectionManager;
import com.jgl.bovinishell.connection.ConnectionProvider;
import com.jgl.bovinishell.connection.impl.ContainerConnectionProvider;
import com.jgl.bovinishell.connection.impl.LocalConnectionProvider;
import com.jgl.bovinishell.connection.impl.SerialConnectionProvider;
import com.jgl.bovinishell.connection.impl.SshConnectionProvider;
import com.jgl.bovinishell.container.ContainerDiscoveryService;
import com.jgl.bovinishell.serial.SerialPortDiscoveryService;
import com.jgl.bovinishell.infrastructure.storage.DataStorageService;
import com.jgl.bovinishell.infrastructure.storage.JsonFileDataStorageService;
import com.jgl.bovinishell.mcp.core.McpCapabilityRegistry;
import com.jgl.bovinishell.mcp.core.McpExecutionGate;
import com.jgl.bovinishell.mcp.core.McpJsonRpcDispatcher;
import com.jgl.bovinishell.mcp.core.McpPromptProvider;
import com.jgl.bovinishell.mcp.core.McpResourceProvider;
import com.jgl.bovinishell.mcp.core.McpSessionBridge;
import com.jgl.bovinishell.mcp.core.McpSessionRegistry;
import com.jgl.bovinishell.mcp.core.McpToolHandler;
import com.jgl.bovinishell.mcp.job.McpBackgroundJobManager;
import com.jgl.bovinishell.mcp.logging.McpOperationFileLogger;
import com.jgl.bovinishell.mcp.prompts.ServerDiagnosePromptProvider;
import com.jgl.bovinishell.mcp.prompts.TerminalErrorExplainPromptProvider;
import com.jgl.bovinishell.mcp.resources.BoviniWorkspaceResourceProvider;
import com.jgl.bovinishell.mcp.security.McpSecurityGateway;
import com.jgl.bovinishell.mcp.server.EmbeddedMcpHttpServer;
import com.jgl.bovinishell.mcp.store.McpOutputStore;
import com.jgl.bovinishell.mcp.tools.GitDiffTool;
import com.jgl.bovinishell.mcp.tools.GitStatusTool;
import com.jgl.bovinishell.mcp.tools.JobPollTool;
import com.jgl.bovinishell.mcp.tools.JobStartTool;
import com.jgl.bovinishell.mcp.tools.JobStopTool;
import com.jgl.bovinishell.mcp.tools.LanPingScanTool;
import com.jgl.bovinishell.mcp.tools.OpenRemoteEditorTool;
import com.jgl.bovinishell.mcp.tools.OutputReadTool;
import com.jgl.bovinishell.mcp.tools.PlaybookListTool;
import com.jgl.bovinishell.mcp.tools.PlaybookRunTool;
import com.jgl.bovinishell.mcp.tools.RagSaveRunbookTool;
import com.jgl.bovinishell.mcp.tools.RagSearchTool;
import com.jgl.bovinishell.mcp.tools.ServerMetricsTool;
import com.jgl.bovinishell.mcp.tools.SessionConnectTool;
import com.jgl.bovinishell.mcp.tools.SessionListTool;
import com.jgl.bovinishell.mcp.tools.SftpFileTool;
import com.jgl.bovinishell.mcp.tools.SshBackgroundExecTool;
import com.jgl.bovinishell.mcp.tools.SshExecManyTool;
import com.jgl.bovinishell.mcp.tools.TerminalReadScreenTool;
import com.jgl.bovinishell.mcp.tools.TerminalSendCommandTool;
import com.jgl.bovinishell.mcp.tools.TerminalSendKeysTool;
import com.jgl.bovinishell.mcp.tools.TerminalWaitTool;
import com.jgl.bovinishell.mcp.tools.TunnelListTool;
import com.jgl.bovinishell.mcp.tools.TunnelManageTool;
import com.jgl.bovinishell.netscan.ArpTableResolver;
import com.jgl.bovinishell.netscan.LanScanCoordinator;
import com.jgl.bovinishell.netscan.PortProbeService;
import com.jgl.bovinishell.netscan.SubnetDiscoveryService;
import com.jgl.bovinishell.netscan.engine.PingEngine;
import com.jgl.bovinishell.netscan.engine.PlatformPingEngine;
import com.jgl.bovinishell.pipeline.CommandFilter;
import com.jgl.bovinishell.pipeline.CommandPipeline;
import com.jgl.bovinishell.pipeline.filter.DangerousCommandFilter;
import com.jgl.bovinishell.pipeline.filter.HistoryAuditFilter;
import com.jgl.bovinishell.pipeline.filter.VariableInterpolationFilter;
import com.jgl.bovinishell.pipeline.impl.DefaultCommandPipeline;
import com.jgl.bovinishell.playbook.JsonPlaybookRepository;
import com.jgl.bovinishell.playbook.PlaybookExecutionEngine;
import com.jgl.bovinishell.playbook.PlaybookRepository;
import com.jgl.bovinishell.rag.index.HybridRagQueryEngine;
import com.jgl.bovinishell.repository.*;
import com.jgl.bovinishell.repository.impl.*;
import com.jgl.bovinishell.service.ConfigImportExportService;
import com.jgl.bovinishell.service.SessionHierarchyService;
import com.jgl.bovinishell.service.impl.ConfigImportExportServiceImpl;
import com.jgl.bovinishell.service.impl.SessionHierarchyServiceImpl;
import com.jgl.bovinishell.ssh.SftpService;
import com.jgl.bovinishell.ssh.SftpServiceImpl;
import com.jgl.bovinishell.ssh.SshService;
import com.jgl.bovinishell.sync.CloudSyncService;
import com.jgl.bovinishell.sync.impl.CloudSyncServiceImpl;
import com.jgl.bovinishell.sync.provider.CloudSyncProvider;
import com.jgl.bovinishell.sync.provider.impl.GistCloudSyncProvider;
import com.jgl.bovinishell.sync.provider.impl.GitNativeSyncProvider;
import com.jgl.bovinishell.sync.provider.impl.GitRepoContentsSyncProvider;
import com.jgl.bovinishell.sync.provider.impl.LocalFolderCloudSyncProvider;
import com.jgl.bovinishell.sync.provider.impl.WebDavCloudSyncProvider;
import com.jgl.bovinishell.sync.git.GitEnvironmentService;
import com.jgl.bovinishell.sync.snapshot.SyncSnapshotAssembler;

/**
 * Guice 依赖注入模块配置。
 */
public class AppModule extends AbstractModule {
    @Override
    protected void configure() {
        // 常量绑定
        bindConstant().annotatedWith(Names.named("app.data.dir")).to(AppConstants.APP_DATA_DIR);

        // 基础设施层：事件总线与存储服务（首屏必需，急切初始化）
        bind(EventBusManager.class).asEagerSingleton();
        bind(DataStorageService.class).to(JsonFileDataStorageService.class).asEagerSingleton();

        // 仓储层接口绑定：首屏必需仓储保持急切单例，其余重型/按需仓储降级为懒加载单例以压缩冷启动耗时
        bind(ConfigRepository.class).to(JsonConfigRepository.class).asEagerSingleton();
        bind(SessionRepository.class).to(JsonSessionRepository.class).asEagerSingleton();
        bind(ProjectRepository.class).to(JsonProjectRepository.class).asEagerSingleton();
        bind(NotificationRepository.class).to(JsonNotificationRepository.class).asEagerSingleton();
        bind(ScriptRepository.class).to(JsonScriptRepository.class).in(Singleton.class);
        bind(HistoryRepository.class).to(JsonHistoryRepository.class).in(Singleton.class);
        bind(KeyRepository.class).to(JsonKeyRepository.class).in(Singleton.class);
        bind(McpAuditRepository.class).to(JsonMcpAuditRepository.class).in(Singleton.class);
        bind(CommandRepository.class).to(JsonCommandRepository.class).in(Singleton.class);
        bind(PlaybookRepository.class).to(JsonPlaybookRepository.class).in(Singleton.class);
        bind(PlaybookExecutionEngine.class).in(Singleton.class);

        // 连接引擎策略多重绑定 (Strategy SPI，首次发起连接或扫描时按需初始化)
        bind(SerialPortDiscoveryService.class).in(Singleton.class);
        Multibinder<ConnectionProvider> providerBinder = Multibinder.newSetBinder(binder(), ConnectionProvider.class);
        providerBinder.addBinding().to(SshConnectionProvider.class);
        providerBinder.addBinding().to(LocalConnectionProvider.class);
        providerBinder.addBinding().to(ContainerConnectionProvider.class);
        providerBinder.addBinding().to(SerialConnectionProvider.class);
        bind(ConnectionManager.class).in(Singleton.class);
        bind(ContainerDiscoveryService.class).in(Singleton.class);

        // 领域服务绑定
        bind(SessionHierarchyService.class)
                .to(SessionHierarchyServiceImpl.class)
                .asEagerSingleton();
        bind(ConfigImportExportService.class)
                .to(ConfigImportExportServiceImpl.class)
                .in(Singleton.class);

        // 命令执行责任链管道与过滤器 (Pipeline / Chain of Responsibility)
        Multibinder<CommandFilter> filterBinder =
                Multibinder.newSetBinder(binder(), CommandFilter.class);
        filterBinder.addBinding().to(VariableInterpolationFilter.class);
        filterBinder.addBinding().to(DangerousCommandFilter.class);
        filterBinder.addBinding().to(HistoryAuditFilter.class);
        bind(CommandPipeline.class)
                .to(DefaultCommandPipeline.class)
                .in(Singleton.class);

        // 网络与 SSH 服务（SshService 内部持有会话连接状态，必须绑定为非单例原型作用域，严禁多终端串线共享）
        bind(SshService.class);
        bind(SftpService.class).to(SftpServiceImpl.class).in(Singleton.class);

        // QuickPing 局域网快速 Ping 扫描引擎与跨平台服务（按需懒加载）
        bind(PingEngine.class).to(PlatformPingEngine.class).in(Singleton.class);
        bind(SubnetDiscoveryService.class).in(Singleton.class);
        bind(ArpTableResolver.class).in(Singleton.class);
        bind(PortProbeService.class).in(Singleton.class);
        bind(LanScanCoordinator.class).in(Singleton.class);

        // In-App MCP 核心总线、全量按天操作日志引擎、有界输出缓存、后台作业管理器、安全网关、工具集与本地嵌入式 Server（按需懒加载）
        bind(McpOperationFileLogger.class).in(Singleton.class);
        bind(McpSessionBridge.class).in(Singleton.class);
        bind(McpOutputStore.class).in(Singleton.class);
        bind(McpSecurityGateway.class).in(Singleton.class);
        bind(McpBackgroundJobManager.class).in(Singleton.class);

        Multibinder<McpToolHandler> mcpToolBinder = Multibinder.newSetBinder(binder(), McpToolHandler.class);
        mcpToolBinder.addBinding().to(SessionListTool.class);
        mcpToolBinder.addBinding().to(SessionConnectTool.class);
        mcpToolBinder.addBinding().to(SshBackgroundExecTool.class);
        mcpToolBinder.addBinding().to(SshExecManyTool.class);
        mcpToolBinder.addBinding().to(TerminalSendCommandTool.class);
        mcpToolBinder.addBinding().to(TerminalReadScreenTool.class);
        mcpToolBinder.addBinding().to(ServerMetricsTool.class);
        mcpToolBinder.addBinding().to(SftpFileTool.class);
        mcpToolBinder.addBinding().to(OpenRemoteEditorTool.class);
        mcpToolBinder.addBinding().to(GitStatusTool.class);
        mcpToolBinder.addBinding().to(GitDiffTool.class);
        mcpToolBinder.addBinding().to(RagSearchTool.class);
        mcpToolBinder.addBinding().to(RagSaveRunbookTool.class);
        mcpToolBinder.addBinding().to(LanPingScanTool.class);
        mcpToolBinder.addBinding().to(OutputReadTool.class);
        mcpToolBinder.addBinding().to(JobStartTool.class);
        mcpToolBinder.addBinding().to(JobPollTool.class);
        mcpToolBinder.addBinding().to(JobStopTool.class);
        mcpToolBinder.addBinding().to(PlaybookListTool.class);
        mcpToolBinder.addBinding().to(PlaybookRunTool.class);
        mcpToolBinder.addBinding().to(TunnelListTool.class);
        mcpToolBinder.addBinding().to(TunnelManageTool.class);
        mcpToolBinder.addBinding().to(TerminalSendKeysTool.class);
        mcpToolBinder.addBinding().to(TerminalWaitTool.class);

        bind(HybridRagQueryEngine.class).in(Singleton.class);

        Multibinder<McpResourceProvider> mcpResourceBinder = Multibinder.newSetBinder(binder(), McpResourceProvider.class);
        mcpResourceBinder.addBinding().to(BoviniWorkspaceResourceProvider.class);

        Multibinder<McpPromptProvider> mcpPromptBinder = Multibinder.newSetBinder(binder(), McpPromptProvider.class);
        mcpPromptBinder.addBinding().to(ServerDiagnosePromptProvider.class);
        mcpPromptBinder.addBinding().to(TerminalErrorExplainPromptProvider.class);

        bind(McpCapabilityRegistry.class).in(Singleton.class);
        bind(McpSessionRegistry.class).in(Singleton.class);
        bind(McpExecutionGate.class).in(Singleton.class);
        bind(McpJsonRpcDispatcher.class).in(Singleton.class);
        bind(EmbeddedMcpHttpServer.class).in(Singleton.class);

        // 终端 AI 智能诊断双擎服务（按需懒加载）
        bind(AiDiagnosticService.class).in(Singleton.class);

        // 无服务器端到端加密云同步多后端驱动与核心服务（按需懒加载）
        bind(GitEnvironmentService.class).in(Singleton.class);
        Multibinder<CloudSyncProvider> cloudSyncProviderBinder =
                Multibinder.newSetBinder(binder(), CloudSyncProvider.class);
        cloudSyncProviderBinder.addBinding().to(GistCloudSyncProvider.class);
        cloudSyncProviderBinder.addBinding().to(GitRepoContentsSyncProvider.class);
        cloudSyncProviderBinder.addBinding().to(GitNativeSyncProvider.class);
        cloudSyncProviderBinder.addBinding().to(WebDavCloudSyncProvider.class);
        cloudSyncProviderBinder.addBinding().to(LocalFolderCloudSyncProvider.class);
        bind(SyncSnapshotAssembler.class).in(Singleton.class);
        bind(CloudSyncService.class).to(CloudSyncServiceImpl.class).in(Singleton.class);
    }
}
