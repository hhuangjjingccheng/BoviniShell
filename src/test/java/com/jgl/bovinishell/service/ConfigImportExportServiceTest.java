package com.jgl.bovinishell.service;

import com.jgl.bovinishell.config.KeyConfig;
import com.jgl.bovinishell.config.SessionConfig;
import com.jgl.bovinishell.infrastructure.storage.JsonFileDataStorageService;
import com.jgl.bovinishell.model.CommandCategory;
import com.jgl.bovinishell.model.CommandItem;
import com.jgl.bovinishell.repository.impl.JsonCommandRepository;
import com.jgl.bovinishell.repository.impl.JsonHistoryRepository;
import com.jgl.bovinishell.repository.impl.JsonKeyRepository;
import com.jgl.bovinishell.repository.impl.JsonProjectRepository;
import com.jgl.bovinishell.repository.impl.JsonSessionRepository;
import com.jgl.bovinishell.service.impl.ConfigImportExportServiceImpl;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.File;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.EnumSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.*;

public class ConfigImportExportServiceTest {

    @TempDir
    Path tempDir;

    private JsonCommandRepository commandRepository;
    private JsonHistoryRepository historyRepository;
    private JsonKeyRepository keyRepository;
    private JsonProjectRepository projectRepository;
    private JsonSessionRepository sessionRepository;
    private ConfigImportExportService importExportService;

    @BeforeEach
    void setUp() {
        String dataDir = tempDir.resolve("data").toString();
        JsonFileDataStorageService storage = new JsonFileDataStorageService(dataDir);

        commandRepository = new JsonCommandRepository(storage, dataDir);
        historyRepository = new JsonHistoryRepository(storage, dataDir);
        keyRepository = new JsonKeyRepository(storage, dataDir);
        projectRepository = new JsonProjectRepository(storage, dataDir);
        sessionRepository = new JsonSessionRepository(storage);

        importExportService = new ConfigImportExportServiceImpl(
                commandRepository,
                historyRepository,
                keyRepository,
                projectRepository,
                sessionRepository,
                storage,
                dataDir
        );

        // 初始化模拟数据
        List<CommandCategory> cats = new ArrayList<>();
        List<CommandItem> items = new ArrayList<>();
        items.add(new CommandItem("ls cmd", "ls -la", true));
        cats.add(new CommandCategory("DevOps", items));
        commandRepository.saveAll(cats);

        List<String> history = List.of("docker ps", "kubectl get pods", "tail -f app.log");
        historyRepository.saveAll(history);

        List<KeyConfig> keys = List.of(new KeyConfig("prod-key", "/keys/prod.pem"));
        keyRepository.saveAll(keys);

        List<String> projects = List.of("default", "backend", "frontend");
        projectRepository.saveAll(projects);

        List<SessionConfig> sessions = new ArrayList<>();
        SessionConfig s1 = new SessionConfig();
        s1.setId("s1");
        s1.setName("Prod-Server");
        s1.setHost("10.0.0.1");
        s1.setPort(22);
        s1.setUsername("root");
        s1.setPassword("secret");
        s1.setFolderName("backend");
        sessions.add(s1);
        sessionRepository.saveAll(sessions);
    }

    @Test
    void testExportAllToZipAndInspect() {
        File zipFile = tempDir.resolve("export.zip").toFile();
        Set<ConfigImportExportService.ConfigFileType> allTypes = EnumSet.allOf(ConfigImportExportService.ConfigFileType.class);

        ConfigImportExportService.ExportResult exportResult = importExportService.exportToZip(zipFile, allTypes);
        assertTrue(exportResult.isSuccess(), "Export to zip should succeed: " + exportResult.getErrorMessage());
        assertTrue(zipFile.exists());
        assertTrue(zipFile.length() > 0);
        assertEquals(5, exportResult.getExportedFilesCount());

        // 预检 inspectZip
        Map<ConfigImportExportService.ConfigFileType, Integer> inspected = importExportService.inspectZip(zipFile);
        assertEquals(5, inspected.size());
        assertTrue(inspected.containsKey(ConfigImportExportService.ConfigFileType.COMMANDS));
        assertTrue(inspected.containsKey(ConfigImportExportService.ConfigFileType.SESSIONS));
        assertTrue(inspected.containsKey(ConfigImportExportService.ConfigFileType.HISTORY));
        assertTrue(inspected.containsKey(ConfigImportExportService.ConfigFileType.KEYS));
        assertTrue(inspected.containsKey(ConfigImportExportService.ConfigFileType.PROJECTS));
    }

    @Test
    void testImportFromZipOverwrite() {
        File zipFile = tempDir.resolve("backup.zip").toFile();
        importExportService.exportToZip(zipFile, EnumSet.allOf(ConfigImportExportService.ConfigFileType.class));

        // 修改当前数据
        projectRepository.saveAll(List.of("default", "temporary"));
        sessionRepository.saveAll(List.of());
        assertEquals(0, sessionRepository.findAll().size());

        // 执行覆盖导入
        ConfigImportExportService.ImportResult importResult = importExportService.importFromZip(
                zipFile,
                ConfigImportExportService.ImportStrategy.OVERWRITE
        );
        assertTrue(importResult.isSuccess(), "Import from zip should succeed: " + importResult.getErrorMessage());
        assertEquals(5, importResult.getImportedFilesCount());

        // 验证恢复
        List<SessionConfig> restoredSessions = sessionRepository.findAll();
        assertEquals(1, restoredSessions.size());
        assertEquals("Prod-Server", restoredSessions.get(0).getName());

        List<String> restoredProjects = projectRepository.findAll();
        assertTrue(restoredProjects.contains("backend"));
        assertTrue(restoredProjects.contains("frontend"));
    }

    @Test
    void testSingleFileExportAndImportMerge() {
        File jsonFile = tempDir.resolve("exported_sessions.json").toFile();
        ConfigImportExportService.ExportResult exportRes = importExportService.exportSingle(
                ConfigImportExportService.ConfigFileType.SESSIONS,
                jsonFile
        );
        assertTrue(exportRes.isSuccess());
        assertTrue(jsonFile.exists());

        // 新增一个本地会话
        List<SessionConfig> current = new ArrayList<>(sessionRepository.findAll());
        SessionConfig s2 = new SessionConfig();
        s2.setId("s2");
        s2.setName("New-Server");
        s2.setHost("192.168.1.100");
        s2.setPort(22);
        s2.setUsername("admin");
        s2.setPassword("123");
        s2.setFolderName("default");
        current.add(s2);
        sessionRepository.saveAll(current);
        assertEquals(2, sessionRepository.findAll().size());

        // 自动探测类型
        ConfigImportExportService.ConfigFileType detected = importExportService.detectConfigFileType(jsonFile);
        assertEquals(ConfigImportExportService.ConfigFileType.SESSIONS, detected);

        // 增量合并导入
        ConfigImportExportService.ImportResult importRes = importExportService.importSingle(
                ConfigImportExportService.ConfigFileType.SESSIONS,
                jsonFile,
                ConfigImportExportService.ImportStrategy.MERGE
        );
        assertTrue(importRes.isSuccess());

        // 应该保留两个会话
        List<SessionConfig> merged = sessionRepository.findAll();
        assertEquals(2, merged.size());
        assertTrue(merged.stream().anyMatch(s -> "Prod-Server".equals(s.getName())));
        assertTrue(merged.stream().anyMatch(s -> "New-Server".equals(s.getName())));
    }

    @Test
    void testInvalidJsonValidationRejection() throws Exception {
        File badJson = tempDir.resolve("corrupted.json").toFile();
        Files.writeString(badJson.toPath(), "{ \"not\": \"an array\" }");

        ConfigImportExportService.ImportResult res = importExportService.importSingle(
                ConfigImportExportService.ConfigFileType.SESSIONS,
                badJson,
                ConfigImportExportService.ImportStrategy.OVERWRITE
        );
        assertFalse(res.isSuccess(), "Invalid JSON should be rejected");
        assertTrue(res.getErrorMessage().contains("array"));
    }

    @Test
    void testZipSlipPathTraversalProtection() throws Exception {
        File maliciousZip = tempDir.resolve("malicious.zip").toFile();
        try (java.util.zip.ZipOutputStream zos = new java.util.zip.ZipOutputStream(new java.io.FileOutputStream(maliciousZip))) {
            // 构造包含路径穿越的恶意条目
            java.util.zip.ZipEntry badEntry = new java.util.zip.ZipEntry("../../etc/sessions.json");
            zos.putNextEntry(badEntry);
            zos.write("[{\"id\":\"evil\",\"name\":\"Evil\",\"host\":\"1.1.1.1\",\"port\":22}]".getBytes(java.nio.charset.StandardCharsets.UTF_8));
            zos.closeEntry();
        }

        // 验证探测：路径穿越条目被安全跳过，不被误识别或提取
        Map<ConfigImportExportService.ConfigFileType, Integer> inspectMap = importExportService.inspectZip(maliciousZip);
        assertTrue(inspectMap.isEmpty(), "Malicious traversal entry should be ignored during inspect");

        // 验证导入：恶意条目被拦截，返回无可识别合法配置文件的失败信息
        ConfigImportExportService.ImportResult result = importExportService.importFromZip(
                maliciousZip,
                ConfigImportExportService.ImportStrategy.OVERWRITE
        );
        assertFalse(result.isSuccess(), "Malicious zip import should fail safely");
        assertTrue(result.getErrorMessage().contains("No recognizable"), "Should indicate no valid configs found");
    }
}
