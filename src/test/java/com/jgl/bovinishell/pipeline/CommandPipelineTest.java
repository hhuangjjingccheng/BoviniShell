package com.jgl.bovinishell.pipeline;

import com.google.inject.AbstractModule;
import com.google.inject.Guice;
import com.google.inject.Injector;
import com.google.inject.multibindings.Multibinder;
import com.google.inject.name.Names;
import com.jgl.bovinishell.config.SessionConfig;
import com.jgl.bovinishell.core.AppContext;
import com.jgl.bovinishell.core.event.SendCommandEvent;
import com.jgl.bovinishell.infrastructure.storage.DataStorageService;
import com.jgl.bovinishell.infrastructure.storage.JsonFileDataStorageService;
import com.jgl.bovinishell.pipeline.filter.DangerousCommandFilter;
import com.jgl.bovinishell.pipeline.filter.HistoryAuditFilter;
import com.jgl.bovinishell.pipeline.filter.VariableInterpolationFilter;
import com.jgl.bovinishell.pipeline.impl.DefaultCommandPipeline;
import com.jgl.bovinishell.repository.HistoryRepository;
import com.jgl.bovinishell.repository.impl.JsonHistoryRepository;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.*;

/**
 * 阶段四架构演进单元测试：
 * 验证命令执行管线 (Command Pipeline / 责任链模式)、内置过滤器（宏插值、高危防护、历史审计）。
 */
class CommandPipelineTest {

    @TempDir
    static Path tempDir;

    private HistoryRepository historyRepository;
    private VariableInterpolationFilter interpolationFilter;
    private DangerousCommandFilter dangerousFilter;
    private HistoryAuditFilter historyAuditFilter;
    private DefaultCommandPipeline pipeline;

    @BeforeEach
    void setUp() {
        DataStorageService storageService = new JsonFileDataStorageService(tempDir.toAbsolutePath().toString());
        historyRepository = new JsonHistoryRepository(storageService);

        interpolationFilter = new VariableInterpolationFilter();
        dangerousFilter = new DangerousCommandFilter();
        historyAuditFilter = new HistoryAuditFilter(historyRepository);

        pipeline = new DefaultCommandPipeline(Set.of(interpolationFilter, dangerousFilter, historyAuditFilter));
    }

    @AfterEach
    void tearDown() {
        if (historyRepository instanceof JsonHistoryRepository jsonRepo) {
            jsonRepo.awaitPendingWrites(5, java.util.concurrent.TimeUnit.SECONDS);
        }
        AppContext.shutdown();
    }

    @AfterAll
    static void tearDownAll() {
        AppContext.shutdown();
    }

    @Test
    void testVariableInterpolation() {
        SessionConfig config = new SessionConfig();
        config.setName("Production Server");
        config.setHost("192.168.10.50");
        config.setPort(2222);
        config.setUsername("admin");
        config.setFolderName("ProdEnv");

        String templateCmd = "curl http://${HOST}:${PORT}/health -u ${USER} -H 'X-Env: ${FOLDER}'";
        CommandExecutionContext ctx = pipeline.execute(
                templateCmd,
                SendCommandEvent.Target.CURRENT_SESSION,
                config
        );

        assertNotNull(ctx);
        assertFalse(ctx.isCancelled());
        assertFalse(ctx.isDangerous());
        assertEquals("curl http://192.168.10.50:2222/health -u admin -H 'X-Env: ProdEnv'", ctx.getProcessedCommand());

        // 验证日期内置宏
        String dateCmd = "backup_dump_${DATE}.sql";
        CommandExecutionContext dateCtx = pipeline.execute(
                dateCmd,
                SendCommandEvent.Target.CURRENT_SESSION,
                config
        );
        String today = LocalDate.now().toString();
        assertEquals("backup_dump_" + today + ".sql", dateCtx.getProcessedCommand());

        // 验证未知占位符保持原样
        String unknownCmd = "echo ${UNKNOWN_KEY}";
        CommandExecutionContext unkCtx = pipeline.execute(
                unknownCmd,
                SendCommandEvent.Target.CURRENT_SESSION,
                config
        );
        assertEquals("echo ${UNKNOWN_KEY}", unkCtx.getProcessedCommand());
    }

    @Test
    void testDangerousCommandDetection() {
        SessionConfig config = new SessionConfig();
        config.setHost("10.0.0.1");

        // 1. 测试根目录递归删除
        CommandExecutionContext rmCtx = pipeline.execute(
                "rm -rf /",
                SendCommandEvent.Target.CURRENT_SESSION,
                config
        );
        assertTrue(rmCtx.isDangerous(), "rm -rf / should be flagged as dangerous");
        assertNotNull(rmCtx.getDangerReason());

        // 2. 测试带空格/通配符的删除
        CommandExecutionContext rmWildcardCtx = pipeline.execute(
                "sudo rm -rf /*",
                SendCommandEvent.Target.CURRENT_SESSION,
                config
        );
        assertTrue(rmWildcardCtx.isDangerous(), "rm -rf /* should be flagged as dangerous");

        // 2.1 变种测试：-fr, -r -f, /bin/rm, 引号命令
        assertTrue(pipeline.execute("rm -fr /", SendCommandEvent.Target.CURRENT_SESSION, config).isDangerous(), "rm -fr / 应被标记为高危");
        assertTrue(pipeline.execute("rm -r -f /", SendCommandEvent.Target.CURRENT_SESSION, config).isDangerous(), "rm -r -f / 应被标记为高危");
        assertTrue(pipeline.execute("/bin/rm -rf /", SendCommandEvent.Target.CURRENT_SESSION, config).isDangerous(), "/bin/rm -rf / 应被标记为高危");
        assertTrue(pipeline.execute("\"rm\" -rf /", SendCommandEvent.Target.CURRENT_SESSION, config).isDangerous(), "\"rm\" -rf / 应被标记为高危");
        assertTrue(pipeline.execute("rm --no-preserve-root -rf /", SendCommandEvent.Target.CURRENT_SESSION, config).isDangerous(), "rm --no-preserve-root 应被标记为高危");

        // 3. 测试格式化磁盘
        CommandExecutionContext mkfsCtx = pipeline.execute(
                "mkfs.ext4 /dev/nvme0n1p1",
                SendCommandEvent.Target.CURRENT_SESSION,
                config
        );
        assertTrue(mkfsCtx.isDangerous(), "mkfs should be flagged as dangerous");

        // 4. 测试整盘写零 (dd)
        CommandExecutionContext ddCtx = pipeline.execute(
                "dd if=/dev/zero of=/dev/sda bs=1M",
                SendCommandEvent.Target.CURRENT_SESSION,
                config
        );
        assertTrue(ddCtx.isDangerous(), "dd overwrite should be flagged as dangerous");

        // 5. 测试 Linux Fork 炸弹
        CommandExecutionContext forkBombCtx = pipeline.execute(
                ":(){ :|:& };:",
                SendCommandEvent.Target.CURRENT_SESSION,
                config
        );
        assertTrue(forkBombCtx.isDangerous(), "Fork bomb should be flagged as dangerous");

        // 6. 测试无害安全命令，确保不会误报
        CommandExecutionContext safeCtx1 = pipeline.execute(
                "rm -rf ./target/classes",
                SendCommandEvent.Target.CURRENT_SESSION,
                config
        );
        assertFalse(safeCtx1.isDangerous(), "Deleting project local build directory should be safe");

        CommandExecutionContext safeCtx2 = pipeline.execute(
                "tail -f /var/log/syslog",
                SendCommandEvent.Target.CURRENT_SESSION,
                config
        );
        assertFalse(safeCtx2.isDangerous(), "Log viewing should be safe");
    }

    @Test
    void testDangerousCommandInterpolationSafety() {
        SessionConfig config = new SessionConfig();
        config.setHost("/");

        // 当宏展开后形成高危命令，安全检查仍能识别拦截
        String indirectCmd = "rm -rf ${HOST}";
        CommandExecutionContext ctx = pipeline.execute(
                indirectCmd,
                SendCommandEvent.Target.CURRENT_SESSION,
                config
        );
        assertEquals("rm -rf /", ctx.getProcessedCommand());
        assertTrue(ctx.isDangerous(), "Interpolated dangerous command must be caught by safety filter");
    }

    @Test
    void testHistoryAuditFilter() {
        SessionConfig config = new SessionConfig();
        config.setHost("test.com");

        // 1. 正常命令执行后，自动被归档进 HistoryRepository
        pipeline.execute("docker ps -a", SendCommandEvent.Target.CURRENT_SESSION, config);
        pipeline.execute("systemctl status nginx", SendCommandEvent.Target.CURRENT_SESSION, config);

        List<String> history = historyRepository.loadHistory();
        assertTrue(history.contains("systemctl status nginx"));
        assertTrue(history.contains("docker ps -a"));

        // 2. 高危未确认的命令默认不自动入库
        pipeline.execute("rm -rf /", SendCommandEvent.Target.CURRENT_SESSION, config);
        List<String> historyAfterDanger = historyRepository.loadHistory();
        assertFalse(historyAfterDanger.contains("rm -rf /"), "Dangerous unconfirmed command should not be audited");
    }

    @Test
    void testCustomFilterAndCancellation() {
        DefaultCommandPipeline customPipeline = new DefaultCommandPipeline();

        List<String> trace = new ArrayList<>();

        // 注册顺序：无论添加顺序如何，按 order 降序排列
        customPipeline.addFilter(new CommandFilter() {
            @Override
            public int getOrder() {
                return 10;
            }

            @Override
            public void doFilter(CommandExecutionContext context, CommandFilterChain chain) {
                trace.add("filter-10");
                chain.doFilter(context);
            }
        });

        customPipeline.addFilter(new CommandFilter() {
            @Override
            public int getOrder() {
                return 100;
            }

            @Override
            public void doFilter(CommandExecutionContext context, CommandFilterChain chain) {
                trace.add("filter-100");
                // 阻断
                if (context.getRawCommand().startsWith("forbidden")) {
                    context.cancel("Forbidden command detected");
                    return; // 中断调用 chain.doFilter
                }
                chain.doFilter(context);
            }
        });

        customPipeline.addFilter(new CommandFilter() {
            @Override
            public int getOrder() {
                return 50;
            }

            @Override
            public void doFilter(CommandExecutionContext context, CommandFilterChain chain) {
                trace.add("filter-50");
                chain.doFilter(context);
            }
        });

        // 1. 正常执行：按照 100 -> 50 -> 10 执行
        CommandExecutionContext okCtx = customPipeline.execute("normal command", SendCommandEvent.Target.CURRENT_SESSION, null);
        assertFalse(okCtx.isCancelled());
        assertEquals(List.of("filter-100", "filter-50", "filter-10"), trace);

        trace.clear();

        // 2. 阻断执行：filter-100 阻断，50 和 10 不再被调用
        CommandExecutionContext blockedCtx = customPipeline.execute("forbidden test", SendCommandEvent.Target.CURRENT_SESSION, null);
        assertTrue(blockedCtx.isCancelled());
        assertEquals("Forbidden command detected", blockedCtx.getCancelReason());
        assertEquals(List.of("filter-100"), trace);
    }

    @Test
    void testGuiceContainerIntegration() {
        String testDataDir = tempDir.toAbsolutePath().toString();
        Injector testInjector = Guice.createInjector(new AbstractModule() {
            @Override
            protected void configure() {
                bindConstant().annotatedWith(Names.named("app.data.dir")).to(testDataDir);
                bind(DataStorageService.class).to(JsonFileDataStorageService.class).asEagerSingleton();
                bind(HistoryRepository.class).to(JsonHistoryRepository.class).asEagerSingleton();

                Multibinder<CommandFilter> filterBinder = Multibinder.newSetBinder(binder(), CommandFilter.class);
                filterBinder.addBinding().to(VariableInterpolationFilter.class).asEagerSingleton();
                filterBinder.addBinding().to(DangerousCommandFilter.class).asEagerSingleton();
                filterBinder.addBinding().to(HistoryAuditFilter.class).asEagerSingleton();

                bind(CommandPipeline.class).to(DefaultCommandPipeline.class).asEagerSingleton();
            }
        });
        AppContext.setInjectorForTesting(testInjector);

        CommandPipeline containerPipeline = AppContext.getService(CommandPipeline.class);
        assertNotNull(containerPipeline, "CommandPipeline should be resolvable from AppContext");

        List<CommandFilter> filters = containerPipeline.getFilters();
        assertNotNull(filters);
        assertEquals(3, filters.size(), "Should have 3 default filters registered via Multibinder");

        // 验证三类过滤器均成功注册
        boolean hasInterpolation = filters.stream().anyMatch(f -> f instanceof VariableInterpolationFilter);
        boolean hasDangerous = filters.stream().anyMatch(f -> f instanceof DangerousCommandFilter);
        boolean hasHistory = filters.stream().anyMatch(f -> f instanceof HistoryAuditFilter);

        assertTrue(hasInterpolation);
        assertTrue(hasDangerous);
        assertTrue(hasHistory);
    }
}
