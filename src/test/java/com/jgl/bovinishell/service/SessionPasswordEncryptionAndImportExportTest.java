package com.jgl.bovinishell.service;

import com.jgl.bovinishell.config.SessionConfig;
import com.jgl.bovinishell.infrastructure.storage.JsonFileDataStorageService;
import com.jgl.bovinishell.repository.impl.*;
import com.jgl.bovinishell.service.impl.ConfigImportExportServiceImpl;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.File;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.EnumSet;
import java.util.List;
import java.util.zip.ZipEntry;
import java.util.zip.ZipInputStream;

import static org.junit.jupiter.api.Assertions.*;

class SessionPasswordEncryptionAndImportExportTest {

    @TempDir
    Path tempDir;

    private JsonSessionRepository sessionRepository;
    private ConfigImportExportService importExportService;
    private Path dataDir;

    @BeforeEach
    void setUp() {
        dataDir = tempDir.resolve("app_data");
        JsonFileDataStorageService storage = new JsonFileDataStorageService(dataDir.toString());

        JsonCommandRepository commandRepo = new JsonCommandRepository(storage, dataDir.toString());
        JsonHistoryRepository historyRepo = new JsonHistoryRepository(storage, dataDir.toString());
        JsonKeyRepository keyRepo = new JsonKeyRepository(storage, dataDir.toString());
        JsonProjectRepository projectRepo = new JsonProjectRepository(storage, dataDir.toString());
        sessionRepository = new JsonSessionRepository(storage, dataDir.toString());

        importExportService = new ConfigImportExportServiceImpl(
                commandRepo,
                historyRepo,
                keyRepo,
                projectRepo,
                sessionRepository,
                storage,
                dataDir.toString()
        );
        sessionRepository.saveAll(new ArrayList<>());
    }

    @Test
    void testSessionRepositorySavesEncryptedPasswordAndLoadsPlaintext() throws Exception {
        SessionConfig s = new SessionConfig();
        s.setId("sess-1");
        s.setName("Production-Node");
        s.setHost("192.168.10.50");
        s.setPort(22);
        s.setUsername("deploy");
        s.setPassword("MySuperSecretPass!2026");
        s.setFolderName("Servers");

        sessionRepository.save(s);

        // 1. 验证磁盘上的 sessions.json 物理文件
        File diskFile = dataDir.resolve("sessions.json").toFile();
        assertTrue(diskFile.exists(), "sessions.json 必须存在");
        String jsonContent = Files.readString(diskFile.toPath(), StandardCharsets.UTF_8);

        // 验证：密码必须是 ENC(...) 密文，绝不能出现原始明文
        assertFalse(jsonContent.contains("MySuperSecretPass!2026"), "磁盘文件绝不能包含明文密码");
        assertTrue(jsonContent.contains("\"password\": \"ENC("), "磁盘文件必须包含 ENC( 密文密码");

        // 验证：仅加密密码，其他字段保持明文易读
        assertTrue(jsonContent.contains("\"host\": \"192.168.10.50\""), "host 字段必须为明文");
        assertTrue(jsonContent.contains("\"username\": \"deploy\""), "username 字段必须为明文");
        assertTrue(jsonContent.contains("\"folderName\": \"Servers\""), "folderName 字段必须为明文");

        // 2. 验证通过 repository.findAll() 重新加载时，自动解密为明文
        List<SessionConfig> loaded = sessionRepository.findAll();
        assertEquals(1, loaded.size());
        SessionConfig loadedSession = loaded.get(0);
        assertEquals("MySuperSecretPass!2026", loadedSession.getPassword(), "内存中读取的密码必须自动还原为明文");
        assertEquals("192.168.10.50", loadedSession.getHost());
        assertEquals("deploy", loadedSession.getUsername());
    }

    @Test
    void testUnencryptedPasswordRejection() throws Exception {
        // 模拟外部写入包含非 ENC 密文的 sessions.json
        File diskFile = dataDir.resolve("sessions.json").toFile();
        diskFile.getParentFile().mkdirs();
        String unencryptedJson = """
                [
                  {
                    "id": "bad-1",
                    "name": "Bad-Server",
                    "host": "10.0.0.1",
                    "port": 22,
                    "username": "root",
                    "password": "unencrypted_password",
                    "folderName": "default"
                  }
                ]
                """;
        Files.writeString(diskFile.toPath(), unencryptedJson, StandardCharsets.UTF_8);

        // 不再向下兼容明文，读取未加密密码应直接抛出异常被拒绝
        assertThrows(IllegalArgumentException.class, () -> sessionRepository.findAll());
    }

    @Test
    void testExportToZipContainsEncryptedPasswordAndImportsProperly() throws Exception {
        SessionConfig s = new SessionConfig();
        s.setId("sess-export");
        s.setName("Export-Target");
        s.setHost("47.99.33.228");
        s.setPort(22);
        s.setUsername("admin");
        s.setPassword("ExportPassword@888");
        s.setFolderName("default");
        sessionRepository.save(s);

        File zipFile = tempDir.resolve("test_export.zip").toFile();
        ConfigImportExportService.ExportResult exportRes = importExportService.exportToZip(
                zipFile,
                EnumSet.of(ConfigImportExportService.ConfigFileType.SESSIONS)
        );
        assertTrue(exportRes.isSuccess());

        // 1. 验证 ZIP 包内的 sessions.json 密码为密文
        String zipSessionJson = null;
        try (ZipInputStream zis = new ZipInputStream(Files.newInputStream(zipFile.toPath()), StandardCharsets.UTF_8)) {
            ZipEntry entry;
            while ((entry = zis.getNextEntry()) != null) {
                if ("sessions.json".equals(entry.getName())) {
                    zipSessionJson = new String(zis.readAllBytes(), StandardCharsets.UTF_8);
                    break;
                }
            }
        }
        assertNotNull(zipSessionJson, "ZIP 包中必须包含 sessions.json");
        assertFalse(zipSessionJson.contains("ExportPassword@888"), "导出的 ZIP 中绝不能含有明文密码");
        assertTrue(zipSessionJson.contains("\"password\": \"ENC("), "导出的 ZIP 中密码必须加密");
        assertTrue(zipSessionJson.contains("\"host\": \"47.99.33.228\""), "导出的 host 保持明文");

        // 2. 清空仓储，模拟在另一台机器导入 ZIP
        sessionRepository.saveAll(new ArrayList<>());
        assertEquals(0, sessionRepository.findAll().size());

        ConfigImportExportService.ImportResult importRes = importExportService.importFromZip(
                zipFile,
                ConfigImportExportService.ImportStrategy.OVERWRITE
        );
        assertTrue(importRes.isSuccess());

        // 验证导入后会话与密码完整恢复（明文可用）
        List<SessionConfig> restored = sessionRepository.findAll();
        assertEquals(1, restored.size());
        assertEquals("ExportPassword@888", restored.get(0).getPassword(), "跨机导入后密码应能无缝还原");
        assertEquals("47.99.33.228", restored.get(0).getHost());
    }

    @Test
    void testSingleFileExportAndImportStrictRejection() throws Exception {
        SessionConfig s = new SessionConfig();
        s.setId("sess-single");
        s.setName("Single-Export");
        s.setHost("8.8.8.8");
        s.setPort(22);
        s.setUsername("root");
        s.setPassword("SinglePass#123");
        sessionRepository.save(s);

        // 单文件导出
        File singleExportJson = tempDir.resolve("exported_single.json").toFile();
        ConfigImportExportService.ExportResult exportResult = importExportService.exportSingle(
                ConfigImportExportService.ConfigFileType.SESSIONS,
                singleExportJson
        );
        assertTrue(exportResult.isSuccess());

        String json = Files.readString(singleExportJson.toPath(), StandardCharsets.UTF_8);
        assertFalse(json.contains("SinglePass#123"), "单文件导出中密码必须为密文");
        assertTrue(json.contains("ENC("));

        // 导入合法的加密单文件
        sessionRepository.saveAll(new ArrayList<>());
        ConfigImportExportService.ImportResult importResult = importExportService.importSingle(
                ConfigImportExportService.ConfigFileType.SESSIONS,
                singleExportJson,
                ConfigImportExportService.ImportStrategy.OVERWRITE
        );
        assertTrue(importResult.isSuccess());
        List<SessionConfig> restored = sessionRepository.findAll();
        assertEquals(1, restored.size());
        assertEquals("SinglePass#123", restored.get(0).getPassword());

        // 验证外部明文 JSON 导入时应当被拒绝失败（不向下兼容明文）
        File externalLegacyJson = tempDir.resolve("external_legacy.json").toFile();
        String legacyContent = """
                [
                  {
                    "id": "ext-1",
                    "name": "External-Host",
                    "host": "1.1.1.1",
                    "port": 22,
                    "username": "user",
                    "password": "plain_external_pwd",
                    "folderName": "External"
                  }
                ]
                """;
        Files.writeString(externalLegacyJson.toPath(), legacyContent, StandardCharsets.UTF_8);

        ConfigImportExportService.ImportResult failResult = importExportService.importSingle(
                ConfigImportExportService.ConfigFileType.SESSIONS,
                externalLegacyJson,
                ConfigImportExportService.ImportStrategy.MERGE
        );
        assertFalse(failResult.isSuccess(), "导入未加密密码必须失败");
    }
}
