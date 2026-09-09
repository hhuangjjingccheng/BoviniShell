package com.jgl.bovinishell.repository;

import com.google.inject.AbstractModule;
import com.google.inject.Guice;
import com.google.inject.Injector;
import com.google.inject.name.Names;
import com.jgl.bovinishell.config.AppConstants;
import com.jgl.bovinishell.core.EventBusManager;
import com.jgl.bovinishell.infrastructure.storage.DataStorageService;
import com.jgl.bovinishell.infrastructure.storage.JsonFileDataStorageService;
import com.jgl.bovinishell.model.CommandCategory;
import com.jgl.bovinishell.model.CommandItem;
import com.jgl.bovinishell.repository.impl.JsonCommandRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.File;
import java.nio.file.Path;
import java.util.List;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.*;

public class CommandRepositoryTest {

    @TempDir
    Path tempDir;

    private CommandRepository repository;

    @BeforeEach
    void setUp() {
        Injector injector = Guice.createInjector(new AbstractModule() {
            @Override
            protected void configure() {
                bindConstant().annotatedWith(Names.named("app.data.dir")).to(tempDir.toString());
                bind(EventBusManager.class).asEagerSingleton();
                bind(DataStorageService.class).to(JsonFileDataStorageService.class).asEagerSingleton();
                bind(CommandRepository.class).to(JsonCommandRepository.class).asEagerSingleton();
            }
        });
        repository = injector.getInstance(CommandRepository.class);
    }

    @Test
    @DisplayName("测试从模板 command_management.json 正确加载预设命令与分类")
    void testLoadDefaultCategoriesFromTemplate() {
        List<CommandCategory> all = repository.findAll();
        assertNotNull(all, "分类列表不应为空");
        assertFalse(all.isEmpty(), "应从模板或默认生成初始分类");

        // 验证默认分类存在
        Optional<CommandCategory> defaultCatOpt = repository.findCategoryByName(AppConstants.DEFAULT_SCRIPT_CATEGORY);
        assertTrue(defaultCatOpt.isPresent(), "必须包含默认分类");

        CommandCategory defaultCat = defaultCatOpt.get();
        assertEquals("默认分类", defaultCat.getName());

        List<CommandItem> commands = defaultCat.getCommands();
        assertNotNull(commands);
        assertTrue(commands.size() >= 3, "默认分类下应至少包含清屏1、清屏2、清屏3三条预置指令");

        CommandItem cmd1 = defaultCat.findCommand("清屏1");
        assertNotNull(cmd1);
        assertEquals("clear", cmd1.getCommandText());
        assertTrue(cmd1.isAppendCr());

        CommandItem cmd2 = defaultCat.findCommand("清屏2");
        assertNotNull(cmd2);
        assertEquals("clear -x", cmd2.getCommandText());
        assertTrue(cmd2.isAppendCr());

        CommandItem cmd3 = defaultCat.findCommand("清屏3");
        assertNotNull(cmd3);
        assertTrue(cmd3.getCommandText().contains("\\033c"));
        assertTrue(cmd3.isAppendCr());
    }

    @Test
    @DisplayName("测试新增分类与命令持久化操作")
    void testAddCategoryAndCommands() {
        repository.addCategory("常用运维");
        List<String> categoryNames = repository.getCategoryNames();
        assertTrue(categoryNames.contains("常用运维"), "新增分类应在分类名称列表中");

        CommandItem item = new CommandItem("系统信息", "uname -a\nuptime\n", false);
        repository.saveOrUpdateCommand("常用运维", item);

        List<CommandItem> opsCommands = repository.findCommandsByCategory("常用运维");
        assertEquals(1, opsCommands.size());
        assertEquals("系统信息", opsCommands.get(0).getName());
        assertEquals("uname -a\nuptime\n", opsCommands.get(0).getCommandText());
        assertFalse(opsCommands.get(0).isAppendCr());
    }

    @Test
    @DisplayName("测试更新命令内容与 appendCr 状态")
    void testUpdateCommand() {
        CommandItem item = new CommandItem("测试命令", "echo 1", true);
        repository.saveOrUpdateCommand("默认分类", item);

        CommandItem loaded = repository.findCategoryByName("默认分类").get().findCommand("测试命令");
        assertNotNull(loaded);
        assertEquals("echo 1", loaded.getCommandText());
        assertTrue(loaded.isAppendCr());

        // 更新内容与 appendCr
        loaded.setCommandText("echo 2");
        loaded.setAppendCr(false);
        repository.saveOrUpdateCommand("默认分类", loaded);

        CommandItem updated = repository.findCategoryByName("默认分类").get().findCommand("测试命令");
        assertEquals("echo 2", updated.getCommandText());
        assertFalse(updated.isAppendCr());
    }

    @Test
    @DisplayName("测试删除命令")
    void testDeleteCommand() {
        CommandItem item = new CommandItem("待删除", "rm -rf /tmp/test", true);
        repository.saveOrUpdateCommand("默认分类", item);
        assertNotNull(repository.findCategoryByName("默认分类").get().findCommand("待删除"));

        repository.deleteCommand("默认分类", "待删除");
        assertNull(repository.findCategoryByName("默认分类").get().findCommand("待删除"));
    }

    @Test
    @DisplayName("测试重命名分类与删除分类")
    void testRenameAndDeleteCategory() {
        repository.addCategory("测试分类");
        assertTrue(repository.getCategoryNames().contains("测试分类"));

        repository.renameCategory("测试分类", "重命名分类");
        assertFalse(repository.getCategoryNames().contains("测试分类"));
        assertTrue(repository.getCategoryNames().contains("重命名分类"));

        repository.deleteCategory("重命名分类");
        assertFalse(repository.getCategoryNames().contains("重命名分类"));

        // 验证不能重命名或删除默认分类
        repository.renameCategory("默认分类", "非法分类");
        assertTrue(repository.getCategoryNames().contains("默认分类"));
        assertFalse(repository.getCategoryNames().contains("非法分类"));

        repository.deleteCategory("默认分类");
        assertTrue(repository.getCategoryNames().contains("默认分类"));
    }

    @Test
    @DisplayName("测试开发态双轨同步与沙箱隔离机制")
    void testDevWorkspaceDualSyncAndSandboxing() throws Exception {
        if (repository instanceof JsonCommandRepository jsonRepo) {
            File mockDevFile = new File(tempDir.toFile(), "mock_dev_command_management.json");
            jsonRepo.setDevFileForTesting(mockDevFile);

            repository.addCategory("运维工具集");
            CommandItem cmd = new CommandItem("查看磁盘", "df -h", true);
            repository.saveOrUpdateCommand("运维工具集", cmd);

            assertTrue(mockDevFile.exists(), "开发态双向同步文件必须生成");
            String devContent = java.nio.file.Files.readString(mockDevFile.toPath(), java.nio.charset.StandardCharsets.UTF_8);
            assertTrue(devContent.contains("运维工具集"), "开发态同步文件应包含新增分类");
            assertTrue(devContent.contains("查看磁盘"), "开发态同步文件应包含新增命令");

            // 重载并验证
            List<CommandCategory> reloaded = jsonRepo.findAll();
            assertTrue(reloaded.stream().anyMatch(c -> "运维工具集".equals(c.getName())));

            // 重置
            jsonRepo.setDevFileForTesting(null);
        }
    }
}
