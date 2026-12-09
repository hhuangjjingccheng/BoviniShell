package com.jgl.bovinishell.sync;

import com.jgl.bovinishell.config.CloudSyncConfig;
import com.jgl.bovinishell.infrastructure.storage.JsonFileDataStorageService;
import com.jgl.bovinishell.repository.impl.JsonCommandRepository;
import com.jgl.bovinishell.repository.impl.JsonHistoryRepository;
import com.jgl.bovinishell.repository.impl.JsonKeyRepository;
import com.jgl.bovinishell.repository.impl.JsonProjectRepository;
import com.jgl.bovinishell.repository.impl.JsonSessionRepository;
import com.jgl.bovinishell.service.ConfigImportExportService;
import com.jgl.bovinishell.service.impl.ConfigImportExportServiceImpl;
import com.jgl.bovinishell.sync.snapshot.SyncSnapshotAssembler;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.lang.reflect.Proxy;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.concurrent.atomic.AtomicInteger;

import static org.junit.jupiter.api.Assertions.assertEquals;

/**
 * 工作区同步不应因「仅含 default 的工程列表」反复导入并广播保存事件。
 */
public class SyncSnapshotWorkingTreeLoopTest {

    @TempDir
    Path dataDir;

    @Test
    @DisplayName("回归：工作区工程列表只有 default 时，重复同步不得反复触发 project_management.json 导入")
    void defaultOnlyProjectFileMustNotTriggerRepeatedImports() throws Exception {
        String base = dataDir.toAbsolutePath().toString();
        JsonFileDataStorageService storage = new JsonFileDataStorageService(base);
        JsonCommandRepository cmdRepo = new JsonCommandRepository(storage, base);
        JsonHistoryRepository histRepo = new JsonHistoryRepository(storage, base);
        JsonKeyRepository keyRepo = new JsonKeyRepository(storage, base);
        JsonProjectRepository projRepo = new JsonProjectRepository(storage, base);
        JsonSessionRepository sessRepo = new JsonSessionRepository(storage, base);
        ConfigImportExportServiceImpl realService = new ConfigImportExportServiceImpl(
                cmdRepo, histRepo, keyRepo, projRepo, sessRepo, storage, base);

        AtomicInteger projectImports = new AtomicInteger();
        ConfigImportExportService countingService = (ConfigImportExportService) Proxy.newProxyInstance(
                ConfigImportExportService.class.getClassLoader(),
                new Class<?>[]{ConfigImportExportService.class},
                (proxy, method, args) -> {
                    if ("importSingle".equals(method.getName())
                            && args != null && args.length > 0
                            && args[0] == ConfigImportExportService.ConfigFileType.PROJECTS) {
                        projectImports.incrementAndGet();
                    }
                    return method.invoke(realService, args);
                });

        SyncSnapshotAssembler assembler = new SyncSnapshotAssembler(
                cmdRepo, histRepo, keyRepo, projRepo, sessRepo, countingService, base);
        Files.writeString(dataDir.resolve("project_management.json"), "[\n  \"default\"\n]");

        CloudSyncConfig cfg = new CloudSyncConfig();
        cfg.setSyncProjects(true);
        cfg.setSyncKeys(false);
        cfg.setSyncSessions(false);
        cfg.setSyncCommands(false);
        cfg.setSyncHistory(false);

        assembler.syncWorkingTreeFromRepositories(dataDir.toFile(), cfg);
        assembler.syncWorkingTreeFromRepositories(dataDir.toFile(), cfg);

        assertEquals(0, projectImports.get(),
                "仅包含 default 的工程文件不得被反复导入，否则会形成 LocalDataSavedEvent 导入风暴");
    }
}
