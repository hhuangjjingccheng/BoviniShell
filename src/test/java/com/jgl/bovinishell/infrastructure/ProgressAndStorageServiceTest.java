package com.jgl.bovinishell.infrastructure;

import com.google.gson.reflect.TypeToken;
import com.jgl.bovinishell.core.progress.ProgressManager;
import com.jgl.bovinishell.core.progress.ProgressTask;
import com.jgl.bovinishell.infrastructure.storage.JsonFileDataStorageService;
import com.jgl.bovinishell.repository.impl.JsonCommandRepository;
import com.jgl.bovinishell.repository.impl.JsonHistoryRepository;
import com.jgl.bovinishell.repository.impl.JsonKeyRepository;
import com.jgl.bovinishell.repository.impl.JsonProjectRepository;
import com.jgl.bovinishell.repository.impl.JsonSessionRepository;
import com.jgl.bovinishell.service.ConfigImportExportService;
import com.jgl.bovinishell.service.impl.ConfigImportExportServiceImpl;
import com.jgl.bovinishell.sync.model.CloudSyncProviderType;
import com.jgl.bovinishell.sync.model.SyncConflictInfo;
import com.jgl.bovinishell.sync.model.SyncStatus;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.File;
import java.io.FileOutputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Map;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.zip.ZipEntry;
import java.util.zip.ZipOutputStream;

import static org.junit.jupiter.api.Assertions.*;

@DisplayName("基础设施存储、后台进度管理器、Zip Bomb 防护与同步模型单元测试")
public class ProgressAndStorageServiceTest {

    @TempDir
    Path tempDir;

    @Test
    @DisplayName("验证 JsonFileDataStorageService 原子读写、HTML 不转义与损坏 JSON 容错兜底")
    void testJsonFileDataStorageServiceAtomicityAndFallback() throws Exception {
        String baseDir = tempDir.toAbsolutePath().toString();
        JsonFileDataStorageService storage = new JsonFileDataStorageService(baseDir);

        Map<String, String> payload = Map.of("token", "ENC(abc==)", "url", "https://a.com?x=1&y=2");
        storage.saveData("sample.json", payload);

        File saved = tempDir.resolve("sample.json").toFile();
        assertTrue(saved.isFile());
        String raw = Files.readString(saved.toPath(), StandardCharsets.UTF_8);
        assertTrue(raw.contains("ENC(abc==)"), "disableHtmlEscaping 应保证 Base64 的 '=' 不被转义为 \\u003d");
        assertFalse(raw.contains("\\u003d"));

        Map<String, String> loaded = storage.loadData("sample.json", null, new TypeToken<Map<String, String>>() {}, Map::of);
        assertEquals("ENC(abc==)", loaded.get("token"));

        // 写入损坏 JSON 应优雅回退至 defaultVal 而不崩溃
        Files.writeString(saved.toPath(), "{broken json", StandardCharsets.UTF_8);
        Map<String, String> fallback = storage.loadData("sample.json", null, new TypeToken<Map<String, String>>() {}, () -> Map.of("k", "fallback"));
        assertEquals("fallback", fallback.get("k"));
    }

    @Test
    @DisplayName("验证 ProgressManager 任务注册、执行、进度更新、取消与自动注销闭环")
    void testProgressManagerLifecycle() throws Exception {
        ProgressManager pm = ProgressManager.getInstance();
        CountDownLatch addedLatch = new CountDownLatch(1);
        CountDownLatch removedLatch = new CountDownLatch(1);
        AtomicBoolean completedFlag = new AtomicBoolean(false);

        String uniqueDesc = "unit-test-task-" + System.nanoTime();
        ProgressManager.ProgressListener listener = new ProgressManager.ProgressListener() {
            @Override
            public void onTaskAdded(ProgressTask task) {
                if (uniqueDesc.equals(task.getDescription())) {
                    addedLatch.countDown();
                }
            }

            @Override
            public void onTaskRemoved(ProgressTask task) {
                if (uniqueDesc.equals(task.getDescription())) {
                    removedLatch.countDown();
                }
            }
        };
        pm.addListener(listener);
        try {
            ProgressTask task = new ProgressTask(uniqueDesc, 100L) {
                @Override
                public void execute() {
                    setStatusMessage("working");
                    setCompletedSize(50L);
                    assertEquals(0.5, getProgress(), 0.01);
                    setProgress(0.8);
                    complete();
                }
            };
            task.setOnCompleteListener(t -> completedFlag.set(true));

            pm.registerTask(task);
            assertTrue(addedLatch.await(3, TimeUnit.SECONDS), "应触发 onTaskAdded");
            assertTrue(removedLatch.await(3, TimeUnit.SECONDS), "任务完成后应自动注销并触发 onTaskRemoved");
            assertTrue(completedFlag.get());
            assertTrue(task.isCompleted());
            assertNull(pm.getTask(uniqueDesc));
        } finally {
            pm.removeListener(listener);
        }
    }

    @Test
    @DisplayName("验证 ConfigImportExportServiceImpl 防护超大单文件 JSON 导入以杜绝 OOM")
    void testImportRejectsOversizedJsonFile() throws Exception {
        String base = tempDir.toAbsolutePath().toString();
        JsonFileDataStorageService storage = new JsonFileDataStorageService(base);
        ConfigImportExportServiceImpl svc = new ConfigImportExportServiceImpl(
                new JsonCommandRepository(storage, base),
                new JsonHistoryRepository(storage, base),
                new JsonKeyRepository(storage, base),
                new JsonProjectRepository(storage, base),
                new JsonSessionRepository(storage, base),
                storage, base
        );

        File hugeJson = tempDir.resolve("sessions.json").toFile();
        try (java.io.RandomAccessFile raf = new java.io.RandomAccessFile(hugeJson, "rw")) {
            raf.setLength(33L * 1024 * 1024); // 33 MB > 32 MB limit
        }
        ConfigImportExportService.ImportResult res = svc.importSingle(
                ConfigImportExportService.ConfigFileType.SESSIONS, hugeJson, ConfigImportExportService.ImportStrategy.OVERWRITE);
        assertFalse(res.isSuccess(), "超过 32 MB 的单文件 JSON 必须被拦截拒绝");
        assertTrue(res.getErrorMessage().contains("安全上限"));

        // 构造合法小 ZIP 验证 inspectZip 正常工作
        File okZip = tempDir.resolve("small.zip").toFile();
        try (ZipOutputStream zos = new ZipOutputStream(new FileOutputStream(okZip), StandardCharsets.UTF_8)) {
            zos.putNextEntry(new ZipEntry("project_management.json"));
            zos.write("[\"default\",\"ops\"]".getBytes(StandardCharsets.UTF_8));
            zos.closeEntry();
        }
        Map<ConfigImportExportService.ConfigFileType, Integer> inspected = svc.inspectZip(okZip);
        assertEquals(2, inspected.get(ConfigImportExportService.ConfigFileType.PROJECTS));
    }

    @Test
    @DisplayName("验证 SyncConflictInfo / SyncStatus / CloudSyncProviderType 模型契约")
    void testSyncModelsContract() {
        SyncConflictInfo conflict = new SyncConflictInfo(
                "mac-air", "win-work", 7L, "2026-11-24 12:00:00",
                Map.of(ConfigImportExportService.ConfigFileType.SESSIONS, 3),
                Map.of(ConfigImportExportService.ConfigFileType.SESSIONS, 5)
        );
        assertEquals("mac-air", conflict.localDeviceName());
        assertEquals("win-work", conflict.remoteDeviceName());
        assertEquals(7L, conflict.remoteRevision());
        assertEquals(3, conflict.localRecordCounts().get(ConfigImportExportService.ConfigFileType.SESSIONS));
        assertEquals(5, conflict.remoteRecordCounts().get(ConfigImportExportService.ConfigFileType.SESSIONS));

        assertTrue(CloudSyncProviderType.GITHUB_REPO.isGitRepositoryMode());
        assertTrue(CloudSyncProviderType.GIT_NATIVE.isGitRepositoryMode());
        assertFalse(CloudSyncProviderType.GITHUB_GIST.isGitRepositoryMode());
        assertNotNull(SyncStatus.valueOf("UP_TO_DATE"));
    }
}
