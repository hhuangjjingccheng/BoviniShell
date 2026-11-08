package com.jgl.bovinishell.sync;

import com.jgl.bovinishell.config.CloudSyncConfig;
import com.jgl.bovinishell.config.KeyConfig;
import com.jgl.bovinishell.config.PortForwardRule;
import com.jgl.bovinishell.config.SessionConfig;
import com.jgl.bovinishell.infrastructure.storage.JsonFileDataStorageService;
import com.jgl.bovinishell.model.CommandCategory;
import com.jgl.bovinishell.model.CommandItem;
import com.jgl.bovinishell.repository.CommandRepository;
import com.jgl.bovinishell.repository.HistoryRepository;
import com.jgl.bovinishell.repository.KeyRepository;
import com.jgl.bovinishell.repository.ProjectRepository;
import com.jgl.bovinishell.repository.SessionRepository;
import com.jgl.bovinishell.repository.impl.JsonCommandRepository;
import com.jgl.bovinishell.repository.impl.JsonHistoryRepository;
import com.jgl.bovinishell.repository.impl.JsonKeyRepository;
import com.jgl.bovinishell.repository.impl.JsonProjectRepository;
import com.jgl.bovinishell.repository.impl.JsonSessionRepository;
import com.jgl.bovinishell.service.ConfigImportExportService;
import com.jgl.bovinishell.service.ConfigImportExportService.ImportResult;
import com.jgl.bovinishell.service.ConfigImportExportService.ImportStrategy;
import com.jgl.bovinishell.service.impl.ConfigImportExportServiceImpl;
import com.jgl.bovinishell.sync.model.SyncPlainSnapshot;
import com.jgl.bovinishell.sync.snapshot.SyncSnapshotAssembler;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.charset.StandardCharsets;
import java.nio.file.FileSystems;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.attribute.PosixFilePermission;
import java.util.List;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * 跨平台 SSH 私钥打包、异机自动落盘（0600 权限）、路径重映射与规范化摘要一致性测试。
 */
public class SyncSnapshotKeyRemapTest {

    @TempDir
    Path tempRoot;

    @Test
    @DisplayName("模拟设备 A 到异构设备 B：验证 SSH 私钥自动落盘、0600 权限、路径重映射及跨平台 SHA-256 严格一致")
    void testCrossMachinePrivateKeyMaterializationAndRemap() throws Exception {
        Path machineADir = tempRoot.resolve("machineA-mac");
        Path machineBDir = tempRoot.resolve("machineB-win");
        Path externalSshDir = tempRoot.resolve("external-ssh-keys");
        Files.createDirectories(machineADir);
        Files.createDirectories(machineBDir);
        Files.createDirectories(externalSshDir);

        // 1. 在模拟设备 A 上创建真实的 SSH 私钥与公钥文件
        Path origPrivKey = externalSshDir.resolve("id_ed25519_prod");
        Path origPubKey = externalSshDir.resolve("id_ed25519_prod.pub");
        String privContent = "-----BEGIN OPENSSH PRIVATE KEY-----\nb3BlbnNzaC1rZXktdjEAAAAABG5vbmUAAAA=\n-----END OPENSSH PRIVATE KEY-----\n";
        String pubContent = "ssh-ed25519 AAAAC3NzaC1lZDI1NTE5AAAAITestKey user@mac\n";
        Files.writeString(origPrivKey, privContent, StandardCharsets.UTF_8);
        Files.writeString(origPubKey, pubContent, StandardCharsets.UTF_8);

        WorkspaceEnv envA = createIsolatedWorkspace(machineADir);
        envA.projectRepo.saveAll(List.of("default", "prod-cluster"));
        envA.keyRepo.saveAll(List.of(new KeyConfig("prod-ed25519", origPrivKey.toString())));

        SessionConfig jumpHost = new SessionConfig();
        jumpHost.setId("sess-jump-01");
        jumpHost.setName("Bastion-Jump");
        jumpHost.setHost("203.0.113.10");
        jumpHost.setPort(22);
        jumpHost.setUsername("ops");
        jumpHost.setPrivateKeyPath(origPrivKey.toString());

        SessionConfig appNode = new SessionConfig();
        appNode.setId("sess-app-01");
        appNode.setName("App-Server-01");
        appNode.setHost("10.10.1.25");
        appNode.setPort(22);
        appNode.setUsername("ubuntu");
        appNode.setPassword("App#Pass2026");
        appNode.setPrivateKeyPath(origPrivKey.toString());
        appNode.setJumpSessionId("sess-jump-01");
        appNode.setPortForwardRules(List.of(
                new PortForwardRule("MySQL-Local", PortForwardRule.ForwardType.LOCAL, "127.0.0.1", 13306, "127.0.0.1", 3306, true)
        ));
        envA.sessionRepo.saveAll(List.of(jumpHost, appNode));

        envA.commandRepo.saveAll(List.of(
                new CommandCategory("运维巡检", List.of(new CommandItem("查看负载", "uptime && free -m", true)))
        ));

        CloudSyncConfig syncCfg = new CloudSyncConfig();
        syncCfg.setEnabled(true);
        syncCfg.setIncludePrivateKeyFiles(true);

        // 2. 在设备 A 上打包快照并记录跨平台规范化摘要
        SyncPlainSnapshot snapshotA = envA.assembler.buildLocalSnapshot(syncCfg);
        String shaOnMachineA = snapshotA.getCanonicalSha256();
        String serializedJson = envA.assembler.toJson(snapshotA);
        assertEquals(1, snapshotA.getKeyBlobs().size(), "相同指纹私钥被多个会话引用时应去重仅打包 1 份");

        // 3. 删除外部原始私钥文件，模拟另一台完全不存在该路径的异构设备 B
        Files.delete(origPrivKey);
        Files.delete(origPubKey);
        assertFalse(Files.exists(origPrivKey));

        WorkspaceEnv envB = createIsolatedWorkspace(machineBDir);
        SyncPlainSnapshot parsedOnB = envB.assembler.fromJsonAndVerify(serializedJson, shaOnMachineA);
        ImportResult applyRes = envB.assembler.applyRemoteSnapshot(parsedOnB, ImportStrategy.OVERWRITE, true);
        assertTrue(applyRes.isSuccess(), "异机快照恢复应当成功");

        // 4. 验证设备 B 上私钥与公钥已自动落地至受管目录 synced-keys 且路径完成重映射
        List<KeyConfig> keysOnB = envB.keyRepo.findAll();
        assertEquals(1, keysOnB.size());
        String remappedPath = keysOnB.get(0).getPath();
        assertNotEquals(origPrivKey.toString(), remappedPath, "原路径不存在时必须自动重映射到受管密钥目录");
        assertTrue(remappedPath.contains("synced-keys"));

        Path materializedPriv = Path.of(remappedPath);
        Path materializedPub = Path.of(remappedPath + ".pub");
        assertTrue(Files.isRegularFile(materializedPriv), "受管私钥文件必须已落盘");
        assertTrue(Files.isRegularFile(materializedPub), "伴生 .pub 公钥文件必须同步落盘");
        assertEquals(privContent, Files.readString(materializedPriv, StandardCharsets.UTF_8));
        assertEquals(pubContent, Files.readString(materializedPub, StandardCharsets.UTF_8));

        if (FileSystems.getDefault().supportedFileAttributeViews().contains("posix")) {
            Set<PosixFilePermission> perms = Files.getPosixFilePermissions(materializedPriv);
            assertEquals(
                    Set.of(PosixFilePermission.OWNER_READ, PosixFilePermission.OWNER_WRITE),
                    perms,
                    "POSIX 系统下恢复的私钥权限必须严格为 0600 (rw-------)"
            );
        }

        // 5. 验证会话配置、密码、跳板机、端口转发及重映射后的私钥路径完整保留
        List<SessionConfig> sessionsOnB = envB.sessionRepo.findAll();
        assertEquals(2, sessionsOnB.size());
        SessionConfig syncedApp = sessionsOnB.stream()
                .filter(s -> "sess-app-01".equals(s.getId()))
                .findFirst()
                .orElseThrow();
        assertEquals("App#Pass2026", syncedApp.getPassword());
        assertEquals("sess-jump-01", syncedApp.getJumpSessionId());
        assertEquals(1, syncedApp.getPortForwardRules().size());
        assertEquals(remappedPath, syncedApp.getPrivateKeyPath(), "会话引用的私钥路径也应同步重映射");

        // 6. 核心架构断言：路径被重映射后，设备 B 重新计算的 canonicalSha256 必须与设备 A 完全相等（杜绝伪冲突）
        SyncPlainSnapshot snapshotRebuiltOnB = envB.assembler.buildLocalSnapshot(syncCfg);
        assertEquals(shaOnMachineA, snapshotRebuiltOnB.getCanonicalSha256(),
                "跨设备路径重映射后，规范化内容指纹必须保持 100% 一致以避免产生伪冲突");
    }

    private record WorkspaceEnv(
            ProjectRepository projectRepo,
            KeyRepository keyRepo,
            SessionRepository sessionRepo,
            CommandRepository commandRepo,
            HistoryRepository historyRepo,
            ConfigImportExportService importExportService,
            SyncSnapshotAssembler assembler
    ) {
    }

    private static WorkspaceEnv createIsolatedWorkspace(Path dataDir) {
        String base = dataDir.toAbsolutePath().toString();
        JsonFileDataStorageService storage = new JsonFileDataStorageService(base);
        JsonCommandRepository cmdRepo = new JsonCommandRepository(storage, base);
        JsonHistoryRepository histRepo = new JsonHistoryRepository(storage, base);
        JsonKeyRepository keyRepo = new JsonKeyRepository(storage, base);
        JsonProjectRepository projRepo = new JsonProjectRepository(storage, base);
        JsonSessionRepository sessRepo = new JsonSessionRepository(storage, base);
        ConfigImportExportService impExp = new ConfigImportExportServiceImpl(
                cmdRepo, histRepo, keyRepo, projRepo, sessRepo, storage, base);
        SyncSnapshotAssembler assembler = new SyncSnapshotAssembler(
                cmdRepo, histRepo, keyRepo, projRepo, sessRepo, impExp, base);
        return new WorkspaceEnv(projRepo, keyRepo, sessRepo, cmdRepo, histRepo, impExp, assembler);
    }
}
